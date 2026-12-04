/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
package com.ash.drishti.engine;

import com.ash.drishti.kernel.api.view.ViewAugmenter;
import com.ash.drishti.api.AsOf;
import com.ash.drishti.api.DataNode;
import com.ash.drishti.api.EntityDocument;
import com.ash.drishti.api.EntityRef;
import com.ash.drishti.engine.time.BusinessDates;
import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import com.ash.drishti.common.Fingerprint;
import com.ash.drishti.common.ShapeFingerprinter;
import com.ash.rachana.bind.BindContext;
import com.ash.rachana.bind.Binder;
import com.ash.rachana.control.ControlResolver;
import com.ash.rachana.control.ControlValues;
import com.ash.drishti.engine.command.Mnemonics;
import com.ash.rachana.bind.SourceFailures;
import com.ash.drishti.engine.source.SourceRouter;
import com.ash.rachana.view.ViewModel;
import com.ash.rachana.view.ViewModel.Cell;
import com.ash.rachana.view.ViewModel.KeyView;
import com.ash.rachana.view.ViewModel.PanelView;
import com.ash.rachana.wire.ScreenWire;
import com.ash.drishti.graph.GraphProperties;
import com.ash.drishti.graph.LinkRef;
import com.ash.drishti.engine.rachana.DrishtiBinder;
import com.ash.drishti.engine.rachana.Hosted;
import com.ash.drishti.graph.ReferenceCatalog;
import com.ash.drishti.inference.EffectiveLayout;
import com.ash.drishti.inference.LayoutMerger;
import com.ash.drishti.rachana.LiveCompiler;
import com.ash.drishti.rachana.SutraMatcher;
import com.ash.drishti.rachana.SutraRegistry;
import com.ash.rachana.el.EvalContext;
import com.ash.rachana.el.Link;
import com.ash.rachana.el.Values;
import com.ash.rachana.format.Formats;
import com.ash.rachana.model.Panel;
import com.ash.rachana.model.StripItem;
import com.ash.rachana.model.Sutra;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * The seven-stage view pipeline (ARCHITECTURE §4): command → fetch → classify → fingerprint → layout →
 * link → bind. Layouts are cached per (Sutra version, kind, shape), so the cold cost of inference is
 * paid once per shape; linked entities are fetched in parallel within a budget; panels bind in parallel.
 *
 * <p>Field masks: every method that serves a caller takes the caller's redaction ({@code redact}, from the server's
 * entitlements). The Sutra and the layout are chosen from the document as stored (its shape, not its values); every
 * value is bound from the document and the linked documents as the caller may see them, so a masked field reads
 * {@link DataNode#MASK} wherever the view shows it or a value derived from it (strip, title, tables and their totals,
 * keys, links, panel records, live patches). The overloads without {@code redact} mask nothing.
 * Thread-safe.
 */
public final class ViewPipeline implements com.ash.drishti.common.LiveSettings {

    /** Cache key for effective layouts. */
    record LayoutKey(Object sutra, String kind, Fingerprint fingerprint, java.util.List<String> sections) {}

    /**
     * A Sutra compared by identity: each (re)load parses a new object, so a layout computed from an older parse can
     * never be served for a newer one, even when a build that started before a same-version edit finishes after it.
     * Identity, not the record's deep equality, so the key stays cheap to hash.
     */
    private record SutraIdentity(Sutra sutra) {
        @Override
        @SuppressWarnings("ReferenceEquality")   // identity on purpose: the same compiled Sutra object, not an equal one
        public boolean equals(Object o) {
            return o instanceof SutraIdentity other && other.sutra == sutra;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(sutra);
        }
    }

    /** Callers that are not users (tests, internal jobs) may open everything; every user-facing path passes its own right. */
    private static final Predicate<String> ANY = k -> true;

    /**
     * A document's shape, per generation; {@code partition} is the caller's (SourceRouter#partition): a document read through a peer is
     * masked there for the caller, and a masked value's type differs from the value's, so one caller's shape is never another's (SOAK2-01).
     */
    record GenKey(EntityRef ref, long generation, java.time.LocalDate businessDate, String partition) {}

    private final SourceRouter router;
    private final SutraMatcher matcher;
    private final LayoutMerger merger;
    private final ShapeFingerprinter fingerprinter;
    private final ReferenceCatalog catalog;
    private final GraphProperties graph;
    /** The compiler now ({@link LiveCompiler}): a module's functions while it runs, never after it stops. */
    private final LiveCompiler el;
    /** What is built on the compiler (the binder, the controls, the maps, the screen's wiring), built again when the instance changes. */
    private final java.util.function.Supplier<Bound> bound;
    /** The table layer's reads, set once at start and handed to every wiring built. */
    private volatile com.ash.rachana.wire.TableRows tableRows;
    private final Formats formats;
    private final Mnemonics mnemonics;
    private final ExecutorService bindPool;
    private final Cache<LayoutKey, EffectiveLayout> layouts;
    private final Cache<GenKey, Fingerprint> fingerprints;
    private final BusinessDates dates;
    private final com.ash.drishti.engine.rachana.DrishtiTables tables;

    /** The zone business dates and "known at" times are read in (what the console's top bar shows times in). */
    public java.time.ZoneId businessZone() {
        return dates.zone();
    }

    public ViewPipeline(SourceRouter router, SutraMatcher matcher, SutraRegistry registry, LayoutMerger merger,
            ShapeFingerprinter fingerprinter, ReferenceCatalog catalog, GraphProperties graph,
            java.util.function.Function<com.ash.rachana.el.ElCompiler, Binder> binders, LiveCompiler el,
            Formats formats, Mnemonics mnemonics, ExecutorService bindPool, EngineProperties props, BusinessDates dates) {
        this.router = router;
        this.dates = dates;
        this.tables = new com.ash.drishti.engine.rachana.DrishtiTables(router);
        this.matcher = matcher;
        this.merger = merger;
        this.fingerprinter = fingerprinter;
        this.catalog = catalog;
        this.graph = graph;
        this.el = el;
        this.formats = formats;
        this.mnemonics = mnemonics;
        this.bindPool = bindPool;
        // a panel's own source is that panel's data, read as the page's record is (within the sources' fetch timeout), not a linked entity's
        // label (the link budget, 40 ms): past that budget it drew its empty text as if the source held nothing
        com.ash.drishti.engine.rachana.DrishtiDays days = new com.ash.drishti.engine.rachana.DrishtiDays(dates);
        this.bound = el.follow(c -> {
            Binder binder = binders.apply(c);
            ScreenWire wire = new ScreenWire(tables, binder, c, router.fetchTimeout(),
                    (e, at) -> Hosted.entity(augmented(Hosted.doc(e), Hosted.asOf(at))));
            com.ash.rachana.wire.TableRows rows = tableRows;
            if (rows != null) {
                wire.tables(rows);
            }
            return new Bound(binder, new ControlResolver(c, days, tables, graph.linkBudget()),
                    new com.ash.rachana.bind.MapSupport(tables, c, formats, binder.limits()), wire);
        });
        this.layouts = Caffeine.newBuilder().maximumSize(props.layoutCacheSize()).recordStats().build();
        this.fingerprints = Caffeine.newBuilder().maximumSize(props.fingerprintCacheSize()).build();
        registry.onChange(changed -> layouts.invalidateAll());
    }

    /** The table layer's reads for panels whose source is a virtual table (docs/architecture/ARCHITECTURE.md V13); the server sets it once at start. */
    public void tables(com.ash.rachana.wire.TableRows rows) {
        tableRows = rows;
        wire().tables(rows);
    }

    /** What is built on one compiler: the binder, the controls, the maps and the screen's wiring. */
    private record Bound(Binder binder, ControlResolver controls, com.ash.rachana.bind.MapSupport maps, ScreenWire wire) {}

    private Binder binder() {
        return bound.get().binder();
    }

    private ScreenWire wire() {
        return bound.get().wire();
    }

    /** A view built with an unsaved Sutra (Sutra Studio). Bypasses the layout cache. */
    public ViewModel preview(Sutra sutra, EntityRef ref) {
        return preview(sutra, ref, AsOf.LATEST);
    }

    public ViewModel preview(Sutra sutra, EntityRef ref, AsOf asOf) {
        return preview(sutra, ref, asOf, UnaryOperator.identity());
    }

    /** A view of a stored entity with an unsaved Sutra, as the caller may see it. */
    public ViewModel preview(Sutra sutra, EntityRef ref, AsOf asOf, UnaryOperator<DataNode> redact) {
        return preview(sutra, ref, asOf, ViewerContext.of(redact, ANY));
    }

    /** As above, and a panel whose {@code source} is of a kind {@code mayOpen} refuses shows "no access" instead of that entity's data. */
    public ViewModel preview(Sutra sutra, EntityRef ref, AsOf asOf, ViewerContext who) {
        long t0 = System.nanoTime();
        EntityDocument doc = fetch(ref, asOf);
        return assemble(doc, t0, System.nanoTime(), Optional.of(sutra), false, asOf, who).view();
    }

    /** A view with the control values of the request ({@code ctl.leg=L2}); see {@link ControlValues}. */
    public ViewModel view(EntityRef ref, AsOf asOf, ViewerContext who, ControlValues values) {
        long t0 = System.nanoTime();
        EntityDocument doc = seen(fetch(ref, asOf), who);
        return assemble(doc, t0, System.nanoTime(), matcher.match(doc.ref().kind(), doc.data()), true, asOf, who, values).view();
    }

    /**
     * A view drawn with a Sutra of the entity's kind the reader names ({@code /v/portfolio-trades/BOOK-1?sutra=book-desk}) instead of the
     * matched one; empty {@code chosen} is the matched one. The layout is cached as for a matched Sutra.
     */
    public ViewModel view(EntityRef ref, AsOf asOf, ViewerContext who, ControlValues values,
            Optional<Sutra> chosen) {
        long t0 = System.nanoTime();
        EntityDocument doc = seen(fetch(ref, asOf), who);
        return assemble(doc, t0, System.nanoTime(), chosen.isPresent() ? chosen : matcher.match(doc.ref().kind(), doc.data()), true, asOf,
                who, values).view();
    }

    /** A stored entity with an unsaved Sutra and the control values of the request. */
    public ViewModel preview(Sutra sutra, EntityRef ref, AsOf asOf, ViewerContext who,
            ControlValues values) {
        long t0 = System.nanoTime();
        EntityDocument doc = fetch(ref, asOf);
        return assemble(doc, t0, System.nanoTime(), Optional.of(sutra), false, asOf, who, values).view();
    }

    /** A supplied document and Sutra (a Design's sample) built with the control values of the request. */
    public Built builtPreview(Optional<Sutra> sutra, EntityDocument doc, ViewerContext who,
            ControlValues values) {
        long t0 = System.nanoTime();
        return assemble(doc, t0, t0, sutra.isPresent() ? sutra : matcher.match(doc.ref().kind(), doc.data()), false, AsOf.LATEST, who, values);
    }

    /** A view of a document supplied by the caller (Studio sample JSON), with a given or matched Sutra. */
    public ViewModel preview(Optional<Sutra> sutra, EntityDocument doc) {
        return preview(sutra, doc, UnaryOperator.identity());
    }

    /** A view of a supplied document; linked entities read from the sources are masked for the caller. */
    public ViewModel preview(Optional<Sutra> sutra, EntityDocument doc, UnaryOperator<DataNode> redact) {
        return preview(sutra, doc, ViewerContext.of(redact, ANY));
    }

    /** A supplied document, as the caller may see it; sourced panels of kinds {@code mayOpen} refuses show "no access". */
    public ViewModel preview(Optional<Sutra> sutra, EntityDocument doc, ViewerContext who) {
        long t0 = System.nanoTime();
        return assemble(doc, t0, t0, sutra.isPresent() ? sutra : matcher.match(doc.ref().kind(), doc.data()), false, AsOf.LATEST, who).view();
    }

    /** The layout inference alone would give {@code ref}, in Sutra form (Studio "start from inference"). */
    public Sutra inferred(EntityRef ref) {
        return inferred(ref, AsOf.LATEST);
    }

    public Sutra inferred(EntityRef ref, AsOf asOf) {
        EntityDocument doc = fetch(ref, asOf);
        return merger.merge(Optional.empty(), doc.data(), ref.kind()).sutra();
    }

    /** The layout inference alone would give a supplied document. */
    public Sutra inferred(EntityDocument doc) {
        return merger.merge(Optional.empty(), doc.data(), doc.ref().kind()).sutra();
    }

    public ViewModel view(EntityRef ref) {
        return view(ref, AsOf.LATEST);
    }

    /** The view of {@code ref} as of a business date: the entity and every linked entity are read for that date. */
    public ViewModel view(EntityRef ref, AsOf asOf) {
        return view(ref, asOf, UnaryOperator.identity());
    }

    /** The view of {@code ref} as the caller may see it: {@code redact} masks what the caller's role may not see. */
    public ViewModel view(EntityRef ref, AsOf asOf, UnaryOperator<DataNode> redact) {
        return view(ref, asOf, ViewerContext.of(redact, ANY));
    }

    /** The view as the caller may see it: linked and sourced entities of kinds {@code mayOpen} refuses are never fetched or bound. */
    public ViewModel view(EntityRef ref, AsOf asOf, ViewerContext who) {
        long t0 = System.nanoTime();
        EntityDocument doc = fetch(ref, asOf);
        return assemble(doc, t0, System.nanoTime(), matcher.match(doc.ref().kind(), doc.data()), true, asOf, who).view();
    }

    /**
     * What {@code view} built, with what the explanation of it needs: the document as stored, the Sutra chosen and the linked
     * entities' counts. Built by one pass of the same code as the view, so the two never disagree.
     *
     * @param view the view as the caller may see it
     * @param doc the document as stored (never sent out; the explanation derives verdicts from it, never values)
     * @param seen the document as the caller may see it
     * @param sutra the Sutra chosen for the document, empty when the layout is inferred
     * @param layout the layout the view was built from (panels with their options, and why inference added what it did)
     * @param current whether the business date is the current one
     * @param linked how many linked entities were fetched, are still pending, or are refused to the caller
     */
    public record Built(ViewModel view, EntityDocument doc, EntityDocument seen, Optional<Sutra> sutra, EffectiveLayout layout, boolean current,
            LinkCounts linked) {}

    /** Linked entities of a view: fetched in time, pending past the budget, denied to the caller; and the budget in milliseconds. */
    public record LinkCounts(int fetched, int pending, int denied, long budgetMs) {}

    /**
     * The view of a document supplied by the caller (a Design's sample) with a given Sutra, with what explaining it needs; as
     * {@link #preview(Optional, EntityDocument, ViewerContext)}: nothing is cached, because the Sutra is a draft.
     */
    public Built builtPreview(Optional<Sutra> sutra, EntityDocument doc, ViewerContext who) {
        long t0 = System.nanoTime();
        return assemble(doc, t0, t0, sutra.isPresent() ? sutra : matcher.match(doc.ref().kind(), doc.data()), false, AsOf.LATEST, who);
    }

    /** The stored document of {@code ref} as of {@code asOf} (the source's cache serves repeats). */
    public EntityDocument document(EntityRef ref, AsOf asOf) {
        return stored(ref, asOf);
    }

    /** The view of an already fetched document, with what explaining it needs; as {@link #view(EntityRef, AsOf, ViewerContext)}. */
    public Built built(EntityDocument doc, AsOf asOf, ViewerContext who) {
        long t0 = System.nanoTime();
        return assemble(doc, t0, t0, matcher.match(doc.ref().kind(), doc.data()), true, asOf, who);
    }


    /**
     * The rows of one table or ladder of {@code ref}'s view, as raw values of its pivot's fields (Pivot (the pivot screen)): the same
     * document, Sutra and business date as the view, every row up to {@code drishti.pivot.max-records}.
     *
     * @throws DrishtiException {@code DRS-1001} when the view has no such panel or the panel offers no pivot
     */
    public com.ash.rachana.bind.PivotBinder.Records records(EntityRef ref, AsOf asOf, String panelId) {
        return records(ref, asOf, panelId, UnaryOperator.identity());
    }

    /** A panel's rows as the caller may see them: masked fields read {@link DataNode#MASK}. */
    public com.ash.rachana.bind.PivotBinder.Records records(EntityRef ref, AsOf asOf, String panelId, UnaryOperator<DataNode> redact) {
        return records(ref, asOf, panelId, ViewerContext.of(redact, ANY));
    }

    /**
     * A panel's rows for a caller who may open only the kinds {@code mayOpen} accepts.
     *
     * @throws DrishtiException {@code DRS-5002} when the panel's source is of a kind the caller may not open
     */
    public com.ash.rachana.bind.PivotBinder.Records records(EntityRef ref, AsOf asOf, String panelId, ViewerContext who) {
        UnaryOperator<DataNode> redact = who.redact();
        Predicate<String> mayOpen = who.mayOpen();
        EntityDocument doc = fetch(ref, asOf);
        Optional<Sutra> sutra = matcher.match(ref.kind(), doc.data());
        Fingerprint fp = fingerprints.get(new GenKey(ref, doc.provenance().generation(), doc.provenance().businessDate(), router.partition()),
                k -> fingerprinter.fingerprint(doc.data()));
        EffectiveLayout layout = layouts.get(new LayoutKey(sutra.<Object>map(SutraIdentity::new).orElse("-"), ref.kind(), fp, merger.sectionIds(ref.kind())),
                k -> merger.merge(sutra, doc.data(), ref.kind()));
        Panel panel = layout.sutra().panels().stream().filter(p -> p.id().equals(panelId) && p.pivot().isPresent()).findFirst()
                .orElseThrow(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the view of " + ref.id() + " has no panel '" + panelId
                        + "' that offers a pivot"));
        EntityDocument seen = seen(doc, redact);
        EvalContext eval = EvalContext.of(seen.data(), formats);
        Map<com.ash.rachana.bind.EntityRef, com.ash.rachana.bind.Entity> linked = new LinkedHashMap<>();
        binder().chartSource(panel, eval).ifPresent(src -> {
            if (!mayOpen.test(src.kind())) {
                throw new DrishtiException(ErrorCode.FORBIDDEN, "no access to " + src.kind());
            }
            router.fetchAll(Set.of(Hosted.ref(src)), graph.linkBudget(), asOf.businessDate() == null ? dates.resolve(asOf) : asOf)
                    .forEach((r, d) -> linked.put(Hosted.ref(r), Hosted.entity(seen(d, redact))));
        });
        BindContext ctx = new BindContext(Hosted.entity(seen), layout(layout), eval, linked, Set.of(), Set.of(), null,
                new DrishtiBinder.Host(seen, fp, List.of()));
        return binder().records(panel, ctx);
    }

    /**
     * A click on a row or bar of a Sutra Next screen (RACHANA_REFERENCE.md 7): the payload evaluated on the server as the caller, the panels
     * that read the event rebound, the clicked panel's children filled (8). {@code fired} are the events fired before (the server's,
     * resolved for this caller); the same document, Sutra, business date, masks and controls as the view.
     */
    public ScreenWire.Result event(EntityRef ref, AsOf asOf, ViewerContext who, ControlValues values,
            Optional<Sutra> chosen, List<ScreenWire.Selection> fired, String panel, String event, int row) {
        return wire().event(screen(ref, asOf, who, values, chosen, fired), panel, event, row);
    }

    /** The children of one panel of a Sutra Next screen, given the events fired (lazy: asked for when they show, RACHANA_REFERENCE.md 8). */
    public List<ScreenWire.ChildrenView> children(EntityRef ref, AsOf asOf, ViewerContext who,
            ControlValues values, Optional<Sutra> chosen, List<ScreenWire.Selection> fired, String panel) {
        return wire().children(screen(ref, asOf, who, values, chosen, fired), panel);
    }

    /**
     * A form panel's {@code submit} or {@code cancel} with the values the reader entered (Rachana contract 1.5, SPEC 2.11.13): checked and its
     * effects run by Core's {@code ScreenWire.submit} as the caller, on the same screen as the view (document, Sutra, masks, controls).
     */
    public ScreenWire.Submitted submit(EntityRef ref, AsOf asOf, ViewerContext who, ControlValues values, Optional<Sutra> chosen, String panel,
            String trigger, Map<String, Object> sent) {
        return wire().submit(screen(ref, asOf, who, values, chosen, List.of()), panel, trigger, sent == null ? Map.of() : sent);
    }

    /** {@code chosen}: a Sutra of the kind the reader asked for by name ({@code ?sutra=}), else the matched one. */
    private ScreenWire.Screen screen(EntityRef ref, AsOf asOf, ViewerContext who, ControlValues values,
            Optional<Sutra> chosen, List<ScreenWire.Selection> fired) {
        UnaryOperator<DataNode> redact = who.redact();
        Predicate<String> mayOpen = who.mayOpen();
        EntityDocument doc = fetch(ref, asOf);
        Optional<Sutra> sutra = chosen.isPresent() ? chosen : matcher.match(ref.kind(), doc.data());
        Fingerprint fp = fingerprints.get(new GenKey(ref, doc.provenance().generation(), doc.provenance().businessDate(), router.partition()),
                k -> fingerprinter.fingerprint(doc.data()));
        EffectiveLayout layout = layouts.get(new LayoutKey(sutra.<Object>map(SutraIdentity::new).orElse("-"), ref.kind(), fp, merger.sectionIds(ref.kind())),
                k -> merger.merge(sutra, doc.data(), ref.kind()));
        EntityDocument seen = seen(doc, redact);
        ControlResolver.Resolved resolved = bound.get().controls().resolve(layout.sutra(), EvalContext.of(seen.data(), formats), values, Hosted.asOf(asOf), mayOpen);
        java.time.LocalDate today = doc.provenance() != null && doc.provenance().businessDate() != null ? doc.provenance().businessDate()
                : asOf.businessDate() != null ? asOf.businessDate() : dates.current();
        EvalContext eval = resolved.apply(EvalContext.of(seen.data(), formats)).withToday(today);
        var nodes = com.ash.rachana.SutraWiring.nodes(layout.sutra());
        Map<String, Map<String, ScreenWire.Selection>> byPanel = new LinkedHashMap<>();
        for (ScreenWire.Selection f : fired) {
            var n = nodes.get(f.panel());
            if (n == null || n.panel().wiring().emit(f.event()).isEmpty()) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "this screen has no panel '" + f.panel() + "' emitting '" + f.event() + "'");
            }
            byPanel.computeIfAbsent(f.panel(), k -> new LinkedHashMap<>()).put(f.event(), f);
        }
        BindContext ctx = new BindContext(Hosted.entity(seen), layout(layout), eval, Map.of(), Set.of(), Set.of(), null,
                new DrishtiBinder.Host(seen, fp, List.of()));
        return new ScreenWire.Screen(layout.sutra(), nodes, ctx, eval.withRoot(doc.data()),
                Hosted.asOf(asOf.businessDate() == null ? dates.resolve(asOf) : asOf), who, byPanel, null);
    }

    /** Builds a view from a document already in hand (live updates re-enter here; live is always current). */
    public ViewModel build(EntityDocument doc, long t0, long tFetched) {
        return build(doc, t0, tFetched, UnaryOperator.identity());
    }

    /** Builds a view from a document already in hand, as the caller may see it. */
    public ViewModel build(EntityDocument doc, long t0, long tFetched, UnaryOperator<DataNode> redact) {
        return build(doc, t0, tFetched, ViewerContext.of(redact, ANY));
    }

    /** Builds a view from a document already in hand (live rebuilds), for a caller who may open only what {@code mayOpen} accepts. */
    public ViewModel build(EntityDocument doc, long t0, long tFetched, ViewerContext who) {
        return assemble(doc, t0, tFetched, matcher.match(doc.ref().kind(), doc.data()), true, AsOf.LATEST, who).view();
    }

    /** Builds a view from a document already in hand with the control values a live stream was opened with. */
    public ViewModel build(EntityDocument doc, long t0, long tFetched, ViewerContext who,
            ControlValues values) {
        return assemble(doc, t0, tFetched, matcher.match(doc.ref().kind(), doc.data()), true, AsOf.LATEST, who, values).view();
    }

    /**
     * The title of {@code doc}'s view as the caller may see it: the matched Sutra's (or the inferred layout's) title bound
     * to the document with the caller's field masks. The type-ahead describes entities with it for callers with masks.
     */
    public ViewModel.TitleView title(EntityDocument doc, UnaryOperator<DataNode> redact) {
        EntityRef ref = doc.ref();
        Optional<Sutra> sutra = matcher.match(ref.kind(), doc.data());
        Fingerprint fp = fingerprints.get(new GenKey(ref, doc.provenance().generation(), doc.provenance().businessDate(), router.partition()),
                k -> fingerprinter.fingerprint(doc.data()));
        EffectiveLayout layout = layouts.get(new LayoutKey(sutra.<Object>map(SutraIdentity::new).orElse("-"), ref.kind(), fp, merger.sectionIds(ref.kind())),
                k -> merger.merge(sutra, doc.data(), ref.kind()));
        return title(layout.sutra(), EvalContext.of(redact.apply(doc.data()), formats), ref);
    }

    /** The document as the caller may see it (the same object when nothing is masked). */
    private static EntityDocument seen(EntityDocument doc, UnaryOperator<DataNode> redact) {
        DataNode data = redact.apply(doc.data());
        return data == doc.data() ? doc : new EntityDocument(doc.ref(), data, doc.provenance(), doc.deleted());
    }

    private Built assemble(EntityDocument doc, long t0, long tFetched, Optional<Sutra> sutra, boolean cached, AsOf asOf,
            ViewerContext who) {
        return assemble(doc, t0, tFetched, sutra, cached, asOf, who, ControlValues.NONE);
    }

    private Built assemble(EntityDocument doc, long t0, long tFetched, Optional<Sutra> sutra, boolean cached, AsOf asOf,
            ViewerContext who, ControlValues values) {
        UnaryOperator<DataNode> redact = who.redact();
        Predicate<String> mayOpen = who.mayOpen();
        EntityRef ref = doc.ref();
        boolean current = dates.isCurrent(asOf);
        Fingerprint fp = fingerprints.get(new GenKey(ref, doc.provenance().generation(), doc.provenance().businessDate(), router.partition()),
                k -> fingerprinter.fingerprint(doc.data()));
        EffectiveLayout layout = cached
                ? layouts.get(new LayoutKey(sutra.<Object>map(SutraIdentity::new).orElse("-"), ref.kind(), fp, merger.sectionIds(ref.kind())), k -> merger.merge(sutra, doc.data(), ref.kind()))
                : merger.merge(sutra, doc.data(), ref.kind());
        long tLayout = System.nanoTime();

        EntityDocument seen = seen(doc, redact);                      // values: as the caller may see them
        ControlResolver.Resolved resolved = bound.get().controls().resolve(layout.sutra(), EvalContext.of(seen.data(), formats), values, Hosted.asOf(asOf), mayOpen);
        java.time.LocalDate today = doc.provenance() != null && doc.provenance().businessDate() != null ? doc.provenance().businessDate()
                : asOf.businessDate() != null ? asOf.businessDate() : dates.current();
        EvalContext eval = resolved.apply(EvalContext.of(seen.data(), formats)).withToday(today);   // ctl.<id>: the controls' values; today(): the date
        List<LinkRef> links = catalog.discover(seen.data(), ref);
        Set<EntityRef> wanted = new LinkedHashSet<>();
        Set<EntityRef> denied = new HashSet<>();
        links.forEach(l -> {
            if (mayOpen.test(l.target().kind())) {
                wanted.add(l.target());
            }
        });
        for (Panel p : layout.sutra().panels()) {
            if (p.kind().readsData() && values.builds(p.id())) {
                binder().chartSource(p, eval).map(Hosted::ref).ifPresent(src -> {
                    if (mayOpen.test(src.kind())) {
                        wanted.add(src);
                    } else {
                        denied.add(src);          // never fetched: the panel says "no access" and holds none of its values
                    }
                });
            }
        }
        denied.removeAll(wanted);
        Set<EntityRef> missing = java.util.concurrent.ConcurrentHashMap.newKeySet();
        Map<EntityRef, EntityDocument> fetched = wanted.isEmpty() ? Map.of()
                : router.fetchAll(wanted, graph.linkBudget(), asOf.businessDate() == null ? dates.resolve(asOf) : asOf, new SourceFailures(), missing);
        Map<com.ash.rachana.bind.EntityRef, com.ash.rachana.bind.Entity> linked = new LinkedHashMap<>();
        fetched.forEach((r, d) -> linked.put(Hosted.ref(r), Hosted.entity(seen(d, redact))));
        Set<com.ash.rachana.bind.EntityRef> pending = new HashSet<>();
        for (EntityRef r : wanted) {
            if (!fetched.containsKey(r) && !missing.contains(r)) {     // held by no source: not waiting, simply not found
                pending.add(Hosted.ref(r));
            }
        }
        Set<com.ash.rachana.bind.EntityRef> refused = new HashSet<>();
        denied.forEach(r -> refused.add(Hosted.ref(r)));
        long tLinks = System.nanoTime();

        Map<String, com.ash.rachana.bind.MapSupport.Lookup> maps = bound.get().maps().resolve(layout.sutra().panels(), values::builds,
                Hosted.asOf(asOf.businessDate() == null ? dates.resolve(asOf) : asOf), who);   // what a map's link and shade read across a kind
        BindContext ctx = new BindContext(Hosted.entity(seen), layout(layout), eval, linked, pending, refused, maps, new DrishtiBinder.Host(seen, fp, links));
        ScreenWire.Screen screen = new ScreenWire.Screen(layout.sutra(), com.ash.rachana.SutraWiring.nodes(layout.sutra()), ctx,
                eval.withRoot(doc.data()), Hosted.asOf(asOf.businessDate() == null ? dates.resolve(asOf) : asOf), who, Map.of(), null);
        List<CompletableFuture<PanelView>> futures = new ArrayList<>();
        for (Panel p : layout.sutra().panels()) {
            boolean wired = ScreenWire.wired(p);            // Sutra Next: its own source, events, children (RACHANA_REFERENCE.md 6 to 8)
            if (values.builds(p.id()) && (wired ? wire().shown(screen, p) : binder().shown(p, eval))) {   // a control changed: only the panels that read it; when: false leaves it out
                futures.add(CompletableFuture.supplyAsync(() -> wired ? wire().bind(screen, p)
                        : linkedSource(p, ctx, wire().formed(screen, p, ScreenWire.refreshed(p, binder().bind(p, ctx)))), bindPool));
            }
        }
        List<PanelView> panels = futures.stream().map(CompletableFuture::join).map(DrishtiBinder::edge).toList();
        Sutra s = layout.sutra();
        List<Cell> strip = new ArrayList<>();
        for (StripItem i : s.strip()) {
            Object v;
            try {
                v = el.compile(i.bind()).eval(eval);
            } catch (RuntimeException | StackOverflowError e) {
                v = null;   // a field the document lacks, or of the wrong type, shows as a dash
            }
            strip.add(binder().cell(i.label(), v, i.fmt(), i.tone(), i.emphasis(), binder().pathOf(i.bind())));
        }
        ViewModel.TitleView title = title(s, eval, ref);
        long tBind = System.nanoTime();

        Map<String, Double> timings = new LinkedHashMap<>();
        timings.put("fetch", ms(tFetched - t0));
        timings.put("layout", ms(tLayout - tFetched));
        timings.put("links", ms(tLinks - tLayout));
        timings.put("bind", ms(tBind - tLinks));
        timings.put("total", ms(tBind - t0));
        var pv = doc.provenance();
        var fresh = router.freshness(ref.kind(), pv.source());
        // what the caller's masks hid: counted on the built view, only when a mask changed the document at all
        com.ash.rachana.view.MaskCount.Result hidden = seen == doc ? new com.ash.rachana.view.MaskCount.Result(0, List.of())
                : com.ash.rachana.view.MaskCount.of(title, strip, panels);
        ViewModel view = new ViewModel(new ViewModel.Ref(ref.kind(), ref.id()), mnemonics.codeFor(ref.kind()), title, strip, panels,
                keys(s, panels, eval), new ViewModel.Provenance(layout.label(), fp.shortForm(), pv.source(), pv.generation(),
                        pv.fetchedAt().toString(), (pv.live() || router.pushes(ref)) && current,   // a ticks-only stream makes a stored entity live
                        pv.businessDate() == null ? null : pv.businessDate().toString(),
                        fresh.lastUpdate() == null ? null : fresh.lastUpdate().toString(),
                        fresh.staleAfter() == null ? null : fresh.staleAfter().toString(), fresh.stale() && current,
                        s.version() > 0 ? s.name() : null, hidden.count(), hidden.panels()), timings).withControls(resolved.views(), selects(s))
                .withLayout(com.ash.rachana.view.ScreenGrid.of(layout.sutra()))
                .withPhone(com.ash.rachana.view.PhoneView.of(s, s.phone() == null || s.phone().summary() == null ? null
                        : soft(() -> el.template(s.phone().summary()).render(eval))));   // docs/guides/BUILD_GUIDE.md 5: tiers, order, summary line
        if (doc.data().get("partial").asBoolean()) {               // some of what makes the document did not answer: the page says so
            List<String> what = new ArrayList<>();
            DataNode m = doc.data().get("missing");
            for (int i = 0; i < m.size(); i++) {
                what.add(m.get(i).asText());
            }
            view = view.withProvenance(view.provenance().withPartial(what));
        }
        return new Built(view, doc, seen, sutra, layout, current,
                new LinkCounts(linked.size(), pending.size(), refused.size(), graph.linkBudget().toMillis()));
    }

    /**
     * A panel that reads a linked entity ({@code source: "link($.QUOTE_ID, 'quote')"}) with that entity's own provenance (RACHANA_REFERENCE.md
     * 9): the connector that answered it, when, and how fresh that connector is; the panel as it was when it names none.
     */
    private PanelView linkedSource(Panel p, BindContext ctx, PanelView v) {
        if (v == null || v.denied() != null || !(p.options().get("source") instanceof String)) {
            return v;
        }
        Optional<com.ash.rachana.bind.EntityRef> ref;
        try {
            ref = binder().chartSource(p, ctx.eval());
        } catch (RuntimeException | StackOverflowError e) {
            return v;
        }
        if (ref.isEmpty()) {
            return v;
        }
        com.ash.rachana.bind.Entity d = ctx.linked().get(ref.get());
        return v.withProvenance(ScreenWire.provenance(tables, ref.get().kind(), d == null ? null : d.origin()));
    }

    /** An effective layout as the binder reads it (its label, whether inferred, why inference added what it did). */
    private static com.ash.rachana.bind.Layout layout(EffectiveLayout l) {
        return new com.ash.rachana.bind.Layout(l.label(), l.inferred(), l.explanations());
    }

    /** The panels of {@code s} whose rows or bars set a control when clicked. */
    private static List<ViewModel.SelectView> selects(Sutra s) {
        List<ViewModel.SelectView> out = new ArrayList<>();
        for (Panel p : s.panels()) {
            if (p.options().get(Panel.ON_SELECT) instanceof Map<?, ?> m && m.get("by") instanceof String by) {
                List<String> filter = m.get("filter") instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
                out.add(new ViewModel.SelectView(p.id(), by, filter));
            }
        }
        return out;
    }

    /** What adds to a document as its page shows it (the VaR engine's figures on a position, a portfolio, a desk): none by default. */
    private volatile java.util.function.Supplier<List<ViewAugmenter>> augmenters = List::of;

    /** Sets the augmenters every view, preview and panel record read applies, in order (the stored document is never changed). */
    public void augmenters(List<ViewAugmenter> list) {
        List<ViewAugmenter> fixed = list == null ? List.of() : List.copyOf(list);
        this.augmenters = () -> fixed;
    }

    /** The augmenters as asked each time (the server's beans of the type; a loaded module's come through the registration bridge). */
    public void augmentersFrom(java.util.function.Supplier<List<ViewAugmenter>> live) {
        this.augmenters = live == null ? List::of : live;
    }

    public List<ViewAugmenter> augmenters() {
        return augmenters.get();
    }

    /** The record, when the viewer's row rules let them see it; else as if there were none (404 DRS-1001: nothing says it exists). */
    private static EntityDocument seen(EntityDocument doc, ViewerContext who) {
        if (doc != null && who != null && !who.mayView().test(doc.ref().kind(), doc.data())) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no " + doc.ref().kind() + " " + doc.ref().id());
        }
        return doc;
    }

    /** The document as views show it: the stored one, with what the augmenters of its kind add for the caller. */
    private EntityDocument fetch(EntityRef ref, AsOf asOf) {
        return augmented(stored(ref, asOf), asOf);
    }

    /** {@code doc} with what the augmenters of its kind add (also a Sutra Next panel's entity sourced by id: ScreenWire). */
    private EntityDocument augmented(EntityDocument doc, AsOf asOf) {
        for (ViewAugmenter a : com.ash.drishti.common.Extensions.with(augmenters.get(), ViewAugmenter.class)) {
            if (doc != null && a.augments(doc.ref().kind())) {
                doc = a.augment(doc, asOf);
            }
        }
        return doc;
    }

    private EntityDocument stored(EntityRef ref, AsOf asOf) {
        try {
            return router.fetch(ref, asOf.businessDate() == null ? dates.resolve(asOf) : asOf).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof DrishtiException d) {
                throw d;
            }
            throw new DrishtiException(ErrorCode.VIEW_FAILED, "fetching " + ref, e.getCause());
        }
    }

    private ViewModel.TitleView title(Sutra s, EvalContext eval, EntityRef ref) {
        var t = s.title();
        String id = soft(() -> Values.text(el.compile(t.id()).eval(eval)));
        Cell with = null;
        if (t.with() != null) {
            Object w = soft(() -> Values.simplify(el.compile(t.with()).eval(eval)));
            with = w == null ? null : binder().cell(null, w, null, null, false, null);
        }
        String pill = t.pill() == null ? null : soft(() -> el.template(t.pill()).render(eval));
        return new ViewModel.TitleView(pill, id == null || id.isBlank() ? ref.id() : id, with);
    }

    /** Title parts are best effort: an imperfect document gets a plainer title, never a failed view. */
    private static <T> T soft(java.util.function.Supplier<T> f) {
        try {
            return f.get();
        } catch (RuntimeException | StackOverflowError e) {
            return null;
        }
    }

    private List<KeyView> keys(Sutra s, List<PanelView> panels, EvalContext eval) {
        List<KeyView> keys = new ArrayList<>();
        for (PanelView p : panels) {
            if (p.key() != null) {
                keys.add(new KeyView(p.key(), shortTitle(p.title()), "panel", p.id(), null));
            }
        }
        s.keys().forEach((key, action) -> {
            switch (action) {
                case "raw" -> keys.add(new KeyView(key, "Raw JSON", "raw", null, null));
                case "impact" -> keys.add(new KeyView(key, "Impact", "impact", null, null));
                default -> {
                    if (action.startsWith("link(")) {
                        Object v = Values.simplify(el.compile(action).eval(eval));
                        if (v instanceof Link l) {
                            var lv = binder().linkView(l);
                            if (lv != null) {
                                keys.add(new KeyView(key, humanize(lv.kind()), "link", null, lv));
                            }
                        }
                    } else {
                        keys.add(new KeyView(key, action, "panel", action, null));
                    }
                }
            }
        });
        keys.sort(Comparator.comparingInt(k -> Integer.parseInt(k.key().substring(1))));
        return keys;
    }

    private static String shortTitle(String t) {
        if (t == null) {
            return "";
        }
        String s = t;
        for (String cut : new String[] {" · ", " ("}) {
            int i = s.indexOf(cut);
            if (i > 0) {
                s = s.substring(0, i);
            }
        }
        String[] words = s.split(" ");
        return words.length > 2 ? words[0] + " " + words[1] : s;
    }

    private static String humanize(String kind) {
        String s = kind.replace('-', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static double ms(long nanos) {
        return Math.round(nanos / 10_000.0) / 100.0;
    }

    /** The engine's caches, for the admin's cache page. */
    public Map<String, Object> cacheStats() {
        var s = layouts.stats();
        return Map.of("layouts", layouts.estimatedSize(), "layoutHitRate", Math.round(s.hitRate() * 1000) / 1000.0,
                "fingerprints", fingerprints.estimatedSize());
    }

    /** Packs changed their links, formats, hints or routes: every cached layout was built on the old ones, so they are dropped. */
    @Override
    public Runnable prepare(org.springframework.core.env.Environment candidate) {
        return this::purgeCaches;
    }

    /** Drops cached layouts and fingerprints; the next views recompute them. */
    public void purgeCaches() {
        layouts.invalidateAll();
        fingerprints.invalidateAll();
    }

    /** Layout cache hit ratio, for metrics. */
    public double layoutHitRate() {
        return layouts.stats().hitRate();
    }
}

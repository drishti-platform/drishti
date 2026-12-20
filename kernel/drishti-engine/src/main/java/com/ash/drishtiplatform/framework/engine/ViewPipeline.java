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
package com.ash.drishtiplatform.framework.engine;

import com.ash.drishtiplatform.api.kernel.view.ViewAugmenter;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.common.Fingerprint;
import com.ash.drishtiplatform.framework.common.ShapeFingerprinter;
import com.ash.drishtiplatform.rachana.bind.BindContext;
import com.ash.drishtiplatform.rachana.bind.BindRunner;
import com.ash.drishtiplatform.rachana.bind.Binder;
import com.ash.drishtiplatform.rachana.bind.ViewBuilder;
import com.ash.drishtiplatform.rachana.control.ControlValues;
import com.ash.drishtiplatform.framework.engine.command.Mnemonics;
import com.ash.drishtiplatform.rachana.bind.SourceFailures;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.ash.drishtiplatform.rachana.view.ViewModel.PanelView;
import com.ash.drishtiplatform.rachana.wire.ScreenWire;
import com.ash.drishtiplatform.framework.graph.GraphProperties;
import com.ash.drishtiplatform.framework.graph.LinkRef;
import com.ash.drishtiplatform.framework.engine.rachana.DrishtiBinder;
import com.ash.drishtiplatform.framework.engine.rachana.HostAnswers;
import com.ash.drishtiplatform.framework.engine.rachana.PageAsk;
import com.ash.drishtiplatform.framework.common.Branding;
import com.ash.drishtiplatform.framework.engine.rachana.Hosted;
import com.ash.drishtiplatform.framework.graph.ReferenceCatalog;
import com.ash.drishtiplatform.framework.inference.EffectiveLayout;
import com.ash.drishtiplatform.framework.inference.LayoutMerger;
import com.ash.drishtiplatform.framework.rachana.LiveCompiler;
import com.ash.drishtiplatform.framework.rachana.SutraMatcher;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.rachana.el.EvalContext;
import com.ash.drishtiplatform.rachana.format.Formats;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * The seven-stage view pipeline (ARCHITECTURE §4): command → fetch → classify → fingerprint → layout →
 * link → bind. Layouts are cached per (Sutra version, kind, shape), so the cold cost of inference is
 * paid once per shape; linked entities are fetched in parallel within a budget; panels bind in parallel.
 *
 * <p>This class keeps the host's concerns only: the lake fetch with the business date, the augmenters, row rules, Sutra
 * matching and layout inference, the layout and fingerprint caches, the profile's links within the budget, provenance,
 * freshness, live and timings, and live rebuilds. Compile and bind are Rachana Core's {@link ViewBuilder} (one request per
 * view, screen or title; panels bound on the bind pool through {@link BindRunner}): there is no second copy of the binding loop.
 *
 * <p>Field masks: every method that serves a caller takes the caller's redaction ({@code redact}, from the server's
 * entitlements). The Sutra and the layout are chosen from the document as stored (its shape, not its values); every
 * value is bound from the document and the linked documents as the caller may see them, so a masked field reads
 * {@link DataNode#MASK} wherever the view shows it or a value derived from it (strip, title, tables and their totals,
 * keys, links, panel records, live patches): Core masks the document and the linked ones with the caller's {@link ViewerContext}.
 * The overloads without {@code redact} mask nothing.
 * Thread-safe.
 */
public final class ViewPipeline implements com.ash.drishtiplatform.framework.common.LiveSettings {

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
    /** What is built on the compiler (the binder, the screen's wiring, Core's view builder), built again when the instance changes. */
    private final java.util.function.Supplier<Bound> bound;
    /** The table layer's reads, set once at start and handed to every wiring built. */
    private volatile com.ash.drishtiplatform.rachana.wire.TableRows tableRows;
    private final Formats formats;
    private final Mnemonics mnemonics;
    private final ExecutorService bindPool;
    private final Cache<LayoutKey, EffectiveLayout> layouts;
    private final Cache<GenKey, Fingerprint> fingerprints;
    private final BusinessDates dates;
    private final com.ash.drishtiplatform.framework.engine.rachana.DrishtiTables tables;

    /** The zone business dates and "known at" times are read in (what the console's top bar shows times in). */
    public java.time.ZoneId businessZone() {
        return dates.zone();
    }

    public ViewPipeline(SourceRouter router, SutraMatcher matcher, SutraRegistry registry, LayoutMerger merger,
            ShapeFingerprinter fingerprinter, ReferenceCatalog catalog, GraphProperties graph,
            java.util.function.Function<com.ash.drishtiplatform.rachana.el.ElCompiler, Binder> binders, LiveCompiler el,
            Formats formats, Mnemonics mnemonics, ExecutorService bindPool, EngineProperties props, BusinessDates dates) {
        this.router = router;
        this.dates = dates;
        this.tables = new com.ash.drishtiplatform.framework.engine.rachana.DrishtiTables(router);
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
        com.ash.drishtiplatform.framework.engine.rachana.DrishtiDays days = new com.ash.drishtiplatform.framework.engine.rachana.DrishtiDays(dates);
        this.bound = el.follow(c -> {
            Binder binder = binders.apply(c);
            ScreenWire wire = new ScreenWire(tables, binder, c, router.fetchTimeout(),
                    (e, at) -> Hosted.entity(augmented(Hosted.doc(e), Hosted.asOf(at))));
            com.ash.drishtiplatform.rachana.wire.TableRows rows = tableRows;
            if (rows != null) {
                wire.tables(rows);
            }
            // compile and bind are Core's (Rachana ViewBuilder), over this host's wiring, with the panels bound on the bind pool
            return new Bound(binder, wire, new ViewBuilder(c, formats, binder, tables, days, graph.linkBudget(), wire)
                    .withBinds(BindRunner.on(bindPool)));
        });
        this.layouts = Caffeine.newBuilder().maximumSize(props.layoutCacheSize()).recordStats().build();
        this.fingerprints = Caffeine.newBuilder().maximumSize(props.fingerprintCacheSize()).build();
        registry.onChange(changed -> layouts.invalidateAll());
    }

    /** The table layer's reads for panels whose source is a virtual table (docs/architecture/ARCHITECTURE.md V13); the server sets it once at start. */
    public void tables(com.ash.drishtiplatform.rachana.wire.TableRows rows) {
        tableRows = rows;
        wire().tables(rows);
    }

    /** What is built on one compiler: the binder, the screen's wiring and Core's view builder over both. */
    private record Bound(Binder binder, ScreenWire wire, ViewBuilder views) {}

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
        EntityDocument doc = fetch(ref, asOf, who);
        return assemble(doc, t0, System.nanoTime(), Optional.of(sutra), false, asOf, who).view();
    }

    /** A view with the control values of the request ({@code ctl.leg=L2}); see {@link ControlValues}. */
    public ViewModel view(EntityRef ref, AsOf asOf, ViewerContext who, ControlValues values) {
        long t0 = System.nanoTime();
        EntityDocument doc = fetch(ref, asOf, who);
        return assemble(doc, t0, System.nanoTime(), matcher.match(doc.ref().kind(), doc.data()), true, asOf, who, values).view();
    }

    /**
     * A view drawn with a Sutra of the entity's kind the reader names ({@code /v/portfolio-trades/BOOK-1?sutra=book-desk}) instead of the
     * matched one; empty {@code chosen} is the matched one. The layout is cached as for a matched Sutra.
     */
    public ViewModel view(EntityRef ref, AsOf asOf, ViewerContext who, ControlValues values,
            Optional<Sutra> chosen) {
        long t0 = System.nanoTime();
        EntityDocument doc = fetch(ref, asOf, who);
        return assemble(doc, t0, System.nanoTime(), chosen.isPresent() ? chosen : matcher.match(doc.ref().kind(), doc.data()), true, asOf,
                who, values).view();
    }

    /** A stored entity with an unsaved Sutra and the control values of the request. */
    public ViewModel preview(Sutra sutra, EntityRef ref, AsOf asOf, ViewerContext who,
            ControlValues values) {
        long t0 = System.nanoTime();
        EntityDocument doc = fetch(ref, asOf, who);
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
        EntityDocument doc = fetch(ref, asOf, who);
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
        seen(doc, who);
        return assemble(doc, t0, t0, matcher.match(doc.ref().kind(), doc.data()), true, asOf, who);
    }


    /**
     * The rows of one table or ladder of {@code ref}'s view, as raw values of its pivot's fields (Pivot (the pivot screen)): the same
     * document, Sutra and business date as the view, every row up to {@code drishti.pivot.max-records}.
     *
     * @throws DrishtiException {@code DRS-1001} when the view has no such panel or the panel offers no pivot
     */
    public com.ash.drishtiplatform.rachana.bind.PivotBinder.Records records(EntityRef ref, AsOf asOf, String panelId) {
        return records(ref, asOf, panelId, UnaryOperator.identity());
    }

    /** A panel's rows as the caller may see them: masked fields read {@link DataNode#MASK}. */
    public com.ash.drishtiplatform.rachana.bind.PivotBinder.Records records(EntityRef ref, AsOf asOf, String panelId, UnaryOperator<DataNode> redact) {
        return records(ref, asOf, panelId, ViewerContext.of(redact, ANY));
    }

    /**
     * A panel's rows for a caller who may open only the kinds {@code mayOpen} accepts.
     *
     * @throws DrishtiException {@code DRS-5002} when the panel's source is of a kind the caller may not open
     */
    public com.ash.drishtiplatform.rachana.bind.PivotBinder.Records records(EntityRef ref, AsOf asOf, String panelId, ViewerContext who) {
        UnaryOperator<DataNode> redact = who.redact();
        Predicate<String> mayOpen = who.mayOpen();
        EntityDocument doc = fetch(ref, asOf, who);
        Optional<Sutra> sutra = matcher.match(ref.kind(), doc.data());
        Fingerprint fp = fingerprint(doc);
        EffectiveLayout layout = layout(doc, sutra, fp);
        Panel panel = layout.sutra().panels().stream().filter(p -> p.id().equals(panelId) && p.pivot().isPresent()).findFirst()
                .orElseThrow(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the view of " + ref.id() + " has no panel '" + panelId
                        + "' that offers a pivot"));
        EntityDocument seen = seen(doc, redact);
        EvalContext eval = EvalContext.of(seen.data(), formats);
        Map<com.ash.drishtiplatform.rachana.bind.EntityRef, com.ash.drishtiplatform.rachana.bind.Entity> linked = new LinkedHashMap<>();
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

    /**
     * {@code chosen}: a Sutra of the kind the reader asked for by name ({@code ?sutra=}), else the matched one. The screen is Core's
     * ({@code ViewBuilder.screen}), with the events fired so far checked against its wiring.
     */
    private ScreenWire.Screen screen(EntityRef ref, AsOf asOf, ViewerContext who, ControlValues values,
            Optional<Sutra> chosen, List<ScreenWire.Selection> fired) {
        EntityDocument doc = fetch(ref, asOf, who);
        Optional<Sutra> sutra = chosen.isPresent() ? chosen : matcher.match(ref.kind(), doc.data());
        Fingerprint fp = fingerprint(doc);
        EffectiveLayout layout = layout(doc, sutra, fp);
        EntityDocument seen = seen(doc, who.redact());
        ScreenWire.Screen s = bound.get().views().screen(request(doc, seen, fp, layout, asOf, who, values, List.of()));
        Map<String, Map<String, ScreenWire.Selection>> byPanel = new LinkedHashMap<>();
        for (ScreenWire.Selection f : fired) {
            var n = s.nodes().get(f.panel());
            if (n == null || n.panel().wiring().emit(f.event()).isEmpty()) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "this screen has no panel '" + f.panel() + "' emitting '" + f.event() + "'");
            }
            byPanel.computeIfAbsent(f.panel(), k -> new LinkedHashMap<>()).put(f.event(), f);
        }
        return new ScreenWire.Screen(s.sutra(), s.nodes(), s.ctx(), s.rawEval(), s.asOf(), s.viewer(), byPanel, s.cache());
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
        Optional<Sutra> sutra = matcher.match(doc.ref().kind(), doc.data());
        Sutra s = layout(doc, sutra, fingerprint(doc)).sutra();
        Sutra titleOnly = new Sutra(s.name(), s.version(), s.domain(), s.match(), s.title(), List.of(), List.of(), Map.of(), s.location(), s.description(),
                List.of(), null, null, com.ash.drishtiplatform.framework.rachana.SutraCopies.extensions(s));     // Core binds the title alone: no panel, strip, key or control is read
        ViewerContext who = ViewerContext.of(redact, ANY);
        return bound.get().views().build(new ViewBuilder.Request(Hosted.entity(doc), titleOnly, null, Hosted.asOf(read(AsOf.LATEST)), who,
                ControlValues.NONE, null)).title();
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
        Predicate<String> mayOpen = who.mayOpen();
        EntityRef ref = doc.ref();
        boolean current = dates.isCurrent(asOf);
        Fingerprint fp = fingerprint(doc);
        EffectiveLayout layout = cached ? layout(doc, sutra, fp) : merger.merge(sutra, doc.data(), ref.kind());
        long tLayout = System.nanoTime();

        // the linked entities, fetched here within the link budget (what is late is pending, a kind the reader may not open is refused):
        // the profile's links, and the panels' sources the document itself names; Core fetches any other source a panel names
        EntityDocument seen = seen(doc, who.redact());
        List<LinkRef> links = catalog.discover(seen.data(), ref);
        Set<EntityRef> wanted = new LinkedHashSet<>();
        Set<EntityRef> denied = new LinkedHashSet<>();
        links.forEach(l -> {
            if (mayOpen.test(l.target().kind())) {
                wanted.add(l.target());
            }
        });
        Map<String, com.ash.drishtiplatform.rachana.bind.EntityRef> sources = new LinkedHashMap<>();
        EvalContext named = EvalContext.of(seen.data(), formats).withToday(today(doc, asOf));
        for (Panel p : layout.sutra().panels()) {
            if (p.kind().readsData() && values.builds(p.id())) {
                source(p, named).ifPresent(src -> {
                    sources.put(p.id(), src);
                    if (mayOpen.test(src.kind())) {
                        wanted.add(Hosted.ref(src));
                    } else {
                        denied.add(Hosted.ref(src));     // never fetched: the panel says "no access" and holds none of its values
                    }
                });
            }
        }
        denied.removeAll(wanted);
        Set<EntityRef> missing = java.util.concurrent.ConcurrentHashMap.newKeySet();
        Map<EntityRef, EntityDocument> fetched = wanted.isEmpty() ? Map.of()
                : router.fetchAll(wanted, graph.linkBudget(), read(asOf), new SourceFailures(), missing);
        Map<com.ash.drishtiplatform.rachana.bind.EntityRef, com.ash.drishtiplatform.rachana.bind.Entity> linked = new LinkedHashMap<>();
        fetched.forEach((r, d) -> linked.put(Hosted.ref(r), Hosted.entity(d)));     // as stored: Core masks them for the reader
        Set<com.ash.drishtiplatform.rachana.bind.EntityRef> pending = new LinkedHashSet<>();
        for (EntityRef r : wanted) {
            if (!fetched.containsKey(r) && !missing.contains(r)) {     // held by no source: not waiting, simply not found
                pending.add(Hosted.ref(r));
            }
        }
        Set<com.ash.drishtiplatform.rachana.bind.EntityRef> refused = new LinkedHashSet<>();
        denied.forEach(r -> refused.add(Hosted.ref(r)));
        long tLinks = System.nanoTime();

        ViewModel core = bound.get().views().build(request(doc, seen, fp, layout, asOf, who, values, links).withLinked(linked, pending, refused));
        Map<String, Panel> byId = new LinkedHashMap<>();
        layout.sutra().panels().forEach(p -> byId.putIfAbsent(p.id(), p));
        List<PanelView> panels = new ArrayList<>(core.panels().size());
        for (PanelView v : core.panels()) {
            Panel p = v == null ? null : byId.get(v.id());
            panels.add(DrishtiBinder.edge(p == null || ScreenWire.wired(p) ? v : linkedSource(p, sources.get(p.id()), linked, v)));
        }
        long tBind = System.nanoTime();

        Map<String, Double> timings = new LinkedHashMap<>();
        timings.put("fetch", ms(tFetched - t0));
        timings.put("layout", ms(tLayout - tFetched));
        timings.put("links", ms(tLinks - tLayout));
        timings.put("bind", ms(tBind - tLinks));
        timings.put("total", ms(tBind - t0));
        var pv = doc.provenance();
        var fresh = router.freshness(ref.kind(), pv.source());
        Sutra s = layout.sutra();
        // what the caller's masks hid: counted on the built view, only when a mask changed the document at all
        com.ash.drishtiplatform.rachana.view.MaskCount.Result hidden = seen == doc ? new com.ash.drishtiplatform.rachana.view.MaskCount.Result(0, List.of())
                : com.ash.drishtiplatform.rachana.view.MaskCount.of(core.title(), core.strip(), panels);
        ViewModel.Provenance provenance = new ViewModel.Provenance(layout.label(), fp.shortForm(), pv.source(), pv.generation(),
                pv.fetchedAt().toString(), (pv.live() || router.pushes(ref)) && current,   // a ticks-only stream makes a stored entity live
                pv.businessDate() == null ? null : pv.businessDate().toString(),
                fresh.lastUpdate() == null ? null : fresh.lastUpdate().toString(),
                fresh.staleAfter() == null ? null : fresh.staleAfter().toString(), fresh.stale() && current,
                s.version() > 0 ? s.name() : null, hidden.count(), hidden.panels());
        if (doc.data().get("partial").asBoolean()) {               // some of what makes the document did not answer: the page says so
            List<String> what = new ArrayList<>();
            DataNode m = doc.data().get("missing");
            for (int i = 0; i < m.size(); i++) {
                what.add(m.get(i).asText());
            }
            provenance = provenance.withPartial(what);
        }
        ViewModel view = new ViewModel(new ViewModel.Ref(ref.kind(), ref.id()), mnemonics.codeFor(ref.kind()), core.title(), core.strip(), panels,
                core.keys(), provenance, timings, core.controls(), core.selects(), core.layout(), core.contract(), core.phone(), core.datasets(),
                core.state(), core.maskReasons(), core.asOf(), core.historical(), core.args(), core.page(), core.overlays(), core.pageState(), core.submit());
        return new Built(view, doc, seen, sutra, layout, current,
                new LinkCounts(linked.size(), pending.size(), refused.size(), graph.linkBudget().toMillis()));
    }

    /**
     * The one request every view, screen and title of this pipeline hands Core's {@code ViewBuilder}: the document as stored (Core masks it
     * with the reader's {@link ViewerContext}), the Sutra of the layout, the business date read, the reader, the control values and the
     * host's object (the document as the reader sees it, its shape and its profile links).
     */
    private ViewBuilder.Request request(EntityDocument doc, EntityDocument seen, Fingerprint fp, EffectiveLayout layout, AsOf asOf, ViewerContext who,
            ControlValues values, List<LinkRef> links) {
        AsOf read = read(asOf);
        boolean earlier = read.knownAt() != null || !dates.isCurrent(asOf);     // an earlier point of the history: no action, form or live is offered
        ViewBuilder.Request.Reading reading = !earlier ? null     // none when it reads now: the view then speaks no newer contract than it needs
                : new ViewBuilder.Request.Reading(read.knownAt() == null ? null : read.knownAt().toString(), true);
        PageAsk ask = who.ask();
        ViewBuilder.Request r = new ViewBuilder.Request(Hosted.entity(doc), layout.sutra(), layout(layout),
                Hosted.asOf(new AsOf(today(doc, asOf), read.knownAt(), read.live())), who, values, new DrishtiBinder.Host(seen, fp, links), null,
                reading, null, ask.args());
        return HostAnswers.request(r, new HostAnswers.Asked(ask.asked().chrome(), ask.asked().overlay(), Branding.name(null)));
    }

    /** The business date read: the one asked, or the current one. */
    private AsOf read(AsOf asOf) {
        return asOf.businessDate() == null ? dates.resolve(asOf) : asOf;
    }

    /** A view's {@code today()}: the business date of the document, else the one asked, else the current one. */
    private java.time.LocalDate today(EntityDocument doc, AsOf asOf) {
        return doc.provenance() != null && doc.provenance().businessDate() != null ? doc.provenance().businessDate()
                : asOf.businessDate() != null ? asOf.businessDate() : dates.current();
    }

    /** The entity a panel's {@code source} names from the document alone; empty when it names none or needs more (a control, a state). */
    private Optional<com.ash.drishtiplatform.rachana.bind.EntityRef> source(Panel p, EvalContext eval) {
        try {
            return binder().chartSource(p, eval);
        } catch (RuntimeException | StackOverflowError e) {
            return Optional.empty();
        }
    }

    /** A document's shape, cached per generation, business date and partition. */
    private Fingerprint fingerprint(EntityDocument doc) {
        return fingerprints.get(new GenKey(doc.ref(), doc.provenance().generation(), doc.provenance().businessDate(), router.partition()),
                k -> fingerprinter.fingerprint(doc.data()));
    }

    /** The effective layout of a document of shape {@code fp} with {@code sutra} (or inferred), cached per Sutra identity, kind and shape. */
    private EffectiveLayout layout(EntityDocument doc, Optional<Sutra> sutra, Fingerprint fp) {
        String kind = doc.ref().kind();
        return layouts.get(new LayoutKey(sutra.<Object>map(SutraIdentity::new).orElse("-"), kind, fp, merger.sectionIds(kind)),
                k -> merger.merge(sutra, doc.data(), kind));
    }

    /**
     * A panel that reads a linked entity ({@code source: "link($.QUOTE_ID, 'quote')"}) with that entity's own provenance (RACHANA_REFERENCE.md
     * 9): the connector that answered it, when, and how fresh that connector is; the panel as it was when it names none.
     */
    private PanelView linkedSource(Panel p, com.ash.drishtiplatform.rachana.bind.EntityRef ref,
            Map<com.ash.drishtiplatform.rachana.bind.EntityRef, com.ash.drishtiplatform.rachana.bind.Entity> linked, PanelView v) {
        if (v == null || v.denied() != null || ref == null || !(p.options().get("source") instanceof String)) {
            return v;
        }
        com.ash.drishtiplatform.rachana.bind.Entity d = linked.get(ref);
        return v.withProvenance(ScreenWire.provenance(tables, ref.kind(), d == null ? null : d.origin()));
    }

    /** An effective layout as the binder reads it (its label, whether inferred, why inference added what it did). */
    private static com.ash.drishtiplatform.rachana.bind.Layout layout(EffectiveLayout l) {
        return new com.ash.drishtiplatform.rachana.bind.Layout(l.label(), l.inferred(), l.explanations());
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
            throw notFound(doc.ref());
        }
        return doc;
    }

    /**
     * The document under the viewer's row rules, as {@link #fetch(EntityRef, AsOf)}. A viewer a rule limits reads the same words for a record that is
     * not there as for one they may not see.
     */
    private EntityDocument fetch(EntityRef ref, AsOf asOf, ViewerContext who) {
        return seen(augmented(document(ref, asOf, who), asOf), who);
    }

    /** The stored document of {@code ref} when the viewer's row rules let them see it; else as if there were none. */
    public EntityDocument document(EntityRef ref, AsOf asOf, ViewerContext who) {
        try {
            return seen(stored(ref, asOf), who);
        } catch (DrishtiException e) {
            if (e.errorCode() == ErrorCode.ENTITY_NOT_FOUND && who != null && who.limits().test(ref.kind())) {
                throw notFound(ref);
            }
            throw e;
        }
    }

    private static DrishtiException notFound(EntityRef ref) {
        return new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no " + ref.kind() + " " + ref.id());
    }

    /** The document as views show it: the stored one, with what the augmenters of its kind add for the caller. */
    private EntityDocument fetch(EntityRef ref, AsOf asOf) {
        return augmented(stored(ref, asOf), asOf);
    }

    /** {@code doc} with what the augmenters of its kind add (also a Sutra Next panel's entity sourced by id: ScreenWire). */
    private EntityDocument augmented(EntityDocument doc, AsOf asOf) {
        for (ViewAugmenter a : com.ash.drishtiplatform.api.extension.Extensions.with(augmenters.get(), ViewAugmenter.class)) {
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

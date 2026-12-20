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
package com.ash.drishtiplatform.framework.server.tables;

import com.ash.drishtiplatform.framework.server.sources.DeclaredScans;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.server.data.DataSelection;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.edition.EditionCommands;
import com.ash.drishtiplatform.framework.engine.ViewerContext;
import com.ash.drishtiplatform.framework.tables.Problem;
import com.ash.drishtiplatform.framework.tables.TableCodes;
import com.ash.drishtiplatform.framework.tables.answer.ModelAnswers;
import com.ash.drishtiplatform.framework.tables.catalog.Catalogue;
import com.ash.drishtiplatform.framework.tables.catalog.ItemStore;
import com.ash.drishtiplatform.framework.tables.catalog.PersonalTables;
import com.ash.drishtiplatform.framework.tables.def.TableDef;
import com.ash.drishtiplatform.framework.tables.preview.Preview;
import com.ash.drishtiplatform.framework.tables.read.SourceRows;
import com.ash.drishtiplatform.framework.tables.read.TableReads;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The server's virtual tables (docs/architecture/ARCHITECTURE.md section 10; rupaka/TABLES_AND_MODELS.md section 7a): the catalogue of the tables kind of the one resolution,
 * read again when a file under it changes, and a read per request for one person ({@link #reads}) whose source is the kind read through its
 * connector as the Data view reads it ({@link DataViewService#walk}): the person's entitlement to the kind, the edition's kinds, and their
 * masks on every document. Nothing here calls a SQL engine: consumers stage the rows through their own executor (the pivot's), V14.
 *
 * <p>A table named like a stored table (a kind or a lake table the Data view lists) is refused at load and never read (V12).
 *
 * <p><b>Per viewer ({@link TableScope}).</b> Every lookup is asked for one person: their catalogue is the shared one plus their own personal
 * tables ({@code personal:<name>}, from {@link PersonalTables}), so one person's personal table is never listed, read, versioned or kept for
 * another. Every key under which this service, or a consumer of its {@link #version}, keeps something carries the scope's {@link TableScope#key()}.
 */
public final class TablesService {

    private static final Logger LOG = LoggerFactory.getLogger(TablesService.class);

    private final Path root;
    private volatile Path site;
    /** The table and model files by label ({@code <domain>/<name>.table.yaml}): the one resolution's {@code tables}; null: the folders {@link #layers}. */
    private volatile java.util.function.Supplier<Map<String, Path>> resolved;
    /** Whether a domain folder of the tables is read (false for an off module's: {@link #domains}). */
    private volatile java.util.function.Predicate<String> domainOn = d -> true;
    private final DataViewService data;
    private final com.ash.drishtiplatform.framework.engine.source.SourceRouter router;
    private final EditionCommands edition;
    private final java.util.function.BooleanSupplier enforce;
    private final long maxRows;
    private final long scanWarnRows;
    private final Clock clock;
    private volatile ItemStore items = ItemStore.NONE;
    private volatile PersonalTables personal = PersonalTables.NONE;
    private volatile DeclaredScans scans = DeclaredScans.NONE;
    /**
     * The viewers' catalogues (the shared one plus each person's personal tables), by the shared catalogue's stamp, the viewer's scope key and their
     * personal tables' stamp: an entry is one person's and is never served to another. Bounded; a changed stamp is a new entry.
     */
    private final com.github.benmanes.caffeine.cache.Cache<String, Catalogue> viewerCatalogues = com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
            .maximumSize(512).expireAfterAccess(java.time.Duration.ofMinutes(10)).build();
    private volatile Loaded loaded = new Loaded("", Catalogue.of(List.of(), List.of()), List.of(), Set.of());

    /** The catalogue as last read, with the stamp of the files it was read from and the names refused. */
    private record Loaded(String stamp, Catalogue catalogue, List<Problem> problems, Set<String> refused) {}

    /** Reads a domain folder only while its domain's module is on (docs/architecture/KERNEL_AND_MODULES.md section 8). */
    public TablesService domains(java.util.function.Predicate<String> on) {
        this.domainOn = on == null ? d -> true : on;
        return this;
    }

    public TablesService(Path root, DataViewService data, com.ash.drishtiplatform.framework.engine.source.SourceRouter router,
            EditionCommands edition, java.util.function.BooleanSupplier enforce, long maxRows, long scanWarnRows, Clock clock) {
        this.root = root;
        this.data = data;
        this.router = router;
        this.edition = edition;
        this.enforce = enforce;
        this.maxRows = maxRows;
        this.scanWarnRows = scanWarnRows;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /**
     * The stored tables and models (BI's item store: what the editors publish, docs/architecture/ARCHITECTURE.md §28 Q16) beside the files: the pivot, Sutras,
     * Flight and BI then read one catalogue. Set once at start.
     */
    public void itemStore(ItemStore store) {
        this.items = store == null ? ItemStore.NONE : store;
    }

    /** Where personal tables come from (the declared-entry store); {@link PersonalTables#NONE} until one is set. Set once at start. */
    public void personalTables(PersonalTables tables) {
        this.personal = tables == null ? PersonalTables.NONE : tables;
        viewerCatalogues.invalidateAll();
    }

    /** The columnar read branch of declared tables ({@link DeclaredScans}); {@link DeclaredScans#NONE} until one is set. Set once at start. */
    public void declaredScans(DeclaredScans s) {
        this.scans = s == null ? DeclaredScans.NONE : s;
    }

    /**
     * The scan of a declared table in {@code who}'s catalogue (their own {@code personal:<name>}), for the query engine to read in place; empty for any
     * other table (a table over a kind, a hand-written {@code from: {lake: ...}}: the entry, never the definition, says where the files are). The
     * root's permission is checked again with {@code access}, the reader's present permissions.
     */
    public java.util.Optional<DeclaredScans.Scan> scan(ViewerContext who, com.ash.drishtiplatform.framework.common.sources.SourceRoots.Access access, String table) {
        if (who == null || !who.named() || table == null) {
            return java.util.Optional.empty();
        }
        Catalogue c = catalogue(who);
        if (!c.personal(table) || c.table(table).isEmpty()) {
            return java.util.Optional.empty();
        }
        TableScope scope = c.scopeOf(table);
        if (!scope.isPersonal() || !scope.visibleTo(who.user())) {
            return java.util.Optional.empty();
        }
        return scans.scan(access, who.user(), scope, table);
    }

    /**
     * The <b>shared</b> catalogue, read again when a definition under the root or a stored one changed (added, edited, removed, published). It holds
     * no personal table: what a person sees is {@link #catalogue(ViewerContext)}.
     */
    public Catalogue catalogue() {
        return current().catalogue();
    }

    /** The catalogue as {@code who} sees it: the shared one plus their own personal tables (none for someone not signed in). */
    public Catalogue catalogue(ViewerContext who) {
        return catalogue(current(), who);
    }

    /** The scope of {@code who} reading {@code table}: their personal scope for a personal id, else shared. */
    public TableScope scope(ViewerContext who, String table) {
        return catalogue(who).scopeOf(table);
    }

    /** The viewer's scope: personal for a signed-in person (their tables may be in what they read), shared for no one. */
    static TableScope viewerScope(ViewerContext who) {
        return who != null && who.named() && who.user() != null && !who.user().isBlank() ? TableScope.personal(who.user()) : TableScope.SHARED;
    }

    private Catalogue catalogue(Loaded l, ViewerContext who) {
        TableScope scope = viewerScope(who);
        if (scope.isShared()) {
            return l.catalogue();
        }
        PersonalTables pt = personal;
        if (pt == PersonalTables.NONE) {
            return l.catalogue();                                               // no personal tables on this server: the shared catalogue is everyone's
        }
        String stamp;
        try {
            stamp = pt.stamp(scope.owner());
        } catch (RuntimeException e) {
            LOG.warn("personal tables of a viewer could not be read: {}", e.getMessage());
            return l.catalogue();
        }
        String key = l.stamp() + "|" + scope.key() + "|" + stamp;
        return viewerCatalogues.get(key, k -> {
            List<TableDef> mine;
            try {
                mine = pt.tables(scope.owner());
            } catch (RuntimeException e) {
                LOG.warn("personal tables of a viewer could not be read: {}", e.getMessage());
                mine = List.of();
            }
            return mine.isEmpty() ? l.catalogue() : l.catalogue().forViewer(scope, mine);
        });
    }

    /** What the last read of the catalogue found: each file's and definition's problems, and the name clashes. */
    public List<Problem> problems() {
        return current().problems();
    }

    /** The rows above which an unfiltered side of a join across connectors is warned about. */
    public long scanWarnRows() {
        return scanWarnRows;
    }

    /** The stored tables' names a virtual table may not take: every kind and lake table the Data view lists. */
    public Set<String> storedNames() {
        Set<String> out = new LinkedHashSet<>();
        for (DataViewService.Dataset d : data.datasets()) {
            out.add(d.kind());
            if (d.table() != null && !d.table().isBlank()) {
                out.add(d.table());
            }
        }
        return out;
    }

    /** A table a person may read, with the kind it is rooted in (the Data view's dataset behind it). */
    public record Visible(TableDef def, String kind) {}

    /** The tables {@code who} may read, in the catalogue's order: a table whose source they may not open, or the edition hides, is left out. */
    public List<Visible> visibleTables(ViewerContext who) {
        List<Visible> out = new ArrayList<>();
        Loaded l = current();
        Catalogue c = catalogue(l, who);
        for (TableDef t : c.tables()) {
            if (l.refused().contains(t.name())) {
                continue;
            }
            String kind = rootKind(c, t);
            if (kind != null && who.mayOpenKind(kind) && edition.kindShown(kind)) {
                out.add(new Visible(t, kind));
            }
        }
        return out;
    }

    /** The tables {@code p} may read: their names and titles, in the catalogue's order (a table whose source they may not open is left out). */
    public Map<String, String> visible(ViewerContext who) {
        Map<String, String> out = new java.util.LinkedHashMap<>();
        for (Visible v : visibleTables(who)) {
            Object title = v.def().about().get("title");
            out.put(v.def().name(), title == null ? v.def().name() : String.valueOf(title));
        }
        if (scans != DeclaredScans.NONE && who != null && who.named()) {        // the person's own declared tables, read in place (k4)
            Catalogue c = catalogue(who);
            for (TableDef t : c.tables()) {
                if (c.personal(t.name()) && t.from() != null && t.from().form() == TableDef.Source.Form.LAKE && !out.containsKey(t.name())) {
                    Object title = t.about().get("title");
                    out.put(t.name(), title == null ? t.name() : String.valueOf(title));
                }
            }
        }
        return out;
    }

    /** The reads of one request for {@code p}: one per pivot view, Sutra page or Flight call, so a source is read once per date (V7). */
    public TableReads reads(ViewerContext who) {
        Loaded l = current();
        TableReads r = new TableReads(catalogue(l, who), new KindRows(who, true), null, maxRows, clock);
        return enforce.getAsBoolean() ? r : r.rulesOff();
    }

    /**
     * The site's own tables and models folder (production: under the site folder, the only place Admin writes; the release's {@link #root()} is
     * shipped content and never written). Read after the release's; null or the same folder: one layer.
     */
    public TablesService site(Path siteTables) {
        this.site = siteTables == null || siteTables.toAbsolutePath().normalize().equals(root) ? null : siteTables.toAbsolutePath().normalize();
        return this;
    }

    /** The site's table folder where it is a separate one, else {@link #root()}: where an uploaded or authored file is written. */
    public Path writeRoot() {
        return site == null ? root : site;
    }

    /**
     * Reads the table and model files through the one resolution ({@link com.ash.drishtiplatform.framework.packs.PackPaths#scan}, kind
     * {@code tables}: the site's, the modules' that are on, the kernel's) instead of the folders {@link #root()} and the site's.
     */
    public TablesService resolved(java.util.function.Supplier<List<com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Located>> scan) {
        this.resolved = () -> {
            Map<String, Path> out = new java.util.LinkedHashMap<>();
            scan.get().forEach(l -> out.put(l.rel(), l.path()));
            return out;
        };
        return this;
    }

    /** The file of a catalogue entry's source ({@code <domain>/<name>.table.yaml}) as the catalogue read it, or null. */
    public Path fileOf(String source) {
        var r = resolved;
        if (r != null) {
            return r.get().get(source);
        }
        Path f = writeRoot().resolve(source).normalize();
        return Files.isRegularFile(f) ? f : root.resolve(source).normalize();
    }

    private List<Path> layers() {
        Path s = site;
        return s == null ? java.util.Collections.singletonList(root) : java.util.Arrays.asList(root, s);
    }

    /** The definitions' folder (the tables kind of the one resolution). */
    public Path root() {
        return root;
    }

    /** The source as {@code who} may see it: each kind through its connector, their entitlement, the edition's kinds and their masks. */
    public SourceRows source(ViewerContext who) {
        return new KindRows(who, false);
    }

    /**
     * Reads over another catalogue through {@code source}: the editors' preview of a draft (the catalogue with the draft in it), for one
     * request only. Rules apply as in {@link #reads}.
     */
    public TableReads readsOver(Catalogue over, SourceRows source) {
        TableReads r = new TableReads(over, source, null, maxRows, clock);
        return enforce.getAsBoolean() ? r : r.rulesOff();
    }

    /**
     * The version of what a read of {@code table} for {@code p} on {@code date} would give, without reading it: the catalogue's files, the
     * table, the business date, the source kind's data version, and who reads (user, roles, attributes, raw, rules on or off). Null when it
     * cannot be known without reading (a source that keeps no data version, a source that is not a kind): the caller then reads. Two reads
     * with one version give the same rows, so a consumer may keep what it staged (the pivot's per-view cache).
     */
    public String version(ViewerContext who, String table, String date) {
        Loaded l = current();
        String name = table;
        Catalogue c = catalogue(l, who);
        TableDef t = c.table(name).orElse(null);
        String kind = t == null || l.refused().contains(name) || router == null ? null : rootKind(c, t);
        if (kind == null) {
            return null;
        }
        LocalDate day;
        try {
            day = reads(who).day(name, date);
        } catch (ModelAnswers.Refused e) {
            return null;
        }
        java.util.Optional<String> dv;
        try {
            dv = router.dataVersion(kind, data.dataset(kind).dated() ? com.ash.drishtiplatform.api.AsOf.of(day) : com.ash.drishtiplatform.api.AsOf.LATEST);
        } catch (RuntimeException e) {
            return null;
        }
        if (dv.isEmpty()) {
            return null;
        }
        if (!who.named()) {
            return null;
        }
        // the scope first: a personal table's version is its owner's alone, and names their definitions' stamp (an edit is a new version)
        TableScope scope = c.scopeOf(name);
        String mine = scope.isPersonal() ? "|" + personal.stamp(scope.owner()) : "";
        return scope.key() + mine + "|" + l.stamp() + "|" + name + "|" + day + "|" + dv.get() + "|" + who.user() + "|" + new java.util.TreeSet<>(who.roles()) + "|"
                + who.attributes() + "|" + who.raw() + "|" + enforce.getAsBoolean();
    }

    /** Reads {@code table} for {@code p} through {@code reads}; the layer's refusals become the server's codes. */
    public TableReads.Read read(TableReads reads, ViewerContext who, String table, String date, Instant knownAt, String where) {
        Loaded l = current();
        String name = table;
        if (l.catalogue().retiredTo(table) != null) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no table '" + table + "'" + l.catalogue().retiredNote(table));
        }
        if (com.ash.drishtiplatform.framework.tables.def.TableName.reserved(name) && !reads.catalogue().personal(name)) {
            // a personal id resolves in the reader's own catalogue only: someone else's personal table is unknown to them, never refused by name
            throw new DrishtiException(ErrorCode.TABLE_NOT_FOUND, "no table '" + name + "'");
        }
        if (reads.catalogue().scope().isPersonal() && !reads.catalogue().scope().visibleTo(who.user())) {
            throw new DrishtiException(ErrorCode.TABLE_READ, "these reads were made for another person: ask for your own (TablesService.reads)");
        }
        if (l.refused().contains(name)) {
            throw new DrishtiException(ErrorCode.TABLE_NAME_CLASH, name + " is a stored table's name: the virtual table is not served (choose another"
                    + " <domain>.<name>)");
        }
        try {
            if (!who.named()) {
                throw new DrishtiException(ErrorCode.TABLE_READ, name + " is read only for a signed-in person: its rules are theirs");
            }
            return reads.read(name, date, knownAt, reader(who), where);
        } catch (ModelAnswers.Refused e) {
            throw refused(e);
        }
    }

    /** What a table's row rules know of the viewer. */
    static ModelAnswers.Reader reader(ViewerContext who) {
        return new ModelAnswers.Reader(who.roles(), who.attributes(), who.raw());
    }

    /** A refusal of the layer as the server's error: its code kept. */
    public static DrishtiException refused(ModelAnswers.Refused e) {
        ErrorCode code = switch (e.code()) {
            case TableCodes.REFERENCE -> ErrorCode.TABLE_NOT_FOUND;
            case TableCodes.NAME_CLASH -> ErrorCode.TABLE_NAME_CLASH;
            default -> ErrorCode.TABLE_READ;
        };
        return new DrishtiException(code, e.getMessage());
    }

    /** The kind a table is rooted in (through tables over tables), or null for a source that is not a kind. */
    static String rootKind(Catalogue c, TableDef t) {
        TableDef at = t;
        for (int depth = 0; at != null && depth < 10; depth++) {
            if (at.from() == null) {
                return null;
            }
            if (at.from().form() == TableDef.Source.Form.KIND) {
                return at.from().kind();
            }
            if (at.from().form() != TableDef.Source.Form.TABLE) {
                return null;
            }
            at = c.table(at.from().table()).orElse(null);
        }
        return null;
    }

    // ---- the catalogue ---------------------------------------------------------------------------------------------------------

    private Loaded current() {
        String stamp = stamp();
        Loaded l = loaded;
        if (stamp.equals(l.stamp())) {
            return l;
        }
        synchronized (this) {
            if (stamp.equals(loaded.stamp())) {
                return loaded;
            }
            Catalogue c;
            List<Problem> problems = new ArrayList<>();
            try {
                c = resolved != null ? Catalogue.load(resolved.get(), items, domainOn) : Catalogue.load(layers(), items, domainOn);
                problems.addAll(c.check());
            } catch (IOException | RuntimeException e) {
                LOG.warn("virtual tables under {} could not be read: {}", root, e.getMessage());
                c = Catalogue.of(List.of(), List.of());
            }
            Set<String> refused = new LinkedHashSet<>();
            for (Problem p : c.clashes(storedNames())) {
                problems.add(p);
                refused.add(p.message().substring(1, p.message().indexOf('\'', 1)));
            }
            problems.stream().filter(Problem::isError).forEach(p -> LOG.warn("virtual tables: {}", p.line()));
            loaded = new Loaded(stamp, c, List.copyOf(problems), Set.copyOf(refused));
            return loaded;
        }
    }

    /** The files' names, sizes and times, so an edit, an addition or a removal reads the catalogue again. */
    private String stamp() {
        StringBuilder b = new StringBuilder();
        try {
            for (ItemStore.StoredItem i : items.list()) {
                b.append(i.id()).append('@').append(i.version()).append(':').append(i.yaml().hashCode()).append(';');
            }
        } catch (RuntimeException e) {
            b.append("store-unreadable;");
        }
        boolean any = false;
        if (resolved != null) {
            try {
                for (Path f : resolved.get().values().stream().sorted().toList()) {
                    any = true;
                    b.append(f).append(':').append(Files.size(f)).append(':').append(Files.getLastModifiedTime(f).toMillis()).append(';');
                }
            } catch (IOException e) {
                return "unreadable";
            }
        }
        for (Path r : resolved != null ? List.<Path>of() : layers()) {
            if (r == null || !Files.isDirectory(r)) {
                continue;
            }
            any = true;
            try (Stream<Path> walk = Files.walk(r, 2)) {
                for (Path f : walk.filter(Files::isRegularFile).sorted().toList()) {
                    b.append(f).append(':').append(Files.size(f)).append(':').append(Files.getLastModifiedTime(f).toMillis()).append(';');
                }
            } catch (IOException e) {
                return "unreadable";
            }
        }
        if (!any) {
            return "none:" + Integer.toHexString(b.toString().hashCode());
        }
        return Integer.toHexString(b.toString().hashCode()) + ":" + b.length();
    }

    // ---- the source: a kind as the person may see it ------------------------------------------------------------------------

    /** A kind read through its connector for one person (their entitlement, the edition's kinds, their masks on every document). */
    final class KindRows implements SourceRows {
        private final ViewerContext who;
        private final boolean published;

        /** {@code published}: for the tables of the catalogue, whose own rules decide their rows; else for a text being written, which no one has reviewed. */
        KindRows(ViewerContext who, boolean published) {
            this.who = who;
            this.published = published;
        }

        private DataViewService.Dataset dataset(TableDef.Source s) {
            if (s.form() != TableDef.Source.Form.KIND) {
                throw new ModelAnswers.Refused(TableCodes.READ, s.form() == TableDef.Source.Form.LAKE
                        ? "a table over files (a declared table) is read in place by the query engine (pivot, BI, Flight), not row by row here; a shared table over a lake reads the kind its pack serves: write from: { kind: ... }"
                        : "a lake table is read through the kind its pack serves here: write from: { kind: ... }");
            }
            if (!(published ? who.mayOpenKind(s.kind()) : who.mayOpen().test(s.kind()))) {
                throw new ModelAnswers.Refused(TableCodes.READ, who.mayOpenKind(s.kind())
                        ? com.ash.drishtiplatform.framework.server.security.Entitlements.limitedWords(s.kind()) : "no access to " + s.kind());
            }
            edition.requireKind(s.kind());
            return data.dataset(s.kind());
        }

        @Override
        public List<LocalDate> dates(TableDef.Source s) {
            DataViewService.Dataset d = dataset(s);
            return d.dated() ? data.dates(d.kind()) : List.of();
        }

        @Override
        public void read(TableDef.Source s, LocalDate date, Instant knownAt, Predicate<Preview.Doc> sink) {
            DataViewService.Dataset d = dataset(s);
            List<String> out = new ArrayList<>();
            if (d.key() != null) {
                out.add(d.key());
            }
            out.add(DataViewService.DOCUMENT);
            java.util.function.UnaryOperator<DataNode> redactor = who.redact() == java.util.function.UnaryOperator.<DataNode>identity() ? null : who.redact();
            String day = date == null ? null : date.toString();
            try {
                data.walk(d, date, DataSelection.parse(List.of(), List.of()), out, redactor, false, 0, row -> {
                    Object id = d.key() == null ? null : row.get(d.key());
                    DataNode doc = DataNode.of(row.get(DataViewService.DOCUMENT));
                    return sink.test(new Preview.Doc(id == null ? null : String.valueOf(id), day, doc));
                });
            } catch (IOException e) {
                throw new DrishtiException(ErrorCode.SOURCE_FAILED, d.connector() + " could not read " + d.kind() + ": " + e.getMessage());
            }
        }

        @Override
        public long estimate(TableDef.Source s, LocalDate date) {
            return -1;
        }

        @Override
        public String connector(TableDef.Source s) {
            if (s.connector() != null) {
                return s.connector();
            }
            try {
                return s.form() == TableDef.Source.Form.KIND ? data.dataset(s.kind()).connector() : null;
            } catch (RuntimeException e) {
                return null;
            }
        }
    }
}

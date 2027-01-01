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
package com.ash.drishtiplatform.framework.tables.catalog;

import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.framework.tables.Problem;
import com.ash.drishtiplatform.framework.tables.TableCodes;
import com.ash.drishtiplatform.framework.tables.check.ExpressionChecker;
import com.ash.drishtiplatform.framework.tables.check.LayerExpressionChecker;
import com.ash.drishtiplatform.framework.tables.check.ModelChecks;
import com.ash.drishtiplatform.framework.tables.check.TableChecks;
import com.ash.drishtiplatform.framework.tables.def.ColumnDef;
import com.ash.drishtiplatform.framework.tables.def.ModelDef;
import com.ash.drishtiplatform.framework.tables.def.TableDef;
import com.ash.drishtiplatform.framework.tables.def.TableName;
import com.ash.drishtiplatform.rachana.el.Expr;
import com.ash.drishtiplatform.framework.tables.lang.Trees;
import com.ash.drishtiplatform.framework.tables.yaml.ModelYaml;
import com.ash.drishtiplatform.framework.tables.yaml.TableYaml;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The catalogue of the table layer: every table and model from {@code config/tables/<domain>/<name>.table.yaml} and {@code .model.yaml}
 * (planned in docs/architecture/ARCHITECTURE.md section 4, built here) and from the item store (Q16), by name (an old name is refused, naming the
 * current one), the checks of every definition and of the catalogue as a whole, and lineage (who uses a table). Immutable: a change is a
 * new catalogue ({@link #load}), swapped in whole by its holder.
 *
 * <p><b>Personal and shared tables ({@link TableScope}).</b> What {@link #load} reads is the <em>shared</em> catalogue: the governed
 * {@code <domain>.<name>} tables. The reserved id {@code personal:<name>} is refused there, as is a shared definition that reads a personal
 * table (it would read each viewer's own, so one shared definition would answer differently per person). A viewer's catalogue is
 * {@link #forViewer}: the shared one plus that viewer's personal tables, asked per viewer and never shared between two.
 */
public final class Catalogue {

    /** One definition and where it came from. */
    public record Entry(String kind, String name, String source, TableDef table, ModelDef model, List<Problem> readProblems) {
        public static final String TABLE = "table";
        public static final String MODEL = "model";
    }

    private final Map<String, Entry> tables = new LinkedHashMap<>();
    private final Map<String, Entry> models = new LinkedHashMap<>();
    private final List<Problem> problems = new ArrayList<>();
    /** The labels of files a module brings: their folder is the module's, not a domain ({@link #load(Map, ItemStore, java.util.function.Predicate, Set)}). */
    private final Set<String> moduleFiles = new HashSet<>();
    /** The names two definitions claimed (key: kind + name): refused, so neither is read and every reference to the name fails. */
    private final Map<String, List<String>> refusedTwice = new LinkedHashMap<>();
    /** Whose catalogue this is: {@link TableScope#SHARED} for the shared one, the viewer's personal scope for {@link #forViewer}. */
    private TableScope scope = TableScope.SHARED;

    private Catalogue() {}

    /**
     * The catalogue as {@code viewer} sees it: this shared catalogue plus the viewer's own personal tables ({@code personal:<name>}), which no
     * other viewer's catalogue holds. A personal table whose id is not {@code personal:<name>}, or that two of the viewer's definitions claim, is
     * refused with a problem. For the shared scope (no signed-in viewer) the shared catalogue itself.
     */
    public Catalogue forViewer(TableScope viewer, Collection<TableDef> personal) {
        if (viewer == null || viewer.isShared()) {
            return this;
        }
        if (scope.isPersonal()) {
            throw new IllegalStateException("a viewer's catalogue is made from the shared one, not from another viewer's");
        }
        Catalogue c = new Catalogue();
        c.scope = viewer;
        c.moduleFiles.addAll(moduleFiles);
        c.tables.putAll(tables);
        c.models.putAll(models);
        c.problems.addAll(problems);
        refusedTwice.forEach((k, v) -> c.refusedTwice.put(k, new ArrayList<>(v)));
        Map<String, Entry> mine = new LinkedHashMap<>();
        Set<String> twice = new HashSet<>();
        for (TableDef t : personal == null ? List.<TableDef>of() : personal) {
            if (t == null) {
                continue;
            }
            if (!TableName.isPersonal(t.name())) {
                c.problems.add(Problem.error(TableCodes.NAME, "table", "'" + t.name() + "' is not a personal table's id: personal:<name> (lower case,"
                        + " letters, digits and underscores)").in("personal"));
                continue;
            }
            if (mine.putIfAbsent(t.name(), new Entry(Entry.TABLE, t.name(), t.name(), t, null, List.of())) != null) {
                twice.add(t.name());
            }
        }
        for (Entry e : mine.values()) {
            if (twice.contains(e.name())) {
                c.problems.add(Problem.error(TableCodes.DUPLICATE, "table", "'" + e.name() + "' is declared twice; neither is read (keep one)").in(e.source()));
            } else {
                c.tables.put(e.name(), e);
            }
        }
        return c;
    }

    /** Whose catalogue this is: {@link TableScope#SHARED}, or the personal scope of the viewer it was made for ({@link #forViewer}). */
    public TableScope scope() {
        return scope;
    }

    /**
     * The scope of reading {@code table} through this catalogue: the viewer's personal scope for a personal id, else shared. A shared table never
     * reads a personal one (refused at load), so a read's scope is its table's.
     */
    public TableScope scopeOf(String table) {
        return TableName.reserved(TableName.Ref.parse(table).name()) && scope.isPersonal() ? scope : TableScope.SHARED;
    }

    /** True when {@code table} is one of this viewer's personal tables (never in the shared catalogue). */
    public boolean personal(String table) {
        String n = TableName.Ref.parse(table).name();
        return TableName.reserved(n) && tables.containsKey(n);
    }

    /**
     * Where a shared table reads a personal one ({@code personal:...} in its source, a table over it, a model, a lookup, an input or a lake named
     * {@code personal}), as the problem's field; empty when it reads none.
     */
    static List<String> personalReads(TableDef t) {
        List<String> out = new ArrayList<>();
        TableDef.Source f = t.from();
        if (f != null) {
            if (TableName.reserved(f.table())) {
                out.add("from.table");
            }
            if ("personal".equals(f.lake())) {
                out.add("from.lake");
            }
            if (f.model() != null && (TableName.reserved(f.model()) || TableName.reserved(f.model().replaceFirst("^table:", "")))) {
                out.add("from.model");
            }
            if (f.query() != null && f.query().contains(TableScope.PERSONAL_PREFIX)) {
                out.add("from.query");
            }
            if (String.valueOf(f.inputs()).contains(TableScope.PERSONAL_PREFIX)) {
                out.add("from.inputs");
            }
        }
        if (t.filter() != null && t.filter().contains(TableScope.PERSONAL_PREFIX)) {
            out.add("filter");
        }
        for (ColumnDef c : t.columns().values()) {
            if (c.expr() != null && c.expr().contains(TableScope.PERSONAL_PREFIX)) {        // a lookup (related) of a personal table, parsed or not
                out.add("columns." + c.name() + ".expr");
            }
        }
        return out;
    }

    /** The aliases of a shared model that read a personal table, as the problem's field. */
    static List<String> personalReads(ModelDef m) {
        return m.tables().values().stream().filter(u -> u.table() != null && TableName.reserved(u.table().name())).map(u -> "tables." + u.alias()).toList();
    }

    /** A catalogue of the given definitions, in order (the tests' and the migration's way in). */
    public static Catalogue of(Collection<TableDef> tableDefs, Collection<ModelDef> modelDefs) {
        return of(tableDefs, modelDefs, d -> "memory");
    }

    /** As {@link #of(Collection, Collection)}, each definition labelled ({@code bi/trading_risk_trades.table.yaml}) for its problems. */
    public static Catalogue of(Collection<TableDef> tableDefs, Collection<ModelDef> modelDefs, java.util.function.Function<Object, String> label) {
        Catalogue c = new Catalogue();
        tableDefs.forEach(t -> c.add(new Entry(Entry.TABLE, t.name(), label.apply(t), t, null, List.of())));
        modelDefs.forEach(m -> c.add(new Entry(Entry.MODEL, m.name(), label.apply(m), null, m, List.of())));
        return c;
    }

    /**
     * The table as its readers see it: a table over a table ({@code from: { table }}) has its base's columns, rules and keys, its own added
     * (an own column of the same name replaces the base's). A table over anything else is itself.
     */
    public Optional<TableDef> effective(TableName.Ref ref) {
        return table(ref).map(t -> effective(t, new java.util.HashSet<>()));
    }

    /** {@code seen}: the tables already on the way down; a table that comes back (a cycle, reported by {@link #check}) stops the walk, never a depth. */
    private TableDef effective(TableDef t, Set<String> seen) {
        if (t.from() == null || t.from().form() != TableDef.Source.Form.TABLE || !seen.add(t.name())) {
            return t;
        }
        Optional<TableDef> base = table(t.from().table()).map(b -> effective(b, seen));
        if (base.isEmpty()) {
            return t;
        }
        Map<String, ColumnDef> columns = new LinkedHashMap<>(base.get().columns());
        columns.putAll(t.columns());
        List<TableDef.Rule> rules = new ArrayList<>(base.get().rules());
        rules.addAll(t.rules());
        List<String> keys = t.keys().isEmpty() ? base.get().keys() : t.keys();
        return new TableDef(t.name(), t.version(), t.about(), t.from(), t.grain(), t.filter(), columns, keys, t.keepLatest(), t.says(),
                t.materialize(), t.asOf(), t.retention(), t.refresh(), rules, t.hiddenFor(), t.tests(), t.rowsOpen());
    }

    /**
     * Reads {@code root} ({@code config/tables}: a folder per domain) and the stored items. A file that cannot be read is kept as an entry with
     * its problems, so {@code tables check} reports it; it resolves nothing.
     */
    public static Catalogue load(Path root, ItemStore store) throws IOException {
        return load(root, store, d -> true);
    }

    /**
     * As {@link #load(Path, ItemStore)}, reading a domain's folder only while {@code domainOn} says its domain is on (a module that is off
     * brings no table or model: docs/architecture/KERNEL_AND_MODULES.md section 8).
     */
    public static Catalogue load(Path root, ItemStore store, java.util.function.Predicate<String> domainOn) throws IOException {
        return load(root == null ? List.of() : List.of(root), store, domainOn);
    }

    /**
     * As above over several layers in order: the release's shipped tables, then the site's own (a production site folder, which is the only
     * place Admin writes). A name is unique across the layers: a site file never silently replaces a shipped one, both are refused.
     */
    public static Catalogue load(List<Path> roots, ItemStore store, java.util.function.Predicate<String> domainOn) throws IOException {
        Catalogue c = new Catalogue();
        for (Path root : roots) {
            if (root != null && Files.isDirectory(root)) {
                try (Stream<Path> walk = Files.walk(root, 2)) {
                    for (Path f : walk.filter(Files::isRegularFile).sorted(Comparator.comparing(Path::toString)).toList()) {
                        String file = f.getFileName().toString();
                        if (!file.endsWith(".table.yaml") && !file.endsWith(".model.yaml")) {
                            continue;
                        }
                        String label = root.relativize(f).toString().replace('\\', '/');
                        String folder = f.getParent().equals(root) ? null : f.getParent().getFileName().toString();
                        if (folder != null && !domainOn.test(folder)) {
                            continue;
                        }
                        c.read(file.endsWith(".table.yaml") ? Entry.TABLE : Entry.MODEL, Files.readString(f), label, folder);
                    }
                }
            }
        }
        for (ItemStore.StoredItem i : (store == null ? ItemStore.NONE : store).list()) {
            c.read(i.kind(), i.yaml(), i.label(), null);
        }
        return c;
    }

    /**
     * As above over files given by their label ({@code <domain>/<name>.table.yaml}, under their layer's folder): the files the one resolution
     * found (its {@code tables} kind: the site's, the modules' that are on, the kernel's), in label order. A name is unique across them already.
     */
    public static Catalogue load(Map<String, Path> files, ItemStore store, java.util.function.Predicate<String> domainOn) throws IOException {
        return load(files, store, domainOn, Set.of());
    }

    /**
     * As {@link #load(Map, ItemStore, java.util.function.Predicate)}, saying which labels are a module's own files. A module keeps its tables
     * under {@code tables/<module>/}, whatever domain they are named in, so the rule that a file is in its domain's folder is not asked of them.
     */
    public static Catalogue load(Map<String, Path> files, ItemStore store, java.util.function.Predicate<String> domainOn, Set<String> fromModules)
            throws IOException {
        Catalogue c = new Catalogue();
        c.moduleFiles.addAll(fromModules);
        for (Map.Entry<String, Path> e : new java.util.TreeMap<>(files).entrySet()) {
            Path f = e.getValue();
            String file = f.getFileName().toString();
            if (!file.endsWith(".table.yaml") && !file.endsWith(".model.yaml")) {
                continue;
            }
            String folder = e.getKey().indexOf('/') < 0 ? null : f.getParent().getFileName().toString();
            if (folder != null && !domainOn.test(folder)) {
                continue;
            }
            c.read(file.endsWith(".table.yaml") ? Entry.TABLE : Entry.MODEL, Files.readString(f), e.getKey(), folder);
        }
        for (ItemStore.StoredItem i : (store == null ? ItemStore.NONE : store).list()) {
            c.read(i.kind(), i.yaml(), i.label(), null);
        }
        return c;
    }

    private void read(String kind, String yaml, String label, String folder) {
        if (Entry.TABLE.equals(kind)) {
            TableYaml.Result r = TableYaml.read(yaml);
            List<Problem> ps = new ArrayList<>(r.problems().stream().map(p -> p.in(label)).toList());
            if (folder == null && label.indexOf('/') < 0 && !label.startsWith("item:")) {
                ps.add(Problem.error(TableCodes.NAME, "", "a table's file is in its domain's folder: config/tables/<domain>/<name>.table.yaml").in(label));
            }
            add(new Entry(kind, r.table() == null ? label : r.table().name(), label, r.table(), null, ps));
        } else {
            ModelYaml.Result r = ModelYaml.read(yaml);
            add(new Entry(kind, r.model() == null ? label : r.model().name(), label, null, r.model(), r.problems().stream().map(p -> p.in(label)).toList()));
        }
    }

    private void add(Entry e) {
        Map<String, Entry> into = Entry.TABLE.equals(e.kind()) ? tables : models;
        if (e.table() == null && e.model() == null) {
            into.put("unreadable:" + e.source(), e);
            return;
        }
        if (TableName.reserved(e.name())) {
            // personal:<name> is one owner's table, resolved per viewer (TableScope): a shared file or item never takes it, or every viewer would read it
            problems.add(Problem.error(TableCodes.NAME, e.kind(), "'" + e.name() + "' uses the reserved scheme personal: (a personal table's id);"
                    + " a shared definition is named <domain>.<name>; not read").in(e.source()));
            return;
        }
        List<String> reads = e.table() != null ? personalReads(e.table()) : personalReads(e.model());
        if (!reads.isEmpty()) {
            // a shared definition over a personal table would read each viewer's own table: one shared name, a different answer per person; refused
            problems.add(Problem.error(TableCodes.REFERENCE, reads.get(0), "'" + e.name() + "' is shared but reads a personal table (" + String.join(", ", reads)
                    + "); a shared table or model reads shared tables only; not read").in(e.source()));
            return;
        }
        List<String> twice = refusedTwice.get(e.kind() + ":" + e.name());
        if (twice != null) {                                                  // a third definition of a refused name: refused too
            twice.add(e.source());
            problems.add(Problem.error(TableCodes.DUPLICATE, e.kind(), "'" + e.name() + "' is defined in " + String.join(", ", twice)
                    + "; none is read: a name is unique across every domain folder (keep one, rename or remove the others)").in(e.source()));
            return;
        }
        Entry before = into.putIfAbsent(e.name(), e);
        if (before != null) {
            // two definitions of one name (in two domain folders, or a file and a stored item): NEITHER is read. Picking one would serve
            // the other's readers a table or model without the rules and masks they were written with (a security hole, not a choice).
            into.remove(e.name());
            refusedTwice.put(e.kind() + ":" + e.name(), new ArrayList<>(List.of(before.source(), e.source())));
            problems.add(Problem.error(TableCodes.DUPLICATE, e.kind(), "'" + e.name() + "' is defined twice: " + before.source() + " and " + e.source()
                    + "; neither is read: a name is unique across every domain folder (keep one, rename or remove the other)").in(e.source()));
            return;
        }
    }

    /** Every table, in the order read. */
    public List<TableDef> tables() {
        return tables.values().stream().map(Entry::table).filter(t -> t != null).toList();
    }

    /** Every model, in the order read. */
    public List<ModelDef> models() {
        return models.values().stream().map(Entry::model).filter(m -> m != null).toList();
    }

    /** Every entry, tables first, unreadable files included. */
    public List<Entry> entries() {
        List<Entry> out = new ArrayList<>(tables.values());
        out.addAll(models.values());
        return out;
    }

    /** The table a reference names, by its current name only (a retired name is refused: {@link #retiredTo}); the major honoured. */
    public Optional<TableDef> table(TableName.Ref ref) {
        Entry e = tables.get(ref.name());
        if (e == null || e.table() == null) {
            return Optional.empty();
        }
        return ref.major() == null || ref.major() == e.table().major() ? Optional.of(e.table()) : Optional.empty();
    }

    public Optional<TableDef> table(String name) {
        return table(TableName.Ref.parse(name));
    }

    /** The model a reference names ({@code trading-risk}, {@code trading-risk@1}). */
    public Optional<ModelDef> model(TableName.Ref ref) {
        Entry e = models.get(ref.name());
        if (e == null || e.model() == null) {
            return Optional.empty();
        }
        return ref.major() == null || ref.major() == e.model().major() ? Optional.of(e.model()) : Optional.empty();
    }

    /**
     * The current name of {@code name} when it is an old way of writing one: a BI dataset's name ({@code trading-risk-trades} for the one table
     * whose local name is {@code trading_risk_trades}, {@code pack.trading.trade} for {@code trading.trade}), which is not a table's name; else null. Never resolved:
     * a reference to it is refused, naming the current table.
     */
    public String retiredTo(String name) {
        if (name == null || TableName.reserved(name) || tables.containsKey(name) || name.contains(".") && !name.startsWith("pack.")) {
            return null;
        }
        if (name.startsWith("pack.")) {
            String now = TableName.ofDataset(name);
            return tables.containsKey(now) ? now : null;
        }
        String local = TableName.ofDataset(name).substring(TableName.BI_DOMAIN.length() + 1);       // the dataset's name as a table's local name
        List<String> found = tables.keySet().stream().filter(k -> k.substring(k.indexOf('.') + 1).equals(local)).toList();
        return found.size() == 1 ? found.get(0) : null;
    }

    /** The words that end a refusal of {@code name}: empty, or "('old' is retired: use 'new')". */
    public String retiredNote(String name) {
        String now = retiredTo(name);
        return now == null ? "" : " ('" + name + "' is retired: use '" + now + "')";
    }

    /**
     * The kind a table's rows come from: its own {@code from: { kind }}, or its base's at the end of its tables over tables; null for any
     * other source (a lake, a query, Python, a model, a run) or a base that is not there.
     */
    public String rootKind(TableDef t) {
        TableDef at = t;
        Set<String> seen = new java.util.HashSet<>();
        while (at != null && seen.add(at.name())) {                     // however deep; a cycle (reported by check) has no kind
            if (at.from() == null) {
                return null;
            }
            if (at.from().form() == TableDef.Source.Form.KIND) {
                return at.from().kind();
            }
            if (at.from().form() != TableDef.Source.Form.TABLE) {
                return null;
            }
            at = table(at.from().table()).orElse(null);
        }
        return null;
    }

    /** Every problem: each file's reading, each definition's checks, and the catalogue's own (duplicates, references, cycles). */
    public List<Problem> check() {
        return check(new LayerExpressionChecker());
    }

    /** As {@link #check()}, with {@code expressions} (the layer's checker, then Rachana's checked mode when it is chained). */
    public List<Problem> check(ExpressionChecker expressions) {
        List<Problem> out = new ArrayList<>(problems);
        TableChecks tc = new TableChecks(expressions);
        ModelChecks mc = new ModelChecks(expressions);
        for (Entry e : entries()) {
            out.addAll(e.readProblems());
            if (e.table() != null) {
                String folder = e.source().contains("/") && !e.source().startsWith("item:") && !moduleFiles.contains(e.source())
                        ? e.source().substring(0, e.source().indexOf('/')) : null;
                TableDef eff = effective(e.table(), new java.util.HashSet<>());
                tc.check(eff, folder).forEach(p -> out.add(p.in(e.source())));
                String kind = TableName.isPersonal(eff.name()) ? null : rootKind(eff);
                if (eff.rules().isEmpty() && !eff.rowsOpen() && kind != null) {
                    out.add(Problem.warning(TableCodes.RULE, "rules", "no row rules and no rows: open: a person whose role has a row rule on " + kind
                            + " sees none of its rows; give the table rules, or write rows: open if every reader of " + kind + " may see every row")
                            .in(e.source()));
                }
                references(e.table(), e.source(), out);
            } else if (e.model() != null) {
                mc.check(e.model(), this::effective).forEach(p -> out.add(p.in(e.source())));
                e.model().tables().values().stream().filter(u -> retiredTo(u.table().name()) != null)
                        .forEach(u -> out.add(Problem.error(TableCodes.REFERENCE, "tables." + u.alias(), "'" + u.table().name() + "' is retired: use "
                                + retiredTo(u.table().name())).in(e.source())));
            }
        }
        cycles(out);
        return out;
    }

    /**
     * Names are unique across virtual tables and stored tables (docs/architecture/ARCHITECTURE.md section 10, V12): each table whose name is a stored table's ({@code stored}: the lakes' tables as {@code <domain>.<name>} and the kinds) is refused, compared without
     * case. The server passes what its lakes and packs hold; {@code tables check --stored} a list.
     */
    public List<Problem> clashes(Collection<String> stored) {
        Set<String> names = new HashSet<>();
        stored.forEach(s -> names.add(s.toLowerCase(java.util.Locale.ROOT)));
        List<Problem> out = new ArrayList<>();
        for (Entry e : tables.values()) {
            if (e.table() == null) {
                continue;
            }
            for (String n : java.util.List.of(e.table().name())) {
                if (n != null && names.contains(n.toLowerCase(java.util.Locale.ROOT))) {
                    out.add(Problem.error(TableCodes.NAME_CLASH, "table", "'" + n + "' is a stored table's name: "
                            + "a virtual table's name is unique across virtual and stored tables (choose another <domain>.<name>)").in(e.source()));
                }
            }
        }
        return out;
    }

    /** True when {@code name} is free for a new virtual table: neither a table, an old name of one nor a stored table's. */
    public boolean free(String name, Collection<String> stored) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        return !TableName.reserved(n) && tables.keySet().stream().noneMatch(k -> k.equalsIgnoreCase(n)) && retiredTo(n) == null
                && stored.stream().noneMatch(s -> s.equalsIgnoreCase(n));
    }

    private void references(TableDef t, String source, List<Problem> out) {
        if (t.from() != null && t.from().form() == TableDef.Source.Form.TABLE && table(t.from().table()).isEmpty()) {
            out.add(Problem.error(TableCodes.REFERENCE, "from.table", "no table '" + t.from().table() + "' in the catalogue" + retiredNote(t.from().table())).in(source));
        }
        boolean implicit = t.from() != null && t.from().form() == TableDef.Source.Form.MODEL && t.from().model().startsWith("table:");
        if (implicit && table(t.from().model().substring("table:".length())).isEmpty()) {
            out.add(Problem.error(TableCodes.REFERENCE, "from.model", "no table '" + t.from().model().substring("table:".length()) + "' for its implicit model" + retiredNote(t.from().model().substring("table:".length()))).in(source));
        }
        if (!implicit && t.from() != null && t.from().form() == TableDef.Source.Form.MODEL && model(TableName.Ref.parse(t.from().model())).isEmpty()) {
            out.add(Problem.error(TableCodes.REFERENCE, "from.model", "no model '" + t.from().model() + "' in the catalogue").in(source));
        }
        for (ColumnDef c : t.columns().values()) {
            for (String[] rel : related(c.expr())) {
                Optional<TableDef> other = table(rel[0]);
                if (other.isEmpty()) {
                    out.add(Problem.error(TableCodes.REFERENCE, "columns." + c.name() + ".expr", "related(...) names no table '" + rel[0] + "'" + retiredNote(rel[0])).in(source));
                } else if (!other.get().columns().containsKey(rel[1]) && !TableDef.BUILT_INS.contains(rel[1])) {
                    out.add(Problem.error(TableCodes.REFERENCE, "columns." + c.name() + ".expr", rel[0] + " has no column '" + rel[1] + "'").in(source));
                }
            }
        }
    }

    /** The {@code [table, column]} pairs of the {@code related(domain.table.COLUMN, on = ...)} calls of an expression. */
    static List<String[]> related(String expr) {
        List<String[]> out = new ArrayList<>();
        if (expr == null) {
            return out;
        }
        try {
            Trees.walk(Trees.parse(expr), n -> {
                if (n instanceof Expr.Call c && c.name().equals("related") && !c.args().isEmpty()) {
                    String x = Trees.name(c.args().get(0));
                    int last = x == null ? -1 : x.lastIndexOf('.');
                    if (last > 0) {
                        out.add(new String[] {x.substring(0, last), x.substring(last + 1)});
                    }
                }
            });
        } catch (RuntimeException e) {
            // reported by the table's own checks
        }
        return out;
    }

    private void cycles(List<Problem> out) {
        for (Entry e : tables.values()) {
            if (e.table() == null) {
                continue;
            }
            Set<String> seen = new HashSet<>();
            TableDef t = e.table();
            while (t != null && t.from() != null && t.from().form() == TableDef.Source.Form.TABLE) {
                if (!seen.add(t.name())) {
                    out.add(Problem.error(TableCodes.CYCLE, "from.table", "tables over tables come back to " + t.name() + ": " + String.join(" > ", seen)).in(e.source()));
                    break;
                }
                t = table(t.from().table()).orElse(null);
            }
        }
    }

    /**
     * Lineage (docs/architecture/ARCHITECTURE.md section 8): who in the catalogue uses {@code table}: models that read it (with their alias), tables over it,
     * tables whose columns look it up ({@code related}). Consumers outside the layer (BI's reports, alerts, Flight's tokens) add theirs
     * through {@link Lineage}.
     */
    public List<Lineage.Use> usedBy(String table) {
        String name = table;
        List<Lineage.Use> out = new ArrayList<>();
        for (ModelDef m : models()) {
            m.tables().values().stream().filter(u -> name.equals(u.table().name()))
                    .forEach(u -> out.add(new Lineage.Use(Entry.MODEL, m.name(), "reads it as " + u.alias() + " (" + u.role() + ")")));
        }
        for (TableDef t : tables()) {
            if (t.from() != null && t.from().form() == TableDef.Source.Form.TABLE && name.equals(table(t.from().table()).map(TableDef::name).orElse(null))) {
                out.add(new Lineage.Use(Entry.TABLE, t.name(), "is a table over it"));
            }
            for (ColumnDef c : t.columns().values()) {
                for (String[] rel : related(c.expr())) {
                    if (name.equals(table(rel[0]).map(TableDef::name).orElse(null))) {
                        out.add(new Lineage.Use(Entry.TABLE, t.name(), "column " + c.name() + " looks up " + rel[1]));
                    }
                }
            }
        }
        return out;
    }

    /** The tables a model reads, by alias (what a model's lineage shows upstream). */
    public Map<String, String> reads(ModelDef m) {
        Map<String, String> out = new LinkedHashMap<>();
        m.tables().values().forEach(u -> out.put(u.alias(), table(u.table()).map(TableDef::name).orElse(u.table() + " (missing)")));
        return out;
    }
}

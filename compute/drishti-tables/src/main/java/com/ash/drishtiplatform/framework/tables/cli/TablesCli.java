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
package com.ash.drishtiplatform.framework.tables.cli;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.framework.tables.Problem;
import com.ash.drishtiplatform.framework.tables.catalog.Catalogue;
import com.ash.drishtiplatform.framework.tables.catalog.ItemStore;
import com.ash.drishtiplatform.framework.tables.catalog.Lineage;
import com.ash.drishtiplatform.framework.tables.def.ModelDef;
import com.ash.drishtiplatform.framework.tables.def.TableDef;
import com.ash.drishtiplatform.framework.tables.lang.LateBound;
import com.ash.drishtiplatform.framework.tables.preview.Preview;
import com.ash.drishtiplatform.framework.tables.preview.RowEvaluator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The table layer's command line, run as {@code java -jar drishti-server-*-exec.jar tables <command>} (no engine, no Spring: definitions
 * and sample files only) and through {@code drishti.py tables} (docs/guides/rupaka/README.md, docs/guides/CLI_REFERENCE.md):
 *
 * <pre>
 * tables list     [--root DIR] [--json]
 * tables check    [--root DIR] [--sample TABLE=FILE.jsonl]... [--json]          exit 1 on an error
 * tables preview  TABLE --sample FILE.jsonl [--related TABLE=FILE.jsonl]... [--fx FILE.jsonl] [--limit N] [--root DIR] [--json]
 * tables lineage  NAME [--root DIR] [--json]
 * </pre>
 *
 * {@code --root} is {@code config/tables} by default, under the working folder. Exit codes: 0 done,
 * 1 problems found (or, with {@code --check}, something would change), 2 a usage error.
 */
public final class TablesCli {

    public static final int OK = 0;
    public static final int PROBLEMS = 1;
    public static final int USAGE = 2;

    private static final String HELP = """
            usage: tables list|check|preview|lineage|offer [options]
              list     [--root DIR] [--json]                                every table and model, with its source and materialisation
              check    [--root DIR] [--sample TABLE=FILE.jsonl]... [--stored NAME,...]... [--json]
                       every definition and the catalogue checked; --sample adds the sample checks; --stored refuses a stored table's name
              preview  TABLE --sample FILE.jsonl [--related TABLE=FILE.jsonl]... [--fx FILE.jsonl] [--limit N] [--json]
                       the table's first rows over sample documents (JSONL, .gz too); related() reads the other tables' samples, fx() the spot rates
              lineage  NAME [--json]                                         who uses a table or a model
              offer    NAME --sample FILE.jsonl (--kind KIND | --lake LAKE --table TABLE) [--grain '$.LIST[*]'] [--stored NAME,...] [--write]
                       the flat virtual table offered for a new table, columns from the sample; --write accepts it (a new file only)""";

    private final PrintStream out;
    private final PrintStream err;
    private final Path cwd;

    public TablesCli(PrintStream out, PrintStream err, Path cwd) {
        this.out = out;
        this.err = err;
        this.cwd = cwd;
    }

    /** Runs one command ({@code args} without the leading {@code tables}). */
    public int run(List<String> args) {
        if (args.isEmpty() || args.contains("--help") || args.contains("-h")) {
            out.println(HELP);
            return args.isEmpty() ? USAGE : OK;
        }
        Args a;
        try {
            a = Args.parse(args);
        } catch (IllegalArgumentException e) {
            err.println("tables: " + e.getMessage());
            err.println(HELP);
            return USAGE;
        }
        try {
            return switch (a.command) {
                case "list" -> list(a);
                case "check" -> check(a);
                case "preview" -> preview(a);
                case "lineage" -> lineage(a);
                case "offer" -> offer(a);
                default -> {
                    err.println("tables: unknown command '" + a.command + "'");
                    err.println(HELP);
                    yield USAGE;
                }
            };
        } catch (IOException | RuntimeException e) {
            err.println("tables " + a.command + ": " + e.getMessage());
            return PROBLEMS;
        }
    }

    private Path root(Args a) {
        return cwd.resolve(a.value("--root", "config/tables"));
    }

    private int list(Args a) throws IOException {
        Catalogue c = Catalogue.load(root(a), ItemStore.NONE);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (TableDef t : c.tables()) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("kind", "table");
            r.put("name", t.name());
            r.put("version", t.version());
            r.put("from", t.from() == null ? null : t.from().form().name().toLowerCase(java.util.Locale.ROOT));
            r.put("grain", t.grain());
            r.put("columns", t.columns().size());
            r.put("materialize", t.materialize().mode());
            rows.add(r);
        }
        for (ModelDef m : c.models()) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("kind", "model");
            r.put("name", m.name());
            r.put("version", m.version());
            r.put("tables", m.tables().size());
            r.put("measures", m.measures().size());
            rows.add(r);
        }
        if (a.flag("--json")) {
            json(rows);
        } else {
            rows.forEach(r -> out.println(r.get("kind") + "  " + r.get("name") + "@" + r.get("version") + "  " + describe(r)));
            out.println(c.tables().size() + " table(s), " + c.models().size() + " model(s)");
        }
        return OK;
    }

    private static String describe(Map<String, Object> r) {
        return "table".equals(r.get("kind"))
                ? "from " + r.get("from") + (r.get("grain") == null ? "" : ", grain " + r.get("grain")) + ", " + r.get("columns") + " columns, materialize " + r.get("materialize")
                : r.get("tables") + " tables, " + r.get("measures") + " measures";
    }

    private int check(Args a) throws IOException {
        Catalogue c = Catalogue.load(root(a), ItemStore.NONE);
        List<Problem> problems = new ArrayList<>(c.check());
        problems.addAll(c.clashes(stored(a)));
        for (String s : a.values("--sample")) {
            int eq = s.indexOf('=');
            if (eq < 0) {
                err.println("tables check: --sample TABLE=FILE.jsonl");
                return USAGE;
            }
            String name = s.substring(0, eq);
            Optional<TableDef> t = c.table(name);
            if (t.isEmpty()) {
                problems.add(Problem.error(com.ash.drishtiplatform.framework.tables.TableCodes.REFERENCE, "--sample", "no table '" + name + "'"));
                continue;
            }
            List<Preview.Doc> docs = Preview.read(cwd.resolve(s.substring(eq + 1)), Preview.MAX_DOCUMENTS);
            Preview.check(t.get(), docs, RowEvaluator.rachana()).forEach(p -> problems.add(p.in(name + " (sample)")));
        }
        long errors = problems.stream().filter(Problem::isError).count();
        if (a.flag("--json")) {
            json(Map.of("tables", c.tables().size(), "models", c.models().size(), "errors", errors, "problems", problems));
        } else {
            problems.forEach(p -> out.println(p.line()));
            out.println(c.tables().size() + " table(s), " + c.models().size() + " model(s): " + errors + " error(s), "
                    + problems.stream().filter(p -> Problem.WARNING.equals(p.level())).count() + " warning(s)");
        }
        return errors > 0 ? PROBLEMS : OK;
    }

    private int preview(Args a) throws IOException {
        if (a.positional.isEmpty() || a.value("--sample", null) == null) {
            err.println("tables preview: TABLE --sample FILE.jsonl");
            return USAGE;
        }
        Catalogue c = Catalogue.load(root(a), ItemStore.NONE);
        Optional<TableDef> t = c.table(a.positional.get(0));
        if (t.isEmpty()) {
            err.println("tables preview: no table '" + a.positional.get(0) + "' under " + root(a) + c.retiredNote(a.positional.get(0)));
            return PROBLEMS;
        }
        int limit = Integer.parseInt(a.value("--limit", "20"));
        Map<String, Map<String, DataNode>> related = new LinkedHashMap<>();
        for (String s : a.values("--related")) {                       // another table's rows over its own sample: what related() reads
            int eq = s.indexOf('=');
            Optional<TableDef> other = eq < 0 ? Optional.empty() : c.table(s.substring(0, eq));
            if (other.isEmpty()) {
                err.println("tables preview: --related TABLE=FILE.jsonl names no table '" + (eq < 0 ? s : s.substring(0, eq)) + "'");
                return USAGE;
            }
            related.put(other.get().name(), keyed(other.get(), Preview.rows(other.get(), Preview.read(cwd.resolve(s.substring(eq + 1)), Preview.MAX_DOCUMENTS),
                    Preview.MAX_ROWS, RowEvaluator.rachana())));
        }
        LateBound.Fx fx = a.value("--fx", null) == null ? LateBound.Fx.NONE : spot(Preview.read(cwd.resolve(a.value("--fx", null)), Preview.MAX_DOCUMENTS));
        LateBound.Lookup lookup = (table, key) -> related.getOrDefault(table, Map.of()).get(String.valueOf(key));
        Preview.Rows rows = Preview.rows(t.get(), Preview.read(cwd.resolve(a.value("--sample", null)), Preview.MAX_DOCUMENTS), limit,
                RowEvaluator.rachana(fx, lookup, null));
        if (a.flag("--json")) {
            json(rows);
            return OK;
        }
        out.println(String.join("\t", rows.columns()));
        rows.rows().forEach(r -> out.println(String.join("\t", r.stream().map(v -> v == null ? "" : String.valueOf(v)).toList())));
        out.println(rows.rows().size() + " row(s) from " + rows.documents() + " document(s)");
        rows.problems().forEach(p -> out.println(p.line()));
        return OK;
    }

    /** A table's preview rows by key (its first key column, else the entity id): the rows {@code related(table.COLUMN, on = key)} finds. */
    static Map<String, DataNode> keyed(TableDef t, Preview.Rows rows) {
        String key = t.keys() == null || t.keys().isEmpty() ? "id" : t.keys().get(0);
        Map<String, DataNode> out = new LinkedHashMap<>();
        for (DataNode row : Preview.objects(rows)) {
            DataNode k = row.get(key);
            if (k != null && !k.isMissing() && !k.isNull()) {
                out.putIfAbsent(k.asText(), row);
            }
        }
        return out;
    }

    /**
     * An FX source over spot documents ({@code PAIR_NAME: "EUR/USD", MID: 1.17}, the market_data pack's {@code fx-spot}): a pair as quoted, its
     * inverse, or through USD; the same currency is 1; anything else has no rate (the value is empty, as with no source).
     */
    static LateBound.Fx spot(List<Preview.Doc> docs) {
        Map<String, Double> mids = new LinkedHashMap<>();
        for (Preview.Doc d : docs) {
            DataNode pair = d.doc().get("PAIR_NAME");
            DataNode mid = d.doc().get("MID");
            if (pair != null && !pair.isMissing() && mid != null && !mid.isMissing() && !mid.isNull() && pair.asText().contains("/")) {
                mids.put(pair.asText().strip().toUpperCase(java.util.Locale.ROOT), mid.asDouble());
            }
        }
        java.util.function.BiFunction<String, String, Double> direct = (from, to) -> {
            if (from.equals(to)) {
                return 1.0;
            }
            Double r = mids.get(from + "/" + to);
            if (r != null) {
                return r;
            }
            Double inv = mids.get(to + "/" + from);
            return inv == null || inv == 0 ? null : 1 / inv;
        };
        return (from, to, at) -> {
            if (from == null || to == null) {
                return null;
            }
            String f = from.strip().toUpperCase(java.util.Locale.ROOT);
            String t = to.strip().toUpperCase(java.util.Locale.ROOT);
            Double r = direct.apply(f, t);
            if (r != null) {
                return r;
            }
            Double a = direct.apply(f, "USD");
            Double b = direct.apply("USD", t);
            return a == null || b == null ? null : (Double) (a * b);
        };
    }

    private int lineage(Args a) throws IOException {
        if (a.positional.isEmpty()) {
            err.println("tables lineage: NAME");
            return USAGE;
        }
        Catalogue c = Catalogue.load(root(a), ItemStore.NONE);
        String name = a.positional.get(0);
        List<Lineage.Use> uses = new Lineage(c).of(name);
        Optional<ModelDef> m = c.model(com.ash.drishtiplatform.framework.tables.def.TableName.Ref.parse(name));
        if (a.flag("--json")) {
            json(Map.of("name", name, "usedBy", uses, "reads", m.map(c::reads).orElse(Map.of())));
            return OK;
        }
        m.ifPresent(x -> c.reads(x).forEach((alias, t) -> out.println("reads  " + alias + "  " + t)));
        uses.forEach(u -> out.println("used by  " + u.kind() + " " + u.name() + ": " + u.how()));
        if (uses.isEmpty() && m.isEmpty()) {
            out.println("nothing in the catalogue uses " + name + " (BI's reports, alerts and Flight add theirs once the switch lands)");
        }
        return OK;
    }

    private static List<String> stored(Args a) {
        List<String> out = new ArrayList<>();
        a.values("--stored").forEach(v -> java.util.Arrays.stream(v.split(",")).map(String::strip).filter(x -> !x.isEmpty()).forEach(out::add));
        return out;
    }

    /** The flat virtual table offered for a new table (docs/architecture/ARCHITECTURE.md section 10, V8): printed, or written with --write. */
    private int offer(Args a) throws IOException {
        if (a.positional.isEmpty() || a.value("--sample", null) == null || a.value("--kind", null) == null && a.value("--table", null) == null) {
            err.println("tables offer: NAME --sample FILE.jsonl (--kind KIND | --lake LAKE --table TABLE)");
            return USAGE;
        }
        String name = a.positional.get(0);
        if (!com.ash.drishtiplatform.framework.tables.def.TableName.isTable(name)) {
            err.println("tables offer: '" + name + "' is not <domain>.<name> (lower case, underscores)");
            return USAGE;
        }
        TableDef.Source from = a.value("--kind", null) != null ? TableDef.Source.ofKind(a.value("--kind", null))
                : new TableDef.Source(null, null, null, a.value("--lake", null), a.value("--table", null), null, null, null, null, null, null);
        List<Preview.Doc> docs = Preview.read(cwd.resolve(a.value("--sample", null)), 1_000);
        com.ash.drishtiplatform.framework.tables.read.TableOffer.Offer o = com.ash.drishtiplatform.framework.tables.read.TableOffer.suggest(name, from, docs);
        String grain = a.value("--grain", null);
        if (grain != null) {
            if (!o.grains().containsKey(grain)) {
                err.println("tables offer: the sample has no list of objects " + grain + "; it has " + o.grains().keySet());
                return USAGE;
            }
            o = com.ash.drishtiplatform.framework.tables.read.TableOffer.atGrain(o, grain, docs);
        }
        Catalogue c = Catalogue.load(root(a), ItemStore.NONE);
        String yaml = com.ash.drishtiplatform.framework.tables.yaml.TableYaml.write(o.table(), List.of());
        if (a.flag("--json")) {
            json(Map.of("name", name, "documents", o.documents(), "grains", o.grains(), "yaml", yaml, "free", c.free(name, stored(a))));
        } else {
            out.print(yaml);
            out.println("# offered from " + o.documents() + " document(s); grains you may choose instead: "
                    + (o.grains().isEmpty() ? "none" : o.grains().keySet()));
        }
        if (!a.flag("--write")) {
            return OK;
        }
        if (!c.free(name, stored(a))) {
            err.println("tables offer: " + name + " is taken (a virtual table, a retired name or a stored table): choose another name");
            return PROBLEMS;
        }
        Path file = root(a).resolve(com.ash.drishtiplatform.framework.tables.def.TableName.domain(name)).resolve(name.substring(name.indexOf('.') + 1) + ".table.yaml");
        if (java.nio.file.Files.exists(file)) {
            err.println("tables offer: " + file + " exists; nothing written");
            return PROBLEMS;
        }
        java.nio.file.Files.createDirectories(file.getParent());
        java.nio.file.Files.writeString(file, yaml);
        out.println("written " + file);
        return OK;
    }


    private void json(Object o) throws IOException {
        out.println(new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).writeValueAsString(o));
    }

    /** The command line: the command, positional words, {@code --name value} options (repeatable) and flags. */
    static final class Args {
        String command;
        final List<String> positional = new ArrayList<>();
        final Map<String, List<String>> options = new LinkedHashMap<>();

        private static final java.util.Set<String> FLAGS = java.util.Set.of("--json", "--dry-run", "--check", "--write");
        private static final java.util.Set<String> OPTIONS = java.util.Set.of("--root", "--sample", "--limit",
                "--stored", "--kind", "--lake", "--table", "--grain", "--related", "--fx");

        static Args parse(List<String> args) {
            Args a = new Args();
            a.command = args.get(0);
            for (int i = 1; i < args.size(); i++) {
                String s = args.get(i);
                if (FLAGS.contains(s)) {
                    a.options.computeIfAbsent(s, k -> new ArrayList<>()).add("true");
                } else if (OPTIONS.contains(s)) {
                    if (i + 1 >= args.size()) {
                        throw new IllegalArgumentException(s + " needs a value");
                    }
                    a.options.computeIfAbsent(s, k -> new ArrayList<>()).add(args.get(++i));
                } else if (s.startsWith("--")) {
                    throw new IllegalArgumentException("unknown option " + s);
                } else {
                    a.positional.add(s);
                }
            }
            if (a.flag("--dry-run") && a.flag("--check")) {
                throw new IllegalArgumentException("--dry-run or --check, not both");
            }
            return a;
        }

        boolean flag(String f) {
            return options.containsKey(f);
        }

        String value(String o, String dflt) {
            List<String> v = options.get(o);
            return v == null || v.isEmpty() ? dflt : v.get(v.size() - 1);
        }

        List<String> values(String o) {
            return options.getOrDefault(o, List.of());
        }
    }
}

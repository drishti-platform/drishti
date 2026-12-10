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
package com.ash.drishtiplatform.framework.server.bi.model;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.graph.ReferenceCatalog;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * A dataset started from the packs (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 6.2). Every kind of every pack the reader may open is offered as a table, with the
 * columns its connector promotes (typed from the data) or, failing that, the fields of the pack's sample documents. The packs' link graph
 * (<code>graph.fields</code>: <code>nettingSet</code> is a netting set) is read as ready-made relationships, across packs; where a kind has
 * no declared link, relationships are <em>proposed</em> from the data by value matching: the share of one column's values found among the
 * other table's ids, with the cardinality seen. Profiling, not AI; nothing is accepted on its own.
 */
public final class PackModels {

    private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}([T ].*)?");

    /** A column offered for a table. */
    public record ColumnInfo(String name, String path, String type, boolean promoted) {}

    /** A kind offered as a table. */
    public record TableInfo(String table, String pack, String kind, String connector, boolean data, String source, List<ColumnInfo> columns) {}

    /** A relationship, declared by a pack or proposed from the data. */
    public record Link(String fromTable, String fromColumn, String toTable, String toColumn, String cardinality, boolean crossPack, String basis, Double matchRate,
            Integer sampled, Integer matched, List<String> unmatched) {}

    /** The draft: the YAML, the tables, the links read from the packs, the proposals, and anything to know. */
    public record Draft(String yaml, List<TableInfo> tables, List<Link> relationships, List<Link> proposals, List<String> warnings) {}

    private final PackRegistry packs;
    private final ReferenceCatalog graph;
    private final Sources sources;
    private final int inferSample;
    private final double inferMinMatch;
    private final Predicate<String> mayOpen;
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory().disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
            .enable(YAMLGenerator.Feature.MINIMIZE_QUOTES));

    /** The connectors as the offer reads them (a port: the server's source gateway). */
    public interface Sources {
        /** The connector for a table: the named one, or whichever running connector serves the kind when the name is blank. */
        Optional<SourcePlugin> plugin(String connector, String kind);

        /** Every running connector that serves the kind (the members of a union), or the named one. */
        List<SourcePlugin> plugins(String connector, String kind);

        /** Ids of the kind on the business date (null for the latest), at most {@code limit}. */
        List<com.ash.drishtiplatform.api.EntityRef> ids(String kind, java.time.LocalDate date, int limit);

        /** The documents of these entities as of the date (null for the latest). */
        Map<com.ash.drishtiplatform.api.EntityRef, com.ash.drishtiplatform.api.EntityDocument> read(java.util.Collection<com.ash.drishtiplatform.api.EntityRef> refs, java.time.LocalDate date);
    }

    /**
     * @param inferSample most values of a column the relationship finder looks at
     * @param inferMinMatch the share of a column's values found in the other table's keys for a relationship to be proposed
     * @param mayOpen whether the reader may open a kind (their roles allow it and its pack is active for them)
     */
    public PackModels(PackRegistry packs, ReferenceCatalog graph, Sources sources, int inferSample, double inferMinMatch, Predicate<String> mayOpen) {
        this.packs = packs;
        this.graph = graph;
        this.sources = sources;
        this.inferSample = inferSample;
        this.inferMinMatch = inferMinMatch;
        this.mayOpen = mayOpen;
    }

    // ---- the offer ---------------------------------------------------------------------------------------------------

    /** A kind left out of the offer, and why (its connector is not running). */
    public record Skipped(String pack, String kind, String connector, String reason) {}

    /** What the reader is offered: the tables, and the kinds left out because their connector is not running. */
    public record Offer(List<TableInfo> tables, List<Skipped> skipped) {}

    /** Every kind the reader may open, with its columns. */
    public List<TableInfo> offer() {
        return offerAll().tables();
    }

    /**
     * Every kind the reader may open, with its columns; a kind whose connector is switched off or not running is skipped and listed with
     * the reason (a disabled connector never breaks the listing of the others).
     */
    public Offer offerAll() {
        List<TableInfo> out = new ArrayList<>();
        List<Skipped> skipped = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (Pack pack : packs.packs()) {
            for (String kind : pack.kinds()) {
                if (mayOpen.test(kind)) {
                    try {
                        out.add(info(pack, kind, names));
                    } catch (com.ash.drishtiplatform.api.error.DrishtiException e) {
                        if (e.errorCode() != com.ash.drishtiplatform.api.error.ErrorCode.QUERY_SOURCE) {
                            throw e;
                        }
                        skipped.add(new Skipped(pack.name(), kind, pack.routes().getOrDefault(kind, ""), e.getMessage()));
                    }
                }
            }
        }
        out.sort(Comparator.comparing(TableInfo::pack).thenComparing(TableInfo::kind));
        return new Offer(out, skipped);
    }

    /** One kind of a pack as a table with its columns (promoted by its connector, else from the pack's samples), whoever may open it: what a pack-generated dataset is made of. */
    public TableInfo describe(Pack pack, String kind) {
        return info(pack, kind, new HashSet<>());
    }

    private TableInfo info(Pack pack, String kind, Set<String> taken) {
        String connector = pack.routes().getOrDefault(kind, "");
        Optional<SourcePlugin> plugin = sources.plugin(connector, kind);
        String table = tableName(kind, pack.name(), taken);
        List<ColumnInfo> cols = new ArrayList<>();
        String source = "";
        boolean data = false;
        if (plugin.isPresent()) {
            // a connector of a union (one source system of several) is described with its siblings: a column is a number only when it is a
            // number in every one of them (ENDUR's TRADE_ID is numeric, CALYPSO's and MUREX's are text)
            List<SourcePlugin> members = sources.plugins("", kind);
            List<SourcePlugin> read = members.size() > 1 && members.contains(plugin.get()) ? members : List.of(plugin.get());
            List<String> paths = plugin.get().columnar(kind).stream().sorted().toList();
            if (!paths.isEmpty()) {
                source = read.size() > 1 ? "the promoted columns of its " + read.size() + " connectors" : "the connector's promoted columns";
                Map<String, String> types = new LinkedHashMap<>();
                for (SourcePlugin member : read) {
                    Optional<ColumnSet> sample = Optional.empty();
                    try {
                        sample = member.columns(kind, paths, AsOf.LATEST);
                    } catch (Exception e) {
                        source += " (not readable now: " + e.getMessage() + ")";
                    }
                    data |= sample.isPresent() && sample.get().size() > 0;
                    for (String path : paths) {
                        String t = sample.map(x -> typeOf(x, path)).orElse(null);
                        types.merge(path, t == null ? "?" : t, PackModels::wider);
                    }
                }
                for (String path : paths) {
                    String t = types.getOrDefault(path, "?");
                    cols.add(new ColumnInfo(columnName(path), path, "?".equals(t) ? "string" : t, true));
                }
            }
        }
        if (cols.isEmpty()) {
            source = "the pack's sample documents";
            cols.addAll(fromSamples(pack, kind));
        }
        return new TableInfo(table, pack.name(), kind, connector, data, source, cols);
    }

    /** The type that holds both: the same type, else text ({@code ?}: not read from that connector, says nothing). */
    static String wider(String a, String b) {
        if ("?".equals(a)) {
            return b;
        }
        if ("?".equals(b) || a.equals(b)) {
            return a;
        }
        return "string";
    }

    private static String typeOf(ColumnSet s, String path) {
        if (s.numbers().containsKey(path)) {
            return "decimal";
        }
        String[] t = s.texts().get(path);
        if (t != null) {
            for (int i = 0; i < t.length && i < 200; i++) {
                if (t[i] != null && !t[i].isBlank()) {
                    return ISO_DATE.matcher(t[i]).matches() ? "date" : "string";
                }
            }
        }
        return "string";
    }

    /** Top-level and one-deep scalar fields of the pack's sample documents. */
    private List<ColumnInfo> fromSamples(Pack pack, String kind) {
        Map<String, ColumnInfo> cols = new LinkedHashMap<>();
        if (Files.isDirectory(pack.resolve("samples"))) {                       // samples/<kind>.jsonl or samples/<kind>/<id>.json
            try {
                for (String text : com.ash.drishtiplatform.framework.common.PackSamples.documents(pack.resolve("samples"), kind, Set.of(), 5).values()) {
                    JsonNode doc = new ObjectMapper().readTree(text);
                    doc.fields().forEachRemaining(e -> {
                        if (!e.getKey().startsWith("_")) {                       // _meta and friends are the server's, not the entity's
                            scalars(e.getKey(), e.getValue(), 0, cols);
                        }
                    });
                }
            } catch (IOException | RuntimeException e) {
                // a sample that does not parse is simply not used
            }
        }
        return new ArrayList<>(cols.values());
    }

    private static void scalars(String path, JsonNode n, int depth, Map<String, ColumnInfo> out) {
        if (n.isObject() && depth < 1) {
            n.fields().forEachRemaining(e -> scalars(path + "." + e.getKey(), e.getValue(), depth + 1, out));
        } else if (n.isNumber()) {
            out.putIfAbsent(path, new ColumnInfo(columnName(path), path, n.isIntegralNumber() ? "integer" : "decimal", false));
        } else if (n.isArray() && java.util.stream.StreamSupport.stream(n.spliterator(), false).allMatch(x -> x.isValueNode() || x.isNull())) {
            out.putIfAbsent(path, new ColumnInfo(columnName(path), path, "list", false));        // a list attribute: contains / any of / all of
        } else if (n.isBoolean()) {
            out.putIfAbsent(path, new ColumnInfo(columnName(path), path, "boolean", false));
        } else if (n.isTextual()) {
            out.putIfAbsent(path, new ColumnInfo(columnName(path), path, ISO_DATE.matcher(n.asText()).matches() ? "date" : "string", false));
        }
    }

    // ---- names -------------------------------------------------------------------------------------------------------

    static String tableName(String kind, String pack, Set<String> taken) {
        String base = kind.replaceAll("[^A-Za-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (base.isEmpty() || !Character.isLetter(base.charAt(0))) {
            base = "t_" + base;
        }
        String name = base;
        if (!taken.add(name)) {
            name = pack.replaceAll("[^A-Za-z0-9]+", "_") + "_" + base;
            taken.add(name);
        }
        return name;
    }

    /** A column name from a document path: {@code counterparty.id} is {@code counterpartyId}. */
    public static String columnName(String path) {
        StringBuilder sb = new StringBuilder();
        boolean up = false;
        for (char c : path.toCharArray()) {
            if (Character.isLetterOrDigit(c) || c == '_') {
                sb.append(up ? Character.toUpperCase(c) : c);
                up = false;
            } else {
                up = sb.length() > 0;
            }
        }
        String s = sb.length() == 0 ? "col" : sb.toString();
        if (!Character.isLetter(s.charAt(0)) && s.charAt(0) != '_') {
            s = "c" + s;
        }
        return s.equals("id") || s.equals("index") || s.equals("businessDate") ? s + "Value" : s;
    }

    // ---- start a dataset ---------------------------------------------------------------------------------------------

    /**
     * @param kinds the kinds to start from
     * @param name the dataset's name
     * @throws DrishtiException DRS-9020 when a kind is not one the reader may open
     */
    public Draft start(List<String> kinds, String name) {
        if (kinds == null || kinds.isEmpty()) {
            throw new DrishtiException(ErrorCode.QUERY_INVALID, "choose at least one kind to start a dataset from");
        }
        List<TableInfo> offer = offer();
        List<TableInfo> chosen = new ArrayList<>();
        for (String k : new LinkedHashSet<>(kinds)) {
            chosen.add(offer.stream().filter(t -> t.kind().equals(k)).findFirst().orElseThrow(
                    () -> new DrishtiException(ErrorCode.QUERY_INVALID, "'" + k + "' is not a kind you may open (kinds: " + offer.stream().map(TableInfo::kind).toList() + ")")));
        }
        List<String> warnings = new ArrayList<>();
        List<Link> declared = declared(chosen);
        List<Link> proposals = infer(chosen, declared, warnings);
        for (TableInfo t : chosen) {
            if (!t.data()) {
                warnings.add(t.table() + ": the connector promotes no columns to read here, so the types are guesses from " + t.source());
            }
            if (t.columns().isEmpty()) {
                warnings.add(t.table() + ": no columns are known for " + t.kind() + "; promote some in the connector's layout or add them by hand");
            }
        }
        return new Draft(yaml(chosen, declared, name), chosen, declared, proposals, warnings);
    }

    /** The links the packs declare between the chosen kinds. */
    List<Link> declared(List<TableInfo> chosen) {
        List<Link> out = new ArrayList<>();
        for (TableInfo from : chosen) {
            for (ColumnInfo c : from.columns()) {
                String[] parts = c.path().split("\\.");
                String field = parts.length == 2 && parts[1].equals("id") ? parts[0] : parts[parts.length - 1];
                Optional<String> target = graph.kindOfField(field, from.kind());
                if (target.isEmpty() || target.get().equals(from.kind())) {
                    continue;
                }
                for (TableInfo to : chosen) {
                    if (to.kind().equals(target.get())) {
                        out.add(new Link(from.table(), c.name(), to.table(), "id", "many-to-one", !from.pack().equals(to.pack()),
                                "declared: the packs' link graph names " + field + " as a " + to.kind(), null, null, null, null));
                    }
                }
            }
        }
        return out;
    }

    // ---- inference ---------------------------------------------------------------------------------------------------

    /** Proposals only, for the chosen kinds (the Model view's "find relationships"). */
    public List<Link> proposals(List<String> kinds) {
        List<TableInfo> offer = offer();
        List<TableInfo> chosen = offer.stream().filter(t -> kinds.contains(t.kind())).toList();
        return infer(chosen, declared(chosen), new ArrayList<>());
    }

    /**
     * For each text column of one table and each other table's ids: how many of the column's distinct values are ids of the other table. A
     * proposal needs {@code infer-min-match} of at least three distinct values; cardinality is many-to-one, or one-to-one when the column is
     * itself unique. Reads at most {@code infer-sample} values per column from the latest day of the connector's promoted columns.
     */
    List<Link> infer(List<TableInfo> chosen, List<Link> declared, List<String> warnings) {
        Map<String, Set<String>> ids = new LinkedHashMap<>();
        Map<String, Map<String, List<String>>> values = new LinkedHashMap<>();
        for (TableInfo t : chosen) {
            Optional<SourcePlugin> plugin = sources.plugin(t.connector(), t.kind());
            List<String> paths = t.columns().stream().filter(ColumnInfo::promoted).map(ColumnInfo::path).toList();
            if (plugin.isEmpty()) {
                continue;
            }
            if (paths.isEmpty()) {
                documents(t, ids, values, warnings);
                continue;
            }
            try {
                Optional<ColumnSet> set = plugin.get().columns(t.kind(), paths, AsOf.LATEST);
                if (set.isEmpty()) {
                    continue;
                }
                int n = Math.min(set.get().size(), inferSample);
                Set<String> idSet = new HashSet<>();
                for (int i = 0; i < n; i++) {
                    idSet.add(set.get().ids()[i]);
                }
                ids.put(t.table(), idSet);
                Map<String, List<String>> cols = new LinkedHashMap<>();
                for (ColumnInfo c : t.columns()) {
                    String[] texts = set.get().texts().get(c.path());
                    if (texts != null && c.promoted()) {
                        List<String> v = new ArrayList<>();
                        for (int i = 0; i < n; i++) {
                            if (texts[i] != null && !texts[i].isBlank()) {
                                v.add(texts[i]);
                            }
                        }
                        cols.put(c.name(), v);
                    }
                }
                values.put(t.table(), cols);
            } catch (Exception e) {
                warnings.add(t.table() + ": cannot read values to look for relationships (" + e.getMessage() + ")");
            }
        }
        Set<String> known = new HashSet<>();
        declared.forEach(l -> known.add(l.fromTable() + "." + l.fromColumn() + ">" + l.toTable()));
        List<Link> out = new ArrayList<>();
        for (TableInfo from : chosen) {
            Map<String, List<String>> cols = values.getOrDefault(from.table(), Map.of());
            for (Map.Entry<String, List<String>> col : cols.entrySet()) {
                Set<String> distinct = new LinkedHashSet<>(col.getValue());
                if (distinct.size() < 3) {
                    continue;
                }
                for (TableInfo to : chosen) {
                    if (to.table().equals(from.table()) || !ids.containsKey(to.table()) || known.contains(from.table() + "." + col.getKey() + ">" + to.table())) {
                        continue;
                    }
                    List<String> unmatched = new ArrayList<>();
                    int matched = 0;
                    for (String v : distinct) {
                        if (ids.get(to.table()).contains(v)) {
                            matched++;
                        } else if (unmatched.size() < 3) {
                            unmatched.add(v);
                        }
                    }
                    double rate = (double) matched / distinct.size();
                    if (rate >= inferMinMatch) {
                        boolean unique = distinct.size() == col.getValue().size();
                        out.add(new Link(from.table(), col.getKey(), to.table(), "id", unique ? "one-to-one" : "many-to-one", !from.pack().equals(to.pack()),
                                "inferred: " + matched + " of " + distinct.size() + " distinct values of " + from.table() + "." + col.getKey() + " are ids of " + to.table(),
                                Math.round(rate * 1000) / 1000.0, distinct.size(), matched, unmatched));
                    }
                }
            }
        }
        out.sort(Comparator.comparing((Link l) -> -l.matchRate()).thenComparing(Link::fromTable));
        return out;
    }

    /** A table whose connector promotes no columns: ids and the text values of its columns from up to {@code infer-sample} documents. */
    private void documents(TableInfo t, Map<String, Set<String>> ids, Map<String, Map<String, List<String>>> values, List<String> warnings) {
        try {
            List<com.ash.drishtiplatform.api.EntityRef> refs = sources.ids(t.kind(), null, inferSample);
            if (refs.isEmpty()) {
                return;
            }
            Map<com.ash.drishtiplatform.api.EntityRef, com.ash.drishtiplatform.api.EntityDocument> docs = sources.read(refs, null);
            Set<String> idSet = new HashSet<>();
            Map<String, List<String>> cols = new LinkedHashMap<>();
            for (ColumnInfo c : t.columns()) {
                if ("string".equals(c.type())) {
                    cols.put(c.name(), new ArrayList<>());
                }
            }
            for (var e : docs.entrySet()) {
                idSet.add(e.getKey().id());
                for (ColumnInfo c : t.columns()) {
                    if (cols.containsKey(c.name())) {
                        var node = e.getValue().data().at(c.path());
                        if (!node.isNull() && !node.isMasked() && !node.asText().isBlank()) {
                            cols.get(c.name()).add(node.asText());
                        }
                    }
                }
            }
            ids.put(t.table(), idSet);
            values.put(t.table(), cols);
        } catch (RuntimeException e) {
            warnings.add(t.table() + ": cannot read documents to look for relationships (" + e.getMessage() + ")");
        }
    }

    // ---- the YAML ----------------------------------------------------------------------------------------------------

    /** The draft: a model of the table layer ({@code rachana: 3}) over the packs' generated tables of the chosen kinds, with starter measures. */
    private String yaml(List<TableInfo> chosen, List<Link> links, String name) {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("rachana", 3);
        String model = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9-]+", "-").replaceAll("^-+|-+$", "");
        doc.put("model", model.isEmpty() ? "new-model" : model);
        doc.put("version", "1.0.0");
        doc.put("title", "New model from " + String.join(", ", chosen.stream().map(TableInfo::kind).toList()));
        doc.put("description", "Started from the packs' kinds. Edit the relationships and measures; nothing here changes a pack.");
        Map<String, Object> tables = new LinkedHashMap<>();
        Map<String, Object> measures = new LinkedHashMap<>();
        for (TableInfo t : chosen) {
            Map<String, Object> table = new LinkedHashMap<>();
            table.put("table", com.ash.drishtiplatform.framework.server.bi.layer.DatasetDef.PACK_PREFIX + t.pack() + "." + t.kind());      // the pack's generated table of the kind
            table.put("role", "fact");
            tables.put(t.table(), table);
            measures.put("Count of " + t.table(), Map.of("expr", "count(" + t.table() + ")"));
            t.columns().stream().filter(c -> "decimal".equals(c.type())).limit(2)
                    .forEach(c -> measures.put("Total " + t.table() + " " + c.name(), Map.of("expr", "sum(" + t.table() + "." + c.name() + ")")));
        }
        doc.put("tables", tables);
        List<Map<String, Object>> rels = new ArrayList<>();
        for (Link l : links) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("from", l.fromTable() + "." + l.fromColumn());
            r.put("to", l.toTable() + "." + l.toColumn());
            r.put("cardinality", l.cardinality());
            rels.add(r);
        }
        if (!rels.isEmpty()) {
            doc.put("relationships", rels);
        }
        doc.put("measures", measures);
        try {
            return YAML.writeValueAsString(doc);
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.QUERY_ENGINE, "cannot write the draft: " + e.getMessage());
        }
    }
}

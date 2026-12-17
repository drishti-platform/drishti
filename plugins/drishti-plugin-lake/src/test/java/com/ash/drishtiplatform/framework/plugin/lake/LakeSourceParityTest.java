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
package com.ash.drishtiplatform.framework.plugin.lake;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.KeyRange;
import com.ash.drishtiplatform.api.ScanRequest;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * One fixture, one answer: ten entities over three dates (a float32 vector column, promoted columns, one reverse reference, one row removed
 * by a later load of its date) are loaded with the Lake's one loader into each store the Lake registers, and EVERY read of the source
 * plugin is answered as JSON and compared with the Delta answer. Where a store differs by a capability (the list of Parquet files, which a
 * files lake and a memory lake do not hold) the difference is asserted as a refusal in {@link #CAPABILITIES}, never excused.
 * PostgreSQL and Aerospike run in {@code LakeSourceParityContainerTest}.
 */
@Tag("kernel")
class LakeSourceParityTest {

    static final LocalDate D1 = LocalDate.of(2026, 9, 29);
    static final LocalDate D2 = LocalDate.of(2026, 9, 30);
    static final LocalDate D3 = LocalDate.of(2026, 10, 1);
    static final String KIND = "pos";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final com.ash.drishtiplatform.framework.common.JsonCodec CODEC = new com.ash.drishtiplatform.framework.common.JsonCodec();
    private static final Map<String, LakeSourcePlugin> PLUGINS = new HashMap<>();
    private static Path tmp;
    private static Map<String, Object> reference;

    /** What a store does not offer, by name: the answers a parity run expects instead of the Delta ones. */
    static final Map<String, Map<String, Object>> CAPABILITIES = Map.of(
            "delta", Map.of("timeTravel", true, "lakeFiles", true, "sqlTarget", false, "memoryOnly", false),
            "memory", Map.of("timeTravel", true, "lakeFiles", false, "sqlTarget", false, "memoryOnly", true),
            "iceberg", Map.of("timeTravel", true, "lakeFiles", true, "sqlTarget", false, "memoryOnly", false),
            "files", Map.of("timeTravel", true, "lakeFiles", false, "sqlTarget", false, "memoryOnly", false),
            "postgres", Map.of("timeTravel", true, "lakeFiles", false, "sqlTarget", true, "memoryOnly", false),
            "aerospike", Map.of("timeTravel", true, "lakeFiles", false, "sqlTarget", false, "memoryOnly", false));

    private static String vector(int i, int j) {
        return Float.toString(i * 1.5f + j * 0.25f);
    }

    /** The loader's line of one entity on one date (the vector in the document, as the one loader takes it). */
    private static String line(int i, LocalDate day) {
        String id = String.format("POS-%02d", i);
        ObjectNode doc = JSON.createObjectNode().put("POS_ID", id).put("DESK", i % 2 == 0 ? "RATES" : "FX").put("QTY", 100.0 + i).put("NS", i <= 6 ? "NS-A" : "NS-B");
        if (i != 4) {
            ArrayNode v = doc.putArray("PNL");
            for (int j = 0; j < 4; j++) {
                v.add(Float.parseFloat(vector(i, j)));
            }
        } else {
            doc.putNull("PNL");
        }
        ObjectNode l = JSON.createObjectNode().put("domain", "desk").put("kind", KIND).put("id", id).put("date", day.toString()).put("doc", doc.toString());
        l.putObject("columns").put("DESK", doc.get("DESK").asText()).put("QTY", doc.get("QTY").asDouble()).put("NS", doc.get("NS").asText());
        return l.toString();
    }

    private static void load(String format, String table, Map<LocalDate, List<Integer>> days) throws Exception {
        Path in = Files.createTempDirectory(tmp, "rows");
        for (var e : days.entrySet()) {
            List<String> lines = new ArrayList<>();
            e.getValue().forEach(i -> lines.add(line(i, e.getKey())));
            Files.write(in.resolve(KIND + "." + e.getKey() + ".jsonl"), lines, StandardCharsets.UTF_8);
        }
        Path config = tmp.resolve("load-" + System.nanoTime() + ".yaml");
        Files.writeString(config, "source:\n  files: '" + in + "/*'\n  format: loader-rows\n  promote: [DESK, QTY, NS]\n  vectors: [PNL]\ntarget:\n  format: " + format
                + "\n  path: '" + table + "'\n  domain: desk\n  kind: " + KIND + "\n  mode: replace-date\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = com.ash.drishtiplatform.lake.load.LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", config.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        assertThat(code).as(out.toString(StandardCharsets.UTF_8)).isZero();
    }

    /** The plugin over the fixture of {@code store} ({@code memory} is the Delta store over a mem:// lake). */
    static synchronized LakeSourcePlugin plugin(String store) throws Exception {
        LakeSourcePlugin known = PLUGINS.get(store);
        if (known != null) {
            return known;
        }
        if (tmp == null) {
            tmp = Files.createTempDirectory("drishti-lake-parity");
        }
        String format = "memory".equals(store) ? "delta" : store;
        String root;
        if ("memory".equals(store)) {
            String name = "parity" + System.nanoTime();
            com.ash.drishtiplatform.lake.memory.store.MemoryStores.of(DrishtiLake.runtime()).define(name, 64L << 20, 64 * 1024, "TEST");
            root = "mem://" + name;
        } else {
            root = tmp.resolve("lake-" + store).toString();
        }
        LakeSourcePlugin p = build(store, format, root);
        PLUGINS.put(store, p);
        return p;
    }

    /** Loads the fixture into the table of {@code root} and starts the plugin over it. */
    static LakeSourcePlugin build(String store, String format, String root) throws Exception {
        if (tmp == null) {
            tmp = Files.createTempDirectory("drishti-lake-parity");
        }
        String table = root + "/desk/" + KIND;
        Map<LocalDate, List<Integer>> days = new java.util.LinkedHashMap<>();
        days.put(D1, List.of(1, 2, 3, 4, 5));
        days.put(D2, List.of(1, 2, 3, 4, 5, 6, 7));
        days.put(D3, List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10));
        load(format, table, days);
        load(format, table, Map.of(D1, List.of(1, 2, 3, 4)));      // POS-05 leaves the first date
        LakeSourcePlugin p = LakeSourcePlugin.of(format);
        Map<String, String> s = new HashMap<>(Map.of("root", root, "domain", "desk", "source-name", "parity-" + store, "layout.pos.columns", "DESK,QTY,NS",
                "layout.pos.vectors", "PNL", "refresh-seconds", "3600"));
        s.put("id-map-disk.dir", tmp.resolve("cache-" + store + "/idmaps").toString());
        s.put("doc-disk-cache.dir", tmp.resolve("cache-" + store + "/docs").toString());
        p.start(DatedSourceContract.context(s));
        return p;
    }

    private static JsonNode tree(Object o) {
        return JSON.valueToTree(o);
    }

    private static Object json(Object o) {
        return JSON.valueToTree(o);
    }

    private static Object doc(java.util.Optional<EntityDocument> d) throws Exception {
        return d.isEmpty() ? "absent" : JSON.readTree(CODEC.toJson(d.get().data()));
    }

    private static Map<String, Object> rows(java.util.Optional<ColumnSet> o, List<String> paths) {
        if (o.isEmpty()) {
            return Map.of("columns", "absent");
        }
        ColumnSet c = o.get();
        Map<String, Object> out = new TreeMap<>();
        for (int i = 0; i < c.size(); i++) {
            Map<String, Object> r = new TreeMap<>();
            for (String p : paths) {
                r.put(p, c.value(p, i));
            }
            out.put(c.ids()[i], r);
        }
        return out;
    }

    /** Every read of the plugin, as plain values (capabilities and store tokens are answered by presence). */
    static Map<String, Object> answers(LakeSourcePlugin p) throws Exception {
        Map<String, Object> a = new TreeMap<>();
        List<String> paths = List.of("DESK", "QTY", "NS");
        for (LocalDate d : List.of(D1, D2, D3)) {
            AsOf at = AsOf.of(d);
            a.put("fetch POS-01 " + d, doc(p.fetch(EntityRef.of(KIND, "POS-01"), at)));
            a.put("fetch POS-05 " + d, doc(p.fetch(EntityRef.of(KIND, "POS-05"), at)));
            a.put("fetch POS-09 " + d, doc(p.fetch(EntityRef.of(KIND, "POS-09"), at)));
            Map<String, Object> all = new TreeMap<>();
            a.put("documents " + d, p.documents(KIND, at, x -> {
                try {
                    all.put(x.ref().id(), JSON.readTree(CODEC.toJson(x.data())));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }) ? all : "refused");
            Map<String, Object> where = new TreeMap<>();
            a.put("documents where " + d, p.documents(KIND, at, List.of(new ScanRequest.Filter("DESK", ScanRequest.Op.EQ, List.of("RATES"))), x -> where.put(x.ref().id(), "seen")) ? where : "refused");
            a.put("columns " + d, rows(p.columns(KIND, paths, at), paths));
            a.put("reverse NS-A " + d, json(p.reverse(EntityRef.of("netting-set", "NS-A"), KIND, at).stream().map(EntityRef::id).sorted().toList()));
            a.put("search 'POS-0' " + d, json(p.search(KIND, "POS-0", 50, at).stream().map(h -> h.ref().id()).sorted().toList()));
            a.put("rowEstimate " + d, p.rowEstimate(KIND, d).map(r -> r.rows()).map(Object.class::cast).orElse("absent"));
            a.put("dataVersion present " + d, p.dataVersion(KIND, d).isPresent());
            Map<String, Object> vec = new TreeMap<>();
            a.put("vectors " + d, p.vectors(KIND, "PNL", List.of("DESK"), at, (id, v, n, t) -> vec.put(id, (n < 0 ? "no vector" : java.util.Arrays.toString(java.util.Arrays.copyOf(v, n))) + (t == null ? "" : java.util.Arrays.toString(t)))) ? vec : "refused");
            Map<String, Object> ranged = new TreeMap<>();
            a.put("vectors range " + d, p.vectors(KIND, "PNL", List.of("DESK"), at, new KeyRange(List.of("DESK"), List.of("FX"), List.of("RATES")), (id, v, n, t) -> ranged.put(id, n)) ? ranged : "refused");
        }
        a.put("days POS-01", json(p.days(EntityRef.of(KIND, "POS-01"), D1, D3).map(Object::toString).orElse("absent")));
        a.put("days POS-05", json(p.days(EntityRef.of(KIND, "POS-05"), D1, D3).map(Object::toString).orElse("absent")));
        a.put("columnar", json(new java.util.TreeSet<>(p.columnar(KIND))));
        a.put("vectorColumns", json(new java.util.TreeSet<>(p.vectorColumns(KIND))));
        a.put("latestDate", p.latestDate(KIND).map(Object::toString).orElse("absent"));
        a.put("earliestDate", p.earliestDate(KIND).map(Object::toString).orElse("absent"));
        a.put("heldDates", json(p.heldDates(KIND).map(s -> s.stream().map(Object::toString).toList()).orElse(List.of())));
        a.put("inventory", json(new TreeMap<>(p.inventory(KIND, 10)).toString()));
        a.put("holdsNone " + KIND, p.holdsNone(KIND));
        a.put("holdsNone other", p.holdsNone("nothing"));
        a.put("tableIdentity present", p.tableIdentity(KIND).isPresent());
        a.put("typeAheadIndex present", p.typeAheadIndex().isPresent());
        a.put("listingProblem", p.listingProblem(KIND).isPresent());
        a.put("sqlTarget present", p.sqlTarget().isPresent());
        a.put("memoryOnly", p.memoryOnly());
        a.put("health", p.health().state().toString());
        return a;
    }

    static synchronized Map<String, Object> reference() throws Exception {
        if (reference == null) {
            reference = answers(plugin("delta"));
        }
        return reference;
    }

    @ParameterizedTest
    @ValueSource(strings = {"delta", "iceberg", "files", "memory"})
    void everyReadAnswersAsDeltaDoes(String store) throws Exception {
        LakeSourcePlugin p = plugin(store);
        Map<String, Object> got = answers(p);
        Map<String, Object> want = reference();
        Map<String, Object> differences = new TreeMap<>();
        for (String k : want.keySet()) {
            if (!JSON.valueToTree(got.get(k)).equals(JSON.valueToTree(want.get(k)))) {
                differences.put(k, "got " + got.get(k) + " but Delta gives " + want.get(k));
            }
        }
        differences.keySet().removeIf(k -> k.equals("memoryOnly") || k.equals("sqlTarget present"));
        assertThat(differences).as(store + " differs from delta").isEmpty();
        assertCapabilities(store, p);
    }

    /** What a store offers beyond the common reads: by name, so a change is a decision, not a drift. */
    static void assertCapabilities(String store, LakeSourcePlugin p) throws Exception {
        Map<String, Object> cap = CAPABILITIES.get(store);
        assertThat(p.timeTravel()).as(store + " time travel").isEqualTo(cap.get("timeTravel"));
        assertThat(p.lakeFiles(KIND, AsOf.LATEST).isPresent()).as(store + " lake files").isEqualTo(cap.get("lakeFiles"));
        assertThat(p.sqlTarget().isPresent()).as(store + " SQL pushdown").isEqualTo(cap.get("sqlTarget"));
        assertThat(p.memoryOnly()).as(store + " memory only").isEqualTo(cap.get("memoryOnly"));
    }

    /** The comparison is not between empty answers: the Delta answers hold the fixture (ten entities, one row removed, a vector, a reference). */
    @Test
    void theReferenceAnswersHoldTheFixture() throws Exception {
        Map<String, Object> r = reference();
        assertThat(tree(r.get("documents " + D1)).size()).isEqualTo(4);
        assertThat(tree(r.get("documents " + D2)).size()).isEqualTo(7);
        assertThat(tree(r.get("documents " + D3)).size()).isEqualTo(10);
        assertThat(r.get("fetch POS-05 " + D1)).isEqualTo("absent");
        assertThat(r.get("fetch POS-05 " + D2)).isNotEqualTo("absent");
        assertThat(tree(r.get("columns " + D3)).size()).isEqualTo(10);
        // a where is a pushdown hint: the answer holds every RATES row and may hold more (the caller applies the rule)
        for (String id : List.of("POS-02", "POS-04", "POS-06", "POS-08", "POS-10")) {
            assertThat(tree(r.get("documents where " + D3)).has(id)).as(id).isTrue();
        }
        assertThat(tree(r.get("reverse NS-A " + D3)).size()).isEqualTo(6);
        assertThat(tree(r.get("vectors " + D3)).path("POS-04").asText()).startsWith("no vector");
        assertThat(tree(r.get("vectors " + D3)).path("POS-01").asText()).startsWith("[1.5, 1.75, 2.0, 2.25]");
        // a key range prunes files, not rows: every FX row is in the answer (the range is FX up to, not including, RATES)
        for (String id : List.of("POS-01", "POS-03", "POS-05", "POS-07", "POS-09")) {
            assertThat(tree(r.get("vectors range " + D3)).has(id)).as(id).isTrue();
        }
        assertThat(tree(r.get("vectorColumns"))).hasSize(1);
        assertThat(tree(r.get("heldDates"))).hasSize(3);
        assertThat(r.get("rowEstimate " + D3)).isEqualTo(10L);
        assertThat(r.get("health")).isEqualTo("UP");
    }

    @Test
    void aPurgedDateIsReadAgainTheSame() throws Exception {
        for (String store : List.of("delta", "iceberg", "files", "memory")) {
            LakeSourcePlugin p = plugin(store);
            JsonNode before = JSON.valueToTree(answers(p));
            assertThat(p.purgeDate(D2)).isTrue();
            p.purgeCaches();
            JsonNode after = JSON.valueToTree(answers(p));
            assertThat(after).as(store + " after purge").isEqualTo(before);
        }
    }

    @AfterAll
    static void close() throws Exception {
        for (LakeSourcePlugin p : PLUGINS.values()) {
            p.close();
        }
        PLUGINS.clear();
        reference = null;
    }
}

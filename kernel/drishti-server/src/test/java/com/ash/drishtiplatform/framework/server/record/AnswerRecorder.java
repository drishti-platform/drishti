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
package com.ash.drishtiplatform.framework.server.record;

import com.ash.drishtiplatform.framework.server.record.RecorderAdapter.PivotHost;
import com.ash.drishtiplatform.framework.server.record.RecorderAdapter.PivotSetup;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPOutputStream;

/**
 * The answer recorder (i10 W5.0): asks the code behind a {@link RecorderAdapter} every case of the proof surface and writes the answers as
 * deterministic, compressed JSONL, one line per case ({@code {"case":..,"category":..,"answer":..,"states":..}}, see {@link Canon} for the
 * encoding: the bits of every floating figure, the SHA-256 of every encoded state). The same class runs against the i9f code and, later,
 * against the moved code with its own adapter; nothing here names a class of that code.
 *
 * <p>Coverage: the 99-formula corpus (SQL path, and the Java path once), every built-in function (as a grid and as a grand total) and the
 * sketches (exact and approximate), the structural views and operations, each as the three visibilities (full, row rule, masked) and on
 * five shardings (one pass; two and three local shards; two and three cluster nodes); the same functions at scale (bigRows rows, for
 * DuckDB's threads to matter); BI's shipped models, reports and boards for seven persons and the live replay; BI's parity totals.
 */
public final class AnswerRecorder {

    /** What a run is asked. */
    public record Config(Path out, int threads, int rows, int bigRows, Path corpus, String label) {}

    /** The shardings: name, local shards, cluster nodes. */
    record Sharding(String name, int local, int nodes) {}

    static final List<Sharding> SHARDINGS = List.of(new Sharding("shards1", 1, 1), new Sharding("local2", 2, 1), new Sharding("local3", 3, 1),
            new Sharding("cluster2", 1, 2), new Sharding("cluster3", 1, 3));

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final ObjectMapper PRETTY = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);

    private final RecorderAdapter adapter;
    private final Config cfg;
    private final Map<String, Integer> counts = new TreeMap<>();
    private final Map<String, Long> millis = new TreeMap<>();
    private final Map<String, Integer> failed = new TreeMap<>();

    private AnswerRecorder(RecorderAdapter adapter, Config cfg) {
        this.adapter = adapter;
        this.cfg = cfg;
    }

    /** Records every case into {@code cfg.out()} and returns the manifest. */
    public static Map<String, Object> record(RecorderAdapter adapter, Config cfg) throws Exception {
        Files.createDirectories(cfg.out());
        return new AnswerRecorder(adapter, cfg).run();
    }

    /** One compressed JSONL file, a line per case. */
    private final class Sink implements AutoCloseable {
        final String name;
        final BufferedWriter w;
        final java.util.Set<String> ids = new java.util.HashSet<>();
        final long t0 = System.nanoTime();

        Sink(String name) throws IOException {
            this.name = name;
            this.w = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(cfg.out().resolve(name + ".jsonl.gz")), 1 << 16),
                    StandardCharsets.UTF_8), 1 << 16);
        }

        void line(String id, Object answer, Object states) throws IOException {
            if (!ids.add(id)) {
                throw new IllegalStateException("two cases called " + id + " in " + name);
            }
            StringBuilder b = new StringBuilder(512);
            b.append("{\"case\":");
            Canon.string(b, id);
            b.append(",\"category\":");
            Canon.string(b, name);
            b.append(",\"answer\":").append(Canon.of(answer));
            if (states != null) {
                b.append(",\"states\":").append(Canon.of(states));
            }
            b.append("}\n");
            w.write(b.toString());
            counts.merge(name, 1, Integer::sum);
            if (answer instanceof Map<?, ?> m && (m.containsKey("failed") || m.containsKey("refused"))) {
                failed.merge(name + (m.containsKey("failed") ? ":failed" : ":refused"), 1, Integer::sum);
            }
        }

        @Override
        public void close() throws IOException {
            w.close();
            millis.put(name, (System.nanoTime() - t0) / 1_000_000);
        }
    }

    private Map<String, Object> run() throws Exception {
        long t0 = System.nanoTime();
        List<PivotCases.Case> plain = new ArrayList<>();
        List<String[]> corpus = corpus();
        int i = 0;
        for (String[] f : corpus) {
            i++;
            plain.add(new PivotCases.Case(String.format("formula/%03d", i), formulaView(f[0])));
            if (!f[0].equals(f[1])) {
                plain.add(new PivotCases.Case(String.format("formula/%03d-rachana", i), formulaView(f[1])));
            }
        }
        plain.addAll(PivotCases.builtIns());
        plain.addAll(PivotCases.structure());
        for (Sharding s : SHARDINGS) {
            try (Sink sink = new Sink("pivot-" + s.name());
                    PivotHost base = adapter.openPivot(new PivotSetup(cfg.rows(), 42, cfg.threads(), s.local(), s.nodes(), false));
                    PivotHost units = adapter.openPivot(new PivotSetup(cfg.rows(), 42, cfg.threads(), s.local(), s.nodes(), true))) {
                for (PivotCases.Case c : plain) {
                    for (String reader : PivotCases.READERS) {
                        ask(sink, c.units() ? units : base, c, reader);
                    }
                }
            }
        }
        try (Sink sink = new Sink("pivot-java"); PivotHost host = adapter.openPivot(new PivotSetup(cfg.rows(), 42, cfg.threads(), 1, 1, false))) {
            i = 0;
            for (String[] f : corpus) {
                i++;
                for (boolean migrated : new boolean[] {false, true}) {
                    if (migrated && f[0].equals(f[1])) {
                        continue;
                    }
                    String text = migrated ? f[1] : f[0];
                    Map<String, Object> one = new LinkedHashMap<>();
                    one.put("formula", text);
                    one.put("java", safe(() -> host.javaFormula(text)));
                    sink.line(String.format("formula-java/%03d%s", i, migrated ? "-rachana" : ""), one, null);
                }
            }
        }
        {
            try (Sink sink = new Sink("pivot-big")) {
                for (Sharding s : List.of(SHARDINGS.get(0), SHARDINGS.get(2))) {
                    try (PivotHost host = adapter.openPivot(new PivotSetup(cfg.bigRows(), 7, cfg.threads(), s.local(), s.nodes(), false))) {
                        for (PivotCases.Case c : PivotCases.big()) {
                            for (String reader : List.of("full", "rowrule")) {
                                Object answer = safe(() -> host.query(reader, c.view(), c.scale()));
                                sink.line(s.name() + "/" + c.id() + "/" + reader, answer, null);
                            }
                        }
                    }
                }
            }
        }
        Path scratch = Files.createTempDirectory("recorder-bi-");
        try (Sink sink = new Sink("bi-answers")) {
            Map<String, Object> files = adapter.biFoundation(scratch.resolve("foundation"), cfg.threads());
            flattenBi(sink, files);
            Map<String, Object> parity = adapter.biParity(scratch.resolve("parity"), cfg.threads());
            for (Map.Entry<String, Object> e : new TreeMap<>(parity).entrySet()) {
                sink.line("bi-parity/" + e.getKey(), e.getValue(), null);
            }
        } finally {
            deleteTree(scratch);
        }
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("label", cfg.label());
        manifest.put("recordedAt", Instant.now().toString());
        manifest.put("adapter", adapter.describe());
        manifest.put("duckThreads", cfg.threads());
        manifest.put("rows", cfg.rows());
        manifest.put("bigRows", cfg.bigRows());
        manifest.put("readers", PivotCases.READERS);
        manifest.put("shardings", SHARDINGS.stream().map(Sharding::name).toList());
        manifest.put("formulasInCorpus", corpus.size());
        manifest.put("javaVersion", System.getProperty("java.version"));
        manifest.put("lines", counts);
        manifest.put("refusedOrFailed", failed);
        manifest.put("millis", millis);
        manifest.put("totalMillis", (System.nanoTime() - t0) / 1_000_000);
        manifest.put("volatileKeysLeftOut", new java.util.TreeSet<>(Canon.VOLATILE));
        Files.writeString(cfg.out().resolve("manifest.json"), PRETTY.writeValueAsString(manifest) + "\n");
        return manifest;
    }

    private static Map<String, Object> formulaView(String formula) {
        return PivotCases.view("rows", List.of("REGION"), "columns", List.of("DESK"), "values", List.of(PivotCases.measure(formula, "F")));
    }

    private void ask(Sink sink, PivotHost host, PivotCases.Case c, String reader) throws IOException {
        String id = c.id() + "/" + reader;
        if (c.op() != null) {
            sink.line(id, safe(() -> host.operation(reader, c.view(), c.op(), c.args())), null);
            return;
        }
        Object answer = safe(() -> host.query(reader, c.view(), c.scale()));
        boolean refused = answer instanceof Map<?, ?> m && (m.containsKey("refused") || m.containsKey("failed"));
        sink.line(id, answer, refused ? null : safe(() -> host.states(reader, c.view())));
    }

    /** BI's files flattened to a line per person and case: {@code bi/<file>/<person>/<case>}; a file of another shape is one line per top key. */
    @SuppressWarnings("unchecked")
    private void flattenBi(Sink sink, Map<String, Object> files) throws IOException {
        for (Map.Entry<String, Object> f : new TreeMap<>(files).entrySet()) {
            String name = f.getKey().replaceAll("\\.json$", "");
            if (f.getValue() instanceof Map<?, ?> top && (name.startsWith("model-") || name.startsWith("report-") || name.startsWith("board-"))) {
                for (Map.Entry<String, Object> person : new TreeMap<>((Map<String, Object>) top).entrySet()) {
                    if (person.getValue() instanceof Map<?, ?> cases) {
                        for (Map.Entry<String, Object> c : new TreeMap<>((Map<String, Object>) cases).entrySet()) {
                            sink.line("bi/" + name + "/" + person.getKey() + "/" + c.getKey(), c.getValue(), null);
                        }
                    } else {
                        sink.line("bi/" + name + "/" + person.getKey(), person.getValue(), null);
                    }
                }
            } else if (f.getValue() instanceof Map<?, ?> top) {
                for (Map.Entry<String, Object> e : new TreeMap<>((Map<String, Object>) top).entrySet()) {
                    sink.line("bi/" + name + "/" + e.getKey(), e.getValue(), null);
                }
            } else {
                sink.line("bi/" + name, f.getValue(), null);
            }
        }
    }

    /** The corpus as {@code [formula as written, formula as asked]}. */
    @SuppressWarnings("unchecked")
    private List<String[]> corpus() throws Exception {
        List<Map<String, String>> given = adapter.formulaCorpus();
        List<String[]> out = new ArrayList<>();
        if (given != null) {
            given.forEach(m -> out.add(new String[] {m.get("formula"), m.getOrDefault("rachana", m.get("formula"))}));
            return out;
        }
        Map<String, Object> m = YAML.readValue(cfg.corpus().toFile(), Map.class);
        for (Object o : (List<Object>) m.get("formulas")) {
            Map<String, Object> e = (Map<String, Object>) o;
            String formula = String.valueOf(e.get("formula"));
            out.add(new String[] {formula, e.get("rachana") == null ? formula : String.valueOf(e.get("rachana"))});
        }
        return out;
    }

    private static Object safe(java.util.concurrent.Callable<Object> c) {
        try {
            return c.call();
        } catch (Throwable t) {
            return Map.of("failed", Map.of("type", t.getClass().getName(), "message", String.valueOf(t.getMessage())));
        }
    }

    private static void deleteTree(Path p) throws IOException {
        try (var s = Files.walk(p)) {
            for (Path x : s.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(x);
            }
        }
    }
}

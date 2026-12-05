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
package com.ash.drishti.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * R2 speed check of the exposure family (R2_ENGINE_SPEED_DESIGN, lane S3: the {@code ccr} engine as {@link RiskSpeedCheckTest} is for
 * {@code market-risk}): one packaged server with Drishti Risk's JARs in {@code lib/engines}, every figure asked in-tree and through the
 * {@code ccr} engine in the same run: the cold open of the date on each path (the bank's scope, nothing opened before: the in-tree official
 * capture at start off), the exposure tree (three rounds, warm), every netting set with paths (two rounds, warm), the SIMM total of every
 * netting set (the first ask of each path apart, then two rounds); p50 and p99 per path, the host's engine asks and cache misses per ask
 * of each phase (Admin, Caches: {@code engines.answers}), the engine's card, the server's resident memory, and the figures compared
 * (whole units as the routes give them; the side-by-side tests compare every double to the bit).
 *
 * <p>The lake: the exposure inputs are not in the shared 100,000-position VaR lake, and a local run holds at most 10,000 trades; so the
 * check reads the counterparty-risk sample day the SIMM side by side builds (one folder, built once, read only: the same lake both tests
 * read), or {@code -Dspeed.ccr-lake=<folder>}: a built lake (its {@code BUILT} stamp, {@code delta/}, {@code connectors/}) holding the
 * exposure inputs (10,000 trades: {@code python tools/drishti.py lake demo --exposure ten-thousand --only counterparty-risk --lake <folder>/delta
 * --data-dir <folder>/data --connectors-dir <folder>/connectors --as-of data --no-signal}, then a {@code BUILT} file). Gated on {@code -Dspeed.exposure=true}; the tier as the side by side ({@code -Dsbs.tier=heap}; default mapped).
 */
@org.junit.jupiter.api.Tag("timing")   // runs alone, after the other lanes (the parent pom's timing-budget-tests; drishti.timing.skip=false in this module)
@Tag("module")
@Tag("module-banking")
class ExposureSpeedCheckTest {

    static final String DATE = SimmSideBySideTest.DATE;
    static PackagedServer server;
    static Path work0;
    static Path folder;

    @BeforeAll
    static void start() throws Exception {
        SideBySide.need(Boolean.getBoolean("speed.exposure"), "no exposure speed check asked (-Dspeed.exposure=true)");
        String jars = SideBySide.riskJars();
        SideBySide.requireRiskJars(jars);
        folder = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("speed-exposure");
        String given = System.getProperty("speed.ccr-lake", "");
        Path lake;
        if (given.isBlank()) {
            lake = PackagedServer.sharedLake();   // the ONE shared lake, read only
        } else {
            lake = Path.of(given);
            SideBySide.need(Files.exists(lake.resolve("BUILT")), "the lake " + lake + " is not built (no BUILT stamp)");
        }
        String tier = System.getProperty("sbs.tier", "");
        Path work = folder.resolve("server-" + (tier.isBlank() ? "mapped" : tier));
        RiskSideBySideTest.deleteTree(work);
        SideBySide.dropJars(Path.of(jars), work);
        Path params = Files.createDirectories(folder.resolve("simm-parameters"));   // the in-tree path's SIMM file: the lake's TOY file
        Files.copy(PackagedServer.REPO.resolve("modules/banking/java/banking-compute/src/test/resources/simm/simm-toy.yaml"), params.resolve("simm-toy.yaml"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Map<String, String> env = new LinkedHashMap<>();
        env.put("DRISHTI_SIMM_PARAMETERS", params.toString());
        if (!tier.isBlank()) {
            env.put("DRISHTI_EXPOSURE_TIER", tier);
        }
        // both opens cold: the in-tree official captures at start off (exposure's and, on a lake with VaR inputs, VaR's)
        env.put("SPRING_APPLICATION_JSON", PackagedServer.JSON.writeValueAsString(Map.of("drishti", Map.of(
                "ccr", Map.of("exposure", Map.of("official", Map.of("on-start", false))),
                "var", Map.of("official", Map.of("on-start", false))))));
        work0 = work;
        server = PackagedServer.start(work, lake, DATE, env);
    }

    @AfterAll
    static void stop() {
        if (server != null) {
            server.close();
        }
    }

    /**
     * i9a heap A0: a failure of the check (an exception or an assertion) writes the speed JSON with the heap's evidence now (the class
     * histogram's top 30 and the Admin caches report) and at the first squeeze line, then is thrown on as it was.
     */
    @org.junit.jupiter.api.extension.RegisterExtension
    static final org.junit.jupiter.api.extension.TestExecutionExceptionHandler HEAP_AT_FAILURE = (context, t) -> {
        if (server != null && folder != null) {
            server.failed(folder.resolve("speed-exposure-" + (System.getProperty("sbs.tier", "").isBlank() ? "mapped" : System.getProperty("sbs.tier")) + ".json"), ExposureSpeedCheckTest.OUT, t);
        }
        throw t;
    };

    /** What the running check measured so far (the speed JSON of a failure starts from it). */
    static Map<String, Object> OUT = new LinkedHashMap<>();

    @Test
    void theEnginePathAgainstInTreeForTheExposureFamily() throws Exception {
        Map<String, Object> out = new LinkedHashMap<>();
        OUT = out;
        out.put("tier", System.getProperty("sbs.tier", "").isBlank() ? "mapped" : System.getProperty("sbs.tier"));
        out.put("rss_mb_start", rssMb());
        out.put("engine_card_start", card());
        List<String> differ = new ArrayList<>();
        // the cold open of each path: the bank's scope, nothing opened before
        JsonNode[] bank = new JsonNode[2];
        int k = 0;
        for (String path : List.of("in-tree", "engine")) {
            long[] c0 = answers();
            long t0 = System.nanoTime();
            bank[k++] = server.get(scope("BANK", path));
            out.put("open_" + key(path) + "_ms", (System.nanoTime() - t0) / 1_000_000);
            if (path.equals("engine")) {
                out.put("open_engine_asks", answers()[0] + answers()[1] - c0[0] - c0[1]);
            }
            out.put("rss_mb_after_" + key(path) + "_open", rssMb());
        }
        same("BANK", bank[0], bank[1], differ);
        out.put("engine_card_after_open", card());
        // the tree (the Exposure Home's left pane), warm: the first ask apart
        Map<String, List<Long>> tree = new LinkedHashMap<>();
        long[] before = answers();
        List<String> sets = new ArrayList<>();
        for (int round = 0; round < 3; round++) {
            JsonNode[] tr = new JsonNode[2];
            int i = 0;
            for (String path : List.of("in-tree", "engine")) {
                long t1 = System.nanoTime();
                tr[i++] = server.get("/api/v1/risk/exposure/tree?asOf=" + DATE + "&path=" + path);
                tree.computeIfAbsent(path, x -> new ArrayList<>()).add((System.nanoTime() - t1) / 1_000_000);
            }
            if (round == 0) {
                Map<String, String> a = new LinkedHashMap<>();
                nodes(tr[0], a, sets);
                Map<String, String> b = new LinkedHashMap<>();
                nodes(tr[1], b, new ArrayList<>());
                if (!a.equals(b)) {
                    differ.add("tree: " + a.size() + " nodes in-tree, " + b.size() + " engine, not equal; first " + firstDifference(a, b));
                }
                out.put("tree_nodes", a.size());
            }
        }
        perAsk(out, "tree", before, 3);
        for (String path : List.of("in-tree", "engine")) {
            out.put("tree_first_ms_" + path, tree.get(path).get(0));
            out.put("tree_p50_ms_" + path, pct(tree.get(path).subList(1, tree.get(path).size()), 0.50));
        }
        // every netting set with paths, warm (the tree's first round opened nothing new: the date is open on both paths)
        out.put("netting_sets", sets.size());
        Map<String, List<Long>> nset = new LinkedHashMap<>();
        before = answers();
        for (int round = 0; round < 2; round++) {
            for (String s : sets) {
                JsonNode[] a = new JsonNode[2];
                int i = 0;
                for (String path : List.of("in-tree", "engine")) {
                    long t1 = System.nanoTime();
                    a[i++] = server.get(scope("NSET:" + s, path));
                    nset.computeIfAbsent(path, x -> new ArrayList<>()).add((System.nanoTime() - t1) / 1_000_000);
                }
                if (round == 0) {
                    same("NSET:" + s, a[0], a[1], differ);
                }
            }
        }
        perAsk(out, "nset", before, 2 * Math.max(1, sets.size()));
        for (String path : List.of("in-tree", "engine")) {
            out.put("nset_p50_ms_" + path, pct(nset.get(path), 0.50));
            out.put("nset_p99_ms_" + path, pct(nset.get(path), 0.99));
        }
        // the SIMM total of every netting set: the first ask of each path apart (SIMM's inputs read), then two rounds. Only an answered ask
        // (status 200 on both paths) is timed: a refusal is not a SIMM figure, and a bar over refusals would be vacuous (C22).
        Map<String, List<Long>> simm = new LinkedHashMap<>();
        int simmAnswered = 0;
        String simmWhy = null;
        before = answers();
        for (int round = 0; round < 2; round++) {
            for (String s : sets) {
                String[] text = new String[2];
                long[] ms = new long[2];
                int i = 0;
                for (String path : List.of("in-tree", "engine")) {
                    long t1 = System.nanoTime();
                    PackagedServer.Answer r = server.send("GET", "/api/v1/risk/simm?asOf=" + DATE + "&nettingSet=" + enc(s) + "&path=" + path);
                    ms[i] = (System.nanoTime() - t1) / 1_000_000;
                    text[i] = r.status() == 200 ? r.json().path("IM_COLLECT").asText() + "/" + r.json().path("IM_POST").asText()
                            : "status " + r.status() + " " + r.text().substring(0, Math.min(120, r.text().length()));
                    i++;
                }
                boolean answered = !text[0].startsWith("status") && !text[1].startsWith("status");
                if (!answered && simmWhy == null) {
                    simmWhy = s + ": in-tree " + text[0] + "; engine " + text[1];
                }
                if (!answered) {
                    continue;
                }
                i = 0;
                for (String path : List.of("in-tree", "engine")) {
                    if (!out.containsKey("simm_first_ms_" + path)) {
                        out.put("simm_first_ms_" + path, ms[i]);
                    } else {
                        simm.computeIfAbsent(path, x -> new ArrayList<>()).add(ms[i]);
                    }
                    i++;
                }
                if (round == 0) {
                    simmAnswered++;
                    if (!text[0].equals(text[1])) {
                        differ.add("SIMM " + s + ": in-tree " + text[0] + ", engine " + text[1]);
                    }
                }
            }
        }
        perAsk(out, "simm", before, 2 * Math.max(1, sets.size()));
        out.put("simm_answered", simmAnswered);
        if (simmWhy != null) {
            out.put("simm_first_refusal", simmWhy);
        }
        for (String path : List.of("in-tree", "engine")) {
            out.put("simm_p50_ms_" + path, pct(simm.get(path), 0.50));
            out.put("simm_p99_ms_" + path, pct(simm.get(path), 0.99));
        }
        List<String> missed = bars(out);
        out.put("bars_missed", missed);
        out.put("bars_met", missed.isEmpty());
        out.put("figures_differ", differ.size());
        out.put("rss_mb_end", rssMb());
        out.put("engine_card_end", card());
        long[] all = answers();
        out.put("engine_answers_hits", all[0]);
        out.put("engine_answers_misses", all[1]);
        out.put("engine_answers_bytes", all[2]);
        out.put("heap_first_85", server.pressure() == null ? "none: the heap never passed the squeeze line" : server.pressure());   // i9a heap A0
        String line = PackagedServer.JSON.writeValueAsString(out);
        System.out.println("exposure speed check: " + line + "; first differences " + differ.stream().limit(5).toList());
        Files.writeString(folder.resolve("speed-exposure-" + out.get("tier") + ".json"), line + "\n");
        assertThat(sets).as("netting sets with paths").isNotEmpty();
        assertThat(differ).as("figures that differ between the paths").isEmpty();
        if (Boolean.parseBoolean(System.getProperty("speed.bars", "true"))) {
            assertThat(missed).as("the D3 bars (owner 2026-11-29; missed: the exposure and SIMM routes are engine by default in config/engines/*.yaml, CCR's other outputs stay in-tree)").isEmpty();
        }
    }

    /** D3 bar: a warm netting set answer's p99 on the engine path, ms ({@code -Dspeed.bar.nset-p99-ms}). */
    static final long BAR_NSET_P99_MS = Long.getLong("speed.bar.nset-p99-ms", 100);
    /** D3 bar: a warm tree answer on the engine path, ms (every warm round; {@code -Dspeed.bar.tree-ms}). */
    static final long BAR_TREE_MS = Long.getLong("speed.bar.tree-ms", 500);
    /** D3 bar: the first ask of the date after the prepare, ms ({@code -Dspeed.bar.first-ms}). */
    static final long BAR_FIRST_MS = Long.getLong("speed.bar.first-ms", 1000);
    /** D3: warm asks (netting set and SIMM, p50) accepted up to this many times in-tree ({@code -Dspeed.bar.ratio}), with a small slack for a 1 ms in-tree. */
    static final double BAR_RATIO = Double.parseDouble(System.getProperty("speed.bar.ratio", "2.0"));

    /**
     * The SIMM total p50 the owner accepted on the engine, as an absolute ceiling whatever the in-tree time (2026-11-30, i9a: 20 ms at the
     * 10K lake; 2026-12-04, i9c: the engine route's 31 to 38 ms against in-tree 11 to 12 ms). It replaces the 2x bar for SIMM.
     * owner 2026-12-04: SIMM engine p50 <= 45 ms accepted (quiet 31-38 ms); speed work in i9d
     */
    static final long SIMM_ACCEPTED_MS = Long.getLong("speed.simm.accepted-ms", 45);
    static final long BAR_SLACK_MS = 5;

    /** The bars (plan I9A_ANALYSIS section 4, decision D3) against the numbers the run put in {@code out}; the words of each bar missed. */
    private static List<String> bars(Map<String, Object> out) {
        List<String> missed = new ArrayList<>();
        bar(missed, "first ask after prepare (open_engine_ms)", num(out, "open_engine_ms"), BAR_FIRST_MS);
        bar(missed, "warm netting set p99 (nset_p99_ms_engine)", num(out, "nset_p99_ms_engine"), BAR_NSET_P99_MS);
        bar(missed, "tree (tree_p50_ms_engine, the warm rounds' median)", num(out, "tree_p50_ms_engine"), BAR_TREE_MS);
        ratio(missed, "netting set p50", num(out, "nset_p50_ms_engine"), num(out, "nset_p50_ms_in-tree"));
        if (num(out, "simm_answered") <= 0) {                           // C22: no SIMM figure was answered, so no SIMM bar was measured: say it
            missed.add("SIMM total p50 not measured: no netting set answered SIMM on both paths (the lake needs the sensitivities and DRISHTI_SIMM_PARAMETERS; first "
                    + "refusal " + out.get("simm_first_refusal") + ")");
        } else {
            long simm = num(out, "simm_p50_ms_engine");
            bar(missed, "SIMM total p50 (simm_p50_ms_engine, the accepted ceiling)", simm, SIMM_ACCEPTED_MS);
        }
        return missed;
    }

    private static long num(Map<String, Object> out, String k) {
        return out.get(k) instanceof Number n ? n.longValue() : -1;
    }

    private static void bar(List<String> missed, String what, long ms, long limit) {
        if (ms < 0 || ms > limit) {
            missed.add(what + " " + ms + " ms over " + limit + " ms");
        }
    }

    private static void ratio(List<String> missed, String what, long engine, long inTree) {
        if (engine < 0 || inTree < 0 || engine > BAR_RATIO * inTree + BAR_SLACK_MS) {
            missed.add(what + ": engine " + engine + " ms against in-tree " + inTree + " ms, over " + BAR_RATIO + "x");
        }
    }

    /** The scope route's figures in whole units and its peak date. */
    private static void same(String what, JsonNode in, JsonNode en, List<String> differ) {
        for (String f : ExposureSideBySideTest.FIGURES) {
            if (!in.path(f).asText().equals(en.path(f).asText())) {
                differ.add(what + " " + f + ": in-tree " + in.path(f) + ", engine " + en.path(f));
            }
        }
    }

    /** Every node of a tree answer by scope (EPE, peak PFE, peak EE, its tenor, the EE line); the netting sets with paths in order. */
    private static void nodes(JsonNode n, Map<String, String> out, List<String> sets) {
        if (n.has("scope")) {
            String s = n.path("scope").asText();
            out.put(s, n.path("epe").asText() + "/" + n.path("peakPfe").asText() + "/" + n.path("peakEe").asText() + "/" + n.path("peakPfeTenor").asText()
                    + "/" + n.path("ee"));
            if (s.startsWith("NSET:") && !n.path("noPaths").asBoolean() && !sets.contains(s.substring(5))) {
                sets.add(s.substring(5));
            }
        }
        for (String child : List.of("groups", "children")) {
            for (JsonNode c : n.path(child)) {
                nodes(c, out, sets);
            }
        }
    }

    private static String firstDifference(Map<String, String> a, Map<String, String> b) {
        for (Map.Entry<String, String> e : a.entrySet()) {
            if (!e.getValue().equals(b.get(e.getKey()))) {
                return e.getKey() + ": in-tree " + e.getValue() + ", engine " + b.get(e.getKey());
            }
        }
        return "engine has more: " + b.keySet().stream().filter(x -> !a.containsKey(x)).limit(3).toList();
    }

    /** The host's engine asks and cache misses per ask of a phase, from the answer cache's counters before and after. */
    private static void perAsk(Map<String, Object> out, String phase, long[] before, int asks) throws Exception {
        long[] after = answers();
        long n = after[0] + after[1] - before[0] - before[1];
        out.put(phase + "_engine_asks_per", Math.round(100.0 * n / Math.max(1, asks)) / 100.0);
        out.put(phase + "_misses_per", Math.round(100.0 * (after[1] - before[1]) / Math.max(1, asks)) / 100.0);
    }

    /** The answer cache's hits, misses and bytes (Admin, Caches: {@code engines.answers}). */
    private static long[] answers() throws Exception {
        for (JsonNode c : server.get("/api/v1/admin/caches").path("caches")) {
            if (c.path("name").asText().equals("engines.answers")) {
                return new long[] {c.path("hits").asLong(), c.path("misses").asLong(), c.path("bytes").asLong(-1)};
            }
        }
        return new long[] {0, 0, -1};
    }

    /** The ccr engine's Admin card: state, isolation, sessions, memory. */
    private static Map<String, Object> card() throws Exception {
        for (JsonNode e : server.get("/api/v1/admin/engines/host").path("engines")) {
            if (e.path("id").asText().equals("ccr")) {
                Map<String, Object> m = new LinkedHashMap<>();
                for (String k : List.of("state", "isolation", "sessions", "memoryBytes", "sessionStates")) {
                    if (e.has(k)) {
                        m.put(k, PackagedServer.JSON.convertValue(e.get(k), Object.class));
                    }
                }
                return m;
            }
        }
        return Map.of();
    }

    private static String scope(String s, String path) {
        return "/api/v1/risk/exposure/scope?scope=" + enc(s) + "&asOf=" + DATE + "&path=" + path;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String key(String path) {
        return path.equals("in-tree") ? "in_tree" : "engine";
    }

    private static long pct(List<Long> xs, double q) {
        if (xs == null || xs.isEmpty()) {
            return -1;
        }
        List<Long> s = new ArrayList<>(xs);
        Collections.sort(s);
        return s.get(Math.min(s.size() - 1, (int) Math.ceil(q * s.size()) - 1));
    }

    private static long rssMb() throws IOException {
        for (String l : Files.readAllLines(Path.of("/proc/" + server.pid() + "/status"))) {
            if (l.startsWith("VmRSS:")) {
                return Long.parseLong(l.replaceAll("[^0-9]", "")) / 1024;
            }
        }
        return -1;
    }
}

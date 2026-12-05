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
 * R2 speed check (docs/plans/R2_CUT_PLAN.md step 4a, owner: 100,000 positions are enough): one packaged server over a lake of
 * {@code tools/bench/vargen.py} P&amp;L vectors ({@code -Dspeed.positions}, one OTC trade a position, 509 scenarios, on the shared lake's last date) with
 * Drishti Risk's JARs in {@code lib/engines}; the VaR headline asked in-tree and through the {@code market-risk} engine: the first open of
 * the date on each path, then every node of the management hierarchy warm (two rounds) and the leaf nodes (books: their parts are
 * positions, the leaf headline's cost), p50 and p99 per path, the server's resident memory before and after the engine opens the date, and
 * the figures compared (VaR and ES of every node asked equal between the paths). Gated on {@code -Dspeed.positions}; the tier as the side
 * by side ({@code -Dsbs.tier=heap}; default mapped); the heap by {@code -Dsbs.xmx}. One heavy job: never with another speed run.
 *
 * <p>R2_ENGINE_SPEED_DESIGN step 0: both opens are cold (in-tree's start-up capture and preload off); the host's engine asks and cache
 * misses per headline of each phase (Admin, Caches: {@code engines.answers}); the engine's card (sessions, memory) after the open and at
 * the end; with sign-in on ({@code -Dspeed.second-viewer}, default on) a desk-limited second viewer's first ask, figures and alternation
 * with the administrator; {@code -Dspeed.gate=true} asserts the i8 flip gate (no figure differs, every page family within the page bar);
 * the design's section 6 is reported as the i9 targets ({@code i9_targets_not_met}). A warm repeat of the bank headline that misses the
 * host's answer cache stops the run at once (the partial JSON says why).
 */
@org.junit.jupiter.api.Tag("timing")   // runs alone, after the other lanes (the parent pom's timing-budget-tests; drishti.timing.skip=false in this module)
@Tag("module")
@Tag("module-banking")
class RiskSpeedCheckTest {

    static final String DATE = PackagedServer.SHARED_AS_OF;   // the shared lake's last date: its reference data, scenario FX and limits are there
    static int positions;
    static Path folder;
    static PackagedServer server;
    static Path work0;
    /** The server's start (packaged server up and answering), in ms: part of the run's wall time, reported with the phases. */
    static long startMs;
    /** {@code -Dspeed.gate=true}: the i8 R2 flip gate asserted (figures, page families: {@link #gate}); section 6 is reported as i9's. */
    static final boolean GATE = Boolean.getBoolean("speed.gate");
    /** {@code -Dspeed.second-viewer} (default on): sign-in on, and a desk-limited second viewer asks after the administrator. */
    /**
     * {@code -Dspeed.pages=true}: the end-to-end page answers of the risk page families on the engine path (the owner's page goals, not a
     * gate: 95 % within 300 ms, 99 % within 600 ms, none beyond 1.5 s): the bank, desk and book headlines, the VaR tree, a book's positions,
     * a position page, the role Homes; p95, p99 and max per family and every page over 1.5 s.
     */
    static final boolean PAGES = Boolean.getBoolean("speed.pages");
    static final boolean SECOND_VIEWER = Boolean.parseBoolean(System.getProperty("speed.second-viewer", "true"));
    static final String SECRET = "speed-check-secret-that-is-at-least-32-bytes";
    static final String DESK = "DESK-000";
    static final String DESK_RULE = "DESK = '" + DESK + "'";

    /**
     * The speed check's lake: the demo lake and the vargen P&amp;L vectors loaded into it, built once under {@link PackagedServer#buildLake}'s lock
     * and stamps (PreparedDateTest builds it through this too, in its own folder). {@code shared}: the folder holding the built lake/ and vargen/ (-Dspeed.lake: one shared copy).
     */
    static Path buildSpeedLake(Path folder, Path shared, int positions) throws Exception {
        // -Dspeed.lake: a folder holding a built lake/ and vargen/ (one shared copy, read only: lake data is data); none: built here once
        Path lake = shared.resolve("lake");
        PackagedServer.buildLake(lake);
        Path vargen = shared.resolve("vargen");
        if (!Files.exists(vargen.resolve("LOADED"))) {
            run(folder.resolve("vargen.log"), System.getProperty("speed.python", "python3"), PackagedServer.REPO.resolve("tools/bench/vargen.py").toString(),
                    "--out", vargen.toString(), "--positions", Integer.toString(positions), "--portfolios", "300", "--dates", DATE, "--big-baskets", "0",
                    "--kinds", "pnl-vector,var-limit");
            // the date's scenario sets stay the shared lake's (its HS-509 of 509 days, the vectors' length, and its stress set): a load of
            // scenario-set replaces the whole date and dropped the stress set whose scenario-PV rows the date keeps, a date the host
            // refuses (DRS-5203) and answers from the day before while the engine answered the date (i9c drill: DRS-1022 on a leaf)
            Map<String, String> keys = Map.of("pnl-vector", "VECTOR_ID", "var-limit", "LIMIT_ID");
            for (String kind : List.of("var-limit", "pnl-vector")) {
                run(folder.resolve("load-" + kind + ".log"), PackagedServer.lakePython(), PackagedServer.REPO.resolve("tools/drishti.py").toString(), "lake",
                        "build", "--from", vargen.resolve(kind).toString(), "--pack", PackagedServer.REPO.resolve("modules/banking/packs/market-risk").toString(),
                        "--connector", "risk-store", "--kind", kind, "--key", keys.get(kind), "--mode", "overwrite-dates", "--lake",
                        lake.resolve("delta").toString(), "--engine", "java", "-q");
            }
            Files.writeString(vargen.resolve("LOADED"), "loaded\n");
        }
        return lake;
    }

    @BeforeAll
    static void start() throws Exception {
        positions = Integer.getInteger("speed.positions", 0);
        SideBySide.need(positions > 0 && positions <= 100_000, "no speed check asked (-Dspeed.positions, at most 100,000)");
        String jars = SideBySide.riskJars();
        SideBySide.requireRiskJars(jars);
        folder = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("speed-" + positions);
        Path lake = buildSpeedLake(folder, System.getProperty("speed.lake", "").isBlank() ? folder : Path.of(System.getProperty("speed.lake")), positions);
        String tier = System.getProperty("sbs.tier", "");
        Path work = folder.resolve("server-" + (tier.isBlank() ? "mapped" : tier));
        RiskSideBySideTest.deleteTree(work);
        SideBySide.dropJars(Path.of(jars), work);
        Map<String, String> env = new LinkedHashMap<>();
        env.put("DRISHTI_MODULE_BANKING_VAR_SYSTEM_BASKETS_SEED", "");                 // the sample's baskets name sample positions: none here
        if (!tier.isBlank()) {
            env.put("DRISHTI_VAR_TIER", tier);
        }
        // no memory setting over the heap (design S2): each path takes the room its shipped settings give it on this -Xmx
        // the cold open of both paths (R2_ENGINE_SPEED_DESIGN step 0): in-tree's start-up capture and its preload of the date before off
        env.put("DRISHTI_VAR_PRELOAD_PREVIOUS_DATE", "false");
        if (PAGES) {                                                    // the pages that read VaR figures inside Drishti ask the engine
            env.put("DRISHTI_VAR_CONSUMERS_ROUTE", "engine");
            env.put("DRISHTI_HOMES_ROLES_*", String.join(",", HomesSideBySideTest.HOMES));
        }
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("var", Map.of("official", Map.of("on-start", false)));
        if (PAGES) {    // the Homes' cut-off snapshot (MeasureSnapshotJob) would ask the engine in the measured phases: the host's counters
            settings.put("homes", Map.of("cutoff", "23:59"));   // are every caller's; the Home pages still answer on demand
        }
        if (SECOND_VIEWER) {                                            // sign-in on: an administrator and a desk-limited second viewer
            settings.put("security", Map.of("enabled", true, "secret", SECRET, "registered-users-only", false, "roles", Map.of(
                    "speed-admin", Map.of("kinds", List.of("*"), "raw", true, "admin", true),
                    "speed-desk", Map.of("kinds", List.of("*"), "raw", true, "rows", Map.of("pnl-vector", DESK_RULE, "scenario-pv", DESK_RULE)))));
        }
        env.put("SPRING_APPLICATION_JSON", PackagedServer.JSON.writeValueAsString(Map.of("drishti", settings)));
        work0 = work;
        long s0 = System.nanoTime();
        server = PackagedServer.start(work, lake, DATE, env, SECOND_VIEWER ? bearer("speed-admin", "speed-admin") : null);
        startMs = (System.nanoTime() - s0) / 1_000_000;
    }

    @AfterAll
    static void stop() {
        if (server != null) {
            server.close();
        }
    }

    private static void run(Path log, String... cmd) throws IOException, InterruptedException {
        Files.createDirectories(log.getParent());
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(PackagedServer.REPO.toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
        Path home = log.getParent();   // the caller's folder (PreparedDateTest calls through buildSpeedLake with its own), never the static one
        pb.environment().put("DRISHTI_DATA_DIR", home.resolve("data").toString());
        pb.environment().put("DRISHTI_TMP_DIR", home.resolve("tmp").toString());
        Process p = pb.start();
        if (!p.waitFor(60, java.util.concurrent.TimeUnit.MINUTES) || p.exitValue() != 0) {
            p.destroyForcibly();
            throw new IllegalStateException(String.join(" ", cmd) + " failed: see " + log);
        }
    }

    /**
     * i9a heap A0: a failure of the check (an exception or an assertion) writes the speed JSON with the heap's evidence now (the class
     * histogram's top 30 and the Admin caches report) and at the first squeeze line, then is thrown on as it was.
     */
    @org.junit.jupiter.api.extension.RegisterExtension
    static final org.junit.jupiter.api.extension.TestExecutionExceptionHandler HEAP_AT_FAILURE = (context, t) -> {
        if (server != null && folder != null) {
            server.failed(folder.resolve("speed-" + (System.getProperty("sbs.tier", "").isBlank() ? "mapped" : System.getProperty("sbs.tier")) + ".json"), RiskSpeedCheckTest.OUT, t);
        }
        throw t;
    };

    /** What the running check measured so far (the speed JSON of a failure starts from it). */
    static Map<String, Object> OUT = new LinkedHashMap<>();

    @Test
    void theEnginePathAgainstInTreeAtSpeedPositions() throws Exception {
        long started = System.nanoTime();
        Map<String, Object> out = new LinkedHashMap<>();
        OUT = out;
        out.put("positions", positions);
        out.put("tier", System.getProperty("sbs.tier", "").isBlank() ? "mapped" : System.getProperty("sbs.tier"));
        out.put("server_start_ms", startMs);
        out.put("rss_mb_start", rssMb());
        out.put("engine_card_start", card());
        long t0 = System.nanoTime();                                       // the cold open of each path: nothing opened the date before
        JsonNode bank = server.get(headline("MGMT~BANK", "in-tree"));
        out.put("open_in_tree_ms", (System.nanoTime() - t0) / 1_000_000);
        out.put("rss_mb_after_in_tree_open", rssMb());
        // both paths answer the date asked: a host that refused the date (its inputs) answers the day before, never compared with the
        // engine's date (figures and parts of two dates)
        if (!DATE.equals(bank.path("businessDate").asText())) {
            throw new AssertionError("the in-tree path answers " + bank.path("businessDate").asText() + " for " + DATE + ": "
                    + bank.path("warnings") + " (the speed lake's inputs of the date)");
        }
        long[] c0 = answers();
        t0 = System.nanoTime();
        server.get(headline("MGMT~BANK", "engine"));
        out.put("open_engine_ms", (System.nanoTime() - t0) / 1_000_000);
        out.put("open_engine_asks", answers()[0] + answers()[1] - c0[0] - c0[1]);
        out.put("rss_mb_after_engine_open", rssMb());
        out.put("engine_card_after_open", card());
        twoDatesWarm(out);
        // fail fast: a warm repeat of the same headline must come from the host's answer cache (a cache that cannot keep the date's
        // index makes every ask a miss, and the run would take most of an hour before it said so)
        long[] w0 = answers();
        for (int i = 0; i < 2; i++) {
            server.get(headline("MGMT~BANK", "engine"));
        }
        long[] w1 = answers();
        double warmMisses = (w1[1] - w0[1]) / 2.0;
        double warmAsks = (w1[0] + w1[1] - w0[0] - w0[1]) / 2.0;
        out.put("warm_repeat_misses_per", warmMisses);
        out.put("warm_repeat_asks_per", warmAsks);                      // more than a headline's 4: another caller asked meanwhile
        cacheState(out, "after_open");
        if (warmMisses > 0) {
            Files.writeString(folder.resolve("speed-" + out.get("tier") + ".partial.json"), PackagedServer.JSON.writeValueAsString(out) + "\n");
            throw new AssertionError("the host's answer cache misses on a warm repeat of the bank headline (" + warmMisses + " misses and " + warmAsks
                    + " asks per headline (more than 4: another caller asked meanwhile), cache " + out.get("cache_after_open") + "): stopped before the phases; " + out);
        }
        List<String> nodes = new ArrayList<>();
        List<String> leaves = new ArrayList<>();
        for (JsonNode n : server.get("/api/v1/risk/var/tree?hierarchy=MGMT&asOf=" + DATE + "&path=in-tree").path("nodes")) {
            (n.path("level").asText().equals("book") ? leaves : nodes).add(n.path("id").asText());   // books expand into positions: the leaves
        }
        int innerAsked = Integer.getInteger("speed.nodes", nodes.size());   // a profiling run may ask fewer inner nodes (the scripted run: all)
        if (innerAsked < nodes.size()) {
            nodes = new ArrayList<>(nodes.subList(0, innerAsked));
        }
        out.put("opens_done_ms", (System.nanoTime() - started) / 1_000_000);
        out.put("nodes", nodes.size());
        out.put("leaves", leaves.size());
        List<String> differ = new ArrayList<>();
        for (String path : List.of("in-tree", "engine")) {                 // a warm-up round of the inner nodes on each path
            for (String id : nodes) {
                server.get(headline(id, path));
            }
        }
        out.put("warmup_done_ms", (System.nanoTime() - started) / 1_000_000);
        Map<String, List<Long>> inner = new LinkedHashMap<>();
        Map<String, List<Long>> leaf = new LinkedHashMap<>();
        Map<String, List<Long>> tree = new LinkedHashMap<>();
        long[] before = answers();                                          // the host's engine asks and misses per headline (warm inner)
        for (int round = 0; round < 2; round++) {
            for (String id : nodes) {
                compare(id, inner, differ);
            }
        }
        perAsk(out, "inner", before, 2 * nodes.size());
        out.put("inner_done_ms", (System.nanoTime() - started) / 1_000_000);
        List<String> sample = leaves.subList(0, Math.min(leaves.size(), Integer.getInteger("speed.leaves", 200)));
        before = answers();
        for (String id : sample) {
            compare(id, leaf, differ);
        }
        perAsk(out, "leaf", before, sample.size());
        out.put("leaf_done_ms", (System.nanoTime() - started) / 1_000_000);
        for (String path : List.of("in-tree", "engine")) {
            out.put("inner_p50_ms_" + path, pct(inner.get(path), 0.50));
            out.put("inner_p99_ms_" + path, pct(inner.get(path), 0.99));
            out.put("leaf_p50_ms_" + path, pct(leaf.get(path), 0.50));
            out.put("leaf_p99_ms_" + path, pct(leaf.get(path), 0.99));
        }
        out.put("leaf_asked", sample.size());
        before = answers();
        for (int round = 0; round < 3; round++) {                           // the tree of the hierarchy (the explorer's left pane), warm
            JsonNode[] tr = new JsonNode[2];
            int i = 0;
            for (String path : List.of("in-tree", "engine")) {
                long t1 = System.nanoTime();
                tr[i++] = server.get("/api/v1/risk/var/tree?hierarchy=MGMT&asOf=" + DATE + "&path=" + path);
                tree.computeIfAbsent(path, k -> new ArrayList<>()).add((System.nanoTime() - t1) / 1_000_000);
            }
            if (round == 0) {
                Map<String, String> a = new LinkedHashMap<>();
                tr[0].path("nodes").forEach(n -> a.put(n.path("id").asText(), n.path("var").asText() + "/" + n.path("es").asText()));
                Map<String, String> b = new LinkedHashMap<>();
                tr[1].path("nodes").forEach(n -> b.put(n.path("id").asText(), n.path("var").asText() + "/" + n.path("es").asText()));
                if (!a.equals(b)) {
                    differ.add("tree: " + a.size() + " rows in-tree, " + b.size() + " engine, not equal");
                }
                out.put("tree_rows", a.size());
            }
        }
        perAsk(out, "tree", before, 3);
        for (String path : List.of("in-tree", "engine")) {
            out.put("tree_first_ms_" + path, tree.get(path).get(0));
            out.put("tree_p50_ms_" + path, pct(tree.get(path), 0.50));
        }
        out.put("phases_done_ms", (System.nanoTime() - started) / 1_000_000);
        Files.writeString(folder.resolve("speed-" + out.get("tier") + ".partial.json"), PackagedServer.JSON.writeValueAsString(out) + "\n");
        if (SECOND_VIEWER) {
            try {
                secondViewer(out, nodes, differ);
            } catch (RuntimeException e) {
                out.put("viewer2_error", e.getMessage());
                differ.add("second viewer: " + e.getMessage());
            }
        }
        if (PAGES) {
            pages(out, nodes, leaves);
        }
        out.put("figures_differ", differ.size());
        out.put("rss_mb_end", rssMb());
        out.put("engine_card_end", card());
        // which linear algebra the engine bound at start (OpenBLAS, or Java with the reason): the engine's own log line
        out.put("linear_algebra", Files.readString(work0.resolve("server.log")).lines().filter(l -> l.contains("linear algebra:"))
                .map(l -> l.substring(l.indexOf("linear algebra:"))).findFirst().orElse("not logged"));
        long[] all = answers();
        out.put("engine_answers_hits", all[0]);
        out.put("engine_answers_misses", all[1]);
        out.put("engine_answers_bytes", all[2]);
        cacheState(out, "end");
        out.put("heap_first_85", server.pressure() == null ? "none: the heap never passed the squeeze line" : server.pressure());   // i9a heap A0
        List<String> gate = gate(out);
        out.put("gate_failed", gate);
        out.put("i9_targets_not_met", i9Targets(out));
        String line = PackagedServer.JSON.writeValueAsString(out);
        System.out.println("speed check: " + line + "; first differences " + differ.stream().limit(5).toList());
        Files.writeString(folder.resolve("speed-" + out.get("tier") + ".json"), line + "\n");
        assertThat(differ).as("VaR and ES that differ between the paths").isEmpty();
        if (GATE) {
            assertThat(gate).as("the i8 R2 flip gate (R2_CUT_PLAN gate brief: figures, pages)").isEmpty();
        }
    }

    /**
     * The second viewer (a desk-limited row rule) after the administrator: their first engine ask (a session of their own when the engine
     * runs per viewer), their figures against in-tree's for the same person, then the two viewers alternating on one node.
     */
    private static void secondViewer(Map<String, Object> out, List<String> nodes, List<String> differ) throws Exception {
        String desk = bearer("speed-desk-viewer", "speed-desk");
        long[] c0 = answers();
        long t0 = System.nanoTime();
        JsonNode e = server.get(headline("MGMT~BANK", "engine"), desk);
        out.put("viewer2_first_engine_ms", (System.nanoTime() - t0) / 1_000_000);
        out.put("viewer2_first_engine_asks", answers()[0] + answers()[1] - c0[0] - c0[1]);
        out.put("viewer2_sessions_after", card().get("sessions"));
        // in-tree restricts a viewer by node levels (drishti.var.access), never by a kind's row rule: the same rows in-tree are the desk's
        // own node, asked by the administrator (the engine's bank of the desk-limited viewer is the VaR of exactly the desk's rows)
        JsonNode t = server.get(headline("MGMT~" + DESK, "in-tree"));
        for (String f : List.of("var", "es", "trades")) {
            if (!t.path(f).asText().equals(e.path(f).asText())) {
                differ.add("second viewer MGMT~BANK (the rows of " + DESK + ") " + f + ": in-tree MGMT~" + DESK + " " + t.path(f) + ", engine " + e.path(f));
            }
        }
        out.put("viewer2_trades", e.path("trades").asLong());
        List<Long> alternate = new ArrayList<>();
        String node = "MGMT~BANK";                                     // a node both viewers see (each sees their own rows of it)
        for (int i = 0; i < 20; i++) {                                // two viewers in turn (hot: 1 as shipped): never a reopen
            long t1 = System.nanoTime();
            if (i % 2 == 0) {
                server.get(headline(node, "engine"), desk);
            } else {
                server.get(headline(node, "engine"));
            }
            alternate.add((System.nanoTime() - t1) / 1_000_000);
        }
        out.put("viewer2_alternate_ms", alternate);
    }

    /** The page families' answer times on the engine path: p95, p99 and max per family, and each page over 1.5 s with its words. */
    private static void pages(Map<String, Object> out, List<String> nodes, List<String> leaves) throws Exception {
        Map<String, List<String>> families = new LinkedHashMap<>();
        families.put("headline_bank", java.util.Collections.nCopies(20, headline("MGMT~BANK", "engine")));
        List<String> desks = new ArrayList<>();
        for (JsonNode n : server.get("/api/v1/risk/var/tree?hierarchy=MGMT&asOf=" + DATE + "&path=in-tree").path("nodes")) {
            if (n.path("level").asText().equals("desk")) {
                desks.add(headline(n.path("id").asText(), "engine"));
            }
        }
        families.put("headline_desk", desks);
        List<String> books = leaves.subList(0, Math.min(leaves.size(), 100)).stream().map(b -> headline(b, "engine")).toList();
        families.put("headline_book", books);
        families.put("tree", java.util.Collections.nCopies(5, "/api/v1/risk/var/tree?hierarchy=MGMT&asOf=" + DATE + "&path=engine"));
        families.put("book_positions", leaves.subList(0, Math.min(leaves.size(), 50)).stream().map(b -> "/api/v1/risk/var/scope/contributions?scope="
                + URLEncoder.encode("NODE:" + b, StandardCharsets.UTF_8) + "&asOf=" + DATE + "&path=engine").toList());
        List<String> positionPages = new ArrayList<>();
        for (String b : leaves.subList(0, Math.min(leaves.size(), 5))) {
            JsonNode c = server.get("/api/v1/risk/var/scope/contributions?scope=" + URLEncoder.encode("NODE:" + b, StandardCharsets.UTF_8) + "&asOf="
                    + DATE + "&path=in-tree");
            for (int i = 0; i < Math.min(4, c.path("rows").size()); i++) {
                positionPages.add("/api/v1/views/position/" + URLEncoder.encode(c.path("rows").get(i).path("key").asText(), StandardCharsets.UTF_8)
                        .replace("%7E", "~") + "?asOf=" + DATE);                      // a path keeps '~' as it is (the server refuses it encoded)
            }
        }
        families.put("position", positionPages);
        List<String> homes = new ArrayList<>();
        for (String h : HomesSideBySideTest.HOMES) {
            for (String t : HomesSideBySideTest.TABLES) {
                homes.add("/api/v1/homes/" + h + "/tables/" + t);
            }
        }
        families.put("home", homes);
        Map<String, Object> result = new LinkedHashMap<>();
        List<String> slow = new ArrayList<>();
        for (Map.Entry<String, List<String>> f : families.entrySet()) {
            List<Long> ms = new ArrayList<>();
            int refused = 0;
            for (String q : f.getValue()) {
                long t0 = System.nanoTime();
                PackagedServer.Answer a = server.send("GET", q);
                long t = (System.nanoTime() - t0) / 1_000_000;
                if (a.status() != 200) {
                    refused++;
                    if (refused == 1) {
                        result.put(f.getKey() + "_refused_example", a.status() + " " + a.text().substring(0, Math.min(200, a.text().length())));
                    }
                    continue;
                }
                ms.add(t);
                if (t > 1_500) {
                    slow.add(f.getKey() + " " + t + " ms " + q);
                }
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("pages", ms.size());
            m.put("refused", refused);
            m.put("p95", pct(ms, 0.95));
            m.put("p99", pct(ms, 0.99));
            m.put("max", ms.isEmpty() ? -1 : Collections.max(ms));
            m.put("within_300", ms.isEmpty() ? null : Math.round(1000.0 * ms.stream().filter(x -> x <= 300).count() / ms.size()) / 10.0);
            result.put(f.getKey(), m);
        }
        result.put("over_1500", slow);
        out.put("pages", result);
    }

    /**
     * The i8 R2 flip gate this run measures (the owner, 2026-11-28: decent, not maximal speed): no figure differs; every page family warm
     * within 2 s at p99 and at its slowest (the bar {@code 2s}), or, failing that, within 3 s at p99 (the bar {@code 3s}, the owner's
     * fallback); the bar met is in the result ({@code page_bar}). The owner's aspirational goals (p95 300 ms, p99 600 ms, max 1.5 s) are
     * reported per family ({@code aspirational}), not required. "No ask waits on an open after a start or a load" is PreparedDateTest's.
     */
    @SuppressWarnings("unchecked")
    private static List<String> gate(Map<String, Object> o) {
        List<String> f = new ArrayList<>();
        if (((Number) o.get("figures_differ")).intValue() != 0) {
            f.add("figures differ");
        }
        if (!(o.get("pages") instanceof Map<?, ?> pages)) {
            f.add("pages not measured (-Dspeed.pages=true)");
            o.put("page_bar", "not measured");
            return f;
        }
        boolean two = true;
        boolean three = true;
        List<String> slow = new ArrayList<>();
        for (Map.Entry<?, ?> e : pages.entrySet()) {
            if (!(e.getValue() instanceof Map<?, ?> m) || !(m.get("p99") instanceof Number p99)) {
                continue;
            }
            long max = ((Number) m.get("max")).longValue();
            if (((Number) m.get("pages")).intValue() == 0) {
                slow.add(e.getKey() + ": no page answered (" + m.get("refused") + " refused)");
                two = false;
                three = false;
                continue;
            }
            if (p99.longValue() > 2_000 || max > 2_000) {
                two = false;
                slow.add(e.getKey() + " p99 " + p99 + " ms, max " + max + " ms");
            }
            if (p99.longValue() > 3_000) {
                three = false;
            }
            ((Map<String, Object>) m).put("aspirational", ((Number) m.get("p95")).longValue() <= 300 && p99.longValue() <= 600 && max <= 1_500);
        }
        if (o.get("viewer2_alternate_ms") instanceof List<?> alt && !alt.isEmpty()) {   // two viewers of one date in turn (gate pre-read 5)
            long max = alt.stream().mapToLong(x -> ((Number) x).longValue()).max().orElse(0);
            if (max > 2_000) {
                two = false;
                slow.add("two viewers in turn: max " + max + " ms");
            }
            if (max > 3_000) {
                three = false;
            }
        }
        o.put("page_bar", two ? "2s" : three ? "3s" : "none");
        if (!three) {
            f.add("pages beyond the 3 s fallback bar: " + slow);
        }
        return f;
    }

    /**
     * R2_ENGINE_SPEED_DESIGN section 6, reported as the i9 targets (not the i8 gate): each criterion this run measures that is not met, in
     * words; a criterion not measured here is listed as such.
     */
    private static List<String> i9Targets(Map<String, Object> o) {
        List<String> f = new ArrayList<>();
        bound(f, o, "inner_p50", 1.2, 5);
        bound(f, o, "inner_p99", 1.5, 15);
        bound(f, o, "leaf_p50", 1.2, 5);
        bound(f, o, "leaf_p99", 1.5, 15);
        bound(f, o, "tree_p50", 1.2, 0);
        long cold = num(o, "open_engine_ms");
        if (cold > 5_000 || cold > 2 * num(o, "open_in_tree_ms")) {
            f.add("cold open " + cold + " ms: at most 5,000 and 2 x in-tree's " + num(o, "open_in_tree_ms"));
        }
        if (o.containsKey("viewer2_first_engine_ms") && num(o, "viewer2_first_engine_ms") > 1_000) {
            f.add("second viewer's first ask " + o.get("viewer2_first_engine_ms") + " ms: at most 1,000");
        }
        if (!o.containsKey("viewer2_first_engine_ms")) {
            f.add("second viewer not measured (-Dspeed.second-viewer=false)");
        }
        if (((Number) o.get("inner_asks_per")).doubleValue() > 4 || ((Number) o.get("inner_misses_per")).doubleValue() > 0) {
            f.add("host asks per warm inner headline " + o.get("inner_asks_per") + ", misses " + o.get("inner_misses_per") + ": at most 4, 0");
        }
        long inTree = num(o, "rss_mb_after_in_tree_open");
        long engine = num(o, "rss_mb_after_engine_open") - inTree;
        if (engine > 0.15 * inTree) {
            f.add("resident memory: the engine path adds " + engine + " MB to in-tree's " + inTree + " MB: at most 15 %");
        }
        Object mem = o.get("engine_card_end") instanceof Map<?, ?> m ? m.get("memoryBytes") : null;
        if (!(mem instanceof Number n) || n.longValue() > 200L << 20) {
            f.add("engine heap held for the date " + mem + " bytes: at most 200 MB");
        }
        for (String k : List.of("first_ask_after_start_ms", "first_ask_after_load_ms", "ask_while_preparing_ms", "reopen_ms")) {
            if (!o.containsKey(k)) {
                f.add(k + " not measured by this run");
            }
        }
        return f;
    }

    /** {@code name}_ms_engine at most {@code factor} x in-tree, or in-tree + {@code plus} ms (when plus is not 0). */
    private static void bound(List<String> f, Map<String, Object> o, String name, double factor, long plus) {
        long in = num(o, name + "_ms_in-tree");
        long en = num(o, name + "_ms_engine");
        double limit = Math.max(factor * in, plus == 0 ? 0 : in + plus);
        if (en > limit) {
            f.add(name + " " + en + " ms against in-tree " + in + " ms: at most " + (long) limit);
        }
    }

    private static long num(Map<String, Object> o, String k) {
        return o.get(k) instanceof Number n ? n.longValue() : Long.MAX_VALUE;
    }

    /** The host's engine asks and cache misses per headline of a phase, from the answer cache's counters before and after. */
    private static void perAsk(Map<String, Object> out, String phase, long[] before, int headlines) throws Exception {
        long[] after = answers();
        long asks = after[0] + after[1] - before[0] - before[1];
        out.put(phase + "_asks_per", Math.round(100.0 * asks / Math.max(1, headlines)) / 100.0);
        out.put(phase + "_misses_per", Math.round(100.0 * (after[1] - before[1]) / Math.max(1, headlines)) / 100.0);
    }

    /**
     * The answer cache's hits, misses, bytes, maximum, entries, evictions and answers larger than its maximum (Admin, Caches:
     * {@code engines.answers}).
     */
    private static long[] answers() throws Exception {
        for (JsonNode c : server.get("/api/v1/admin/caches").path("caches")) {
            if (c.path("name").asText().equals("engines.answers")) {
                return new long[] {c.path("hits").asLong(), c.path("misses").asLong(), c.path("sizeBytes").asLong(-1), c.path("limitBytes").asLong(-1),
                    c.path("entries").asLong(-1), c.path("stats").path("evictions").asLong(-1), c.path("stats").path("oversized").asLong(-1)};
            }
        }
        return new long[] {0, 0, -1, -1, -1, -1, -1};
    }

    /** The answer cache's state in the result: bytes, maximum, entries, evictions, oversized answers. */
    private static void cacheState(Map<String, Object> out, String when) throws Exception {
        long[] a = answers();
        out.put("cache_" + when, Map.of("mb", a[2] >> 20, "max_mb", a[3] >> 20, "entries", a[4], "evictions", a[5], "oversized", a[6]));
    }

    /** The engine's Admin card: state, isolation, sessions, memory, and each session's stage when the host reports one. */
    @SuppressWarnings("unchecked")
    /**
     * i9a: the market-risk engine with the newest date and the date before warm (its prepare-previous at start: snapshot.hot 2, both books
     * mapped from their kept images): its memoryBytes, the dates open and the heap after a full collection, waited for up to 120 s; a lake
     * with one date says so.
     */
    private static void twoDatesWarm(Map<String, Object> out) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        long t0 = System.nanoTime();
        List<String> ready = List.of();
        for (long until = System.nanoTime() + 120_000_000_000L; System.nanoTime() < until; Thread.sleep(1000)) {
            ready = readyDates();
            if (ready.size() >= 2) {
                break;
            }
        }
        m.put("dates_ready", ready);
        m.put("waited_ms", (System.nanoTime() - t0) / 1_000_000);
        if (ready.size() < 2) {
            m.put("note", "fewer than two dates warm after 120 s: the lake holds one date, or the date before was not prepared (server.log: "
                    + "\"the date before the newest\")");
        }
        Map<String, Object> card = card();
        m.put("memory_bytes", card.get("memoryBytes"));
        m.put("sessions", card.get("sessions"));
        m.put("heap_after_gc_mb", server.heapAfterGcMb());
        out.put("market_risk_two_dates_warm", m);
    }

    /** The business dates of the market-risk engine's ready sessions. */
    private static List<String> readyDates() throws Exception {
        List<String> out = new java.util.ArrayList<>();
        for (JsonNode e : server.get("/api/v1/admin/engines/host").path("engines")) {
            if (e.path("id").asText().equals("market-risk")) {
                for (JsonNode st : e.path("sessionStates")) {
                    String snap = st.path("snapshot").asText();
                    if ("ready".equals(st.path("state").asText()) && !out.contains(snap)) {
                        out.add(snap);
                    }
                }
            }
        }
        return out;
    }

    private static Map<String, Object> card() throws Exception {
        for (JsonNode e : server.get("/api/v1/admin/engines/host").path("engines")) {
            if (e.path("id").asText().equals("market-risk")) {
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

    /** A signed token for {@code user} holding {@code role} (the server's own format: HS256 over the shared secret). */
    static String bearer(String user, String role) {
        try {
            java.util.Base64.Encoder b64 = java.util.Base64.getUrlEncoder().withoutPadding();
            String h = b64.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
            String c = b64.encodeToString(PackagedServer.JSON.writeValueAsBytes(Map.of("sub", user, "roles", List.of(role),
                    "exp", java.time.Instant.now().getEpochSecond() + 6 * 3600)));
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return "Bearer " + h + "." + c + "." + b64.encodeToString(mac.doFinal((h + "." + c).getBytes(StandardCharsets.US_ASCII)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void compare(String id, Map<String, List<Long>> times, List<String> differ) throws IOException, InterruptedException {
        JsonNode[] a = new JsonNode[2];
        int i = 0;
        for (String path : List.of("in-tree", "engine")) {
            long t0 = System.nanoTime();
            a[i++] = server.get(headline(id, path));
            times.computeIfAbsent(path, k -> new ArrayList<>()).add((System.nanoTime() - t0) / 1_000_000);
        }
        for (String f : List.of("var", "es", "trades")) {
            if (!a[0].path(f).asText().equals(a[1].path(f).asText())) {
                differ.add(id + " " + f + ": in-tree " + a[0].path(f) + ", engine " + a[1].path(f));
            }
        }
    }

    private static String headline(String id, String path) {
        return "/api/v1/risk/var/scope?scope=" + URLEncoder.encode("NODE:" + id, StandardCharsets.UTF_8) + "&asOf=" + DATE + "&path=" + path;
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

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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The pack lifecycle on the server as installed (docs/architecture/LIFECYCLE.md section 3), with the VaR proof: the market-risk pack's VaR
 * mnemonic ({@code var-result}, {@code VRES BANK}) answers the bank's 1-day 99% VaR 167,372,692 and ES 210,131,972 (250 scenarios, USD,
 * 2026-09-30); suspended, the same request is {@code 503 DRS-1037} naming the pack; resumed, it answers again, bit for bit as before (the
 * whole scenario P&L vector compared exactly, not only the rounded headline): nothing was reloaded or recomputed differently. A resume of a
 * running pack is {@code 409 DRS-1036}; every transition is in the audit.
 *
 * <p>The engine switch under load (i9b D1, review D1, owner Q1: drain before unmap): the market-risk engine is switched off through the
 * switch ledger (Admin &rarr; Engines, {@code POST /api/v1/admin/engines}) while VaR asks (headlines and contributions, each warmed
 * to a figure first) run on the engine path on four threads. The server lives through it; every ask finishes or is refused in words (a code and a sentence, never a
 * 500); what the engine mapped is released only once the calls are drained ({@code pinnedCalls} and {@code pinnedBytes} back to 0, no
 * JVM fatal error); switched on again, the same ask answers the same VaR as before. The class's own server is the reason it may switch
 * an engine off: the lane's shared servers serve other classes at the same time.
 */
@Tag("module")
@Tag("module-banking")
class PackagedPackLifecycleTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath();
    static final String VAR = "/api/v1/entities/var-result/BANK/raw";

    static PackagedServer server;

    @BeforeAll
    static void start() throws Exception {
        Path lake = PackagedServer.sharedLake();   // the ONE shared lake, read only
        Path work = FOLDER.resolve("server-lifecycle");
        deleteTree(work);
        // the 250-day window of the headline (the golden test asks for the whole set): the default window, so the variable is removed
        server = PackagedServer.start(work, lake, "2026-09-30", Map.of("DRISHTI_MODULE_BANKING_VAR_WINDOW", ""));
    }

    @AfterAll
    static void stop() throws IOException {
        if (server != null) {
            server.close();
        }
        deleteTree(FOLDER.resolve("server-lifecycle"));
    }

    @Test
    void suspendThenResumeAnswersTheSameVarBitForBit() throws Exception {
        PackagedServer.Answer before = server.send("GET", VAR);
        assertThat(before.status()).as(before.text()).isEqualTo(200);
        JsonNode record = before.json();
        assertThat(Math.round(record.findValue("VAR").asDouble())).as("headline VaR").isEqualTo(167_372_692L);
        assertThat(Math.round(record.findValue("ES").asDouble())).as("headline ES").isEqualTo(210_131_972L);
        JsonNode pnl = record.findValue("PNL");
        assertThat(pnl).as("the scope's scenario P&L vector").isNotNull();
        assertThat(pnl.size()).as("one P&L per scenario").isPositive();

        PackagedServer.Answer suspend = server.send("POST", "/api/v1/admin/packs/market-risk/lifecycle/suspend");
        assertThat(suspend.status()).as(suspend.text()).isEqualTo(200);
        assertThat(suspend.json().path("state").asText()).isEqualTo("SUSPENDED");

        PackagedServer.Answer during = server.send("GET", VAR);
        assertThat(during.status()).as(during.text()).isEqualTo(503);
        assertThat(during.json().path("code").asText()).isEqualTo("DRS-1037");
        assertThat(during.json().path("detail").asText()).contains("market-risk is suspended");
        assertThat(server.send("GET", "/api/v1/admin/packs/market-risk/health").json().path("status").asText()).isEqualTo("SUSPENDED");

        PackagedServer.Answer again = server.send("POST", "/api/v1/admin/packs/market-risk/lifecycle/suspend");
        assertThat(again.status()).as("suspend of a suspended pack").isEqualTo(409);
        assertThat(again.json().path("code").asText()).isEqualTo("DRS-1036");

        PackagedServer.Answer resume = server.send("POST", "/api/v1/admin/packs/market-risk/lifecycle/resume");
        assertThat(resume.status()).as(resume.text()).isEqualTo(200);
        assertThat(resume.json().path("state").asText()).isEqualTo("RUNNING");

        PackagedServer.Answer after = server.send("GET", VAR);
        assertThat(after.status()).as(after.text()).isEqualTo(200);
        assertThat(Math.round(after.json().findValue("VAR").asDouble())).isEqualTo(167_372_692L);
        assertThat(Math.round(after.json().findValue("ES").asDouble())).isEqualTo(210_131_972L);
        JsonNode pnlAfter = after.json().findValue("PNL");
        for (int i = 0; i < pnl.size(); i++) {
            assertThat(Double.doubleToRawLongBits(pnlAfter.get(i).asDouble())).as("scenario " + i + " bit for bit")
                    .isEqualTo(Double.doubleToRawLongBits(pnl.get(i).asDouble()));
        }
        assertThat(Double.doubleToRawLongBits(after.json().findValue("VAR").asDouble())).isEqualTo(Double.doubleToRawLongBits(record.findValue("VAR").asDouble()));
        assertThat(Double.doubleToRawLongBits(after.json().findValue("ES").asDouble())).isEqualTo(Double.doubleToRawLongBits(record.findValue("ES").asDouble()));

        JsonNode audit = server.send("GET", "/api/v1/admin/audit?subject=pack/market-risk&limit=20").json();
        assertThat(audit.toString()).contains("pack-suspend").contains("pack-resume").contains("pack-suspend-refused");
        JsonNode graph = server.send("GET", "/api/v1/admin/lifecycle/graph").json();
        assertThat(graph.path("cycle").size()).isZero();
        assertThat(graph.path("nodes").toString()).contains("pack:market-risk");
    }

    static final String ENGINE = "market-risk";

    /** One ask of the load and its answer. */
    record Asked(String ask, PackagedServer.Answer answer, long at) {}

    static String headline(String date, String ccy) {
        return "/api/v1/risk/var/scope?scope=NODE%3AMGMT~BANK&asOf=" + date + "&ccy=" + ccy + "&path=engine";
    }

    /** An answer of the engine path is a figure or a refusal in words: a code (DRS- or ENG-) and a sentence; never a server error. */
    static void answeredOrRefusedInWords(String what, PackagedServer.Answer a) {
        if (a.status() == 200) {
            assertThat(a.json().has("var")).as(what + ": a figure: " + a.text()).isTrue();
            return;
        }
        assertThat(a.status()).as(what + ": a refusal, never a server error: " + a.text()).isIn(404, 409, 423, 429, 503);
        assertThat(a.text()).as(what + ": the refusal carries its code").containsPattern("(DRS|ENG)-\\d{4}");
        String words = a.json().path("detail").asText(a.json().path("message").asText(""));
        assertThat(words.strip().length()).as(what + ": the refusal says why in words: " + a.text()).isGreaterThan(15);
        assertThat(a.text()).as(what + ": no stack trace in the words").doesNotContain("Exception").doesNotContain("\tat ");
    }

    @Test
    void anEngineSwitchedOffWhileAsksRunDrainsBeforeItUnmapsAndAnswersAgainWhenOn() throws Exception {
        // the figure before: the engine path, the date warm
        JsonNode before = null;
        long ready = System.currentTimeMillis() + 180_000;
        while (before == null) {
            PackagedServer.Answer a = server.exchange("GET", headline("2026-09-30", "USD"), null);
            if (a.status() == 200) {
                before = a.json();
            } else if (System.currentTimeMillis() > ready) {
                throw new AssertionError("the engine path never answered before the switch: " + a.text());
            } else {
                Thread.sleep(2000);
            }
        }
        // asks on four threads, the switch 1.5 s into them
        java.util.List<Asked> answers = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
        // the load: asks the engine answers with a figure (each warmed to 200 first, through any prepare), so calls are in flight at the switch
        java.util.List<String> asks = new java.util.ArrayList<>();
        for (String ask : java.util.List.of(headline("2026-09-30", "USD"), headline("2026-09-30", "EUR"), headline("2026-09-29", "USD"),
                "/api/v1/risk/var/scope/contributions?scope=NODE%3AMGMT~BANK&asOf=2026-09-30&parametric=false&path=engine")) {
            PackagedServer.Answer w = server.exchange("GET", ask, null);
            if (w.status() == 200) {
                asks.add(ask);
            } else {
                System.out.println("D1 drain: not in the load (" + w.status() + "): " + ask + ": " + w.text().substring(0, Math.min(200, w.text().length())));
            }
        }
        assertThat(asks).as("asks the engine answers with a figure before the switch").isNotEmpty();
        long switchedAt = Long.MAX_VALUE;
        java.util.concurrent.ExecutorService load = java.util.concurrent.Executors.newFixedThreadPool(4);
        java.util.List<java.util.concurrent.Future<?>> running = new java.util.ArrayList<>();
        for (int t = 0; t < 4; t++) {
            int first = t;
            running.add(load.submit(() -> {
                for (int i = first; !stop.get(); i++) {
                    String ask = asks.get(i % asks.size());
                    PackagedServer.Answer a = server.send("GET", ask);
                    answers.add(new Asked(ask, a, System.nanoTime()));
                }
                return null;
            }));
        }
        Thread.sleep(1500);
        String off = "{\"reason\":\"D1 drain proof: switched off under load\",\"changes\":[{\"engine\":\"" + ENGINE
                + "\",\"on\":false}],\"withDependents\":true}";
        switchedAt = System.nanoTime();
        PackagedServer.Answer switched = server.exchange("POST", "/api/v1/admin/engines", off);
        assertThat(switched.status()).as("the switch-off through the ledger: " + switched.text()).isEqualTo(200);
        java.util.List<String> turned = new java.util.ArrayList<>();
        switched.json().path("outcomes").forEach(o -> turned.add(o.path("engine").asText()));
        assertThat(turned).as("the outcomes name the engine switched off").contains(ENGINE);
        // the asks keep coming for three seconds after the switch: refused in words while it is off
        long watchEnd = System.currentTimeMillis() + 3000;
        int maxPinnedCalls = 0;
        while (System.currentTimeMillis() < watchEnd) {
            JsonNode card = server.send("GET", "/api/v1/admin/engines/" + ENGINE + "/lifecycle").json();
            maxPinnedCalls = Math.max(maxPinnedCalls, card.path("pinnedCalls").asInt());
            if (card.path("pinnedCalls").asInt() > 0) {
                assertThat(card.path("pinnedBytes").asLong()).as("a pinned generation says what it keeps mapped: " + card).isGreaterThanOrEqualTo(0L);
                assertThat(card.path("health").toString()).as("its health says pinned").contains("pinned");
            }
            Thread.sleep(100);
        }
        stop.set(true);
        for (java.util.concurrent.Future<?> f : running) {
            f.get(6, java.util.concurrent.TimeUnit.MINUTES);                  // an ask in flight finishes or is refused: none hangs
        }
        load.shutdownNow();
        System.out.println("D1 drain under load: " + answers.size() + " asks, most calls pinned at once " + maxPinnedCalls + ", statuses "
                + answers.stream().collect(java.util.stream.Collectors.groupingBy(x -> x.answer().status(), java.util.TreeMap::new, java.util.stream.Collectors.counting())));
        answers.stream().filter(x -> x.answer().status() != 200).map(x -> x.answer().status() + " " + x.answer().json().path("code").asText()
                + " " + x.answer().json().path("detail").asText()).distinct().limit(8).forEach(w -> System.out.println("D1 drain refusal: " + w));
        for (int i = 0; i < answers.size(); i++) {
            answeredOrRefusedInWords("ask " + i + " " + answers.get(i).ask(), answers.get(i).answer());
        }
        long at = switchedAt;
        assertThat(answers.stream().filter(x -> x.at() < at && x.answer().status() == 200).count()).as("figures answered before the switch: the load ran on the engine").isPositive();
        assertThat(answers.stream().filter(x -> x.answer().status() != 200).count()).as("asks after the switch were refused (it took effect)").isPositive();
        // released only after the drain: nothing pinned once the calls have ended, the server alive, no fatal error of the JVM
        long released = System.currentTimeMillis() + 60_000;
        JsonNode card = server.send("GET", "/api/v1/admin/engines/" + ENGINE + "/lifecycle").json();
        while ((card.path("pinnedCalls").asInt() > 0 || card.path("pinnedBytes").asLong() > 0) && System.currentTimeMillis() < released) {
            Thread.sleep(500);
            card = server.send("GET", "/api/v1/admin/engines/" + ENGINE + "/lifecycle").json();
        }
        assertThat(card.path("pinnedCalls").asInt()).as("no call holds the switched-off generation: " + card).isZero();
        assertThat(card.path("pinnedBytes").asLong()).as("its mappings were released after the drain: " + card).isZero();
        assertThat(card.path("lifecycle").asText()).as("switched off: " + card).isNotEqualTo("RUNNING");
        assertThat(server.send("GET", "/actuator/health/readiness").status()).as("the server lives through the switch").isEqualTo(200);
        try (var s = Files.list(FOLDER.resolve("server-lifecycle"))) {
            assertThat(s.map(x -> x.getFileName().toString()).filter(n -> n.startsWith("hs_err")).toList()).as("no fatal error of the JVM").isEmpty();
        }
        answeredOrRefusedInWords("an ask while off", server.send("GET", headline("2026-09-30", "USD")));
        // on again: the same ask answers the same figure
        StringBuilder on = new StringBuilder("{\"reason\":\"D1 drain proof: on again\",\"changes\":[");
        for (int i = 0; i < turned.size(); i++) {
            on.append(i == 0 ? "" : ",").append("{\"engine\":\"").append(turned.get(i)).append("\",\"on\":true}");
        }
        on.append("],\"withNeeds\":true}");
        PackagedServer.Answer back = server.exchange("POST", "/api/v1/admin/engines", on.toString());
        assertThat(back.status()).as("switched on again: " + back.text()).isEqualTo(200);
        JsonNode after = null;
        long again = System.currentTimeMillis() + 180_000;
        while (after == null) {
            PackagedServer.Answer a = server.exchange("GET", headline("2026-09-30", "USD"), null);
            if (a.status() == 200) {
                after = a.json();
            } else if (System.currentTimeMillis() > again) {
                throw new AssertionError("the engine path did not answer after it was switched on again: " + a.text());
            } else {
                answeredOrRefusedInWords("an ask while it starts again", a);
                Thread.sleep(2000);
            }
        }
        for (String f : java.util.List.of("var", "es", "trades")) {
            assertThat(after.path(f).asText()).as(f + " after the engine was switched off and on").isEqualTo(before.path(f).asText());
        }
        assertThat(server.send("GET", "/api/v1/admin/engines/" + ENGINE + "/lifecycle").json().path("lifecycle").asText()).isEqualTo("RUNNING");
    }

    static void deleteTree(Path p) throws IOException {
        if (Files.isDirectory(p)) {
            try (var s = Files.walk(p)) {
                for (Path x : s.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.delete(x);
                }
            }
        }
    }
}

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
package com.ash.drishtiplatform.framework.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.testkit.EngineFaultJar;
import com.ash.drishtiplatform.framework.testkit.ModuleFaultDmod;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

/**
 * The fault drill's packaged cases (i9b review sections 1 and 7; the fault mini-drill F1-F12, the cases that run on a server): the test-only
 * engines of {@link EngineFaultJar} dropped into an install's {@code lib/engines} with their engine files, on the server's own start. Written
 * first (red until lane L2 gave each engine a bounded lifecycle gate):
 * <ul>
 *   <li>F3 / T-D2-2 (B1): an engine whose {@code init} hangs for ever; the server is ready, that engine ends FAILED {@code ENG-1017}
 *       "did not start within", and its neighbour answers.</li>
 *   <li>F10 (MODULE-GUARD): the test-only fault modules of {@link ModuleFaultDmod} in the install's {@code modules} folder; a route of one
 *       of them throws an Error: contained, counted, the module's routes taken out for the cool-down and tried again; its neighbour and
 *       the server's readiness answer throughout.</li>
 * <li>MK-3 F5: a child server of -Xmx256m, an engine that allocates past the ceiling: ENG-5002, not an out-of-memory error, the neighbour answering
 *       throughout; with {@code retain} the engine ends ENG-5027 and the neighbour still answers.</li>
 *   <li>MK-7 F7 (middle case): the BLAS probe child dies ({@code drishti.native.probe-entry}, test profile only): ready, DEGRADED in words.</li>
 * </ul>
 * F5's host-level twin is {@code QuarantineFreesSessionsTest} (drishti-engine-host); F8 (switch-off mid-ask) is
 * {@code PackagedPackLifecycleTest}; LEDGER-START (B2) is {@code LedgerStartTest} (lane B2); F12 (an i9a data folder under the i9b server)
 * is not here yet. An own server, because the start itself is what is tested (boot): the fault JAR and the fault modules must never be on a lane server.
 */
@Tag("kernel")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class EngineFaultsTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("engine-faults");
    static final ObjectMapper JSON = new ObjectMapper();
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** An install home holding the fault JAR in lib/engines and the engine files of both engines (the committed config's engine files beside them). */
    static void home(Path work, int startTimeoutSeconds) throws IOException {
        home(work, startTimeoutSeconds, new String[0]);
    }

    /** As {@link #home(Path, int)}, the faulty engine's file with {@code faultyLimits} more lines under {@code limits:}. */
    static void home(Path work, int startTimeoutSeconds, String... faultyLimits) throws IOException {
        home(work, startTimeoutSeconds, true, faultyLimits);
    }

    /** As above; {@code faultModules} false leaves the fault modules out (the lean child has no module at all). */
    static void home(Path work, int startTimeoutSeconds, boolean faultModules, String... faultyLimits) throws IOException {
        EngineFaultJar.build(Files.createDirectories(work.resolve("lib/engines")));
        if (faultModules) {
            ModuleFaultDmod.build(Files.createDirectories(work.resolve("modules")));          // PackagedServer.start adds the install's packages beside them
        }
        Path engines = Files.createDirectories(work.resolve("config/engines"));
        try (Stream<Path> s = Files.list(PackagedServer.REPO.resolve("config/engines"))) {
            for (Path f : s.toList()) {
                Files.createSymbolicLink(engines.resolve(f.getFileName()), f);       // the committed engine files, linked as every test server has them
            }
        }
        for (String id : java.util.List.of(EngineFaultJar.FAULTY, EngineFaultJar.NEIGHBOUR)) {
            Files.writeString(engines.resolve(id + ".yaml"), EngineFaultJar.engineFile(id, startTimeoutSeconds,
                    id.equals(EngineFaultJar.FAULTY) ? faultyLimits : new String[0]));
        }
    }

    /** One request with its own short bound: a red test says what did not answer, it never waits the fixture's five minutes. */
    record Quick(int status, JsonNode json, String text) {
        static Quick of(PackagedServer server, String method, String path, String body) throws Exception {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(server.base + path)).timeout(Duration.ofSeconds(30));
            if (body != null) {
                b.header("Content-Type", "application/json");
            }
            HttpResponse<String> r = HTTP.send(b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                    .build(), HttpResponse.BodyHandlers.ofString());
            JsonNode j;
            try {
                j = JSON.readTree(r.body().isBlank() ? "{}" : r.body());
            } catch (IOException e) {
                j = JSON.createObjectNode();
            }
            return new Quick(r.statusCode(), j, r.body());
        }
    }

    static JsonNode hostCard(PackagedServer server, String id) throws Exception {
        for (JsonNode e : Quick.of(server, "GET", "/api/v1/admin/engines/host", null).json().path("engines")) {
            if (e.path("id").asText().equals(id)) {
                return e;
            }
        }
        return JSON.createObjectNode().put("state", "absent");
    }

    static final String ASK = "/api/v1/engines/" + EngineFaultJar.NEIGHBOUR + "/outputs/result?fault=ok";

    /** F7 (test-only): a main class every JDK has that ends non-zero on the probe's arguments (javac: "file not found", exit 2): the child that dies. */
    static final String DYING_PROBE = "com.sun.tools.javac.Main";

    private static PackagedServer server;
    private static String readyMinutesBefore;

    /** The one own server of the class: an engine whose init hangs, the fault modules, a cool-down of 5 s for a failed surface. */
    @BeforeAll
    static void start() throws Exception {
        Path lake = PackagedServer.sharedLake();
        Path work = FOLDER.resolve("hang");
        PackagedServer.deleteTree(work);
        home(work, 5);
        readyMinutesBefore = System.getProperty("sbs.ready.minutes");
        System.setProperty("sbs.ready.minutes", "3");                   // a start that never gets ready says so in 3 minutes, not 10
        try {
            server = PackagedServer.start(work, lake, "2026-09-30",
                    Map.of("DRISHTI_ENGINE_FAULT_INIT", "hang", "DRISHTI_MODULES_GUARD_COOL_DOWN", "5s", "DRISHTI_ENGINES_OPENBLAS_ENABLED", "true",
                            "SPRING_PROFILES_ACTIVE", "test", "DRISHTI_NATIVE_PROBE_ENTRY", DYING_PROBE), null, false);
        } catch (IllegalStateException notReady) {
            restoreReadyMinutes();
            throw new AssertionError("the server never became ready with engine-fault's init hanging (the host's start holds the listener): "
                    + notReady.getMessage().lines().findFirst().orElse(""), notReady);
        }
    }

    @AfterAll
    static void stop() throws Exception {
        try {
            if (stuck != null) {
                stuck.close();
            }
            if (small != null) {
                small.close();
            }
            if (server != null) {
                server.close();
            }
        } finally {
            restoreReadyMinutes();
        }
    }

    private static void restoreReadyMinutes() {
        if (readyMinutesBefore == null) {
            System.clearProperty("sbs.ready.minutes");
        } else {
            System.setProperty("sbs.ready.minutes", readyMinutesBefore);
        }
    }

    @Test
    void aHangingEngineInitNeverStopsTheStartNorItsNeighbour() throws Exception {
        assertThat(Quick.of(server, "GET", "/actuator/health/readiness", null).status()).as("the server is ready with an engine whose init hangs").isEqualTo(200);
        long until = System.currentTimeMillis() + 90_000;                // the engine's bound is 5 s: its late start is FAILED well inside 90 s
        JsonNode faulty = hostCard(server, EngineFaultJar.FAULTY);
        while (!"failed".equals(faulty.path("state").asText()) && System.currentTimeMillis() < until) {
            Thread.sleep(1000);
            faulty = hostCard(server, EngineFaultJar.FAULTY);
        }
        assertThat(faulty.path("state").asText()).as("engine-fault is FAILED, not starting for ever: " + faulty).isEqualTo("failed");
        assertThat(faulty.path("code").asText()).isEqualTo("ENG-1017");
        assertThat(faulty.path("words").asText()).contains("did not start within");
        JsonNode neighbour = hostCard(server, EngineFaultJar.NEIGHBOUR);
        assertThat(neighbour.path("state").asText()).as("the neighbour runs: " + neighbour).isEqualTo("running");
        Quick answer = Quick.of(server, "GET", ASK, null);
        assertThat(answer.status()).as("the neighbour answers: " + answer.text()).isEqualTo(200);
        assertThat(answer.text()).contains("ok");
        assertThat(Quick.of(server, "GET", "/api/v1/admin/health", null).status()).as("Admin's health answers").isEqualTo(200);
    }

    /** F7, the middle case: the BLAS probe child dies; the server is ready and Health says DEGRADED in words, the Java maths serving. */
    @Test
    void aDyingBlasProbeChildLeavesTheServerReadyAndDegradedInWords() throws Exception {
        assertThat(Quick.of(server, "GET", "/actuator/health/readiness", null).status()).as("ready with a probe child that dies").isEqualTo(200);
        long until = System.currentTimeMillis() + 90_000;
        String health = Quick.of(server, "GET", "/api/v1/admin/health", null).text();
        while (!health.contains("did not pass its check in a child process") && System.currentTimeMillis() < until) {
            Thread.sleep(1000);
            health = Quick.of(server, "GET", "/api/v1/admin/health", null).text();
        }
        assertThat(health).as("Admin's health says it in words").contains("did not pass its check in a child process").contains("Java maths in use");
        assertThat(health).contains("DEGRADED");
        assertThat(Quick.of(server, "GET", "/actuator/health/readiness", null).status()).isEqualTo(200);
    }

    private static String call(String module, String mode) {
        return "/api/v1/" + module + "/call?mode=" + mode;
    }

    private static Quick moduleHealth() throws Exception {
        return Quick.of(server, "GET", "/api/v1/admin/modules/" + ModuleFaultDmod.FAULTY + "/health", null);
    }

    @Test
    void aModuleRouteErrorIsContainedAndTheModuleComesBack() throws Exception {
        String f = ModuleFaultDmod.FAULTY;
        String ok = ModuleFaultDmod.NEIGHBOUR;
        // 1. both modules answer
        Quick first = Quick.of(server, "GET", call(f, "ok"), null);
        assertThat(first.status()).as("the fault module is loaded; its row: " + Quick.of(server, "GET", "/api/v1/admin/modules", null).text()).isEqualTo(200);
        assertThat(Quick.of(server, "GET", call(ok, "ok"), null).status()).isEqualTo(200);
        // 2. a flood of bad inputs never fails a module
        for (int i = 0; i < 20; i++) {
            assertThat(Quick.of(server, "GET", call(f, "bad"), null).status()).as("bad input #" + i).isEqualTo(400);
        }
        assertThat(Quick.of(server, "GET", call(f, "ok"), null).status()).isEqualTo(200);
        // 3. three errors of the Java runtime: each its own 500 DRS-1039
        for (int i = 0; i < 3; i++) {
            Quick e = Quick.of(server, "GET", call(f, "error"), null);
            assertThat(e.status()).as("error #" + i + ": " + e.text()).isEqualTo(500);
            assertThat(e.json().path("code").asText()).isEqualTo("DRS-1039");
            assertThat(e.json().path("module").asText()).isEqualTo(f);
            assertThat(e.json().path("detail").asText()).contains("the module 'fault' failed in a call of its routes");
        }
        // 4. the routes are out
        Quick out = Quick.of(server, "GET", call(f, "ok"), null);
        assertThat(out.status()).as(out.text()).isEqualTo(503);
        assertThat(out.json().path("code").asText()).isEqualTo("DRS-1050");
        assertThat(out.json().path("detail").asText()).contains("the module 'fault' is failed: its routes are out since");
        // 5. the neighbour and readiness answer
        assertThat(Quick.of(server, "GET", call(ok, "ok"), null).status()).isEqualTo(200);
        assertThat(Quick.of(server, "GET", "/actuator/health/readiness", null).status()).isEqualTo(200);
        // 6. health says so
        Quick health = moduleHealth();
        assertThat(health.json().path("status").asText()).as(health.text()).isEqualTo("DEGRADED");
        assertThat(health.text()).contains("routes failed:");
        Quick modules = Quick.of(server, "GET", "/api/v1/admin/modules", null);
        boolean problem = false;
        for (JsonNode m : modules.json().path("modules")) {
            if (f.equals(m.path("id").asText())) {
                for (JsonNode p : m.path("problems")) {
                    problem |= "failed".equals(p.path("kind").asText());
                }
            }
        }
        assertThat(problem).as("Admin -> Modules lists a problem of kind failed for the module: " + modules.text()).isTrue();
        assertThat(Quick.of(server, "GET", "/api/v1/admin/health", null).text()).contains("\"health\":\"FAILED\"");
        // 7. after the 5 s cool-down one call is tried and the module is back
        long until = System.currentTimeMillis() + 30_000;
        int status;
        do {
            Thread.sleep(500);
            status = Quick.of(server, "GET", call(f, "ok"), null).status();
        } while (status != 200 && System.currentTimeMillis() < until);
        assertThat(status).as("the module answers again after the cool-down").isEqualTo(200);
        health = moduleHealth();
        assertThat(health.json().path("status").asText()).as(health.text()).isEqualTo("UP");
        modules = Quick.of(server, "GET", "/api/v1/admin/modules", null);
        for (JsonNode m : modules.json().path("modules")) {
            if (f.equals(m.path("id").asText())) {
                for (JsonNode p : m.path("problems")) {
                    assertThat(p.path("kind").asText()).as("the failed problem is gone").isNotEqualTo("failed");
                }
            }
        }
        // 8. an out-of-memory error takes the routes out at once, the neighbour is untouched
        Quick oom = Quick.of(server, "GET", call(f, "oom"), null);
        assertThat(oom.status()).as(oom.text()).isEqualTo(503);
        assertThat(oom.json().path("code").asText()).isEqualTo("DRS-1050");
        assertThat(oom.json().path("detail").asText()).contains("out of memory in a call");
        assertThat(Quick.of(server, "GET", call(ok, "ok"), null).status()).isEqualTo(200);
    }

    /**
     * MK-2, F1 and F2 (the fault drill's stuck asks): on a server of its own whose faulty engine starts (request bound 1 s, two stuck requests
     * quarantine it), an ask that ignores cancel and interrupt ({@code spin}), one that parks again after every interrupt ({@code park}) and two
     * asks that deadlock on two monitors ({@code deadlock}). In each case the caller's answer is {@code ENG-5011} no later than its deadline
     * plus 1 s; the engine reads DEGRADED "a request did not stop" while one request is stuck, then FAILED {@code ENG-5026} with two; the
     * neighbour, asked every 200 ms, is never silent for 2 s; readiness stays UP; an administrator's start answers again.
     */

    /** The second own server of the class, started by the first stuck-ask case (its faulty engine starts: request bound 1 s, two stuck requests quarantine it). */
    private static PackagedServer stuck;

    private static synchronized PackagedServer stuck() throws Exception {
        if (stuck == null) {
            Path work = FOLDER.resolve("stuck");
            PackagedServer.deleteTree(work);
            home(work, 30, "request-seconds: 1", "stuck-requests: 2");
            stuck = PackagedServer.start(work, PackagedServer.sharedLake(), "2026-09-30", Map.of(), null, false);
        }
        return stuck;
    }

    /**
     * MK-3, F5: a child server of {@code -Xmx256m} (this case's own; nothing shipped changes) whose host ceiling {@code request-alloc-mb} is 200
     * (a test setting of this child). The faulty engine allocates; the neighbour is asked throughout.
     */
    private static PackagedServer small;

    private static synchronized PackagedServer small() throws Exception {
        if (small == null) {
            if (stuck != null) {                       // its cases (orders 1 to 3) are done: let its own-server slot go, so the class never holds all three
                stuck.close();                         // while the drill's other parts hold the rest (the third slot was waited for 5 minutes)
                stuck = null;
            }
            Path work = FOLDER.resolve("small-heap");
            PackagedServer.deleteTree(work);
            home(work, 30, false);
            String before = System.getProperty("sbs.xmx");
            System.setProperty("sbs.xmx", "256m");
            try {
                small = PackagedServer.startLean(work, PackagedServer.sharedLake(), "2026-09-30", smallEnv(work));
            } finally {
                if (before == null) {
                    System.clearProperty("sbs.xmx");
                } else {
                    System.setProperty("sbs.xmx", before);
                }
            }
        }
        return small;
    }

    /** The small child's settings: the host ceiling, and (-Dsbs.small.gclog=true) its collector's log beside server.log (what fills the heap at start). */
    private static Map<String, String> smallEnv(Path work) {
        Map<String, String> m = new java.util.HashMap<>(Map.of("DRISHTI_ENGINE_LIB_REQUEST_ALLOC_MB", "200"));
        if (Boolean.getBoolean("sbs.small.gclog")) {
            m.put("JAVA_TOOL_OPTIONS", "-Xlog:gc*:file=" + work.resolve("gc.log") + ":time,uptime");
        }
        return m;
    }

    private static long neighbourAnswers(PackagedServer s, AtomicLong failures, long millis) throws Exception {
        long until = System.currentTimeMillis() + millis;
        long n = 0;
        while (System.currentTimeMillis() < until) {
            Quick q = Quick.of(s, "GET", ASK, null);
            n++;
            if (q.status() != 200) {
                failures.incrementAndGet();
            }
            Thread.sleep(200);
        }
        return n;
    }

    @Test
    @Order(4)
    void aRequestThatAllocatesPastTheCeilingOnASmallHeapIsToldEng5002NotAnOutOfMemoryError() throws Exception {
        PackagedServer s = small();
        AtomicLong failures = new AtomicLong();
        ExecutorService pool = Executors.newCachedThreadPool();
        try {
            Future<Quick> ask = pool.submit(() -> Quick.of(s, "GET", "/api/v1/engines/" + EngineFaultJar.FAULTY + "/outputs/result?fault=alloc:700", null));
            neighbourAnswers(s, failures, 1_000);
            Quick answer = ask.get(60, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(answer.json().path("code").asText()).as("the caller is told why: " + answer.text()).isEqualTo("ENG-5002");
            assertThat(answer.text()).doesNotContain("OutOfMemory");
            assertThat(neighbourAnswers(s, failures, 1_000)).isPositive();
            assertThat(failures.get()).as("the neighbour answered throughout").isZero();
            assertThat(hostCard(s, EngineFaultJar.NEIGHBOUR).path("state").asText()).isEqualTo("running");
            assertThat(hostCard(s, EngineFaultJar.FAULTY).path("state").asText()).as("the faulty engine is not quarantined for a cancel").isNotEqualTo("failed");
            assertThat(Quick.of(s, "GET", "/actuator/health/readiness", null).status()).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @Order(5)
    void aRequestThatRetainsWhatItAllocatesOnASmallHeapEndsTheEngineEng5027AndTheNeighbourStillAnswers() throws Exception {
        PackagedServer s = small();
        Quick answer = Quick.of(s, "GET", "/api/v1/engines/" + EngineFaultJar.FAULTY + "/outputs/result?fault=alloc:40:retain", null);
        assertThat(answer.status()).as("the caller does not get an answer: " + answer.text()).isNotEqualTo(200);
        // the one error of the virtual machine happens on the ask thread; the small heap may be slow for a moment while it is freed: poll with patience
        long until = System.currentTimeMillis() + 120_000;
        JsonNode card = JSON.createObjectNode();
        while (!"failed".equals(card.path("state").asText()) && System.currentTimeMillis() < until) {
            try {
                card = hostCard(s, EngineFaultJar.FAULTY);
            } catch (IOException slow) {
                card = JSON.createObjectNode();
            }
            Thread.sleep(500);
        }
        assertThat(card.path("state").asText()).as(card.toString()).isEqualTo("failed");
        assertThat(card.path("code").asText()).as(card.toString()).isEqualTo("ENG-5027");
        int status = 0;
        until = System.currentTimeMillis() + 120_000;
        while (status != 200 && System.currentTimeMillis() < until) {
            try {
                status = Quick.of(s, "GET", ASK, null).status();
            } catch (IOException slow) {
                status = 0;
            }
            Thread.sleep(500);
        }
        assertThat(status).as("the neighbour answers").isEqualTo(200);
        assertThat(Quick.of(s, "GET", ASK, null).text()).contains("ok");
        assertThat(hostCard(s, EngineFaultJar.NEIGHBOUR).path("state").asText()).isEqualTo("running");
        assertThat(Quick.of(s, "GET", "/actuator/health/readiness", null).status()).isEqualTo(200);
    }

    private static String logLines() throws IOException {
        try (Stream<String> lines = Files.lines(FOLDER.resolve("stuck/server.log"))) {
            return lines.filter(l -> l.contains("ENG-502") || l.contains("quarantin") || l.contains("did not stop") || l.contains("OutOfMemory"))
                    .limit(8).collect(java.util.stream.Collectors.joining("\n"));
        }
    }

    private String faultyAsk(String fault) {
        return "/api/v1/engines/" + EngineFaultJar.FAULTY + "/outputs/result?fault=" + fault;
    }

    /** One ask of the faulty engine on a thread of its own: its status, its code and the milliseconds it took. */
    private record Timed(int status, String code, long millis) {}

    private Future<Timed> askLater(ExecutorService pool, String fault) {
        return pool.submit(() -> {
            long from = System.nanoTime();
            Quick q = Quick.of(stuck(), "GET", faultyAsk(fault), null);
            return new Timed(q.status(), q.json().path("code").asText(), (System.nanoTime() - from) / 1_000_000);
        });
    }

    private JsonNode faultyHealth() throws Exception {
        return Quick.of(stuck(), "GET", "/api/v1/engines/" + EngineFaultJar.FAULTY + "/health", null).json();
    }

    private void awaitCard(String why, long seconds, java.util.function.Predicate<JsonNode> done) throws Exception {
        long until = System.currentTimeMillis() + seconds * 1000;
        JsonNode card = hostCard(stuck(), EngineFaultJar.FAULTY);
        while (!done.test(card) && System.currentTimeMillis() < until) {
            Thread.sleep(250);
            card = hostCard(stuck(), EngineFaultJar.FAULTY);
        }
        assertThat(done.test(card)).as(why + ": " + card).isTrue();
    }

    /** Asks the neighbour every 200 ms until closed; the longest silence between two answers is kept. */
    private final class Neighbour implements AutoCloseable {
        final AtomicLong longestGap = new AtomicLong();
        final AtomicLong asked = new AtomicLong();
        volatile boolean running = true;
        final Thread thread = new Thread(() -> {
            long last = System.nanoTime();
            while (running) {
                try {
                    asked.incrementAndGet();
                    Quick q = Quick.of(stuck(), "GET", ASK, null);
                    if (q.status() == 200) {
                        long now = System.nanoTime();
                        longestGap.accumulateAndGet((now - last) / 1_000_000, Math::max);
                        last = now;
                    }
                    Thread.sleep(200);
                } catch (Exception e) {
                    return;
                }
            }
        }, "neighbour-asker");

        Neighbour() {
            thread.setDaemon(true);
            thread.start();
        }

        @Override
        public void close() throws InterruptedException {
            running = false;
            thread.join(5_000);
        }
    }

    /** A stuck ask: one of it is DEGRADED, the second is FAILED ENG-5026; the callers are told ENG-5011 at their deadline. */
    private void oneThenTwo(String fault) throws Exception {
        stuck();                                                   // the server is up before any ask is timed
        ExecutorService pool = Executors.newCachedThreadPool();
        try (Neighbour neighbour = new Neighbour()) {
            Thread.sleep(600);
            Timed first = askLater(pool, fault + ":1").get(30, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(first.code()).as("the caller is told at its deadline: " + first).isEqualTo("ENG-5011");
            assertThat(first.millis()).as("no later than its deadline + 1 s (+ the request's own 1 s bound)").isLessThan(2_500);
            awaitCard("one stuck request reads DEGRADED", 40, c -> c.path("stuckRequests").asInt() >= 1);
            long until = System.currentTimeMillis() + 60_000;                 // the board's own poll shows it within its interval
            JsonNode health = faultyHealth();
            while (!health.toString().contains("a request did not stop") && System.currentTimeMillis() < until) {
                Thread.sleep(500);
                health = faultyHealth();
            }
            assertThat(health.toString()).as("DEGRADED in words").contains("DEGRADED").contains("a request did not stop");
            Timed second = askLater(pool, fault + ":2").get(30, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(second.code()).isEqualTo("ENG-5011");
            assertThat(second.millis()).isLessThan(2_500);
            quarantined(neighbour);
        } finally {
            pool.shutdownNow();
        }
    }

    private void quarantined(Neighbour neighbour) throws Exception {
        awaitCard("two stuck requests quarantine the engine", 90, c -> "failed".equals(c.path("state").asText()));
        JsonNode card = hostCard(stuck(), EngineFaultJar.FAULTY);
        assertThat(card.path("code").asText()).as("the card " + card + "; the log: " + logLines()).isEqualTo("ENG-5026");
        assertThat(card.path("stuckRequests").asInt()).as("the stuck threads stay listed: " + card).isGreaterThanOrEqualTo(2);
        assertThat(neighbour.longestGap.get()).as("the neighbour, asked every 200 ms, was never silent for 2 s (asked " + neighbour.asked.get() + ")")
                .isLessThan(2_000);
        assertThat(hostCard(stuck(), EngineFaultJar.NEIGHBOUR).path("state").asText()).isEqualTo("running");
        assertThat(Quick.of(stuck(), "GET", "/actuator/health/readiness", null).status()).as("readiness stays UP").isEqualTo(200);
        Quick refused = Quick.of(stuck(), "GET", faultyAsk("ok"), null);
        assertThat(refused.json().path("code").asText()).as("a quarantined engine refuses in words: " + refused.text()).isEqualTo("ENG-5026");
        Quick start = Quick.of(stuck(), "POST", "/api/v1/admin/engines/" + EngineFaultJar.FAULTY + "/lifecycle/start", "{}");
        assertThat(start.status()).as("an administrator's start: " + start.text()).isEqualTo(200);
        awaitCard("the new generation runs", 60, c -> "running".equals(c.path("state").asText()));
        Quick again = Quick.of(stuck(), "GET", faultyAsk("ok"), null);
        assertThat(again.status()).as("answers again: " + again.text()).isEqualTo(200);
    }

    @Test
    @Order(1)
    void aSpinningAskThatIgnoresCancelAndInterruptQuarantinesTheEngineAndNothingElse() throws Exception {
        oneThenTwo("spin");
    }

    @Test
    @Order(2)
    void aParkedAskThatParksAgainAfterEveryInterruptQuarantinesTheEngineAndNothingElse() throws Exception {
        oneThenTwo("park");
    }

    @Test
    @Order(3)
    void twoAsksDeadlockedOnTwoMonitorsQuarantineTheEngineAndNothingElse() throws Exception {
        stuck();                                                   // the server is up before any ask is timed
        ExecutorService pool = Executors.newCachedThreadPool();
        try (Neighbour neighbour = new Neighbour()) {
            Thread.sleep(600);
            Future<Timed> a = askLater(pool, "deadlock:a");
            Future<Timed> b = askLater(pool, "deadlock:b");
            for (Timed t : List.of(a.get(30, java.util.concurrent.TimeUnit.SECONDS), b.get(30, java.util.concurrent.TimeUnit.SECONDS))) {
                assertThat(t.code()).as("the callers are told at their deadline: " + t).isEqualTo("ENG-5011");
                assertThat(t.millis()).isLessThan(2_500);
            }
            quarantined(neighbour);
        } finally {
            pool.shutdownNow();
        }
    }
}

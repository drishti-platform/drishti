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

import com.ash.drishti.testkit.EngineFaultJar;
import com.ash.drishti.testkit.ModuleFaultDmod;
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
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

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
 * </ul>
 * F5 (out of memory in a call) is the host-level {@code QuarantineFreesSessionsTest} (drishti-engine-host); F8 (switch-off mid-ask) is
 * {@code PackagedPackLifecycleTest}; LEDGER-START (B2) is {@code LedgerStartTest} (lane B2); F12 (an i9a data folder under the i9b server)
 * is not here yet. An own server, because the start itself is what is tested (boot): the fault JAR and the fault modules must never be on a lane server.
 */
class EngineFaultsTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("engine-faults");
    static final ObjectMapper JSON = new ObjectMapper();
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** An install home holding the fault JAR in lib/engines and the engine files of both engines (the committed config's engine files beside them). */
    static void home(Path work, int startTimeoutSeconds) throws IOException {
        EngineFaultJar.build(Files.createDirectories(work.resolve("lib/engines")));
        ModuleFaultDmod.build(Files.createDirectories(work.resolve("modules")));          // PackagedServer.start adds the install's packages beside them
        Path engines = Files.createDirectories(work.resolve("config/engines"));
        try (Stream<Path> s = Files.list(PackagedServer.REPO.resolve("config/engines"))) {
            for (Path f : s.toList()) {
                Files.createSymbolicLink(engines.resolve(f.getFileName()), f);       // the committed engine files, linked as every test server has them
            }
        }
        for (String id : java.util.List.of(EngineFaultJar.FAULTY, EngineFaultJar.NEIGHBOUR)) {
            Files.writeString(engines.resolve(id + ".yaml"), EngineFaultJar.engineFile(id, startTimeoutSeconds));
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

    private static PackagedServer server;
    private static String readyMinutesBefore;

    /** The one own server of the class: an engine whose init hangs, the fault modules, a cool-down of 5 s for a failed surface. */
    @BeforeAll
    static void start() throws Exception {
        Path lake = PackagedServer.sharedLake();
        Path work = FOLDER.resolve("hang");
        RiskSideBySideTest.deleteTree(work);
        home(work, 5);
        readyMinutesBefore = System.getProperty("sbs.ready.minutes");
        System.setProperty("sbs.ready.minutes", "3");                   // a start that never gets ready says so in 3 minutes, not 10
        try {
            server = PackagedServer.start(work, lake, "2026-09-30",
                    Map.of("DRISHTI_ENGINE_FAULT_INIT", "hang", "DRISHTI_MODULES_GUARD_COOL_DOWN", "5s"), null, false);
        } catch (IllegalStateException notReady) {
            restoreReadyMinutes();
            throw new AssertionError("the server never became ready with engine-fault's init hanging (the host's start holds the listener): "
                    + notReady.getMessage().lines().findFirst().orElse(""), notReady);
        }
    }

    @AfterAll
    static void stop() throws Exception {
        try {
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
}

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
import com.ash.drishti.testkit.ExpectedRed;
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
import org.junit.jupiter.api.Test;

/**
 * The fault drill's packaged cases (i9b review sections 1 and 7; the fault mini-drill F1-F12, the cases that run on a server): the test-only
 * engines of {@link EngineFaultJar} dropped into an install's {@code lib/engines} with their engine files, on the server's own start. Written
 * first and RED on purpose until the blocker lanes land ({@code -Ddrishti.i9b.red=true} runs them):
 * <ul>
 *   <li>F3 / T-D2-2 (B1): an engine whose {@code init} hangs for ever; the server is ready, that engine ends FAILED {@code ENG-1017}
 *       "did not start within", and its neighbour answers.</li>
 * </ul>
 * F5 (out of memory in a call) is the host-level {@code QuarantineFreesSessionsTest} (drishti-engine-host); F8 (switch-off mid-ask) is
 * {@code PackagedPackLifecycleTest}; LEDGER-START (B2) is {@code LedgerStartTest} (lane B2); F10 (a module provider throws an Error, MODULE-GUARD) and F12 (an i9a data folder under the i9b server)
 * are not here yet. An own server, because the start itself is what is tested (boot): the fault JAR must never be on a lane server.
 */
class EngineFaultsTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("engine-faults");
    static final ObjectMapper JSON = new ObjectMapper();
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** An install home holding the fault JAR in lib/engines and the engine files of both engines (the committed config's engine files beside them). */
    static void home(Path work, int startTimeoutSeconds) throws IOException {
        EngineFaultJar.build(Files.createDirectories(work.resolve("lib/engines")));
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

    @ExpectedRed(blocker = "B1", because = "EngineHost.start runs engine init on the start thread under the host lock: a hanging init holds every engine and the start")
    @Test
    void aHangingEngineInitNeverStopsTheStartNorItsNeighbour() throws Exception {
        Path lake = PackagedServer.sharedLake();
        Path work = FOLDER.resolve("hang");
        RiskSideBySideTest.deleteTree(work);
        home(work, 5);
        String before = System.getProperty("sbs.ready.minutes");
        System.setProperty("sbs.ready.minutes", "3");                   // a start that never gets ready says so in 3 minutes, not 10
        PackagedServer started;
        try {
            started = PackagedServer.start(work, lake, "2026-09-30", Map.of("DRISHTI_ENGINE_FAULT_INIT", "hang"), null, false);
        } catch (IllegalStateException notReady) {
            throw new AssertionError("the server never became ready with engine-fault's init hanging (the host's start holds the listener): "
                    + notReady.getMessage().lines().findFirst().orElse(""), notReady);
        }
        try (PackagedServer server = started) {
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
        } finally {
            if (before == null) {
                System.clearProperty("sbs.ready.minutes");
            } else {
                System.setProperty("sbs.ready.minutes", before);
            }
        }
    }
}

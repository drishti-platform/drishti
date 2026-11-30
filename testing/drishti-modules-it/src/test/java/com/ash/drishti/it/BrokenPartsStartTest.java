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
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

/**
 * Owner rule (2026-11-28): every pack, module and engine is on, and an error in any one never stops Drishti from booting. The packaged
 * server starts with a broken pack (a syntax error), a pack whose parent is broken, a pack named that no layer has, a package that is no
 * zip, a package whose {@code module.yaml} does not read, and an engine JAR that is no JAR: it starts, each broken part is reported with
 * its reason (Health's {@code packsNotLoaded}, the module boot's refusals in the log, the engine host's JAR notes), and every other part
 * works (the shipped packs load, the kernel's pages answer).
 */
class BrokenPartsStartTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("broken-parts");

    @Test
    void aBrokenPackModuleOrEngineNeverStopsTheStart() throws Exception {
        Path lake = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("risk-off").resolve("lake");   // RiskOffTest's lake, built once
        PackagedServer.buildLake(lake, PackagedVarGoldenTest.ONLY);
        Path work = FOLDER.resolve("server");
        RiskSideBySideTest.deleteTree(work);
        // packs: one with a syntax error, one that extends it, and a name no layer has
        Path packs = Files.createDirectories(FOLDER.resolve("site-packs"));
        RiskSideBySideTest.deleteTree(packs);
        Files.createDirectories(packs.resolve("zz-broken"));
        Files.writeString(packs.resolve("zz-broken/pack.yaml"), "pack: zz-broken\nversion: 1\ntitle: [not closed\n", StandardCharsets.UTF_8);
        Files.createDirectories(packs.resolve("zz-child"));
        Files.writeString(packs.resolve("zz-child/pack.yaml"), "pack: zz-child\nversion: 1\ntitle: Child of a broken pack\nextends: [zz-broken]\n",
                StandardCharsets.UTF_8);
        // modules: a package that is no zip, and one whose module.yaml does not read (placed beside the build's packages)
        Path modules = Files.createDirectories(work.resolve("modules"));
        Files.writeString(modules.resolve("zz-garbage-1.0.0.dmod"), "this is not a zip", StandardCharsets.UTF_8);
        try (OutputStream out = Files.newOutputStream(modules.resolve("zz-badyaml-1.0.0.dmod")); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("module.yaml"));
            zip.write("id: zz-badyaml\nversion: 1.0.0\npacks: [not closed\n".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        // engines: a JAR that is no JAR
        Path engines = Files.createDirectories(work.resolve("lib").resolve("engines"));
        Files.writeString(engines.resolve("zz-broken-engine-1.0.0.jar"), "this is not a jar", StandardCharsets.UTF_8);
        Map<String, String> env = Map.of("DRISHTI_PACKS", "default,zz-broken,zz-child,zz-nowhere", "DRISHTI_PACKS_INSTALLED", packs.toString());
        try (PackagedServer server = PackagedServer.start(work, lake, "2026-09-30", env, null, false)) {
            assertThat(server.send("GET", "/actuator/health/readiness").status()).as("the server is up").isEqualTo(200);
            JsonNode health = server.get("/api/v1/admin/health");
            JsonNode notLoaded = health.path("packsNotLoaded");
            assertThat(notLoaded.has("zz-broken")).as("the broken pack is reported: " + notLoaded).isTrue();
            assertThat(notLoaded.path("zz-broken").asText()).contains("syntax error");
            assertThat(notLoaded.has("zz-child")).as("the pack on a broken parent is reported: " + notLoaded).isTrue();
            assertThat(notLoaded.has("zz-nowhere")).as("the pack no layer has is reported: " + notLoaded).isTrue();
            List<String> loaded = new ArrayList<>();
            health.path("packs").forEach(r -> loaded.add(r.path("name").asText()));
            assertThat(loaded).as("the shipped packs load beside the broken ones").contains("core", "trading", "market-data", "gleif", "us-equities")
                    .doesNotContain("zz-broken", "zz-child");
            String log = Files.readString(work.resolve("server.log"), StandardCharsets.UTF_8);
            assertThat(log).as("the module boot refuses the two broken packages by name").contains("zz-garbage-1.0.0.dmod").contains("zz-badyaml");
            JsonNode host = server.get("/api/v1/admin/engines/host");
            assertThat(host.path("jars").toString()).as("the engine host reports the broken JAR").contains("zz-broken-engine-1.0.0.jar").contains("ENG-1007");
            for (String page : new String[] {"/api/v1/modules", "/api/v1/status", "/api/v1/admin/engines"}) {
                assertThat(server.send("GET", page).status()).as(page).isLessThan(500);
            }
        }
    }
}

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

import com.ash.drishtiplatform.framework.testkit.ModuleFaultDmod;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Owner rule (2026-11-28): every pack, module and engine is on, and an error in any one never stops Drishti from booting. The packaged
 * server starts with a broken pack (a syntax error), a pack whose parent is broken, a pack named that no layer has, a package that is no
 * zip, a package whose {@code module.yaml} does not read, and an engine JAR that is no JAR: it starts, each broken part is reported with
 * its reason (Health's {@code packsNotLoaded}, the module boot's refusals in the log, the engine host's JAR notes), and every other part
 * works (the shipped packs load, the kernel's pages answer).
 *
 * <p>i9b (H-T5, H-T6: the one health board): the same start answers {@code /api/v1/admin/health} with every key it had (additions only) and
 * a {@code components} list of all four types (engine, connector, pack, module), each row with {@code status}, {@code reasons},
 * {@code checkedAt}, worst first; the overall word stays {@code OK}, {@code DEGRADED} or {@code DOWN}. A part whose own check throws is
 * DEGRADED "health check failed" and never stops the start: proven per part at the kernel (HealthCallsTest, LivePausedTest) and on the
 * engine host (FaultEnginesTest); the packaged form with fixture JARs follows lane A's fault engine after the i9a merge.
 */
@Tag("kernel")
class BrokenPartsStartTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("broken-parts");

    /** The keys of {@code /api/v1/admin/health} every server answers (i9a's answer): i9b adds {@code components}, removes none. */
    static final List<String> KEYS = List.of("status", "summary", "server", "tmp", "lib", "sources", "poolsAttention", "failedToStart", "packs",
            "packsNotLoaded", "masksMatchingNothing", "retry", "ai", "sutras", "dataLate", "overrides", "moduleOverrides", "connectors", "bi", "live",
            "identityPool");

    @Test
    void aBrokenPackModuleOrEngineNeverStopsTheStart() throws Exception {
        Path lake = PackagedServer.sharedLake();   // the ONE shared lake, read only
        Path work = FOLDER.resolve("server");
        PackagedServer.deleteTree(work);
        // packs: one with a syntax error, one that extends it, and a name no layer has
        Path packs = Files.createDirectories(FOLDER.resolve("site-packs"));
        PackagedServer.deleteTree(packs);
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
            // i9b H-T6: additions only, and one board of the four types
            for (String key : KEYS) {
                assertThat(health.has(key)).as("the i9a answer's key " + key + " is still there").isTrue();
            }
            assertThat(health.path("status").asText()).isIn("UP", "DEGRADED", "DOWN");
            JsonNode components = health.path("components");
            java.util.Set<String> types = new java.util.TreeSet<>();
            List<Integer> severities = new ArrayList<>();
            for (JsonNode c : components) {
                types.add(c.path("type").asText());
                assertThat(c.has("name") && c.has("status") && c.has("reasons") && c.has("checkedAt")).as("a row: " + c).isTrue();
                severities.add(com.ash.drishtiplatform.api.engine.Health.State.valueOf(c.path("status").asText()).severity());
            }
            assertThat(types).as("the four types on the one board").containsExactly("connector", "engine", "module", "pack");
            assertThat(severities).as("worst first").isSortedAccordingTo(java.util.Comparator.reverseOrder());
            List<String> loaded = new ArrayList<>();
            health.path("packs").forEach(r -> loaded.add(r.path("name").asText()));
            assertThat(loaded).as("the shipped packs load beside the broken ones").contains("core", "market_data", "gleif", "us-equities")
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

    /**
     * A server boots from a list of two modules folders (i9f MM03, KERNEL_AND_MODULES.md section 4.1): the install's own folder first, an
     * application's folder second. A module of the second folder is loaded and, the folder having no {@code first-party.yaml}, is third-party;
     * and the server writes nothing into either folder (a listing of path, size and time is equal before and after).
     */
    @Test
    void aServerBootsFromTwoFoldersAndWritesIntoNeither() throws Exception {
        Path lake = PackagedServer.sharedLake();
        Path work = FOLDER.resolve("two-folders");
        PackagedServer.deleteTree(work);
        Path framework = work.resolve("modules");                               // PackagedServer.start fills it with the install's packages
        Path app = Files.createDirectories(work.resolve("app-modules"));
        ModuleFaultDmod.build(app);                                             // the second folder's modules: fault and faultok, no first-party.yaml
        Map<String, String> appBefore = listing(app);
        assertThat(appBefore).as("the application's folder holds its two packages").hasSize(2);

        Map<String, String> env = Map.of(PackagedServer.MODULES_HOME, framework + "," + app);
        Map<String, String> frameworkSeen;
        try (PackagedServer server = PackagedServer.start(work, lake, "2026-09-30", env, null, false)) {
            JsonNode rows = server.get("/api/v1/admin/modules").path("modules");
            Map<String, JsonNode> by = new TreeMap<>();
            rows.forEach(r -> by.put(r.path("id").asText(), r));
            assertThat(by).as("a module of the second folder is loaded").containsKeys(ModuleFaultDmod.FAULTY, ModuleFaultDmod.NEIGHBOUR);
            assertThat(by.get(ModuleFaultDmod.FAULTY).path("origin").asText()).as("its origin follows its own folder's list: it has none")
                    .doesNotContain("first").contains("third");
            String log = Files.readString(work.resolve("server.log"), StandardCharsets.UTF_8);
            assertThat(log).as("the boot names both folders in order").contains(framework.toString()).contains(app.toString());
            frameworkSeen = listing(framework);
            assertThat(frameworkSeen.keySet()).as("the install's folder holds what the start copied in, and nothing else")
                    .containsExactlyInAnyOrderElementsOf(names(PackagedServer.packages()));
        }
        assertThat(listing(app)).as("the application's folder is untouched").isEqualTo(appBefore);
        assertThat(listing(framework)).as("the install's folder is untouched").isEqualTo(frameworkSeen);
        PackagedServer.deleteTree(work);
    }

    private static java.util.List<String> names(Path folder) throws IOException {
        try (Stream<Path> s = Files.list(folder)) {
            return s.map(p -> p.getFileName().toString()).toList();
        }
    }

    /** Every entry below {@code folder}: its relative path to its size and last-modified time. */
    private static Map<String, String> listing(Path folder) throws IOException {
        Map<String, String> out = new TreeMap<>();
        try (Stream<Path> s = Files.walk(folder)) {
            for (Path p : s.filter(x -> !x.equals(folder)).toList()) {
                out.put(folder.relativize(p).toString(), Files.size(p) + "@" + Files.getLastModifiedTime(p).toMillis());
            }
        }
        return out;
    }
}

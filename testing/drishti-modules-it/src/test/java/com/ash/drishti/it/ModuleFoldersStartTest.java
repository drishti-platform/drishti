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

import com.ash.drishti.testkit.ModuleFaultDmod;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A server boots from a list of two modules folders (i9f MM03, KERNEL_AND_MODULES.md section 4.1): the install's own folder first, an
 * application's folder second. A module of the second folder is loaded and, the folder having no {@code first-party.yaml}, is third-party;
 * and the server writes nothing into either folder (a listing of path, size and time is equal before and after).
 */
@Tag("kernel")
class ModuleFoldersStartTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("module-folders");

    @Test
    void aServerBootsFromTwoFoldersAndWritesIntoNeither() throws Exception {
        Path lake = PackagedServer.sharedLake();
        Path work = FOLDER.resolve("server");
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

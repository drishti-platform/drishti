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
package com.ash.drishtiplatform.framework.server.modules;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes;
import com.ash.drishtiplatform.framework.module.runtime.Dmod;
import com.ash.drishtiplatform.framework.module.runtime.KernelFacts;
import com.ash.drishtiplatform.framework.module.runtime.KernelLibraries;
import com.ash.drishtiplatform.framework.module.runtime.ModuleBoot;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSnapshotRestore;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

/**
 * A module reinstalled at the same version with other content is another module to the console: its content hash (the one the cluster
 * digest and {@code status()} carry) is listed with the console parts and is part of the fingerprint, and a reboot over the replaced
 * {@code .dmod} hands the new {@code plugin.yaml} over.
 */
@Tag("kernel")
@ExtendWith(ModuleSnapshotRestore.class)
class ModuleConsoleHashTest {

    @TempDir
    Path tmp;

    private Path home;
    private Path cache;
    private final KernelFacts facts = new KernelFacts(Map.of("kernel", "0.5"), Set.of(), Set.of(), null, f -> true, 0, false, true,
            KernelLibraries.none(), null, null);

    @BeforeEach
    void folders() throws Exception {
        home = Files.createDirectories(tmp.resolve("home").resolve("modules"));
        cache = tmp.resolve("data").resolve("cache").resolve("modules");
    }

    @Test
    void theListingCarriesTheContentHashAndTheFingerprintFollowsIt() throws Exception {
        ModuleNode node = boot("hello: 1\n");
        ModuleBoot.Module m = ModuleBoot.current().orElseThrow().module("demo").orElseThrow();
        String firstPrint = node.fingerprint();

        Map<String, Object> listed = new ModulePublicController(node, null).consoleParts();

        @SuppressWarnings("unchecked")
        Map<String, Object> row = ((List<Map<String, Object>>) listed.get("modules")).get(0);
        assertThat(row.get("contentHash")).isEqualTo(m.contentHash()).isEqualTo(ModuleHomes.current().orElseThrow().home("demo").orElseThrow().contentHash());
        assertThat(row.get("console")).isEqualTo(true);

        ModuleNode again = boot("hello: 2\n");                                             // same id and version, other content
        assertThat(again.fingerprint()).isNotEqualTo(firstPrint);
        assertThat(boot("hello: 2\n").fingerprint()).isEqualTo(again.fingerprint());       // the same content: the same word
    }

    @Test
    void replacingThePackageAtTheSameVersionAndRebootingServesTheNewPlugin() throws Exception {
        ModuleNode node = boot("hello: 1\n");
        ModulePublicController web = new ModulePublicController(node, null);
        assertThat(plugin(web)).isEqualTo("hello: 1\n");

        ModuleNode rebooted = boot("hello: 2\n");
        assertThat(plugin(new ModulePublicController(rebooted, null))).isEqualTo("hello: 2\n");
    }

    private String plugin(ModulePublicController web) throws Exception {
        byte[] zip = web.consolePart("demo", "1.0.0").getBody();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (var e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                if (e.getName().equals("console/plugin.yaml")) {
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        throw new AssertionError("no console/plugin.yaml in the part");
    }

    /** Writes demo-1.0.0.dmod with this plugin.yaml over any earlier one, boots, and gives a node that knows the result. */
    private ModuleNode boot(String plugin) throws Exception {
        Path src = tmp.resolve("src").resolve("demo");
        deleteTree(src);
        Dmod.write(src.resolve("module.yaml"), """
                format: 1
                id: demo
                version: 1.0.0
                title: Test demo
                about: A module built in tests
                domain: testing
                publisher: {name: Drishti tests, id: drishti-tests}
                licence: {feature: demo}
                kernel: ">=0.4"
                rachana: ">=1.0"
                contracts: ">=1.0"
                plugin-api: ">=2.0"
                elements: ">=2.4 <3"
                """);
        Dmod.write(src.resolve("console").resolve("plugin.yaml"), plugin);
        Dmod.pack(src, home.resolve(Dmod.fileName("demo", "1.0.0")));
        ModuleBoot.Result r = ModuleBoot.remember(ModuleBoot.boot(home, cache, true, facts, List.of()));
        assertThat(r.refused()).isEmpty();
        ModuleNode node = new ModuleNode(facts, null, null, null);
        ModuleBoot.Module m = r.module("demo").orElseThrow();
        put(node, "registry", "demo", new ModuleNode.Entry("demo", "1.0.0", ModuleNode.State.ACTIVE, "Test demo", null, List.of(), List.of(), ""));
        put(node, "consoleDirs", "demo", ModuleHomes.current().orElseThrow().dir("demo").orElseThrow());
        assertThat(m.dir()).isEqualTo(ModuleHomes.current().orElseThrow().dir("demo").orElseThrow());
        return node;
    }

    @SuppressWarnings("unchecked")
    private static void put(ModuleNode node, String field, String key, Object value) throws Exception {
        var f = ModuleNode.class.getDeclaredField(field);
        f.setAccessible(true);
        ((ConcurrentHashMap<String, Object>) f.get(node)).put(key, value);
    }

    private static void deleteTree(Path dir) throws Exception {
        if (Files.exists(dir)) {
            try (var s = Files.walk(dir)) {
                for (Path p : s.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.delete(p);
                }
            }
        }
    }
}

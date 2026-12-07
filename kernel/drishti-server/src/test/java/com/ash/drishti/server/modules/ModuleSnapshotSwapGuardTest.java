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
package com.ash.drishti.server.modules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishti.api.resolution.ModuleHomes;
import com.ash.drishti.module.runtime.Dmod;
import com.ash.drishti.module.runtime.ModuleBoot;
import com.ash.drishti.module.runtime.ModuleSet;
import com.ash.drishti.module.runtime.ModuleSnapshotRestore;
import com.ash.drishti.module.runtime.ModuleSnapshots;
import com.ash.drishti.packs.PackPaths;
import com.ash.drishti.registry.AccessRegistry;
import com.ash.drishti.server.TestRun;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The swap guard of the live module snapshot (i9f MM05b, KERNEL_AND_MODULES.md 4.2 and 18.1), on the lane's one server context (the same
 * settings as the connector API's test, so no new server starts): the snapshot is swapped through its one writer to one with a fixture
 * module more, then back; after each swap every reader of the inventory ({@code guards/module-readers.txt}) is asked and answers the new
 * set: the API, the pack resolution, the access registry, Health, the digest's fingerprint and identity, the live property source and the
 * system property of child processes. The boot-only readers (a command line, the start's own report and kernel facts) are exempt by name.
 */
@Tag("kernel")
@ExtendWith(ModuleSnapshotRestore.class)
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false"})
@AutoConfigureMockMvc
class ModuleSnapshotSwapGuardTest {

    /** The readers the inventory marks boot-only: read once at a start on purpose, never asked here. */
    static final List<String> BOOT_ONLY = List.of("ResolveCli (a command line boots once)", "ModuleHostConfiguration (the kernel facts)",
            "HealthController module overrides (the start's report)", "LaunchRoots (the start itself)",
            // the second tier (MM06 makes these live; guards/module-readers.txt says why each keeps the start's answer)
            "PackEnvironmentPostProcessor and ModuleSettingsEnvironmentPostProcessor (settings put into the environment at the start)",
            "PackRegistry's pack state", "DrishtiLiveTables declarations", "EngineHostConfiguration hosted engine files",
            "BiConfiguration module folder watchers", "LifecycleConfiguration module packs");

    static final String ID = "swapfixture";

    @Autowired MockMvc mvc;
    @Autowired Environment env;
    @Autowired AccessRegistry registry;
    @Autowired ObjectProvider<ModuleNode> node;
    @Autowired ObjectProvider<com.ash.drishti.lakehost.DrishtiLakeCatalog> lake;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** A module source folder: a manifest, one pack, one lake form. */
    private static Path fixture() {
        Path dir = TestRun.dir("swap-guard-" + System.nanoTime()).resolve(ID);
        Dmod.write(dir.resolve("module.yaml"), """
                format: 1
                id: %s
                version: 1.0.0
                title: Swap fixture
                about: A module the swap guard swaps in and out
                domain: testing
                publisher: {name: Drishti tests, id: drishti-tests}
                licence: {feature: %s}
                kernel: ">=0.4"
                rachana: ">=1.0"
                contracts: ">=1.0"
                plugin-api: ">=2.0"
                elements: ">=2.4 <3"
                """.formatted(ID, ID));
        Dmod.write(dir.resolve("packs/" + ID + "/pack.yaml"), "name: " + ID + "\nversion: 1.0.0\n");
        Dmod.write(dir.resolve("lakes/" + ID + ".yaml"), "lakes: {}\n");
        return dir;
    }

    private static ModuleHomes.Swapped swap(ModuleHomes homes) throws Exception {
        ModuleSnapshots w = ModuleSnapshots.process();
        ModuleHomes.Snapshot s = w.current().orElseThrow();
        ModuleBoot.Result boot = ModuleSnapshots.boot(s).orElse(null);
        ModuleSet set = ModuleSnapshots.set(s).orElse(null);
        ModuleHomes.Swapped done = w.swap(s.version(), homes, boot, set);
        done.notified().get(60, TimeUnit.SECONDS);                       // the listeners (the registry, the child processes' settings) ran
        return done;
    }

    @Test
    void afterEachSwapEveryReaderAnswersTheNewSet() throws Exception {
        ModuleHomes before = ModuleHomes.current().orElseThrow();
        Path dir = fixture();
        List<ModuleHomes.Home> more = new ArrayList<>(before.homes().values());
        more.add(ModuleHomes.development(dir));
        ModuleHomes withFixture = ModuleHomes.of(more);
        try {
            ModuleHomes.Swapped in = swap(withFixture);
            assertThat(in.after().version()).isEqualTo(in.before().version() + 1);
            readersSee(true, dir, withFixture);
        } finally {
            swap(before);
        }
        readersSee(false, dir, before);
    }

    /**
     * A module of the start swapped out and back: {@code ModuleConfiguration.Started} (the gate's "loaded") forgets it while the snapshot no
     * longer holds it and knows it again after. The lane's server starts with no module (modules home none), so the start's view is built
     * over the snapshot that holds the fixture, as the bean builds it at a start.
     */
    @Test
    void aModuleOfTheStartSwappedOutIsNotLoadedAndSwappedBackIsAgain() throws Exception {
        ModuleHomes before = ModuleHomes.current().orElseThrow();
        Path dir = fixture();
        List<ModuleHomes.Home> more = new ArrayList<>(before.homes().values());
        more.add(ModuleHomes.development(dir));
        ModuleHomes withFixture = ModuleHomes.of(more);
        ModuleHomes.Swapped in = swap(withFixture);
        ModuleConfiguration.Started started = new ModuleConfiguration.Started(java.util.Map.of(ID, true), null, in.after().version(),
                withFixture.homes().keySet());
        assertThat(started.loaded(ID)).as("loaded at the start").isTrue();
        swap(before);
        assertThat(started.loaded(ID)).as("a module of the start a swap took out is not loaded").isFalse();
        assertThat(started.loaded()).containsEntry(ID, false);
        readersSee(false, dir, before);
        swap(withFixture);
        assertThat(started.loaded(ID)).as("swapped back in: loaded again").isTrue();
        readersSee(true, dir, withFixture);
    }

    private void readersSee(boolean present, Path dir, ModuleHomes homes) throws Exception {
        String dirKey = ModuleHomes.DIR_PROPERTY + ID;
        String folder = dir.toAbsolutePath().normalize().toString();
        // the holder and the live property source
        assertThat(ModuleHomes.current().orElseThrow()).isEqualTo(homes);
        assertThat(env.getProperty(dirKey)).as("the live property source").isEqualTo(present ? folder : null);
        assertThat(env.getProperty(ModuleHomes.PROPERTY)).as("the whole value, live").isEqualTo(homes.toProperty());
        // the system property of child processes: set, then cleared
        assertThat(System.getProperty(dirKey)).as("the child processes' system property").isEqualTo(present ? folder : null);
        // the pack resolution (a versioned reader: it resolves again when the snapshot moved)
        assertThat(PackPaths.resolution(env).packs().modules().keySet().contains(ID)).as("the pack resolution").isEqualTo(present);
        assertThat(String.valueOf(env.getProperty("lake.lakes.files"))).as("the lake files of the modules")
                .matches(v -> v.contains(ID + ".yaml") == present);
        // the distributions' homes and the settings a lake child process starts with
        assertThat(com.ash.drishti.packs.distribution.Distributions.homes(env).home(ID).isPresent()).as("Distributions.homes").isEqualTo(present);
        com.ash.drishti.lakehost.DrishtiLakeCatalog catalog = lake.getIfAvailable();
        if (catalog != null) {
            assertThat(catalog.childProcessSettings().get(dirKey)).as("a lake child process's settings").isEqualTo(present ? folder : null);
        }
        // the access registry (refreshed by its listener) and the API over it
        assertThat(registry.module(ID).isPresent()).as("the access registry").isEqualTo(present);
        JsonNode admin = JSON.readTree(mvc.perform(get("/api/v1/admin/modules")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(admin.toString().contains("\"" + ID + "\"")).as("the API").isEqualTo(present);
        JsonNode health = JSON.readTree(mvc.perform(get("/api/v1/admin/health")).andReturn().getResponse().getContentAsString());
        assertThat(health.path("modules").toString().contains("\"" + ID + "\"")).as("Health's modules row").isEqualTo(present);
        // the digest a peer sees: the fingerprint and the identity move with the swap
        ModuleNode n = node.getIfAvailable();
        if (n != null) {
            assertThat(n.contentHash(ID)).as("the content hash of a development folder").isNull();
            assertThat(n.fingerprint()).as("the console fingerprint follows the snapshot").isNotNull();
            assertThat(n.modulesFingerprint()).as("the digest's fingerprint").isEqualTo(homes.fingerprint());
            assertThat(n.identity().stream().anyMatch(e -> e.id().equals(ID))).as("the digest's identity").isEqualTo(present);
        }
    }
}

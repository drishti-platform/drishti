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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The host's side of the kept images and the build queue (i11 V1): the settings' defaults and refusals, the kept folder beside the work
 * folder no more, the one queue, the engine card's {@code kept} block, the host-wide cap and the legacy folder cleaned once at start.
 */
@Tag("kernel")
class KeptHostWiringTest {

    @Test
    void theDefaultsAreTheCacheFolderOfTheDataFolderAndTheQueueComputedFromTheCores(@TempDir Path root) {
        EngineHostSettings s = EngineHostSettings.of(k -> null, root, root.resolve("config"), root.resolve("data"));
        assertThat(s.keptRoot()).isEqualTo(root.resolve("data/cache/engine-images"));
        assertThat(s.keptMaxBytes()).isZero();
        assertThat(s.builds().coresPerBuild()).isEqualTo(4);
        assertThat(s.builds().max()).isZero();
        assertThat(s.builds().force()).isZero();
    }

    @Test
    void theCacheRootAndTheNamedKeysAreRead(@TempDir Path root) {
        Map<String, String> set = Map.of("DRISHTI_CACHE_ROOT", root.resolve("c").toString(), "drishti.engine-lib.kept-max-gb", "3",
                "drishti.engine-lib.builds.max", "2", "drishti.engine-lib.builds.force", "5", "drishti.engine-lib.builds.hold-seconds", "7");
        EngineHostSettings s = EngineHostSettings.of(set::get, root, root.resolve("config"), root.resolve("data"));
        assertThat(s.keptRoot()).isEqualTo(root.resolve("c/engine-images"));
        assertThat(s.keptMaxBytes()).isEqualTo(3L << 30);
        assertThat(s.builds().max()).isEqualTo(2);
        assertThat(s.builds().force()).isEqualTo(5);
        assertThat(s.builds().hold().toSeconds()).isEqualTo(7);
    }

    @Test
    void aBadNumberNamesItsKey(@TempDir Path root) {
        assertThatThrownBy(() -> EngineHostSettings.of(Map.of("drishti.engine-lib.builds.cores-per-build", "0")::get, root, root.resolve("c"), root.resolve("d")))
                .hasMessageContaining("drishti.engine-lib.builds.cores-per-build");
        assertThatThrownBy(() -> EngineHostSettings.of(Map.of("drishti.engine-lib.kept-max-gb", "lots")::get, root, root.resolve("c"), root.resolve("d")))
                .hasMessageContaining("drishti.engine-lib.kept-max-gb");
    }

    @Test
    void theHostHoldsOneQueueTheCardShowsTheKeptBlockAndTheCapMovesWithTheSetting(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            assertThat(host.builds().describe()).containsKeys("limit", "running", "waiting", "counts");
            assertThat(host.require("group-totals").keptCard()).containsKeys("builds");
            assertThat(host.require("group-totals").keptCard()).as("the scratch rows of the builds running now (engine API 0.1.10)").containsEntry("scratchBytes", 0L);
            assertThat(host.keptRoom()).as("no guard set: every engine takes the free space of its folder").isNull();
            host.keptLimitBytes(123);
            assertThat(host.keptLimitBytes()).isEqualTo(123);
            assertThat(host.keptBytes()).isZero();
            assertThat(host.freeKept(0)).isZero();
            assertThat(host.keptRoot()).isEqualTo(s.keptRoot());
        }
    }

    @Test
    void theLegacyKeptFolderLosesOnlyImagesAndPartFilesAtStart(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        Path legacy = Files.createDirectories(s.workRoot().getParent().resolve("group-totals/kept/2026-11-20"));
        Path image = legacy.resolve("x-0123456789abcdef0123456789abcdef.kept");
        com.ash.drishtiplatform.api.engine.host.ImageFile.write(image, Map.of("engine", "x"), w -> w.floats("rows", 4, 2, (r, into) -> {
            into[0] = r;
            into[1] = r;
        }));
        Path part = Files.writeString(legacy.resolve("x-1.part"), "half");
        Path other = Files.writeString(legacy.resolve("notes.txt"), "an operator's file");
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            assertThat(image).doesNotExist();
            assertThat(part).doesNotExist();
            assertThat(other).exists();
            assertThat(host.legacyRemoved()).isEqualTo(2);
        }
    }
}

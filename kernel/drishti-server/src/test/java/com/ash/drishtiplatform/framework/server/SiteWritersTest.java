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
package com.ash.drishtiplatform.framework.server;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.common.support.Roots;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Each Admin writer of site files lands in the site folder and is refused, with the way out, inside the release (PRODUCTION_STANDARD.md, "Site configuration"). */
@Tag("kernel")
class SiteWritersTest {

    @TempDir
    Path dir;
    Path release;
    Path site;
    String savedHome;
    String savedSite;
    String savedConfig;

    @BeforeEach
    void setUp() throws Exception {
        release = Files.createDirectories(dir.resolve("release/config"));
        site = Files.createDirectories(dir.resolve("etc-drishti"));
        savedHome = System.getProperty(Roots.HOME);
        savedSite = System.getProperty(Roots.SITE);
        savedConfig = System.getProperty(Roots.CONFIG);
        System.setProperty(Roots.CONFIG, release.toString());      // an earlier test's server start publishes its own config folder into the JVM: the release here is this one
        System.setProperty(Roots.HOME, dir.resolve("release").toString());
        System.setProperty(Roots.SITE, site.toString());
    }

    @AfterEach
    void tearDown() {
        restore(Roots.HOME, savedHome);          // the test JVM's own roots (TestRun) stay for the tests that follow
        restore(Roots.SITE, savedSite);
        restore(Roots.CONFIG, savedConfig);
    }

    private static void restore(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }

    @Test
    void anUploadedTableGoesToTheSiteLayerAndBothLayersAreRead() throws Exception {
        Path shipped = Files.createDirectories(release.resolve("tables/bi"));
        Files.copy(Path.of(TestRoots.repo(), "config", "tables", "bi", "world_economics_economies.table.yaml"), shipped.resolve("world_economics_economies.table.yaml"));
        Path mine = Files.createDirectories(site.resolve("tables/bi"));
        Files.writeString(mine.resolve("my_own.table.yaml"), Files.readString(shipped.resolve("world_economics_economies.table.yaml"))
                .replace("world_economics_economies", "my_own"));
        com.ash.drishtiplatform.framework.server.admin.ArtifactPaths paths = new com.ash.drishtiplatform.framework.server.admin.ArtifactPaths(dir.resolve("p"), dir.resolve("i"), dir.resolve("c"),
                dir.resolve("b"), site.resolve("tables"));
        Path target = paths.biFile("table", "bi.another");
        assertThat(target.startsWith(site)).isTrue();
        Files.createDirectories(target.getParent());
        Roots.guardWrite(target);                                    // allowed: the site layer
        assertThatThrownBy(() -> Roots.guardWrite(release.resolve("tables/bi/x.table.yaml"))).hasMessageContaining("release folder");
        var tables = new com.ash.drishtiplatform.framework.server.tables.TablesService(release.resolve("tables"), org.mockito.Mockito.mock(com.ash.drishtiplatform.framework.server.data.DataViewService.class), null, null, () -> false, 10, 10, null)
                .site(site.resolve("tables"));
        assertThat(tables.writeRoot()).isEqualTo(site.resolve("tables").toAbsolutePath().normalize());
        var names = tables.catalogue().entries().stream().map(e -> e.name()).toList();
        assertThat(names).anyMatch(n -> n.endsWith("world_economics_economies")).anyMatch(n -> n.endsWith("my_own"));
    }
}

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
package com.ash.drishtiplatform.framework.server.items;

import com.ash.drishtiplatform.framework.server.analytics.items.ProductItemKinds;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Dirs;
import com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Located;
import com.ash.drishtiplatform.framework.common.resolution.PackResolver;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The BI watcher also listens to the folders of the modules that are on (i9e phase 0): a report added to a module's folder is seen with no request. */
@Tag("kernel")
class ItemFolderModuleWatchTest {

    @TempDir Path dir;

    @Test
    void aFileAddedToAModulesBiFolderIsPickedUp() throws Exception {
        Path module = Files.createDirectories(dir.resolve("modules/sample/rupaka"));
        Path site = Files.createDirectories(dir.resolve("site/rupaka"));
        Path tables = Files.createDirectories(dir.resolve("site/tables"));
        java.util.function.Function<String, List<Located>> scan = kind -> {
            List<Located> out = new ArrayList<>();
            if ("rupaka".equals(kind)) {
                try (Stream<Path> s = Files.walk(module)) {
                    s.filter(f -> f.getFileName().toString().endsWith(".report.yaml")).sorted().forEach(f ->
                            out.add(new Located("rupaka", f.getFileName().toString(), PackResolver.Layer.MODULE, "sample", f, module.relativize(f).toString())));
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }
            return out;
        };
        try (ItemFolder folder = new ItemFolder(site.toString(), tables.toString(), Duration.ofMillis(100), "poll").withKinds(ProductItemKinds.all())
                .withModuleDirs(kind -> "rupaka".equals(kind) ? List.of(module) : List.of())
                .withResolution(scan, Map.of("rupaka", new Dirs(site, null), "tables", new Dirs(tables, null)))) {
            folder.start();
            assertThat(folder.item("file:report:desk")).isEmpty();
            Files.createDirectories(module.resolve("reports"));
            Files.writeString(module.resolve("reports/desk.report.yaml"), "title: Desk\npages: []\n");
            long end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (folder.item("file:report:desk").isEmpty() && System.nanoTime() < end) {
                Thread.sleep(100);
            }
            assertThat(folder.item("file:report:desk")).as("the module's report, seen by the watcher").isPresent();
            assertThat(folder.moduleOf("file:report:desk")).as("the module that holds the file").isEqualTo("sample");
            assertThat(folder.moduleOf("file:report:nobody")).isEmpty();
        }
    }
}

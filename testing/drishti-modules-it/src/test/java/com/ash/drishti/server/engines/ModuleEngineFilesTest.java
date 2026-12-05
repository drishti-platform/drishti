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
package com.ash.drishti.server.engines;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.lake.tck.TestRoots;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The site's engine folder holds the core's engine files and the modules' own, nothing else (the part of EngineCatalogueTest that reads a module). */
@Tag("module")
@Tag("module-banking")
class ModuleEngineFilesTest {

    static final Path REPO = Path.of(TestRoots.repo()).toAbsolutePath().normalize();

    @Test
    void theSiteFolderHoldsTheCoresEngineFilesAndEachModuleItsOwn() throws Exception {
        EngineCatalogue c = EngineCatalogue.load();
        Path site = REPO.resolve("config/engines");
        ObjectMapper yaml = new ObjectMapper(new YAMLFactory());
        List<String> files = new java.util.ArrayList<>(c.all().stream().map(EngineCatalogue.Entry::file).toList());
        // the platform engines (drishti-engines 0.1.0: capacity, indicators, query, and the Python worker) ship in lib/engines: their files sit in the site folder,
        // "not installed" without the jar; a module's own engines' files (banking's, Drishti Risk's two, the genomics workbench) sit in the module's engines folder
        files.addAll(List.of("capacity.yaml", "indicators.yaml", "query.yaml", "python.yaml"));
        try (var listed = Files.list(site)) {
            assertThat(listed.map(f -> f.getFileName().toString()).sorted().toList()).as("a file without an engine")
                    .containsExactlyInAnyOrderElementsOf(files);
        }
    }

    @Test
    void eachModuleHoldsItsEnginesFilesInItsOwnFolder() throws Exception {
        assertThat(names(REPO.resolve("modules/banking/engines"))).containsExactlyInAnyOrder("ccr.yaml", "exposure.yaml", "frtb-sa.yaml", "market-risk.yaml",
                "mr-cube.yaml", "sensitivities.yaml", "simm.yaml", "var.yaml");
        assertThat(names(REPO.resolve("modules/genomics/engines"))).containsExactly("genomics-workbench.yaml");
    }

    private static List<String> names(Path dir) throws Exception {
        try (var listed = Files.list(dir)) {
            return listed.map(f -> f.getFileName().toString()).sorted().toList();
        }
    }
}

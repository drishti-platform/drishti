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
package com.ash.drishti.module.conformance;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Check C16 (R6): a pack holds declarations only. A data file in a pack is named; {@code samples:} and {@code cases:} are the module's two exact lines. */
@Tag("kernel")
class ModuleConformancePacksTest {

    @TempDir
    Path dir;

    private List<String> run(String packYaml, String... more) throws IOException {
        Files.createDirectories(dir.resolve("packs/p"));
        Files.writeString(dir.resolve("packs/p/pack.yaml"), packYaml);
        List<String> files = new java.util.ArrayList<>(List.of("packs/p/pack.yaml"));
        files.addAll(List.of(more));
        return ModuleConformance.packsHoldNoData(dir, files);
    }

    @Test
    void aPackOfDeclarationsPassesWithOrWithoutItsTwoLines() throws IOException {
        assertThat(run("pack: p\n")).isEmpty();
        assertThat(run("pack: p\nsamples: ${module.dir}/testdata/p/samples\ncases: ${module.dir}/testdata/p/cases\n", "packs/p/sutras/a.sutra.yaml")).isEmpty();
    }

    @Test
    void aDataFileInAPackIsNamedWithWhereItGoes() throws IOException {
        for (String f : List.of("packs/p/samples/x.jsonl", "packs/p/tests/s/cases.jsonl", "packs/p/blob.gz", "packs/p/x.tar")) {
            assertThat(run("pack: p\n", f)).singleElement().asString().contains(f, "testdata/<pack>/");
        }
    }

    @Test
    void theTwoLinesAreExactlyTheModulesLayout() throws IOException {
        assertThat(run("pack: p\nsamples: samples\n")).singleElement().asString().contains("samples: must be exactly ${module.dir}/testdata/p/samples");
        assertThat(run("pack: p\ncases: ${module.dir}/testdata/other/cases\n")).singleElement().asString().contains("cases: must be exactly ${module.dir}/testdata/p/cases");
        assertThat(run("pack: p\nsamples: ${pack.dir}/samples\n")).hasSize(1);
    }
}

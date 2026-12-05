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
package com.ash.drishti.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** R6: where a pack's samples and Sutra test cases are, as {@code pack.yaml} names them: anchored, absolute and visible; absent is not an error. */
@Tag("kernel")
class PackDataTest {

    @TempDir
    Path tmp;

    private Path module(String id) throws IOException {
        Path m = Files.createDirectories(tmp.resolve("modules").resolve(id));
        Files.writeString(m.resolve("module.yaml"), "id: " + id + "\n");
        return m;
    }

    private static Path pack(Path module, String name, String yaml) throws IOException {
        Path p = Files.createDirectories(module.resolve("packs").resolve(name));
        Files.writeString(p.resolve("pack.yaml"), yaml);
        return p;
    }

    @Test
    void aModulePackNamesItsTwoFoldersWithTheModuleAnchorAsAbsolutePaths() throws IOException {
        Path m = module("trading");
        Path p = pack(m, "t", "pack: t\nsamples: ${module.dir}/testdata/t/samples\ncases: ${module.dir}/testdata/t/cases\n");
        PackData.Folders f = PackData.read(p);
        assertThat(f.samples()).isEqualTo(m.toAbsolutePath().normalize().resolve("testdata/t/samples")).isAbsolute();
        assertThat(f.cases()).isEqualTo(m.toAbsolutePath().normalize().resolve("testdata/t/cases")).isAbsolute();
        assertThat(PackData.moduleDir(p)).contains(m.toAbsolutePath().normalize());
    }

    @Test
    void anAbsentFolderIsNoErrorAndAFolderThatIsThereIsGiven() throws IOException {
        Path m = module("a");
        Path p = pack(m, "t", "pack: t\nsamples: ${module.dir}/testdata/t/samples\n");
        assertThat(PackData.read(p).samplesDir()).isEmpty();                           // an install: no test data
        assertThat(PackData.read(p).casesDir()).isEmpty();
        Files.createDirectories(m.resolve("testdata/t/samples"));
        assertThat(PackData.read(p).samplesDir()).isPresent();
    }

    @Test
    void aModulePackThatNamesNothingHasNoSamplesAndNoDefaultFolderInsideThePack() throws IOException {
        Path m = module("a");
        Path p = pack(m, "t", "pack: t\n");
        Files.createDirectories(p.resolve("samples"));                                  // an old-layout folder: never read for a module's pack
        PackData.Folders f = PackData.read(p);
        assertThat(f.samples()).isNull();
        assertThat(f.samplesDir()).isEmpty();
        assertThat(f.cases()).isNull();
    }

    @Test
    void aBareRelativeValueIsRefusedInAModuleAndModuleDirOutsideOne() throws IOException {
        Path m = module("a");
        Path p = pack(m, "t", "pack: t\nsamples: samples\n");
        assertThatThrownBy(() -> PackData.of(p, Map.of("samples", "samples"))).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("bare relative path").hasMessageContaining("${module.dir}/testdata/t/samples");
        Path site = Files.createDirectories(tmp.resolve("site/s"));
        assertThatThrownBy(() -> PackData.of(site, Map.of("samples", "${module.dir}/testdata/s/samples"))).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not in a module");
    }

    @Test
    void aPackOutsideAModuleKeepsItsOwnSamplesAndTestsFoldersOrNamesThemWithThePackAnchor() throws IOException {
        Path site = Files.createDirectories(tmp.resolve("site/s"));
        PackData.Folders dflt = PackData.of(site, Map.of());
        assertThat(dflt.samples()).isEqualTo(site.toAbsolutePath().normalize().resolve("samples"));
        assertThat(dflt.cases()).isEqualTo(site.toAbsolutePath().normalize().resolve("tests"));
        PackData.Folders named = PackData.of(site, Map.of("samples", "${pack.dir}/docs/examples", "cases", "/var/lib/drishti/cases"));
        assertThat(named.samples()).isEqualTo(site.toAbsolutePath().normalize().resolve("docs/examples"));
        assertThat(named.cases()).isEqualTo(Path.of("/var/lib/drishti/cases"));
    }

    @Test
    void theParentsAreTheExtendsAndRequiresOfPackYaml() throws IOException {
        Path p = pack(module("a"), "t", "pack: t\nextends:\n- core\n- base\nrequires: [other]\n");
        assertThat(PackData.parents(p)).isEqualTo(List.of("core", "base", "other"));
        assertThat(PackData.parents(tmp.resolve("nowhere"))).isEmpty();
    }
}

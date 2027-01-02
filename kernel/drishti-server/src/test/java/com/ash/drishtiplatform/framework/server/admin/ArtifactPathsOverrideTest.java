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
package com.ash.drishtiplatform.framework.server.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.framework.common.resolution.ConfigResolution;
import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes;
import com.ash.drishtiplatform.framework.common.resolution.ModuleResources;
import com.ash.drishtiplatform.framework.common.resolution.ResolutionSettings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Admin's replacement of a BI file a module ships (i9e phase 0, Q2 R3): the one resolution says where the file is, and the replacement goes
 * in the override folder at the module's path; nothing is written beside the module's file by name, and with no override folder named it is
 * refused in words. A file of the kernel or the site, or a new one, stays an upload.
 */
@Tag("kernel")
class ArtifactPathsOverrideTest {

    /** The folder of the module these tests install (ModuleHomes reads its manifest). */
    private static final String MODULE = "modules/banking";

    @TempDir
    Path tmp;

    private Path write(String rel, String text) throws IOException {
        Path p = tmp.resolve(rel);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text);
        return p.toAbsolutePath().normalize();
    }

    /** The one module of these tests (the folder paths() names), with its manifest. */
    private void theModule() throws IOException {
        write(MODULE + "/module.yaml", "id: " + MODULE.substring(MODULE.indexOf('/') + 1) + "\nversion: 1.0.0\n");
    }

    private ArtifactPaths paths(List<Path> overrides) {
        Path config = tmp.resolve("config");
        Path site = config.resolve("packs");
        ModuleHomes homes = ModuleHomes.of(List.of(ModuleHomes.development(tmp.resolve(MODULE).toAbsolutePath())));
        ConfigResolution r = ConfigResolution.build(new ResolutionSettings(site, site.resolve("none"), site.resolve("core"), tmp.resolve("modules"),
                List.of(), homes, ModuleResources.dirsOf(config)), id -> true);
        return new ArtifactPaths(site, site.resolve("installed"), config.resolve("connectors"), config.resolve("rupaka"), config.resolve("tables"), () -> r)
                .withOverrides(() -> overrides);
    }

    @Test
    void aReplacementOfAModulesFileGoesInTheOverrideFolderAtTheModulesPath() throws IOException {
        theModule();
        Path shipped = write("modules/banking/tables/banking/var.table.yaml", "table: banking.var\n");
        Path shippedReport = write("modules/banking/rupaka/reports/banking/desk.report.yaml", "title: desk\n");
        Path ours = write("config/tables/site/ours.table.yaml", "table: site.ours\n");
        Path ov = tmp.resolve("overrides");
        ArtifactPaths p = paths(List.of(tmp.resolve("other-overrides"), ov));
        assertThat(p.biFile("table", "banking.var")).isEqualTo(shipped);                        // the file read, found through the resolution
        assertThat(p.overrideFor("table", "banking.var")).isEqualTo(ov.resolve("banking/tables/banking/var.table.yaml"));
        assertThat(p.overrideFor("report", "desk")).isNull();                                  // reports/banking/ is a domain folder of reports: not named by a plain report name
        assertThat(p.overrideFor("table", "site.ours")).isNull();                              // the site's own file: an upload as before
        assertThat(p.overrideFor("table", "banking.new")).isNull();
        assertThat(shippedReport).exists();
        assertThat(ours).exists();
    }

    @Test
    void aModelNamedWithAnUnderscoreHasItsFileAsTheModelsOwnRuleAllows() throws IOException {
        theModule();
        write("config/tables/trials/clinical_trials.model.yaml", "model: clinical_trials\n");    // a module's model: its id as the name
        ArtifactPaths p = paths(List.of());
        assertThat(p.biKey("model", "clinical_trials")).isEqualTo("tables/trials/clinical_trials.model.yaml");
        assertThat(p.biKey("model", "trials.clinical_trials")).isEqualTo("tables/trials/clinical_trials.model.yaml");
    }

    @Test
    void aModulesFileWithNoOverrideFolderIsRefusedInWords() throws IOException {
        theModule();
        write("modules/banking/tables/banking/var.table.yaml", "table: banking.var\n");
        assertThatThrownBy(() -> paths(List.of()).overrideFor("table", "banking.var")).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("shipped by the module banking").hasMessageContaining("drishti.overrides.dir");
    }
}

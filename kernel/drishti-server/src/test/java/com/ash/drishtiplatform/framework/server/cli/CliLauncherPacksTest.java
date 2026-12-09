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
package com.ash.drishtiplatform.framework.server.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The CLI loads the packs its command line names, so a pack is checked with its own About text (pack check on market-risk). */
@Tag("kernel")
class CliLauncherPacksTest {

    @Test
    void aPackFolderOrASutraInsideItIsEnabledAndAPackElsewhereIsReadFromItsParent(@TempDir Path dir) throws Exception {
        Path pack = Files.createDirectories(dir.resolve("my-bank"));
        Files.writeString(pack.resolve("pack.yaml"), "name: my-bank\nversion: 1.0.0\n");
        Path sutra = Files.createDirectories(pack.resolve("sutras/trade")).resolve("x.v1.sutra.yaml");
        Files.writeString(sutra, "rachana: 1\n");

        var byFolder = CliLauncher.packProperties(List.of("lint", pack.toString(), "--strict"));
        assertThat(byFolder.get("drishti.packs.enabled")).contains("my-bank");
        assertThat(byFolder).containsEntry("drishti.packs.installed-dir", dir.toAbsolutePath().normalize().toString());
        assertThat(byFolder.get("DRISHTI_PACKS_OVERLAY")).as("the site's added packs are not loaded beside it").contains("drishti-cli-no-added-packs-");

        assertThat(CliLauncher.packProperties(List.of("test", sutra.toString())).get("drishti.packs.enabled")).contains("my-bank");
        assertThat(CliLauncher.packProperties(List.of("design", dir.resolve("samples").toString()))).as("no pack named: nothing changes").isEmpty();
    }

    /**
     * A draft is made with the packs' graph configuration (the id-patterns: a CP-... value is a counterparty, so the title, F7 and the links
     * panel link to it). A run that loaded no pack (a modules folder holding no module package) would draft without every link and look
     * fine: it says so instead, and how to fix it.
     */
    @Test
    void aDraftWithNoPackLoadedIsRefusedWithTheFix() {
        String why = CliLauncher.draftWithoutPacks(List.of("design", "--each", "samples"), List.of(), "/site/modules");
        assertThat(why).contains("no pack is loaded").contains("/site/modules").contains("build modules").contains("DRISHTI_MODULES_HOME");
        assertThat(CliLauncher.draftWithoutPacks(List.of("design", "samples"), List.of("core"), "/site/modules")).as("packs loaded").isNull();
        assertThat(CliLauncher.draftWithoutPacks(List.of("lint", "pack"), List.of(), "/site/modules")).as("only a draft needs the graph").isNull();
    }
}

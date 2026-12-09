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
package com.ash.drishtiplatform.framework.packs.module;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A retired module id stops the start with the modules to switch instead; no alias, no migration (docs/plans/MODULE_RATIONALISATION.md). */
@Tag("kernel")
class RetiredModulesTest {

    @Test
    void aSwitchFileOfARetiredModuleIsRefusedNamingTheNewModules(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("economy.yaml"), "enabled: true\n");
        Files.writeString(dir.resolve("external_data.yaml"), "enabled: true\n");
        var lines = RetiredModules.lines(dir, k -> null);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0)).contains("economy.yaml").contains("is retired").contains("external_data").contains("news_and_events");
        assertThat(RetiredNames.message(lines)).startsWith("the server cannot start");
    }

    @Test
    void aSettingOfARetiredModuleIsRefusedAndAnUnrelatedOneIsNot(@TempDir Path dir) {
        var lines = RetiredModules.lines(dir, k -> "drishti.modules.capitalmarkets.enabled".equals(k) ? "environment DRISHTI_MODULES_CAPITALMARKETS_ENABLED" : null);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0)).contains("drishti.modules.capitalmarkets.enabled").contains("external_data");
        assertThat(RetiredModules.lines(dir, k -> null)).isEmpty();
        assertThat(RetiredModules.lines(null, k -> null)).isEmpty();
    }

    @Test
    void anApplicationsRetiredIdsAreItsManifestsToDeclareAndRefusedLikeTheStockOnes(@TempDir Path dir) throws Exception {
        var manifest = new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory()).readTree("""
                id: sample
                settings:
                  retired-modules:
                    - {id: old-sample, use: "the module sample (the pack old is in it)"}
                """);
        var more = RetiredModules.declared(manifest);
        assertThat(more).containsEntry("old-sample", "the module sample (the pack old is in it)");
        Files.writeString(dir.resolve("old-sample.yaml"), "enabled: true\n");
        assertThat(RetiredModules.lines(dir, k -> null)).isEmpty();
        var lines = RetiredModules.lines(dir, k -> null, more);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0)).contains("old-sample.yaml").contains("the module sample");
    }

    @Test
    void theKernelRetiresOnlyTheStockModulesIds() {
        assertThat(RetiredModules.RETIRED.keySet()).containsExactlyInAnyOrder("economy", "capitalmarkets", "capital-markets");
    }

    @Test
    void aSettingUnderAnOldHyphenIdIsRefusedNamingTheOldAndTheNewKey(@TempDir Path dir) throws Exception {
        var lines = RetiredModules.lines(dir, k -> "drishti.modules.market-data.enabled".equals(k) || "drishti.modules.market-data.activation".equals(k)
                ? "environment" : null);
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0)).contains("drishti.modules.market-data.enabled").contains("drishti.modules.market_data.");
        assertThat(lines.get(1)).contains("drishti.modules.market-data.activation").contains("market_data");
        Files.writeString(dir.resolve("market-data.yaml"), "enabled: false\n");
        assertThat(RetiredModules.lines(dir, k -> null)).hasSize(1);
        assertThat(RetiredModules.lines(dir, k -> "drishti.modules.market_data.enabled".equals(k) ? "environment" : null)).hasSize(1);
    }
}

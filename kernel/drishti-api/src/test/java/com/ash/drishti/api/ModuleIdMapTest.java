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

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The i9f rename map: every old id is a hyphen id, every new id obeys the one rule, and a name is mapped only in the scope module. */
@Tag("kernel")
class ModuleIdMapTest {

    @Test
    void everyOldIdHasAHyphenAndEveryNewIdObeysTheRule() {
        assertThat(ModuleIdMap.all()).isNotEmpty();
        ModuleIdMap.all().forEach((old, now) -> {
            assertThat(old).as("old id " + old).contains("-");
            assertThat(now).as("new id " + now).matches("[a-z0-9_]+");
            assertThat(now).isEqualTo(old.replace('-', '_').replace("energy_analytics", "energy_analytics_py").replace("_py_py", "_py"));
        });
    }

    @Test
    void theStockModulesAndBankingAreInTheMap() {
        assertThat(ModuleIdMap.current("external-data")).isEqualTo("external_data");
        assertThat(ModuleIdMap.current("news-and-events")).isEqualTo("news_and_events");
        assertThat(ModuleIdMap.current("market-data")).isEqualTo("market_data");
        assertThat(ModuleIdMap.current("reference-data")).isEqualTo("reference_data");
        assertThat(ModuleIdMap.current("trading-systems")).isEqualTo("trading_systems");
    }

    @Test
    void aCurrentOrUnknownIdIsReturnedUnchanged() {
        assertThat(ModuleIdMap.current("external_data")).isEqualTo("external_data");
        assertThat(ModuleIdMap.current("banking")).isEqualTo("banking");
        assertThat(ModuleIdMap.current("something-else")).isEqualTo("something-else");
        assertThat(ModuleIdMap.current(null)).isNull();
        assertThat(ModuleIdMap.isOld("market-data")).isTrue();
        assertThat(ModuleIdMap.isOld("market_data")).isFalse();
    }

    @Test
    void theFolderOfAnOldIdIsMovedToTheNewIdOnce(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        java.nio.file.Path old = java.nio.file.Files.createDirectories(tmp.resolve("market-data"));
        java.nio.file.Files.writeString(old.resolve("state.json"), "{}");
        java.nio.file.Path now = ModuleIdMap.folder(tmp, "market_data");
        assertThat(now).isEqualTo(tmp.resolve("market_data"));
        assertThat(now.resolve("state.json")).exists();
        assertThat(old).doesNotExist();
        assertThat(ModuleIdMap.folder(tmp, "market_data")).as("a second call changes nothing").isEqualTo(now);
        assertThat(ModuleIdMap.folder(tmp, "geography")).as("nothing is created").isEqualTo(tmp.resolve("geography")).doesNotExist();
    }

    @Test
    void anExistingNewFolderIsNeverOverwritten(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        java.nio.file.Files.createDirectories(tmp.resolve("market-data"));
        java.nio.file.Files.createDirectories(tmp.resolve("market_data"));
        ModuleIdMap.folder(tmp, "market_data");
        assertThat(tmp.resolve("market-data")).as("both stay: the operator decides").exists();
    }

    @Test
    void aNameIsMappedOnlyInTheModuleScope() {
        assertThat(ModuleIdMap.name("module", "market-data")).isEqualTo("market_data");
        assertThat(ModuleIdMap.name("connector", "market-data")).isEqualTo("market-data");
        assertThat(ModuleIdMap.name("command", "market-data")).isEqualTo("market-data");
    }
}

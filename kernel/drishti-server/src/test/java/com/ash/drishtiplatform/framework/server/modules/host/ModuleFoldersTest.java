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
package com.ash.drishtiplatform.framework.server.modules.host;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The folders of an old (hyphen) module id move once to the new id; a clash is refused in words (gate G-BC M4, M6). */
@Tag("kernel")
class ModuleFoldersTest {

    @Test
    void theFolderOfAnOldIdIsMovedToTheNewIdOnce(@TempDir Path tmp) throws Exception {
        Path old = Files.createDirectories(tmp.resolve("market-data"));
        Files.writeString(old.resolve("state.json"), "{}");
        Path now = ModuleFolders.folder(tmp, "market_data");
        assertThat(now).isEqualTo(tmp.resolve("market_data"));
        assertThat(now.resolve("state.json")).exists();
        assertThat(old).doesNotExist();
        assertThat(ModuleFolders.folder(tmp, "market_data")).as("a second call changes nothing").isEqualTo(now);
        assertThat(ModuleFolders.folder(tmp, "geography")).as("nothing is created").isEqualTo(tmp.resolve("geography")).doesNotExist();
    }

    @Test
    void bothFoldersPresentRefuseInWordsAndMoveNothing(@TempDir Path tmp) throws Exception {
        Files.createDirectories(tmp.resolve("market-data"));
        Files.createDirectories(tmp.resolve("market_data"));
        assertThatThrownBy(() -> ModuleFolders.folder(tmp, "market_data")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("market-data").hasMessageContaining("market_data").hasMessageContaining("both exist");
        assertThat(tmp.resolve("market-data")).exists();
    }

    @Test
    void theUpgradeMovesModuleLakeAndFeedFoldersOnceAndRefusesAClash(@TempDir Path data) throws Exception {
        for (String p : new String[] {"modules/market-data", "compute/modules/market-data", "delta/market-data", "delta/demo/market-data",
                "iceberg/reference-data", "lake/market-data", "feeds/market-data", "feeds/news-and-events"}) {
            Files.writeString(Files.createDirectories(data.resolve(p)).resolve("x.txt"), "x");
        }
        var moved = ModuleFolders.upgrade(data, k -> null);
        assertThat(moved).hasSize(8);
        for (String p : new String[] {"modules/market_data", "compute/modules/market_data", "delta/market_data", "delta/demo/market_data",
                "iceberg/reference_data", "lake/market_data", "feeds/market_data", "feeds/news_and_events"}) {
            assertThat(data.resolve(p).resolve("x.txt")).as(p).exists();
        }
        assertThat(data.resolve("feeds/market-data")).doesNotExist();
        assertThat(ModuleFolders.upgrade(data, k -> null)).as("once: a second start changes nothing").isEmpty();

        Files.createDirectories(data.resolve("lake/market-data"));
        assertThatThrownBy(() -> ModuleFolders.upgrade(data, k -> null)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("lake/market-data").hasMessageContaining("lake/market_data").hasMessageContaining("both exist");
    }

    @Test
    void aRelocatedFeedFolderIsUpgradedToo(@TempDir Path data, @TempDir Path feeds) throws Exception {
        Files.createDirectories(feeds.resolve("market-data"));
        ModuleFolders.upgrade(data, k -> "DRISHTI_FEEDS".equals(k) ? feeds.toString() : null);
        assertThat(feeds.resolve("market_data")).isDirectory();
    }

    /** Frozen until ReleaseNames.OLD_FORMS_REMOVED_IN: the parents the upgrade looks in only shrink; adding one needs this test's owner. */
    @Test
    void theLegacyParentListIsFrozenAndOnlyShrinks() {
        java.util.Set<String> frozen = java.util.Set.of("modules", "compute/modules", "delta", "delta/demo", "iceberg", "files", "lake", "feeds");
        org.assertj.core.api.Assertions.assertThat(frozen).containsAll(ModuleFolders.LEGACY_PARENTS);
    }
}

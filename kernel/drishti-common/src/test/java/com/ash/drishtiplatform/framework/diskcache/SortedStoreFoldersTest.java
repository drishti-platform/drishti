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
package com.ash.drishtiplatform.framework.diskcache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Store folders have one owner: a new store always gets a folder of its own, making one never empties a folder, and a store open in
 * this process is known without probing (and so without dropping) RocksDB's lock on it.
 */
@Tag("kernel")
class SortedStoreFoldersTest {

    @Test
    void aRepeatedSequenceNumberStillGivesTwoFoldersAndBothStoresWork(@TempDir Path root) throws Exception {
        try (SortedStore first = SortedStore.createNew(root, "live")) {
            SortedStore.SEQUENCE.decrementAndGet();                     // the next name repeats the first one's
            try (SortedStore second = SortedStore.createNew(root, "live")) {
                assertThat(second.dir()).isNotEqualTo(first.dir());
                assertThat(second.dir().getFileName().toString()).startsWith("live-");
                first.put("k", new byte[] {1});
                first.finish();
                second.put("k", new byte[] {2});
                second.finish();
                assertThat(first.get("k")).containsExactly(1);
                assertThat(second.get("k")).containsExactly(2);
            }
        }
    }

    @Test
    void aFolderHoldingFilesIsRefusedAndLeftAsItWas(@TempDir Path root) throws Exception {
        Path dir = root.resolve("taken");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("a-file"), "kept");
        assertThatThrownBy(() -> SortedStore.create(dir)).isInstanceOf(IOException.class).hasMessageContaining("holds files");
        assertThat(dir.resolve("a-file")).hasContent("kept");
        try (var files = Files.list(dir)) {
            assertThat(files.toList()).hasSize(1);
        }
    }

    @Test
    void aStoreOpenHereIsInUseWithoutProbingItsLockAndItsHolderCarriesOn(@TempDir Path root) throws Exception {
        try (SortedStore held = SortedStore.createNew(root, "live")) {
            held.put("a", new byte[] {1});
            Path lock = held.dir().resolve("LOCK");
            FileTime lockTime = Files.getLastModifiedTime(lock);
            int probes = SortedStore.PROBES.get();
            assertThat(SortedStore.inUse(held.dir())).isTrue();
            assertThat(SortedStore.inUse(held.dir().resolve("..").resolve(held.dir().getFileName()))).as("by another spelling").isTrue();
            assertThat(SortedStore.PROBES.get()).as("the lock was not probed").isEqualTo(probes);
            held.put("b", new byte[] {2});
            held.finish();
            assertThat(held.get("a")).containsExactly(1);
            assertThat(held.get("b")).containsExactly(2);
            assertThat(Files.getLastModifiedTime(lock)).isEqualTo(lockTime);
        }
    }

    @Test
    void openingAStoreThisProcessHoldsIsRefusedAndTheHolderIsUnharmed(@TempDir Path root) throws Exception {
        try (SortedStore held = SortedStore.createNew(root, "live")) {
            held.put("a", new byte[] {1});
            held.finish();
            assertThat(SortedStore.open(held.dir())).isNull();
            assertThatThrownBy(() -> SortedStore.create(held.dir())).isInstanceOf(IOException.class);
            held.put("b", new byte[] {2});
            held.finish();
            assertThat(held.get("a")).containsExactly(1);
            assertThat(held.get("b")).containsExactly(2);
        }
    }

    @Test
    void aClosedStoreIsNoLongerInUseAndCanBeOpenedAgain(@TempDir Path root) throws Exception {
        SortedStore s = SortedStore.createNew(root, "live");
        s.put("a", new byte[] {1});
        s.finish();
        Path dir = s.dir();
        s.closeKeepingFiles();
        assertThat(SortedStore.inUse(dir)).isFalse();
        try (SortedStore again = SortedStore.open(dir)) {
            assertThat(again).isNotNull();
            assertThat(again.get("a")).containsExactly(1);
        }
    }
}

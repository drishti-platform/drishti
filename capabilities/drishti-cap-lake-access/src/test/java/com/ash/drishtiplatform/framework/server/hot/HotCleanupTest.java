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
package com.ash.drishtiplatform.framework.server.hot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotHealth;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotUnavailable;
import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.Tier;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The four clean-up rules, the ENOSPC path and the start-up sweep (i12 H4). A fixed clock; file ages are set by hand. */
@Tag("kernel")
class HotCleanupTest {

    static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");

    @TempDir
    Path tmp;
    ExecutorService pool;
    HotMemoryServiceTest.TextBuilder builder;
    AtomicReference<String> stamp = new AtomicReference<>("1");
    AtomicReference<List<LocalDate>> held = new AtomicReference<>(List.of());
    List<String> audit = new ArrayList<>();

    HotMemoryService service(Map<String, String> settings) throws IOException {
        pool = Executors.newFixedThreadPool(2);
        builder = new HotMemoryServiceTest.TextBuilder();
        HotMapper mapper = f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { });
        HotMemoryService s = new HotMemoryService(HotConfig.from(settings::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()), mapper,
                (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", stamp.get()), Map.of()), pool, Clock.fixed(NOW, ZoneOffset.UTC),
                l -> { synchronized (audit) { audit.add(l); } });
        s.register(new HotSpec("tvar", "sample", List.of("t"), builder, OptionalInt.empty(), OptionalInt.empty(), false));
        s.heldDates(spec -> held.get());
        return s;
    }

    @AfterEach
    void tearDown() {
        if (pool != null) {
            pool.shutdownNow();
        }
    }

    private static LocalDate day(int d) {
        return LocalDate.of(2026, 12, d);
    }

    private Path dateFolder(int d) {
        return tmp.resolve("hot/sample/tvar/" + day(d));
    }

    private static void age(Path f, int days) throws IOException {
        Files.setLastModifiedTime(f, FileTime.from(NOW.minusSeconds(days * 86_400L)));
    }

    private long files(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return 0;
        }
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(Files::isRegularFile).count();
        }
    }

    /**
     * i12 H8-4 gate risk: a hot root from before the whole-digest naming holds {@code <format>-<16 characters>.hot} files; no digest names them
     * now, so they would sit on disk uncounted by the budget. The start sweep deletes them (counted, audited); other names stay as before.
     */
    @Test
    void theStartSweepDeletesFilesNamedByTheOldSixteenCharacterDigest() throws Exception {
        HotMemoryService s = service(Map.of());
        held.set(List.of(day(16)));
        Path old = Files.createDirectories(dateFolder(16)).resolve("text-0123456789abcdef.hot");
        Files.writeString(old, "stamp-1");
        Path now = dateFolder(16).resolve("text-" + "0123456789abcdef".repeat(4) + ".hot");
        Files.writeString(now, "stamp-1");                               // the new naming: its 64 characters end in a 16-character run, preceded by no hyphen
        HotCleanup.Result r = s.start();
        assertThat(r.deleted()).isEqualTo(1);
        assertThat(old).doesNotExist();
        assertThat(now).exists();
        assertThat(audit).anyMatch(a -> a.contains("legacy name") && a.contains("text-0123456789abcdef.hot"));
    }

    @Test
    void theStartSweepDeletesOnlyPartFilesAndReportsUnknownNames() throws Exception {
        HotMemoryService s = service(Map.of());
        Path building = Files.createDirectories(tmp.resolve("hot/building"));
        Files.writeString(building.resolve("a.part"), "half");
        Files.writeString(building.resolve("b.part"), "half");
        Path kept = Files.createDirectories(dateFolder(16)).resolve("text-1-d1.hot");
        Files.writeString(kept, "stamp-1");
        Files.writeString(tmp.resolve("hot/README.txt"), "not ours");
        HotCleanup.Result r = s.start();
        assertThat(r.deleted()).isEqualTo(2);
        assertThat(kept).exists();                                       // a file of a date with no entry yet: kept (reused when warmed)
        assertThat(r.unknown()).contains("README.txt");
        assertThat(tmp.resolve("hot/README.txt")).exists();
        assertThat(audit).anyMatch(a -> a.contains("deleted building/a.part") || a.contains("deleted building/b.part"));
    }

    @Test
    void aFileKeptFromYesterdayIsReusedWhenTheDigestMatches() throws Exception {
        HotMemoryService s = service(Map.of());
        s.warm("tvar", day(16)).get();
        int built = builder.builds.get();
        pool.shutdownNow();
        HotMemoryService again = service(Map.of());                      // a restart: the same hot folder
        again.start();
        again.warm("tvar", day(16)).get();
        assertThat(builder.builds.get()).as("a restart reuses the file").isZero();
        assertThat(built).isEqualTo(1);
    }

    @Test
    void aDigestMismatchIsDeletedOnceUnleasedAndNeverWhileLeased() throws Exception {
        HotMemoryService s = service(Map.of());
        s.warm("tvar", day(16)).get();
        HotLease l = s.lease("tvar", day(16));                           // holds the d1 file
        stamp.set("2");
        s.warm("tvar", day(16)).get();                                   // d2 built, d1 replaced but leased: closing
        assertThat(files(dateFolder(16))).isEqualTo(2);
        s.sweep();
        assertThat(files(dateFolder(16))).as("a leased file survives the sweep").isEqualTo(2);
        l.close();
        assertThat(files(dateFolder(16))).isEqualTo(1);
        Files.writeString(dateFolder(16).resolve("text-1-dold.hot"), "stray");
        s.sweep();
        assertThat(files(dateFolder(16))).as("a stray file of an older digest goes").isEqualTo(1);
    }

    @Test
    void outsideTheWindowAndOlderThanTheGraceGoesPinnedAndRecentStay() throws Exception {
        HotMemoryService s = service(Map.of("drishti.hot.resident-dates", "1", "drishti.hot.window-dates", "2"));
        held.set(List.of(day(16), day(15)));
        for (int d : new int[] {16, 15, 10, 9, 8}) {
            Files.createDirectories(dateFolder(d));
            Files.writeString(dateFolder(d).resolve("text-1-d1.hot"), "stamp-1");
            age(dateFolder(d).resolve("text-1-d1.hot"), d == 8 ? 0 : 3);   // the 8th was written just now: inside the grace
        }
        s.pin("tvar", day(9), Tier.MAPPED);
        s.start();
        assertThat(dateFolder(16).resolve("text-1-d1.hot")).exists();     // in the window
        assertThat(dateFolder(15).resolve("text-1-d1.hot")).exists();
        assertThat(dateFolder(10).resolve("text-1-d1.hot")).doesNotExist();   // outside, 3 days old
        assertThat(dateFolder(9).resolve("text-1-d1.hot")).exists();      // pinned
        assertThat(dateFolder(8).resolve("text-1-d1.hot")).exists();      // younger than the grace
        assertThat(dateFolder(10)).doesNotExist();                        // the empty folder is removed too
    }

    @Test
    void theDiskBudgetEvictsTheLeastRecentlyUsedFirstNeverLeasedNeverPinned() throws Exception {
        // three 7-byte files against a 14-byte cap: one must go, the least recently used unpinned unleased one
        HotMemoryService s = service(Map.of("drishti.hot.disk.max-gb", Double.toString(14.0 / (1L << 30)), "drishti.hot.resident-dates", "0",
                "drishti.hot.window-dates", "9"));
        for (int d : new int[] {10, 11, 12}) {
            s.warm("tvar", day(d)).get();
        }
        try (HotLease l = s.lease("tvar", day(12))) {
            s.lease("tvar", day(11)).close();                            // 11 used after 10
            s.pin("tvar", day(10), Tier.MAPPED);                         // the LRU date is pinned: skipped
            HotCleanup.Result r = s.sweep();
            assertThat(r.deleted()).isEqualTo(1);
            assertThat(files(dateFolder(10))).isEqualTo(1);
            assertThat(files(dateFolder(12))).as("leased").isEqualTo(1);
            assertThat(files(dateFolder(11))).as("the unpinned unleased least recently used went").isZero();
            assertThat(l.view(HotMemoryServiceTest.TextView.class).text).isEqualTo("stamp-1");
        }
    }

    @Test
    void diskFullDeletesThePartSweepsRetriesOnceThenServesCold() throws Exception {
        HotMemoryService s = service(Map.of());
        builder.spaceFailures.set(1);
        try (HotLease l = s.lease("tvar", day(16))) {
            assertThat(l.view(HotMemoryServiceTest.TextView.class).text).isEqualTo("stamp-1");   // the retry built it
        }
        assertThat(builder.builds.get()).isEqualTo(2);
        assertThat(files(tmp.resolve("hot/building"))).isZero();
        assertThat(audit).anyMatch(a -> a.contains("disk full, one clean-up and one retry"));
        builder.spaceFailures.set(5);
        assertThatThrownBy(() -> s.lease("tvar", day(15))).isInstanceOf(HotUnavailable.class).hasMessageContaining("COLD");
        assertThat(builder.builds.get()).isEqualTo(4);                    // one try and one retry, no more
        assertThat(files(tmp.resolve("hot/building"))).isZero();
        assertThat(s.health().level()).isEqualTo(HotHealth.Level.DEGRADED);
        assertThat(s.status(HotFilter.ALL).targets().get(0).lastError()).isPresent();
    }

    @Test
    void theTickSweepsOnTheIntervalOnly() throws Exception {
        HotMemoryService s = service(Map.of("drishti.hot.cleanup.interval", "1h"));
        Path part = Files.createDirectories(tmp.resolve("hot/building")).resolve("old.part");
        Files.writeString(part, "x");
        s.tick();                                                        // lastSweep was never: runs
        assertThat(part).doesNotExist();
        Files.writeString(part, "x");
        s.tick();                                                        // the fixed clock has not moved an hour: no sweep
        assertThat(part).exists();
    }
}

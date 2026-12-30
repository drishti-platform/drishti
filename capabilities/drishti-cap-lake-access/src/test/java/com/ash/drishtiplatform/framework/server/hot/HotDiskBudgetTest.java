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

import com.ash.drishtiplatform.api.hot.HotBuilder;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotView;
import com.ash.drishtiplatform.api.hot.Tier;
import com.ash.drishtiplatform.api.kernel.hot.DeleteResult;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The disk budget of the hot folder (review ruling 3, test 1 of the old VarTierDiskCap suite): four files of 100 KB, one of them a currency variant,
 * a 250 KB cap, the least recently used first, and the rules around it: a leased, pinned or in-window file is never evicted by the cap, the
 * free-space floor evicts below the cap, every deletion is one audit line, a delete outside the hot folder is refused, and the defaults
 * (50 GB; {@code 0} is no byte cap but the floor still works; {@code 0} on an old key is not set).
 */
@Tag("kernel")
class HotDiskBudgetTest {

    static final int KB100 = 100 * 1024;

    static final class Sized implements HotBuilder {
        @Override
        public String formatId() {
            return "sz-1";
        }

        @Override
        public String inputsDigest(HotInputs in) {
            return "d" + in.dayStamps().get("t");
        }

        @Override
        public void build(HotInputs in, Path out) throws IOException {
            Files.write(out, new byte[KB100]);
        }

        @Override
        public HotView open(Path file, HotMapper mapper) throws IOException {
            mapper.map(file);
            return () -> { };
        }
    }

    static final class Moving extends Clock {
        final AtomicReference<Instant> t = new AtomicReference<>(Instant.parse("2026-12-17T10:00:00Z"));

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId z) {
            return this;
        }

        @Override
        public Instant instant() {
            return t.get();
        }

        void tick() {
            t.updateAndGet(i -> i.plusSeconds(60));
        }
    }

    interface ThrowingRunnable {
        void run() throws Exception;
    }

    @TempDir
    Path tmp;
    HotLease held;
    ExecutorService pool = Executors.newFixedThreadPool(2);
    Moving clock = new Moving();
    List<String> audit = new ArrayList<>();
    HotMemoryService svc;

    static LocalDate day(int d) {
        return LocalDate.of(2026, 12, d);
    }

    private HotMemoryService service(Map<String, String> settings, List<LocalDate> held) throws IOException {
        Map<String, String> cfg = new java.util.HashMap<>(Map.of("drishti.hot.resident-dates", "1", "drishti.hot.window-dates", "1", "drishti.hot.resident.mode", "off"));
        cfg.putAll(settings);
        HotMapper mapper = f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { });
        svc = new HotMemoryService(HotConfig.from(cfg::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()), mapper,
                (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of()), pool, clock, l -> { synchronized (audit) { audit.add(l); } });
        svc.register(new HotSpec("var", "sample", List.of("t"), new Sized(), OptionalInt.empty(), OptionalInt.empty(), false));
        svc.heldDates(spec -> held);
        return svc;
    }

    /** d10, d11, d11/eur and d12 built a minute apart in that order; then the roll with only d12 in the window: three files ON_DISK, d12 held. */
    private void fourFiles() throws Exception {
        fourFiles(() -> { });
    }

    private void fourFiles(ThrowingRunnable beforeTheRoll) throws Exception {
        svc.warm("var", day(10)).get();
        clock.tick();
        svc.warm("var", day(11)).get();
        clock.tick();
        svc.warm("var", day(12)).get();
        clock.tick();
        svc.warm("var", day(11), "eur").get();
        beforeTheRoll.run();
        svc.roll("var").get();
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private long deletions() {
        synchronized (audit) {
            return audit.stream().filter(a -> a.startsWith("hot clean-up deleted ")).count();
        }
    }

    private static HotFilter date(int d) {
        return new HotFilter(Optional.empty(), Optional.of("var"), Optional.of(day(d)), Optional.empty());
    }

    @Test
    void theCapFreesExactlyTheOldestUsedAndStatusListsTheRest() throws Exception {
        service(Map.of("drishti.hot.disk.max-gb", Double.toString(250.0 * 1024 / (1L << 30))), List.of(day(12)));
        fourFiles();
        assertThat(svc.status(HotFilter.ALL).diskBytes()).as("400 KB reported").isEqualTo(4L * KB100);
        HotCleanup.Result r = svc.sweep();
        assertThat(r.deleted()).isEqualTo(2);
        assertThat(r.bytes()).as("exactly 200 KB").isEqualTo(2L * KB100);
        assertThat(deletions()).as("one audit line per deletion").isEqualTo(2);
        List<HotStatus.Entry> rest = svc.status(HotFilter.ALL).entries();
        assertThat(rest).extracting(HotStatus.Entry::date, HotStatus.Entry::variant).as("the two newest used stay, newest date first")
                .containsExactly(org.assertj.core.groups.Tuple.tuple(day(12), ""), org.assertj.core.groups.Tuple.tuple(day(11), "eur"));
        assertThat(rest.get(1).state()).isEqualTo("ON_DISK");
        assertThat(rest.get(1).bytes()).isEqualTo(KB100);
        assertThat(rest.get(1).stamp().inputsDigest()).isEqualTo("d1");
        assertThat(rest.get(0).state()).as("in the window: never evicted by the cap").isEqualTo("MAPPED");
        DeleteResult d = svc.delete(date(11));
        assertThat(d.deleted()).isEqualTo(1);
        try (var s = Files.walk(tmp.resolve("hot/sample/var"))) {
            assertThat(s.filter(f -> f.toString().endsWith(".hot")).map(f -> f.getParent().getFileName().toString()).collect(Collectors.toList())).containsExactly("2026-12-12");
        }
    }

    @Test
    void leasedPinnedAndInWindowFilesSurviveAnImpossibleCap() throws Exception {
        service(Map.of("drishti.hot.disk.max-gb", "0.0000000001"), List.of(day(12)));
        fourFiles(() -> {
            svc.pin("var", day(10), Tier.MAPPED);                        // pinned: outside the roll
            held = svc.lease("var", day(11), "eur");                     // leased across the roll: closing, its file is live
        });
        HotCleanup.Result r = svc.sweep();
        assertThat(r.deleted()).as("only the unleased unpinned out-of-window file goes").isEqualTo(1);
        assertThat(svc.status(HotFilter.ALL).entries()).extracting(HotStatus.Entry::date, HotStatus.Entry::variant)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(day(12), ""), org.assertj.core.groups.Tuple.tuple(day(10), ""),
                        org.assertj.core.groups.Tuple.tuple(day(11), "eur"));
        held.close();
    }

    @Test
    void theFreeSpaceFloorEvictsBelowTheCapAndZeroIsNoByteCap() throws Exception {
        service(Map.of("drishti.hot.disk.max-gb", "0"), List.of(day(12)));
        fourFiles();
        svc.freeSpaceProbe(() -> 50.0);
        assertThat(svc.sweep().deleted()).as("no byte cap and plenty of free space: nothing goes").isZero();
        svc.freeSpaceProbe(() -> 5.0);                                   // below drishti.hot.disk.min-free-pct (10)
        assertThat(svc.sweep().deleted()).as("below the floor: every unpinned unleased file outside the window goes").isEqualTo(3);
        assertThat(svc.status(HotFilter.ALL).entries()).extracting(HotStatus.Entry::date).containsExactly(day(12));
    }

    @Test
    void aDeleteOutsideTheHotFolderIsRefused() throws Exception {
        service(Map.of(), List.of(day(12)));
        Path outside = Files.writeString(tmp.resolve("lake-file.parquet"), "not hot");
        assertThatThrownBy(() -> svc.paths().delete(outside)).isInstanceOf(HotPathRefused.class);
        assertThat(outside).exists();
    }

    @Test
    void theDefaultsAre50GbAndAnOldZeroIsNotSet() {
        assertThat(HotConfig.from(k -> null, tmp).diskMaxGb()).isEqualTo(50.0);
        assertThat(HotConfig.from(HotKeyAliases.apply(Map.of("drishti.var.tier.max-disk-gb", "0")::get, l -> { }), tmp).diskMaxGb()).isEqualTo(50.0);
        assertThat(HotConfig.from(Map.of("drishti.hot.disk.max-gb", "0")::get, tmp).diskMaxGb()).isZero();
    }
}

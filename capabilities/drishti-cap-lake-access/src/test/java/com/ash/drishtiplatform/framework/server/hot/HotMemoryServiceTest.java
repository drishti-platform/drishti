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

import com.ash.drishtiplatform.api.kernel.hot.DeleteResult;
import com.ash.drishtiplatform.api.hot.HotBuilder;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotStamp;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import com.ash.drishtiplatform.api.hot.HotView;
import com.ash.drishtiplatform.api.hot.Tier;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The hot-memory core (i12 H2): single flight, leases, atomic swap, the guarded delete. A fake clock, no lake. */
@Tag("kernel")
class HotMemoryServiceTest {

    static final LocalDate D = LocalDate.of(2026, 12, 16);

    /** A view over the mapped file: its text, and whether it was closed. */
    public static final class TextView implements HotView {
        final String text;
        final AtomicBoolean closed = new AtomicBoolean();

        TextView(String text) {
            this.text = text;
        }

        @Override
        public void close() {
            closed.set(true);
        }
    }

    /** Writes the stamp of the input into the file; counts builds; can be held back by a latch. */
    public static class TextBuilder implements HotBuilder {
        final AtomicInteger builds = new AtomicInteger();
        volatile CountDownLatch gate;
        final AtomicInteger spaceFailures = new AtomicInteger();   // the next n builds write half a file and fail with no space left
        final List<TextView> opened = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public String formatId() {
            return "text-1";
        }

        @Override
        public String inputsDigest(HotInputs in) {
            return "d" + in.dayStamps().get("t");
        }

        @Override
        public void build(HotInputs in, Path out) throws IOException {
            builds.incrementAndGet();
            if (spaceFailures.getAndDecrement() > 0) {
                Files.writeString(out, "half");
                throw new IOException("No space left on device");
            }
            CountDownLatch g = gate;
            if (g != null) {
                try {
                    g.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            Files.writeString(out, "stamp-" + in.dayStamps().get("t"));
        }

        @Override
        public HotView open(Path file, HotMapper mapper) throws IOException {
            HotMapping m = mapper.map(file);
            byte[] b = new byte[m.buffer().remaining()];
            m.buffer().duplicate().get(b);
            TextView v = new TextView(new String(b, StandardCharsets.UTF_8));
            opened.add(v);
            return v;
        }
    }

    @TempDir
    Path tmp;
    Path lake;
    TextBuilder builder;
    AtomicReference<String> stamp = new AtomicReference<>("1");
    ExecutorService pool;
    HotMemoryService svc;
    List<String> audit = new java.util.concurrent.CopyOnWriteArrayList<>();
    Clock clock = Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() throws IOException {
        lake = Files.createDirectories(tmp.resolve("lake"));
        Files.writeString(lake.resolve("part-0.parquet"), "lake file");
        builder = new TextBuilder();
        pool = Executors.newFixedThreadPool(4);
        HotConfig cfg = HotConfig.from(k -> null, tmp);
        HotPaths paths = new HotPaths(tmp.resolve("hot"), List.of(lake));
        // the mapper reads the file into a heap buffer: the lifecycle under test is the service's, not the OS's
        HotMapper mapper = f -> new HotMapping(java.nio.ByteBuffer.wrap(Files.readAllBytes(f)), () -> { });
        svc = new HotMemoryService(cfg, paths, mapper, (spec, date) -> new HotInputs(spec.target(), date, Map.of("t", stamp.get()), Map.of()), pool,
                clock, audit::add);
        svc.register(new HotSpec("tvar", "sample", List.of("trading.positions"), builder, OptionalInt.empty(), OptionalInt.empty(), false));
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    @Test
    void secondCallerJoinsTheFirstBuild() throws Exception {
        builder.gate = new CountDownLatch(1);
        var a = svc.warm("tvar", D);
        var b = svc.warm("tvar", D);
        assertThat(b).isSameAs(a);                                    // one flight per (target, date)
        builder.gate.countDown();
        HotStamp s = a.get(10, TimeUnit.SECONDS);
        assertThat(builder.builds).hasValue(1);
        assertThat(s.inputsDigest()).isEqualTo("d1");
        try (HotLease l = svc.lease("tvar", D)) {
            assertThat(l.view(TextView.class).text).isEqualTo("stamp-1");
            assertThat(l.tier()).isEqualTo(Tier.MAPPED);
        }
        assertThat(builder.builds).hasValue(1);
    }

    @Test
    void aLeaseOnAColdDateBuildsOnceForEightReaders() throws Exception {
        ExecutorService readers = Executors.newFixedThreadPool(8);
        try {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<String>>();
            for (int i = 0; i < 8; i++) {
                futures.add(readers.submit(() -> {
                    try (HotLease l = svc.lease("tvar", D)) {
                        return l.view(TextView.class).text;
                    }
                }));
            }
            for (var f : futures) {
                assertThat(f.get(10, TimeUnit.SECONDS)).isEqualTo("stamp-1");
            }
        } finally {
            readers.shutdownNow();
        }
        assertThat(builder.builds).hasValue(1);
    }

    @Test
    void sameDigestIsOnlyChecked() throws Exception {
        svc.warm("tvar", D).get(10, TimeUnit.SECONDS);
        HotStamp s = svc.warm("tvar", D).get(10, TimeUnit.SECONDS);
        assertThat(builder.builds).hasValue(1);
        assertThat(s.checkedAt()).isEqualTo(clock.instant());
    }

    @Test
    void aLeaseHoldsTheFileAndTheMappingUntilItCloses() throws Exception {
        svc.warm("tvar", D).get(10, TimeUnit.SECONDS);
        HotLease l = svc.lease("tvar", D);
        TextView v = l.view(TextView.class);
        Path file = hotFile();
        DeleteResult r = svc.delete(HotFilter.ALL);
        assertThat(r.marked()).isEqualTo(1);
        assertThat(r.deleted()).isZero();
        assertThat(file).exists();
        assertThat(v.closed).isFalse();
        assertThat(svc.status(HotFilter.ALL).entries()).as("listed as CLOSING (hidden only from new leases)").singleElement()
                .satisfies(e -> {
                    assertThat(e.state()).isEqualTo("CLOSING");
                    assertThat(e.deletePending()).isTrue();
                });
        l.close();
        assertThat(v.closed).isTrue();
        assertThat(file).doesNotExist();
        l.close();                                                    // idempotent
    }

    @Test
    void deleteWithoutLeasesRemovesTheFile() throws Exception {
        svc.warm("tvar", D).get(10, TimeUnit.SECONDS);
        Path file = hotFile();
        DeleteResult r = svc.delete(new HotFilter(Optional.of("sample"), Optional.of("tvar"), Optional.of(D)));
        assertThat(r.deleted()).isEqualTo(1);
        assertThat(r.bytes()).isPositive();
        assertThat(file).doesNotExist();
        assertThat(lake.resolve("part-0.parquet")).exists();
    }

    @Test
    void aSamePrefixDifferentDigestIsNeverReused() throws Exception {
        stamp.set("x".repeat(20) + "1");                              // the two digests share their first 16 characters
        svc.warm("tvar", D).get(10, TimeUnit.SECONDS);
        Path file = hotFile();
        HotLease old = svc.lease("tvar", D);                          // an old reader is inside
        stamp.set("x".repeat(20) + "2");
        svc.warm("tvar", D).get(10, TimeUnit.SECONDS);                // refresh: a distinct file, built fresh
        assertThat(builder.builds).hasValue(2);
        try (var s = Files.walk(svc.paths().root())) {
            assertThat(s.filter(p -> p.toString().endsWith(".hot")).count()).isEqualTo(2);
        }
        old.close();                                                  // the replaced entry's last reader leaves
        assertThat(file).as("the replaced entry's own file goes with its last reader").doesNotExist();
        try (HotLease live = svc.lease("tvar", D)) {
            assertThat(live.view(TextView.class).closed.get()).isFalse();
            assertThat(live.view(TextView.class).text).isEqualTo("stamp-" + "x".repeat(20) + "2");
        }
        DeleteResult r = svc.delete(HotFilter.ALL);
        assertThat(r.deleted()).isEqualTo(1);
    }

    @Test
    void swapUnderEightReadersNeverShowsAHalfUpdatedOrClosedView() throws Exception {
        svc.warm("tvar", D).get(10, TimeUnit.SECONDS);
        AtomicBoolean stop = new AtomicBoolean();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        ExecutorService readers = Executors.newFixedThreadPool(8);
        try {
            for (int i = 0; i < 8; i++) {
                readers.submit(() -> {
                    while (!stop.get()) {
                        try (HotLease l = svc.lease("tvar", D)) {
                            TextView v = l.view(TextView.class);
                            String digest = l.stamp().inputsDigest();
                            if (!v.text.equals("stamp-" + digest.substring(1)) || v.closed.get()) {
                                failure.compareAndSet(null, new AssertionError("torn: " + v.text + " / " + digest + " closed=" + v.closed));
                            }
                        } catch (Throwable t) {
                            failure.compareAndSet(null, t);
                        }
                    }
                });
            }
            for (int n = 2; n <= 40; n++) {
                stamp.set(Integer.toString(n));
                svc.warm("tvar", D).get(10, TimeUnit.SECONDS);
            }
        } finally {
            stop.set(true);
            readers.shutdown();
            readers.awaitTermination(10, TimeUnit.SECONDS);
        }
        assertThat(failure.get()).isNull();
        // a warm that joins a flight started with the previous stamp may skip that step: after one more warm the newest stamp is served
        svc.warm("tvar", D).get(10, TimeUnit.SECONDS);
        try (HotLease l = svc.lease("tvar", D)) {
            assertThat(l.stamp().inputsDigest()).isEqualTo("d40");
            assertThat(l.view(TextView.class).text).isEqualTo("stamp-40");
        }
        assertThat(builder.builds.get()).isBetween(2, 41);
        // every replaced file was deleted once unleased: one file is left
        try (var s = Files.list(hotFile().getParent())) {
            assertThat(s.count()).isEqualTo(1);
        }
        assertThat(builder.opened.stream().filter(v -> !v.closed.get()).count()).isEqualTo(1);
    }

    @Test
    void theGuardRefusesDotDotSymlinksAndALakeRoot() throws Exception {
        HotPaths paths = svc.paths();
        assertThatThrownBy(() -> paths.delete(paths.root().resolve("../lake/part-0.parquet"))).isInstanceOf(HotPathRefused.class);
        assertThatThrownBy(() -> paths.delete(lake.resolve("part-0.parquet"))).isInstanceOf(HotPathRefused.class);
        assertThatThrownBy(() -> paths.delete(lake)).isInstanceOf(HotPathRefused.class);
        assertThatThrownBy(() -> paths.delete(paths.root())).isInstanceOf(HotPathRefused.class);
        Path link = paths.root().resolve("escape");
        Files.createSymbolicLink(link, lake);
        assertThatThrownBy(() -> paths.delete(link)).isInstanceOf(HotPathRefused.class);
        assertThatThrownBy(() -> paths.delete(link.resolve("part-0.parquet"))).isInstanceOf(HotPathRefused.class);
        assertThat(lake.resolve("part-0.parquet")).exists();
    }

    @Test
    void aHotFolderOverlappingALakeIsRefusedAtStart() throws Exception {
        assertThatThrownBy(() -> new HotPaths(lake, List.of(lake))).isInstanceOf(HotPathRefused.class);
        assertThatThrownBy(() -> new HotPaths(lake.resolve("hot"), List.of(lake))).isInstanceOf(HotPathRefused.class);   // inside a lake
        assertThatThrownBy(() -> new HotPaths(tmp, List.of(lake))).isInstanceOf(HotPathRefused.class);                  // a parent of a lake
    }

    @Test
    void pinsAndSchedulesAreKeptAndTheScheduleRunsWhenDue() throws Exception {
        svc.pin("tvar", D, Tier.RESIDENT);
        svc.warm("tvar", D).get(10, TimeUnit.SECONDS);
        HotStatus st = svc.status(HotFilter.ALL);
        assertThat(st.entries()).singleElement().satisfies(e -> assertThat(e.pinned()).isTrue());
        svc.unpin("tvar", D);
        assertThat(svc.status(HotFilter.ALL).entries().get(0).pinned()).isFalse();
        LocalDate other = D.minusDays(1);
        svc.schedule("tvar", other, Tier.MAPPED, clock.instant().plusSeconds(60));
        svc.schedule("tvar", D.minusDays(2), Tier.MAPPED, clock.instant().minusSeconds(1));
        assertThat(svc.schedules()).hasSize(2);
        svc.tick();
        assertThat(svc.schedules()).hasSize(1);                       // only the due one ran
        assertThatThrownBy(() -> svc.pin("tvar", D, Tier.COLD)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> svc.lease("nope", D)).isInstanceOf(IllegalArgumentException.class);
        assertThat(audit).anyMatch(a -> a.contains("pinned RESIDENT"));
    }

    @Test
    void aFailedBuildLeavesNoPartFileAndReportsInWords() throws Exception {
        Path building = svc.paths().root().resolve("building");
        svc.register(new HotSpec("bad", "sample", List.of("t"), new HotBuilder() {
            @Override
            public String formatId() {
                return "bad-1";
            }

            @Override
            public String inputsDigest(HotInputs in) {
                return "x";
            }

            @Override
            public void build(HotInputs in, Path out) throws IOException {
                Files.writeString(out, "half");
                throw new IOException("no space left on device");
            }

            @Override
            public HotView open(Path file, HotMapper mapper) {
                throw new AssertionError();
            }
        }, OptionalInt.empty(), OptionalInt.empty(), false));
        assertThatThrownBy(() -> svc.lease("bad", D)).isInstanceOf(IOException.class).hasMessageContaining("no space left");
        assertThat(building).isDirectory();
        try (var s = Files.list(building)) {
            assertThat(s.count()).isZero();
        }
        assertThat(svc.health().reasons()).anyMatch(r -> r.contains("bad:"));
    }

    @Test
    void aSectionMappingIsHeldByTheEntryAndReleasedWithIt() throws Exception {
        AtomicInteger sections = new AtomicInteger();
        AtomicInteger released = new AtomicInteger();
        HotMapper counting = new HotMapper() {
            @Override
            public HotMapping map(Path f) throws IOException {
                return new HotMapping(java.nio.ByteBuffer.wrap(Files.readAllBytes(f)), released::incrementAndGet);
            }

            @Override
            public HotMapping map(Path f, long offset, long length) throws IOException {
                sections.incrementAndGet();
                byte[] all = Files.readAllBytes(f);
                return new HotMapping(java.nio.ByteBuffer.wrap(all, (int) offset, (int) length).slice(), released::incrementAndGet);
            }
        };
        HotMemoryService own = new HotMemoryService(HotConfig.from(k -> null, tmp), new HotPaths(tmp.resolve("hot2"), List.of(lake)), counting,
                (spec, date) -> new HotInputs(spec.target(), date, Map.of("t", "1"), Map.of()), pool, clock, audit::add);
        own.register(new HotSpec("sect", "sample", List.of("trading.positions"), new TextBuilder() {
            @Override
            public HotView open(Path file, HotMapper mapper) throws IOException {
                HotMapping a = mapper.map(file, 0, 5);          // "stamp"
                HotMapping b = mapper.map(file, 6, 1);          // "1"
                return new TextView(StandardCharsets.UTF_8.decode(a.buffer().duplicate()) + "+" + StandardCharsets.UTF_8.decode(b.buffer().duplicate()));
            }
        }, OptionalInt.empty(), OptionalInt.empty(), false));
        try (HotLease l = own.lease("sect", D)) {
            assertThat(l.view(TextView.class).text).isEqualTo("stamp+1");
            assertThat(sections).hasValue(2);
            assertThat(released).hasValue(0);
        }
        own.delete(HotFilter.ALL);
        assertThat(released).as("both section mappings released with the entry").hasValue(2);
    }

    private Path hotFile() throws IOException {
        try (var s = Files.walk(svc.paths().root())) {
            return s.filter(p -> p.toString().endsWith(".hot")).findFirst().orElseThrow();
        }
    }
}

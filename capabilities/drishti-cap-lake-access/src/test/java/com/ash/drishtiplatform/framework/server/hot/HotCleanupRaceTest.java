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

import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.kernel.hot.HotHealth;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Readers close, builds publish and the clean-up deletes at the same time: no request or build fails, or is reported, because another was first. */
@Tag("kernel")
class HotCleanupRaceTest {

    private static final int ROUNDS = 1500;
    private static final int SWAPS = 150;
    private static final LocalDate D = LocalDate.of(2026, 12, 16);
    private static final List<String> TARGETS = List.of("a", "b", "c");

    @TempDir
    Path tmp;
    private final ExecutorService pool = Executors.newFixedThreadPool(16);
    private final Map<String, Integer> stamps = new ConcurrentHashMap<>();

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private interface Step {
        void run(int i) throws Exception;
    }

    private Future<?> rounds(int n, Step s) {
        return pool.submit(() -> {
            for (int i = 0; i < n; i++) {
                s.run(i);
            }
            return null;
        });
    }

    private Future<?> until(AtomicBoolean stop, Step s) {
        return pool.submit(() -> {
            for (int i = 0; !stop.get(); i++) {
                s.run(i);
            }
            return null;
        });
    }

    private static void all(List<Future<?>> work) throws Exception {
        for (Future<?> f : work) {
            f.get(120, TimeUnit.SECONDS);
        }
    }

    private HotPaths paths() throws IOException {
        return new HotPaths(tmp.resolve("hot"), List.of());
    }

    private HotMemoryService service(HotPaths paths) {
        HotMemoryService s = new HotMemoryService(HotConfig.from(Map.of("drishti.hot.resident.mode", "touch")::get, tmp), paths,
                f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { }),
                (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", String.valueOf(stamps.getOrDefault(spec.target(), 1))), Map.of()), pool, Clock.systemUTC(), x -> { });
        s.arrowProbe(() -> true);
        TARGETS.forEach(t -> s.register(new HotSpec(t, "sample", List.of("t"), new HotMemoryServiceTest.TextBuilder(), OptionalInt.empty(), OptionalInt.empty(), false)));
        return s;
    }

    @Test
    void readersCloseWhileFilesAreReplacedAndSweptAndNoneFailsAndHealthStaysUp() throws Exception {
        HotMemoryService svc = service(paths());
        for (String t : TARGETS) {
            svc.warm(t, D, "").get(30, TimeUnit.SECONDS);
        }
        AtomicBoolean stop = new AtomicBoolean();
        List<Future<?>> background = new ArrayList<>();
        for (int r = 0; r < 6; r++) {
            int first = r;
            background.add(until(stop, i -> {
                try (HotLease l = svc.lease(TARGETS.get((first + i) % TARGETS.size()), D)) {
                    assertThat(l.view(HotMemoryServiceTest.TextView.class).closed).as("a view in use").isFalse();
                }
            }));
        }
        background.add(until(stop, i -> assertThat(svc.sweep().refused()).isEmpty()));
        background.add(until(stop, i -> assertThat(svc.health().level()).as(svc.health().reasons().toString()).isEqualTo(HotHealth.Level.UP)));
        try {
            all(TARGETS.stream().<Future<?>>map(t -> rounds(SWAPS, i -> {
                stamps.put(t, i + 2);
                svc.warm(t, D, "").get(30, TimeUnit.SECONDS);
            })).toList());
        } finally {
            stop.set(true);
        }
        all(background);
        assertThat(svc.cleanupFailures()).isZero();
        assertThat(svc.problems()).isEmpty();
        for (String t : TARGETS) {
            assertThat(svc.targets().get(t).lastError()).isNull();
            assertThat(svc.targets().get(t).closing).as("nothing is left closing").isEmpty();
            try (var files = Files.list(svc.paths().root().resolve("sample").resolve(t).resolve(D.toString()))) {
                assertThat(files.count()).as("one file of " + t).isEqualTo(1);
            }
        }
    }

    @Test
    void aBuildPublishesIntoADateFolderWhileTheCleanUpRemovesEmptyFolders() throws Exception {
        HotPaths paths = paths();
        AtomicBoolean stop = new AtomicBoolean();
        Future<?> sweep = until(stop, i -> paths.removeEmptyFolders());
        try {
            all(TARGETS.stream().<Future<?>>map(t -> rounds(ROUNDS, i -> {
                Path part = paths.newPart();
                Files.write(part, new byte[8]);
                Path dest = paths.root().resolve("sample").resolve(t).resolve(D.plusDays(i % 3).toString()).resolve("f" + i + ".hot");
                paths.publish(part, dest);
                assertThat(paths.delete(dest)).isEqualTo(8);
            })).toList());
        } finally {
            stop.set(true);
        }
        sweep.get(60, TimeUnit.SECONDS);
        paths.removeEmptyFolders();
        try (var left = Files.list(paths.root())) {
            assertThat(left.map(p -> p.getFileName().toString()).toList()).as("every emptied folder went, building/ stays").containsExactly("building");
        }
    }

    @Test
    void twoDeletersOfOneFileBothSucceedAndItsBytesCountOnce() throws Exception {
        HotPaths paths = paths();
        Path file = Files.createDirectories(paths.root().resolve("sample/a/" + D)).resolve("f.hot");
        CyclicBarrier ready = new CyclicBarrier(2, () -> {
            try {
                Files.write(file, new byte[8]);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        CyclicBarrier done = new CyclicBarrier(2);
        AtomicLong freed = new AtomicLong();
        Step deleter = i -> {
            ready.await(30, TimeUnit.SECONDS);
            freed.addAndGet(paths.delete(file));
            done.await(30, TimeUnit.SECONDS);
        };
        all(List.of(rounds(ROUNDS, deleter), rounds(ROUNDS, deleter)));
        assertThat(freed).hasValue(8L * ROUNDS);
    }

    @Test
    void aFileThatCannotBeDeletedNeverFailsTheReaderIsReportedWhileItIsThereAndGoesWithTheNextCleanUp() throws Exception {
        HotMemoryService svc = service(paths());
        svc.warm("a", D, "").get(30, TimeUnit.SECONDS);
        HotLease old = svc.lease("a", D);
        stamps.put("a", 2);
        svc.warm("a", D, "").get(30, TimeUnit.SECONDS);
        Path folder = svc.paths().root().resolve("sample/a/" + D);
        Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            old.close();                                             // the last reader: the delete is refused by the file system, the request does not see it
            assertThat(svc.cleanupFailures()).isEqualTo(1);
            assertThat(svc.health().level()).isEqualTo(HotHealth.Level.DEGRADED);
            assertThat(svc.problems()).singleElement().asString().startsWith("a: 1 replaced files could not be deleted").contains("AccessDenied");
        } finally {
            Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        assertThat(svc.sweep().refused()).isEmpty();
        assertThat(svc.problems()).as("the file is gone, so is the problem").isEmpty();
        assertThat(svc.health().level()).isEqualTo(HotHealth.Level.UP);
        try (HotLease l = svc.lease("a", D)) {
            assertThat(l.view(HotMemoryServiceTest.TextView.class).text).isEqualTo("stamp-2");
        }
    }
}

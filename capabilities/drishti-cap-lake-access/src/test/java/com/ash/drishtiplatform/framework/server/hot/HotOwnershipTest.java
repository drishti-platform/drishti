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
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotStamp;
import com.ash.drishtiplatform.api.hot.HotView;
import com.ash.drishtiplatform.api.kernel.hot.DeleteResult;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Who may delete a hot file: nobody while a build has claimed it or an entry (current, closing or kept on disk) names it, whichever of the last
 * lease, the sweep, the budget and the administrator's delete comes first. Each interleaving is held open by a gate in the builder or the view.
 */
@Tag("kernel")
class HotOwnershipTest {

    static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");
    static final LocalDate D = LocalDate.of(2026, 12, 16);
    static final LocalDate OLD = D.minusDays(9);

    /** As the text builder, with a step run once after a file is opened (published and not yet swapped in) and one when a view closes. */
    static final class Gated extends HotMemoryServiceTest.TextBuilder {
        final AtomicReference<Runnable> afterOpen = new AtomicReference<>();
        final AtomicReference<Runnable> onClose = new AtomicReference<>();

        @Override
        public HotView open(Path file, HotMapper mapper) throws IOException {
            HotMemoryServiceTest.TextView v = (HotMemoryServiceTest.TextView) super.open(file, mapper);
            Runnable r = afterOpen.getAndSet(null);
            if (r != null) {
                r.run();
            }
            return new View(v, onClose);
        }
    }

    record View(HotMemoryServiceTest.TextView inner, AtomicReference<Runnable> onClose) implements HotView {
        @Override
        public void close() {
            inner.close();
            Runnable r = onClose.getAndSet(null);
            if (r != null) {
                r.run();
            }
        }
    }

    @TempDir
    Path tmp;
    final ExecutorService pool = Executors.newFixedThreadPool(4);
    final Gated builder = new Gated();
    final AtomicReference<String> stamp = new AtomicReference<>("1");
    final AtomicReference<List<LocalDate>> held = new AtomicReference<>(List.of(D));
    HotMemoryService svc;

    private void service(Map<String, String> settings) throws IOException {
        Map<String, String> cfg = new java.util.HashMap<>(Map.of("drishti.hot.resident-dates", "0", "drishti.hot.window-dates", "1", "drishti.hot.resident.mode", "off"));
        cfg.putAll(settings);
        svc = new HotMemoryService(HotConfig.from(cfg::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()),
                f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { }),
                (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", stamp.get()), Map.of()), pool, Clock.fixed(NOW, ZoneOffset.UTC), x -> { });
        svc.register(new HotSpec("tvar", "sample", List.of("t"), builder, OptionalInt.empty(), OptionalInt.empty(), false));
        svc.heldDates(spec -> held.get());
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private static void await(CountDownLatch l) {
        try {
            assertThat(l.await(20, TimeUnit.SECONDS)).as("the gate opened").isTrue();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<Path> files(LocalDate d) throws IOException {
        Path dir = svc.paths().root().resolve("sample/tvar/" + d);
        if (!Files.exists(dir)) {
            return List.of();
        }
        try (var s = Files.list(dir)) {
            return s.toList();
        }
    }

    private String served(LocalDate d) throws IOException {
        try (HotLease l = svc.lease("tvar", d)) {
            return l.view(View.class).inner().text;
        }
    }

    /** A date built, then rolled out of the window: its file is kept on disk. */
    private Path rolledOut() throws Exception {
        svc.warm("tvar", OLD).get(20, TimeUnit.SECONDS);
        svc.roll("tvar").get(20, TimeUnit.SECONDS);
        assertThat(svc.status(HotFilter.ALL).entries()).filteredOn(e -> e.date().equals(OLD)).singleElement().extracting(HotStatus.Entry::state).isEqualTo("ON_DISK");
        return files(OLD).get(0);
    }

    @Test
    void theSweepLeavesAFileThatIsPublishedAndNotYetSwappedIn() throws Exception {
        service(Map.of());
        svc.warm("tvar", D).get(20, TimeUnit.SECONDS);
        stamp.set("2");
        CountDownLatch published = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        builder.afterOpen.set(() -> {
            published.countDown();
            await(go);
        });
        CompletableFuture<HotStamp> rebuild = svc.warm("tvar", D);
        await(published);
        svc.sweep();
        go.countDown();
        rebuild.get(20, TimeUnit.SECONDS);
        assertThat(served(D)).isEqualTo("stamp-2");
        assertThat(files(D)).as("the file of the new entry").hasSize(1);
    }

    @Test
    void aDateLeasedAgainFromItsKeptFileCountsOnceAndTheBudgetLeavesIt() throws Exception {
        service(Map.of());
        Path file = rolledOut();
        held.set(List.of(D, OLD));
        assertThat(served(OLD)).isEqualTo("stamp-1");                    // the kept file is reused
        svc.warm("tvar", D).get(20, TimeUnit.SECONDS);
        assertThat(svc.status(HotFilter.ALL).diskBytes()).as("two dates, two files").isEqualTo(Files.size(file) * 2);
        svc.freeSpaceProbe(() -> 0.0);                                   // below the floor: every file the budget may take goes
        try (HotLease l = svc.lease("tvar", OLD)) {
            svc.sweep();
            assertThat(file).exists();
        }
    }

    @Test
    void aSweepInsideASwapNeverDeletesTheFileOfAReader() throws Exception {
        service(Map.of());
        svc.warm("tvar", D).get(20, TimeUnit.SECONDS);
        AtomicInteger swept = new AtomicInteger();
        try (HotLease reader = svc.lease("tvar", D)) {
            Path file = svc.targets().get("tvar").get(D, "").file;
            svc.inSwap = moment -> {
                if (moment.equals("swapped")) {                          // the old entry is out of the entries and not yet retired
                    svc.sweep();
                    assertThat(file).as("swept inside the swap: a reader holds it").exists();
                    swept.incrementAndGet();
                }
            };
            stamp.set("2");
            svc.warm("tvar", D).get(20, TimeUnit.SECONDS);
            assertThat(swept.get()).isEqualTo(1);
            svc.sweep();
            assertThat(file).as("swept after the swap: a reader holds it").exists();
        }
        assertThat(files(D)).as("the reader has left: the new file alone").containsExactly(svc.targets().get("tvar").get(D, "").file);
    }

    /** While the view of an entry that is being deleted closes, the date is asked again: the new entry takes the same file, which then stays. */
    private void leasedAgainWhile(Runnable delete, LocalDate d) throws Exception {
        AtomicReference<HotLease> again = new AtomicReference<>();
        builder.onClose.set(() -> {
            try {
                again.set(pool.submit(() -> svc.lease("tvar", d)).get(20, TimeUnit.SECONDS));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        delete.run();
        assertThat(again.get()).as("leased inside the delete").isNotNull();
        assertThat(files(d)).as("the new entry's file").containsExactly(svc.targets().get("tvar").get(d, "").file);
        again.get().close();
    }

    @Test
    void anAdminDeleteLeavesTheFileANewEntryHasReused() throws Exception {
        service(Map.of());
        svc.warm("tvar", D).get(20, TimeUnit.SECONDS);
        leasedAgainWhile(() -> svc.delete(HotFilter.ALL), D);
    }

    @Test
    void theBudgetLeavesTheFileANewEntryHasReused() throws Exception {
        service(Map.of());
        svc.warm("tvar", OLD).get(20, TimeUnit.SECONDS);
        svc.freeSpaceProbe(() -> 0.0);
        leasedAgainWhile(() -> svc.sweep(), OLD);
    }

    @Test
    void neitherAdminDeleteNorBudgetTakesAKeptFileABuildHasClaimed() throws Exception {
        service(Map.of());
        for (Runnable delete : List.<Runnable>of(() -> svc.delete(HotFilter.ALL), () -> svc.sweep())) {
            Path file = rolledOut();
            svc.freeSpaceProbe(() -> 0.0);
            CountDownLatch open = new CountDownLatch(1);
            CountDownLatch go = new CountDownLatch(1);
            builder.afterOpen.set(() -> {
                open.countDown();
                await(go);
            });
            CompletableFuture<HotStamp> reuse = svc.warm("tvar", OLD);
            await(open);
            delete.run();
            go.countDown();
            reuse.get(20, TimeUnit.SECONDS);
            assertThat(file).exists();
            assertThat(served(OLD)).isEqualTo("stamp-1");
            svc.freeSpaceProbe(() -> 100.0);
        }
    }

    @Test
    void aFileTheGraceRemovesLeavesNoRecordAndNoBytes() throws Exception {
        service(Map.of());
        Path file = rolledOut();
        Files.setLastModifiedTime(file, FileTime.from(NOW.minusSeconds(3 * 86_400L)));
        assertThat(svc.sweep().deleted()).isEqualTo(1);
        assertThat(file).doesNotExist();
        assertThat(svc.status(HotFilter.ALL).entries()).filteredOn(e -> e.date().equals(OLD)).isEmpty();
        assertThat(svc.status(HotFilter.ALL).diskBytes()).as("only the date in the window").isEqualTo(Files.size(files(D).get(0)));
    }

    @Test
    void anAdminDeleteAlsoMarksADateThatHasLeftTheWindowUnderAReader() throws Exception {
        service(Map.of());
        svc.warm("tvar", OLD).get(20, TimeUnit.SECONDS);
        HotLease reader = svc.lease("tvar", OLD);
        svc.roll("tvar").get(20, TimeUnit.SECONDS);                       // out of the window, still read: closing
        Path file = files(OLD).get(0);
        DeleteResult r = svc.delete(HotFilter.ALL);
        assertThat(r.marked()).isEqualTo(1);
        assertThat(file).exists();
        reader.close();
        assertThat(file).as("the administrator's delete is kept, not turned into a wait for the grace").doesNotExist();
    }
}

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
import com.ash.drishtiplatform.api.hot.Tier;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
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
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A pin, an unpin or a load that arrives while a date is being built is never lost: the entry that is swapped in shows the pin as it is then, and the
 * date ends on the inputs of the load, not on those the running build had read.
 */
@Tag("kernel")
class HotPinAndLoadRaceTest {

    static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");
    static final LocalDate D = LocalDate.of(2026, 12, 16);

    /** As the text builder, with a step run once after a file is opened (published and not yet swapped in) and one when a view closes. */
    static final class Gated extends HotMemoryServiceTest.TextBuilder {
        final AtomicReference<Runnable> afterOpen = new AtomicReference<>();
        final AtomicReference<Runnable> onClose = new AtomicReference<>();
        /** Runs between the two halves of a build: the file then says which inputs each half was read from. */
        volatile Runnable inBuild;
        java.util.function.Supplier<String> data = () -> "";

        @Override
        public void build(HotInputs in, Path out) throws IOException {
            Runnable r = inBuild;
            if (r == null) {
                super.build(in, out);
                return;
            }
            builds.incrementAndGet();
            String first = data.get();
            r.run();
            String second = data.get();
            Files.writeString(out, first.equals(second) ? "stamp-" + first : "mixed of " + first + " and " + second);
        }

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
        Map<String, String> cfg = new java.util.HashMap<>(Map.of("drishti.hot.resident-dates", "0", "drishti.hot.window-dates", "1", "drishti.hot.resident.mode", "touch"));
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

    private String served(LocalDate d) throws IOException {
        try (HotLease l = svc.lease("tvar", d)) {
            return l.view(View.class).inner().text;
        }
    }

    /** Touch, with one step run inside the next promotion. */
    private final AtomicReference<Runnable> inPromotion = new AtomicReference<>();

    private PageResidency gatedTouch() {
        PageResidency touch = new PageResidency.Touch(java.util.Optional.empty());
        return new PageResidency() {
            @Override
            public String mode() {
                return touch.mode();
            }

            @Override
            public java.util.Optional<String> note() {
                return touch.note();
            }

            @Override
            public long promote(HotMapping m) {
                Runnable r = inPromotion.getAndSet(null);
                if (r != null) {
                    r.run();
                }
                return touch.promote(m);
            }

            @Override
            public void demote(HotMapping m) {
                touch.demote(m);
            }

            @Override
            public long retouch(HotMapping m) {
                return touch.retouch(m);
            }
        };
    }

    private HotStatus.Entry entry() {
        return svc.status(HotFilter.ALL).entries().stream().filter(e -> e.date().equals(D) && !e.state().equals("CLOSING")).findFirst().orElseThrow();
    }

    @Test
    void aPinDuringARefreshIsOnTheNewEntry() throws Exception {
        service(Map.of());
        svc.warm("tvar", D).get(20, TimeUnit.SECONDS);
        stamp.set("2");
        CountDownLatch open = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        builder.afterOpen.set(() -> {
            open.countDown();
            await(go);
        });
        CompletableFuture<HotStamp> refresh = svc.warm("tvar", D);
        await(open);
        svc.pin("tvar", D, Tier.RESIDENT);
        go.countDown();
        refresh.get(20, TimeUnit.SECONDS);
        assertThat(served(D)).isEqualTo("stamp-2");
        assertThat(entry().pinned()).isTrue();
        assertThat(entry().tier()).isEqualTo(Tier.RESIDENT);
    }

    @Test
    void aPinAtTheMomentOfASwapIsNeverLost() throws Exception {
        service(Map.of());
        svc.warm("tvar", D).get(20, TimeUnit.SECONDS);
        for (int i = 2; i < 3000; i++) {
            svc.unpin("tvar", D);
            stamp.set(Integer.toString(i));
            CountDownLatch open = new CountDownLatch(1);
            builder.afterOpen.set(open::countDown);
            CompletableFuture<HotStamp> refresh = svc.warm("tvar", D);
            await(open);                                                  // the build is at the swap: both go now
            svc.pin("tvar", D, Tier.MAPPED);
            refresh.get(20, TimeUnit.SECONDS);
            assertThat(entry().pinned()).as("round " + i).isTrue();
        }
    }

    @Test
    void anUnpinDuringARefreshIsOnTheNewEntryWhichThenRollsOut() throws Exception {
        service(Map.of());
        svc.residency(gatedTouch());
        svc.pin("tvar", D, Tier.RESIDENT);
        svc.warm("tvar", D).get(20, TimeUnit.SECONDS);
        stamp.set("2");
        CountDownLatch promoting = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        inPromotion.set(() -> {
            promoting.countDown();
            await(go);
        });
        CompletableFuture<HotStamp> refresh = svc.warm("tvar", D);
        await(promoting);
        svc.unpin("tvar", D);
        go.countDown();
        refresh.get(20, TimeUnit.SECONDS);
        assertThat(entry().pinned()).isFalse();
        held.set(List.of(D.plusDays(1)));
        svc.roll("tvar").get(20, TimeUnit.SECONDS);
        assertThat(entry().state()).as("an unpinned date outside the window rolls out").isEqualTo("ON_DISK");
    }

    @Test
    void aLoadDuringABuildIsServedWithoutASecondCheck() throws Exception {
        service(Map.of());
        stamp.set("0");
        svc.warm("tvar", D).get(20, TimeUnit.SECONDS);
        CountDownLatch second = new CountDownLatch(1);
        svc.onRefreshed(ev -> {
            if (ev.stamp().inputsDigest().equals("d2")) {
                second.countDown();
            }
        });
        stamp.set("1");
        CountDownLatch open = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        builder.afterOpen.set(() -> {
            open.countDown();
            await(go);
        });
        svc.warm("tvar", D);                                              // reads stamp 1
        await(open);
        stamp.set("2");                                                   // the load commits, and its event checks the target
        svc.check("tvar");
        go.countDown();
        assertThat(second.await(10, TimeUnit.SECONDS)).as("the date was built again from the load").isTrue();
        assertThat(served(D)).isEqualTo("stamp-2");
    }

    @Test
    void aResidentDateThatIsRebuiltStaysResident() throws Exception {
        service(Map.of("drishti.hot.resident-dates", "1"));
        svc.roll("tvar").get(20, TimeUnit.SECONDS);
        assertThat(entry().tier()).isEqualTo(Tier.RESIDENT);
        stamp.set("2");
        svc.warm("tvar", D).get(20, TimeUnit.SECONDS);                    // the interval's check rebuilds it; no roll follows
        assertThat(served(D)).isEqualTo("stamp-2");
        assertThat(entry().tier()).isEqualTo(Tier.RESIDENT);
    }

    @Test
    void aLoadInTheMiddleOfABuildIsNeverServedMixedNorUnderTheOldDigest() throws Exception {
        service(Map.of());
        builder.data = stamp::get;
        AtomicReference<Runnable> load = new AtomicReference<>(() -> stamp.set("2"));
        builder.inBuild = () -> java.util.Optional.ofNullable(load.getAndSet(null)).ifPresent(Runnable::run);
        HotStamp s = svc.warm("tvar", D).get(20, TimeUnit.SECONDS);
        assertThat(served(D)).isEqualTo("stamp-2");
        assertThat(s.inputsDigest()).isEqualTo("d2");
        assertThat(builder.builds).hasValue(2);
        assertThat(hotFiles()).as("the file of the first build is not kept for a later reuse").isEqualTo(1);
    }

    @Test
    void loadsFasterThanABuildEndAfterThreeBuildsAndTheNextCheckPutsTheDateRight() throws Exception {
        service(Map.of());
        builder.data = stamp::get;
        builder.inBuild = () -> stamp.set(stamp.get() + "1");
        svc.warm("tvar", D).get(20, TimeUnit.SECONDS);
        assertThat(builder.builds).hasValue(3);
        assertThat(hotFiles()).isEqualTo(1);
        CountDownLatch rebuilt = new CountDownLatch(1);
        svc.onRefreshed(ev -> rebuilt.countDown());
        builder.inBuild = null;
        svc.check("tvar");
        assertThat(rebuilt.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(served(D)).isEqualTo("stamp-1111");
        assertThat(hotFiles()).isEqualTo(1);
    }

    private long hotFiles() throws IOException {
        try (var s = Files.walk(svc.paths().root())) {
            return s.filter(f -> f.toString().endsWith(".hot")).count();
        }
    }
}

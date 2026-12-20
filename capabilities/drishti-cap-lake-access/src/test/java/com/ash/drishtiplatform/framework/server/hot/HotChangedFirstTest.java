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
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.framework.common.support.HotHeld;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A date that is served and has changed is built again before the dates that are only being warmed, however many of those wait. */
@Tag("kernel")
class HotChangedFirstTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 16);

    @TempDir
    Path tmp;
    private final ExecutorService low = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, HotMemoryService.queue());
    private final ExecutorService urgent = Executors.newFixedThreadPool(2);
    private final Map<String, String> stamps = new ConcurrentHashMap<>();
    private final List<String> built = new CopyOnWriteArrayList<>();
    private final CountDownLatch started = new CountDownLatch(1);
    private final CountDownLatch go = new CountDownLatch(1);

    private final class Table extends HotMemoryServiceTest.TextBuilder implements HotHeld {
        private final String name;

        Table(String name) {
            this.name = name;
        }

        @Override
        public Optional<? extends Collection<LocalDate>> heldDates() {
            return Optional.empty();
        }

        @Override
        public void build(HotInputs in, Path out) throws IOException {
            built.add(name + " " + in.date() + " " + in.dayStamps().get("t"));
            if (name.equals("large")) {
                started.countDown();
                try {
                    assertThat(go.await(20, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    throw new IOException(e);
                }
            }
            super.build(in, out);
        }
    }

    @AfterEach
    void tearDown() {
        go.countDown();
        low.shutdownNow();
        urgent.shutdownNow();
    }

    @Test
    void aChangedDateOvertakesTheWarmUp() throws Exception {
        Map<String, String> cfg = Map.of("drishti.hot.resident-dates", "0", "drishti.hot.window-dates", "9", "drishti.hot.resident.mode", "off");
        HotMemoryService svc = new HotMemoryService(HotConfig.from(cfg::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()),
                f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { }),
                (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", stamps.getOrDefault(spec.target() + d, "1")), Map.of()), low, urgent, urgent,
                Clock.systemUTC(), x -> { });
        for (String name : List.of("small", "large")) {
            svc.register(new HotSpec(name, "lake", List.of(name), new Table(name), OptionalInt.empty(), OptionalInt.empty(), false));
        }
        svc.heldDates(spec -> List.of(D, D.minusDays(1), D.minusDays(2)));
        svc.warm("small", D.minusDays(1)).get(20, TimeUnit.SECONDS);
        built.clear();

        CompletableFuture<Void> warming = svc.roll("large");                   // the one builder is inside the first date, two more wait
        assertThat(started.await(20, TimeUnit.SECONDS)).isTrue();
        stamps.put("small" + D.minusDays(1), "2");
        CountDownLatch fresh = new CountDownLatch(1);
        svc.onRefreshed(e -> fresh.countDown());
        svc.check("small");
        go.countDown();
        assertThat(fresh.await(20, TimeUnit.SECONDS)).isTrue();
        warming.get(20, TimeUnit.SECONDS);

        assertThat(built).containsExactly("large " + D + " 1", "small " + D.minusDays(1) + " 2", "large " + D.minusDays(1) + " 1", "large " + D.minusDays(2) + " 1");
    }
}

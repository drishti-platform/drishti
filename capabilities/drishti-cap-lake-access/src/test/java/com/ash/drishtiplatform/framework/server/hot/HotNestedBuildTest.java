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
import com.ash.drishtiplatform.api.hot.HotStamp;
import com.ash.drishtiplatform.framework.common.support.HotHeld;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A module's file is built from tables that are hot themselves: its build waits for the files of those tables. However many such builds run at
 * once, on every thread there is for them, each gets its tables.
 */
@Tag("kernel")
class HotNestedBuildTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 16);
    private static final int THREADS = 2;

    @TempDir
    Path tmp;
    private final ExecutorService low = Executors.newFixedThreadPool(THREADS);
    private final ExecutorService urgent = Executors.newFixedThreadPool(THREADS);
    private final ExecutorService books = Executors.newFixedThreadPool(THREADS);
    private HotMemoryService svc;

    /** A table's builder. */
    private static final class Table extends HotMemoryServiceTest.TextBuilder implements HotHeld {
        @Override
        public Optional<? extends Collection<LocalDate>> heldDates() {
            return Optional.of(List.of(D));
        }
    }

    /** A book's builder: every thread there is for books is inside a build before the first asks for its table. */
    private final class Book extends HotMemoryServiceTest.TextBuilder {
        private final CyclicBarrier all = new CyclicBarrier(THREADS);

        @Override
        public void build(HotInputs in, Path out) throws IOException {
            try {
                all.await(20, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new IOException(e);
            }
            try (HotLease table = svc.lease("table", in.date())) {
                Files.writeString(out, "book of " + table.view(HotMemoryServiceTest.TextView.class).text);
            }
        }
    }

    @AfterEach
    void tearDown() {
        List.of(low, urgent, books).forEach(ExecutorService::shutdownNow);
    }

    private List<CompletableFuture<HotStamp>> ask(boolean requested) throws IOException {
        Map<String, String> cfg = Map.of("drishti.hot.resident-dates", "0", "drishti.hot.window-dates", "9", "drishti.hot.resident.mode", "off");
        svc = new HotMemoryService(HotConfig.from(cfg::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()),
                f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { }),
                (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of()), low, urgent, books, Clock.systemUTC(), x -> { });
        svc.register(new HotSpec("table", "lake", List.of("t"), new Table(), OptionalInt.empty(), OptionalInt.empty(), false));
        svc.register(new HotSpec("book", "sample", List.of("t"), new Book(), OptionalInt.empty(), OptionalInt.empty(), false));
        svc.heldDates(spec -> List.of(D, D.minusDays(1)));
        List<CompletableFuture<HotStamp>> out = new ArrayList<>();
        if (requested) {
            for (int i = 0; i < THREADS; i++) {
                out.add(svc.warm("book", D.minusDays(i)));
            }
        } else {
            out.add(svc.roll("book").thenApply(x -> null));
        }
        return out;
    }

    @Test
    void booksThatHoldEveryThreadStillGetTheirTables() throws Exception {
        for (CompletableFuture<HotStamp> f : ask(true)) {
            f.get(20, TimeUnit.SECONDS);
        }
        assertThat(svc.targets().get("book").all()).hasSize(THREADS);
        assertThat(svc.targets().get("table").all()).hasSize(THREADS);
    }

    @Test
    void booksBuiltAheadOnEveryThreadStillGetTheirTables() throws Exception {
        for (CompletableFuture<HotStamp> f : ask(false)) {
            f.get(20, TimeUnit.SECONDS);
        }
        assertThat(svc.targets().get("book").all()).hasSize(THREADS);
    }
}

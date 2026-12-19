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

import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.Tier;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Clean-up must never touch the lake (i12 H4; the hybrid memory design H9): every admin and sweep entry point is tried against lake files
 * reached through links planted inside the hot folder, and each must be refused. Written red first: with {@code HotPaths.contains} made to
 * answer true, this test fails because the lake files are gone.
 */
@Tag("kernel")
class HotNeverTheLakeTest {

    @TempDir
    Path tmp;
    Path lake;
    Path hot;
    ExecutorService pool;
    HotMemoryService svc;
    HotMemoryServiceTest.TextBuilder builder = new HotMemoryServiceTest.TextBuilder();

    @BeforeEach
    void setUp() throws IOException {
        lake = Files.createDirectories(tmp.resolve("lake/table/_delta_log"));
        Files.writeString(lake.resolve("00000000000000000000.json"), "{}");
        Files.writeString(lake.getParent().resolve("part-0.parquet"), "parquet bytes");
        hot = tmp.resolve("hot");
        pool = Executors.newFixedThreadPool(2);
        // a disk budget of a few bytes and a zero grace: every rule that can delete, will
        HotConfig cfg = HotConfig.from(Map.of("drishti.hot.disk.max-gb", "0.0000000001", "drishti.hot.cleanup.grace", "0")::get, tmp);
        HotMapper mapper = f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { });
        svc = new HotMemoryService(cfg, new HotPaths(hot, List.of(tmp.resolve("lake"))), mapper,
                (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of()), pool,
                Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC), x -> { });
        svc.register(new HotSpec("tvar", "sample", List.of("t"), builder, OptionalInt.empty(), OptionalInt.empty(), false));
        svc.heldDates(spec -> List.of());                           // nothing is held: every date is outside the window
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private void plantLinks() throws IOException {
        Path dates = Files.createDirectories(hot.resolve("sample/tvar"));
        Files.createSymbolicLink(dates.resolve("2026-12-10"), tmp.resolve("lake/table"));                    // a date folder that is the lake
        Path d9 = Files.createDirectories(dates.resolve("2026-12-09"));
        Files.createSymbolicLink(d9.resolve("arrow-day-1-x.hot"), tmp.resolve("lake/table/part-0.parquet"));   // a hot file that is a lake file
        Files.createDirectories(hot.resolve("building"));
        Files.createSymbolicLink(hot.resolve("building/evil.part"), tmp.resolve("lake/table/part-0.parquet"));
        Files.createSymbolicLink(hot.resolve("escape"), tmp.resolve("lake"));                                // the lake under a top-level name
    }

    private void lakeIntact() throws IOException {
        assertThat(lake.resolve("00000000000000000000.json")).hasContent("{}");
        assertThat(tmp.resolve("lake/table/part-0.parquet")).hasContent("parquet bytes");
        try (Stream<Path> s = Files.walk(tmp.resolve("lake"))) {
            assertThat(s.filter(Files::isRegularFile).count()).isEqualTo(2);
        }
    }

    @Test
    void sweepStartAndAdminDeleteNeverReachTheLake() throws Exception {
        svc.warm("tvar", LocalDate.of(2026, 12, 16)).get();
        plantLinks();
        HotCleanup.Result r1 = svc.start();
        lakeIntact();
        HotCleanup.Result r2 = svc.sweep();
        lakeIntact();
        svc.delete(HotFilter.ALL);
        lakeIntact();
        svc.delete(new HotFilter(java.util.Optional.of("sample"), java.util.Optional.of("tvar"), java.util.Optional.of(LocalDate.of(2026, 12, 10))));
        svc.delete(new HotFilter(java.util.Optional.of("sample"), java.util.Optional.of("tvar"), java.util.Optional.of(LocalDate.of(2026, 12, 9))));
        lakeIntact();
        assertThat(r1.refused().size() + r2.refused().size()).as("the links were refused in words, not silently skipped").isPositive();
        assertThat(hot.resolve("escape")).isSymbolicLink();            // a link that escapes is left for the operator, never followed
    }

    @Test
    void theDiskFullPathAndTheGuardAreRefusedToo() throws Exception {
        plantLinks();
        builder.spaceFailures.set(1);
        svc.warm("tvar", LocalDate.of(2026, 12, 15)).get();             // disk full once: a forced sweep runs over the planted links, then the retry builds
        lakeIntact();
        for (Path p : List.of(lake, tmp.resolve("lake/table/part-0.parquet"), lake.resolve("00000000000000000000.json"), hot.resolve("escape"),
                hot.resolve("escape/table/part-0.parquet"), hot.resolve("sample/tvar/2026-12-10/part-0.parquet"), hot, hot.resolve("../lake"))) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> svc.paths().delete(p)).as(p.toString()).isInstanceOf(HotPathRefused.class);
        }
        lakeIntact();
        assertThat(svc.health().level()).isNotNull();
    }

    @Test
    void tierChangesAndPinsDeleteNothing() throws Exception {
        svc.warm("tvar", LocalDate.of(2026, 12, 16)).get();
        plantLinks();
        svc.pin("tvar", LocalDate.of(2026, 12, 16), Tier.RESIDENT);
        svc.roll("tvar");
        lakeIntact();
    }
}

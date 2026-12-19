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

import com.ash.drishtiplatform.api.hot.HotBuilder;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotView;
import com.ash.drishtiplatform.framework.server.caches.CacheReport;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The hot memory's rows of Admin, Caches (i12 H12): one per tier, with the bytes of the file it holds. */
@Tag("kernel")
class HotCacheReportsTest {

    @TempDir
    Path tmp;

    private static final class B implements HotBuilder {
        public String formatId() {
            return "test-1";
        }

        public String inputsDigest(HotInputs in) {
            return "d1";
        }

        public void build(HotInputs in, Path out) throws IOException {
            Files.write(out, new byte[64]);
        }

        public HotView open(Path file, HotMapper mapper) {
            return () -> { };
        }
    }

    @Test
    void oneRowPerTierWithTheBytesOfTheEntries() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            HotMemoryService s = new HotMemoryService(HotConfig.from(Map.<String, String>of()::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()),
                    HotMappers.files(), (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of()), pool, Clock.systemUTC(), l -> { });
            s.register(new HotSpec("var", "sample", List.of("t"), new B(), OptionalInt.empty(), OptionalInt.empty(), false));
            s.arrowProbe(() -> true);
            HotCacheReports owner = new HotCacheReports(s);
            assertThat(owner.reports()).extracting(CacheReport::name).containsExactly("hot.resident", "hot.mapped", "hot.disk");
            s.warm("var", LocalDate.of(2026, 12, 1), "").join();
            List<CacheReport> rows = owner.reports();
            assertThat(rows).allSatisfy(r -> assertThat(r.owner()).isEqualTo("hot"));
            assertThat(rows.stream().filter(r -> "mapped".equals(r.where())).mapToLong(CacheReport::sizeBytes).sum()
                    + rows.get(2).sizeBytes()).isGreaterThanOrEqualTo(64);
            assertThat(rows.stream().mapToLong(CacheReport::entries).sum()).isEqualTo(1);
            assertThat(owner.purge("hot.mapped", null)).isEmpty();
        } finally {
            pool.shutdownNow();
        }
    }
}

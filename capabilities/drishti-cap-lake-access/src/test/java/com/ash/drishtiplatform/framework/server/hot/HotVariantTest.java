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
import com.ash.drishtiplatform.api.hot.HotView;
import com.ash.drishtiplatform.api.hot.Tier;
import java.io.IOException;
import java.nio.ByteBuffer;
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
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The variant of an entry (a currency, a shard): key (target, date, variant); window, roll, pin and tier are per date; the delete takes a date's variants (rulings 2 and 5). */
@Tag("kernel")
class HotVariantTest {

    static final LocalDate D0 = LocalDate.of(2026, 12, 16);

    /** Writes "<variant>:<stamp>"; warm-up builds eur and usd besides the base book. */
    static final class CcyBuilder implements HotBuilder {
        final AtomicInteger builds = new AtomicInteger();

        @Override
        public String formatId() {
            return "ccy-1";
        }

        @Override
        public List<String> variants(LocalDate date) {
            return List.of("", "eur", "usd");
        }

        @Override
        public String inputsDigest(HotInputs in) {
            return "d" + in.dayStamps().get("t");
        }

        @Override
        public void build(HotInputs in, Path out) throws IOException {
            builds.incrementAndGet();
            Files.writeString(out, in.variant() + ":" + in.dayStamps().get("t"));
        }

        @Override
        public HotView open(Path file, HotMapper mapper) throws IOException {
            HotMapping m = mapper.map(file);
            byte[] b = new byte[m.buffer().remaining()];
            m.buffer().duplicate().get(b);
            return new HotMemoryServiceTest.TextView(new String(b, StandardCharsets.UTF_8));
        }
    }

    @TempDir
    Path tmp;
    CcyBuilder builder = new CcyBuilder();
    java.util.concurrent.ExecutorService pool = Executors.newFixedThreadPool(2);
    HotMemoryService svc;

    HotMemoryService service(Map<String, String> settings) throws IOException {
        Map<String, String> cfg = new java.util.HashMap<>(Map.of("drishti.hot.resident-dates", "1", "drishti.hot.window-dates", "2"));
        cfg.putAll(settings);
        HotMapper mapper = f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { });
        HotMemoryService s = new HotMemoryService(HotConfig.from(cfg::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()), mapper,
                (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of()), pool,
                Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC), x -> { });
        s.register(new HotSpec("var", "sample", List.of("t"), builder, OptionalInt.empty(), OptionalInt.empty(), false));
        s.heldDates(spec -> IntStream.range(0, 5).mapToObj(D0::minusDays).collect(Collectors.toList()));
        return s;
    }

    @BeforeEach
    void setUp() throws IOException {
        svc = service(Map.of());
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private long files(LocalDate d) throws IOException {
        Path dir = tmp.resolve("hot/sample/var/" + d);
        if (!Files.exists(dir)) {
            return 0;
        }
        try (var s = Files.walk(dir)) {
            return s.filter(p -> p.toString().endsWith(".hot")).count();
        }
    }

    @Test
    void theRollBuildsTheBaseBookAndTheBuilderVariantsOtherVariantsOnTheirFirstLease() throws Exception {
        svc.roll("var").join();
        assertThat(builder.builds).hasValue(6);                                           // 2 dates x (base, eur, usd)
        assertThat(files(D0)).isEqualTo(3);
        assertThat(tmp.resolve("hot/sample/var/" + D0 + "/eur")).isDirectory();
        try (HotLease l = svc.lease("var", D0, "eur")) {
            assertThat(l.view(HotMemoryServiceTest.TextView.class).text).isEqualTo("eur:1");
        }
        try (HotLease l = svc.lease("var", D0)) {
            assertThat(l.view(HotMemoryServiceTest.TextView.class).text).isEqualTo(":1");
        }
        assertThat(builder.builds).hasValue(6);
        try (HotLease l = svc.lease("var", D0, "gbp")) {                                  // not a builder variant: built on first lease
            assertThat(l.view(HotMemoryServiceTest.TextView.class).text).isEqualTo("gbp:1");
        }
        assertThat(builder.builds).hasValue(7);
        assertThat(svc.status(HotFilter.ALL).entries()).extracting(e -> e.variant()).contains("", "eur", "usd", "gbp");
    }

    @Test
    void aVariantIsOneEntryOfItsDateTheyRollPinAndChangeTierTogether() throws Exception {
        svc.roll("var").join();
        Thread.sleep(100);
        assertThat(svc.status(HotFilter.ALL).entries()).filteredOn(e -> e.date().equals(D0)).extracting(e -> e.tier()).containsOnly(Tier.RESIDENT);
        assertThat(svc.status(HotFilter.ALL).entries()).filteredOn(e -> e.date().equals(D0.minusDays(1))).extracting(e -> e.tier()).containsOnly(Tier.MAPPED);
        svc.pin("var", D0.minusDays(1), Tier.RESIDENT);
        assertThat(svc.status(HotFilter.ALL).entries()).filteredOn(e -> e.date().equals(D0.minusDays(1)))
                .allSatisfy(e -> {
                    assertThat(e.pinned()).isTrue();
                    assertThat(e.tier()).isEqualTo(Tier.RESIDENT);
                }).hasSize(3);
    }

    @Test
    void deleteOfADateTakesEveryVariantAndOfAVariantOnlyThatOne() throws Exception {
        svc.roll("var").join();
        DeleteResult one = svc.delete(new HotFilter(Optional.empty(), Optional.of("var"), Optional.of(D0), Optional.of("eur")));
        assertThat(one.deleted()).isEqualTo(1);
        assertThat(files(D0)).isEqualTo(2);
        DeleteResult all = svc.delete(new HotFilter(Optional.empty(), Optional.of("var"), Optional.of(D0)));
        assertThat(all.deleted()).isEqualTo(2);
        assertThat(files(D0)).isZero();
        assertThat(files(D0.minusDays(1))).isEqualTo(3);
    }

    @Test
    void aLeasedVariantGoesOnReleaseAndAFileOfAnOtherDigestIsReplacedPerVariant() throws Exception {
        svc.roll("var").join();
        HotLease l = svc.lease("var", D0, "usd");
        DeleteResult r = svc.delete(new HotFilter(Optional.empty(), Optional.of("var"), Optional.of(D0), Optional.of("usd")));
        assertThat(r.marked()).isEqualTo(1);
        assertThat(files(D0)).isEqualTo(3);
        l.close();
        assertThat(files(D0)).isEqualTo(2);
    }

    @Test
    void aBadVariantIsRefusedAndNeverReachesAPath() throws Exception {
        for (String bad : List.of("../x", "EUR", "a/b", "x".repeat(33), "e u")) {
            assertThatThrownBy(() -> svc.lease("var", D0, bad)).as(bad).hasMessageContaining("variant");
        }
        assertThatThrownBy(() -> svc.paths().folder("sample", "var", D0, "../lake")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void maxGbZeroMeansNoByteCapAndTheFreeFloorStillEvicts() throws Exception {
        assertThat(HotConfig.from(k -> null, tmp).diskMaxGb()).isEqualTo(50.0);              // the default
        HotMemoryService s = service(Map.of("drishti.hot.disk.max-gb", "0", "drishti.hot.resident-dates", "0", "drishti.hot.window-dates", "2"));
        s.roll("var").join();
        Thread.sleep(100);
        int before = s.status(HotFilter.ALL).entries().size();
        assertThat(s.sweep().deleted()).as("no byte cap").isZero();
        s.heldDates(spec -> List.of(D0.plusDays(30)));                                       // the dates fell out of the window: the floor may take them
        s.freeSpaceProbe(() -> 1.0);                                                         // below the 10 % floor
        HotCleanup.Result r = s.sweep();
        assertThat(r.deleted()).isPositive();
        assertThat(s.status(HotFilter.ALL).entries().size()).isLessThan(before);
    }
}

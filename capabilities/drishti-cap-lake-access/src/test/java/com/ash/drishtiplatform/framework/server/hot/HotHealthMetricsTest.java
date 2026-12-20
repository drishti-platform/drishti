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
import com.ash.drishtiplatform.api.kernel.hot.HotHealth;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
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

/** Health and metrics of the hot memory (i12 H12): DEGRADED in words without the Arrow add-opens, per module, series per tier and target. */
@Tag("kernel")
class HotHealthMetricsTest {

    @TempDir
    Path tmp;

    private static class B implements HotBuilder {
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

    private HotMemoryService service(ExecutorService pool) throws IOException {
        return service(pool, Map.of("drishti.hot.resident.mode", "touch"));      // the same on every machine, whatever its memory-lock limit
    }

    private HotMemoryService service(ExecutorService pool, Map<String, String> settings) throws IOException {
        HotMemoryService s = new HotMemoryService(HotConfig.from(settings::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()), HotMappers.files(),
                (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of()), pool, Clock.systemUTC(), l -> { });
        s.register(new HotSpec("var", "sample", List.of("t"), new B(), OptionalInt.empty(), OptionalInt.empty(), false));
        s.register(new HotSpec("docs", "other", List.of("t"), new B(), OptionalInt.empty(), OptionalInt.empty(), false));
        return s;
    }

    @Test
    void missingAddOpensIsDegradedWithTheReasonAndSeenByTheModuleAndThePlugin() throws IOException {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            HotMemoryService s = service(pool);
            s.arrowProbe(() -> true);
            assertThat(s.health().reasons()).noneMatch(r -> r.contains("add-opens"));
            assertThat(s.problems()).noneMatch(r -> r.contains("add-opens"));
            s.arrowProbe(() -> false);
            HotHealth h = s.health();
            assertThat(h.level()).isEqualTo(HotHealth.Level.DEGRADED);
            assertThat(h.reasons()).anyMatch(r -> r.contains("--add-opens=java.base/java.nio=ALL-UNNAMED") && r.contains("COLD"));
            assertThat(s.problems()).isEqualTo(h.reasons());
            var mh = HotModuleHealth.of(s, "sample", java.time.Instant.now());
            assertThat(mh.state()).isEqualTo(com.ash.drishtiplatform.api.engine.Health.State.DEGRADED);
            assertThat(mh.reasons()).anyMatch(r -> r.contains("add-opens"));
            assertThat(HotModuleHealth.of(s, "no-targets", java.time.Instant.now())).isNull();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aNoteOnTheResidentModeLeavesHealthUpAndIsNoModulesProblem() throws IOException {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            HotMemoryService s = service(pool);
            s.arrowProbe(() -> true);
            s.unscopedProbe(() -> 0);
            s.residency(new PageResidency.Touch(java.util.Optional.of("lock not used: the limit")));
            assertThat(s.health().level()).isEqualTo(HotHealth.Level.UP);
            assertThat(s.health().reasons()).containsExactly("resident mode touch (lock not used: the limit)");
            assertThat(s.problems()).isEmpty();
            s.arrowProbe(() -> false);
            assertThat(s.health().level()).isEqualTo(HotHealth.Level.DEGRADED);
            assertThat(HotModuleHealth.of(s, "sample", java.time.Instant.now()).reasons()).as("the problem, without the note").hasSize(1).allMatch(r -> r.contains("add-opens"));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aColumnReadColdIsNamedInStatusAndHealth() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            HotMemoryService s = service(pool);
            s.arrowProbe(() -> true);
            s.register(new HotSpec("cols", "other", List.of("t"), new B() {
                @Override
                public HotView open(Path file, HotMapper mapper) {
                    return new HotView() {
                        @Override
                        public void close() {
                        }

                        @Override
                        public List<String> coldNotes() {
                            return List.of("column doc buffer is 9 MB: more than one mapping holds (1 MB), so reads of it are COLD");
                        }
                    };
                }
            }, OptionalInt.empty(), OptionalInt.empty(), false));
            assertThat(s.health().reasons()).noneMatch(r -> r.contains("column doc"));
            s.warm("cols", LocalDate.of(2026, 12, 1), "").join();
            HotHealth h = s.health();
            assertThat(h.level()).isEqualTo(HotHealth.Level.DEGRADED);
            assertThat(h.reasons()).anyMatch(r -> r.startsWith("cols: 2026-12-01: column doc buffer is 9 MB") && r.contains("COLD"));
            var status = s.status(new com.ash.drishtiplatform.api.kernel.hot.HotFilter(java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.empty()));
            assertThat(status.targets()).filteredOn(t -> t.target().equals("cols")).singleElement()
                    .satisfies(t -> assertThat(t.lastError()).hasValueSatisfying(e -> assertThat(e).contains("column doc").contains("COLD")));
        } finally {
            pool.shutdownNow();
        }
    }

    /** A view whose cold columns are given, with those that are cold for their size alone. */
    private record Sized(List<String> coldNotes, List<String> sizeLimits) implements HotView, com.ash.drishtiplatform.framework.common.support.HotSizeLimits {
        @Override
        public void close() {
        }
    }

    private static HotSpec sized(String target, List<String> cold, List<String> limits) {
        return new HotSpec(target, "other", List.of("t"), new B() {
            @Override
            public HotView open(Path file, HotMapper mapper) {
                return new Sized(cold, limits);
            }
        }, OptionalInt.empty(), OptionalInt.empty(), false);
    }

    @Test
    void aColumnColdForItsSizeAloneIsShownAndHealthStaysUpAndOneForWantOfHeapIsDegraded() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            HotMemoryService s = service(pool);
            s.arrowProbe(() -> true);
            s.unscopedProbe(() -> 0);
            String size = "vector column PV is COLD for its size: no setting changes it";
            String heap = "vector column PNL is COLD for its size: a heap of at least 9 GB keeps it hot";
            s.register(sized("large", List.of(size), List.of(size)));
            s.warm("large", LocalDate.of(2026, 12, 1), "").join();
            assertThat(s.health().level()).isEqualTo(HotHealth.Level.UP);
            assertThat(s.health().reasons()).containsExactly("large: 2026-12-01: " + size);
            assertThat(s.problems()).isEmpty();
            var status = s.status(new com.ash.drishtiplatform.api.kernel.hot.HotFilter(java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.empty()));
            assertThat(status.targets()).filteredOn(t -> t.target().equals("large")).singleElement()
                    .satisfies(t -> assertThat(t.lastError()).hasValueSatisfying(e -> assertThat(e).contains(size)));

            s.register(sized("both", List.of(size, heap), List.of(size)));
            s.warm("both", LocalDate.of(2026, 12, 1), "").join();
            assertThat(s.health().level()).isEqualTo(HotHealth.Level.DEGRADED);
            assertThat(s.problems()).as("only what an operator can change").containsExactly("both: 2026-12-01: " + heap);
            assertThat(s.health().reasons()).contains("both: 2026-12-01: " + size, "large: 2026-12-01: " + size);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void metricsPerTierAndTarget() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            HotMemoryService s = service(pool);
            s.arrowProbe(() -> true);
            s.warm("var", LocalDate.of(2026, 12, 1), "").join();
            SimpleMeterRegistry reg = new SimpleMeterRegistry();
            HotMetrics metrics = new HotMetrics(s, reg).register();      // the gauges hold it weakly: the bean keeps it in the server
            double before = reg.get("drishti.hot.health").gauge().value();
            assertThat(before).isIn(0.0, 1.0);
            assertThat(reg.get("drishti.hot.bytes").tag("tier", "disk").gauge().value()).isEqualTo(64);
            assertThat(reg.get("drishti.hot.entries").tag("tier", "mapped").gauge().value()
                    + reg.get("drishti.hot.entries").tag("tier", "resident").gauge().value()).isEqualTo(1);
            assertThat(reg.get("drishti.hot.target.wanted").tag("target", "var").tag("module", "sample").gauge()).isNotNull();
            s.arrowProbe(() -> false);
            assertThat(reg.get("drishti.hot.health").gauge().value()).isEqualTo(1);
            s.arrowProbe(() -> true);
            assertThat(reg.get("drishti.hot.health").gauge().value()).isEqualTo(before);
            metrics.refresh();
        } finally {
            pool.shutdownNow();
        }
    }

    /** The form of a reason about one target; the lake plugin (LakeHot) leaves such a reason out when the target is another connector's. */
    private static final java.util.regex.Pattern OF_A_TARGET = java.util.regex.Pattern.compile("^[a-z0-9][a-z0-9._-]*(:| unchecked since )");

    @Test
    void noNodeWideReasonReadsLikeATargets() throws Exception {
        // the reasons the code can give, from the code: each is made below, so a new one fails here until it is made and checked too
        String src = Files.readString(Path.of(System.getProperty("lake.module.root", "."), "src/main/java/com/ash/drishtiplatform/framework/server/hot/HotMemoryService.java"));
        String health = src.substring(src.indexOf("private State state()"), src.indexOf("/** A request's hold of one entry. */"));
        var given = java.util.regex.Pattern.compile("(?:(?:problems|notes)\\.add\\(|List\\.of\\((?!\\)))([^;]{1,40})").matcher(health).results().map(m -> m.group(1)).toList();
        assertThat(given.stream().filter(g -> !g.startsWith("t.spec.target()")).toList()).as("the node-wide reasons").hasSize(7);
        assertThat(given.stream().filter(g -> g.startsWith("t.spec.target()")).toList()).as("the reasons about one target").hasSize(5);

        ExecutorService pool = Executors.newSingleThreadExecutor();
        java.util.Set<String> nodeWide = new java.util.LinkedHashSet<>();
        try {
            HotMemoryService off = service(pool, Map.of("drishti.hot.enabled", "false"));
            nodeWide.addAll(off.health().reasons());

            HotMemoryService s = service(pool, Map.of("drishti.hot.resident.mode", "touch", "drishti.hot.resident.max-mb", "0"));
            s.arrowProbe(() -> false);
            s.warm("var", LocalDate.of(2026, 12, 1), "").join();
            HotMemoryService.Target var = s.targets().get("var");
            var.entries.values().forEach(e -> s.applyTier(var, e, com.ash.drishtiplatform.api.hot.Tier.RESIDENT));
            s.enforceResidentBudget();
            s.unscopedProbe(() -> 3);
            nodeWide.addAll(s.health().reasons());

            java.util.concurrent.atomic.AtomicReference<java.time.Instant> now = new java.util.concurrent.atomic.AtomicReference<>(java.time.Instant.parse("2026-12-19T10:00:00Z"));
            HotMemoryService unchecked = new HotMemoryService(HotConfig.from(Map.<String, String>of()::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()), HotMappers.files(),
                    (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of()), pool, new HotWarmupTest.Moving(now, java.time.ZoneOffset.UTC), l -> { });
            now.set(now.get().plusSeconds(1800));
            nodeWide.addAll(unchecked.health().reasons());

            s.residency(new PageResidency.Touch(java.util.Optional.of("lock not used: mlock refused by the OS")));
            nodeWide.addAll(s.health().reasons());

            assertThat(tmp.resolve("hot").toFile().setWritable(false)).isTrue();
            try {
                nodeWide.addAll(s.health().reasons());
            } finally {
                tmp.resolve("hot").toFile().setWritable(true);
            }
        } finally {
            pool.shutdownNow();
        }
        for (String start : List.of("hot memory is switched off", "java.base/java.nio is not open", "resident mode touch (resident bytes above", "resident mode touch (lock not used", "no freshness check has ended since", "the hot folder ")) {
            assertThat(nodeWide).as("made: " + start).anyMatch(r -> r.startsWith(start));
        }
        assertThat(nodeWide).as("made: the count of reads with no scope").anyMatch(r -> r.matches("(?s)\\d+ hot reads with no reader scope .*"));
        assertThat(nodeWide).as("a node-wide reason never reads like a target's").noneMatch(r -> OF_A_TARGET.matcher(r).find());
        assertThat(List.of("var: 2026-12-01: x", "lake-a-b unchecked since 2026-12-19T10:00:00Z (x)")).allMatch(r -> OF_A_TARGET.matcher(r).find());
    }
}

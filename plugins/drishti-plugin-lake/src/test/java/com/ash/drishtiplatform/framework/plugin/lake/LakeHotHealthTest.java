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
package com.ash.drishtiplatform.framework.plugin.lake;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.BulkRequest;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.api.hot.HotAccess;
import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotStamp;
import com.ash.drishtiplatform.api.hot.HotTarget;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** What a Lake connector's health takes from the hot memory (i12 H12): its own targets' problems and the node's, never another's, and nothing without a target. */
@Tag("kernel")
class LakeHotHealthTest {
    private static final String NODE_WIDE = "java.base/java.nio is not open to Arrow: start the JVM with --add-opens=java.base/java.nio=ALL-UNNAMED";

    /** The hot memory in miniature, with the problems the test gives it. */
    private static final class Troubled implements HotAccess {
        final LakeHotBulkTest.TestHot real;
        List<String> problems = List.of();

        Troubled() throws IOException {
            real = new LakeHotBulkTest.TestHot(Files.createTempDirectory("hot-health"));
        }

        @Override
        public HotTarget register(HotSpec spec) {
            return real.register(spec);
        }

        @Override
        public HotLease lease(String target, LocalDate date, String variant) throws IOException {
            return real.lease(target, date, variant);
        }

        @Override
        public CompletableFuture<HotStamp> warm(String target, LocalDate date, String variant) {
            return real.warm(target, date, variant);
        }

        @Override
        public List<String> problems() {
            return problems;
        }
    }

    @Test
    void aConnectorReportsItsOwnTargetsProblemsAndTheNodesOnceItHasATarget() throws Exception {
        LakeSourcePlugin p = LakeSourceParityTest.build("hothealth", "delta", Files.createTempDirectory("lake-hothealth").toString());
        SourceContext original = p.context;
        Troubled hot = new Troubled();
        LakeHotBulkTest.useHot(p, original, hot);
        try {
            hot.problems = List.of(NODE_WIDE, "lake-other-pos: the build failed");
            assertThat(p.lakeHot.targets()).as("nothing read hot yet").isEmpty();
            assertThat(p.health().state()).as("(c) a node-wide problem, no target declared").isEqualTo(Health.State.UP);

            p.bulk(new BulkRequest(LakeSourceParityTest.KIND, AsOf.of(LakeSourceParityTest.D3), List.of("DESK"), List.of(), null, null)).orElseThrow().close();
            String mine = LakeHot.targetOf("parity-hothealth", LakeSourceParityTest.KIND);
            assertThat(p.lakeHot.targets()).containsExactly(mine);

            Health node = p.health();
            assertThat(node.state()).as("(c) a node-wide problem, a target declared").isEqualTo(Health.State.DEGRADED);
            assertThat(node.reasons().get(0)).isEqualTo("hot memory: " + NODE_WIDE);

            hot.problems = List.of("lake-other-pos: the build failed", "var unchecked since 2026-12-19T10:00:00Z (the store did not answer)", "var: no space left");
            assertThat(p.health().state()).as("(b) other targets' problems").isEqualTo(Health.State.UP);
            assertThat(p.health().reasons()).noneMatch(r -> r.contains("hot memory:"));

            hot.problems = List.of("lake-other-pos: the build failed", mine + ": no space left", mine + " unchecked since 2026-12-19T10:00:00Z (no answer)", "var: no space left");
            Health own = p.health();
            assertThat(own.state()).as("(a) its own target's problems").isEqualTo(Health.State.DEGRADED);
            assertThat(own.reasons().get(0)).isEqualTo("hot memory: " + mine + ": no space left; " + mine + " unchecked since 2026-12-19T10:00:00Z (no answer)");
        } finally {
            p.context = original;
        }
    }

    @Test
    void aTargetWhoseNameOnlyStartsLikeAnothersIsAnother() {
        Set<String> a = Set.of(LakeHot.targetOf("a", "pos"));
        Set<String> ab = Set.of(LakeHot.targetOf("a-b", "pos"));
        List<String> reasons = List.of("lake-a-pos: one", "lake-a-b-pos: two", "lake-a-pos-x: three", "lake-a-pos-x unchecked since 2026-12-19T10:00:00Z (four)");
        assertThat(LakeHot.own(a, reasons)).containsExactly("lake-a-pos: one");
        assertThat(LakeHot.own(ab, reasons)).containsExactly("lake-a-b-pos: two");
        assertThat(LakeHot.own(Set.of(), List.of(NODE_WIDE, "lake-a-pos: one"))).isEmpty();
    }
}

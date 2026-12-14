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
package com.ash.drishtiplatform.framework.compute.functions;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The {@code functions} health figure: one row per pack, DEGRADED when a function of the pack is off, never a fault when compute is off. */
@Tag("kernel")
class FunctionsHealthTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC);
    @TempDir
    Path dir;
    private ComputeService compute;

    @AfterEach
    void down() {
        if (compute != null) {
            compute.close();
        }
    }

    private static FunctionInfo info(String ref, FunctionInfo.State state, String reason) {
        return new FunctionInfo(ref, ref.substring(0, ref.indexOf('/')), "t", "d", Map.of(), Map.of(), null, "table", false, true, state, reason);
    }

    private static final class Source implements FunctionSource {
        private final String kind;
        private final List<FunctionInfo> infos;

        Source(String kind, FunctionInfo... infos) {
            this.kind = kind;
            this.infos = List.of(infos);
        }

        @Override
        public String kind() {
            return kind;
        }

        @Override
        public List<FunctionInfo> list() {
            return infos;
        }

        @Override
        public FunctionResult call(FunctionCall c) {
            return FunctionResult.ofValue(1);
        }
    }

    private FunctionsHealth health(boolean computeOn, FunctionSource... sources) {
        String yaml = "compute:\n  enabled: " + computeOn + "\n  pools:\n    functions:\n      engines: [" + TestCompute.VECTORS + "]\n      workers: { min: 1, max: 1 }\n      mode: fork\n";
        compute = TestCompute.service(TestCompute.settings(dir.resolve("data"), yaml), dir.resolve("config"));
        FunctionCatalogue c = new FunctionCatalogue(new FunctionGate() {
            @Override
            public boolean may(ComputeRequest.Viewer v, FunctionInfo f) {
                return true;
            }

            @Override
            public void audit(ComputeRequest.Viewer v, String ref, String outcome, long millis) {
            }
        });
        for (FunctionSource s : sources) {
            c.add(s);
        }
        return new FunctionsHealth(c, compute, CLOCK);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> packs(Map<String, Object> v) {
        return (List<Map<String, Object>>) v.get("packs");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> value(FunctionsHealth h) {
        return (Map<String, Object>) h.value();
    }

    @Test
    void theKeyIsFunctions() {
        assertThat(health(true).key()).isEqualTo("functions");
    }

    @Test
    void computeOffEveryPackIsUpWithTheWordsAndNothingIsDegraded() {
        FunctionsHealth h = health(false, new Source("python", info("pk/a@1", FunctionInfo.State.OFF, "compute is off (compute.enabled)"),
                info("pk/b@1", FunctionInfo.State.OFF, "compute is off (compute.enabled)")));
        Map<String, Object> v = value(h);
        assertThat(v.get("compute")).isEqualTo("off");
        assertThat(packs(v)).hasSize(1);
        Map<String, Object> row = packs(v).get(0);
        assertThat(row.get("pack")).isEqualTo("pk");
        assertThat(row.get("status")).isEqualTo("UP");
        assertThat(row.get("functions")).isEqualTo(2);
        assertThat(row.get("on")).isEqualTo(0);
        assertThat((List<Object>) row.get("reasons")).containsExactly("compute is off (compute.enabled)");
        assertThat((List<?>) v.get("degraded")).isEmpty();
        assertThat(h.ofPack("pk").state()).isEqualTo(Health.State.UP);
    }

    @Test
    void aMissingPackageDegradesItsPackWithThePipWords() {
        String pip = "nonexistent-dist is not installed: pip install --no-index --find-links <wheels> nonexistent-dist";
        FunctionsHealth h = health(true, new Source("python", info("pk/a@1", FunctionInfo.State.OFF, pip), info("pk/b@1", FunctionInfo.State.AVAILABLE, null),
                info("ok/c@1", FunctionInfo.State.AVAILABLE, null)));
        Map<String, Object> v = value(h);
        assertThat(v.get("compute")).isEqualTo("on");
        Map<String, Object> pk = packs(v).stream().filter(p -> p.get("pack").equals("pk")).findFirst().orElseThrow();
        assertThat(pk.get("status")).isEqualTo("DEGRADED");
        assertThat(pk.get("on")).isEqualTo(1);
        assertThat((List<Object>) pk.get("reasons")).containsExactly("pk/a@1: " + pip);
        Map<String, Object> ok = packs(v).stream().filter(p -> p.get("pack").equals("ok")).findFirst().orElseThrow();
        assertThat(ok.get("status")).isEqualTo("UP");
        assertThat((List<Object>) v.get("degraded")).containsExactly("pk/a@1: " + pip);
    }

    @Test
    void aSwitchedOffFunctionDegradesAndOfPackAgreesWithTheRow() {
        String why = "switched off after 3 failures in a row (last: crashed x) at 2026-12-14T10:00:00Z; an administrator switches it on again (Admin → Compute → Functions)";
        FunctionsHealth h = health(true, new Source("python", info("pk/a@1", FunctionInfo.State.OFF, why)));
        Health p = h.ofPack("pk");
        assertThat(p.state()).isEqualTo(Health.State.DEGRADED);
        assertThat(p.reasons()).containsExactly("pk/a@1: " + why);
        assertThat(p.checkedAt()).isEqualTo(Instant.parse("2026-12-14T10:00:00Z"));
        assertThat(packs(value(h)).get(0).get("status")).isEqualTo("DEGRADED");
        assertThat(h.ofPack("unknown").state()).isEqualTo(Health.State.UP);
    }

    @Test
    void engineFunctionsAreNotRepeatedHere() {
        FunctionsHealth h = health(true, new Source("engine", info("eng/x@1", FunctionInfo.State.OFF, "the engine is off")));
        assertThat(packs(value(h))).isEmpty();
        assertThat((List<?>) value(h).get("degraded")).isEmpty();
    }

    @Test
    void thePoolsListHoldsTheFunctionPoolsOnly() {
        FunctionsHealth h = health(true, new Source("python", info("pk/a@1", FunctionInfo.State.AVAILABLE, null)));
        assertThat((List<?>) value(h).get("pools")).isEmpty();                    // no derived pool was made by a stub source
    }
}

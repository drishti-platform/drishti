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
package com.ash.drishtiplatform.framework.server.live;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.ComputeSettings;
import com.ash.drishtiplatform.framework.compute.frames.FrameService;
import com.ash.drishtiplatform.rachana.data.ProtocolHost;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link FrameQueryTest}'s plans on Polars with a real worker (the interpreter of {@code DRISHTI_PYTHON} has Polars: this test never skips): the answer is the Java
 * engine's, the caller's row rule and mask hold, and a plan Polars lacks (a quantile of another rule than R7) runs on the Java engine, each said in the audit line.
 */
@Tag("kernel")
class FrameQueryPolarsTest {

    @TempDir
    Path dir;

    private final FrameQueryTest base = new FrameQueryTest();

    private ComputeSettings settings() {
        base.dir = dir;
        ComputeSettings java = base.settings();
        String python = System.getenv("DRISHTI_PYTHON");
        assertThat(python).as("DRISHTI_PYTHON names an interpreter with pyarrow and polars").isNotBlank();
        String yaml = "compute:\n  enabled: true\n  frames: { engine: auto, pool: frames, streaming-above: 1GB, timeout: 2m }\n  pools:\n    frames:\n"
                + "      engines: [" + FrameService.ENGINE + "]\n      workers: { min: 0, max: 1 }\n      mode: auto\n      isolation: standard\n      memory: 2GB\n";
        try {
            Map<String, Object> doc = new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory()).readValue(yaml,
                    new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
            return ComputeSettings.parse(doc, dir.resolve("data"), "", UnaryOperator.identity(), "test").withPython(python);
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException(e);
        }
    }

    @Test
    void thePolarsAnswerIsTheJavaAnswerAndTheCallersViewHolds() throws Exception {
        try (ComputeService svc = base.service(settings())) {
            FrameService fs = new FrameService(svc);
            fs.start();
            List<String> audit = new ArrayList<>();
            FrameQueryTest.Fixture f = new FrameQueryTest.Fixture();
            ProtocolHost host = new ProtocolHost("/rdp", new FrameQuery(fs, (u, a, s, d) -> audit.add(u + "|" + a + "|" + s + "|" + d), FrameQuery.Limits.DEFAULTS).over(f));
            ProtocolHost.Answer a = host.handle(FrameQueryTest.ADMIN, "POST", "/tables/trades/query", Map.of(), FrameQueryTest.query(FrameQueryTest.sumBy("pnl")));
            assertThat(a.status()).as(String.valueOf(a.body())).isEqualTo(200);
            assertThat(FrameQueryTest.body(a).get("values")).isEqualTo(List.of(List.of("A", 12.0), List.of("B", 10.0)));
            assertThat(audit.get(0)).contains("engine=polars");
            ProtocolHost.Answer b = host.handle(FrameQueryTest.BOB, "POST", "/tables/trades/query", Map.of(), FrameQueryTest.query(FrameQueryTest.sumBy("pnl")));
            assertThat(FrameQueryTest.body(b).get("values")).isEqualTo(List.of(List.of("A", 12.0)));
            ProtocolHost.Answer m = host.handle(FrameQueryTest.BOB, "POST", "/tables/trades/query", Map.of(), FrameQueryTest.query(FrameQueryTest.sumBy("secret")));
            assertThat(FrameQueryTest.code(m)).isEqualTo("rdp.forbidden");
        }
    }

    @Test
    void aQuantileOfAnotherRuleRunsOnTheJavaEngine() throws Exception {
        try (ComputeService svc = base.service(settings())) {
            FrameService fs = new FrameService(svc);
            fs.start();
            List<String> audit = new ArrayList<>();
            ProtocolHost host = new ProtocolHost("/rdp", new FrameQuery(fs, (u, a, s, d) -> audit.add(d), FrameQuery.Limits.DEFAULTS).over(new FrameQueryTest.Fixture()));
            Map<String, Object> q = FrameQueryTest.expr("quantile", List.of(FrameQueryTest.col("pnl")), Map.of("p", 0.5, "rule", "R1"));
            Map<String, Object> agg = FrameQueryTest.node("group_by", List.of(FrameQueryTest.scan("t")), List.of(FrameQueryTest.expr("alias", List.of(q), Map.of("name", "Q"))),
                    Map.of("keys", List.of("desk")));
            ProtocolHost.Answer a = host.handle(FrameQueryTest.ADMIN, "POST", "/tables/trades/query", Map.of(), FrameQueryTest.query(Map.of("v", 1L, "root", agg)));
            assertThat(a.status()).as(String.valueOf(a.body())).isEqualTo(200);
            assertThat(audit.get(0)).contains("engine=java");
        }
    }
}

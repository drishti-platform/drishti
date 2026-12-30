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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The ship rule of the local model: off without numbers, on only for this model's held-out run over every bar, experimental between, PENDING-KEY without a hosted run. */
@Tag("kernel")
class GenUiShipRuleTest {

    private static final GenUiShipRule.Bars BARS = GenUiShipRule.Bars.defaults();

    private static Map<String, Object> run(double c3, double p50, String device, Double hosted) {
        Map<String, Object> m = new HashMap<>();
        m.put("model", "qwen3:8b");
        m.put("split", "heldout");
        m.put("tasks", 130);
        m.put("built_tasks", 100);
        m.put("ending_tasks", 30);
        m.put("compile_within_3", c3);
        m.put("p50_seconds", p50);
        m.put("device", device);
        m.put("hosted_compile_within_3", hosted);
        return m;
    }

    @Test
    void onWhenEveryBarHoldsWithTheHostedClausePendingWithoutAKey() {
        GenUiShipRule.Verdict v = GenUiShipRule.judge(run(85, 6.5, "gpu", null), "qwen3:8b", BARS);
        assertThat(v.state()).isEqualTo("on");
        assertThat(v.reason()).contains("85.0 %").contains("PENDING-KEY");
        assertThat(GenUiShipRule.judge(run(85, 6.5, "gpu", 92.0), "qwen3:8b", BARS).state()).as("7 points under the hosted model").isEqualTo("on");
    }

    @Test
    void experimentalBetweenTheBarsOrWhenSpeedOrTheHostedGapFails() {
        assertThat(GenUiShipRule.judge(run(70, 6.5, "gpu", null), "qwen3:8b", BARS).state()).isEqualTo("experimental");
        GenUiShipRule.Verdict slow = GenUiShipRule.judge(run(90, 14, "gpu", null), "qwen3:8b", BARS);
        assertThat(slow.state()).isEqualTo("experimental");
        assertThat(slow.reason()).contains("the GPU median is 14.0 s");
        assertThat(GenUiShipRule.judge(run(90, 4, "cpu", null), "qwen3:8b", BARS).reason()).as("a CPU run proves no GPU speed").contains("not measured");
        assertThat(GenUiShipRule.judge(run(81, 5, "gpu", 95.0), "qwen3:8b", BARS).reason()).contains("14.0 points under the hosted model");
        assertThat(GenUiShipRule.judge(run(70, 5, "gpu", null), "qwen3:8b", BARS).experimental()).isTrue();
    }

    @Test
    void offUnderSixtyForAnotherModelAnotherSplitOrTooFewTasks() {
        assertThat(GenUiShipRule.judge(run(59.9, 5, "gpu", null), "qwen3:8b", BARS).state()).isEqualTo("off");
        assertThat(GenUiShipRule.judge(run(95, 5, "gpu", null), "qwen3:4b", BARS).reason()).contains("measured on the model 'qwen3:8b'");
        Map<String, Object> open = run(95, 5, "gpu", null);
        open.put("split", "open");
        assertThat(GenUiShipRule.judge(open, "qwen3:8b", BARS).state()).isEqualTo("off");
        Map<String, Object> few = run(95, 5, "gpu", null);
        few.put("built_tasks", 40);
        few.put("tasks", 140);                                          // review S15 R1 7.8: 100 declines do not make up the count
        assertThat(GenUiShipRule.judge(few, "qwen3:8b", BARS).reason()).contains("40 held-out tasks that should build").contains("the rule needs 100");
        Map<String, Object> old = run(95, 5, "gpu", null);
        old.remove("built_tasks");
        assertThat(GenUiShipRule.judge(old, "qwen3:8b", BARS).state()).as("a file without built_tasks proves nothing").isEqualTo("off");
    }

    @Test
    void aFileOrTheMeasureWordAndNothingElse(@TempDir Path dir) throws Exception {
        assertThat(GenUiShipRule.read("", "qwen3:8b", BARS).state()).isEqualTo("off");
        GenUiShipRule.Verdict missing = GenUiShipRule.read(dir.resolve("none.json").toString(), "qwen3:8b", BARS);
        assertThat(missing.reason()).contains("could not be read").contains("none.json").doesNotContain(dir.toString());   // never a server path
        Path bad = dir.resolve("bad.json");
        Files.writeString(bad, "[1, 2]");
        assertThat(GenUiShipRule.read(bad.toString(), "qwen3:8b", BARS).reason()).contains("bad.json").doesNotContain(dir.toString());
        Path f = dir.resolve("ship-rule.json");
        Files.writeString(f, "{\"model\":\"qwen3:8b\",\"split\":\"heldout\",\"tasks\":100,\"built_tasks\":100,\"compile_within_3\":88.0,\"p50_seconds\":7.2,\"device\":\"gpu\",\"hosted_compile_within_3\":null}");
        GenUiShipRule.Verdict v = GenUiShipRule.read(f.toString(), "qwen3:8b", BARS);
        assertThat(v.state()).isEqualTo("on");
        assertThat(v.numbers()).containsEntry("server_model", "qwen3:8b").containsEntry("compile_within_3", 88.0);
        GenUiShipRule.Verdict m = GenUiShipRule.read("measure", "qwen3:8b", BARS);
        assertThat(m.offered()).isTrue();
        assertThat(m.experimental()).isTrue();
    }
}

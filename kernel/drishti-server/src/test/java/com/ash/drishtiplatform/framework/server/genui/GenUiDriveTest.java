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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.genui.drive.GenUiContractSamples;
import com.ash.drishtiplatform.framework.server.genui.drive.GenUiScenario;
import com.ash.drishtiplatform.framework.server.genui.drive.GenUiSynthetic;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Drive and test, the server side: scenarios are read in the one format of the application tasks (eval/apps) and refused by rule;
 * synthetic rows come from the data contracts' samples only, the same on every call, masked columns empty; a driven write runs the checks of the
 * call and never the front door (no record read, nothing submitted).
 */
@Tag("kernel")
class GenUiDriveTest {

    static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void aScenarioInTheOneFormatReadsAndEveryOtherShapeIsRefusedByStep() {
        String ok = """
                scenario: respond
                steps:
                  - { open: list }
                  - { follow: { panel: items, row: 1 } }
                  - { expect: { page: detail } }
                  - { action: Respond }
                  - { submit: { panel: respond, values: {} }, expect: { outcome: refused } }
                  - { submit: { panel: respond, values: { cause: market-move } }, expect: { outcome: sent, dryRun: true } }
                  - { edit: { panel: grid, row: 2, field: limit, value: 5 } }
                  - { set: { control: shock, value: 10 } }
                  - { leave: true, expect: { draft: kept } }
                  - { as: a reader without limits.approve }
                """;
        GenUiScenario.Scenario s = GenUiScenario.read("tests/respond.scenario.yaml", ok);
        assertThat(s.problems()).isEmpty();
        assertThat(s.name()).isEqualTo("respond");
        assertThat(s.steps()).hasSize(10);

        assertThat(GenUiScenario.read("t", "scenario: x\ncovers: [A1, A2]\nsteps:\n  - { open: list }\n").problems()).isEmpty();
        assertThat(GenUiScenario.read("t", "scenario: x\ncovers: A1\nsteps:\n  - { open: list }\n").problems()).containsExactly("covers: is a list of ids");
        assertThat(GenUiScenario.read("t", "scenario: x\nsteps:\n  - { open: list }\n  - { fly: away }\n").problems())
                .singleElement().asString().startsWith("step 2: 'fly' is not a step");
        assertThat(GenUiScenario.read("t", "scenario: x\nsteps:\n  - { open: list }\n  - { submit: { panel: f, values: {} }, expect: { dryRun: false } }\n").problems())
                .as("a driven session never writes").singleElement().asString().contains("dryRun is always true");
        assertThat(GenUiScenario.read("t", "scenario: x\nsteps:\n  - { open: list }\n  - { expect: { outcome: stored } }\n").problems())
                .singleElement().asString().contains("outcome is one of");
        assertThat(GenUiScenario.read("t", "scenario: x\nsteps:\n  - { open: list }\n  - { follow: { panel: p, row: 0 } }\n").problems())
                .singleElement().asString().contains("row number from 1");
        assertThat(GenUiScenario.read("t", "scenario: x\nsteps:\n  - { open: list, action: Go }\n").problems()).anyMatch(p -> p.contains("one verb a step"));
        assertThat(GenUiScenario.read("t", "scenario: x\nsteps:\n  - { action: Go }\n").problems()).anyMatch(p -> p.contains("starts by opening a page"));
        assertThat(GenUiScenario.read("t", "steps: []\n").problems()).contains("the scenario has no name (scenario:)", "the scenario has no steps (steps: [..])");
        assertThat(GenUiScenario.read("t", "steps: [unclosed").problems()).singleElement().asString().startsWith("it does not read as YAML");
    }

    static GenUiData.Table table() {
        return new GenUiData.Table("limits", "Limits", null, "LIMIT_ID", false, true, "risk", true, List.of(
                new GenUiData.Col("LIMIT_ID", "text", null, null, false, null, null),
                new GenUiData.Col("DESK", "text", null, null, false, null, null),
                new GenUiData.Col("LIMIT_USD", "decimal", "USD", null, false, true, null),
                new GenUiData.Col("OWNER_EMAIL", "text", null, null, true, null, null),
                new GenUiData.Col("OPENED", "date", null, null, false, null, null)), null);
    }

    @Test
    void syntheticRowsComeFromTheContractSamplesTheSameEveryTime() throws Exception {
        JsonNode contract = JSON.readTree("""
                {"fields": [
                  {"name": "LIMIT_ID", "type": "id", "example": "LIM-1"},
                  {"name": "DESK", "type": "text", "example": "Rates", "enum": ["Rates", "FX", "Credit"]},
                  {"name": "LIMIT_USD", "type": "amount", "example": 2500000},
                  {"name": "OWNER_EMAIL", "type": "text", "example": "someone@example.org"}
                ]}""");
        Map<String, List<String>> samples = GenUiContractSamples.of(List.of(new GenUiContractSamples.Column("LIMIT_ID", null),
                new GenUiContractSamples.Column("DESK", "record.desk"), new GenUiContractSamples.Column("LIMIT_USD", null),
                new GenUiContractSamples.Column("OWNER_EMAIL", null), new GenUiContractSamples.Column("OPENED", null)), contract);
        assertThat(samples).containsEntry("DESK", List.of("Rates", "FX", "Credit")).containsEntry("LIMIT_ID", List.of("LIM-1")).doesNotContainKey("OPENED");

        Map<String, Object> t = GenUiSynthetic.table(table(), samples, 4);
        assertThat(t).containsEntry("synthetic", true).containsEntry("source", "the data contract's samples");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) t.get("rows");
        assertThat(rows).hasSize(4);
        assertThat(rows).extracting(r -> r.get("LIMIT_ID")).as("keys stay distinct when the samples run out").containsExactly("LIM-1", "LIM-1-2", "LIM-1-3", "LIM-1-4");
        assertThat(rows).extracting(r -> r.get("DESK")).containsExactly("Rates", "FX", "Credit", "Rates");
        assertThat(rows).extracting(r -> r.get("LIMIT_USD")).containsOnly(2500000.0);
        assertThat(rows).extracting(r -> r.get("OWNER_EMAIL")).as("a masked column is never filled").containsOnlyNulls();
        assertThat(rows).extracting(r -> r.get("OPENED")).containsExactly("2026-01-01", "2026-01-02", "2026-01-03", "2026-01-04");
        assertThat(GenUiSynthetic.table(table(), samples, 4)).as("deterministic").isEqualTo(t);
        assertThat(GenUiSynthetic.table(table(), Map.of(), 1)).containsEntry("source", "the column types (no contract samples)");
    }

    @Test
    void aDrivenWriteRunsTheChecksAndNeverTheFrontDoor() throws Exception {
        GenUiActionsTest.Fake fake = new GenUiActionsTest.Fake();
        List<AccessLog.Event> events = new CopyOnWriteArrayList<>();
        GenUiActions actions = new GenUiActions(() -> List.of(new GenUiActions.Declared("banking", GenUiActionsTest.explain())), fake, fake,
                new GenUiAudit(events::add, events::add, () -> Instant.EPOCH), () -> GenUiActionsTest.TODAY);
        Map<String, Object> ok = actions.drivenCall(GenUiActionsTest.RISK, "var-limit.explain-breach",
                JSON.readTree("{\"entity\": \"LIM-1\", \"input\": {\"explanation\": \"" + GenUiActionsTest.SECRET + "\"}}"));
        assertThat(ok).containsEntry("dry_run", true).containsEntry("driven", true).containsEntry("ok", true).containsEntry("fields", List.of("explanation"));
        Map<String, Object> refused = actions.drivenCall(GenUiActionsTest.RISK, "var-limit.explain-breach", JSON.readTree("{\"entity\": \"LIM-1\", \"input\": {}}"));
        assertThat(refused).containsEntry("ok", false);
        assertThat(fake.checked).as("the front door is never asked: no record is read").isEmpty();
        assertThat(fake.submitted).as("nothing is submitted").isEmpty();
        assertThat(events.toString()).as("the audit names fields, never values").doesNotContain(GenUiActionsTest.SECRET);
        assertThatThrownBy(() -> actions.drivenCall(GenUiActionsTest.READER, "var-limit.explain-breach", JSON.readTree("{}")))
                .as("an action not offered to them is unknown").isInstanceOfSatisfying(GenUiException.class, e -> assertThat(e.status()).isEqualTo(404));
        assertThat(actions.installedPins()).as("pinned whoever asks").containsOnlyKeys("var-limit.explain-breach");
        assertThat(actions.installedPins()).as("the same pin as the person's check").isEqualTo(actions.pins(GenUiActionsTest.RISK));
        assertThat(actions.pins(GenUiActionsTest.READER)).isEmpty();
    }
}

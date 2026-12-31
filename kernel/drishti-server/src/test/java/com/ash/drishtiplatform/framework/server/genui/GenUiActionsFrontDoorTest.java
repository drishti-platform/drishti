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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.edit.EditService;
import com.ash.drishtiplatform.framework.server.edit.EditableFields;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * An action on the real write-back front door (the neutral project desk: its task form saves an overlay after one approver, with a reason): the
 * dry run is checked as the person and submits nothing; the submit waits for approval; its submitter cannot approve it; another person can, and
 * the change is applied, named as the action's. A person without the edit power is not offered the action.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.packs.enabled=workplan",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.edit.file=${user.dir}/../../config/edit/edit.yaml", "DRISHTI_EDIT_ENABLED=true",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/genui-actions-${random.uuid}.db",
        "drishti.security.roles.planner.kinds[0]=*", "drishti.security.roles.planner.raw=true", "drishti.security.roles.planner.edit=true",
        "drishti.security.roles.checker.kinds[0]=*", "drishti.security.roles.checker.raw=true", "drishti.security.roles.checker.approve=true",
        "drishti.security.roles.checker.edit=true",
        "drishti.security.roles.reader.kinds[0]=*", "drishti.security.roles.reader.raw=false",
        "drishti.security.roles.ruled-planner.kinds[0]=*", "drishti.security.roles.ruled-planner.raw=true", "drishti.security.roles.ruled-planner.edit=true",
        "drishti.security.roles.ruled-planner.rows.task=VENDOR = 'VND-ACME'"})
@AutoConfigureMockMvc
class GenUiActionsFrontDoorTest {

    static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired EditService edits;
    @Autowired EditableFields fields;
    @Autowired Entitlements entitlements;

    final List<AccessLog.Event> events = new CopyOnWriteArrayList<>();

    GenUiActions actions() {
        ActionContract reestimate = ActionContract.listOf(List.of(Map.of("id", "task.re-estimate", "title", "Re-estimate a task", "kind", "task",
                "form", "project-desk#trades", "input", List.of("estimate"), "requires", List.of("planner", "ruled-planner"), "confirm", "Change the task's estimate",
                "approval", "one")), "workplan test").get(0);
        return GenUiConfiguration.actions(() -> List.of(new GenUiActions.Declared("workplan", reestimate)), (p, module) -> true, entitlements, edits, fields,
                new GenUiAudit(events::add, events::add, Instant::now), LocalDate::now);       // the server's own wiring; the test pack is no module
    }

    private JsonNode call(String method, String url, String user, String role, Object body, int expect) throws Exception {
        var req = "POST".equals(method) ? post(url) : get(url);
        req = req.header("Authorization", "Bearer " + tokens.mint(user, List.of(role), 300));
        if (body != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        }
        String out = mvc.perform(req).andExpect(status().is(expect)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return out.isBlank() ? JSON.createObjectNode() : JSON.readTree(out);
    }

    /** A task of the project under the ceiling, with its estimate as the desk shows it. */
    private JsonNode task() throws Exception {
        JsonNode v = call("GET", "/api/v1/views/project-tasks/PRJ-ATLAS?sutra=project-desk", "tia", "planner", null, 200);
        for (JsonNode p : v.path("panels")) {
            if ("trades".equals(p.path("id").asText())) {
                for (JsonNode r : p.path("form").path("rows")) {
                    double e = r.path("values").path("estimate").asDouble();
                    if (e > 0 && e < 29_000) {
                        return r;
                    }
                }
            }
        }
        throw new AssertionError("no task under the ceiling");
    }

    @Test
    void anActionGoesThroughTheFrontDoorWithFourEyes() throws Exception {
        GenUiActions actions = actions();
        Principal tia = new Principal("tia", List.of("planner"));
        Principal rae = new Principal("rae", List.of("reader"));
        assertThat(actions.describe(tia)).extracting(m -> m.get("id")).containsExactly("task.re-estimate");
        assertThat(actions.describe(rae)).as("no edit power, no planner role: not offered").isEmpty();

        JsonNode row = task();
        String task = row.path("key").asText();
        double was = row.path("values").path("estimate").asDouble();
        Map<String, Object> input = Map.of("estimate", was + 500);
        Map<String, Object> seen = Map.of("estimate", row.path("values").path("estimate"));

        Map<String, Object> noReason = actions.dryRun(tia, "task.re-estimate", JSON.valueToTree(Map.of("entity", task, "input", input, "seen", seen)));
        assertThat(noReason).containsEntry("ok", false);
        assertThat(noReason.get("problems").toString()).as("the form asks for a reason: the front door says so").contains("reason");

        Map<String, Object> dry = actions.dryRun(tia, "task.re-estimate", JSON.valueToTree(Map.of("entity", task, "input", input, "seen", seen, "reason", "re-scoped")));
        assertThat(dry).containsEntry("ok", true);
        assertThat(dry.get("changes").toString()).contains("approvals=1").contains("fields=[estimate]").contains("(overlay)");
        assertThat(call("GET", "/api/v1/changes?state=awaiting", "kim", "checker", null, 200).path("changes").findValuesAsText("entity"))
                .as("the dry run submitted nothing").doesNotContain(task);

        Map<String, Object> out = actions.submit(tia, "task.re-estimate", JSON.valueToTree(Map.of("entity", task, "input", input, "seen", seen, "reason", "re-scoped")));
        JsonNode answer = JSON.valueToTree(out.get("answer"));
        assertThat(answer.path("outcome").asText()).isEqualTo("sent");
        JsonNode effect = answer.path("effects").get(0);
        assertThat(effect.path("do").asText()).isEqualTo("action");
        assertThat(effect.path("state").asText()).isEqualTo("awaiting");
        String id = effect.path("change").asText();

        call("POST", "/api/v1/approvals/change/" + id + "/approve", "tia", "planner", Map.of(), 403);
        JsonNode mine = call("GET", "/api/v1/changes/" + id, "tia", "planner", null, 200);
        assertThat(mine.toString()).as("the change is named as the action's").contains("action:task.re-estimate");
        call("POST", "/api/v1/approvals/change/" + id + "/approve", "kim", "checker", Map.of("comment", "fine"), 200);
        long until = System.currentTimeMillis() + 15_000;
        String state;
        do {
            state = call("GET", "/api/v1/changes/" + id, "tia", "planner", null, 200).path("state").asText();
            if (!"applied".equals(state)) {
                Thread.sleep(50);
            }
        } while (!"applied".equals(state) && System.currentTimeMillis() < until);
        assertThat(state).isEqualTo("applied");
        assertThat(events).extracting(AccessLog.Event::action).contains("genui.action.dry-run", "genui.action.submit");
        assertThat(events).allSatisfy(e -> assertThat(e.detail()).doesNotContain(String.valueOf(was + 500)));
    }

    /** A task the row rule of {@code ruled-planner} hides (its vendor is not VND-ACME), and one it shows. */
    static final String HIDDEN = "TSK-1002";
    static final String SHOWN = "TSK-1005";

    /**
     * A person with a row rule on the action's kind: the dry run and the submit refuse a record the rule hides and one it shows in the same words,
     * name no change, and nothing reaches the changes. The front door never applies a row rule to a write, so it refuses the kind for them.
     */
    @Test
    void aPersonWithARowRuleOnTheKindIsRefusedTheSameForAHiddenAndAShownRecordAndNothingIsSent() throws Exception {
        GenUiActions actions = actions();
        Principal rob = new Principal("rob", List.of("ruled-planner"));
        assertThat(actions.describe(rob)).extracting(m -> m.get("id")).as("offered: the kind is open to them").containsExactly("task.re-estimate");
        Map<String, Object> hiddenDry = actions.dryRun(rob, "task.re-estimate", call(HIDDEN));
        Map<String, Object> shownDry = actions.dryRun(rob, "task.re-estimate", call(SHOWN));
        Map<String, Object> missingDry = actions.dryRun(rob, "task.re-estimate", call("TSK-9999"));
        assertThat(hiddenDry).containsEntry("ok", false).containsEntry("changes", List.of());
        assertThat(shownDry).containsEntry("ok", false).containsEntry("changes", List.of());
        assertThat(hiddenDry.get("problems")).as("the same words for a hidden record, a shown one and none").isEqualTo(shownDry.get("problems"))
                .isEqualTo(missingDry.get("problems"));
        Map<String, Object> hiddenSent = actions.submit(rob, "task.re-estimate", call(HIDDEN));
        Map<String, Object> shownSent = actions.submit(rob, "task.re-estimate", call(SHOWN));
        assertThat(hiddenSent.get("changes")).isEqualTo(List.of());
        assertThat(shownSent.get("changes")).isEqualTo(List.of());
        JsonNode hiddenAnswer = JSON.valueToTree(hiddenSent.get("answer"));
        JsonNode shownAnswer = JSON.valueToTree(shownSent.get("answer"));
        assertThat(hiddenAnswer.path("outcome").asText()).isEqualTo("refused");
        assertThat(hiddenAnswer).isEqualTo(shownAnswer);
        assertThat(hiddenAnswer.toString()).doesNotContain("12500").doesNotContain("12,500");
        JsonNode changes = call("GET", "/api/v1/changes", "kim", "checker", null, 200).path("changes");
        assertThat(changes.toString()).as("nothing of theirs reached the changes").doesNotContain("\"rob\"").doesNotContain("21000");
    }

    private static JsonNode call(String entity) {
        return JSON.valueToTree(Map.of("entity", entity, "input", Map.of("estimate", 21_000), "reason", "re-scoped"));
    }
}

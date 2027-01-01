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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.edit.Change;
import com.ash.drishtiplatform.framework.server.edit.EditableFields;
import com.ash.drishtiplatform.rachana.model.Form;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The action registry (GenUI design, action contracts): an action is offered only to a person whose rights allow it and only as declared;
 * every call is checked against the contract, the form and the front door, answered with the one FormAnswer; the dry run submits nothing and
 * names no stored value; the audit names fields, never values; a contract that does not match its form is not offered.
 */
@Tag("kernel")
class GenUiActionsTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final LocalDate TODAY = LocalDate.of(2026, 12, 29);
    static final Principal RISK = new Principal("ria", List.of("risk-manager"));
    static final Principal READER = new Principal("rae", List.of("reader"));
    static final String SECRET = "Desk hedged late; flat by noon";

    /** The limit page's forms: an explanation (no approval) and a temporary increase (one approver, a reason). */
    static Map<String, EditableFields.Rule> explainForm(int approval) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("fields", List.of(Map.of("id", "explanation", "label", "Explanation", "bind", "BREACH_EXPLANATION", "type", "textarea", "required", true,
                "max-length", 200)));
        f.put("save", Map.of("kind", "var-limit", "target", "overlay", "approval", ActionContract.APPROVALS.get(approval)));
        return rules("explain", f);
    }

    static Map<String, EditableFields.Rule> increaseForm() {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("fields", List.of(
                Map.of("id", "temp_limit", "label", "Temporary limit", "bind", "TEMP_LIMIT_VAR", "type", "money", "currency", "USD", "required", true, "min", 0),
                Map.of("id", "until", "label", "Until", "bind", "TEMP_LIMIT_UNTIL", "type", "date", "required", true, "min", "today"),
                Map.of("id", "approved_by", "label", "Approved by", "bind", "TEMP_APPROVED_BY", "type", "text", "editable-by", List.of("limit-officer"))));
        f.put("rules", List.of(Map.of("rule", "temp_limit <= 50000000", "message", "At most 50m", "fields", List.of("temp_limit"))));
        f.put("save", Map.of("kind", "var-limit", "target", "overlay", "approval", "one", "reason", "required"));
        return rules("increase", f);
    }

    static Map<String, EditableFields.Rule> rules(String panel, Map<String, Object> raw) {
        Form form = Form.fromOption(raw, true).orElseThrow(() -> new AssertionError(Form.problems(raw, true, true)));
        Map<String, EditableFields.Rule> out = new LinkedHashMap<>();
        for (Form.Field fd : form.fields()) {
            out.put(fd.id(), new EditableFields.Rule("var-limit", "var-limit", "var-limit", panel, null, form, fd));
        }
        return out;
    }

    static ActionContract contract(Map<String, Object> m) {
        return ActionContract.listOf(List.of(m), "test").get(0);
    }

    /** The id of {@link #explain()}'s action. */
    static final String EXPLAIN = "var-limit.explain-breach";

    static ActionContract explain() {
        return contract(Map.of("id", EXPLAIN, "title", "Record a breach explanation", "kind", "var-limit", "form", "var-limit#explain",
                "input", List.of("explanation"), "requires", List.of("risk-manager"), "confirm", "Record this explanation on the limit's record",
                "audit", "limit-explanation"));
    }

    static ActionContract increase() {
        return contract(Map.of("id", "var-limit.request-increase", "title", "Request a temporary limit increase", "kind", "var-limit",
                "form", "var-limit#increase", "input", List.of("temp_limit", "until"), "requires", List.of("risk-manager"),
                "confirm", "Ask for a temporary increase of this limit", "approval", "one"));
    }

    /** The test's platform: the rights and the front door, with what was asked of the door. */
    static final class Fake implements GenUiActions.Rights, GenUiActions.FrontDoor {
        boolean editing = true;
        boolean moduleOpen = true;
        Set<String> masked = new HashSet<>();
        Set<String> editors = new HashSet<>(Set.of("ria"));
        Map<String, Map<String, EditableFields.Rule>> forms = new LinkedHashMap<>(Map.of("var-limit#explain", explainForm(0), "var-limit#increase", increaseForm()));
        List<JsonNode> checked = new CopyOnWriteArrayList<>();
        List<JsonNode> submitted = new CopyOnWriteArrayList<>();
        DrishtiException refuse;

        @Override public boolean editingOn() { return editing; }
        @Override public boolean mayEdit(Principal p) { return editors.contains(p.user()); }
        @Override public boolean mayOpenKind(Principal p, String kind) { return "var-limit".equals(kind); }
        @Override public List<String> formRoles(Principal p) { return p.roles(); }
        @Override public boolean masked(Principal p, String field) { return masked.contains(field); }
        @Override public boolean moduleOpen(Principal p, String module) { return moduleOpen; }
        @Override public Map<String, EditableFields.Rule> form(String sutra, String panel) { return forms.getOrDefault(sutra + "#" + panel, Map.of()); }

        @Override
        public List<Change> check(Principal p, JsonNode body) {
            checked.add(body);
            if (refuse != null) {
                throw refuse;
            }
            return List.of(change(body, p, "var-limit#increase".equals(body.path("sutra").asText() + "#" + body.path("panel").asText()) ? 1 : 0));
        }

        @Override
        public List<Map<String, Object>> submit(Principal p, JsonNode body) {
            List<Change> c = check(p, body);
            submitted.add(body);
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("id", c.get(0).id());
            a.put("kind", "var-limit");
            a.put("entity", c.get(0).entity());
            a.put("target", "overlay");
            a.put("state", c.get(0).approvals() > 0 ? "awaiting" : "queued");
            return List.of(a);
        }

        static Change change(JsonNode body, Principal p, int approvals) {
            List<Change.Item> items = new ArrayList<>();
            body.path("items").forEach(i -> items.add(new Change.Item(i.path("path").asText(), null, i.path("to").asText())));
            return new Change("chg-1", "var-limit:" + body.path("entity").asText(), "var-limit", body.path("entity").asText(), TODAY, items, null, "overlay",
                    null, null, Map.of(), body.path("reason").asText(""), p.user(), Instant.EPOCH, approvals, Map.of(), false);
        }
    }

    final Fake fake = new Fake();
    final List<AccessLog.Event> events = new CopyOnWriteArrayList<>();
    final List<GenUiActions.Declared> declared = new ArrayList<>(List.of(new GenUiActions.Declared("banking", explain()),
            new GenUiActions.Declared("banking", increase())));
    final GenUiActions actions = new GenUiActions(() -> declared, fake, fake, new GenUiAudit(events::add, events::add, () -> Instant.EPOCH), () -> TODAY);

    static JsonNode body(String json) throws Exception {
        return JSON.readTree(json);
    }

    static List<Object> ids(List<Map<String, Object>> l) {
        return l.stream().map(m -> m.get("id")).toList();
    }

    @Test
    void offeredOnlyToAPersonWhoseRightsAllowIt() {
        assertThat(ids(actions.describe(RISK))).containsExactly("var-limit.explain-breach", "var-limit.request-increase");
        assertThat(actions.describe(READER)).as("not holding a role the action requires").isEmpty();
        fake.editors.clear();
        assertThat(actions.describe(RISK)).as("without the edit power").isEmpty();
        fake.editors.add("ria");
        fake.editing = false;
        assertThat(actions.describe(RISK)).as("editing off on the server").isEmpty();
        fake.editing = true;
        fake.moduleOpen = false;
        assertThat(actions.describe(RISK)).as("the module off or not theirs").isEmpty();
        fake.moduleOpen = true;
        fake.masked.add("TEMP_LIMIT_VAR");
        assertThat(ids(actions.describe(RISK))).as("an input field masked for them").containsExactly("var-limit.explain-breach");
        assertThatThrownBy(() -> actions.describe(READER, "var-limit.explain-breach")).as("absent, not forbidden")
                .isInstanceOfSatisfying(GenUiException.class, e -> assertThat(e.status()).isEqualTo(404));
        assertThatThrownBy(() -> actions.describe(RISK, "var-limit.unknown")).isInstanceOf(GenUiException.class);
    }

    @Test
    void anActionTakingAFieldThePersonMayNotEditIsNotOffered() {
        declared.add(new GenUiActions.Declared("banking", contract(Map.of("id", "var-limit.sign-off", "title", "Sign off", "kind", "var-limit",
                "form", "var-limit#increase", "input", List.of("approved_by"), "confirm", "Sign off the increase", "approval", "one"))));
        assertThat(ids(actions.describe(RISK))).doesNotContain("var-limit.sign-off");
        assertThat(ids(actions.describe(new Principal("ria", List.of("risk-manager", "limit-officer"))))).contains("var-limit.sign-off");
    }

    @Test
    void describeGivesTheShapeFromTheFormNeverAValue() {
        Map<String, Object> d = actions.describe(RISK, "var-limit.request-increase");
        assertThat(d).containsEntry("module", "banking").containsEntry("approval", "one").containsEntry("four_eyes", true).containsEntry("reason", "required")
                .containsEntry("target", "overlay").containsEntry("confirm", "Ask for a temporary increase of this limit");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> input = (List<Map<String, Object>>) d.get("input");
        assertThat(input).extracting(m -> m.get("id")).containsExactly("temp_limit", "until");
        assertThat(input.get(0)).containsEntry("type", "money").containsEntry("required", true);
        assertThat(input).extracting(m -> m.get("id")).as("only the declared fields, never the form's others").doesNotContain("approved_by");
    }

    @Test
    void aContractThatDoesNotMatchItsFormIsNotOffered() {
        fake.forms.put("var-limit#explain", explainForm(1));                    // the form asks for one approval, the contract says none
        assertThat(ids(actions.describe(RISK))).containsExactly("var-limit.request-increase");
        fake.forms.put("var-limit#explain", explainForm(0));
        declared.add(new GenUiActions.Declared("banking", contract(Map.of("id", "var-limit.ghost", "title", "Ghost", "kind", "var-limit",
                "form", "var-limit#nowhere", "input", List.of("x"), "confirm", "x"))));
        declared.add(new GenUiActions.Declared("banking", contract(Map.of("id", "trade.explain", "title", "Other kind", "kind", "trade",
                "form", "var-limit#explain", "input", List.of("explanation"), "confirm", "x"))));
        declared.add(new GenUiActions.Declared("banking", contract(Map.of("id", "var-limit.more", "title", "Missing field", "kind", "var-limit",
                "form", "var-limit#explain", "input", List.of("explanation", "nope"), "confirm", "x"))));
        declared.add(new GenUiActions.Declared("other", explain()));             // the same id from a second module: the first one wins
        assertThat(ids(actions.describe(RISK))).containsExactly("var-limit.explain-breach", "var-limit.request-increase");
        assertThat(actions.describe(RISK, "var-limit.explain-breach")).containsEntry("module", "banking");
    }

    @Test
    void aSubmitGoesThroughTheFrontDoorAsDeclaredAndAnswersTheOneFormAnswer() throws Exception {
        Map<String, Object> out = actions.submit(RISK, "var-limit.request-increase", body(
                "{\"entity\":\"VL-LL~LL-0003\",\"input\":{\"temp_limit\":12000000,\"until\":\"2027-01-15\"},\"reason\":\"quarter-end hedge\"}"));
        assertThat(fake.submitted).hasSize(1);
        JsonNode sent = fake.submitted.get(0);
        assertThat(sent.path("kind").asText()).isEqualTo("var-limit");
        assertThat(sent.path("entity").asText()).isEqualTo("VL-LL~LL-0003");
        assertThat(sent.path("sutra").asText() + "#" + sent.path("panel").asText()).isEqualTo("var-limit#increase");
        assertThat(sent.path("via").asText()).isEqualTo("action:var-limit.request-increase");
        assertThat(sent.path("reason").asText()).isEqualTo("quarter-end hedge");
        assertThat(sent.path("items").findValuesAsText("path")).containsExactly("$.TEMP_LIMIT_VAR", "$.TEMP_LIMIT_UNTIL");
        @SuppressWarnings("unchecked")
        Map<String, Object> answer = (Map<String, Object>) out.get("answer");
        assertThat(answer).containsEntry("outcome", "sent");
        assertThat(answer.get("effects").toString()).contains("do=action").contains("change=chg-1").contains("state=awaiting");
        assertThat(answer.get("notice").toString()).contains("waits for approval");
    }

    @Test
    void onlyTheDeclaredFieldsAndTheFormsRulesPass() throws Exception {
        List<String> refused = List.of(
                "{\"entity\":\"VL-1\",\"input\":{\"approved_by\":\"me\",\"temp_limit\":1,\"until\":\"2027-01-15\"}}",   // a form field the action does not take
                "{\"entity\":\"VL-1\",\"input\":{\"LIMIT_VAR\":1}}",                                                // a record field, not an action field
                "{\"entity\":\"VL-1\",\"input\":{\"temp_limit\":1,\"until\":\"2027-01-15\"},\"table\":\"risk.var-limit\"}", // anything else in the call
                "{\"input\":{\"temp_limit\":1,\"until\":\"2027-01-15\"}}",                                          // no record
                "{\"entity\":\"VL-1\",\"input\":{}}",                                                               // nothing
                "{\"entity\":\"VL-1\",\"input\":{\"temp_limit\":90000000,\"until\":\"2027-01-15\"}}",              // the form's rule
                "{\"entity\":\"VL-1\",\"input\":{\"temp_limit\":1}}",                                               // a required field missing
                "{\"entity\":\"VL-1\",\"input\":{\"temp_limit\":1,\"until\":\"2026-01-01\"}}");                    // before today
        for (String b : refused) {
            Map<String, Object> out = actions.submit(RISK, "var-limit.request-increase", body(b));
            assertThat(((Map<?, ?>) out.get("answer")).get("outcome")).as(b).isEqualTo("refused");
            assertThat(((Map<?, ?>) out.get("answer")).get("problems")).as(b).isNotNull();
        }
        assertThat(fake.checked).as("nothing refused by the contract or the form reaches the front door").isEmpty();
        assertThat(fake.submitted).isEmpty();
    }

    @Test
    void theFrontDoorsRefusalIsTheAnswer() throws Exception {
        fake.refuse = new DrishtiException(ErrorCode.EDIT_REFUSED, "say why: this change needs a reason");
        Map<String, Object> out = actions.submit(RISK, "var-limit.request-increase", body(
                "{\"entity\":\"VL-1\",\"input\":{\"temp_limit\":1,\"until\":\"2027-01-15\"}}"));
        assertThat(out.get("answer").toString()).contains("outcome=refused").contains("needs a reason");
        assertThat(fake.submitted).isEmpty();
    }

    @Test
    void theDryRunChecksEverythingSubmitsNothingAndNamesNoValue() throws Exception {
        Map<String, Object> out = actions.dryRun(RISK, "var-limit.explain-breach", body(
                "{\"entity\":\"VL-LL~LL-0003\",\"input\":{\"explanation\":\"" + SECRET + "\"}}"));
        assertThat(out).containsEntry("dry_run", true).containsEntry("ok", true).containsEntry("confirm", "Record this explanation on the limit's record");
        assertThat(fake.checked).hasSize(1);
        assertThat(fake.submitted).as("a dry run submits nothing").isEmpty();
        assertThat(JSON.writeValueAsString(out)).as("no value in the answer").doesNotContain(SECRET);
        assertThat(out.get("changes").toString()).contains("fields=[explanation]").contains("approvals=0");
        Map<String, Object> bad = actions.dryRun(RISK, "var-limit.explain-breach", body("{\"entity\":\"VL-1\",\"input\":{\"explanation\":\"" + "x".repeat(201) + "\"}}"));
        assertThat(bad).containsEntry("ok", false);
        assertThat(bad.get("problems").toString()).contains("field=explanation");
    }

    @Test
    void theAuditNamesTheActionAndFieldsNeverAValue() throws Exception {
        actions.dryRun(RISK, "var-limit.explain-breach", body("{\"entity\":\"VL-1\",\"input\":{\"explanation\":\"" + SECRET + "\"}}"));
        actions.submit(RISK, "var-limit.explain-breach", body("{\"entity\":\"VL-1\",\"input\":{\"explanation\":\"" + SECRET + "\"}}"));
        assertThat(events).extracting(AccessLog.Event::action).containsExactly("genui.action.dry-run", "genui.action.submit");
        assertThat(events).allSatisfy(e -> {
            assertThat(e.kind()).isEqualTo(GenUiAudit.ACTION_KIND);
            assertThat(e.entityId()).isEqualTo("var-limit.explain-breach");
            assertThat(e.detail()).contains("module=banking").contains("fields=explanation").contains("audit=limit-explanation").doesNotContain(SECRET);
        });
        assertThat(events.get(1).detail()).contains("verdict=sent chg-1:queued");
    }
}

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

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.edit.ChangeRequests;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * Service actions through the one action class: typed inputs read
 * against the declaration, the handler's checks as the person, a single-use confirmation before any change, approvals on the existing change
 * store with four eyes and a check again at the decision, a secret that appears nowhere, and form actions untouched beside them.
 */
@Tag("kernel")
class GenUiServiceActionsTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final String MARKER = "Marker-Secret-77x";
    static final Principal ADA = new Principal("ada", List.of("admin"));
    static final Principal BEA = new Principal("bea", List.of("admin"));
    static final Principal CAL = new Principal("cal", List.of("analyst"));
    static final Principal DOT = new Principal("dot", List.of("admin", "viewer"));

    /** A handler that records what it was asked, with one service rule: never the user "root". */
    static final class Recording implements ActionHandler {
        final String id;
        final List<String> applied = new CopyOnWriteArrayList<>();
        final List<String> seenSecrets = new CopyOnWriteArrayList<>();
        boolean explode;
        boolean refuseAtApply;

        Recording(String id) {
            this.id = id;
        }

        @Override public String id() { return id; }

        @Override public String owner() { return "core"; }

        @Override
        public List<Problem> check(Principal who, Input in) {
            if (in.text("password") != null) {
                seenSecrets.add(in.text("password"));
            }
            return "root".equals(in.text("username")) ? List.of(Problem.of("username", "root is not changed here")) : List.of();
        }

        @Override
        public String summary(Principal who, Input in) {
            return "Change " + in.text("username");
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            if (explode) {
                throw new IllegalStateException("store down " + in.text("password"));
            }
            if (refuseAtApply) {
                return Outcome.refused(List.of(Problem.of(null, "the user changed meanwhile")));
            }
            applied.add(who.user() + ":" + in.text("username") + ":" + in.list("roles"));
            return Outcome.done("Changed " + in.text("username"));
        }

        @Override
        public String entity(Input in) {
            return in.text("username");
        }

        @Override
        public List<String> subjects(Input in) {
            List<Map<String, Object>> rs = in.records("changes");
            return rs == null ? ActionHandler.super.subjects(in) : rs.stream().map(r -> String.valueOf(r.get("username"))).toList();
        }
    }

    static ActionContract contract(String yaml) {
        Object raw = new org.yaml.snakeyaml.Yaml().load(yaml);
        return ActionContract.listOf(List.of(raw), "test").get(0);
    }

    static final ActionContract SET_ROLES = contract("""
            {id: kernel.users.set-roles, title: Change roles, handler: identity.users.set-roles, requires: [admin], confirm: Change the roles,
             approval: one, approve-requires: [admin],
             input: {username: {type: text, required: true, max-length: 16}, roles: {type: list, required: true, max: 3}}}""");
    /** The same action with no approval: the change runs at the submit. */
    static final ActionContract SET_ROLES_DIRECT = contract("""
            {id: kernel.users.set-roles, title: Change roles, handler: identity.users.set-roles, requires: [admin], confirm: Change the roles,
             approval: none,
             input: {username: {type: text, required: true, max-length: 16}, roles: {type: list, required: true, max: 3}}}""");
    static final ActionContract RESET = contract("""
            {id: kernel.users.reset-password, title: Reset, handler: identity.users.reset-password, requires: [admin], confirm: Reset the password,
             input: {username: {type: text, required: true}, password: {type: secret, required: true, max-length: 64}}}""");
    static final ActionContract MANY = contract("""
            {id: kernel.users.set-roles-many, title: Many, handler: identity.users.set-roles-many, requires: [admin], confirm: Change many,
             approval: one, input: {changes: {type: records, required: true, max: 200, of: {username: {type: text, required: true}, roles: {type: list}}}}}""");

    @TempDir
    Path dir;
    HikariDataSource ds;
    final Recording roles = new Recording("identity.users.set-roles");
    final Recording reset = new Recording("identity.users.reset-password");
    final Recording many = new Recording("identity.users.set-roles-many");
    final List<AccessLog.Event> events = new CopyOnWriteArrayList<>();
    final Map<String, Principal> people = new HashMap<>(Map.of("ada", ADA, "bea", BEA, "cal", CAL, "dot", DOT));
    final AtomicLong now = new AtomicLong(1_000_000);
    GenUiActionRequests requests;
    GenUiConfirmations confirmations;
    GenUiActions actions;
    final List<GenUiActions.Declared> declared = new ArrayList<>();

    @BeforeEach
    void open() {
        HikariConfig c = new HikariConfig();
        c.setPoolName("genui-service-test");
        c.setJdbcUrl("jdbc:sqlite:" + dir.resolve("drishti.db"));
        c.setMaximumPoolSize(4);
        ds = new HikariDataSource(c);
        ResourceDatabasePopulator p = new ResourceDatabasePopulator(new ClassPathResource("db/schema-sqlite.sql"));
        p.setSqlScriptEncoding("UTF-8");
        p.execute(ds);
        requests = new GenUiActionRequests(new ChangeRequests(ds));
        confirmations = new GenUiConfirmations(now::get);
        GenUiAudit audit = new GenUiAudit(events::add, events::add, () -> Instant.EPOCH);
        Map<String, ActionHandler> handlers = Map.of(roles.id(), roles, reset.id(), reset, many.id(), many);
        GenUiServiceActions services = new GenUiServiceActions(id -> Optional.ofNullable(handlers.get(id)), (who, module) -> true, requests, confirmations,
                audit, people::get);
        GenUiActionsTest.Fake fake = new GenUiActionsTest.Fake();
        declared.addAll(List.of(new GenUiActions.Declared("core", SET_ROLES), new GenUiActions.Declared("core", RESET),
                new GenUiActions.Declared("core", MANY), new GenUiActions.Declared("shop", GenUiActionsTest.explain())));
        actions = new GenUiActions(() -> declared, fake, fake, audit, () -> LocalDate.of(2026, 12, 29));
        actions.services(services);
    }

    /** Declares set-roles with no approval in place of the one that asks for one. */
    void direct() {
        declared.set(0, new GenUiActions.Declared("core", SET_ROLES_DIRECT));
    }

    @AfterEach
    void close() {
        ds.close();
    }

    static JsonNode body(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return JSON.valueToTree(m);
    }

    static Map<String, Object> in(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    static String code(Throwable t) {
        return ((GenUiException) t).code();
    }

    private String token(Principal p, String id, JsonNode b) {
        Map<String, Object> c = actions.confirm(p, id, b);
        assertThat(c.get("ok")).as(String.valueOf(c.get("problems"))).isEqualTo(true);
        return (String) c.get("token");
    }

    private Map<String, Object> run(Principal p, String id, Map<String, Object> input) {
        String t = token(p, id, body("input", input));
        return actions.submit(p, id, body("input", input, "confirmation", t));
    }

    @Test
    void offeredBesideFormActionsOnlyToWhomItMayServe() {
        List<Object> ids = actions.describe(ADA).stream().map(m -> m.get("id")).toList();
        assertThat(ids).contains("kernel.users.set-roles", "kernel.users.reset-password", "kernel.users.set-roles-many");
        Map<String, Object> d = actions.describe(ADA, "kernel.users.set-roles");
        assertThat(d).containsEntry("target", "service").containsEntry("approval", "one").containsEntry("four_eyes", true).containsKey("confirmation");
        assertThat(actions.describe(CAL)).as("an analyst holds no role the actions require").noneMatch(m -> String.valueOf(m.get("id")).startsWith("kernel."));
        assertThatThrownBy(() -> actions.describe(CAL, "kernel.users.set-roles")).satisfies(t -> assertThat(code(t)).isEqualTo("ACT-404"));
        assertThatThrownBy(() -> actions.dryRun(CAL, "kernel.users.set-roles", body("input", in("username", "x"))))
                .as("two sessions, two answers to one body").satisfies(t -> assertThat(code(t)).isEqualTo("ACT-404"));
        assertThat(actions.pins(ADA)).as("the admin edits no limit form: service actions only")
                .containsKeys("kernel.users.set-roles", "kernel.users.reset-password", "kernel.users.set-roles-many")
                .doesNotContainKey(GenUiActionsTest.EXPLAIN);
        Principal ria = new Principal("ria", List.of("risk-manager"));
        assertThat(actions.pins(ria)).as("a risk manager who edits the form holds the form action and no service action")
                .containsKey(GenUiActionsTest.EXPLAIN).noneSatisfy((id, pin) -> assertThat(id).startsWith("kernel."));
    }

    @Test
    void anUndeclaredNameIsRefusedNeverIgnored() {
        assertThatThrownBy(() -> actions.confirm(ADA, "kernel.users.set-roles", body("input", in("username", "eve", "roles", List.of("a"), "desk", "x"))))
                .satisfies(t -> assertThat(code(t)).isEqualTo("ACT-400")).hasMessageContaining("input.desk");
        assertThatThrownBy(() -> actions.confirm(ADA, "kernel.users.set-roles", body("entity", "eve", "input", in("username", "eve"))))
                .satisfies(t -> assertThat(code(t)).isEqualTo("ACT-400"));
    }

    @Test
    void typesLimitsAndTheServiceRulesComeBeforeAnyToken() {
        Map<String, Object> c = actions.confirm(ADA, "kernel.users.set-roles", body("input", in("username", "eve", "roles", List.of("a", "b", "c", "d"))));
        assertThat(c.get("ok")).isEqualTo(false);
        assertThat(c).doesNotContainKey("token");
        assertThat(String.valueOf(c.get("problems"))).contains("has at most 3 items");
        Map<String, Object> rule = actions.confirm(ADA, "kernel.users.set-roles", body("input", in("username", "root", "roles", List.of("a"))));
        assertThat(String.valueOf(rule.get("problems"))).contains("root is not changed here");
        assertThat(roles.applied).isEmpty();
    }

    @Test
    void nothingRunsWithoutTheConfirmationOfThatPersonForThatRequestOnce() {
        Map<String, Object> input = in("username", "eve", "roles", List.of("analyst"));
        direct();                                                                 // no approval: the change runs at the submit
        assertThatThrownBy(() -> actions.submit(ADA, "kernel.users.set-roles", body("input", input)))
                .satisfies(t -> assertThat(code(t)).isEqualTo("ACT-428"));
        String t = token(ADA, "kernel.users.set-roles", body("input", input));
        assertThatThrownBy(() -> actions.submit(BEA, "kernel.users.set-roles", body("input", input, "confirmation", t)))
                .as("another person's token").satisfies(x -> assertThat(code(x)).isEqualTo("ACT-410"));
        assertThatThrownBy(() -> actions.submit(ADA, "kernel.users.set-roles", body("input", in("username", "eve", "roles", List.of("admin")), "confirmation", t)))
                .as("a token for another request is used up").satisfies(x -> assertThat(code(x)).isEqualTo("ACT-410"));
        assertThat(roles.applied).isEmpty();
        Map<String, Object> done = run(ADA, "kernel.users.set-roles", input);
        assertThat(String.valueOf(done.get("answer"))).contains("sent");
        assertThat(roles.applied).containsExactly("ada:eve:[analyst]");
        String used = token(ADA, "kernel.users.set-roles", body("input", input));
        actions.submit(ADA, "kernel.users.set-roles", body("input", input, "confirmation", used));
        assertThatThrownBy(() -> actions.submit(ADA, "kernel.users.set-roles", body("input", input, "confirmation", used)))
                .as("a token runs once").satisfies(x -> assertThat(code(x)).isEqualTo("ACT-410"));
        String late = token(ADA, "kernel.users.set-roles", body("input", input));
        now.addAndGet(GenUiConfirmations.TTL_SECONDS * 1000L + 1);
        assertThatThrownBy(() -> actions.submit(ADA, "kernel.users.set-roles", body("input", input, "confirmation", late)))
                .satisfies(x -> assertThat(code(x)).isEqualTo("ACT-410")).hasMessageContaining("expired");
        assertThat(String.valueOf(events)).contains("verdict=done").doesNotContain("analyst]");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aRequestWaitsInTheChangeStoreAndOnlyAnotherApproverRunsIt() throws Exception {
        Map<String, Object> input = in("username", "eve", "roles", List.of("analyst"));
        Map<String, Object> sent = run(ADA, "kernel.users.set-roles", input);
        assertThat(String.valueOf(sent.get("changes"))).contains("awaiting");
        assertThat(roles.applied).as("nothing runs before the approval").isEmpty();
        String id = (String) ((List<Map<String, Object>>) sent.get("changes")).get(0).get("request");
        assertThat(countRows()).as("one entry of the existing change store, no other table").isEqualTo(1);
        Map<String, Object> again = run(ADA, "kernel.users.set-roles", input);
        assertThat(again.get("code")).as("one waiting request per action and subject").isEqualTo("ACT-409");
        assertThatThrownBy(() -> actions.decideRequest(ADA, id, "approve", "ok", true)).as("never the requester")
                .satisfies(t -> assertThat(code(t)).isEqualTo("ACT-412"));
        assertThatThrownBy(() -> actions.decideRequest(CAL, id, "approve", "ok", false)).as("an approver without the right")
                .satisfies(t -> assertThat(code(t)).isEqualTo("ACT-404"));
        GenUiActionRequests.Request r = actions.decideRequest(BEA, id, "approve", "fine", false);
        assertThat(r.state()).isEqualTo(ChangeRequests.APPROVED);
        assertThat(roles.applied).as("run as the requester").containsExactly("ada:eve:[analyst]");
        assertThatThrownBy(() -> actions.decideRequest(DOT, id, "approve", "late", false)).satisfies(t -> assertThat(code(t)).isEqualTo("ACT-409"));
    }

    @Test
    void aStaleRequestIsClosedNotRun() {
        Map<String, Object> sent = run(ADA, "kernel.users.set-roles", in("username", "eve", "roles", List.of("analyst")));
        @SuppressWarnings("unchecked")
        String id = (String) ((List<Map<String, Object>>) sent.get("changes")).get(0).get("request");
        people.put("ada", new Principal("ada", List.of("analyst")));            // the requester lost the admin role meanwhile
        assertThatThrownBy(() -> actions.decideRequest(BEA, id, "approve", "ok", false)).satisfies(t -> assertThat(code(t)).isEqualTo("ACT-409"));
        assertThat(roles.applied).isEmpty();
        assertThat(requests.get(id).orElseThrow().state()).isEqualTo(ChangeRequests.REJECTED);
    }

    @Test
    void aSecretAppearsNowhere() throws Exception {
        Map<String, Object> dry = actions.dryRun(ADA, "kernel.users.reset-password", body("input", in("username", "eve")));
        assertThat(dry).containsEntry("secret", "not-checked").containsEntry("ok", true);
        Map<String, Object> dryWith = actions.dryRun(ADA, "kernel.users.reset-password", body("input", in("username", "eve", "password", MARKER)));
        assertThat(dryWith.get("ok")).as("a dry run takes no secret").isEqualTo(false);
        Map<String, Object> input = in("username", "eve", "password", MARKER);
        Map<String, Object> c = actions.confirm(ADA, "kernel.users.reset-password", body("input", input));
        Map<String, Object> done = actions.submit(ADA, "kernel.users.reset-password", body("input", input, "confirmation", c.get("token")));
        assertThat(reset.applied).hasSize(1);
        assertThat(reset.seenSecrets).as("the handler alone sees it").contains(MARKER);
        String everything = JSON.writeValueAsString(List.of(dry, dryWith, c, done)) + events + dumpRequests();
        assertThat(everything).doesNotContain(MARKER);
    }

    @Test
    void badRecordsChangeNothingAndCodeGetsNoSecretOrRecords() {
        Map<String, Object> c = actions.confirm(ADA, "kernel.users.set-roles-many", body("input", in("changes",
                List.of(in("username", "eve", "roles", List.of("a")), in("roles", List.of("b"))))));
        assertThat(String.valueOf(c.get("problems"))).contains("changes[1].username");
        assertThat(many.applied).isEmpty();
        assertThat(actions.bridgeRefusal("kernel.users.set-roles-many")).isNotNull();
        assertThat(actions.bridgeRefusal("kernel.users.reset-password")).isNotNull();
        assertThat(actions.bridgeRefusal("kernel.users.set-roles")).as("a service write is confirmed on the page").contains("confirmed on the page");
        assertThat(actions.bridgeRefusal(GenUiActionsTest.EXPLAIN)).isNull();
        var contracts = actions.rachanaContracts();
        assertThat(contracts.get("kernel.users.set-roles")).isNotNull();
        assertThat(contracts.get("kernel.users.set-roles-many")).as("no 1.12 page calls a records action").isNull();
        assertThat(contracts.get("kernel.users.reset-password").input().get("password").type()).as("a page sends a secret as text; RGK-230 holds its source").isEqualTo("text");
        assertThat(actions.secretInputs()).containsOnlyKeys("kernel.users.reset-password");
    }

    private int countRows() throws Exception {
        try (Connection cn = ds.getConnection(); ResultSet r = cn.createStatement().executeQuery("SELECT COUNT(*) FROM drishti_edit_request")) {
            return r.next() ? r.getInt(1) : 0;
        }
    }

    private String dumpRequests() throws Exception {
        List<String> out = new ArrayList<>();
        try (Connection cn = ds.getConnection(); ResultSet r = cn.createStatement().executeQuery("SELECT body, reason FROM drishti_edit_request")) {
            while (r.next()) {
                out.add(r.getString(1) + "|" + r.getString(2));
            }
        }
        return String.join("\n", out);
    }

    @Test
    void anotherModuleCannotRepublishAKernelHandler() {
        declared.add(new GenUiActions.Declared("shop", contract("""
                {id: shop.promote, title: Promote, handler: identity.users.set-roles, requires: [admin], confirm: Promote, approval: none,
                 approve-requires: [viewer], input: {username: {type: text, required: true}, roles: {type: list, required: true}}}""")));
        assertThat(actions.describe(ADA)).noneMatch(m -> "shop.promote".equals(m.get("id")));
        assertThatThrownBy(() -> actions.confirm(ADA, "shop.promote", body("input", in("username", "eve", "roles", List.of("admin")))))
                .satisfies(t -> assertThat(code(t)).isEqualTo("ACT-404"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void nobodyTheRequestChangesMayApproveIt() {
        Map<String, Object> sent = run(ADA, "kernel.users.set-roles", in("username", "bea", "roles", List.of("admin", "viewer")));
        String id = (String) ((List<Map<String, Object>>) sent.get("changes")).get(0).get("request");
        assertThatThrownBy(() -> actions.decideRequest(BEA, id, "approve", "me", false)).satisfies(t -> assertThat(code(t)).isEqualTo("ACT-412"));
        assertThat(roles.applied).isEmpty();
        assertThat(String.valueOf(events)).contains("genui.action.subject-approval-refused");
        assertThat(actions.decideRequest(DOT, id, "approve", "ok", false).state()).isEqualTo(ChangeRequests.APPROVED);
    }

    @Test
    void oneWaitingAccessRequestPerUserAcrossActions() {
        run(ADA, "kernel.users.set-roles", in("username", "eve", "roles", List.of("analyst")));
        Map<String, Object> again = run(BEA, "kernel.users.set-roles", in("username", "eve", "roles", List.of("viewer")));
        assertThat(again.get("code")).isEqualTo("ACT-409");
        assertThat(String.valueOf(again.get("answer"))).contains("eve");
    }

    @Test
    void aFailureAtApplyIsAuditedAndAnsweredHonestly() {
        direct();
        roles.explode = true;
        Map<String, Object> out = run(ADA, "kernel.users.set-roles", in("username", "eve", "roles", List.of("analyst")));
        assertThat(out.get("code")).isEqualTo("ACT-422");
        assertThat(String.valueOf(out.get("answer"))).contains("the service failed");
        assertThat(String.valueOf(events)).contains("verdict=failed").doesNotContain("store down");
    }

    @Test
    @SuppressWarnings("unchecked")
    void approvedButNotAppliedKeepsTheTruthOnTheRequest() {
        Map<String, Object> sent = run(ADA, "kernel.users.set-roles", in("username", "eve", "roles", List.of("analyst")));
        String id = (String) ((List<Map<String, Object>>) sent.get("changes")).get(0).get("request");
        roles.refuseAtApply = true;
        assertThatThrownBy(() -> actions.decideRequest(BEA, id, "approve", "ok", false)).satisfies(t -> assertThat(code(t)).isEqualTo("ACT-409"))
                .hasMessageContaining("the user changed meanwhile");
        GenUiActionRequests.Request r = requests.get(id).orElseThrow();
        assertThat(r.state()).isEqualTo(ChangeRequests.APPROVED);
        assertThat(r.stateReason()).startsWith("approved, not applied: the user changed meanwhile");
        assertThat(String.valueOf(events)).contains("refused at apply");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aBatchKeepsEveryUserAsASubject() {
        Map<String, Object> batch = in("changes", List.of(in("username", "bea", "roles", List.of("viewer")), in("username", "eve", "roles", List.of("viewer"))));
        Map<String, Object> sent = run(ADA, "kernel.users.set-roles-many", batch);
        String id = (String) ((List<Map<String, Object>>) sent.get("changes")).get(0).get("request");
        assertThat(requests.get(id).orElseThrow().subjects()).containsExactly("bea", "eve");
        assertThatThrownBy(() -> actions.decideRequest(BEA, id, "approve", "me", false)).as("a user in the batch cannot approve it")
                .satisfies(t -> assertThat(code(t)).isEqualTo("ACT-412"));
        Map<String, Object> single = run(DOT, "kernel.users.set-roles", in("username", "eve", "roles", List.of("analyst")));
        assertThat(single.get("code")).as("one waiting access request per user, the batch's users included").isEqualTo("ACT-409");
        assertThat(many.applied).isEmpty();
        assertThat(actions.decideRequest(DOT, id, "approve", "ok", false).state()).isEqualTo(ChangeRequests.APPROVED);
        assertThat(many.applied).hasSize(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void twoHundredSubjectsRoundTripThroughTheStore() {
        List<Map<String, Object>> changes = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            changes.add(in("username", String.format("u%03d", i), "roles", List.of("viewer")));
        }
        Map<String, Object> sent = run(ADA, "kernel.users.set-roles-many", in("changes", changes));
        String id = (String) ((List<Map<String, Object>>) sent.get("changes")).get(0).get("request");
        List<String> kept = new GenUiActionRequests(new ChangeRequests(ds)).get(id).orElseThrow().subjects();   // re-read from the database
        assertThat(kept).hasSize(200).startsWith("u000").endsWith("u199");
        assertThatThrownBy(() -> actions.decideRequest(new Principal("U199", List.of("admin")), id, "approve", "me", false))
                .as("the 200th user may not approve it, whatever the case of the name").satisfies(t -> assertThat(code(t)).isEqualTo("ACT-412"));
        assertThat(many.applied).isEmpty();
    }
}

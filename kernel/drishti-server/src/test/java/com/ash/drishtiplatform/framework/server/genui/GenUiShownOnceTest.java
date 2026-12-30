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

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.edit.ChangeRequests;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * A value shown once (a new API token's text, {@code ActionHandler.Outcome.shownOnce}) through the one action pipeline: declared by the
 * contract ({@code once:}) and said by {@code describe}; the person who confirmed gets it once as {@code once: {label, value}}, beside the answer;
 * it is in no form answer, change, confirmation, dry run, audit event, log line or approvals row (marker test); a used confirmation answers
 * {@code ACT-410} and makes nothing; a handler that raises the approval refuses before it runs ({@code ACT-503}); a value the contract does not
 * declare is dropped and said ({@code once-dropped}); a code panel never calls it.
 */
@Tag("kernel")
class GenUiShownOnceTest {

    static final String MARKER = "drk_MARKER0000_once-only-text";
    static final Principal CAL = new Principal("cal", List.of("analyst"));
    static final ObjectMapper JSON = new ObjectMapper();

    static final ActionContract ISSUE = GenUiServiceActionsTest.contract("""
            {id: kernel.tokens.issue, title: Make a token, handler: kernel.tokens.issue, requires: [], confirm: Make a token, once: "The token's text",
             input: {name: {type: text, required: true, max-length: 100}}}""");
    static final ActionContract UNDECLARED = GenUiServiceActionsTest.contract("""
            {id: kernel.tokens.other, title: Another, handler: kernel.tokens.other, requires: [], confirm: Do it,
             input: {name: {type: text, required: true, max-length: 100}}}""");

    /** A handler that makes a token: its words name it, its text is shown once; how many it made; an approval it may raise. */
    static final class Issuing implements ActionHandler {
        final String id;
        final AtomicInteger made = new AtomicInteger();
        int approval = -1;

        Issuing(String id) {
            this.id = id;
        }

        @Override public String id() { return id; }

        @Override public String owner() { return "core"; }

        @Override public List<Problem> check(Principal who, Input in) { return List.of(); }

        @Override public String summary(Principal who, Input in) { return "Make the token " + in.text("name"); }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            made.incrementAndGet();
            return Outcome.shownOnce("Made the token " + in.text("name"), MARKER);
        }

        @Override
        public int approval(int declared) {
            return approval < 0 ? declared : approval;
        }
    }

    @TempDir
    Path dir;
    HikariDataSource ds;
    GenUiActions actions;
    final Issuing issuing = new Issuing("kernel.tokens.issue");
    final Issuing other = new Issuing("kernel.tokens.other");
    final List<AccessLog.Event> events = new CopyOnWriteArrayList<>();
    final ListAppender<ILoggingEvent> log = new ListAppender<>();

    @BeforeEach
    void open() {
        HikariConfig c = new HikariConfig();
        c.setPoolName("genui-once-test");
        c.setJdbcUrl("jdbc:sqlite:" + dir.resolve("drishti.db"));
        c.setMaximumPoolSize(2);
        ds = new HikariDataSource(c);
        ResourceDatabasePopulator p = new ResourceDatabasePopulator(new ClassPathResource("db/schema-sqlite.sql"));
        p.setSqlScriptEncoding("UTF-8");
        p.execute(ds);
        GenUiAudit audit = new GenUiAudit(events::add, events::add, () -> Instant.EPOCH);
        Map<String, ActionHandler> handlers = Map.of(issuing.id(), issuing, other.id(), other);
        GenUiServiceActions services = new GenUiServiceActions(id -> Optional.ofNullable(handlers.get(id)), (who, module) -> true,
                new GenUiActionRequests(new ChangeRequests(ds)), new GenUiConfirmations(new AtomicLong(1_000_000)::get), audit, Map.of("cal", CAL)::get);
        GenUiActionsTest.Fake fake = new GenUiActionsTest.Fake();
        actions = new GenUiActions(() -> List.of(new GenUiActions.Declared("core", ISSUE), new GenUiActions.Declared("core", UNDECLARED)), fake, fake, audit,
                () -> LocalDate.of(2026, 12, 30));
        actions.services(services);
        log.start();
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).addAppender(log);
    }

    @AfterEach
    void close() {
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).detachAppender(log);
        ds.close();
    }

    private Map<String, Object> confirm(String id) {
        return actions.confirm(CAL, id, GenUiServiceActionsTest.body("input", GenUiServiceActionsTest.in("name", "Risk notebook")));
    }

    private Map<String, Object> submit(String id, Object token) {
        return actions.submit(CAL, id, GenUiServiceActionsTest.body("input", GenUiServiceActionsTest.in("name", "Risk notebook"), "confirmation", token));
    }

    private String everywhereElse() throws Exception {
        StringBuilder all = new StringBuilder(events.toString());
        log.list.forEach(e -> all.append(e.getFormattedMessage()).append('\n'));
        try (Connection cn = ds.getConnection(); ResultSet r = cn.createStatement().executeQuery("SELECT * FROM drishti_edit_request")) {
            int n = r.getMetaData().getColumnCount();
            while (r.next()) {
                for (int i = 1; i <= n; i++) {
                    all.append(r.getString(i)).append(' ');
                }
            }
        }
        return all.toString();
    }

    @Test
    void theTokenTextIsShownOnceToThePersonAndNowhereElse() throws Exception {
        assertThat(actions.describe(CAL, "kernel.tokens.issue")).containsEntry("once", true);
        assertThat(actions.describe(CAL, "kernel.tokens.other")).doesNotContainKey("once");
        Map<String, Object> dry = actions.dryRun(CAL, "kernel.tokens.issue", GenUiServiceActionsTest.body("input", GenUiServiceActionsTest.in("name", "n")));
        assertThat(issuing.made).as("a dry run makes nothing").hasValue(0);
        Map<String, Object> c = confirm("kernel.tokens.issue");
        assertThat(c.get("ok")).isEqualTo(true);
        Map<String, Object> done = submit("kernel.tokens.issue", c.get("token"));
        assertThat(done.get("once")).isEqualTo(Map.of("label", "The token's text", "value", MARKER));
        assertThat(JSON.writeValueAsString(done.get("answer")) + JSON.writeValueAsString(done.get("changes"))).doesNotContain("MARKER");
        assertThat(JSON.writeValueAsString(List.of(c, dry)) + everywhereElse()).doesNotContain("MARKER");
        assertThat(events.toString()).contains("shown-once");
        assertThat(issuing.made).hasValue(1);

        assertThatThrownBy(() -> submit("kernel.tokens.issue", c.get("token"))).as("a used confirmation makes nothing and shows nothing")
                .isInstanceOfSatisfying(GenUiException.class, e -> assertThat(e.code()).isEqualTo("ACT-410"));
        assertThat(issuing.made).hasValue(1);
        assertThat(actions.bridgeRefusal("kernel.tokens.issue")).as("a code panel never calls it").contains("confirmed on the page");
    }

    @Test
    void aRaisedApprovalRefusesBeforeTheHandlerRuns() {
        issuing.approval = 1;
        assertThatThrownBy(() -> confirm("kernel.tokens.issue")).isInstanceOfSatisfying(GenUiException.class, e -> assertThat(e.code()).isEqualTo("ACT-503"));
        assertThatThrownBy(() -> submit("kernel.tokens.issue", "t")).isInstanceOfSatisfying(GenUiException.class, e -> assertThat(e.code()).isEqualTo("ACT-503"));
        assertThat(issuing.made).hasValue(0);
    }

    @Test
    void aValueTheContractDoesNotDeclareIsDroppedAndSaid() throws Exception {
        Map<String, Object> c = confirm("kernel.tokens.other");
        Map<String, Object> done = submit("kernel.tokens.other", c.get("token"));
        assertThat(done).doesNotContainKey("once");
        assertThat(events.toString()).contains("once-dropped").doesNotContain("shown-once");
        List<String> lines = new ArrayList<>();
        log.list.forEach(e -> lines.add(e.getFormattedMessage()));
        assertThat(lines).anyMatch(l -> l.contains("kernel.tokens.other") && l.contains("dropped"));
        assertThat(JSON.writeValueAsString(done) + everywhereElse()).doesNotContain("MARKER");
    }
}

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

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.edit.ChangeRequests;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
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
 * A value shown once (a new API token's text, {@code ActionHandler.Outcome.shownOnce}) through the one action pipeline: the person who confirmed
 * gets it once as {@code once}, beside the answer; it is in no form answer, change, confirmation or audit event (marker test, invariant 15).
 */
@Tag("kernel")
class GenUiShownOnceTest {

    static final String MARKER = "drk_MARKER0000_once-only-text";
    static final Principal CAL = new Principal("cal", List.of("analyst"));
    static final ObjectMapper JSON = new ObjectMapper();

    static final ActionContract ISSUE = GenUiServiceActionsTest.contract("""
            {id: kernel.tokens.issue, title: Make a token, handler: kernel.tokens.issue, requires: [], confirm: Make a token,
             input: {name: {type: text, required: true, max-length: 100}}}""");

    /** A handler that makes a token: its words name it, its text is shown once. */
    static final class Issuing implements ActionHandler {
        @Override public String id() { return "kernel.tokens.issue"; }

        @Override public String owner() { return "core"; }

        @Override public List<Problem> check(Principal who, Input in) { return List.of(); }

        @Override public String summary(Principal who, Input in) { return "Make the token " + in.text("name"); }

        @Override public Outcome apply(Principal who, Input in, Run run) { return Outcome.shownOnce("Made the token " + in.text("name"), MARKER); }
    }

    @TempDir
    Path dir;
    HikariDataSource ds;
    GenUiActions actions;
    final List<AccessLog.Event> events = new CopyOnWriteArrayList<>();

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
        ActionHandler h = new Issuing();
        GenUiServiceActions services = new GenUiServiceActions(id -> Optional.ofNullable(h.id().equals(id) ? h : null), (who, module) -> true,
                new GenUiActionRequests(new ChangeRequests(ds)), new GenUiConfirmations(new AtomicLong(1_000_000)::get), audit, Map.of("cal", CAL)::get);
        GenUiActionsTest.Fake fake = new GenUiActionsTest.Fake();
        actions = new GenUiActions(() -> List.of(new GenUiActions.Declared("core", ISSUE)), fake, fake, audit, () -> LocalDate.of(2026, 12, 30));
        actions.services(services);
    }

    @AfterEach
    void close() {
        ds.close();
    }

    @Test
    void theTokenTextIsShownOnceToThePersonAndNowhereElse() throws Exception {
        var input = GenUiServiceActionsTest.in("name", "Risk notebook");
        Map<String, Object> c = actions.confirm(CAL, "kernel.tokens.issue", GenUiServiceActionsTest.body("input", input));
        assertThat(c.get("ok")).isEqualTo(true);
        Map<String, Object> done = actions.submit(CAL, "kernel.tokens.issue", GenUiServiceActionsTest.body("input", input, "confirmation", c.get("token")));
        assertThat(done.get("once")).isEqualTo(MARKER);
        assertThat(JSON.writeValueAsString(done.get("answer")) + JSON.writeValueAsString(done.get("changes"))).doesNotContain("MARKER");
        assertThat(JSON.writeValueAsString(c) + events).doesNotContain("MARKER");
        assertThat(events.toString()).contains("shown-once");
    }
}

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
package com.ash.drishtiplatform.framework.server.quality;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.quality.Quality;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.api.kernel.services.Kernel;
import com.ash.drishtiplatform.framework.engine.source.RowPredicate;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.collab.InboxHub;
import com.ash.drishtiplatform.framework.server.collab.InboxService;
import com.ash.drishtiplatform.framework.server.issues.Issue;
import com.ash.drishtiplatform.framework.server.issues.IssueService;
import com.ash.drishtiplatform.framework.server.issues.IssueStore;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * Data quality end to end over the identity tables, with a mocked access model: a failed hold rule holds the date and an official
 * publish is refused in words; a passing reload lifts it; releasing needs the power (and four eyes when on); and the access rules: a
 * person who may not open the kind sees no issue, a row-ruled or limited reader never sees a sample key, a masked column's figure never
 * shows, and notices carry no key.
 */
class QualityAccessTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 24);
    private static final Principal OPS = new Principal("ops", List.of("ops"));
    private static final Principal OPS2 = new Principal("ops2", List.of("ops"));
    private static final Principal DESK = new Principal("desk", List.of("desk"));
    private static final Principal STRANGER = new Principal("stranger", List.of("none"));

    @TempDir
    Path dir;
    HikariDataSource ds;
    QualityEngineTest.Rows rows;
    Entitlements ent;
    AuditLog audit;
    InboxService inbox;
    IssueService issues;
    QualityStore store;
    final List<String> told = new ArrayList<>();

    @BeforeEach
    void open() throws Exception {
        HikariConfig c = new HikariConfig();
        c.setJdbcUrl("jdbc:sqlite:" + dir.resolve("drishti.db"));
        c.addDataSourceProperty("busy_timeout", "10000");
        c.setMaximumPoolSize(4);
        ds = new HikariDataSource(c);
        ResourceDatabasePopulator p = new ResourceDatabasePopulator(new ClassPathResource("db/schema-sqlite.sql"));
        p.execute(ds);
        Path pack = Files.createDirectories(dir.resolve("pack/contracts"));
        Files.writeString(pack.resolve("trade.contract.yaml"), """
                kind: trade
                validation:
                  - { rule: unique, key: [TRADE_ID], on-fail: hold }
                  - { rule: required, fields: [CPTY] }
                  - { rule: range, field: NOTIONAL, min: 0 }
                """);
        rows = new QualityEngineTest.Rows();
        ent = mock(Entitlements.class);
        when(ent.mayOpen(any(), eq("trade"))).thenAnswer(a -> !"stranger".equals(((Principal) a.getArgument(0)).user()));
        when(ent.holds(any(), anyString())).thenAnswer(a -> ((Principal) a.getArgument(0)).user().startsWith("ops"));
        org.mockito.Mockito.doAnswer(a -> {
            if ("stranger".equals(((Principal) a.getArgument(0)).user())) {
                throw new DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.ENTITY_NOT_FOUND, "no kind trade");
            }
            return null;
        }).when(ent).requireOpen(any(), anyString());
        audit = mock(AuditLog.class);
        inbox = mock(InboxService.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-24T20:00:00Z"), ZoneOffset.UTC);
        issues = new IssueService(new IssueStore(ds), ent, audit, inbox, mock(InboxHub.class), clock, 1, 5);
        store = new QualityStore(ds);
        rowsBad();
    }

    @AfterEach
    void close() {
        ds.close();
    }

    private QualityService service(boolean fourEyes) {
        PackRegistry packs = mock(PackRegistry.class);
        when(packs.packs()).thenReturn(List.of(new Pack("banking", "1", "Banking", "", dir.resolve("pack"), Map.of("kinds", List.of("trade")))));
        QualityService q = new QualityService(store, rows, packs, new QualityOverrides(dir.resolve("quality")), issues, audit, ent,
                new QualityService.Settings(true, 1, Duration.ofSeconds(30), 1_000_000, 200, 400, true, fourEyes, 1_000_000),
                Clock.systemUTC());
        q.notices((job, words) -> told.add(words));
        return q;
    }

    private void rowsBad() {
        rows.byKind.clear();
        rows.add("trade", Map.of("TRADE_ID", "SECRET-1", "CPTY", "C1", "NOTIONAL", 10.0))
                .add("trade", Map.of("TRADE_ID", "SECRET-1", "CPTY", "C2", "NOTIONAL", 20.0))
                .add("trade", Map.of("TRADE_ID", "SECRET-3", "NOTIONAL", -4.0));
    }

    private void rowsGood() {
        rows.byKind.clear();
        rows.add("trade", Map.of("TRADE_ID", "SECRET-1", "CPTY", "C1", "NOTIONAL", 10.0))
                .add("trade", Map.of("TRADE_ID", "SECRET-2", "CPTY", "C2", "NOTIONAL", 20.0));
    }

    @Test
    void aFailedHoldRuleHoldsTheDateAndRefusesAnOfficialPublishUntilAPassingReload() throws Exception {
        QualityService q = service(false);
        q.runNow("trade", D, "L1", 3L, "loader");
        assertThat(q.state("trade", D)).isEqualTo(Quality.State.HELD);
        assertThatThrownBy(() -> q.requirePublishable(List.of("market_data", "trade"), D)).isInstanceOf(Kernel.Refused.class)
                .hasMessageContaining("trade 2026-12-24 is under a data hold").hasMessageContaining("quality:release");
        verify(audit).record(eq("system"), eq("data-hold-refused-publish"), eq("trade 2026-12-24"), anyString());
        q.requirePublishable(List.of("trade"), D.minusDays(1));                   // another date is not held
        assertThat(told).anyMatch(w -> w.contains("is held"));

        rowsGood();
        q.runNow("trade", D, "L2", 2L, "loader");
        assertThat(q.state("trade", D)).isEqualTo(Quality.State.PASSED);
        q.requirePublishable(List.of("trade"), D);
        assertThat(told).anyMatch(w -> w.contains("is released"));
        assertThat(issues.list(OPS, null, "trade", false, 50)).allMatch(i -> Issue.RESOLVED.equals(i.state()));
    }

    @Test
    void aWarnRuleNeverHolds() throws Exception {
        Files.writeString(dir.resolve("pack/contracts/trade.contract.yaml"), """
                validation:
                  - { rule: required, fields: [CPTY] }
                """);
        QualityService q = service(false);
        q.runNow("trade", D, "L1", null, "loader");
        assertThat(q.state("trade", D)).isEqualTo(Quality.State.WARNED);
        q.requirePublishable(List.of("trade"), D);
    }

    @Test
    void releasingNeedsThePowerAReasonAndFourEyesWhenOn() throws Exception {
        QualityService q = service(true);
        QualityStore.Hold h = q.place(OPS, "trade", D, "the feed looks short");
        assertThatThrownBy(() -> q.release(DESK, h.id(), "fine")).isInstanceOf(DrishtiException.class).hasMessageContaining("quality:release");
        assertThatThrownBy(() -> q.release(OPS2, h.id(), " ")).hasMessageContaining("say why");
        assertThatThrownBy(() -> q.release(OPS, h.id(), "fine")).hasMessageContaining("four-eyes");
        QualityStore.Hold asked = q.release(OPS2, h.id(), "checked with the desk");
        assertThat(asked.state()).isEqualTo(QualityStore.Hold.RELEASING);
        assertThat(q.state("trade", D)).isEqualTo(Quality.State.HELD);           // still held until approved
        QualityApprovals approvals = new QualityApprovals(q, ent);
        assertThat(approvals.items(OPS, 10)).singleElement().satisfies(i -> assertThat(i.mayDecide()).isFalse());   // the placer may not decide
        assertThatThrownBy(() -> approvals.decide(h.id(), "approve", null, Map.of(), OPS2)).hasMessageContaining("four-eyes");
        Principal third = new Principal("ops3", List.of("ops"));
        approvals.decide(h.id(), "approve", null, Map.of(), third);
        assertThat(q.state("trade", D)).isEqualTo(Quality.State.NOT_CHECKED);
    }

    @Test
    void aPersonWhoMayNotOpenTheKindSeesNoIssueNoHoldAndNoState() throws Exception {
        QualityService q = service(false);
        q.runNow("trade", D, "L1", 3L, "loader");
        assertThat(issues.list(OPS, null, null, false, 50)).isNotEmpty();
        assertThat(issues.list(STRANGER, null, null, false, 50)).isEmpty();
        String id = issues.list(OPS, null, null, false, 50).get(0).id();
        assertThatThrownBy(() -> issues.visible(STRANGER, id)).isInstanceOf(DrishtiException.class);
        assertThat(q.holds(STRANGER, null, null, true)).isEmpty();
        QualityController api = new QualityController(q, ent);
        assertThatThrownBy(() -> api.state(STRANGER, "trade", D.toString())).isInstanceOf(DrishtiException.class);
    }

    @Test
    void aRowRuledOrLimitedReaderNeverSeesASampleKey() throws Exception {
        QualityService q = service(false);
        q.runNow("trade", D, "L1", 3L, "loader");
        when(ent.rowRule(eq(DESK), eq("trade"))).thenReturn(Optional.of(mock(RowPredicate.class)));
        QualityController api = new QualityController(q, ent);
        String asOps = String.valueOf(api.results(OPS, "trade", D.toString(), null, null, null, 50));
        String asDesk = String.valueOf(api.results(DESK, "trade", D.toString(), null, null, null, 50));
        assertThat(asOps).contains("SECRET-1");
        assertThat(asDesk).doesNotContain("SECRET").contains("some may be outside your access");
        for (Issue i : issues.list(DESK, null, "trade", false, 50)) {
            when(ent.limited(eq(DESK), eq("trade"))).thenReturn(true);
            assertThat(String.valueOf(issues.view(DESK, i))).doesNotContain("SECRET");
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void aMaskedColumnsFigureNeverShows() throws Exception {
        QualityService q = service(false);
        q.runNow("trade", D, "L1", 3L, "loader");
        when(ent.masked(eq(DESK), eq("NOTIONAL"))).thenReturn(true);
        List<Map<String, Object>> rs = (List<Map<String, Object>>) new QualityController(q, ent)
                .results(DESK, "trade", D.toString(), null, null, null, 50).get("results");
        Map<String, Object> range = rs.stream().filter(r -> "range:NOTIONAL".equals(r.get("rule"))).findFirst().orElseThrow();
        assertThat(range.get("value")).isNull();
        assertThat(range.get("limit")).isNull();
        assertThat(String.valueOf(range.get("words"))).contains("masked").doesNotContain("0.0");
        assertThat((List<?>) range.get("sampleKeys")).isEmpty();
    }

    @Test
    void noticesCarryNoKeyAndNoValue() throws Exception {
        Files.createDirectories(dir.resolve("quality/config"));
        Files.writeString(dir.resolve("quality/config/banking.yaml"), "kinds:\n  trade:\n    owner: raj\n");
        QualityService q = service(false);
        q.runNow("trade", D, "L1", 3L, "loader");
        ArgumentCaptor<com.ash.drishtiplatform.framework.identity.collab.Notice> sent = ArgumentCaptor.forClass(com.ash.drishtiplatform.framework.identity.collab.Notice.class);
        verify(inbox, org.mockito.Mockito.atLeastOnce()).add(sent.capture());
        assertThat(sent.getAllValues()).allSatisfy(n -> assertThat(String.valueOf(n)).doesNotContain("SECRET").doesNotContain("-4.0"));
        assertThat(told).allSatisfy(w -> assertThat(w).doesNotContain("SECRET"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void theMarkOfAHeldDateNamesTheHoldAndTheColumnsButNoKey() throws Exception {
        QualityService q = service(false);
        assertThat(q.marks("trade", D)).isNull();                                  // not checked: nothing to say
        q.runNow("trade", D, "L1", 3L, "loader");
        Map<String, Object> m = q.marks("trade", D);
        assertThat(m).containsEntry("held", true).containsEntry("state", "held");
        assertThat((List<Object>) m.get("columns")).contains("TRADE_ID", "CPTY", "NOTIONAL");
        assertThat((List<?>) m.get("holds")).hasSize(1);
        assertThat(String.valueOf(m)).doesNotContain("SECRET").doesNotContain("-4.0");
        Map<String, Object> marks = new java.util.HashMap<>(Map.of("asOf", D.toString()));
        com.ash.drishtiplatform.framework.server.data.QualityStamp.install(q::marks);
        try {
            com.ash.drishtiplatform.framework.server.data.QualityStamp.stamp(marks, "trade");
            assertThat(marks).containsKey("quality");
        } finally {
            com.ash.drishtiplatform.framework.server.data.QualityStamp.install(null);
        }
    }

    @Test
    void anEnginesFindingIsKeptAndAHoldFindingHolds() {
        QualityService q = service(false);
        q.report(new com.ash.drishtiplatform.api.kernel.quality.Finding("trade", D, "intake", "hold", 100, 3, "3 of 100 rows refused", List.of("SECRET-9")));
        assertThat(q.state("trade", D)).isEqualTo(Quality.State.HELD);
        assertThat(q.latest("trade", D)).extracting(s -> s.result().rule()).containsExactly("engine:intake");
        assertThat(issues.list(OPS, null, "trade", false, 50)).extracting(Issue::rule).containsExactly("engine:intake");
    }
}

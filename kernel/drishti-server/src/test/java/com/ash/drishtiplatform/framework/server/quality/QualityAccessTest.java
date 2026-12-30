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
import org.junit.jupiter.api.Tag;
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
@Tag("kernel")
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
    int opened;

    @BeforeEach
    void open() throws Exception {
        HikariConfig c = new HikariConfig();
        c.setJdbcUrl("jdbc:sqlite:" + dir.resolve("drishti-" + (++opened) + ".db"));       // a fresh database each time (a test opens twice)
        told.clear();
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
        when(ent.limitedReader(any(), anyString())).thenCallRealMethod();      // the one rule of a limited reader, over the stubs below
        org.mockito.Mockito.doCallRealMethod().when(ent).nodeLimits(any());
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
        when(packs.packs()).thenReturn(List.of(new Pack("sample", "1", "Sample", "", dir.resolve("pack"), Map.of("kinds", List.of("trade")))));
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
        assertThat(asDesk).doesNotContain("SECRET").contains("no count is shown");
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
        Files.writeString(dir.resolve("quality/config/sample.yaml"), "kinds:\n  trade:\n    owner: raj\n");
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
        q.stampMarks();
        try {
            com.ash.drishtiplatform.framework.server.data.QualityStamp.stamp(marks, "trade");
            assertThat(marks).containsKey("quality");
        } finally {
            q.close();                                                   // takes its marks out of the static stamp: a closed context leaves nothing there
        }
        Map<String, Object> after = new java.util.HashMap<>(Map.of("asOf", D.toString()));
        com.ash.drishtiplatform.framework.server.data.QualityStamp.stamp(after, "trade");
        assertThat(after).doesNotContainKey("quality");
    }

    @Test
    void anEnginesFindingIsKeptAndAHoldFindingHolds() {
        QualityService q = service(false);
        q.report(new com.ash.drishtiplatform.api.kernel.quality.Finding("trade", D, "intake", "hold", 100, 3, "3 of 100 rows refused", List.of("SECRET-9")));
        assertThat(q.state("trade", D)).isEqualTo(Quality.State.HELD);
        assertThat(q.latest("trade", D)).extracting(s -> s.result().rule()).containsExactly("engine:intake");
        assertThat(issues.list(OPS, null, "trade", false, 50)).extracting(Issue::rule).containsExactly("engine:intake");
        assertThat(q.holds(OPS, "trade", D, true)).singleElement().satisfies(h -> assertThat(QualityService.hold(h).get("reason"))
                .isEqualTo("the rule engine:intake failed"));                     // the finding's words ("3 of 100 rows") stay out
        assertThat(told).allSatisfy(w -> assertThat(noDate(w)).doesNotContainPattern("[0-9]"));
    }

    // ---- G1 Q1-Q3: no count, figure or key moves for a limited reader when only what they may not see changes ----------------------

    private static final Principal MASKER = new Principal("masker", List.of("masker"));
    /** What changes from run to run whatever the data (ids, times, the load): left out before two answers are compared. */
    private static final java.util.Set<String> VOLATILE = java.util.Set.of("runId", "at", "id", "lastRun", "openedAt", "updatedAt", "placedAt",
            "runAt", "thread", "loadId", "releasedAt", "links");

    /** Every way a reader learns of the kind and date, by way: results, issues, the mark, the holds and the state. */
    private Map<String, String> seen(QualityService q, Principal p) {
        QualityController api = new QualityController(q, ent);
        Map<String, String> m = new java.util.LinkedHashMap<>();
        m.put("results", String.valueOf(scrub(api.results(p, "trade", D.toString(), null, null, null, 50))));
        m.put("issues", String.valueOf(scrub(issues.list(p, null, "trade", false, 50).stream()
                .sorted(java.util.Comparator.comparing(Issue::rule)).map(i -> issues.view(p, i)).toList())));
        m.put("mark", String.valueOf(scrub(q.marks("trade", D))));
        m.put("holds", String.valueOf(scrub(api.holds(p, "trade", D.toString(), true))));
        m.put("state", String.valueOf(scrub(api.state(p, "trade", D.toString()))));
        return m;
    }

    @SuppressWarnings("unchecked")
    private static Object scrub(Object o) {
        if (o instanceof Map<?, ?> map) {
            Map<String, Object> out = new java.util.TreeMap<>();
            map.forEach((k, v) -> {
                if (!VOLATILE.contains(String.valueOf(k))) {
                    out.put(String.valueOf(k), scrub(v));
                }
            });
            return out;
        }
        if (o instanceof List<?> l) {
            return l.stream().map(QualityAccessTest::scrub).toList();
        }
        return o;
    }

    private static String noDate(String s) {
        return s.replace(D.toString(), "");
    }

    /** Row-ruled reader DESK (limited on trade); masked reader MASKER (NOTIONAL masked, every row); OPS sees every row and column. */
    private void readers() {
        when(ent.rowRule(eq(DESK), eq("trade"))).thenReturn(Optional.of(mock(RowPredicate.class)));
        when(ent.limited(eq(DESK), eq("trade"))).thenReturn(true);
        when(ent.masked(eq(MASKER), eq("NOTIONAL"))).thenReturn(true);
    }

    /** Rows outside DESK's rule (desk C1): another duplicate pair, a row with no counterparty and a negative notional, of other desks. */
    private void rowsMoreOutsideTheDesk() {
        rowsBad();
        rows.add("trade", Map.of("TRADE_ID", "OTHER-7", "CPTY", "C9", "NOTIONAL", 70.0))
                .add("trade", Map.of("TRADE_ID", "OTHER-7", "CPTY", "C9", "NOTIONAL", 71.0))
                .add("trade", Map.of("TRADE_ID", "OTHER-8", "NOTIONAL", -900.0));
    }

    /** The same rows and keys, only the masked column's figures changed (a third negative notional, other magnitudes). */
    private void rowsOtherNotionals() {
        rows.byKind.clear();
        rows.add("trade", Map.of("TRADE_ID", "SECRET-1", "CPTY", "C1", "NOTIONAL", -1000.0))
                .add("trade", Map.of("TRADE_ID", "SECRET-1", "CPTY", "C2", "NOTIONAL", 25.0))
                .add("trade", Map.of("TRADE_ID", "SECRET-3", "NOTIONAL", -40000.0));
    }

    /** Two runs of the date, the second after {@code change}: what each reader saw before and after, by way. */
    private Map<Principal, List<Map<String, String>>> twoRuns(Runnable change, long announcedAfter) throws Exception {
        readers();
        QualityService q = service(false);
        q.runNow("trade", D, "L1", 3L, "loader");
        Map<Principal, List<Map<String, String>>> out = new java.util.HashMap<>();
        for (Principal p : List.of(OPS, DESK, MASKER)) {
            out.put(p, new ArrayList<>(List.of(seen(q, p))));
        }
        change.run();
        q.runNow("trade", D, "L1", announcedAfter, "loader");
        for (Principal p : List.of(OPS, DESK, MASKER)) {
            out.get(p).add(seen(q, p));
        }
        return out;
    }

    @Test
    void resultsOfALimitedReaderDoNotMoveWithWhatTheyMayNotSee() throws Exception {
        Map<Principal, List<Map<String, String>>> rowsMoved = twoRuns(this::rowsMoreOutsideTheDesk, 6L);
        assertThat(rowsMoved.get(DESK).get(1).get("results")).isEqualTo(rowsMoved.get(DESK).get(0).get("results"))
                .doesNotContainPattern("checked=[0-9]").doesNotContainPattern("failing=[0-9]").doesNotContain("SECRET").contains("countsHidden=true");
        assertThat(rowsMoved.get(OPS).get(1).get("results")).isNotEqualTo(rowsMoved.get(OPS).get(0).get("results"))   // the test sees a move
                .contains("SECRET-1").contains("countsHidden=false");
        ds.close();
        open();
        Map<Principal, List<Map<String, String>>> figuresMoved = twoRuns(this::rowsOtherNotionals, 3L);
        assertThat(figuresMoved.get(MASKER).get(1).get("results")).isEqualTo(figuresMoved.get(MASKER).get(0).get("results"))
                .doesNotContain("1000").doesNotContain("40000").doesNotContain("-4.0");
        assertThat(figuresMoved.get(OPS).get(1).get("results")).isNotEqualTo(figuresMoved.get(OPS).get(0).get("results"));
    }

    /**
     * A reader with no row rule and no mask whose node grants on an engine reading the kind are short of every node is a limited reader too
     * ({@code Entitlements.limitedReader}, the rule the hot-file lease uses): no count, figure or key, and nothing moves with the rows outside.
     */
    @Test
    void aReaderLimitedByNodeGrantsAloneSeesNoCountAndNothingMoves() throws Exception {
        Principal granted = new Principal("granted", List.of("desk-a"));
        ent.nodeLimits((p, kind) -> "granted".equals(p.user()) && "trade".equals(kind));
        readers();
        QualityService q = service(false);
        rowsBad();
        q.runNow("trade", D, "L1", 3L, "loader");
        Map<String, String> before = seen(q, granted);
        rowsMoreOutsideTheDesk();
        q.runNow("trade", D, "L1", 6L, "loader");
        Map<String, String> after = seen(q, granted);
        assertThat(after.get("results")).isEqualTo(before.get("results")).doesNotContainPattern("checked=[0-9]").doesNotContainPattern("failing=[0-9]")
                .doesNotContain("SECRET").contains("countsHidden=true");
        assertThat(after.get("issues")).isEqualTo(before.get("issues")).doesNotContainPattern("failing=[0-9]").doesNotContain("SECRET");
        assertThat(seen(q, OPS).get("results")).as("a reader the grants do not limit").contains("countsHidden=false");
    }

    @Test
    void issuesOfALimitedReaderDoNotMoveWithWhatTheyMayNotSee() throws Exception {
        Map<Principal, List<Map<String, String>>> rowsMoved = twoRuns(this::rowsMoreOutsideTheDesk, 6L);
        assertThat(rowsMoved.get(DESK).get(1).get("issues")).isEqualTo(rowsMoved.get(DESK).get(0).get("issues"))
                .doesNotContainPattern("failing=[0-9]").doesNotContain("SECRET").contains("no count is shown");
        assertThat(rowsMoved.get(OPS).get(1).get("issues")).isNotEqualTo(rowsMoved.get(OPS).get(0).get("issues")).contains("SECRET-1");
        ds.close();
        open();
        Map<Principal, List<Map<String, String>>> figuresMoved = twoRuns(this::rowsOtherNotionals, 3L);
        assertThat(figuresMoved.get(MASKER).get(1).get("issues")).isEqualTo(figuresMoved.get(MASKER).get(0).get("issues"));
    }

    @Test
    void theMarkCarriesNoRowCountForAnyone() throws Exception {
        Map<Principal, List<Map<String, String>>> rowsMoved = twoRuns(this::rowsMoreOutsideTheDesk, 6L);
        for (Principal p : List.of(OPS, DESK, MASKER)) {                          // one mark per kind and date: the same for every reader
            assertThat(rowsMoved.get(p).get(1).get("mark")).isEqualTo(rowsMoved.get(p).get(0).get("mark"))
                    .isEqualTo(rowsMoved.get(OPS).get(0).get("mark")).doesNotContain("SECRET");
        }
        QualityService q = service(false);
        @SuppressWarnings("unchecked")
        Map<String, Object> words = (Map<String, Object>) q.marks("trade", D).get("columnWords");
        assertThat(String.valueOf(words)).doesNotContainPattern("[0-9]");
        ds.close();
        open();
        Map<Principal, List<Map<String, String>>> figuresMoved = twoRuns(this::rowsOtherNotionals, 3L);
        assertThat(figuresMoved.get(MASKER).get(1).get("mark")).isEqualTo(figuresMoved.get(MASKER).get(0).get("mark"));
    }

    @Test
    void holdsAndTheStateOfALimitedReaderDoNotMoveAndARulesHoldSaysItsNameOnly() throws Exception {
        Map<Principal, List<Map<String, String>>> rowsMoved = twoRuns(this::rowsMoreOutsideTheDesk, 6L);
        for (String way : List.of("holds", "state")) {
            assertThat(rowsMoved.get(DESK).get(1).get(way)).isEqualTo(rowsMoved.get(DESK).get(0).get(way));
        }
        QualityService q = service(false);
        QualityStore.Hold h = q.holds(OPS, "trade", D, true).get(0);
        assertThat(QualityService.hold(h).get("reason")).isEqualTo("the rule " + h.rule() + " failed");
        assertThat(h.reason()).isEqualTo("the rule " + h.rule() + " failed");    // stored so too, not only shown
    }

    @Test
    void aHoldRuleOverAMaskedColumnPutsNoFigureInTheHold() throws Exception {
        Files.writeString(dir.resolve("pack/contracts/trade.contract.yaml"), """
                kind: trade
                validation:
                  - { rule: range, field: NOTIONAL, min: 0, on-fail: hold }
                """);
        rowsOtherNotionals();
        readers();
        QualityService q = service(false);
        q.runNow("trade", D, "L1", 3L, "loader");
        assertThat(q.state("trade", D)).isEqualTo(Quality.State.HELD);
        QualityController api = new QualityController(q, ent);
        for (Principal p : List.of(OPS, DESK, MASKER)) {
            String said = noDate(String.valueOf(api.holds(p, "trade", D.toString(), true).get("holds")) + api.state(p, "trade", D.toString()).get("holds")
                    + q.marks("trade", D).get("holds"));
            assertThat(said).doesNotContain("1000").doesNotContain("40000").contains("the rule range:NOTIONAL failed");
        }
        assertThat(told).allSatisfy(w -> assertThat(noDate(w)).doesNotContainPattern("[0-9]"));
        // a rule's hold stored with its result words (before this change) is shown by its rule's name only, in the API and in Approvals
        store.place(new QualityStore.Hold("H-OLD-1", "sample", "trade", D.plusDays(1), "range:NOTIONAL", "R-1", "the rule range:NOTIONAL failed: total -41000.0",
                "rule", 0L, QualityStore.Hold.HELD, null, null, null));
        assertThat(q.holds(MASKER, "trade", D.plusDays(1), true)).singleElement()
                .satisfies(x -> assertThat(String.valueOf(QualityService.hold(x))).doesNotContain("41000"));
    }

    @Test
    void noticesCarryNoCountForAnyone() throws Exception {
        twoRuns(this::rowsMoreOutsideTheDesk, 6L);
        assertThat(told).isNotEmpty().allSatisfy(w -> assertThat(noDate(w)).doesNotContainPattern("[0-9]"));
        ArgumentCaptor<com.ash.drishtiplatform.framework.identity.collab.Notice> sent = ArgumentCaptor.forClass(com.ash.drishtiplatform.framework.identity.collab.Notice.class);
        verify(inbox, org.mockito.Mockito.atLeast(0)).add(sent.capture());
        assertThat(sent.getAllValues()).allSatisfy(n -> assertThat(n.toString()).doesNotContain("SECRET").doesNotContain("failing"));
    }
}

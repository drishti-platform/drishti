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
package com.ash.drishti.server.home;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ash.drishti.engine.time.BusinessDateProperties;
import com.ash.drishti.engine.time.BusinessDates;
import com.ash.drishti.kernel.api.home.HomeData;
import com.ash.drishti.kernel.api.home.HomeDefinition;
import com.ash.drishti.kernel.api.home.HomeTable;
import com.ash.drishti.kernel.api.home.MeasureSource;
import com.ash.drishti.kernel.api.security.Principal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The twelve Homes against what serves them (docs/architecture/ROLE_HOME_SUTRAS.md 7, phase 2): every Home is on the template, every KPI names an engine and
 * a measure that engine answers, every table a panel reads is one some part of the server or a module serves (or a table not built yet, named here, whose panel
 * is left out until it is), the new Homes' platform tables answer from the platform's own picture, and a pin carries the figure the Home follows.
 */
@Tag("module")
@Tag("module-genomics")
class HomeCoverageTest {

    static final String ALL = "risk-manager, trader, operations, risk-officer, credit-officer, desk-head, risk-controller, quant, market-data, economist, administrator, genomicist";

    /** The measures each engine word answers (the sources' own codes: PlatformHome, VarHomeMeasures, ExposureHomeMeasures, TradingHome, MarketHome, GenomicsHome). */
    static final Map<String, Set<String>> MEASURES = Map.of(
            "platform", Set.of("SOURCES", "SOURCES_UP", "SOURCES_STALE", "SOURCES_DOWN", "KINDS", "KINDS_BEHIND", "LOADS_TODAY", "LOADS_FAILED", "LOADS_LATE", "ENGINES",
                    "ENGINES_UP", "MODULES", "MODULES_UP", "ALERTS", "APPROVALS", "NODES", "NODES_UP"),
            "var", Set.of("VAR", "ES", "LIM_USE", "LIMIT", "PNL_DAY", "BREACHES", "DV01", "DESKS", "DESKS_NEAR", "DESKS_AT", "BOOKS", "BOOKS_NEAR", "BOOKS_AT"),
            "exposure", Set.of("PFE", "EXPOSURE", "CPTY", "CPTY_NEAR", "CPTY_AT", "CPTY_NOLIMIT"),
            "trading", Set.of("DAY_PNL", "MTM", "DV01", "TRADES", "BOOKS", "NEW_TODAY", "AMENDED_TODAY", "CANCELLED_TODAY"),
            "marketdata", Set.of("TILE1", "TILE2", "TILE3", "TILE4", "CHECKED", "CLEAN", "CRITICAL", "WARNINGS", "MOVES", "MOVES_3S"),
            "genomics", Set.of("SAMPLES", "VARIANTS", "HITS", "COHORTS", "GENES", "TRAITS", "CLINVAR_NEW", "FEEDS", "FEEDS_ALL"));

    /** The tables served: the server's own, the platform's, the modules'; and the tables not built yet (a panel over one is left out, not empty). */
    static final Set<String> SERVED = new LinkedHashSet<>(HomeTables.BUILT_IN);
    static final Set<String> NOT_BUILT_YET = Set.of("home_stress", "home_calendar", "home_news", "home_margin_calls", "home_model_runs", "home_indicators");

    static {
        SERVED.addAll(List.of("home_status", "home_health", "home_table_days", "home_load_log", "home_components", "home_checks", "home_nodes",       // the platform's
                "home_backtest_summary", "home_book_limits", "home_desk_limits", "home_exposure",                                                       // banking's
                "home_positions", "home_book_pnl", "home_movers", "home_blotter", "home_traders",                                                       // trading's
                "market_tiles", "market_curve", "market_moves", "market_freshness", "market_groups",                                                    // market-data's
                "genomics_gwas_top", "genomics_manhattan", "genomics_clinvar", "genomics_loads", "genomics_needs", "genomics_cohorts"));             // genomics'
    }

    @TempDir Path data;

    HomeCatalogue catalogue() {
        return new HomeCatalogue(new HomeProperties(true, RoleHomesTest.homes().toString(), data.toString(), RoleHomesTest.ROLES, "17:00", 30), RoleHomesTest.shipped());
    }

    @Test
    void theTwelveHomesAreAllOnTheTemplate() {
        HomeCatalogue c = catalogue();
        assertEquals(Map.of(), c.faults());
        assertEquals(Set.of(ALL.split(",\\s*")), c.all().stream().map(HomeDefinition::name).collect(java.util.stream.Collectors.toSet()));
        c.all().forEach(d -> assertTrue(d.templated(), d.name() + " is not on the Home template: one machinery"));
    }

    @ParameterizedTest
    @CsvSource({"risk-manager", "trader", "operations", "risk-officer", "credit-officer", "desk-head", "risk-controller", "quant", "market-data", "economist", "administrator", "genomicist"})
    void everyKpiNamesAMeasureItsEngineAnswersAndEveryPanelTableIsServed(String home) {
        HomeCatalogue c = catalogue();
        HomeDefinition d = c.find(home).orElseThrow();
        for (HomeDefinition.Kpi k : d.measures().kpis()) {
            assertTrue(MEASURES.containsKey(k.engine()), home + ": KPI " + k.label() + " names the engine " + k.engine());
            assertTrue(MEASURES.get(k.engine()).contains(k.measure()), home + ": " + k.engine() + " answers no " + k.measure());
            if (k.of() != null) {
                assertTrue(MEASURES.get(k.engine()).contains(k.of()) || k.of().endsWith("_ALL"), home + ": " + k.engine() + " answers no " + k.of());
            }
        }
        for (HomeDefinition.Follow f : d.measures().follow()) {
            assertTrue(Set.of("var", "exposure", "genomics").contains(f.engine()), home + " follows a measure of " + f.engine());
        }
        for (String layout : d.layouts().keySet()) {
            for (String panel : HomeTemplate.build(d, layout, c.panels(), t -> true, m -> true).panels()) {
                for (String table : c.panels().get(panel).tables()) {
                    assertTrue(SERVED.contains(table) || NOT_BUILT_YET.contains(table), home + " " + layout + ": panel " + panel + " reads " + table + ", which nothing serves");
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"desk-head", "risk-controller", "administrator", "economist"})
    void aHomeWhoseModuleServesNoTableStillHasItsPlatformPanels(String home) {
        HomeCatalogue c = catalogue();
        HomeDefinition d = c.find(home).orElseThrow();
        Set<String> platform = Set.of("home_status", "home_kpis", "home_exceptions", "home_needs", "home_health", "home_table_days", "home_load_log", "home_components",
                "home_checks", "home_nodes", "home_digest", "home_pinned", "home_mnemonics", "home_changes", "home_meta");
        for (String layout : d.layouts().keySet()) {
            List<String> kept = HomeTemplate.build(d, layout, c.panels(), platform::contains, m -> true).panels();
            assertTrue(kept.size() >= 6, home + " " + layout + " with only the kernel's tables: " + kept + ": a Home is never an empty page");
        }
    }

    // ---- the platform's new tables ------------------------------------------------------------------------------------------------

    private PlatformHome platform() {
        BusinessDates dates = new BusinessDates(new BusinessDateProperties(null, "UTC", null, "2026-11-20"), Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC));
        return new PlatformHome(() -> null, () -> null, () -> null, List::of, new HomeClock(dates, Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC)),
                (who, kind) -> true, RoleHomesTest.personal());
    }

    @Test
    void theControllersChecksAreTheServersOwnCountsInTheOrderTheDataTravels() {
        HomeDefinition d = catalogue().find("risk-controller").orElseThrow();
        Principal ann = new Principal("ann", List.of("risk-controller"));
        List<Map<String, Object>> rows = platform().checks(new HomeTable.Context(ann, d, LocalDate.parse("2026-11-20"), LocalDate.parse("2026-11-19")));
        assertTrue(rows.stream().allMatch(r -> r.get("STEP") instanceof String && r.get("STATE") instanceof String && r.get("DETAIL") instanceof String), rows.toString());
        List<String> steps = rows.stream().map(r -> String.valueOf(r.get("STEP"))).toList();
        assertEquals(steps.stream().sorted().toList(), steps, "the steps are numbered in order");
        assertTrue(steps.contains("2 Feeds on time") && steps.contains("3 Loads complete") && steps.contains("7 Approvals decided"), steps.toString());
        Map<String, Object> alerts = rows.stream().filter(r -> String.valueOf(r.get("STEP")).startsWith("6")).findFirst().orElseThrow();
        assertEquals("OPEN warn", alerts.get("STATE"), "ann has open alerts: the check says so as a chip");
        assertEquals("2 open for you", alerts.get("DETAIL"), "the raised alert and the snoozed one (not the resolved): the ALERTS figure");
        Map<String, Object> approvals = rows.stream().filter(r -> String.valueOf(r.get("STEP")).startsWith("7")).findFirst().orElseThrow();
        assertEquals("WAITING warn", approvals.get("STATE"));
        Principal eve = new Principal("eve", List.of("risk-controller"));
        assertTrue(platform().checks(new HomeTable.Context(eve, d, LocalDate.parse("2026-11-20"), LocalDate.parse("2026-11-19"))).stream()
                .filter(r -> String.valueOf(r.get("STEP")).matches("[67].*")).allMatch(r -> "ok".equals(r.get("TONE"))), "nothing waits for eve: the person's own checks are theirs");
        assertEquals(List.of(), platform().nodeRows(), "no cluster here: the Home draws one line, not an invented node");
        assertEquals(1.0, platform().kpi(ann, "APPROVALS", Map.of(), LocalDate.parse("2026-11-20")).orElseThrow(), "ann's inbox: one approval");
    }

    // ---- the watchlist carries its figures ------------------------------------------------------------------------------------------

    @Test
    void aPinnedEntityCarriesTheFigureTheHomeFollowsAndItsChange() {
        BusinessDates dates = new BusinessDates(new BusinessDateProperties(null, "UTC", null, "2026-11-20"), Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC));
        MeasureSource var = new MeasureSource() {
            public String engine() { return "var"; }
            public boolean on() { return true; }
            public boolean holds(LocalDate date) { return true; }
            public OptionalDouble kpi(Principal p, String m, Map<String, Object> a, LocalDate date) { return OptionalDouble.empty(); }
            public List<HomeData.MeasureValue> values(Principal p, String measure, String kind, LocalDate date) {
                double v = date.equals(LocalDate.parse("2026-11-20")) ? 12_000_000 : 10_000_000;
                return "desk".equals(kind) && "VAR".equals(measure) ? List.of(new HomeData.MeasureValue(kind, "DESK-A", measure, v)) : List.of();
            }
            public List<HomeData.LimitRow> limits(Principal p, String m, String k, LocalDate date) { return List.of(); }
        };
        HomeTables t = new HomeTables(new HomeProperties(true, null, data.toString(), null, null, null), new HomeStore(data, 30),
                new HomeClock(dates, Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC)), List.of(var), List.of(), ChangeEngineHost.NOT_HOSTED, List::of,
                (who, kind) -> true, RoleHomesTest.personal());
        HomeDefinition d = catalogue().find("risk-manager").orElseThrow();
        List<Map<String, Object>> rows = new ArrayList<>(t.rows("home_pinned", new Principal("ann", List.of("risk-manager")), d).orElseThrow());
        assertEquals(2, rows.size());
        assertEquals(Map.of("KIND", "trade", "ID", "T-1"), rows.get(0), "nothing follows a trade: the kind and the id only");
        Map<String, Object> desk = rows.get(1);
        assertEquals("VAR", desk.get("MEASURE"));
        assertEquals("12.0m", desk.get("VALUE_TEXT"));
        assertEquals("+2.0m pos", desk.get("CHANGE_CELL"));
        assertFalse(rows.stream().anyMatch(r -> r.get("VALUE_TEXT") == null && r.size() > 2));
    }
}

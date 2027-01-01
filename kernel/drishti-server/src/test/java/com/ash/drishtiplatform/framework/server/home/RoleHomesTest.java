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
package com.ash.drishtiplatform.framework.server.home;

import com.ash.drishtiplatform.api.kernel.home.HomeData;
import com.ash.drishtiplatform.api.kernel.home.MeasureSource;
import com.ash.drishtiplatform.api.kernel.home.HomeDefinition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.time.BusinessDateProperties;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * A Home test per role (docs/architecture/ROLE_HOME_SUTRAS.md 5): the real files of {@code config/homes} load without fault; each role is
 * offered its Home and none it should not have; a Home needs its modules and its mnemonics; the Sutra is built from library fragments only
 * and reads only tables the server serves; a locked Home is compiled with {@code user-can-arrange: false}; the tables answer under a fake
 * engine and give nothing, not an error, when an engine is off. No Spring context.
 */
@Tag("kernel")
class RoleHomesTest {

    /** The stock Homes' roles (config/homes and the stock modules), and the two fixture Homes' (src/test/resources/home-fixture). */
    static final Map<String, List<String>> ROLES = Map.ofEntries(Map.entry("operations", List.of("operations")), Map.entry("economist", List.of("economist")),
            Map.entry("market-data-reader", List.of("market_data")), Map.entry("platform-admin", List.of("administrator")),
            Map.entry("desk-lead", List.of("desk-lead")), Map.entry("desk-member", List.of("desk-member")));

    @TempDir Path data;

    static Path homes() {
        return Path.of(System.getProperty("lake.repo.root")).resolve("config/homes");   // the repository's root, absolute (TestPathsGuardTest)
    }

    /** The Home files of the checkout, as the one resolution has them: the site's folder and every module's (the Homes of a module live in it). */
    static java.util.function.Supplier<List<Path>> shipped() {
        var r = com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.repository(homes().getParent().getParent());
        return () -> r.resources().all("homes").stream().map(com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Located::path).sorted().toList();
    }

    HomeCatalogue catalogue() {
        return new HomeCatalogue(new HomeProperties(true, homes().toString(), data.toString(), ROLES, "17:00", 30), shipped());
    }

    /**
     * The fixture Homes of a module that follows a figure by desk against a limit (desk-lead, desk-member, their panels): the shipped Homes no
     * longer carry an engine-driven KPI, limit table or followed measure since the banking module left the framework, so the engine-facing
     * tests read these neutral copies of that shape. Engine {@code sample} is the tests' fake MeasureSource.
     */
    static Path fixture() {
        return Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.module(), "src", "test", "resources", "home-fixture");
    }

    /** The shipped Home files and the fixture's, as one catalogue source. */
    static java.util.function.Supplier<List<Path>> shippedAndFixture() {
        java.util.function.Supplier<List<Path>> shipped = shipped();
        return () -> {
            List<Path> all = new java.util.ArrayList<>(shipped.get());
            try (var s = Files.list(fixture())) {
                s.filter(f -> f.getFileName().toString().endsWith(".yaml")).sorted().forEach(all::add);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return List.copyOf(all);
        };
    }

    static HomeCatalogue fixtureCatalogue(Path data) {
        return new HomeCatalogue(new HomeProperties(true, homes().toString(), data.toString(), ROLES, "17:00", 30), shippedAndFixture());
    }

    HomeCatalogue fixtureCatalogue() {
        return fixtureCatalogue(data);
    }

    @Test
    void everyHomeFileLoads() {
        HomeCatalogue c = catalogue();
        assertEquals(Map.of(), c.faults());
        // the stock Homes (the banking Homes left with the banking application)
        assertEquals(Set.of("operations", "economist", "market_data", "administrator"),
                c.all().stream().map(HomeDefinition::name).collect(java.util.stream.Collectors.toSet()));
    }

    /** A person with several roles opens the same Home every time: the first of the configured role order, whatever order their roles arrive in. */
    @Test
    void aPersonWithSeveralRolesAlwaysOpensTheSameHome() {
        java.util.LinkedHashMap<String, List<String>> order = new java.util.LinkedHashMap<>();
        order.put("operations", List.of("operations"));
        order.put("economist", List.of("economist"));
        order.put("market_data", List.of("market_data"));
        HomeCatalogue c = new HomeCatalogue(new HomeProperties(true, homes().toString(), data.toString(), order, "17:00", 30), shipped());
        List<List<String>> arrivals = List.of(List.of("market_data", "economist", "operations"), List.of("economist", "operations", "market_data"),
                List.of("operations", "market_data", "economist"));
        List<String> admin = c.offered(new Principal("a", List.of("admin")), true, m -> true, m -> true).stream().map(HomeDefinition::name).toList();
        assertEquals(admin, c.all().stream().map(HomeDefinition::name).toList());   // an administrator: the Homes in the files' order
        for (int i = 0; i < 20; i++) {
            for (List<String> roles : arrivals) {
                List<HomeDefinition> offered = c.offered(new Principal("u", roles), false, m -> true, m -> true);
                assertEquals(List.of("operations", "economist", "market_data"), offered.stream().map(HomeDefinition::name).toList());
                assertEquals("operations", c.start(offered, "").orElseThrow().name());
                assertEquals("market_data", c.start(offered, "market_data").orElseThrow().name());   // the person's own choice comes first
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"operations,operations", "economist,economist", "market-data-reader,market_data", "platform-admin,administrator"})   // the stock Homes
    void aRoleOpensItsHomeAndOnlyItsHome(String role, String home) {
        HomeCatalogue c = catalogue();
        List<HomeDefinition> offered = c.offered(new Principal("u", List.of(role)), false, m -> true, m -> true);
        // the role's Home, then the module's own Home (market_data) everyone with the module is offered
        assertEquals(home.equals("market_data") ? List.of(home) : List.of(home, "market_data"), offered.stream().map(HomeDefinition::name).toList());
        assertEquals(home, c.start(offered, "").orElseThrow().name());
        assertEquals(home, c.start(offered, "no-such-home").orElseThrow().name(), "a choice the person is not offered falls back to the role's Home");
    }

    @Test
    void anAdministratorOpensEveryHomeAndAnUnknownRoleNone() {
        HomeCatalogue c = catalogue();
        assertEquals(4, c.offered(new Principal("a", List.of("admin")), true, m -> true, m -> true).size());   // the four stock Homes
        assertEquals(List.of("market_data"), c.offered(new Principal("x", List.of("viewer")), false, m -> true, m -> true).stream()
                .map(HomeDefinition::name).toList(), "a role no Home names: the module's own Homes only");
        assertTrue(c.offered(new Principal("x", List.of("viewer")), false, m -> !m.equals("market_data"), m -> true).isEmpty(),
                "a person the module is not offered to: none");
    }

    @Test
    void aHomeNeedsItsModules() {
        HomeCatalogue c = catalogue();
        assertTrue(c.offered(new Principal("r", List.of("market-data-reader")), false, m -> !m.equals("market_data"), m -> true).isEmpty());
        assertEquals(1, c.offered(new Principal("e", List.of("economist")), false, m -> m.equals("external_data"), m -> true).size());
    }

    @Test
    void aLockedHomeIsCompiledNotArrangeable() throws IOException {
        Path dir = Files.createDirectories(data.resolve("homes/x"));
        Files.writeString(dir.resolve("one.sutra.yaml"), "rachana: 1.2\nsutra: home-one\nlayout:\n  user-can-arrange: true\n");
        Files.writeString(dir.resolve("one.home.yaml"), "home: one\ntitle: One\nsutra: one.sutra.yaml\narrange: locked\n");
        Files.writeString(dir.resolve("bad.home.yaml"), "home: bad\ntitle: Bad\nsutra: gone.sutra.yaml\n");
        HomeCatalogue c = new HomeCatalogue(new HomeProperties(true, data.resolve("homes").toString(), data.toString(), Map.of("r", List.of("one")), null, null));
        HomeDefinition d = c.find("one").orElseThrow();
        assertFalse(c.arrangementApplies(d));
        assertTrue(c.sutraFor(d).contains("user-can-arrange: false"));
        assertEquals(1, c.faults().size(), "a Home with a fault is left out and said, never half-loaded");
    }

    @Test
    void relativeFoldersAreRefused() {
        try {
            new HomeProperties(true, "config/homes", null, null, null, null);
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("not an absolute path"));
            return;
        }
        throw new AssertionError("a relative folder must be refused");
    }

    /** A fake engine: the figure by desk with a limit, and a KPI. */
    static class FakeVar implements MeasureSource {
        boolean on = true;
        Double yesterday;                                   // the KPI's figure of 2026-11-19, none when null
        java.util.Set<LocalDate> held;                      // the dates its inputs hold; null: every date
        final java.util.List<LocalDate> asked = new java.util.concurrent.CopyOnWriteArrayList<>();

        public String engine() {
            return "sample";
        }

        public List<LimitTable> limitTables() {
            return List.of(new LimitTable("home_desk_limits", "FIG", "desk", "DESK"));
        }

        public boolean on() {
            return on;
        }

        public boolean holds(LocalDate d) {
            return held == null || held.contains(d);
        }

        public OptionalDouble kpi(Principal p, String m, Map<String, Object> a, LocalDate d) {
            asked.add(d);
            if (!m.equals("FIG")) {
                return OptionalDouble.empty();
            }
            return d.equals(LocalDate.parse("2026-11-20")) ? OptionalDouble.of(5_000_000) : yesterday == null ? OptionalDouble.empty() : OptionalDouble.of(yesterday);
        }

        public List<HomeData.MeasureValue> values(Principal p, String m, String kind, LocalDate d) {
            return m.equals("LIM_USE") ? List.of(new HomeData.MeasureValue("desk", "DESK-A", "LIM_USE", 0.97), new HomeData.MeasureValue("desk", "DESK-B", "LIM_USE", 0.83),
                    new HomeData.MeasureValue("desk", "DESK-C", "LIM_USE", 0.2)) : List.of();
        }

        public List<HomeData.LimitRow> limits(Principal p, String m, String kind, LocalDate d) {
            return List.of(new HomeData.LimitRow("DESK-A", 970, 1000.0), new HomeData.LimitRow("DESK-B", 100, null));
        }
    }

    HomeTables tables(FakeVar var, HomeStore store) {
        BusinessDates dates = new BusinessDates(new BusinessDateProperties(null, "UTC", null, "2026-11-20"), Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC));
        return new HomeTables(new HomeProperties(true, null, data.toString(), null, null, null), store, new HomeClock(dates, Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC)),
                List.of(var), List.of(), ChangeEngineHost.NOT_HOSTED, List::of, (who, kind) -> true);
    }

    @Test
    void theLaunchBarOffersNoMnemonicOfAModuleThePersonDoesNotHave() {
        var registry = org.mockito.Mockito.mock(com.ash.drishtiplatform.framework.registry.AccessRegistry.class);
        org.mockito.Mockito.when(registry.moduleOfFunction(org.mockito.ArgumentMatchers.anyString())).thenAnswer(a -> switch (a.<String>getArgument(0)) {
            case "FIG" -> java.util.Optional.of("figures");
            case "FIGLIM" -> java.util.Optional.of("limits");
            default -> java.util.Optional.empty();
        });
        org.mockito.Mockito.when(registry.dataGateReason(org.mockito.ArgumentMatchers.anyString())).thenReturn(java.util.Optional.empty());
        org.mockito.Mockito.when(registry.functionAllowed(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(a -> !"FIGLIM".equals(a.getArgument(1)));                                                  // limits: not theirs
        java.util.concurrent.atomic.AtomicReference<Set<String>> switchedOn = new java.util.concurrent.atomic.AtomicReference<>(Set.of("figures"));
        var rule = HomeTables.launchable(registry,
                p -> new com.ash.drishtiplatform.framework.registry.Subject(p.user(), Set.of(), Set.copyOf(p.roles()), false), () -> who -> switchedOn.get());
        HomeTables t = tables(new FakeVar(), new HomeStore(data, 30)).launching(rule);
        HomeDefinition d = fixtureCatalogue().find("desk-lead").orElseThrow();
        Principal p = new Principal("u", List.of("desk-lead"));

        assertEquals(List.of("FIG FIRM", "FIG DESK", "FIG HIST", "LOADS", "HEALTH"),
                t.rows("home_mnemonics", p, d).orElseThrow().stream().map(r -> r.get("MNEMONIC")).toList());
        switchedOn.set(Set.of());                                                                                      // the person switched figures off
        assertEquals(List.of("LOADS", "HEALTH"), t.rows("home_mnemonics", p, d).orElseThrow().stream().map(r -> r.get("MNEMONIC")).toList());
    }

    @Test
    void aMnemonicThatOnlyWaitsForDataStaysForAPersonWhoHasItsModuleAndNoOneElse() {
        var registry = org.mockito.Mockito.mock(com.ash.drishtiplatform.framework.registry.AccessRegistry.class);
        org.mockito.Mockito.when(registry.moduleOfFunction(org.mockito.ArgumentMatchers.anyString())).thenAnswer(a -> switch (a.<String>getArgument(0)) {
            case "FIG" -> java.util.Optional.of("figures");
            default -> java.util.Optional.empty();
        });
        org.mockito.Mockito.when(registry.dataGateReason(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(a -> "FIG".equals(a.getArgument(0)) ? java.util.Optional.of("bind the figures") : java.util.Optional.empty());
        org.mockito.Mockito.when(registry.functionAllowed(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(a -> !"FIG".equals(a.getArgument(1)));                                                      // waiting for data: refused
        org.mockito.Mockito.when(registry.moduleAllowed(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("figures")))
                .thenAnswer(a -> "with".equals(a.<com.ash.drishtiplatform.framework.registry.Subject>getArgument(0).user()));
        var rule = HomeTables.launchable(registry,
                p -> new com.ash.drishtiplatform.framework.registry.Subject(p.user(), Set.of(), Set.copyOf(p.roles()), false), () -> null);
        HomeTables t = tables(new FakeVar(), new HomeStore(data, 30)).launching(rule);
        HomeDefinition d = fixtureCatalogue().find("desk-lead").orElseThrow();

        assertEquals(List.of("FIG FIRM", "FIG DESK", "FIGLIM", "FIG HIST", "LOADS", "HEALTH"),
                t.rows("home_mnemonics", new Principal("with", List.of("desk-lead")), d).orElseThrow().stream().map(r -> r.get("MNEMONIC")).toList());
        assertEquals(List.of("FIGLIM", "LOADS", "HEALTH"),
                t.rows("home_mnemonics", new Principal("without", List.of("desk-lead")), d).orElseThrow().stream().map(r -> r.get("MNEMONIC")).toList());
    }

    @Test
    void theRiskManagersTablesAnswerFromTheEngineAndStaySilentWhenItIsOff() {
        HomeStore store = new HomeStore(data, 30);
        FakeVar var = new FakeVar();
        HomeTables t = tables(var, store);
        HomeDefinition d = fixtureCatalogue().find("desk-lead").orElseThrow();
        Principal p = new Principal("u", List.of("desk-lead"));

        List<Map<String, Object>> exc = t.rows("home_exceptions", p, d).orElseThrow();
        assertEquals(2, exc.size(), "95% is high, 80% medium, 20% nothing; one row a subject");
        assertEquals("high", exc.get(0).get("SEVERITY"));
        assertEquals("FIG DESK DESK-A", exc.get(0).get("COMMAND"));
        assertEquals("HIGH bad", exc.get(0).get("SEV_CHIP"), "the severity as the chip the console draws, toned by the server");
        assertTrue(String.valueOf(exc.get(0).get("MESSAGE")).contains("97%"));

        List<Map<String, Object>> kpis = t.rows("home_kpis", p, d).orElseThrow();
        assertEquals(1, kpis.size(), "only the figures the engine answers");
        assertEquals("Figure 1d", kpis.get(0).get("LABEL"));
        assertEquals("5.0m", kpis.get(0).get("VALUE_TEXT"), "the server writes the figure in its format");
        assertEquals("no earlier figure", kpis.get(0).get("CAPTION"));

        var.yesterday = 4_000_000.0;
        Map<String, Object> k = t.rows("home_kpis", p, d).orElseThrow().get(0);
        assertEquals(1_000_000.0, (Double) k.get("DELTA"));
        assertEquals("+1.0m", k.get("DELTA_TEXT"));
        assertEquals("pos", k.get("DELTA_TONE"));
        assertTrue(String.valueOf(k.get("HIST")).split(" ").length >= 2, "the figure over its held days, as a sparkline's text");

        List<Map<String, Object>> limits = t.rows("home_desk_limits", p, d).orElseThrow();
        assertEquals("DESK-A", limits.get(0).get("DESK"), "the nearest to its limit first");
        assertEquals(0.97, (Double) limits.get(0).get("USE"), 1e-9, "the server computes the use (the console only draws it)");
        assertEquals("bad", limits.get(0).get("TONE"));
        assertEquals(null, limits.get(1).get("USE"), "no limit: no use, no tone");
        assertEquals(null, limits.get(1).get("TONE"));
        assertEquals("0.970 bad", limits.get(0).get("USE_BAR"), "the use as the bullet the console draws");
        assertTrue(t.rows("home_changes", p, d).orElseThrow().isEmpty(), "no changes engine is hosted yet: the moves past the thresholds, here none");
        assertEquals("yesterday 17:00", t.rows("home_meta", p, d).orElseThrow().get(0).get("SINCE"));
        assertTrue(t.rows("home_nonsense", p, d).isEmpty());

        var.on = false;
        assertTrue(t.rows("home_kpis", p, d).orElseThrow().isEmpty());
        assertTrue(t.rows("home_exceptions", p, d).orElseThrow().isEmpty());
        assertTrue(t.rows("home_desk_limits", p, d).isEmpty(), "an engine that is off: the table is absent and its panel left out");
        assertTrue(t.rows("home_partner_limits", p, d).isEmpty(), "a table nobody serves yet is absent");
    }

    /** A loaded module's MeasureSource and HomeTable reach the Homes through the bridge's live collection (a product bug before: the panels were empty). */
    @Test
    void aLoadedModulesSourceAndTableAreReadLive() {
        HomeStore store = new HomeStore(data, 30);
        HomeTables t = tables(new FakeVar() {
            public String engine() {
                return "other";
            }
        }, store);
        HomeDefinition d = fixtureCatalogue().find("desk-lead").orElseThrow();
        Principal p = new Principal("u", List.of("desk-lead"));
        assertTrue(t.rows("home_kpis", p, d).orElseThrow().isEmpty(), "no source of the engine sample yet");
        Runnable w1 = com.ash.drishtiplatform.api.extension.Extensions.add(MeasureSource.class, "test-module", new FakeVar());
        Runnable w2 = com.ash.drishtiplatform.api.extension.Extensions.add(com.ash.drishtiplatform.api.kernel.home.HomeTable.class, "test-module", new com.ash.drishtiplatform.api.kernel.home.HomeTable() {
            public String name() {
                return "home_test_live";
            }

            public List<Map<String, Object>> rows(Context c) {
                return List.of(Map.of("X", 1));
            }
        });
        try {
            assertEquals(1, t.rows("home_kpis", p, d).orElseThrow().size(), "the module's source answers");
            assertEquals(1, t.rows("home_test_live", p, d).orElseThrow().size(), "the module's table answers");
            assertTrue(t.names().contains("home_test_live"));
        } finally {
            w1.run();
            w2.run();
        }
        assertTrue(t.rows("home_kpis", p, d).orElseThrow().isEmpty(), "withdrawn with the module");
    }

    /** The homes folder may be a symlink (a packaged server links each committed config part): it is walked, no setting needed. */
    @Test
    void aSymlinkedHomesFolderIsWalked() throws IOException {
        Path link = data.resolve("homes-link");
        Files.createSymbolicLink(link, homes());
        HomeCatalogue c = new HomeCatalogue(new HomeProperties(true, link.toString(), data.toString(), ROLES, "17:00", 30));
        assertEquals(Map.of(), c.faults());
        assertEquals(4, c.all().size(), "config/homes: administrator, operations, economist, market_data (risk-controller left with the banking application)");
    }

    @Test
    void theSnapshotIsTakenOnceAndTheEventsAndDriversAreKept() {
        HomeStore store = new HomeStore(data, 30);
        LocalDate day = LocalDate.parse("2026-11-19");
        store.putSnapshot(day, Instant.parse("2026-11-19T22:00:00Z"), List.of(new HomeData.MeasureValue("desk", "DESK-A", "FIG", 1.5)));
        assertTrue(store.hasSnapshot(day));
        assertEquals(1.5, store.snapshot(day).get(0).value());
        store.addEvent(day, new HomeData.Event("feed", "p/k", "load", Instant.parse("2026-11-19T23:00:00Z"), "loaded"));
        assertEquals(1, store.events(day, Instant.parse("2026-11-19T22:00:00Z")).size());
        assertEquals(0, store.events(day, Instant.parse("2026-11-20T00:00:00Z")).size());
        store.putDrivers(day, List.of(new HomeData.Driver("desk", "DESK-A", "FIG", "market_data", 0.5)));
        assertEquals("market_data", store.drivers(day).get(0).driver());
        store.putSnapshot(day.plusDays(40), Instant.parse("2026-12-29T22:00:00Z"), List.of());
        assertFalse(store.hasSnapshot(day), "days beyond keep-days are removed");
    }

    /**
     * A fake engine that answers as the person: the firm (every row) and a restricted desk member (their own desk) get different figures on every
     * day, as an engine applying row rules does. Firm: the figure 5M today, 4M before; the figure by desk A 3M (2M before) and B 2M. Restricted: only
     * desk A's own books, 1M today, 0.9M before.
     */
    static final class ScopedVar implements MeasureSource {
        static final LocalDate TODAY = LocalDate.parse("2026-11-20");

        public String engine() {
            return "sample";
        }

        public boolean on() {
            return true;
        }

        public boolean holds(LocalDate d) {
            return true;
        }

        public List<LimitTable> limitTables() {
            return List.of(new LimitTable("home_desk_limits", "FIG", "desk", "DESK"));
        }

        static boolean full(Principal p) {
            return p.roles().contains("admin");
        }

        public OptionalDouble kpi(Principal p, String m, Map<String, Object> a, LocalDate d) {
            if (!m.equals("FIG") && !m.equals("FLOW")) {
                return OptionalDouble.empty();
            }
            return OptionalDouble.of(full(p) ? (d.equals(TODAY) ? 5_000_000 : 4_000_000) : (d.equals(TODAY) ? 1_000_000 : 900_000));
        }

        public List<HomeData.MeasureValue> values(Principal p, String m, String kind, LocalDate d) {
            if (!full(p)) {
                return List.of(new HomeData.MeasureValue("desk", "DESK-A", m, d.equals(TODAY) ? 1_000_000 : 900_000));
            }
            return List.of(new HomeData.MeasureValue("desk", "DESK-A", m, d.equals(TODAY) ? 3_000_000 : 2_000_000), new HomeData.MeasureValue("desk", "DESK-B", m, 2_000_000));
        }

        public List<HomeData.LimitRow> limits(Principal p, String m, String kind, LocalDate d) {
            return values(p, m, kind, d).stream().map(v -> new HomeData.LimitRow(v.subject(), v.value(), 10_000_000.0)).toList();
        }
    }

    /**
     * Session isolation (pre-gate B1): a restricted desk member and a full-access person open Homes with the same KPIs; the firm snapshot has been
     * taken. Each gets their own figures, deltas and history, and the restricted person never a firm figure (no 4M or 5M, no desk B).
     */
    /**
     * A Home asks its engine only the dates the engine's inputs hold (i9a product defect 3: the history asked every calendar day, each
     * empty day opening an engine session): a day nobody holds is never asked and answers no point; held days answer as before.
     */
    @Test
    void aHomeAsksOnlyTheDatesTheEngineHolds() {
        HomeStore store = new HomeStore(data, 30);
        FakeVar var = new FakeVar();
        var.yesterday = 4_000_000.0;
        LocalDate today = LocalDate.parse("2026-11-20");
        var.held = java.util.Set.of(today, today.minusDays(2));
        HomeTables t = tables(var, store);
        HomeDefinition d = fixtureCatalogue().find("desk-lead").orElseThrow();
        Principal p = new Principal("u", List.of("desk-lead"));
        List<Map<String, Object>> hist = t.rows("home_kpi_history", p, d).orElseThrow();
        assertFalse(var.asked.isEmpty(), "the held earlier day is asked");
        assertTrue(var.held.containsAll(var.asked), "only held dates asked: " + var.asked);
        assertTrue(hist.stream().allMatch(r -> r.get("DATE").equals(today.minusDays(2).toString())), "a point only for the held day: " + hist);
        var.asked.clear();
        List<Map<String, Object>> kpis = t.rows("home_kpis", p, d).orElseThrow();
        assertTrue(var.held.containsAll(var.asked), "the KPI's earlier day not held is not asked: " + var.asked);
        assertTrue(kpis.stream().filter(k -> k.get("VALUE").equals(5_000_000.0)).allMatch(k -> k.get("DELTA") == null), "no earlier figure: " + kpis);
    }

    @Test
    void eachPersonGetsTheirOwnEarlierFiguresNeverTheFirms() {
        HomeStore store = new HomeStore(data, 30);
        ScopedVar var = new ScopedVar();
        BusinessDates dates = new BusinessDates(new BusinessDateProperties(null, "UTC", null, "2026-11-20"), Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC));
        HomeClock clock = new HomeClock(dates, Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC));
        HomeCatalogue cat = fixtureCatalogue();
        new MeasureSnapshotJob(cat, store, clock, List.of(var)).run(LocalDate.parse("2026-11-19"), java.time.LocalTime.parse("17:00"));
        assertTrue(store.hasSnapshot(LocalDate.parse("2026-11-19")), "the firm snapshot exists, so serving it would show here");
        HomeTables t = new HomeTables(new HomeProperties(true, null, data.toString(), null, null, null), store, clock, List.of(var), List.of(),
                ChangeEngineHost.NOT_HOSTED, List::of, (who, kind) -> true);
        HomeDefinition trader = cat.find("desk-member").orElseThrow(), manager = cat.find("desk-lead").orElseThrow();
        Principal restricted = new Principal("member-a", List.of("desk-member")), full = new Principal("chief", List.of("admin"));

        for (HomeDefinition h : List.of(trader, manager)) {
            for (Map<String, Object> k : t.rows("home_kpis", restricted, h).orElseThrow()) {
                assertEquals(1_000_000.0, k.get("VALUE"), h.name() + " " + k);
                assertEquals(100_000.0, (Double) k.get("DELTA"), 1e-6, "the restricted person's own move, not value minus the firm's: " + k);
            }
            for (Map<String, Object> k : t.rows("home_kpis", full, h).orElseThrow()) {
                assertEquals(1_000_000.0, (Double) k.get("DELTA"), 1e-6, "the full person's own move: " + k);
            }
            List<Map<String, Object>> hist = t.rows("home_kpi_history", restricted, h).orElseThrow();
            assertFalse(hist.isEmpty(), h.name());
            assertTrue(hist.stream().allMatch(r -> r.get("VALUE").equals(900_000.0)), "every point as the restricted person sees it: " + hist);
            assertTrue(t.rows("home_kpi_history", full, h).orElseThrow().stream().allMatch(r -> r.get("VALUE").equals(4_000_000.0)));
        }

        List<Map<String, Object>> mine = t.rows("home_desk_limits", restricted, manager).orElseThrow();
        assertEquals(1, mine.size(), "only the restricted person's desk");
        assertEquals(100_000.0, (Double) mine.get(0).get("CHANGE"), 1e-6, "their own change, not against the firm's desk figure");
        assertEquals(1_000_000.0, (Double) t.rows("home_desk_limits", full, manager).orElseThrow().get(0).get("CHANGE"), 1e-6);
    }

    /** Pre-gate S4: the load states and feed events a person sees are those of the kinds they may open, never another pack's. */
    @Test
    void loadStatesAndFeedEventsAreThePersonsPacksOnly() {
        HomeStore store = new HomeStore(data, 30);
        store.addEvent(LocalDate.parse("2026-11-20"), new HomeData.Event("feed", "market_data/curve", "load", Instant.parse("2026-11-20T09:00:00Z"), "curve loaded"));
        store.addEvent(LocalDate.parse("2026-11-20"), new HomeData.Event("feed", "sample/record", "load", Instant.parse("2026-11-20T09:01:00Z"), "record loaded"));
        BusinessDates dates = new BusinessDates(new BusinessDateProperties(null, "UTC", null, "2026-11-20"), Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC));
        List<com.ash.drishtiplatform.framework.server.loads.ExpectationService.State> states = List.of(
                new com.ash.drishtiplatform.framework.server.loads.ExpectationService.State("market_data", "curve", LocalDate.parse("2026-11-20"), "08:00", "UTC", null, "LATE", null, null),
                new com.ash.drishtiplatform.framework.server.loads.ExpectationService.State("sample", "record", LocalDate.parse("2026-11-20"), "08:00", "UTC", null, "FAILED", null, null));
        HomeTables t = new HomeTables(new HomeProperties(true, null, data.toString(), null, null, null), store,
                new HomeClock(dates, Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC)), List.of(new FakeVar()), List.of(), ChangeEngineHost.NOT_HOSTED,
                () -> states, (who, kind) -> who.roles().contains("admin") || kind.equals("curve"));
        HomeDefinition d = fixtureCatalogue().find("desk-lead").orElseThrow();
        Principal market = new Principal("m", List.of("market-data-reader")), admin = new Principal("a", List.of("admin"));
        assertEquals(List.of("curve"), t.rows("home_loads", market, d).orElseThrow().stream().map(r -> r.get("KIND")).toList());
        assertEquals(2, t.rows("home_loads", admin, d).orElseThrow().size());
        List<String> digest = t.rows("home_digest", market, d, Instant.parse("2026-11-20T00:00:00Z")).orElseThrow().stream().map(r -> String.valueOf(r.get("TEXT"))).toList();
        assertTrue(digest.contains("curve loaded") && !digest.contains("record loaded"), digest.toString());
    }

    /** A fake engine whose desk figure moved: DESK-A now 150 (was 100), DESK-B unchanged. */
    static final class MovingVar implements MeasureSource {
        public String engine() {
            return "sample";
        }

        public boolean on() {
            return true;
        }

        public boolean holds(LocalDate d) {
            return true;
        }

        public OptionalDouble kpi(Principal p, String m, Map<String, Object> a, LocalDate d) {
            return OptionalDouble.empty();
        }

        public List<HomeData.MeasureValue> values(Principal p, String m, String kind, LocalDate d) {
            return List.of(new HomeData.MeasureValue("desk", "DESK-A", "FIG", d.equals(LocalDate.parse("2026-11-20")) ? 150 : 100),
                    new HomeData.MeasureValue("desk", "DESK-B", "FIG", 80));
        }

        public List<HomeData.LimitRow> limits(Principal p, String m, String kind, LocalDate d) {
            return List.of();
        }
    }

    /** A module's own table, served to its own Home only. */
    record OwnTable(String name, List<String> homes) implements com.ash.drishtiplatform.api.kernel.home.HomeTable {
        public List<Map<String, Object>> rows(Context c) {
            return List.of(Map.of("SINCE", String.valueOf(c.since())));
        }
    }

    @Test
    void theDigestReadsFromTheGivenTimeAndAModulesTableIsItsHomesOnly() throws IOException {
        Path dir = Files.createDirectories(data.resolve("homes/x"));
        Files.writeString(dir.resolve("one.sutra.yaml"), "rachana: 1.2\nsutra: home-one\n");
        Files.writeString(dir.resolve("one.home.yaml"), "home: one\ntitle: One\nsutra: one.sutra.yaml\nmeasures: one.measures.yaml\n");
        Files.writeString(dir.resolve("one.measures.yaml"), "home: one\nfollow:\n  - { measure: FIG, engine: sample, subjects: desk, min-abs: 10, min-rel: 0 }\nevents: [ load ]\n");
        Files.writeString(dir.resolve("two.sutra.yaml"), "rachana: 1.2\nsutra: home-two\n");
        Files.writeString(dir.resolve("two.home.yaml"), "home: two\ntitle: Two\nsutra: two.sutra.yaml\n");
        HomeCatalogue c = new HomeCatalogue(new HomeProperties(true, data.resolve("homes").toString(), data.toString(), Map.of("r", List.of("one", "two")), null, null));
        HomeStore store = new HomeStore(data, 30);
        store.addEvent(LocalDate.parse("2026-11-19"), new HomeData.Event("feed", "p/old", "load", Instant.parse("2026-11-19T20:00:00Z"), "p/old loaded"));
        store.addEvent(LocalDate.parse("2026-11-19"), new HomeData.Event("feed", "p/new", "load", Instant.parse("2026-11-19T23:00:00Z"), "p/new loaded"));
        store.addEvent(LocalDate.parse("2026-11-20"), new HomeData.Event("feed", "p/today", "load", Instant.parse("2026-11-20T09:00:00Z"), "p/today loaded"));
        store.addEvent(LocalDate.parse("2026-11-20"), new HomeData.Event("desk", "DESK-Z", "limit-state", Instant.parse("2026-11-20T10:00:00Z"), "not a kind of this Home"));
        BusinessDates dates = new BusinessDates(new BusinessDateProperties(null, "UTC", null, "2026-11-20"), Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC));
        HomeTables t = new HomeTables(new HomeProperties(true, null, data.toString(), null, null, null), store,
                new HomeClock(dates, Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC)), List.of(new MovingVar()),
                List.of(new OwnTable("module_table", List.of("one"))), ChangeEngineHost.NOT_HOSTED, List::of, (who, kind) -> true);
        Principal p = new Principal("u", List.of("r"));
        HomeDefinition one = c.find("one").orElseThrow(), two = c.find("two").orElseThrow();

        List<String> texts = t.rows("home_digest", p, one, Instant.parse("2026-11-20T00:00:00Z")).orElseThrow().stream().map(r -> String.valueOf(r.get("TEXT"))).toList();
        assertTrue(texts.contains("p/today loaded") && !texts.contains("p/new loaded") && !texts.contains("p/old loaded"), "only what happened since the visit: " + texts);
        assertTrue(texts.stream().anyMatch(x -> x.equals("DESK-A FIG 100 to 150 (+50)")) && texts.stream().noneMatch(x -> x.contains("DESK-B") || x.contains("not a kind")),
                "a followed measure that moved, not one that did not, and no event of another kind: " + texts);
        List<String> since = t.rows("home_digest", p, one, Instant.parse("2026-11-19T21:00:00Z")).orElseThrow().stream().map(r -> String.valueOf(r.get("TEXT"))).toList();
        assertTrue(since.contains("p/new loaded") && since.contains("p/today loaded") && !since.contains("p/old loaded"));
        assertEquals(3, t.rows("home_digest", p, one).orElseThrow().stream().filter(r -> String.valueOf(r.get("TEXT")).endsWith("loaded")).count(),
                "with no time the Home's own cut-off (yesterday 17:00) is the start");

        assertTrue(t.rows("module_table", p, one, null).isPresent());
        assertTrue(t.rows("module_table", p, two, null).isEmpty(), "a module's table is served to its own Homes only");
        assertTrue(t.names().contains("module_table") && t.names().contains("home_digest"));
    }

    /** The module a Home names exists: a typo or a module that was renamed (economy became external_data) fails here, not in a person's Home. */
    @Test
    void everyModuleAHomeNamesExists() throws IOException {
        Path modules = homes().getParent().getParent().resolve("modules");
        Set<String> ids = new java.util.TreeSet<>();
        try (var s = Files.list(modules)) {
            for (Path m : s.filter(Files::isDirectory).toList()) {
                Path manifest = m.resolve("module.yaml");
                if (Files.isRegularFile(manifest)) {
                    Matcher id = Pattern.compile("(?m)^id:\\s*(\\S+)").matcher(Files.readString(manifest));
                    if (id.find()) {
                        ids.add(id.group(1));
                    }
                }
            }
        }
        assertFalse(ids.isEmpty(), "no module manifest was found under " + modules);
        for (HomeDefinition d : catalogue().all()) {
            for (String m : d.modules()) {
                assertTrue(ids.contains(m), "the Home " + d.name() + " names the module " + m + ", which does not exist (modules: " + ids + ")");
            }
        }
    }

    /** A fake of what is the person's own: alerts and pins by user, one approval each way. */
    static HomePersonal personal() {
        return new HomePersonal() {
            public List<Map<String, Object>> alerts(Principal p) {
                return switch (p.user()) {
                    case "ann" -> List.of(Map.of("id", "a1", "rule", "r1", "title", "Figure breach", "severity", "critical", "stage", "raised", "message", "99% of limit"),
                            Map.of("id", "a2", "rule", "r2", "title", "Old", "severity", "low", "stage", "resolved"),
                            Map.of("id", "a3", "rule", "r3", "title", "Asleep", "severity", "high", "stage", "raised", "snoozedUntil", "2026-11-21T00:00:00Z"));
                    case "bob" -> List.of(Map.of("id", "b1", "rule", "r9", "title", "Bob only", "severity", "medium", "stage", "raised"));
                    default -> List.of();
                };
            }

            public List<com.ash.drishtiplatform.framework.server.approvals.ApprovalQueue.Entry> inbox(Principal p) {
                var mine = new com.ash.drishtiplatform.api.kernel.approvals.ApprovalSource.Item("sutra", "s1", "Change X", "bob", Instant.parse("2026-11-20T10:00:00Z"), "pending", "", null,
                        true, false, false, "/approvals", null, null, null);
                var own = new com.ash.drishtiplatform.api.kernel.approvals.ApprovalSource.Item("sutra", "s2", "My own", "ann", Instant.parse("2026-11-20T10:00:00Z"), "pending", "", null,
                        false, true, true, "/approvals", null, null, null);
                return p.user().equals("ann") ? List.of(new com.ash.drishtiplatform.framework.server.approvals.ApprovalQueue.Entry(mine, "Sutra", "screens", false, 0),
                        new com.ash.drishtiplatform.framework.server.approvals.ApprovalQueue.Entry(own, "Sutra", "screens", false, 0)) : List.of();
            }

            public List<Map<String, Object>> pinned(Principal p) {
                return p.user().equals("ann") ? List.of(Map.of("kind", "trade", "id", "T-1"), Map.of("kind", "desk", "id", "DESK-A")) : List.of();
            }
        };
    }

    @Test
    void needsYouAndPinnedAreTheCallersOwnAndNeverAnotherPersons() {
        BusinessDates dates = new BusinessDates(new BusinessDateProperties(null, "UTC", null, "2026-11-20"), Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC));
        HomeTables t = new HomeTables(new HomeProperties(true, null, data.toString(), null, null, null), new HomeStore(data, 30),
                new HomeClock(dates, Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC)), List.of(), List.of(), ChangeEngineHost.NOT_HOSTED, List::of,
                (who, kind) -> true, personal());
        HomeDefinition d = fixtureCatalogue().find("desk-lead").orElseThrow();
        Principal ann = new Principal("ann", List.of("desk-lead"));
        Principal bob = new Principal("bob", List.of("desk-lead"));
        Principal eve = new Principal("eve", List.of("desk-lead"));

        List<Map<String, Object>> a = t.rows("home_needs", ann, d).orElseThrow();
        assertEquals(2, a.size(), "the raised alert and the approval to decide; not the resolved, the snoozed or her own item: " + a);
        assertEquals("high", a.get(0).get("SEVERITY"));
        assertTrue(String.valueOf(a.get(0).get("MESSAGE")).startsWith("Alert: Figure breach"));
        assertEquals("Approve: Change X (from bob)", a.get(1).get("MESSAGE"));
        List<Map<String, Object>> b = t.rows("home_needs", bob, d).orElseThrow();
        assertEquals(1, b.size());
        assertTrue(String.valueOf(b.get(0).get("MESSAGE")).contains("Bob only"));
        assertEquals(List.of(), t.rows("home_needs", eve, d).orElseThrow());

        assertEquals(List.of(Map.of("KIND", "trade", "ID", "T-1"), Map.of("KIND", "desk", "ID", "DESK-A")), t.rows("home_pinned", ann, d).orElseThrow());
        assertEquals(List.of(), t.rows("home_pinned", bob, d).orElseThrow());
    }
}

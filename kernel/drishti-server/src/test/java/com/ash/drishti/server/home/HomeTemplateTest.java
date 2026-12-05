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

import com.ash.drishti.kernel.api.home.HomeDefinition;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The generic Home template (docs/architecture/ROLE_HOME_SUTRAS.md 6) over the real files of {@code config/homes}: every one of the twelve Homes (all are templated), every
 * layout, compiles with the real Rachana registry with every table present and with none; a panel whose table is absent is left out and its
 * area re-flowed; the large picture names the same areas; the painter hints (dense, tiles, line, chips, drawn cells) are written; nothing in
 * the template or the kernel's panels names a domain.
 */
@Tag("module")
@Tag("module-genomics")
class HomeTemplateTest {

    @TempDir Path data;

    HomeCatalogue catalogue() {
        return new HomeCatalogue(new HomeProperties(true, RoleHomesTest.homes().toString(), data.toString(), RoleHomesTest.ROLES, "17:00", 30), RoleHomesTest.shipped());
    }

    @ParameterizedTest
    @CsvSource({"risk-manager", "trader", "operations", "risk-officer", "credit-officer", "desk-head", "risk-controller", "quant", "market-data", "economist",
            "administrator", "genomicist"})
    void everyLayoutCompilesWithEveryTableAndWithNone(String home) throws IOException {
        HomeCatalogue c = catalogue();
        assertEquals(Map.of(), c.faults());
        HomeDefinition d = c.find(home).orElseThrow();
        assertTrue(d.templated());
        Path empty = Files.createDirectories(data.resolve("no-sutras"));
        try (com.ash.drishti.rachana.SutraRegistry r = new com.ash.drishti.rachana.SutraRegistry(new com.ash.drishti.rachana.RachanaProperties(
                List.of(empty.toString()), false, null, null, null, null, null, null, null, null), com.ash.drishti.rachana.LiveCompiler.current())) {
            for (String layout : d.layouts().keySet()) {
                HomeTemplate.Built all = HomeTemplate.build(d, layout, c.panels(), t -> true, m -> true);
                assertEquals("home-" + home, r.check(HomeComposer.stripData(all.sutraText())).name(), home + " " + layout);
                @SuppressWarnings("unchecked")
                Map<String, Map<String, Object>> at = (Map<String, Map<String, Object>>) all.hints().get("place");
                assertTrue(at.get("exceptions").get("open") instanceof String, "rows open their command (place.open, filled by the composer)");
                assertTrue(all.panels().size() >= 6, home + " " + layout + " shows at least six panels with its data: " + all.panels());
                assertEquals(HomeTemplate.STATUS, all.panels().get(0));
                assertEquals(HomeTemplate.LAUNCH, all.panels().get(all.panels().size() - 1));
                HomeTemplate.Built none = HomeTemplate.build(d, layout, c.panels(), t -> false, m -> false);
                assertTrue(none.panels().isEmpty(), "no table present: no panel");
                HomeTemplate.Built some = HomeTemplate.build(d, layout, c.panels(), t -> t.equals("home_status") || t.equals("home_exceptions"), m -> true);
                r.check(HomeComposer.stripData(some.sutraText()));
                assertEquals(List.of(HomeTemplate.STATUS, "exceptions"), some.panels());
            }
        }
    }

    /** One way: every templated Home, in every layout, shows the person's own (needs you) and the visit (since you were here). */
    @ParameterizedTest
    @CsvSource({"risk-manager", "trader", "operations", "risk-officer", "credit-officer", "desk-head", "risk-controller", "quant", "market-data", "economist",
            "administrator", "genomicist"})
    void everyLayoutCarriesNeedsYouAndTheVisit(String home) {
        HomeCatalogue c = catalogue();
        HomeDefinition d = c.find(home).orElseThrow();
        for (String layout : d.layouts().keySet()) {
            List<String> ids = HomeTemplate.build(d, layout, c.panels(), t -> true, m -> true).panels();
            assertTrue(ids.contains("needs") && ids.contains("activity") && ids.contains("exceptions"), home + " " + layout + ": " + ids);
        }
    }

    /**
     * The fold budget's static half (the browser half is test_home_template_browser.py): 6 to 10 KPIs, every layout between 6 and 16 panels with
     * its data (not sparse, not cluttered), the large picture wider than the main one, and no area holding more than four panels.
     */
    @ParameterizedTest
    @CsvSource({"risk-manager", "trader", "operations", "risk-officer", "credit-officer", "desk-head", "risk-controller", "quant", "market-data", "economist",
            "administrator", "genomicist"})
    void theFoldBudgetHoldsInBothDirections(String home) {
        HomeCatalogue c = catalogue();
        HomeDefinition d = c.find(home).orElseThrow();
        int kpis = d.measures().kpis().size();
        assertTrue(kpis >= 6 && kpis <= 10, home + " has " + kpis + " KPIs: 6 to 10");
        for (String layout : d.layouts().keySet()) {
            HomeTemplate.Built b = HomeTemplate.build(d, layout, c.panels(), t -> true, m -> true);
            assertTrue(b.panels().size() >= 6 && b.panels().size() <= 16, home + " " + layout + ": " + b.panels());
            @SuppressWarnings("unchecked")
            Map<String, Object> large = (Map<String, Object>) b.hints().get("large");
            assertTrue(large != null && ((List<?>) large.get("columns")).size() > ((List<?>) d.layouts().get(layout).get("columns")).size(),
                    home + " " + layout + " spreads wider from 1600 px");
            @SuppressWarnings("unchecked")
            Map<String, Object> byArea = (Map<String, Object>) d.layouts().get(layout).get("panels");
            byArea.forEach((a, ps) -> assertTrue(((List<?>) ps).size() <= 4, home + " " + layout + " area " + a + " stacks too much"));
        }
    }

    @Test
    void anAbsentPanelGivesItsAreaToItsNeighbourAndTheLargePictureFollows() {
        HomeCatalogue c = catalogue();
        HomeDefinition d = c.find("risk-manager").orElseThrow();
        HomeTemplate.Built b = HomeTemplate.build(d, "cockpit", c.panels(), t -> !t.equals("home_exposure"), m -> true);
        assertFalse(b.panels().contains("exposure"));
        assertTrue(b.sutraText().contains("desks desks side"), "the counterparties area went to the desks: " + b.sutraText());
        @SuppressWarnings("unchecked")
        Map<String, Object> large = (Map<String, Object>) b.hints().get("large");
        assertTrue(String.valueOf(large.get("areas")).contains("desks desks side days"), String.valueOf(large));
        assertEquals("compact", b.hints().get("density"));
        @SuppressWarnings("unchecked")
        Map<String, Map<String, Object>> place = (Map<String, Map<String, Object>>) b.hints().get("place");
        assertEquals("tiles", place.get("kpis").get("present"));
        assertEquals("line", place.get("status").get("present"));
        assertEquals("chips", place.get("launch").get("present"));
        assertEquals(Map.of("Change", "toned", "30d", "spark", "Use", "bullet"), place.get("desk-limits").get("draw"));
    }

    @Test
    void aPanelWhoseMnemonicIsOffIsLeftOut() {
        HomeCatalogue c = catalogue();
        HomeDefinition d = c.find("risk-manager").orElseThrow();
        HomeTemplate.Built b = HomeTemplate.build(d, null, c.panels(), t -> true, m -> !m.equals("VAR"));
        assertFalse(b.panels().contains("desk-limits"));
        assertFalse(b.panels().contains("backtest"));
        assertTrue(b.panels().contains("exposure"));
    }

    /** The template and the kernel's panels are domain-neutral: no measure, engine or business word of a module (the genomics Home proves it later). */
    @Test
    void theKernelsPanelsNameNoDomain() throws IOException {
        String core = Files.readString(RoleHomesTest.homes().resolve("core/core.panels.yaml"));
        for (String word : List.of("VaR", "VAR", "desk", "counterparty", "P&L", "trade", "book")) {
            assertFalse(core.contains(word), "the kernel's panels say " + word);
        }
        assertEquals(Set.of(), c(catalogue().panels().keySet()));
    }

    private static Set<String> c(Set<String> names) {
        return names.stream().filter(n -> !n.matches("[a-z][a-z0-9-]*")).collect(java.util.stream.Collectors.toSet());
    }

    @Test
    void aHomeNamingAnUnknownPanelIsAFault() throws IOException {
        Path dir = Files.createDirectories(data.resolve("homes/x"));
        Files.writeString(dir.resolve("x.panels.yaml"), "panels:\n  one:\n    tables: [home_status]\n    sutra: { kind: table, rows: \"$.home_status\" }\n");
        Files.writeString(dir.resolve("a.home.yaml"), "home: aa\ntitle: A\ntemplate: home@1\nlayouts:\n  one: { areas: [\"x\"], panels: { x: [one] } }\n");
        Files.writeString(dir.resolve("b.home.yaml"), "home: bb\ntitle: B\ntemplate: home@1\nlayouts:\n  one: { areas: [\"x\"], panels: { x: [nope] } }\n");
        HomeCatalogue c = new HomeCatalogue(new HomeProperties(true, data.resolve("homes").toString(), data.toString(), Map.of(), null, null));
        assertTrue(c.find("aa").isPresent());
        assertTrue(c.find("bb").isEmpty());
        assertEquals(1, c.faults().size());
    }
}

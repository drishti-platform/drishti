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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Design D7, the gap the review found: a fragment's doc {@code aggregates:} (Rachana 1.4.0 doc schema) says which figures the fragment adds up itself, and a fragment
 * that sums, averages or chooses a sum over a figure no contract calls additive is refused (RGK-114) as an expression's {@code sum(...)} is; counts, minima and
 * maxima pass.
 */
@Tag("kernel")
class GenUiDocAggregatesTest {

    private static Runnable libraries;

    @org.junit.jupiter.api.BeforeAll
    static void offerTheLibrariesUsed() {
        libraries = GenUiTestLibraries.open();
    }

    @org.junit.jupiter.api.AfterAll
    static void restoreTheLibraries() {
        libraries.run();
    }

    private static final Principal WHO = new Principal("ann", List.of());
    private static final GenUiCatalogue CATALOGUE = new GenUiCatalogue(GenUiSource.live(p -> null));

    private static GenUiCheck check(boolean risk, Boolean additive) {
        List<GenUiData.Col> cols = List.of(new GenUiData.Col("CLASS", "text", null, null, false, null), new GenUiData.Col("REGION", "text", null, null, false, null),
                new GenUiData.Col("MV", "number", null, null, false, additive), new GenUiData.Col("NAV", "number", null, null, false, additive));
        List<GenUiData.Table> tables = List.of(new GenUiData.Table("alloc", "Allocation", "", null, false, true, risk ? "risk" : "plain", risk, cols));
        return GenUiAskCard.checker(tables, CATALOGUE, com.ash.drishtiplatform.framework.rachana.LiveCompiler.of(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.compiler()));
    }

    private static String sutra(String lib, String panel) {
        return "rachana: 1.3\nsutra: agg-case\nversion: 1\ndoc:\n  summary: One panel over the allocation.\n  description: \"Answers the question: what is the allocation?\"\n"
                + "libraries: [" + lib + "]\ndata:\n  alloc: { table: alloc }\npanels:\n" + panel + "\n";
    }

    private static final String DONUT = sutra("finance@1", "  - use: finance/allocation-donut@1\n    with: { rows: { from: \"$.alloc\", columns: { label: CLASS, value: MV } } }");
    private static final String PERF = sutra("finance@1", "  - use: finance/performance-chart@1\n    with: { rows: { from: \"$.alloc\", columns: { date: CLASS, value: MV } } }");
    private static final String PIVOT_SUM = sutra("core@1", "  - use: core/pivot-table@1\n    with: { rows: \"$.alloc\", by: CLASS, across: REGION, value: MV }");
    private static final String PIVOT_MAX = sutra("core@1", "  - use: core/pivot-table@1\n    with: { rows: \"$.alloc\", by: CLASS, across: REGION, value: MV, agg: max }");
    private static final String DRILL = sutra("core@1", "  - use: core/drill-table@1\n    with:\n      rows: \"$.alloc\"\n      levels: [CLASS]\n"
            + "      columns: [{ label: Class, bind: \"@.CLASS\" }, { label: Value, bind: \"@.MV\", fmt: amount0, total: true }]");

    private static List<String> codes(Map<String, Object> r) {
        List<String> out = new ArrayList<>();
        for (Object p : (List<?>) r.get("problems")) {
            Map<?, ?> m = (Map<?, ?>) p;
            if ("error".equals(m.get("severity"))) {
                out.add(m.get("code") + " " + m.get("path"));
            }
        }
        return out;
    }

    @Test
    void aFragmentThatSumsANonAdditiveFigureItselfIsRefused() {
        assertThat(codes(check(true, null).verify(WHO, DONUT))).contains("RGK-114 /panels/0/with/rows/columns/value");
        assertThat(codes(check(true, false).verify(WHO, DONUT))).contains("RGK-114 /panels/0/with/rows/columns/value");
    }

    @Test
    void anAdditiveFigureAndATableThatIsNotRiskPass() {
        assertThat(codes(check(true, true).verify(WHO, DONUT))).doesNotContain("RGK-114 /panels/0/with/rows/columns/value");
        assertThat(codes(check(false, null).verify(WHO, DONUT))).doesNotContain("RGK-114 /panels/0/with/rows/columns/value");
    }

    @Test
    void minimumAndMaximumOfAFragmentAreAllowed() {
        assertThat(codes(check(true, null).verify(WHO, PERF))).as("min and max of rows.value").noneMatch(c -> c.startsWith("RGK-114"));
    }

    @Test
    void aPivotsChosenAggregateIsJudgedByItsChoice() {
        assertThat(codes(check(true, null).verify(WHO, PIVOT_SUM))).contains("RGK-114 /panels/0/with/value");
        assertThat(codes(check(true, null).verify(WHO, PIVOT_MAX))).noneMatch(c -> c.startsWith("RGK-114"));
        assertThat(codes(check(true, true).verify(WHO, PIVOT_SUM))).noneMatch(c -> c.startsWith("RGK-114"));
    }

    @Test
    void aTotalColumnOfADrillTableIsAnAggregateToo() {
        assertThat(codes(check(true, null).verify(WHO, DRILL))).contains("RGK-114 /panels/0/with/columns/1/bind");
        assertThat(codes(check(true, true).verify(WHO, DRILL))).noneMatch(c -> c.startsWith("RGK-114"));
    }
}

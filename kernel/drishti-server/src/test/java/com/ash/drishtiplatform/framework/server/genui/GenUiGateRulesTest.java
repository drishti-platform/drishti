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
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The GenUI gate (i9c), findings M1 (one YAML reader, aliases off) and M2 (D7 is an allow-list, a panel's own source is judged). */
@Tag("kernel")
class GenUiGateRulesTest {

    private static final Principal WHO = new Principal("ann", List.of());
    private static final GenUiCatalogue CATALOGUE = new GenUiCatalogue(GenUiSource.live(p -> null));

    private static GenUiCheck check() {
        List<GenUiData.Col> cols = List.of(new GenUiData.Col("CLASS", "text", null, null, false, null), new GenUiData.Col("VAR", "number", null, null, false, null),
                new GenUiData.Col("QTY", "number", null, null, false, null));
        List<GenUiData.Table> tables = List.of(new GenUiData.Table("risk_t", "Risk", "", null, false, true, "risk", true, cols));
        return GenUiAskCard.checker(tables, CATALOGUE, com.ash.drishtiplatform.framework.rachana.LiveCompiler.of(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.compiler()));
    }

    private static List<String> codes(Map<String, Object> r) {
        List<String> out = new ArrayList<>();
        for (Object p : (List<?>) r.get("problems")) {
            Map<?, ?> m = (Map<?, ?>) p;
            if ("error".equals(m.get("severity"))) {
                out.add(String.valueOf(m.get("code")));
            }
        }
        return out;
    }

    private static String bomb() {
        StringBuilder sb = new StringBuilder("rachana: 1.3\nsutra: bomb\nversion: 1\npanels: []\nl0: &a0 [x, x, x, x]\n");
        for (int i = 1; i <= 12; i++) {
            sb.append("l").append(i).append(": &a").append(i).append(" [*a").append(i - 1).append(", *a").append(i - 1).append(", *a").append(i - 1).append(", *a")
                    .append(i - 1).append("]\n");
        }
        return sb.toString();
    }

    @Test
    void aliasesAreNotExpandedAndAnAliasBombIsNotASutra() {
        String text = bomb();
        assertThat(text.length()).isLessThan(1000);
        Map<String, Object> r = assertTimeoutPreemptively(Duration.ofSeconds(3), () -> check().verify(WHO, text));
        assertThat(r.get("ok")).isEqualTo(false);
        assertThat(codes(r)).contains("RGK-102");
    }

    @Test
    void duplicateKeysAreRefused() {
        String text = "rachana: 1.3\nsutra: a\nsutra: b\nversion: 1\npanels: []\n";
        Map<String, Object> r = check().verify(WHO, text);
        assertThat(r.get("ok")).isEqualTo(false);
        assertThat(codes(r)).as("the Rachana parser names the repeated key").contains("RCH-2020");
    }

    private static String board(String title, String panelExtra) {
        return "rachana: 1.3\nsutra: d7\nversion: 1\nlibraries: [core@1]\ntitle: { id: \"" + title + "\" }\ndata:\n  r: { table: risk_t }\npanels:\n" + panelExtra;
    }

    @Test
    void everyAggregateButTheAdditiveSafeOnesIsRefusedOverARiskFigure() {
        for (String fn : List.of("mean", "weighted_avg", "sumproduct", "sumsq", "product", "geomean", "harmean", "trimmean", "avedev", "devsq", "var", "var_samp",
                "stddev_samp", "quantile", "percentile_exc", "iqr", "sum", "avg", "range", "count_once", "string_agg")) {
            String text = board("'x ' & text(" + fn + "($.r, @.VAR))", "  - { use: core/key-figure@1, with: { value: \"1\" } }\n");
            assertThat(codes(check().verify(WHO, text))).as(fn + "(...) over a risk figure").contains("RGK-114");
        }
        for (String agg : List.of("mean", "geomean", "sumproduct", "trimmean", "weighted_avg")) {
            String text = board("'x'", "  - { use: core/pivot-table@1, agg: " + agg + ", with: { rows: \"$.r\", by: CLASS, value: VAR } }\n");
            assertThat(codes(check().verify(WHO, text))).as("agg: " + agg).contains("RGK-114");
        }
    }

    @Test
    void theAdditiveSafeAggregatesAreAllowed() {
        for (String fn : List.of("count", "count_distinct", "distinct", "nmiss", "min", "max", "first", "last", "mode")) {
            String text = board("'x ' & text(" + fn + "($.r, @.VAR))", "  - { use: core/key-figure@1, with: { value: \"1\" } }\n");
            assertThat(codes(check().verify(WHO, text))).as(fn).doesNotContain("RGK-114");
        }
    }

    @Test
    void aPanelsOwnSourceTableIsJudgedLikeAnAlias() {
        String own = "rachana: 1.3\nsutra: own\nversion: 1\nlibraries: [core@1]\ntitle: { id: \"'x'\" }\npanels:\n"
                + "  - { use: core/key-figure@1, source: { table: risk_t }, with: { value: \"text(trimmean(@.VAR))\" } }\n";
        assertThat(codes(check().verify(WHO, own))).contains("RGK-114");
        String sum = own.replace("trimmean(@.VAR)", "sum(@.VAR)");
        assertThat(codes(check().verify(WHO, sum))).contains("RGK-114");
        String agg = "rachana: 1.3\nsutra: own\nversion: 1\nlibraries: [core@1]\ntitle: { id: \"'x'\" }\npanels:\n"
                + "  - { use: core/pivot-table@1, source: { table: risk_t }, agg: mean, with: { by: CLASS, value: VAR } }\n";
        assertThat(codes(check().verify(WHO, agg))).contains("RGK-114");
        String max = sum.replace("sum(@.VAR)", "max(@.VAR)");
        assertThat(codes(check().verify(WHO, max))).doesNotContain("RGK-114");
    }
}

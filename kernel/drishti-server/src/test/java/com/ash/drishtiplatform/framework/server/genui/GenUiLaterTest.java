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
import java.lang.reflect.Method;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The i9d hardening items of the GenUI gate: L1 (per-user bounded attempts), L2 (a use: anywhere), L3 (plain parser answers), L4 (no event route), L5 (unique violations only). */
@Tag("kernel")
class GenUiLaterTest {

    private static final GenUiCatalogue CATALOGUE = new GenUiCatalogue(GenUiSource.live(p -> null));

    private static GenUiCheck check() {
        List<GenUiData.Col> cols = List.of(new GenUiData.Col("CLASS", "text", null, null, false, null));
        List<GenUiData.Table> tables = List.of(new GenUiData.Table("risk_t", "Risk", "", null, false, true, "risk", true, cols));
        return GenUiAskCard.checker(tables, CATALOGUE, com.ash.drishtiplatform.framework.rachana.LiveCompiler.of(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.compiler()));
    }

    private static int n(Map<String, Object> r) {
        return (Integer) ((Map<?, ?>) r.get("attempt")).get("n");
    }

    private static String named(String name) {
        return "rachana: 1.3\nsutra: " + name + "\nversion: 1\npanels:\n  - use: nowhere/x@1\n";
    }

    @Test
    void oneCallersNamesNeverClearAnotherCallersCountsAndAreBounded() {
        GenUiCheck c = check();
        Principal ann = new Principal("ann", List.of());
        Principal bob = new Principal("bob", List.of());
        assertThat(n(c.check(bob, named("mine")))).isEqualTo(1);
        for (int i = 0; i < 300; i++) {
            c.check(ann, named("n" + i));
        }
        assertThat(n(c.check(bob, named("mine")))).as("ann's flood leaves bob's count alone").isEqualTo(2);
        assertThat(n(c.check(ann, named("n0")))).as("ann's oldest names were dropped: a bounded map").isEqualTo(1);
        assertThat(n(c.check(ann, named("n299")))).as("a recent name keeps its count").isEqualTo(2);
    }

    @Test
    void aUseKeyAnywhereUnderTheRootIsJudged() {
        String text = "rachana: 1.3\nsutra: u\nversion: 1\npanels: []\ntabs:\n  - label: x\n    body:\n      use: nowhere/at-all@1\n";
        List<String> codes = new ArrayList<>();
        for (Object p : (List<?>) check().verify(new Principal("ann", List.of()), text).get("problems")) {
            codes.add(String.valueOf(((Map<?, ?>) p).get("code")));
        }
        assertThat(codes).contains("RGK-121");
    }

    @Test
    void aParserAnswerNamesNoFunctionListAndNoModule() {
        assertThat(GenUiCheck.plain("unknown function 'zz'; known: abs, avg, sum")).isEqualTo("unknown function 'zz'");
        assertThat(GenUiCheck.plain("the function 'var_x' is off: its module 'banking' is not running on this server")).isEqualTo("unknown function 'var_x'")
                .doesNotContain("banking");
        assertThat(GenUiCheck.plain(null)).isEmpty();
    }

    @Test
    void boardsHaveNoEventRouteAndTheBoardViewTakesNoEvents() throws Exception {
        for (Class<?> k : List.of(GenUiBoardController.class, GenUiDataController.class, GenUiController.class, GenUiAskController.class)) {
            for (Method m : k.getDeclaredMethods()) {
                for (var a : m.getAnnotations()) {
                    String mapping = a.toString().toLowerCase(java.util.Locale.ROOT);
                    if (mapping.contains("mapping")) {
                        assertThat(mapping).as(k.getSimpleName() + "." + m.getName()).doesNotContain("event").doesNotContain("fire").doesNotContain("/run").doesNotContain("action");
                    }
                }
            }
        }
        List<String> publics = new ArrayList<>();
        for (Method m : GenUiBoardView.class.getDeclaredMethods()) {
            if (java.lang.reflect.Modifier.isPublic(m.getModifiers())) {
                publics.add(m.getName());
            }
        }
        assertThat(publics).as("the board view only draws (a board, or an application page): review ScreenWire's raw-payload rule before it gains an event method").containsExactlyInAnyOrder("view", "viewOf");
    }

    @Test
    void onlyAUniqueViolationIsAVersionClash() {
        assertThat(GenUiBoards.clash(new SQLException("dup", "23505"))).isTrue();
        assertThat(GenUiBoards.clash(new SQLException("x", "", 2067))).isTrue();
        assertThat(GenUiBoards.clash(new SQLException("x", "", 1555))).isTrue();
        assertThat(GenUiBoards.clash(new SQLException("NOT NULL constraint failed: a.b", "23502"))).isFalse();
        assertThat(GenUiBoards.clash(new SQLException("NOT NULL constraint failed", "", 19))).isFalse();
    }
}

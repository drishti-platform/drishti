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
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.rachana.el.FunctionProvider;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Certain fixes on {@code check_sutra}: offered on a check only, for a short text with few problems, attached to the compiler's own problems as
 * the caller reads them, and never naming (or being changed by) a function a module provides: a closer or tying name the caller may not see
 * neither appears in a fix nor changes which fix is given.
 */
@Tag("kernel")
class GenUiFixesTest {

    private static final String MODULE = "fixmod";
    private static final Principal OUTSIDER = new Principal("outsider", List.of());
    private static final Principal INSIDER = new Principal("insider", List.of());

    private static final GenUiVisibility.Access ACCESS = new GenUiVisibility.Access() {
        @Override
        public boolean moduleOn(String module) {
            return true;
        }

        @Override
        public boolean moduleAllowed(Principal who, String module) {
            return !module.equals(MODULE) || who.user().equals(INSIDER.user());
        }

        @Override
        public String moduleOfPack(String pack) {
            return null;
        }

        @Override
        public boolean packVisible(Principal who, String pack) {
            return true;
        }
    };

    private static GenUiCheck check() {
        List<GenUiData.Table> tables = List.of(new GenUiData.Table("pos_t", "Positions", "", null, false, true, "pos", false,
                List.of(new GenUiData.Col("CLASS", "text", null, null, false, null))));
        return new GenUiCheck(who -> tables, new GenUiCatalogue(GenUiSource.live(p -> null)), new GenUiVisibility(ACCESS), 1000);
    }

    /** The module's functions: one a typo is closer to than to anything else, one that ties with a Core function at the same distance. */
    private static Runnable start() {
        return DrishtiRachana.addFunctions(MODULE, new FunctionProvider() {
            @Override
            public String source() {
                return "module " + MODULE;
            }

            @Override
            public List<Provided> functions() {
                return List.of(new Provided("fixsecretfn", 1, 1, "a", "scalar", "d", "", (args, ctx) -> 1),
                        new Provided("lowra", 1, 1, "a", "scalar", "d", "", (args, ctx) -> 1));
            }
        });
    }

    private static String board(String panels) {
        return "rachana: " + DrishtiRachana.LEVEL + "\nsutra: fixes\nversion: 1\ntitle: { id: \"'x'\" }\npanels:\n" + panels;
    }

    private static String metric(String value) {
        return "  - { id: m, kind: metric, title: M, value: \"" + value + "\" }\n";
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> problems(Map<String, Object> r) {
        return (List<Map<String, Object>>) r.get("problems");
    }

    /** Each fix as {@code code -> text}. */
    @SuppressWarnings("unchecked")
    private static List<String> fixes(Map<String, Object> r) {
        List<String> out = new ArrayList<>();
        for (Map<String, Object> p : problems(r)) {
            if (p.get("fix") instanceof List<?> l) {
                for (Object e : l) {
                    out.add(p.get("code") + " -> " + ((Map<String, Object>) e).get("text"));
                }
            }
        }
        return out;
    }

    private static Map<String, Object> comparable(Map<String, Object> r) {
        Map<String, Object> out = new LinkedHashMap<>(r);
        out.remove("attempt");
        return out;
    }

    @SuppressWarnings("unchecked")
    private static String applied(String text, Map<String, Object> r) {
        for (Map<String, Object> p : problems(r)) {
            if (p.get("fix") instanceof List<?> l && !l.isEmpty()) {
                Map<String, Object> e = (Map<String, Object>) l.get(0);
                Map<String, Object> range = (Map<String, Object>) e.get("range");
                int from = (Integer) ((Map<String, Object>) range.get("start")).get("offset");
                int to = (Integer) ((Map<String, Object>) range.get("end")).get("offset");
                return text.substring(0, from) + e.get("text") + text.substring(to);
            }
        }
        return text;
    }

    @Test
    void aCheckOffersTheCertainFixAndItRepairsTheProblem() {
        String text = board("  - { id: m, kind: metrc, title: M, value: \"1\" }\n");
        Map<String, Object> r = check().check(OUTSIDER, text);
        assertThat(fixes(r)).containsExactly("RCH-2021 -> metric");
        assertThat(check().check(OUTSIDER, applied(text, r)).get("ok")).isEqualTo(true);
    }

    @Test
    void aPublishVerifyOffersNoFix() {
        String text = board("  - { id: m, kind: metrc, title: M, value: \"1\" }\n");
        assertThat(fixes(check().verify(OUTSIDER, text))).isEmpty();
    }

    @Test
    void noFixPastTwentyProblemsOrSixteenKilobytes() {
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < GenUiCheck.FIX_PROBLEMS + 1; i++) {
            many.append("  - { id: m").append(i).append(", kind: metrc, title: M, value: \"1\" }\n");
        }
        assertThat(fixes(check().check(OUTSIDER, board(many.toString())))).as("21 problems").isEmpty();
        String big = board("  - { id: m, kind: metrc, title: M, value: \"1\" }\n") + "# " + "x".repeat(GenUiCheck.FIX_BYTES) + "\n";
        assertThat(big.length()).isLessThan(GenUiCheck.MAX_BYTES);
        assertThat(fixes(check().check(OUTSIDER, big))).as("over 16 KB").isEmpty();
        assertThat(fixes(check().check(OUTSIDER, board("  - { id: m, kind: metrc, title: M, value: \"1\" }\n")))).as("the same problem, short").isNotEmpty();
    }

    @Test
    void aFixNeverNamesAFunctionAModuleProvidesEvenToItsEntitledCaller() {
        String text = board(metric("fixsecretfm(1)"));
        Runnable stop = start();
        try {
            assertThat(fixes(check().check(INSIDER, text))).isEmpty();
            assertThat(check().check(INSIDER, text).toString()).doesNotContain("fixsecretfn");
        } finally {
            stop.run();
        }
    }

    @Test
    void aCloserHiddenNameChangesNoAnswer() {
        String text = board(metric("fixsecretfm(1)"));       // the module's function is the only name near: a fix would name it
        Map<String, Object> absentOut = comparable(check().check(OUTSIDER, text));
        Map<String, Object> absentIn = comparable(check().check(INSIDER, text));
        Runnable stop = start();
        try {
            assertThat(comparable(check().check(OUTSIDER, text))).isEqualTo(absentOut);
            assertThat(comparable(check().check(INSIDER, text))).as("not even the entitled caller is told").isEqualTo(absentIn);
            assertThat(absentOut.toString()).doesNotContain("fixsecretfn").doesNotContain(MODULE);
        } finally {
            stop.run();
        }
    }

    @Test
    void aTyingHiddenNameChangesNoAnswer() {
        String text = board(metric("lowr('A')"));            // 'lower' and the module's 'lowra' are one letter away: a tie gives no certain fix
        Map<String, Object> absent = comparable(check().check(OUTSIDER, text));
        assertThat(fixes(absent)).containsExactly("RCH-2101 -> lower");
        Runnable stop = start();
        try {
            assertThat(comparable(check().check(OUTSIDER, text))).isEqualTo(absent);
            assertThat(comparable(check().check(INSIDER, text))).as("the entitled caller: the same fix, the module's name refused").isEqualTo(absent);
        } finally {
            stop.run();
        }
    }

    @Test
    void theKitsRulesAndThePlanGetNoFixAndNoEditPassesTheText() {
        String text = "rachana: " + DrishtiRachana.LEVEL + "\nsutra: fixes\nversion: 1\ntitle: { id: \"'x'\" }\ndata:\n  q: { table: pos_tt }\npanels:\n"
                + "  - { id: m, kind: metrc, title: M, value: \"1\" }\n";
        Map<String, Object> r = check().check(OUTSIDER, text);
        for (Map<String, Object> p : problems(r)) {
            String code = String.valueOf(p.get("code"));
            if (code.startsWith("RGK-")) {
                assertThat(p).as(code + " is the kit's own").doesNotContainKey("fix");
            }
            if (p.get("fix") instanceof List<?> l) {
                @SuppressWarnings("unchecked") Map<String, Object> range = (Map<String, Object>) ((Map<String, Object>) l.get(0)).get("range");
                @SuppressWarnings("unchecked") int end = (Integer) ((Map<String, Object>) range.get("end")).get("offset");
                assertThat(end).as("an edit within the caller's text (not the match: the check appends)").isLessThanOrEqualTo(text.length());
            }
        }
        assertThat(fixes(r)).contains("RCH-2021 -> metric");
    }

    @Test
    void aProblemWithAFixKeepsItsPlainWords() {
        String text = board(metric("lowr('A')"));
        Map<String, Object> r = check().check(OUTSIDER, text);
        assertThat(fixes(r)).isNotEmpty();
        assertThat(r.toString()).doesNotContain("known:");
        for (Map<String, Object> p : problems(r)) {
            assertThat(String.valueOf(p.get("message"))).isEqualTo(GenUiCheck.plain(String.valueOf(p.get("message"))));
        }
    }
}

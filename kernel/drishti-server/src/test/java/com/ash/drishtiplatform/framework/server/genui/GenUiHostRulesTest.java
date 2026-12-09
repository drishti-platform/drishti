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

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * RGK-131..134 as the Rachana kit's checker gives them (its tools/sajha/tests/test_check_cases.py, the same Sutras and pointers): a generated
 * Sutra asks for no page, no chrome mode, opens nothing over its host and uses Core's panel kinds only, whatever level it declares.
 */
@Tag("kernel")
class GenUiHostRulesTest {

    private static final String BASE = "rachana: %s\nsutra: gen\nversion: 1\nlibraries: [core@1]\n%s\npanels:\n%s\n";
    private static final String OK_PANELS = """
              - { id: t, kind: table, title: T, rows: [{a: 1}], columns: [{label: A, bind: "@.a"}] }
              - { id: g, kind: group, panels: [ { id: m, kind: prose, text: hi } ] }""";

    private static List<String> got(String extra, String panels, String level) {
        org.yaml.snakeyaml.nodes.Node root = new org.yaml.snakeyaml.Yaml().compose(new java.io.StringReader(BASE.formatted(level, extra, panels)));
        GenUiProblems out = new GenUiProblems(root);
        GenUiHostRules.check((org.yaml.snakeyaml.nodes.MappingNode) root, out);
        return out.sorted().stream().map(p -> p.get("code") + " " + p.get("path")).sorted().toList();
    }

    @Test
    void aCleanGeneratedSutraGetsNone() {
        assertThat(got("", OK_PANELS, "1.4")).isEmpty();
    }

    @Test
    void aPageBlockAndItsChromeAreRefused() {
        assertThat(got("page: { title: x }", OK_PANELS, "1.4")).containsExactly("RGK-131 /page");
        assertThat(got("page: { chrome: bare }", OK_PANELS, "1.4")).containsExactly("RGK-131 /page", "RGK-132 /page/chrome");
    }

    @Test
    void overlaysAndTheOpenAndCloseEffectsAreRefusedWherever() {
        String panels = """
                  - { id: t, kind: table, title: T, rows: [{a: 1}], columns: [{label: A, bind: "@.a"}],
                      on: { row-click: [ { set: { state: p, to: "@.a" } }, { open: about } ] },
                      actions: [ { label: Go, do: [ { close: true } ] } ],
                      row-actions: [ { label: R, do: [ { open: x } ] } ] }""";
        assertThat(got("overlays: [ { id: about, kind: dialog, panels: [] } ]\npage: { tools: [ { id: n, label: N, do: [ { open: x } ] } ] }", panels, "1.4"))
                .contains("RGK-133 /overlays", "RGK-133 /panels/0/on/row-click/1", "RGK-133 /panels/0/actions/0/do/0",
                        "RGK-133 /panels/0/row-actions/0/do/0", "RGK-133 /page/tools/0/do/0");
    }

    @Test
    void hostKindsAreRefusedNestedAndAtLevel13() {
        String panels = """
                  - { id: a, kind: bi.report, title: R }
                  - { id: b, kind: links }
                  - { id: g, kind: group, panels: [ { id: p, kind: provenance } ] }
                  - { id: s, kind: tabs, each: "[1]", panels: [ { id: c, kind: bi.chart } ] }""";
        assertThat(got("", panels, "1.3")).containsExactly("RGK-134 /panels/0/kind", "RGK-134 /panels/1/kind", "RGK-134 /panels/2/panels/0/kind",
                "RGK-134 /panels/3/panels/0/kind");
    }

    @Test
    void theCheckRefusesThemAsTheCaller() {
        GenUiCheck check = new GenUiCheck(who -> List.of(), new GenUiCatalogue(GenUiSource.live(p -> null)), new GenUiVisibility(GenUiCheckCasesTest.ALL),
                com.ash.drishtiplatform.framework.rachana.LiveCompiler.of(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.compiler()), 50);
        Map<String, Object> r = check.verify(new Principal("case", List.of()), BASE.formatted("1.3", "page: { chrome: embed }", OK_PANELS));
        assertThat(((List<?>) r.get("problems")).stream().map(p -> String.valueOf(((Map<?, ?>) p).get("code"))))
                .contains("RGK-131", "RGK-132");
    }
}

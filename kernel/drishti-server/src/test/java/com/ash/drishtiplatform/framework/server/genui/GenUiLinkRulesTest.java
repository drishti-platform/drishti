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
 * Lane G1: a generated Sutra may be written at language level 1.4 (group, prose, alert, args, row actions, cell sub) and still writes no page, overlay, chrome,
 * host kind (RGK-131..134) and no link, link kind or entity address (RGK-135, the Rachana kit's {@code link_check}).
 */
@Tag("kernel")
class GenUiLinkRulesTest {

    private static final Principal WHO = new Principal("g1", List.of());

    private static GenUiCheck check() {
        return new GenUiCheck(who -> List.of(), new GenUiCatalogue(GenUiSource.live(p -> null)), new GenUiVisibility(GenUiCheckCasesTest.ALL),
                com.ash.drishtiplatform.framework.rachana.LiveCompiler.of(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.compiler()), 50);
    }

    private static List<String> rgk(String panels, String extra) {
        String text = "rachana: 1.4\nsutra: g1-board\nversion: 1\ndoc:\n  summary: A board of words.\n  description: \"Answers the question: what is this? Words only.\"\n"
                + extra + "panels:\n" + panels;
        Map<String, Object> r = check().verify(WHO, text);
        return ((List<?>) r.get("problems")).stream().map(p -> (Map<?, ?>) p).filter(p -> String.valueOf(p.get("code")).startsWith("RGK-13"))
                .map(p -> p.get("code") + " " + p.get("path")).sorted().toList();
    }

    @Test
    void aLevel14BoardOfGroupProseAndAlertChecksClean() {
        String text = """
                rachana: 1.4
                sutra: g1-clean
                version: 1
                doc:
                  summary: A board of words.
                  description: "Answers the question: what is this? Words only."
                args:
                  page: { type: integer, default: 1, min: 1 }
                panels:
                  - { id: note, kind: alert, is: info, text: "Page ${args.page}" }
                  - { id: words, kind: prose, title: Words, text: "**Bold** words" }
                  - { id: sets, kind: group, title: Sets, each: "[1, 2]", panels: [ { id: one, kind: prose, title: "", text: "item ${@}" } ] }
                """;
        Map<String, Object> r = check().verify(WHO, text);
        assertThat(r.get("problems")).as(String.valueOf(r.get("summary"))).isEqualTo(List.of());
        assertThat(r.get("ok")).isEqualTo(true);
    }

    @Test
    void thePageOverlaysChromeAndHostKindsStayRefusedAtLevel14() {
        assertThat(rgk("  - { id: n, kind: prose, text: hi }\n", "page: { title: x, chrome: bare }\noverlays: [ { id: about, kind: dialog, panels: [] } ]\n"))
                .contains("RGK-131 /page", "RGK-132 /page/chrome", "RGK-133 /overlays");
        assertThat(rgk("  - { id: r, kind: pivot.workbench, table: t }\n  - { id: b, kind: bi.report, report: daily }\n", ""))
                .containsExactly("RGK-134 /panels/0/kind", "RGK-134 /panels/1/kind");
    }

    @Test
    void aLinkKindOrAddressTheModelWritesIsRefused() {
        assertThat(rgk("  - { id: t, kind: prose, text: \"See ${link($.id, 'trade')}\" }\n", "")).contains("RGK-135 /panels/0/text");
        assertThat(rgk("  - { id: t, kind: prose, text: hi, link: { kind: trade, id: \"$.id\" } }\n", "")).contains("RGK-135 /panels/0/link");
        assertThat(rgk("  - { id: t, kind: prose, text: \"'https://drishti.example/v/trade/' + $.id\" }\n", "")).contains("RGK-135 /panels/0/text");
        assertThat(rgk("  - { id: t, kind: prose, text: \"See https://example.org/help\" }\n", "")).isEmpty();
    }
}

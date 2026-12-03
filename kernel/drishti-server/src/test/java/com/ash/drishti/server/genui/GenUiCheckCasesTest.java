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
package com.ash.drishti.server.genui;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.kernel.api.security.Principal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The two source checks must not drift: every case of {@code genui/check_cases.json} (one file, from the Rachana kit's check tests) runs
 * through {@link GenUiCheck} and must give exactly the error problems (code, JSON Pointer) the kit gives.
 */
class GenUiCheckCasesTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final GenUiVisibility.Access ALL = new GenUiVisibility.Access() {
        @Override
        public boolean moduleOn(String module) {
            return true;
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

    @Test
    void everySharedCaseChecksAsTheKitDoes() throws Exception {
        JsonNode file;
        try (InputStream in = getClass().getResourceAsStream("/genui/check_cases.json")) {
            file = JSON.readTree(in);
        }
        assertThat(file.get("cases").size()).isGreaterThanOrEqualTo(12);
        GenUiCatalogue catalogue = new GenUiCatalogue(GenUiSource.live(p -> null));
        for (JsonNode c : file.get("cases")) {
            String id = c.get("id").asText();
            List<GenUiData.Table> tables = new ArrayList<>();
            c.get("tables").fields().forEachRemaining(e -> {
                List<GenUiData.Col> cols = new ArrayList<>();
                for (JsonNode col : e.getValue().get("columns")) {
                    cols.add(new GenUiData.Col(col.get("name").asText(), col.get("type").asText(), null, null, false, null));
                }
                tables.add(new GenUiData.Table(e.getKey(), e.getKey(), "", null, false, true, "case", false, cols));
            });
            GenUiCheck check = new GenUiCheck(who -> tables, catalogue, new GenUiVisibility(ALL),
                    com.ash.drishti.rachana.LiveCompiler.of(com.ash.drishti.rachana.DrishtiRachana.compiler()), 50);
            Map<String, Object> result = check.verify(new Principal("case", List.of()), atHostLevel(c.get("sutra").asText()));
            List<String> got = new ArrayList<>();
            for (Object p : (List<?>) result.get("problems")) {
                Map<?, ?> m = (Map<?, ?>) p;
                if ("error".equals(m.get("severity"))) {
                    got.add(m.get("code") + " " + m.get("path"));
                }
            }
            List<String> want = new ArrayList<>();
            for (JsonNode e : c.get("expect")) {
                want.add(e.get("code").asText() + " " + e.get("path").asText());
            }
            assertThat(got).as(id + ": " + c.get("description").asText()).containsExactlyInAnyOrderElementsOf(want);
        }
    }

    /**
     * ASSUMPTION: the kit writes its cases at Rachana level 1.3; this server pins Rachana 1.3.0 but its host runs level
     * {@link com.ash.drishti.rachana.DrishtiRachana#LEVEL} (1.2: the host raises the level, a Rachana release alone does not), so a 1.3 Sutra is
     * refused with RCH-2008 before the check is reached. None of the cases uses a 1.3 feature, so the {@code rachana:} line is read at the
     * host's level; when the host runs 1.3 the text is untouched.
     */
    private static String atHostLevel(String sutra) {
        String host = com.ash.drishti.rachana.DrishtiRachana.LEVEL;
        return host.equals("1.3") ? sutra : sutra.replaceFirst("^rachana: 1\\.3\\n", "rachana: " + host + "\n");
    }
}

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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The two source checks must not drift: every case of {@code genui/check_cases.json} (one file, from the Rachana kit's check tests) runs
 * through {@link GenUiCheck} and must give exactly the error problems (code, JSON Pointer) the kit gives.
 */
@Tag("kernel")
class GenUiCheckCasesTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    static final GenUiVisibility.Access ALL = new GenUiVisibility.Access() {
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
        assertThat(file.get("cases").size()).isGreaterThanOrEqualTo(16);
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
            GenUiCheck check = new GenUiCheck(who -> tables, catalogue, new GenUiVisibility(ALL), 50);
            Map<String, Object> result = check.verify(new Principal("case", List.of()), c.get("sutra").asText());
            List<String> got = new ArrayList<>();
            for (Object p : (List<?>) result.get("problems")) {
                Map<?, ?> m = (Map<?, ?>) p;
                // the source checks only: the compiler's own problems (RCH-) belong to the language level the case is written at, and so does
                // RGK-122, which stands for compiler problems of a fragment (a case at 1.6 using a 1.9 kit fragment gets one)
                if ("error".equals(m.get("severity")) && String.valueOf(m.get("code")).startsWith("RGK-") && !"RGK-122".equals(m.get("code"))) {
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
}

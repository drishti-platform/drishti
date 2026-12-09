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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The two rankers must not drift: every case of {@code genui/ranking_cases.json} (one file, from the Rachana kit's catalogue tests) runs
 * through {@link GenUiCatalogue} over the bundled libraries and must give the first result, coverage and ready {@code use} the kit gives.
 */
@Tag("kernel")
class GenUiRankingCasesTest {

    private static Runnable libraries;

    @org.junit.jupiter.api.BeforeAll
    static void offerTheLibrariesUsed() {
        libraries = GenUiTestLibraries.open();
    }

    @org.junit.jupiter.api.AfterAll
    static void restoreTheLibraries() {
        libraries.run();
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    @SuppressWarnings("unchecked")
    void everySharedCaseRanksAsTheKitDoes() throws Exception {
        JsonNode file;
        try (InputStream in = getClass().getResourceAsStream("/genui/ranking_cases.json")) {
            file = JSON.readTree(in);
        }
        GenUiCatalogue catalogue = new GenUiCatalogue(GenUiSource.live(p -> null));
        assertThat(file.get("cases").size()).isGreaterThanOrEqualTo(4);
        for (JsonNode c : file.get("cases")) {
            String name = c.get("name").asText();
            Map<String, Object> body = Map.of("query", c.get("query").asText(), "tables", JSON.convertValue(c.get("tables"), Map.class));
            var results = catalogue.search(GenUiCatalogue.Query.of(body), e -> true).results();
            assertThat(results).as(name).isNotEmpty();
            Map<String, Object> top = results.get(0);
            if (!c.get("first").isNull()) {
                assertThat(top.get("id")).as(name + ": first").isEqualTo(c.get("first").asText());
            }
            if (!c.get("coverage").isNull()) {
                assertThat(((Map<String, Object>) top.get("fit")).get("coverage")).as(name + ": coverage").isEqualTo(c.get("coverage").asDouble());
            }
            JsonNode use = JSON.valueToTree(top.get("use"));
            if (c.has("use") && !c.get("use").isNull()) {
                assertThat(use).as(name + ": use").isEqualTo(c.get("use"));
            }
            if (c.has("useWith")) {
                assertThat(use.get("with")).as(name + ": use.with").isEqualTo(c.get("useWith"));
            }
            if (c.has("useRowsColumns")) {
                assertThat(use.get("with").get("rows").get("columns")).as(name + ": columns").isEqualTo(c.get("useRowsColumns"));
            }
        }
    }
}

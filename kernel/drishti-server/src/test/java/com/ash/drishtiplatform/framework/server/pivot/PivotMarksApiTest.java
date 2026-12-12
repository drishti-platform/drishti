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
package com.ash.drishtiplatform.framework.server.pivot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The marks the linked and live UI reads, from the server (i10b): {@code count} (rows left after the filters), {@code asOf}, {@code highlighted}
 * on {@code /pivot/chart}; {@code count} and {@code asOf} on {@code /pivot/rows}. A source that is not behind carries no {@code staleSince}.
 * The names are exactly {@code ScaleMarks.Names.ALL}.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.rachana.hot-reload=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.trades-only.kinds[0]=trade", "drishti.security.redact[0]=dv01",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class PivotMarksApiTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    final ObjectMapper json = new ObjectMapper();

    private JsonNode call(MockHttpServletRequestBuilder r, Object body) throws Exception {
        r = r.header("Authorization", "Bearer " + tokens.mint("u-trades-only", List.of("trades-only"), 300));
        if (body != null) {
            r = r.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        var res = mvc.perform(r).andReturn();
        assertThat(res.getResponse().getStatus()).as(res.getResponse().getContentAsString()).isEqualTo(200);
        return json.readTree(res.getResponse().getContentAsString());
    }

    private String dimension() throws Exception {
        for (JsonNode f : call(get("/api/v1/pivot/catalogue").param("source", "trade"), null).path("fields")) {
            String n = f.path("name").asText();
            if ("string".equals(f.path("type").asText()) && !n.startsWith("_") && !n.contains(".") && !f.path("note").asText().startsWith("path ")) {
                return n;
            }
        }
        throw new AssertionError("no string field");
    }

    private Map<String, Object> view(String dim) {
        return Map.of("source", "trade", "rows", List.of(dim), "values", List.of(Map.of("measure", "count()", "as", "n")));
    }

    @Test
    void theChartCarriesTheCountTheAsOfAndTheHighlightedMarks() throws Exception {
        String dim = dimension();
        JsonNode plain = call(post("/api/v1/pivot/chart"), Map.of("view", view(dim), "chart", Map.of("kind", "bar")));
        JsonNode marks = plain.path("marks");
        long total = call(post("/api/v1/pivot/rows"), Map.of("view", view(dim), "coords", Map.of(), "limit", 1)).path("total").asLong();
        assertThat(total).isPositive();
        assertThat(marks.path("count").asLong()).isEqualTo(total);                      // the server's own count of the rows left
        assertThat(marks.has("staleSince")).isFalse();                                  // the demo source is not behind
        assertThat(marks.has("highlighted")).isFalse();                                 // nothing asked
        String first = plain.path("x").get(0).asText();
        JsonNode hl = call(post("/api/v1/pivot/chart"), Map.of("view", view(dim), "chart", Map.of("kind", "bar", "highlight", List.of(first, "no-such-mark")))).path("marks");
        assertThat(hl.path("highlighted")).hasSize(1);
        assertThat(hl.path("highlighted").get(0).asText()).isEqualTo(first);
        marks.fieldNames().forEachRemaining(n -> assertThat(com.ash.drishtiplatform.engines.analytics.scale.ScaleMarks.Names.ALL).contains(n));
    }

    @Test
    void theRowsCarryTheCountAndTheAsOf() throws Exception {
        String dim = dimension();
        Map<String, Object> v = new java.util.LinkedHashMap<>(view(dim));
        JsonNode all = call(post("/api/v1/pivot/rows"), Map.of("view", v, "coords", Map.of(), "limit", 5));
        assertThat(all.path("marks").path("count").asLong()).isEqualTo(all.path("total").asLong());
        assertThat(all.path("marks").has("asOf")).isFalse();                            // no date asked: the latest, said by the asOf notices
        v.put("date", "2026-01-02");
        JsonNode dated = call(post("/api/v1/pivot/rows"), Map.of("view", v, "coords", Map.of(), "limit", 5));
        assertThat(dated.path("marks").path("asOf").asText()).isEqualTo("2026-01-02");
        assertThat(dated.path("marks").path("order").asText()).isNotBlank();
    }
}

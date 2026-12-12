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
package com.ash.drishtiplatform.framework.server.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.live.api.DetailForm;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * {@code POST /api/v1/rdp/tables/{table}/detail} on the demo trades: the output sizes (at most four points per pixel column, one count per
 * bin), the counts against the Data view's own rows, the lake's and the pivot engine's answers to one request, and a masked column that
 * no chart can draw.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.rachana.hot-reload=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.trades-only.kinds[0]=trade", "drishti.security.redact[0]=dv01",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class LiveDetailApiTest {

    private static final String ROLE = "trades-only";

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired @Qualifier("lakeM4Form") DetailForm lakeM4;
    @Autowired @Qualifier("pivotM4Form") DetailForm pivotM4;
    @Autowired @Qualifier("lakeBinsForm") DetailForm lakeBins;
    @Autowired @Qualifier("pivotBinsForm") DetailForm pivotBins;
    final ObjectMapper json = new ObjectMapper();

    private MvcResult call(MockHttpServletRequestBuilder r, Object body, int expect) throws Exception {
        r = r.header("Authorization", "Bearer " + tokens.mint("u-" + ROLE, List.of(ROLE), 300));
        if (body != null) {
            r = r.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        MvcResult res = mvc.perform(r).andReturn();
        assertThat(res.getResponse().getStatus()).as(res.getResponse().getContentAsString()).isEqualTo(expect);
        return res;
    }

    private JsonNode detail(Map<String, Object> req) throws Exception {
        return json.readTree(call(post("/api/v1/rdp/tables/trade/detail"), req, 200).getResponse().getContentAsString());
    }

    private String field(String type, String not) throws Exception {
        JsonNode cat = json.readTree(call(get("/api/v1/pivot/catalogue").param("source", "trade"), null, 200).getResponse().getContentAsString());
        for (JsonNode f : cat.path("fields")) {
            String n = f.path("name").asText();
            if (type.equals(f.path("type").asText()) && !n.equals(not) && !"dv01".equals(n) && !n.startsWith("_") && !n.contains(".")
                    && !f.path("note").asText().startsWith("path ")) {
                return n;
            }
        }
        return null;
    }

    private List<JsonNode> download(String columns) throws Exception {
        byte[] body = call(get("/api/v1/data/trade/rows").param("columns", columns), null, 200).getResponse().getContentAsByteArray();
        List<JsonNode> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(new ByteArrayInputStream(body)), StandardCharsets.UTF_8))) {
            for (String l = r.readLine(); l != null; l = r.readLine()) {
                out.add(json.readTree(l));
            }
        }
        return out;
    }

    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    @Test
    void binsCountEveryRowOnceAndEqualTheDataViewsOwnRows() throws Exception {
        String num = field("number", null);
        List<JsonNode> rows = download(num);
        long numeric = rows.stream().filter(r -> r.path(num).isNumber()).count();
        JsonNode a = detail(m("form", "bins", "x", num, "bins", 8));
        assertThat(a.path("counts")).hasSize(8);
        assertThat(a.path("edges")).hasSize(9);
        long sum = 0;
        for (JsonNode c : a.path("counts")) {
            sum += c.asLong();
        }
        assertThat(sum).isEqualTo(numeric);
        assertThat(a.path("rows").asLong()).isEqualTo(numeric);
        double lo = rows.stream().filter(r -> r.path(num).isNumber()).mapToDouble(r -> r.path(num).asDouble()).min().orElseThrow();
        double hi = rows.stream().filter(r -> r.path(num).isNumber()).mapToDouble(r -> r.path(num).asDouble()).max().orElseThrow();
        assertThat(a.path("from").asDouble()).isEqualTo(lo);
        assertThat(a.path("to").asDouble()).isEqualTo(hi);
    }

    @Test
    void bothFormsCarryTheCountOfTheRowsLeftAndTheAsOfInTheirMarks() throws Exception {
        String num = field("number", null);
        long numeric = download(num).stream().filter(r -> r.path(num).isNumber()).count();
        JsonNode bins = detail(m("form", "bins", "x", num, "bins", 4));
        assertThat(bins.path("marks").path("count").asLong()).isEqualTo(numeric);
        assertThat(bins.path("marks").has("asOf")).isFalse();
        assertThat(bins.path("marks").has("staleSince")).isFalse();                      // the demo source is not behind
        String x = field("number", num);
        JsonNode m4 = detail(m("form", "m4", "x", x, "y", num, "buckets", 3, "date", "2026-01-02"));
        assertThat(m4.path("marks").path("count").asLong()).isEqualTo(m4.path("rows").asLong());
        assertThat(m4.path("marks").path("asOf").asText()).isEqualTo("2026-01-02");
    }

    @Test
    void m4IsAtMostFourPointsPerColumnWithTheExtremesOfTheRows() throws Exception {
        String y = field("number", null);
        String x = field("date", null) != null ? field("date", null) : field("number", y);
        List<JsonNode> rows = download(x + "," + y);
        JsonNode a = detail(m("form", "m4", "x", x, "y", y, "buckets", 3));
        assertThat(a.path("pointCount").asInt()).isBetween(1, 12);
        assertThat(a.path("points")).hasSize(a.path("pointCount").asInt());
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (JsonNode r : rows) {
            if (r.path(y).isNumber()) {
                min = Math.min(min, r.path(y).asDouble());
                max = Math.max(max, r.path(y).asDouble());
            }
        }
        double gotMin = Double.POSITIVE_INFINITY;
        double gotMax = Double.NEGATIVE_INFINITY;
        for (JsonNode p : a.path("points")) {
            gotMin = Math.min(gotMin, p.get(1).asDouble());
            gotMax = Math.max(gotMax, p.get(1).asDouble());
        }
        assertThat(gotMin).isEqualTo(min);
        assertThat(gotMax).isEqualTo(max);
        // a one-pixel-wide chart still draws the table's first and last x
        assertThat(detail(m("form", "m4", "x", x, "y", y, "buckets", 1)).path("pointCount").asInt()).isLessThanOrEqualTo(4);
    }

    @Test
    void theLakeAndThePivotEngineGiveOneAnswerToOneRequest() throws Exception {
        String num = field("number", null);
        Principal p = new Principal("u-" + ROLE, List.of(ROLE));
        Map<String, Object> bins = m("form", "bins", "x", num, "bins", 6);
        assertThat(lakeBins.can("trade")).isTrue();
        assertThat(pivotBins.can("trade")).isTrue();
        assertThat(pivotBins.answer("trade", bins, p)).isEqualTo(lakeBins.answer("trade", bins, p));
        String x = field("date", null) != null ? field("date", null) : field("number", num);
        Map<String, Object> m4 = m("form", "m4", "x", x, "y", num, "buckets", 4);
        Map<String, Object> a = lakeM4.answer("trade", m4, p);
        Map<String, Object> b = pivotM4.answer("trade", m4, p);
        assertThat(b.get("rows")).isEqualTo(a.get("rows"));
        assertThat(b.get("from")).isEqualTo(a.get("from"));
        assertThat(b.get("to")).isEqualTo(a.get("to"));
        assertThat(lakeM4.can("no-such-table")).isFalse();
        assertThat(pivotM4.can("no-such-table")).isFalse();
    }

    @Test
    void filtersApplyBeforeBinningAndAMaskedColumnCannotBeDrawn() throws Exception {
        String num = field("number", null);
        JsonNode all = detail(m("form", "bins", "x", num, "bins", 4));
        JsonNode none = detail(m("form", "bins", "x", num, "bins", 4, "filterModel", m(num, m("type", "number", "op", "gt", "value", 1e30))));
        assertThat(none.path("rows").asLong()).isZero();
        assertThat(all.path("rows").asLong()).isGreaterThan(0);
        call(post("/api/v1/rdp/tables/trade/detail"), m("form", "bins", "x", "dv01"), 403);
        call(post("/api/v1/rdp/tables/trade/detail"), m("form", "m4", "x", num, "y", "dv01"), 403);
        call(post("/api/v1/rdp/tables/trade/detail"), m("form", "bins", "x", num, "filterModel", m("dv01", m("type", "number", "op", "gt", "value", 0))), 403);
        call(post("/api/v1/rdp/tables/trade/detail"), m("form", "wat", "x", num), 400);
        call(post("/api/v1/rdp/tables/no-such-table/detail"), m("form", "bins", "x", num), 404);
    }
}

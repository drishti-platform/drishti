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

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * {@code POST /api/v1/pivot/blocks} on the demo trades (the grid's server rows): a group level's members equal the pivot query's cells
 * (parity with the JSON answer of the same view), blocks page and sort and filter on the server, a leaf level's rows equal the Data
 * view's own rows (the oracle), and a masked column stays masked as a group, a filter and a sort.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.rachana.hot-reload=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.trades-only.kinds[0]=trade", "drishti.security.redact[0]=dv01",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class PivotBlocksApiTest {

    private static final String ROLE = "trades-only";

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired AuditLog audit;
    final ObjectMapper json = new ObjectMapper();

    private MvcResult call(MockHttpServletRequestBuilder r, Object body, int expect, String accept) throws Exception {
        r = r.header("Authorization", "Bearer " + tokens.mint("u-" + ROLE, List.of(ROLE), 300));
        if (body != null) {
            r = r.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        if (accept != null) {
            r = r.header("Accept", accept);
        }
        MvcResult res = mvc.perform(r).andReturn();
        assertThat(res.getResponse().getStatus()).as(res.getResponse().getContentAsString()).isEqualTo(expect);
        return res;
    }

    private JsonNode ok(MockHttpServletRequestBuilder r, Object body) throws Exception {
        return json.readTree(call(r, body, 200, null).getResponse().getContentAsString());
    }

    private JsonNode blocks(Map<String, Object> req) throws Exception {
        return ok(post("/api/v1/pivot/blocks"), req);
    }

    private static Map<String, Object> req(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("source", "trade");
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private List<JsonNode> download(String columns) throws Exception {
        byte[] body = call(get("/api/v1/data/trade/rows").param("columns", columns), null, 200, null).getResponse().getContentAsByteArray();
        List<JsonNode> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(new ByteArrayInputStream(body)), StandardCharsets.UTF_8))) {
            for (String l = r.readLine(); l != null; l = r.readLine()) {
                out.add(json.readTree(l));
            }
        }
        return out;
    }

    private String numberField() throws Exception {
        JsonNode cat = ok(get("/api/v1/pivot/catalogue").param("source", "trade"), null);
        String money = null;
        for (JsonNode f : cat.path("fields")) {
            String n = f.path("name").asText();
            if ("number".equals(f.path("type").asText()) && !"dv01".equals(n) && !f.path("note").asText().startsWith("path ") && !n.startsWith("_")
                    && !n.contains(".")) {
                if (!"money".equals(f.path("unit").asText())) {
                    return n;
                }
                money = money == null ? n : money;
            }
        }
        return money;
    }

    private static Map<String, Object> with(Map<String, Object> base, Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>(base);
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private static Map<String, Object> sum(String col) {
        return Map.of("colId", col, "agg", "sum");
    }

    @Test
    void aGroupLevelEqualsThePivotQueryMemberForMember() throws Exception {
        String num = numberField();
        JsonNode q = ok(post("/api/v1/pivot/query"), Map.of("source", "trade", "rows", List.of("productType"), "values",
                List.of(Map.of("measure", "sum(" + num + ")", "as", num), Map.of("measure", "count()", "as", "childCount"))));
        JsonNode a = blocks(req("rowGroupCols", List.of("productType"), "groupKeys", List.of(), "valueCols", List.of(sum(num)), "startRow", 0, "endRow", 500));
        assertThat(a.path("kind").asText()).isEqualTo("group");
        assertThat(a.path("rowCount").asInt()).isEqualTo(a.path("rows").size()).isGreaterThan(1);
        for (JsonNode row : a.path("rows")) {
            JsonNode cell = q.path("cells").path("productType=" + row.path("productType").asText() + "|*");
            assertThat(cell.isMissingNode()).as(row.toString()).isFalse();
            assertThat(row.path("childCount").asDouble()).isEqualTo(cell.path("values").path("childCount").asDouble());
            assertThat(row.path(num)).isEqualTo(cell.path("values").path(num));
        }
        assertThat(a.path("totals").path("childCount").asDouble()).isEqualTo(q.path("cells").path("*|*").path("values").path("childCount").asDouble());
        assertThat(audit.recent(20, "trade")).anySatisfy(e -> assertThat(e.action()).isEqualTo("pivot.blocks"));
    }

    @Test
    void firstAndLastByAnOrderColumnAreTheServersAndEqualTheOrderedFigure() throws Exception {
        String num = numberField();
        // ordered by the figure itself, first is the group's smallest and last its largest (equal orders give the smaller value)
        JsonNode q = ok(post("/api/v1/pivot/query"), Map.of("source", "trade", "rows", List.of("productType"), "values",
                List.of(Map.of("measure", "min(" + num + ")", "as", "lo"), Map.of("measure", "max(" + num + ")", "as", "hi"))));
        for (String agg : List.of("first", "last")) {
            JsonNode a = blocks(req("rowGroupCols", List.of("productType"), "groupKeys", List.of(), "startRow", 0, "endRow", 500,
                    "valueCols", List.of(Map.of("colId", num, "agg", agg, "by", num))));
            assertThat(a.path("rows").size()).isGreaterThan(1);
            for (JsonNode row : a.path("rows")) {
                JsonNode cell = q.path("cells").path("productType=" + row.path("productType").asText() + "|*").path("values");
                assertThat(row.path(num).asDouble()).as(agg + " " + row).isEqualTo(cell.path("first".equals(agg) ? "lo" : "hi").asDouble());
            }
        }
    }

    @Test
    void blocksPageSortAndFilterOnTheServer() throws Exception {
        String num = numberField();
        Map<String, Object> base = req("rowGroupCols", List.of("productType"), "groupKeys", List.of(), "valueCols", List.of(sum(num)));
        JsonNode all = blocks(with(base, "startRow", 0, "endRow", 500, "sortModel", List.of(Map.of("colId", "childCount", "sort", "desc"))));
        int n = all.path("rowCount").asInt();
        assertThat(n).isGreaterThan(2);
        double prev = Double.MAX_VALUE;
        for (JsonNode row : all.path("rows")) {
            assertThat(row.path("childCount").asDouble()).isLessThanOrEqualTo(prev);
            prev = row.path("childCount").asDouble();
        }
        // a window of the sorted level is the same rows as the whole answer's slice, and the count is the level's
        JsonNode win = blocks(with(base, "startRow", 1, "endRow", 3, "sortModel", List.of(Map.of("colId", "childCount", "sort", "desc"))));
        assertThat(win.path("rowCount").asInt()).isEqualTo(n);
        assertThat(win.path("rows")).hasSize(2);
        assertThat(win.path("rows").get(0)).isEqualTo(all.path("rows").get(1));
        assertThat(win.path("rows").get(1)).isEqualTo(all.path("rows").get(2));
        // a text filter on the grouped column keeps only matching members; a value filter keeps members whose figure passes
        String member = all.path("rows").get(0).path("productType").asText();
        String part = member.substring(0, Math.min(2, member.length())).toLowerCase();
        JsonNode filtered = blocks(with(base, "startRow", 0, "endRow", 500, "filterModel", Map.of("productType", Map.of("type", "text", "op", "contains", "value", part))));
        assertThat(filtered.path("rowCount").asInt()).isBetween(1, n);
        filtered.path("rows").forEach(r -> assertThat(r.path("productType").asText().toLowerCase()).contains(part));
        double top = all.path("rows").get(0).path("childCount").asDouble();
        JsonNode having = blocks(with(base, "startRow", 0, "endRow", 500, "filterModel", Map.of("childCount", Map.of("type", "number", "op", "gte", "value", top))));
        assertThat(having.path("rowCount").asInt()).isBetween(1, n - 1);
        having.path("rows").forEach(r -> assertThat(r.path("childCount").asDouble()).isGreaterThanOrEqualTo(top));
        // a set filter is applied before aggregation: the totals are those of the kept members only
        JsonNode set = blocks(with(base, "startRow", 0, "endRow", 500, "filterModel", Map.of("productType", Map.of("type", "set", "values", List.of(member)))));
        assertThat(set.path("rowCount").asInt()).isEqualTo(1);
        assertThat(set.path("totals").path("childCount").asDouble()).isEqualTo(top);
    }

    /** The Rows view's "is in a list" / "is not in a list": a pasted list is a set filter (values / excluded), answered before aggregation. */
    @Test
    void aPastedListIsInOrNotInOnTheServer() throws Exception {
        String num = numberField();
        Map<String, Object> base = req("rowGroupCols", List.of("productType"), "groupKeys", List.of(), "valueCols", List.of(sum(num)));
        JsonNode all = blocks(with(base, "startRow", 0, "endRow", 500));
        int n = all.path("rowCount").asInt();
        assertThat(n).isGreaterThan(2);
        List<String> two = List.of(all.path("rows").get(0).path("productType").asText(), all.path("rows").get(1).path("productType").asText());
        JsonNode in = blocks(with(base, "startRow", 0, "endRow", 500, "filterModel", Map.of("productType", Map.of("type", "set", "values", two))));
        assertThat(in.path("rowCount").asInt()).isEqualTo(2);
        JsonNode out = blocks(with(base, "startRow", 0, "endRow", 500, "filterModel", Map.of("productType", Map.of("type", "set", "excluded", two))));
        assertThat(out.path("rowCount").asInt()).isEqualTo(n - 2);
        out.path("rows").forEach(r -> assertThat(two).doesNotContain(r.path("productType").asText()));
        // in and not in of the same list split the level: the totals add up to the whole
        assertThat(in.path("totals").path("childCount").asDouble() + out.path("totals").path("childCount").asDouble())
                .isEqualTo(all.path("totals").path("childCount").asDouble());
    }

    /** A text column of the table whose values are plain text (a structured column groups by its document, not by a word). */
    private String textField(String not) throws Exception {
        JsonNode cat = ok(get("/api/v1/pivot/catalogue").param("source", "trade"), null);
        for (JsonNode f : cat.path("fields")) {
            String n = f.path("name").asText();
            if ("string".equals(f.path("type").asText()) && !n.equals(not) && !"dv01".equals(n) && !n.startsWith("_") && !n.contains(".")
                    && !f.path("note").asText().startsWith("path ")) {
                List<JsonNode> rows = download(n);
                if (!rows.isEmpty() && rows.stream().allMatch(r -> r.path(n).isTextual() || r.path(n).isNull() || r.path(n).isMissingNode())
                        && rows.stream().anyMatch(r -> r.path(n).isTextual())) {
                    return n;
                }
            }
        }
        throw new AssertionError("no plain text field in " + cat);
    }

    @Test
    void aSecondLevelIsOneMembersChildren() throws Exception {
        String second = textField("productType");
        List<JsonNode> rows = download("productType," + second);
        Map<String, Map<String, Integer>> naive = new TreeMap<>();
        for (JsonNode r : rows) {
            naive.computeIfAbsent(r.path("productType").asText("(blank)"), k -> new TreeMap<>()).merge(r.path(second).isNull() || r.path(second).isMissingNode()
                    ? "(blank)" : r.path(second).asText(), 1, Integer::sum);
        }
        String pt = naive.keySet().iterator().next();
        JsonNode a = blocks(req("rowGroupCols", List.of("productType", second), "groupKeys", List.of(pt), "startRow", 0, "endRow", 1000));
        assertThat(a.path("level").asInt()).isEqualTo(1);
        assertThat(a.path("rowCount").asInt()).isEqualTo(naive.get(pt).size());
        for (JsonNode row : a.path("rows")) {
            assertThat(row.path("childCount").asInt()).as(row + " in " + naive.get(pt)).isEqualTo(naive.get(pt).get(row.path(second).asText()));
        }
    }

    @Test
    void aLeafLevelIsTheRowsUnderThePathPagedSortedAndFilteredOnTheServer() throws Exception {
        String num = numberField();
        List<JsonNode> rows = download("productType," + num);
        String pt = rows.get(0).path("productType").asText();
        List<Double> mine = new ArrayList<>();
        for (JsonNode r : rows) {
            if (pt.equals(r.path("productType").asText()) && r.path(num).isNumber()) {
                mine.add(r.path(num).asDouble());
            }
        }
        JsonNode plain = blocks(req("rowGroupCols", List.of("productType"), "groupKeys", List.of(pt), "startRow", 0, "endRow", 5));
        assertThat(plain.path("kind").asText()).isEqualTo("leaf");
        assertThat(plain.path("rows")).hasSize(Math.min(5, (int) rows.stream().filter(r -> pt.equals(r.path("productType").asText())).count()));
        long inPath = rows.stream().filter(r -> pt.equals(r.path("productType").asText())).count();
        assertThat(plain.path("rowCount").asLong()).isEqualTo(inPath);
        // sorted descending by the number, a window of three from the second: the engine's rows, ordered as the oracle orders them
        JsonNode sorted = blocks(req("rowGroupCols", List.of("productType"), "groupKeys", List.of(pt), "startRow", 1, "endRow", 4,
                "sortModel", List.of(Map.of("colId", num, "sort", "desc"))));
        List<Double> expect = mine.stream().sorted(Comparator.reverseOrder()).skip(1).limit(3).toList();
        List<Double> got = new ArrayList<>();
        sorted.path("rows").forEach(r -> got.add(r.path(num).asDouble()));
        assertThat(got).isEqualTo(expect);
        assertThat(sorted.path("rowCount").asLong()).isEqualTo(inPath);
        // a filter counts the matching rows
        double cut = mine.stream().sorted().skip(mine.size() / 2).findFirst().orElse(0.0);
        JsonNode filtered = blocks(req("rowGroupCols", List.of("productType"), "groupKeys", List.of(pt), "startRow", 0, "endRow", 5000,
                "filterModel", Map.of(num, Map.of("type", "number", "op", "gte", "value", cut))));
        assertThat(filtered.path("rowCount").asLong()).isEqualTo(mine.stream().filter(x -> x >= cut).count());
        // no grouping at all: every row of the table, paged
        JsonNode flat = blocks(req("startRow", 2, "endRow", 4));
        assertThat(flat.path("rowCount").asLong()).isEqualTo(rows.size());
        assertThat(flat.path("rows")).hasSize(2);
    }

    @Test
    void aMaskedColumnStaysMaskedAsAGroupAFilterAndASort() throws Exception {
        call(post("/api/v1/pivot/blocks"), req("rowGroupCols", List.of("dv01")), 403, null);
        call(post("/api/v1/pivot/blocks"), req("rowGroupCols", List.of("productType"), "groupKeys", List.of("IRS"),
                "sortModel", List.of(Map.of("colId", "dv01", "sort", "asc"))), 403, null);
        call(post("/api/v1/pivot/blocks"), req("filterModel", Map.of("dv01", Map.of("type", "number", "op", "gt", "value", 0))), 403, null);
        call(post("/api/v1/pivot/blocks"), req("rowGroupCols", List.of("productType"), "valueCols", List.of(sum("dv01"))), 403, null);
        JsonNode leaf = blocks(req("startRow", 0, "endRow", 3));
        leaf.path("rows").forEach(r -> assertThat(r.has("dv01")).isFalse());
    }

    @Test
    void badRequestsAreRefusedInWords() throws Exception {
        call(post("/api/v1/pivot/blocks"), Map.of("startRow", 0), 400, null);
        call(post("/api/v1/pivot/blocks"), req("startRow", 0, "endRow", 99_999), 400, null);
        call(post("/api/v1/pivot/blocks"), req("pivotMode", true), 400, null);
        // the earlier key (aggFunc, which the grid still sends beside agg) is read too: a wrong function under it is refused too
        call(post("/api/v1/pivot/blocks"), req("rowGroupCols", List.of("productType"), "valueCols", List.of(Map.of("colId", "x", "aggFunc", "wat"))), 400, null);
        // first and last need an order column ("by"): said in words; "by" belongs to them only; a list filter is answered (it holds no row of a text column)
        assertThat(call(post("/api/v1/pivot/blocks"), req("rowGroupCols", List.of("productType"), "valueCols", List.of(Map.of("colId", "x", "agg", "first"))), 400, null)
                .getResponse().getContentAsString()).contains("needs an order").contains("by");
        assertThat(call(post("/api/v1/pivot/blocks"), req("rowGroupCols", List.of("productType"), "valueCols", List.of(Map.of("colId", "x", "agg", "sum", "by", "y"))), 400, null)
                .getResponse().getContentAsString()).contains("first and last only");
        call(post("/api/v1/pivot/blocks"), req("filterModel", Map.of("productType", Map.of("type", "wat"))), 400, null);
        assertThat(blocks(req("startRow", 0, "endRow", 3, "filterModel", Map.of("productType", Map.of("type", "list", "op", "has", "value", "IRS")))).path("rowCount").asLong())
                .isGreaterThan(0);
    }

    @Test
    void arrowOutCarriesTheSameRows() throws Exception {
        Map<String, Object> r = req("rowGroupCols", List.of("productType"), "startRow", 0, "endRow", 50);
        JsonNode j = blocks(r);
        MvcResult res = call(post("/api/v1/pivot/blocks"), r, 200, "application/vnd.apache.arrow.stream");
        assertThat(res.getResponse().getContentType()).startsWith("application/vnd.apache.arrow.stream");
        com.ash.drishtiplatform.framework.server.analytics.host.query.ArrowTestReader.Table t = com.ash.drishtiplatform.framework.server.analytics.host.query.ArrowTestReader.read(res.getResponse().getContentAsByteArray());
        assertThat(t.rows()).isEqualTo(j.path("rows").size());
        assertThat(com.ash.drishtiplatform.framework.server.analytics.host.query.ArrowTestReader.metadata(res.getResponse().getContentAsByteArray()).get("drishti.answer"))
                .contains("\"rowCount\"");
        // an Arrow answer is streamed (no Content-Length), and a leaf of 3,000 rows for a person whose dv01 is masked carries no dv01 column, cell or value
        Map<String, Object> leaf = req("startRow", 0, "endRow", 3000);
        JsonNode lj = blocks(leaf);
        MvcResult lr = call(post("/api/v1/pivot/blocks"), leaf, 200, "application/vnd.apache.arrow.stream");
        assertThat(lr.getResponse().getHeader("Content-Length")).isNull();
        com.ash.drishtiplatform.framework.server.analytics.host.query.ArrowTestReader.Table lt = com.ash.drishtiplatform.framework.server.analytics.host.query.ArrowTestReader.read(lr.getResponse().getContentAsByteArray());
        assertThat(lt.rows()).isEqualTo(lj.path("rows").size());
        assertThat(lt.columns()).doesNotContainKey("dv01");
    }
}

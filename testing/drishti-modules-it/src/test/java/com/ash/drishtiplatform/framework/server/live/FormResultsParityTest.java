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

import com.ash.drishtiplatform.framework.engine.search.SearchFilter;
import com.ash.drishtiplatform.framework.engine.search.StructuredSearch;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The search grammar compiled to the Data Protocol ({@link SearchFilter}) answers what the search answers, on the demo lake's trades: for
 * every form of search a FORM writes (equality ignoring case, {@code in} as {@code or}, amounts, ranges, {@code startswith},
 * {@code contains}, {@code not}, a regular expression, an id pattern, orders and limits), the live table's rows are the search's matches,
 * counted the same and in the same order. As of a past business date the table is a static snapshot of that day. The trades are the
 * finance example pack's (examples/packs/finance, served by the demo source from its samples: 16 trades, camelCase fields); the trading
 * pack's trades the test read before went with the banking application.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=finance",
        "drishti.search.columns.trade=tradeId,productType,product,contract",   // the key fields, as a pack declares them (a kind without them shows its documents' first fields in a search, which a form's live table cannot know)
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.searcher.kinds[0]=trade", "drishti.security.roles.searcher.raw=true"})
@Tag("kernel")
@AutoConfigureMockMvc
class FormResultsParityTest {

    static final List<String> SEARCHES = List.of(
            "TRD where currency = 'EUR'",
            "TRD where currency = usd",
            "TRD where (currency = 'EUR' or currency = 'USD') and notional >= 20m order by notional desc limit 25",
            "TRD where book = 'RATES-NY-3' and productType = 'IRS'",
            "TRD where productType startswith 'irs' order by tradeId limit 50",
            "TRD where desk contains 'swaps'",
            "TRD where not direction = 'PAY_FIXED' and notional < 30m order by notional limit 40",
            "TRD where matches(productType, '^SWP')",
            "TRD where mtm > 0 and mtm <= 100000 order by mtm desc limit 30",
            "TRD order by notional desc limit 10");

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired StructuredSearch search;
    final ObjectMapper json = new ObjectMapper();

    private String as() {
        return "Bearer " + tokens.mint("u-searcher", List.of("searcher"), 300);
    }

    private JsonNode read(String path, String q) throws Exception {
        var r = mvc.perform(get(path).param("q", q).header("Authorization", as())).andReturn().getResponse();
        assertThat(r.getStatus()).as(path + " " + q + ": " + r.getContentAsString()).isEqualTo(200);
        return json.readTree(r.getContentAsString());
    }

    static List<String> ids(JsonNode page) {
        int at = 0;
        List<String> cols = new ArrayList<>();
        page.path("columns").forEach(c -> cols.add(c.isTextual() ? c.asText() : c.path("name").asText()));
        at = cols.indexOf(SearchFilter.KEY);
        List<String> out = new ArrayList<>();
        int col = at;
        page.path("values").forEach(v -> out.add(v.get(col).asText()));
        return out;
    }

    @Test
    void everyFormOfSearchAnswersTheSearchsRowsCountAndOrder() throws Exception {
        for (String q : SEARCHES) {
            JsonNode searched = read("/api/v1/search", q);
            JsonNode live = read("/api/v1/rdp/searches", q);
            List<String> want = new ArrayList<>();
            searched.path("rows").forEach(r -> want.add(r.path("ref").path("id").asText()));
            assertThat(live.path("page").path("total").asLong()).as("matched: " + q).isEqualTo(searched.path("matched").asLong());
            assertThat(ids(live.path("page"))).as("rows: " + q).containsExactlyElementsOf(want);
            assertThat(live.path("search").path("columns")).as("columns: " + q).isEqualTo(searched.path("columns"));
            assertThat(titles(live.path("page"))).as("titles: " + q).isEqualTo(titlesOf(searched));
        }
    }

    /** Each row's title as the search gives it (the id when it has none). */
    static java.util.Map<String, String> titlesOf(JsonNode searched) {
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        searched.path("rows").forEach(r -> out.put(r.path("ref").path("id").asText(),
                r.hasNonNull("title") ? r.path("title").asText() : r.path("ref").path("id").asText()));
        return out;
    }

    /** Each row's title as the FORM result's table keeps it (LS1: the Title column; the id when it says no more). */
    static java.util.Map<String, String> titles(JsonNode page) {
        List<String> cols = new ArrayList<>();
        page.path("columns").forEach(c -> cols.add(c.isTextual() ? c.asText() : c.path("name").asText()));
        int id = cols.indexOf(SearchFilter.KEY);
        int t = cols.indexOf(com.ash.drishtiplatform.framework.server.live.KindSnapshot.TITLE);
        assertThat(t).as("a FORM result's table has its Title column").isGreaterThanOrEqualTo(0);
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        page.path("values").forEach(v -> out.put(v.get(id).asText(), v.get(t).isNull() ? v.get(id).asText() : v.get(t).asText()));
        return out;
    }

    @Test
    void aConditionInTheTreesSubsetTravelsAsAFilterAndOneOutsideStaysInTheTable() throws Exception {
        SearchFilter eur = SearchFilter.compile(search, "TRD where currency = eur and notional >= 1.5m");
        assertThat(eur.pushed()).isTrue();
        assertThat(json.writeValueAsString(eur.tree())).contains("\"col\":\"currency\"").contains("\"lit\":\"eur\"").contains("1500000");
        assertThat(eur.columns()).contains("id", "currency", "notional");
        SearchFilter regex = SearchFilter.compile(search, "TRD where matches(productType, '^SWP')");
        assertThat(regex.pushed()).isFalse();
        assertThat(regex.condition()).contains("@.productType");
        SearchFilter ids = SearchFilter.compile(search, "TRD IRS-4*");
        assertThat(ids.condition()).contains("starts_with(@.id, 'irs-4')");
        assertThat(ids.pushed()).isTrue();
        // the table answers further pages through the protocol with the same filter (13 USD trades: a second page of 5 exists)
        JsonNode live = read("/api/v1/rdp/searches", "TRD where currency = usd limit 5");
        var r = mvc.perform(post("/api/v1/rdp/tables/" + live.path("table").asText() + "/query").contentType(MediaType.APPLICATION_JSON)
                .content("{\"filter\":" + live.path("query").path("filter") + ",\"sort\":[{\"col\":\"id\"}],\"offset\":5,\"limit\":5}")
                .header("Authorization", as())).andReturn().getResponse();
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
        assertThat(ids(json.readTree(r.getContentAsString()))).hasSize(5).doesNotContainAnyElementsOf(ids(live.path("page")));
    }

    @Test
    void aPastBusinessDateIsAStaticSnapshotOfThatDay() throws Exception {
        JsonNode dates = json.readTree(mvc.perform(get("/api/v1/business-date").header("Authorization", as())).andReturn().getResponse().getContentAsString());
        String q = "TRD where currency = 'USD'";
        JsonNode live = read("/api/v1/rdp/searches", q);
        assertThat(live.path("live").asBoolean()).isTrue();
        String day = java.time.LocalDate.parse(dates.path("current").asText()).minusDays(3).toString();   // a past day: static
        var r = mvc.perform(get("/api/v1/rdp/searches").param("q", q).param("asOf", day).header("Authorization", as())).andReturn().getResponse();
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
        JsonNode past = json.readTree(r.getContentAsString());
        assertThat(past.path("live").asBoolean()).isFalse();
        assertThat(past.path("table").asText()).isNotEqualTo(live.path("table").asText());
        JsonNode searched = json.readTree(mvc.perform(get("/api/v1/search").param("q", q).param("asOf", day).header("Authorization", as()))
                .andReturn().getResponse().getContentAsString());
        assertThat(past.path("page").path("total").asLong()).isEqualTo(searched.path("matched").asLong());
        assertThat(json.readTree(mvc.perform(get("/api/v1/rdp/tables/" + past.path("table").asText()).header("Authorization", as()))
                .andReturn().getResponse().getContentAsString()).path("live").toString()).doesNotContain("\"stream\":true");
    }
}

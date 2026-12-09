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
package com.ash.drishtiplatform.framework.server;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Query by form: the form of a kind, its criteria compiled, and the compiled command run by the ordinary search (regular expressions
 * included). The kind is the finance example pack's trade (examples/packs/finance: a declared form, 16 sample trades served by the demo
 * source); the masked field is {@code book} (an enum of the declared form, masked here by {@code drishti.security.redact}). The trading
 * pack's form (its groups, PRODUCT_SUB_TYPE depending on PRODUCT_TYPE, the source systems' values) and its trade blotter are the banking
 * application's now and are not asserted here.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=finance",
        "drishti.search.columns.trade=tradeId,productType,product,contract",   // the key fields, as a pack declares them (a kind without them shows its documents' first fields in a search, which a form's live table cannot know)
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.redact=book",
        "drishti.security.roles.searcher.kinds[0]=trade", "drishti.security.roles.searcher.raw=true",
        "drishti.security.roles.masked.kinds[0]=trade", "drishti.security.roles.masked.raw=false",
        "drishti.security.roles.nothing.kinds[0]=ir-curve"})    // nothing: a kind of no loaded pack
@Tag("kernel")
@AutoConfigureMockMvc
class FormApiTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;

    private String as(String role) {
        return "Bearer " + tokens.mint("u-" + role, List.of(role), 300);
    }

    private org.springframework.test.web.servlet.ResultActions compile(String role, String body) throws Exception {
        return mvc.perform(post("/api/v1/forms/finance/trade/compile").header("Authorization", as(role)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void aKindHasAFormWithTypedFields() throws Exception {
        // the finance pack declares its trade form (groups, order, help) with one date field (tradeDate): the trading form's second date
        // field (MATURITY_DATE) has no counterpart here
        mvc.perform(get("/api/v1/forms/finance").header("Authorization", as("searcher")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("trade")).andExpect(jsonPath("$.mnemonic").value("TRD"))
                .andExpect(jsonPath("$.kinds[*].kind", hasItem("trade")))
                .andExpect(jsonPath("$.kinds[0].declared").value(true))
                .andExpect(jsonPath("$.form.inferred").value(false))
                .andExpect(jsonPath("$.form.fields[0].path").value("tradeId"))
                .andExpect(jsonPath("$.form.fields[?(@.path=='mtm')].group").value(hasItem("Money")))
                .andExpect(jsonPath("$.form.fields.length()").value(greaterThan(3)))
                .andExpect(jsonPath("$.form.fields[?(@.path=='mtm')].type").value(hasItem("amount")))
                .andExpect(jsonPath("$.form.fields[?(@.path=='mtm')].indexed").exists())
                .andExpect(jsonPath("$.form.fields[?(@.path=='tradeDate')].type").value(hasItem("date")));
    }

    @Test
    void aDropdownListsTheValuesOfTheWholeKindNotOnlyItsFirstRows() throws Exception {
        // every value of the kind is offered, the last sample trades' too (the 16 finance trades: five product types, three books, the
        // last direction RECEIVE_FIXED first seen in the eighth trade). The 765 trading trades showed this beyond the first 200 rows; the
        // small finance sample cannot, so that scale is the banking application's copy of this test to prove.
        mvc.perform(get("/api/v1/forms/finance").header("Authorization", as("searcher")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.form.fields[?(@.path=='productType')].values[*]").value(org.hamcrest.Matchers.hasItems("IRS", "FXSWAP", "FUT", "XCS", "SWPT")))
                .andExpect(jsonPath("$.form.fields[?(@.path=='direction')].values[*]").value(org.hamcrest.Matchers.hasItems("PAY_FIXED", "RECEIVE_FIXED", "BUY")))
                .andExpect(jsonPath("$.form.fields[?(@.path=='book')].values[*]").value(org.hamcrest.Matchers.hasItems("RATES-NY-3", "FX-LDN-2", "COMM-NY-1")));
    }

    @Test
    void kindsOnlyAnswersThePackAndItsKindsWithoutAForm() throws Exception {
        // the forms home lists every pack's kinds: no form is built, no data read (it took 15 s cold when each pack built its first form)
        mvc.perform(get("/api/v1/forms/finance").param("kindsOnly", "true").header("Authorization", as("searcher")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pack").value("finance"))
                .andExpect(jsonPath("$.kinds[*].kind", hasItem("trade")))
                .andExpect(jsonPath("$.form").doesNotExist())
                .andExpect(jsonPath("$.kind").doesNotExist());
        mvc.perform(get("/api/v1/forms/finance").param("kindsOnly", "true").header("Authorization", as("nothing"))).andExpect(status().isForbidden());
    }

    @Test
    void theFormOfAPackYouCannotOpenIsRefused() throws Exception {
        mvc.perform(get("/api/v1/forms/finance").header("Authorization", as("nothing"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/forms/no-such-pack").header("Authorization", as("searcher"))).andExpect(status().isBadRequest());
    }

    @Test
    void criteriaBecomeASearchTheServerRuns() throws Exception {
        // IRS or SWPT with an MTM over 100k: IRS-47102 (1,106,420) and SWPT-3301 (340,760); the form lets mtm take >, <, between, =
        compile("searcher", "{\"criteria\":[{\"path\":\"productType\",\"op\":\"in\",\"values\":[\"IRS\",\"SWPT\"]},"
                + "{\"path\":\"mtm\",\"op\":\">\",\"value\":\"100k\"}],\"orderBy\":\"mtm\",\"descending\":true,\"limit\":5}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.command").value("TRD where (productType = 'IRS' or productType = 'SWPT') and mtm > 100k order by mtm desc limit 5"));
        mvc.perform(get("/api/v1/search").param("q", "TRD where (productType = 'IRS' or productType = 'SWPT') and mtm > 100k order by mtm desc limit 5")
                .header("Authorization", as("searcher"))).andExpect(status().isOk()).andExpect(jsonPath("$.matched").value(2));
        compile("searcher", "{\"criteria\":[{\"path\":\"book\",\"op\":\"in\",\"values\":[\"RATES-NY-3\"]},"
                + "{\"path\":\"productType\",\"op\":\"in\",\"values\":[\"XCS\"]}]}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.command").value("TRD where book = 'RATES-NY-3' and productType = 'XCS'"));
        mvc.perform(get("/api/v1/search").param("q", "TRD where book = 'RATES-NY-3' and productType = 'XCS'").header("Authorization", as("searcher")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.matched").value(1));
        compile("searcher", "{\"criteria\":[{\"path\":\"mtm\",\"op\":\">\",\"value\":\"lots\"}]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DRS-4004")).andExpect(jsonPath("$.detail").value(containsString("not a number")));
        compile("nothing", "{\"criteria\":[]}").andExpect(status().isForbidden());
    }

    @Test
    void regexSearchesRunAndUnsafeOnesAreRefusedWithACode() throws Exception {
        compile("searcher", "{\"criteria\":[{\"path\":\"direction\",\"op\":\"in\",\"values\":[\"RECEIVE_FIXED\"]}]}")
                .andExpect(jsonPath("$.command").value("TRD where direction = 'RECEIVE_FIXED'"));
        // the twelve IRS trades
        mvc.perform(get("/api/v1/search").param("q", "TRD where matches(productType, '^IR')").header("Authorization", as("searcher")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.matched").value(12));
        mvc.perform(get("/api/v1/search").param("q", "TRD productType matches '^ir.*s$'").header("Authorization", as("searcher")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.matched").value(12));
        mvc.perform(get("/api/v1/search").param("q", "TRD where matchesCase(productType, 'irs')").header("Authorization", as("searcher")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.matched").value(0));
        mvc.perform(get("/api/v1/search").param("q", "TRD where matches(productType, '(a)\\1')").header("Authorization", as("searcher")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DRS-4010"));
        mvc.perform(get("/api/v1/search").param("q", "TRD where matches(productType, '(?=x)y')").header("Authorization", as("searcher")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DRS-4010"));
        long t = System.nanoTime();                                          // a catastrophic pattern finishes in no time
        mvc.perform(get("/api/v1/search").param("q", "TRD where matches(productType, '(a+)+$')").header("Authorization", as("searcher")))
                .andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat((System.nanoTime() - t) / 1_000_000).isLessThan(5_000);
    }

    @Test
    void aMaskedFieldCannotBeProbedByARegexEither() throws Exception {
        mvc.perform(get("/api/v1/search").param("q", "TRD where matches(book, '^RATES-')").header("Authorization", as("searcher")))
                .andExpect(jsonPath("$.matched").value(14));
        mvc.perform(get("/api/v1/search").param("q", "TRD where matches(book, '^RATES-')").header("Authorization", as("masked")))
                .andExpect(jsonPath("$.matched").value(0));
    }

    @Test
    void aFormKeptForOneCallerIsNotServedToACallerWithMasks() throws Exception {
        // the form is kept per data version; a caller who sees book masked must not get the dropdown built for one who does not
        mvc.perform(get("/api/v1/forms/finance").header("Authorization", as("searcher")))
                .andExpect(jsonPath("$.form.fields[?(@.path=='book')].values[*]", hasItem(org.hamcrest.Matchers.startsWith("RATES-"))));
        mvc.perform(get("/api/v1/forms/finance").header("Authorization", as("masked")))
                .andExpect(jsonPath("$.form.fields[?(@.path=='book')].values[*]", org.hamcrest.Matchers.not(hasItem(org.hamcrest.Matchers.startsWith("RATES-")))));
    }

    private static com.fasterxml.jackson.databind.JsonNode json(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(r.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    /** The rows of a Data Protocol page as maps by column name. */
    static java.util.List<java.util.Map<String, com.fasterxml.jackson.databind.JsonNode>> rows(com.fasterxml.jackson.databind.JsonNode page) {
        java.util.List<String> cols = new java.util.ArrayList<>();
        page.path("columns").forEach(c -> cols.add(c.isTextual() ? c.asText() : c.path("name").asText()));
        java.util.List<java.util.Map<String, com.fasterxml.jackson.databind.JsonNode>> out = new java.util.ArrayList<>();
        page.path("values").forEach(v -> {
            java.util.Map<String, com.fasterxml.jackson.databind.JsonNode> m = new java.util.LinkedHashMap<>();
            for (int i = 0; i < cols.size(); i++) {
                m.put(cols.get(i), v.get(i));
            }
            out.add(m);
        });
        return out;
    }

    /**
     * A FORM's result is a query on a live table (GET /api/v1/rdp/searches): the same rows, columns and order as the search it compiled to,
     * with the search's summary; its next pages are the Data Protocol's, and each reader reads it through their own view.
     */
    @Test
    void aFormsResultIsALiveResultSetWithTheSearchsRowsColumnsAndOrder() throws Exception {
        String command = json(compile("searcher",
                "{\"criteria\":[{\"path\":\"productType\",\"op\":\"in\",\"values\":[\"IRS\",\"SWPT\"]}],\"orderBy\":\"mtm\",\"descending\":true,\"limit\":25}"))
                .path("command").asText();
        var searched = json(mvc.perform(get("/api/v1/search").param("q", command).header("Authorization", as("searcher"))));
        var live = json(mvc.perform(get("/api/v1/rdp/searches").param("q", command).header("Authorization", as("searcher"))));
        org.assertj.core.api.Assertions.assertThat(live.path("search").path("columns")).isEqualTo(searched.path("columns"));
        org.assertj.core.api.Assertions.assertThat(live.path("search").path("labels")).isEqualTo(searched.path("labels"));
        org.assertj.core.api.Assertions.assertThat(live.path("search").path("matched")).isEqualTo(searched.path("matched"));
        var page = rows(live.path("page"));
        org.assertj.core.api.Assertions.assertThat(page).hasSize(searched.path("rows").size()).isNotEmpty();
        java.util.List<String> want = new java.util.ArrayList<>();
        searched.path("rows").forEach(r -> want.add(r.path("ref").path("id").asText()));
        org.assertj.core.api.Assertions.assertThat(page.stream().map(r -> r.get("id").asText()).toList()).containsExactlyElementsOf(want);
        // each row keeps the search's title (LS1): its Title column, null when the title only repeats the id
        for (int i = 0; i < page.size(); i++) {
            var row = searched.path("rows").get(i);
            String title = row.path("title").asText(row.path("ref").path("id").asText());
            var kept = page.get(i).get(com.ash.drishtiplatform.framework.server.live.KindSnapshot.TITLE);
            org.assertj.core.api.Assertions.assertThat(kept).as("the Title column").isNotNull();
            org.assertj.core.api.Assertions.assertThat(kept.isNull() ? page.get(i).get("id").asText() : kept.asText()).isEqualTo(title);
        }
        // a bare mnemonic's table carries the as-of notices as a search's answer does (LS4)
        mvc.perform(get("/api/v1/rdp/kinds/TRD").header("Authorization", as("searcher"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.table").isNotEmpty()).andExpect(jsonPath("$.asOfNotices").isArray());
        org.assertj.core.api.Assertions.assertThat(live.path("asOfNotices").isArray()).isTrue();
        // each row holds the search's values at the columns' fields
        var first = searched.path("rows").get(0).path("values");
        first.fieldNames().forEachRemaining(path -> org.assertj.core.api.Assertions
                .assertThat(page.get(0).get(path.substring(2)).asDouble(0)).as(path).isEqualTo(first.path(path).asDouble(0)));
        String table = live.path("table").asText();
        org.assertj.core.api.Assertions.assertThat(table).startsWith("q-");
        // the next page, sorted another way, through the Data Protocol; its schema offers no write
        mvc.perform(post("/api/v1/rdp/tables/" + table + "/query").contentType(MediaType.APPLICATION_JSON)
                .content("{\"filter\":" + live.path("query").path("filter") + ",\"sort\":[{\"col\":\"id\"}],\"limit\":5}")
                .header("Authorization", as("searcher"))).andExpect(status().isOk()).andExpect(jsonPath("$.values.length()").value(5));
        mvc.perform(get("/api/v1/rdp/tables/" + table).header("Authorization", as("searcher"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.write").doesNotExist());
        // (the trading module's trade blotter, listed here before, is the banking application's: its listing is that copy's to prove)
        mvc.perform(get("/api/v1/rdp/tables").header("Authorization", as("searcher"))).andExpect(status().isOk());
        // a masked reader reads the same table through their own view: the masked book never matches a condition
        var masked = json(mvc.perform(get("/api/v1/rdp/searches").param("q", "TRD where book startswith 'RATES-'").header("Authorization", as("masked"))));
        org.assertj.core.api.Assertions.assertThat(masked.path("page").path("total").asLong()).isZero();
        var plain = json(mvc.perform(get("/api/v1/rdp/searches").param("q", "TRD where book startswith 'RATES-'").header("Authorization", as("searcher"))));
        org.assertj.core.api.Assertions.assertThat(plain.path("page").path("total").asLong()).isPositive();
        mvc.perform(get("/api/v1/rdp/searches").param("q", command).header("Authorization", as("nothing"))).andExpect(status().isForbidden());
    }

    /**
     * Gate 4 F3: a search's table whose source left the cap is never read as a kind called {@code q-<hash>}: its declaration is released, its
     * open table closed, and a read answers 404 "expired: run the search again"; running the search again opens it again.
     */
    @Test
    void aSearchsTableThatLeftTheCapAnswersExpiredAndRunningTheSearchAgainOpensIt(
            @Autowired com.ash.drishtiplatform.framework.server.live.LiveSources sources,
            @Autowired com.ash.drishtiplatform.rachana.live.LiveTables liveTables) throws Exception {
        String q = "TRD where currency == 'USD'";                             // 13 trades: a page of 5 is full
        var live = json(mvc.perform(get("/api/v1/rdp/searches").param("q", q).header("Authorization", as("searcher"))));
        String table = live.path("table").asText();
        String query = "{\"filter\":" + live.path("query").path("filter") + ",\"sort\":[{\"col\":\"id\"}],\"limit\":5}";
        mvc.perform(post("/api/v1/rdp/tables/" + table + "/query").contentType(MediaType.APPLICATION_JSON).content(query)
                .header("Authorization", as("searcher"))).andExpect(status().isOk());
        for (int i = 0; i < com.ash.drishtiplatform.framework.server.live.LiveSources.MAX; i++) {       // other searches push it out
            sources.put("q-other-" + i, new com.ash.drishtiplatform.framework.server.live.LiveSources.Source("trade", null, false, null, null));
        }
        org.assertj.core.api.Assertions.assertThat(sources.get(table)).isEmpty();
        org.assertj.core.api.Assertions.assertThat(liveTables.specs()).as("Rachana holds no spec of the released search")
                .noneMatch(x -> x.name().equals(table));
        mvc.perform(post("/api/v1/rdp/tables/" + table + "/query").contentType(MediaType.APPLICATION_JSON).content(query)
                        .header("Authorization", as("searcher"))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("rdp.table.unknown"))
                .andExpect(jsonPath("$.error.message").value(containsString("has expired: run the search again")))
                .andExpect(jsonPath("$.error.expired").value(true));
        mvc.perform(get("/api/v1/rdp/tables/" + table).header("Authorization", as("searcher"))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.message").value(containsString("has expired")));
        var again = json(mvc.perform(get("/api/v1/rdp/searches").param("q", q).header("Authorization", as("searcher"))));
        org.assertj.core.api.Assertions.assertThat(again.path("table").asText()).isEqualTo(table);
        mvc.perform(post("/api/v1/rdp/tables/" + table + "/query").contentType(MediaType.APPLICATION_JSON).content(query)
                .header("Authorization", as("searcher"))).andExpect(status().isOk()).andExpect(jsonPath("$.values.length()").value(5));
    }
}

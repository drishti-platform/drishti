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

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * W17: structured search over trades, honouring entitlements and redaction. The trades are the finance example pack's
 * (examples/packs/finance, served by the demo source from its samples: 16 trades, camelCase fields, 12 of product type IRS; {@code trader}
 * is masked by the shipped {@code drishti.security.redact}); the trading pack's trades the test read before went with the banking
 * application. The finance pack names no key fields ({@code columns:}), so a result's columns are the fields its query reads.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=finance",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.searcher.kinds[0]=trade", "drishti.security.roles.searcher.raw=true",
        "drishti.security.roles.masked.kinds[0]=trade", "drishti.security.roles.masked.raw=false",
        "drishti.security.roles.nothing.kinds[0]=ir-curve"})    // nothing: a kind of no loaded pack
@Tag("kernel")
@AutoConfigureMockMvc
class StructuredSearchTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;

    private String as(String role) {
        return "Bearer " + tokens.mint("u-" + role, List.of(role), 300);
    }

    @Test
    void findsSortsAndLimitsByFieldValues() throws Exception {
        // ten IRS trades have a notional of 20m or more (20m … 80m)
        String body = mvc.perform(get("/api/v1/search").param("q", "TRD where productType = 'IRS' and notional >= 20m order by notional desc limit 5")
                        .header("Authorization", as("searcher")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("trade"))
                .andExpect(jsonPath("$.rows", hasSize(5)))
                .andExpect(jsonPath("$.matched").value(10))
                .andReturn().getResponse().getContentAsString();
        JsonNode rows = new ObjectMapper().readTree(body).get("rows");
        rows.forEach(r -> Assertions.assertThat(r.path("values").path("$.notional").asDouble()).isGreaterThan(19_999_999.0));   // a number of either JSON form
        for (int i = 1; i < rows.size(); i++) {
            Assertions.assertThat(rows.get(i - 1).get("values").get("$.notional").asDouble()).isGreaterThanOrEqualTo(rows.get(i).get("values").get("$.notional").asDouble());
        }
        // the fields the query reads (no pack key field: the finance pack declares none)
        Assertions.assertThat(new ObjectMapper().readTree(body).get("columns").toString()).contains("$.productType", "$.notional");
    }

    @Test
    void aRedactedFieldCannotBeProbedAndAKindYouCannotOpenIsRefused() throws Exception {
        String q = "TRD where trader startswith 'A.'";                       // A. Shah's five trades
        mvc.perform(get("/api/v1/search").param("q", q).header("Authorization", as("searcher")))
                .andExpect(jsonPath("$.matched").value(greaterThan(0)));
        mvc.perform(get("/api/v1/search").param("q", q).header("Authorization", as("masked")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.matched").value(0));
        mvc.perform(get("/api/v1/search").param("q", "TRD where notional > 0").header("Authorization", as("nothing")))
                .andExpect(status().isForbidden());
    }

    @Test
    void badQueriesSayWhy() throws Exception {
        mvc.perform(get("/api/v1/search").param("q", "TRD where mtm >").header("Authorization", as("searcher")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DRS-4004"));
        mvc.perform(get("/api/v1/search").param("q", "TRD where name = 'open").header("Authorization", as("searcher")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("not closed")));
    }

    private org.springframework.test.web.servlet.ResultActions command(String text) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/command")
                .header("Authorization", as("searcher")).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + text + "\"}")).andExpect(status().isOk());
    }

    @Test
    void oneMatchOpensAndSeveralGiveAPickList() throws Exception {
        command("TRD IRS-48213 <GO>").andExpect(jsonPath("$.ref.id").value("IRS-48213"));                        // exists: opened
        command("trd irs-48213").andExpect(jsonPath("$.ref.id").value("IRS-48213"));                              // case never matters
        command("TRD IRS-472").andExpect(jsonPath("$.ref").doesNotExist())                                   // IRS-47200 … IRS-47209: pick one
                .andExpect(jsonPath("$.list").value("TRD IRS-472")).andExpect(jsonPath("$.matched").value(10));
        command("TRD productType=irs").andExpect(jsonPath("$.ref").doesNotExist()).andExpect(jsonPath("$.matched").value(12));
        command("TRD productType=irs and direction=nobody").andExpect(jsonPath("$.matched").value(0));

        // the finance pack names no key fields (columns:), so only the field the query reads is asserted among the columns
        mvc.perform(get("/api/v1/search").param("q", "TRD productType=IRS").header("Authorization", as("searcher")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows", hasSize(12)))
                .andExpect(jsonPath("$.rows[*].values['$.productType']", everyItem(org.hamcrest.Matchers.is("IRS"))))
                .andExpect(jsonPath("$.columns", org.hamcrest.Matchers.hasItems("$.productType")));
        mvc.perform(get("/api/v1/search").param("q", "TRD IRS-472").header("Authorization", as("searcher")))
                .andExpect(jsonPath("$.rows[*].ref.id", everyItem(org.hamcrest.Matchers.startsWith("IRS-472"))));
        mvc.perform(get("/api/v1/search").param("q", "TRD IRS-48213").header("Authorization", as("nothing"))).andExpect(status().isForbidden());
    }

    @Test
    void aPacksCodeOpensItsOverview() throws Exception {
        command("FIN").andExpect(jsonPath("$.pack").value("finance")).andExpect(jsonPath("$.ref").doesNotExist());
        command("finance").andExpect(jsonPath("$.pack").value("finance"));
        // the kinds in the pack's order, trade first (its 16 sample trades); the finance pack names no key columns, so the first
        // column (the trading pack's SOURCE_SYSTEM) is not asserted
        mvc.perform(get("/api/v1/packs/FIN/overview").header("Authorization", as("searcher")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("FIN"))
                .andExpect(jsonPath("$.kinds[0].kind").value("trade"))
                .andExpect(jsonPath("$.kinds[0].mnemonic").value("TRD"))
                .andExpect(jsonPath("$.kinds[0].count").value(greaterThan(10)));
        mvc.perform(get("/api/v1/packs/finance/overview").header("Authorization", as("nothing")))
                .andExpect(jsonPath("$.kinds").isEmpty());                                     // kinds you may not open are left out
    }

    @Test
    void aliasesExpandAndHistoryRemembersWhatWasRead() throws Exception {
        String me = as("searcher");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/command/aliases").header("Authorization", me)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"revs\":\"TRD productType=IRS\",\"first\":\"TRD IRS-48213\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.REVS").value("TRD productType=IRS"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/command/aliases").header("Authorization", me)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"TRD\":\"TRD T-1\"}"))
                .andExpect(status().isBadRequest());                                                 // a mnemonic is not free
        command("first <GO>").andExpect(jsonPath("$.ref.id").value("IRS-48213"));
        command("revs").andExpect(jsonPath("$.matched").value(12));
        java.util.concurrent.TimeUnit.MILLISECONDS.sleep(300);                                    // history is written in the background
        mvc.perform(get("/api/v1/command/history").header("Authorization", me))
                .andExpect(jsonPath("$[0]").value("revs")).andExpect(jsonPath("$[1]").value("first"));
    }

    @Test
    void authorsKeepTestEntitiesPerSutra() throws Exception {
        var put = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/me/studio-tests/irs-fixfloat")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("[{\"kind\":\"trade\",\"id\":\"IRS-48213\"},{\"kind\":\"trade\",\"id\":\"IRS-48213\"},{\"kind\":\"trade\",\"id\":\"IRS-47102\"}]");
        mvc.perform(put.header("Authorization", as("admin"))).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));   // duplicates once
        mvc.perform(get("/api/v1/me/studio-tests/irs-fixfloat").header("Authorization", as("admin"))).andExpect(jsonPath("$[1].id").value("IRS-47102"));
        mvc.perform(get("/api/v1/me/studio-tests/irs-fixfloat").header("Authorization", as("searcher"))).andExpect(status().isForbidden());
    }

    @Test
    void searchesComeAsCsvForSpreadsheets() throws Exception {
        String csv = mvc.perform(get("/api/v1/search/csv").param("q", "TRD productType=IRS").header("Authorization", as("searcher")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String[] lines = csv.split("\r\n");
        org.assertj.core.api.Assertions.assertThat(lines[0]).startsWith("kind,id,title,");
        org.assertj.core.api.Assertions.assertThat(lines).hasSize(13);                             // a header and the 12 IRS trades
        org.assertj.core.api.Assertions.assertThat(lines[1]).startsWith("trade,IRS-");
        org.assertj.core.api.Assertions.assertThat(csv).doesNotContainPattern("\\dE\\d");                // numbers in full, never 1.99E8
    }

    @Test
    void searchesComeAsJsonLinesWithTheCsvsColumnNames() throws Exception {
        var res = mvc.perform(get("/api/v1/search/jsonl").param("q", "TRD productType=IRS").header("Authorization", as("searcher")))
                .andExpect(status().isOk()).andReturn().getResponse();
        org.assertj.core.api.Assertions.assertThat(res.getContentType()).startsWith("application/jsonl");
        String[] lines = res.getContentAsString().split("\n");
        org.assertj.core.api.Assertions.assertThat(lines).hasSize(12);                             // one IRS trade a line, no header
        var first = new com.fasterxml.jackson.databind.ObjectMapper().readTree(lines[0]);
        org.assertj.core.api.Assertions.assertThat(first.get("kind").asText()).isEqualTo("trade");
        org.assertj.core.api.Assertions.assertThat(first.get("id").asText()).startsWith("IRS-");
        String header = mvc.perform(get("/api/v1/search/csv").param("q", "TRD productType=IRS").header("Authorization", as("searcher")))
                .andReturn().getResponse().getContentAsString().split("\r\n")[0];
        java.util.List<String> keys = new java.util.ArrayList<>();
        first.fieldNames().forEachRemaining(keys::add);
        org.assertj.core.api.Assertions.assertThat(String.join(",", keys)).isEqualTo(header.replace("\"", ""));
    }

    @Test
    void aPhraseBecomesASearchThatRuns() throws Exception {
        // the amount goes to the kind's main number (mtm), the value to the one field holding it (book); USD is not used as the value
        // word here because the finance trades hold it in several fields (currency, valuation.currency, premium.currency …)
        String body = mvc.perform(get("/api/v1/phrase").param("text", "trades over 1m in RATES-NY-3, biggest first").header("Authorization", as("searcher")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("TRD where mtm > 1000000 and book = 'RATES-NY-3' order by mtm desc"))
                .andExpect(jsonPath("$.steps[0].meaning").value(org.hamcrest.Matchers.containsString("TRD")))
                .andReturn().getResponse().getContentAsString();
        String query = new com.fasterxml.jackson.databind.ObjectMapper().readTree(body).path("query").asText();
        String found = mvc.perform(get("/api/v1/search").param("q", query).header("Authorization", as("searcher"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Assertions.assertThat(new com.fasterxml.jackson.databind.ObjectMapper().readTree(found).path("rows").path(0).path("values").path("$.mtm").asDouble())
                .isGreaterThan(1000000.0);
        mvc.perform(get("/api/v1/phrase").param("text", "the weather tomorrow").header("Authorization", as("searcher")))
                .andExpect(jsonPath("$.query").doesNotExist()).andExpect(jsonPath("$.problem").exists());
    }

    @Test
    void aMnemonicAloneSuggestsItsKind() throws Exception {
        mvc.perform(get("/api/v1/command/suggest").param("q", "TRD").header("Authorization", as("searcher"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type=='entity')].kind", everyItem(org.hamcrest.Matchers.is("trade"))))
                // the pack's trades (which ones depends on the source's order; the trading pack's Endur id 1000001 is the application's)
                .andExpect(jsonPath("$[?(@.type=='entity')].id", org.hamcrest.Matchers.not(org.hamcrest.Matchers.empty())))
                .andExpect(jsonPath("$[?(@.type=='entity')].id", everyItem(org.hamcrest.Matchers.matchesPattern("(IRS|FXS|CFT|XCS|SWPT)-\\d+"))))
                .andExpect(jsonPath("$[?(@.type=='mnemonic')].mnemonic", org.hamcrest.Matchers.hasItem("TRD")));
    }
}

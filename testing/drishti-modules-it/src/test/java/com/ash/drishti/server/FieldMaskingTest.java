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
package com.ash.drishti.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishti.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Field masks mean the same everywhere (QA 2026-10-01 SEC-03, SEC-04, SEC-07, SEC-14): a role without {@code raw} sees the
 * fields in {@code drishti.security.redact} as {@code •••} in views (strip, title, tables, panel records, values derived
 * from them, the live stream, monitors), in Impact and in the type-ahead, and cannot find an entity through them; a role
 * with {@code raw} sees the values.
 */
@Tag("module")
@Tag("module-banking")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.packs.enabled=trading,counterparty-risk,market-risk",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.redact=trader,counterparty,mtm,TRADER_ID,COUNTERPARTY,MTM,NOTIONAL",
        "drishti.security.roles.masked.kinds[0]=*", "drishti.security.roles.masked.raw=false",
        "drishti.security.roles.full.kinds[0]=*", "drishti.security.roles.full.raw=true"})
@AutoConfigureMockMvc
class FieldMaskingTest {

    static final String MASK = "•••";

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired com.ash.drishti.identity.UserService users;
    @Autowired com.ash.drishti.server.security.MaskCoverage coverage;
    private final ObjectMapper json = new ObjectMapper();

    private String as(String role) {
        return "Bearer " + tokens.mint("u-" + role, List.of(role), 300);
    }

    private JsonNode read(String url, String role, String... params) throws Exception {
        var req = get(url).header("Authorization", as(role));
        for (int i = 0; i + 1 < params.length; i += 2) {
            req = req.param(params[i], params[i + 1]);
        }
        return json.readTree(mvc.perform(req).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static JsonNode cell(JsonNode cells, String label) {
        for (JsonNode c : cells) {
            if (label.equals(c.path("label").asText())) {
                return c;
            }
        }
        throw new AssertionError("no cell " + label + " in " + cells);
    }

    private static int column(JsonNode table, String label) {
        JsonNode columns = table.path("columns");
        for (int i = 0; i < columns.size(); i++) {
            JsonNode c = columns.get(i);
            if (label.equals(c.isTextual() ? c.asText() : c.path("label").asText())) {
                return i;
            }
        }
        throw new AssertionError("no column " + label + " in " + columns);
    }

    private static JsonNode panel(JsonNode view, String id) {
        for (JsonNode p : view.path("panels")) {
            if (id.equals(p.path("id").asText())) {
                return p;
            }
        }
        throw new AssertionError("no panel " + id);
    }

    @Test
    void viewsMaskTheStripTitleTablesRecordsAndDerivedValues() throws Exception {
        JsonNode full = read("/api/v1/views/trade/MX-20000001", "full");
        assertThat(full.path("title").path("with").path("text").asText()).isEqualTo("CP-MERIDIAN-RE");
        assertThat(cell(full.path("strip"), "Notional").path("text").asText()).isEqualTo("AUD 242,000,000");

        JsonNode view = read("/api/v1/views/trade/MX-20000001", "masked");
        String text = view.toString();
        assertThat(text).doesNotContain("CP-MERIDIAN-RE", "\"id\":\"" + MASK);   // nor a link to a masked id
        assertThat(cell(view.path("strip"), "Notional").path("text").asText()).contains(MASK);   // the legs' notional is masked
        assertThat(view.path("title").path("with").path("text").asText()).isEqualTo(MASK);
        assertThat(view.path("title").path("with").has("link") && !view.path("title").path("with").path("link").isNull()).isFalse();
        assertThat(cell(panel(view, "ticket").path("data").path("fields"), "Counterparty").path("text").asText()).isEqualTo(MASK);

        JsonNode value = read("/api/v1/views/trade-valuation/TVAL-MX-20000001", "full");
        assertThat(cell(value.path("strip"), "MTM").path("text").asText()).isEqualTo("+1,876,068");
        JsonNode mtm = cell(read("/api/v1/views/trade-valuation/TVAL-MX-20000001", "masked").path("strip"), "MTM");
        assertThat(mtm.path("text").asText()).isEqualTo(MASK);
        assertThat(mtm.path("tone").asText(null)).isNull();                  // the sign of a masked value is not shown either

        JsonNode ns = read("/api/v1/views/netting-set/NS-MERIDIAN-RE-NY", "masked");
        JsonNode table = panel(ns, "trades").path("data");
        int mtmColumn = column(table, "MTM");
        for (JsonNode row : table.path("rows")) {
            assertThat(row.path("cells").get(mtmColumn).path("text").asText()).isEqualTo(MASK);
        }
        assertThat(table.path("total").path("cells").get(mtmColumn).path("text").asText()).isEqualTo(MASK);   // never added up
        assertThat(panel(ns, "byAsset").path("data").path("bars").size()).isZero();
        assertThat(ns.toString()).doesNotContain("Meridian Reinsurance", "\"id\":\"" + MASK, "\"text\":\"" + MASK + "\",\"link\"");

        // the panel's Pivot (the pivot engine on the panel's rows): a masked field is not read at all, so it is no field to pivot by or sum
        JsonNode fields = read("/api/v1/pivot/catalogue?source=panel/netting-set/trades/NS-MERIDIAN-RE-NY", "masked").path("fields");
        assertThat(fields.toString()).doesNotContain("\"MTM\"").doesNotContain(MASK);
        JsonNode fullFields = read("/api/v1/pivot/catalogue?source=panel/netting-set/trades/NS-MERIDIAN-RE-NY", "full").path("fields");
        assertThat(fullFields.toString()).contains("\"MTM\"");
        mvc.perform(post("/api/v1/pivot/query").header("Authorization", as("masked")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"source\":\"panel/netting-set/trades/NS-MERIDIAN-RE-NY\",\"values\":[\"sum(MTM)\"]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void theLiveStreamAndMonitorsCarryMaskedValues() throws Exception {
        MvcResult r = mvc.perform(get("/api/v1/views/trade-valuation/TVAL-MX-20000001/stream").header("Authorization", as("masked"))).andReturn();
        String body = "";
        for (int i = 0; i < 100 && !body.contains("event:view"); i++) {
            Thread.sleep(50);
            body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        }
        assertThat(body).contains("event:view", "{\"label\":\"MTM\",\"text\":\"" + MASK + "\"").doesNotContain("CP-MERIDIAN-RE");

        mvc.perform(put("/api/v1/me/monitors/Watch").header("Authorization", as("masked")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"entities\":[{\"kind\":\"trade-valuation\",\"id\":\"TVAL-MX-20000001\"}]}")).andExpect(status().is2xxSuccessful());
        JsonNode rows = read("/api/v1/me/monitors/Watch", "masked");
        assertThat(rows.toString()).contains(MASK).doesNotContain("CP-MERIDIAN-RE", "1,876,068");
    }

    @Test
    void impactNeitherListsWhatOnlyAMaskedFieldTiesInNorShowsAMaskedMeasure() throws Exception {
        JsonNode full = read("/api/v1/impact/counterparty/CP-MERIDIAN-RE", "full");
        assertThat(kinds(full)).contains("trade");

        JsonNode masked = read("/api/v1/impact/counterparty/CP-MERIDIAN-RE", "masked");
        assertThat(kinds(masked)).doesNotContain("trade", "netting-set");          // tied in only through the masked counterparty
        assertThat(masked.toString()).doesNotContain("MX-20000001");

        JsonNode ns = read("/api/v1/impact/netting-set/NS-MERIDIAN-RE-NY", "masked");
        JsonNode trades = group(ns, "trade-valuation");                            // the valuations in the netting set, measured by their MTM
        assertThat(trades.path("items").size()).isPositive();
        for (JsonNode item : trades.path("items")) {
            assertThat(item.path("measure").asText()).isEqualTo(MASK);
        }
        assertThat(trades.path("total").asText()).isEqualTo(MASK);
        JsonNode nsFull = read("/api/v1/impact/netting-set/NS-MERIDIAN-RE-NY", "full");
        assertThat(group(nsFull, "trade-valuation").path("total").asText()).isNotEqualTo(MASK).isNotEmpty();
    }

    private static List<String> kinds(JsonNode impact) {
        List<String> out = new ArrayList<>();
        impact.path("groups").forEach(g -> out.add(g.path("kind").asText()));
        return out;
    }

    private static JsonNode group(JsonNode impact, String kind) {
        for (JsonNode g : impact.path("groups")) {
            if (kind.equals(g.path("kind").asText())) {
                return g;
            }
        }
        throw new AssertionError("no " + kind + " group in " + impact);
    }

    @Test
    void typeAheadNeitherShowsNorMatchesMaskedValues() throws Exception {
        JsonNode full = read("/api/v1/command/suggest", "full", "q", "TRD CP-MERIDIAN-RE", "limit", "50");
        assertThat(full.toString()).contains("MX-20000001");
        assertThat(read("/api/v1/command/suggest", "full", "q", "TRD MX-2000000").toString()).contains("CP-MERIDIAN-RE");

        JsonNode byId = read("/api/v1/command/suggest", "masked", "q", "TRD MX-2000000");
        assertThat(byId.size()).isPositive();
        assertThat(byId.toString()).doesNotContain("CP-MERIDIAN-RE");
        JsonNode byName = read("/api/v1/command/suggest", "masked", "q", "TRD CP-MERIDIAN-RE", "limit", "50");
        assertThat(byName.toString()).doesNotContain("MX-20000001");
    }

    @Test
    void theRangesAfterAnIdKeepTheirLabelsForEveryUser() throws Exception {
        // QA1-06: a caller with masks sees the range rows as ranges (30, 3M, YTD, 30 DIFF), not retitled as the entity, and a partial
        // range (TRD MX-20000001 3) still offers the ranges that start with it
        for (String role : List.of("full", "masked")) {
            JsonNode after = read("/api/v1/command/suggest", role, "q", "TRD MX-20000001 ");
            List<String> titles = new ArrayList<>();
            List<String> subtitles = new ArrayList<>();
            after.forEach(s -> {
                if ("range".equals(s.path("type").asText())) {
                    titles.add(s.path("title").asText());
                    subtitles.add(s.path("subtitle").asText());
                }
            });
            assertThat(titles).as(role).containsExactly("30", "3M", "YTD", "30 DIFF");
            assertThat(subtitles.get(1)).as(role).contains("3 months");
            assertThat(after.get(0).path("type").asText()).as(role).isEqualTo("range");
            JsonNode partial = read("/api/v1/command/suggest", role, "q", "TRD MX-20000001 3");
            List<String> completes = new ArrayList<>();
            partial.forEach(s -> completes.add(s.path("complete").asText()));
            assertThat(completes).as(role).contains("TRD MX-20000001 30", "TRD MX-20000001 3M", "TRD MX-20000001 30 DIFF");
        }
    }

    @Test
    void alertsAndPhrasesCannotProbeAMaskedField() throws Exception {
        if (users.find("u-masked").isEmpty()) {                   // an alert rule is evaluated as its owner: a person of the directory
            users.create("test", "u-masked", new com.ash.drishti.identity.UserService.Profile("u-masked", "", "", java.util.Set.of("masked"), true),
                    "Str0ng-Passw0rd-masked", false);
        }
        String probe = "{\"severity\":\"info\",\"source\":{\"type\":\"field\",\"kind\":\"trade\",\"id\":\"MX-20000001\",\"field\":\"%s\"},"
                + "\"condition\":{\"type\":\"rule\"},\"trigger\":{\"mode\":\"after-load\",\"kind\":\"trade\"}}";
        mvc.perform(put("/api/v1/alerts/rules/Probe").header("Authorization", as("masked")).contentType(MediaType.APPLICATION_JSON)
                .content(String.format(probe, "$.COUNTERPARTY == 'CP-MERIDIAN-RE'"))).andExpect(status().isOk());
        mvc.perform(put("/api/v1/alerts/rules/Shown").header("Authorization", as("masked")).contentType(MediaType.APPLICATION_JSON)
                .content(String.format(probe, "$.QUANTITY > 0"))).andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/alerts/rules/Probe/check").header("Authorization", as("masked")))
                .andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/alerts/rules/Shown/check").header("Authorization", as("masked")))
                .andExpect(status().isOk());
        JsonNode raised = new com.fasterxml.jackson.databind.ObjectMapper().readTree(mvc.perform(get("/api/v1/alerts").header("Authorization", as("masked")))
                .andReturn().getResponse().getContentAsString());
        assertThat(raised).isNotEmpty().allSatisfy(e -> {                 // the rule on the masked counterparty never fires, and no message carries it
            assertThat(e.path("title").asText()).isEqualTo("Shown");
            assertThat(e.toString()).doesNotContain("CP-MERIDIAN-RE");
        });

        JsonNode full = read("/api/v1/phrase", "full", "text", "trades of trader TRDR-ASHAH");
        JsonNode masked = read("/api/v1/phrase", "masked", "text", "trades of trader TRDR-ASHAH");
        assertThat(full.path("query").asText()).contains("TRDR-ASHAH");
        assertThat(masked.path("query").asText()).doesNotContain("TRDR-ASHAH");
    }

    @Test
    void aMaskInAnotherConventionStillMasksAndAMaskThatMatchesNothingIsReported() {
        assertThat(com.ash.drishti.server.security.Entitlements.matches(List.of("counterpartyId"), "COUNTERPARTY_ID", "COUNTERPARTY_ID")).isTrue();
        assertThat(com.ash.drishti.server.security.Entitlements.matches(List.of("trader_id"), "TRADER_ID", "TICKET.TRADER_ID")).isTrue();
        assertThat(com.ash.drishti.server.security.Entitlements.matches(List.of("lifecycle.timeline.description"), "DESCRIPTION",
                "LIFECYCLE.TIMELINE.DESCRIPTION")).isTrue();
        assertThat(com.ash.drishti.server.security.Entitlements.matches(List.of("counterpartyId"), "COUNTERPARTY", "COUNTERPARTY")).isFalse();
        assertThat(coverage.unmatched()).contains("trader").doesNotContain("TRADER_ID", "COUNTERPARTY", "MTM", "NOTIONAL", "mtm", "counterparty");
    }

    @Test
    void aPivotNeverGroupsByAMaskedField() throws Exception {
        // the pivot engine on the trades (what the search results' Pivot opens): a masked field is not read, so a pivot by it is refused
        // before anything is read, and no value of it reaches an answer
        MvcResult r = mvc.perform(post("/api/v1/pivot/query").header("Authorization", as("masked")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"source\":\"trade\",\"rows\":[\"COUNTERPARTY\"],\"values\":[\"count()\"]}")).andReturn();
        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        if (r.getResponse().getStatus() == 200) {
            assertThat(body).doesNotContain("CP-MERIDIAN-RE");
        } else {
            assertThat(r.getResponse().getStatus()).as(body).isIn(400, 403);
        }
    }
}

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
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
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.packs.enabled=workplan",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.redact=owner,vendor,cost,OWNER_ID,VENDOR,COST,ESTIMATE",
        "drishti.security.roles.masked.kinds[0]=*", "drishti.security.roles.masked.raw=false",
        "drishti.security.roles.full.kinds[0]=*", "drishti.security.roles.full.raw=true"})
@AutoConfigureMockMvc
class FieldMaskingTest {

    static final String MASK = "•••";

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired com.ash.drishtiplatform.framework.identity.UserService users;
    @Autowired com.ash.drishtiplatform.framework.server.security.MaskCoverage coverage;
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
        JsonNode full = read("/api/v1/views/task/TSK-1001", "full");
        assertThat(full.path("title").path("with").path("text").asText()).isEqualTo("VND-ACME");
        assertThat(cell(full.path("strip"), "Estimate").path("text").asText()).isEqualTo("USD 4,000");

        JsonNode view = read("/api/v1/views/task/TSK-1001", "masked");
        String text = view.toString();
        assertThat(text).doesNotContain("VND-ACME", "\"id\":\"" + MASK);   // nor a link to a masked id
        assertThat(cell(view.path("strip"), "Estimate").path("text").asText()).contains(MASK);   // the legs' estimate is masked
        assertThat(view.path("title").path("with").path("text").asText()).isEqualTo(MASK);
        assertThat(view.path("title").path("with").has("link") && !view.path("title").path("with").path("link").isNull()).isFalse();
        assertThat(cell(panel(view, "ticket").path("data").path("fields"), "Vendor").path("text").asText()).isEqualTo(MASK);

        JsonNode value = read("/api/v1/views/task-cost/COST-TSK-1001", "full");
        assertThat(cell(value.path("strip"), "Cost").path("text").asText()).isEqualTo("+1,876,068");
        JsonNode cost = cell(read("/api/v1/views/task-cost/COST-TSK-1001", "masked").path("strip"), "Cost");
        assertThat(cost.path("text").asText()).isEqualTo(MASK);
        assertThat(cost.path("tone").asText(null)).isNull();                  // the sign of a masked value is not shown either

        JsonNode ns = read("/api/v1/views/work-package/WP-ATLAS-NY", "masked");
        JsonNode table = panel(ns, "trades").path("data");
        int costColumn = column(table, "Cost");
        for (JsonNode row : table.path("rows")) {
            assertThat(row.path("cells").get(costColumn).path("text").asText()).isEqualTo(MASK);
        }
        assertThat(table.path("total").path("cells").get(costColumn).path("text").asText()).isEqualTo(MASK);   // never added up
        assertThat(panel(ns, "byAsset").path("data").path("bars").size()).isZero();
        assertThat(ns.toString()).doesNotContain("Acme Supplies", "\"id\":\"" + MASK, "\"text\":\"" + MASK + "\",\"link\"");

        // the panel's Pivot (the pivot engine on the panel's rows): a masked field is not read at all, so it is no field to pivot by or sum
        JsonNode fields = read("/api/v1/pivot/catalogue?source=panel/work-package/trades/WP-ATLAS-NY", "masked").path("fields");
        assertThat(fields.toString()).doesNotContain("\"COST\"").doesNotContain(MASK);
        JsonNode fullFields = read("/api/v1/pivot/catalogue?source=panel/work-package/trades/WP-ATLAS-NY", "full").path("fields");
        assertThat(fullFields.toString()).contains("\"COST\"");
        mvc.perform(post("/api/v1/pivot/query").header("Authorization", as("masked")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"source\":\"panel/work-package/trades/WP-ATLAS-NY\",\"values\":[\"sum(COST)\"]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void theLiveStreamAndMonitorsCarryMaskedValues() throws Exception {
        MvcResult r = mvc.perform(get("/api/v1/views/task-cost/COST-TSK-1001/stream").header("Authorization", as("masked"))).andReturn();
        String body = "";
        for (int i = 0; i < 100 && !body.contains("event:view"); i++) {
            Thread.sleep(50);
            body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        }
        assertThat(body).contains("event:view", "{\"label\":\"Cost\",\"text\":\"" + MASK + "\"").doesNotContain("VND-ACME");

        mvc.perform(put("/api/v1/me/monitors/Watch").header("Authorization", as("masked")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"entities\":[{\"kind\":\"task-cost\",\"id\":\"COST-TSK-1001\"}]}")).andExpect(status().is2xxSuccessful());
        JsonNode rows = read("/api/v1/me/monitors/Watch", "masked");
        assertThat(rows.toString()).contains(MASK).doesNotContain("VND-ACME", "1,876,068");
    }

    @Test
    void impactNeitherListsWhatOnlyAMaskedFieldTiesInNorShowsAMaskedMeasure() throws Exception {
        JsonNode full = read("/api/v1/impact/vendor/VND-ACME", "full");
        assertThat(kinds(full)).contains("task");

        JsonNode masked = read("/api/v1/impact/vendor/VND-ACME", "masked");
        assertThat(kinds(masked)).doesNotContain("task", "work-package");          // tied in only through the masked vendor
        assertThat(masked.toString()).doesNotContain("TSK-1001");

        JsonNode ns = read("/api/v1/impact/work-package/WP-ATLAS-NY", "masked");
        JsonNode costs = group(ns, "task-cost");                            // the costs in the work package, measured by their cost
        assertThat(costs.path("items").size()).isPositive();
        for (JsonNode item : costs.path("items")) {
            assertThat(item.path("measure").asText()).isEqualTo(MASK);
        }
        assertThat(costs.path("total").asText()).isEqualTo(MASK);
        JsonNode nsFull = read("/api/v1/impact/work-package/WP-ATLAS-NY", "full");
        assertThat(group(nsFull, "task-cost").path("total").asText()).isNotEqualTo(MASK).isNotEmpty();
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
        JsonNode full = read("/api/v1/command/suggest", "full", "q", "TSK VND-ACME", "limit", "50");
        assertThat(full.toString()).contains("TSK-1001");
        assertThat(read("/api/v1/command/suggest", "full", "q", "TSK TSK-100").toString()).contains("VND-ACME");

        JsonNode byId = read("/api/v1/command/suggest", "masked", "q", "TSK TSK-100");
        assertThat(byId.size()).isPositive();
        assertThat(byId.toString()).doesNotContain("VND-ACME");
        JsonNode byName = read("/api/v1/command/suggest", "masked", "q", "TSK VND-ACME", "limit", "50");
        assertThat(byName.toString()).doesNotContain("TSK-1001");
    }

    @Test
    void theRangesAfterAnIdKeepTheirLabelsForEveryUser() throws Exception {
        // QA1-06: a caller with masks sees the range rows as ranges (30, 3M, YTD, 30 DIFF), not retitled as the entity, and a partial
        // range (TSK TSK-1001 3) still offers the ranges that start with it
        for (String role : List.of("full", "masked")) {
            JsonNode after = read("/api/v1/command/suggest", role, "q", "TSK TSK-1001 ");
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
            JsonNode partial = read("/api/v1/command/suggest", role, "q", "TSK TSK-1001 3");
            List<String> completes = new ArrayList<>();
            partial.forEach(s -> completes.add(s.path("complete").asText()));
            assertThat(completes).as(role).contains("TSK TSK-1001 30", "TSK TSK-1001 3M", "TSK TSK-1001 30 DIFF");
        }
    }

    @Test
    void alertsAndPhrasesCannotProbeAMaskedField() throws Exception {
        if (users.find("u-masked").isEmpty()) {                   // an alert rule is evaluated as its owner: a person of the directory
            users.create("test", "u-masked", new com.ash.drishtiplatform.framework.identity.UserService.Profile("u-masked", "", "", java.util.Set.of("masked"), true),
                    "Str0ng-Passw0rd-masked", false);
        }
        String probe = "{\"severity\":\"info\",\"source\":{\"type\":\"field\",\"kind\":\"task\",\"id\":\"TSK-1001\",\"field\":\"%s\"},"
                + "\"condition\":{\"type\":\"rule\"},\"trigger\":{\"mode\":\"after-load\",\"kind\":\"task\"}}";
        mvc.perform(put("/api/v1/alerts/rules/Probe").header("Authorization", as("masked")).contentType(MediaType.APPLICATION_JSON)
                .content(String.format(probe, "$.VENDOR == 'VND-ACME'"))).andExpect(status().isOk());
        mvc.perform(put("/api/v1/alerts/rules/Shown").header("Authorization", as("masked")).contentType(MediaType.APPLICATION_JSON)
                .content(String.format(probe, "$.QUANTITY > 0"))).andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/alerts/rules/Probe/check").header("Authorization", as("masked")))
                .andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/alerts/rules/Shown/check").header("Authorization", as("masked")))
                .andExpect(status().isOk());
        JsonNode raised = new com.fasterxml.jackson.databind.ObjectMapper().readTree(mvc.perform(get("/api/v1/alerts").header("Authorization", as("masked")))
                .andReturn().getResponse().getContentAsString());
        assertThat(raised).isNotEmpty().allSatisfy(e -> {                 // the rule on the masked vendor never fires, and no message carries it
            assertThat(e.path("title").asText()).isEqualTo("Shown");
            assertThat(e.toString()).doesNotContain("VND-ACME");
        });

        JsonNode full = read("/api/v1/phrase", "full", "text", "tasks of owner OWN-ANA");
        JsonNode masked = read("/api/v1/phrase", "masked", "text", "tasks of owner OWN-ANA");
        assertThat(full.path("query").asText()).contains("OWN-ANA");
        assertThat(masked.path("query").asText()).doesNotContain("OWN-ANA");
    }

    @Test
    void aMaskInAnotherConventionStillMasksAndAMaskThatMatchesNothingIsReported() {
        assertThat(com.ash.drishtiplatform.framework.server.security.Entitlements.matches(List.of("vendorId"), "VENDOR_ID", "VENDOR_ID")).isTrue();
        assertThat(com.ash.drishtiplatform.framework.server.security.Entitlements.matches(List.of("owner_id"), "OWNER_ID", "TICKET.OWNER_ID")).isTrue();
        assertThat(com.ash.drishtiplatform.framework.server.security.Entitlements.matches(List.of("lifecycle.timeline.description"), "DESCRIPTION",
                "LIFECYCLE.TIMELINE.DESCRIPTION")).isTrue();
        assertThat(com.ash.drishtiplatform.framework.server.security.Entitlements.matches(List.of("vendorId"), "VENDOR", "VENDOR")).isFalse();
        assertThat(coverage.unmatched()).contains("owner").doesNotContain("OWNER_ID", "VENDOR", "COST", "ESTIMATE", "cost", "vendor");
    }

    @Test
    void aPivotNeverGroupsByAMaskedField() throws Exception {
        // the pivot engine on the tasks (what the search results' Pivot opens): a masked field is not read, so a pivot by it is refused
        // before anything is read, and no value of it reaches an answer
        MvcResult r = mvc.perform(post("/api/v1/pivot/query").header("Authorization", as("masked")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"source\":\"task\",\"rows\":[\"VENDOR\"],\"values\":[\"count()\"]}")).andReturn();
        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        if (r.getResponse().getStatus() == 200) {
            assertThat(body).doesNotContain("VND-ACME");
        } else {
            assertThat(r.getResponse().getStatus()).as(body).isIn(400, 403);
        }
    }
}

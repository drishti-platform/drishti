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
package com.ash.drishti.banking.exposure;

import com.ash.drishti.banking.SiteFiles;
import com.ash.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishti.server.PinnedBusinessDate;
import com.ash.drishti.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The exposure engine's API over a tiny lake whose answers are known by hand (ExposureLakeFixture: EXPOSURE_GUIDE.md section 2.1's worked example in
 * USD millions, t = 0.2, 0.4, 1.0): a netting set's profile and figures with lagged CSA collateral, a counterparty's two sets summed per
 * path (EE additive, PFE not), a group, a desk cutting a set, a trade alone, contributions adding up, the distribution, a set the run
 * does not cover (said so), entitlements by counterparty and the name mask, captures and compare, CSV, the official record and its
 * published tables, the what-if proxy and the exact paths method (an unwind, a copy of its own, a set outside the scope refused), the hot
 * file reopened, the computed kind exposure-result and the netting-set page's figures.
 */
@Tag("module")
@Tag("module-banking")
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/exposure-api", "drishti.rachana.hot-reload=false", "drishti.packs.enabled=finance",
        "drishti.sources.plugins.demo.enabled=false", "drishti.sources.routes.simulation-run=ccr-lake", "drishti.sources.routes.exposure-path=ccr-lake",
        "drishti.sources.routes.netting-set=ccr-lake", "drishti.sources.routes.csa=ccr-lake", "drishti.sources.routes.collateral-balance=ccr-lake",
        "drishti.sources.routes.counterparty=ccr-lake", "drishti.sources.routes.counterparty-group=ccr-lake",
        "drishti.sources.routes.exposure-result=exposure-engine",
        "drishti.ccr.exposure.official.on-start=false", "drishti.ccr.exposure.close-grace-seconds=0", "drishti.var.official.on-start=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.redact[0]=NAME",
        "drishti.security.roles.risk.kinds[0]=*", "drishti.security.roles.risk.raw=true",
        "drishti.security.roles.masked.kinds[0]=*", "drishti.security.roles.masked.raw=false",
        "drishti.security.roles.agg.kinds[0]=*", "drishti.security.roles.agg.raw=true", "drishti.ccr.exposure.access.agg[CP-1]=aggregate",
        "drishti.security.roles.other.kinds[0]=*", "drishti.security.roles.other.raw=true", "drishti.ccr.exposure.access.other[CP-2]=trades",
        "drishti.security.roles.curves.kinds[0]=curve",
        "drishti.identity.database-url=jdbc:sqlite:target/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
@Import(PinnedBusinessDate.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ExposureApiTest {

    static {
        com.ash.drishti.server.ConnectorFixtures.copy("exposure-api");
    }

    static Path lake;
    static final double M = ExposureLakeFixture.M;

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        lake = Files.createDirectories(Path.of(TestRoots.module(), "target", "exposure-lake-"+ System.nanoTime())).toAbsolutePath();
        ExposureLakeFixture.write(lake);
        r.add("test-connectors.ccr-lake.root", lake::toString);
        r.add("drishti.ccr.exposure.official.root", lake::toString);
    }

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired ExposureService service;
    @Autowired ExposureFigures figures;
    @Autowired com.ash.drishti.packs.ConnectorFiles connectors;
    @Autowired com.ash.drishti.server.connectors.ConnectorManager manager;
    final ObjectMapper json = new ObjectMapper();

    private String as(String user, String role) {
        return "Bearer " + tokens.mint(user, List.of(role), 300);
    }

    private JsonNode get(String url, String auth, String... params) throws Exception {
        var req = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).header("Authorization", auth)
                .param("asOf", ExposureLakeFixture.DAY.toString());
        for (int i = 0; i < params.length; i += 2) {
            req.param(params[i], params[i + 1]);
        }
        return json.readTree(mvc.perform(req).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode scope(String scope, String... more) throws Exception {
        String[] p = new String[more.length + 4];
        p[0] = "scope";
        p[1] = scope;
        p[2] = "q";
        p[3] = "0.75";
        System.arraycopy(more, 0, p, 4, more.length);
        return get("/api/v1/risk/exposure/scope", as("rita", "risk"), p);
    }

    @Test
    @Order(1)
    void theWorkedExampleOfTheContract() throws Exception {
        JsonNode x = scope("NSET:NS-X");
        assertThat(x.get("kind").asText()).isEqualTo("netting-set");
        assertThat(x.get("label").asText()).isEqualTo("NS-X · Alpha Fund");
        assertThat(x.get("runId").asText()).isEqualTo("XR-2026-09-30-01");
        JsonNode prof = x.get("profile");
        assertThat(prof).hasSize(3);
        assertThat(List.of(prof.get(0).get("ee").asLong(), prof.get(1).get("ee").asLong(), prof.get(2).get("ee").asLong()))
                .containsExactly(1_000_000L, 1_500_000L, 750_000L);
        assertThat(List.of(prof.get(0).get("pfe").asLong(), prof.get(1).get("pfe").asLong(), prof.get(2).get("pfe").asLong()))
                .containsExactly(1_000_000L, 2_000_000L, 1_000_000L);
        assertThat(prof.get(2).get("eee").asLong()).isEqualTo(1_500_000L);
        assertThat(prof.get(1).get("eeUncoll").asLong()).isEqualTo(2_250_000L);
        assertThat(prof.get(2).get("ene").asLong()).isEqualTo(-750_000L);
        assertThat(x.get("epe").asLong()).isEqualTo(950_000L);                    // 1.0 x 0.2 + 1.5 x 0.2 + 0.75 x 0.6
        assertThat(x.get("eepe").asLong()).isEqualTo(1_400_000L);                 // 1.0 x 0.2 + 1.5 x 0.2 + 1.5 x 0.6
        assertThat(x.get("peakPfe").asLong()).isEqualTo(2_000_000L);
        assertThat(x.get("peakPfeDate").asText()).isEqualTo(ExposureLakeFixture.DAY.plusDays(146).toString());
        assertThat(x.get("eadImm").asLong()).isEqualTo(1_960_000L);
        assertThat(x.get("ce").asLong()).isZero();
        assertThat(x.at("/provenance/intake/rejected").asInt()).isEqualTo(1);
        assertThat(x.at("/provenance/intake/rejections").toString()).contains("DRS-5444 C #1: the vector has 3 values");
        assertThat(x.at("/provenance/intake/otherRuns").asInt()).isEqualTo(1);
        assertThat(x.at("/provenance/intake/setsWithoutPaths").asInt()).isEqualTo(1);
        assertThat(x.at("/provenance/tier").asText()).contains("hot file");
        // without collateral the peak doubles: 0, 1, 4, 4 at t2
        assertThat(scope("NSET:NS-X", "collateral", "none").get("peakPfe").asLong()).isEqualTo(4_000_000L);
    }

    @Test
    @Order(2)
    void aCounterpartySumsItsSetsPerPathAndPfeIsNotAdditive() throws Exception {
        JsonNode cp = scope("CPTY:CP-1");
        JsonNode prof = cp.get("profile");
        assertThat(List.of(prof.get(0).get("ee").asLong(), prof.get(1).get("ee").asLong(), prof.get(2).get("ee").asLong()))
                .containsExactly(1_250_000L, 2_000_000L, 1_000_000L);
        assertThat(cp.get("peakPfe").asLong()).isEqualTo(3_000_000L);              // [3, 3, 2, 0] at t2, not 2m + 0
        assertThat(scope("NSET:NS-Y").get("peakPfe").asLong()).isZero();
        assertThat(cp.get("byNettingSet")).hasSize(2);
        assertThat(cp.get("byNettingSet").get(0).get("nettingSet").asText()).isEqualTo("NS-X");
        long sum = 0;
        for (JsonNode r : cp.get("byNettingSet")) {
            sum += r.get("pfeContribution").asLong();
        }
        assertThat(sum).isBetween(2_999_999L, 3_000_001L);
        assertThat(scope("GROUP:GRP-1").get("peakPfe").asLong()).isEqualTo(3_000_000L);
        assertThat(scope("LE:A").get("epe").asLong()).isEqualTo(cp.get("epe").asLong());
        assertThat(scope("BANK").get("eepe").asLong()).isEqualTo(cp.get("eepe").asLong());
        // a desk cuts NS-X: trade A alone with NS-X's CSA, plus NS-Y whole
        JsonNode desk = scope("DESK:A & CPTY:CP-1");
        assertThat(desk.get("flags").toString()).contains("partial");
        assertThat(desk.at("/provenance/partialSets").asInt()).isEqualTo(1);
        // a trade alone: uncollateralised
        JsonNode t = scope("TRD:a");
        assertThat(t.get("flags").toString()).contains("standalone");
        assertThat(t.get("profile").get(1).get("ee").asLong()).isEqualTo(Math.round((5 + 4) / 4.0 * M));
    }

    @Test
    @Order(3)
    void contributionsAddUpAndTheDistributionIsTheExposureAtADate() throws Exception {
        JsonNode c = get("/api/v1/risk/exposure/scope/contributions", as("rita", "risk"), "scope", "NSET:NS-X", "q", "0.75", "figure", "EE", "date",
                ExposureLakeFixture.DAY.plusDays(146).toString());
        assertThat(c.get("by").asText()).isEqualTo("trade");
        long sum = 0;
        for (JsonNode r : c.get("rows")) {
            sum += r.get("value").asLong();
        }
        assertThat(sum).isBetween(1_499_999L, 1_500_001L);
        JsonNode u = get("/api/v1/risk/exposure/scope/contributions", as("rita", "risk"), "scope", "NSET:NS-X", "collateral", "none", "figure", "EE",
                "date", ExposureLakeFixture.DAY.plusDays(146).toString());
        assertThat(u.get("rows").toString()).contains("\"key\":\"A\"").contains("\"value\":2000000").contains("\"value\":250000");
        JsonNode pfe = get("/api/v1/risk/exposure/scope/contributions", as("rita", "risk"), "scope", "CPTY:CP-1", "by", "netting-set", "figure", "PFE");
        assertThat(pfe.get("total").asLong()).isEqualTo(get("/api/v1/risk/exposure/scope", as("rita", "risk"), "scope", "CPTY:CP-1").get("peakPfe").asLong());
        assertThat(pfe.get("rows").get(0).has("incremental")).isTrue();
        JsonNode d = get("/api/v1/risk/exposure/scope/distribution", as("rita", "risk"), "scope", "NSET:NS-X", "q", "0.75", "date", "2026-12-12");
        assertThat(d.get("mean").asLong()).isEqualTo(1_000_000L);
        assertThat(d.get("zeroShare").asDouble()).isEqualTo(0.25);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/risk/exposure/scope/distribution").param("scope",
                "NSET:NS-X").param("date", "2026-10-01").header("Authorization", as("rita", "risk"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DRS-5440"));
        String csv = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/risk/exposure/scope/profile")
                .param("scope", "NSET:NS-X").param("q", "0.75").param("format", "csv").header("Authorization", as("rita", "risk"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(csv).startsWith("tenor,date,t,ee,ene,eee,pfe,pfe_99,ee_uncoll\n").contains(",0.4,1500000,-500000,1500000,2000000,");
        JsonNode all = get("/api/v1/risk/exposure/scope/profile", as("rita", "risk"), "scope", "NSET:NS-X", "dates", "all");
        assertThat(all.get("profile")).hasSize(6);
    }

    @Test
    @Order(4)
    void whatIsNotCoveredIsSaidAndBadParametersAreRefused() throws Exception {
        var res = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/risk/exposure/scope").param("scope",
                "NSET:NS-Z").header("Authorization", as("rita", "risk"))).andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertThat(res).contains("no exposure paths for the netting set NS-Z on 2026-09-30");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/risk/exposure/scope").param("scope", "NSET:NS-X")
                .param("q", "0.3").header("Authorization", as("rita", "risk"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DRS-5440"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/risk/exposure/scope").param("scope", "POS:X")
                .header("Authorization", as("rita", "risk"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DRS-5440"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/risk/exposure/scope").param("scope", "NSET:NS-X")
                .param("run", "XR-OTHER").header("Authorization", as("rita", "risk"))).andExpect(status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/risk/exposure/scope").param("scope", "NSET:NS-X")
                .header("Authorization", as("cy", "curves"))).andExpect(status().isForbidden());
        // an id of the retired stored exposure profile is its netting set; a spaced scope takes its colon
        assertThat(scope("EXP-X").get("canonical").asText()).isEqualTo("NSET:NS-X");
        assertThat(scope("NSET NS-X").get("epe").asLong()).isEqualTo(950_000L);
    }

    @Test
    @Order(5)
    void entitlementsByCounterpartyAndTheNameMask() throws Exception {
        JsonNode agg = get("/api/v1/risk/exposure/scope", as("ann", "agg"), "scope", "CPTY:CP-1", "q", "0.75");
        assertThat(agg.get("peakPfe").asLong()).isEqualTo(3_000_000L);           // the figures, as everyone sees them
        assertThat(agg.get("byNettingSet")).isEmpty();                            // but no netting set below the counterparty
        JsonNode parts = get("/api/v1/risk/exposure/scope/contributions", as("ann", "agg"), "scope", "CPTY:CP-1", "by", "trade");
        assertThat(parts.get("rows")).isEmpty();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/risk/exposure/scope").param("scope", "TRD:A")
                .header("Authorization", as("ann", "agg"))).andExpect(status().isForbidden());
        // a role that covers CP-2 only sees nothing of CP-1: the scope is empty for them
        JsonNode other = get("/api/v1/risk/exposure/scope", as("ola", "other"), "scope", "BANK");
        assertThat(other.at("/provenance/hiddenSets").asInt()).isEqualTo(2);
        assertThat(other.get("epe").asLong()).isZero();
        JsonNode masked = get("/api/v1/risk/exposure/scope", as("mo", "masked"), "scope", "NSET:NS-X");
        assertThat(masked.get("label").asText()).isEqualTo("NS-X · CP-1");
    }

    @Test
    @Order(6)
    void capturesCompareAndCsv() throws Exception {
        String rita = as("rita", "risk");
        JsonNode cap = json.readTree(mvc.perform(post("/api/v1/risk/exposure/captures").header("Authorization", rita).contentType(MediaType.APPLICATION_JSON)
                .content("{\"scope\": \"CPTY:CP-1\", \"note\": \"before\", \"q\": 0.75}").param("asOf", ExposureLakeFixture.DAY.toString()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        String id = cap.get("id").asText();
        assertThat(id).startsWith("XCAP-20260930-");
        assertThat(cap.get("peakPfe").asLong()).isEqualTo(3_000_000L);
        JsonNode back = get("/api/v1/risk/exposure/captures/" + id, rita);
        assertThat(back.get("members").toString()).contains("\"A\"").contains("\"C\"");
        assertThat(back.get("profile")).hasSize(3);
        assertThat(get("/api/v1/risk/exposure/captures", rita, "scope", "CPTY:CP-1")).hasSize(1);
        JsonNode cmp = get("/api/v1/risk/exposure/compare", rita, "a", id, "b", "now");
        assertThat(cmp.at("/change/peakPfe").asDouble()).isZero();
        String csv = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/risk/exposure/captures/" + id + "/csv")
                .header("Authorization", rita)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(csv).contains("# id: " + id).contains("# note: before").contains("tenor,date,t,ee");
        String jsonl = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/risk/exposure/captures/" + id + "/jsonl")
                .header("Authorization", rita)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String[] lines = jsonl.split("\n");
        assertThat(lines).hasSize(3);                                     // a grid date a line, the CSV's column names
        assertThat(json.readTree(lines[0]).has("pfe_99")).isTrue();
        assertThat(json.readTree(lines[0]).has("ee_uncoll")).isTrue();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/risk/exposure/captures/" + id)
                .header("Authorization", as("ola", "other"))).andExpect(status().isNotFound());
    }

    @Test
    @Order(7)
    void theOfficialRecordIsPublishedAndTheWhatIfProxy() throws Exception {
        String ada = as("ada", "admin");
        JsonNode run = json.readTree(mvc.perform(post("/api/v1/risk/exposure/official").header("Authorization", ada).param("asOf",
                ExposureLakeFixture.DAY.toString())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(run.get("status").asText()).as(run.toString()).isEqualTo("captured");
        JsonNode again = json.readTree(mvc.perform(post("/api/v1/risk/exposure/official").header("Authorization", ada).param("asOf",
                ExposureLakeFixture.DAY.toString())).andReturn().getResponse().getContentAsString());
        assertThat(again.get("status").asText()).isEqualTo("unchanged");
        JsonNode rec = get("/api/v1/risk/exposure/official", ada);
        assertThat(rec.at("/scopes/NSET:NS-X/epe").asLong()).isEqualTo(950_000L);
        assertThat(rec.at("/scopes/CPTY:CP-1/peakPfe95").asLong()).isPositive();
        assertThat(rec.at("/scopes/GROUP:GRP-1").isMissingNode()).isFalse();
        assertThat(lake.resolve("risk-results/exposure-official-cpty/_delta_log")).exists();
        assertThat(lake.resolve("risk-results/exposure-official/_delta_log")).exists();
        mvc.perform(post("/api/v1/risk/exposure/official").header("Authorization", as("rita", "risk"))).andExpect(status().isForbidden());
        // the what-if proxy: a candidate of its own, uncollateralised; the exact paths method in the same engine
        String body = "{\"scope\": \"CPTY:CP-1\", \"method\": \"addon\", \"q\": 0.95, \"candidates\": [{\"tradeId\": \"NEW-1\", \"assetClass\": \"FX\","
                + " \"notional\": 10000000, \"maturityDate\": \"2027-09-30\", \"mtm\": 0}]}";
        JsonNode w = json.readTree(mvc.perform(post("/api/v1/risk/exposure/what-if").header("Authorization", as("rita", "risk")).param("asOf",
                ExposureLakeFixture.DAY.toString()).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
        assertThat(w.get("flags").toString()).contains("proxy");
        // at 1Y: 1.645 x 0.04 x 10m x sqrt(1) = 658k more PFE at that date
        assertThat(w.at("/incremental/profile/2/incrementalPfe").asLong()).isBetween(657_000L, 659_000L);
        // paths: unwinding both of NS-X's trades leaves the set worth nothing on every path (EPE 0.95m before, nothing after)
        String unwind = "{\"scope\": \"NSET:NS-X\", \"method\": \"paths\", \"q\": 0.75, \"candidates\": ["
                + "{\"tradeId\": \"UNWIND-A\", \"nettingSet\": \"NS-X\", \"paths\": {\"copyOf\": \"A\", \"factor\": -1}},"
                + "{\"tradeId\": \"UNWIND-B\", \"nettingSet\": \"X\", \"paths\": {\"copyOf\": \"B\", \"factor\": -1}}]}";
        JsonNode u = json.readTree(mvc.perform(post("/api/v1/risk/exposure/what-if").header("Authorization", as("rita", "risk")).param("asOf",
                ExposureLakeFixture.DAY.toString()).contentType(MediaType.APPLICATION_JSON).content(unwind)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
        assertThat(u.get("method").asText()).isEqualTo("paths");
        assertThat(u.get("flags").toString()).isEqualTo("[\"exact\"]");
        assertThat(u.at("/base/epe").asLong()).as(u.toString()).isEqualTo(950_000L);
        assertThat(u.at("/base/peakPfe").asLong()).isEqualTo(2_000_000L);
        assertThat(u.at("/with/epe").asLong()).isZero();
        assertThat(u.at("/with/peakPfe").asLong()).isZero();
        assertThat(u.at("/incremental/epe").asLong()).isEqualTo(-950_000L);
        assertThat(u.at("/incremental/profile")).hasSize(3);
        assertThat(u.at("/incremental/profile/1/incrementalEe").asLong()).isEqualTo(-1_500_000L);
        assertThat(u.get("items")).hasSize(2);
        assertThat(u.at("/items/1/nettingSet").asText()).isEqualTo("NS-X");
        // a copy of B as a netting set of its own on the counterparty: B alone, uncollateralised, peaks at 2m (95%: the largest of 4 paths)
        String own = body.replace("addon", "paths").replace("\"mtm\": 0}", "\"mtm\": 0, \"paths\": {\"copyOf\": \"B\"}}");
        JsonNode o = json.readTree(mvc.perform(post("/api/v1/risk/exposure/what-if").header("Authorization", as("rita", "risk")).param("asOf",
                ExposureLakeFixture.DAY.toString()).contentType(MediaType.APPLICATION_JSON).content(own)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
        assertThat(o.at("/items/0/peakPfeAlone").asLong()).as(o.toString()).isEqualTo(2_000_000L);
        assertThat(o.at("/items/0/nettingSet").asText()).isEmpty();
        assertThat(o.at("/incremental/peakPfe").asLong()).isEqualTo(o.at("/with/peakPfe").asLong() - o.at("/base/peakPfe").asLong());
        // a netting set the scope does not cover: refused in words
        mvc.perform(post("/api/v1/risk/exposure/what-if").header("Authorization", as("rita", "risk")).param("asOf", ExposureLakeFixture.DAY.toString())
                .contentType(MediaType.APPLICATION_JSON).content(own.replace("\"paths\": {", "\"nettingSet\": \"NS-Z\", \"paths\": {")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DRS-5440"));
        mvc.perform(post("/api/v1/risk/exposure/what-if").header("Authorization", as("rita", "risk")).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("\"mtm\": 0}", "\"mtm\": 0, \"paths\": {\"runId\": \"XR-OTHER\"}}"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DRS-5442"));
    }

    @Test
    @Order(8)
    void theHotFileOpensAgainAndTheTreeAndStatusSayWhatIsLoaded() throws Exception {
        String ada = as("ada", "admin");
        JsonNode st = get("/api/v1/risk/exposure/status", ada);
        assertThat(st.at("/tier/mode").asText()).isEqualTo("mapped");
        String hot = st.at("/loaded/0/hotFile").asText();
        assertThat(hot).startsWith("2026-09-30/run-").endsWith(".xhot");
        long reopened = st.at("/tier/reopened").asLong();
        mvc.perform(post("/api/v1/risk/exposure/reload").header("Authorization", ada)).andExpect(status().isOk());
        assertThat(scope("NSET:NS-X").get("epe").asLong()).isEqualTo(950_000L);
        assertThat(get("/api/v1/risk/exposure/status", ada).at("/tier/reopened").asLong()).isGreaterThan(reopened);
        JsonNode tree = get("/api/v1/risk/exposure/tree", as("rita", "risk"), "q", "0.75");
        assertThat(tree.toString()).contains("\"id\":\"GRP-1\"").contains("NSET:NS-X").contains("\"noPaths\":true");
        assertThat(tree.get("nettingSetsKnown").asInt()).isEqualTo(3);
        JsonNode ret = get("/api/v1/risk/exposure/retention", as("rita", "risk"));
        assertThat(ret.get("dates").get(0).get("tradePaths").asText()).isEqualTo("keep");
        try (var files = Files.walk(service.loader().tier().root())) {
            assertThat(files.map(p -> p.getFileName().toString()).filter(n -> n.startsWith("."))).as("no hidden files").isEmpty();
        }
    }

    @Test
    @Order(9)
    void exposureResultIsAnOrdinaryComputedKindAndTheNettingSetPageShowsItsFigures() throws Exception {
        SiteFiles.write(connectors, "exposure-engine", """
                plugin: reactive
                mode: reactive
                kinds:
                  exposure-result:
                    compute: exposure-result
                    params:
                      q: { type: decimal, default: 0.95, min: 0.5, max: 0.9999 }
                      collateral: { type: enum, options: [lagged, current, none], default: lagged }
                      run: { type: text, default: "" }
                    result: { required: [SCOPE, STATUS, PROFILE], types: { EPE: number, PEAK_PFE: number } }
                engine: { type: java, class: com.ash.drishti.banking.exposure.ExposureResultEngine, version: "1.0" }
                triggers:
                  - { on: data-version, kinds: [exposure-path], affects: all }
                limits: { wait: 5s }
                """);
        manager.scan();
        try {
            String body = "{\"id\": \"NSET:NS-X\", \"asOf\": \"" + ExposureLakeFixture.DAY + "\", \"params\": {\"q\": 0.75}, \"wait\": 10000}";
            JsonNode a = json.readTree(mvc.perform(post("/api/v1/compute/exposure-engine/exposure-result").header("Authorization", as("rita", "risk"))
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
            assertThat(a.get("state").asText()).as(a.toString()).isEqualTo("ready");
            JsonNode r = a.get("result");
            assertThat(r.get("EPE").asLong()).isEqualTo(950_000L);
            assertThat(r.get("PEAK_PFE").asLong()).isEqualTo(2_000_000L);
            assertThat(r.get("PROFILE")).hasSize(3);
            assertThat(r.get("PROFILE").get(1).get("PFE_99").isNumber()).isTrue();
            assertThat(r.at("/PROVENANCE/RUN_ID").asText()).isEqualTo("XR-2026-09-30-01");
            JsonNode z = json.readTree(mvc.perform(post("/api/v1/compute/exposure-engine/exposure-result").header("Authorization", as("rita", "risk"))
                    .contentType(MediaType.APPLICATION_JSON).content(body.replace("NS-X", "NS-Z"))).andReturn().getResponse().getContentAsString());
            assertThat(z.at("/result/STATUS").asText()).as(z.toString()).isEqualTo("no-paths");
            assertThat(z.at("/result/NOTE").asText()).contains("no exposure paths for the netting set NS-Z");
            JsonNode old = json.readTree(mvc.perform(post("/api/v1/compute/exposure-engine/exposure-result").header("Authorization", as("rita", "risk"))
                    .contentType(MediaType.APPLICATION_JSON).content(body.replace("NSET:NS-X", "EXP-X"))).andReturn().getResponse().getContentAsString());
            assertThat(old.at("/result/CANONICAL").asText()).as(old.toString()).isEqualTo("NSET:NS-X");
            assertThat(old.at("/result/NOTE").asText()).contains("retired in 2.9.0");
        } finally {
            SiteFiles.delete(connectors, "exposure-engine");
            manager.scan();
        }
        com.ash.drishti.api.EntityDocument stored = new com.ash.drishti.api.EntityDocument(com.ash.drishti.api.EntityRef.of("netting-set", "NS-Z"),
                com.ash.drishti.api.DataNode.of(java.util.Map.of("NETTING_SET_ID", "NS-Z")),
                new com.ash.drishti.api.Provenance("ccr-lake", 1, java.time.Instant.now(), false, ExposureLakeFixture.DAY));
        com.ash.drishti.api.EntityDocument[] seen = new com.ash.drishti.api.EntityDocument[1];
        com.ash.drishti.server.net.NetCaller.with(new com.ash.drishti.server.net.NetCaller.Caller(
                new com.ash.drishti.kernel.api.security.Principal("rita", List.of("risk")), null, "t"),
                () -> seen[0] = figures.augment(stored, com.ash.drishti.api.AsOf.of(ExposureLakeFixture.DAY)));
        JsonNode f = json.readTree(json.writeValueAsString(seen[0].data().unwrap())).get(ExposureFigures.FIELD);
        assertThat(f.get("STATUS").asText()).isEqualTo("no-paths");
        assertThat(f.get("NOTE").asText()).contains("NS-Z").contains("2026-09-30");
        com.ash.drishti.api.EntityDocument x = new com.ash.drishti.api.EntityDocument(com.ash.drishti.api.EntityRef.of("netting-set", "NS-X"),
                com.ash.drishti.api.DataNode.of(java.util.Map.of("NETTING_SET_ID", "NS-X")), stored.provenance());
        com.ash.drishti.server.net.NetCaller.with(new com.ash.drishti.server.net.NetCaller.Caller(
                new com.ash.drishti.kernel.api.security.Principal("rita", List.of("risk")), null, "t"),
                () -> seen[0] = figures.augment(x, com.ash.drishti.api.AsOf.of(ExposureLakeFixture.DAY)));
        JsonNode fx = json.readTree(json.writeValueAsString(seen[0].data().unwrap())).get(ExposureFigures.FIELD);
        assertThat(fx.get("STATUS").asText()).isEqualTo("ok");
        assertThat(fx.get("EPE").asLong()).isEqualTo(950_000L);
        assertThat(fx.get("NOTE").asText()).contains("EXP NSET:NS-X <GO>");
    }

    @Test
    @Order(10)
    void theExplorersFieldsAndThePythonEnginesInputs() throws Exception {
        // where a scope sits, a netting set's collateral, a counterparty above it
        JsonNode x = scope("NSET:NS-X");
        assertThat(x.at("/ancestors/0/scope").asText()).isEqualTo("BANK");
        assertThat(x.at("/ancestors/1/scope").asText()).isEqualTo("LE:LE-A");
        assertThat(x.at("/ancestors/2/scope").asText()).isEqualTo("CPTY:CP-1");
        assertThat(x.at("/collateral/thresholdThem").asLong()).isEqualTo(1_000_000L);
        assertThat(x.at("/collateral/margined").asBoolean()).isTrue();
        assertThat(x.at("/collateral/atPeak/tenor").asText()).isEqualTo(x.get("peakPfeTenor").asText());
        assertThat(x.at("/collateral/atPeak/eeUncoll").asLong()).isEqualTo(2_250_000L);      // the worked example at t2: 2.25m without collateral
        assertThat(x.at("/collateral/atPeak/ee").asLong()).isEqualTo(1_500_000L);
        JsonNode t = scope("TRD:B");
        assertThat(t.at("/ancestors/3/scope").asText()).isEqualTo("NSET:NS-X");
        assertThat(t.at("/trade/desk").asText()).isEqualTo("DESK-B");
        assertThat(scope("CPTY:CP-1").at("/ancestors/1/scope").asText()).isEqualTo("LE:LE-A");
        // the tree: tenors, the bank's and the legal entities' figures, each node's EE line
        JsonNode tree = get("/api/v1/risk/exposure/tree", as("rita", "risk"), "q", "0.75");
        assertThat(tree.get("tenors")).hasSize(3);
        assertThat(tree.at("/bankNode/peakPfe").asLong()).isPositive();
        assertThat(tree.at("/legalEntities/0/scope").asText()).isEqualTo("LE:LE-A");
        assertThat(tree.toString()).contains("\"ee\":[").contains("\"csa\":\"VM, ");
        // trades: attributes, the peak PFE alone, the EE contribution at every primary date (they add up to the set's EE)
        JsonNode c = get("/api/v1/risk/exposure/scope/contributions", as("rita", "risk"), "scope", "NSET:NS-X", "by", "trade", "figure", "EE", "q", "0.75",
                "alone", "true", "profile", "true");
        assertThat(c.get("rows")).hasSize(2);
        long sum = 0;
        for (JsonNode r : c.get("rows")) {
            assertThat(r.get("profile")).hasSize(3);
            assertThat(r.has("peakPfeAlone")).isTrue();
            sum += r.get("profile").get(1).asLong();
        }
        assertThat(sum).isBetween(1_499_999L, 1_500_001L);
        JsonNode d = get("/api/v1/risk/exposure/scope/distribution", as("rita", "risk"), "scope", "NSET:NS-X", "bands", "true");
        assertThat(d.get("bands")).hasSize(3);
        assertThat(d.at("/bands/1/q95").asLong()).isEqualTo(3_000_000L);
    }

    /**
     * The one Explain of an exposure figure (kind exposure): the How this number was built box folded into Inputs &amp; lineage, row for
     * row the words it showed; the tiles' figures; why it moved and the workbook said to be under construction; a second person who sees
     * CP-2 only is told how many netting sets are outside the view, never their names.
     */
    @Test
    @Order(11)
    void theOneExplainFoldsTheProvenanceBoxAndKeepsItsWords() throws Exception {
        JsonNode d = scope("CPTY:CP-1");
        JsonNode p = d.get("provenance");
        java.util.function.Function<String, JsonNode> explain = measure -> {
            try {
                return get("/api/v1/explain", as("rita", "risk"), "kind", "exposure", "measure", measure, "scope", "CPTY:CP-1", "q", "0.75",
                        "date", ExposureLakeFixture.DAY.toString());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
        JsonNode x = explain.apply("peak-pfe");
        assertThat(x.get("value").asLong()).isEqualTo(d.get("peakPfe").asLong());
        assertThat(explain.apply("epe").get("value").asLong()).isEqualTo(d.get("epe").asLong());
        assertThat(explain.apply("eepe").get("value").asLong()).isEqualTo(d.get("eepe").asLong());
        assertThat(explain.apply("ead").get("value").asLong()).isEqualTo(d.get("eadImm").asLong());
        assertThat(explain.apply("ce").get("value").asLong()).isEqualTo(d.get("ce").asLong());
        java.util.Map<String, String> rows = new java.util.LinkedHashMap<>();
        x.at("/inputs/rows").forEach(r -> rows.put(r.get("label").asText(), r.get("value").asText()));
        // the old box's rows (drishti_exposure-explorer.js renderProv), in Java
        assertThat(rows.get("Scope")).isEqualTo(d.get("kind").asText() + " · " + d.get("canonical").asText());
        assertThat(rows.get("Trades")).isEqualTo(String.format(java.util.Locale.US, "%,d", p.get("trades").asLong()));
        assertThat(rows.get("Netting sets")).isEqualTo(p.get("nettingSets").asInt() + " (" + p.get("wholeSets").asInt() + " whole, "
                + p.get("partialSets").asInt() + " cut)");
        assertThat(rows.get("Run")).isEqualTo(p.get("runId").asText() + " · " + p.get("model").asText() + " "
                + (p.hasNonNull("modelVersion") ? p.get("modelVersion").asText() : "") + " · seed " + p.get("seed").asText());
        assertThat(rows.get("Calibration")).isEqualTo(p.get("calibration").asText() + " · " + p.get("valueBasis").asText() + " · " + p.get("precision").asText());
        assertThat(rows.get("Method")).isEqualTo(p.get("method").asText());
        assertThat(rows.get("Contributions")).isEqualTo(p.get("contributions").asText());
        assertThat(rows.get("Engine")).isEqualTo(p.get("engine").asText());
        assertThat(rows.get("View")).isEqualTo(p.get("view").asText());
        assertThat(rows.get("Members")).isEqualTo(p.get("membershipHash").asText());
        assertThat(rows).containsKeys("Resolved", "Outside your view", "Grid", "Flags", "Warnings", "Tier", "Computed");
        assertThat(x.at("/formula/lines/0").asText()).contains("PFE_q(k)");
        assertThat(x.at("/why/underConstruction/id").asText()).isEqualTo("explain-exposure-why");
        assertThat(x.at("/workbook/underConstruction/id").asText()).isEqualTo("explain-exposure-workbook");
        // a second person: CP-2 only
        JsonNode other = get("/api/v1/explain", as("ola", "other"), "kind", "exposure", "scope", "BANK", "date", ExposureLakeFixture.DAY.toString());
        String words = other.toString();
        assertThat(words).contains("netting sets, ");
        assertThat(words).doesNotContain("NS-X");
        assertThat(other.get("value").asLong()).isEqualTo(get("/api/v1/risk/exposure/scope", as("ola", "other"), "scope", "BANK").get("peakPfe").asLong());
    }
}

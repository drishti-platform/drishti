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

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.ash.drishtiplatform.framework.server.security.ViewAudit;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * {@code audit: every-view} end to end: with the kind {@code trade} declared so by a loaded pack's contract, each read surface writes
 * exactly one {@code data.view} line, a plain kind none, a pivot run that writes its own line no second one, and Admin → Audit shows them.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.sources.plugins.demo.settings.ticking=false", "drishti.identity.iterations=1000",
        "drishti.access-log.enabled=false",                                         // the view audit does not depend on the access log
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class ViewAuditApiTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired AuditLog audit;
    @Autowired ViewAudit views;
    @Autowired PackRegistry packs;
    final ObjectMapper json = new ObjectMapper();
    List<Pack> before;

    @BeforeEach
    void declareTradeEveryView(@TempDir Path root) throws Exception {
        Path dir = root.resolve("view-audit-fixture");
        Files.createDirectories(dir.resolve("contracts"));
        Files.writeString(dir.resolve("contracts/trade.contract.yaml"), "kind: trade\nmnemonic: TRD\naudit: every-view\n");
        before = packs.packs();
        List<Pack> with = new ArrayList<>(before);
        with.add(new Pack("view-audit-fixture", "1", "View audit fixture", "", dir, Map.of()));
        packs.replace(with);
        assertThat(views.kinds()).contains("trade").doesNotContain("netting-set");
    }

    @AfterEach
    void restore() {
        packs.replace(before);
    }

    private String as(String user, String... roles) {
        return "Bearer " + tokens.mint(user, List.of(roles), 300);
    }

    private MvcResult ok(MockHttpServletRequestBuilder r, String auth) throws Exception {
        MvcResult res = mvc.perform(r.header("Authorization", auth)).andReturn();
        assertThat(res.getResponse().getStatus()).as(res.getResponse().getContentAsString()).isEqualTo(200);
        return res;
    }

    private List<AuditLog.Event> viewLines(String subject) {
        views.flush(10_000);
        return audit.recent(5_000, subject).stream().filter(e -> e.action().equals(ViewAudit.ACTION)).toList();
    }

    /** The lines one request wrote. */
    private List<AuditLog.Event> linesOf(MockHttpServletRequestBuilder r, String auth) throws Exception {
        int n = viewLines("trade").size();
        ok(r, auth);
        List<AuditLog.Event> now = viewLines("trade");
        return now.subList(0, now.size() - n);                                    // newest first
    }

    private void oneLine(MockHttpServletRequestBuilder r, String auth, String... detailParts) throws Exception {
        List<AuditLog.Event> lines = linesOf(r, auth);
        assertThat(lines).as("lines of %s", r).singleElement().satisfies(e -> {
            assertThat(e.subject()).isEqualTo("trade");
            assertThat(e.detail()).contains(detailParts).doesNotContain("mtm=");
        });
    }

    @Test
    void everyRecordSurfaceWritesExactlyOneLine() throws Exception {
        String tess = as("tess", "trader");
        oneLine(get("/api/v1/views/trade/IRS-48213").header("X-Drishti-As-Of", "2026-09-29"), tess,
                "surface=record; id=IRS-48213; rows=1; date=2026-09-29; through=session");
        assertThat(viewLines("trade").get(0).actor()).isEqualTo("tess");
        oneLine(get("/api/v1/entities/trade/IRS-48213/raw"), tess, "surface=raw; id=IRS-48213; rows=1; date=current");
        oneLine(get("/api/v1/entities/trade/~/raw").param("id", "IRS-48213"), tess, "surface=raw; id=IRS-48213;");
        oneLine(get("/api/v1/history/trade/IRS-48213/series").param("path", "mtm").param("days", "3"), tess, "surface=history; id=IRS-48213; query=mtm; rows=");
        oneLine(get("/api/v1/history/trade/IRS-48213/diff"), tess, "surface=history; id=IRS-48213; rows=2");
        MvcResult stream = mvc.perform(get("/api/v1/views/trade/IRS-48213/stream").header("Authorization", tess)
                .accept(MediaType.TEXT_EVENT_STREAM)).andReturn();
        assertThat(stream.getRequest().isAsyncStarted()).isTrue();
        views.flush(10_000);
        assertThat(viewLines("trade").get(0).detail()).startsWith("surface=live; id=IRS-48213; rows=1;");
    }

    @Test
    void everyListSurfaceWritesExactlyOneLineWithItsQueryAndRows() throws Exception {
        String tess = as("tess", "trader");
        oneLine(get("/api/v1/search").param("q", "TRD where mtm < 0"), tess, "surface=search; query=TRD where mtm < 0; rows=");
        oneLine(get("/api/v1/search/csv").param("q", "TRD where mtm < 0"), tess, "surface=export; query=TRD where mtm < 0; rows=");
        oneLine(get("/api/v1/search/jsonl").param("q", "TRD where mtm < 0"), tess, "surface=export; query=TRD where mtm < 0; rows=");
        oneLine(get("/api/v1/search/compare").param("q", "TRD where mtm < 0").param("from", "2026-09-28"), tess, "surface=search; query=TRD where mtm < 0; rows=");
        // the grid: a search's first page, then a page of the kind's table
        int n = viewLines("trade").size();
        String table = json.readTree(ok(get("/api/v1/rdp/searches").param("q", "TRD where mtm < 0"), tess).getResponse().getContentAsString())
                .path("table").asText();
        List<AuditLog.Event> first = viewLines("trade");
        assertThat(first.subList(0, first.size() - n)).singleElement().satisfies(e -> assertThat(e.detail())
                .startsWith("surface=grid; query=table " + table + " TRD where mtm < 0; rows="));
        assertThat(linesOf(get("/api/v1/rdp/tables/" + table), tess)).as("a table's schema is no read of rows").isEmpty();
        oneLine(get("/api/v1/rdp/tables/" + table + "/rows").param("limit", "5"), tess, "surface=grid; query=table " + table, "rows=");
        oneLine(post("/api/v1/rdp/tables/" + table + "/query").contentType(MediaType.APPLICATION_JSON).content("{\"limit\":3}"), tess,
                "surface=grid; query=table " + table + " {\"limit\":3}", "rows=");
    }

    @Test
    void pivotReadsWriteOneLineAndARunWithItsOwnLineNoSecond() throws Exception {
        String ada = as("ada", "admin");
        Map<String, Object> view = Map.of("source", "trade", "rows", List.of("productType"), "values", List.of(Map.of("measure", "count()", "as", "N")));
        int pivotLines = (int) audit.recent(5_000, "trade").stream().filter(e -> e.action().equals("pivot.query")).count();
        assertThat(linesOf(post("/api/v1/pivot/query").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("view", view))), ada))
                .as("a pivot run is audited as pivot.query already").isEmpty();
        assertThat(audit.recent(5_000, "trade").stream().filter(e -> e.action().equals("pivot.query")).count()).isEqualTo(pivotLines + 1);
        oneLine(post("/api/v1/pivot/expand").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("view", view, "axis", "rows",
                "path", List.of(List.of("productType", "IRS")), "by", "counterparty"))), ada, "surface=pivot; query=expand rows", "rows=");
        JsonNode saved = json.readTree(ok(post("/api/v1/pivot/views").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("name", "audited-book", "view", view))), ada).getResponse().getContentAsString());
        assertThat(saved.path("id").asText()).isEqualTo("ada/audited-book");
        oneLine(get("/api/v1/pivot/cells").param("ref", "pivot://ada/audited-book@1/N[productType=IRS]"), ada,
                "surface=pivot; query=cell pivot://ada/audited-book@1/N[productType=IRS]", "rows=1");
    }

    @Test
    void aPlainKindWritesNoLine() throws Exception {
        String ada = as("ada", "admin");
        int all = audit.recent(5_000, null).stream().filter(e -> e.action().equals(ViewAudit.ACTION)).toList().size();
        ok(get("/api/v1/views/netting-set/NS-NORTH-01"), ada);
        ok(get("/api/v1/entities/netting-set/NS-NORTH-01/raw"), ada);
        views.flush(10_000);
        assertThat(audit.recent(5_000, null).stream().filter(e -> e.action().equals(ViewAudit.ACTION)).toList()).hasSize(all);
    }

    @Test
    void administratorsSeeTheLinesInTheAuditLog() throws Exception {
        String tess = as("tess", "trader");
        ok(get("/api/v1/views/trade/IRS-48213"), tess);
        views.flush(10_000);
        JsonNode lines = json.readTree(ok(get("/api/v1/admin/audit").param("subject", "trade"), as("ada", "admin")).getResponse().getContentAsString());
        assertThat(lines.findValuesAsText("action")).contains(ViewAudit.ACTION);
        JsonNode first = null;
        for (JsonNode e : lines) {
            if (e.path("action").asText().equals(ViewAudit.ACTION)) {
                first = e;
                break;
            }
        }
        assertThat(first).isNotNull();
        assertThat(first.path("actor").asText()).isEqualTo("tess");
        assertThat(first.path("subject").asText()).isEqualTo("trade");
        assertThat(first.path("detail").asText()).startsWith("surface=record; id=IRS-48213; rows=1;");
        mvc.perform(get("/api/v1/admin/audit").header("Authorization", tess))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
    }
}

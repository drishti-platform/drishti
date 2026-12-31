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
package com.ash.drishtiplatform.framework.server.desktop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ash.drishtiplatform.framework.compute.arrow.ArrowMemory;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.ash.drishtiplatform.framework.server.security.ViewAudit;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.ipc.ArrowStreamReader;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Desktop grants on the booted server (browser analytics, DATA_GUIDE.md 6.8): the built-in {@code kind:trade} source through the Data
 * view's read, with the real entitlements (a masked column refused by name, a row rule applied on the server), the steward's list, the
 * audit trail's always-on line (trade's contract asks for no view audit) and the stream read back with Arrow Java.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.rachana.hot-reload=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.trades-only.kinds[0]=trade", "drishti.security.redact[0]=dv01",
        "drishti.security.roles.irs-only.kinds[0]=trade", "drishti.security.roles.irs-only.raw=true",
        "drishti.security.roles.irs-only.rows.trade=productType = 'IRS'",
        "drishti.security.roles.odd-rule.kinds[0]=trade", "drishti.security.roles.odd-rule.raw=true",
        "drishti.security.roles.odd-rule.rows.trade=RESTRICTED_FLAG is null",
        "drishti.desktop.analytics.enabled=true", "drishti.desktop.analytics.kinds[0]=trade",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class DesktopApiTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired AuditLog audit;
    @Autowired com.ash.drishtiplatform.framework.server.security.Entitlements entitlements;

    private MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder r) {
        return r.header("Authorization", "Bearer " + tokens.mint("u-" + role, List.of(role), 300)).header(DesktopPolicy.SURFACE_HEADER, "console");
    }

    private MockHttpServletResponse grant(String role, String columns) throws Exception {
        return mvc.perform(as(role, post("/api/v1/desktop/grants")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"source\":\"kind:trade\",\"columns\":" + columns + "}")).andReturn().getResponse();
    }

    private static List<String> column(byte[] b, String name) throws Exception {
        List<String> out = new ArrayList<>();
        try (BufferAllocator a = ArrowMemory.child("desktop-api-test", 0); ArrowStreamReader r = new ArrowStreamReader(new ByteArrayInputStream(b), a)) {
            VectorSchemaRoot root = r.getVectorSchemaRoot();
            while (r.loadNextBatch()) {
                var v = root.getVector(name);
                var dict = v.getField().getDictionary() == null ? null : r.getDictionaryVectors().get(v.getField().getDictionary().getId()).getVector();
                for (int i = 0; i < root.getRowCount(); i++) {
                    Object o = v.getObject(i);
                    out.add(o == null ? null : dict == null ? o.toString() : dict.getObject(((Number) o).intValue()).toString());
                }
            }
        }
        return out;
    }

    @Test
    void aGrantOfTradeIsTheDataViewsRowsWithItsAuditLineFirst() throws Exception {
        JsonNode policy = JSON.readTree(mvc.perform(as("admin", get("/api/v1/desktop/policy"))).andReturn().getResponse().getContentAsString());
        assertThat(policy.path("sources").toString()).contains("\"id\":\"kind:trade\"").contains("\"productType\"");
        JsonNode est = JSON.readTree(mvc.perform(as("admin", post("/api/v1/desktop/estimates")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"source\":\"kind:trade\",\"columns\":[\"tradeId\",\"productType\"]}")).andReturn().getResponse().getContentAsString());
        MockHttpServletResponse r = grant("admin", "[\"tradeId\",\"productType\"]");
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
        assertThat(r.getContentType()).isEqualTo("application/vnd.apache.arrow.stream");
        assertThat(r.getHeader("Cache-Control")).isEqualTo("no-store");
        List<String> ids = column(r.getContentAsByteArray(), "tradeId");
        assertThat(ids).isNotEmpty();
        assertThat(est.path("rows").asLong()).isEqualTo(ids.size());
        List<AuditLog.Event> lines = audit.recent(200, "trade").stream()
                .filter(e -> ViewAudit.ACTION.equals(e.action()) && e.detail().startsWith("surface=desktop;")).toList();
        assertThat(lines).isNotEmpty();
        assertThat(lines.get(0).detail()).contains("source=kind:trade").contains("columns=tradeId,productType")
                .contains("; rows=" + ids.size() + "; bytes=" + r.getContentAsByteArray().length + ";").contains("through=console");
        JsonNode admin = JSON.readTree(mvc.perform(as("admin", get("/api/v1/admin/desktop"))).andReturn().getResponse().getContentAsString());
        assertThat(admin.path("grants").toString()).contains("kind:trade");
    }

    @Test
    void aMaskedColumnIsRefusedByNameAndARowRuleAppliesOnTheServer() throws Exception {
        MockHttpServletResponse masked = grant("trades-only", "[\"tradeId\",\"dv01\"]");
        assertThat(masked.getStatus()).isEqualTo(403);
        assertThat(JSON.readTree(masked.getContentAsString()).path("code").asText()).isEqualTo("DSK-405");
        assertThat(JSON.readTree(masked.getContentAsString()).path("detail").asText()).isEqualTo("dv01 is masked for you");

        MockHttpServletResponse all = grant("admin", "[\"tradeId\",\"productType\"]");
        MockHttpServletResponse irs = grant("irs-only", "[\"tradeId\",\"productType\"]");
        assertThat(irs.getStatus()).as(irs.getContentAsString()).isEqualTo(200);
        List<String> mine = column(irs.getContentAsByteArray(), "productType");
        assertThat(mine).isNotEmpty().containsOnly("IRS");
        assertThat(mine.size()).isLessThan(column(all.getContentAsByteArray(), "productType").size());
        // the same rows mayView lets the person see, over the same records
        com.ash.drishtiplatform.api.kernel.security.Principal irsPerson = new com.ash.drishtiplatform.api.kernel.security.Principal("u-irs-only",
                List.of("irs-only"));
        List<String> ids = column(all.getContentAsByteArray(), "tradeId");
        List<String> types = column(all.getContentAsByteArray(), "productType");
        long seen = 0;
        for (int i = 0; i < ids.size(); i++) {
            java.util.Map<String, Object> rec = new java.util.HashMap<>();
            rec.put("tradeId", ids.get(i));
            rec.put("productType", types.get(i));
            if (entitlements.mayView(irsPerson, "trade", com.ash.drishtiplatform.api.DataNode.of(rec))) {
                seen++;
            }
        }
        assertThat((long) mine.size()).isEqualTo(seen);
        // a rule on a field the contract does not declare would read null on every row: refused, never guessed
        MockHttpServletResponse odd = grant("odd-rule", "[\"tradeId\"]");
        assertThat(odd.getStatus()).isEqualTo(403);
        assertThat(JSON.readTree(odd.getContentAsString()).path("code").asText()).isEqualTo("DSK-403");
    }

    @Test
    void aKindNotListedAndACallerThatIsNotTheConsoleAreRefused() throws Exception {
        MockHttpServletResponse other = mvc.perform(as("admin", post("/api/v1/desktop/grants")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"source\":\"kind:counterparty\",\"columns\":[\"id\"]}")).andReturn().getResponse();
        assertThat(JSON.readTree(other.getContentAsString()).path("code").asText()).isIn("DSK-403", "DRS-404");
        MockHttpServletResponse board = mvc.perform(post("/api/v1/desktop/grants")
                .header("Authorization", "Bearer " + tokens.mint("u-admin", List.of("admin"), 300)).header(DesktopPolicy.SURFACE_HEADER, "genui-board")
                .contentType(MediaType.APPLICATION_JSON).content("{\"source\":\"kind:trade\",\"columns\":[\"tradeId\"]}")).andReturn().getResponse();
        assertThat(board.getStatus()).isEqualTo(403);
        assertThat(JSON.readTree(board.getContentAsString()).path("code").asText()).isEqualTo("DSK-401");
    }
}

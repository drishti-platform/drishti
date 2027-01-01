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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ash.drishtiplatform.api.kernel.preview.DesktopSource;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowMemory;
import com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.security.TokenFilter;
import com.ash.drishtiplatform.framework.server.security.ViewAudit;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.ipc.ArrowStreamReader;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Desktop grants on the server (browser analytics; DATA_GUIDE.md "Desktop analysis"): the order of checks, the three locks, masks, row rules, caps,
 * limits, the always-on audit line written before the body, the headers, the stream and the memory given back.
 */
@Tag("kernel")
class DesktopGrantsTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ALL = "[\"KEY\",\"DESK\",\"PNL\",\"N\",\"FLAG\",\"VEC\"]";

    private static String body(String source, String columns) {
        return "{\"source\":\"" + source + "\",\"scope\":{},\"columns\":" + columns + ",\"asOf\":\"2026-12-29\"}";
    }

    private static MockHttpServletRequestBuilder console(MockHttpServletRequestBuilder b, Principal p) {
        return b.requestAttr(Principal.ATTRIBUTE, p).header(DesktopPolicy.SURFACE_HEADER, DesktopPolicy.CONSOLE);
    }

    private static MockHttpServletRequestBuilder grant(Principal p, String body) {
        return console(post("/api/v1/desktop/grants"), p).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static MockHttpServletRequestBuilder estimate(Principal p, String body) {
        return console(post("/api/v1/desktop/estimates"), p).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static JsonNode json(MockHttpServletResponse r) throws Exception {
        return JSON.readTree(r.getContentAsString());
    }

    private static MockHttpServletResponse run(DesktopFixture f, MockHttpServletRequestBuilder b) throws Exception {
        return f.mvc.perform(b).andReturn().getResponse();
    }

    /** The rows and the facts of a stream (Arrow Java's reader). */
    private static List<Object> read(byte[] bytes, String column) throws Exception {
        List<Object> out = new ArrayList<>();
        try (BufferAllocator a = ArrowMemory.child("test-read", 0);
                ArrowStreamReader r = new ArrowStreamReader(new ByteArrayInputStream(bytes), a)) {
            VectorSchemaRoot root = r.getVectorSchemaRoot();
            while (r.loadNextBatch()) {
                var v = root.getVector(column);
                for (int i = 0; i < root.getRowCount(); i++) {
                    Object o = v.getObject(i);
                    if (v.getField().getDictionary() != null) {
                        var dict = r.getDictionaryVectors().get(v.getField().getDictionary().getId()).getVector();
                        o = o == null ? null : dict.getObject(((Number) o).intValue()).toString();
                    }
                    out.add(o);
                }
            }
        }
        return out;
    }

    private static Map<String, Object> facts(byte[] bytes) throws Exception {
        try (BufferAllocator a = ArrowMemory.child("test-read", 0);
                ArrowStreamReader r = new ArrowStreamReader(new ByteArrayInputStream(bytes), a)) {
            String m = r.getVectorSchemaRoot().getSchema().getCustomMetadata().get(DesktopGrants.METADATA);
            return JSON.readValue(m, Map.class);
        }
    }

    // ---- lock 1 and the callers ---------------------------------------------------------------------------------------------------

    @Test
    void offByDefaultEveryRouteIs404() throws Exception {
        DesktopFixture f = new DesktopFixture().settings(DesktopSettings.defaults());
        assertThat(DesktopSettings.defaults().enabled()).isFalse();
        assertThat(DesktopSettings.defaults().kinds()).isEmpty();
        assertThat(run(f, console(get("/api/v1/desktop/policy"), DesktopFixture.ALICE)).getStatus()).isEqualTo(404);
        assertThat(run(f, estimate(DesktopFixture.ALICE, body("test.pnl", ALL))).getStatus()).isEqualTo(404);
        MockHttpServletResponse g = run(f, grant(DesktopFixture.ALICE, body("test.pnl", ALL)));
        assertThat(g.getStatus()).isEqualTo(404);
        assertThat(f.source.writes).isZero();
        assertThat(f.audit.views()).isEmpty();
    }

    @Test
    void onlyAPersonsConsoleSessionMayAsk() throws Exception {
        DesktopFixture f = new DesktopFixture();
        // an API token
        MockHttpServletResponse token = run(f, grant(DesktopFixture.ALICE, body("test.pnl", ALL)).requestAttr(TokenFilter.GRANT_ATTRIBUTE,
                new TokenFilter.Grant("t1", DesktopFixture.ALICE, List.of("data:read"), null)));
        assertThat(token.getStatus()).isEqualTo(403);
        assertThat(json(token).path("code").asText()).isEqualTo("DSK-401");
        assertThat(json(token).path("detail").asText()).contains("API token");
        // an embedded view
        MockHttpServletResponse embed = run(f, grant(new Principal("alice", List.of("analyst"), "intranet"), body("test.pnl", ALL)));
        assertThat(json(embed).path("code").asText()).isEqualTo("DSK-401");
        assertThat(json(embed).path("detail").asText()).contains("embedded view");
        // a GenUI board and the sandbox site (the console names the surface; only its own page says console)
        for (String surface : List.of("genui-board", "sandbox")) {
            MockHttpServletResponse r = run(f, post("/api/v1/desktop/grants").requestAttr(Principal.ATTRIBUTE, DesktopFixture.ALICE)
                    .header(DesktopPolicy.SURFACE_HEADER, surface).contentType(MediaType.APPLICATION_JSON).content(body("test.pnl", ALL)));
            assertThat(r.getStatus()).isEqualTo(403);
            assertThat(json(r).path("detail").asText()).contains(surface);
        }
        // no surface at all, a forwarded call
        MockHttpServletResponse bare = run(f, post("/api/v1/desktop/grants").requestAttr(Principal.ATTRIBUTE, DesktopFixture.ALICE)
                .contentType(MediaType.APPLICATION_JSON).content(body("test.pnl", ALL)));
        assertThat(json(bare).path("code").asText()).isEqualTo("DSK-401");
        MockHttpServletResponse net = run(f, grant(DesktopFixture.ALICE, body("test.pnl", ALL)).requestAttr(TokenFilter.NET_PEER_ATTRIBUTE, "n2"));
        assertThat(json(net).path("code").asText()).isEqualTo("DSK-401");
        assertThat(f.source.writes).isZero();
        assertThat(f.audit.views()).isEmpty();
    }

    // ---- check 3: unknown and unentitled look the same -------------------------------------------------------------------------------

    @Test
    void unknownAndUnentitledSourcesAreBoth404WithTheSameWords() throws Exception {
        DesktopFixture f = new DesktopFixture();
        MockHttpServletResponse unknown = run(f, grant(DesktopFixture.ALICE, body("no.such", ALL)));
        org.mockito.Mockito.doThrow(new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.FORBIDDEN, "no"))
                .when(f.entitlements).requireOpenKind(DesktopFixture.ALICE, DesktopFixture.KIND);
        MockHttpServletResponse unentitled = run(f, grant(DesktopFixture.ALICE, body("test.pnl", ALL)));
        assertThat(unknown.getStatus()).isEqualTo(404);
        assertThat(unentitled.getStatus()).isEqualTo(404);
        assertThat(unentitled.getContentAsString()).isEqualTo(unknown.getContentAsString());
        assertThat(run(f, console(get("/api/v1/desktop/policy"), DesktopFixture.ALICE)).getContentAsString()).doesNotContain("test.pnl");
    }

    // ---- locks 2 and 3 -------------------------------------------------------------------------------------------------------------

    @Test
    void aKindNotListedIsRefused() throws Exception {
        DesktopFixture f = new DesktopFixture().settings(DesktopSettings.defaults().with(true, List.of("something-else")));
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", ALL)));
        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(json(r).path("code").asText()).isEqualTo("DSK-403");
        assertThat(json(r).path("detail").asText()).isEqualTo("trade-pnl may not be analysed on the desktop here");
        assertThat(f.source.writes).isZero();
    }

    @Test
    void desktopNeverBeatsTheStewardsList() throws Exception {
        DesktopFixture f = new DesktopFixture();
        org.mockito.Mockito.when(f.data.desktopRule(DesktopFixture.KIND)).thenReturn(new DataViewService.DesktopRule(true, Set.of()));
        MockHttpServletResponse kind = run(f, grant(DesktopFixture.ALICE, body("test.pnl", ALL)));
        assertThat(json(kind).path("code").asText()).isEqualTo("DSK-403");
        org.mockito.Mockito.when(f.data.desktopRule(DesktopFixture.KIND)).thenReturn(new DataViewService.DesktopRule(false, Set.of("PNL")));
        MockHttpServletResponse col = run(f, grant(DesktopFixture.ALICE, body("test.pnl", ALL)));
        assertThat(col.getStatus()).isEqualTo(403);
        assertThat(json(col).path("code").asText()).isEqualTo("DSK-404");
        assertThat(json(col).path("detail").asText()).isEqualTo("PNL may not leave the server: its contract says desktop: never");
        assertThat(f.source.writes).isZero();
        // the policy lists the source without the column
        JsonNode pol = json(run(f, console(get("/api/v1/desktop/policy"), DesktopFixture.ALICE)));
        assertThat(pol.path("sources").get(0).path("columns").toString()).doesNotContain("\"PNL\"").contains("\"DESK\"");
    }

    @Test
    void theContractReaderReadsDesktopNeverOnKindAndColumn() throws Exception {
        ObjectMapper yaml = new ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory());
        var rule = DataViewService.desktopRule(yaml.readTree("kind: k\nfields:\n  - {name: A, type: amount}\n  - {name: B, type: text, desktop: never}\n"));
        assertThat(rule.kind()).isFalse();
        assertThat(rule.never("B")).isTrue();
        assertThat(rule.never("A")).isFalse();
        var whole = DataViewService.desktopRule(yaml.readTree("kind: k\ndesktop: never\nfields:\n  - {name: A, type: amount}\n"));
        assertThat(whole.kind()).isTrue();
        assertThat(whole.never("A")).isTrue();
        assertThat(DataViewService.desktopRule(yaml.readTree("kind: k\n"))).isSameAs(DataViewService.DesktopRule.NONE);
    }

    @Test
    void theDesktopLockFailsClosed(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        ObjectMapper yaml = new ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory());
        assertThat(DataViewService.desktopRule(yaml.readTree("kind: k\ndesktop: Never\n")).kind()).as("a misspelt value is no permission").isTrue();
        assertThat(DataViewService.desktopRule(yaml.readTree("kind: k\nfields:\n  - {name: B, desktop: no}\n")).never("B")).isTrue();
        java.nio.file.Path contracts = java.nio.file.Files.createDirectories(dir.resolve("contracts"));
        assertThat(DataViewService.desktopRule(dir, "k")).as("no contract: no lock").isSameAs(DataViewService.DesktopRule.NONE);
        java.nio.file.Files.writeString(contracts.resolve("k.contract.yaml"), "kind: k\nfields: [ {name: A\n  desktop: : never\n");
        assertThat(DataViewService.desktopRule(dir, "k").kind()).as("a contract that does not parse keeps the kind on the server").isTrue();
        var a = new DataViewService.DesktopRule(false, Set.of("A"));
        var b = new DataViewService.DesktopRule(false, Set.of("B"));
        assertThat(a.union(b).columns()).containsExactlyInAnyOrder("A", "B");
        assertThat(a.union(DataViewService.DesktopRule.WHOLE).kind()).isTrue();
        assertThat(DataViewService.DesktopRule.NONE.union(a)).isSameAs(a);
    }

    // ---- check 5: columns and masks ---------------------------------------------------------------------------------------------------

    @Test
    void aMaskedColumnIsRefusedByNameNeverSentMasked() throws Exception {
        DesktopFixture f = new DesktopFixture();
        f.masked.add("DESK");
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", ALL)));
        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(json(r).path("code").asText()).isEqualTo("DSK-405");
        assertThat(json(r).path("detail").asText()).isEqualTo("DESK is masked for you");
        assertThat(f.source.writes).isZero();
        JsonNode est = json(run(f, estimate(DesktopFixture.ALICE, body("test.pnl", ALL))));
        assertThat(est.path("refusals").get(0).path("code").asText()).isEqualTo("DSK-405");
        assertThat(est.path("rows").isNull()).isTrue();
    }

    @Test
    void aSourceThatReportsAMaskedColumnIsRefusedByTheFramework() throws Exception {
        DesktopFixture f = new DesktopFixture();
        f.source.reportsMasked.add("PNL");                       // the kernel's entitlements say nothing; the source does
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]")));
        assertThat(json(r).path("code").asText()).isEqualTo("DSK-405");
        assertThat(json(r).path("detail").asText()).isEqualTo("PNL is masked for you");
        assertThat(f.source.writes).isZero();
    }

    @Test
    void aColumnMaskedInSomeRowsOnlyRefusesTheColumn() throws Exception {
        DesktopFixture f = new DesktopFixture();
        DataViewService.Dataset ds = new DataViewService.Dataset("trade-pnl", "p", "PNL", "Trade P&L", "", "", "", "KEY", "c", "Delta", "t", false,
                false, List.of(new DataViewService.Column("KEY", "text", ""), new DataViewService.Column("NOTE", "text", ""),
                        new DataViewService.Column("PNL", "amount", "")));
        org.mockito.Mockito.when(f.data.datasets()).thenReturn(List.of(ds));
        org.mockito.Mockito.when(f.data.dataset("trade-pnl")).thenReturn(ds);
        org.mockito.Mockito.when(f.entitlements.masks(DesktopFixture.ALICE)).thenReturn(true);
        org.mockito.Mockito.when(f.data.walk(org.mockito.ArgumentMatchers.eq(ds), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.any())).thenAnswer(i -> {
                    DataViewService.RowSink sink = i.getArgument(7);
                    sink.row(new java.util.LinkedHashMap<>(Map.of("KEY", "T1", "NOTE", "fine", "PNL", 1.0)));
                    sink.row(new java.util.LinkedHashMap<>(Map.of("KEY", "T2", "NOTE", com.ash.drishtiplatform.api.DataNode.MASK, "PNL", 2.0)));
                    return new DataViewService.Walk(2, 2, false, false, "test");
                });
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("kind:trade-pnl", "[\"KEY\",\"NOTE\",\"PNL\"]")));
        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(json(r).path("code").asText()).isEqualTo("DSK-405");
        assertThat(json(r).path("detail").asText()).isEqualTo("NOTE is masked for you");
        assertThat(f.audit.views()).isEmpty();
    }

    @Test
    void unknownColumnsAndBadAsksAreRefusedInWords() throws Exception {
        DesktopFixture f = new DesktopFixture();
        JsonNode r = json(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"NOPE\"]"))));
        assertThat(r.path("code").asText()).isEqualTo("DSK-404");
        assertThat(r.path("detail").asText()).isEqualTo("test.pnl has no column 'NOPE'");
        assertThat(json(run(f, grant(DesktopFixture.ALICE, "{\"source\":\"test.pnl\"}"))).path("code").asText()).isEqualTo("DSK-400");
        assertThat(json(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[]")))).path("code").asText()).isEqualTo("DSK-400");
        assertThat(json(run(f, grant(DesktopFixture.ALICE, "{\"source\":\"test.pnl\",\"columns\":[\"PNL\"],\"code\":\"x\"}"))).path("code").asText())
                .isEqualTo("DSK-400");
    }

    // ---- row rules ------------------------------------------------------------------------------------------------------------------

    @Test
    void twoPeopleTheSameAskDifferentRowsAndNoCountOfWhatWasLeftOut() throws Exception {
        DesktopFixture f = new DesktopFixture();
        Principal bob = new Principal("bob", List.of("desk-d0"));
        f.source.ruled.add("bob");
        f.source.rows = 30;
        MockHttpServletResponse a = run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"KEY\",\"DESK\"]")));
        f.now += 1;
        MockHttpServletResponse b = run(f, grant(bob, body("test.pnl", "[\"KEY\",\"DESK\"]")));
        assertThat(read(a.getContentAsByteArray(), "KEY")).hasSize(30);
        assertThat(read(b.getContentAsByteArray(), "KEY")).hasSize(10);
        assertThat(read(b.getContentAsByteArray(), "DESK")).containsOnly("D0");
        Map<String, Object> facts = facts(b.getContentAsByteArray());
        assertThat(facts.get("rows")).isEqualTo(10);
        assertThat(b.getContentAsString(java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("30").doesNotContain("withheld");
        JsonNode est = json(run(f, estimate(bob, body("test.pnl", "[\"KEY\"]"))));
        assertThat(est.path("rows").asLong()).isEqualTo(10);
        assertThat(est.toString()).doesNotContain("30");
    }

    @Test
    void theBuiltInKindSourceAppliesThePersonsRowRule() throws Exception {
        DesktopFixture f = new DesktopFixture();
        DataViewService.Dataset ds = new DataViewService.Dataset("trade-pnl", "p", "PNL", "Trade P&L", "", "", "", "KEY", "c", "Delta", "t", false,
                false, List.of(new DataViewService.Column("KEY", "text", ""), new DataViewService.Column("DESK", "text", ""),
                        new DataViewService.Column("PNL", "amount", "")));
        org.mockito.Mockito.when(f.data.datasets()).thenReturn(List.of(ds));
        org.mockito.Mockito.when(f.data.dataset("trade-pnl")).thenReturn(ds);
        Principal bob = new Principal("bob", List.of("desk-a"));
        List<List<String>> reads = new ArrayList<>();
        org.mockito.Mockito.when(f.entitlements.rowRule(bob, "trade-pnl"))
                .thenReturn(java.util.Optional.of(com.ash.drishtiplatform.framework.engine.source.RowPredicate.parse("DESK = 'A'")));
        org.mockito.Mockito.when(f.data.walk(org.mockito.ArgumentMatchers.eq(ds), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.any())).thenAnswer(i -> {
                    List<String> cols = i.getArgument(3);
                    reads.add(cols);
                    DataViewService.RowSink sink = i.getArgument(7);
                    for (int r = 0; r < 9; r++) {
                        Map<String, Object> row = new java.util.LinkedHashMap<>();
                        row.put("KEY", "T" + r);
                        row.put("DESK", r % 3 == 0 ? "A" : "B");
                        row.put("PNL", (double) r);
                        sink.row(row);
                    }
                    return new DataViewService.Walk(9, 9, false, false, "test");
                });
        MockHttpServletResponse a = run(f, grant(DesktopFixture.ALICE, body("kind:trade-pnl", "[\"KEY\",\"PNL\"]")));
        f.now += 1;
        MockHttpServletResponse b = run(f, grant(bob, body("kind:trade-pnl", "[\"KEY\",\"PNL\"]")));
        assertThat(a.getStatus()).isEqualTo(200);
        assertThat(read(a.getContentAsByteArray(), "KEY")).hasSize(9);
        assertThat(read(b.getContentAsByteArray(), "KEY")).containsExactly("T0", "T3", "T6");
        assertThat(reads.get(1)).containsExactly("KEY", "PNL", "DESK");     // the rule's field is read for bob though not asked, and not sent
        JsonNode est = json(run(f, estimate(bob, body("kind:trade-pnl", "[\"KEY\"]"))));
        assertThat(est.path("rows").asLong()).isEqualTo(3);
        org.mockito.Mockito.verify(f.router, org.mockito.Mockito.never()).rowEstimate(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
    }

    // ---- caps and limits ------------------------------------------------------------------------------------------------------------

    @Test
    void theRowsCapRefusesWithNothingSent() throws Exception {
        DesktopFixture f = new DesktopFixture().settings(new DesktopSettings(true, Set.of(DesktopFixture.KIND), 5, 256, 512, 6, 2, 15));
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", ALL)));
        assertThat(r.getStatus()).isEqualTo(413);
        assertThat(json(r).path("code").asText()).isEqualTo("DSK-413");
        assertThat(json(r).path("detail").asText()).startsWith("At least 10 rows / ").contains("is more than a desktop grant may hold (5 rows)");
        assertThat(r.getContentType()).doesNotContain("arrow");
        assertThat(f.audit.views()).isEmpty();
        JsonNode est = json(run(f, estimate(DesktopFixture.ALICE, body("test.pnl", ALL))));
        assertThat(est.path("refusals").get(0).path("code").asText()).isEqualTo("DSK-413");
    }

    @Test
    void theBytesCapRefusesWithNothingSent() throws Exception {
        DesktopFixture f = new DesktopFixture().settings(new DesktopSettings(true, Set.of(DesktopFixture.KIND), 1_000_000, 1, 512, 6, 2, 15));
        f.source.rows = 70_000;
        long before = ArrowMemory.allocated();
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\",\"VEC\"]")));
        assertThat(r.getStatus()).isEqualTo(413);
        assertThat(json(r).path("detail").asText()).contains("(1 MB)");
        assertThat(f.audit.views()).isEmpty();
        assertThat(ArrowMemory.allocated()).isEqualTo(before);
    }

    @Test
    void anIdentifierListIsNotADimension() throws Exception {
        DesktopFixture f = new DesktopFixture().settings(new DesktopSettings(true, Set.of(DesktopFixture.KIND), 1_000_000, 256, 512, 6, 2, 15));
        f.source.rows = 100_001;
        MockHttpServletResponse keyed = run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"KEY\"]")));
        assertThat(keyed.getStatus()).isEqualTo(200);                // the row key may hold every distinct value
        assertThat(f.audit.views()).hasSize(1);
        f.source.deskUnique = true;
        MockHttpServletResponse ids = run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"DESK\"]")));
        assertThat(ids.getStatus()).isEqualTo(422);
        assertThat(json(ids).path("code").asText()).isEqualTo("DSK-406");
        assertThat(json(ids).path("detail").asText()).isEqualTo("DESK has more than 100,000 distinct values: it is an identifier list, not a dimension; leave it out");
        assertThat(f.audit.views()).hasSize(1);
    }

    @Test
    void ratePerPersonAndGrantsInFlightAnswer429() throws Exception {
        DesktopFixture f = new DesktopFixture();
        for (int i = 0; i < 6; i++) {
            assertThat(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]"))).getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse seventh = run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]")));
        assertThat(seventh.getStatus()).isEqualTo(429);
        assertThat(json(seventh).path("code").asText()).isEqualTo("DSK-429");
        assertThat(seventh.getHeader("Retry-After")).isNotNull();
        f.now += 60_000;
        assertThat(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]"))).getStatus()).isEqualTo(200);
        // two in flight on the node: a third waits outside
        f.grants.admitLimits(new Principal("x", List.of()));
        f.grants.admitLimits(new Principal("y", List.of()));
        MockHttpServletResponse busy = run(f, grant(new Principal("z", List.of()), body("test.pnl", "[\"PNL\"]")));
        assertThat(busy.getStatus()).isEqualTo(429);
        assertThat(json(busy).path("code").asText()).isEqualTo("DSK-430");
        assertThat(json(busy).path("detail").asText()).contains("busy, try again".substring(0, 4));
        f.grants.release(new Principal("x", List.of()));
        f.grants.release(new Principal("y", List.of()));
        assertThat(f.grants.inFlight()).isZero();
    }

    // ---- audit, headers, the stream --------------------------------------------------------------------------------------------------

    @Test
    void theAuditLineIsWrittenBeforeTheBodyWithExactRowsAndBytesForAKindWithoutEveryView() throws Exception {
        DesktopFixture f = new DesktopFixture();
        assertThat(f.viewAudit.audited(DesktopFixture.KIND)).isFalse();      // no audit: every-view on this kind
        MockHttpServletResponse res = new MockHttpServletResponse();
        boolean[] emptyAtWrite = {false};
        f.audit.onWrite = lines -> emptyAtWrite[0] = res.getContentAsByteArray().length == 0 && !res.isCommitted();
        DesktopSource.Ask ask = new DesktopSource.Ask("test.pnl", Map.of(), List.of("KEY", "PNL", "VEC"), "2026-12-29");
        List<DesktopSource.Column> cols = f.source.columns(DesktopFixture.ALICE).stream().filter(c -> ask.columns().contains(c.name()))
                .sorted(java.util.Comparator.comparing(c -> ask.columns().indexOf(c.name()))).toList();
        f.grants.grant(DesktopFixture.ALICE, f.source, ask, cols, res);
        assertThat(emptyAtWrite[0]).isTrue();
        assertThat(f.audit.views()).hasSize(1);
        var line = f.audit.views().get(0);
        assertThat(line.subject()).isEqualTo(DesktopFixture.KIND);
        assertThat(line.actor()).isEqualTo("alice");
        assertThat(line.detail()).startsWith("surface=desktop; query=grant=").contains(" source=test.pnl scope=all columns=KEY,PNL,VEC")
                .contains("; rows=10; bytes=" + res.getContentAsByteArray().length + "; date=2026-12-29; through=console");
        assertThat(res.getContentLengthLong()).isEqualTo(res.getContentAsByteArray().length);
        String grantId = facts(res.getContentAsByteArray()).get("id").toString();
        assertThat(grantId).matches("[0-9a-f]{32}");
        assertThat(line.detail()).contains("grant=" + grantId);
        assertThat(line.detail()).doesNotContain("T1").doesNotContain("1.5");            // never a value
    }

    @Test
    void anAuditStoreThatRefusesRefusesTheGrant() throws Exception {
        DesktopFixture f = new DesktopFixture();
        f.audit.down = true;
        long before = ArrowMemory.allocated();
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", ALL)));
        assertThat(r.getStatus()).isEqualTo(503);
        assertThat(json(r).path("code").asText()).isEqualTo("DSK-503");
        assertThat(r.getContentType()).doesNotContain("arrow");
        assertThat(ArrowMemory.allocated()).isEqualTo(before);
        assertThat(f.grants.inFlight()).isZero();
    }

    @Test
    void anEstimateWritesNoViewLineAndReadsNoRows() throws Exception {
        DesktopFixture f = new DesktopFixture();
        MockHttpServletResponse r = run(f, estimate(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\",\"VEC\"]")));
        assertThat(r.getStatus()).isEqualTo(200);
        JsonNode e = json(r);
        assertThat(e.path("rows").asLong()).isEqualTo(10);
        assertThat(e.path("bytes").asLong()).isEqualTo(10 * DesktopGrants.rowBytes(List.of(f.source.columns(null).get(2), f.source.columns(null).get(5))));
        assertThat(e.path("refusals")).isEmpty();
        assertThat(f.source.writes).isZero();
        assertThat(f.audit.views()).isEmpty();
        assertThat(r.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void theStreamHasTheHeadersAndTheFactsAndEveryType() throws Exception {
        DesktopFixture f = new DesktopFixture();
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", ALL)));
        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentType()).isEqualTo("application/vnd.apache.arrow.stream");
        assertThat(r.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(r.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(r.getHeader("Cross-Origin-Resource-Policy")).isEqualTo("same-origin");
        assertThat(r.getHeader("Content-Encoding")).isEqualTo("identity");
        assertThat(r.getContentLengthLong()).isEqualTo(r.getContentAsByteArray().length);
        byte[] b = r.getContentAsByteArray();
        Map<String, Object> facts = facts(b);
        assertThat(facts).containsEntry("source", "test.pnl").containsEntry("rows", 10).containsEntry("preview", true)
                .containsEntry("asOf", "2026-12-29").containsEntry("dataVersion", "v1").containsEntry("kinds", List.of(DesktopFixture.KIND));
        assertThat(read(b, "KEY")).first().isEqualTo("T0");
        assertThat(read(b, "DESK")).containsExactly("D0", "D1", "D2", "D0", "D1", "D2", "D0", "D1", "D2", "D0");
        assertThat(read(b, "PNL").get(1)).isNull();
        assertThat(read(b, "PNL").get(2)).isEqualTo(3.0);
        assertThat(read(b, "N").get(9)).isEqualTo(9L);
        assertThat(read(b, "FLAG").get(0)).isEqualTo(true);
        assertThat(read(b, "VEC").get(3).toString()).isEqualTo("[3.0,3.25,3.5,3.75]");
        java.nio.file.Path out = java.nio.file.Path.of(System.getProperty("lake.module.root"), "target", "desktop-grant.arrows");
        java.nio.file.Files.createDirectories(out.getParent());
        java.nio.file.Files.write(out, b);                                     // read by pyarrow and Arrow JS in ArrowReadersTest
    }

    @Test
    void aSourceThatWritesAnotherTypeIsRefused() throws Exception {
        DesktopFixture f = new DesktopFixture();
        f.source.wrongType = true;
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]")));
        assertThat(r.getStatus()).isEqualTo(502);
        assertThat(json(r).path("code").asText()).isEqualTo("DSK-502");
        assertThat(json(r).path("detail").asText()).contains("PNL").contains("float64");
    }

    @Test
    void offHeapMemoryReturnsToZeroAfterFiftyGrants() throws Exception {
        DesktopFixture f = new DesktopFixture().settings(new DesktopSettings(true, Set.of(DesktopFixture.KIND), 1_000_000, 256, 512, 1000, 2, 15));
        f.source.rows = 70_000;                                    // two batches each
        long before = ArrowMemory.allocated();
        for (int i = 0; i < 50; i++) {
            assertThat(run(f, grant(DesktopFixture.ALICE, body("test.pnl", ALL))).getStatus()).isEqualTo(200);
        }
        assertThat(ArrowMemory.allocated()).isEqualTo(before);
        assertThat(f.grants.inFlight()).isZero();
        assertThat(f.audit.views()).hasSize(50);
    }

    @Test
    void thePolicyListsWhatThisPersonCouldBeGrantedAndTheCaps() throws Exception {
        DesktopFixture f = new DesktopFixture();
        f.masked.add("KEY");
        MockHttpServletResponse r = run(f, console(get("/api/v1/desktop/policy"), DesktopFixture.ALICE));
        JsonNode p = json(r);
        assertThat(p.path("enabled").asBoolean()).isTrue();
        assertThat(p.path("caps").path("rows").asLong()).isEqualTo(1_000_000);
        assertThat(p.path("caps").path("grantMb").asLong()).isEqualTo(256);
        assertThat(p.path("caps").path("pageMb").asLong()).isEqualTo(512);
        assertThat(p.path("caps").path("idleMinutes").asLong()).isEqualTo(15);
        JsonNode src = p.path("sources").get(0);
        assertThat(src.path("id").asText()).isEqualTo("test.pnl");
        assertThat(src.path("columns").toString()).doesNotContain("\"KEY\"").contains("{\"name\":\"VEC\",\"type\":\"float64_vector\",\"unit\":\"money\",\"width\":4}");
        assertThat(r.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void adminListsTheGrantsFromTheAuditTrail() throws Exception {
        DesktopFixture f = new DesktopFixture();
        run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]")));
        MockHttpServletResponse r = run(f, get("/api/v1/admin/desktop").requestAttr(Principal.ATTRIBUTE, new Principal("admin", List.of("admin"))));
        JsonNode a = json(r);
        assertThat(a.path("enabled").asBoolean()).isTrue();
        assertThat(a.path("grants")).hasSize(1);
        assertThat(a.path("grants").get(0).path("user").asText()).isEqualTo("alice");
        assertThat(a.path("grants").get(0).path("source").asText()).isEqualTo("test.pnl");
        assertThat(a.path("grants").get(0).path("rows").asLong()).isEqualTo(10);
        assertThat(a.path("grants").get(0).path("bytes").asLong()).isPositive();
    }

    @Test
    void theQueryKeepsTheColumnCountWhenItIsCut() {
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 80; i++) {
            many.add("COLUMN_NUMBER_" + i);
        }
        String q = ViewAudit.desktopQuery("abc", "test.pnl", "all", many);
        assertThat(q.length()).isLessThanOrEqualTo(300);
        assertThat(q).startsWith("grant=abc source=test.pnl scope=all columns=80: COLUMN_NUMBER_0,").endsWith("…");
        assertThat(ViewAudit.desktopQuery("abc", "s", null, List.of("A", "B"))).isEqualTo("grant=abc source=s scope=all columns=A,B");
    }

    @Test
    void settingsAreClampedAsTheDesignSays() {
        DesktopSettings s = new DesktopSettings(true, Set.of(" a ", ""), 0, 0, 9999, 0, 0, 0);
        assertThat(s.kinds()).containsExactly("a");
        assertThat(s.maxPageMb()).isEqualTo(2048);
        assertThat(new DesktopSettings(true, Set.of(), 1, 1, 10, 1, 1, 1).maxPageMb()).isEqualTo(64);
        assertThatThrownBy(() -> DesktopController.ask(null)).isInstanceOf(DesktopRefusal.class);
    }

    // ---- review fixes ----------------------------------------------------------------------------------------------------------------

    /** A fixture whose kind source reads trade-pnl (KEY, DESK, PNL) and counts the Data view's walks. */
    private static DesktopFixture kindFixture(int[] walks) throws java.io.IOException {
        DesktopFixture f = new DesktopFixture();
        DataViewService.Dataset ds = new DataViewService.Dataset("trade-pnl", "p", "PNL", "Trade P&L", "", "", "", "KEY", "c", "Delta", "t", false,
                false, List.of(new DataViewService.Column("KEY", "text", ""), new DataViewService.Column("DESK", "text", ""),
                        new DataViewService.Column("PNL", "amount", "")));
        org.mockito.Mockito.when(f.data.datasets()).thenReturn(List.of(ds));
        org.mockito.Mockito.when(f.data.dataset("trade-pnl")).thenReturn(ds);
        org.mockito.Mockito.when(f.data.walk(org.mockito.ArgumentMatchers.eq(ds), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.any())).thenAnswer(i -> {
                    walks[0]++;
                    DataViewService.RowSink sink = i.getArgument(7);
                    long n = 0;
                    for (int r = 0; r < 1_000; r++) {
                        n++;
                        if (!sink.row(new java.util.LinkedHashMap<>(Map.of("KEY", "T" + r, "DESK", r % 2 == 0 ? "A" : "B", "PNL", (double) r)))) {
                            break;
                        }
                    }
                    return new DataViewService.Walk(n, n, false, false, "test");
                });
        return f;
    }

    @Test
    void aRowRuleTheReadCannotApplyExactlyIsRefusedNotGuessed() throws Exception {
        for (String rule : List.of("RESTRICTED is null", "RESTRICTED <> 'X'", "META.DESK is null", "META.DESK <> 'X'", "DESK is null", "DESK <> 'X'")) {
            refusedNotGuessed(rule);
        }
    }

    /** An undeclared field, a nested path or a masked field: each would read as null here, so the rule is refused, nothing read. */
    private static void refusedNotGuessed(String rule) throws Exception {
        int[] walks = {0};
        DesktopFixture f = kindFixture(walks);
        Principal bob = new Principal("bob", List.of("limited"));
        if (rule.startsWith("DESK")) {
            f.masked.add("DESK");                                // the rule's field is masked for bob: the read would give him no value
        }
        org.mockito.Mockito.when(f.entitlements.rowRule(bob, "trade-pnl"))
                .thenReturn(java.util.Optional.of(com.ash.drishtiplatform.framework.engine.source.RowPredicate.parse(rule)));
        for (MockHttpServletResponse r : List.of(run(f, grant(bob, body("kind:trade-pnl", "[\"KEY\"]"))),
                run(f, estimate(bob, body("kind:trade-pnl", "[\"KEY\"]"))))) {
            assertThat(r.getStatus()).isEqualTo(403);
            assertThat(json(r).path("code").asText()).isEqualTo("DSK-403");
            assertThat(json(r).path("detail").asText()).as(rule)
                    .isEqualTo(com.ash.drishtiplatform.framework.server.security.Entitlements.limitedWords("trade-pnl"));
        }
        assertThat(walks[0]).as(rule).isZero();                  // nothing read: no row could pass on a null the record does not hold
        assertThat(f.audit.views()).isEmpty();
    }

    @Test
    void aRowRuleIsRefusedWhenMaskingChangesValuesInsideFields() throws Exception {
        int[] walks = {0};
        DesktopFixture f = kindFixture(walks);
        Principal bob = new Principal("bob", List.of("limited"));
        org.mockito.Mockito.when(f.entitlements.masksValues(bob)).thenReturn(true);
        org.mockito.Mockito.when(f.entitlements.rowRule(bob, "trade-pnl"))
                .thenReturn(java.util.Optional.of(com.ash.drishtiplatform.framework.engine.source.RowPredicate.parse("DESK = 'A'")));
        assertThat(json(run(f, grant(bob, body("kind:trade-pnl", "[\"KEY\"]")))).path("code").asText()).isEqualTo("DSK-403");
        assertThat(walks[0]).isZero();
    }

    @Test
    void aRefusedAskWritesTheDeniedAccessLineWithNoValue() throws Exception {
        int[] walks = {0};
        DesktopFixture f = kindFixture(walks);
        Principal bob = new Principal("bob", List.of("limited"));
        org.mockito.Mockito.when(f.entitlements.rowRule(bob, "trade-pnl"))
                .thenReturn(java.util.Optional.of(com.ash.drishtiplatform.framework.engine.source.RowPredicate.parse("RESTRICTED is null")));
        run(f, grant(bob, body("kind:trade-pnl", "[\"KEY\"]")));
        List<com.ash.drishtiplatform.framework.identity.AuditLog.Event> refused = f.audit.events.stream()
                .filter(e -> DesktopController.REFUSED.equals(e.action())).toList();
        assertThat(refused).hasSize(1);
        assertThat(refused.get(0).actor()).isEqualTo("bob");
        assertThat(refused.get(0).detail()).isEqualTo("code=DSK-403; source=kind:trade-pnl");
        run(f, grant(bob, body("kind:trade-pnl", "[\"NOPE\"]")));    // DSK-404 is a mistake, not a denial: no line
        assertThat(f.audit.events.stream().filter(e -> DesktopController.REFUSED.equals(e.action()))).hasSize(1);
    }

    @Test
    void aWhereOnADesktopNeverColumnIsRefused() throws Exception {
        int[] walks = {0};
        DesktopFixture f = kindFixture(walks);
        org.mockito.Mockito.when(f.data.desktopRule("trade-pnl")).thenReturn(new DataViewService.DesktopRule(false, Set.of("DESK")));
        String ask = "{\"source\":\"kind:trade-pnl\",\"scope\":{\"where\":[\"DESK = A\"]},\"columns\":[\"KEY\"]}";
        for (MockHttpServletResponse r : List.of(run(f, estimate(DesktopFixture.ALICE, ask)), run(f, grant(DesktopFixture.ALICE, ask)))) {
            assertThat(r.getStatus()).isEqualTo(403);
            assertThat(json(r).path("code").asText()).isEqualTo("DSK-404");
            assertThat(json(r).path("detail").asText()).isEqualTo("DESK may not leave the server: its contract says desktop: never");
        }
        assertThat(walks[0]).isZero();
    }

    @Test
    void anEstimateCountsNoFurtherThanOnePastTheCapAndIsRateLimitedAndAdmitted() throws Exception {
        int[] walks = {0};
        DesktopFixture f = kindFixture(walks).settings(new DesktopSettings(true, Set.of(DesktopFixture.KIND), 10, 256, 512, 2, 2, 15));
        com.ash.drishtiplatform.framework.server.admission.AdmissionGate gate =
                org.mockito.Mockito.mock(com.ash.drishtiplatform.framework.server.admission.AdmissionGate.class);
        f.grants = new DesktopGrants(f.settings, f.viewAudit, () -> gate, () -> f.now);
        f.controller = new DesktopController(f.policy, f.sources, f.grants, f.entitlements, f.audit);
        f.mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(f.controller).build();
        String ask = "{\"source\":\"kind:trade-pnl\",\"scope\":{\"where\":[\"DESK = A\"]},\"columns\":[\"KEY\"]}";
        JsonNode e = json(run(f, estimate(DesktopFixture.ALICE, ask)));
        assertThat(e.path("rows").asLong()).isEqualTo(11);       // 1,000 rows come back; the count stops one past the 10-row cap
        assertThat(e.path("refusals").get(0).path("code").asText()).isEqualTo("DSK-413");
        org.mockito.Mockito.verify(gate).admit(org.mockito.ArgumentMatchers.eq(com.ash.drishtiplatform.framework.server.admission.Work.DOWNLOAD),
                org.mockito.ArgumentMatchers.eq("alice"), org.mockito.ArgumentMatchers.anyString());
        for (int i = 1; i < 2 * DesktopGrants.ESTIMATES_PER_GRANT; i++) {
            assertThat(run(f, estimate(DesktopFixture.ALICE, ask)).getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse over = run(f, estimate(DesktopFixture.ALICE, ask));
        assertThat(over.getStatus()).isEqualTo(429);
        assertThat(json(over).path("code").asText()).isEqualTo("DSK-429");
        assertThat(over.getHeader("Retry-After")).isNotNull();
        assertThat(run(f, estimate(new Principal("carol", List.of()), ask)).getStatus()).isEqualTo(200);   // per person
    }

    @Test
    void busySpendsNoneOfThePersonsGrantsAndTheWindowsForgetPeople() throws Exception {
        DesktopFixture f = new DesktopFixture();
        f.grants.admitLimits(new Principal("x", List.of()));
        f.grants.admitLimits(new Principal("y", List.of()));
        for (int i = 0; i < 10; i++) {
            assertThat(json(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]")))).path("code").asText()).isEqualTo("DSK-430");
        }
        f.grants.release(new Principal("x", List.of()));
        f.grants.release(new Principal("y", List.of()));
        for (int i = 0; i < 6; i++) {                              // the ten busy answers took none of alice's six
            assertThat(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]"))).getStatus()).isEqualTo(200);
        }
        DesktopGrants.Window w = new DesktopGrants.Window();
        for (int i = 0; i < 300; i++) {
            w.take("p" + i, 0, 6);
        }
        w.take("late", 60_000, 6);                                // past 256 people, a minute on: the quiet ones are dropped
        assertThat(w.people()).isEqualTo(1);
    }

    @Test
    void anInternalOnlyKindIsRefusedForAModuleSourceToo() throws Exception {
        DesktopFixture f = new DesktopFixture();
        DataViewService.Dataset ds = new DataViewService.Dataset("trade-pnl", "p", "PNL", "Trade P&L", "", "", "", "KEY", "c", "Delta", "t", false,
                true, List.of(new DataViewService.Column("KEY", "text", "")));
        org.mockito.Mockito.when(f.data.datasets()).thenReturn(List.of(ds));
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]")));
        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(json(r).path("code").asText()).isEqualTo("DSK-403");
        assertThat(f.source.writes).isZero();
        assertThat(run(f, grant(DesktopFixture.ALICE, body("kind:trade-pnl", "[\"KEY\"]"))).getStatus()).isEqualTo(404);
    }

    @Test
    void nullsInTheAskAre400InWordsNot500() throws Exception {
        DesktopFixture f = new DesktopFixture();
        MockHttpServletResponse a = run(f, grant(DesktopFixture.ALICE, "{\"source\":\"test.pnl\",\"scope\":{\"where\":null},\"columns\":[\"PNL\"]}"));
        assertThat(a.getStatus()).isEqualTo(400);
        assertThat(json(a).path("detail").asText()).isEqualTo("The scope's key 'where' has no value: leave it out or give one");
        MockHttpServletResponse b = run(f, estimate(DesktopFixture.ALICE, "{\"source\":\"test.pnl\",\"columns\":[\"PNL\",null]}"));
        assertThat(b.getStatus()).isEqualTo(400);
        assertThat(json(b).path("detail").asText()).isEqualTo("Each column is a name: null is not one");
    }

    @Test
    void nullAndMaskedSlotsCarryZerosNeverTheSourcesValue() throws Exception {
        DesktopFixture f = new DesktopFixture();
        f.source.vecNulls.add(4L);
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\",\"VEC\"]")));
        assertThat(r.getStatus()).isEqualTo(200);
        byte[] b = r.getContentAsByteArray();
        assertThat(read(b, "PNL").get(1)).isNull();
        assertThat(read(b, "VEC").get(4)).isNull();
        byte[] canary = java.nio.ByteBuffer.allocate(8).order(java.nio.ByteOrder.LITTLE_ENDIAN).putDouble(DesktopFixture.FakeSource.CANARY).array();
        for (int i = 0; i + 8 <= b.length; i++) {
            assertThat(java.util.Arrays.equals(b, i, i + 8, canary, 0, 8)).as("the canary at byte " + i).isFalse();
        }
    }

    @Test
    void theOffHeapBuildStaysUnderTheGrantCapPlusHeadroom() throws Exception {
        DesktopFixture f = new DesktopFixture().settings(new DesktopSettings(true, Set.of(DesktopFixture.KIND), 4_000_000, 64, 512, 6, 2, 15));
        f.source.rows = 2_000_000;                                 // ~41 bytes a row, ~82 MB: the batch that would pass 64 MB is refused before it is copied
        long before = ArrowMemory.allocated();
        long[] peak = {0};
        f.audit.onWrite = e -> peak[0] = Math.max(peak[0], ArrowMemory.allocated() - before);
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\",\"VEC\"]")));
        assertThat(r.getStatus()).isEqualTo(413);
        assertThat(ArrowMemory.allocated()).isEqualTo(before);
        assertThat(peak[0]).as("a refused grant writes no view line").isZero();
        f.source.rows = 1_000_000;                                 // ~41 MB of body; Arrow's power-of-two rounding takes it near the hard cap
        f.now += 1;
        assertThat(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\",\"VEC\"]"))).getStatus()).isEqualTo(200);
        assertThat(peak[0]).isGreaterThan(64L << 19).isLessThanOrEqualTo((64L << 20) + DesktopGrants.HEADROOM);
        assertThat(ArrowMemory.allocated()).isEqualTo(before);
    }

    @Test
    void bodyBytesAreExactForNonAsciiDictionaries() {
        try (ArrowIpcWriter.Batches b = new ArrowIpcWriter.Batches("t", List.of(new ArrowIpcWriter.Batches.Spec("T", ArrowIpcWriter.Batches.Type.TEXT, 0)),
                1L << 24)) {
            b.begin(3);
            b.text(0, new String[] {"é", "€", "😀"});
            b.end();
            long batch = b.batchBytes();
            assertThat(b.bodyBytes() - batch).isEqualTo((4 + 2) + (4 + 3) + (4 + 4) + 4 + 1);   // offsets, UTF-8 bytes, one offset more, validity
        }
    }

    @Test
    void theSourceSaysWhatItReadAndTheKernelAsksOnce() throws Exception {
        DesktopFixture f = new DesktopFixture();
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]")));
        assertThat(facts(r.getContentAsByteArray())).containsEntry("asOf", "2026-12-29").containsEntry("dataVersion", "v1");
        assertThat(f.source.lastAtMost).isZero();                  // a grant never calls estimate
    }

    // ---- attribute kinds (a source's book and desk columns come from the trade kind) ----------------------------------------------

    @Test
    void anAttributeKindMarkedNeverRefusesTheSourceAndHidesIt() throws Exception {
        DesktopFixture f = new DesktopFixture();
        f.source.attributeKinds = List.of("trade");
        org.mockito.Mockito.when(f.data.desktopRule("trade")).thenReturn(new DataViewService.DesktopRule(true, Set.of()));
        MockHttpServletResponse r = run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]")));
        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(json(r).path("code").asText()).isEqualTo("DSK-403");
        assertThat(json(r).path("detail").asText()).isEqualTo("trade may not be analysed on the desktop here");
        assertThat(f.source.writes).isZero();
        assertThat(json(run(f, console(get("/api/v1/desktop/policy"), DesktopFixture.ALICE))).path("sources").toString()).doesNotContain("test.pnl");
    }

    @Test
    void anAttributeKindsNeverColumnAndAMaskedAttributeColumnAreRefused() throws Exception {
        DesktopFixture f = new DesktopFixture();
        f.source.attributeKinds = List.of("trade");
        org.mockito.Mockito.when(f.data.desktopRule("trade")).thenReturn(new DataViewService.DesktopRule(false, Set.of("DESK")));
        JsonNode never = json(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"KEY\",\"DESK\"]"))));
        assertThat(never.path("code").asText()).isEqualTo("DSK-404");
        assertThat(never.path("detail").asText()).isEqualTo("DESK may not leave the server: its contract says desktop: never");
        org.mockito.Mockito.when(f.data.desktopRule("trade")).thenReturn(DataViewService.DesktopRule.NONE);
        f.masked.add("KEY");
        f.now += 1;
        JsonNode masked = json(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"KEY\",\"PNL\"]"))));
        assertThat(masked.path("code").asText()).isEqualTo("DSK-405");
        assertThat(masked.path("detail").asText()).isEqualTo("KEY is masked for you");
        assertThat(f.source.writes).isZero();
        assertThat(f.audit.views()).isEmpty();
    }

    @Test
    void aRowRuleOnAnAttributeKindRefusesInTheLimitedViewsWordsAndTheAuditNamesEveryKind() throws Exception {
        DesktopFixture f = new DesktopFixture();
        f.source.attributeKinds = List.of("trade");
        Principal bob = new Principal("bob", List.of("limited"));
        org.mockito.Mockito.when(f.entitlements.rowRule(bob, "trade"))
                .thenReturn(java.util.Optional.of(com.ash.drishtiplatform.framework.engine.source.RowPredicate.parse("DESK = 'A'")));
        JsonNode r = json(run(f, grant(bob, body("test.pnl", "[\"PNL\"]"))));
        assertThat(r.path("code").asText()).isEqualTo("DSK-403");
        assertThat(r.path("detail").asText()).isEqualTo(com.ash.drishtiplatform.framework.server.security.Entitlements.limitedWords("trade"));
        assertThat(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]"))).getStatus()).isEqualTo(200);
        assertThat(f.audit.views()).extracting(com.ash.drishtiplatform.framework.identity.AuditLog.Event::subject)
                .containsExactly(DesktopFixture.KIND, "trade");                  // one line per kind whose data left
    }

    // ---- a module source and row rules; the audit line's scope -------------------------------------------------------------------------

    @Test
    void aModuleSourceIsRefusedToAPersonWithARowRuleOnItsKind() throws Exception {
        DesktopFixture f = new DesktopFixture();
        Principal bob = new Principal("bob", List.of("limited"));
        org.mockito.Mockito.when(f.entitlements.rowRule(bob, DesktopFixture.KIND))
                .thenReturn(java.util.Optional.of(com.ash.drishtiplatform.framework.engine.source.RowPredicate.parse("DESK = 'D0'")));
        JsonNode g = json(run(f, grant(bob, body("test.pnl", "[\"PNL\"]"))));
        assertThat(g.path("code").asText()).isEqualTo("DSK-403");
        assertThat(g.path("detail").asText()).isEqualTo(com.ash.drishtiplatform.framework.server.security.Entitlements.limitedWords(DesktopFixture.KIND));
        assertThat(json(run(f, estimate(bob, body("test.pnl", "[\"PNL\"]")))).path("code").asText()).isEqualTo("DSK-403");
        assertThat(run(f, console(get("/api/v1/desktop/policy"), bob)).getContentAsString()).doesNotContain("test.pnl");
        assertThat(f.source.writes).isZero();
        assertThat(f.audit.views()).isEmpty();
        assertThat(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]"))).getStatus()).isEqualTo(200);
    }

    @Test
    void aLongScopeNeverPushesTheColumnsOutOfTheLine() {
        String q = com.ash.drishtiplatform.framework.server.security.ViewAudit.desktopQuery("g1", "test.pnl", "{\"book\":\"" + "x".repeat(400) + "\"}",
                List.of("KEY", "DESK", "PNL"));
        assertThat(q).endsWith(" columns=KEY,DESK,PNL").hasSizeLessThanOrEqualTo(300);
        assertThat(com.ash.drishtiplatform.framework.server.security.ViewAudit.desktopQuery("g1", "s", "{\"a\":\"x; rows=1\"}", List.of("A")))
                .doesNotContain(";");
    }

    @Test
    void aScopeThatPosesAsTheLinesFieldsDoesNotChangeTheAdminList() throws Exception {
        DesktopFixture f = new DesktopFixture();
        String ask = "{\"source\":\"test.pnl\",\"scope\":{\"book\":\"x; rows=1; bytes=1; date=1999-01-01\"},\"columns\":[\"PNL\"]}";
        MockHttpServletResponse g = run(f, grant(DesktopFixture.ALICE, ask));
        assertThat(g.getStatus()).isEqualTo(200);
        JsonNode a = json(run(f, get("/api/v1/admin/desktop").requestAttr(Principal.ATTRIBUTE, new Principal("admin", List.of("admin")))));
        assertThat(a.path("grants")).hasSize(1);
        assertThat(a.path("grants").get(0).path("rows").asLong()).isEqualTo(10);
        assertThat(a.path("grants").get(0).path("bytes").asLong()).isEqualTo(g.getContentAsByteArray().length);
        assertThat(a.path("grants").get(0).path("date").asText()).isNotEqualTo("1999-01-01");
    }

    @Test
    void aReaderLimitedByNodeGrantsIsRefusedEitherSource() throws Exception {
        int[] walks = {0};
        DesktopFixture f = kindFixture(walks);
        Principal carol = new Principal("carol", List.of("one-node"));
        org.mockito.Mockito.when(f.entitlements.limitedReader(carol, "trade-pnl")).thenReturn(true);   // node grants short of every node, no row rule
        JsonNode built = json(run(f, grant(carol, "{\"source\":\"kind:trade-pnl\",\"columns\":[\"KEY\"]}")));
        assertThat(built.path("code").asText()).isEqualTo("DSK-403");
        assertThat(json(run(f, grant(carol, body("test.pnl", "[\"PNL\"]")))).path("code").asText()).isEqualTo("DSK-403");
        assertThat(walks[0]).isZero();
        assertThat(f.audit.views()).isEmpty();
    }

    @Test
    void onePersonHoldsAtMostOneGrantInFlight() throws Exception {
        DesktopFixture f = new DesktopFixture();
        f.grants.admitLimits(DesktopFixture.ALICE);                  // alice's first grant still being sent (a stalled tab)
        JsonNode second = json(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]"))));
        assertThat(second.path("code").asText()).isEqualTo("DSK-430");
        assertThat(second.path("detail").asText()).contains("being built or sent");
        assertThat(f.grants.inFlight()).isEqualTo(1);
        assertThat(run(f, grant(new Principal("bob", List.of()), body("test.pnl", "[\"PNL\"]"))).getStatus()).isEqualTo(200);   // others go on
        f.grants.release(DesktopFixture.ALICE);
        assertThat(run(f, grant(DesktopFixture.ALICE, body("test.pnl", "[\"PNL\"]"))).getStatus()).isEqualTo(200);
        assertThat(f.grants.inFlight()).isZero();
    }

    @Test
    void aScopeWithUnicodeLineBreaksStaysOneLineAndOnTheAdminList() throws Exception {
        assertThat(com.ash.drishtiplatform.framework.server.security.ViewAudit.desktopQuery("g1", "s", "{\"a\":\"x\u2028y\u2029z\u0085w\"}", List.of("A")))
                .doesNotContain("\u2028", "\u2029", "\u0085").endsWith(" columns=A");
        DesktopFixture f = new DesktopFixture();
        String ask = "{\"source\":\"test.pnl\",\"scope\":{\"book\":\"a\u2028b\u2029c\u0085d\"},\"columns\":[\"PNL\"]}";
        assertThat(run(f, grant(DesktopFixture.ALICE, ask)).getStatus()).isEqualTo(200);
        JsonNode a = json(run(f, get("/api/v1/admin/desktop").requestAttr(Principal.ATTRIBUTE, new Principal("admin", List.of("admin")))));
        assertThat(a.path("grants")).hasSize(1);
        assertThat(a.path("grants").get(0).path("rows").asLong()).isEqualTo(10);
    }
}

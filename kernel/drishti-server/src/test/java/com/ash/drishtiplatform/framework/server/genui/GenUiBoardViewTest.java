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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * {@code GET /genui/boards/{id}/view}: a board's stored Sutra compiled as the reader. Two people with different row rules and masks open the same
 * board text and each gets their own rows and masks; another user's board is "not found" exactly as an unknown one; a stored text that no longer
 * compiles is {@code 422 RGK-172}, never a 500.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.rachana.hot-reload=false", "drishti.genui.enabled=true",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.security.redact[0]=dv01", "drishti.security.roles.fut-desk.kinds[0]=trade",
        "drishti.security.roles.fut-rule.kinds[0]=trade", "drishti.security.roles.fut-rule.rows.trade=productType = 'FUT'",
        "drishti.security.roles.all-desks.kinds[0]=trade", "drishti.security.roles.all-desks.raw=true",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class GenUiBoardViewTest {

    static final Path ROOT;

    static {
        try {
            ROOT = Files.createTempDirectory("drishti-genui-board-view-test");
            Files.createDirectories(ROOT.resolve("trading"));
            Files.writeString(ROOT.resolve("trading/trade_book.table.yaml"), """
                    rachana: 3
                    table: trading.trade_book
                    from: { kind: trade }
                    columns:
                      PRODUCT: { path: $.productType, type: string }
                      MTM:     { path: $.mtm, type: decimal, masked: true }
                    rules:
                      - { role: fut-desk, where: "$.productType == 'FUT'" }
                      - { role: all-desks, where: "true" }
                    """);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterAll
    static void clean() throws java.io.IOException {
        try (java.util.stream.Stream<Path> walk = Files.walk(ROOT)) {
            for (Path f : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(f);
            }
        }
    }

    @DynamicPropertySource
    static void tables(DynamicPropertyRegistry r) {
        r.add("drishti.tables.root", ROOT::toString);
    }

    static final String BOARD = """
            rachana: 1.2
            sutra: book-board
            version: 1
            title: { pill: Board, id: book }
            panels:
              - id: book
                kind: table
                title: The book
                source: { table: trading.trade_book, limit: 200 }
                rows: $src
                columns:
                  - { label: Product, bind: "@.PRODUCT" }
                  - { label: MTM, bind: "@.MTM" }
            """;

    @Autowired GenUiBoardView views;
    @Autowired GenUiBoards boards;
    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired com.ash.drishtiplatform.framework.identity.AccessLog accessLog;
    final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    List<String> column(com.ash.drishtiplatform.rachana.view.ViewModel v, int col) {
        com.ash.drishtiplatform.rachana.view.ViewModel.PanelView p = v.panels().stream().filter(x -> x.id().equals("book")).findFirst().orElseThrow();
        assertThat(p.denied()).isNull();
        List<String> out = new ArrayList<>();
        json.valueToTree(p.data()).path("rows").forEach(r -> out.add(r.path("cells").path(col).path("text").asText(r.path("cells").path(col).path("value").asText())));
        return out;
    }

    GenUiBoards.Board stored(String user, String text) {
        return boards.create(user, new GenUiBoards.Draft("book-board", text, "hash-" + user, "the book", List.of("trading.trade_book"), List.of(), false));
    }

    @Test
    void twoPeopleOnTheSameBoardTextGetTheirOwnRowsAndMasks() {
        var fut = views.view(new Principal("ana", List.of("fut-desk")), "b-fut-view-0001", BOARD);
        var all = views.view(new Principal("bob", List.of("all-desks")), "b-all-view-0001", BOARD);
        assertThat(column(fut, 0)).isNotEmpty().allMatch("FUT"::equals);
        assertThat(column(all, 0)).hasSizeGreaterThan(column(fut, 0).size()).anyMatch(x -> !"FUT".equals(x));
        assertThat(column(fut, 1)).allMatch(DataNode.MASK::equals);
        assertThat(column(all, 1)).anyMatch(x -> !x.isBlank() && !DataNode.MASK.equals(x));
    }

    @Test
    void aBoardOverAKindShowsNothingToAPersonWithARowRuleOnIt() {
        String board = BOARD.replace("source: { table: trading.trade_book, limit: 200 }", "source: { pack: finance, kind: trade, where: \"nonblank(@.productType)\", limit: 200 }")
                .replace("@.PRODUCT", "@.productType").replace("@.MTM", "@.mtm");
        var ruled = views.view(new Principal("ana", List.of("fut-rule")), "b-fut-view-0002", board);
        var all = views.view(new Principal("bob", List.of("all-desks")), "b-all-view-0002", board);
        assertThat(column(all, 0)).anyMatch(x -> !"FUT".equals(x));
        var panel = ruled.panels().stream().filter(x -> x.id().equals("book")).findFirst().orElseThrow();
        assertThat(panel.denied()).isEqualTo("no access to trade");
        assertThat(json.valueToTree(panel.data()).path("rows")).isEmpty();
    }

    @Test
    void onlyTheAuthorReadsTheViewAndAnotherUserGetsNotFoundLikeAnUnknownBoard() throws Exception {
        GenUiBoards.Board mine = stored("ana", BOARD);
        String ana = "Bearer " + tokens.mint("ana", List.of("fut-desk"), 300);
        String bob = "Bearer " + tokens.mint("bob", List.of("all-desks"), 300);
        String body = mvc.perform(get("/api/v1/genui/boards/" + mine.id() + "/view").header("Authorization", ana)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode view = json.readTree(body);
        assertThat(view.path("panels").size()).isEqualTo(1);
        String theirs = mvc.perform(get("/api/v1/genui/boards/" + mine.id() + "/view").header("Authorization", bob)).andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        String never = mvc.perform(get("/api/v1/genui/boards/aaaaaaaaaaaaaaaaaaaaaa/view").header("Authorization", bob)).andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertThat(theirs).isEqualTo(never).doesNotContain("book");
        mvc.perform(get("/api/v1/genui/boards/" + mine.id() + "/view")).andExpect(status().isUnauthorized());
    }

    @Test
    void aStoredTextThatNoLongerCompilesIsRefusedWithItsOwnCodeNotAServerError() throws Exception {
        GenUiBoards.Board broken = stored("ana", "rachana: 1.2\nsutra: [unclosed\n");
        String ana = "Bearer " + tokens.mint("ana", List.of("fut-desk"), 300);
        String out = mvc.perform(get("/api/v1/genui/boards/" + broken.id() + "/view").header("Authorization", ana)).andExpect(status().isUnprocessableEntity()).andReturn().getResponse().getContentAsString();
        assertThat(out).contains("RGK-172");
        assertThatThrownBy(() -> views.view(new Principal("ana", List.of("fut-desk")), broken.id(), "not: [a sutra")).isInstanceOf(GenUiException.class);
    }

    @Test
    void theVersionProbeIsOwnerCheckedAndLogsNothingWhileTheFullReadIsAudited() throws Exception {
        GenUiBoards.Board mine = stored("ana", BOARD);
        String ana = "Bearer " + tokens.mint("ana", List.of("fut-desk"), 300);
        String bob = "Bearer " + tokens.mint("bob", List.of("all-desks"), 300);
        accessLog.flush();
        int before = events(mine.id());
        String out = mvc.perform(get("/api/v1/genui/boards/" + mine.id() + "/version").header("Authorization", ana)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(out).path("version").asInt()).isEqualTo(mine.version());
        assertThat(json.readTree(out).size()).isEqualTo(1);
        accessLog.flush();
        assertThat(events(mine.id())).as("the probe is not an access-log event").isEqualTo(before);
        String theirs = mvc.perform(get("/api/v1/genui/boards/" + mine.id() + "/version").header("Authorization", bob)).andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        String never = mvc.perform(get("/api/v1/genui/boards/aaaaaaaaaaaaaaaaaaaaaa/version").header("Authorization", bob)).andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertThat(theirs).isEqualTo(never);
        mvc.perform(get("/api/v1/genui/boards/" + mine.id()).header("Authorization", ana)).andExpect(status().isOk());
        accessLog.flush();
        assertThat(events(mine.id())).as("the full read stays audited").isEqualTo(before + 1);
    }

    @Autowired com.ash.drishtiplatform.framework.identity.AuditLog audit;
    @Autowired com.ash.drishtiplatform.framework.server.security.ViewAudit viewAudit;
    @Autowired com.ash.drishtiplatform.framework.packs.PackRegistry packs;

    @Test
    void aBoardOverAnEveryViewKindWritesOneViewLinePerRenderWithTheBoardAsTheChannel() throws Exception {
        Path dir = ROOT.resolve("view-audit-fixture");
        Files.createDirectories(dir.resolve("contracts"));
        Files.writeString(dir.resolve("contracts/trade.contract.yaml"), "kind: trade\nmnemonic: TRD\naudit: every-view\n");
        List<com.ash.drishtiplatform.framework.packs.Pack> before = packs.packs();
        List<com.ash.drishtiplatform.framework.packs.Pack> with = new ArrayList<>(before);
        with.add(new com.ash.drishtiplatform.framework.packs.Pack("view-audit-fixture", "1", "View audit fixture", "", dir, java.util.Map.of()));
        packs.replace(with);
        try {
            assertThat(viewAudit.kinds()).contains("trade");
            GenUiBoards.Board mine = stored("ana", BOARD);
            String ana = "Bearer " + tokens.mint("ana", List.of("fut-desk"), 300);
            int n = viewLines().size();
            mvc.perform(get("/api/v1/genui/boards/" + mine.id() + "/view").header("Authorization", ana)).andExpect(status().isOk());
            List<com.ash.drishtiplatform.framework.identity.AuditLog.Event> lines = viewLines();
            assertThat(lines.subList(0, lines.size() - n)).as("one line for the one render").singleElement().satisfies(e -> {
                assertThat(e.actor()).isEqualTo("ana");
                assertThat(e.subject()).isEqualTo("trade");
                assertThat(e.detail()).isEqualTo("surface=genui; id=" + mine.id() + "; query=board book-board v" + mine.version()
                        + ": 1 fragments over tables trading.trade_book; date=current; through=board " + mine.id() + " (session)");
            });
            // a second render is a second request: a second line; the summary read and the version probe are not renders: none
            mvc.perform(get("/api/v1/genui/boards/" + mine.id() + "/view").header("Authorization", ana)).andExpect(status().isOk());
            mvc.perform(get("/api/v1/genui/boards/" + mine.id()).header("Authorization", ana)).andExpect(status().isOk());
            mvc.perform(get("/api/v1/genui/boards/" + mine.id() + "/version").header("Authorization", ana)).andExpect(status().isOk());
            assertThat(viewLines()).hasSize(n + 2);
        } finally {
            packs.replace(before);
        }
        // the same board over a kind no contract audits writes nothing
        GenUiBoards.Board plain = stored("ana", BOARD);
        int n = viewLines().size();
        mvc.perform(get("/api/v1/genui/boards/" + plain.id() + "/view").header("Authorization", "Bearer " + tokens.mint("ana", List.of("fut-desk"), 300))).andExpect(status().isOk());
        assertThat(viewLines()).hasSize(n);
    }

    List<com.ash.drishtiplatform.framework.identity.AuditLog.Event> viewLines() {
        viewAudit.flush(10_000);
        return audit.recent(5_000, "trade").stream().filter(e -> e.action().equals(com.ash.drishtiplatform.framework.server.security.ViewAudit.ACTION)).toList();
    }

    int events(String board) {
        return accessLog.find(new com.ash.drishtiplatform.framework.identity.AccessLog.Filter(null, "genui.read", GenUiAudit.KIND, board, null, null, 100)).size();
    }
}

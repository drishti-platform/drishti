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

import static com.ash.drishtiplatform.framework.server.genui.StudioEntitlementTest.FUNCTION;
import static com.ash.drishtiplatform.framework.server.genui.StudioEntitlementTest.INSIDER;
import static com.ash.drishtiplatform.framework.server.genui.StudioEntitlementTest.OUTSIDER;
import static com.ash.drishtiplatform.framework.server.genui.StudioEntitlementTest.refusal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.server.api.SutraLibraryController;
import com.ash.drishtiplatform.framework.server.api.UiKitController;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The GenUI routes that take a caller's Sutra (the check, a board made or versioned, a streamed panel) and the fragment-library routes answer
 * as the caller may use Rachana: for a module they are not entitled to, the answer is the answer with the module not installed, and the
 * entitled caller still has it.
 */
@Tag("kernel")
class GenUiRoutesEntitlementTest {

    @TempDir Path dir;

    @AfterEach
    void reset() {
        DrishtiRachana.blocks().kit(null);
        DrishtiRachana.blocks().load(List.of());
        DrishtiRachana.reset();
    }

    static GenUiCheck check() {
        List<GenUiData.Col> cols = List.of(new GenUiData.Col("CLASS", "text", null, null, false, null), new GenUiData.Col("QTY", "number", null, null, false, null));
        List<GenUiData.Table> tables = List.of(new GenUiData.Table("pos_t", "Positions", "", null, false, true, "pos", false, cols));
        return new GenUiCheck(who -> tables, new GenUiCatalogue(GenUiSource.live(StudioEntitlementTest.ACCESS::moduleOfPack)),
                new GenUiVisibility(StudioEntitlementTest.ACCESS), 100);
    }

    static final String BOARD = "rachana: 1.9\nsutra: probe\nversion: 1\nlibraries: [core@1]\ntitle: { id: \"'x'\" }\ndata:\n  p: { table: pos_t }\npanels:\n"
            + "  - { id: m, kind: metric, title: M, value: \"" + FUNCTION + "(1)\" }\n";

    static GenUiAudit audit() {
        return new GenUiAudit(e -> { }, e -> { }, java.time.Instant::now);
    }

    /** What an answer says with the hash and the token taken off (they differ by the text alone). */
    static String said(Object answer) {
        if (answer instanceof org.springframework.http.ResponseEntity<?> r) {
            answer = r.getStatusCode().value() + " " + r.getBody();
        }
        if (answer instanceof Map<?, ?> m) {
            Map<Object, Object> out = new LinkedHashMap<>(m);
            out.remove("sutra_hash");
            out.remove("check_token");
            out.remove("board");
            answer = out;
        }
        return String.valueOf(answer);
    }

    // ---- POST /api/v1/genui/check ---------------------------------------------------------------------------------------------------

    @Test
    void theGenUiCheckRouteAnswersAsWithTheModuleNotInstalled() {
        StudioEntitlementTest.asCaller(who -> said(new GenUiDataController(null, check(), audit()).check(Map.of("sutra", BOARD), who)));
    }

    // ---- POST /api/v1/genui/boards and PUT /api/v1/genui/boards/{id} ----------------------------------------------------------------

    static GenUiBoardController boards() {
        GenUiBoards boards = mock(GenUiBoards.class);
        var made = new GenUiBoards.Board("board-0001", 1, "insider", "probe", BOARD, "h", "", List.of(), List.of(), false, 0L, 0L, null);
        when(boards.create(anyString(), any())).thenReturn(made);
        when(boards.addVersion(anyString(), anyString(), any())).thenReturn(java.util.Optional.of(made));
        return new GenUiBoardController(boards, check(), audit(), "");
    }

    @Test
    void aBoardMadeWithAFunctionOfAModuleTheCallerIsNotEntitledToIsRefusedAsWithTheModuleNotInstalled() {
        StudioEntitlementTest.asCaller(who -> said(refusalOr(() -> boards().publish(Map.of("sutra", BOARD), who))));
    }

    @Test
    void aBoardVersionWithAFunctionOfAModuleTheCallerIsNotEntitledToIsRefusedAsWithTheModuleNotInstalled() {
        StudioEntitlementTest.asCaller(who -> said(refusalOr(() -> boards().version("board-0001", Map.of("sutra", BOARD), who))));
    }

    /** The answer, or the refusal in words when the call throws past the check (an entitled caller's board goes on to the store). */
    static Object refusalOr(java.util.function.Supplier<Object> call) {
        try {
            return call.get();
        } catch (RuntimeException e) {
            return e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    // ---- POST /api/v1/genui/streams/{id}/panels ----------------------------------------------------------------------------------------

    @Test
    void aStreamedPanelWithAFunctionOfAModuleTheCallerIsNotEntitledToIsRefusedAsWithTheModuleNotInstalled() {
        StudioEntitlementTest.asCaller(who -> {
            var json = mock(com.fasterxml.jackson.databind.ObjectMapper.class);              // the view a frame draws: its panels as they stand
            when(json.convertValue(any(), org.mockito.ArgumentMatchers.eq(Map.class))).thenReturn(Map.of("title", "x", "panels", List.of()));
            var streams = new com.ash.drishtiplatform.framework.server.genui.tools.GenUiStreams(check(), mock(GenUiBoardView.class), mock(GenUiBoards.class), audit(),
                    json, com.ash.drishtiplatform.rachana.stream.StreamLimits.DEFAULTS, 3, true, System::currentTimeMillis);
            Map<String, Object> head = Map.of("rachana", "1.9", "sutra", "probe", "version", 1, "libraries", List.of("core@1"), "title", Map.of("id", "'x'"),
                    "data", Map.of("p", Map.of("table", "pos_t")));
            Map<String, Object> begun = streams.begin(who, Map.of("head", head));
            assertThat(begun.get("state")).as("the head is taken").isEqualTo("open");
            String id = String.valueOf(begun.get("board"));
            return said(streams.panel(who, id, Map.of("panel", Map.of("id", "m", "kind", "metric", "title", "M", "value", FUNCTION + "(1)"))));
        });
    }

    // ---- GET /api/v1/sutras/library/{name}/{version} and GET /api/v1/ui-kit ------------------------------------------------------------

    SutraLibraryController library() throws Exception {
        var sutras = mock(com.ash.drishtiplatform.framework.rachana.SutraRegistry.class);
        when(sutras.relative(anyString())).thenAnswer(i -> String.valueOf(Path.of(i.<String>getArgument(0)).getFileName()));
        return new SutraLibraryController(sutras, new GenUiVisibility(StudioEntitlementTest.ACCESS));
    }

    Path packs(boolean vault) throws Exception {
        var t = new StudioEntitlementTest();
        t.dir = dir.resolve(vault ? "with" : "without");
        Path open = t.pack("openpack", "opencard");
        if (vault) {
            t.pack("vaultpack", "vaultcard");
        }
        assertThat(DrishtiRachana.blocks().load(vault ? List.of(open, t.dir.resolve("vaultpack-folder").resolve("sutras")) : List.of(open))).isEmpty();
        return open;
    }

    @Test
    void oneFragmentOfAPackTheCallerMayNotSeeIsNotFoundAsOneThatDoesNotExist() throws Exception {
        packs(false);
        var c = library();
        String absent = refusal(() -> c.fragment("vaultpack/vaultcard", 1, OUTSIDER));
        assertThat(absent).startsWith("DrishtiException");
        packs(true);
        assertThat(refusal(() -> c.fragment("vaultpack/vaultcard", 1, OUTSIDER))).as("as a fragment that does not exist").isEqualTo(absent);
        assertThat(c.fragment("vaultpack/vaultcard", 1, INSIDER)).as("the entitled caller reads its text").containsKey("text");
    }

    @Test
    void theUiKitListsNoFragmentOfAPackTheCallerMayNotSee() throws Exception {
        var kit = mock(com.ash.drishtiplatform.framework.server.uikit.UiKit.class);
        when(kit.assets()).thenReturn(List.of());
        when(kit.brand()).thenAnswer(i -> new LinkedHashMap<String, Object>());
        var c = new UiKitController(kit, library());
        packs(false);
        String absent = String.valueOf(c.summary(OUTSIDER));
        packs(true);
        assertThat(String.valueOf(c.summary(OUTSIDER))).as("as with the pack not loaded").isEqualTo(absent).doesNotContain("vaultcard");
        assertThat(String.valueOf(c.summary(INSIDER))).as("the entitled caller has it").contains("vaultpack/vaultcard");
    }
}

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

import static com.ash.drishtiplatform.framework.server.genui.StudioEntitlementTest.FN_POS;
import static com.ash.drishtiplatform.framework.server.genui.StudioEntitlementTest.INSIDER;
import static com.ash.drishtiplatform.framework.server.genui.StudioEntitlementTest.OUTSIDER;
import static com.ash.drishtiplatform.framework.server.genui.StudioEntitlementTest.checkingSutras;
import static com.ash.drishtiplatform.framework.server.genui.StudioEntitlementTest.inject;
import static com.ash.drishtiplatform.framework.server.genui.StudioEntitlementTest.refusal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.framework.server.api.CatalogController;
import com.ash.drishtiplatform.framework.server.api.StudioController;
import com.ash.drishtiplatform.framework.server.governance.SutraGovernance;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Sutra catalogue, a Sutra's source, the Studio preview and save, and the Sutra proposals answer as the caller may know of Sutras: a Sutra
 * of a pack whose module is not theirs, or one matching a kind of such a module, is a Sutra that does not exist. For each route the answer
 * about the hidden Sutra is the answer with it absent, and the entitled caller still has it.
 */
@Tag("kernel")
class SutraCatalogEntitlementTest {

    static final String PACK = "vaultpack";
    static final String DATA_KIND = "vaultrecord";

    @TempDir Path dir;

    @AfterEach
    void reset() {
        DrishtiRachana.reset();
    }

    static String sutra(String name, String kind) {
        return "rachana: 1.9\nsutra: " + name + "\nversion: 1\nmatch: { kind: " + kind + " }\npanels:\n  - { id: m, kind: metric, title: M, value: \"1\" }\n";
    }

    /** The module of the pack and of the data kind is the insider's alone; everything else is everyone's. */
    static Entitlements entitlements() {
        Entitlements e = mock(Entitlements.class);
        when(e.mayPack(any(), anyString())).thenAnswer(i -> !PACK.equals(i.getArgument(1)) || insider(i.getArgument(0)));
        when(e.mayKindModule(any(), anyString())).thenAnswer(i -> !DATA_KIND.equals(i.getArgument(1)) || insider(i.getArgument(0)));
        when(e.mayAuthor(any())).thenReturn(true);
        when(e.mayApprove(any())).thenReturn(true);
        return e;
    }

    static boolean insider(Principal p) {
        return p.user().equals(INSIDER.user());
    }

    /**
     * A site folder with an open Sutra and (hidden) one on the module's data kind, and the module's pack folder with its Sutra and a broken
     * file; {@code hidden} false: as with the module not installed (neither the pack nor the Sutra on its kind).
     */
    SutraRegistry registry(boolean hidden) throws Exception {
        Path root = dir.resolve(hidden ? "with" : "without");
        Path site = Files.createDirectories(root.resolve("site").resolve("common"));
        Files.writeString(site.resolve("open-card.v1.sutra.yaml"), sutra("open-card", "pos"));
        Path pack = Files.createDirectories(root.resolve(PACK).resolve("sutras"));
        if (hidden) {
            Files.writeString(site.resolve("vault-rec.v1.sutra.yaml"), sutra("vault-rec", DATA_KIND));
            Files.writeString(Files.createDirectories(pack.resolve("common")).resolve("vault-card.v1.sutra.yaml"), sutra("vault-card", "pos"));
            Files.writeString(pack.resolve("common").resolve("vault-broken.v1.sutra.yaml"), "rachana: 1.9\nsutra: vault-broken\nversion: 1\npanels: 7\n");
        }
        return new SutraRegistry(new com.ash.drishtiplatform.framework.rachana.RachanaProperties(List.of(root.resolve("site").toString()), false,
                Duration.ofMillis(50), null, null, null, List.of(pack.toString()), null, null, null),
                com.ash.drishtiplatform.framework.rachana.LiveCompiler.of(new com.ash.drishtiplatform.rachana.el.ElCompiler()));
    }

    static CatalogController catalog(SutraRegistry sutras) {
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<org.springframework.boot.info.BuildProperties> build = mock(org.springframework.beans.factory.ObjectProvider.class);
        var about = mock(com.ash.drishtiplatform.framework.rachana.about.AboutCatalog.class);
        when(about.problems()).thenReturn(java.util.Map.of());
        return new CatalogController(null, null, sutras, entitlements(), build, null, null, null, null, about, null);
    }

    static StudioController studio(SutraRegistry sutras, SutraGovernance governance) {
        var props = mock(com.ash.drishtiplatform.framework.rachana.RachanaProperties.class);
        when(props.studioSave()).thenReturn(true);
        StudioController c = new StudioController(sutras, mock(com.ash.drishtiplatform.framework.engine.ViewPipeline.class), props, entitlements(),
                mock(com.ash.drishtiplatform.framework.common.JsonCodec.class), governance);
        inject(c, "asCaller", StudioEntitlementTest.VISIBILITY);
        return c;
    }

    static SutraGovernance governance(SutraRegistry sutras, Path store, boolean enabled) {
        var props = mock(com.ash.drishtiplatform.framework.server.governance.GovernanceProperties.class);
        when(props.enabled()).thenReturn(enabled);
        var g = new SutraGovernance(new com.ash.drishtiplatform.framework.server.governance.ProposalStore(store), sutras, entitlements(), props,
                mock(com.ash.drishtiplatform.framework.server.security.SecurityProperties.class), mock(com.ash.drishtiplatform.framework.identity.UserService.class));
        inject(g, "asCaller", StudioEntitlementTest.VISIBILITY);
        return g;
    }

    // ---- GET /api/v1/sutras ---------------------------------------------------------------------------------------------------------

    @Test
    void theCatalogueListsNoSutraOfAModuleTheCallerIsNotEntitledTo() throws Exception {
        try (SutraRegistry without = registry(false); SutraRegistry with = registry(true)) {
            Object absent = catalog(without).sutras(OUTSIDER);
            assertThat(catalog(with).sutras(OUTSIDER)).as("as with the module not installed").isEqualTo(absent);
            assertThat(catalog(with).sutras(OUTSIDER).toString()).doesNotContain("vault").doesNotContain(DATA_KIND).contains("open-card");
            assertThat(catalog(with).sutras(INSIDER).toString()).as("the entitled caller has both").contains("vault-card").contains("vault-rec");
        }
    }

    // ---- GET /api/v1/sutras/{name}/{version} ------------------------------------------------------------------------------------------

    @Test
    void oneSutraOfAModuleTheCallerIsNotEntitledToIsNotFoundAsOneThatDoesNotExist() throws Exception {
        try (SutraRegistry without = registry(false); SutraRegistry with = registry(true)) {
            for (String name : List.of("vault-card", "vault-rec")) {
                String absent = refusal(() -> catalog(without).sutra(name, 1, OUTSIDER));
                assertThat(absent).startsWith("DrishtiException");
                assertThat(refusal(() -> catalog(with).sutra(name, 1, OUTSIDER))).as(name + ": as a Sutra that does not exist").isEqualTo(absent);
                assertThat(catalog(with).sutra(name, 1, INSIDER).name()).as("the entitled caller reads it").isEqualTo(name);
            }
        }
    }

    // ---- GET /api/v1/sutras/problems --------------------------------------------------------------------------------------------------

    @Test
    void theLoadProblemsOfAPackOfAModuleTheCallerIsNotEntitledToAreNotListed() throws Exception {
        try (SutraRegistry without = registry(false); SutraRegistry with = registry(true)) {
            assertThat(catalog(with).problems(OUTSIDER)).as("as with the module not installed").isEqualTo(catalog(without).problems(OUTSIDER));
            assertThat(catalog(with).problems(INSIDER).toString()).as("the entitled caller sees them").contains("vault-broken");
        }
    }

    // ---- GET /api/v1/sutras/{name}/{version}/source -----------------------------------------------------------------------------------

    @Test
    void theSourceOfASutraOfAModuleTheCallerIsNotEntitledToIsNotFoundAsOneThatDoesNotExist() throws Exception {
        try (SutraRegistry without = registry(false); SutraRegistry with = registry(true)) {
            for (String name : List.of("vault-card", "vault-rec")) {
                String absent = refusal(() -> studio(without, null).source(name, 1, OUTSIDER));
                assertThat(absent).startsWith("DrishtiException");
                assertThat(refusal(() -> studio(with, null).source(name, 1, OUTSIDER))).as(name + ": as a Sutra that does not exist").isEqualTo(absent);
                assertThat(studio(with, null).source(name, 1, INSIDER)).as("the entitled caller reads its text").contains("sutra: " + name);
            }
        }
    }

    // ---- POST /api/v1/studio/preview --------------------------------------------------------------------------------------------------

    @Test
    void aStudioPreviewUsingAFunctionOfAModuleTheCallerIsNotEntitledToAnswersAsAnUnknownFunction() {
        var doc = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode().put("a", 1);
        var req = new StudioController.PreviewRequest(FN_POS, "pos", "P1", doc);
        StudioEntitlementTest.asCaller(who -> refusal(() -> studio(checkingSutras(), null).preview(req, null, who,
                new org.springframework.mock.web.MockHttpServletRequest())));
    }

    // ---- POST /api/v1/sutras (saved at once: review off) ------------------------------------------------------------------------------

    @Test
    void aStudioSaveUsingAFunctionOfAModuleTheCallerIsNotEntitledToAnswersAsAnUnknownFunction() {
        StudioEntitlementTest.asCaller(who -> {
            SutraRegistry sutras = checkingSutras();
            org.mockito.Mockito.doReturn(java.util.Optional.empty()).when(sutras).latest(anyString());
            return refusal(() -> StudioEntitlementTest.call(() -> studio(sutras, governance(sutras, dir.resolve("p-" + who.user()), false)).save(FN_POS, null, who)));
        });
    }

    @Test
    void aStudioSaveNeverWritesOverNorTellsOfASutraOfAModuleTheCallerIsNotEntitledTo() throws Exception {
        try (SutraRegistry with = registry(true)) {
            String answer = refusal(() -> StudioEntitlementTest.call(() -> studio(with, governance(with, dir.resolve("p"), false)).save(sutra("vault-card", "pos"), null, OUTSIDER)));
            assertThat(answer).contains("vault-card is taken").doesNotContain(PACK).doesNotContain("already defined");
            assertThat(with.source("vault-card", 1)).as("its file is untouched").contains(sutra("vault-card", "pos"));
        }
    }

    // ---- POST /api/v1/sutras (a proposal) and GET /api/v1/sutras/proposals, /proposals/{id}, /{name}/history -------------------------

    @Test
    void aProposalOverASutraOfAModuleTheAuthorIsNotEntitledToIsRefusedAndCarriesNoneOfItsText() throws Exception {
        try (SutraRegistry with = registry(true)) {
            SutraGovernance g = governance(with, dir.resolve("p"), true);
            String text = sutra("vault-card", "pos").replace("title: M", "title: Mine");
            String answer = refusal(() -> StudioEntitlementTest.call(() -> studio(with, g).save(text, null, OUTSIDER)));
            assertThat(answer).contains("vault-card is taken").doesNotContain(PACK);
            assertThat(g.list(null, null, INSIDER)).as("nothing was recorded").isEmpty();
            assertThat(g.propose(text, "", INSIDER).baseText()).as("the entitled author proposes on its text").contains("title: M,");
        }
    }

    @Test
    void aProposalOfASutraOfAModuleTheReaderIsNotEntitledToIsNotListedAndNotFound() throws Exception {
        try (SutraRegistry with = registry(true)) {
            SutraGovernance g = governance(with, dir.resolve("p"), true);
            var hidden = g.propose(sutra("vault-card", "pos").replace("title: M", "title: Next"), "", INSIDER);
            var open = g.propose(sutra("open-card", "pos").replace("title: M", "title: Next"), "", INSIDER);
            String unknown = refusal(() -> g.get("no-such-proposal", OUTSIDER));
            assertThat(g.list(null, null, OUTSIDER)).as("the list").extracting(x -> x.id()).containsExactly(open.id());
            assertThat(g.list(null, "vault-card", OUTSIDER)).as("the history").isEmpty();
            assertThat(refusal(() -> g.get(hidden.id(), OUTSIDER))).as("one: as a proposal that does not exist")
                    .isEqualTo(unknown.replace("no-such-proposal", hidden.id()));
            assertThat(refusal(() -> g.approve(hidden.id(), "ok", OUTSIDER))).as("approve: as a proposal that does not exist")
                    .isEqualTo(unknown.replace("no-such-proposal", hidden.id()));
            assertThat(refusal(() -> g.reject(hidden.id(), "no", OUTSIDER))).as("reject: as a proposal that does not exist")
                    .isEqualTo(unknown.replace("no-such-proposal", hidden.id()));
            assertThat(g.list(null, null, INSIDER)).as("the entitled reader has both").hasSize(2);
            assertThat(g.get(hidden.id(), INSIDER).baseText()).isNotEmpty();
        }
    }

    // ---- GET /api/v1/me/layouts, GET and PUT /api/v1/me/layouts/{sutra}/{kind} -----------------------------------------------------

    /** The layouts of a person who keeps one for the module's Sutra (kept while it was theirs). */
    static com.ash.drishtiplatform.framework.server.layout.LayoutController layouts(SutraRegistry sutras) {
        var store = mock(com.ash.drishtiplatform.framework.identity.PreferenceStore.class);
        var kept = new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(java.util.Map.of("sutra", "vault-card", "kind", "pos", "panels", List.of(java.util.Map.of("id", "m"))));
        when(store.keys(anyString(), anyString())).thenReturn(List.of("vault-card"));
        when(store.get(anyString(), anyString(), org.mockito.ArgumentMatchers.eq("vault-card"))).thenReturn(java.util.Optional.of((com.fasterxml.jackson.databind.JsonNode) kept));
        return new com.ash.drishtiplatform.framework.server.layout.LayoutController(new com.ash.drishtiplatform.framework.server.layout.LayoutProperties(true),
                entitlements(), store, sutras, mock(SutraGovernance.class), mock(com.ash.drishtiplatform.framework.rachana.RachanaProperties.class), StudioEntitlementTest.VISIBILITY);
    }

    @Test
    void aLayoutOfASutraOfAModuleTheCallerIsNotEntitledToIsAsOneOfASutraThatDoesNotExist() throws Exception {
        var body = new com.fasterxml.jackson.databind.ObjectMapper().readTree("{\"panels\": [{\"id\": \"m\"}]}");
        try (SutraRegistry without = registry(false); SutraRegistry with = registry(true)) {
            String absent = refusal(() -> layouts(without).put("vault-card", "trade", body, OUTSIDER));
            assertThat(refusal(() -> layouts(with).put("vault-card", "trade", body, OUTSIDER))).as("keep: as a Sutra that does not exist, its kind unnamed").isEqualTo(absent);
            assertThat(refusal(() -> layouts(with).put("vault-card", "trade", body, INSIDER))).as("the entitled caller is told its kind").contains("lays out pos");
            assertThat(layouts(with).all(OUTSIDER)).as("the list: as with the Sutra gone").isEqualTo(layouts(without).all(OUTSIDER));
            String oneAbsent = refusal(() -> layouts(without).get("vault-card", "pos", OUTSIDER));
            assertThat(refusal(() -> layouts(with).get("vault-card", "pos", OUTSIDER))).as("one: as with the Sutra gone").isEqualTo(oneAbsent);
            assertThat(layouts(with).get("vault-card", "pos", INSIDER).toString()).as("the entitled caller has it").contains("vault-card");
        }
    }
}

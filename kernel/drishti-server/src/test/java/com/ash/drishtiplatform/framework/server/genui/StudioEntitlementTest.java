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
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.server.api.RachanaController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Studio and authoring routes answer as the caller may use Rachana: a module they are not entitled to is a module that is not installed,
 * and a fragment of a pack they may not see is not there. For each route the answer about a hidden name is the answer about a name that does
 * not exist, and the entitled caller still has it.
 */
@Tag("kernel")
class StudioEntitlementTest {

    static final String MODULE = "vaultmod";
    static final String KIND = MODULE + ".vaultpanel";
    static final String DATA_KIND = "vaultrecord";
    static final String FUNCTION = "vaultsecretfn";
    static final Principal OUTSIDER = new Principal("outsider", List.of());
    static final Principal INSIDER = new Principal("insider", List.of());

    @TempDir Path dir;

    static final GenUiVisibility.Access ACCESS = new GenUiVisibility.Access() {
        @Override
        public boolean moduleOn(String module) {
            return true;
        }

        @Override
        public boolean moduleAllowed(Principal who, String module) {
            return !module.equals(MODULE) || who.user().equals(INSIDER.user());
        }

        @Override
        public String moduleOfPack(String pack) {
            return pack.equals("vaultpack") ? MODULE : null;
        }

        @Override
        public boolean packVisible(Principal who, String pack) {
            return true;
        }
    };
    static final com.ash.drishtiplatform.framework.server.rachana.RachanaVisibility VISIBILITY = new com.ash.drishtiplatform.framework.server.rachana.RachanaVisibility(ACCESS);

    @AfterEach
    void reset() {
        DrishtiRachana.blocks().kit(null);
        DrishtiRachana.blocks().load(List.of());
        DrishtiRachana.reset();                                              // no module function remembered as off: each test starts clean
    }

    static Runnable startModule() {
        Runnable kinds = DrishtiRachana.addHostKinds(MODULE, List.of(Map.of("kind", KIND, "label", "Vault", "alt", "A vault", "options", Map.of("report", Map.of("type", "text")))));
        Runnable fns = DrishtiRachana.addFunctions(MODULE, new com.ash.drishtiplatform.rachana.el.FunctionProvider() {
            @Override
            public String source() {
                return "module " + MODULE;
            }

            @Override
            public List<Provided> functions() {
                return List.of(new Provided(FUNCTION, 2, 2, "a, b", "scalar", "a module's function", "", (args, ctx) -> 1));
            }
        });
        return () -> {
            fns.run();
            kinds.run();
        };
    }

    /** A pack folder {@code <pack>-folder} with one card {@code <card>}: the kit's key figure renamed. */
    Path pack(String pack, String card) throws Exception {
        Path lib = Files.createDirectories(dir.resolve(pack + "-folder").resolve("sutras").resolve("common"));
        Files.writeString(lib.resolve("..").resolve("..").resolve("pack.yaml"), "name: " + pack + "\ntitle: " + pack + "\n");
        String keyFigure = Files.readString(Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.repo(), "config", "ui-kit", "fragments", "key-figure.v1.fragment.yaml"));
        Files.writeString(lib.resolve(card + ".v1.fragment.yaml"), keyFigure.replace("key-figure", card));
        return dir.resolve(pack + "-folder").resolve("sutras");
    }

    static String refusal(Runnable r) {
        Throwable t = catchThrowable(r::run);
        return t == null ? "ok" : t.getClass().getSimpleName() + ": " + t.getMessage();
    }

    // ---- /api/v1/rachana ------------------------------------------------------------------------------------------------------------

    static RachanaController rachanaController() {
        com.ash.drishtiplatform.framework.rachana.SutraRegistry sutras = mock(com.ash.drishtiplatform.framework.rachana.SutraRegistry.class);
        when(sutras.relative(anyString())).thenAnswer(i -> i.getArgument(0));
        com.ash.drishtiplatform.framework.server.security.Entitlements entitlements = mock(com.ash.drishtiplatform.framework.server.security.Entitlements.class);
        when(entitlements.mayOpenKind(any(), anyString())).thenAnswer(i -> !DATA_KIND.equals(i.getArgument(1)) || ((Principal) i.getArgument(0)).user().equals(INSIDER.user()));
        RachanaController c = new RachanaController(com.ash.drishtiplatform.rachana.format.Formats.load(null), mock(com.ash.drishtiplatform.framework.packs.PackRegistry.class),
                sutras, VISIBILITY, entitlements);
        return c;
    }

    @Test
    void theBlockListAndABlockOfAPackTheCallerMayNotSeeAreThoseOfAPackThatIsNotLoaded() throws Exception {
        RachanaController c = rachanaController();
        Path open = pack("openpack", "opencard");
        Path vault = pack("vaultpack", "vaultcard");
        assertThat(DrishtiRachana.blocks().load(List.of(open))).isEmpty();
        Object absentList = c.blocks(OUTSIDER);
        String absentOne = refusal(() -> c.block(OUTSIDER, "vaultpack/vaultcard", 1));
        String absentShort = refusal(() -> c.block(OUTSIDER, "vaultcard", 1));
        assertThat(absentOne).startsWith("DrishtiException");
        assertThat(DrishtiRachana.blocks().load(List.of(open, vault))).isEmpty();
        assertThat(c.blocks(OUTSIDER)).as("the list: as with the pack not loaded").isEqualTo(absentList);
        assertThat(c.blocks(OUTSIDER).toString()).doesNotContain("vaultcard").doesNotContain("vaultpack").contains("opencard");
        assertThat(refusal(() -> c.block(OUTSIDER, "vaultpack/vaultcard", 1))).as("one block: not found, as a block that does not exist").isEqualTo(absentOne);
        assertThat(refusal(() -> c.block(OUTSIDER, "vaultcard", 1))).as("by its short name too").isEqualTo(absentShort);
        assertThat(c.blocks(INSIDER).toString()).as("the entitled caller sees it").contains("vaultpack/vaultcard");
        assertThat(c.block(INSIDER, "vaultpack/vaultcard", 1)).containsKey("text");
    }

    @Test
    void theSchemaHasNoKindOfAModuleTheCallerIsNotEntitledTo() {
        RachanaController c = rachanaController();
        DrishtiRachana.servedKinds(() -> List.of("pos"));
        Map<String, Object> absent = c.schema(OUTSIDER);
        DrishtiRachana.servedKinds(() -> List.of("pos", DATA_KIND));
        Runnable stop = startModule();
        try {
            Map<String, Object> outsider = c.schema(OUTSIDER);
            assertThat(outsider).as("as with the module not installed").isEqualTo(absent);
            assertThat(outsider.toString()).doesNotContain(KIND).doesNotContain(DATA_KIND).doesNotContain(FUNCTION).contains("pos");
            assertThat(c.schema(INSIDER).toString()).as("the entitled caller has the kind (panel kinds are in no schema)").contains(DATA_KIND);
        } finally {
            stop.run();
        }
    }

    // ---- /api/v1/builder ------------------------------------------------------------------------------------------------------------

    static final String SUTRA = "rachana: 1.9\nsutra: probe\nversion: 1\nmatch: { kind: pos }\npanels:\n  - { id: m, kind: metric, title: M, value: \"1\" }\n";

    static com.ash.drishtiplatform.framework.server.api.BuilderController builderController() {
        com.ash.drishtiplatform.framework.engine.shape.ShapeService shapes = mock(com.ash.drishtiplatform.framework.engine.shape.ShapeService.class);
        when(shapes.limits()).thenReturn(com.ash.drishtiplatform.framework.engine.shape.BuilderProperties.defaults());
        com.ash.drishtiplatform.framework.rachana.SutraRegistry sutras = mock(com.ash.drishtiplatform.framework.rachana.SutraRegistry.class,
                org.mockito.Mockito.withSettings().defaultAnswer(org.mockito.Mockito.CALLS_REAL_METHODS));      // check(yaml, as) reads no field
        return new com.ash.drishtiplatform.framework.server.api.BuilderController(shapes, mock(com.ash.drishtiplatform.framework.server.security.Entitlements.class),
                mock(com.ash.drishtiplatform.framework.engine.design.AutoDesigner.class), mock(com.ash.drishtiplatform.framework.engine.ViewPipeline.class), sutras,
                mock(com.ash.drishtiplatform.framework.common.JsonCodec.class), mock(com.ash.drishtiplatform.framework.server.api.SampleCheckService.class), VISIBILITY);
    }

    static org.springframework.mock.web.MockHttpServletRequest body(String json) {
        var r = new org.springframework.mock.web.MockHttpServletRequest("POST", "/");
        r.setContentType("application/json");
        r.setContent(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return r;
    }

    static String json(Object o) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void anEditOfASutraWithAPanelKindOfAModuleTheCallerIsNotEntitledToAnswersAsForAnUnknownKind() throws Exception {
        var c = builderController();
        String text = SUTRA + "  - { id: k, kind: " + KIND + ", report: r, alt: A vault }\n";
        String op = json(Map.of("yaml", text, "ops", List.of(Map.of("op", "setOption", "panel", "m", "option", "title", "value", "N"))));
        Map<String, Object> absent = c.edit(body(op), OUTSIDER);
        Runnable stop = startModule();
        try {
            Map<String, Object> outsider = c.edit(body(op), OUTSIDER);
            assertThat(outsider).as("as with the module not installed").isEqualTo(absent);
            assertThat(String.valueOf(outsider.get("problems"))).contains("unknown panel kind");
            assertThat(String.valueOf(c.edit(body(op), INSIDER).get("problems"))).as("the entitled caller's kind is known").doesNotContain("unknown panel kind");
        } finally {
            stop.run();
        }
    }

    @Test
    void aCheckUsingAFunctionOfAModuleTheCallerIsNotEntitledToAnswersAsAnUnknownFunction() {
        var c = builderController();
        String text = SUTRA.replace("value: \"1\"", "value: \"" + FUNCTION + "(1)\"");
        String req = json(Map.of("yaml", text, "samples", List.of(Map.of("name", "a.json", "document", Map.of("x", 1)))));
        String absent = refusal(() -> call(() -> c.check(body(req), OUTSIDER)));
        assertThat(absent).contains("unknown function '" + FUNCTION + "'");
        Runnable stop = startModule();
        try {
            assertThat(refusal(() -> call(() -> c.check(body(req), OUTSIDER)))).as("as with the module not installed").isEqualTo(absent);
            assertThat(refusal(() -> call(() -> c.check(body(req), INSIDER)))).as("the entitled caller's check reads it").doesNotContain("unknown function");
        } finally {
            stop.run();
        }
    }

    interface Call {
        Object run() throws Exception;
    }

    static void call(Call c) {
        try {
            c.run();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- /api/v1/builder/designs ------------------------------------------------------------------------------------------------------

    static final String DS = "com.ash.drishtiplatform.framework.identity.design.";

    static com.ash.drishtiplatform.framework.identity.design.DesignService designs(com.ash.drishtiplatform.framework.identity.design.StoredDesign d) {
        var designs = mock(com.ash.drishtiplatform.framework.identity.design.DesignService.class);
        when(designs.get(anyString(), anyString())).thenReturn(d);
        var limits = mock(com.ash.drishtiplatform.framework.identity.design.DesignProperties.class);
        when(limits.maxOps()).thenReturn(1000);
        when(designs.limits()).thenReturn(limits);
        when(designs.applyOps(anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt(), any())).thenAnswer(i -> {
            java.util.function.Function<String, com.ash.drishtiplatform.framework.identity.design.DesignService.Applied> f = i.getArgument(3);
            var out = d.copy();
            out.sutra = f.apply(d.sutra).yaml();
            return out;
        });
        when(designs.rebase(anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt(), anyString(), anyString(), anyString(), any())).thenReturn(d);
        return designs;
    }

    static com.ash.drishtiplatform.framework.identity.design.StoredDesign design(String sutra) {
        var d = new com.ash.drishtiplatform.framework.identity.design.StoredDesign();
        d.id = "d1";
        d.owner = "outsider";
        d.sutra = sutra;
        return d;
    }

    static com.ash.drishtiplatform.framework.server.api.DesignController designController(com.ash.drishtiplatform.framework.identity.design.DesignService designs,
            com.ash.drishtiplatform.framework.rachana.SutraRegistry sutras) {
        com.ash.drishtiplatform.framework.engine.shape.ShapeService shapes = mock(com.ash.drishtiplatform.framework.engine.shape.ShapeService.class);
        when(shapes.limits()).thenReturn(com.ash.drishtiplatform.framework.engine.shape.BuilderProperties.defaults());
        return new com.ash.drishtiplatform.framework.server.api.DesignController(designs, shapes, mock(com.ash.drishtiplatform.framework.engine.design.AutoDesigner.class),
                mock(com.ash.drishtiplatform.framework.server.api.BuilderController.class), mock(com.ash.drishtiplatform.framework.engine.ViewPipeline.class), sutras,
                mock(com.ash.drishtiplatform.framework.engine.source.SourceRouter.class), mock(com.ash.drishtiplatform.framework.server.security.Entitlements.class),
                mock(com.ash.drishtiplatform.framework.common.JsonCodec.class), mock(com.ash.drishtiplatform.framework.server.api.SampleCheckService.class),
                mock(com.ash.drishtiplatform.framework.server.design.DesignRebase.class), mock(com.ash.drishtiplatform.framework.server.design.PackSamplePicker.class), VISIBILITY);
    }

    static com.ash.drishtiplatform.framework.rachana.SutraRegistry relativeSutras() {
        var sutras = mock(com.ash.drishtiplatform.framework.rachana.SutraRegistry.class);
        when(sutras.relative(anyString())).thenAnswer(i -> i.getArgument(0));
        return sutras;
    }

    @Test
    void aDesignsBlocksShowNothingOfAFragmentOfAPackTheCallerMayNotSee() throws Exception {
        var d = design(SUTRA + "  - { use: vaultpack/vaultcard@1, with: { value: \"1\" } }\n");
        var c = designController(designs(d), relativeSutras());
        Path vault = pack("vaultpack", "vaultcard");
        String absent = c.blocks("d1", OUTSIDER).toString();
        assertThat(DrishtiRachana.blocks().load(List.of(vault))).isEmpty();
        assertThat(c.blocks("d1", OUTSIDER).toString()).as("as with the pack not loaded").isEqualTo(absent).doesNotContain("vaultcard.v1");
        assertThat(c.blocks("d1", INSIDER).toString()).as("the entitled caller sees it").contains("vaultcard.v1");
    }

    @Test
    void aDesignsOpsAnswerAsForAnUnknownKindOfAModuleTheCallerIsNotEntitledTo() throws Exception {
        var d = design(SUTRA + "  - { id: k, kind: " + KIND + ", report: r, alt: A vault }\n");
        var c = designController(designs(d), relativeSutras());
        String op = json(Map.of("baseRev", 0, "ops", List.of(Map.of("op", "setOption", "panel", "m", "option", "title", "value", "N"))));
        String absent = c.ops("d1", body(op), OUTSIDER).toString();
        Runnable stop = startModule();
        try {
            String outsider = c.ops("d1", body(op), OUTSIDER).toString();
            assertThat(outsider).as("as with the module not installed").isEqualTo(absent).contains("unknown panel kind");
            assertThat(c.ops("d1", body(op), INSIDER).toString()).as("the entitled caller's kind is known").doesNotContain("unknown panel kind");
        } finally {
            stop.run();
        }
    }

    @Test
    void aRebaseAnswersAsForAnUnknownKindOfAModuleTheCallerIsNotEntitledTo() {
        var d = design(SUTRA);
        d.base = "probe@1";
        d.ops = List.of(new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(Map.of("ops", List.of(Map.of("op", "setOption", "panel", "m", "option", "title", "value", "N")))));
        d.opsAt = 1;
        var sutras = relativeSutras();
        com.ash.drishtiplatform.rachana.model.Sutra latest = mock(com.ash.drishtiplatform.rachana.model.Sutra.class);
        when(latest.version()).thenReturn(2);
        when(sutras.latest("probe")).thenReturn(java.util.Optional.of(latest));
        when(sutras.source("probe", 2)).thenReturn(java.util.Optional.of(SUTRA + "  - { id: k, kind: " + KIND + ", report: r, alt: A vault }\n"));
        var rebase = new com.ash.drishtiplatform.framework.server.design.DesignRebase(designs(d), sutras, VISIBILITY);
        String absent = String.valueOf(rebase.rebase(OUTSIDER, "d1", 0).problems());
        Runnable stop = startModule();
        try {
            String outsider = String.valueOf(rebase.rebase(OUTSIDER, "d1", 0).problems());
            assertThat(outsider).as("as with the module not installed").isEqualTo(absent).contains("unknown panel kind");
            assertThat(String.valueOf(rebase.rebase(INSIDER, "d1", 0).problems())).as("the entitled caller's kind is known").doesNotContain("unknown panel kind");
        } finally {
            stop.run();
        }
    }

    // ---- /api/v1/me/layouts and /api/v1/pivot/promote: a stored Sutra rewritten for the caller ---------------------------------------

    static final String TABLE_SUTRA = "rachana: 1.9\nsutra: probe\nversion: 1\nmatch: { kind: pos }\npanels:\n"
            + "  - id: t\n    kind: table\n    rows: $.rows\n    pivot: { rows: [product], values: [{ field: mtm, agg: sum }] }\n"
            + "    columns:\n      - { label: Product, bind: \"@.product\" }\n      - { label: MTM, bind: \"@.mtm\" }\n"
            + "  - { id: m, kind: metric, title: M, value: \"1\" }\n";
    static final String WITH_HIDDEN = TABLE_SUTRA + "  - { id: k, kind: " + KIND + ", report: r, alt: A vault }\n";

    /** The registry of one stored Sutra: read as everyone reads it, its text with a panel of the hidden module's kind. */
    static com.ash.drishtiplatform.framework.rachana.SutraRegistry storedSutra() {
        var sutras = relativeSutras();
        var s = DrishtiRachana.parser().parse(TABLE_SUTRA, "probe.v1.sutra.yaml", "studio");
        when(sutras.latest("probe")).thenReturn(java.util.Optional.of(s));
        when(sutras.source("probe", 1)).thenReturn(java.util.Optional.of(WITH_HIDDEN));
        return sutras;
    }

    static com.ash.drishtiplatform.framework.server.security.Entitlements author() {
        var e = mock(com.ash.drishtiplatform.framework.server.security.Entitlements.class);
        when(e.mayAuthor(any())).thenReturn(true);
        when(e.mayLayout(any())).thenReturn(true);
        when(e.mayKindModule(any(), anyString())).thenReturn(true);       // the Sutra's kind is everyone's: only its panels are of the module
        return e;
    }

    static com.ash.drishtiplatform.framework.rachana.RachanaProperties studioSave() {
        var r = mock(com.ash.drishtiplatform.framework.rachana.RachanaProperties.class);
        when(r.studioSave()).thenReturn(true);
        return r;
    }

    @Test
    void aLayoutPromotionAnswersAsForAnUnknownKindOfAModuleTheCallerIsNotEntitledTo() {
        var store = mock(com.ash.drishtiplatform.framework.identity.PreferenceStore.class);
        when(store.get(anyString(), anyString(), anyString())).thenReturn(java.util.Optional.of(new com.fasterxml.jackson.databind.ObjectMapper()
                .valueToTree(Map.of("sutra", "probe", "kind", "pos", "panels", List.of(Map.of("id", "m"), Map.of("id", "t"))))));
        var c = new com.ash.drishtiplatform.framework.server.layout.LayoutController(new com.ash.drishtiplatform.framework.server.layout.LayoutProperties(true),
                author(), store, storedSutra(), mock(com.ash.drishtiplatform.framework.server.governance.SutraGovernance.class), studioSave(), VISIBILITY);
        String absent = refusal(() -> c.promotion("probe", "pos", false, OUTSIDER));
        assertThat(absent).contains("unknown panel kind");
        Runnable stop = startModule();
        try {
            assertThat(refusal(() -> c.promotion("probe", "pos", false, OUTSIDER))).as("as with the module not installed").isEqualTo(absent);
            assertThat(refusal(() -> c.promotion("probe", "pos", false, INSIDER))).as("the entitled caller's kind is known").doesNotContain("unknown panel kind");
        } finally {
            stop.run();
        }
    }

    @Test
    void aPivotPromotionAnswersAsForAnUnknownKindOfAModuleTheCallerIsNotEntitledTo() {
        var c = new com.ash.drishtiplatform.framework.server.pivot.PivotPromoteController(author(), storedSutra(),
                mock(com.ash.drishtiplatform.framework.server.governance.SutraGovernance.class), studioSave(), VISIBILITY);
        Map<String, Object> req = Map.of("sutra", "probe", "preview", true,
                "view", Map.of("source", "panel/pos/t/x", "rows", List.of("product"), "values", List.of(Map.of("measure", "sum(mtm)", "as", "mtm"))));
        String absent = refusal(() -> call(() -> c.promote(req, OUTSIDER)));
        assertThat(absent).contains("unknown panel kind");
        Runnable stop = startModule();
        try {
            assertThat(refusal(() -> call(() -> c.promote(req, OUTSIDER)))).as("as with the module not installed").isEqualTo(absent);
            assertThat(refusal(() -> call(() -> c.promote(req, INSIDER)))).as("the entitled caller's kind is known").doesNotContain("unknown panel kind");
        } finally {
            stop.run();
        }
    }

    // ---- the other design services -----------------------------------------------------------------------------------------------------

    static final String FN_SUTRA = SUTRA.replace("value: \"1\"", "value: \"" + FUNCTION + "(1, 2)\"");
    static final String KIND_SUTRA = SUTRA.replace("match: { kind: pos }", "match: { kind: vaultrec }") + "  - { id: k, kind: " + KIND + ", report: r, alt: A vault }\n";

    static com.ash.drishtiplatform.framework.rachana.SutraRegistry checkingSutras() {
        return mock(com.ash.drishtiplatform.framework.rachana.SutraRegistry.class,
                org.mockito.Mockito.withSettings().defaultAnswer(org.mockito.Mockito.CALLS_REAL_METHODS));      // check(yaml, as) reads no field
    }

    @Test
    void aDesignsFormKindIsReadAsTheCallerMayUseRachana() {
        var d = design(KIND_SUTRA);
        d.kind = "sample";
        var forms = new com.ash.drishtiplatform.framework.server.design.DesignFormService(designs(d), checkingSutras(), null, null, null, null, VISIBILITY);
        String absent = refusal(() -> forms.kindOf(OUTSIDER, d));
        assertThat(absent).as("the kind panel is unknown").contains("unknown panel kind");
        Runnable stop = startModule();
        try {
            assertThat(refusal(() -> forms.kindOf(OUTSIDER, d))).as("as with the module not installed").isEqualTo(absent);
            assertThat(forms.kindOf(INSIDER, d)).as("the entitled caller's Sutra reads").isEqualTo("vaultrec");
        } finally {
            stop.run();
        }
    }

    @Test
    void anImportedSutraIsCheckedAsTheCallerMayUseRachana() throws Exception {
        var d = design("");
        var designs = designs(d);
        when(designs.create(anyString(), anyString(), any(), any(), anyString(), any())).thenReturn(d);
        var fragment = new com.ash.drishtiplatform.framework.server.design.PackFragment(designs, checkingSutras(), VISIBILITY);
        var bytes = new java.io.ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(bytes)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("vault/sutras/probe.v1.sutra.yaml"));
            zip.write(FN_SUTRA.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        String absent = String.valueOf(fragment.importZip(OUTSIDER, bytes.toByteArray(), 1 << 20).skipped());
        assertThat(absent).contains("unknown function '" + FUNCTION + "'");
        Runnable stop = startModule();
        try {
            String outsider = String.valueOf(fragment.importZip(OUTSIDER, bytes.toByteArray(), 1 << 20).skipped());
            assertThat(outsider).as("as with the module not installed").isEqualTo(absent).doesNotContain(MODULE);
            assertThat(String.valueOf(fragment.importZip(INSIDER, bytes.toByteArray(), 1 << 20).skipped())).as("the entitled caller's Sutra checks").doesNotContain(FUNCTION);
        } finally {
            stop.run();
        }
    }

    @Test
    void aDesignsAboutAndItsProposalNumberingCheckAsTheCallerMayUseRachana() throws Exception {
        var d = design(FN_SUTRA);
        var about = new com.ash.drishtiplatform.framework.server.design.DesignAboutService(designs(d), checkingSutras(), null, null, null,
                mock(com.ash.drishtiplatform.framework.rachana.about.AboutCatalog.class), mock(com.ash.drishtiplatform.framework.rachana.LiveCompiler.class),
                null, VISIBILITY);
        String absent = refusal(() -> about.answer(OUTSIDER, "d1", "", null));
        assertThat(absent).contains("unknown function '" + FUNCTION + "'");
        var ship = new com.ash.drishtiplatform.framework.server.design.DesignShip(designs(d), null, null, checkingSutras(), null, null, null, null, null, VISIBILITY);
        var numbered = com.ash.drishtiplatform.framework.server.design.DesignShip.class.getDeclaredMethod("numbered", Principal.class,
                com.ash.drishtiplatform.framework.identity.design.StoredDesign.class);
        numbered.setAccessible(true);
        String absentShip = refusal(() -> call(() -> invoke(numbered, ship, OUTSIDER, d)));
        assertThat(absentShip).contains("unknown function '" + FUNCTION + "'");
        Runnable stop = startModule();
        try {
            assertThat(refusal(() -> about.answer(OUTSIDER, "d1", "", null))).as("about: as with the module not installed").isEqualTo(absent);
            assertThat(refusal(() -> about.answer(INSIDER, "d1", "", null))).doesNotContain("unknown function");
            assertThat(refusal(() -> call(() -> invoke(numbered, ship, OUTSIDER, d)))).as("numbering: as with the module not installed").isEqualTo(absentShip);
            assertThat(refusal(() -> call(() -> invoke(numbered, ship, INSIDER, d)))).doesNotContain("unknown function");
        } finally {
            stop.run();
        }
    }

    static Object invoke(java.lang.reflect.Method m, Object on, Object... args) throws Exception {
        try {
            return m.invoke(on, args);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.getCause() instanceof Exception x ? x : new IllegalStateException(e.getCause());
        }
    }

    @Test
    void aBoundFileIsSavedOnlyAfterTheCallersCheck() throws Exception {
        var d = design(FN_SUTRA);
        d.boundFile = "probe.v1.sutra.yaml";
        var entitlements = mock(com.ash.drishtiplatform.framework.server.security.Entitlements.class);
        when(entitlements.mayAuthor(any())).thenReturn(true);
        when(entitlements.isAdmin(any())).thenReturn(true);
        var binding = new com.ash.drishtiplatform.framework.server.design.DesignBinding(designs(d), checkingSutras(), studioSave(), entitlements, true,
                dir.resolve("dev").toString(), VISIBILITY);
        String absent = refusal(() -> binding.saveFile(OUTSIDER, "d1"));
        assertThat(absent).contains("unknown function '" + FUNCTION + "'");
        Runnable stop = startModule();
        try {
            assertThat(refusal(() -> binding.saveFile(OUTSIDER, "d1"))).as("as with the module not installed").isEqualTo(absent);
            assertThat(refusal(() -> binding.saveFile(INSIDER, "d1"))).doesNotContain("unknown function");
        } finally {
            stop.run();
        }
    }

    // ---- wiring: the rule without GenUI ------------------------------------------------------------------------------------------------

    @Test
    void aContextWithTheRachanaHostButNoGenUiStartsAndIsClosedByDefault() {
        try (var ctx = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            var registry = mock(com.ash.drishtiplatform.framework.registry.AccessRegistry.class);      // answers no: nobody is entitled to any module
            when(registry.moduleOfPack(anyString())).thenReturn(java.util.Optional.of(MODULE));
            var libraries = mock(com.ash.drishtiplatform.framework.rachana.LibraryProperties.class);
            when(libraries.bundledNames()).thenReturn(List.of());
            ctx.registerBean(com.ash.drishtiplatform.framework.registry.AccessRegistry.class, () -> registry);
            ctx.registerBean(com.ash.drishtiplatform.framework.server.security.PackAccess.class, () -> mock(com.ash.drishtiplatform.framework.server.security.PackAccess.class));
            ctx.registerBean(com.ash.drishtiplatform.framework.server.security.Entitlements.class, () -> mock(com.ash.drishtiplatform.framework.server.security.Entitlements.class));
            ctx.registerBean(com.ash.drishtiplatform.framework.rachana.LibraryProperties.class, () -> libraries);
            ctx.registerBean(com.ash.drishtiplatform.framework.identity.design.DesignService.class, () -> mock(com.ash.drishtiplatform.framework.identity.design.DesignService.class));
            ctx.registerBean(com.ash.drishtiplatform.framework.rachana.SutraRegistry.class, () -> checkingSutras());
            ctx.register(com.ash.drishtiplatform.framework.server.rachana.RachanaVisibilityConfiguration.class,
                    com.ash.drishtiplatform.framework.server.design.DesignRebase.class, com.ash.drishtiplatform.framework.server.design.PackFragment.class);
            ctx.refresh();
            var rules = ctx.getBean(com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller.class);
            assertThat(ctx.getBeansOfType(GenUiVisibility.class)).as("no GenUI").isEmpty();
            assertThat(ctx.getBean(com.ash.drishtiplatform.framework.server.design.DesignRebase.class)).isNotNull();
            assertThat(rules.seesPack(INSIDER, "vaultpack")).as("closed: a module's pack is nobody's until the registry says so").isFalse();
            assertThat(rules.entitledTo(INSIDER, MODULE)).isFalse();
            Runnable stop = startModule();
            try {
                assertThat(rules.rachana(INSIDER)).as("a started module nobody is entitled to is not installed for them").isNotSameAs(DrishtiRachana.current());
            } finally {
                stop.run();
            }
        }
    }

    // ---- the person's own Sutra and expressions on other routes --------------------------------------------------------------------------

    /** A package-private setter, as Spring calls it. */
    static void inject(Object on, String name, Object value) {
        try {
            for (java.lang.reflect.Method m : on.getClass().getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == 1) {
                    m.setAccessible(true);
                    m.invoke(on, value);
                    return;
                }
            }
            throw new IllegalStateException("no " + name + " on " + on.getClass());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The outsider's answer is the answer with the module absent, and the entitled caller's is past it. */
    static void asCaller(java.util.function.Function<Principal, String> answer) {
        String absent = answer.apply(OUTSIDER);
        assertThat(absent).contains("unknown function '" + FUNCTION + "'");
        Runnable stop = startModule();
        try {
            assertThat(answer.apply(OUTSIDER)).as("as with the module not installed").isEqualTo(absent);
            assertThat(answer.apply(INSIDER)).as("the entitled caller's is past the check").doesNotContain("unknown function '" + FUNCTION + "'");
        } finally {
            stop.run();
        }
    }

    static final String FN_POS = FN_SUTRA;               // match kind pos, a metric calling the module's function
    static final String FN_EXPR = FUNCTION + "($.a, 1)";

    @Test
    void aPageDrawnWithThePersonsOwnDesignReadsItAsTheyMayUseRachana() {
        var designs = designs(design(FN_POS));
        asCaller(who -> {
            var request = new org.springframework.mock.web.MockHttpServletRequest();
            request.setParameter("design", "d1");
            return refusal(() -> com.ash.drishtiplatform.framework.server.api.ViewEventController.chosen(checkingSutras(), designs, VISIBILITY, who, "pos", request));
        });
    }

    @Test
    void aDraftFormFromThePersonsOwnDesignReadsItAsTheyMayUseRachana() throws Exception {
        var drafts = new com.ash.drishtiplatform.framework.server.api.DraftsController(null, checkingSutras(),
                mock(com.ash.drishtiplatform.framework.server.security.Entitlements.class), null, null);
        inject(drafts, "designs", designs(design(FN_POS)));
        inject(drafts, "asCaller", VISIBILITY);
        var form = drafts.getClass().getDeclaredMethod("form", Principal.class, String.class, String.class, String.class);
        form.setAccessible(true);
        asCaller(who -> refusal(() -> call(() -> invoke(form, drafts, who, "d1", "", "m"))));
    }

    @Test
    void aFormCheckOnThePersonsOwnDesignReadsItAsTheyMayUseRachana() {
        var forms = new com.ash.drishtiplatform.framework.server.edit.FormCheckController(checkingSutras(),
                mock(com.ash.drishtiplatform.framework.server.security.Entitlements.class), mock(com.ash.drishtiplatform.framework.engine.time.BusinessDates.class));
        inject(forms, "designs", designs(design(FN_POS)));
        inject(forms, "asCaller", VISIBILITY);
        com.fasterxml.jackson.databind.JsonNode body;
        try {
            body = new com.fasterxml.jackson.databind.ObjectMapper().readTree("{\"sutra\": \"probe\", \"panel\": \"m\", \"values\": {}, \"design\": \"d1\"}");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        asCaller(who -> refusal(() -> forms.check(body, who)));
    }

    @Test
    void aProposalIsCheckedAsItsAuthorMayUseRachana() {
        var sutras = checkingSutras();
        org.mockito.Mockito.doReturn(java.util.Optional.of(FN_POS)).when(sutras).source(anyString(), org.mockito.ArgumentMatchers.anyInt());
        var entitlements = mock(com.ash.drishtiplatform.framework.server.security.Entitlements.class);
        when(entitlements.mayAuthor(any())).thenReturn(true);
        var governance = new com.ash.drishtiplatform.framework.server.governance.SutraGovernance(null, sutras, entitlements, null, null, null);
        inject(governance, "asCaller", VISIBILITY);
        asCaller(who -> refusal(() -> governance.propose(FN_POS, "", who)));
    }

    @Test
    void aHistoryPathIsCompiledAsThePersonMayUseRachana() {
        var entitlements = mock(com.ash.drishtiplatform.framework.server.security.Entitlements.class);
        var reads = new com.ash.drishtiplatform.framework.server.api.RecordReads(null, mock(com.ash.drishtiplatform.framework.engine.time.BusinessDates.class), entitlements,
                com.ash.drishtiplatform.framework.rachana.LiveCompiler.current(), null, null, null);
        inject(reads, "asCaller", VISIBILITY);
        asCaller(who -> refusal(() -> reads.series("pos", "p1", "$.a + " + FUNCTION + "(1, 2)", 5, null, null, who)));
    }

    @Test
    void anAlertFieldIsCompiledAsItsOwnerMayUseRachana() {
        var fields = new com.ash.drishtiplatform.framework.server.alerts.FieldValueReader(null, com.ash.drishtiplatform.framework.rachana.LiveCompiler.current(), null, null, VISIBILITY);
        asCaller(who -> refusal(() -> call(() -> {
            fields.check(FN_EXPR, who);
            return null;
        })));
        var closed = new com.ash.drishtiplatform.framework.server.alerts.FieldValueReader(null, com.ash.drishtiplatform.framework.rachana.LiveCompiler.current(), null, null, null);
        Runnable stop = startModule();
        try {
            assertThat(refusal(() -> call(() -> {
                closed.check(FN_EXPR, INSIDER);
                return null;
            }))).as("no rule wired: nobody's modules").contains("unknown function '" + FUNCTION + "'");
        } finally {
            stop.run();
        }
    }

    @Test
    void aPivotPathKnowsNoModulesFunctionForAnyone() {
        String absent = refusal(() -> com.ash.drishtiplatform.framework.server.analytics.host.pivot.DocPath.parse(FN_EXPR));
        assertThat(absent).contains("unknown function '" + FUNCTION + "'");
        Runnable stop = startModule();
        try {
            assertThat(refusal(() -> com.ash.drishtiplatform.framework.server.analytics.host.pivot.DocPath.parse(FN_EXPR))).isEqualTo(absent);
        } finally {
            stop.run();
        }
    }

    @Test
    void aDesignsAboutTextIsCompiledAsThePersonMayUseRachana() {
        var d = design("");
        d.kind = "pos";
        var catalog = mock(com.ash.drishtiplatform.framework.rachana.about.AboutCatalog.class);
        when(catalog.maxText()).thenReturn(100_000);
        when(catalog.forKind(anyString())).thenReturn(java.util.Optional.empty());
        var about = new com.ash.drishtiplatform.framework.server.design.DesignAboutService(designs(d), checkingSutras(), null, null, null, catalog,
                com.ash.drishtiplatform.framework.rachana.LiveCompiler.current(), null, VISIBILITY);
        String text = "about: 1\nkinds:\n  pos:\n    title: A position\n    about: \"${" + FN_EXPR + "}\"\n";
        asCaller(who -> about.answer(who, "d1", text, null).path("problems").toString());
    }
}

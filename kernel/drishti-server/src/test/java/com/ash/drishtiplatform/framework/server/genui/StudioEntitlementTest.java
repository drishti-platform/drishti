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
    static final GenUiVisibility VISIBILITY = new GenUiVisibility(ACCESS);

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
}

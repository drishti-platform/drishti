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
        DrishtiRachana.servedKinds(null);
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
}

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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.rachana.LiveCompiler;
import com.ash.drishtiplatform.rachana.el.FunctionProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A check made for a caller who is not entitled to a module answers as if the module were not installed: its functions are unknown, its panel
 * kinds are missing from every list of kinds, and a fragment of its pack is "not in the catalogue" with nothing of the fragment's shape. The
 * answer with the module started and with it absent is the same, so a check is no oracle of what runs on the server.
 */
@Tag("kernel")
class GenUiEntitlementTest {

    private static final String MODULE = "vaultmod";
    private static final String FUNCTION = "vaultsecretfn";
    private static final String KIND = MODULE + ".vaultpanel";
    private static final Principal OUTSIDER = new Principal("outsider", List.of());
    private static final Principal INSIDER = new Principal("insider", List.of());

    @TempDir Path dir;

    private static final GenUiVisibility.Access ACCESS = new GenUiVisibility.Access() {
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

    private static GenUiCheck check() {
        List<GenUiData.Col> cols = List.of(new GenUiData.Col("CLASS", "text", null, null, false, null), new GenUiData.Col("QTY", "number", null, null, false, null));
        List<GenUiData.Table> tables = List.of(new GenUiData.Table("pos_t", "Positions", "", null, false, true, "pos", false, cols));
        GenUiCatalogue catalogue = new GenUiCatalogue(GenUiSource.live(ACCESS::moduleOfPack));
        return new GenUiCheck(who -> tables, catalogue, new GenUiVisibility(ACCESS), LiveCompiler.current(), 100);
    }

    @AfterEach
    void reset() {
        DrishtiRachana.blocks().kit(null);
        DrishtiRachana.blocks().load(List.of());
    }

    private static Runnable startFunction() {
        return DrishtiRachana.addFunctions(MODULE, new FunctionProvider() {
            @Override
            public String source() {
                return "module " + MODULE;
            }

            @Override
            public List<Provided> functions() {
                return List.of(new Provided(FUNCTION, 2, 2, "a, b", "scalar", "a module's function", "", (args, ctx) -> 1));
            }
        });
    }

    private static Runnable startKind() {
        return DrishtiRachana.addHostKinds(MODULE, List.of(Map.of("kind", KIND, "label", "Vault", "alt", "A vault", "options", Map.of("report", Map.of("type", "text")))));
    }

    private static String board(String title, String panels) {
        return "rachana: 1.9\nsutra: probe\nversion: 1\nlibraries: [core@1]\ntitle: { id: \"" + title + "\" }\ndata:\n  p: { table: pos_t }\npanels:\n" + panels;
    }

    private static String figure(String value) {
        return "  - { use: core/key-figure@1, with: { value: \"" + value + "\" } }\n";
    }

    /** The answer without what differs by the text alone (the hash); verify() counts no attempt, so the rest is comparable. */
    private static Map<String, Object> comparable(Map<String, Object> r) {
        Map<String, Object> out = new LinkedHashMap<>(r);
        out.remove("sutra_hash");
        out.remove("check_token");
        return out;
    }

    private static String messages(Map<String, Object> r) {
        return String.valueOf(r.get("problems"));
    }

    @Test
    void aFunctionOfAModuleTheCallerIsNotEntitledToIsUnknownAndNamesNothingOfTheModule() {
        String text = board("'x'", figure(FUNCTION + "(1)"));      // one argument: the real function would say it wants two
        Map<String, Object> absent = comparable(check().verify(OUTSIDER, text));
        Runnable stop = startFunction();
        try {
            Map<String, Object> outsider = comparable(check().verify(OUTSIDER, text));
            assertThat(messages(outsider)).contains("unknown function '" + FUNCTION + "'");
            assertThat(outsider.toString()).doesNotContain(MODULE).doesNotContain("a module's function").doesNotContain("a, b");
            assertThat(outsider).as("the same answer as with the module not installed").isEqualTo(absent);
            Map<String, Object> insider = check().verify(INSIDER, text);
            assertThat(messages(insider)).as("the entitled caller has the function").doesNotContain("unknown function '" + FUNCTION + "'");
        } finally {
            stop.run();
        }
    }

    @Test
    void aFunctionTheCallerMayUseCompilesForThem() {
        String text = board("'x'", figure(FUNCTION + "(1, 2)"));
        Runnable stop = startFunction();
        try {
            assertThat(messages(check().verify(INSIDER, text))).doesNotContain(FUNCTION);
            assertThat(messages(check().verify(OUTSIDER, text))).contains("unknown function '" + FUNCTION + "'");
        } finally {
            stop.run();
        }
    }

    @Test
    void anUnknownPanelKindListsNoKindOfAModuleTheCallerIsNotEntitledTo() {
        String unknown = board("'x'", "  - { id: a, kind: nosuchkind }\n");
        String hidden = board("'x'", "  - { id: a, kind: " + KIND + ", report: r }\n");
        Map<String, Object> absentUnknown = comparable(check().verify(OUTSIDER, unknown));
        Map<String, Object> absentHidden = comparable(check().verify(OUTSIDER, hidden));
        Runnable stop = startKind();
        try {
            Map<String, Object> outsider = comparable(check().verify(OUTSIDER, unknown));
            assertThat(messages(outsider)).contains("RCH-2021");
            assertThat(outsider.toString()).doesNotContain(MODULE);
            assertThat(outsider).isEqualTo(absentUnknown);
            Map<String, Object> usesHidden = comparable(check().verify(OUTSIDER, hidden));
            assertThat(usesHidden).as("a kind of the module is an unknown kind to the outsider").isEqualTo(absentHidden);
            assertThat(messages(check().verify(INSIDER, unknown))).as("the entitled caller's list has the kind").contains(KIND);
        } finally {
            stop.run();
        }
    }

    private void pack() throws Exception {
        Path lib = Files.createDirectories(dir.resolve("vaultpack-folder").resolve("sutras").resolve("common"));
        Files.writeString(lib.resolve("..").resolve("..").resolve("pack.yaml"), "name: vaultpack\ntitle: vaultpack\n");
        String keyFigure = Files.readString(Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.repo(), "config", "ui-kit", "fragments", "key-figure.v1.fragment.yaml"));
        Files.writeString(lib.resolve("vaultcard.v1.fragment.yaml"), keyFigure.replace("key-figure", "vaultcard"));
    }

    @Test
    void aFragmentOfAModuleTheCallerIsNotEntitledToShowsNothingOfItsShape() throws Exception {
        String text = board("'x'", "  - { use: vaultpack/vaultcard@1, with: { nosuchparam: \"1\" } }\n");
        Map<String, Object> absent = comparable(check().verify(OUTSIDER, text));
        pack();
        assertThat(DrishtiRachana.blocks().load(List.of(dir.resolve("vaultpack-folder/sutras")))).isEmpty();
        Map<String, Object> outsider = comparable(check().verify(OUTSIDER, text));
        assertThat(messages(outsider)).contains("RGK-121");
        assertThat(outsider.toString()).doesNotContain("caption").doesNotContain("fmt").doesNotContain(MODULE);
        assertThat(outsider).as("the same answer as with the pack not loaded").isEqualTo(absent);
        assertThat(messages(check().verify(INSIDER, text))).as("the entitled caller is told the fragment's parameters").contains("caption");
    }
}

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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * One Elements source for the compiler and the tools: the manifest the setting names, read by Rachana's own reader and held to
 * the site's list. A kind the source offers compiles; a kind the site does not offer is unknown to the compiler ({@code RCH-2021}).
 */
@Tag("kernel")
class GenUiElementsSourceTest {

    static final Path MANIFEST;

    static {
        try {
            MANIFEST = Path.of(GenUiElementsSourceTest.class.getResource("/genui/elements-synthetic/drishti_kinds.json").toURI()).getParent();
        } catch (java.net.URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void theSiteListHoldsTheManifestToItsKinds() {
        GenUiElementsSource all = GenUiElementsSource.read(MANIFEST.toString(), List.of());
        assertThat(all.manifest()).isNotNull();
        assertThat(all.elementsVersion()).isEqualTo("0.0.0-test");
        assertThat(all.offered()).as("every kind the manifest offers and the reader keeps").contains("el.test-dial", "el.test-picker")
                .doesNotContain("el.test-view", "el.test-tabset", "el.test-split").isSorted();
        assertThat(all.offered()).allSatisfy(k -> assertThat(all.manifest().kind(k)).as(k + " compiles").isNotNull());

        GenUiElementsSource one = GenUiElementsSource.read(MANIFEST.resolve("drishti_kinds.json").toString(), List.of(" el.test-dial ", ""));
        assertThat(one.offered()).containsExactly("el.test-dial");
        assertThat(one.manifest().kind("el.test-picker")).as("a kind the site does not offer is not in the compiler's manifest").isNull();
        assertThat(one.entry("el.test-picker")).isNull();
        assertThat(one.manifest().kind("el.test-view")).as("an unplaced kind stays: the compiler names its Core construct").isNotNull();
        assertThat(one.entry("el.test-view")).containsEntry("genui", "not-offered");
        assertThat(one.folder()).isEqualTo(MANIFEST.toAbsolutePath().normalize());
    }

    @Test
    void noManifestOffersNothingAndABadOneStopsTheStart(@TempDir Path dir) throws Exception {
        assertThat(GenUiElementsSource.read("", List.of("el.test-dial")).manifest()).isNull();
        assertThat(GenUiElementsSource.read(null, null).offered()).isEmpty();
        assertThatThrownBy(() -> GenUiElementsSource.read(dir.resolve("none.json").toString(), List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("drishti.genui.elements.manifest");
        Files.writeString(dir.resolve("drishti_kinds.json"), "{\"manifestVersion\": 2, \"schemaSubset\": 1, \"elementsVersion\": \"x\", \"schemas\": {}, \"kinds\": []}");
        assertThatThrownBy(() -> GenUiElementsSource.read(dir.toString(), List.of())).hasMessageContaining("cannot stand").hasMessageContaining("manifestVersion");
        assertThat(GenUiElementsSource.inside(MANIFEST, "../../../../etc/passwd")).as("never a file outside the manifest's folder").isNull();
        assertThat(GenUiElementsSource.inside(MANIFEST, "drishti-test-kit/drishti_options.schema.json")).isNotNull();
    }

    static final String APP = "rachana: " + DrishtiRachana.LEVEL + "\napp: dials\npages:\n  home: { sutra: dials-home@1 }\n";

    static String page(String kind) {
        return "rachana: " + DrishtiRachana.LEVEL + "\nsutra: dials-home\nversion: 1\napp: dials\nstate:\n  v: { type: number, default: 3 }\n"
                + "panels:\n  - id: d\n    kind: " + kind + "\n    props: { max: \"10\", value: state.v }\n    alt: A dial\n";
    }

    static List<String> codes(GenUiAppCompiler c, String kind) {
        Map<String, String> files = new TreeMap<>();
        files.put("dials.app.yaml", APP);
        files.put("pages/dials-home.sutra.yaml", page(kind));
        return c.check(new Principal("ana", List.of("author")), files).stream().map(p -> p.code() + " " + p.message() + " " + p.path()).toList();
    }

    @Test
    void theCompilerReadsTheSameSourceAsTheCard() {
        GenUiElementsSource one = GenUiElementsSource.read(MANIFEST.toString(), List.of("el.test-dial"));
        GenUiAppCompiler compiler = GenUiAppCompiler.drishti(null, one);
        assertThat(codes(compiler, "el.test-picker")).as("not offered by the site: unknown to the compiler").anyMatch(x -> x.startsWith("RCH-2021"));
        assertThat(codes(compiler, "el.test-dial")).as("offered: no unknown-kind refusal").noneMatch(x -> x.startsWith("RCH-2021"));
        assertThat(codes(GenUiAppCompiler.drishti(null, GenUiElementsSource.none()), "el.test-dial")).as("no manifest: no element compiles").isNotEmpty();
        assertThat(codes(compiler, "el.test-dial")).as("offered and well written: it compiles").isEmpty();
        assertThat(compiler.stamp()).as("the stamp names what the compile depends on").isEqualTo(compiler.stamp()).matches("[0-9a-f]{64}")
                .isNotEqualTo(GenUiAppCompiler.drishti(null, GenUiElementsSource.none()).stamp());
    }

    @Test
    void aDeepExpressionIsRefusedInWordsNeverA500() {
        GenUiAppCompiler compiler = GenUiAppCompiler.drishti(null, GenUiElementsSource.none());
        Map<String, String> files = new TreeMap<>();
        files.put("dials.app.yaml", APP);
        String deep = "(".repeat(20_000) + "1" + ")".repeat(20_000);
        files.put("pages/dials-home.sutra.yaml", "rachana: " + DrishtiRachana.LEVEL + "\nsutra: dials-home\nversion: 1\napp: dials\n"
                + "panels:\n  - { id: m, kind: markdown, text: \"x\", when: \"" + deep + "\" }\n");
        files.put("pages/dials-home.sutra.yaml", "rachana: " + DrishtiRachana.LEVEL + "\nsutra: dials-home\nversion: 1\napp: dials\n"
                + "state:\n  v: { type: number, default: 1 }\npanels:\n  - { id: m, kind: markdown, text: \"x\", visible: \"" + deep + " > 0\" }\n");
        List<GenUiAppFolder.Problem> ps = compiler.check(new Principal("ana", List.of("author")), files);
        assertThat(ps).as("answered as problems, never thrown").isNotNull();
        compiler.page(new Principal("ana", List.of("author")), files, "pages/dials-home.sutra.yaml");                     // answers a page or null, never throws
    }
}

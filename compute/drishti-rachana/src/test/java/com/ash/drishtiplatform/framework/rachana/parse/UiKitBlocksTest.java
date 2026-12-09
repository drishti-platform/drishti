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
package com.ash.drishtiplatform.rachana.parse;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.rachana.SutraProblem;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Drishti UI kit (RACHANA_REFERENCE.md): its fragments load with no pack at all; a pack's own fragments and blocks are namespaced by the
 * pack ({@code demo/deal-figure@1}) and answer to their plain name too; a pack fragment named like a kit fragment loses the plain
 * name to the kit, with a warning, and stays reachable qualified.
 */
@Tag("kernel")
class UiKitBlocksTest {

    static final Path KIT = Path.of(TestRoots.repo(), "config", "ui-kit");

    @TempDir Path dir;

    @AfterEach
    void noKit() {
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().kit(null);
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().load(List.of());
    }

    static String sutra(String panels) {
        return "rachana: 1.3\nsutra: probe\nversion: 1\nmatch: { kind: ir-curve }\ntitle: { id: $.CURVE_ID }\npanels:\n" + panels;
    }

    /** A pack folder (pack.yaml naming it) whose sutras/ holds a copy of the kit's key-figure renamed, and one under the kit's own name. */
    private Path pack() throws Exception {
        Path pack = dir.resolve("demo-folder");
        Path lib = Files.createDirectories(pack.resolve("sutras").resolve("common"));
        Files.writeString(pack.resolve("pack.yaml"), "name: demo\ntitle: Demo\n");
        String keyFigure = Files.readString(KIT.resolve("fragments/key-figure.v1.fragment.yaml"));
        Files.writeString(lib.resolve("deal-figure.v1.fragment.yaml"), keyFigure.replace("key-figure", "deal-figure"));
        Files.writeString(lib.resolve("key-figure.v1.fragment.yaml"), keyFigure.replace("title: Key figure", "title: Pack figure")
                .replace("default: Key figure", "default: Pack figure"));
        return pack.resolve("sutras");
    }

    @Test
    void theKitLoadsWithNoPack() {
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().kit(KIT);
        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().load(List.of())).isEmpty();
        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().blocks()).hasSizeGreaterThanOrEqualTo(14).allMatch(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks()::fromKit).allMatch(SutraBlocks.Block::fragment);
        Sutra s = com.ash.drishtiplatform.framework.rachana.DrishtiRachana.parser().parse(sutra("  - { use: series-line@1 }\n  - { use: source-footer@1 }\n"), "probe.v1.sutra.yaml", "x");
        assertThat(s.panels()).hasSizeGreaterThanOrEqualTo(2);
        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().clashes()).isEmpty();
    }

    @Test
    void aPackFragmentIsNamespacedByItsPackAndAClashWithTheKitWarnsAndTheKitWins() throws Exception {
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().kit(KIT);
        assertThat(SutraBlocks.packOf(pack())).isEqualTo("demo");
        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().load(List.of(dir.resolve("demo-folder/sutras")))).isEmpty();

        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().find("demo/deal-figure@1")).get().extracting(SutraBlocks.Block::name).isEqualTo("demo/deal-figure");
        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().find("deal-figure@1")).as("its plain name too, the kit having none").isPresent();
        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().find("key-figure@1")).get().matches(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks()::fromKit, "the kit's key-figure");
        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().find("demo/key-figure@1")).get().matches(b -> !com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().fromKit(b), "the pack's, qualified");
        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().clashes()).extracting(SutraProblem::message).singleElement().asString()
                .contains("pack demo's key-figure").contains("the kit's wins").contains("demo/key-figure@1");

        Sutra s = com.ash.drishtiplatform.framework.rachana.DrishtiRachana.parser().parse(sutra("""
                  - { use: key-figure@1, with: { id: a } }
                  - { use: demo/key-figure@1, with: { id: b } }
                  - { use: demo/deal-figure@1, with: { id: c } }
                """), "probe.v1.sutra.yaml", "x");
        assertThat(s.panels()).extracting(Panel::title).containsExactly("Key figure", "Pack figure", "Key figure");
        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().blocks()).extracting(SutraBlocks.Block::name).doesNotHaveDuplicates()
                .contains("demo/deal-figure", "demo/key-figure", "key-figure");
    }

    @Test
    void aCompositeMayUseAQualifiedFragment() throws Exception {
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().kit(KIT);
        Path sutras = pack();
        String footer = Files.readString(KIT.resolve("fragments/source-footer.v1.fragment.yaml"));
        assertThat(footer).contains("use: data-provenance@1");
        Files.writeString(sutras.resolve("common/demo-footer.v1.fragment.yaml"), footer.replace("source-footer", "demo-footer")
                .replace("linked-entities@1", "demo/deal-figure@1"));
        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().load(List.of(sutras))).isEmpty();
        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().find("demo/demo-footer@1")).isPresent();
        Sutra s = com.ash.drishtiplatform.framework.rachana.DrishtiRachana.parser().parse(sutra("  - { use: demo/demo-footer@1 }\n"), "probe.v1.sutra.yaml", "x");
        assertThat(s.panels()).extracting(Panel::id).containsExactly("source", "built", "figure");
    }
}

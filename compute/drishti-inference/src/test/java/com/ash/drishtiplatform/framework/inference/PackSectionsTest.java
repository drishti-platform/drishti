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
package com.ash.drishtiplatform.framework.inference;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.rachana.LiveCompiler;
import com.ash.drishtiplatform.framework.rachana.RachanaProperties;
import com.ash.drishtiplatform.framework.rachana.SutraMatcher;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.rachana.format.Formats;
import com.ash.drishtiplatform.rachana.model.Panel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A pack's page section (pack.yaml sections:, a *.section.yaml in its Sutra folder): shown for its rows only, gone with the pack. */
@Tag("kernel")
class PackSectionsTest {

    @TempDir
    Path dir;

    private static String section(String system) {
        return "rachana: 1.2\nsutra: " + system + "-native-fields\nversion: 1\nmatch: { kind: trade, where: \"$.SOURCE_SYSTEM == '" + system.toUpperCase() + "'\" }\n"
                + "title: { pill: " + system + ", id: $.TRADE_ID }\npanels:\n  - id: " + system + "-native\n    kind: kv\n    title: native\n    columns:\n"
                + "      - { label: \"DEAL_REF\", bind: \"$.TRADE_ID\" }\n";
    }

    @Test
    void aSectionAppearsForItsSystemsRowsOnlyAndFollowsThePackSwitch() throws Exception {
        Path alpha = Files.createDirectories(dir.resolve("packs/alpha/sutras"));
        Path gamma = Files.createDirectories(dir.resolve("packs/gamma/sutras"));
        Files.writeString(alpha.resolve("alpha-native-fields.v1.section.yaml"), section("alpha"));
        Files.writeString(gamma.resolve("gamma-native-fields.v1.section.yaml"), section("gamma"));
        RachanaProperties props = new RachanaProperties(List.of(), false, null, null, null, null, List.of(alpha.toString(), gamma.toString()), null, null, null);
        LiveCompiler el = LiveCompiler.current();
        Formats f = Formats.load(null, List.of());
        try (SutraRegistry r = new SutraRegistry(props, el)) {
            assertThat(r.problems()).isEmpty();
            LayoutMerger merger = new LayoutMerger(new InferenceEngine(Semantics.load(null, List.of()), Rules.builtIn()), el, f).sections(r::sectionsFor);
            SutraMatcher matcher = new SutraMatcher(r, el, f);
            JsonCodec json = new JsonCodec();
            DataNode alphaRow = json.read("{\"SOURCE_SYSTEM\":\"ALPHA\",\"TRADE_ID\":\"1\",\"PRODUCT_TYPE\":\"Cash\"}");
            DataNode gammaRow = json.read("{\"SOURCE_SYSTEM\":\"GAMMA\",\"TRADE_ID\":\"2\",\"PRODUCT_TYPE\":\"Cash\"}");

            var layout = merger.merge(Optional.empty(), alphaRow, "trade").sutra();
            assertThat(layout.panels()).extracting(Panel::id).contains("alpha-native", "gamma-native");   // the layout is one for every row of the shape
            assertThat(matcher.shownByWhen(layout, alphaRow)).contains("alpha-native").doesNotContain("gamma-native");
            assertThat(matcher.shownByWhen(layout, gammaRow)).contains("gamma-native").doesNotContain("alpha-native");
            assertThat(merger.sectionIds("trade")).hasSize(2);
            assertThat(merger.sectionIds("curve")).isEmpty();

            r.packSwitch(p -> !p.equals("alpha"));                                   // the pack is switched off: its section is gone
            assertThat(merger.sectionIds("trade")).containsExactly("gamma-native-fields@1");
            assertThat(merger.merge(Optional.empty(), alphaRow, "trade").sutra().panels()).extracting(Panel::id).doesNotContain("alpha-native");
            assertThat(r.forKind("trade")).as("a section is not a Sutra").isEmpty();
        }
    }
}

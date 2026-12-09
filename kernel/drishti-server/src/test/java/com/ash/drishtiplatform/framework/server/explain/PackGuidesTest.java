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
package com.ash.drishtiplatform.framework.server.explain;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.rachana.LiveCompiler;
import com.ash.drishtiplatform.framework.rachana.about.AboutCatalog;
import com.ash.drishtiplatform.framework.rachana.about.AboutProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Ask's text about a kind: the kind's section of its pack's README (a pack has no guide of its own since i7k). */
@Tag("kernel")
class PackGuidesTest {

    @TempDir Path dir;

    private static final String ABOUT = """
            about: 1
            kinds:
              scenario-pv:
                title: Scenario PV
                about: "A trade's value in each scenario."
              risk-factor:
                title: Risk factor
                about: "A market input."
            """;

    private static final String README = """
            # The sample-pack pack

            ## What it is

            VaR inputs.

            ## Data structures

            ### `scenario-pv`

            One row per trade, date and scenario.

            | Field | Type |
            |---|---|
            | `PV` | number |

            ### `pnl-vector`

            The vector.

            ## Data contracts

            | `SPV` | `scenario-pv` |
            """;

    private PackGuides guides(boolean withReadme) throws Exception {
        Path pack = Files.createDirectories(dir.resolve("sample-pack"));
        Files.writeString(pack.resolve("pack.yaml"), "pack: sample-pack\n");
        Path about = Files.createDirectories(pack.resolve("config")).resolve("about.yaml");
        Files.writeString(about, ABOUT);
        if (withReadme) {
            Files.writeString(pack.resolve("README.md"), README);
        } else {
            Files.deleteIfExists(pack.resolve("README.md"));
        }
        AboutProperties props = new AboutProperties(List.of(new AboutProperties.PackSource("sample-pack", "Market risk", about.toString(), null,
                List.of("scenario-pv", "risk-factor"), List.of("sample-pack"))), null, null);
        return new PackGuides(new AboutCatalog(props, LiveCompiler.current()), props);
    }

    @Test
    void theKindsSectionOfThePacksReadmeUpToTheNextKind() throws Exception {
        String s = guides(true).sectionFor("sample-pack", "scenario-pv", "SPV").orElseThrow();
        assertThat(s).startsWith("### `scenario-pv`").contains("One row per trade, date and scenario.", "| `PV` | number |")
                .doesNotContain("pnl-vector").doesNotContain("Data contracts").doesNotContain("# The sample-pack pack");
    }

    @Test
    void aKindWithoutItsOwnHeadingGetsTheWholeReadmeAndAPackWithoutOneNothing() throws Exception {
        assertThat(guides(true).sectionFor("sample-pack", "risk-factor", "RFAC").orElseThrow()).startsWith("# The sample-pack pack");
        assertThat(guides(false).sectionFor("sample-pack", "scenario-pv", "SPV")).isEmpty();
        assertThat(guides(true).sectionFor("other-pack", "scenario-pv", "SPV")).isEmpty();
        assertThat(guides(true).sectionFor("sample-pack", "no-such-kind", "X")).isEmpty();
    }

    @Test
    void theBacktickedHeadingWinsOverAnEarlierHeadingThatNamesTheKindAsAWord() {
        String md = "# The trade pack\n\nAll.\n\n## Data structures\n\n### `trade`\n\nOne trade.\n\n### `book`\n\nBooks.\n";
        assertThat(PackGuides.section(md, "trade", "TRD")).isEqualTo("### `trade`\n\nOne trade.\n\n");
    }
}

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
package com.ash.drishtiplatform.framework.rachana;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.ash.drishtiplatform.rachana.SutraExpressions;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.parse.SutraParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Every complete Sutra shown in the documentation and tutorials parses and compiles, so readers can paste it. */
@Tag("kernel")
class DocumentedSutrasTest {

    /** A complete Sutra in a document: a {@code ```yaml} block whose first line (after comments) is {@code rachana: 1}. */
    static final Pattern BLOCK = Pattern.compile("(?ms)^```yaml\\s*$\\n((?:#[^\\n]*\\n|\\s*\\n)*rachana:.*?)^```\\s*$");

    @Test
    void sutraExamplesInDocsAndTutorialsAreValid() throws Exception {
        List<Path> files = new ArrayList<>();
        for (String dir : List.of("../../docs", "../../modules")) {   // the guides are under docs/ (the console's web/guides folder is gone)
            try (Stream<Path> s = Files.walk(Path.of(dir))) {
                s.filter(p -> p.toString().endsWith(".md") && !p.toString().contains("/sutras/") && !p.toString().contains("/docs/products/"))   /* the product documents are checked by their own product */
                        .forEach(files::add);
            }
        }
        // the framework's fragment block files and the news-and-markets pack's, so the examples written with use: fragments compile
        assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().load(List.of(Path.of(TestRoots.repo(), "config", "ui-kit", "fragments"),
                Path.of(TestRoots.repo(), "modules", "news_and_events", "packs", "news-and-markets", "sutras")))).isEmpty();
        // the packs' own format names (config/formats.yaml), as the server reads them: a Sutra at level 1.4 or later names only known formats
        try (Stream<Path> packs = com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.repository(Path.of(TestRoots.repo())).packDirs().stream()) {
            com.ash.drishtiplatform.framework.rachana.DrishtiRachana.prepareFormats(packs.map(p -> p.resolve("config").resolve("formats.yaml")).filter(Files::isRegularFile)
                    .map(Path::toString).toList()).run();
        }
        try {
        SutraParser parser = com.ash.drishtiplatform.framework.rachana.DrishtiRachana.parser();
        SutraExpressions check = new SutraExpressions(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.compiler());
        int checked = 0;
        for (Path f : files) {
            Matcher m = BLOCK.matcher(Files.readString(f));
            while (m.find()) {
                String yaml = m.group(1);
                if (yaml.contains("...") || yaml.contains("…")) {
                    continue;   // an abridged illustration, not a Sutra to paste
                }
                if (!yaml.matches("(?ms).*^sutra:.*")) {
                    continue;   // another Rachana document (a dataset, a report: ARCHITECTURE.md §28), not a Sutra
                }
                Sutra s = parser.parse(yaml, f.getFileName().toString().replace(".md", ".sutra.yaml"), "docs");
                assertThat(check.check(s)).as(f + " " + s.id()).isEmpty();
                checked++;
            }
        }
        assertThat(checked).isGreaterThanOrEqualTo(2);
        } finally {
            com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().load(List.of());
            com.ash.drishtiplatform.framework.rachana.DrishtiRachana.prepareFormats(List.of()).run();
        }
    }
}

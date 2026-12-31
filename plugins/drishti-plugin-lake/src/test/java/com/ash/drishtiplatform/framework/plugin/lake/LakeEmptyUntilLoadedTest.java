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
package com.ash.drishtiplatform.framework.plugin.lake;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A store over what a feed loads ({@code may-be-empty}) is healthy and quiet before its first load; any other store still says its folder is missing. */
@Tag("kernel")
class LakeEmptyUntilLoadedTest {

    @TempDir
    Path tmp;

    private static LakeSourcePlugin plugin(Path root, Map<String, String> more) throws Exception {
        Map<String, String> settings = new HashMap<>(Map.of("layout.trade.search", "true", "root", root.toString(), "domain", "desk", "lake-name", "newslake",
                "kinds", "trade,counterparty", "source-name", "feed-store", "engine", "native", "warm-dates", "0"));
        settings.putAll(more);
        LakeSourcePlugin p = LakeSourcePlugin.of("delta");
        p.start(DatedSourceContract.context(settings));
        return p;
    }

    @Test
    void withNothingLoadedItIsUpAndSaysSoAndNoSearchIsPartial() throws Exception {
        try (LakeSourcePlugin p = plugin(tmp.resolve("newslake"), Map.of("may-be-empty", "true"))) {
            Health h = p.health();
            assertThat(h.state()).isEqualTo(Health.State.UP);
            assertThat(h.reasons()).contains("empty: nothing loaded yet").noneMatch(d -> d.contains("no such folder"));
            assertThat(p.listingProblem("trade")).isEmpty();
            assertThat(p.search("trade", "T", 10)).isEmpty();
            assertThat(p.fetch(EntityRef.of("trade", "T-1"))).isEmpty();
        }
    }

    @Test
    void aStoreThatMustHoldDataStillSaysItsFolderIsMissing() throws Exception {
        try (LakeSourcePlugin p = plugin(tmp.resolve("newslake"), Map.of())) {
            assertThat(p.health().state()).isEqualTo(Health.State.DOWN);
            assertThat(p.listingProblem("trade")).hasValueSatisfying(why -> assertThat(why).contains("no such folder"));
        }
    }

    @Test
    void aRootThatIsThereButNotAFolderIsAFaultNotAnEmptyLake() throws Exception {
        Path root = Files.createDirectories(tmp.resolve("newslake"));
        Files.writeString(root.resolve("desk"), "not a folder");
        try (LakeSourcePlugin p = plugin(root, Map.of("may-be-empty", "true"))) {
            assertThat(p.health().state()).isEqualTo(Health.State.DOWN);
            assertThat(p.listingProblem("trade")).isPresent();
        }
    }

    @Test
    void onceLoadedItAnswersAsAnyStore() throws Exception {
        Path root = tmp.resolve("newslake");
        try (LakeSourcePlugin p = plugin(root, Map.of("may-be-empty", "true"))) {
            Path src = Path.of(TestRoots.module(), "src", "test", "resources", "lake-layout");
            try (Stream<Path> files = Files.walk(src)) {
                for (Path f : files.toList()) {
                    Path to = root.resolve(src.relativize(f).toString());
                    if (Files.isDirectory(f)) {
                        Files.createDirectories(to);
                    } else {
                        Files.copy(f, to);
                    }
                }
            }
            p.refreshVersions();
            p.reindex();
            assertThat(p.health().state()).isEqualTo(Health.State.UP);
            assertThat(p.health().reasons()).doesNotContain("empty: nothing loaded yet");
            assertThat(p.search("trade", "", 10)).isNotEmpty();
        }
    }
}

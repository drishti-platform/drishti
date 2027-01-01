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
        return plugin(root, more, false);
    }

    /** {@code discover}: no {@code kinds} setting, so it serves the tables its folder holds (as a pack's connector over a lake file's tables). */
    private static LakeSourcePlugin plugin(Path root, Map<String, String> more, boolean discover) throws Exception {
        Map<String, String> settings = new HashMap<>(Map.of("layout.trade.search", "true", "root", root.toString(), "domain", "desk", "lake-name", "newslake",
                "kinds", "trade,counterparty", "source-name", "feed-store", "engine", "native", "warm-dates", "0"));
        if (discover) {
            settings.remove("kinds");
        }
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

    /** The sample tables ({@code desk/trade}) copied under {@code root}: the first load, or the server's own first write. */
    private static void load(Path root) throws Exception {
        Path src = Path.of(TestRoots.module(), "src", "test", "resources", "lake-layout");
        try (Stream<Path> files = Files.walk(src)) {
            for (Path f : files.toList()) {
                Path to = root.resolve(src.relativize(f).toString());
                if (Files.isDirectory(f)) {
                    Files.createDirectories(to);
                } else if (Files.notExists(to)) {
                    Files.copy(f, to);
                }
            }
        }
    }

    /**
     * A store over results the server writes itself (official results), whose folder another table of the same folder made first: none of its
     * own tables yet is still nothing loaded (UP, empty), and the first write is read without a restart (the server tells it with the
     * data-load signal, {@code refreshVersions}).
     */
    @Test
    void withItsFolderThereButNoTableOfItsOwnYetItIsUpAndTheFirstWriteIsReadWithoutARestart() throws Exception {
        Path root = tmp.resolve("newslake");
        Files.createDirectories(root.resolve("desk").resolve("other-results"));     // another store's first write made the shared folder
        Map<String, String> settings = new HashMap<>(Map.of("may-be-empty", "true"));
        try (LakeSourcePlugin p = plugin(root, settings, true)) {
            Health h = p.health();
            assertThat(h.state()).isEqualTo(Health.State.UP);
            assertThat(h.reasons()).contains("empty: nothing loaded yet").noneMatch(d -> d.contains("no Delta tables"));
            load(root);                                                             // its own first write
            p.refreshVersions();
            assertThat(p.holdsNone("trade")).isFalse();
            p.reindex();
            assertThat(p.health().state()).isEqualTo(Health.State.UP);
            assertThat(p.health().reasons()).doesNotContain("empty: nothing loaded yet");
            assertThat(p.search("trade", "", 10)).isNotEmpty();
        }
    }

    @Test
    void aStoreThatMustHoldDataWithNoTableInItsFolderIsStillDown() throws Exception {
        Path root = tmp.resolve("newslake");
        Files.createDirectories(root.resolve("desk").resolve("other-results"));
        try (LakeSourcePlugin p = plugin(root, Map.of(), true)) {
            assertThat(p.health().state()).isEqualTo(Health.State.DOWN);
            assertThat(p.health().reasons()).anyMatch(d -> d.contains("no Delta tables"));
        }
    }

    @Test
    void onceLoadedItAnswersAsAnyStore() throws Exception {
        Path root = tmp.resolve("newslake");
        try (LakeSourcePlugin p = plugin(root, Map.of("may-be-empty", "true"))) {
            load(root);
            p.refreshVersions();
            p.reindex();
            assertThat(p.health().state()).isEqualTo(Health.State.UP);
            assertThat(p.health().reasons()).doesNotContain("empty: nothing loaded yet");
            assertThat(p.search("trade", "", 10)).isNotEmpty();
        }
    }
}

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
package com.ash.drishtiplatform.framework.engine.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.engine.source.SourcesProperties;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The type-ahead with its PRODUCTION budget (30 ms): the sources ready by then answer, and a list is never empty only because the sources
 * are still warming (the first read of a lake takes longer than 30 ms): the first source with a hit is waited for, up to the grace.
 */
@Tag("kernel")
class SuggestionWarmupTest {

    /** A trade source that answers after {@code delayMs} with ids that start with what was typed. */
    record Source(String name, long delayMs, List<String> ids) implements SourcePlugin {
        public PluginManifest manifest() {
            return new PluginManifest(name, "t", Set.of("trade"), new SourceCapabilities(false, false, true, false));
        }

        public void start(SourceContext c) {}

        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }

        public List<EntityHit> search(String kind, String text, int limit) {
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return ids.stream().filter(i -> i.startsWith(text)).map(i -> new EntityHit(EntityRef.of("trade", i), i, name)).toList();
        }
    }

    private static SuggestionService service(Duration grace, SourcePlugin... sources) {
        var props = new SourcesProperties(Map.of(), null, Map.of(), Duration.ofMillis(500), null, null);
        var router = new SourceRouter(new SourceRegistry(List.of(sources), props, new JsonCodec()), props, Executors.newVirtualThreadPerTaskExecutor());
        var commands = new CommandsProperties(Map.of("TRD", new CommandsProperties.Mnemonic("trade", "Trade")), null, Duration.ofMillis(30), grace, null);
        return new SuggestionService(new Mnemonics(commands), router, new RecentEntities(5), commands);
    }

    private static List<String> ids(List<Suggestion> s) {
        return s.stream().map(Suggestion::id).toList();
    }

    @Test
    void theProductionDefaultsAre30msAndAGrace() {
        var d = new CommandsProperties(Map.of(), null, null, null, null);
        assertThat(d.suggestBudget()).isEqualTo(Duration.ofMillis(30));
        assertThat(d.suggestGrace()).isGreaterThanOrEqualTo(Duration.ofMillis(200));
    }

    @Test
    void aWarmingSourceIsWaitedForInsteadOfAnEmptyList() {
        var s = service(Duration.ofMillis(400), new Source("lake", 150, List.of("1000122", "1000123", "2000001")));
        assertThat(ids(s.suggest("TRD 1000", "u", null))).containsExactly("1000122", "1000123");
    }

    @Test
    void theSourcesReadyByTheBudgetAnswerWithoutWaitingForASlowOne() {
        var s = service(Duration.ofMillis(400), new Source("fast", 0, List.of("F-1")), new Source("slow", 200, List.of("S-1")));
        long t0 = System.nanoTime();
        List<Suggestion> got = s.suggest("TRD ", "u", null);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertThat(ids(got)).containsExactly("F-1");
        assertThat(ms).as("the slow source is not waited for when another has answered").isLessThan(150);
    }

    @Test
    void onlyTheFirstAnsweringSourceIsWaitedForWhenNoneIsReady() {
        var s = service(Duration.ofMillis(500), new Source("a", 120, List.of("A-1")), new Source("b", 400, List.of("B-1")));
        assertThat(ids(s.suggest("TRD ", "u", null))).containsExactly("A-1");
    }

    @Test
    void aSourceSlowerThanTheGraceIsLeftOutAndTheAnswerIsPrompt() {
        var s = service(Duration.ofMillis(100), new Source("stuck", 1500, List.of("X-1")));
        long t0 = System.nanoTime();
        assertThat(s.suggest("TRD ", "u", null)).isEmpty();
        assertThat((System.nanoTime() - t0) / 1_000_000).isLessThan(600);
    }

    /** A source that finds by id only and says so. */
    static final class Partly implements SourcePlugin {
        private final Source whole = new Source("lake", 0, List.of("1000122"));

        public PluginManifest manifest() {
            return whole.manifest();
        }

        public void start(SourceContext c) {}

        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }

        public List<EntityHit> search(String kind, String text, int limit) {
            return whole.search(kind, text, limit);
        }

        public Optional<String> listingProblem(String kind) {
            return Optional.of("found by id only");
        }
    }

    @Test
    void aListingThatIsNotWholeIsSaidWithTheSuggestions() {
        var s = service(Duration.ofMillis(400), new Partly());
        Map<String, String> failed = new java.util.HashMap<>();
        assertThat(ids(s.suggest("TRD 1000", "u", null, com.ash.drishtiplatform.api.AsOf.LATEST, failed))).containsExactly("1000122");
        assertThat(failed).containsExactly(Map.entry("lake", "found by id only"));
    }

    @Test
    void noGraceKeepsTheBudgetAsTheOnlyWait() {
        var s = service(Duration.ZERO, new Source("lake", 150, List.of("1000122")));
        assertThat(s.suggest("TRD 1000", "u", null)).isEmpty();
    }
}

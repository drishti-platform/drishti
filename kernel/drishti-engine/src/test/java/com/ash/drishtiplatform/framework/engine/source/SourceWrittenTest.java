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
package com.ash.drishtiplatform.framework.engine.source;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Data a server wrote itself (an official capture's commit) is announced to the connectors that serve the kind, as a data load announces
 * it: a working connector drops its cached latest layout (refreshVersions) so it reports the new commit at once.
 */
@Tag("kernel")
class SourceWrittenTest {

    /** Serves one kind and counts how often its cached layout was dropped. */
    public static final class Cached implements SourcePlugin {
        static final AtomicInteger REFRESHED = new AtomicInteger();

        public PluginManifest manifest() {
            return new PluginManifest("cached", "t", Set.of("official"), SourceCapabilities.FETCH_ONLY);
        }

        public void start(SourceContext c) {
        }

        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }

        @Override
        public void refreshVersions() {
            REFRESHED.incrementAndGet();
        }

        public void close() {
        }
    }

    @Test
    void aWorkingConnectorOfTheKindIsToldAndOthersAreNot() throws Exception {
        Cached.REFRESHED.set(0);
        var props = new SourcesProperties(Map.of(), null, Map.of("cached", new SourcesProperties.PluginSettings(false, Map.of())), Duration.ofSeconds(1),
                null, Map.of(), null, "off", null, Duration.ZERO);
        SourceRegistry r = new SourceRegistry(List.of(new Cached()), props, new JsonCodec());
        r.apply("results", new SourcesProperties.ConnectorSettings("cached", true, List.of("official"), Map.of()));
        assertThat(r.written("official")).as("the one connector that serves the kind").isEqualTo(1);
        assertThat(Cached.REFRESHED).as("its cached layout was dropped: the new commit is reported at once").hasValue(1);
        assertThat(r.written("unrelated")).isZero();
        assertThat(Cached.REFRESHED).hasValue(1);
    }

    /** A connector file lists no kinds: what its plugin serves counts. */
    @Test
    void aConnectorWithNoListOfKindsIsToldOfWhatItsPluginServes() throws Exception {
        Cached.REFRESHED.set(0);
        var props = new SourcesProperties(Map.of(), null, Map.of("cached", new SourcesProperties.PluginSettings(false, Map.of())), Duration.ofSeconds(1),
                null, Map.of(), null, "off", null, Duration.ZERO);
        try (SourceRegistry r = new SourceRegistry(List.of(new Cached()), props, new JsonCodec())) {
            r.apply("results", new SourcesProperties.ConnectorSettings("cached", true, List.of(), Map.of()));
            assertThat(r.written("official")).isEqualTo(1);
            assertThat(Cached.REFRESHED).hasValue(1);
            assertThat(r.written("unrelated")).isZero();
        }
    }

    /** Holds nothing of its kind, however often it is started; counts the starts. */
    public static final class Empty implements SourcePlugin {
        static final AtomicInteger STARTS = new AtomicInteger();

        public PluginManifest manifest() {
            return new PluginManifest("empty", "t", Set.of("official"), SourceCapabilities.FETCH_ONLY);
        }

        public void start(SourceContext c) {
            STARTS.incrementAndGet();
        }

        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }

        @Override
        public boolean holdsNone(String kind) {
            return true;
        }

        public void close() {
        }
    }

    private SourceRegistry emptyRegistry(Map<String, String> settings) throws Exception {
        Empty.STARTS.set(0);
        var props = new SourcesProperties(Map.of(), null, Map.of("empty", new SourcesProperties.PluginSettings(false, Map.of())), Duration.ofSeconds(1),
                null, Map.of(), null, "off", null, Duration.ZERO);
        SourceRegistry r = new SourceRegistry(List.of(new Empty()), props, new JsonCodec());
        r.apply("results", new SourcesProperties.ConnectorSettings("empty", true, List.of("official"), settings));
        return r;
    }

    @Test
    void aConnectorThatStillHoldsNothingAfterItsRestartIsNotRestartedByEveryWrite() throws Exception {
        try (SourceRegistry r = emptyRegistry(Map.of())) {
            int started = Empty.STARTS.get();
            r.written("official");
            int afterFirst = Empty.STARTS.get();
            assertThat(afterFirst).as("the first write tries it once more").isGreaterThan(started);
            for (int i = 0; i < 5; i++) {
                r.written("official");
            }
            assertThat(Empty.STARTS).as("a restart that found nothing is not repeated by the writes that follow").hasValue(afterFirst);
        }
    }

    @Test
    void aSwitchedOffSystemsConnectorIsNeverRestartedByAWrite() throws Exception {
        try (SourceRegistry r = emptyRegistry(Map.of("where", "SOURCE_SYSTEM = 'ENDUR'"))) {
            r.systems().installed(List.of(new SourceSystems.System("ENDUR", "source_endur", Set.of("official"), false)));
            int started = Empty.STARTS.get();
            r.written("official");
            r.written("official");
            assertThat(Empty.STARTS).as("it holds nothing by design: nothing to start again").hasValue(started);
        }
    }
}

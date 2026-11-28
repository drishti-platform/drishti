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
package com.ash.drishti.engine.source;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.api.EntityDocument;
import com.ash.drishti.api.EntityRef;
import com.ash.drishti.api.PluginManifest;
import com.ash.drishti.api.SourceCapabilities;
import com.ash.drishti.api.SourceContext;
import com.ash.drishti.api.SourcePlugin;
import com.ash.drishti.common.JsonCodec;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * Data a server wrote itself (an official capture's commit) is announced to the connectors that serve the kind, as a data load announces
 * it: a working connector drops its cached latest layout (refreshVersions) so it reports the new commit at once.
 */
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
}

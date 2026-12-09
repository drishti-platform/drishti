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

import com.ash.drishtiplatform.framework.common.support.BrokerWaiting;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.lifecycle.HealthCalls;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.api.engine.Health;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * H-T8 (decision H3, owner ruling B4): a stream connector whose broker is absent has no fourth health word. Its row is DEGRADED with the
 * same words; "live updates paused" is its own fact ({@link SourcePlugin#livePaused}), which the page of its kind reads (the snapshot is
 * served, the live updates wait), and every roll-up skips a part whose only reason it is. A connector whose check throws is DEGRADED
 * "health check failed" and is still served.
 */
@Tag("kernel")
class LivePausedTest {

    /** A bound no answer misses on a loaded machine: the late path is HealthCallsTest's, on latches. */
    private static final HealthCalls ROOMY = new HealthCalls(Duration.ofSeconds(30));

    /** A stream connector with no broker: the lake snapshot is served, the live updates wait. */
    public static final class Streamer implements SourcePlugin {
        volatile Health state = BrokerWaiting.waiting(Instant.now(), "h:9092");

        @Override
        public PluginManifest manifest() {
            return new PluginManifest("streamer", "t", Set.of("trade"), SourceCapabilities.FETCH_ONLY);
        }

        @Override
        public void start(SourceContext c) {
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }

        @Override
        public Health health() {
            return state;
        }

        @Override
        public Optional<String> livePaused() {
            return BrokerWaiting.paused(state);
        }
    }

    /** A connector whose own check throws. */
    public static final class Sick implements SourcePlugin {
        @Override
        public PluginManifest manifest() {
            return new PluginManifest("sick", "t", Set.of("note"), SourceCapabilities.FETCH_ONLY);
        }

        @Override
        public void start(SourceContext c) {
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }

        @Override
        public Health health() {
            throw new IllegalStateException("the index file is gone");
        }
    }

    private static SourcesProperties props() {
        return new SourcesProperties(Map.of(), null, Map.of("streamer", new SourcesProperties.PluginSettings(false, Map.of()),
                "sick", new SourcesProperties.PluginSettings(false, Map.of())), Duration.ofSeconds(1), null, Map.of(), null, "off", null, Duration.ZERO);
    }

    @Test
    void aWaitingConnectorIsDegradedOnItsRowAndThePageOfItsKindSaysLiveUpdatesArePaused() {
        SourcesProperties props = props();
        SourceRegistry r = new SourceRegistry(List.of(new Streamer(), new Sick()), props, new JsonCodec()).healthCalls(ROOMY);
        assertThat(r.apply("trades-live", new SourcesProperties.ConnectorSettings("streamer", true, List.of("trade"), Map.of())).state()).isEqualTo("RUNNING");
        Health h = r.health("trades-live");
        assertThat(h.state()).isEqualTo(Health.State.DEGRADED);
        assertThat(h.livePausedOnly()).as("its only reason: a roll-up skips it").isTrue();
        assertThat(h.reasons()).singleElement().asString().contains(Health.LIVE_PAUSED).contains("broker not reachable at h:9092");
        assertThat(Health.up(Instant.now()).with(h, "trades-live").state()).as("a site with no broker is not degraded overall").isEqualTo(Health.State.UP);
        SourceRouter router = new SourceRouter(r, props, Executors.newVirtualThreadPerTaskExecutor());
        assertThat(router.livePaused("trade")).singleElement().asString().startsWith("trades-live: ").contains(Health.LIVE_PAUSED)
                .contains("broker not reachable at h:9092");
        assertThat(router.livePaused("note")).isEmpty();
    }

    @Test
    void aConnectedConnectorIsUpAndNoPageSaysPaused() {
        SourcesProperties props = props();
        SourceRegistry r = new SourceRegistry(List.of(new Streamer()), props, new JsonCodec()).healthCalls(ROOMY);
        r.apply("trades-live", new SourcesProperties.ConnectorSettings("streamer", true, List.of("trade"), Map.of()));
        Streamer running = (Streamer) ((ConnectorInstance) r.plugin("trades-live").orElseThrow()).delegate();
        running.state = Health.up(Instant.now());
        assertThat(r.health("trades-live").state()).isEqualTo(Health.State.UP);
        assertThat(new SourceRouter(r, props, Executors.newVirtualThreadPerTaskExecutor()).livePaused("trade")).isEmpty();
        running.state = BrokerWaiting.lost(Instant.now(), "h:9092");
        assertThat(r.health("trades-live").reasons().get(0)).contains("lost").contains(Health.LIVE_PAUSED);
    }

    @Test
    void aConnectorWhoseCheckThrowsIsDegradedAndStillServed() {
        SourceRegistry r = new SourceRegistry(List.of(new Sick()), props(), new JsonCodec()).healthCalls(ROOMY);
        assertThat(r.apply("notes", new SourcesProperties.ConnectorSettings("sick", true, List.of("note"), Map.of())).state()).isEqualTo("RUNNING");
        Health h = r.health("notes");
        assertThat(h.state()).isEqualTo(Health.State.DEGRADED);
        assertThat(h.reasons()).singleElement().asString().startsWith(HealthCalls.FAILED).contains("the index file is gone");
        assertThat(r.plugin("notes")).as("still registered and served").isPresent();
    }
}

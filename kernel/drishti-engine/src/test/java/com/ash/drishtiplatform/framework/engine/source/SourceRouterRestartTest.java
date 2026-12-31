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

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** QA2-202: a read of a kind whose connector is being restarted (its file swapped) waits for the new instance instead of "no source". */
@Tag("kernel")
class SourceRouterRestartTest {

    /** Holds the start of the instance of one {@code store} until the test releases it: the connector stays out of routing meanwhile. */
    record Gate(CountDownLatch entered, CountDownLatch release) {
        static Gate hold(String store) {
            Gate g = new Gate(new CountDownLatch(1), new CountDownLatch(1));
            GATES.put(store, g);
            return g;
        }
    }

    static final Map<String, Gate> GATES = new ConcurrentHashMap<>();

    /** Holds every trade; says which instance answered (its setting {@code store}). */
    public static final class Holder implements SourcePlugin {
        private String store = "?";

        public PluginManifest manifest() {
            return new PluginManifest("holder", "t", Set.of("trade"), SourceCapabilities.FETCH_ONLY);
        }

        public void start(SourceContext c) {
            store = c.setting("store", "-");
            Gate g = GATES.get(store);
            if (g != null) {
                g.entered().countDown();
                try {
                    g.release().await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.of(new EntityDocument(ref, DataNode.of(Map.of("store", store)), new Provenance("trade-endur", 1, Instant.now(), false)));
        }
    }

    private static SourcesProperties.ConnectorSettings cs(String store) {
        return new SourcesProperties.ConnectorSettings("holder", true, List.of("trade"), Map.of("store", store));
    }

    @Test
    void aReadDuringAConnectorFileSwapWaitsForTheNewConnector() throws Exception {
        var props = new SourcesProperties(Map.of("trade", "trade-endur"), null, Map.of("holder", new SourcesProperties.PluginSettings(false, Map.of())),
                Duration.ofSeconds(2), null, Map.of("trade-endur", cs("delta")), null, "off", null, Duration.ofMillis(600));
        SourceRegistry registry = new SourceRegistry(List.of(new Holder()), props, new JsonCodec());
        SourceRouter router = new SourceRouter(registry, props, Executors.newVirtualThreadPerTaskExecutor());
        EntityRef ref = EntityRef.of("trade", "1000001");
        assertThat(router.fetch(ref, AsOf.LATEST).join().data().get("store").asText()).isEqualTo("delta");

        Gate gate = Gate.hold("cassandra");
        Thread swap = Thread.ofVirtual().start(() -> registry.apply("trade-endur", cs("cassandra")));
        assertThat(gate.entered().await(10, TimeUnit.SECONDS)).as("the new instance is starting").isTrue();   // out of routing
        assertThat(registry.plugin("trade-endur")).isEmpty();
        assertThat(registry.restartingFor("trade", "trade-endur")).containsExactly("trade-endur");
        var read = router.fetch(ref, AsOf.LATEST);                                 // was 404 DRS-1002 "connector trade-endur is running"
        gate.release().countDown();
        EntityDocument d = read.join();
        assertThat(d.data().get("store").asText()).isEqualTo("cassandra");
        swap.join();
        assertThat(registry.restartingFor("trade", "trade-endur")).isEmpty();
        assertThat(router.fetch(ref, AsOf.LATEST).join().data().get("store").asText()).isEqualTo("cassandra");
    }

    @Test
    void aReadDuringTheRestartOfAConnectorThatNamesNoKindsWaitsForItToo() throws Exception {
        var samples = new SourcesProperties.ConnectorSettings("holder", true, List.of(), Map.of("store", "samples"));
        var props = new SourcesProperties(Map.of(), null, Map.of("holder", new SourcesProperties.PluginSettings(false, Map.of())),
                Duration.ofSeconds(2), null, Map.of("samples", samples), null, "off", null, Duration.ofMillis(600));
        SourceRegistry registry = new SourceRegistry(List.of(new Holder()), props, new JsonCodec());
        SourceRouter router = new SourceRouter(registry, props, Executors.newVirtualThreadPerTaskExecutor());
        EntityRef ref = EntityRef.of("trade", "1000001");
        assertThat(router.fetch(ref, AsOf.LATEST).join().data().get("store").asText()).isEqualTo("samples");
        Gate gate = Gate.hold("samples-2");
        Thread swap = Thread.ofVirtual().start(() -> registry.apply("samples", new SourcesProperties.ConnectorSettings("holder", true, List.of(),
                Map.of("store", "samples-2"))));
        assertThat(gate.entered().await(10, TimeUnit.SECONDS)).as("the new instance is starting").isTrue();   // out of routing
        assertThat(registry.connectorsStarting()).containsExactly("samples");
        assertThat(registry.restartingFor("trade", null)).containsExactly("samples");
        var read = router.fetch(ref, AsOf.LATEST);                                 // was 404 DRS-1001
        gate.release().countDown();
        assertThat(read.join().data().get("store").asText()).isEqualTo("samples-2");
        swap.join();
        assertThat(registry.connectorsStarting()).isEmpty();
    }
}

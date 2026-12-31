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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import com.ash.drishtiplatform.tools.concurrent.RetryPolicy;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Closing the registry while a retry is in flight: the work on the scheduler finishes (it is asked to stop, not interrupted), so an audit
 * write of that retry is not cut by a {@code ClosedByInterruptException} and logged as an ERROR at shutdown.
 */
@Tag("kernel")
class SourceRegistryCloseTest {

    static final CountDownLatch STARTED = new CountDownLatch(1);
    static final AtomicBoolean INTERRUPTED = new AtomicBoolean();
    static final AtomicBoolean FINISHED = new AtomicBoolean();

    /** Starts a piece of work on the scheduler that takes a while, the way a retry does. */
    public static final class Worker implements SourcePlugin {
        @Override
        public PluginManifest manifest() {
            return new PluginManifest("worker", "t", Set.of("note"), SourceCapabilities.FETCH_ONLY);
        }

        @Override
        public void start(SourceContext c) {
            c.scheduler().execute(() -> {
                STARTED.countDown();
                try {
                    Thread.sleep(600);
                    FINISHED.set(true);
                } catch (InterruptedException e) {
                    INTERRUPTED.set(true);
                }
            });
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }
    }

    @Test
    void closeLetsTheWorkInFlightFinishInsteadOfInterruptingIt() throws Exception {
        SourcesProperties props = new SourcesProperties(Map.of(), null, Map.of("worker", new SourcesProperties.PluginSettings(false, Map.of())),
                Duration.ofSeconds(1), null, Map.of(), null, "off", null, Duration.ZERO);
        SourceRegistry r = new SourceRegistry(List.of(new Worker()), props, new JsonCodec());
        r.apply("notes", new SourcesProperties.ConnectorSettings("worker", true, List.of("note"), Map.of()));
        assertThat(STARTED.await(5, TimeUnit.SECONDS)).as("the work is under way").isTrue();
        r.close();
        assertThat(INTERRUPTED).as("the work in flight was not interrupted").isFalse();
        assertThat(FINISHED).as("close waited for it").isTrue();
    }

    /** Remembers the scheduler its context handed out. */
    public static final class Clocked implements SourcePlugin {
        static final java.util.List<java.util.concurrent.ScheduledExecutorService> SEEN = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public PluginManifest manifest() {
            return new PluginManifest("clocked", "t", Set.of("note"), SourceCapabilities.FETCH_ONLY);
        }

        @Override
        public void start(SourceContext c) {
            SEEN.add(c.scheduler());
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }
    }

    @Test
    void eachConnectorGetsTheSchedulerOfTheServersClocksByNameOnceAndCloseShutsIt() throws Exception {
        SourcesProperties props = new SourcesProperties(Map.of(), null, Map.of("clocked", new SourcesProperties.PluginSettings(false, Map.of())),
                Duration.ofSeconds(1), null, Map.of(), null, "off", null, Duration.ZERO);
        java.util.List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.concurrent.ScheduledExecutorService own = java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
        SourceRegistry r = new SourceRegistry(List.of(new Clocked()), props, new JsonCodec(), RetryPolicy.defaults(), OfflineMode.OFF, (name, work) -> {
            asked.add(name);
            assertThat(work).as("the work runs on the registry's pool").isNotNull();
            return own;
        });
        r.apply("notes", new SourcesProperties.ConnectorSettings("clocked", true, List.of("note"), Map.of()));
        r.apply("notes", new SourcesProperties.ConnectorSettings("clocked", true, List.of("note"), Map.of("changed", "yes")));
        assertThat(Clocked.SEEN).isNotEmpty().allMatch(s -> s == own);
        assertThat(asked).as("one scheduler per connector name").containsExactly("notes");
        r.close();
        assertThat(own.isShutdown()).isTrue();
    }

    /** A connector that cannot start until the test says so; once the test arms it, a start blocks until it is released. */
    static final AtomicBoolean ARMED = new AtomicBoolean();
    static final AtomicInteger STARTS_WHILE_ARMED = new AtomicInteger();
    static final CountDownLatch IN_RETRY = new CountDownLatch(1);
    static final CountDownLatch RELEASE = new CountDownLatch(1);

    public static final class Failing implements SourcePlugin {
        @Override
        public PluginManifest manifest() {
            return new PluginManifest("failing", "t", Set.of("note"), SourceCapabilities.FETCH_ONLY);
        }

        @Override
        public void start(SourceContext c) {
            if (ARMED.get()) {
                STARTS_WHILE_ARMED.incrementAndGet();
                IN_RETRY.countDown();
                try {
                    RELEASE.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            throw new IllegalStateException("connection refused");
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }
    }

    @Test
    void closeDuringARetryPassStartsNoFurtherConnector() throws Exception {
        var s = new SourcesProperties.ConnectorSettings("failing", true, List.of("note"), Map.of());
        SourcesProperties props = new SourcesProperties(Map.of(), null, Map.of("failing", new SourcesProperties.PluginSettings(false, Map.of())),
                Duration.ofSeconds(1), null, Map.of("a", s, "b", s, "c", s), null, "off", null, Duration.ofSeconds(2));
        RetryPolicy fast = new RetryPolicy(true, Duration.ofMillis(100), 1.0, Duration.ofMillis(100), 0, 3);
        SourceRegistry r = new SourceRegistry(List.of(new Failing()), props, new JsonCodec(), fast);
        ARMED.set(true);                                              // the three are due together on the next pass; its first start blocks
        assertThat(IN_RETRY.await(10, TimeUnit.SECONDS)).as("a retry pass is under way").isTrue();
        Thread closer = new Thread(r::close);
        closer.start();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (closer.getState() != Thread.State.TIMED_WAITING && System.nanoTime() < deadline) {
            Thread.onSpinWait();                                      // close() has begun once it waits for the pass
        }
        assertThat(closer.getState()).as("close() waits for the pass").isEqualTo(Thread.State.TIMED_WAITING);
        RELEASE.countDown();
        closer.join(10_000);
        assertThat(closer.isAlive()).isFalse();
        assertThat(STARTS_WHILE_ARMED.get()).as("the pass stopped at close: no connector was started after it").isEqualTo(1);
    }
}

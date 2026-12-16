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
}

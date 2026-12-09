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
package com.ash.drishtiplatform.framework.server.caches;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.EngineHostSettings;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A squeezed or closed memory budget lets go (no thread per squeeze, no listener left on the JVM's collectors, nothing on the Notification Thread). */
@Tag("kernel")
class MemoryBudgetReleaseTest {

    private static final long MB = 1L << 20;

    private static MemoryBudget low() {
        return new MemoryBudget(0.35, Map.of(), 0.0001, 1536 * MB);       // any old-generation collection is over the line
    }

    private static boolean clears(WeakReference<?> ref, long millis) throws InterruptedException {
        long end = System.currentTimeMillis() + millis;
        while (ref.get() != null && System.currentTimeMillis() < end) {
            System.gc();
            Thread.sleep(50);
        }
        return ref.get() == null;
    }

    private static void collectUntilSqueezed(MemoryBudget b) throws InterruptedException {
        long end = System.currentTimeMillis() + 15_000;
        while (((Integer) b.describe().get("squeezes")) == 0 && System.currentTimeMillis() < end) {
            System.gc();
            Thread.sleep(50);
        }
        assertThat((Integer) b.describe().get("squeezes")).as("a collection over the line was seen").isGreaterThan(0);
    }

    @Test
    void aSqueezedBudgetIsCollectable() throws Exception {
        MemoryBudget b = low();
        b.watchHeap();
        collectUntilSqueezed(b);
        WeakReference<MemoryBudget> ref = new WeakReference<>(b);
        b = null;
        assertThat(clears(ref, 10_000)).as("no sleeping thread holds the budget").isTrue();
    }

    @Test
    void closeRemovesTheListeners() throws Exception {
        MemoryBudget b = low();
        b.watchHeap();
        b.engines(new MemoryBudget.Engines() {
            @Override public long usedBytes() { return 1; }
            @Override public List<Map<String, Object>> slices() { return List.of(Map.of("id", "e")); }
            @Override public long yieldWarm(long bytes) { return 0; }
        });
        collectUntilSqueezed(b);
        b.close();
        Thread.sleep(300);                                             // a squeeze already running may still count
        int before = (Integer) b.describe().get("squeezes");
        for (int i = 0; i < 5; i++) {
            System.gc();
            Thread.sleep(100);
        }
        assertThat((Integer) b.describe().get("squeezes")).isEqualTo(before);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> pools = (List<Map<String, Object>>) b.describe().get("pools");
        assertThat(pools).as("no engines, no pools").isEmpty();
        assertThat(b.closed()).isTrue();
    }

    @Test
    void squeezeDoesNotHoldTheNotificationThread() throws Exception {
        MemoryBudget b = new MemoryBudget(0.35, Map.of(), 0.85, 1000 * MB);
        AtomicInteger asked = new AtomicInteger();
        b.engines(new MemoryBudget.Engines() {
            @Override public long usedBytes() { return 0; }
            @Override public List<Map<String, Object>> slices() { return List.of(); }
            @Override public long yieldWarm(long bytes) {
                asked.incrementAndGet();
                try {
                    Thread.sleep(5_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return 0;
            }
        });
        long t0 = System.nanoTime();
        int started = 0;
        for (int i = 0; i < 10; i++) {
            started += b.collected(true, 990 * MB, 1000 * MB, 1_000 + i) ? 1 : 0;
        }
        assertThat((System.nanoTime() - t0) / 1_000_000).as("the caller never waits").isLessThan(100);
        assertThat(started).as("ten readings over the line start one squeeze").isEqualTo(1);
        Thread.sleep(200);
        assertThat(asked.get()).isEqualTo(1);
    }

    @Test
    void restoreStillHappensAfterTheQuietPeriod() {
        MemoryBudget b = new MemoryBudget(0.35, Map.of(), 0.85, 1000 * MB);
        long full = b.poolBytes("small");
        b.squeeze();
        assertThat(b.poolBytes("small")).isLessThan(full);
        assertThat(b.reading(MemoryBudget.Kind.FULL, 10 * MB, 1000 * MB, 1)).isFalse();
        assertThat(b.poolBytes("small")).as("the minute is not over: still halved").isLessThan(full);
    }

    @Test
    void closedBudgetsAndTheirEngineHostsClearWithTheirContexts(@TempDir Path root) throws Exception {
        List<WeakReference<Object>> refs = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Path dir = Files.createDirectories(root.resolve("c" + i));
            EngineHostSettings s = EngineHostSettings.of(k -> null, dir, Files.createDirectories(dir.resolve("config")), dir.resolve("data"));
            EngineHost host = new EngineHost(s, getClass().getClassLoader(), new EngineHost.Ports(null, null, null, null, null, null,
                    java.util.Set.of(), java.util.function.Function.identity(), id -> false, null));
            var ctx = new org.springframework.context.support.GenericApplicationContext();
            ctx.registerBean("budget", MemoryBudget.class, () -> {
                MemoryBudget b = low();
                b.watchHeap();
                b.engines(new MemoryBudget.Engines() {
                    @Override public long usedBytes() { return host.hashCode(); }
                    @Override public List<Map<String, Object>> slices() { return List.of(); }
                    @Override public long yieldWarm(long bytes) { return host.hashCode(); }
                });
                return b;
            }, bd -> ((org.springframework.beans.factory.support.AbstractBeanDefinition) bd).setDestroyMethodNames("close"));
            ctx.refresh();
            MemoryBudget b = ctx.getBean(MemoryBudget.class);
            collectUntilSqueezed(b);
            refs.add(new WeakReference<>(b));
            refs.add(new WeakReference<>(host));
            refs.add(new WeakReference<>(ctx));
            ctx.close();
        }
        for (WeakReference<Object> r : refs) {
            assertThat(clears(r, 15_000)).as("closed context, budget and engine host are collectable").isTrue();
        }
    }
}

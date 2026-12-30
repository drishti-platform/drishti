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
package com.ash.drishtiplatform.framework.server.live.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.ai.api.CallContext;
import com.ash.drishtiplatform.ai.api.McpClient;
import com.ash.drishtiplatform.ai.api.McpGateway;
import com.ash.drishtiplatform.ai.api.McpRegistry;
import com.ash.drishtiplatform.ai.api.McpServerConfig;
import com.ash.drishtiplatform.ai.api.McpTypes;
import com.ash.drishtiplatform.rachana.live.spi.LiveStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.Mockito;

/**
 * The races of the Java port of the feed (A6 review gate, fixes 1 to 4 and 7): a fake tool server whose reads block on a latch the test opens, a real
 * two-thread scheduler and a fixed clock. Nothing here is proved by a sleep: each case waits for the event it needs (a read entered, an answer given)
 * and then looks at what the feed did. The vectors run with no scheduler and cannot see any of this.
 */
@Tag("kernel")
@Timeout(value = 120, unit = TimeUnit.SECONDS)
class McpLiveStreamConcurrencyTest {

    private static final List<String> KEY = List.of("symbol");
    private final List<ScheduledThreadPoolExecutor> pools = new ArrayList<>();

    @AfterEach
    void stop() {
        pools.forEach(ScheduledThreadPoolExecutor::shutdownNow);
    }

    private ScheduledThreadPoolExecutor pool(int threads) {
        ScheduledThreadPoolExecutor s = new ScheduledThreadPoolExecutor(threads);
        s.setRemoveOnCancelPolicy(true);
        pools.add(s);
        return s;
    }

    /** A fake SAJHA tool: opens answer one row; reads block on {@link #gate} (when gated) and answer {@link #readAnswer}; every call is counted. */
    static final class Fake implements McpLiveStream.Tools {
        final AtomicInteger opens = new AtomicInteger();
        final AtomicInteger closes = new AtomicInteger();
        final AtomicInteger reads = new AtomicInteger();
        final AtomicInteger unheld = new AtomicInteger();              // reads that asked for no long poll
        final AtomicInteger inFlight = new AtomicInteger();
        final AtomicInteger maxInFlight = new AtomicInteger();
        final AtomicLong seq = new AtomicLong(1);
        final Semaphore entered = new Semaphore(0);                    // one permit per read that began
        final Semaphore gate = new Semaphore(0);                       // one permit lets one read answer
        final Semaphore answered = new Semaphore(0);                   // one permit per read that answered
        volatile boolean gated = true;
        volatile boolean holdOnlyLongPolls;                            // gate only the reads that ask for a long poll (wait_ms)
        volatile Supplier<Map<String, Object>> readAnswer = () -> Map.of("cursor", "c", "events", List.of());

        @Override
        public Map<String, Object> call(String tool, Map<String, Object> args) throws Exception {
            if (McpLiveStream.CLOSE_TOOL.equals(tool)) {
                closes.incrementAndGet();
                return Map.of();
            }
            if (McpLiveStream.READ_TOOL.equals(tool)) {
                reads.incrementAndGet();
                boolean held = args.containsKey("wait_ms");
                if (!held) {
                    unheld.incrementAndGet();
                }
                int n = inFlight.incrementAndGet();
                maxInFlight.accumulateAndGet(n, Math::max);
                entered.release();
                try {
                    if (gated && (!holdOnlyLongPolls || held)) {
                        gate.acquire();
                    }
                    return readAnswer.get();
                } finally {
                    inFlight.decrementAndGet();
                    answered.release();
                }
            }
            int id = opens.incrementAndGet();
            long s = seq.get();
            return Map.of("stream_id", "s" + id, "cursor", "c" + id, "total_keys", 1,
                    "rows", List.of(Map.of("key", "A", "seq", s, "data", Map.of("symbol", "A", "last", s))));
        }
    }

    private static McpLiveStream.Config config(double linger, int waitMs, double poll) {
        return new McpLiveStream.Config("fx_quotes_stream", Map.of(), KEY, List.of("symbol", "last"), 200, waitMs, poll, poll, 5.0, 30.0, 30.0, 30.0, linger);
    }

    /** A listener that counts what it hears. */
    static final class Rec implements LiveStream.Listener {
        final Semaphore upserts = new Semaphore(0);
        final AtomicInteger gaps = new AtomicInteger();

        @Override
        public void upsert(Map<String, Object> row, String position) {
            upserts.release();
        }

        @Override
        public void delete(List<Object> key, String position) {
            // not used here
        }

        @Override
        public void gap(String reason) {
            gaps.incrementAndGet();
        }

        @Override
        public void state(boolean up, String reason) {
            // not used here
        }

        boolean heardUpsert() throws InterruptedException {
            return upserts.tryAcquire(10, TimeUnit.SECONDS);
        }
    }

    private static boolean tryAcquire(Semaphore s) throws InterruptedException {
        return s.tryAcquire(10, TimeUnit.SECONDS);
    }

    /** The chains the scheduler holds: tasks running or waiting for their turn (a feed with one chain is one of them, never two). */
    private static int chains(ScheduledThreadPoolExecutor s) {
        return s.getActiveCount() + s.getQueue().size();
    }

    // (a) stop then subscribe while a read is blocked: one chain afterwards, never two reads at once
    @Test
    void aStopAndAStartWhileAReadIsOutLeaveOneChain() throws Exception {
        Fake fake = new Fake();
        ScheduledThreadPoolExecutor s = pool(2);
        McpLiveStream stream = new McpLiveStream(fake, config(60, 15000, 0.05), new McpLiveStream.Waiters(4), () -> 1000.0, s);
        stream.subscribe(new Rec());
        assertThat(tryAcquire(fake.entered)).as("the first read began").isTrue();
        stream.stop();
        stream.subscribe(new Rec());
        fake.gate.release();                                                // the old read answers: it is dropped
        assertThat(tryAcquire(fake.entered)).as("the new chain reads again").isTrue();
        long over = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);       // the dropped read's task may still be on its way out of its thread
        while (chains(s) > 1 && System.nanoTime() < over) {
            Thread.sleep(1);
        }
        int most = 0;
        for (int i = 0; i < 300; i++) {                                     // sampled while the new read is blocked: a second chain would stay
            most = Math.max(most, chains(s));
            Thread.sleep(1);
        }
        assertThat(most).as("chains in the scheduler (running or waiting)").isEqualTo(1);
        assertThat(fake.opens.get()).as("the stopped feed opened again once").isEqualTo(2);
        assertThat(fake.closes.get()).as("and its first subscription was closed").isEqualTo(1);
        for (int i = 0; i < 10; i++) {                                      // each release answers one read and makes one more
            int before = fake.reads.get();
            fake.gate.release();
            assertThat(tryAcquire(fake.entered)).isTrue();
            assertThat(fake.reads.get() - before).as("reads made for one answer").isEqualTo(1);
        }
        assertThat(fake.maxInFlight.get()).as("reads in flight at once").isEqualTo(1);
        stream.stop();
    }

    // (b) the linger's closer racing a reader that comes back: the reader always hears the feed
    @Test
    void aReaderComingBackWhileTheLingerCloses200TimesAlwaysHearsTheFeed() throws Exception {
        Fake fake = new Fake();
        fake.gated = false;
        fake.readAnswer = () -> {
            long n = fake.seq.incrementAndGet();
            return Map.of("cursor", "c", "events", List.of(Map.of("seq", n, "data", Map.of("symbol", "A", "last", n))));
        };
        ScheduledThreadPoolExecutor s = pool(2);
        for (int i = 0; i < 200; i++) {
            McpLiveStream stream = new McpLiveStream(fake, config(0, 0, 0.001), new McpLiveStream.Waiters(4), () -> 1000.0, s);
            Rec first = new Rec();
            AutoCloseable c0 = stream.subscribe(first);
            assertThat(first.heardUpsert()).as("round " + i + ": the first reader hears the feed").isTrue();
            CyclicBarrier barrier = new CyclicBarrier(2);
            Thread closer = new Thread(() -> {
                try {
                    barrier.await();
                    c0.close();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            closer.start();
            barrier.await();
            Rec second = new Rec();
            stream.subscribe(second);
            assertThat(second.heardUpsert()).as("round " + i + ": the reader that came back hears the feed").isTrue();
            closer.join();
            stream.stop();
        }
    }

    // (c) stop while a read is blocked, then it answers with a gap: nothing is opened, nothing applied
    @Test
    void aReadAnsweredAfterTheStopIsDroppedAndOpensNothing() throws Exception {
        Fake fake = new Fake();
        ScheduledThreadPoolExecutor s = pool(2);
        McpLiveStream stream = new McpLiveStream(fake, config(60, 15000, 0.05), new McpLiveStream.Waiters(4), () -> 1000.0, s);
        AutoCloseable reader = stream.subscribe(new Rec());
        assertThat(tryAcquire(fake.entered)).isTrue();
        assertThat(fake.opens.get()).isEqualTo(1);
        fake.readAnswer = () -> Map.of("gap", true, "cursor", "c");
        stream.stop();
        fake.gate.release();
        assertThat(tryAcquire(fake.answered)).as("the read answered").isTrue();
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (chains(s) > 0 && System.nanoTime() < end) {
            Thread.onSpinWait();
        }
        assertThat(chains(s)).as("the old chain ended").isZero();
        assertThat(fake.opens.get()).as("no subscription opened after the stop").isEqualTo(1);
        assertThat(fake.closes.get()).isEqualTo(1);
        assertThat(stream.feed().state()).isNotEqualTo("live");
        reader.close();
        assertThat(stream.idle()).as("closed, and no reader").isTrue();
    }

    // (c) with McpFeeds: a close that blocks never holds up the feeds of the other tables
    @Test
    void aBlockedCloseOfAChangedFeedNeverHoldsTheMonitor() throws Exception {
        Map<String, String> settings = new java.util.LinkedHashMap<>(McpFeedsTest.settings("true", "fx-quotes", "rates"));
        settings.put("streams.max-feeds", "4");
        CountDownLatch closeEntered = new CountDownLatch(1);
        CountDownLatch closeMayEnd = new CountDownLatch(1);
        McpGateway g = Mockito.mock(McpGateway.class);
        McpRegistry reg = Mockito.mock(McpRegistry.class);
        Mockito.when(g.registry()).thenReturn(reg);
        McpServerConfig[] cfg = {new McpServerConfig("sajha", "streamable-http", true, "https://sajha.example", Map.of(), null, List.of(), settings)};
        Mockito.when(reg.entries()).thenAnswer(x -> List.of(new McpRegistry.Entry(cfg[0], Mockito.mock(McpClient.class), null, null)));
        Mockito.when(g.callTool(Mockito.any(CallContext.class), Mockito.anyString(), Mockito.anyString(), Mockito.anyMap())).thenAnswer(x -> {
            String tool = x.getArgument(2);
            if (McpLiveStream.CLOSE_TOOL.equals(tool)) {
                closeEntered.countDown();
                closeMayEnd.await();
                return new McpTypes.Result("{}", false);
            }
            if (McpLiveStream.READ_TOOL.equals(tool)) {
                return new McpTypes.Result("{\"cursor\":\"c\",\"events\":[]}", false);
            }
            return new McpTypes.Result("{\"stream_id\":\"s\",\"cursor\":\"c\",\"total_keys\":0,\"rows\":[]}", false);
        });
        ScheduledThreadPoolExecutor sch = pool(4);
        McpFeeds f = new McpFeeds(() -> g, true, () -> 1000.0, sch);
        f.snapshot("mcp:fx-quotes", KEY, List.of("symbol", "last")).read(null, r -> { });
        Map<String, String> changed = new java.util.LinkedHashMap<>(settings);
        changed.put("streams.poll", "300ms");                                   // the declaration changed: the old feed is closed, a new one opens
        cfg[0] = new McpServerConfig("sajha", "streamable-http", true, "https://sajha.example", Map.of(), null, List.of(), changed);
        CompletableFuture<LiveStream> reopened = CompletableFuture.supplyAsync(() -> f.stream("mcp:fx-quotes", KEY, List.of("symbol", "last")));
        assertThat(closeEntered.await(10, TimeUnit.SECONDS)).as("the old feed's close began").isTrue();
        assertThat(reopened.get(10, TimeUnit.SECONDS)).as("the feed was replaced while its old close is out").isNotNull();
        assertThat(CompletableFuture.supplyAsync(() -> f.feed("mcp:rates")).get(10, TimeUnit.SECONDS).state()).as("another feed answers meanwhile").isNotNull();
        assertThat(CompletableFuture.supplyAsync(f::feeds).get(10, TimeUnit.SECONDS)).isNotNull();
        closeMayEnd.countDown();
        f.close();
    }

    // (d) more live feeds than long-poll slots: the one without a slot reads on the poll interval, never in a tight loop
    @Test
    void aFeedWithoutALongPollSlotReadsOnTheIntervalNotInATightLoop() throws Exception {
        Fake fake = new Fake();
        fake.holdOnlyLongPolls = true;                                       // long polls wait for the test; a read with no wait_ms answers at once
        double poll = 0.05;
        long t0 = System.nanoTime();
        McpLiveStream.Waiters waiters = new McpLiveStream.Waiters(4);
        ScheduledThreadPoolExecutor s = pool(8);
        List<McpLiveStream> streams = new CopyOnWriteArrayList<>();
        for (int i = 0; i < 5; i++) {
            McpLiveStream st = new McpLiveStream(fake, config(60, 15000, poll), waiters, () -> 1000.0, s);
            st.subscribe(new Rec());
            streams.add(st);
        }
        for (int i = 0; i < 4; i++) {
            assertThat(tryAcquire(fake.entered)).as("four long polls are held").isTrue();
        }
        assertThat(tryAcquire(fake.entered)).as("the fifth reads without a slot").isTrue();
        Thread.sleep(600);
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
        int unheld = fake.unheld.get();
        assertThat(unheld).as("reads of the fifth feed in " + elapsedMs + " ms").isGreaterThan(0)
                .isLessThanOrEqualTo((int) Math.ceil(elapsedMs / (poll * 1000.0)) + 1);
        fake.gated = false;
        fake.gate.release(100);
        streams.forEach(McpLiveStream::stop);
    }
}

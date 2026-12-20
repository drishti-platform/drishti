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
package com.ash.drishtiplatform.framework.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.identity.content.ContentStore;
import com.ash.drishtiplatform.framework.identity.content.FileContentStore;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** The audit trail's group commit: many callers, few puts; every event stored once and in the chain, whatever fails or writes in between. */
@Tag("kernel")
@Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ContentAuditLogGroupTest {

    @TempDir Path root;

    /** A store over the same files with a put that takes time, counts, and can be interfered with before or after it. */
    private final class Store implements ContentStore {
        final ContentStore files = new FileContentStore(root);
        final AtomicInteger segmentPuts = new AtomicInteger();
        final AtomicInteger headPuts = new AtomicInteger();
        volatile long putMillis;
        volatile Consumer<String> before = k -> { };

        @Override
        public Optional<Item> get(String key) {
            return files.get(key);
        }

        @Override
        public String put(String key, byte[] bytes, String expectedVersion) {
            (key.startsWith(ContentAuditLog.HEADS) ? headPuts : segmentPuts).incrementAndGet();
            before.accept(key);
            if (putMillis > 0) {
                try {
                    Thread.sleep(putMillis);
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            }
            return files.put(key, bytes, expectedVersion);
        }

        @Override
        public List<String> list(String prefix) {
            return files.list(prefix);
        }

        @Override
        public boolean delete(String key, String expectedVersion) {
            return files.delete(key, expectedVersion);
        }

        @Override
        public Changes changes(long since) {
            return files.changes(since);
        }

        @Override
        public String root() {
            return files.root();
        }
    }

    private static AuditLog.Event at(String at, String detail) {
        return new AuditLog.Event(Instant.parse(at), "ann", "data.view", "trade", detail);
    }

    private List<String> details() {
        return new ContentAuditLog(new FileContentStore(root), "reader").recent(100_000, null).stream().map(AuditLog.Event::detail).toList();
    }

    private static String[] numbers(int n) {
        return IntStream.range(0, n).mapToObj(String::valueOf).toArray(String[]::new);
    }

    /** Runs {@code n} callers at once; what each threw (none: an empty list). */
    private static List<Throwable> atOnce(int n, java.util.function.IntConsumer work) throws InterruptedException {
        List<Throwable> failed = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch go = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int me = i;
            threads.add(Thread.ofVirtual().start(() -> {
                try {
                    go.await();
                    work.accept(me);
                } catch (Throwable e) {
                    failed.add(e);
                }
            }));
        }
        go.countDown();
        for (Thread t : threads) {
            t.join();
        }
        return failed;
    }

    @Test
    void twoHundredCallersAtOnceShareAFewPutsAndEveryEventIsStoredWhenItsCallerReturns() throws Exception {
        Store store = new Store();
        store.putMillis = 20;
        ContentAuditLog log = new ContentAuditLog(store, "node-a");
        List<String> missing = Collections.synchronizedList(new ArrayList<>());
        assertThat(atOnce(200, i -> {
            log.record("ann", "data.view", "trade", String.valueOf(i));
            if (store.list(ContentAuditLog.ROOT).stream().noneMatch(k -> store.get(k).orElseThrow().text().contains("\"detail\":\"" + i + "\""))) {
                missing.add(String.valueOf(i));
            }
        })).isEmpty();
        assertThat(missing).as("returned before its event was stored").isEmpty();
        assertThat(store.segmentPuts.get()).isLessThanOrEqualTo(20);
        assertThat(store.headPuts.get()).isLessThanOrEqualTo(20);
        assertThat(details()).containsExactlyInAnyOrder(numbers(200));
        assertThat(log.verify(10)).isEmpty();
    }

    @Test
    void aFailedSegmentPutReachesEveryCallerOfItsGroupAndTheNextEventsAreWritten() throws Exception {
        Store store = new Store();
        ContentAuditLog log = new ContentAuditLog(store, "node-a");
        log.record("ann", "a", "s", "first");
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger segments = new AtomicInteger();
        store.before = k -> {
            if (k.startsWith(ContentAuditLog.ROOT)) {
                int n = segments.incrementAndGet();
                if (n == 1) {
                    held.countDown();
                    try {
                        release.await();
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                } else if (n == 2) {
                    throw new IllegalStateException("the disk is full");
                }
            }
        };
        Thread holder = Thread.ofVirtual().start(() -> log.record("ann", "a", "s", "holder"));
        held.await();
        List<Throwable> failed = Collections.synchronizedList(new ArrayList<>());
        List<Thread> group = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            group.add(Thread.ofPlatform().start(() -> {
                try {
                    log.record("ann", "a", "s", "lost");
                } catch (Throwable e) {
                    failed.add(e);
                }
            }));
        }
        for (Thread t : group) {                                            // all five wait while the first put is held: one group
            while (t.getState() != Thread.State.WAITING) {
                Thread.sleep(1);
            }
        }
        release.countDown();
        holder.join();
        for (Thread t : group) {
            t.join();
        }
        assertThat(failed).hasSize(5).allSatisfy(e -> assertThat(e).hasMessage("the disk is full"));
        log.record("ann", "a", "s", "after");
        assertThat(details()).containsExactlyInAnyOrder("first", "holder", "after");
        assertThat(log.verify(10)).isEmpty();
    }

    /** An Error (here: no memory) goes to the caller that was writing; the others of its group are told, and nobody waits for ever. */
    @Test
    void anErrorInAWriteReachesItsWriterTheOthersOfTheGroupAreToldAndTheNextEventIsWritten() throws Exception {
        Store store = new Store();
        ContentAuditLog log = new ContentAuditLog(store, "node-a");
        log.record("ann", "a", "s", "first");
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger segments = new AtomicInteger();
        store.before = k -> {
            if (k.startsWith(ContentAuditLog.ROOT)) {
                int n = segments.incrementAndGet();
                if (n == 1) {
                    held.countDown();
                    try {
                        release.await();
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                } else if (n == 2) {
                    throw new OutOfMemoryError("made by the test");
                }
            }
        };
        Thread holder = Thread.ofVirtual().start(() -> log.record("ann", "a", "s", "holder"));
        held.await();
        List<Throwable> failed = Collections.synchronizedList(new ArrayList<>());
        List<Thread> group = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            group.add(Thread.ofPlatform().start(() -> {
                try {
                    log.record("ann", "a", "s", "lost");
                } catch (Throwable e) {
                    failed.add(e);
                }
            }));
        }
        for (Thread t : group) {                                            // all five wait while the first put is held: one group
            while (t.getState() != Thread.State.WAITING) {
                Thread.sleep(1);
            }
        }
        release.countDown();
        holder.join();
        for (Thread t : group) {
            t.join();
        }
        assertThat(failed).hasSize(5);
        assertThat(failed).filteredOn(OutOfMemoryError.class::isInstance).as("the writer").hasSize(1);
        assertThat(failed).filteredOn(IllegalStateException.class::isInstance).as("the others").hasSize(4)
                .allSatisfy(e -> assertThat(e).hasMessage("the audit trail was not written: the write of 5 events broke off"));
        log.record("ann", "a", "s", "after");
        assertThat(details()).containsExactlyInAnyOrder("first", "holder", "after");
        assertThat(log.verify(10)).isEmpty();
    }

    @Test
    void aHeadPutThatFailsAfterItsSegmentWasStoredLeavesAChainTheNextEventContinues() {
        Store store = new Store();
        ContentAuditLog log = new ContentAuditLog(store, "node-a");
        log.record("ann", "a", "s", "1");
        AtomicInteger once = new AtomicInteger();
        store.before = k -> {
            if (k.startsWith(ContentAuditLog.HEADS) && once.getAndIncrement() == 0) {
                throw new IllegalStateException("gone");
            }
        };
        assertThatThrownBy(() -> log.record("ann", "a", "s", "2")).hasMessage("gone");
        log.record("ann", "a", "s", "3");
        assertThat(details()).containsExactlyInAnyOrder("1", "2", "3");
        assertThat(log.verify(10)).isEmpty();
    }

    @Test
    void anotherProcessOfTheSameNodeInBetweenNeitherLosesNorDoublesAnEvent() {
        for (String between : List.of(ContentAuditLog.ROOT, ContentAuditLog.HEADS)) {
            Store store = new Store();
            String node = between.equals(ContentAuditLog.ROOT) ? "node-s" : "node-h";
            ContentAuditLog mine = new ContentAuditLog(store, node);
            ContentAuditLog other = new ContentAuditLog(new FileContentStore(root), node);
            mine.record("ann", "a", "s", node + "1");
            other.record("ann", "a", "s", node + "2");
            AtomicInteger once = new AtomicInteger();
            store.before = k -> {
                if (k.startsWith(between) && once.getAndIncrement() == 0) {
                    other.record("ann", "a", "s", node + "3");
                }
            };
            mine.record("ann", "a", "s", node + "4");
            other.record("ann", "a", "s", node + "5");
            assertThat(details().stream().filter(d -> d.startsWith(node))).containsExactlyInAnyOrder(node + "1", node + "2", node + "3", node + "4", node + "5");
            assertThat(mine.verify(10)).as("another writer before the put of " + between).isEmpty();
        }
    }

    @Test
    void aGroupOverMidnightAndOverTheSegmentSizeLandsInTheRightSegments() throws Exception {
        Store store = new Store();
        store.putMillis = 100;
        ContentAuditLog log = new ContentAuditLog(store, "node-a");
        List<Thread> threads = new ArrayList<>();
        String big = "x".repeat(200_000);
        List<AuditLog.Event> events = List.of(at("2026-10-07T23:00:00Z", "0" + big), at("2026-10-07T23:10:00Z", "1" + big), at("2026-10-07T23:20:00Z", "2" + big),
                at("2026-10-07T23:59:59.999Z", "3"), at("2026-10-08T00:00:00Z", "4"), at("2026-10-08T00:00:01Z", "5"));
        for (AuditLog.Event e : events) {                                   // queued in this order behind the first one's put
            Thread t = Thread.ofPlatform().start(() -> log.recordAt(e));
            threads.add(t);
            while (t.getState() != Thread.State.WAITING && t.getState() != Thread.State.TIMED_WAITING && t.isAlive()) {
                Thread.sleep(1);
            }
        }
        for (Thread t : threads) {
            t.join();
        }
        assertThat(store.list(ContentAuditLog.ROOT)).containsExactly("audit/2026-10-07/node-a-0000.jsonl", "audit/2026-10-07/node-a-0001.jsonl", "audit/2026-10-08/node-a-0000.jsonl");
        assertThat(store.get("audit/2026-10-07/node-a-0001.jsonl").orElseThrow().text().lines()).singleElement().asString().contains("\"detail\":\"3\"", "\"n\":4");
        assertThat(store.get("audit/2026-10-08/node-a-0000.jsonl").orElseThrow().text().lines()).hasSize(2);
        assertThat(log.verify(10)).isEmpty();
        assertThat(store.headPuts.get()).as("one head put for the first, one for the group").isEqualTo(2);
    }

    @Test
    void aLineOfYesterdayWrittenAfterTodaysFirstKeepsItsTimeAndTheChainAlsoAfterARestart() {
        Store store = new Store();
        ContentAuditLog log = new ContentAuditLog(store, "node-a");
        log.recordAll(List.of(at("2026-10-07T23:59:50Z", "1"), at("2026-10-07T23:59:59Z", "2"), at("2026-10-08T00:00:01Z", "3")));
        log.recordAll(List.of(at("2026-10-07T23:59:58Z", "late"), at("2026-10-08T00:00:02Z", "4")));
        assertThat(log.verify(10)).isEmpty();
        ContentAuditLog restarted = new ContentAuditLog(store, "node-a");
        restarted.recordAll(List.of(at("2026-10-07T23:59:57Z", "later")));
        restarted.recordAt(at("2026-10-06T12:00:00Z", "a clock set back"));
        restarted.recordAt(at("2026-10-08T00:00:03Z", "5"));
        assertThat(restarted.verify(10)).isEmpty();
        assertThat(store.list(ContentAuditLog.ROOT)).containsExactly("audit/2026-10-07/node-a-0000.jsonl", "audit/2026-10-08/node-a-0000.jsonl");
        assertThat(details()).as("each with its own day, newest first").containsExactly("5", "4", "3", "2", "late", "later", "1", "a clock set back");
        assertThat(log.recent(5, null)).extracting(AuditLog.Event::at).last().isEqualTo(Instant.parse("2026-10-07T23:59:58Z"));
    }

    @Test
    void aSecondProcessOfTheNodeThatOpenedTheNewDayKeepsTheFirstOneOutOfYesterday() {
        ContentAuditLog mine = new ContentAuditLog(new Store(), "node-a");
        ContentAuditLog other = new ContentAuditLog(new FileContentStore(root), "node-a");
        mine.recordAt(at("2026-10-07T23:59:50Z", "1"));
        other.recordAt(at("2026-10-08T00:00:01Z", "2"));
        mine.recordAt(at("2026-10-07T23:59:58Z", "3"));
        assertThat(mine.verify(10)).isEmpty();
        assertThat(details()).containsExactly("2", "3", "1");
    }

    @Test
    void anEventThatCannotBeALineFailsItsOwnCallerOnly() throws Exception {
        Store store = new Store();
        store.putMillis = 5;
        ContentAuditLog log = new ContentAuditLog(store, "node-a");
        List<Throwable> failed = atOnce(50, i -> log.recordAt(i == 25 ? new AuditLog.Event(null, "ann", "a", "s", "bad") : at("2026-10-07T10:00:00Z", String.valueOf(i))));
        assertThat(failed).singleElement().isInstanceOf(NullPointerException.class);
        assertThat(details()).hasSize(49).doesNotContain("bad");
        assertThat(log.verify(10)).isEmpty();
    }

    @Test
    void moreThanOneGroupsLimitWaitingIsWrittenInSeveralTurns() throws Exception {
        Store store = new Store();
        store.putMillis = 50;
        ContentAuditLog log = new ContentAuditLog(store, "node-a");
        int n = 2 * ContentAuditLog.GROUP + 200;
        assertThat(atOnce(n, i -> log.record("ann", "a", "s", String.valueOf(i)))).isEmpty();
        assertThat(store.segmentPuts.get()).isBetween(3, 30);
        assertThat(details()).containsExactlyInAnyOrder(numbers(n));
        assertThat(log.verify(10)).isEmpty();
    }
}

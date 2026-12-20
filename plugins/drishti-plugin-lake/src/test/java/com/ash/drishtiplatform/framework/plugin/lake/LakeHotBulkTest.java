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
package com.ash.drishtiplatform.framework.plugin.lake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.BulkRead;
import com.ash.drishtiplatform.api.BulkRequest;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.engine.DoubleVectors;
import com.ash.drishtiplatform.api.hot.HotAccess;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotStamp;
import com.ash.drishtiplatform.api.hot.HotStamping;
import com.ash.drishtiplatform.api.hot.HotTarget;
import com.ash.drishtiplatform.api.hot.HotView;
import com.ash.drishtiplatform.api.hot.Tier;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * H7: the lake plugin's {@code bulk} on a hot date (views over the mapped {@code arrow-day-1} entry) answers exactly what the default answer
 * (from {@code columns} and {@code vectors}) gives, on every store a test can start; the hot answer holds no heap copy of a vector column
 * (direct buffers over the mapping), is bounded by its lease, and the entries are byte-identical across stores.
 */
@Tag("kernel")
class LakeHotBulkTest {
    private static final List<String> PATHS = List.of("DESK", "QTY", "NS");
    static final BulkRequestFactory ASK = d -> new BulkRequest(LakeSourceParityTest.KIND, AsOf.of(d), PATHS, List.of("SCEN"), null, null);

    interface BulkRequestFactory {
        BulkRequest at(LocalDate d);
    }

    /** The node's hot memory in miniature: builds the target's file once per digest, maps it read-only, leases it. */
    static final class TestHot implements HotAccess {
        final Path dir;
        final Map<String, HotSpec> specs = new HashMap<>();
        final AtomicInteger builds = new AtomicInteger();
        final Map<String, Path> files = new TreeMap<>();
        final AtomicInteger open = new AtomicInteger();

        TestHot(Path dir) {
            this.dir = dir;
        }

        @Override
        public HotTarget register(HotSpec spec) {
            specs.put(spec.target(), spec);
            return new HotTarget(spec.target(), spec.module());
        }

        /** The file served per target and date with the digest it was made for: like the node's hot memory it is served until somebody has it made again. */
        private record Served(Path file, String digest, String stamps) {}

        private final Map<String, Served> served = new java.util.concurrent.ConcurrentHashMap<>();
        /** The times a date was asked to be made again. */
        final AtomicInteger renewals = new AtomicInteger();
        /** False: a date asked to be made again is not (a builder that is behind, or a build that fails). */
        volatile boolean renews = true;

        private synchronized Served make(String target, LocalDate date) throws IOException {
            HotSpec spec = specs.get(target);
            Map<String, String> stamps = ((HotStamping) spec.builder()).dayStamps(date);
            HotInputs in = new HotInputs(target, date, stamps, Map.of());
            String digest = spec.builder().inputsDigest(in);
            Path file = dir.resolve(target + "-" + date + "-" + digest + ".hot");
            if (!Files.exists(file)) {
                spec.builder().build(in, file);
                builds.incrementAndGet();
            }
            files.put(target + " " + date, file);
            Served now = new Served(file, digest, String.join(",", stamps.values()));
            served.put(target + " " + date, now);
            return now;
        }

        @Override
        public HotLease lease(String target, LocalDate date, String variant) throws IOException {
            HotSpec spec = specs.get(target);
            Served was = served.get(target + " " + date);
            Served now = was != null && Files.exists(was.file()) ? was : make(target, date);
            Path file = now.file();
            HotView view;
            try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
                java.nio.MappedByteBuffer m = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size());
                view = spec.builder().open(file, f -> new com.ash.drishtiplatform.api.hot.HotMapping(m, () -> { }));
            }
            open.incrementAndGet();
            HotStamp stamp = new HotStamp(now.stamps(), Instant.now(), Instant.now(), Instant.now(), now.digest());
            return new HotLease() {
                @Override
                public HotStamp stamp() {
                    return stamp;
                }

                @Override
                public Tier tier() {
                    return Tier.MAPPED;
                }

                @Override
                public <V extends HotView> V view(Class<V> type) {
                    return type.cast(view);
                }

                @Override
                public void close() {
                    open.decrementAndGet();
                }
            };
        }

        @Override
        public CompletableFuture<HotStamp> warm(String target, LocalDate date, String variant) {
            renewals.incrementAndGet();
            if (!renews) {
                return CompletableFuture.failedFuture(new IOException("not made again in this test"));
            }
            try {
                Served now = make(target, date);
                return CompletableFuture.completedFuture(new HotStamp(now.stamps(), Instant.now(), Instant.now(), Instant.now(), now.digest()));
            } catch (IOException e) {
                return CompletableFuture.failedFuture(e);
            }
        }
    }

    /** The plugin's context, with {@code hot} answered (or not). */
    static void useHot(LakeSourcePlugin p, SourceContext original, HotAccess hot) {
        p.context = (SourceContext) Proxy.newProxyInstance(SourceContext.class.getClassLoader(), new Class<?>[] {SourceContext.class}, (proxy, m, args) -> {
            if (m.getName().equals("hot") && m.getParameterCount() == 0) {
                return Optional.ofNullable(hot);
            }
            try {
                return m.invoke(original, args);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause();
            }
        });
    }

    private static Map<String, Object> rowsOf(BulkRead b) {
        Map<String, Object> out = new TreeMap<>();
        DoubleVectors v = b.doubles("SCEN");
        for (int i = 0; i < b.rows(); i++) {
            Map<String, Object> r = new TreeMap<>();
            for (String c : PATHS) {
                r.put(c, b.columns().isNull(c, i) ? "null" : b.columns().carrier(c) == com.ash.drishtiplatform.api.engine.ColumnSchema.Carrier.TEXT
                        ? b.columns().text(c, i) : (Object) b.columns().numbers(c).get(i));
            }
            if (v.length(i) < 0) {
                r.put("SCEN", "none");
            } else {
                double[] x = new double[v.length(i)];
                for (int j = 0; j < x.length; j++) {
                    x[j] = v.value(i, j);
                }
                r.put("SCEN", java.util.Arrays.toString(x));
            }
            out.put(b.id(i), r);
        }
        return out;
    }

    @ParameterizedTest
    @ValueSource(strings = {"delta", "iceberg", "files"})
    void hotAnswerEqualsTheDefaultAnswerOnEveryDate(String store) throws Exception {
        LakeSourcePlugin p = LakeSourceParityTest.plugin(store);
        SourceContext original = p.context;
        Path dir = Files.createTempDirectory("hot-" + store);
        TestHot hot = new TestHot(dir);
        try {
            for (LocalDate d : List.of(LakeSourceParityTest.D1, LakeSourceParityTest.D2, LakeSourceParityTest.D3)) {
                useHot(p, original, null);
                Map<String, Object> cold;
                try (BulkRead c = p.bulk(ASK.at(d)).orElseThrow()) {
                    assertThat(c.stamp()).as("the default answer carries no hot stamp").isNull();
                    cold = rowsOf(c);
                }
                useHot(p, original, hot);
                try (BulkRead h = p.bulk(ASK.at(d)).orElseThrow()) {
                    assertThat(h.stamp()).as("a hot answer carries its stamp").isNotNull();
                    assertThat(h.businessDate()).isEqualTo(d);
                    assertThat(rowsOf(h)).as(store + " " + d + ": hot equals the default").isEqualTo(cold);
                    assertThat(hot.open.get()).as("the lease is held while the answer is open").isEqualTo(1);
                }
                assertThat(hot.open.get()).as("closing the answer releases the lease").isZero();
            }
            assertThat(hot.builds.get()).as("one build per date").isEqualTo(3);
            useHot(p, original, hot);
            try (BulkRead again = p.bulk(ASK.at(LakeSourceParityTest.D2)).orElseThrow()) {
                assertThat(again.rows()).isPositive();
            }
            assertThat(hot.builds.get()).as("a second lease reuses the file (same digest)").isEqualTo(3);
        } finally {
            p.context = original;
        }
    }

    @Test
    void theHotPathHoldsNoHeapCopyOfAVectorColumnAndIsBoundedByItsLease() throws Exception {
        LakeSourcePlugin p = LakeSourceParityTest.plugin("delta");
        SourceContext original = p.context;
        TestHot hot = new TestHot(Files.createTempDirectory("hot-stop"));
        useHot(p, original, hot);
        try {
            BulkRead b = p.bulk(ASK.at(LakeSourceParityTest.D3)).orElseThrow();
            DoubleVectors v = b.doubles("SCEN");
            assertThat(v.rows()).isEqualTo(10);
            for (int i = 0; i < v.rows(); i++) {
                if (v.length(i) > 0) {
                    assertThat(v.row(i).isDirect()).as("vector row " + i + " is a view over the mapping, not a heap array").isTrue();
                }
            }
            assertThat(b.columns().numbers("QTY").isDirect()).as("a number column is a view over the mapping").isTrue();
            assertThat(b.columns().numbers("QTY").hasArray()).isFalse();
            b.close();
            assertThatThrownBy(() -> v.row(0)).as("a view is unusable after the lease closes").hasMessageContaining("ENG-5024");
            assertThatThrownBy(() -> b.columns().numbers("QTY")).hasMessageContaining("ENG-5024");
        } finally {
            p.context = original;
        }
    }

    @Test
    void sourceEntriesAreByteIdenticalAcrossStores() throws Exception {
        Map<String, Map<String, byte[]>> byStore = new TreeMap<>();
        for (String store : List.of("delta", "iceberg", "files")) {
            LakeSourcePlugin p = LakeSourceParityTest.plugin(store);
            SourceContext original = p.context;
            TestHot hot = new TestHot(Files.createTempDirectory("hot-bytes-" + store));
            useHot(p, original, hot);
            try {
                Map<String, byte[]> bytes = new TreeMap<>();
                for (LocalDate d : List.of(LakeSourceParityTest.D1, LakeSourceParityTest.D2, LakeSourceParityTest.D3)) {
                    p.bulk(ASK.at(d)).orElseThrow().close();
                }
                for (Map.Entry<String, Path> e : hot.files.entrySet()) {
                    bytes.put(e.getKey().substring(e.getKey().indexOf(' ') + 1), Files.readAllBytes(e.getValue()));
                }
                byStore.put(store, bytes);
            } finally {
                p.context = original;
            }
        }
        assertThat(byStore.get("delta")).hasSize(3);
        for (String store : List.of("iceberg", "files")) {
            for (String date : byStore.get("delta").keySet()) {
                assertThat(byStore.get(store).get(date)).as(store + " " + date + " equals Delta's entry").isEqualTo(byStore.get("delta").get(date));
            }
        }
    }

    @Test
    void aLakeInMemoryAndAReadWithoutHotMemoryAreAnsweredCold() throws Exception {
        LakeSourcePlugin mem = LakeSourceParityTest.plugin("memory");
        SourceContext original = mem.context;
        TestHot hot = new TestHot(Files.createTempDirectory("hot-mem"));
        useHot(mem, original, hot);
        try (BulkRead b = mem.bulk(ASK.at(LakeSourceParityTest.D3)).orElseThrow()) {
            assertThat(b.stamp()).as("a memory-only lake writes no file").isNull();
            assertThat(hot.builds.get()).isZero();
        } finally {
            mem.context = original;
        }
        try (BulkRead b = LakeSourceParityTest.plugin("delta").bulk(ASK.at(LakeSourceParityTest.D3)).orElseThrow()) {
            assertThat(b.stamp()).as("no hot memory on the host: the default answer").isNull();
        }
    }

    @Test
    void theStatusOfAMemoryLakeSaysTheHotMemoryDoesNotManageIt() throws Exception {
        assertThat(LakeSourceParityTest.plugin("memory").health().reasons()).contains("memory lake: not managed");
        assertThat(LakeSourceParityTest.plugin("delta").health().reasons()).doesNotContain("memory lake: not managed");
    }

    /** S10: a mapped file only for a worker the host launched (and only when the setting allows); everyone else gets a Flight ticket as the caller. */
    @Test
    void theHandoverGivesAMappedFileOnlyToAHostLaunchedWorkerAndAFlightTicketToEveryoneElse() throws Exception {
        LakeSourcePlugin p = LakeSourceParityTest.plugin("delta");
        SourceContext original = p.context;
        TestHot hot = new TestHot(Files.createTempDirectory("hot-handover"));
        com.ash.drishtiplatform.api.HandoverTickets tickets = new com.ash.drishtiplatform.api.HandoverTickets(java.time.Duration.ofSeconds(60), System::nanoTime);
        LakeHandover h = new LakeHandover(p, tickets);
        useHot(p, original, hot);
        String mapped = System.getProperty("drishti.source.handover.mapped");
        String flight = System.getProperty("drishti.source.handover.flight");
        try {
            System.setProperty("drishti.source.handover.mapped", "true");
            System.setProperty("drishti.source.handover.flight", "grpc://flight.test:9");
            tickets.hostLaunched("worker");
            var ask = ASK.at(LakeSourceParityTest.D3);
            var forWorker = h.handover(ask, "worker").orElseThrow();
            assertThat(forWorker.kind()).isEqualTo(com.ash.drishtiplatform.api.Handover.Kind.MAPPED_FILE);
            assertThat(hot.open.get()).as("the hot file is held by a lease until the ticket ends").isEqualTo(1);
            tickets.released("worker");
            var forOther = h.handover(ask, "analyst").orElseThrow();
            assertThat(forOther.kind()).as("a caller the host did not launch").isEqualTo(com.ash.drishtiplatform.api.Handover.Kind.FLIGHT);
            assertThat(forOther.location().toString()).isEqualTo("grpc://flight.test:9");
            tickets.hostLaunched("worker");
            System.setProperty("drishti.source.handover.mapped", "false");
            assertThat(h.handover(ask, "worker").orElseThrow().kind()).as("mapped switched off").isEqualTo(com.ash.drishtiplatform.api.Handover.Kind.FLIGHT);
            System.setProperty("drishti.source.handover.flight", "");
            assertThat(h.handover(ask, "analyst")).as("no Flight endpoint and no mapped file: nothing to hand over").isEmpty();
        } finally {
            restore("drishti.source.handover.mapped", mapped);
            restore("drishti.source.handover.flight", flight);
            p.context = original;
        }
    }

    private static void restore(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }
}

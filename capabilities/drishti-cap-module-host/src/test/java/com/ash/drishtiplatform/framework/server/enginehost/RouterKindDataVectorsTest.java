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
package com.ash.drishtiplatform.framework.server.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.BulkRead;
import com.ash.drishtiplatform.api.BulkRequest;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.VectorSink;
import com.ash.drishtiplatform.api.engine.VectorViews;
import com.ash.drishtiplatform.api.hot.HotStamp;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.engine.source.SourcesProperties;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** H7: the host's vector read takes a hot date through {@code bulk} (the lease closed after the rows); any other date is read by the source, several files at once. */
@Tag("kernel")
class RouterKindDataVectorsTest {
    static final LocalDate D = LocalDate.of(2026, 12, 1);
    static final AtomicInteger LEASES = new AtomicInteger();
    static final AtomicInteger OLD = new AtomicInteger();
    static volatile boolean hot;
    static volatile boolean parallel;

    /** A source with two rows of a vector column, hot or cold as the test says. */
    public static final class Held implements SourcePlugin {
        @Override
        public PluginManifest manifest() {
            return new PluginManifest("held", "t", Set.of("trade"), new SourceCapabilities(false, false, true, true));
        }

        @Override
        public void start(SourceContext c) {
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }

        @Override
        public Set<String> vectorColumns(String kind) {
            return Set.of("PNL");
        }

        @Override
        public boolean vectors(String kind, String column, List<String> texts, AsOf asOf, VectorSink sink) {
            OLD.incrementAndGet();
            parallel = sink instanceof com.ash.drishtiplatform.framework.common.support.VectorReads.Parallel;
            sink.row("T1", new double[] {1, 2, 3}, 3, new String[] {"RATES"});
            sink.row("T2", new double[3], -1, new String[] {null});
            return true;
        }

        @Override
        public Optional<BulkRead> bulk(BulkRequest r) {
            if (!hot) {
                return Optional.empty();
            }
            ColumnSet cs = new ColumnSet(new String[] {"T1", "T2"}, Map.of(), Map.of("DESK", new String[] {"RATES", null}), D);
            List<double[]> rows = new ArrayList<>();
            rows.add(new double[] {1, 2, 3});
            rows.add(null);
            LEASES.incrementAndGet();
            return Optional.of(new BulkRead(cs.view(), Map.of("PNL", VectorViews.heap(rows, 3)), null, D, null, null,
                    new HotStamp("s", Instant.now(), Instant.now(), Instant.now(), "d"), LEASES::decrementAndGet));
        }
    }

    private static RouterKindData data() {
        return data(EngineHostConfiguration.vectorReads(4));
    }

    private static RouterKindData data(com.ash.drishtiplatform.framework.common.support.VectorReads.Options reads) {
        Map<String, SourcesProperties.ConnectorSettings> connectors = new LinkedHashMap<>();
        connectors.put("trade-held", new SourcesProperties.ConnectorSettings("held", true, List.of("trade"), Map.of()));
        var props = new SourcesProperties(Map.of(), null, Map.of(), Duration.ofSeconds(2), null, connectors);
        SourceRouter router = new SourceRouter(new SourceRegistry(List.of(new Held()), props, new JsonCodec()), props,
                Executors.newVirtualThreadPerTaskExecutor());
        return new RouterKindData(router, Duration.ofSeconds(2), reads);
    }

    private static List<String> read(RouterKindData d) throws Exception {
        List<String> rows = new ArrayList<>();
        assertThat(d.vectors("trade", "PNL", List.of("DESK"), D, (id, v, n, t) -> rows.add(id + ":" + n + ":" + (n < 0 ? "-" : java.util.Arrays.toString(java.util.Arrays.copyOf(v, n)))
                + ":" + java.util.Arrays.toString(t)))).isTrue();
        return rows;
    }

    @Test
    void aHotDateIsReadThroughBulkAndReleased() throws Exception {
        hot = true;
        LEASES.set(0);
        OLD.set(0);
        List<String> rows = read(data());
        assertThat(rows).containsExactly("T1:3:[1.0, 2.0, 3.0]:[RATES]", "T2:-1:-:[null]");
        assertThat(OLD.get()).as("the plain vectors read was not used").isZero();
        assertThat(LEASES.get()).as("the lease is released after the rows").isZero();
    }

    @Test
    void aColdDateIsReadAsBefore() throws Exception {
        hot = false;
        OLD.set(0);
        List<String> rows = read(data());
        assertThat(rows).containsExactly("T1:3:[1.0, 2.0, 3.0]:[RATES]", "T2:-1:-:[null]");
        assertThat(OLD.get()).isEqualTo(1);
        assertThat(parallel).as("the source may decode several files at once").isTrue();
    }

    @Test
    void oneDecoderReadsOneFileAfterTheOtherAndZeroIsTheCores() throws Exception {
        hot = false;
        assertThat(read(data(EngineHostConfiguration.vectorReads(1)))).containsExactly("T1:3:[1.0, 2.0, 3.0]:[RATES]", "T2:-1:-:[null]");
        assertThat(parallel).as("one decoder: the plain sink").isFalse();
        var auto = EngineHostConfiguration.vectorReads(0);
        assertThat(auto.threads()).isEqualTo(Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors())));
        assertThat(auto.bufferBytes()).isEqualTo(auto.threads() * 32L << 20);
    }

    @org.junit.jupiter.api.Test
    void theDatedByFieldIsTheContractsOwn(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws java.io.IOException {
        java.nio.file.Path dated = java.nio.file.Files.writeString(dir.resolve("a.contract.yaml"), "kind: a\ndated-by: AS_OF\n");
        java.nio.file.Path undated = java.nio.file.Files.writeString(dir.resolve("b.contract.yaml"), "kind: b\n");
        java.util.Map<String, java.nio.file.Path> contracts = java.util.Map.of("a", dated, "b", undated);
        RouterKindData data = new RouterKindData(null, java.time.Duration.ofSeconds(2), null, contracts::get);
        org.assertj.core.api.Assertions.assertThat(data.datedBy("a")).isEqualTo("AS_OF");
        org.assertj.core.api.Assertions.assertThat(data.datedBy("b")).isNull();
        org.assertj.core.api.Assertions.assertThat(data.datedBy("none")).isNull();
    }
}

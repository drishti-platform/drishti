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

import com.ash.drishtiplatform.api.BulkRead;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.engine.DoubleVectors;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotStamping;
import com.github.benmanes.caffeine.cache.AsyncCache;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A load that commits while a date's hot file is being built: the file holds one snapshot, its columns and its vectors, and is the one its digest names. */
@Tag("kernel")
class LakeHotSnapshotTest {

    private interface Case {
        void on(LakeSourcePlugin p, LakeHotBulkTest.TestHot hot) throws Exception;
    }

    private void withLake(String store, Case test, Path root) throws Exception {
        LakeSourcePlugin p = LakeSourceParityTest.build(store, store, root.resolve("lake").toString());
        SourceContext original = p.context;
        LakeHotBulkTest.TestHot hot = new LakeHotBulkTest.TestHot(Files.createDirectories(root.resolve("hot")));
        LakeHotBulkTest.useHot(p, original, hot);
        try {
            test.on(p, hot);
        } finally {
            p.context = original;
            p.close();
        }
    }

    /** The first date replaced by two of its four positions. */
    private static void loadTwo(LakeSourcePlugin p, String store, Path root) {
        try {
            LakeSourceParityTest.load(store, root.resolve("lake") + "/desk/" + LakeSourceParityTest.KIND, Map.of(LakeSourceParityTest.D1, List.of(1, 2)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        p.refreshVersions();
    }

    /** Runs {@code step} once, after the next column set has been read. */
    @SuppressWarnings("unchecked")
    private static <K, V> AsyncCache<K, V> after(AsyncCache<K, V> cache, Runnable step) {
        AtomicBoolean done = new AtomicBoolean();
        return (AsyncCache<K, V>) Proxy.newProxyInstance(AsyncCache.class.getClassLoader(), new Class<?>[] {AsyncCache.class}, (proxy, m, args) -> {
            try {
                Object r = m.invoke(cache, args);
                if (m.getName().equals("get") && done.compareAndSet(false, true)) {
                    ((CompletableFuture<V>) r).join();
                    step.run();
                }
                return r;
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"delta", "iceberg"})
    void aLoadBetweenTheColumnsAndTheVectorsIsNotMixedIn(String store) throws Exception {
        Path root = Files.createTempDirectory("hot-snap-" + store);
        withLake(store, (p, hot) -> {
            p.columnSets = after(p.columnSets, () -> loadTwo(p, store, root));
            try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1)).orElseThrow()) {
                assertThat(b.rows()).as("the rows of the snapshot the build began with").isEqualTo(4);
                DoubleVectors v = b.doubles("SCEN");
                for (int i = 0; i < b.rows(); i++) {
                    assertThat(v.length(i)).as(b.id(i) + ": its vector, from the same snapshot (the fourth position has none)").isEqualTo(b.id(i).endsWith("04") ? -1 : 4);
                }
            }
            try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1)).orElseThrow()) {
                assertThat(b.rows()).as("asked again: the load").isEqualTo(2);
            }
        }, root);
    }

    @ParameterizedTest
    @ValueSource(strings = {"delta", "iceberg", "files"})
    void aLoadBetweenTheDigestAndTheReadIsNotWrittenUnderTheOldDigest(String store) throws Exception {
        Path root = Files.createTempDirectory("hot-label-" + store);
        withLake(store, (p, hot) -> {
            p.bulk(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D2)).orElseThrow().close();          // declares the target
            HotSpec spec = hot.specs.values().iterator().next();
            Map<String, String> stamps = ((HotStamping) spec.builder()).dayStamps(LakeSourceParityTest.D1);
            loadTwo(p, store, root);
            assertThatThrownBy(() -> spec.builder().build(new HotInputs(spec.target(), LakeSourceParityTest.D1, stamps, Map.of()), root.resolve("out.part")))
                    .isInstanceOf(IOException.class).hasMessageContaining("changed");
        }, root);
    }

    /**
     * A date whose vectors are too many for the memory a file may take while it is written: the first row shows it and ends the read, none is kept. The file
     * holds the rest, says what it leaves out and is not written again; with room for the vectors it is.
     */
    @ParameterizedTest
    @ValueSource(strings = {"delta", "iceberg", "files"})
    void theVectorsOfATooLargeDateAreNotReadIntoMemory(String store) throws Exception {
        Path root = Files.createTempDirectory("hot-large-" + store);
        withLake(store, (p, hot) -> {
            long rows = 4;
            p.lakeHot.room = rows * 4 * Double.BYTES - 1;                                            // a byte less than the first date needs
            String target = LakeHot.targetOf(p.sourceName, LakeSourceParityTest.KIND);
            p.lakeHot.declare((t, kind) -> true);
            for (int i = 0; i < 2; i++) {
                try (com.ash.drishtiplatform.api.hot.HotLease l = hot.lease(target, LakeSourceParityTest.D1, "")) {
                    ArrowDayBuilder.Mapped day = l.view(ArrowDayBuilder.Mapped.class);
                    assertThat(day.rows()).isEqualTo(rows);
                    assertThat(day.numberPaths()).contains("QTY");
                    assertThat(day.vectorNames()).isEmpty();
                    assertThat(day.coldNotes()).singleElement().satisfies(n -> assertThat(n).contains("SCEN").contains("COLD").contains("Every answer is right")
                            .contains("a heap of at least 1 GB"));
                    assertThat(day.sizeLimits()).as("more heap changes it").isEmpty();
                }
            }
            assertThat(p.lakeHot.vectorRows).as("vector rows taken into a build").hasValue(0);
            assertThat(hot.builds).as("one file, not one a roll").hasValue(1);

            try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1)).orElseThrow()) {
                assertThat(b.stamp()).as("its vectors are read cold").isNull();
                assertThat(b.doubles("SCEN").length(0)).isEqualTo(4);
            }
            Path file = hot.files.values().iterator().next();
            p.lakeHot.room = rows * 4 * Double.BYTES;
            assertThatThrownBy(() -> hot.lease(target, LakeSourceParityTest.D1, "")).as("room now: the file does not open, so it is written again").isInstanceOf(IOException.class)
                    .hasMessageContaining("room for it now");
            Files.delete(file);
            try (com.ash.drishtiplatform.api.hot.HotLease l = hot.lease(target, LakeSourceParityTest.D1, "")) {
                assertThat(l.view(ArrowDayBuilder.Mapped.class).vectorNames()).containsExactly("SCEN");
            }
        }, root);
    }

    /** A date that is not hot: the default answer's reads of the columns and of the vectors are of one version too. */
    @ParameterizedTest
    @ValueSource(strings = {"delta", "iceberg"})
    void aColdAnswerIsOfOneSnapshotToo(String store) throws Exception {
        Path root = Files.createTempDirectory("cold-snap-" + store);
        withLake(store, (p, hot) -> {
            LakeHotBulkTest.useHot(p, p.context, null);
            p.columnSets = after(p.columnSets, () -> loadTwo(p, store, root));
            try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1)).orElseThrow()) {
                assertThat(b.stamp()).as("read cold").isNull();
                assertThat(b.rows()).isEqualTo(4);
                DoubleVectors v = b.doubles("SCEN");
                for (int i = 0; i < b.rows(); i++) {
                    assertThat(v.length(i)).as(b.id(i)).isEqualTo(b.id(i).endsWith("04") ? -1 : 4);
                }
            }
            try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1)).orElseThrow()) {
                assertThat(b.rows()).isEqualTo(2);
            }
        }, root);
    }

    /** A commit nobody announced is seen by a cold read when the table's version is read again (refresh-seconds), at once when it is announced. */
    @Test
    void aColdReadSeesAnUnannouncedCommitOnlyWhenTheVersionIsReadAgain() throws Exception {
        Path root = Files.createTempDirectory("cold-delay");
        withLake("delta", (p, hot) -> {
            LakeHotBulkTest.useHot(p, p.context, null);
            assertThat(rows(p)).isEqualTo(4);
            LakeSourceParityTest.load("delta", root.resolve("lake") + "/desk/" + LakeSourceParityTest.KIND, Map.of(LakeSourceParityTest.D1, List.of(1, 2)));
            assertThat(rows(p)).as("refresh-seconds is an hour here: the version known is used").isEqualTo(4);
            p.refreshVersions();
            assertThat(rows(p)).isEqualTo(2);
        }, root);
    }

    private static long rows(LakeSourcePlugin p) throws Exception {
        try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1)).orElseThrow()) {
            return b.rows();
        }
    }
}

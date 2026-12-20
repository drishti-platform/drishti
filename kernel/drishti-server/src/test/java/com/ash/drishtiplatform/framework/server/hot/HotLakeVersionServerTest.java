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
package com.ash.drishtiplatform.framework.server.hot;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.BulkRead;
import com.ash.drishtiplatform.api.BulkRequest;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourcesProperties;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * A row never comes from another version of its table than the version its reader is given (i12): data written by somebody else, without any signal to
 * this server, over dates this server holds hot. The freshness pass runs once an hour here, so it cannot help; the connector sees a new version after
 * one second.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.packs.enabled=finance", "drishti.loads.scheduler=false",
        "drishti.loads.dir=${drishti.test.dir}/loads-${random.uuid}", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db",
        "drishti.hot.resident.mode=touch", "drishti.hot.resident-dates=1", "drishti.hot.freshness.interval=1h"})
class HotLakeVersionServerTest {

    private static final String KIND = "trade";
    private static final String CONNECTOR = "hotversion";
    private static final LocalDate NEWEST = LocalDate.of(2026, 9, 29);
    private static final LocalDate OLDER = LocalDate.of(2026, 9, 28);

    @Autowired SourceRegistry sources;
    @Autowired HotMemoryConfiguration.HotNode hot;

    @TempDir Path tmp;
    private int loads;

    /** Writes {@code rows} rows of the date, all carrying {@code value}, as an outside writer does: the table's log is all this server can learn it from. */
    private void write(LocalDate date, double value, int from, int rows, String mode, String more) throws Exception {
        int n = ++loads;
        Path in = Files.createDirectories(tmp.resolve("rows-" + n));
        List<String> lines = new ArrayList<>();
        for (int i = from; i < from + rows; i++) {
            lines.add("{\"domain\":\"hotdesk\",\"kind\":\"trade\",\"id\":\"T" + i + "\",\"date\":\"" + date + "\",\"doc\":\"{\\\"TRADE_ID\\\":\\\"T" + i + "\\\",\\\"QTY\\\":" + value
                    + ",\\\"SCEN\\\":[" + value + "," + value + "]}\",\"columns\":{\"QTY\":" + value + (more.isEmpty() ? "" : ",\"" + more + "\":" + value) + "}}");
        }
        Files.write(in.resolve(KIND + "." + date + ".jsonl"), lines, StandardCharsets.UTF_8);
        Path config = tmp.resolve("load-" + n + ".yaml");
        Files.writeString(config, "source:\n  files: '" + in + "/*'\n  format: loader-rows\n  promote: [QTY" + (more.isEmpty() ? "" : ", " + more) + "]\n  vectors: [SCEN]\ntarget:\n  format: delta\n  path: '"
                + tmp.resolve("lake/hotdesk/" + KIND) + "'\n  domain: hotdesk\n  kind: " + KIND + "\n  mode: " + mode + "\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = com.ash.drishtiplatform.lake.load.LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", config.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        assertThat(code).as(out.toString(StandardCharsets.UTF_8)).isZero();
    }

    @BeforeEach
    void connector() throws Exception {
        write(OLDER, 1, 0, 3, "replace-date", "");
        write(NEWEST, 1, 0, 3, "replace-date", "");
        sources.apply(CONNECTOR, new SourcesProperties.ConnectorSettings("delta", true, List.of(KIND), Map.of("root", tmp.resolve("lake").toString(), "domain", "hotdesk",
                "layout.trade.columns", "QTY", "layout.trade.vectors", "SCEN", "refresh-seconds", "1")));
        for (LocalDate d : List.of(OLDER, NEWEST)) {
            assertThat(answer(d).values()).as("the date is served hot as it was written").containsOnly(1.0).hasSize(3);
            assertThat(answer(d).hot()).isTrue();
        }
    }

    @AfterEach
    void gone() {
        sources.remove(CONNECTOR);
    }

    private SourcePlugin plugin() {
        return sources.plugins().stream().filter(p -> p.manifest().name().equals(CONNECTOR)).findFirst().orElseThrow();
    }

    /** What a reader gets: the version it is told first (as the engine host stamps a session), then the rows. */
    private record Answer(String version, List<Double> values, boolean hot) {}

    private Answer answer(LocalDate d) throws Exception {
        String version = plugin().dataVersion(KIND, d).orElseThrow();
        try (BulkRead b = plugin().bulk(new BulkRequest(KIND, AsOf.of(d), List.of("QTY"), List.of("SCEN"), null, null)).orElseThrow()) {
            List<Double> out = new ArrayList<>();
            for (int i = 0; i < b.rows(); i++) {
                assertThat(b.doubles("SCEN").value(i, 0)).as("a row's column and vector are of one version").isEqualTo(b.columns().numbers("QTY").get(i));
                out.add(b.columns().numbers("QTY").get(i));
            }
            return new Answer(version, out, b.stamp() != null);
        }
    }

    /** The first answer under another version than {@code before}. */
    private Answer underTheNewVersion(LocalDate d, String before) throws Exception {
        long end = System.nanoTime() + 20_000_000_000L;
        while (System.nanoTime() < end) {
            Answer a = answer(d);
            if (!a.version().equals(before)) {
                return a;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("the connector never saw the new version");
    }

    @Test
    void overwrittenDateIsNeverServedUnderTheNewVersionWithTheOldRows() throws Exception {
        for (LocalDate d : List.of(OLDER, NEWEST)) {
            String before = answer(d).version();
            write(d, 2, 0, 3, "replace-date", "");
            assertThat(underTheNewVersion(d, before).values()).as(d + " overwritten from outside").hasSize(3).containsOnly(2.0);
        }
    }

    /** The date served hot again: the file was made again behind the readers, though nobody signalled a load. */
    private Answer hotAgain(LocalDate d) throws Exception {
        long end = System.nanoTime() + 20_000_000_000L;
        while (System.nanoTime() < end) {
            Answer a = answer(d);
            if (a.hot()) {
                return a;
            }
            Thread.sleep(50);
        }
        throw new AssertionError(d + " did not come back into the hot memory");
    }

    @Test
    void lateRowsAndANewColumnAreServedAtOnceAndTheDateIsHotAgain() throws Exception {
        for (LocalDate d : List.of(OLDER, NEWEST)) {
            String before = answer(d).version();
            write(d, 1, 10, 2, "append", "");
            assertThat(underTheNewVersion(d, before).values()).as(d + ": two late rows").hasSize(5);
            assertThat(hotAgain(d).values()).hasSize(5);

            before = answer(d).version();
            write(d, 3, 20, 1, "append", "PV");                                     // the table gets a column
            assertThat(underTheNewVersion(d, before).values()).as(d + ": a row with one more column").hasSize(6).contains(3.0);
            assertThat(hotAgain(d).values()).hasSize(6).contains(3.0);
        }
    }

    /** One date written again: the other stays hot all the while, under the version it had. */
    @Test
    void theOtherDateStaysHot() throws Exception {
        Answer other = answer(OLDER);
        String before = answer(NEWEST).version();
        write(NEWEST, 2, 0, 3, "replace-date", "");
        assertThat(underTheNewVersion(NEWEST, before).values()).containsOnly(2.0);
        assertThat(answer(OLDER)).isEqualTo(other);
        assertThat(other.hot()).isTrue();
    }

    /**
     * Writes one after the other while many read: no answer ever holds rows older than the version its reader was told before it read (a newer one may
     * come in between; the engine host sees that by asking the version again). The last write is served, and hot, at the end.
     */
    @Test
    void readersDuringWritesNeverGetRowsOlderThanTheirVersion() throws Exception {
        java.util.Map<String, Double> valueOf = new java.util.concurrent.ConcurrentHashMap<>();
        java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
        record Seen(String before, double value, String after) {}
        java.util.Queue<Seen> seen = new java.util.concurrent.ConcurrentLinkedQueue<>();
        try (java.util.concurrent.ExecutorService readers = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            List<java.util.concurrent.Future<?>> running = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                running.add(readers.submit(() -> {
                    while (!stop.get()) {
                        Answer a = answer(NEWEST);
                        assertThat(a.values().stream().distinct()).as("rows of one version").hasSize(1);
                        seen.add(new Seen(a.version(), a.values().get(0), plugin().dataVersion(KIND, NEWEST).orElseThrow()));
                        Thread.sleep(5);
                    }
                    return null;
                }));
            }
            try {
                for (int v = 2; v <= 5; v++) {
                    String before = plugin().dataVersion(KIND, NEWEST).orElseThrow();
                    valueOf.putIfAbsent(before, v - 1.0);
                    write(NEWEST, v, 0, 3, "replace-date", "");
                    underTheNewVersion(NEWEST, before);
                    valueOf.put(plugin().dataVersion(KIND, NEWEST).orElseThrow(), (double) v);
                }
            } finally {
                stop.set(true);
            }
            for (var r : running) {
                r.get();
            }
        }
        List<Seen> steady = seen.stream().filter(x -> x.before().equals(x.after())).toList();
        assertThat(steady).hasSizeGreaterThan(50);
        assertThat(steady).allSatisfy(x -> assertThat(x.value()).as("the rows of " + x.before()).isEqualTo(valueOf.get(x.before())));
        assertThat(hotAgain(NEWEST).values()).containsOnly(5.0);
    }
}

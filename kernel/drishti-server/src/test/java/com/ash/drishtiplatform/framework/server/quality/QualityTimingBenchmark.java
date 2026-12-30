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
package com.ash.drishtiplatform.framework.server.quality;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The quality engine's cost on one business date (docs/admin/BENCHMARK.md, "Data quality checks"): a trade-shaped contract of nine rules
 * (required on three fields, unique, enum, pattern, range, link to 10,000 counterparties, row-count against the load, a total by currency
 * against positions) over synthetic rows made as they are read, in one grouped pass. Opt-in, never part of a test run:
 * {@code -Ddrishti.bench.quality=true}, rows from {@code -Ddrishti.bench.quality.rows} (default 250000). It times the rules alone: the rows
 * come from memory, so the lake read of a real date (LakeRowReader) is on top of these figures. One warm-up pass, then five timed passes;
 * the median, the slowest and the heap after a collection are printed and appended to {@code target/quality-timing.tsv}.
 */
@Tag("kernel")
@EnabledIfSystemProperty(named = "drishti.bench.quality", matches = "true")
class QualityTimingBenchmark {

    private static final LocalDate D = LocalDate.of(2026, 12, 24);
    private static final String[] CCY = {"USD", "EUR", "GBP", "CAD", "JPY", "usd"};   // one in six lower case: the enum fails on purpose
    private static final int COUNTERPARTIES = 10_000;

    /** Rows made as they are read (nothing kept): trade, counterparty and position; about one row in a thousand breaks a rule. */
    static final class Synthetic implements RowReader {
        final int rows;

        Synthetic(int rows) {
            this.rows = rows;
        }

        @Override
        public Read read(String kind, LocalDate date, List<String> cols, long deadline, Sink sink) {
            int n = switch (kind) {
                case "counterparty" -> COUNTERPARTIES;
                case "position" -> CCY.length;
                default -> rows;
            };
            for (int i = 0; i < n; i++) {
                Map<String, Object> all = row(kind, i);
                Map<String, Object> r = new LinkedHashMap<>();
                cols.forEach(c -> r.put(c, all.get(c)));
                sink.row(r);
            }
            return new Read(n, false, n > 0);
        }

        private Map<String, Object> row(String kind, int i) {
            Map<String, Object> m = new LinkedHashMap<>();
            switch (kind) {
                case "counterparty" -> m.put("CPTY_ID", "C" + i);
                case "position" -> {
                    m.put("CCY", CCY[i]);
                    m.put("AMOUNT", rows / (double) CCY.length * 100.0);
                }
                default -> {
                    m.put("TRADE_ID", i % 1000 == 7 ? "T" + (i - 1) : "T" + i);                     // a duplicate key now and then
                    m.put("CCY", CCY[i % CCY.length]);
                    m.put("NOTIONAL", i % 1000 == 11 ? -1.0 : 100.0);
                    m.put("CPTY", i % 1000 == 13 ? "C-UNKNOWN" : "C" + (i % COUNTERPARTIES));
                    m.put("BOOK", i % 1000 == 17 ? null : "B" + (i % 50));
                }
            }
            return m;
        }

        @Override
        public Set<String> columns(String kind) {
            return null;
        }

        @Override
        public String key(String kind) {
            return switch (kind) {
                case "trade" -> "TRADE_ID";
                case "counterparty" -> "CPTY_ID";
                default -> null;
            };
        }
    }

    @Test
    void oneDateOfTradesIsCheckedInOnePass() throws Exception {
        int rows = Integer.getInteger("drishti.bench.quality.rows", 250_000);
        RuleCompiler.Compiled compiled = RuleCompiler.compile(new ObjectMapper(new YAMLFactory()).readTree("""
                validation:
                  - { rule: required, fields: [TRADE_ID, CPTY, BOOK] }
                  - { rule: unique, key: [TRADE_ID], on-fail: hold }
                  - { rule: enum, field: CCY, values: [USD, EUR, GBP, CAD, JPY] }
                  - { rule: pattern, field: TRADE_ID, pattern: "T[0-9]+" }
                  - { rule: range, field: NOTIONAL, min: 0 }
                  - { rule: link, field: CPTY, kind: counterparty, key: CPTY_ID }
                  - { rule: row-count, against: announced }
                  - { rule: total, field: NOTIONAL, by: CCY, kind: position, other-field: AMOUNT, other-by: CCY, tolerance: "1%" }
                """), Map.of(), null, 200);
        assertThat(compiled.problems()).isEmpty();
        Synthetic reader = new Synthetic(rows);
        QualityEngine.Context ctx = new QualityEngine.Context((long) rows, 0, 1_000_000, 1_000_000, (rule, n) -> List.of());
        QualityEngine engine = new QualityEngine(reader);
        List<RuleResult> out = engine.run("trade", D, compiled.rules(), ctx);                    // the warm-up pass
        assertThat(out).isNotEmpty().noneMatch(r -> RuleResult.NOT_RUN.equals(r.state()));
        long[] ms = new long[5];
        for (int i = 0; i < ms.length; i++) {
            long t0 = System.nanoTime();
            engine.run("trade", D, compiled.rules(), ctx);
            ms[i] = (System.nanoTime() - t0) / 1_000_000;
        }
        Arrays.sort(ms);
        System.gc();
        long heapMb = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed() / (1024 * 1024);
        List<String> states = new ArrayList<>();
        out.forEach(r -> states.add(r.rule() + "=" + r.state() + "/" + r.failing()));
        String line = String.join("\t", Instant.now().toString(), String.valueOf(rows), String.valueOf(compiled.rules().size()),
                String.valueOf(ms[ms.length / 2]), String.valueOf(ms[ms.length - 1]), String.valueOf(heapMb),
                String.valueOf(Runtime.getRuntime().availableProcessors()), System.getProperty("java.version"), String.join(" ", states));
        System.out.println("quality timing: rows, rules, median ms, slowest ms, heap MB, processors, java, results\n" + line);
        Path tsv = Path.of(System.getProperty("drishti.bench.quality.out", "target/quality-timing.tsv"));
        Files.createDirectories(tsv.toAbsolutePath().getParent());
        if (!Files.exists(tsv)) {
            Files.writeString(tsv, "at\trows\trules\tmedian_ms\tslowest_ms\theap_mb\tprocessors\tjava\tresults\n", StandardCharsets.UTF_8);
        }
        Files.writeString(tsv, line + "\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
    }
}

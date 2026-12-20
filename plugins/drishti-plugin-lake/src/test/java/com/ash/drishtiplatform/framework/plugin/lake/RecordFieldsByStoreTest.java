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

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import com.ash.drishtiplatform.lake.load.LakeLoad;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What a run's value record says of itself reads the same from every store: the valuation dates as the text {@code yyyy-MM-dd} the record holds
 * (an engine that checks them against the business date compares that text), the run's fields as text, and a field the record leaves
 * out, or a null, as nothing. PostgreSQL and Aerospike: {@link RecordFieldsByStoreContainerTest}.
 */
@Tag("kernel")
class RecordFieldsByStoreTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 6);
    private static final List<String> FIELDS = List.of("RUN_KIND", "BATCH_ID", "VALUE_TYPE", "GRAIN", "SOURCE_SYSTEM", "VALUATION_DATE", "BASE_VALUATION_DATE");

    @TempDir
    Path tmp;

    @Test
    void delta() throws Exception {
        check("delta", tmp.resolve("lake").toString(), tmp);
    }

    @Test
    void iceberg() throws Exception {
        check("iceberg", tmp.resolve("lake").toString(), tmp);
    }

    /** Loads three records into a table of {@code format} under {@code root} and reads their fields through the connector. */
    static void check(String format, String root, Path tmp) throws Exception {
        Path drop = Files.createDirectories(tmp.resolve("drop"));
        Files.write(drop.resolve("value-run." + DAY + ".jsonl"), List.of(
                "{\"VALUE_ID\":\"S1\",\"TRADE_ID\":\"T1\",\"RUN_KIND\":\"FULL\",\"BATCH_ID\":\"B-1\",\"VALUE_TYPE\":\"PV\",\"GRAIN\":\"TRADE\",\"SOURCE_SYSTEM\":\"MUREX\","
                        + "\"VALUATION_DATE\":\"2026-11-06\",\"BASE_VALUATION_DATE\":\"2026-11-06\"}",
                "{\"VALUE_ID\":\"S2\",\"TRADE_ID\":\"T2\"}",
                "{\"VALUE_ID\":\"S3\",\"TRADE_ID\":\"T3\",\"RUN_KIND\":null,\"BATCH_ID\":null,\"VALUE_TYPE\":null,\"GRAIN\":null,\"SOURCE_SYSTEM\":null,"
                        + "\"VALUATION_DATE\":null,\"BASE_VALUATION_DATE\":null}"));
        String columns = "TRADE_ID," + String.join(",", FIELDS);
        Path cfg = tmp.resolve("load.yaml");
        Files.writeString(cfg, "source:\n  files: '" + drop + "/*.jsonl'\n  id: VALUE_ID\n  promote: [" + columns + "]\n"
                + "target:\n  format: " + format + "\n  path: '" + root + "/risk/value-run'\n  domain: risk\n  kind: value-run\n  mode: replace-date\n");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        int code = LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", cfg.toString(), "-q"}, new PrintStream(said, true, StandardCharsets.UTF_8));
        assertThat(code).as(said.toString(StandardCharsets.UTF_8)).isZero();
        LakeSourcePlugin p = LakeSourcePlugin.of(format);
        try {
            p.start(DatedSourceContract.context(new HashMap<>(Map.of("root", root, "domain", "risk", "source-name", "fields-" + format, "kinds", "value-run",
                    "layout.value-run.columns", columns, "id-map-disk.dir", tmp.resolve("cache/idmaps").toString(),
                    "doc-disk-cache.dir", tmp.resolve("cache/docs").toString()))));
            assertThat(p.columnar("value-run")).as(format + ": the fields are kept as columns").containsAll(FIELDS);
            ColumnSet c = p.columns("value-run", FIELDS, AsOf.of(DAY)).orElseThrow();
            Map<String, String> got = new HashMap<>();
            for (int i = 0; i < c.size(); i++) {
                for (String f : FIELDS) {
                    got.put(c.ids()[i] + " " + f, String.valueOf(c.value(f, i)));
                }
            }
            Map<String, String> want = new HashMap<>();
            List<String> first = List.of("FULL", "B-1", "PV", "TRADE", "MUREX", "2026-11-06", "2026-11-06");
            for (int f = 0; f < FIELDS.size(); f++) {
                want.put("S1 " + FIELDS.get(f), first.get(f));
                want.put("S2 " + FIELDS.get(f), "null");
                want.put("S3 " + FIELDS.get(f), "null");
            }
            assertThat(got).as(format).isEqualTo(want);
        } finally {
            p.close();
        }
    }
}

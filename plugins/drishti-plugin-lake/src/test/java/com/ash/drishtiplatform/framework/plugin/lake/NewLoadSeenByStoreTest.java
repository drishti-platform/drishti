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
 * A date loaded again has a new data version in every store, seen by a connector nobody told, within its refresh time: what the engine host
 * compares to find that an open session is of an older load ({@code HostedEngine.lookAtDataVersions}). The version stands still while
 * nothing is loaded, and a load of one date leaves the other date's version alone. PostgreSQL and Aerospike: {@link NewLoadSeenByStoreContainerTest}.
 */
@Tag("kernel")
class NewLoadSeenByStoreTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 6);
    private static final LocalDate BEFORE = LocalDate.of(2026, 11, 5);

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

    /** Loads two dates, reads their versions, loads one again and waits for the connector to see it. */
    static void check(String format, String root, Path tmp) throws Exception {
        load(format, root, tmp, BEFORE, 1);
        load(format, root, tmp, DAY, 1);
        LakeSourcePlugin p = LakeSourcePlugin.of(format);
        try {
            p.start(DatedSourceContract.context(new HashMap<>(Map.of("root", root, "domain", "risk", "source-name", "versions-" + format, "kinds", "quote",
                    "refresh-seconds", "1", "id-map-disk.dir", tmp.resolve("cache/idmaps").toString(), "doc-disk-cache.dir", tmp.resolve("cache/docs").toString()))));
            String day = p.dataVersion("quote", DAY).orElseThrow();
            String before = p.dataVersion("quote", BEFORE).orElseThrow();
            Thread.sleep(1_500);                                        // past the refresh time: read again, nothing loaded
            assertThat(p.dataVersion("quote", DAY)).as(format + ": no load, the same version").contains(day);

            load(format, root, tmp, DAY, 2);
            String now = day;
            for (long end = System.nanoTime() + 30_000_000_000L; System.nanoTime() < end && now.equals(day);) {
                Thread.sleep(100);
                now = p.dataVersion("quote", DAY).orElseThrow();
            }
            assertThat(now).as(format + ": the date loaded again has a new version").isNotEqualTo(day);
            assertThat(p.dataVersion("quote", BEFORE)).as(format + ": the other date was not loaded").contains(before);
        } finally {
            p.close();
        }
    }

    private static void load(String format, String root, Path tmp, LocalDate date, int price) throws Exception {
        Path drop = Files.createDirectories(tmp.resolve("drop-" + date + "-" + price));
        Files.write(drop.resolve("quote." + date + ".jsonl"), List.of("{\"ID\":\"Q1\",\"PRICE\":" + price + "}", "{\"ID\":\"Q2\",\"PRICE\":" + price + "}"));
        Path cfg = drop.resolve("load.yaml");
        Files.writeString(cfg, "source:\n  files: '" + drop + "/*.jsonl'\n  id: ID\n  promote: [PRICE]\n"
                + "target:\n  format: " + format + "\n  path: '" + root + "/risk/quote'\n  domain: risk\n  kind: quote\n  mode: replace-date\n");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        int code = LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", cfg.toString(), "-q"}, new PrintStream(said, true, StandardCharsets.UTF_8));
        assertThat(code).as(said.toString(StandardCharsets.UTF_8)).isZero();
    }
}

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
package com.ash.drishtiplatform.framework.server.memlake;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.lakehost.LakeRowsLoad;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The figures the console's Admin -> Lakes shows, read from a real Delta table at a location the lake file names (no layout assumed). */
@Tag("kernel")
class LakeTableFiguresTest {

    @TempDir
    Path tmp;

    @Test
    void figuresAndDetailOfATableAtAnyFolder() throws Exception {
        Path table = tmp.resolve("mart").resolve("risk").resolve("scenario_pv");          // a folder the lake file named, not Drishti's layout
        for (int d = 1; d <= 2; d++) {
            List<LakeRowsLoad.Row> rows = List.of(new LakeRowsLoad.Row("T-1", "{\"id\":\"T-1\"}", Map.of("DESK", "A")),
                    new LakeRowsLoad.Row("T-2", "{\"id\":\"T-2\"}", Map.of("DESK", "B")));
            LakeRowsLoad.load("delta", table.toString(), "risk", "scenario_pv", LocalDate.of(2026, 11, d), "replace-date", rows, List.of("DESK"),
                    List.of(), Map.of(), Map.of());
        }
        Map<String, Object> f = LakeTableFigures.read("delta", table.toString(), true);
        assertThat(f).doesNotContainKey("error");
        assertThat(f.get("rows")).isEqualTo(4L);
        assertThat(f.get("dates")).isEqualTo(2);
        assertThat(f.get("latestDate")).isEqualTo("2026-11-02");
        assertThat(f.get("firstDate")).isEqualTo("2026-11-01");
        assertThat((List<?>) f.get("byDate")).hasSize(2);
        assertThat(((Map<?, ?>) ((List<?>) f.get("byDate")).get(0)).get("date")).isEqualTo("2026-11-02");     // newest first
        assertThat(String.valueOf(f.get("columns"))).contains("DESK");
        assertThat(f.get("lastBuild")).isNotNull();
    }

    private Path loaded(String format, String domain, String name, int commits) throws Exception {
        Path table = tmp.resolve("mart").resolve(domain).resolve(name);
        for (int d = 1; d <= commits; d++) {
            List<LakeRowsLoad.Row> rows = List.of(new LakeRowsLoad.Row("T-1", "{\"id\":\"T-1\"}", Map.of("DESK", "A")));
            LakeRowsLoad.load(format, table.toString(), domain, name, LocalDate.of(2026, 11, d), "replace-date", rows, List.of("DESK"), List.of(), Map.of(), Map.of());
        }
        return table;
    }

    @Test
    @SuppressWarnings("unchecked")
    void aDeltaTablesCommitsProtocolAndPropertiesComeFromLakesOwnLog() throws Exception {
        Path table = loaded("delta", "risk", "pnl", 3);
        Map<String, Object> c = LakeTableFigures.commits("delta", table.toString());
        List<Map<String, Object>> history = (List<Map<String, Object>>) c.get("history");
        assertThat(history).as(String.valueOf(c)).hasSize(3);
        assertThat(history.get(0).get("version")).as("newest first").isEqualTo(2L);
        assertThat(history.get(0)).containsKeys("committed", "operation", "parameters", "metrics", "engine");
        assertThat(String.valueOf(history.get(0).get("operation"))).isNotBlank();
        Map<String, Object> protocol = (Map<String, Object>) c.get("protocol");
        assertThat(protocol).containsEntry("applicable", true);
        assertThat((Integer) protocol.get("readerVersion")).isGreaterThanOrEqualTo(1);
        assertThat((Integer) protocol.get("writerVersion")).isGreaterThanOrEqualTo(2);
        assertThat(c.get("properties")).isInstanceOf(Map.class);
        assertThat(LakeTableFigures.read("delta", table.toString(), true).get("version")).as("the page's version is the history's newest").isEqualTo(history.get(0).get("version"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void anIcebergTablesCommitsAreItsSnapshotsAndAStoreWithoutALogSaysSoInWords() throws Exception {
        Path table = loaded("iceberg", "risk", "pnl_ice", 2);
        Map<String, Object> c = LakeTableFigures.commits("iceberg", table.toString());
        assertThat((List<?>) c.get("history")).hasSize(2);
        assertThat(((Map<String, Object>) c.get("protocol")).get("applicable")).isEqualTo(true);
        Map<String, Object> files = LakeTableFigures.commits("files", table.toString());
        assertThat((List<?>) files.get("history")).isEmpty();
        assertThat(((Map<String, Object>) files.get("protocol")).get("words").toString()).isNotBlank();
        assertThat(((Map<String, Object>) files.get("protocol")).get("applicable")).isEqualTo(false);
        Map<String, Object> remote = LakeTableFigures.commits("delta", "s3://bucket/t");
        assertThat(((Map<String, Object>) remote.get("protocol")).get("words").toString()).contains("not on this server");
    }

    @Test
    void anAbsentOrRemoteTableSaysSoInsteadOfFailing() {
        assertThat(LakeTableFigures.read("delta", tmp.resolve("x/y/none").toString(), false)).containsKey("error");
        assertThat(LakeTableFigures.read("delta", "s3://bucket/t", false).get("error").toString()).contains("not on this server");
    }

    @Test
    void loadsAndRunLogComeFromTheLakeRootsRecords() throws Exception {
        Path runs = Files.createDirectories(tmp.resolve("_drishti-lake").resolve("runs"));
        Files.writeString(runs.resolve("20261101T000000Z.json"),
                "{\"run\":\"r1\",\"table\":\"risk/trade\",\"status\":\"done\",\"mode\":\"overwrite-dates\",\"rows\":{\"2026-11-01\":5,\"2026-11-02\":7},\"rejected\":1}");
        Files.writeString(runs.resolve("20261102T000000Z.json"), "{\"run\":\"r2\",\"table\":\"other/x\",\"status\":\"done\"}");
        Files.writeString(tmp.resolve("_drishti-lake").resolve("runs.log"), "a\nb\nc\n");
        var loads = LakeTableFigures.loads(tmp, "risk", "trade", 20);
        assertThat(loads).hasSize(1);
        assertThat(loads.get(0)).containsEntry("rows", 12L).containsEntry("dates", "2026-11-01, 2026-11-02").containsEntry("rejected", 1L);
        assertThat(LakeTableFigures.runLog(tmp, 2)).containsExactly("b", "c");
    }
}

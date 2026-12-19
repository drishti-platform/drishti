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
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import com.ash.drishtiplatform.framework.testkit.ManifestLoad;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
 * The caches are keyed by the date's own files (the day stamp), not by the table version (i12 S4): a commit on another date keeps this
 * date's id map and column set cached; a commit that changes this date's files makes a new entry and reads the new rows.
 */
@Tag("kernel")
class LakeDayStampKeyTest {

    static final LocalDate A = LocalDate.of(2026, 10, 21);
    static final LocalDate B = LocalDate.of(2026, 10, 22);
    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path tmp;

    /** Overwrites {@code date} in {@code <root>/desk/trade} with {@code T-1} (with {@code value}) and {@code T-2}. */
    private void commit(Path root, LocalDate date, int value) throws Exception {
        List<String> rows = List.of(
                JSON.createObjectNode().put("id", "T-1").put("doc", "{\"id\":\"T-1\",\"value\":" + value + "}").toString(),
                JSON.createObjectNode().put("id", "T-2").put("doc", "{\"id\":\"T-2\",\"value\":0}").toString());
        Path rowsFile = Files.createTempFile(tmp, "rows", ".jsonl");
        Files.write(rowsFile, rows, StandardCharsets.UTF_8);
        ObjectNode m = JSON.createObjectNode();
        m.put("table", root.resolve("desk").resolve("trade").toString());
        m.putArray("partitionColumns").add("business_date");
        ArrayNode c = m.putArray("columns");
        for (String[] nt : new String[][] {{"id", "string"}, {"doc", "string"}, {"business_date", "date"}}) {
            c.addObject().put("name", nt[0]).put("type", nt[1]);
        }
        m.put("mode", "overwrite-dates");
        m.putArray("statsColumns").add("id").add("business_date");
        m.putArray("parts").addObject().put("file", rowsFile.toString()).putObject("values").put("business_date", date.toString());
        Path mf = Files.createTempFile(tmp, "manifest", ".json");
        Files.writeString(mf, m.toString());
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = ManifestLoad.run(new String[] {"lake", "write", "--manifest", mf.toString()}, new PrintStream(new ByteArrayOutputStream()),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertThat(code).as(err.toString(StandardCharsets.UTF_8)).isZero();
    }

    private LakeSourcePlugin plugin(Path root) throws Exception {
        Map<String, String> s = new HashMap<>(Map.of("root", root.toString(), "domain", "desk", "source-name", "stamp-lake", "engine", "native",
                "doc-cache-mb", "0", "refresh-seconds", "600", "warm-dates", "0"));
        LakeSourcePlugin p = LakeSourcePlugin.of("delta");
        p.start(DatedSourceContract.context(s));
        return p;
    }

    private static int value(LakeSourcePlugin p, LocalDate d) throws Exception {
        return (int) p.fetch(EntityRef.of("trade", "T-1"), AsOf.of(d)).orElseThrow().data().get("value").asDouble();
    }

    private static long idMaps(LakeSourcePlugin p) {
        return ((Number) p.cacheStats().get("idMaps")).longValue();
    }

    @Test
    void aCommitOnAnotherDateKeepsThisDatesEntries() throws Exception {
        Path root = tmp.resolve("lake");
        commit(root, A, 1);
        commit(root, B, 5);
        LakeSourcePlugin p = plugin(root);
        try {
            assertThat(value(p, A)).isEqualTo(1);
            assertThat(value(p, B)).isEqualTo(5);
            long held = idMaps(p);
            assertThat(held).isGreaterThanOrEqualTo(2);
            commit(root, B, 6);                                            // a new table version, date A's files untouched
            p.refreshVersions();
            assertThat(value(p, B)).as("the changed date reads the new rows").isEqualTo(6);
            long afterB = idMaps(p);
            assertThat(value(p, A)).isEqualTo(1);
            assertThat(idMaps(p)).as("date A was a cache hit: no new id map for it").isEqualTo(afterB);
        } finally {
            p.close();
        }
    }

    @Test
    void aCommitThatChangesThisDatesFilesReadsTheNewRows() throws Exception {
        Path root = tmp.resolve("lake");
        commit(root, A, 1);
        LakeSourcePlugin p = plugin(root);
        try {
            assertThat(value(p, A)).isEqualTo(1);
            commit(root, A, 2);
            p.refreshVersions();
            assertThat(value(p, A)).isEqualTo(2);
        } finally {
            p.close();
        }
    }
}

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
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A listing as of a date lists the ids that date holds: in a table whose ids carry their date (a computed result, SACVA-20261204-TOTAL), the
 * newest day shares no id with an older one, so a listing of the newest day's ids answered a search of an older date with ids no fetch on
 * that date finds (a module's search listed 201 rows and showed none).
 */
@Tag("kernel")
class LakeListingAsOfTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final LocalDate D1 = LocalDate.of(2026, 12, 2), D2 = LocalDate.of(2026, 12, 3), D3 = LocalDate.of(2026, 12, 4);

    @Test
    void aSearchOfAnOlderDateListsThatDatesIdsAndADateNoPartitionAnswersListsNone() throws Exception {
        Path tmp = Files.createTempDirectory("drishti-listing-asof");
        String root = tmp.resolve("lake").toString();
        Path in = Files.createDirectories(tmp.resolve("rows"));
        Map<LocalDate, Integer> rows = Map.of(D1, 3, D2, 4, D3, 2);
        for (var e : rows.entrySet()) {
            List<String> lines = new ArrayList<>();
            for (int i = 1; i <= e.getValue(); i++) {
                String id = "CAP-" + e.getKey().toString().replace("-", "") + "-" + i;
                ObjectNode doc = JSON.createObjectNode().put("ROW_ID", id).put("LEVEL", i == 1 ? "TOTAL" : "BUCKET").put("CAPITAL", 10.0 * i);
                ObjectNode row = JSON.createObjectNode().put("domain", "desk").put("kind", "cap").put("id", id).put("date", e.getKey().toString())
                        .put("doc", doc.toString());
                row.putObject("columns").put("LEVEL", doc.get("LEVEL").asText()).put("CAPITAL", doc.get("CAPITAL").asDouble());
                lines.add(row.toString());
            }
            Files.write(in.resolve("cap." + e.getKey() + ".jsonl"), lines, StandardCharsets.UTF_8);
        }
        Path config = tmp.resolve("load.yaml");
        Files.writeString(config, "source:\n  files: '" + in + "/*'\n  format: loader-rows\n  promote: [LEVEL, CAPITAL]\ntarget:\n  format: delta\n  path: '"
                + root + "/desk/cap'\n  domain: desk\n  kind: cap\n  mode: replace-date\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThat(com.ash.drishtiplatform.lake.load.LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", config.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8))).as(out.toString(StandardCharsets.UTF_8)).isZero();

        LakeSourcePlugin p = LakeSourcePlugin.of("delta");
        Map<String, String> s = new HashMap<>(Map.of("root", root, "domain", "desk", "source-name", "listing-asof", "layout.cap.search", "true",
                "refresh-seconds", "3600"));
        s.put("layout.cap.columns", "LEVEL,CAPITAL");
        s.put("layout.cap.type-ahead", "LEVEL");
        s.put("id-map-disk.dir", tmp.resolve("cache/idmaps").toString());
        s.put("doc-disk-cache.dir", tmp.resolve("cache/docs").toString());
        p.start(DatedSourceContract.context(s));
        try {
            assertThat(ids(p.search("cap", "", 100, AsOf.of(D3)))).as("the newest day: the search index").containsExactly("CAP-20261204-1", "CAP-20261204-2");
            List<String> older = ids(p.search("cap", "", 100, AsOf.of(D2)));
            assertThat(older).as("an older day lists its own ids").containsExactly("CAP-20261203-1", "CAP-20261203-2", "CAP-20261203-3", "CAP-20261203-4");
            for (String id : older) {
                assertThat(p.fetch(com.ash.drishtiplatform.api.EntityRef.of("cap", id), AsOf.of(D2))).as("each one is fetched on that day: " + id).isPresent();
            }
            assertThat(ids(p.search("cap", "cap-20261203-3", 100, AsOf.of(D2)))).as("the text narrows it, as the index does").containsExactly("CAP-20261203-3");
            assertThat(ids(p.search("cap", "", 2, AsOf.of(D2)))).as("at most the limit").hasSize(2);
            // a word of the kind's type-ahead columns finds the entity on any day by the index's one rule: an older day (a weekend or holiday
            // business date reads the day before the newest) answers a word search as the newest day does, never with nothing
            assertThat(ids(p.search("cap", "total", 100, AsOf.of(D3)))).as("the newest day, by a word").containsExactly("CAP-20261204-1");
            assertThat(ids(p.search("cap", "total", 100, AsOf.of(D2)))).as("an older day, by a word").containsExactly("CAP-20261203-1");
            assertThat(ids(p.search("cap", "bucket", 100, AsOf.of(D2)))).as("every match of that day").containsExactly("CAP-20261203-2", "CAP-20261203-3", "CAP-20261203-4");
            assertThat(p.search("cap", "", 100, AsOf.of(D1.minusDays(1)))).as("before the first date: nothing is listed").isEmpty();
            assertThat(p.search("cap", "", 100, AsOf.of(D3.plusDays(30)))).as("past the look-back: nothing a fetch would find").isEmpty();
        } finally {
            p.close();
        }
    }

    private static List<String> ids(List<EntityHit> hits) {
        return hits.stream().map(h -> h.ref().id()).toList();
    }
}

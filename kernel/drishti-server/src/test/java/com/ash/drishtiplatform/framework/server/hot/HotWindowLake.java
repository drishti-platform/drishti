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
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** A small Delta table of many business dates behind the connector {@code hotwindow} (testing/connectors/hot-window). */
final class HotWindowLake {

    private HotWindowLake() {
    }

    static final String KIND = "trade";
    static final LocalDate NEWEST = LocalDate.of(2026, 9, 30);

    /** Commits the dates {@code newest - days + 1 .. newest} in one load, three rows each. */
    static void commit(Path work, Path lake, LocalDate newest, int days) throws Exception {
        Path in = Files.createDirectories(work.resolve("rows-" + newest + "-" + days));
        for (int d = 0; d < days; d++) {
            LocalDate date = newest.minusDays(d);
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                lines.add("{\"domain\":\"hotdesk\",\"kind\":\"trade\",\"id\":\"T" + i + "\",\"date\":\"" + date + "\",\"doc\":\"{\\\"TRADE_ID\\\":\\\"T" + i
                        + "\\\",\\\"QTY\\\":" + i + ".0,\\\"SCEN\\\":[1.0,2.0]}\",\"columns\":{\"QTY\":" + i + ".0}}");
            }
            Files.write(in.resolve(KIND + "." + date + ".jsonl"), lines, StandardCharsets.UTF_8);
        }
        Path config = work.resolve("load-" + newest + "-" + days + ".yaml");
        Files.writeString(config, "source:\n  files: '" + in + "/*'\n  format: loader-rows\n  promote: [QTY]\n  vectors: [SCEN]\ntarget:\n  format: delta\n  path: '"
                + lake.resolve("hotdesk/" + KIND) + "'\n  domain: hotdesk\n  kind: " + KIND + "\n  mode: replace-date\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = com.ash.drishtiplatform.lake.load.LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", config.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        assertThat(code).as(out.toString(StandardCharsets.UTF_8)).isZero();
    }

    static SourcePlugin plugin(SourceRegistry sources) {
        return sources.plugins().stream().filter(p -> p.manifest().name().equals("hotwindow")).findFirst().orElseThrow();
    }

    /** Reads a date as a screen does: its rows, and whether a hot file answered. */
    static boolean hot(SourceRegistry sources, LocalDate date) throws Exception {
        try (BulkRead b = plugin(sources).bulk(new BulkRequest(KIND, AsOf.of(date), List.of("QTY"), List.of("SCEN"), null, null)).orElseThrow()) {
            assertThat(b.rows()).isEqualTo(3);
            assertThat(b.businessDate()).isEqualTo(date);
            return b.stamp() != null;
        }
    }
}

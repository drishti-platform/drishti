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
package com.ash.drishtiplatform.framework.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * INTERNAL TEST DATA, never shipped: the world-economy pack's whole snapshot ({@link WorldTestData}, data/testdata), the IMF World Economic
 * Outlook kinds among it (economy, macro-indicator, economic-forecast, fiscal-position: the economy module's package leaves them out,
 * content.yaml {@code restricted:}, a licence: internal demos only) and the public kinds the pack's samples keep only two documents of. The
 * servers of this project run on the packages, so a test that draws what only the full data holds reads it from here: the documents wrapped
 * as a file connector's records in a folder of the test run and routed to their kinds. The package itself is untouched (OnPackagesOnlyTest);
 * nothing is copied anywhere but the run's own target/test-data folder.
 */
final class InternalImfFixture {

    /** The kinds the fixture serves: every kind of the world-economy pack. */
    static final List<String> KINDS = WorldTestData.KINDS;

    private static final String CONNECTOR = "internal-imf-fixture";
    private static final ObjectMapper JSON = new ObjectMapper();

    private InternalImfFixture() {
    }

    /** Gives the server a file connector holding (its file: {@code testing/connectors/internal-imf-fixture}; the tests name that folder as their connectors-dir) the world's documents, routed for {@link #KINDS}. */
    static void register(DynamicPropertyRegistry r) throws IOException {
        Path day = TestRun.root().resolve(CONNECTOR);
        Files.createDirectories(day);
        r.add("test-connectors." + CONNECTOR + ".root", day::toString);
        for (String kind : KINDS) {
            String idField = WorldTestData.idField(kind);
            List<String> out = new ArrayList<>();
            for (String line : WorldTestData.lines(kind)) {
                out.add("{\"kind\":" + JSON.writeValueAsString(kind) + ",\"id\":" + JSON.writeValueAsString(JSON.readTree(line).path(idField).asText())
                        + ",\"doc\":" + line + "}");
            }
            Files.write(day.resolve(kind + ".jsonl"), out, StandardCharsets.UTF_8);
            r.add("drishti.sources.routes." + kind, () -> CONNECTOR);
        }
    }
}

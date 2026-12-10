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
package com.ash.drishtiplatform.framework.server.record;

import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Runs the answer recorder (it records nothing and fails nothing unless {@code -Ddrishti.record.out=<folder>} is given):
 * {@code -Ddrishti.record.threads=N} DuckDB's threads (default 1), {@code -Ddrishti.record.rows} the trades table (10000),
 * {@code -Ddrishti.record.big-rows} the scale table (1200000; never more than 10 million), {@code -Ddrishti.record.label},
 * {@code -Ddrishti.record.against=<folder>} a recording this run is compared with (the preflight fails the run on another DuckDB version or thread count),
 * {@code -Ddrishti.record.adapter=<class>} the adapter (default {@link I10Adapter}), {@code -Ddrishti.record.corpus=<file>} the
 * formula corpus (default: engine-analytics' test resource in the engines checkout, {@code drishti.engines.home}).
 */
@Tag("kernel")
class AnswerRecorderRun {

    /** The engines checkout: {@code -Ddrishti.engines.home} (the surefire fork gets the pom property of that name). */
    private static String engines() {
        String home = System.getProperty("drishti.engines.home");
        if (home == null || home.isBlank()) {
            throw new IllegalStateException("harness preflight: drishti.engines.home is not set (the drishti-platform-engines checkout)");
        }
        return home;
    }

    @Test
    @EnabledIfSystemProperty(named = "drishti.record.out", matches = ".+")
    void recordTheAnswers() throws Exception {
        String adapter = System.getProperty("drishti.record.adapter", I10Adapter.class.getName());
        RecorderAdapter a = (RecorderAdapter) Class.forName(adapter).getDeclaredConstructor().newInstance();
        Preflight.requireServices();                                         // i10 W5.4: before any case: services resolve, one copy of the engine
        String against = System.getProperty("drishti.record.against");      // a recording to be compared with: its DuckDB version and threads must be this run's
        if (against != null && !against.isBlank()) {
            Preflight.againstRecording(a.describe(), Path.of(against), Integer.getInteger("drishti.record.threads", 1));
        }
        int big = Integer.getInteger("drishti.record.big-rows", 1_200_000);
        if (big > 10_000_000) {
            throw new IllegalArgumentException("drishti.record.big-rows is capped at 10 million");
        }
        Path corpus = Path.of(System.getProperty("drishti.record.corpus", Path.of(engines(), "java", "engine-analytics", "src", "test", "resources",
                "formula-parity", "corpus.yaml").toString()));
        Preflight.requireCorpus(corpus);                                     // before any case: the file is there and holds the recording's 76 formulas
        AnswerRecorder.record(a, new AnswerRecorder.Config(Path.of(System.getProperty("drishti.record.out")), Integer.getInteger("drishti.record.threads", 1),
                Integer.getInteger("drishti.record.rows", 10_000), big, corpus, System.getProperty("drishti.record.label", "")));
    }
}

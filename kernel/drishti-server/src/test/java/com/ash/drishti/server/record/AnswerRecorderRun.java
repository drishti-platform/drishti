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
package com.ash.drishti.server.record;

import com.ash.lake.tck.TestRoots;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Runs the answer recorder (it records nothing and fails nothing unless {@code -Ddrishti.record.out=<folder>} is given):
 * {@code -Ddrishti.record.threads=N} DuckDB's threads (default 1), {@code -Ddrishti.record.rows} the trades table (10000),
 * {@code -Ddrishti.record.big-rows} the scale table (1200000; never more than 10 million), {@code -Ddrishti.record.label},
 * {@code -Ddrishti.record.adapter=<class>} the adapter (default {@link I9fAdapter}), {@code -Ddrishti.record.corpus=<file>} the
 * formula corpus (default: the framework's bicompute test resource).
 */
@Tag("kernel")
class AnswerRecorderRun {

    @Test
    @EnabledIfSystemProperty(named = "drishti.record.out", matches = ".+")
    void recordTheAnswers() throws Exception {
        String adapter = System.getProperty("drishti.record.adapter", I9fAdapter.class.getName());
        RecorderAdapter a = (RecorderAdapter) Class.forName(adapter).getDeclaredConstructor().newInstance();
        int big = Integer.getInteger("drishti.record.big-rows", 1_200_000);
        if (big > 10_000_000) {
            throw new IllegalArgumentException("drishti.record.big-rows is capped at 10 million");
        }
        Path corpus = Path.of(System.getProperty("drishti.record.corpus", Path.of(TestRoots.repo(), "compute", "drishti-bicompute", "src", "test", "resources",
                "formula-parity", "corpus.yaml").toString()));
        AnswerRecorder.record(a, new AnswerRecorder.Config(Path.of(System.getProperty("drishti.record.out")), Integer.getInteger("drishti.record.threads", 1),
                Integer.getInteger("drishti.record.rows", 10_000), big, corpus, System.getProperty("drishti.record.label", "")));
    }
}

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

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.record.RecorderAdapter.PivotHost;
import com.ash.drishtiplatform.framework.server.record.RecorderAdapter.PivotSetup;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The in-process pivot comparison of i10 W5.4: the OLD engine ({@link I9fAdapter}: the framework's {@code drishti-bicompute}, test scope) and the NEW one
 * ({@link I10Adapter}: {@code engines.analytics}) answer every pivot case of the recorder side by side, and each answer is made canonical by the same
 * {@link Canon} (the bits of every figure, the SHA-256 of every encoded state); one differing bit fails the run and names the case. The preflight
 * ({@link Preflight}) fails it before any case when a services file does not resolve, the engine is on the class path twice or the two sides'
 * DuckDB version, threads, memory, shards or local shards differ. BI is not asked here: its old side is the E1 recording (cut map, decision 2), compared by
 * {@code AnswerRecorderRun} and {@code answer_diff.py}. Runs only when asked ({@code -Ddrishti.harness.run=true}); it is a gate step (E2), never part of a
 * lane's tests. {@code -Ddrishti.record.threads} (1) and {@code -Ddrishti.record.rows} (10000) as {@link AnswerRecorderRun}; the scale table is not asked.
 */
@Tag("kernel")
class PivotSideBySideTest {

    @Test
    @EnabledIfSystemProperty(named = "drishti.harness.run", matches = "true")
    void theOldAndTheNewEngineAnswerEveryPivotCaseWithTheSameBits() throws Exception {
        Preflight.requireServices();
        RecorderAdapter old = new I9fAdapter();
        RecorderAdapter now = new I10Adapter();
        Preflight.sameSides(old.describe(), now.describe());
        int threads = Integer.getInteger("drishti.record.threads", 1);
        int rows = Integer.getInteger("drishti.record.rows", 10_000);
        List<PivotCases.Case> cases = new ArrayList<>();
        for (String[] f : corpus()) {
            for (String text : f[0].equals(f[1]) ? List.of(f[0]) : List.of(f[0], f[1])) {
                cases.add(new PivotCases.Case("formula/" + cases.size(), PivotCases.view("rows", List.of("REGION"), "columns", List.of("DESK"),
                        "values", List.of(PivotCases.measure(text, "F"))), null, null, null, false));
            }
        }
        cases.addAll(PivotCases.builtIns());
        cases.addAll(PivotCases.structure());
        List<String> differing = new ArrayList<>();
        int asked = 0;
        for (AnswerRecorder.Sharding s : AnswerRecorder.SHARDINGS) {
            try (PivotHost oldBase = old.openPivot(new PivotSetup(rows, 42, threads, s.local(), s.nodes(), false));
                    PivotHost oldUnits = old.openPivot(new PivotSetup(rows, 42, threads, s.local(), s.nodes(), true));
                    PivotHost newBase = now.openPivot(new PivotSetup(rows, 42, threads, s.local(), s.nodes(), false));
                    PivotHost newUnits = now.openPivot(new PivotSetup(rows, 42, threads, s.local(), s.nodes(), true))) {
                for (PivotCases.Case c : cases) {
                    for (String reader : PivotCases.READERS) {
                        asked++;
                        String a = canonical(c.units() ? oldUnits : oldBase, c, reader);
                        String b = canonical(c.units() ? newUnits : newBase, c, reader);
                        if (!a.equals(b)) {
                            differing.add(s.name() + "/" + c.id() + "/" + reader);
                        }
                    }
                }
            }
        }
        assertThat(asked).as("cases asked").isGreaterThan(1000);
        assertThat(differing).as("pivot cases whose bits differ between drishti-bicompute and engines.analytics at " + threads + " thread(s)").isEmpty();
    }

    /** The answer (and, for a view, its states) as the recorder writes the line. */
    private static String canonical(PivotHost host, PivotCases.Case c, String reader) {
        if (c.op() != null) {
            return Canon.of(host.operation(reader, c.view(), c.op(), c.args()));
        }
        Map<String, Object> answer = host.query(reader, c.view(), c.scale());
        boolean refused = answer.containsKey("refused") || answer.containsKey("failed");
        return Canon.of(answer) + (refused ? "" : Canon.of(host.states(reader, c.view())));
    }

    /** The shipped corpus as {@code [formula as written, formula as asked]}. */
    @SuppressWarnings("unchecked")
    private static List<String[]> corpus() throws Exception {
        Path file = Path.of(System.getProperty("drishti.record.corpus", Path.of(TestRoots.repo(), "compute", "drishti-bicompute", "src", "test", "resources",
                "formula-parity", "corpus.yaml").toString()));
        Map<String, Object> m = new ObjectMapper(new YAMLFactory()).readValue(file.toFile(), Map.class);
        List<String[]> out = new ArrayList<>();
        for (Object o : (List<Object>) m.get("formulas")) {
            Map<String, Object> e = (Map<String, Object>) o;
            String formula = String.valueOf(e.get("formula"));
            out.add(new String[] {formula, e.get("rachana") == null ? formula : String.valueOf(e.get("rachana"))});
        }
        return out;
    }
}

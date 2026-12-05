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
package com.ash.drishti.banking.var;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The scenario matrix's CSV and JSON Lines files (the cases the console's own export tests held): gaps are empty or null, never zeros. */
@Tag("module")
@Tag("module-banking")
class VarMatrixExportTest {

    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            out.put((String) kv[i], kv[i + 1]);
        }
        return out;
    }

    private static Map<String, Object> answer() {
        return m("id", "T1", "scope", "TRD:T1", "by", "scenario", "labels", m("var", "VaR 99% 1-day", "es", "ES 97.5% 1-day", "basePv", "Base PV"),
                "dates", List.of(
                        m("date", "2026-09-28", "source", "engine", "gap", "DRS-5203 the VaR inputs of 2026-09-28 are not loaded, 2 batch ids"),
                        m("date", "2026-09-29", "source", "lake", "gap", null, "var", 800.0, "es", 800.0, "k", 1, "basePv", 1000.0),
                        m("date", "2026-09-30", "source", "open", "gap", null, "var", 1000.0, "es", 1000.0, "k", 1, "basePv", 1000.0)),
                "rows", List.of(m("scenario", "2026-08-31", "2026-09-28", null, "2026-09-29", -800.0, "2026-09-30", -1000.0),
                        m("scenario", "2026-09-01", "2026-09-28", null, "2026-09-29", 160.0, "2026-09-30", 200.0)));
    }

    @Test
    void theCsvSaysTheGapsAndNeverWritesZeros() {
        List<String> lines = VarMatrixExport.csv(answer()).lines().toList();
        assertThat(lines.get(0)).isEqualTo("scenario,2026-09-28,2026-09-29,2026-09-30");
        assertThat(lines.get(1)).isEqualTo("2026-08-31,,-800.0,-1000.0");
        assertThat(lines).contains("VaR 99% 1-day,,800.0,1000.0", "Base PV,,1000.0,1000.0", "VaR rank (k),,1,1", "source,engine,lake,open");
        assertThat(lines.get(lines.size() - 1)).startsWith("gap,\"DRS-5203 the VaR inputs of 2026-09-28 are not loaded, 2 batch ids\"");
    }

    @Test
    void aByTradeMatrixHasATotalRowInPlaceOfTheSummary() {
        Map<String, Object> a = m("by", "trade", "scope", "POS:P1", "rows", List.of(m("trade", "T1", "2026-09-30", -1.5)),
                "dates", List.of(m("date", "2026-09-30", "total", -1.5)));
        assertThat(VarMatrixExport.csv(a).lines().limit(3).toList()).containsExactly("trade,2026-09-30", "T1,-1.5", "total,-1.5");
    }

    @Test
    void jsonLinesIsARecordARowThenARecordADateWithNullsForGaps() throws Exception {
        ObjectMapper json = new ObjectMapper();
        List<JsonNode> recs = new ArrayList<>();
        for (String l : VarMatrixExport.jsonl(answer()).split("\n")) {
            recs.add(json.readTree(l));
        }
        assertThat(recs).hasSize(5);
        assertThat(recs.get(0).get("record").asText()).isEqualTo("row");
        assertThat(recs.get(0).get("scenario").asText()).isEqualTo("2026-08-31");
        assertThat(recs.get(0).get("values").get("2026-09-28").isNull()).isTrue();
        assertThat(recs.get(0).get("values").get("2026-09-30").asDouble()).isEqualTo(-1000.0);
        assertThat(recs.get(2).get("record").asText()).isEqualTo("date");
        assertThat(recs.get(2).get("gap").asText()).startsWith("DRS-5203");
        assertThat(recs.get(3).get("var").asDouble()).isEqualTo(800.0);
        assertThat(recs.get(3).get("gap").isNull()).isTrue();
        assertThat(VarMatrixExport.jsonl(m("rows", List.of(), "dates", List.of()))).isEmpty();
    }

    @Test
    void theFileNameIsTheScopeAndTheLastDate() {
        assertThat(VarMatrixExport.filename(answer(), "csv")).isEqualTo("scenario-matrix-TRD-T1-2026-09-30.csv");
        assertThat(VarMatrixExport.filename(m("dates", List.of()), "jsonl")).isEqualTo("scenario-matrix-matrix-.jsonl");
    }
}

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
package com.ash.drishtiplatform.framework.server.data;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.analytics.host.query.ArrowTestReader;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Owner rule (12-29): server VaR stays exactly as it is, and the transport only delivers it. The answers of VaR contributions
 * ({@code /api/v1/risk/var/contributions}: records with desks, counts, VaR, ES, contributions, the parametric columns and {@code partial}) and
 * of the scenario matrix ({@code /api/v1/risk/var/matrix}: one record per scenario with a P&amp;L column per position) are written by
 * {@link ArrowAnswers}. The digests below were taken from the single-batch writer of v2.9.11.i_11 before TR15-2 (data-transport design 7):
 * an answer of at most 65,536 rows is one batch and must give the very same bytes; a larger one is several batches whose cells are
 * bit-equal (every double compared by its raw bits, negative zero, the smallest subnormal and the extremes included).
 */
@Tag("kernel")
class ArrowAnswersBitEqualTest {

    /** sha-256 of the bytes v2.9.11.i_11's single-batch writer gave for each answer below (taken 2026-12-29 before the change). */
    static final Map<String, String> BEFORE = Map.of(
            "contributions", "a63ada4be4045779f70f9c34067c5619fd29ece9be55a0bbd014332f3c6e51f6",
            "matrix", "36924b05890554c4d36863a980d55ab5d4f88181dde8ba8e3d8e3b8477d9edca",
            "rows", "dae1fe949bffdc6e4b828c9421e8694377686bbdc6ddfc55653689cce06f1fef");

    static final double[] EDGES = {-0.0, 0.0, Double.MIN_VALUE, -Double.MIN_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, 1.0e-300, 0.1 + 0.2};

    static double value(Random r, int i) {
        return i < EDGES.length ? EDGES[i] : (r.nextDouble() - 0.5) * Math.pow(10, r.nextInt(12));
    }

    /** A VaR contributions answer as the engine gives it (the tooltips' lines removed for Arrow, as VarController does). */
    static Map<String, Object> contributions(int n) {
        Random r = new Random(20261229L);
        List<Map<String, Object>> rows = new ArrayList<>();
        String[] desks = {"FX-SPOT", "RATES-NY", "CREDIT-EU", "COMMOD"};
        for (int i = 0; i < n; i++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("node", "book-" + i);
            row.put("desk", desks[i % desks.length]);
            row.put("ccy", i % 3 == 0 ? "USD" : "CAD");
            row.put("childCount", (long) (i % 17));
            row.put("var", value(r, i));
            row.put("es", value(r, i + 1));
            row.put("contribution", i % 11 == 0 ? null : value(r, i + 2));
            row.put("parametricVar", i % 4 == 0 ? null : value(r, i + 3));
            row.put("partial", i % 9 == 0);
            rows.add(row);
        }
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("scope", "ALL");
        a.put("asOf", "2026-12-29");
        a.put("ccy", "USD");
        a.put("var", 1234567.891);
        a.put("rows", rows);
        return a;
    }

    /** A scenario matrix answer: one record per scenario day, a P&amp;L column per position. */
    static Map<String, Object> matrix(int scenarios, int positions) {
        Random r = new Random(7L);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int s = 0; s < scenarios; s++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("scenario", "2025-" + String.format("%05d", s));
            for (int p = 0; p < positions; p++) {
                row.put("T" + p, value(r, s * positions + p));
            }
            rows.add(row);
        }
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("ids", List.of("T1"));
        a.put("days", scenarios);
        a.put("rows", rows);
        return a;
    }

    static Map<String, Object> grid(int n) {
        List<List<Object>> rows = new ArrayList<>();
        Random r = new Random(3L);
        for (int i = 0; i < n; i++) {
            rows.add(java.util.Arrays.asList("T-" + i, i % 2 == 0 ? "BUY" : "SELL", i % 13 == 0 ? null : (long) i * 1_000_003L, value(r, i)));
        }
        return new LinkedHashMap<>(Map.of("columns", List.of(Map.of("name", "id"), Map.of("name", "side"), Map.of("name", "qty"), Map.of("name", "pv")),
                "rows", rows));
    }

    static String sha(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }

    @Test
    void varContributionsTheMatrixAndAGridGiveTheSameBytesAsBefore() throws Exception {
        assertThat(sha(ArrowAnswers.encode(contributions(500), "records", "rows").orElseThrow())).as("contributions").isEqualTo(BEFORE.get("contributions"));
        assertThat(sha(ArrowAnswers.encode(matrix(1000, 40), "records", "rows").orElseThrow())).as("matrix").isEqualTo(BEFORE.get("matrix"));
        assertThat(sha(ArrowAnswers.encode(grid(3000), "rows", "rows").orElseThrow())).as("rows").isEqualTo(BEFORE.get("rows"));
    }
}

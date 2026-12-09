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
package com.ash.drishtiplatform.framework.server.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The five risk statistics (drawdown, Sharpe, HHI, the two FRTB aggregation formulas) return the numbers the browser's old Python
 * returned. Kupiec is not here: it waits with the VaR functions for the engine's Backtest (one Kupiec, not a third).
 * {@code riskstats-vectors.json}: 50 cases per function, generated once from drishti_quant.py at commit b23f3b95df.
 */
@Tag("kernel")
class RiskStatsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static Map<String, Object> run(String fn, String body) throws Exception {
        return RiskStats.run(fn, JSON.readTree(body));
    }

    private static double d(Map<String, Object> m, String k) {
        return ((Number) m.get(k)).doubleValue();
    }

    private static String refused(String fn, String body) {
        DrishtiException e = assertThrows(DrishtiException.class, () -> run(fn, body));
        assertEquals(ErrorCode.BAD_REQUEST, e.errorCode(), body);
        return e.getMessage();
    }

    /** Relative 1e-12 (an absolute floor of 1e-12 for values near zero); NaN equals NaN. */
    private static void same(double want, double got, String what) {
        if (Double.isNaN(want)) {
            assertTrue(Double.isNaN(got), what + ": wanted NaN, got " + got);
            return;
        }
        assertEquals(want, got, Math.max(1e-12, 1e-12 * Math.abs(want)), what);
    }

    private static double num(JsonNode n) {
        return n.isTextual() ? Double.parseDouble(n.asText()) : n.asDouble();
    }

    @Test
    void fiftyRecordedCasesPerFunctionMatchThePythonTheyReplace() throws Exception {
        JsonNode all;
        try (InputStream in = RiskStatsTest.class.getResourceAsStream("/riskstats-vectors.json")) {
            all = JSON.readTree(in);
        }
        int n = 0;
        for (var it = all.fields(); it.hasNext();) {
            var f = it.next();
            assertEquals(50, f.getValue().size(), f.getKey());
            for (JsonNode c : f.getValue()) {
                String what = f.getKey() + " " + c.get("in");
                Map<String, Object> got = RiskStats.run(f.getKey(), c.get("in"));
                JsonNode out = c.get("out");
                if (f.getKey().equals("max-drawdown")) {
                    same(num(out.get("drawdown")), d(got, "drawdown"), what);
                    assertEquals(out.get("peak").asInt(), got.get("peak"), what + " peak");           // positions exact
                    assertEquals(out.get("trough").asInt(), got.get("trough"), what + " trough");
                    @SuppressWarnings("unchecked") List<Double> series = (List<Double>) got.get("series");
                    assertEquals(out.get("series").size(), series.size(), what);
                    for (int i = 0; i < series.size(); i++) {
                        same(num(out.get("series").get(i)), series.get(i), what + " series " + i);
                    }
                } else {
                    same(num(out.get("value")), d(got, "value"), what);
                }
                n++;
            }
        }
        assertEquals(250, n);
    }

    @Test
    void theNamedExamplesStillHold() throws Exception {
        Map<String, Object> dd = run("max-drawdown", "{\"values\":[100,120,90,95,130,70,80]}");
        assertEquals(-60.0, d(dd, "drawdown"));
        assertEquals(4, dd.get("peak"));
        assertEquals(5, dd.get("trough"));
        assertEquals(List.of(0.0, 0.0, -30.0, -25.0, 0.0, -60.0, -50.0), dd.get("series"));
        assertEquals(0.5, d(run("hhi", "{\"amounts\":[5,-5]}"), "value"), 1e-15);
        assertTrue(Double.isNaN(d(run("hhi", "{\"amounts\":[0,0]}"), "value")));
        assertTrue(Double.isNaN(d(run("sharpe", "{\"pnl\":[1]}"), "value")));
        assertEquals(1.0, d(run("frtb-bucket-charge", "{\"ws\":[3,-4],\"rho\":1.0}"), "value"), 1e-12);
    }

    @Test
    void kupiecIsNotServedHere() {
        String words = refused("kupiec-pof", "{\"exceptions\":8,\"n\":500}");
        assertTrue(words.contains("kupiec-pof") && !words.contains("kupiec-pof,") , words);
        assertTrue(words.contains("max-drawdown, sharpe, hhi, frtb-bucket-charge, frtb-across-buckets"), words);
    }

    @Test
    void anElementThatIsNotANumberIsRefusedInWordsNeverReadAsZero() {
        assertTrue(refused("hhi", "{\"amounts\":[1,null,3]}").contains("'amounts'[1]"));
        assertTrue(refused("hhi", "{\"amounts\":[1,\"x\",3]}").contains("'amounts'[1]"));
        assertTrue(refused("hhi", "{\"amounts\":[1,[2],3]}").contains("'amounts'[1]"));
        assertTrue(refused("hhi", "{\"amounts\":[1,\"NaN\"]}").contains("'amounts'[1]"));
        assertTrue(refused("hhi", "{}").contains("'amounts'"));
        assertTrue(refused("frtb-bucket-charge", "{\"ws\":[1,2],\"rho\":[[1,\"a\"],[0.5,1]]}").contains("rho"));
        assertTrue(refused("frtb-bucket-charge", "{\"ws\":[1,2]}").contains("rho"));
    }

    @Test
    void lengthsAndParametersAreChecked() {
        assertTrue(refused("frtb-across-buckets", "{\"kb\":[1,2,3],\"sb\":[1,2],\"gamma\":0.5}").contains("same length"));
        assertTrue(refused("sharpe", "{\"pnl\":[1,2,3],\"periods\":0}").contains("periods"));
        assertTrue(refused("sharpe", "{\"pnl\":[1,2,3],\"periods\":2.5}").contains("periods"));
        assertTrue(refused("frtb-bucket-charge", "{\"ws\":[1,2],\"rho\":[[1]]}").contains("2 x 2"));
        assertTrue(refused("max-drawdown", "{\"values\":[]}").contains("max-drawdown"));
    }

    @Test
    void aScalarCorrelationOverTheLimitIsRefusedAndNeverBuildsAMatrix() throws Exception {
        int n = RiskStats.MAX_VECTOR;
        StringBuilder ws = new StringBuilder("[");
        for (int i = 0; i < n; i++) {
            ws.append(i == 0 ? "" : ",").append("1");
        }
        ws.append(",1]");
        String words = refused("frtb-bucket-charge", "{\"ws\":" + ws + ",\"rho\":0.5}");
        assertTrue(words.contains("'ws'") && words.contains(String.valueOf(n)), words);
        // at the limit a scalar correlation is answered without an n x n array (the 3.2 GB request of the review)
        String atLimit = ws.substring(0, ws.length() - 3) + "]";
        long before = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        double v = d(run("frtb-bucket-charge", "{\"ws\":" + atLimit + ",\"rho\":0.5}"), "value");
        long after = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        assertEquals(Math.sqrt(n + 0.5 * ((double) n * n - n)), v, 1e-9 * v);
        assertTrue(after - before < 100_000_000L, "no n x n matrix: " + (after - before));
    }
}

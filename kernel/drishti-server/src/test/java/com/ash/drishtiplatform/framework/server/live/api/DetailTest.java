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
package com.ash.drishtiplatform.framework.server.live.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The level-of-detail computations: output sizes, M4's min and max per column, bins that add up, and a request refused in words. */
@Tag("kernel")
class DetailTest {

    private static final com.ash.drishtiplatform.framework.server.data.ChartMarks MARKS = new com.ash.drishtiplatform.framework.server.analytics.host.EngineChartMarks();

    private static List<Object[]> series(int n) {
        Random r = new Random(7);
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            rows.add(new Object[] {(double) i, Math.sin(i / 50.0) * 100 + r.nextGaussian()});
        }
        return rows;
    }

    private static Detail.Scan over(List<Object[]> rows) {
        return (cols, sink) -> rows.forEach(sink);
    }

    @SuppressWarnings("unchecked")
    @Test
    void m4KeepsAtMostFourPointsPerColumnAndEveryColumnsExtremes() throws Exception {
        List<Object[]> rows = series(100_000);
        Detail.Request r = Detail.Request.of("m4", Map.of("x", "t", "y", "v", "buckets", 100), Detail.DEFAULT_MAX_ROWS);
        Map<String, Object> a = Detail.answer("t", r, over(rows), MARKS);
        List<double[]> pts = (List<double[]>) a.get("points");
        assertThat(pts.size()).isLessThanOrEqualTo(400).isGreaterThan(100);
        assertThat(a.get("rows")).isEqualTo(100_000L);
        Map<String, Object> marks = (Map<String, Object>) a.get("marks");           // the same marks as every chart ask
        assertThat(marks).containsEntry("thinned", true).containsEntry("method", "m4").containsEntry("thinnedIn", 100_000L)
                .containsEntry("thinnedOut", (long) pts.size()).containsEntry("partial", false);
        double from = 0;
        double width = 99_999;
        double[] min = new double[100];
        double[] max = new double[100];
        java.util.Arrays.fill(min, Double.POSITIVE_INFINITY);
        java.util.Arrays.fill(max, Double.NEGATIVE_INFINITY);
        for (Object[] row : rows) {
            int b = Math.min(99, (int) (((double) row[0] - from) / width * 100));
            min[b] = Math.min(min[b], (double) row[1]);
            max[b] = Math.max(max[b], (double) row[1]);
        }
        double[] gotMin = min.clone();
        double[] gotMax = max.clone();
        java.util.Arrays.fill(gotMin, Double.POSITIVE_INFINITY);
        java.util.Arrays.fill(gotMax, Double.NEGATIVE_INFINITY);
        for (double[] p : pts) {
            int b = Math.min(99, (int) ((p[0] - from) / width * 100));
            gotMin[b] = Math.min(gotMin[b], p[1]);
            gotMax[b] = Math.max(gotMax[b], p[1]);
        }
        assertThat(gotMin).containsExactly(min);
        assertThat(gotMax).containsExactly(max);
        for (int i = 1; i < pts.size(); i++) {
            assertThat(pts.get(i)[0]).isGreaterThanOrEqualTo(pts.get(i - 1)[0]);
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void binsAddUpToTheRowsAndTheLastBinIsClosed() throws Exception {
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i <= 100; i++) {
            rows.add(new Object[] {(double) i});
        }
        rows.add(new Object[] {null});
        Map<String, Object> a = Detail.answer("t", Detail.Request.of("bins", Map.of("x", "v", "bins", 10), Detail.DEFAULT_MAX_ROWS), over(rows), MARKS);
        List<Long> counts = (List<Long>) a.get("counts");
        assertThat(counts).hasSize(10);
        assertThat(counts.stream().mapToLong(Long::longValue).sum()).isEqualTo(101);
        assertThat(counts.get(9)).isEqualTo(11);          // 90..100 inclusive
        assertThat(a.get("nulls")).isEqualTo(1L);
        assertThat((List<Double>) a.get("edges")).hasSize(11).startsWith(0.0).endsWith(100.0);
    }

    @Test
    void aGivenRangeScansOnceAndCountsWhatFallsOutside() throws Exception {
        int[] scans = {0};
        Detail.Scan s = (cols, sink) -> {
            scans[0]++;
            series(1000).forEach(sink);
        };
        Map<String, Object> a = Detail.answer("t", Detail.Request.of("m4", Map.of("x", "t", "y", "v", "from", 0, "to", 499, "buckets", 10),
                Detail.DEFAULT_MAX_ROWS), s, MARKS);
        assertThat(scans[0]).isEqualTo(1);
        assertThat(a.get("rows")).isEqualTo(500L);
        assertThat(a.get("outside")).isEqualTo(500L);
    }

    @Test
    void filtersApplyBeforeBinning() throws Exception {
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            rows.add(new Object[] {(double) i, (double) i, i % 2 == 0 ? "A" : "B"});
        }
        Map<String, Object> req = Map.of("x", "t", "y", "v", "buckets", 5, "filterModel", Map.of("k", Map.of("type", "set", "values", List.of("A"))));
        Detail.Request r = Detail.Request.of("m4", req, Detail.DEFAULT_MAX_ROWS);
        assertThat(r.columns()).containsExactly("t", "v", "k");
        assertThat(Detail.answer("t", r, over(rows), MARKS).get("rows")).isEqualTo(50L);
    }

    @Test
    void badRequestsAndTooManyRowsAreRefusedInWords() {
        assertThatThrownBy(() -> Detail.Request.of("m4", Map.of("x", "t"), 10)).isInstanceOf(DrishtiException.class).hasMessageContaining("needs y");
        assertThatThrownBy(() -> Detail.Request.of("m4", Map.of("y", "t"), 10)).hasMessageContaining("needs x");
        assertThatThrownBy(() -> Detail.Request.of("bins", Map.of("x", "t", "bins", 100000), 10)).hasMessageContaining("bins runs from 1 to 1000");
        assertThatThrownBy(() -> Detail.answer("t", Detail.Request.of("bins", Map.of("x", "t"), 50), over(series(100)), MARKS)).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("more than 50 rows");
    }
}

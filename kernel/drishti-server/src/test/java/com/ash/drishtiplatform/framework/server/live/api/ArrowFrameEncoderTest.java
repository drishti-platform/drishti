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

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The Arrow form of the live channel against the JSON form, change for change: for the same changes, both read back to the same changes
 * (and so to the same table), whatever they carry: masked cells (with and without a reason, and the host's own mask text), nulls, wide
 * rows, partial rows, removes of one- and two-part keys, resets, conflated changes, types that change, and changes without rows.
 */
@Tag("kernel")
@Timeout(value = 120, unit = TimeUnit.SECONDS)
class ArrowFrameEncoderTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final List<String> KEY = List.of("ID", "LEG");

    /** Both forms of the same changes, read back. */
    record Both(List<Map<String, Object>> json, LiveFrames.Decoded arrow) {}

    static Both encode(List<Map<String, Object>> changes, List<String> key) throws Exception {
        ByteArrayOutputStream j = new ByteArrayOutputStream();
        ByteArrayOutputStream a = new ByteArrayOutputStream();
        try (FrameEncoder je = new JsonFrameEncoder(JSON); FrameEncoder ae = new ArrowFrameEncoder(JSON, "trade", key)) {
            for (Map<String, Object> c : changes) {
                je.write(c, j);
                ae.write(c, a);
            }
        }
        return new Both(LiveFrames.sse(j.toByteArray()), LiveFrames.arrow(a.toByteArray()));
    }

    static void assertSame(List<Map<String, Object>> input, Both both) throws Exception {
        assertThat(both.json()).hasSameSizeAs(input);
        assertThat(both.arrow().changes()).hasSameSizeAs(input);
        for (int i = 0; i < input.size(); i++) {
            assertThat(LiveFrames.canonical(both.arrow().changes().get(i))).as("change %d", i).isEqualTo(LiveFrames.canonical(both.json().get(i)));
            assertThat(LiveFrames.canonical(both.json().get(i))).as("change %d as sent", i).isEqualTo(LiveFrames.canonical(input.get(i)));
        }
    }

    static Map<String, Object> m(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    static Map<String, Object> msg(long seq, Map<String, Object> data) {
        return m("t", "msg", "topic", "rdp.trade", "stream", "rdp.trade", "epoch", "e1", "seq", seq, "kind", "rows", "data", data);
    }

    // ---- random changes -----------------------------------------------------------------------------------------------

    /** A cell of a column: mostly the column's own kind, sometimes null, masked, the host's mask text, or (rarely) another kind. */
    static Object cell(Random r, int col) {
        int roll = r.nextInt(100);
        if (roll < 8) {
            return null;
        }
        if (roll < 12) {
            return Map.of("$masked", true);
        }
        if (roll < 14) {
            return m("$masked", true, "reason", "no-entitlement");
        }
        if (roll < 16) {
            return "•••";
        }
        int kind = roll < 19 ? r.nextInt(9) : col % 9;
        return switch (kind) {
            case 0 -> "s" + r.nextInt(1000) + (r.nextBoolean() ? "" : " é中\"\\\n");
            case 1 -> r.nextBoolean() ? r.nextLong() : (long) r.nextInt(100);
            case 2 -> r.nextDouble() * 1e6 - 5e5;
            case 3 -> r.nextBoolean();
            case 4 -> (float) r.nextInt(1000) / 8f;
            case 5 -> r.nextInt(50);
            case 6 -> new BigDecimal(r.nextInt(100000)).movePointLeft(2);
            case 7 -> m("a", r.nextInt(10), "b", List.of("x", r.nextBoolean()));
            default -> List.of(r.nextInt(5), "y", m("z", null));
        };
    }

    static Map<String, Object> row(Random r, int id, int width, boolean partial) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", "T" + id);
        row.put("LEG", (long) (id % 3));
        for (int c = 0; c < width; c++) {
            if (!partial || r.nextInt(3) > 0) {
                row.put("C" + c, cell(r, c));
            }
        }
        return row;
    }

    static List<Map<String, Object>> changes(Random r, int n, int width) {
        List<Map<String, Object>> out = new ArrayList<>();
        long seq = 0;
        for (int i = 0; i < n; i++) {
            int roll = r.nextInt(100);
            if (roll < 5) {
                out.add(m("t", "gap", "epoch", "e1", "seq", seq, "recoverable", false));
                continue;
            }
            if (roll < 8) {
                out.add(m("t", "subd", "sub", "s-" + i, "table", "trade"));
                continue;
            }
            seq++;
            Map<String, Object> data = m("table", "trade");
            if (roll < 12) {
                List<Object> reset = new ArrayList<>();
                for (int k = r.nextInt(6); k > 0; k--) {
                    reset.add(row(r, r.nextInt(40), width, false));
                }
                data.put("reset", reset);
            }
            if (r.nextInt(3) == 0) {
                List<Object> remove = new ArrayList<>();
                for (int k = 1 + r.nextInt(4); k > 0; k--) {
                    int id = r.nextInt(40);
                    remove.add(r.nextInt(10) == 0 ? List.of("T" + id) : List.of("T" + id, (long) (id % 3)));
                }
                data.put("remove", remove);
            }
            for (String op : List.of("update", "add")) {
                if (r.nextInt(op.equals("update") ? 2 : 4) == 0) {
                    List<Object> rows = new ArrayList<>();
                    boolean partial = r.nextInt(4) == 0;
                    for (int k = 1 + r.nextInt(8); k > 0; k--) {
                        rows.add(row(r, r.nextInt(40), width, partial));
                    }
                    data.put(op, rows);
                }
            }
            if (r.nextInt(10) == 0) {
                data.put("update", List.of());                         // an empty list stays an empty list
            }
            if (r.nextInt(8) == 0) {
                data.put("total", (long) r.nextInt(500));
                data.put("top", List.of(List.of("T1", 1L)));
            }
            Map<String, Object> f = msg(seq, data);
            if (r.nextInt(6) == 0) {
                f.put("first", Math.max(1, seq - 3));                     // a conflated change
            }
            out.add(f);
        }
        return out;
    }

    @Test
    void randomChangesReadBackTheSameInBothForms() throws Exception {
        for (int seed = 1; seed <= 60; seed++) {
            Random r = new Random(seed);
            List<Map<String, Object>> in = changes(r, 40, seed % 5 == 0 ? 220 : 1 + r.nextInt(12));
            Both both = encode(in, KEY);
            assertSame(in, both);
            assertThat(LiveFrames.apply(KEY, both.arrow().changes())).as("seed %d", seed).isEqualTo(LiveFrames.apply(KEY, both.json()));
        }
    }

    @Test
    void theFirstBatchCarriesTheSchemaLaterOnesReuseItAndAChangeOfTypeSendsItAgain() throws Exception {
        List<Map<String, Object>> in = List.of(
                msg(1, m("table", "trade", "update", List.of(m("ID", "T1", "LEG", 0L, "N", 5L, "B", "X")))),
                msg(2, m("table", "trade", "update", List.of(m("ID", "T2", "LEG", 1L, "N", 6L, "B", "Y")))),
                msg(3, m("table", "trade", "update", List.of(m("ID", "T2", "LEG", 1L, "N", null, "B", null)))),
                msg(4, m("table", "trade", "update", List.of(m("ID", "T3", "LEG", 1L, "N", 6.5, "B", "Z")))),    // N: whole numbers, then a double
                msg(5, m("table", "trade", "update", List.of(m("ID", "T4", "LEG", 1L, "N", 7L, "B", "Z")))),     // carried by the widened column
                msg(6, m("table", "trade", "remove", List.of(List.of("T1", 0L)))),
                msg(7, m("table", "trade", "remove", List.of(List.of("T2", 1L)))),
                msg(8, m("table", "trade", "update", List.of(m("ID", "T5", "LEG", 1L, "N", Map.of("$masked", true), "B", "Z")))));
        Both both = encode(in, KEY);
        assertSame(in, both);
        // rows schema at 1, again at 4 (N widened) and at 8 (N gains its mask column); keys schema at 6 only
        assertThat(both.arrow().schemas()).isEqualTo(4);
        assertThat(both.arrow().batches()).isEqualTo(8);
        assertThat(both.arrow().ids()).containsExactly("e1:1", "e1:2", "e1:3", "e1:4", "e1:5", "e1:6", "e1:7", "e1:8");
    }

    @Test
    void rowsOfDifferentFieldsGoInDifferentBatchesSoAnAbsentFieldIsNeverANull() throws Exception {
        List<Map<String, Object>> in = List.of(msg(1, m("table", "trade", "update", List.of(
                m("ID", "T1", "LEG", 0L, "N", 1L), m("ID", "T2", "LEG", 0L), m("ID", "T3", "LEG", 0L, "N", null), m("LEG", 0L, "ID", "T4")))));
        Both both = encode(in, KEY);
        assertSame(in, both);
        assertThat(both.arrow().batches()).isEqualTo(4);                 // {ID,LEG,N} | {ID,LEG} | {ID,LEG,N} | {ID,LEG} (any order)
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) ((Map<String, Object>) both.arrow().changes().get(0).get("data")).get("update");
        assertThat(rows.get(1)).doesNotContainKey("N");
        assertThat(rows.get(2)).containsEntry("N", null);
    }

    @Test
    void aChangeWithoutRowsAndAnythingElseGoesAsOneEvent() throws Exception {
        List<Map<String, Object>> in = List.of(
                m("t", "gap", "epoch", "e1", "seq", 4L, "recoverable", false, "expired", true),
                m("t", "subd", "sub", "abc", "table", "trade"),
                msg(5, m("table", "trade", "total", 17L)),
                msg(6, m("table", "trade", "update", List.of())),
                msg(7, m("table", "trade", "remove", List.of("T1"))));    // a bare key: not the protocol's shape, so said as JSON
        Both both = encode(in, KEY);
        assertSame(in, both);
        assertThat(both.arrow().events()).isEqualTo(5);
        assertThat(both.arrow().batches()).isZero();
    }

    @Test
    void aColumnOfOnlyNullsOrOnlyMasksIsANullColumnInEveryBatchAndThenTakesItsType() throws Exception {
        List<Map<String, Object>> in = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {                          // more rows than one buffer's first capacity, all null or masked
            List<Object> rows = new ArrayList<>();
            for (int k = 0; k < 5_000; k++) {
                rows.add(m("ID", "T" + k, "LEG", 0L, "NONE", null, "HIDDEN", Map.of("$masked", true)));
            }
            in.add(msg(i, m("table", "trade", "update", rows)));
        }
        in.add(msg(6, m("table", "trade", "update", List.of(m("ID", "T1", "LEG", 0L, "NONE", 4L, "HIDDEN", Map.of("$masked", true))))));
        in.add(msg(7, m("table", "trade", "update", List.of(m("ID", "T1", "LEG", 0L, "NONE", null, "HIDDEN", Map.of("$masked", true))))));
        Both both = encode(in, KEY);
        assertSame(in, both);
        assertThat(both.arrow().schemas()).isEqualTo(2);           // the Null column, then Int64 once a number arrives; a null after fits it
    }

    @Test
    void wideConflatedChangesSplitAtTheBatchLimitAndReadBackWhole() throws Exception {
        List<Object> rows = new ArrayList<>();
        for (int i = 0; i < ArrowFrameEncoder.BATCH_ROWS + 10; i++) {
            rows.add(m("ID", "T" + i, "LEG", 0L, "N", (long) i));
        }
        Map<String, Object> f = msg(9, m("table", "trade", "update", rows));
        f.put("first", 3L);
        Both both = encode(List.of(f), KEY);
        assertSame(List.of(f), both);
        assertThat(both.arrow().batches()).isEqualTo(2);
    }

    @Test
    void theEncoderReusesItsArrowMemoryAndGivesItAllBackWhenClosed() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ArrowFrameEncoder e = new ArrowFrameEncoder(JSON, "trade", KEY);
        List<Map<String, Object>> same = new ArrayList<>();
        for (int i = 1; i <= 200; i++) {
            same.add(msg(i, m("table", "trade", "update", List.of(m("ID", "T" + i, "LEG", 0L, "BOOK", "B" + i % 7, "N", (long) i)))));
        }
        e.write(same.get(0), out);
        long first = e.held();
        assertThat(first).isPositive();
        for (Map<String, Object> c : same.subList(1, same.size())) {
            e.write(c, out);
        }
        assertThat(e.held()).as("one change after another of the same shape: the same buffers").isEqualTo(first);
        e.close();                                       // a child allocator closed with memory still held throws: nothing leaked
        assertThat(e.held()).isZero();
    }

    // ---- the golden frames (the same bytes are read by the console's Node test with Arrow JS and Drishti Elements) ----------

    /** The changes of the golden file: every kind of frame once. */
    static List<Map<String, Object>> golden() {
        return List.of(
                m("t", "subd", "sub", "s1", "table", "trade"),
                msg(1, m("table", "trade", "reset", List.of(
                        m("ID", "T1", "LEG", 0L, "BOOK", "RATES", "QTY", 10.5, "BIG", 9007199254740993L, "LIVE", true,
                                "TRADER", Map.of("$masked", true), "TAGS", List.of("a", "b")),
                        m("ID", "T2", "LEG", 1L, "BOOK", null, "QTY", -2.25, "BIG", 7L, "LIVE", false,
                                "TRADER", m("$masked", true, "reason", "no-entitlement"), "TAGS", null)))),
                msg(2, m("table", "trade", "update", List.of(
                        m("ID", "T1", "LEG", 0L, "BOOK", "CREDIT", "QTY", 11.0, "BIG", 1L, "LIVE", true, "TRADER", Map.of("$masked", true),
                                "TAGS", List.of())))),
                msg(3, m("table", "trade", "remove", List.of(List.of("T2", 1L)))),
                m("t", "msg", "epoch", "e1", "seq", 5L, "first", 4L, "data", m("table", "trade",
                        "remove", List.of(List.of("T9", 0L)),
                        "add", List.of(m("ID", "T3", "LEG", 2L, "BOOK", "FX", "QTY", 1.0, "BIG", 3L, "LIVE", null,
                                "TRADER", Map.of("$masked", true), "TAGS", List.of("c"))))),
                m("t", "gap", "epoch", "e1", "seq", 5L, "recoverable", false));
    }

    static final Path GOLDEN = Path.of(System.getProperty("lake.module.root")).resolve("src/test/resources/live/arrow-frames.bin");
    static final Path GOLDEN_CHANGES = Path.of(System.getProperty("lake.module.root")).resolve("src/test/resources/live/arrow-frames.json");

    @Test
    void theGoldenFramesAreTheseBytes() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ArrowFrameEncoder e = new ArrowFrameEncoder(JSON, "trade", KEY)) {
            for (Map<String, Object> c : golden()) {
                e.write(c, out);
            }
        }
        if (Boolean.getBoolean("drishti.golden.write")) {
            Files.createDirectories(GOLDEN.getParent());
            Files.write(GOLDEN, out.toByteArray());
            Files.writeString(GOLDEN_CHANGES, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(golden()) + "\n");
        }
        assertThat(out.toByteArray()).as("the golden frames changed: run with -Ddrishti.golden.write=true and check the Node test")
                .isEqualTo(Files.readAllBytes(GOLDEN));
        assertThat(LiveFrames.canonical(JSON.readValue(GOLDEN_CHANGES.toFile(), List.class))).isEqualTo(LiveFrames.canonical(golden()));
        assertSame(golden(), encode(golden(), KEY));
    }
}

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
package com.ash.drishtiplatform.framework.server.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.server.live.api.ArrowFrameEncoder;
import com.ash.drishtiplatform.framework.server.live.api.FrameEncoder;
import com.ash.drishtiplatform.framework.server.live.api.JsonFrameEncoder;
import com.ash.drishtiplatform.framework.server.live.api.LiveFrames;
import com.ash.drishtiplatform.rachana.data.Subscription;
import com.ash.drishtiplatform.rachana.data.TableProvider;
import com.ash.drishtiplatform.rachana.live.LiveTables;
import com.ash.drishtiplatform.rachana.live.spi.LiveStream;
import com.ash.drishtiplatform.rachana.live.spi.SnapshotSource;
import com.ash.drishtiplatform.rachana.table.LiveTableSpec;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * The Arrow form of the live channel over Drishti's live tables (Rachana's engine through Drishti's adapter, masks by the reader's rights):
 * for the same change log, the table a reader builds from the Arrow stream is the one it builds from the JSON stream, with conflation off
 * and on, through version races (stale and duplicate versions, rows leaving the table's condition, deletes), and after a resume in the
 * middle; then the same over the controller's {@code GET /api/v1/rdp/changes}, chosen by {@code Accept}.
 */
@Tag("kernel")
@Timeout(value = 180, unit = TimeUnit.SECONDS)
class LiveArrowChannelTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final List<String> KEY = List.of("TRADE_ID");
    static final Principal MASKED = new Principal("mo", List.of("masked"));

    /** The trade table with a version and a condition; NOTIONAL masked and UPDATED_BY shown as the host's mask text for the masked role. */
    static LiveTables engine(LiveTablesAdapterTest.Bindings b) {
        Map<String, LiveTableSpec> specs = new LinkedHashMap<>();
        LiveTables lt = new LiveTables(new LiveTables.Resolver() {
            public SnapshotSource snapshot(String kind) { return new KindSnapshot(kind, b, KEY); }
            public LiveStream stream(String kind) { return new KindStream(kind, b, KEY); }
        }, LiveTables.Options.DEFAULTS.withUpkeepMs(0).withFlushMs(5), Clock.systemUTC());
        lt.authoriser(new DrishtiAuthoriser(specs::get, new DrishtiAuthoriser.Rights() {
            public boolean mayOpen(Principal p, String kind) { return true; }
            public String signature(Principal p) { return String.join(",", p.roles()); }
            public DrishtiAuthoriser.RowRule rows(Principal p, String kind) { return null; }
            public UnaryOperator<Map<String, Object>> redact(Principal p) {
                return p.roles().contains("masked") ? r -> {
                    Map<String, Object> m = new LinkedHashMap<>(r);
                    m.computeIfPresent("NOTIONAL", (k, v) -> Map.of("$masked", true));
                    m.computeIfPresent("UPDATED_BY", (k, v) -> "•••");
                    return m;
                } : null;
            }
            public boolean masked(Principal p, String field) { return p.roles().contains("masked") && List.of("NOTIONAL", "UPDATED_BY").contains(field); }
            public String readOnly(Principal p, LiveTableSpec spec) { return "read only"; }
            public List<String> formRoles(Principal p) { return p.roles(); }
        }));
        LiveTableSpec spec = LiveTableSpec.read(LiveTablesAdapterTest.TRADE + "where: \"@.BOOK != 'CXL'\"\n", "trade.live.yaml",
                DrishtiLiveTables.PROFILE_KEYS, f -> true);
        specs.put("trade", spec);
        lt.declare(spec);
        return lt;
    }

    /** A random change log: new trades, newer versions, stale and duplicate versions (dropped), cancels (they leave), deletes. */
    static void drive(LiveTablesAdapterTest.Bindings b, Random r, int n) {
        long[] versions = new long[30];
        for (int i = 0; i < n; i++) {
            int t = r.nextInt(versions.length);
            int roll = r.nextInt(100);
            if (roll < 8) {
                b.live(EntityDocument.deleted(EntityRef.of("trade", "T" + t), new Provenance("trade-kafka", ++versions[t], Instant.now(), true)));
            } else if (roll < 20 && versions[t] > 1) {
                b.live(LiveTablesAdapterTest.trade("T" + t, versions[t] - 1 - r.nextInt((int) versions[t] - 1), "STALE", null));   // older: dropped
            } else if (roll < 26 && versions[t] > 0) {
                b.live(LiveTablesAdapterTest.trade("T" + t, versions[t], "DUP", null));                                      // the same version: dropped
            } else {
                versions[t] += 1 + (r.nextInt(5) == 0 ? 2 : 0);                                                              // sometimes skips versions
                b.live(LiveTablesAdapterTest.trade("T" + t, versions[t], roll < 34 ? "CXL" : "B" + r.nextInt(4),
                        r.nextInt(6) == 0 ? null : "2026-12-06T10:00:0" + r.nextInt(10) + "Z"));
            }
        }
    }

    static void await(BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 500 && !done.getAsBoolean(); i++) {
            Thread.sleep(10);
        }
    }

    static long seq(Map<String, Object> f) {
        return f.get("seq") instanceof Number n ? n.longValue() : -1;
    }

    static byte[] bytes(FrameEncoder e, List<Map<String, Object>> frames) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (e) {
            for (Map<String, Object> f : frames) {
                e.write(f, out);
            }
        }
        return out.toByteArray();
    }

    static void assertSameChanges(List<Map<String, Object>> json, List<Map<String, Object>> arrow) throws Exception {
        assertThat(arrow).hasSameSizeAs(json);
        for (int i = 0; i < json.size(); i++) {
            assertThat(LiveFrames.canonical(arrow.get(i))).as("change %d", i).isEqualTo(LiveFrames.canonical(json.get(i)));
        }
    }

    @Test
    void theArrowStreamBuildsTheSameTableAsTheJsonStreamWithConflationOffAndOnAndAfterAResume() throws Exception {
        for (int seed = 1; seed <= 6; seed++) {
            for (long every : new long[] {0, 15}) {
                LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
                b.docs.add(LiveTablesAdapterTest.trade("T0", 1, "B0", null));
                LiveTables lt = engine(b);
                Map<String, Object> at = lt.version("trade", MASKED);
                List<Map<String, Object>> frames = new CopyOnWriteArrayList<>();
                Subscription s = lt.subscribe("trade", new TableProvider.Subscribe(at.get("epoch") + ":" + at.get("seq"), null, every, null, false),
                        frames::add, MASKED);
                drive(b, new Random(seed), 300);
                Map<String, Object> end = lt.version("trade", MASKED);
                await(() -> !frames.isEmpty() && seq(frames.get(frames.size() - 1)) >= ((Number) end.get("seq")).longValue());
                assertThat(frames).as("seed %d every %d", seed, every).isNotEmpty();
                if (every > 0) {
                    assertThat(frames).anyMatch(f -> f.get("first") != null);
                }
                List<Map<String, Object>> json = LiveFrames.sse(bytes(new JsonFrameEncoder(JSON), frames));
                LiveFrames.Decoded arrow = LiveFrames.arrow(bytes(new ArrowFrameEncoder(JSON, "trade", KEY), frames));
                assertSameChanges(json, arrow.changes());
                Map<String, Map<String, Object>> table = LiveFrames.apply(KEY, arrow.changes());
                assertThat(table).isEqualTo(LiveFrames.apply(KEY, json));
                // the reader's table is the server's table as this reader sees it (masks in place)
                Map<String, Object> page = lt.rows("trade", Map.of(), MASKED);
                @SuppressWarnings("unchecked")
                List<String> cols = (List<String>) page.get("columns");
                List<Map<String, Object>> rows = new ArrayList<>();
                @SuppressWarnings("unchecked")
                List<List<Object>> values = (List<List<Object>>) page.get("values");
                if (cols == null) {
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> rr = (List<Map<String, Object>>) page.get("rows");
                    rows.addAll(rr);
                } else {
                    for (List<Object> v : values) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        for (int i = 0; i < cols.size(); i++) {
                            row.put(cols.get(i), v.get(i));
                        }
                        rows.add(row);
                    }
                }
                Map<String, Map<String, Object>> server = LiveFrames.apply(KEY, List.of(Map.of("t", "msg", "data", Map.of("reset", rows))));
                Map<String, Map<String, Object>> started = LiveFrames.apply(KEY, List.of(Map.of("t", "msg", "data", Map.of("reset",
                        List.of(Map.of("TRADE_ID", "T0"))))));
                assertThat(table.keySet()).as("seed %d every %d", seed, every).allMatch(k -> server.containsKey(k) || started.containsKey(k));
                assertThat(server.keySet()).allMatch(k -> table.containsKey(k) || started.containsKey(k));
                if (every == 0) {
                    // a resume in the middle: the Arrow stream after that token is the JSON stream's tail
                    Map<String, Object> mid = frames.get(frames.size() / 2);
                    List<Map<String, Object>> tail = new CopyOnWriteArrayList<>();
                    Subscription again = lt.subscribe("trade", TableProvider.Subscribe.after(mid.get("epoch") + ":" + mid.get("seq")), tail::add, MASKED);
                    assertThat(again.recovered()).isTrue();
                    await(() -> !tail.isEmpty() && seq(tail.get(tail.size() - 1)) >= ((Number) end.get("seq")).longValue());
                    // the resumed stream reads back the same in both forms, change for change and as a table
                    List<Map<String, Object>> tailJson = LiveFrames.sse(bytes(new JsonFrameEncoder(JSON), tail));
                    List<Map<String, Object>> tailArrow = LiveFrames.arrow(bytes(new ArrowFrameEncoder(JSON, "trade", KEY), tail)).changes();
                    assertSameChanges(tailJson, tailArrow);
                    List<Map<String, Object>> prefix = json.stream().filter(f -> seq(f) <= seq(mid)).toList();
                    List<Map<String, Object>> viaJson = new ArrayList<>(prefix);
                    viaJson.addAll(tailJson);
                    List<Map<String, Object>> viaArrow = new ArrayList<>(prefix);
                    viaArrow.addAll(tailArrow);
                    assertThat(LiveFrames.apply(KEY, viaArrow)).isEqualTo(LiveFrames.apply(KEY, viaJson));
                    again.close();
                }
                s.close();
                lt.close();
            }
        }
    }

    // ---- over the controller ------------------------------------------------------------------------------------------

    @Test
    void theChangesRouteAnswersArrowFramesOnlyForAReaderWhoAsksAndTheyReadBackAsTheJsonStream() throws Exception {
        LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        b.docs.add(LiveTablesAdapterTest.trade("T0", 1, "B0", null));
        LiveTables lt = engine(b);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new LiveTablesController(lt, null, null, null, b, JSON)).build();
        Map<String, Object> at = lt.version("trade", MASKED);
        String after = at.get("epoch") + ":" + at.get("seq");
        MvcResult sse = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", after)
                .header("Accept", "text/event-stream").requestAttr(Principal.ATTRIBUTE, MASKED)).andReturn();
        MvcResult any = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", after)
                .header("Accept", "*/*").requestAttr(Principal.ATTRIBUTE, MASKED)).andReturn();
        MvcResult arrow = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", after)
                .header("Accept", "application/vnd.apache.arrow.stream, text/event-stream;q=0.5").requestAttr(Principal.ATTRIBUTE, MASKED)).andReturn();
        drive(b, new Random(42), 200);
        long last = ((Number) lt.version("trade", MASKED).get("seq")).longValue();
        await(() -> {
            try {
                List<Map<String, Object>> j = LiveFrames.sse(sse.getResponse().getContentAsByteArray());
                List<Map<String, Object>> a = LiveFrames.arrow(arrow.getResponse().getContentAsByteArray()).changes();
                return !j.isEmpty() && seq(j.get(j.size() - 1)) >= last && !a.isEmpty() && seq(a.get(a.size() - 1)) >= last;
            } catch (Exception e) {
                return false;
            }
        });
        assertThat(sse.getResponse().getContentType()).startsWith("text/event-stream");      // the headers go out with the first chunk
        assertThat(any.getResponse().getContentType()).startsWith("text/event-stream");
        assertThat(arrow.getResponse().getContentType()).startsWith(ArrowFrameEncoder.MEDIA_TYPE);
        List<Map<String, Object>> json = LiveFrames.sse(sse.getResponse().getContentAsByteArray());
        LiveFrames.Decoded frames = LiveFrames.arrow(arrow.getResponse().getContentAsByteArray());
        assertThat(json).isNotEmpty();
        assertSameChanges(json, frames.changes());
        assertThat(LiveFrames.sse(any.getResponse().getContentAsByteArray())).hasSameSizeAs(json);
        assertThat(LiveFrames.apply(KEY, frames.changes())).isEqualTo(LiveFrames.apply(KEY, json));
        assertThat(frames.schemas()).as("a schema for rows and one for keys, then only when a shape changes").isLessThan(frames.batches());
        // every batch frame carries the SSE id: of its change, so after= resumes on either form
        assertThat(frames.ids()).allMatch(id -> json.stream().anyMatch(f -> id.equals(f.get("epoch") + ":" + f.get("seq"))));
        // a masked value is masked in both forms: the map mask as a mask column, the host's mask text as text
        assertThat(new String(sse.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8)).contains("\"NOTIONAL\":{\"$masked\":true}")
                .doesNotContain("\"NOTIONAL\":1").contains("•••");
        Map<String, Object> mid = json.get(json.size() / 2);
        MvcResult resumed = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", mid.get("epoch") + ":" + mid.get("seq"))
                .header("Accept", ArrowFrameEncoder.MEDIA_TYPE).requestAttr(Principal.ATTRIBUTE, MASKED)).andReturn();
        await(() -> {
            try {
                List<Map<String, Object>> a = LiveFrames.arrow(resumed.getResponse().getContentAsByteArray()).changes();
                return !a.isEmpty() && seq(a.get(a.size() - 1)) >= last;
            } catch (Exception e) {
                return false;
            }
        });
        MvcResult resumedJson = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", mid.get("epoch") + ":" + mid.get("seq"))
                .header("Accept", "text/event-stream").requestAttr(Principal.ATTRIBUTE, MASKED)).andReturn();
        await(() -> {
            try {
                List<Map<String, Object>> j = LiveFrames.sse(resumedJson.getResponse().getContentAsByteArray());
                return !j.isEmpty() && seq(j.get(j.size() - 1)) >= last;
            } catch (Exception e) {
                return false;
            }
        });
        // after= resumes the Arrow form exactly as it resumes the JSON form
        assertSameChanges(LiveFrames.sse(resumedJson.getResponse().getContentAsByteArray()),
                LiveFrames.arrow(resumed.getResponse().getContentAsByteArray()).changes());
        lt.close();
    }

    @Test
    void aQuietStreamIsSentAHeartbeatOnEitherFormAndAReaderSkipsIt() throws Exception {
        LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        b.docs.add(LiveTablesAdapterTest.trade("T0", 1, "B0", null));
        LiveTables lt = engine(b);
        LiveTablesController c = new LiveTablesController(lt, null, null, null, b, JSON);
        c.heartbeatMs(30);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(c).build();
        Map<String, Object> at = lt.version("trade", MASKED);
        String after = at.get("epoch") + ":" + at.get("seq");
        MvcResult sse = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", after)
                .header("Accept", "text/event-stream").requestAttr(Principal.ATTRIBUTE, MASKED)).andReturn();
        MvcResult arrow = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", after)
                .header("Accept", ArrowFrameEncoder.MEDIA_TYPE).requestAttr(Principal.ATTRIBUTE, MASKED)).andReturn();
        byte[] hb = {0, 0, 0, 0, ArrowFrameEncoder.HEARTBEAT};
        await(() -> new String(sse.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8).contains(": hb\n\n")
                && java.util.Arrays.equals(java.util.Arrays.copyOf(arrow.getResponse().getContentAsByteArray(), 5), hb));
        assertThat(new String(sse.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8)).startsWith(": hb\n\n");
        assertThat(java.util.Arrays.copyOf(arrow.getResponse().getContentAsByteArray(), 5)).isEqualTo(hb);
        // a change after the beats reads back the same on both forms: the beats carry nothing
        drive(b, new Random(7), 20);
        long last = ((Number) lt.version("trade", MASKED).get("seq")).longValue();
        await(() -> {
            try {
                List<Map<String, Object>> j = LiveFrames.sse(sse.getResponse().getContentAsByteArray());
                List<Map<String, Object>> a = LiveFrames.arrow(arrow.getResponse().getContentAsByteArray()).changes();
                return !j.isEmpty() && seq(j.get(j.size() - 1)) >= last && !a.isEmpty() && seq(a.get(a.size() - 1)) >= last;
            } catch (Exception e) {
                return false;
            }
        });
        assertSameChanges(LiveFrames.sse(sse.getResponse().getContentAsByteArray()), LiveFrames.arrow(arrow.getResponse().getContentAsByteArray()).changes());
        lt.close();
    }

    @Test
    void jsonStaysTheDefaultAndArrowIsChosenOnlyWhenNamedAndRankedFirst() {
        assertThat(LiveTablesController.arrowFirst(null)).isFalse();
        assertThat(LiveTablesController.arrowFirst("")).isFalse();
        assertThat(LiveTablesController.arrowFirst("*/*")).isFalse();
        assertThat(LiveTablesController.arrowFirst("application/*")).isFalse();
        assertThat(LiveTablesController.arrowFirst("text/event-stream")).isFalse();
        assertThat(LiveTablesController.arrowFirst("not a media type;;;")).isFalse();
        assertThat(LiveTablesController.arrowFirst("application/vnd.apache.arrow.stream")).isTrue();
        assertThat(LiveTablesController.arrowFirst("application/vnd.apache.arrow.stream;q=0")).isFalse();
        assertThat(LiveTablesController.arrowFirst("text/event-stream, application/vnd.apache.arrow.stream")).isFalse();
        assertThat(LiveTablesController.arrowFirst("application/vnd.apache.arrow.stream, text/event-stream")).isTrue();
        assertThat(LiveTablesController.arrowFirst("text/event-stream;q=0.4, application/vnd.apache.arrow.stream;q=0.9")).isTrue();
        assertThat(LiveTablesController.arrowFirst("application/vnd.apache.arrow.stream;q=0.3, text/event-stream")).isFalse();
    }
}

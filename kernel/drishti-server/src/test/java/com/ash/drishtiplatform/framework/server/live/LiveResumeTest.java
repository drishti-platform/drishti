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

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.rachana.data.Subscription;
import com.ash.drishtiplatform.rachana.data.TableProvider;
import com.ash.drishtiplatform.rachana.live.LiveTables;
import com.ash.drishtiplatform.rachana.live.spi.Authoriser;
import com.ash.drishtiplatform.rachana.live.spi.LiveStream;
import com.ash.drishtiplatform.rachana.live.spi.ReaderView;
import com.ash.drishtiplatform.rachana.live.spi.SnapshotSource;
import com.ash.drishtiplatform.rachana.table.LiveTableSpec;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The Rachana 1.6.1 resume contract through Drishti's adapter: a deletion is told at the value of the table's {@code rowVersion} column
 * (the record it carries), a key that left keeps its version out of the stream and the replay, the kept versions are bounded
 * ({@code Options.tombs}), and a resumed subscription ({@code after=}) gives every reader (a scope, masks, none) the table the
 * uninterrupted stream gave, deletions and rows leaving the scope included.
 */
@Tag("kernel")
class LiveResumeTest {

    private static final Object BOOK_B1 = Map.of("op", "==", "args", List.of(Map.of("col", "BOOK"), Map.of("lit", "B1")));
    private static final List<String> READERS = List.of("alice", "mia", "bob");

    /** A deletion that carries the record it deletes (a delete event with its version), as a source that knows the version sends it. */
    static EntityDocument deletedAt(String id, long version) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("TRADE_ID", id);
        d.put("VERSION", version);
        return new EntityDocument(EntityRef.of("trade", id), DataNode.of(d), new Provenance("trade-kafka", version, Instant.now(), true), true);
    }

    /** A deletion without the record (a bare tombstone): its version is not known. */
    static EntityDocument tombstone(String id) {
        return EntityDocument.deleted(EntityRef.of("trade", id), new Provenance("trade-kafka", 0, Instant.now(), true));
    }

    static LiveTables engine(LiveTablesAdapterTest.Bindings b, LiveTables.Options o) {
        LiveTables lt = new LiveTables(new LiveTables.Resolver() {
            @Override
            public SnapshotSource snapshot(String kind) {
                return new KindSnapshot(kind, b, List.of("TRADE_ID"));
            }

            @Override
            public LiveStream stream(String kind) {
                return new KindStream(kind, b, List.of("TRADE_ID"), null, "VERSION");
            }
        }, o.withUpkeepMs(0), Clock.systemUTC());
        lt.authoriser(new Authoriser() {
            @Override
            public ReaderView view(Object caller, String table) {
                return switch (String.valueOf(caller)) {
                    case "alice" -> new ReaderView("alice", BOOK_B1, Set.of(), null, null, Set.of(), "read only");
                    case "mia" -> new ReaderView("mia", null, Set.of("NOTIONAL"), null, null, Set.of(), "read only");
                    default -> ReaderView.all();
                };
            }
        });
        lt.declare(LiveTableSpec.read(LiveTablesAdapterTest.TRADE, "trade.live.yaml", LiveTablesAdapterTest.PROFILE, f -> true));
        return lt.openReads();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Map<String, Object>> page(LiveTables lt, String reader) {
        Map<String, Object> p = lt.rows("trade", Map.of("limit", 100_000), reader);
        List<String> cols = (List<String>) p.get("columns");
        Map<String, Map<String, Object>> t = new TreeMap<>();
        for (List<Object> v : (List<List<Object>>) p.get("values")) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 0; i < cols.size(); i++) {
                row.put(cols.get(i), v.get(i));
            }
            t.put(String.valueOf(row.get("TRADE_ID")), row);
        }
        return t;
    }

    @SuppressWarnings("unchecked")
    static String position(LiveTables lt, String reader) {
        Map<String, Object> v = (Map<String, Object>) lt.rows("trade", Map.of("limit", 1), reader).get("version");
        return v.get("epoch") + ":" + v.get("seq");
    }

    static String token(Map<String, Object> f) {
        return f.get("epoch") + ":" + f.get("seq");
    }

    /** A reader's table from the frames it was sent, applied in order (PROTOCOL 8.1), by key text. */
    @SuppressWarnings("unchecked")
    static Map<String, Map<String, Object>> apply(Map<String, Map<String, Object>> start, List<Map<String, Object>> frames) {
        Map<String, Map<String, Object>> t = new TreeMap<>(start);
        for (Map<String, Object> f : frames) {
            if (!"msg".equals(f.get("t"))) {
                continue;
            }
            Map<String, Object> d = (Map<String, Object>) f.get("data");
            if (d.get("reset") instanceof List<?> reset) {
                t.clear();
                reset.forEach(r -> t.put(String.valueOf(((Map<String, Object>) r).get("TRADE_ID")), (Map<String, Object>) r));
            }
            for (Object k : d.get("remove") instanceof List<?> l ? l : List.of()) {
                t.remove(String.valueOf(((List<Object>) k).get(0)));
            }
            for (String op : List.of("update", "add")) {
                for (Object r : d.get(op) instanceof List<?> l ? l : List.of()) {
                    Map<String, Object> row = (Map<String, Object>) r;
                    t.merge(String.valueOf(row.get("TRADE_ID")), new LinkedHashMap<>(row), (a, c) -> {
                        Map<String, Object> m = new LinkedHashMap<>(a);
                        m.putAll(c);
                        return m;
                    });
                }
            }
        }
        return t;
    }

    @Test
    void aDeletionIsToldAtTheRowVersionColumnAndKeepsOlderChangesOut() {
        LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        b.docs.add(LiveTablesAdapterTest.trade("T1", 3, "B1", null));
        b.docs.add(LiveTablesAdapterTest.trade("T2", 1, "B1", null));
        LiveTables lt = engine(b, LiveTables.Options.DEFAULTS);
        assertThat(page(lt, "bob").keySet()).containsExactly("T1", "T2");
        b.live(deletedAt("T1", 2));                                             // older than the row held (3): dropped
        assertThat(page(lt, "bob").keySet()).containsExactly("T1", "T2");
        b.live(deletedAt("T1", 5));                                             // gone at 5
        b.live(LiveTablesAdapterTest.trade("T1", 4, "B1", null));               // older than the deletion: stays out
        b.live(LiveTablesAdapterTest.trade("T1", 5, "B1", null));               // the deletion's own version: stays out
        assertThat(page(lt, "bob").keySet()).containsExactly("T2");
        b.live(tombstone("T2"));                                                // no record: gone at the row's own version (1)
        b.live(LiveTablesAdapterTest.trade("T2", 1, "B1", null));               // stays out
        assertThat(page(lt, "bob").keySet()).isEmpty();
        b.live(LiveTablesAdapterTest.trade("T1", 6, "B1", null));               // newer than the deletion: back
        b.live(LiveTablesAdapterTest.trade("T2", 2, "B1", null));
        assertThat(page(lt, "bob").keySet()).containsExactly("T1", "T2");
        lt.close();
    }

    @Test
    void theKeptVersionsOfDepartedKeysAreBoundedByOptionsTombs() {
        LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        for (int i = 1; i <= 5; i++) {
            b.docs.add(LiveTablesAdapterTest.trade("T" + i, 5, "B1", null));
        }
        LiveTables lt = engine(b, LiveTables.Options.DEFAULTS.withTombs(3));
        assertThat(page(lt, "bob")).hasSize(5);
        for (int i = 1; i <= 5; i++) {
            b.live(deletedAt("T" + i, 5));                                      // five departures, room for three
        }
        Map<String, Object> d = lt.describe().get(0);
        assertThat(d).containsEntry("tombs", 3L).containsEntry("tombsEvicted", 2L);
        b.live(LiveTablesAdapterTest.trade("T5", 4, "B1", null));               // the newest departure: an older version stays out
        b.live(LiveTablesAdapterTest.trade("T1", 4, "B1", null));               // the eldest was evicted: told again
        assertThat(page(lt, "bob").keySet()).containsExactly("T1");
        lt.close();
    }

    @Test
    void aResumedStreamEqualsTheUninterruptedOneForARestrictedMaskedAndOpenReader() {
        for (int seed = 1; seed <= 60; seed++) {
            LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
            b.docs.add(LiveTablesAdapterTest.trade("T0", 1, "B1", null));
            LiveTables lt = engine(b, LiveTables.Options.DEFAULTS.withTombs(8));
            Map<String, Map<String, Map<String, Object>>> starts = new LinkedHashMap<>();
            Map<String, List<Map<String, Object>>> lives = new LinkedHashMap<>();
            List<Subscription> subs = new ArrayList<>();
            for (String reader : READERS) {
                starts.put(reader, page(lt, reader));
                List<Map<String, Object>> live = new CopyOnWriteArrayList<>();
                subs.add(lt.subscribe("trade", TableProvider.Subscribe.after(position(lt, reader)), live::add, reader));
                lives.put(reader, live);
            }
            Random r = new Random(seed);
            long[] versions = new long[12];
            for (int i = 0; i < 200; i++) {
                int t = r.nextInt(versions.length);
                String id = "T" + t;
                int roll = r.nextInt(100);
                if (roll < 15) {
                    b.live(deletedAt(id, roll < 4 && versions[t] > 0 ? versions[t] - 1 : ++versions[t]));   // sometimes an old deletion
                } else if (roll < 22) {
                    b.live(tombstone(id));
                } else {
                    versions[t] += 1 + (r.nextInt(5) == 0 ? 2 : 0);
                    b.live(LiveTablesAdapterTest.trade(id, versions[t], r.nextInt(3) == 0 ? "B2" : "B1", null));   // B2: leaves alice's scope
                }
            }
            for (String reader : READERS) {
                List<Map<String, Object>> live = lives.get(reader);
                String full = String.valueOf(apply(starts.get(reader), live));
                assertThat(full).as("seed %d %s: the stream is the table", seed, reader).isEqualTo(String.valueOf(page(lt, reader)));
                for (int cut = 0; cut < live.size(); cut += Math.max(1, live.size() / 7)) {
                    Map<String, Map<String, Object>> held = apply(starts.get(reader), live.subList(0, cut + 1));
                    List<Map<String, Object>> tail = new ArrayList<>();
                    Subscription again = lt.subscribe("trade", TableProvider.Subscribe.after(token(live.get(cut))), tail::add, reader);
                    assertThat(again.recovered()).as("seed %d %s", seed, reader).isTrue();
                    assertThat(String.valueOf(apply(held, tail))).as("seed %d %s resumed after %s", seed, reader, token(live.get(cut))).isEqualTo(full);
                    again.close();
                }
            }
            subs.forEach(Subscription::close);
            lt.close();
        }
    }
}

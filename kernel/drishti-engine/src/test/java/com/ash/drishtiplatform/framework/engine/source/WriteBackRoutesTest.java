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
package com.ash.drishtiplatform.framework.engine.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.DateCoverage;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.Subscription;
import com.ash.drishtiplatform.api.VectorSink;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Write-back's corrections on every read route of the router (S15, ADMIN_GUIDE.md › The design and its reasons, section 5.2): a whole-kind
 * documents read, columns (patched cell by cell, the set stays columnar and the source's arrays are never written), vectors' text columns,
 * and the data version, which gains the write-back revision so a cache keyed by it does not serve the source's values after a correction.
 */
@Tag("kernel")
class WriteBackRoutesTest {

    static final LocalDate DAY = LocalDate.of(2026, 12, 1);

    /** Three trades with NOTIONAL (a number column), BOOK (a text column) and a P&L vector. */
    public static final class Book implements SourcePlugin {
        static final String[] IDS = {"T1", "T2", "T3"};
        static final double[] NOTIONAL = {100, 200, 300};
        static final String[] BOOK = {"RATES", "RATES", "FX"};

        @Override
        public PluginManifest manifest() {
            return new PluginManifest("book", "t", Set.of("trade"), new SourceCapabilities(false, false, true, true));
        }

        @Override
        public void start(com.ash.drishtiplatform.api.SourceContext c) {
        }

        private static EntityDocument doc(int i) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("TRADE_ID", IDS[i]);
            m.put("NOTIONAL", NOTIONAL[i]);
            m.put("BOOK", BOOK[i]);
            return new EntityDocument(EntityRef.of("trade", IDS[i]), DataNode.of(m), new Provenance("book", 1, Instant.now(), false, DAY));
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            for (int i = 0; i < IDS.length; i++) {
                if (IDS[i].equals(ref.id())) {
                    return Optional.of(doc(i));
                }
            }
            return Optional.empty();
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) {
            return fetch(ref);
        }

        @Override
        public DateCoverage coverage(String kind, AsOf asOf) {
            return DateCoverage.HELD;
        }

        @Override
        public boolean documents(String kind, AsOf asOf, Consumer<EntityDocument> sink) {
            for (int i = 0; i < IDS.length; i++) {
                sink.accept(doc(i));
            }
            return true;
        }

        @Override
        public Optional<String> dataVersion(String kind) {
            return Optional.of("v7");
        }

        @Override
        public Set<String> columnar(String kind) {
            return Set.of("NOTIONAL", "BOOK");
        }

        @Override
        public Optional<ColumnSet> columns(String kind, java.util.Collection<String> paths, AsOf asOf) {
            Map<String, double[]> n = new LinkedHashMap<>();
            Map<String, String[]> t = new LinkedHashMap<>();
            n.put("NOTIONAL", NOTIONAL);                              // the source's own arrays, as a cache would hand them out
            t.put("BOOK", BOOK);
            return Optional.of(new ColumnSet(IDS, n, t, DAY).select(paths));
        }

        @Override
        public Set<String> vectorColumns(String kind) {
            return Set.of("PNL");
        }

        @Override
        public boolean vectors(String kind, String column, List<String> texts, AsOf asOf, VectorSink sink) {
            double[] v = new double[2];
            String[] tx = new String[texts.size()];
            for (int i = 0; i < IDS.length; i++) {
                v[0] = i;
                v[1] = -i;
                for (int k = 0; k < tx.length; k++) {
                    tx[k] = "BOOK".equals(texts.get(k)) ? BOOK[i] : null;
                }
                sink.row(IDS[i], v, 2, tx);
            }
            return true;
        }
    }

    /** A layer with fixed corrections: T2's NOTIONAL is 250 and its BOOK is CREDIT (change chg-1), at revision 1-abc. */
    static class Fixed implements DocumentLayer {
        volatile String revision = "1-abc";
        volatile Map<String, Map<String, Object>> values = Map.of("T2", Map.of("NOTIONAL", 250.0, "BOOK", "CREDIT"));

        @Override
        public EntityDocument apply(EntityDocument doc, AsOf asOf) {
            Map<String, Object> m = values.get(doc.ref().id());
            if (m == null) {
                return doc;
            }
            DataNode d = doc.data();
            Map<String, Object> out = new LinkedHashMap<>();
            for (String f : List.of("TRADE_ID", "NOTIONAL", "BOOK")) {
                out.put(f, m.containsKey(f) ? m.get(f) : d.get(f).unwrap());
            }
            return new EntityDocument(doc.ref(), DataNode.of(out), doc.provenance(), doc.deleted());
        }

        @Override
        public Subscription watch(EntityRef ref, Runnable changed) {
            return Subscription.NONE;
        }

        @Override
        public boolean active() {
            return true;
        }

        @Override
        public Overrides overrides(String kind, java.util.Collection<String> paths, AsOf asOf) {
            return new Overrides(values, new TreeSet<>(Set.of("chg-1")), revision).only(paths);
        }

        @Override
        public String revision(String kind) {
            return revision;
        }
    }

    private static SourceRouter router() {
        var cfg = new LinkedHashMap<String, SourcesProperties.ConnectorSettings>();
        cfg.put("book", new SourcesProperties.ConnectorSettings("book", true, List.of("trade"), Map.of()));
        var props = new SourcesProperties(Map.of(), null, Map.of(), Duration.ofSeconds(2), null, cfg);
        return new SourceRouter(new SourceRegistry(List.of(new Book()), props, new JsonCodec()), props, Executors.newVirtualThreadPerTaskExecutor());
    }

    @Test
    void aWholeKindDocumentsReadShowsTheCorrectionOnlyOnTheCorrectedRecord() {
        SourceRouter r = router();
        r.layer(new Fixed());
        Map<String, DataNode> got = new LinkedHashMap<>();
        assertThat(r.documents("trade", AsOf.of(DAY), d -> got.put(d.ref().id(), d.data()))).isTrue();
        assertThat(got.get("T2").get("NOTIONAL").asDouble()).isEqualTo(250.0);
        assertThat(got.get("T2").get("BOOK").asText()).isEqualTo("CREDIT");
        assertThat(got.get("T1").get("NOTIONAL").asDouble()).isEqualTo(100.0);
    }

    @Test
    void columnsArePatchedCellByCellAndTheSourceArraysAreNeverWritten() {
        SourceRouter r = router();
        r.layer(new Fixed());
        ColumnSet c = r.columns("trade", List.of("NOTIONAL", "BOOK"), AsOf.of(DAY), Duration.ofSeconds(2)).orElseThrow();
        assertThat(c.numbers()).containsKey("NOTIONAL");                // still a number column: the kind stays columnar
        assertThat(c.numbers().get("NOTIONAL")).containsExactly(100, 250, 300);
        assertThat(c.texts().get("BOOK")).containsExactly("RATES", "CREDIT", "FX");
        assertThat(Book.NOTIONAL).containsExactly(100, 200, 300);       // the source's (cached) array is untouched
        assertThat(Book.BOOK).containsExactly("RATES", "RATES", "FX");
        ColumnSet only = r.columns("trade", List.of("NOTIONAL"), AsOf.of(DAY), Duration.ofSeconds(2)).orElseThrow();
        assertThat(only.has("BOOK")).isFalse();
        assertThat(only.numbers().get("NOTIONAL")[1]).isEqualTo(250);
    }

    @Test
    void aTextLaidOverANumberColumnMakesItMixed() {
        SourceRouter r = router();
        Fixed f = new Fixed();
        f.values = Map.of("T3", Map.of("NOTIONAL", "N/A"));
        r.layer(f);
        ColumnSet c = r.columns("trade", List.of("NOTIONAL"), AsOf.of(DAY), Duration.ofSeconds(2)).orElseThrow();
        assertThat(c.mixed()).containsKey("NOTIONAL");
        assertThat(c.value("NOTIONAL", 0)).isEqualTo(100.0);
        assertThat(c.value("NOTIONAL", 2)).isEqualTo("N/A");
    }

    @Test
    void vectorsCarryTheCorrectedTextColumns() throws Exception {
        SourceRouter r = router();
        r.layer(new Fixed());
        List<String> books = new ArrayList<>();
        List<Double> first = new ArrayList<>();
        assertThat(r.vectors("trade", "PNL", List.of("BOOK"), AsOf.of(DAY), (id, values, length, texts) -> {
            books.add(texts[0]);
            first.add(values[0]);
        })).isTrue();
        assertThat(books).containsExactly("RATES", "CREDIT", "FX");      // engines compute on the corrected book
        assertThat(first).containsExactly(0.0, 1.0, 2.0);                // the vector itself is the source's
    }

    @Test
    void theDataVersionCarriesTheRevisionAndMovesWithIt() {
        SourceRouter r = router();
        assertThat(r.dataVersion("trade", AsOf.of(DAY))).contains("book=v7");
        Fixed f = new Fixed();
        r.layer(f);
        assertThat(r.dataVersion("trade", AsOf.of(DAY))).contains("book=v7|edits=1-abc");
        f.revision = "1-def";                                             // a withdrawal: the same count of rows, another state
        assertThat(r.dataVersion("trade", AsOf.of(DAY))).contains("book=v7|edits=1-def");
        f.revision = "";
        assertThat(r.dataVersion("trade", AsOf.of(DAY))).contains("book=v7");
    }

    @Test
    void aLayerThatCannotBeReadLeavesNoVersionSoNothingCachedIsTrusted() {
        SourceRouter r = router();
        r.layer(new Fixed() {
            @Override
            public String revision(String kind) {
                throw new IllegalStateException("database down");
            }

            @Override
            public Overrides overrides(String kind, java.util.Collection<String> paths, AsOf asOf) {
                throw new IllegalStateException("database down");
            }
        });
        assertThat(r.dataVersion("trade", AsOf.of(DAY))).isEmpty();
    }

    /**
     * Review 4.1: when the corrections cannot be read, every route that computes on the kind (columns, vectors, the whole kind's documents
     * that a pivot or a table stages) is refused with a clear error, never answered with the source's uncorrected values; a single record's
     * read is the one route that falls back (its note says so, EditNotes).
     */
    @Test
    void unreadableCorrectionsRefuseEveryComputingRouteAndOnlyARecordReadFallsBack() throws Exception {
        SourceRouter r = router();
        r.layer(new Fixed() {
            @Override
            public EntityDocument apply(EntityDocument doc, AsOf asOf) {
                return doc;                                                // as EditLayer does when it cannot read: the source's values
            }

            @Override
            public String revision(String kind) {
                throw new IllegalStateException("database down");
            }

            @Override
            public Overrides overrides(String kind, java.util.Collection<String> paths, AsOf asOf) {
                throw new IllegalStateException("database down");
            }
        });
        assertThatThrownBy(() -> r.columns("trade", List.of("NOTIONAL"), AsOf.of(DAY), Duration.ofSeconds(2)))
                .isInstanceOf(CorrectionsUnreadable.class).hasMessageContaining("write-back corrections of trade could not be read")
                .hasMessageContaining("database down").hasMessageContaining("DRS-1003");
        assertThatThrownBy(() -> r.vectors("trade", "PNL", List.of("BOOK"), AsOf.of(DAY), (id, values, length, texts) -> { }))
                .isInstanceOf(CorrectionsUnreadable.class);
        List<String> given = new ArrayList<>();
        assertThatThrownBy(() -> r.documents("trade", AsOf.of(DAY), d -> given.add(d.ref().id()))).isInstanceOf(CorrectionsUnreadable.class);
        assertThat(given).as("nothing handed out before the refusal").isEmpty();
        assertThatThrownBy(() -> r.overrides("trade", null, AsOf.of(DAY))).isInstanceOf(CorrectionsUnreadable.class);
        EntityDocument one = r.fetch(EntityRef.of("trade", "T2"), Duration.ofSeconds(2), AsOf.of(DAY)).get();
        assertThat(one.data().get("NOTIONAL").asDouble()).as("a record read falls back to the source's value").isEqualTo(200.0);
    }

    @Test
    void overridesPatchTextsOnlyWhereTheEntityHasOne() {
        Overrides o = new Overrides(Map.of("T2", Map.of("BOOK", "CREDIT")), new TreeSet<>(Set.of("chg-1")), "1-abc");
        String[] row = {"RATES", "x"};
        assertThat(o.patchTexts("T1", List.of("BOOK", "DESK"), row)).isSameAs(row);
        String[] got = o.patchTexts("T2", List.of("$.BOOK", "DESK"), row);
        assertThat(got).containsExactly("CREDIT", "x");
        assertThat(row).containsExactly("RATES", "x");
        assertThat(o.touches(List.of("DESK"))).isFalse();
        assertThat(o.touches(List.of("BOOK"))).isTrue();
        assertThat(o.provenance()).containsEntry("revision", "1-abc").containsEntry("changes", List.of("chg-1"));
        assertThat(Overrides.text(250.0)).isEqualTo("250");
    }

    /**
     * Review 4.5: a path into a page's row ({@code TRADES[TRADE_ID=MX-1].NOTIONAL}) names no column, so it touches every column under its
     * root (a file route reading one is not taken) and stays in the overrides asked for such a column; other columns are untouched.
     */
    @Test
    void aRowPathCorrectionTouchesEveryColumnUnderItsRoot() {
        Overrides o = new Overrides(Map.of("P1", Map.of("TRADES[TRADE_ID=MX-1].NOTIONAL", 5.0)), new TreeSet<>(Set.of("chg-2")), "1-r");
        assertThat(o.touches(List.of("TRADES"))).isTrue();
        assertThat(o.touches(List.of("$.TRADES.NOTIONAL"))).isTrue();
        assertThat(o.touches(List.of("TRADES[TRADE_ID=MX-2].BOOK"))).isTrue();
        assertThat(o.touches(List.of("NOTIONAL", "TRADES_COUNT", "BOOK"))).isFalse();
        assertThat(o.only(List.of("TRADES.NOTIONAL")).has("P1")).isTrue();
        assertThat(o.only(List.of("NOTIONAL")).isEmpty()).isTrue();
        assertThat(Overrides.under("NOTIONAL", "$.NOTIONAL")).isTrue();
        assertThat(Overrides.under("NOTIONAL", "NOTIONAL_USD")).isFalse();
        // a columnar read is not patched by it: the cell named TRADES.NOTIONAL is no row of the list
        ColumnSet set = new ColumnSet(new String[] {"P1"}, Map.of("NOTIONAL", new double[] {1}), Map.of(), DAY);
        assertThat(o.patch(set)).isSameAs(set);
    }
}

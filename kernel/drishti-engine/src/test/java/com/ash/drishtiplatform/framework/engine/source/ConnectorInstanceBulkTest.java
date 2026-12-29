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

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.BulkRead;
import com.ash.drishtiplatform.api.BulkRequest;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.KeyRange;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.VectorSink;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The views of a connector ({@code bulk}, {@code vectors}) are the source's own rows: a connector that serves them unchanged passes them
 * through as they are; a shaped connector gives none, so the reader takes the row path where the shape applies; a switched-off connector
 * gives none at all.
 */
@Tag("kernel")
class ConnectorInstanceBulkTest {

    private static final AsOf ON = AsOf.of(LocalDate.of(2026, 9, 30));
    private static final KeyRange RANGE = new KeyRange(List.of("TRADE_ID"), List.of("T1"), List.of("T2"));
    private static final BulkRequest ASK = new BulkRequest("day-vector", ON, List.of("DESK", "SOURCE_SYSTEM"), List.of("PNL"), null, null);

    /** Two stored rows of two systems and desks, each with a P&amp;L vector. */
    private static final Map<String, Map<String, Object>> ROWS = new LinkedHashMap<>();

    static {
        ROWS.put("T1", Map.of("DESK", "D1", "SOURCE_SYSTEM", "ALPHA", "PNL", List.of(1.0, 2.0)));
        ROWS.put("T2", Map.of("DESK", "D2", "SOURCE_SYSTEM", "BETA", "PNL", List.of(3.0, 4.0)));
    }

    /** A store answering rows, columns, views and vectors; it keeps the last view it gave. */
    static final class Store implements SourcePlugin {
        Optional<BulkRead> lastBulk;

        @Override
        public PluginManifest manifest() {
            return new PluginManifest("store", "t", Set.of("day-vector"), new SourceCapabilities(true, false, true));
        }

        @Override
        public void start(SourceContext c) {}

        private static EntityDocument doc(String id) {
            return new EntityDocument(EntityRef.of("day-vector", id), DataNode.of(ROWS.get(id)), new Provenance("store", 1, Instant.now(), false));
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            return ROWS.containsKey(ref.id()) ? Optional.of(doc(ref.id())) : Optional.empty();
        }

        @Override
        public boolean documents(String kind, AsOf asOf, Consumer<EntityDocument> sink) {
            ROWS.keySet().forEach(id -> sink.accept(doc(id)));
            return true;
        }

        @Override
        public Set<String> columnar(String kind) {
            return Set.of("DESK", "SOURCE_SYSTEM");
        }

        @Override
        public Optional<ColumnSet> columns(String kind, Collection<String> paths, AsOf asOf) {
            List<String> ids = new ArrayList<>(ROWS.keySet());
            Map<String, String[]> texts = new LinkedHashMap<>();
            for (String p : paths) {
                texts.put(p, ids.stream().map(id -> (String) ROWS.get(id).get(p)).toArray(String[]::new));
            }
            return Optional.of(new ColumnSet(ids.toArray(String[]::new), Map.of(), texts, asOf.businessDate()));
        }

        @Override
        public Optional<BulkRead> bulk(BulkRequest request) throws Exception {
            lastBulk = SourcePlugin.super.bulk(request);
            return lastBulk;
        }

        @Override
        public Set<String> vectorColumns(String kind) {
            return Set.of("PNL");
        }

        @Override
        public boolean vectors(String kind, String column, List<String> texts, AsOf asOf, VectorSink sink) {
            for (String id : ROWS.keySet()) {
                @SuppressWarnings("unchecked")
                List<Double> v = (List<Double>) ROWS.get(id).get(column);
                sink.row(id, v.stream().mapToDouble(Double::doubleValue).toArray(), v.size(),
                        texts.stream().map(t -> (String) ROWS.get(id).get(t)).toArray(String[]::new));
            }
            return true;
        }
    }

    private static ConnectorInstance connector(Store store, Map<String, String> settings, SourceSystems systems) {
        return new ConnectorInstance("risk-lake", Set.of(), store, SourceShape.of("risk-lake", settings, List.of()), systems);
    }

    private static SourceSystems systems(String offId) {
        SourceSystems s = new SourceSystems();
        s.installed(List.of(new SourceSystems.System("ALPHA", "source-alpha", Set.of("day-vector"), true),
                new SourceSystems.System("BETA", "source-beta", Set.of("day-vector"), true)));
        if (offId != null) {
            s.switchTo(offId, false);
        }
        return s;
    }

    /** The rows a vector read gives: id, the vector and the texts, one line each. */
    private static List<String> vectorRows(ConnectorInstance c, KeyRange range) throws Exception {
        List<String> out = new ArrayList<>();
        VectorSink sink = (id, values, length, texts) -> out.add(id + " " + java.util.Arrays.toString(java.util.Arrays.copyOf(values, length))
                + " " + java.util.Arrays.toString(texts));
        boolean read = range == null ? c.vectors("day-vector", "PNL", List.of("DESK"), ON, sink)
                : c.vectors("day-vector", "PNL", List.of("DESK"), ON, range, sink);
        if (!read) {
            out.add("not read");
        }
        return out;
    }

    private static List<String> documentRows(ConnectorInstance c) throws Exception {
        List<String> out = new ArrayList<>();
        c.documents("day-vector", ON, d -> {
            DataNode v = d.data().get("PNL");
            List<Double> values = new ArrayList<>();
            for (int i = 0; i < v.size(); i++) {
                values.add(v.get(i).asDouble());
            }
            out.add(d.ref().id() + " " + values);
        });
        return out;
    }

    @Test
    void aConnectorWithoutAShapePassesTheViewsThroughAsTheyAre() throws Exception {
        for (SourceSystems s : java.util.Arrays.asList(null, systems(null), systems("BETA"))) {   // another system off leaves them as stored
            Store store = new Store();
            ConnectorInstance c = connector(store, Map.of(), s);
            Optional<BulkRead> got = c.bulk(ASK);
            assertThat(got).isPresent().isSameAs(store.lastBulk);
            assertThat(got.get().rows()).isEqualTo(2);
            assertThat(vectorRows(c, null)).containsExactly("T1 [1.0, 2.0] [D1]", "T2 [3.0, 4.0] [D2]");
            assertThat(vectorRows(c, RANGE)).containsExactly("T1 [1.0, 2.0] [D1]", "T2 [3.0, 4.0] [D2]");
        }
    }

    @Test
    void aSwitchedOffConnectorGivesNoViewsAndNoRows() throws Exception {
        Store store = new Store();
        ConnectorInstance c = connector(store, Map.of("set.SOURCE_SYSTEM", "ALPHA"), systems("ALPHA"));
        assertThat(c.bulk(ASK)).isEmpty();
        assertThat(store.lastBulk).as("the store is not asked").isNull();
        assertThat(vectorRows(c, null)).containsExactly("not read");
        assertThat(vectorRows(c, RANGE)).containsExactly("not read");
        assertThat(documentRows(c)).as("the row path gives nothing either").isEmpty();
    }

    @Test
    void aShapedConnectorGivesNoViewsSoTheRowPathServesItsOwnRows() throws Exception {
        Store store = new Store();
        ConnectorInstance c = connector(store, Map.of("where", "$.DESK == 'D1'"), systems(null));
        assertThat(c.bulk(ASK)).isEmpty();
        assertThat(store.lastBulk).as("the store's unshaped view is not asked").isNull();
        assertThat(vectorRows(c, null)).containsExactly("not read");
        assertThat(vectorRows(c, RANGE)).containsExactly("not read");
        assertThat(documentRows(c)).as("the row path: the connector's own rows, vector included").containsExactly("T1 [1.0, 2.0]");
        assertThat(c.columns("day-vector", List.of("DESK"), ON).orElseThrow().ids()).containsExactly("T1");
    }
}

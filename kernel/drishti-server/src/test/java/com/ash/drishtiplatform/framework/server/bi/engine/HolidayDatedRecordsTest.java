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
package com.ash.drishtiplatform.framework.server.bi.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.engine.time.BusinessDateProperties;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.server.analytics.host.query.ServerSourceGateway;
import com.ash.drishtiplatform.framework.server.bi.Tables;
import com.ash.drishtiplatform.framework.server.bi.dataset.Dataset;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DuckDbEngine;
import com.ash.drishtiplatform.framework.server.analytics.host.query.Layers;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.SourceGateway;

/**
 * The table builder over the server's own gateway ({@link ServerSourceGateway}) on the records path: a connector that cannot scan as columns, and a
 * table over an array ({@code grain: "$.legs[*]"}, BI's {@code each}). The source is in snapshot mode (a date holds only what was loaded for it) and
 * its newest date is Thanksgiving 2026-11-26, a USNY holiday, five days before today (2026-12-01). The latest is read at that date and filed under
 * it with its rows; a Friday to Monday range reads Saturday and Sunday at their own dates, empty, never Friday again (the dated read used to be rolled
 * to the business day before: the holiday read the 25th, where nothing is held, and the weekend read Friday twice).
 */
@Tag("kernel")
class HolidayDatedRecordsTest {

    @TempDir Path store;

    private static final LocalDate FRI = LocalDate.of(2026, 11, 20);
    private static final LocalDate SAT = FRI.plusDays(1);
    private static final LocalDate SUN = FRI.plusDays(2);
    private static final LocalDate MON = FRI.plusDays(3);
    private static final LocalDate THANKSGIVING = LocalDate.of(2026, 11, 26);
    /** Trades held per date: each with two legs. Only these dates hold anything (snapshot mode). */
    private static final Map<LocalDate, Integer> HELD = new TreeMap<>(Map.of(FRI, 3, MON, 5, THANKSGIVING, 4));

    private final BusinessDates dates = new BusinessDates(new BusinessDateProperties("USNY", "UTC", null, "2026-12-01"),
            Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC));

    /** A dated documents-only connector in snapshot mode: a date answers exactly what was loaded for it, nothing for any other date. */
    private static final class Snapshots implements SourcePlugin {
        @Override
        public PluginManifest manifest() {
            return new PluginManifest("trade-snapshots", "1", Set.of("trade"), new SourceCapabilities(false, false, true, true));
        }

        @Override
        public void start(SourceContext context) {}

        @Override
        public Optional<NavigableSet<LocalDate>> heldDates(String kind) {
            return Optional.of(new TreeSet<>(HELD.keySet()));
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) {
            LocalDate d = asOf.businessDate();
            if (d == null || !HELD.containsKey(d) || !ref.id().startsWith("T-" + d + "-")) {
                return Optional.empty();
            }
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("tradeId", ref.id());
            doc.put("desk", "DESK-A");
            doc.put("ccy", "USD");
            doc.put("counterparty", Map.of("id", "CP-1"));
            doc.put("notional", 100.0);
            doc.put("mtm", 1.0);
            doc.put("tradeDate", d.toString());
            doc.put("legs", List.of(Map.of("leg", 1, "currency", "USD"), Map.of("leg", 2, "currency", "EUR")));
            return Optional.of(new EntityDocument(ref, DataNode.of(doc), new Provenance("trade-snapshots", 1, Instant.now(), false, d)));
        }

        @Override
        public List<EntityHit> search(String kind, String text, int limit, AsOf asOf) {
            LocalDate d = asOf.businessDate();
            int n = d == null ? 0 : HELD.getOrDefault(d, 0);
            return java.util.stream.IntStream.range(0, Math.min(n, limit)).mapToObj(i -> new EntityHit(EntityRef.of("trade", "T-" + d + "-" + i), "T" + i, "trade")).toList();
        }
    }

    /** The server's gateway over the one named connector (the registry's lookup stood in; every dated read goes through the server's code). */
    private final class Gateway implements SourceGateway {
        final SourcePlugin snapshots = new Snapshots();
        final ServerSourceGateway server = new ServerSourceGateway(null, null, dates, QueryProperties.defaults("target/none"));

        @Override
        public Optional<SourcePlugin> plugin(String connector, String kind) {
            return "trade-snapshots".equals(connector) ? Optional.of(snapshots) : Optional.empty();
        }

        @Override
        public List<EntityRef> ids(String kind, LocalDate date, int limit) {
            throw new AssertionError("every table names its connector");
        }

        @Override
        public Map<EntityRef, EntityDocument> read(Collection<EntityRef> refs, LocalDate date) {
            throw new AssertionError("every table names its connector");
        }

        @Override
        public List<EntityRef> ids(List<SourcePlugin> plugins, String kind, LocalDate date, int limit) {
            assertThat(plugins).as("the named connector only").isNotEmpty();
            return server.ids(plugins, kind, date, limit);
        }

        @Override
        public Map<EntityRef, EntityDocument> read(List<SourcePlugin> plugins, Collection<EntityRef> refs, LocalDate date) {
            assertThat(plugins).as("the named connector only").isNotEmpty();
            return server.read(plugins, refs, date);
        }

        @Override
        public LocalDate currentDate() {
            return server.currentDate();
        }

        @Override
        public com.ash.drishtiplatform.rachana.el.BusinessCalendar calendar() {
            return server.calendar();
        }
    }

    private static final String LEGS = """
            rachana: 3
            table: bi.lake_test_legs
            version: 1.0.0
            title: lake-test.legs
            from: { kind: trade, connector: trade-snapshots }
            grain: "$.legs[*]"
            columns:
              tradeId:  { path: "$.tradeId", type: string }
              leg:      { path: "@.leg", type: integer }
              currency: { path: "@.currency", type: string }
            rules:
              - { role: risk, where: "true" }
            materialize: on-load
            """;

    private static Dataset dataset() {
        var r = Tables.flatten(TestLake.withTable(TestLake.model(), "legs"),
                List.of(TestLake.trades().replace("connector: trading-lake", "connector: trade-snapshots"), TestLake.desks(), LEGS));
        assertThat(r.problems().stream().filter(p -> "error".equals(p.level())).toList()).isEmpty();
        return r.dataset();
    }

    @Test
    void theRecordsPathReadsAHolidayAndAWeekendAtTheirOwnDates() throws Exception {
        assertThat(dates.calendar().isBusinessDay(THANKSGIVING)).as("the newest date is a USNY holiday").isFalse();
        Dataset ds = dataset();
        Dataset.Table trades = ds.tables().get("trades");
        Dataset.Table legs = ds.tables().get("legs");
        assertThat(legs.each()).as("a table over the legs array").isEqualTo("legs");
        QueryProperties props = QueryProperties.defaults(store.toString());
        try (QueryService service = new QueryService(props, new DuckDbEngine(props), new Gateway(), Clock.systemUTC())) {
            Layers layers = service.layers();
            String key = Layers.key("file:dataset:holiday");
            for (Dataset.Table t : List.of(trades, legs)) {
                int perTrade = t == legs ? 2 : 1;
                String what = t.name() + ": ";

                Layers.Layer latest = layers.columns(key, t, null, null);
                assertThat(latest.partitions()).as(what + "the latest is one partition").hasSize(1);
                assertThat(latest.partitions().get(0).date()).as(what + "filed under the holiday the source holds").isEqualTo(THANKSGIVING);
                assertThat(latest.partitions().get(0).rows()).as(what + "the holiday's rows, not the empty day before").isEqualTo((long) HELD.get(THANKSGIVING) * perTrade);
                assertThat(layers.tableDir(key, t.name()).resolve("date=" + THANKSGIVING).resolve("meta.json")).exists();

                Layers.Layer range = layers.columns(key, t, FRI, MON);
                Map<LocalDate, Long> rows = new TreeMap<>();
                range.partitions().forEach(p -> rows.merge(p.date(), p.rows(), Long::sum));
                assertThat(range.partitions()).as(what + "one partition per day").hasSize(4);
                assertThat(rows).as(what + "Saturday and Sunday read at their own dates: empty, Friday counted once")
                        .containsExactly(Map.entry(FRI, (long) HELD.get(FRI) * perTrade), Map.entry(SAT, 0L), Map.entry(SUN, 0L), Map.entry(MON, (long) HELD.get(MON) * perTrade));
            }
        }
    }
}

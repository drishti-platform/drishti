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
package com.ash.drishtiplatform.framework.server.analytics.host.query;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.framework.plugin.delta.PostgresSourcePlugin;
import com.ash.drishtiplatform.framework.server.analytics.items.Tables;
import com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter;
import com.ash.drishtiplatform.framework.server.model.mq.LoadedDataset;
import com.ash.drishtiplatform.framework.server.model.mq.ModelQueryJson;
import com.ash.drishtiplatform.framework.server.model.mq.QueryCaller;
import com.ash.drishtiplatform.framework.server.model.mq.QueryResult;
import com.ash.drishtiplatform.framework.server.security.UserAttributes;
import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import com.ash.drishtiplatform.lake.load.LakeLoad;
import com.ash.drishtiplatform.lake.tck.DbContainers;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The aggregate pushdown into a PostgreSQL lake: the same questions asked of a {@code direct} table (one SELECT run by PostgreSQL over the
 * version's live rows) and of the same table read into the engine ({@code on-load}, the non-pushed path) give the same answers, for sums,
 * counts, averages, maxima, distinct counts, group-bys, set, text and range filters, two dates and a date that two loads wrote (the newest
 * copy of an id wins on both paths).
 */
@Tag("containers")
class PostgresDirectParityContainerTest {

    static final LocalDate D1 = TestLake.DAY1;
    static final LocalDate D2 = TestLake.DAY2;

    @TempDir
    Path tmp;

    private final ObjectMapper json = new ObjectMapper();

    private void load(String root, String mode, String name, LocalDate day, List<String> lines) throws Exception {
        Path drop = Files.createDirectories(tmp.resolve("drop-" + name));
        Files.write(drop.resolve("trade." + day + ".jsonl"), lines);
        Path cfg = tmp.resolve("load-" + name + ".yaml");
        Files.writeString(cfg, "source:\n  files: '" + drop + "/*.jsonl'\n  id: id\n  promote: [desk, ccy, notional, mtm, counterparty.id]\n"
                + "target:\n  format: postgres\n  path: '" + root + "/trading/trade'\n  domain: trading\n  kind: trade\n  mode: " + mode + "\n");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        int code = LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", cfg.toString(), "-q"}, new PrintStream(said, true, StandardCharsets.UTF_8));
        assertThat(code).as(said.toString(StandardCharsets.UTF_8)).isZero();
    }

    private static String line(String id, String desk, String ccy, String cpty, double notional, double mtm) {
        return "{\"id\":\"" + id + "\",\"desk\":\"" + desk + "\",\"ccy\":\"" + ccy + "\",\"counterparty\":{\"id\":\"" + cpty + "\"},\"notional\":" + notional
                + ",\"mtm\":" + mtm + "}";
    }

    private static String table(String materialize) {
        return """
                rachana: 3
                table: bi.pg_trades
                version: 1.0.0
                from: { kind: trade, connector: trading-lake }
                columns:
                  desk:     { path: "$.desk", type: string }
                  currency: { path: "$.ccy", type: string }
                  cpty:     { path: "$.counterparty.id", type: string }
                  notional: { path: "$.notional", type: decimal }
                  mtm:      { path: "$.mtm", type: decimal }
                rules:
                  - { role: risk, where: "true" }
                materialize: %s
                """.formatted(materialize);
    }

    private static final String MODEL = """
            rachana: 3
            model: pgdirect
            version: 1.0.0
            tables:
              trades: { table: bi.pg_trades, role: fact }
            measures:
              Notional: { expr: sum(trades.notional) }
              MTM:      { expr: sum(trades.mtm) }
              Trades:   { expr: count(trades) }
              AvgMTM:   { expr: avg(trades.mtm) }
              Biggest:  { expr: max(trades.notional) }
              Names:    { expr: distinct(trades.cpty) }
            """;

    private QueryResult ask(QueryService service, LoadedDataset ds, String body) throws Exception {
        QueryCaller who = new QueryCaller("rita", Set.of("risk"), true, UserAttributes.of("rita", List.of("risk"), "", null), (t, c) -> false);
        return service.query(ds, ModelQueryJson.of(json.readTree(body)), who, true);
    }

    private static Map<String, List<Object>> answer(QueryResult r) {
        Map<String, List<Object>> out = new TreeMap<>();
        for (ArrowIpcWriter.Column c : r.columns()) {
            List<Object> v = new ArrayList<>();
            for (int i = 0; i < r.rows(); i++) {
                v.add(c.values()[i]);
            }
            out.put(c.name(), v);
        }
        return out;
    }

    /** The rows of an answer as text sorted by the first column (an answer has no order of its own unless asked), numbers rounded to 6 places. */
    private static List<String> rowsOf(QueryResult r) {
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < r.rows(); i++) {
            StringBuilder b = new StringBuilder();
            for (ArrowIpcWriter.Column c : r.columns().stream().sorted(java.util.Comparator.comparing(ArrowIpcWriter.Column::name)).toList()) {
                Object v = c.values()[i];
                b.append(c.name()).append('=').append(v instanceof Double d ? String.format("%.6f", d) : String.valueOf(v)).append(';');
            }
            rows.add(b.toString());
        }
        rows.sort(null);
        return rows;
    }

    @Test
    void aDirectQueryOfAPostgresLakeAnswersAsTheEngineReadingTheSameRowsDoes() throws Exception {
        String root = "postgresql://" + DbContainers.postgresJdbcUrl().substring("jdbc:postgresql://".length()) + "/" + DbContainers.uniqueName("pushdown");
        Map<String, String> env = Map.of("postgres.user", DbContainers.PG_USER, "postgres.password-env", "PD_PG_PASSWORD", "PD_PG_PASSWORD", DbContainers.PG_PASSWORD);
        DrishtiLake.use(DrishtiLake.build(env::get, env::keySet));
        TestLake gen = new TestLake(true);
        PostgresSourcePlugin pg = new PostgresSourcePlugin();
        QueryService service = null;
        try {
            for (LocalDate day : List.of(D1, D2)) {
                List<String> lines = new ArrayList<>(gen.trades.get(day).stream().map(t -> line(t.id(), t.desk(), t.ccy(), t.cpty(), t.notional(), t.mtm())).toList());
                if (day.equals(D2)) {          // a trade with no desk, and desks in another case: text compares by bytes (upper case first), and a null is not "not DESK-A"
                    lines.add("{\"id\":\"T-NULL\",\"ccy\":\"USD\",\"counterparty\":{\"id\":\"CP-9\"},\"notional\":10,\"mtm\":1}");
                    lines.add(line("T-low", "desk-a", "USD", "CP-9", 11, 2));
                    lines.add(line("T-mixed", "Desk-B", "EUR", "CP-9", 12, 3));
                }
                load(root, "replace-date", "first-" + day, day, lines);
            }
            // a second load rewrites four ids of the second date with other figures and another desk: the newest copy of each wins
            List<TestLake.Trade> some = gen.trades.get(D2).subList(0, 4);
            load(root, "append", "second", D2, some.stream().map(t -> line(t.id(), "DESK-Z", "JPY", t.cpty(), t.notional() * 2, t.mtm() + 5)).toList());
            Map<String, String> s = new HashMap<>(Map.of("root", root, "domain", "trading", "source-name", "trading-lake", "kinds", "trade",
                    "layout.trade.columns", "desk,ccy,counterparty.id,notional,mtm",
                    "id-map-disk.dir", tmp.resolve("cache/idmaps").toString(), "doc-disk-cache.dir", tmp.resolve("cache/docs").toString()));
            pg.start(DatedSourceContract.context(s));
            TestLake lake = new TestLake(true) {
                @Override
                public Optional<SourcePlugin> plugin(String connector, String kind) {
                    return connector.equals("trading-lake") ? Optional.of(pg) : super.plugin(connector, kind);
                }
            };
            Path store = Files.createDirectories(tmp.resolve("store"));
            QueryProperties props = QueryProperties.defaults(store.toString());
            service = new QueryService(props, new DuckDbEngine(props), lake, Clock.systemUTC());
            LoadedDataset direct = new LoadedDataset("pgd", "pgd", Tables.flatten(MODEL, List.of(table("none"))).dataset(), "h1");
            LoadedDataset cached = new LoadedDataset("pgc", "pgc", Tables.flatten(MODEL, List.of(table("on-load"))).dataset(), "h2");
            String measures = "\"measures\":[\"Notional\",\"MTM\",\"Trades\",\"AvgMTM\",\"Biggest\",\"Names\"]";
            String[] questions = {
                "{\"fields\":[\"trades.desk\"]," + measures + "}",
                "{" + measures + "}",
                "{\"fields\":[\"trades.desk\",\"trades.currency\"]," + measures + "}",
                "{\"fields\":[\"trades.currency\"]," + measures + ",\"filters\":[{\"field\":\"trades.currency\",\"op\":\"in\",\"values\":[\"USD\",\"JPY\"]}]}",
                "{\"fields\":[\"trades.desk\"]," + measures + ",\"filters\":[{\"field\":\"trades.desk\",\"op\":\"eq\",\"values\":[\"DESK-Z\"]}]}",
                "{\"fields\":[\"trades.desk\"]," + measures + ",\"dates\":{\"from\":\"" + D1 + "\",\"to\":\"" + D2 + "\"}}",
                "{\"fields\":[\"trades.desk\"]," + measures + ",\"filters\":[{\"field\":\"trades.desk\",\"op\":\"not-in\",\"values\":[\"DESK-A\",\"DESK-Z\"]}]}",
                "{\"fields\":[\"trades.currency\"]," + measures + ",\"filters\":[{\"field\":\"trades.currency\",\"op\":\"ne\",\"values\":[\"USD\"]}]}",
                "{\"fields\":[\"trades.desk\"]," + measures + ",\"filters\":[{\"field\":\"trades.desk\",\"op\":\"starts-with\",\"values\":[\"DESK-\"]},{\"field\":\"trades.notional\",\"op\":\"between\",\"values\":[500,2500]}]}",
                "{\"fields\":[\"trades.desk\"]," + measures + ",\"filters\":[{\"field\":\"trades.desk\",\"op\":\"ge\",\"values\":[\"DESK-B\"]}]}",
                "{\"fields\":[\"trades.desk\"]," + measures + ",\"filters\":[{\"field\":\"trades.desk\",\"op\":\"lt\",\"values\":[\"DESK-B\"]}]}",
                "{\"fields\":[\"trades.desk\"]," + measures + ",\"filters\":[{\"field\":\"trades.desk\",\"op\":\"is-null\",\"values\":[]}]}",
                "{\"fields\":[\"trades.cpty\"],\"measures\":[\"Notional\",\"Trades\"],\"filters\":[{\"field\":\"trades.notional\",\"op\":\"gt\",\"values\":[2000]}]}",
            };
            for (String q : questions) {
                QueryResult d = ask(service, direct, q);
                QueryResult c = ask(service, cached, q);
                assertThat(d.meta().layer()).as(q).isEqualTo("direct");
                assertThat(c.meta().layer()).as(q).isNotEqualTo("direct");
                assertThat(rowsOf(d)).as(q).isEqualTo(rowsOf(c));
                assertThat(d.rows()).as(q).isGreaterThan(0);
            }
            // a value with a 0x00 byte matches no stored text on either path (PostgreSQL cannot hold one): never an error
            String nul = "{\"fields\":[\"trades.desk\"]," + measures + ",\"filters\":[{\"field\":\"trades.desk\",\"op\":\"in\",\"values\":[\"DESK-A\\u0000x\",\"DESK-Z\"]}]}";
            assertThat(rowsOf(ask(service, direct, nul))).isEqualTo(rowsOf(ask(service, cached, nul)));
            String notNul = nul.replace("\"in\"", "\"not-in\"");
            assertThat(rowsOf(ask(service, direct, notNul))).isEqualTo(rowsOf(ask(service, cached, notNul)));
            // and the figures are the newest copies': the second date's 43 trades, 4 of them rewritten
            QueryResult all = ask(service, direct, "{\"measures\":[\"Trades\",\"Notional\"]}");
            double expected = gen.trades.get(D2).stream().skip(4).mapToDouble(TestLake.Trade::notional).sum() + 33 + some.stream().mapToDouble(t -> t.notional() * 2).sum();
            assertThat(answer(all).get("Trades").get(0)).isEqualTo(43L);
            assertThat((double) answer(all).get("Notional").get(0)).isEqualTo(expected);
        } finally {
            if (service != null) {
                service.close();
            }
            pg.close();
            DrishtiLake.use(null);
        }
    }
}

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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.ComputeSettings;
import com.ash.drishtiplatform.framework.compute.approval.ApprovalStore;
import com.ash.drishtiplatform.framework.compute.approval.Approvals;
import com.ash.drishtiplatform.framework.compute.cluster.PeerTransport;
import com.ash.drishtiplatform.framework.compute.frames.FrameService;
import com.ash.drishtiplatform.rachana.data.ProtocolError;
import com.ash.drishtiplatform.rachana.data.ProtocolHost;
import com.ash.drishtiplatform.rachana.data.Subscription;
import com.ash.drishtiplatform.rachana.data.TableProvider;
import com.ash.drishtiplatform.rachana.parse.Json;
import com.ash.drishtiplatform.rachana.table.TableSchema;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Table steps over the Data Protocol (PROTOCOL 6.7), the Java engine: {@code can: frame} on every table, the answer of a plan, and the caller's view: a
 * non-admin sees the rows of the row rule and never a masked column, a plan that names one is {@code rdp.forbidden}, a column of a type frames do not take is
 * {@code rdp.query.invalid} naming it, and one audit line holds no value. {@link FrameQueryPolarsTest} runs the same plan on Polars.
 */
@Tag("kernel")
class FrameQueryTest {

    static final Principal ADMIN = new Principal("admin", List.of("admin"), null);
    static final Principal BOB = new Principal("bob", List.of("desk-a"), null);

    @TempDir
    Path dir;

    // ---- a provider with a caller view: bob reads desk A only and never the column "secret" ------------------------------

    /** A one-table provider over fixed rows, with the rights of a real non-admin reader: a row rule and a masked column. */
    static class Fixture implements TableProvider {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<String> reads = new ArrayList<>();

        Fixture() {
            String[][] r = {{"t1", "A", "10.5", "1", "5"}, {"t2", "A", "-2.5", "2", "6"}, {"t3", "B", "7", "3", "7"}, {"t4", "B", "3", "4", "8"}, {"t5", "A", "4", "5", "9"}};
            for (String[] x : r) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", x[0]);
                m.put("desk", x[1]);
                m.put("pnl", Double.parseDouble(x[2]));
                m.put("qty", Long.parseLong(x[3]));
                m.put("px", x[3] + ".25");
                m.put("secret", Double.parseDouble(x[4]));
                rows.add(m);
            }
        }

        private static boolean admin(Object caller) {
            return caller instanceof Principal p && p.roles().contains("admin");
        }

        @Override
        public boolean has(String name) {
            return name.equals("trades");
        }

        @Override
        public List<Map<String, Object>> tables(Object caller) {
            return List.of(new LinkedHashMap<>(Map.of("name", "trades", "key", List.of("id"), "can", List.of("page", "sort", "filter"))));
        }

        @Override
        public TableSchema schema(String name, Object caller) {
            boolean a = admin(caller);
            return TableSchema.of(Json.read("{\"name\":\"trades\",\"key\":[\"id\"],\"can\":[\"page\",\"sort\",\"filter\"],\"columns\":[{\"name\":\"id\",\"type\":\"string\"},"
                    + "{\"name\":\"desk\",\"type\":\"string\"},{\"name\":\"pnl\",\"type\":\"number\"},{\"name\":\"qty\",\"type\":\"integer\"},{\"name\":\"px\",\"type\":\"decimal\"},"
                    + "{\"name\":\"secret\",\"type\":\"number\"" + (a ? "" : ",\"masked\":true") + "}]}"));
        }

        @Override
        public Map<String, Object> schemaDoc(String name, Object caller) {
            Map<String, Object> d = new LinkedHashMap<>(schema(name, caller).doc());
            d.put("can", List.of("page", "sort", "filter"));
            return d;
        }

        @Override
        public Map<String, Object> version(String name, Object caller) {
            return Map.of("epoch", "e1", "seq", 7L);
        }

        @Override
        public Map<String, Object> rows(String name, Map<String, Object> query, Object caller) {
            reads.add(((Principal) caller).user());
            @SuppressWarnings("unchecked")
            List<String> cols = query.get("columns") instanceof List<?> l ? (List<String>) l : schema(name, caller).names();
            List<Object> values = new ArrayList<>();
            for (Map<String, Object> r : rows) {
                if (!admin(caller) && !"A".equals(r.get("desk"))) {
                    continue;                                                  // the row rule
                }
                List<Object> v = new ArrayList<>();
                cols.forEach(c -> v.add(r.get(c)));
                values.add(v);
            }
            Map<String, Object> page = new LinkedHashMap<>();
            page.put("table", name);
            page.put("version", version(name, caller));
            page.put("columns", cols);
            page.put("values", values);
            return page;
        }

        @Override
        public List<Map<String, Object>> changes(String name, String after, Object caller) {
            return List.of();
        }

        @Override
        public Subscription subscribe(String name, Subscribe request, Consumer<Map<String, Object>> sink, Object caller) {
            throw ProtocolError.of("rdp.query.unsupported", 422, "no stream");
        }
    }

    ComputeSettings settings() {
        String yaml = "compute:\n  enabled: true\n  frames: { engine: java, pool: frames, streaming-above: 1GB, timeout: 2m }\n  pools:\n    frames:\n"
                + "      engines: [" + FrameService.ENGINE + "]\n      workers: { min: 0, max: 1 }\n      mode: auto\n      isolation: standard\n      memory: 2GB\n";
        try {
            Map<String, Object> doc = new ObjectMapper(new YAMLFactory()).readValue(yaml, new TypeReference<Map<String, Object>>() {});
            return ComputeSettings.parse(doc, dir.resolve("data"), "", UnaryOperator.identity(), "test");
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException(e);
        }
    }

    ComputeService service(ComputeSettings s) {
        Approvals a = new Approvals(new ApprovalStore.Memory(), null, Clock.systemUTC(), 0);
        return new ComputeService(s, "test", dir.resolve("config"), a, PeerTransport.NONE,
                new com.ash.drishtiplatform.api.engine.host.process.Supervisor(s.work().resolve("jobs"), com.ash.drishtiplatform.api.engine.host.process.Supervisor.Os.current(), s.python())).start();
    }

    static Map<String, Object> scan(String source) {
        return node("scan", List.of(), List.of(), Map.of("source", source));
    }

    static Map<String, Object> col(String n) {
        return expr("col", List.of(), Map.of("name", n));
    }

    static Map<String, Object> expr(String op, List<?> args, Map<String, ?> attrs) {
        return Map.of("op", op, "args", args, "attrs", attrs);
    }

    static Map<String, Object> node(String op, List<?> inputs, List<?> exprs, Map<String, ?> attrs) {
        return Map.of("op", op, "inputs", inputs, "exprs", exprs, "attrs", attrs);
    }

    /** The plan {@code group by desk, sum of the given column}, as the document a query carries. */
    static Map<String, Object> sumBy(String column) {
        Map<String, Object> agg = node("group_by", List.of(scan("t")), List.of(expr("alias", List.of(expr("sum", List.of(col(column)), Map.of())), Map.of("name", "S"))),
                Map.of("keys", List.of("desk")));
        return Map.of("v", 1L, "root", node("sort", List.of(agg), List.of(), Map.of("by", List.of("desk"), "descending", List.of(), "nulls_last", true)));
    }

    static Map<String, Object> query(Map<String, Object> plan, Object... more) {
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("frame", Map.of("plan", plan, "sources", Map.of("t", "trades")));
        for (int i = 0; i + 1 < more.length; i += 2) {
            q.put(String.valueOf(more[i]), more[i + 1]);
        }
        return q;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> body(ProtocolHost.Answer a) {
        return (Map<String, Object>) a.body();
    }

    @SuppressWarnings("unchecked")
    static String code(ProtocolHost.Answer a) {
        return String.valueOf(((Map<String, Object>) body(a).get("error")).get("code"));
    }

    @Test
    void everyTableSaysCanFrameAndAnAdminReadsTheWholeTable() throws Exception {
        try (ComputeService svc = service(settings())) {
            FrameService fs = new FrameService(svc);
            fs.start();
            List<String> audit = new ArrayList<>();
            Fixture f = new Fixture();
            ProtocolHost host = new ProtocolHost("/rdp", new FrameQuery(fs, (u, a, s, d) -> audit.add(u + "|" + a + "|" + s + "|" + d), FrameQuery.Limits.DEFAULTS).over(f));
            assertThat(host.handle(ADMIN, "GET", "/tables", Map.of(), null).body().toString()).contains("frame");
            assertThat(String.valueOf(body(host.handle(ADMIN, "GET", "/tables/trades", Map.of(), null)).get("can"))).contains("frame");
            ProtocolHost.Answer a = host.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), query(sumBy("pnl")));
            assertThat(a.status()).isEqualTo(200);
            assertThat(body(a).get("columns")).isEqualTo(List.of("desk", "S"));
            assertThat(body(a).get("values")).isEqualTo(List.of(List.of("A", 12.0), List.of("B", 10.0)));
            assertThat(body(a).get("total")).isEqualTo(2L);
            assertThat(audit).singleElement().asString().startsWith("admin|frame-run|trades|ok engine=java rows=2 ").doesNotContain("12.0");
        }
    }

    /** An empty integer or number cell (a trade with no version) is a missing value, as the pivot and lake paths read it, not a NumberFormatException. */
    @Test
    void anEmptyIntegerOrNumberCellReadsAsMissing() throws Exception {
        try (ComputeService svc = service(settings())) {
            FrameService fs = new FrameService(svc);
            fs.start();
            Fixture f = new Fixture();
            Map<String, Object> blank = new LinkedHashMap<>(f.rows.get(0));
            blank.put("id", "t6");
            blank.put("qty", "");
            blank.put("pnl", " ");
            f.rows.add(blank);
            ProtocolHost host = new ProtocolHost("/rdp", new FrameQuery(fs, null, FrameQuery.Limits.DEFAULTS).over(f));
            ProtocolHost.Answer q = host.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), query(sumBy("qty")));
            assertThat(q.status()).as(String.valueOf(q.body())).isEqualTo(200);
            assertThat(body(q).get("values")).isEqualTo(List.of(List.of("A", 8L), List.of("B", 7L)));
            ProtocolHost.Answer n = host.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), query(sumBy("pnl")));
            assertThat(n.status()).as(String.valueOf(n.body())).isEqualTo(200);
            assertThat(body(n).get("values")).isEqualTo(List.of(List.of("A", 12.0), List.of("B", 10.0)));
        }
    }

    @Test
    void aNonAdminReadsOnlyTheRowsOfItsRuleAndAMaskedColumnIsForbidden() throws Exception {
        try (ComputeService svc = service(settings())) {
            FrameService fs = new FrameService(svc);
            fs.start();
            Fixture f = new Fixture();
            ProtocolHost host = new ProtocolHost("/rdp", new FrameQuery(fs, null, FrameQuery.Limits.DEFAULTS).over(f));
            ProtocolHost.Answer a = host.handle(BOB, "POST", "/tables/trades/query", Map.of(), query(sumBy("pnl")));
            assertThat(a.status()).isEqualTo(200);
            assertThat(body(a).get("values")).isEqualTo(List.of(List.of("A", 12.0)));
            assertThat(f.reads).containsOnly("bob");
            ProtocolHost.Answer m = host.handle(BOB, "POST", "/tables/trades/query", Map.of(), query(sumBy("secret")));
            assertThat(m.status()).isEqualTo(403);
            assertThat(code(m)).isEqualTo("rdp.forbidden");
            assertThat(m.body().toString()).contains("secret");
            assertThat(host.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), query(sumBy("secret"))).status()).isEqualTo(200);
        }
    }

    @Test
    void aColumnOfATypeFramesDoNotTakeIsNamedAndTheLimitsAndShapesAreRefused() throws Exception {
        try (ComputeService svc = service(settings())) {
            FrameService fs = new FrameService(svc);
            fs.start();
            ProtocolHost host = new ProtocolHost("/rdp", new FrameQuery(fs, null, new FrameQuery.Limits(3, 10_000, 32, 10_000)).over(new Fixture()));
            ProtocolHost host2 = new ProtocolHost("/rdp", new FrameQuery(fs, null, FrameQuery.Limits.DEFAULTS).over(new Fixture()));
            ProtocolHost.Answer d = host2.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), query(sumBy("px")));
            assertThat(code(d)).isEqualTo("rdp.query.invalid");
            assertThat(d.body().toString()).contains("px").contains("decimal");
            ProtocolHost.Answer big = host.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), query(sumBy("pnl")));
            assertThat(big.status()).isEqualTo(413);
            assertThat(code(big)).isEqualTo("rdp.limit.rows");
            assertThat(code(host2.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), query(sumBy("nope"))))).isEqualTo("rdp.query.invalid");
            assertThat(code(host2.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), query(sumBy("pnl"), "filter", Map.of("col", "x"))))).isEqualTo("rdp.query.invalid");
            Map<String, Object> other = query(sumBy("pnl"));
            other.put("frame", Map.of("plan", sumBy("pnl"), "sources", Map.of("t", "nothere")));
            assertThat(code(host2.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), other))).isEqualTo("rdp.table.unknown");
            ProtocolHost.Answer lim = host2.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), query(sumBy("pnl"), "limit", 1));
            assertThat(body(lim).get("values")).isEqualTo(List.of(List.of("A", 12.0)));
            assertThat(body(lim).get("total")).isEqualTo(2L);
        }
    }

    @Test
    void aPlanOfTooManyNodesIsRefusedAndWithoutAFrameQueryTheTableCannotRunSteps() throws Exception {
        try (ComputeService svc = service(settings())) {
            FrameService fs = new FrameService(svc);
            fs.start();
            Map<String, Object> deep = scan("t");
            for (int i = 0; i < 33; i++) {
                deep = node("limit", List.of(deep), List.of(), Map.of("n", 100L));
            }
            ProtocolHost host = new ProtocolHost("/rdp", new FrameQuery(fs, null, FrameQuery.Limits.DEFAULTS).over(new Fixture()));
            ProtocolHost.Answer a = host.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), query(Map.of("v", 1L, "root", deep)));
            assertThat(code(a)).isEqualTo("rdp.query.invalid");
            assertThat(a.body().toString()).contains("frameSteps");
            ProtocolHost plain = new ProtocolHost("/rdp", new Fixture());
            ProtocolHost.Answer u = plain.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), query(sumBy("pnl")));
            assertThat(code(u)).isEqualTo("rdp.query.unsupported");
        }
    }

    /** A Sutra entry written with steps, planned by Rachana, runs on the host: the plan Rachana writes is the plan the math library reads. */
    @Test
    @SuppressWarnings("unchecked")
    void aSutraEntryWithStepsIsPlannedByRachanaAndRunsHere() throws Exception {
        com.ash.drishtiplatform.rachana.Rachana r = com.ash.drishtiplatform.rachana.Rachana.core().language("1.8");
        com.ash.drishtiplatform.rachana.model.Sutra sutra = r.parser().parse("""
                rachana: 1.8
                sutra: desk-sums
                version: 1
                data:
                  sums:
                    table: trades
                    limit: 10
                    steps:
                      - { limit: 100 }
                      - { where: "@.pnl > 0" }
                      - { add: { big: "@.pnl * 2" } }
                      - { group: { by: [desk], values: [ { name: s, agg: sum, field: big }, { name: n, agg: count } ] } }
                      - { sort: [ "s desc" ] }
                panels:
                  - { id: g, kind: grid, rows: $.sums, columns: [ { label: Desk, bind: "@.desk" } ] }
                """, "desk-sums.sutra.yaml", "test");
        Map<String, Object> plan = com.ash.drishtiplatform.rachana.table.DataPlan.plan(sutra, null, r.compiler(),
                com.ash.drishtiplatform.rachana.el.EvalContext.of(com.ash.drishtiplatform.rachana.api.Node.of(Map.of()), null), "1.8");
        assertThat((List<?>) plan.get("problems")).isEmpty();
        Map<String, Object> query = (Map<String, Object>) ((Map<String, Object>) ((List<?>) plan.get("tables")).get(0)).get("query");
        assertThat(query.keySet()).containsExactly("frame", "limit");
        Map<String, Object> doc = (Map<String, Object>) com.ash.drishtiplatform.rachana.parse.Json.read(com.ash.drishtiplatform.rachana.parse.Json.write(query));    // as it travels
        try (ComputeService svc = service(settings())) {
            FrameService fs = new FrameService(svc);
            fs.start();
            ProtocolHost host = new ProtocolHost("/rdp", new FrameQuery(fs, null, FrameQuery.Limits.DEFAULTS).over(new Fixture()));
            ProtocolHost.Answer a = host.handle(ADMIN, "POST", "/tables/trades/query", Map.of(), doc);
            assertThat(a.status()).as(String.valueOf(a.body())).isEqualTo(200);
            assertThat(body(a).get("columns")).isEqualTo(List.of("desk", "s", "n"));
            assertThat(body(a).get("values")).isEqualTo(List.of(List.of("A", 29.0, 2L), List.of("B", 20.0, 2L)));
        }
    }
}

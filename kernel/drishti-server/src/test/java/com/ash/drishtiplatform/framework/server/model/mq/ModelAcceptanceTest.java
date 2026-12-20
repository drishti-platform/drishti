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
package com.ash.drishtiplatform.framework.server.model.mq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.analytics.host.mq.StandingQueries;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The wave W1 acceptance (docs/architecture/ARCHITECTURE.md §28 › The model layer: the specification of wave W1, section 10.4, criterion 1): <em>a report, an alert and an Analyse slice ask the same model
 * through the same query language and get identical, per-reader masked answers</em>, over the whole stack with security on and a small lake read through a
 * real file connector. Three readers: rita (every desk, raw), hana (a desk-head: DESK-A's rows only) and ann (every desk, no raw: {@code mtm} is masked).
 * Also: a standing query's answer after the data changes equals the one-shot answer (section 5.8), and a dataset whose source is another model's answer
 * (section 1.2 D) is asked as the reader, with a cycle refused ({@code DRS-9109}).
 */
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/model-acceptance", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.security.enabled=true",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.packs.enabled=finance",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/mq-accept-${random.uuid}/identity.db", "drishti.packs.overlay=${drishti.test.dir}/mq-accept-overlay/added.yaml",
        "drishti.items.dir=${drishti.test.dir}/mq-accept-folder", "drishti.tables.root=${drishti.test.dir}/mq-accept-folder/tables", "drishti.items.folder-refresh=1s", "drishti.analytics.query.store-dir=${drishti.test.dir}/mq-accept-store/${random.uuid}",
        "drishti.packs.samples=developers", "drishti.sources.plugins.file.enabled=false",
        // every column the model reads, its key tradeId too, is promoted: the table is scanned as columns from this lake (a column left out made the
        // table read documents one by one, which went through every connector of the kind and read the finance pack's sample trades instead)
        })
@Tag("kernel")
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ModelAcceptanceTest {

    static {
        com.ash.drishtiplatform.framework.server.ConnectorFixtures.copy("model-acceptance");
    }

    static final String DS = "file:dataset:acc-trades";
    /** What a visual of the converted report names: the model the converter made of the 2.1 dataset. */
    static final String MODEL = "acc-trades@1";
    static final String REPORT = "file:report:acc-report";
    static final String DAY = "2026-10-08";
    static Path root;

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired StandingQueries standing;
    @Autowired com.ash.drishtiplatform.framework.server.analytics.host.runs.RunService runService;
    final ObjectMapper json = new ObjectMapper();

    static void day(String day, double scale) throws Exception {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            String desk = i % 3 == 0 ? "DESK-A" : i % 3 == 1 ? "DESK-B" : "DESK-C";
            lines.add("{\"id\":\"T-" + day.substring(8) + "-" + i + "\",\"tradeId\":\"T-" + day.substring(8) + "-" + i + "\",\"desk\":\"" + desk + "\",\"book\":\"BOOK-" + (i % 3 + 1)
                    + "\",\"currency\":\"USD\",\"notional\":" + 1000.0 * (i + 1) * scale + ",\"mtm\":" + ((i % 5) - 2) * 100.0 + ",\"tradeDate\":\"" + day + "\",\"trader\":\"TR-" + (i % 4 + 1) + "\"}");
        }
        Path f = root.resolve("lake").resolve(day).resolve("trade.jsonl");
        Files.createDirectories(f.getParent());
        Files.write(f, lines, StandardCharsets.UTF_8);
    }

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        root = com.ash.drishtiplatform.framework.server.TestRun.temp("drishti-mq-accept-lake");
        day("2026-10-07", 1);
        day(DAY, 1);
        r.add("test-connectors.acc-lake.root", () -> root.resolve("lake").toString());
    }

    static {
        try {
            Path folder = com.ash.drishtiplatform.framework.server.TestRun.root().resolve("mq-accept-folder");
            Path datasets = Files.createDirectories(folder.resolve("datasets"));
            Path reports = Files.createDirectories(folder.resolve("reports"));
            Path models = Files.createDirectories(folder.resolve("models"));
            Files.writeString(reports.resolve("acc-report.report.yaml"), """
                    report: acc-report
                    title: Acceptance report
                    model: acc-trades@1
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                          - { id: mtm, type: card, title: MTM, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { values: [MTM] } }
                          - { id: by-desk, type: bar, title: By desk, at: { x: 0, y: 2, w: 6, h: 4 }, wells: { axis: [trades.desk], values: [Notional, MTM] } }
                    """);
            // a model of the model layer over the same lake, and a dataset whose source is that model's answer (wave W1 package S4)
            // a table the lake cannot scan as columns (the trader is not in the connector's layout): it is read document by document, from acc-lake only
            // a cycle: a dataset read from a model that holds that dataset
            // every dataset and model of the folder moved onto the table layer the way an installation is
            com.ash.drishtiplatform.framework.server.analytics.items.TablesFolder.place(folder, "ModelAcceptanceTest");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @AfterAll
    void cleanUp() throws Exception {
        try (var walk = Files.walk(root)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    String as(String user, String... roles) {
        return "Bearer " + tokens.mint(user, List.of(roles), 300);
    }

    String admin() {
        return as("drishti-dev-admin", "admin");
    }

    String reader(String name) {
        return switch (name) {
            case "rita" -> as("rita", "bi-risk");
            case "rob" -> as("rob", "bi-risk");
            case "hana" -> as("hana", "desk-head");
            case "wes" -> as("wes", "report-author");
            default -> as("ann", "bi-analyst");
        };
    }

    @BeforeAll
    void setUp() throws Exception {
        role("bi-risk", true);
        role("desk-head", true);
        role("bi-analyst", false);
        role("report-author", true);
        for (String u : List.of("rita:bi-risk:", "rob:bi-risk:", "hana:desk-head:DESK-A", "ann:bi-analyst:", "wes:report-author:")) {
            String[] n = u.split(":", -1);
            mvc.perform(post("/api/v1/admin/users").header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("username", n[0], "displayName", n[0], "email", n[0] + "@desk.test", "desk", n[2], "roles", List.of(n[1]),
                            "packs", List.of("finance"), "password", "long-enough-pass-1")))).andExpect(status().isCreated());
        }
    }

    void role(String name, boolean raw) throws Exception {
        var r = mvc.perform(put("/api/v1/admin/role-definitions/" + name).header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("kinds", List.of("*"), "approve", false, "raw", raw, "bi", "report-author".equals(name) ? List.of("bi", "bi-author") : List.of("bi"))))).andReturn().getResponse();
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
    }

    ResultActions call(String method, String path, String who, Object body) throws Exception {
        var req = switch (method) {
            case "POST" -> post(java.net.URI.create(path));
            case "PUT" -> put(java.net.URI.create(path));
            case "DELETE" -> org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(java.net.URI.create(path));
            default -> get(java.net.URI.create(path));
        };
        req.header("Authorization", who);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body instanceof String s ? s : json.writeValueAsString(body));
        }
        return mvc.perform(req);
    }

    JsonNode ok(ResultActions r) throws Exception {
        var res = r.andReturn().getResponse();
        assertThat(res.getStatus()).as(res.getContentAsString()).isBetween(200, 299);
        return json.readTree(res.getContentAsString());
    }

    /** Desk to [Notional, MTM] (MTM null when masked) of an answer whose columns are desk, Notional, MTM. */
    static Map<String, List<Object>> byDesk(JsonNode answer) {
        boolean mtmMasked = answer.path("meta").path("masked").toString().contains("MTM");
        Map<String, List<Object>> out = new TreeMap<>();
        for (JsonNode row : answer.path("rows")) {
            List<Object> v = new ArrayList<>();
            v.add(row.get(1).asDouble());
            v.add(mtmMasked || row.get(2).isNull() ? null : row.get(2).asDouble());
            out.put(row.get(0).asText(), v);
        }
        return out;
    }

    JsonNode reportVisual(String who, String visual) throws Exception {
        return ok(call("POST", "/api/v1/bi/reports/" + REPORT + "/query", reader(who),
                "{\"page\":\"main\",\"visual\":\"" + visual + "\",\"state\":{\"dates\":{\"from\":\"" + DAY + "\",\"to\":\"" + DAY + "\"}}}"));
    }

    JsonNode alertPreview(String who, String source) throws Exception {
        return ok(call("POST", "/api/v1/alerts/rules/preview", reader(who), "{\"title\":\"t\",\"source\":" + source
                + ",\"condition\":{\"type\":\"threshold\",\"op\":\"above\",\"value\":0},\"trigger\":{\"mode\":\"schedule\",\"schedule\":\"hourly\"}}"));
    }

    // ---- the acceptance ----------------------------------------------------------------------------------------------

    @Test @Order(2)
    void aConsumerRefusalKeepsItsEndpointsCodeAndCarriesTheModelQueryProblem() throws Exception {
        call("POST", "/api/v1/bi/mq", reader("ann"), Map.of("mq", 1, "model", MODEL, "select", Map.of("measures", List.of("Trades")), "where",
                List.of(Map.of("field", "trades.mtm", "op", "gt", "values", List.of(0)))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("DRS-9161")).andExpect(jsonPath("$.problems[0].code").value("DRS-9161"));
        call("POST", "/api/v1/bi/mq", reader("rita"), Map.of("mq", 1, "model", MODEL, "select", Map.of("fields", List.of("trades.nope"), "measures", List.of("Trades"))))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("DRS-9152")).andExpect(jsonPath("$.problems[0].code").value("DRS-9152"));
    }

    // ---- standing queries --------------------------------------------------------------------------------------------

    @Test @Order(3)
    void aStandingQueryAfterTheDataChangesEqualsTheOneShotAnswer() throws Exception {
        Map<String, Object> q = Map.of("mq", 1, "model", "acc-trades", "select", Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional", "Trades")),
                "sort", List.of(Map.of("by", "trades.desk")));
        Map<String, String> subs = new TreeMap<>();
        Map<String, JsonNode> before = new TreeMap<>();
        for (String who : List.of("rita", "hana")) {
            JsonNode sub = ok(call("POST", "/api/v1/bi/mq/subscribe", reader(who), Map.of("query", q, "throttle", "100ms")));
            before.put(who, ok(call("POST", "/api/v1/bi/mq", reader(who), q)).path("rows"));
            assertThat(sub.path("answer").path("rows")).as(who + ": the first answer is the one-shot answer").isEqualTo(before.get(who));
            subs.put(who, sub.path("subscription").asText());
        }
        // the lake is reloaded for the newest date with twice the notional, and the load is announced
        day(DAY, 2);
        call("POST", "/api/v1/packs/finance/loads", admin(), Map.of("kind", "trade", "businessDate", DAY, "status", "ready", "rows", 24, "batchId", "mq-accept-" + java.util.UUID.randomUUID()))
                .andExpect(status().is2xxSuccessful());
        for (String who : List.of("rita", "hana")) {
            Object streamed = null;
            for (int i = 0; i < 100 && streamed == null; i++) {
                Thread.sleep(150);
                for (StandingQueries.Event e : standing.poll(List.of(subs.get(who)))) {
                    if ("answer".equals(e.name())) {
                        streamed = e.data().get("rows");
                    }
                }
            }
            assertThat(streamed).as(who + ": the subscription delivered after the change").isNotNull();
            JsonNode now = ok(call("POST", "/api/v1/bi/mq", reader(who), q)).path("rows");
            assertThat(json.writeValueAsString(streamed)).as(who + ": standing = one-shot after the change").isEqualTo(json.writeValueAsString(now));
            assertThat(now).as(who + ": the change reached the answer").isNotEqualTo(before.get(who));
        }
    }

    // ---- a dataset whose source is a model ---------------------------------------------------------------------------

    @Test @Order(4)
    void aDatasetReadFromAModelAsksThatModelAsTheReaderAndACycleIsRefused() throws Exception {
        for (String file : List.of("tables/bi/desk_book.table.yaml", "tables/bi/desk-view.model.yaml")) {
            JsonNode checked = ok(call("POST", "/api/v1/bi/models/validate", as("wes", "admin"), Map.of("yaml", Files.readString(com.ash.drishtiplatform.framework.server.TestRun.root().resolve("mq-accept-folder").resolve(file)))));
            assertThat(checked.path("valid").asBoolean()).as(file + ": " + checked.path("problems")).isTrue();
        }
        Map<String, Object> q = Map.of("mq", 1, "model", "desk-view@1", "select", Map.of("fields", List.of("books.desk"), "measures", List.of("Book notional", "Book trades")),
                "time", Map.of("as-of", "2026-10-07"));
        JsonNode rita = ok(call("POST", "/api/v1/bi/mq", reader("rita"), q));
        JsonNode hana = ok(call("POST", "/api/v1/bi/mq", reader("hana"), q));
        JsonNode inner = ok(call("POST", "/api/v1/bi/mq", reader("rita"), Map.of("mq", 1, "model", "acc-model@1", "select",
                Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional", "Trades")), "time", Map.of("as-of", "2026-10-07"))));
        Map<String, Double> outer = new TreeMap<>();
        rita.path("rows").forEach(r -> outer.put(r.get(0).asText(), r.get(1).asDouble()));
        Map<String, Double> direct = new TreeMap<>();
        inner.path("rows").forEach(r -> direct.put(r.get(0).asText(), r.get(1).asDouble()));
        assertThat(outer).hasSize(3).isEqualTo(direct);
        assertThat(rita.path("rows").get(0).get(2).asInt()).isEqualTo(8);
        // the inner query ran as hana: her desk only
        assertThat(hana.path("rows")).hasSize(1);
        assertThat(hana.path("rows").get(0).get(0).asText()).isEqualTo("DESK-A");
        assertThat(hana.path("rows").get(0).get(1).asDouble()).isEqualTo(direct.get("DESK-A"));
        // the cycle: refused when asked, and by the Check of the dataset
        call("POST", "/api/v1/bi/mq", reader("rita"), Map.of("mq", 1, "model", "loop-model@1", "select", Map.of("measures", List.of("Total"))))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("DRS-9109"));
        JsonNode check = ok(call("POST", "/api/v1/bi/models/validate", as("wes", "admin"),
                Map.of("yaml", Files.readString(com.ash.drishtiplatform.framework.server.TestRun.root().resolve("mq-accept-folder/tables/bi/loop_a.table.yaml")))));
        assertThat(check.path("valid").asBoolean()).isFalse();
        assertThat(check.path("problems").toString()).contains("DRS-9109");
    }

    @Autowired com.ash.drishtiplatform.framework.identity.AuditLog viewAuditTrail;
    @Autowired com.ash.drishtiplatform.framework.server.security.ViewAudit viewAudit;
    @Autowired com.ash.drishtiplatform.framework.packs.PackRegistry viewPacks;

    @Test
    void aModelOverAnotherModelsAnswerNamesTheAuditedKindUnderneathAlsoWhenTheAnswerIsCached(@org.junit.jupiter.api.io.TempDir Path dir) throws Exception {
        Files.createDirectories(dir.resolve("contracts"));
        Files.writeString(dir.resolve("contracts/trade.contract.yaml"), "kind: trade\naudit: every-view\n");
        var before = viewPacks.packs();
        var with = new java.util.ArrayList<>(before);
        with.add(new com.ash.drishtiplatform.framework.packs.Pack("view-audit-fixture", "1", "View audit fixture", "", dir, Map.of()));
        viewPacks.replace(with);
        try {
            Map<String, Object> q = Map.of("mq", 1, "model", "desk-view@1", "select", Map.of("fields", List.of("books.desk"), "measures", List.of("Book trades")),
                    "time", Map.of("as-of", "2026-10-07"));
            int n = viewLines();
            JsonNode first = ok(call("POST", "/api/v1/bi/mq", reader("rita"), q));
            assertThat(first.path("meta").path("cached").asBoolean()).isFalse();
            assertThat(viewLines()).as("one line for the one question, naming the kind underneath").isEqualTo(n + 1);
            JsonNode second = ok(call("POST", "/api/v1/bi/mq", reader("rita"), q));
            assertThat(second.path("meta").path("cached").asBoolean()).as(second.path("meta").toString()).isTrue();
            assertThat(viewLines()).as("served from the cache: still a view of the kind").isEqualTo(n + 2);
            // a live subscription: one view for each subscriber, the second one's too, who is given the answer kept for the first
            Map<String, Object> live = Map.of("mq", 1, "model", "acc-trades", "select", Map.of("fields", List.of("trades.book"), "measures", List.of("Trades")));
            for (String who : List.of("rita", "rob")) {
                int m = viewLines();
                ok(call("POST", "/api/v1/bi/mq/subscribe", reader(who), Map.of("query", live, "throttle", "100ms")));
                assertThat(viewLines()).as(who + "'s subscription").isEqualTo(m + 1);
            }
        } finally {
            viewPacks.replace(before);
        }
    }

    private int viewLines() {
        viewAudit.flush(10_000);
        return (int) viewAuditTrail.recent(5_000, "trade").stream().filter(e -> e.action().equals("data.view")).count();
    }

    // ---- a report bound to a model -----------------------------------------------------------------------------------

    // ---- W1 QA: rows extracts, shared models, read on a model, roles without a rule, alerts that can be watched ---------------------

    @Test @Order(6)
    void aRowsExtractKeepsEveryFactRowSoItsSumsEqualTheMeasure() throws Exception {
        Map<String, Object> time = Map.of("as-of", "2026-10-07");
        JsonNode rows = ok(call("POST", "/api/v1/bi/mq", reader("rita"), Map.of("mq", 1, "model", "acc-model@1", "shape", "rows",
                "select", Map.of("fields", List.of("trades.desk", "trades.notional"), "measures", List.of()), "time", time)));
        JsonNode measure = ok(call("POST", "/api/v1/bi/mq", reader("rita"), Map.of("mq", 1, "model", "acc-model@1",
                "select", Map.of("measures", List.of("Notional", "Trades")), "time", time)));
        assertThat(rows.path("rowCount").asInt()).as("one row per trade, duplicates of (desk, notional) kept").isEqualTo(measure.path("rows").get(0).get(1).asInt());
        double sum = 0;
        for (JsonNode r : rows.path("rows")) {
            sum += r.get(1).asDouble();
        }
        assertThat(sum).isEqualTo(measure.path("rows").get(0).get(0).asDouble());
        JsonNode desks = ok(call("POST", "/api/v1/bi/mq", reader("rita"), Map.of("mq", 1, "model", "acc-model@1", "shape", "rows",
                "select", Map.of("fields", List.of("trades.desk"), "measures", List.of()), "time", time)));
        assertThat(desks.path("rowCount").asInt()).as("a rows extract is never DISTINCT").isEqualTo(24);
    }

    @Test @Order(11)
    void aDatasetOfTheModelLayerIsRefreshedThroughTheModelsThatReadIt() throws Exception {
        Map<String, Object> q = Map.of("mq", 1, "model", "acc-model@1", "select", Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional", "Trades")),
                "time", Map.of("as-of", "2026-10-07"));
        JsonNode before = ok(call("POST", "/api/v1/bi/mq", reader("rita"), q)).path("rows");
        String path = "/api/v1/bi/datasets/file:table:bi.acc_trade/refresh";
        JsonNode never = ok(call("GET", path, reader("wes"), null));
        assertThat(never.path("dataset").path("status").asText()).isEqualTo("never");
        JsonNode asked = ok(call("POST", path, reader("wes"), Map.of()));               // was DRS-9102: a rachana 2 dataset is read through the model layer
        assertThat(asked.path("models").toString()).contains("file:model:acc-model");
        assertThat(asked.path("refreshing").toString()).contains("file:model:acc-model/trades");
        JsonNode st = null;
        for (int i = 0; i < 100; i++) {
            st = ok(call("GET", path, reader("wes"), null)).path("dataset");
            if (!"running".equals(st.path("status").asText())) {
                break;
            }
            Thread.sleep(100);
        }
        assertThat(st.path("status").asText()).as(st.toString()).isIn("ok", "warning");
        assertThat(st.path("trigger").asText()).contains("wes");
        assertThat(ok(call("POST", "/api/v1/bi/mq", reader("rita"), q)).path("rows")).as("the same answer after the rebuild").isEqualTo(before);
        call("POST", path, reader("ann"), Map.of()).andExpect(status().isForbidden());   // a refresh is an author's
    }

    @Test @Order(11)
    void aScheduledDatasetOfTheModelLayerShowsItsScheduleNotOnDemand() throws Exception {
        // drill 2.2.0: the refresh state of a rachana 2 dataset said "on demand" although its refresh: runs on the scheduler
        JsonNode st = ok(call("GET", "/api/v1/bi/datasets/file:table:bi.acc_sched/refresh", reader("wes"), null));
        assertThat(st.path("scheduled").asBoolean()).as(st.toString()).isTrue();
        assertThat(st.path("tables").path(0).path("schedule").asText()).as(st.toString()).contains("06:00");      // its one table's job
        assertThat(st.toString()).doesNotContain("on demand");
    }

    // ---- publishing: the tests gate, the contract's semver, and readers pinned to a major --------------------------------

    static final String SV_DATASET = """
            rachana: 3
            table: bi.sv_trade
            version: 1.0.0
            from: { kind: trade, connector: acc-lake }
            keys: [id]
            columns:
              desk:     { path: "$.desk", type: string }
              notional: { path: "$.notional", type: decimal, aggregate: sum }
            rules:
              - { role: [bi-risk, report-author, admin], where: "true" }
            tests:
              - { name: Rows on the day, agg: count, expect: 24, date: 2026-10-07 }
              - { name: Notional by desk, agg: sum, column: notional, by: [desk], row: { desk: DESK-A }, expect: 92000, date: 2026-10-07 }
              - { name: Desk is set, not-null: [desk] }
              - { name: One row per desk, unique: [desk] }
            """;

    static final String SV_MODEL = """
            rachana: 3
            model: sv-model
            version: 1.0.0
            tables:
              trades: { table: bi.sv_trade, role: fact }
            measures:
              Notional: { expr: "sum(trades.notional)" }
              Trades:   { expr: "count(trades)" }
            """;

    @Test @Order(16)
    void aTableReadDocumentByDocumentReadsItsOwnConnectorOnly() throws Exception {
        // the finance pack's sample trades are served by another connector of the same kind: none of them may reach a table that names acc-lake
        JsonNode a = ok(call("POST", "/api/v1/bi/mq", reader("rita"), Map.of("mq", 1, "model", "acc-docs@1", "select",
                Map.of("fields", List.of("docs.desk", "docs.trader"), "measures", List.of("Trades")))));       // no date: the newest the lake holds
        Map<String, Integer> byDesk = new TreeMap<>();
        a.path("rows").forEach(r -> byDesk.merge(r.get(0).asText(), r.get(2).asInt(), Integer::sum));
        assertThat(byDesk).as(a.toString()).isEqualTo(Map.of("DESK-A", 8, "DESK-B", 8, "DESK-C", 8));
        a.path("rows").forEach(r -> assertThat(r.get(1).asText()).startsWith("TR-"));
    }

    // ---- BI runs: Prefer: respond-async end to end (ARCHITECTURE.md §28 6.1, 14.1) ------------------------------------------------

    /** A question asked with {@code Prefer}: 200 (inline, today's body), or 202 then the stored result, or 409 DRS-9082 then confirm. */
    ResultActions callPrefer(String path, String who, Object body) throws Exception {
        return mvc.perform(post(java.net.URI.create(path)).header("Authorization", who).header("Prefer", "respond-async, wait=10")
                .contentType(MediaType.APPLICATION_JSON).content(body instanceof String s ? s : json.writeValueAsString(body)));
    }

    JsonNode prefer(String path, String who, Object body) throws Exception {
        var r = callPrefer(path, who, body).andReturn().getResponse();
        if (r.getStatus() == 200) {
            assertThat(r.getHeader("Drishti-Run")).isNotBlank();
            return json.readTree(r.getContentAsString());
        }
        return viaRunFrom(r, who);
    }

    JsonNode viaRunFrom(org.springframework.mock.web.MockHttpServletResponse r, String who) throws Exception {
        String id;
        if (r.getStatus() == 409) {
            JsonNode problem = json.readTree(r.getContentAsString());
            assertThat(problem.toString()).contains("DRS-9082");
            id = problem.path("runId").asText();
            assertThat(problem.path("run").path("id").asText()).isEqualTo(id);
            ok(call("POST", "/api/v1/bi/runs/" + id + "/confirm", who, Map.of("confirmToken", problem.path("confirmToken").asText())));
        } else {
            assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(202);
            id = json.readTree(r.getContentAsString()).path("run").path("id").asText();
        }
        for (int i = 0; i < 200; i++) {
            JsonNode run = ok(call("GET", "/api/v1/bi/runs/" + id, who, null));
            String state = run.path("state").asText();
            if (state.equals("done") || state.equals("reused")) {
                return ok(call("GET", "/api/v1/bi/runs/" + id + "/result", who, null));
            }
            assertThat(state).as(run.toString()).isIn("queued", "running", "storing");
            Thread.sleep(50);
        }
        throw new AssertionError("run " + id + " did not finish");
    }

    /** ARCHITECTURE §28 › BI runs, 14.1: a rerun as of the same resolved date (the default) or the latest held now, and fresh (computed anew, never reused); its owner only. */
    @Test @Order(21)
    void aRerunIsAskedAsOfTheSameDateOrTheLatestAndFreshComputesAnew() throws Exception {
        Map<String, Object> q = Map.of("mq", 1, "model", "acc-trades", "select", Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional")),
                "time", Map.of("as-of", "2026-10-07"));
        String id = ok(call("POST", "/api/v1/bi/runs", reader("rita"), Map.of("source", Map.of("type", "mq", "mq", q), "options", Map.of("wait", 0, "confirm", true))))
                .path("run").path("id").asText();
        for (int i = 0; i < 200 && !ok(call("GET", "/api/v1/bi/runs/" + id, reader("rita"), null)).path("state").asText().equals("done"); i++) {
            Thread.sleep(50);
        }
        JsonNode same = ok(call("POST", "/api/v1/bi/runs/" + id + "/rerun", reader("rita"), Map.of("wait", "PT10S"))).path("run");
        assertThat(same.path("rerunOf").asText()).isEqualTo(id);
        assertThat(same.path("rerunData").asText()).isEqualTo("same");
        assertThat(same.path("fresh").asBoolean()).isFalse();
        assertThat(same.path("asOf").path("to").asText()).as(same.toString()).isEqualTo("2026-10-07");
        JsonNode latest = ok(call("POST", "/api/v1/bi/runs/" + id + "/rerun", reader("rita"), Map.of("wait", "PT10S", "data", "latest", "fresh", true))).path("run");
        assertThat(latest.path("rerunData").asText()).isEqualTo("latest");
        assertThat(latest.path("fresh").asBoolean()).isTrue();
        assertThat(latest.path("state").asText()).isNotEqualTo("reused");
        assertThat(latest.path("asOf").path("to").asText()).as(latest.toString()).isEqualTo(DAY);
        // another reader never reruns it, fresh or not; a bad data is refused
        assertThat(call("POST", "/api/v1/bi/runs/" + id + "/rerun", reader("rob"), Map.of("fresh", true)).andReturn().getResponse().getStatus()).isIn(403, 404);
        call("POST", "/api/v1/bi/runs/" + id + "/rerun", reader("rita"), Map.of("data", "yesterday")).andExpect(status().isBadRequest());
    }

    // ---- the write endpoints of the runs API: each with its effect read back, and a refusal with its DRS code ----

    /** A finished run of an as-of-2026-10-07 model query, asked by {@code who} (waits for it). */
    String doneRun(String who) throws Exception {
        Map<String, Object> q = Map.of("mq", 1, "model", "acc-trades", "select", Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional")),
                "time", Map.of("as-of", "2026-10-07"));
        String id = ok(call("POST", "/api/v1/bi/runs", reader(who), Map.of("source", Map.of("type", "mq", "mq", q), "options", Map.of("wait", 0, "confirm", true))))
                .path("run").path("id").asText();
        for (int i = 0; i < 200 && !ok(call("GET", "/api/v1/bi/runs/" + id, reader(who), null)).path("state").asText().equals("done"); i++) {
            Thread.sleep(50);
        }
        assertThat(ok(call("GET", "/api/v1/bi/runs/" + id, reader(who), null)).path("state").asText()).isEqualTo("done");
        return id;
    }

    void problem(ResultActions r, int status, String code) throws Exception {
        var res = r.andReturn().getResponse();
        assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(status);
        assertThat(json.readTree(res.getContentAsString()).path("code").asText()).as(res.getContentAsString()).isEqualTo(code);
    }

    @Test @Order(22)
    void keepSetsHowLongAResultStaysAndOnlyItsOwnerMayAskIt() throws Exception {
        String id = doneRun("rita");
        JsonNode kept = ok(call("POST", "/api/v1/bi/runs/" + id + "/keep", reader("rita"), Map.of("days", 3)));
        java.time.Instant after = java.time.Instant.parse(kept.path("expiresAt").asText());
        assertThat(java.time.Duration.between(java.time.Instant.now(), after).toDays()).isBetween(2L, 3L);
        assertThat(ok(call("GET", "/api/v1/bi/runs/" + id, reader("rita"), null)).path("expiresAt").asText()).isEqualTo(kept.path("expiresAt").asText());     // stored
        assertThat(ok(call("POST", "/api/v1/bi/runs/" + id + "/keep", reader("rita"), Map.of("days", 3))).path("state").asText()).isEqualTo("done");        // again
        problem(call("POST", "/api/v1/bi/runs/" + id + "/keep", reader("rob"), Map.of("days", 3)), 404, "DRS-9080");
        problem(call("POST", "/api/v1/bi/runs/no-such-run/keep", reader("rita"), Map.of()), 404, "DRS-9080");
    }

    @Test @Order(23)
    void sharingARunGivesTheRecipientItAndUnsharingTakesItBack() throws Exception {
        String id = doneRun("rita");
        problem(call("GET", "/api/v1/bi/runs/" + id, reader("rob"), null), 404, "DRS-9080");            // not shared yet
        JsonNode shared = ok(call("POST", "/api/v1/bi/runs/" + id + "/share", reader("rita"), Map.of("to", List.of("rob"))));
        assertThat(shared.path("shares").size()).isEqualTo(1);
        assertThat(shared.path("shares").get(0).path("recipient").asText()).isEqualTo("rob");
        assertThat(shared.path("shares").get(0).path("mode").asText()).as(shared.toString()).isNotBlank();
        assertThat(ok(call("GET", "/api/v1/bi/runs/" + id, reader("rob"), null)).path("id").asText()).isEqualTo(id);                                   // the effect
        assertThat(ok(call("GET", "/api/v1/bi/runs/" + id + "/result", reader("rob"), null)).path("rows").size()).isPositive();
        assertThat(ok(call("POST", "/api/v1/bi/runs/" + id + "/share", reader("rita"), Map.of("to", "rob"))).path("shares").size()).isEqualTo(1);          // again
        problem(call("POST", "/api/v1/bi/runs/" + id + "/share", reader("rita"), Map.of()), 400, "DRS-5001");
        problem(call("POST", "/api/v1/bi/runs/" + id + "/share", reader("hana"), Map.of("to", "ann")), 404, "DRS-9080");
        call("DELETE", "/api/v1/bi/runs/" + id + "/share/" + "rob", reader("rita"), null).andExpect(status().isNoContent());
        problem(call("GET", "/api/v1/bi/runs/" + id, reader("rob"), null), 404, "DRS-9080");
        problem(call("DELETE", "/api/v1/bi/runs/" + id + "/share/" + "rob", reader("rita"), null), 404, "DRS-9080");
        problem(call("DELETE", "/api/v1/bi/runs/" + id + "/share/" + "rob", reader("rob"), null), 404, "DRS-9080");
    }

    @Test @Order(24)
    void deletingAResultExpiresTheRunAndTheResultIsGone() throws Exception {
        String id = doneRun("rita");
        assertThat(ok(call("GET", "/api/v1/bi/runs/" + id, reader("rita"), null)).path("can").path("open").asBoolean()).isTrue();
        problem(call("DELETE", "/api/v1/bi/runs/" + id + "/result", reader("rob"), null), 404, "DRS-9080");
        call("DELETE", "/api/v1/bi/runs/" + id + "/result", reader("rita"), null).andExpect(status().isNoContent());
        JsonNode run = ok(call("GET", "/api/v1/bi/runs/" + id, reader("rita"), null));
        assertThat(run.path("state").asText()).isEqualTo("expired");
        assertThat(run.path("can").path("open").asBoolean()).isFalse();
        var gone = call("GET", "/api/v1/bi/runs/" + id + "/result", reader("rita"), null).andReturn().getResponse();
        assertThat(json.readTree(gone.getContentAsString()).path("code").asText()).as(gone.getContentAsString()).isEqualTo("DRS-9084");
        call("DELETE", "/api/v1/bi/runs/" + id + "/result", reader("rita"), null).andExpect(status().isNoContent());                   // again: still expired
        assertThat(ok(call("GET", "/api/v1/bi/runs/" + id, reader("rita"), null)).path("state").asText()).isEqualTo("expired");
        problem(call("DELETE", "/api/v1/bi/runs/no-such-run/result", reader("rita"), null), 404, "DRS-9080");
    }

    @Test @Order(25)
    void aRunIsScheduledChangedPausedAndDeleted() throws Exception {
        String id = doneRun("rita");
        JsonNode s = ok(call("POST", "/api/v1/bi/runs/" + id + "/schedule", reader("rita"), Map.of("schedule", "daily 07:30")));
        String sid = s.path("id").asText();
        assertThat(sid).startsWith("rs-");
        assertThat(s.path("schedule").asText()).isEqualTo("daily 07:30");
        assertThat(s.path("enabled").asBoolean()).isTrue();
        assertThat(ok(call("GET", "/api/v1/bi/runs/schedules", reader("rita"), null)).path("schedules").toString()).contains(sid);
        assertThat(ok(call("GET", "/api/v1/bi/runs/schedules", reader("rob"), null)).path("schedules").toString()).doesNotContain(sid);
        JsonNode changed = ok(call("PUT", "/api/v1/bi/runs/schedules/" + sid, reader("rita"), Map.of("schedule", "weekly mon 08:00")));
        assertThat(changed.path("schedule").asText()).isEqualTo("weekly mon 08:00");
        JsonNode paused = ok(call("PUT", "/api/v1/bi/runs/schedules/" + sid, reader("rita"), Map.of("enabled", false)));
        assertThat(paused.path("enabled").asBoolean()).isFalse();
        assertThat(paused.path("schedule").asText()).isEqualTo("weekly mon 08:00");
        assertThat(ok(call("GET", "/api/v1/bi/runs/schedules", reader("rita"), null)).path("schedules").toString()).contains("weekly mon 08:00");
        assertThat(ok(call("PUT", "/api/v1/bi/runs/schedules/" + sid, reader("rita"), Map.of("enabled", false))).path("enabled").asBoolean()).isFalse();   // again
        problem(call("POST", "/api/v1/bi/runs/" + id + "/schedule", reader("rita"), Map.of()), 400, "DRS-5001");
        var odd = call("POST", "/api/v1/bi/runs/" + id + "/schedule", reader("rita"), Map.of("schedule", "whenever it suits")).andReturn().getResponse();
        assertThat(odd.getStatus()).as(odd.getContentAsString()).isBetween(400, 422);
        assertThat(json.readTree(odd.getContentAsString()).path("code").asText()).startsWith("DRS-");
        problem(call("POST", "/api/v1/bi/runs/" + id + "/schedule", reader("rob"), Map.of("schedule", "daily 07:30")), 404, "DRS-9080");
        problem(call("PUT", "/api/v1/bi/runs/schedules/" + sid, reader("rob"), Map.of("enabled", true)), 404, "DRS-9080");
        problem(call("DELETE", "/api/v1/bi/runs/schedules/" + sid, reader("rob"), null), 404, "DRS-9080");
        call("DELETE", "/api/v1/bi/runs/schedules/" + sid, reader("rita"), null).andExpect(status().isNoContent());
        assertThat(ok(call("GET", "/api/v1/bi/runs/schedules", reader("rita"), null)).path("schedules").toString()).doesNotContain(sid);
        problem(call("DELETE", "/api/v1/bi/runs/schedules/" + sid, reader("rita"), null), 404, "DRS-9080");
        problem(call("PUT", "/api/v1/bi/runs/schedules/" + sid, reader("rita"), Map.of("enabled", true)), 404, "DRS-9080");
    }

    @Test @Order(26)
    void cancellingARunAsItsOwnerOrAnAdministratorLeavesItCancelledOrAlreadyDone() throws Exception {
        Map<String, Object> q = Map.of("mq", 1, "model", "acc-trades", "select", Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional")),
                "time", Map.of("as-of", DAY));
        for (boolean admin : new boolean[] {false, true}) {
            String id = ok(call("POST", "/api/v1/bi/runs", reader("rita"), Map.of("source", Map.of("type", "mq", "mq", q), "options", Map.of("wait", 0, "confirm", true, "fresh", true))))
                    .path("run").path("id").asText();
            ResultActions c = admin ? call("POST", "/api/v1/bi/admin/runs/" + id + "/cancel", as("ops", "admin"), null) : call("POST", "/api/v1/bi/runs/" + id + "/cancel", reader("rita"), null);
            c.andExpect(status().isAccepted());
            for (int i = 0; i < 200 && ok(call("GET", "/api/v1/bi/runs/" + id, reader("rita"), null)).path("state").asText().matches("queued|running|storing"); i++) {
                Thread.sleep(50);
            }
            JsonNode last = ok(call("GET", "/api/v1/bi/runs/" + id, reader("rita"), null));
            assertThat(last.path("state").asText()).isIn("cancelled", "done", "reused");        // a run that finished before the cancel stays done
            if (last.path("state").asText().equals("cancelled")) {
                assertThat(last.path("code").asText()).isEqualTo("DRS-9083");
                assertThat(ok(call("POST", "/api/v1/bi/runs/" + id + "/cancel", reader("rita"), null)).path("state").asText()).isEqualTo("cancelled");     // again
            }
        }
        String mine = doneRun("rita");
        problem(call("POST", "/api/v1/bi/runs/" + mine + "/cancel", reader("rob"), null), 404, "DRS-9080");
        problem(call("POST", "/api/v1/bi/runs/no-such-run/cancel", reader("rita"), null), 404, "DRS-9080");
        problem(call("POST", "/api/v1/bi/admin/runs/" + mine + "/cancel", reader("rob"), null), 403, "DRS-9002");
        problem(call("POST", "/api/v1/bi/admin/runs/no-such-run/cancel", as("ops", "admin"), null), 404, "DRS-9080");
        assertThat(ok(call("POST", "/api/v1/bi/runs/" + mine + "/cancel", reader("rita"), null)).path("state").asText()).isEqualTo("done");        // a finished run is returned as it is
    }
}

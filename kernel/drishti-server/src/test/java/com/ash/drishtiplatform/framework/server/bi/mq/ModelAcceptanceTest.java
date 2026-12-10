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
package com.ash.drishtiplatform.framework.server.bi.mq;

import com.ash.drishtiplatform.framework.server.analytics.host.mq.StandingQueries;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
        "drishti.bi.dir=${drishti.test.dir}/mq-accept-folder", "drishti.tables.root=${drishti.test.dir}/mq-accept-folder/tables", "drishti.bi.folder-refresh=1s", "drishti.bi.query.store-dir=${drishti.test.dir}/mq-accept-store/${random.uuid}",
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
            com.ash.drishtiplatform.framework.server.bi.TablesFolder.place(folder, "ModelAcceptanceTest");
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

    @Test @Order(1)
    void aReportAnAlertAndAnAnalyseSliceAskTheSameModelAndGetTheSameMaskedAnswersPerReader() throws Exception {
        Map<String, Map<String, List<Object>>> seen = new TreeMap<>();
        for (String who : List.of("rita", "hana", "ann")) {
            // the report visual: its model query is the one the other two send
            JsonNode visual = reportVisual(who, "by-desk");
            assertThat(visual.path("mq").path("model").asText()).as("the visual ran as a model query").isEqualTo(MODEL);
            assertThat(visual.path("mq").path("select").path("measures").toString()).contains("Notional").contains("MTM");
            Map<String, List<Object>> fromReport = byDesk(visual);

            // Analyse: the 2.1 extract path answers 410 with the model query it is now, which answers as the report; and the slice as a model query of its own
            var gone = call("POST", "/api/v1/bi/datasets/" + DS + "/query", reader(who),
                    "{\"fields\":[\"trades.desk\"],\"measures\":[\"Notional\",\"MTM\"],\"dates\":{\"from\":\"" + DAY + "\"}}").andExpect(status().isGone()).andReturn().getResponse();
            JsonNode extract = ok(call("POST", "/api/v1/bi/mq", reader(who), json.readTree(gone.getContentAsString()).path("mq").toString()));
            JsonNode slice = ok(call("POST", "/api/v1/bi/mq", reader(who), Map.of("mq", 1, "model", "acc-trades", "select",
                    Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional", "MTM")), "time", Map.of("as-of", DAY))));
            assertThat(byDesk(extract)).as(who + ": extract = report").isEqualTo(fromReport);
            assertThat(byDesk(slice)).as(who + ": slice = report").isEqualTo(fromReport);
            assertThat(slice.path("columns").get(2).path("masked").asBoolean()).isEqualTo("ann".equals(who));

            // the alert: on the visual and on the model, the same number
            double total = fromReport.values().stream().mapToDouble(v -> (Double) v.get(0)).sum();
            JsonNode onVisual = alertPreview(who, "{\"type\":\"visual\",\"report\":\"" + REPORT + "\",\"visual\":\"total\",\"state\":{\"dates\":{\"from\":\"" + DAY + "\",\"to\":\"" + DAY + "\"}}}");
            JsonNode onModel = alertPreview(who, "{\"type\":\"model\",\"model\":\"acc-trades\",\"query\":{\"select\":{\"measures\":[\"Notional\"]},\"time\":{\"as-of\":\"" + DAY + "\"}}}");
            assertThat(onVisual.path("status").asText()).isEqualTo("ok");
            assertThat(onModel.path("status").asText()).isEqualTo("ok");
            assertThat(onVisual.path("value").asDouble()).isEqualTo(total);
            assertThat(onModel.path("value").asDouble()).isEqualTo(total);
            // the masked measure: masked in all three for ann, a number equal in all three for the others
            JsonNode mtmVisual = alertPreview(who, "{\"type\":\"visual\",\"report\":\"" + REPORT + "\",\"visual\":\"mtm\",\"state\":{\"dates\":{\"from\":\"" + DAY + "\",\"to\":\"" + DAY + "\"}}}");
            JsonNode mtmModel = alertPreview(who, "{\"type\":\"model\",\"model\":\"acc-trades\",\"query\":{\"select\":{\"measures\":[\"MTM\"]},\"time\":{\"as-of\":\"" + DAY + "\"}}}");
            if ("ann".equals(who)) {
                assertThat(mtmVisual.path("status").asText()).isEqualTo("masked");
                assertThat(mtmModel.path("status").asText()).isEqualTo("masked");
                assertThat(fromReport.values()).allMatch(v -> v.get(1) == null);
            } else {
                double mtm = fromReport.values().stream().mapToDouble(v -> (Double) v.get(1)).sum();
                assertThat(mtmVisual.path("value").asDouble()).isEqualTo(mtm);
                assertThat(mtmModel.path("value").asDouble()).isEqualTo(mtm);
            }
            seen.put(who, fromReport);
        }
        // and the readers differ as their rules say: hana sees DESK-A only, ann sees rita's notional without the MTM
        assertThat(seen.get("hana").keySet()).containsExactly("DESK-A");
        assertThat(seen.get("hana").get("DESK-A")).isEqualTo(seen.get("rita").get("DESK-A"));
        assertThat(seen.get("rita").keySet()).containsExactly("DESK-A", "DESK-B", "DESK-C");
        assertThat(seen.get("ann").keySet()).isEqualTo(seen.get("rita").keySet());
        seen.get("rita").forEach((desk, v) -> assertThat(seen.get("ann").get(desk).get(0)).isEqualTo(v.get(0)));
    }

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

    // ---- a report bound to a model -----------------------------------------------------------------------------------

    @Test @Order(5)
    void aReportOnAModelIsCheckedAskedPublishedAndExportedAndADraftModelIsListedButNotPublishedUnder() throws Exception {
        String yaml = "report: on-model\nmodel: acc-model@1\npages:\n  - id: p\n    visuals:\n"
                + "      - { id: a, type: bar, at: { x: 0, y: 0, w: 6, h: 4 }, wells: { axis: [trades.desk], values: [Notional] } }\n";
        String state = "{\"page\":\"p\",\"visual\":\"a\",\"state\":{\"dates\":{\"from\":\"2026-10-07\",\"to\":\"2026-10-07\"}}}";
        JsonNode checked = ok(call("POST", "/api/v1/bi/reports/validate", reader("wes"), Map.of("yaml", yaml)));
        assertThat(checked.path("valid").asBoolean()).as(checked.path("problems").toString()).isTrue();
        assertThat(checked.path("report").path("model").asText()).isEqualTo("acc-model@1");
        String id = ok(call("POST", "/api/v1/bi/workspaces/me/items", reader("wes"), Map.of("kind", "report", "title", "On a model", "body", yaml))).path("id").asText();
        JsonNode mine = ok(call("POST", "/api/v1/bi/reports/" + id + "/query", reader("wes"), state));
        assertThat(mine.path("rows")).hasSize(3);
        assertThat(mine.path("mq").path("model").asText()).isEqualTo("acc-model@1");
        String shared = ok(call("POST", "/api/v1/bi/workspaces", reader("wes"), Map.of("name", "Model desk", "description", "Reports on models"))).path("id").asText();
        ok(call("PUT", "/api/v1/bi/workspaces/" + shared + "/members/hana", reader("wes"), Map.of("role", "viewer")));
        ok(call("POST", "/api/v1/bi/items/" + id + "/move", reader("wes"), Map.of("workspace", shared)));
        ok(call("POST", "/api/v1/bi/items/" + id + "/publish", reader("wes"), Map.of()));
        // published: a desk-head reads it as herself, and the export is the same model query
        JsonNode hers = ok(call("POST", "/api/v1/bi/reports/" + id + "/query", reader("hana"), state));
        assertThat(hers.path("rows")).hasSize(1);
        assertThat(hers.path("rows").get(0).get(0).asText()).isEqualTo("DESK-A");
        var csv = call("POST", "/api/v1/export/csv", reader("hana"), "{\"type\":\"report\",\"id\":\"" + id + "\"," + state.substring(1)).andReturn().getResponse();
        assertThat(csv.getStatus()).as(csv.getContentAsString()).isEqualTo(200);
        assertThat(csv.getContentAsString()).contains("DESK-A").doesNotContain("DESK-B");
        // a draft model: listed for its owner, readable by them, but a report on it cannot be published
        String model = ok(call("POST", "/api/v1/bi/workspaces/me/items", reader("wes"), Map.of("kind", "model", "title", "Draft model", "body",
                "rachana: 3\nmodel: wes-draft\nversion: 1.0.0\ntables:\n  trades: { table: bi.acc_trade, role: fact }\nmeasures:\n  Notional: { expr: \"sum(trades.notional)\" }\n")))
                .path("id").asText();
        JsonNode listed = ok(call("GET", "/api/v1/bi/models", reader("wes"), null));
        assertThat(listed.path("models").toString()).contains("\"name\":\"wes-draft\"").contains("\"owner\":\"wes\"").contains("\"draft\":true");
        String onDraft = ok(call("POST", "/api/v1/bi/workspaces/me/items", reader("wes"), Map.of("kind", "report", "title", "On a draft", "body",
                yaml.replace("report: on-model", "report: on-draft").replace("acc-model@1", "wes-draft@1")))).path("id").asText();
        assertThat(ok(call("POST", "/api/v1/bi/reports/" + onDraft + "/query", reader("wes"), state)).path("rows")).hasSize(3);
        ok(call("POST", "/api/v1/bi/items/" + onDraft + "/move", reader("wes"), Map.of("workspace", shared)));
        call("POST", "/api/v1/bi/items/" + onDraft + "/publish", reader("wes"), Map.of()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DRS-9030")).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("not published")));
        assertThat(model).isNotBlank();
    }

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

    @Test @Order(7)
    void aModelIsSharedByReferenceListsItsConsumersAndIsNotDeletedWhileTheyReadIt() throws Exception {
        String model = ok(call("POST", "/api/v1/bi/workspaces/me/items", reader("wes"), Map.of("kind", "model", "title", "Shared model", "body",
                "rachana: 3\nmodel: wes-shared\nversion: 1.0.0\ntables:\n  trades: { table: bi.acc_trade, role: fact }\nmeasures:\n  Notional: { expr: \"sum(trades.notional)\" }\n")))
                .path("id").asText();
        String body = "report: r%s\nmodel: wes-shared@1\npages:\n  - id: p\n    visuals:\n      - { id: a, type: card, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }\n";
        String one = ok(call("POST", "/api/v1/bi/workspaces/me/items", reader("wes"), Map.of("kind", "report", "title", "One", "body", body.formatted("1")))).path("id").asText();
        String two = ok(call("POST", "/api/v1/bi/workspaces/me/items", reader("wes"), Map.of("kind", "report", "title", "Two", "body", body.formatted("2")))).path("id").asText();
        JsonNode used = ok(call("GET", "/api/v1/bi/models/" + model + "/consumers", reader("wes"), null));
        assertThat(used.path("consumers").findValuesAsText("id")).containsExactlyInAnyOrder(one, two);
        assertThat(ok(call("GET", "/api/v1/bi/models/wes-shared@1/describe", reader("wes"), null)).path("usedBy")).hasSize(2);
        // deleting a report leaves the model; deleting the model is refused while a report reads it
        call("DELETE", "/api/v1/bi/items/" + one, reader("wes"), null).andExpect(status().isNoContent());
        ok(call("GET", "/api/v1/bi/items/" + model, reader("wes"), null));
        call("DELETE", "/api/v1/bi/items/" + model, reader("wes"), null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DRS-9004"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("1 report")));
        call("DELETE", "/api/v1/bi/items/" + two, reader("wes"), null).andExpect(status().isNoContent());
        call("DELETE", "/api/v1/bi/items/" + model, reader("wes"), null).andExpect(status().isNoContent());
        // the implicit model is one shared model per dataset: every report made from the dataset is its consumer
        String a = ok(call("POST", "/api/v1/bi/workspaces/me/items", reader("wes"), Map.of("kind", "report", "title", "Implicit A",
                "body", body.formatted("3").replace("wes-shared@1", "\"dataset:bi.acc_trade\"")))).path("id").asText();
        JsonNode implicit = ok(call("GET", "/api/v1/bi/models/dataset:bi.acc_trade/consumers", reader("wes"), null));
        assertThat(implicit.path("consumers").findValuesAsText("id")).contains(a);
        assertThat(ok(call("GET", "/api/v1/bi/models/dataset:bi.acc_trade/consumers", reader("rita"), null)).path("hidden").asInt()).as("rita cannot read wes's draft").isPositive();
    }

    @Test @Order(8)
    void usingAModelNeedsReadOnIt() throws Exception {
        ok(call("POST", "/api/v1/bi/workspaces/me/items", reader("wes"), Map.of("kind", "model", "title", "Private model", "body",
                "rachana: 3\nmodel: wes-private\nversion: 1.0.0\ntables:\n  trades: { table: bi.acc_trade, role: fact }\nmeasures:\n  Notional: { expr: \"sum(trades.notional)\" }\n")));
        Map<String, Object> q = Map.of("mq", 1, "model", "wes-private@1", "select", Map.of("measures", List.of("Notional")));
        ok(call("POST", "/api/v1/bi/mq", reader("wes"), q));
        call("POST", "/api/v1/bi/mq", reader("rita"), q).andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("DRS-9151"));
        call("GET", "/api/v1/bi/models/wes-private@1/consumers", reader("rita"), null).andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("DRS-9151"));
    }

    @Test @Order(9)
    void rolesWithoutARuleAreNamedByCheckAndTheirEmptyAnswerSaysWhy() throws Exception {
        String yaml = "rachana: 3\nmodel: wes-rules\nversion: 1.0.0\ntables:\n  trades: { table: bi.acc_trade, role: fact }\nmeasures:\n  Notional: { expr: \"sum(trades.notional)\" }\n"
                + "security:\n  rows:\n    trades:\n      - { role: [bi-risk], where: \"true\" }\n";
        JsonNode check = ok(call("POST", "/api/v1/bi/models/validate", reader("wes"), Map.of("yaml", yaml)));
        JsonNode warn = null;
        for (JsonNode x : check.path("problems")) {
            if ("DRS-9131".equals(x.path("code").asText())) {
                warn = x;
            }
        }
        assertThat(warn).as(check.toString()).isNotNull();
        assertThat(warn.path("level").asText()).isEqualTo("warning");
        assertThat(warn.path("message").asText()).contains("desk-head").contains("report-author").doesNotContain("bi-risk,");
        assertThat(ok(call("GET", "/api/v1/bi/models/roles", reader("wes"), null)).path("roles").findValuesAsText("name")).contains("bi-risk", "desk-head");
        ok(call("POST", "/api/v1/bi/workspaces/me/items", reader("wes"), Map.of("kind", "model", "title", "Rules", "body", yaml)));
        JsonNode mine = ok(call("POST", "/api/v1/bi/mq", reader("wes"), Map.of("mq", 1, "model", "wes-rules@1", "select",
                Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional")))));
        assertThat(mine.path("rows")).isEmpty();
        assertThat(mine.path("meta").path("noAccess").toString()).contains("trades");
        assertThat(mine.path("meta").path("warnings").toString()).contains("you have no access to rows of trades in this model");
    }

    @Test @Order(10)
    void anAlertRefusesAValueMaskedForItsOwnerAndAManyRowVisualWithoutAChoice() throws Exception {
        String cond = ",\"condition\":{\"type\":\"threshold\",\"op\":\"above\",\"value\":0},\"trigger\":{\"mode\":\"schedule\",\"schedule\":\"hourly\"}}";
        call("PUT", "/api/v1/alerts/rules/mtm-watch", reader("ann"), "{\"title\":\"t\",\"source\":{\"type\":\"model\",\"model\":\"acc-trades\",\"query\":{\"select\":"
                + "{\"measures\":[\"MTM\"]}}}" + cond).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("masked for you")));
        String visual = "{\"title\":\"t\",\"source\":{\"type\":\"visual\",\"report\":\"" + REPORT + "\",\"visual\":\"by-desk\"%s}" + cond;
        call("PUT", "/api/v1/alerts/rules/by-desk", reader("rita"), visual.formatted("")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("rows, so say which number to watch")));
        ok(call("PUT", "/api/v1/alerts/rules/by-desk", reader("rita"), visual.formatted(",\"reduce\":\"sum\"")));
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

    @Test @Order(12)
    void aDatasetsAndAModelsTestsGateThePublishAndANewMajorKeepsReadersPinnedToTheOld() throws Exception {
        String ws = ok(call("POST", "/api/v1/bi/workspaces", reader("wes"), Map.of("name", "Semver Desk"))).path("id").asText();
        String ds = ok(call("POST", "/api/v1/bi/workspaces/" + ws + "/items", reader("wes"), Map.of("kind", "table", "title", "SV trades", "body", SV_DATASET))).path("id").asText();
        JsonNode run = ok(call("POST", "/api/v1/bi/items/" + ds + "/tests", reader("wes"), Map.of()));
        Map<String, String> got = new TreeMap<>();
        run.path("results").forEach(x -> got.put(x.path("name").asText(), x.path("status").asText()));
        assertThat(got).as(run.toString()).containsEntry("Rows on the day", "pass").containsEntry("Notional by desk", "pass").containsEntry("Desk is set", "pass")
                .containsEntry("One row per desk", "fail");
        assertThat(run.toString()).contains("the key is not unique: desk = DESK-");
        call("POST", "/api/v1/bi/items/" + ds + "/publish", reader("wes"), Map.of("note", "v1")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DRS-9043"));
        ok(call("PUT", "/api/v1/bi/items/" + ds, reader("wes"), Map.of("body", SV_DATASET.replace("  - { name: One row per desk, unique: [desk] }\n", "")
                .replace("version: 1.0.0", "version: 1.0.1"))));
        ok(call("POST", "/api/v1/bi/items/" + ds + "/publish", reader("wes"), Map.of("note", "v1")));
        // a model's SQL tests gate its publish too
        String failing = SV_MODEL + "tests:\n  - { name: Trades, sql: \"SELECT COUNT(*) AS n FROM trades AS OF DATE '2026-10-08'\", expect: 25 }\n";
        String model = ok(call("POST", "/api/v1/bi/workspaces/" + ws + "/items", reader("wes"), Map.of("kind", "model", "title", "SV model", "body", failing))).path("id").asText();
        call("POST", "/api/v1/bi/items/" + model + "/publish", reader("wes"), Map.of("note", "v1")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DRS-9043"));
        ok(call("PUT", "/api/v1/bi/items/" + model, reader("wes"), Map.of("body", failing.replace("expect: 25", "expect: 24"))));
        ok(call("POST", "/api/v1/bi/items/" + model + "/publish", reader("wes"), Map.of("note", "v1")));
        // narrowing the contract is a breaking change: a minor is refused, a major is published
        String narrow = SV_MODEL + "contract:\n  exposes: listed\n  fields: [trades.desk]\n  measures: [Notional]\n";
        ok(call("PUT", "/api/v1/bi/items/" + model, reader("wes"), Map.of("body", narrow.replace("version: 1.0.0", "version: 1.1.0"))));
        call("POST", "/api/v1/bi/items/" + model + "/publish", reader("wes"), Map.of("note", "narrow")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DRS-9126")).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("no longer exposes the measure 'Trades'")));
        ok(call("PUT", "/api/v1/bi/items/" + model, reader("wes"), Map.of("body", narrow.replace("version: 1.0.0", "version: 2.0.0"))));
        ok(call("POST", "/api/v1/bi/items/" + model + "/publish", reader("wes"), Map.of("note", "v2")));
        // a reader pinned to @1 keeps the latest 1.x (with Trades); @2 and the unpinned name read 2.0.0, whose contract leaves Trades out
        Map<String, Object> trades = Map.of("fields", List.of("trades.desk"), "measures", List.of("Trades"));
        JsonNode one = ok(call("POST", "/api/v1/bi/mq", reader("wes"), Map.of("mq", 1, "model", "sv-model@1", "select", trades, "time", Map.of("as-of", DAY))));
        assertThat(one.path("rows")).hasSize(3);
        assertThat(one.path("model").path("version").asText()).isEqualTo("1.0.0");
        call("POST", "/api/v1/bi/mq", reader("wes"), Map.of("mq", 1, "model", "sv-model@2", "select", trades)).andExpect(status().is4xxClientError());
        JsonNode two = ok(call("POST", "/api/v1/bi/mq", reader("wes"), Map.of("mq", 1, "model", "sv-model", "select", Map.of("measures", List.of("Notional")), "time", Map.of("as-of", DAY))));
        assertThat(two.path("model").path("version").asText()).isEqualTo("2.0.0");
    }

    @Test @Order(13)
    void aModelNameIsHeldOnceInAWorkspaceAndOnceInTheCatalogue() throws Exception {
        String desk = null;
        for (JsonNode w : ok(call("GET", "/api/v1/bi/workspaces", reader("wes"), null))) {
            if ("Semver Desk".equals(w.path("name").asText())) {
                desk = w.path("id").asText();
            }
        }
        assertThat(desk).isNotNull();
        call("POST", "/api/v1/bi/workspaces/" + desk + "/items", reader("wes"), Map.of("kind", "model", "title", "Twin", "body", SV_MODEL))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DRS-9004"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("already has a model named 'sv-model'")));
        String other = ok(call("POST", "/api/v1/bi/workspaces/" + desk + "/items", reader("wes"), Map.of("kind", "model", "title", "Other",
                "body", SV_MODEL.replace("model: sv-model", "model: sv-other")))).path("id").asText();
        call("PUT", "/api/v1/bi/items/" + other, reader("wes"), Map.of("body", SV_MODEL)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DRS-9004"));
        String ws2 = ok(call("POST", "/api/v1/bi/workspaces", reader("wes"), Map.of("name", "Second Desk"))).path("id").asText();
        String twin = ok(call("POST", "/api/v1/bi/workspaces/" + ws2 + "/items", reader("wes"), Map.of("kind", "model", "title", "Twin",
                "body", SV_MODEL.replace("version: 1.0.0", "version: 5.0.0")))).path("id").asText();     // another workspace may draft one of the name
        call("POST", "/api/v1/bi/items/" + twin + "/publish", reader("wes"), Map.of("note", "twin")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DRS-9004")).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("already has a published model named 'sv-model'")));
        call("POST", "/api/v1/bi/items/" + twin + "/move", reader("wes"), Map.of("workspace", desk)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DRS-9004"));
        call("POST", "/api/v1/bi/items/" + other + "/move", reader("wes"), Map.of("workspace", ws2)).andExpect(status().is2xxSuccessful());
    }

    @Test @Order(14)
    void lineageAndImactOfTheModelLayerAreComputedFromTheItemsAsTheyAreNow() throws Exception {
        JsonNode model = ok(call("GET", "/api/v1/bi/items/file:model:acc-model/lineage", reader("wes"), null));
        assertThat(model.path("layer").asBoolean()).isTrue();
        assertThat(model.path("model").path("version").asText()).isEqualTo("1.0.0");
        JsonNode up = model.path("upstream").get(0);
        assertThat(up.path("table").asText()).isEqualTo("trades");
        assertThat(up.path("dataset").asText() + " " + up.path("version").asText()).isEqualTo("bi.acc_trade 1.0.0");
        assertThat(up.path("chain").toString()).contains("acc-lake");
        JsonNode source = up.path("chain").findValue("source");                    // past the connector: what it reads from, masked for a reader
        assertThat(source).as("the connector's source in %s", up.path("chain")).isNotNull();
        assertThat(source.path("connector").asText()).isEqualTo("acc-lake");
        assertThat(source.path("masked").asBoolean()).isTrue();
        assertThat(model.path("downstream").findValuesAsText("id")).contains("file:table:bi.desk_book");     // a dataset on the model's answer reads it
        JsonNode ds = ok(call("GET", "/api/v1/bi/items/file:table:bi.acc_trade/lineage", reader("wes"), null));
        assertThat(ds.path("dataset").path("name").asText()).isEqualTo("bi.acc_trade");
        assertThat(ds.path("downstream").findValuesAsText("id")).contains("file:model:acc-model");
        assertThat(ds.path("downstream").get(0).path("as").asText()).isEqualTo("trades");
        JsonNode impact = ok(call("GET", "/api/v1/bi/items/file:table:bi.acc_trade/impact?remove=notional", reader("wes"), null));
        assertThat(impact.path("layer").asBoolean()).isTrue();
        JsonNode on = impact.path("affected").get(0);
        assertThat(on.path("id").asText()).isEqualTo("file:model:acc-model");
        assertThat(on.path("measures").toString()).contains("Notional");
        assertThat(on.path("consumers").findValuesAsText("target")).contains("trades.notional", "Notional");
        // a notebook bound with dataset: mq:<model>, and a report pinned to the model's earlier major, are consumers too
        String desk = null;
        for (JsonNode w : ok(call("GET", "/api/v1/bi/workspaces", reader("wes"), null))) {
            if ("Semver Desk".equals(w.path("name").asText())) {
                desk = w.path("id").asText();
            }
        }
        ok(call("POST", "/api/v1/bi/workspaces/" + desk + "/items", reader("wes"), Map.of("kind", "notebook", "title", "SV notebook",
                "body", "rachana: 1\nnotebook: sv-notebook\ntitle: SV notebook\ndataset: mq:sv-model@1\nfields: [trades.desk]\ncells: []\n")));
        ok(call("POST", "/api/v1/bi/workspaces/" + desk + "/items", reader("wes"), Map.of("kind", "report", "title", "SV report",
                "body", "rachana: 2\nreport: sv-report\nversion: 1\ntitle: SV report\nmodel: sv-model@1\npages:\n  - id: p\n    title: P\n    visuals:\n"
                        + "      - { id: t, type: card, title: Trades, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Trades] } }\n")));
        String svModel = null;
        for (JsonNode i : ok(call("GET", "/api/v1/bi/workspaces/" + desk + "/items", reader("wes"), null))) {
            if ("model".equals(i.path("kind").asText()) && "SV model".equals(i.path("title").asText())) {
                svModel = i.path("id").asText();
            }
        }
        JsonNode used = ok(call("GET", "/api/v1/bi/models/" + svModel + "/consumers", reader("wes"), null));
        assertThat(used.path("consumers").findValuesAsText("title")).contains("SV notebook", "SV report");
        JsonNode svImpact = ok(call("GET", "/api/v1/bi/items/" + svModel + "/impact?remove=Trades", reader("wes"), null));
        assertThat(svImpact.path("affected").get(0).path("consumers").findValuesAsText("title")).contains("SV report");
    }

    @Test @Order(15)
    void theOwnerOfADraftModelPreviewsItAsARole() throws Exception {
        // wes's draft model of order 5 (in his private workspace, never published)
        Map<String, Object> q = Map.of("select", Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional")), "time", Map.of("as-of", "2026-10-07"));
        JsonNode risk = ok(call("POST", "/api/v1/bi/models/wes-draft@1/preview-as", reader("wes"), Map.of("role", "bi-risk", "query", q)));
        assertThat(risk.path("refused").isMissingNode()).as(risk.toString()).isTrue();
        assertThat(risk.path("rows")).hasSize(3);
        JsonNode head = ok(call("POST", "/api/v1/bi/models/wes-draft@1/preview-as", reader("wes"), Map.of("role", "desk-head", "query", q)));
        assertThat(head.path("rows")).as("a rule on user.desks with no attributes: no rows").isEmpty();
        call("POST", "/api/v1/bi/models/wes-draft@1/preview-as", reader("rita"), Map.of("role", "bi-risk", "query", q)).andExpect(status().isNotFound());
    }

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

    @Test @Order(17)
    void preferRespondAsyncAnswersAsARunAndWithoutItEveryEndpointIsUnchanged() throws Exception {
        Map<String, Object> slice = Map.of("mq", 1, "model", "acc-trades", "select", Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional", "MTM")),
                "time", Map.of("as-of", DAY));
        for (String who : List.of("rita", "ann")) {
            JsonNode sync = ok(call("POST", "/api/v1/bi/mq", reader(who), slice));
            assertThat(byDesk(prefer("/api/v1/bi/mq", reader(who), slice))).as(who + " /bi/mq").isEqualTo(byDesk(sync));
            Map<String, Object> modelBody = Map.of("select", Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional", "MTM")), "time", Map.of("as-of", DAY));
            JsonNode syncModel = ok(call("POST", "/api/v1/bi/models/acc-trades/query", reader(who), modelBody));
            assertThat(byDesk(syncModel)).isEqualTo(byDesk(sync));
            assertThat(byDesk(prefer("/api/v1/bi/models/acc-trades/query", reader(who), modelBody))).as(who + " /models/{id}/query").isEqualTo(byDesk(sync));
            String visual = "{\"page\":\"main\",\"visual\":\"by-desk\",\"state\":{\"dates\":{\"from\":\"" + DAY + "\",\"to\":\"" + DAY + "\"}}}";
            JsonNode syncVisual = reportVisual(who, "by-desk");
            assertThat(byDesk(prefer("/api/v1/bi/reports/" + REPORT + "/query", reader(who), visual))).as(who + " report visual").isEqualTo(byDesk(syncVisual));
            // a slicer's re-ask (interaction, supersedes) twice on the same visual: both answer (the second never trips over the first's finished run)
            String slicer = "{\"page\":\"main\",\"visual\":\"by-desk\",\"interaction\":true,\"supersedes\":\"acc/main/by-desk\",\"state\":{\"dates\":{\"from\":\"" + DAY
                    + "\",\"to\":\"" + DAY + "\"}}}";
            for (int i = 0; i < 2; i++) {
                assertThat(byDesk(prefer("/api/v1/bi/reports/" + REPORT + "/query", reader(who), slicer))).isEqualTo(byDesk(syncVisual));
            }
        }
        String statement = "SELECT trades.desk AS desk, MEASURE('Notional') AS notional FROM trades GROUP BY trades.desk ORDER BY desk AS OF DATE '" + DAY + "'";
        JsonNode syncSql = ok(call("POST", "/api/v1/bi/sql", reader("rita"), Map.of("model", "acc-trades", "sql", statement)));
        JsonNode asyncSql = prefer("/api/v1/bi/sql", reader("rita"), Map.of("model", "acc-trades", "sql", statement));
        assertThat(asyncSql.path("rows").toString()).isEqualTo(syncSql.path("rows").toString());
        // an MQ asking for EXPLAIN answers at once with its SQL, Prefer or not (the explain panel)
        Map<String, Object> explain = Map.of("mq", 1, "model", "acc-trades", "select", Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional")),
                "time", Map.of("as-of", DAY), "options", Map.of("explain", true));
        var ex = callPrefer("/api/v1/bi/mq", reader("rita"), explain).andReturn().getResponse();
        assertThat(ex.getStatus()).as(ex.getContentAsString()).isEqualTo(200);
        assertThat(ex.getHeader("Drishti-Run")).isNull();
        // the run list filters by since and by several states
        JsonNode list = ok(call("GET", "/api/v1/bi/runs?since=7d&state=done,reused,queued", reader("rita"), null));
        assertThat(list.path("runs").isArray()).isTrue();
        call("GET", "/api/v1/bi/runs?since=yesterday", reader("rita"), null).andExpect(status().isBadRequest());
        // the storage line is the caller's own (never the largest users), and "shared with me" lists nothing until runs are shared (BIR-03, BIR-04)
        assertThat(list.path("storage").has("topUsers")).isFalse();
        assertThat(ok(call("GET", "/api/v1/bi/runs?mine=false&shared=true", reader("rita"), null)).path("runs")).isEmpty();
    }

    /** ARCHITECTURE §28 › BI runs, 9.4: a run promoted to a snapshot dataset and a report, read through the model layer; only an author who ran it may promote it. */
    @Test @Order(18)
    void aRunPromotedToASnapshotIsReadThroughItsDraftDatasetAndReport() throws Exception {
        Map<String, Object> q = Map.of("mq", 1, "model", "acc-model@1", "select", Map.of("fields", List.of("trades.desk"), "measures", List.of("Notional")),
                "time", Map.of("as-of", "2026-10-07"));
        JsonNode submitted = ok(call("POST", "/api/v1/bi/runs", reader("wes"), Map.of("source", Map.of("type", "mq", "mq", q), "options", Map.of("wait", 0, "confirm", true))));
        String id = submitted.path("run").path("id").asText();
        JsonNode result = null;
        for (int i = 0; i < 200 && result == null; i++) {
            JsonNode run = ok(call("GET", "/api/v1/bi/runs/" + id, reader("wes"), null));
            if (run.path("state").asText().equals("done")) {
                assertThat(run.path("can").path("promote").asBoolean()).as(run.toString()).isTrue();
                result = ok(call("GET", "/api/v1/bi/runs/" + id + "/result", reader("wes"), null));
            } else {
                Thread.sleep(50);
            }
        }
        assertThat(result).as("the run finished").isNotNull();
        // a reader without bi-author, and anyone but the runner, cannot promote it
        assertThat(call("POST", "/api/v1/bi/runs/" + id + "/promote", reader("rita"), Map.of()).andReturn().getResponse().getStatus()).isIn(403, 404);
        String name = "acc-desk-" + Long.toString(System.nanoTime(), 36);           // the test data folder is kept between builds
        JsonNode promoted = ok(call("POST", "/api/v1/bi/runs/" + id + "/promote", reader("wes"), Map.of("name", name, "to", "report")));
        assertThat(promoted.path("version").asInt()).isEqualTo(1);
        assertThat(promoted.path("yaml").asText()).contains("from: { run: " + name + ", params: { version: 1").contains("computedAs: \"wes\"");
        String report = promoted.path("report").path("item").asText();
        JsonNode drawn = ok(call("POST", "/api/v1/bi/reports/" + report + "/query", reader("wes"), "{\"page\":\"main\",\"visual\":\"rows\"}"));
        Map<String, Double> fromRun = new TreeMap<>();
        result.path("rows").forEach(r -> fromRun.put(r.get(0).asText(), r.get(1).asDouble()));
        Map<String, Double> fromSnapshot = new TreeMap<>();
        drawn.path("rows").forEach(r -> fromSnapshot.put(r.get(0).asText(), r.get(1).asDouble()));
        assertThat(fromSnapshot).as(drawn.toString()).isEqualTo(fromRun).isNotEmpty();
        // the draft dataset is the promoter's: another reader cannot read it
        String dataset = promoted.path("dataset").path("item").asText();
        assertThat(call("GET", "/api/v1/bi/items/" + dataset, reader("rita"), null).andReturn().getResponse().getStatus()).isIn(403, 404);
        // promoted again: the next version of the same draft dataset
        JsonNode again = ok(call("POST", "/api/v1/bi/runs/" + id + "/promote", reader("wes"), Map.of("name", name)));
        assertThat(again.path("version").asInt()).isEqualTo(2);
        assertThat(again.path("dataset").path("item").asText()).isEqualTo(dataset);
        assertThat(ok(call("GET", "/api/v1/bi/runs/" + id, reader("wes"), null)).path("promotedTo").asText()).isEqualTo(name + "@2");
    }
    /**
     * BIR-06: a report visual is planned under {@code Prefer} as a model query is (ARCHITECTURE §28 › BI runs, 5, 6): sized as ad-hoc heavy above the confirm threshold it
     * answers {@code 409 DRS-9082} with the estimate and a token, and confirmed it draws what the synchronous call draws; as an interaction it answers
     * {@code 409 DRS-9089} and nothing runs; without {@code Prefer} it answers {@code 200} as before. Settings tightened so this lake's day is "heavy".
     */
    @Test @Order(19)
    void aHeavyReportVisualAsksToConfirmAndASlicerOnItNeedsARun() throws Exception {
        String visual = "{\"page\":\"main\",\"visual\":\"by-desk\",\"state\":{\"dates\":{\"from\":\"" + DAY + "\",\"to\":\"" + DAY + "\"}}}";
        JsonNode sync = reportVisual("rita", "by-desk");                         // its layers are built: the planner knows its size
        com.ash.drishtiplatform.framework.server.analytics.host.runs.RunPlanner before = runService.planner();
        var tight = new com.ash.drishtiplatform.framework.server.analytics.host.runs.PlannerSettings(10, 0, 2, 0, 0, true, 5_000_000_000L, 0.5, 2.0, 20, 50_000_000, 300_000, 2_000, 0.05, 32);
        runService.planner(new com.ash.drishtiplatform.framework.server.analytics.host.runs.RunPlanner(tight, new com.ash.drishtiplatform.framework.server.analytics.host.runs.RunRates(tight)));
        try {
            var first = callPrefer("/api/v1/bi/reports/" + REPORT + "/query", reader("rita"), visual).andReturn().getResponse();
            assertThat(first.getStatus()).as(first.getContentAsString()).isEqualTo(409);
            JsonNode problem = json.readTree(first.getContentAsString());
            assertThat(problem.toString()).contains("DRS-9082");
            assertThat(problem.path("estimate").path("basis").asText()).isNotEqualTo("unknown");
            // BIR-09: what it reads, in words, from its footprint
            assertThat(problem.path("run").path("data").path("tables").size()).as(problem.toString()).isPositive();
            assertThat(problem.path("run").path("data").path("words").asText()).contains("trades");
            assertThat(problem.path("run").path("estimate").has("data")).isFalse();
            // BIR-10: titled with the visual's title, its source with the report's
            assertThat(problem.path("run").path("title").asText()).isEqualTo("By desk");
            assertThat(problem.path("run").path("source").path("title").asText()).isEqualTo("Acceptance report");
            assertThat(problem.path("run").path("estimate").has("sourceTitle")).isFalse();
            JsonNode listed = ok(call("GET", "/api/v1/bi/runs/" + problem.path("runId").asText(), reader("rita"), null));
            assertThat(listed.path("source").path("title").asText()).isEqualTo("Acceptance report");
            assertThat(byDesk(viaRunFrom(first, reader("rita")))).isEqualTo(byDesk(sync));
            // a slicer on it: needs a background run, refused at once
            String slicer = visual.replace("{\"page\"", "{\"interaction\":true,\"page\"");
            var sel = callPrefer("/api/v1/bi/reports/" + REPORT + "/query", reader("rita"), slicer).andReturn().getResponse();
            assertThat(sel.getStatus()).as(sel.getContentAsString()).isEqualTo(409);
            assertThat(sel.getContentAsString()).contains("DRS-9089");
            // without Prefer: unchanged
            assertThat(byDesk(reportVisual("rita", "by-desk"))).isEqualTo(byDesk(sync));
        } finally {
            runService.planner(before);
        }
    }

    @Autowired com.ash.drishtiplatform.framework.server.bi.report.BiReportService reportService;

    /**
     * ARCHITECTURE §28 › BI runs, 18.2b: the access profile a report visual's answer is shared under, on the real model: rob has rita's role, so her profile; ann (MTM
     * masked) and hana (her desk only) each have their own; a state naming the viewer has none (the answer stays personal). The reuse itself is
     * {@code RunSourcesReportTest} (this lake's connector gives no data version, so nothing over it is ever reused).
     */
    @Test @Order(20)
    void aReportVisualsAccessProfileIsTheSameForTheSameRolesMasksAndRowRulesOnly() throws Exception {
        JsonNode state = json.readTree("{\"dates\":{\"from\":\"" + DAY + "\",\"to\":\"" + DAY + "\"}}");
        Map<String, String> profile = new TreeMap<>();
        for (String[] who : new String[][] {{"rita", "bi-risk"}, {"rob", "bi-risk"}, {"ann", "bi-analyst"}, {"hana", "desk-head"}}) {
            var shared = reportService.accessProfile(new com.ash.drishtiplatform.api.kernel.security.Principal(who[0], List.of(who[1])), REPORT, "main", "by-desk", state);
            assertThat(shared).as(who[0]).isPresent();
            profile.put(who[0], shared.get().signature());
        }
        assertThat(profile.get("rob")).isEqualTo(profile.get("rita"));
        assertThat(profile.get("ann")).isNotEqualTo(profile.get("rita"));
        assertThat(profile.get("hana")).isNotEqualTo(profile.get("rita")).isNotEqualTo(profile.get("ann"));
        JsonNode mine = json.readTree("{\"dates\":{\"from\":\"" + DAY + "\",\"to\":\"" + DAY + "\"},\"selections\":[{\"visual\":\"total\",\"field\":\"trades.desk\",\"values\":[\"@me\"]}]}");
        assertThat(reportService.accessProfile(new com.ash.drishtiplatform.api.kernel.security.Principal("rita", List.of("bi-risk")), REPORT, "main", "by-desk", mine)).isEmpty();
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

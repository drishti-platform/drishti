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
package com.ash.drishtiplatform.framework.server.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.identity.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;

/**
 * Every way a record leaves the server for a person, over HTTP (KERNEL_AND_MODULES.md section 19.10), as one table of requests. Each is asked
 * by a person who may see everything (the control: the answer tells the record, so the request proves something), by one whose row rule hides
 * the record, by one whose field mask hides the value and by one whose role does not open the kind. A request that names the hidden record is
 * answered as one that names a record that does not exist; one that lists records does not hold it; nobody reads the value hidden from them.
 */
@Tag("kernel")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DirtiesContext    // a node of a cluster with a data folder of its own: it stops after the class, and no later test finds its gossip or its peers.json
@Tag("kernel")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.rachana.hot-reload=false", "drishti.packs.enabled=workplan", "drishti.calc.enabled=true",
        "drishti.genui.enabled=true", "drishti.ai.enabled=true", "drishti.collab.snapshots.enabled=true", "drishti.collab.limits.comments-per-minute=1000",
        "drishti.collab.limits.shares-per-minute=1000", "drishti.net.dir=${drishti.test.dir}/record-exits/net", "drishti.data.dir=${drishti.test.dir}/record-exits/data",
        "DRISHTI_NET_SECRET=a-test-cluster-key-of-at-least-32-bytes",
        "drishti.live-sets.dir=${user.dir}/src/test/resources/workplan/blotters-kept",
        "drishti.edit.file=${drishti.test.dir}/record-exits/edit.yaml", "DRISHTI_EDIT_ENABLED=true",
        "drishti.items.dir=${drishti.test.dir}/record-exits", "drishti.tables.root=${drishti.test.dir}/record-exits/tables",
        "drishti.reports.folder=${drishti.test.dir}/exits-${random.uuid}/reports",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/exits-${random.uuid}/identity.db",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.security.redact[0]=ESTIMATE",
        "drishti.security.roles.everything.kinds[0]=*", "drishti.security.roles.everything.raw=true",
        "drishti.security.roles.acme-only.kinds[0]=*", "drishti.security.roles.acme-only.raw=true",
        "drishti.security.roles.acme-only.rows.task=VENDOR = 'VND-ACME'", "drishti.security.roles.acme-only.rows.vendor=VENDOR_ID = 'VND-BRIGHT'",
        "drishti.security.roles.acme-only.rows.task-cost=VENDOR = 'VND-ACME'",
        "drishti.security.roles.tasks-ruled.kinds[0]=*", "drishti.security.roles.tasks-ruled.raw=true",
        "drishti.security.roles.tasks-ruled.rows.task=VENDOR = 'VND-ACME'", "drishti.security.roles.tasks-ruled.rows.task-cost=VENDOR = 'VND-ACME'",
        "drishti.security.roles.no-estimate.kinds[0]=*", "drishti.security.roles.no-estimate.raw=false",
        "drishti.security.roles.vendors-only.kinds[0]=vendor", "drishti.security.roles.vendors-only.raw=true",
        "drishti.security.roles.worker.kinds[0]=team", "drishti.security.roles.worker.raw=false", "drishti.security.roles.worker.collaborate=true",
        "drishti.security.roles.worker.author=true", "drishti.security.roles.worker.edit=true", "drishti.security.roles.worker.approve=true",
        "drishti.security.roles.worker.calc=true", "drishti.security.roles.worker.bi[0]=*", "drishti.security.roles.worker.bi[1]=bi-author"})
class RecordExitsTest {

    /** The task the rule hides. Its estimate, 12,500, is in no other record of its kind. */
    private static final String HIDDEN = "TSK-1002";
    /** A task the rule shows. Its estimate, 18,000, is the masked value. */
    private static final String SHOWN = "TSK-1005";
    /** Who may see and do everything: makes the change, the share and the comment others then meet. */
    private static final String MAKER = "maker";
    /** The person themself while their role still let them see everything. */
    private static final String EARLIER = "{self}";
    private static final String ADMIN = "admin";
    /** No such task. */
    private static final String MISSING = "TSK-9999";
    private static final Pattern HIDDEN_VALUE = number("12,?500|1\\.25E4");
    /** The totals under a panel's rows: the steps of the shown task add up to its estimate, and no mask covers a step's amount. */
    private static final Pattern TOTALS = Pattern.compile("\"total\":\\{[^\\]]*\\]");
    /** The same, for a way whose answer repeats the ids the person gave it. */
    private static final Pattern ONLY_THE_VALUE = number("12,?500|1\\.25E4");
    private static final Pattern MASKED_VALUE = number("18,?000|1\\.8E4");
    /** What only the record of vendor VND-ACME says, the vendor the second rule hides (the tasks of it are shown). */
    private static final Pattern HIDDEN_VENDOR = Pattern.compile("Hardware");

    /** Every one of the kind's twelve tasks was counted. */
    private static final Pattern ALL_ROWS = Pattern.compile("\"rows\":12\\b");
    private static final Pattern TASK_EXAMPLE = Pattern.compile("\"example\":\"TSK-1001\"");
    private static final Pattern VENDOR_EXAMPLE = Pattern.compile("\"example\":\"VND-ACME\"");

    private static final String TABLE = """
            rachana: 3
            table: bi.exits_tasks
            version: 1.0.0
            title: Tasks
            from: { kind: task }
            columns:
              task:     { path: "$.TASK_ID", type: string }
              estimate: { path: "$.ESTIMATE", type: decimal }
            rules:
              - { role: everything, where: "true" }
              - { role: acme-only, where: "true" }
              - { role: no-estimate, where: "true" }
              - { role: vendors-only, where: "true" }
            """;

    static {
        try {
            Path folder = com.ash.drishtiplatform.framework.server.TestRun.root().resolve("record-exits/tables/bi");
            Files.createDirectories(folder);
            Files.writeString(folder.resolve("exits_tasks.table.yaml"), TABLE);
            // a node of a cluster, alone in it: what is for the nodes only is there, and refused to a person
            com.ash.drishtiplatform.framework.server.net.NetNodes.folder(com.ash.drishtiplatform.framework.server.TestRun.root().resolve("record-exits/net"),
                    com.ash.drishtiplatform.framework.server.net.NetNodes.PORTS[0], List.of(), List.of(), List.of());
            Files.writeString(folder.resolve("../../net/node.yaml"), "node-id: n-exits\n", java.nio.file.StandardOpenOption.APPEND);
            Files.writeString(folder.resolve("../../edit.yaml"), Files.readString(Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.repo(), "config/edit/edit.yaml")).replaceAll("(?m)^  primary: \"\"", "  primary: n-exits"));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private static Pattern number(String n) {
        return Pattern.compile("(?<![0-9.]|[0-9],)(?:" + n + ")(\\.0+)?(?![0-9])");
    }

    @LocalServerPort int port;
    @Autowired TokenVerifier tokens;
    @Autowired UserService users;
    @Autowired org.springframework.context.ApplicationContext context;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** One request: {@code {id}} is the record asked for; {@code {user}} the person asked about; {@code {last:field}} a field of the answer before it. */
    record Ask(String method, String path, Object body, String by) {

        /** The same request made by another person ({@link #MAKER}): its answer is not something the person asked about learns. */
        Ask by(String other) {
            return new Ask(method, path, body, other);
        }
    }

    /**
     * One way out: the requests in order (the answers together are what the person learns). {@code lists}: it names no record, so the hidden
     * record's id is a secret of its answer too. {@code secret}: what the rule hides.
     */
    record Way(String name, boolean lists, Pattern secret, List<Ask> asks, Proof proof, String ruled) {

        Way(String name, boolean lists, Pattern secret, List<Ask> asks) {
            this(name, lists, secret, asks, Proof.HIDES, "acme-only");
        }

        Way as(Proof p) {
            return new Way(name, lists, secret, asks, p, ruled);
        }

        /** Asked by the person of another role with a row rule. */
        Way of(String role) {
            return new Way(name, lists, secret, asks, proof, role);
        }
    }

    /** What the test shows of a way. */
    enum Proof {
        /** The person who may see everything learns the record, the person with the row rule does not. */
        HIDES,
        /** This server has nothing to answer with (no AI model, no Flight endpoint, no column source): the person with the row rule is refused in words before that matters. */
        REFUSES,
        /** The answer tells the record to nobody. */
        TELLS_NOBODY,
        /** Not decided by the kind's row rule: KERNEL_AND_MODULES.md section 19.10 says so, and that it is still true is what is tested. */
        DOCUMENTED
    }

    private static Ask get(String path) {
        return new Ask("GET", path, null, null);
    }

    private static Ask post(String path, Object body) {
        return new Ask("POST", path, body, null);
    }

    private static Ask put(String path, Object body) {
        return new Ask("PUT", path, body, null);
    }

    private static Ask patch(String path, Object body) {
        return new Ask("PATCH", path, body, null);
    }

    /** The person's roles as the user list holds them, for what is checked or run without a request of theirs. */
    private static Ask roles(String... roles) {
        return new Ask("ROLES", "", List.of(roles), EARLIER);
    }

    /** A way that names the record. */
    private static Way of(String name, Ask... asks) {
        return new Way(name, false, HIDDEN_VALUE, List.of(asks));
    }

    /** A way that lists records. */
    private static Way list(String name, Ask... asks) {
        return new Way(name, true, HIDDEN_VALUE, List.of(asks));
    }

    /** A way to a record linked from one the person may see: the vendor of task {@link #SHOWN}. */
    private static Way linked(String name, Ask... asks) {
        return new Way(name, true, HIDDEN_VENDOR, List.of(asks));
    }

    private static Map<String, Object> view(String... rows) {
        return Map.of("source", "task", "rows", List.of(rows), "values", List.of(Map.of("measure", "sum(ESTIMATE)", "as", "M")));
    }

    private static String sutra(String panels) {
        return "rachana: 1\nsutra: probe\nversion: 1\nmatch: { kind: task }\ntitle: { pill: Task, id: $.TASK_ID }\nstrip:\n  - { label: E, bind: $.ESTIMATE }\npanels:\n"
                + panels;
    }

    private static final String NO_PANEL = sutra("  - { id: a, kind: kv, title: A, columns: [ { label: E, bind: $.ESTIMATE } ] }\n");
    private static final String VENDOR_BY_LINK = sutra("  - { id: a, kind: kv, title: A, source: \"link($.VENDOR, 'vendor')\", columns: [ { label: S, bind: $.SECTOR } ] }\n");
    private static final String VENDOR_BY_ID = sutra("  - { id: a, kind: kv, title: A, source: { pack: workplan, kind: vendor, id: $.VENDOR }, columns: [ { label: S, bind: $src.SECTOR } ] }\n");
    private static final String TASKS_WHERE = sutra("  - { id: a, kind: table, title: A, source: { pack: workplan, kind: task, where: \"@.QUANTITY > 0\", limit: 100 }, rows: $src, "
            + "columns: [ { label: T, bind: \"@.TASK_ID\" }, { label: E, bind: \"@.ESTIMATE\" } ] }\n");

    private static Ask studio(String yaml, String id) {
        return post("/api/v1/studio/preview", Map.of("kind", "task", "id", id, "yaml", yaml));
    }

    private static Map<String, Object> alert(String field) {
        return Map.of("title", "t", "severity", "warn", "source", Map.of("type", "field", "kind", "task", "id", "{id}", "field", field),
                "condition", Map.of("type", "threshold", "op", "above", "value", 1), "trigger", Map.of("mode", "after-load", "kind", "task"));
    }

    private static Map<String, Object> alertOn(String id) {
        return Map.of("title", "t", "severity", "warn", "source", Map.of("type", "field", "kind", "task", "id", id, "field", "ESTIMATE"),
                "condition", Map.of("type", "threshold", "op", "above", "value", 1), "trigger", Map.of("mode", "after-load", "kind", "task"));
    }

    private static Map<String, Object> change() {
        return Map.of("kind", "task", "entity", "{id}", "reason", "r", "items", List.of(Map.of("field", "CURRENCY", "from", "USD", "to", "EUR")));
    }

    static List<Way> ways() {
        String view = "/api/v1/views/task/{id}";
        List<Way> w = new ArrayList<>();
        // one record, by its id
        w.add(of("FORM", get(view)));
        w.add(of("FORM of an earlier date", get(view + "?date=2026-09-29")));
        w.add(of("explain a view", get(view + "/explain")));
        w.add(of("a page's event", post(view + "/events", Map.of("panel", "none", "event", "open", "row", 0))));
        w.add(of("a page's children", get(view + "/panels/none/children")));
        w.add(of("a page's form", post(view + "/panels/none/form", Map.of("trigger", "submit", "values", Map.of()))));
        w.add(of("live page", get(view + "/stream")));
        w.add(of("raw", get("/api/v1/entities/task/{id}/raw")));
        w.add(of("raw by ?id=", get("/api/v1/entities/task/~/raw?id={id}")));
        w.add(of("raw of an earlier date", get("/api/v1/entities/task/{id}/raw?date=2026-09-29")));
        w.add(of("history", get("/api/v1/history/task/{id}?fields=ESTIMATE&days=3")));
        w.add(of("history series", get("/api/v1/history/task/{id}/series?path=ESTIMATE&days=3")));
        w.add(of("history diff", get("/api/v1/history/task/{id}/diff")));
        w.add(of("impact", get("/api/v1/impact/task/{id}")));
        w.add(of("Studio preview", studio(NO_PANEL, "{id}")));
        w.add(of("inferred Sutra", get("/api/v1/studio/inferred/task/{id}")));
        w.add(of("command", post("/api/v1/command", Map.of("text", "TSK {id}"))));
        w.add(of("command, an id alone", post("/api/v1/command", Map.of("text", "{id}"))).as(Proof.TELLS_NOBODY));
        w.add(of("suggest by id", get("/api/v1/command/suggest?q=TSK%20{id}")));
        w.add(of("phrase", get("/api/v1/phrase?text=task%20{id}")));
        w.add(of("phrase, an id alone", get("/api/v1/phrase?text={id}")).as(Proof.TELLS_NOBODY));
        w.add(of("search by id", get("/api/v1/search?q=TSK%20{id}")));
        w.add(of("form lookup by text", get("/api/v1/forms/lookup?kind=task&q={id}&label=ESTIMATE")));
        w.add(of("export a view as CSV", post("/api/v1/export/csv", Map.of("type", "view", "id", "task/{id}"))));
        w.add(of("export a view as Excel", post("/api/v1/export/xlsx", Map.of("type", "view", "id", "task/{id}"))));
        w.add(of("Data count by id", get("/api/v1/data/task/count?columns=TASK_ID,ESTIMATE&where=TASK_ID%20%3D%20{id}")));
        w.add(of("a Design's samples", post("/api/v1/builder/designs", Map.of("name", "d-{id}", "sutra", NO_PANEL)),
                post("/api/v1/builder/designs/{last:id}/samples", Map.of("refs", Map.of("kind", "task", "ids", List.of("{id}")))),
                get("/api/v1/builder/designs/{first:id}/preview?sample=task%20{id}"), post("/api/v1/builder/designs/{first:id}/shape", Map.of())));
        // what a person does to a record, and what that tells
        w.add(of("a comment", post("/api/v1/threads/task/{id}", Map.of("anchor", "field", "path", "$.ESTIMATE", "body", "see {{$.ESTIMATE}}")),
                get("/api/v1/threads/task/{id}"), get("/api/v1/threads/task/{id}/counts")));
        w.add(of("a share", post("/api/v1/shares", Map.of("kind", "task", "id", "{id}", "note", "look", "to", Map.of("users", List.of("u-reader"))))));
        w.add(of("an alert on a field", put("/api/v1/alerts/rules/a-{id}", alert("ESTIMATE")), post("/api/v1/alerts/rules/preview", alert("ESTIMATE")),
                post("/api/v1/alerts/rules/a-{id}/check", null), get("/api/v1/alerts")));
        w.add(of("a monitor", put("/api/v1/me/monitors/m-{id}", Map.of("entities", List.of(Map.of("kind", "task", "id", "{id}")))),
                get("/api/v1/me/monitors/m-{id}"), get("/api/v1/me/monitors/m-{id}/stream")));
        w.add(of("a subscription to a view", put("/api/v1/me/subscriptions/s-{id}", Map.of("target", Map.of("type", "view", "id", "task/{id}"), "schedule", "daily 07:00",
                "format", "html", "recipients", List.of("{user}"))), post("/api/v1/me/subscriptions/s-{id}/run", null)));
        w.add(of("a change's preview", post("/api/v1/changes/preview", change())));
        w.add(of("a change", post("/api/v1/changes", change())));
        w.add(of("a record's changes", get("/api/v1/entities/task/{id}/history")));
        // what another person made of the record
        w.add(list("comments of others", post("/api/v1/threads/task/{id}", Map.of("anchor", "field", "path", "$.ESTIMATE", "body", "see {{$.ESTIMATE}}")).by(MAKER),
                get("/api/v1/threads/task/{id}"), get("/api/v1/me/inbox")));
        w.add(list("a received share", post("/api/v1/shares", Map.of("kind", "task", "id", "{id}", "note", "look", "to", Map.of("users", List.of("{user}")))).by(MAKER),
                get("/api/v1/shares/{first:id}"), get("/api/v1/me/shares"), get("/api/v1/me/inbox")));
        w.add(list("a change to approve", post("/api/v1/changes", change()).by(MAKER), get("/api/v1/changes/{first:id}"), get("/api/v1/approvals/change/{first:id}")));
        w.add(list("changes to approve", post("/api/v1/changes", change()).by(MAKER), get("/api/v1/approvals"), get("/api/v1/approvals/count"), get("/api/v1/changes")));
        w.add(list("approving a change", post("/api/v1/changes", change()).by(MAKER), post("/api/v1/approvals/change/{first:id}/approve", Map.of("note", "ok"))));
        // several records
        w.add(list("search", get("/api/v1/search?q=TSK%20where%20ESTIMATE%20%3E%200")));
        w.add(list("search as CSV", get("/api/v1/search/csv?q=TSK%20where%20ESTIMATE%20%3E%200")));
        w.add(list("search as JSON Lines", get("/api/v1/search/jsonl?q=TSK%20where%20ESTIMATE%20%3E%200")));
        w.add(list("search of two dates", get("/api/v1/search/compare?q=TSK%20where%20ESTIMATE%20%3E%200&from=2026-12-17")));
        w.add(list("calculator columns", get("/api/v1/search/columns/TSK?paths=ESTIMATE")).as(Proof.REFUSES));
        w.add(list("suggest", get("/api/v1/command/suggest?q=TSK%20")));
        w.add(list("suggest by text", get("/api/v1/command/suggest?q=BRIGHT")));
        w.add(list("form lookup", get("/api/v1/forms/lookup?kind=task&q=TSK&label=ESTIMATE")));
        w.add(list("form lookup of an unlisted field", get("/api/v1/forms/lookup?kind=task&q=1&label=ESTIMATE")));
        w.add(list("Data rows", get("/api/v1/data/task/rows?columns=TASK_ID,ESTIMATE")));
        w.add(list("live table, its rows", get("/api/v1/rdp/tables/task/rows?limit=100")));
        w.add(list("live table, a query", post("/api/v1/rdp/tables/task/query", Map.of("limit", 100))));
        w.add(list("live kind", get("/api/v1/rdp/kinds/task"), get("/api/v1/rdp/tables/{last:table}/rows?limit=100")));
        w.add(list("live search", get("/api/v1/rdp/searches?q=TSK%20where%20ESTIMATE%20%3E%200"), get("/api/v1/rdp/tables/{last:table}/rows?limit=100")));
        w.add(new Way("live table, a chart's bins", true, ALL_ROWS, List.of(post("/api/v1/rdp/tables/task/detail", Map.of("form", "bins", "x", "ESTIMATE", "bins", 100)))));
        w.add(list("pivot, a cell's rows", post("/api/v1/pivot/rows", Map.of("view", view("TASK_TYPE"), "coords", Map.of(), "limit", 100))));
        w.add(list("pivot by record", post("/api/v1/pivot/query", view("TASK_ID"))));
        w.add(list("pivot as CSV", post("/api/v1/pivot/export", Map.of("view", view("TASK_ID"), "format", "csv"))));
        w.add(list("pivot as Excel", post("/api/v1/pivot/export", Map.of("view", view("TASK_ID"), "format", "xlsx"))));
        w.add(list("pivot blocks", post("/api/v1/pivot/blocks", Map.of("source", "task", "startRow", 0, "endRow", 100))));
        w.add(list("live pivot", post("/api/v1/pivot/live", Map.of("view", view("TASK_ID")))));
        w.add(list("impact of a linked record", get("/api/v1/impact/vendor/VND-BRIGHT")).of("tasks-ruled"));
        w.add(new Way("pack overview, its example", true, VENDOR_EXAMPLE, List.of(get("/api/v1/packs/workplan/overview"))));
        w.add(new Way("Sutra coverage, its example", true, TASK_EXAMPLE, List.of(get("/api/v1/packs/workplan/coverage"))));
        w.add(list("a panel over the kind", studio(TASKS_WHERE, SHOWN)));
        w.add(new Way("data map, its example", true, VENDOR_EXAMPLE, List.of(get("/api/v1/datamap"))));
        w.add(list("hand-over", post("/api/v1/sources/task/handover", Map.of("on", "2026-12-18"))).as(Proof.REFUSES));
        // what was kept, or written once for everybody
        w.add(list("recent records", get("/api/v1/views/task/{id}").by(EARLIER), get("/api/v1/command/suggest?q="), get("/api/v1/command/suggest?q=TSK%20"),
                get("/api/v1/command/suggest?q={id}")));
        w.add(new Way("a scheduled search", true, ALL_ROWS, List.of(put("/api/v1/me/reports/r-1", Map.of("query", "TSK where ESTIMATE > 0", "schedule", "business-days 18:30")),
                post("/api/v1/me/reports/r-1/run", null))));
        w.add(list("a load's note", post("/api/v1/packs/workplan/loads", Map.of("kind", "task", "businessDate", "2026-12-18", "status", "failed", "source", "etl",
                "batchId", "b-1", "note", "rejected {id}: estimate 12500")).by(ADMIN), get("/api/v1/packs/workplan/loads"), get("/api/v1/packs/workplan/loads/{first:id}"),
                get("/api/v1/admin/loads/workplan"), get("/api/v1/admin/loads/workplan/{first:id}"), get("/api/v1/packs/workplan/loads/expectations"), get("/api/v1/admin/loads/workplan/expectations"),
                post("/api/v1/packs/workplan/loads", Map.of("kind", "task", "businessDate", "2026-12-18", "status", "ready", "source", "etl", "batchId", "b-2"))));
        w.add(list("a shared workspace", put("/api/v1/me/workspaces/w-1", Map.of("layout", "2col", "panes", List.of(Map.of("ref", Map.of("kind", "task", "id", "{id}"), "title", "{id}: 12500")))).by(MAKER),
                put("/api/v1/me/workspaces/w-1/share", Map.of("everyone", true)).by(MAKER), get("/api/v1/workspaces/shared/u-maker/w-1"), get("/api/v1/workspaces/shared")));
        w.add(new Way("a workspace kept earlier", true, ONLY_THE_VALUE, List.of(put("/api/v1/me/workspaces/e-1", Map.of("layout", "2col", "panes",
                List.of(Map.of("ref", Map.of("kind", "task", "id", "{id}"), "title", "{id}: 12500")))).by(EARLIER), get("/api/v1/me/workspaces"), get("/api/v1/me/workspaces/e-1"))));
        // computed while the role still showed everything, read again afterwards
        w.add(list("a saved pivot's cell", post("/api/v1/pivot/views", Map.of("name", "e-1", "view", view("TASK_ID"))).by(EARLIER),
                get("/api/v1/pivot/cells?ref=pivot%3A%2F%2F{user}%2Fe-1%2FM%5BTASK_ID%3D{id}%5D"), get("/api/v1/pivot/cells/{user}/e-1/M%5BTASK_ID%3D{id}%5D")));
        w.add(list("a pivot's answer kept for its figures", post("/api/v1/pivot/query", view("TASK_ID")).by(EARLIER),
                get("/api/v1/pivot/provenance/{first:provenance}?cell=TASK_ID%3D{id}%7C*"), get("/api/v1/pivot/provenance/{first:provenance}")));
        w.add(list("a live pivot opened earlier", post("/api/v1/pivot/live", Map.of("view", view("TASK_ID"))).by(EARLIER), get("/api/v1/pivot/live/{first:id}/events"),
                get("/api/v1/pivot/live")));
        w.add(list("a standing query", post("/api/v1/bi/mq/subscribe", Map.of("query", Map.of("mq", 1, "model", "table:pack.workplan.task", "select",
                Map.of("fields", List.of("task.TASK_ID", "task.ESTIMATE"), "measures", List.of())))), get("/api/v1/bi/mq/stream?ids={first:subscription}")));
        w.add(of("a question about the page", post("/api/v1/views/task/{id}/ask", Map.of("question", "what is the estimate"))).as(Proof.REFUSES));
        // set up while the role still showed everything, used afterwards: asked again when it runs, as the person is now
        w.add(list("an alert set up earlier", put("/api/v1/alerts/rules/e-1", alertOn("{id}")).by(EARLIER), post("/api/v1/alerts/rules/e-1/check", null), get("/api/v1/alerts"),
                get("/api/v1/alerts/stream"), get("/api/v1/me/inbox")));
        w.add(new Way("a monitor set up earlier", true, ONLY_THE_VALUE, List.of(put("/api/v1/me/monitors/e-1", Map.of("entities", List.of(Map.of("kind", "task", "id", "{id}")))).by(EARLIER),
                get("/api/v1/me/monitors/e-1"), get("/api/v1/me/monitors/e-1/stream"))));
        w.add(list("a subscription set up earlier", roles("everything", "worker"), put("/api/v1/me/subscriptions/e-1", Map.of("target", Map.of("type", "view", "id", "task/{id}"),
                "schedule", "daily 07:00", "format", "html", "recipients", List.of("{user}"))).by(EARLIER), roles(), post("/api/v1/me/subscriptions/e-1/run", null), get("/api/v1/me/inbox"),
                get("/api/v1/me/subscriptions/e-1")));
        w.add(new Way("a Design made earlier", true, ONLY_THE_VALUE, List.of(post("/api/v1/builder/designs", Map.of("name", "e-1", "sutra", NO_PANEL)).by(EARLIER),
                post("/api/v1/builder/designs/{first:id}/samples", Map.of("refs", Map.of("kind", "task", "ids", List.of("{id}")))).by(EARLIER),
                get("/api/v1/builder/designs/{first:id}/preview?sample=task%20{id}"), get("/api/v1/builder/designs/{first:id}/samples/document?name=task%20{id}"),
                post("/api/v1/builder/designs/{first:id}/shape", Map.of()), get("/api/v1/builder/designs/{first:id}"),
                get("/api/v1/builder/designs/{first:id}/about?sample=task%20{id}"), post("/api/v1/builder/designs/{first:id}/about/preview", Map.of("text", "", "sample", "task {id}")),
                get("/api/v1/builder/designs/{first:id}/form"), post("/api/v1/builder/designs/{first:id}/form/preview", Map.of("text", "- { id: e, path: $.ESTIMATE }")),
                get("/api/v1/builder/designs/{first:id}/blocks"), post("/api/v1/builder/designs/{first:id}/check", Map.of()),
                post("/api/v1/builder/designs/{first:id}/autodesign", Map.of()), post("/api/v1/builder/designs/{first:id}/undo", Map.of()),
                post("/api/v1/builder/designs/{first:id}/redo", Map.of()), get("/api/v1/builder/designs/{first:id}/versions"), get("/api/v1/builder/designs/{first:id}/versions/0"),
                post("/api/v1/builder/designs/{first:id}/duplicate", Map.of("name", "e-2")), get("/api/v1/builder/designs"), get("/api/v1/builder/designs/{first:id}/export"))));
        w.add(list("a shared Design", post("/api/v1/builder/designs", Map.of("name", "m-1", "sutra", NO_PANEL)).by(MAKER),
                post("/api/v1/builder/designs/{first:id}/samples", Map.of("refs", Map.of("kind", "task", "ids", List.of("{id}")))).by(MAKER),
                post("/api/v1/builder/designs/{first:id}/share", null).by(MAKER), get("/api/v1/builder/designs/shared/{first:id}?token={last:token}")));
        w.add(list("a comment by its id", post("/api/v1/threads/task/{id}", Map.of("anchor", "field", "path", "$.ESTIMATE", "body", "see {{$.ESTIMATE}} of 12500")).by(MAKER),
                get("/api/v1/comments/{first:id}/revisions"), patch("/api/v1/comments/{first:id}", Map.of("body", "mine", "revision", 1)), post("/api/v1/comments/{first:id}/retract", null),
                put("/api/v1/threads/{first:threadId}/follow", Map.of()), post("/api/v1/threads/{first:threadId}/comments", Map.of("body", "see {{$.ESTIMATE}}")),
                post("/api/v1/threads/{first:threadId}/state", Map.of("state", "resolved"))));
        w.add(list("a mention", post("/api/v1/threads/task/{id}", Map.of("anchor", "field", "path", "$.ESTIMATE", "body", "@{user} see {{$.ESTIMATE}}")).by(MAKER), get("/api/v1/me/mentions"), get("/api/v1/me/inbox/count")));
        w.add(list("a share's picture", post("/api/v1/shares", Map.of("kind", "task", "id", "{id}", "note", "look", "to", Map.of("users", List.of("{user}")))).by(MAKER),
                get("/api/v1/shares/{first:id}/picture"), post("/api/v1/shares/{first:id}/replies", Map.of("text", "seen"))).as(Proof.TELLS_NOBODY));
        w.add(of("a picture to share", post("/api/v1/shares/preview-picture", Map.of("kind", "task", "id", "{id}", "note", "look", "to", Map.of("users", List.of("u-reader"))))));
        w.add(list("a question about a change", post("/api/v1/changes", change()).by(MAKER), post("/api/v1/approvals/change/{first:id}/questions", Map.of("text", "why"))).as(Proof.TELLS_NOBODY));
        w.add(of("a draft", post("/api/v1/drafts", Map.of("kind", "task", "id", "{id}", "sutra", "task", "mode", "edit", "panel", "x", "records", List.of(Map.of("values", Map.of())))))
                .as(Proof.REFUSES));
        w.add(list("the drafts of a person", get("/api/v1/drafts")).as(Proof.TELLS_NOBODY));
        w.add(list("the commands", get("/api/v1/functions")).as(Proof.TELLS_NOBODY));
        w.add(list("the person's own arrangement of a page", put("/api/v1/me/layouts/task/task", Map.of("panels", List.of(Map.of("id", "ticket")))), get("/api/v1/me/layouts")).as(Proof.TELLS_NOBODY));
        // the other questions of the pivot, all through the one door of its sources
        for (String q : List.of("chart", "expand", "estimate", "whatif")) {
            w.add(list("pivot " + q, post("/api/v1/pivot/" + q, Map.of("view", view("TASK_ID"), "source", "task", "whatIf", Map.of("exclude", Map.of("TASK_ID", List.of("TSK-1003"))),
                    "chart", Map.of("kind", "bar"), "axis", "rows", "path", List.of()))).as(Proof.REFUSES));
        }
        w.add(list("pivot compare", post("/api/v1/pivot/compare", Map.of("view", view("TASK_ID"), "otherDate", "2026-12-17"))).as(Proof.REFUSES));
        w.add(list("pivot decompose", post("/api/v1/pivot/decompose", Map.of("view", view("TASK_ID"), "source", "task", "measure", "sum(ESTIMATE)", "split", "TASK_ID"))).as(Proof.REFUSES));
        w.add(list("pivot sources", get("/api/v1/pivot/sources")).as(Proof.TELLS_NOBODY));
        // BI over the kind itself (the pack's generated dataset has no rule of its own)
        w.add(list("a generated dataset", post("/api/v1/bi/mq", Map.of("mq", 1, "model", "table:pack.workplan.task", "select", Map.of("fields", List.of("task.TASK_ID", "task.ESTIMATE"), "measures", List.of())))));
        w.add(list("a Python input", post("/api/v1/bi/python/input", Map.of("input", Map.of("kind", "task")))));
        w.add(list("a model started from the kind", post("/api/v1/bi/model/start", Map.of("kinds", List.of("task"), "name", "m")), post("/api/v1/bi/model/infer", Map.of("kinds", List.of("task", "vendor"))))
                .as(Proof.TELLS_NOBODY));
        w.add(of("a layout checked against a record", post("/api/v1/builder/check", Map.of("kind", "task", "yaml", NO_PANEL, "samples", List.of(Map.of("name", "a", "ref", Map.of("kind", "task", "id", "{id}")))))));
        w.add(of("a computed answer", post("/api/v1/compute/none/task", Map.of("id", "{id}"))).as(Proof.REFUSES));
        w.add(of("history by ?id=", get("/api/v1/history/task/~?id={id}&path=ESTIMATE&days=3")));
        w.add(list("a live table's links and description", get("/api/v1/rdp/tables/task"), get("/api/v1/data/task"), get("/api/v1/genui/tables"), get("/api/v1/genui/tables/task")).as(Proof.TELLS_NOBODY));
        w.add(list("a search form", get("/api/v1/forms/workplan?kind=task"), post("/api/v1/forms/workplan/task/compile", Map.of("values", Map.of()))).as(Proof.TELLS_NOBODY));
        w.add(list("a dataset over the kind, by its other routes", get("/api/v1/bi/datasets"), get("/api/v1/bi/pack-datasets"), get("/api/v1/bi/pack-datasets/pack.workplan.task"),
                post("/api/v1/bi/models/table:pack.workplan.task/query", Map.of("select", Map.of("fields", List.of("task.TASK_ID", "task.ESTIMATE"), "measures", List.of()))),
                get("/api/v1/bi/models/table:pack.workplan.task/describe")));
        w.add(list("a table of their own", post("/api/v1/tables/editor/save", Map.of("kind", "table", "workspace", "me", "yaml", TABLE.replace("exits_tasks", "exits_own_{who}"))).by(EARLIER),
                post("/api/v1/bi/mq", Map.of("mq", 1, "model", "table:bi.exits_own_{who}", "select", Map.of("fields", List.of("exits_own_{who}.task", "exits_own_{who}.estimate"), "measures", List.of()))),
                post("/api/v1/bi/sql", Map.of("model", "table:bi.exits_own_{who}", "sql", "SELECT task, estimate FROM exits_own_{who}"))));
        // a table over the kind (its own rules let every row pass)
        w.add(list("a table's preview", post("/api/v1/tables/editor/preview", Map.of("kind", "table", "yaml", TABLE.replace("exits_tasks", "exits_draft")))));
        w.add(list("a table's first draft", post("/api/v1/tables/editor/suggest", Map.of("kind", "task"))).as(Proof.TELLS_NOBODY));
        w.add(list("SQL over a table", post("/api/v1/bi/sql", Map.of("model", "table:bi.exits_tasks", "sql", "SELECT task, estimate FROM exits_tasks"))).as(Proof.DOCUMENTED));
        w.add(list("a model query over a table", post("/api/v1/bi/mq", Map.of("mq", 1, "model", "table:bi.exits_tasks", "select",
                Map.of("fields", List.of("exits_tasks.task", "exits_tasks.estimate"), "measures", List.of())))).as(Proof.DOCUMENTED));
        // a record linked from one the person may see
        w.add(linked("linked entities of a page", get("/api/v1/views/task/" + SHOWN)).as(Proof.TELLS_NOBODY));
        w.add(linked("a panel that follows a link", studio(VENDOR_BY_LINK, SHOWN)));
        w.add(linked("a panel sourced by id", studio(VENDOR_BY_ID, SHOWN)));
        w.add(linked("raw of the linked record", get("/api/v1/entities/vendor/VND-ACME/raw")));
        return w;
    }

    @BeforeAll
    void people() throws Exception {
        for (String role : List.of("everything", "acme-only", "tasks-ruled", "no-estimate", "vendors-only")) {
            users.create("test", "u-" + role, new UserService.Profile("u-" + role, "u-" + role + "@example.com", "", Set.of(role, "worker"), true), "Passw0rd!Passw0rd!", false);
        }
        users.create("test", "u-reader", new UserService.Profile("u-reader", "u-reader@example.com", "", Set.of("everything"), true), "Passw0rd!Passw0rd!", false);
        users.create("test", "u-admin", new UserService.Profile("u-admin", "u-admin@example.com", "", Set.of("admin"), true), "Passw0rd!Passw0rd!", false);
        users.create("test", "u-maker", new UserService.Profile("u-maker", "u-maker@example.com", "", Set.of("everything", "worker"), true), "Passw0rd!Passw0rd!", false);
        Way map = list("data map", get("/api/v1/datamap"));
        for (int i = 0; i < 100 && !VENDOR_EXAMPLE.matcher(ask(map, "everything", HIDDEN).text).find(); i++) {
            Thread.sleep(100);                                              // it counts in the background
        }
    }

    record Answer(String statuses, boolean ok, String text, String all) {

        boolean refusedInWords() {
            return all.contains("is limited to some of them");
        }

        /** The answer without what differs from one request to the next: the id asked for, times, durations and made-up ids. */
        String plain(String id) {
            return statuses + " " + text.replace(id, "ID").replace(id.toLowerCase(java.util.Locale.ROOT), "ID").replaceAll("\\d{4}-\\d\\d-\\d\\dT[0-9:.]+Z?", "T")
                    .replaceAll("(?i)(ms|millis|seconds|took|elapsed)\"\\s*:\\s*[0-9.]+", "$1").replaceAll("\\b(th|cm|sh|lp|ds|al|d)[_-][0-9A-Za-z]{6,}", "$1")
                    .replaceAll("[0-9a-f]{8}-[0-9a-f-]{27}", "U").replaceAll("\\b1[0-9]{12}\\b", "T").replaceAll("\"[0-9a-f]{12}\"", "\"U\"").replaceAll("designs/[0-9a-f]{12}", "designs/U").replaceAll("\"timings\":\\{[^}]*}", "");
        }
    }

    private static String fill(String s, String id, JsonNode first, JsonNode last) {
        Matcher m = Pattern.compile("\\{(first|last):([A-Za-z]+)}").matcher(s.replace("{id}", id));
        return m.replaceAll(x -> Matcher.quoteReplacement(("first".equals(x.group(1)) ? first : last).findPath(x.group(2)).asText("none")));
    }

    private Answer ask(Way w, String role, String id) throws Exception {
        List<String> statuses = new ArrayList<>();
        StringBuilder all = new StringBuilder();
        StringBuilder own = new StringBuilder();
        boolean ok = true;
        JsonNode first = JSON.createObjectNode();
        JsonNode last = first;
        for (Ask a : w.asks) {
            if ("ROLES".equals(a.method)) {
                List<String> now = ((List<?>) a.body).isEmpty() ? List.of(role, "worker") : ((List<?>) a.body).stream().map(String::valueOf).toList();
                users.update("test", "u-" + role, new UserService.Profile("u-" + role, "u-" + role + "@example.com", "", Set.copyOf(now), true));
                continue;
            }
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + fill(a.path, id, first, last).replace("{user}", "u-" + role).replace("{who}", role.replace('-', '_')))).timeout(Duration.ofSeconds(60))
                    .header("Authorization", "Bearer " + (a.by == null ? tokens.mint("u-" + role, List.of(role, "worker"), 600)
                            : tokens.mint(EARLIER.equals(a.by) ? "u-" + role : "u-" + a.by, ADMIN.equals(a.by) ? List.of("admin") : List.of("everything", "worker"), 600)));
            HttpRequest.BodyPublisher body = a.body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(fill(JSON.writeValueAsString(a.body), id, first, last).replace("{user}", "u-" + role).replace("{who}", role.replace('-', '_')));
            HttpResponse<InputStream> r = http.send(b.header("Content-Type", a.path.contains("/artifacts/bi") ? "application/octet-stream" : "application/json").method(a.method, body).build(), HttpResponse.BodyHandlers.ofInputStream());
            boolean stream = r.headers().firstValue("Content-Type").orElse("").startsWith("text/event-stream");
            String text = text(stream ? some(r.body()) : r.body().readAllBytes());
            statuses.add(String.valueOf(r.statusCode()));
            ok &= r.statusCode() < 300;
            if (a.by == null) {
                own.append(text).append('\n');
            }
            if (a.by == null && !(w.lists && r.statusCode() >= 400)) {       // a refusal may repeat the id the person just asked for
                all.append(text).append('\n');
            }
            last = text.startsWith("{") ? JSON.readTree(text) : JSON.createObjectNode();
            first = first.isEmpty() ? last : first;
        }
        return new Answer(String.join("+", statuses), ok, all.toString(), own.toString());
    }

    /** What a stream says in its first seconds. */
    private static byte[] some(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        CompletableFuture<Void> reading = CompletableFuture.runAsync(() -> {
            byte[] buf = new byte[8192];
            try {
                for (int n = in.read(buf); n >= 0; n = in.read(buf)) {
                    synchronized (out) {
                        out.write(buf, 0, n);
                    }
                }
            } catch (IOException e) {
                // closed below
            }
        });
        try {
            reading.get(2, TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            in.close();
        }
        synchronized (out) {
            return out.toByteArray();
        }
    }

    /** The answer as text: unzipped when it is a gzip stream or an Office file. */
    private static String text(byte[] b) throws IOException {
        if (b.length > 2 && (b[0] & 0xff) == 0x1f && (b[1] & 0xff) == 0x8b) {
            try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(b))) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        if (b.length > 2 && b[0] == 'P' && b[1] == 'K') {
            StringBuilder s = new StringBuilder();
            try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(b))) {
                for (ZipEntry e = z.getNextEntry(); e != null; e = z.getNextEntry()) {
                    s.append(new String(z.readAllBytes(), StandardCharsets.UTF_8)).append('\n');
                }
            }
            return s.toString();
        }
        return new String(b, StandardCharsets.UTF_8);
    }

    @Test
    void whatARowRuleAMaskOrAClosedKindHidesLeavesByNoWay() throws Exception {
        List<String> table = new ArrayList<>(List.of("way\trequest\tcontrol\trow rule\tmask\tclosed kind"));
        List<String> detail = new ArrayList<>();
        for (Way w : ways()) {
            Answer open = ask(w, "everything", HIDDEN);
            Answer ruled = ask(w, w.ruled, HIDDEN);
            boolean tells;
            boolean leak;
            if (w.lists) {
                boolean ids = w.secret == HIDDEN_VALUE;
                tells = w.secret.matcher(open.text).find() || ids && open.text.contains(HIDDEN);
                leak = w.secret.matcher(ruled.text).find() || ids && ruled.text.contains(HIDDEN);
            } else {
                tells = !open.plain(HIDDEN).equals(ask(w, "everything", MISSING).plain(MISSING));
                Answer missing = ask(w, w.ruled, MISSING);
                leak = w.secret.matcher(ruled.text).find() || !ruled.plain(HIDDEN).equals(missing.plain(MISSING));
                if (leak) {
                    detail.add(w.name + "\n  hidden : " + cut(ruled.plain(HIDDEN)) + "\n  missing: " + cut(missing.plain(MISSING)));
                }
            }
            Answer value = ask(w, "everything", SHOWN);
            Answer ruledShown = w.lists ? ruled : ask(w, w.ruled, SHOWN);
            boolean refused = ruledShown.refusedInWords();
            if (refused && !w.lists && !ruled.plain(HIDDEN).equals(ruledShown.plain(SHOWN))) {
                leak = true;                                                        // a refusal that differs tells which records are theirs
                detail.add(w.name + "\n  refusal, hidden: " + cut(ruled.all) + "\n  refusal, shown : " + cut(ruledShown.all));
            }
            boolean tellsValue = MASKED_VALUE.matcher(value.text).find();
            Answer masked = ask(w, "no-estimate", SHOWN);
            Answer closed = ask(w, "vendors-only", SHOWN);
            boolean leakMask = MASKED_VALUE.matcher(TOTALS.matcher(masked.text).replaceAll("")).find();
            boolean leakKind = MASKED_VALUE.matcher(closed.text).find() || w.lists && w.secret == HIDDEN_VALUE && closed.text.contains(SHOWN);
            keep(w, "control", open, value);
            keep(w, "rule", ruled, ruledShown);
            keep(w, "mask", masked, masked);
            keep(w, "closed", closed, closed);
            String said = switch (w.proof) {
                case HIDES -> !tells ? "TELLS NOTHING" : "tells";
                case TELLS_NOBODY -> tells ? "TELLS a way listed as telling nobody" : "tells nobody";
                case REFUSES -> "not asked of this server";
                case DOCUMENTED -> "tells";
            };
            String rule = switch (w.proof) {
                case REFUSES -> refused && !leak ? "refused in words" : "LEAK (not refused in words)";
                case DOCUMENTED -> leak ? "shows it, as documented" : "HIDES it now: list it so and correct the guide";
                default -> leak ? "LEAK" : refused ? "refused in words" : "left out";
            };
            table.add(String.join("\t", w.name, w.asks.get(0).method + " " + w.asks.get(0).path, open.statuses + " " + said,
                    ruled.statuses + " " + rule, masked.statuses + (leakMask ? " LEAK" : tellsValue ? " ok" : " (no value in the control)"),
                    closed.statuses + (leakKind ? " LEAK" : " ok")));
            if (!tells) {
                detail.add(w.name + "\n  control: " + cut(open.text) + "\n  refused: " + cut(open.all));
            }
        }
        Path out = target("record-exits.tsv");
        Files.writeString(out, String.join("\n", table) + "\n\n" + String.join("\n", detail) + "\n");
        assertThat(table).as("what leaves: " + out.toAbsolutePath()).noneMatch(l -> l.contains("LEAK") || l.contains("TELLS") || l.contains("HIDES"));
    }

    /** A route of the running application: a method (ANY when it takes them all) and a path, with its controller. */
    record Route(String method, org.springframework.web.util.pattern.PathPattern path, String controller) {

        String key() {
            return method + " " + path.getPatternString();
        }

        boolean takes(Ask a) {
            return ("ANY".equals(method) || method.equals(a.method))
                    && path.matches(org.springframework.http.server.PathContainer.parsePath(a.path.replaceAll("\\?.*", "").replaceAll("\\{[^}]*}", "x").replace("%20", "-")));
        }
    }

    private List<Route> routes() {
        List<Route> out = new ArrayList<>();
        for (var mapping : context.getBeansOfType(org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping.class).values()) {
            mapping.getHandlerMethods().forEach((info, method) -> {
                var methods = info.getMethodsCondition().getMethods();
                for (String path : info.getPatternValues()) {
                    var pattern = org.springframework.web.util.pattern.PathPatternParser.defaultInstance.parse(path);
                    (methods.isEmpty() ? List.of("ANY") : methods).forEach(m -> out.add(new Route(String.valueOf(m), pattern, method.getBeanType().getSimpleName().replaceAll("\\$\\$.*", ""))));
                }
            });
        }
        out.sort(java.util.Comparator.comparing(Route::key));
        return out;
    }

    /** The lines of {@code record-route-inventory.tsv}: what it names (a route, or a controller this server does not run), its class and its words. */
    private static Map<String, String[]> inventory() throws IOException {
        Map<String, String[]> out = new java.util.LinkedHashMap<>();
        try (InputStream in = RecordExitsTest.class.getResourceAsStream("/record-route-inventory.tsv")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (!line.isBlank() && !line.startsWith("#")) {
                    String[] p = line.split("\t", -1);
                    assertThat(p).as(line).hasSize(3);
                    assertThat(out.put(p[0], p)).as("listed twice: " + p[0]).isNull();
                }
            }
        }
        return out;
    }

    private static final Pattern ASKS_KIND = Pattern.compile("\\b(?:mayOpenKind|requireOpenKind)\\b");
    private static final Set<String> CLASSES = Set.of("none", "own", "admin", "nodes", "test", "module");

    /**
     * A route that could hand out or change a record is asked by one of the {@link #ways}, or stands in {@code record-route-inventory.tsv} with the reason
     * why it tells none. A new route in neither is red here: add the way that shows a hidden record staying hidden, or the reason.
     */
    @Test
    void everyRouteNamesItsWayOrWhyItTellsNoRecord() throws IOException {
        List<Route> routes = routes();
        assertThat(routes).hasSizeGreaterThan(700);
        Map<String, Set<String>> asked = new java.util.TreeMap<>();
        for (Way w : ways()) {
            for (Ask a : w.asks) {
                if (a.by == null) {
                    String key = routes.stream().filter(r -> r.takes(a)).min(java.util.Comparator.comparing(Route::path)).map(Route::key).orElse(null);
                    assertThat(key).as("the way '" + w.name + "' asks a route there is: " + a.method + " " + a.path).isNotNull();
                    asked.computeIfAbsent(key, k -> new java.util.TreeSet<>()).add(w.name);
                }
            }
        }
        Map<String, String[]> listed = inventory();
        List<String> problems = new ArrayList<>();
        List<String> table = new ArrayList<>();
        for (Route r : routes) {
            String[] line = listed.get(r.key());
            Set<String> ways = asked.get(r.key());
            if (ways == null && line == null) {
                problems.add("no way and no reason: " + r.key() + " (" + r.controller + ")");
            } else if (ways != null && line != null) {
                problems.add("asked by a way, so not to be listed: " + r.key() + " " + ways);
            }
            table.add(r.key() + "\t" + r.controller + "\t" + (ways != null ? "way: " + String.join("; ", ways) : line == null ? "?" : line[1] + ": " + line[2]));
        }
        Set<String> keys = routes.stream().map(Route::key).collect(java.util.stream.Collectors.toSet());
        Set<String> running = routes.stream().map(Route::controller).collect(java.util.stream.Collectors.toSet());
        Map<String, String> elsewhere = new java.util.TreeMap<>();
        Map<String, String> tests = new java.util.HashMap<>();
        sources(elsewhere, tests, new java.util.TreeSet<>());
        elsewhere.keySet().removeAll(running);
        elsewhere.forEach((name, path) -> {
            if (!listed.containsKey("controller " + name)) {
                problems.add("a controller this server does not run, without a test or a reason: " + name + " (" + path + ")");
            }
        });
        listed.forEach((what, line) -> {
            if (!keys.contains(what) && !what.startsWith("module ") && !(what.startsWith("controller ") && elsewhere.containsKey(what.substring(11)))) {
                problems.add("listed but not there: " + what);
            }
            if (!CLASSES.contains(line[1]) || line[2].isBlank()) {
                problems.add("a class of " + CLASSES + " and words, not: " + String.join(" | ", line));
            } else if ("test".equals(line[1]) && !isTest(line[2].split(": ", 2)[0], tests)) {
                problems.add("names no test method there is, Class.method: " + String.join(" | ", line));
            }
        });
        Files.writeString(target("record-routes.tsv"), String.join("\n", table) + "\n");
        assertThat(problems).as("kernel/drishti-server/src/test/resources/record-route-inventory.tsv and target/record-routes.tsv").isEmpty();
    }

    /** Whether {@code Class.method} is a test of this repository: the class is there and has a test method of the name. */
    private static boolean isTest(String name, Map<String, String> tests) {
        String[] p = name.split("\\.", 2);
        return p.length == 2 && Pattern.compile("@(?:Test|ParameterizedTest|TestFactory)\\b(?:(?!\\bvoid\\b)[\\s\\S]){0,600}?(?:void|Stream<[^>]*>|List<[^>]*>) " + Pattern.quote(p[1]) + "\\(")
                .matcher(tests.getOrDefault(p[0], "")).find();
    }

    /**
     * {@code mayOpen} is closed for a person with a row rule; {@code mayOpenKind} is not, so each of its callers must apply the rule itself or tell no record.
     * Every such line of the sources stands in {@code limited-view-calls.tsv} with the way or the test that shows it. A new call without a line is red here.
     */
    @Test
    void everyPlaceThatAsksForTheKindAloneNamesWhatShowsThatItHidesTheRecords() throws IOException {
        Map<String, String> tests = new java.util.HashMap<>();
        Set<String> calls = new java.util.TreeSet<>();
        sources(new java.util.TreeMap<>(), tests, calls);
        Set<String> ways = ways().stream().map(Way::name).collect(java.util.stream.Collectors.toSet());
        List<String> problems = new ArrayList<>();
        Set<String> listed = new java.util.HashSet<>();
        try (InputStream in = RecordExitsTest.class.getResourceAsStream("/limited-view-calls.tsv")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] p = line.split("\t", -1);
                assertThat(p).as(line).hasSize(3);
                listed.add(p[0] + "\t" + p[1]);
                for (String proof : p[2].split("; ")) {
                    if (proof.startsWith("way: ") ? !ways.contains(proof.substring(5)) : !proof.startsWith("test: ") || !isTest(proof.substring(6), tests)) {
                        problems.add("no such way or test: " + proof + " (" + p[0] + ")");
                    }
                }
            }
        }
        calls.stream().filter(c -> !listed.contains(c)).forEach(c -> problems.add("asks for the kind alone and is not listed: " + c));
        listed.stream().filter(c -> !calls.contains(c)).forEach(c -> problems.add("listed but not there: " + c));
        assertThat(calls).hasSizeGreaterThan(30);
        assertThat(problems).as("kernel/drishti-server/src/test/resources/limited-view-calls.tsv").isEmpty();
    }

    /** The repository's controllers (name to file), its test classes (name to text), and every line that asks for a kind alone (class, tab, the code). */
    private static void sources(Map<String, String> controllers, Map<String, String> tests, Set<String> calls) throws IOException {
        Path root = Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.repo());
        Pattern controller = Pattern.compile("(?m)^@(RestController|Controller)\\b");
        for (String top : List.of("kernel", "capabilities", "compute", "engines", "lake", "modules", "plugins", "testing")) {
            try (var files = Files.walk(root.resolve(top))) {
                for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java") && !x.toString().contains("target"))::iterator) {
                    String at = root.relativize(f).toString().replace('\\', '/');
                    String name = f.getFileName().toString().replace(".java", "");
                    if (at.contains("/src/test/")) {
                        tests.merge(name, Files.readString(f), String::concat);
                    } else if (at.contains("/src/main/")) {
                        String text = Files.readString(f);
                        if (controller.matcher(text).find()) {
                            controllers.put(name, at);
                        }
                        text.lines().map(l -> l.replaceAll("//.*", "").strip()).filter(l -> !l.startsWith("*") && !l.startsWith("/*") && ASKS_KIND.matcher(l).find())
                                .forEach(l -> calls.add(name + "\t" + l));
                    }
                }
            }
        }
    }

    /** A value for every parameter such a route requires, so that nothing but the refusal answers. */
    private static final String ASKED = "id=x&kind=x&lake=x&area=x&pool=x&file=x&target=x&q=x&table=x&name=x&size=1&part=1&parts=1&node=x&rev=1&key=x&date=2026-12-18";

    /** What the inventory calls an administrator's or the nodes' own is refused to a person with a row rule, whatever else it would say. */
    @Test
    void theRoutesOfAdministratorsAndNodesRefuseThePerson() throws Exception {
        Map<String, String[]> listed = inventory();
        List<String> wrong = new ArrayList<>();
        int asked = 0;
        for (Route r : routes()) {
            String[] line = listed.get(r.key());
            if (line == null || !Set.of("admin", "nodes").contains(line[1])) {
                continue;
            }
            String path = r.path.getPatternString().replaceAll("\\{[a-z]+:([a-z]+)[^}]*}", "$1").replace("{kind}", "task").replace("holds/{id}", "holds/1").replace("{id}", HIDDEN).replaceAll("/\\*\\*|\\{\\*[^}]*}", "/x")
                    .replaceAll("\\{[^}]*}", "1") + "?" + ASKED;
            String method = "ANY".equals(r.method) ? "GET" : r.method;
            Answer a = ask(list(r.key(), new Ask(method, path, Set.of("GET", "DELETE").contains(method) ? null : Map.of(), null)), "acme-only", HIDDEN);
            asked++;
            // an engine that is off says so first: nothing of it can be asked here
            if (!Set.of("401", "403").contains(a.statuses) && !a.all.contains("is not running on this server")) {
                wrong.add(r.key() + " " + line[1] + ": " + a.statuses + " " + cut(a.all).substring(0, Math.min(160, cut(a.all).length())));
            }
        }
        assertThat(asked).isGreaterThan(200);
        assertThat(wrong).isEmpty();
    }

    private static Path target(String name) {
        return Path.of(System.getProperty("lake.module.root"), "target", name);
    }

    /** The answers themselves, beside the table: what to read when a way is red. */
    private static void keep(Way w, String who, Answer hidden, Answer shown) throws IOException {
        Path folder = Files.createDirectories(target("record-exits"));
        Files.writeString(folder.resolve(w.name.replaceAll("[^A-Za-z0-9]+", "-") + "." + who + ".txt"), hidden.statuses + "\n" + hidden.text
                + (shown == hidden ? "" : "\n---- " + SHOWN + "\n" + shown.text));
    }

    private static String cut(String s) {
        return s.replace('\n', ' ').substring(0, Math.min(700, s.length()));
    }
}

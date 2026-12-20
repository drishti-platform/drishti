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

/**
 * Every way a record leaves the server for a person, over HTTP (KERNEL_AND_MODULES.md section 19.10), as one table of requests. Each is asked
 * by a person who may see everything (the control: the answer tells the record, so the request proves something), by one whose row rule hides
 * the record, by one whose field mask hides the value and by one whose role does not open the kind. A request that names the hidden record is
 * answered as one that names a record that does not exist; one that lists records does not hold it; nobody reads the value hidden from them.
 */
@Tag("kernel")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.rachana.hot-reload=false", "drishti.packs.enabled=workplan", "drishti.calc.enabled=true",
        "drishti.live-sets.dir=${user.dir}/src/test/resources/workplan/blotters-kept",
        "drishti.edit.file=${user.dir}/../../config/edit/edit.yaml", "DRISHTI_EDIT_ENABLED=true",
        "drishti.items.dir=${drishti.test.dir}/record-exits", "drishti.tables.root=${drishti.test.dir}/record-exits/tables",
        "drishti.reports.folder=${drishti.test.dir}/exits-${random.uuid}/reports",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/exits-${random.uuid}/identity.db",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.security.redact[0]=ESTIMATE",
        "drishti.security.roles.everything.kinds[0]=*", "drishti.security.roles.everything.raw=true",
        "drishti.security.roles.acme-only.kinds[0]=*", "drishti.security.roles.acme-only.raw=true",
        "drishti.security.roles.acme-only.rows.task=VENDOR = 'VND-ACME'", "drishti.security.roles.acme-only.rows.vendor=VENDOR_ID = 'VND-BRIGHT'",
        "drishti.security.roles.no-estimate.kinds[0]=*", "drishti.security.roles.no-estimate.raw=false",
        "drishti.security.roles.vendors-only.kinds[0]=vendor", "drishti.security.roles.vendors-only.raw=true",
        "drishti.security.roles.worker.kinds[0]=team", "drishti.security.roles.worker.raw=false", "drishti.security.roles.worker.collaborate=true",
        "drishti.security.roles.worker.author=true", "drishti.security.roles.worker.edit=true", "drishti.security.roles.worker.approve=true",
        "drishti.security.roles.worker.calc=true", "drishti.security.roles.worker.bi[0]=*"})
class RecordExitsTest {

    /** The task the rule hides. Its estimate, 12,500, is in no other record of its kind. */
    private static final String HIDDEN = "TSK-1002";
    /** A task the rule shows. Its estimate, 18,000, is the masked value. */
    private static final String SHOWN = "TSK-1005";
    /** Who may see and do everything: makes the change, the share and the comment others then meet. */
    private static final String MAKER = "maker";
    /** No such task. */
    private static final String MISSING = "TSK-9999";
    private static final Pattern HIDDEN_VALUE = number("12,?500|1\\.25E4");
    private static final Pattern MASKED_VALUE = number("18,?000|1\\.8E4");
    /** What only the record of vendor VND-ACME says, the vendor the second rule hides (the tasks of it are shown). */
    private static final Pattern HIDDEN_VENDOR = Pattern.compile("Hardware");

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
    record Way(String name, boolean lists, Pattern secret, List<Ask> asks) {}

    private static Ask get(String path) {
        return new Ask("GET", path, null, null);
    }

    private static Ask post(String path, Object body) {
        return new Ask("POST", path, body, null);
    }

    private static Ask put(String path, Object body) {
        return new Ask("PUT", path, body, null);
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
        w.add(of("command, an id alone", post("/api/v1/command", Map.of("text", "{id}"))));
        w.add(of("suggest by id", get("/api/v1/command/suggest?q=TSK%20{id}")));
        w.add(of("phrase", get("/api/v1/phrase?text=task%20{id}")));
        w.add(of("phrase, an id alone", get("/api/v1/phrase?text={id}")));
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
        w.add(list("changes to approve", post("/api/v1/changes", change()).by(MAKER), get("/api/v1/approvals"), get("/api/v1/changes")));
        w.add(list("approving a change", post("/api/v1/changes", change()).by(MAKER), post("/api/v1/approvals/change/{first:id}/approve", Map.of("note", "ok"))));
        // several records
        w.add(list("search", get("/api/v1/search?q=TSK%20where%20ESTIMATE%20%3E%200")));
        w.add(list("search as CSV", get("/api/v1/search/csv?q=TSK%20where%20ESTIMATE%20%3E%200")));
        w.add(list("search as JSON Lines", get("/api/v1/search/jsonl?q=TSK%20where%20ESTIMATE%20%3E%200")));
        w.add(list("search of two dates", get("/api/v1/search/compare?q=TSK%20where%20ESTIMATE%20%3E%200&from=2026-12-17")));
        w.add(list("calculator columns", get("/api/v1/search/columns/TSK?paths=ESTIMATE")));
        w.add(list("suggest", get("/api/v1/command/suggest?q=TSK%20")));
        w.add(list("suggest by text", get("/api/v1/command/suggest?q=BRIGHT")));
        w.add(list("form lookup", get("/api/v1/forms/lookup?kind=task&q=TSK&label=ESTIMATE")));
        w.add(list("form lookup of an unlisted field", get("/api/v1/forms/lookup?kind=task&q=1&label=ESTIMATE")));
        w.add(list("Data rows", get("/api/v1/data/task/rows?columns=TASK_ID,ESTIMATE")));
        w.add(list("live table, its rows", get("/api/v1/rdp/tables/task/rows?limit=100")));
        w.add(list("live table, a query", post("/api/v1/rdp/tables/task/query", Map.of("limit", 100))));
        w.add(list("live kind", get("/api/v1/rdp/kinds/task"), get("/api/v1/rdp/tables/{last:table}/rows?limit=100")));
        w.add(list("live search", get("/api/v1/rdp/searches?q=TSK%20where%20ESTIMATE%20%3E%200"), get("/api/v1/rdp/tables/{last:table}/rows?limit=100")));
        w.add(new Way("live table, a chart's bins", true, Pattern.compile("\"rows\":12\\b"), List.of( post("/api/v1/rdp/tables/task/detail", Map.of("form", "bins", "x", "ESTIMATE", "bins", 100)))));
        w.add(list("pivot, a cell's rows", post("/api/v1/pivot/rows", Map.of("view", view("TASK_TYPE"), "coords", Map.of(), "limit", 100))));
        w.add(list("pivot by record", post("/api/v1/pivot/query", view("TASK_ID"))));
        w.add(list("pivot as CSV", post("/api/v1/pivot/export", Map.of("view", view("TASK_ID"), "format", "csv"))));
        w.add(list("pivot as Excel", post("/api/v1/pivot/export", Map.of("view", view("TASK_ID"), "format", "xlsx"))));
        w.add(list("pivot blocks", post("/api/v1/pivot/blocks", Map.of("source", "task", "startRow", 0, "endRow", 100))));
        w.add(list("live pivot", post("/api/v1/pivot/live", Map.of("view", view("TASK_ID")))));
        w.add(list("impact of a linked record", get("/api/v1/impact/vendor/VND-BRIGHT")));
        w.add(new Way("pack overview, its example", true, VENDOR_EXAMPLE, List.of(get("/api/v1/packs/workplan/overview"))));
        w.add(new Way("Sutra coverage, its example", true, VENDOR_EXAMPLE, List.of(get("/api/v1/packs/workplan/coverage"))));
        w.add(list("a panel over the kind", studio(TASKS_WHERE, SHOWN)));
        w.add(list("data map", get("/api/v1/datamap")));
        w.add(list("hand-over", post("/api/v1/sources/task/handover", Map.of("on", "2026-12-18"))));
        // a table over the kind (its own rules let every row pass)
        w.add(list("a table's preview", post("/api/v1/tables/editor/preview", Map.of("kind", "table", "yaml", TABLE.replace("exits_tasks", "exits_draft")))));
        w.add(list("SQL over a table", post("/api/v1/bi/sql", Map.of("model", "table:bi.exits_tasks", "sql", "SELECT task, estimate FROM exits_tasks"))));
        w.add(list("a model query over a table", post("/api/v1/bi/mq", Map.of("mq", 1, "model", "table:bi.exits_tasks", "select",
                Map.of("fields", List.of("exits_tasks.task", "exits_tasks.estimate"), "measures", List.of())))));
        // a record linked from one the person may see
        w.add(linked("linked entities of a page", get("/api/v1/views/task/" + SHOWN)));
        w.add(linked("a panel that follows a link", studio(VENDOR_BY_LINK, SHOWN)));
        w.add(linked("a panel sourced by id", studio(VENDOR_BY_ID, SHOWN)));
        w.add(linked("raw of the linked record", get("/api/v1/entities/vendor/VND-ACME/raw")));
        return w;
    }

    @BeforeAll
    void people() {
        for (String role : List.of("everything", "acme-only", "no-estimate", "vendors-only")) {
            users.create("test", "u-" + role, new UserService.Profile("u-" + role, "u-" + role + "@example.com", "", Set.of(role, "worker"), true), "Passw0rd!Passw0rd!", false);
        }
        users.create("test", "u-reader", new UserService.Profile("u-reader", "u-reader@example.com", "", Set.of("everything"), true), "Passw0rd!Passw0rd!", false);
        users.create("test", "u-maker", new UserService.Profile("u-maker", "u-maker@example.com", "", Set.of("everything", "worker"), true), "Passw0rd!Passw0rd!", false);
    }

    record Answer(String statuses, boolean ok, String text) {

        /** The answer without what differs from one request to the next: the id asked for, times, durations and made-up ids. */
        String plain(String id) {
            return statuses + " " + text.replace(id, "ID").replace(id.toLowerCase(java.util.Locale.ROOT), "ID").replaceAll("\\d{4}-\\d\\d-\\d\\dT[0-9:.]+Z?", "T")
                    .replaceAll("(?i)(ms|millis|seconds|took|elapsed)\"\\s*:\\s*[0-9.]+", "$1").replaceAll("\\b(th|cm|sh|lp|ds|al|d)[_-][0-9A-Za-z]{6,}", "$1")
                    .replaceAll("[0-9a-f]{8}-[0-9a-f-]{27}", "U").replaceAll("\"timings\":\\{[^}]*}", "");
        }
    }

    private static String fill(String s, String id, JsonNode first, JsonNode last) {
        Matcher m = Pattern.compile("\\{(first|last):([A-Za-z]+)}").matcher(s.replace("{id}", id));
        return m.replaceAll(x -> Matcher.quoteReplacement(("first".equals(x.group(1)) ? first : last).findPath(x.group(2)).asText("none")));
    }

    private Answer ask(Way w, String role, String id) throws Exception {
        List<String> statuses = new ArrayList<>();
        StringBuilder all = new StringBuilder();
        boolean ok = true;
        JsonNode first = JSON.createObjectNode();
        JsonNode last = first;
        for (Ask a : w.asks) {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + fill(a.path, id, first, last).replace("{user}", "u-" + role))).timeout(Duration.ofSeconds(60))
                    .header("Authorization", "Bearer " + (a.by == null ? tokens.mint("u-" + role, List.of(role, "worker"), 600)
                            : tokens.mint("u-" + a.by, List.of("everything", "worker"), 600)));
            HttpRequest.BodyPublisher body = a.body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(fill(JSON.writeValueAsString(a.body), id, first, last).replace("{user}", "u-" + role));
            HttpResponse<InputStream> r = http.send(b.header("Content-Type", "application/json").method(a.method, body).build(), HttpResponse.BodyHandlers.ofInputStream());
            boolean stream = r.headers().firstValue("Content-Type").orElse("").startsWith("text/event-stream");
            String text = text(stream ? some(r.body()) : r.body().readAllBytes());
            statuses.add(String.valueOf(r.statusCode()));
            ok &= r.statusCode() < 300;
            if (a.by == null && !(w.lists && r.statusCode() >= 400)) {       // a refusal may repeat the id the person just asked for
                all.append(text).append('\n');
            }
            last = text.startsWith("{") ? JSON.readTree(text) : JSON.createObjectNode();
            first = first.isEmpty() ? last : first;
        }
        return new Answer(String.join("+", statuses), ok, all.toString());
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
            Answer ruled = ask(w, "acme-only", HIDDEN);
            boolean tells;
            boolean leak;
            if (w.lists) {
                boolean ids = w.secret == HIDDEN_VALUE;
                tells = w.secret.matcher(open.text).find() || ids && open.text.contains(HIDDEN);
                leak = w.secret.matcher(ruled.text).find() || ids && ruled.text.contains(HIDDEN);
            } else {
                tells = !open.plain(HIDDEN).equals(ask(w, "everything", MISSING).plain(MISSING));
                Answer missing = ask(w, "acme-only", MISSING);
                leak = w.secret.matcher(ruled.text).find() || !ruled.plain(HIDDEN).equals(missing.plain(MISSING));
                if (leak) {
                    detail.add(w.name + "\n  hidden : " + cut(ruled.plain(HIDDEN)) + "\n  missing: " + cut(missing.plain(MISSING)));
                }
            }
            Answer value = ask(w, "everything", SHOWN);
            boolean tellsValue = MASKED_VALUE.matcher(value.text).find();
            Answer masked = ask(w, "no-estimate", SHOWN);
            Answer closed = ask(w, "vendors-only", SHOWN);
            boolean leakMask = MASKED_VALUE.matcher(masked.text).find();
            boolean leakKind = MASKED_VALUE.matcher(closed.text).find() || w.lists && w.secret == HIDDEN_VALUE && closed.text.contains(SHOWN);
            keep(w, "control", open, value);
            keep(w, "rule", ruled, ruled);
            keep(w, "mask", masked, masked);
            keep(w, "closed", closed, closed);
            table.add(String.join("\t", w.name, w.asks.get(0).method + " " + w.asks.get(0).path, open.statuses + (tells ? " tells" : " TELLS NOTHING"),
                    ruled.statuses + (leak ? " LEAK" : " ok"), masked.statuses + (leakMask ? " LEAK" : tellsValue ? " ok" : " (no value in the control)"),
                    closed.statuses + (leakKind ? " LEAK" : " ok")));
            if (!tells) {
                detail.add(w.name + "\n  control: " + cut(open.text));
            }
        }
        Path out = Path.of("target", "record-exits.tsv");
        Files.writeString(out, String.join("\n", table) + "\n\n" + String.join("\n", detail) + "\n");
        assertThat(table).as("what leaves: " + out.toAbsolutePath()).noneMatch(l -> l.contains("LEAK") || l.contains("TELLS NOTHING"));
    }

    /** The answers themselves, beside the table: what to read when a way is red. */
    private static void keep(Way w, String who, Answer hidden, Answer shown) throws IOException {
        Path folder = Files.createDirectories(Path.of("target", "record-exits"));
        Files.writeString(folder.resolve(w.name.replaceAll("[^A-Za-z0-9]+", "-") + "." + who + ".txt"), hidden.statuses + "\n" + hidden.text
                + (shown == hidden ? "" : "\n---- " + SHOWN + "\n" + shown.text));
    }

    private static String cut(String s) {
        return s.replace('\n', ' ').substring(0, Math.min(700, s.length()));
    }
}

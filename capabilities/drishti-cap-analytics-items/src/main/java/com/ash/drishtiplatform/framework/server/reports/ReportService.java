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
package com.ash.drishtiplatform.framework.server.reports;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.api.kernel.preview.JobResult;
import com.ash.drishtiplatform.api.kernel.preview.JobSchedule;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.jobs.schedule.Schedules;
import com.ash.drishtiplatform.framework.engine.search.SearchQuery;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Scheduled reports: a saved search, run as its owner (their roles and redaction at run time) on a schedule, delivered
 * as CSV to a folder or posted to an allowed webhook. Kept with the owner's preferences (namespace {@code reports}),
 * with their last runs. A report whose owner is disabled or deleted does not run.
 */
public final class ReportService implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ReportService.class);
    static final String NS = "reports";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("HHmm");
    private final PreferenceStore store;
    private final SearchExport search;
    private final BusinessDates dates;
    private final UserService users;
    private final AuditLog audit;
    private final ReportProperties props;
    private final boolean security;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = com.ash.drishtiplatform.api.pluginkit.DrishtiTools.httpBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
    private final Set<String> running = ConcurrentHashMap.newKeySet();
    /** The job that looks for due reports: every {@code drishti.reports.tick}. */
    public static final String JOB = "host/reports-due";
    /** The node's scheduler, once the sweep is registered on it. */
    private volatile JobService jobs;

    public ReportService(PreferenceStore store, SearchExport search, BusinessDates dates, UserService users, AuditLog audit,
            ReportProperties props, boolean security) {
        this.store = store;
        this.search = search;
        this.dates = dates;
        this.users = users;
        this.audit = audit;
        this.props = props;
        this.security = security;
    }

    /**
     * Registers the look for due reports on the node's scheduler (Drishti Jobs): every {@code drishti.reports.tick}, measured from the end of
     * a look, the first one tick after the start. A look starts each due report on its own thread and ends; each report records its own run.
     * Where it runs follows where reports are kept: with a store every node shares (one PostgreSQL identity database) the look runs on one
     * node of the cluster, the owner of the job (a failover moves it), so a report is delivered once; with a store of each node's own (SQLite,
     * where a report lives on the node it was saved on) each node looks at its own. Nothing when reports are off.
     *
     * @param sharedStore whether every node of the cluster reads the same reports
     */
    public void scheduleOn(JobService scheduler, boolean sharedStore) {
        if (!props.enabled() || scheduler == null) {
            return;
        }
        scheduler.register(definition(props, sharedStore), ctx -> JobResult.ok(tick() + " due"));
        this.jobs = scheduler;
    }

    /** The look's job: on one node of the cluster when the store is shared, else on each node. */
    static JobDefinition definition(ReportProperties props, boolean sharedStore) {
        return JobDefinition.hostChore(JOB, "Scheduled reports: start the due ones", JobSchedule.every(props.tick()), JobDefinition.Target.host("reports-due"),
                sharedStore ? JobDefinition.Where.CLUSTER_ONCE : JobDefinition.Where.EVERY_NODE);
    }

    public List<JsonNode> of(String owner) {
        List<JsonNode> out = new ArrayList<>();
        store.keys(owner, NS).forEach(k -> store.get(owner, NS, k).ifPresent(out::add));
        return out;
    }

    public Optional<JsonNode> get(String owner, String name) {
        return store.get(owner, NS, name);
    }

    /**
     * Saves a report: {@code {"query": "TRD where mtm < -1000000", "schedule": "business-days 18:30", "deliver": "folder",
     * "webhook": "https://…", "date": "today" | "previous", "format": "csv" | "jsonl", "enabled": true}}. Its run history is kept. The format of
     * the delivery: {@code csv} (the default) or {@code jsonl} (one entity a line, docs/guides/DATA_GUIDE.md; a webhook gets {@code application/jsonl},
     * a folder a {@code .jsonl} file).
     */
    public JsonNode save(String owner, String name, JsonNode body) {
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9 ._-]{0,63}")) {
            throw bad("a report's name is 1-64 letters, digits, spaces, dots, dashes or underscores");
        }
        String query = body.path("query").asText("").trim();
        SearchQuery picked;
        try {
            picked = SearchQuery.pick(query);
        } catch (RuntimeException e) {
            throw bad("the query does not parse: " + e.getMessage());
        }
        // a scheduled report delivers rows: never of data held in memory only (docs/architecture/DATA_ARCHITECTURE.md section 8; only downloads leave)
        com.ash.drishtiplatform.framework.server.security.RetentionHolder.current().require(com.ash.drishtiplatform.lake.memory.Retention.Sink.REPORT,
                java.util.List.of(picked.head()), "This report");
        String schedule = body.path("schedule").asText("");
        try {
            Schedules.parse(schedule, Schedules.Dialect.REPORT);
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
        String deliver = body.path("deliver").asText("folder");
        String webhook = body.path("webhook").asText("");
        if (!deliver.equals("folder") && !deliver.equals("webhook")) {
            throw bad("deliver is folder or webhook (email needs SMTP settings, not configured on this server)");
        }
        if (deliver.equals("webhook") && !props.webhookAllowed(webhook)) {
            throw bad("this webhook is not allowed: an administrator lists allowed URL prefixes in drishti.reports.webhooks");
        }
        String date = body.path("date").asText("today");
        if (!date.equals("today") && !date.equals("previous")) {
            throw bad("date is today or previous (the business day before)");
        }
        String format = body.path("format").asText("csv").trim().toLowerCase(java.util.Locale.ROOT);
        if (!format.equals("csv") && !format.equals("jsonl")) {
            throw bad("format is csv or jsonl (one entity a line)");
        }
        Optional<JsonNode> old = store.get(owner, NS, name);
        if (old.isEmpty() && store.keys(owner, NS).size() >= props.perUser()) {
            throw bad("at most " + props.perUser() + " reports per person");
        }
        ObjectNode r = json.createObjectNode().put("name", name).put("owner", owner).put("query", query).put("schedule", schedule.trim())
                .put("deliver", deliver).put("webhook", deliver.equals("webhook") ? webhook : "").put("date", date).put("format", format)
                .put("enabled", body.path("enabled").asBoolean(true));
        r.put("nextRun", nextRun(r, Instant.now()));
        r.set("runs", old.<JsonNode>map(o -> o.path("runs").deepCopy()).orElse(json.createArrayNode()));
        store.put(owner, NS, name, r);
        audit.record(owner, "report.save", "report/" + owner + "/" + name, query + " · " + schedule);
        return r;
    }

    public boolean delete(String owner, String name) {
        boolean gone = store.delete(owner, NS, name);
        if (gone) {
            audit.record(owner, "report.delete", "report/" + owner + "/" + name, "");
        }
        return gone;
    }

    /** Runs a report now (by hand or when due) and records the run; returns the run. */
    public JsonNode run(String owner, String name, String trigger) {
        JsonNode r = get(owner, name).orElseThrow(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no report '" + name + "'"));
        String key = owner + "\u001f" + name;
        if (!running.add(key)) {
            throw bad("'" + name + "' is already running");
        }
        ObjectNode run = json.createObjectNode().put("at", Instant.now().toString()).put("trigger", trigger);
        try {
            com.ash.drishtiplatform.framework.server.security.RetentionHolder.current().require(com.ash.drishtiplatform.lake.memory.Retention.Sink.REPORT,
                    java.util.List.of(SearchQuery.pick(r.path("query").asText()).head()), "This report");
            Principal who = principal(owner);
            LocalDate day = r.path("date").asText().equals("previous") ? dates.calendar().previous(dates.current()) : dates.current();
            boolean jsonl = "jsonl".equals(r.path("format").asText("csv"));
            String body = jsonl ? search.jsonl(r.path("query").asText(), AsOf.of(day), who) : search.csv(r.path("query").asText(), AsOf.of(day), who);
            int rows = jsonl ? (int) body.chars().filter(c -> c == '\n').count() : Math.max(0, body.split("\r\n", -1).length - 2);
            run.put("businessDate", day.toString()).put("rows", rows).put("bytes", body.getBytes(StandardCharsets.UTF_8).length);
            run.put("target", deliver(r, owner, name, day, body, jsonl)).put("status", "ok");
        } catch (RuntimeException | IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            run.put("status", "failed").put("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            LOG.warn("report {} of {} failed: {}", name, owner, e.toString());
        } finally {
            running.remove(key);
        }
        record(owner, name, run);
        audit.record(owner, "report.run", "report/" + owner + "/" + name, run.path("status").asText() + " · " + trigger);
        return run;
    }

    private void record(String owner, String name, ObjectNode run) {
        get(owner, name).ifPresent(cur -> {                   // the report may have changed or gone while it ran
            ObjectNode r = cur.deepCopy();
            ArrayNode runs = json.createArrayNode().add(run);
            cur.path("runs").forEach(x -> {
                if (runs.size() < props.keepRuns()) {
                    runs.add(x);
                }
            });
            r.set("runs", runs);
            r.put("nextRun", nextRun(r, Instant.now()));
            store.put(owner, NS, name, r);
        });
    }

    private String deliver(JsonNode r, String owner, String name, LocalDate day, String body, boolean jsonl) throws IOException, InterruptedException {
        if (r.path("deliver").asText().equals("webhook")) {
            String url = r.path("webhook").asText();
            if (!props.webhookAllowed(url)) {                  // the allow-list may have changed since it was saved
                throw new IllegalStateException("the webhook is no longer allowed");
            }
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                    .header("Content-Type", (jsonl ? com.ash.drishtiplatform.framework.server.dist.JsonlWriter.MEDIA_TYPE : "text/csv") + "; charset=utf-8")
                    .header("X-Drishti-Report", name).header("X-Drishti-Owner", owner)
                    .header("X-Drishti-Business-Date", day.toString()).POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
            HttpResponse<Void> res = http.send(req, HttpResponse.BodyHandlers.discarding());
            if (res.statusCode() / 100 != 2) {
                throw new IllegalStateException("the webhook answered " + res.statusCode());
            }
            return url;
        }
        String safe = name.replaceAll("[^A-Za-z0-9._-]", "_");
        Path dir = Path.of(props.folder()).toAbsolutePath().normalize().resolve(owner).resolve(safe);
        Files.createDirectories(dir);
        Path file = dir.resolve(safe + "-" + day + "-" + ZonedDateTime.now(dates.zone()).format(STAMP) + (jsonl ? ".jsonl" : ".csv"));
        Path tmp = com.ash.drishtiplatform.framework.common.TempFiles.createFile(dir, "report-", ".part");
        Files.writeString(tmp, body, StandardCharsets.UTF_8);
        com.ash.drishtiplatform.api.pluginkit.FileReplace.atomically(tmp, file);
        return file.toString();
    }

    /** The owner as they are now: a disabled or deleted owner's reports do not run. */
    private Principal principal(String owner) {
        var u = users.find(owner);
        if (u.isPresent()) {
            if (!u.get().enabled()) {
                throw new IllegalStateException(owner + " is disabled");
            }
            return new Principal(owner, List.copyOf(u.get().roles()));
        }
        if (security) {
            throw new IllegalStateException(owner + " no longer exists");
        }
        return new Principal(owner, List.of());                // security off: roles are not checked
    }

    private String nextRun(JsonNode r, Instant after) {
        if (!r.path("enabled").asBoolean(true)) {
            return null;
        }
        ZonedDateTime next = Schedules.parse(r.path("schedule").asText(), Schedules.Dialect.REPORT).next(after.atZone(dates.zone()), dates.zone(), dates.calendar());
        return next == null ? null : next.toInstant().toString();
    }

    /** Starts every enabled report that is due, each on its own virtual thread; returns how many it started. */
    int tick() {
        java.util.concurrent.atomic.AtomicInteger started = new java.util.concurrent.atomic.AtomicInteger();
        try {
            Instant now = Instant.now();
            for (String owner : store.users()) {
                for (String name : store.keys(owner, NS)) {
                    store.get(owner, NS, name).ifPresent(r -> {
                        String next = r.path("nextRun").asText(null);
                        if (r.path("enabled").asBoolean(true) && next != null && !Instant.parse(next).isAfter(now)
                                && !running.contains(owner + "\u001f" + name)) {
                            Thread.ofVirtual().name("drishti-report-" + name).start(() -> run(owner, name, "schedule"));
                            started.incrementAndGet();
                        }
                    });
                }
            }
        } catch (RuntimeException e) {
            LOG.warn("report scheduler: {}", e.toString());
        }
        return started.get();
    }

    private static DrishtiException bad(String message) {
        return new DrishtiException(ErrorCode.BAD_REQUEST, message);
    }

    @Override
    public void close() {
        JobService j = jobs;
        if (j != null) {
            j.remove(JOB);
        }
    }
}

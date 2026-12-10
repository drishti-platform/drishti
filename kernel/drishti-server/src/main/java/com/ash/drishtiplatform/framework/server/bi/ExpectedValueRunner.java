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
package com.ash.drishtiplatform.framework.server.bi;

import com.ash.drishtiplatform.framework.common.Branding;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.bi.BiStore;
import com.ash.drishtiplatform.framework.server.bi.dataset.DatasetParser;
import com.ash.drishtiplatform.framework.server.bi.dataset.ExpectedValue;
import com.ash.drishtiplatform.framework.server.bi.mq.QueryResult;
import com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter;
import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.framework.server.bi.report.BiReportService;
import com.ash.drishtiplatform.framework.server.bi.report.Report;
import com.ash.drishtiplatform.framework.server.bi.report.ReportParser;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetService;

/**
 * Runs the expected values ({@link ExpectedValue}) of a report or a dataset (docs/guides/bi/README.md › Reports: the YAML, the visuals and how they behave, section 14): Check shows each as passed, failed or
 * could-not-run, and publishing refuses a failing one unless a bi-admin forces it. A test runs <em>as a role</em>: its own {@code role:}, else the one the person
 * chose, else the person's own roles; so the figure is what a reader with that role's row rules and masks sees. A person may run as a role they hold; a
 * bi-steward (or bi-admin) as any. The load of the report and dataset is the caller's; only the query is the role's.
 */
public final class ExpectedValueRunner {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** What one test came to. {@code status} is {@code pass}, {@code fail} or {@code error} (it could not be run: the message says why). */
    public record Outcome(String name, String kind, String target, String expect, Double actual, String status, String message, String role) {

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", name);
            m.put("kind", kind);
            m.put("target", target);
            m.put("expect", expect);
            m.put("actual", actual);
            m.put("status", status);
            m.put("message", message);
            m.put("role", role);
            return m;
        }
    }

    /** All the tests of an item. */
    public record Run(String item, String kind, String role, List<Outcome> outcomes) {

        public long count(String status) {
            return outcomes.stream().filter(o -> o.status().equals(status)).count();
        }

        public boolean ok() {
            return outcomes.stream().allMatch(o -> o.status().equals("pass"));
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("item", item);
            m.put("kind", kind);
            m.put("role", role);
            m.put("total", outcomes.size());
            m.put("passed", count("pass"));
            m.put("failed", count("fail"));
            m.put("errors", count("error"));
            m.put("ok", ok());
            m.put("results", outcomes.stream().map(Outcome::toMap).toList());
            return m;
        }
    }

    private final BiService bi;
    private final DatasetService datasets;
    private final BiReportService reports;
    private final AuditLog audit;

    /** Runs a Drishti SQL statement over a model as a reader, for a model's {@code tests: [{ sql, expect }]} (set by the SQL module). */
    public interface SqlTests {
        QueryResult run(Principal as, String model, String sql);
    }

    private volatile SqlTests sqlTests;

    public void sqlTests(SqlTests t) {
        this.sqlTests = t;
    }

    /**
     * Runs a Drishti SQL statement over the implicit model of a {@code rachana: 2} dataset's text ({@code model} null), or over a model named by reference
     * ({@code dataset:<name>}, for the other side of a references-exist test), as a reader (set by the SQL module).
     */
    public interface DatasetTests {
        QueryResult run(Principal as, String body, String model, String sql);
    }

    private volatile DatasetTests datasetTests;

    public void datasetTests(DatasetTests t) {
        this.datasetTests = t;
    }

    public ExpectedValueRunner(BiService bi, DatasetService datasets, BiReportService reports, AuditLog audit) {
        this.bi = bi;
        this.datasets = datasets;
        this.reports = reports;
        this.audit = audit;
    }

    /**
     * Runs the tests of a stored report or dataset (or of {@code yaml}, the draft text a designer holds, for a report).
     *
     * @param role the role to run the tests without one of their own as; blank: the caller's own roles
     */
    /** The kinds that carry tests: a report, a table of the layer (or a stored dataset item holding one) and a model. */
    private static final java.util.Set<String> TESTED = java.util.Set.of("report", "table", "dataset", "model");

    public Run run(Principal p, String id, String yaml, String role) {
        BiStore.Item item = bi.readableItem(p, id);
        if (!TESTED.contains(item.kind())) {
            throw new DrishtiException(ErrorCode.BI_INVALID, "only a report, a table or a model has tests, not a " + item.kind());
        }
        if (yaml != null && !"report".equals(item.kind())) {
            bi.requirePower(p, BiAccess.AUTHOR);
        }
        String body = yaml != null ? yaml : bi.bodyFor(p, item);
        Run out = new Run(id, item.kind(), role == null || role.isBlank() ? null : role, run(p, item, body, yaml != null, role));
        audit.record(p.user(), "bi-tests-run", id, out.count("pass") + " passed, " + out.count("fail") + " failed, " + out.count("error") + " could not run"
                + (role == null || role.isBlank() ? "" : " as " + role));
        return out;
    }

    /**
     * What would stop a publish: one line per test that fails or cannot run, each as its own role or the publisher's. Empty when the item has no tests or all pass.
     */
    public List<String> failures(Principal p, BiStore.Item item) {
        if (!TESTED.contains(item.kind()) || item.body().isBlank()) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        for (Outcome o : run(p, item, item.body(), false, null)) {
            if (!o.status().equals("pass")) {
                lines.add(o.name() + ": " + (o.status().equals("fail") ? "expected " + o.expect() + ", got " + (o.actual() == null ? "nothing" : trim(o.actual())) : o.message()));
            }
        }
        return lines;
    }

    private List<Outcome> run(Principal p, BiStore.Item item, String body, boolean draftText, String chosen) {
        List<Outcome> out = new ArrayList<>();
        if ("model".equals(item.kind())) {
            com.ash.drishtiplatform.framework.server.bi.layer.ModelDefParser.Result r = com.ash.drishtiplatform.framework.server.bi.layer.ModelDefParser.parse(body);
            if (r.model() == null) {
                throw new DrishtiException(ErrorCode.LAYER_MODEL_INVALID, "the model has errors: " + r.firstError());
            }
            String ref = r.model().name() + "@" + Math.max(1, r.model().major());
            for (com.fasterxml.jackson.databind.JsonNode t : r.model().tests()) {
                if (t.has("sql")) {
                    out.add(sqlTest(p, ref, t, chosen));
                }
            }
            return out;
        }
        if (("dataset".equals(item.kind()) || "table".equals(item.kind())) && com.ash.drishtiplatform.framework.server.bi.layer.DatasetDefParser.isTable(body)) {
            return new LayerDatasetTests(this, datasetTests).run(p, body, chosen);       // the model layer's data tests (ARCHITECTURE.md §28 › The model layer: the specification of wave W1, section 1.8)
        }
        if ("dataset".equals(item.kind())) {
            DatasetParser.Result r = DatasetParser.parse(body);
            if (r.dataset() == null) {
                throw new DrishtiException(ErrorCode.DATASET_INVALID, "the dataset has errors: " + r.firstError());
            }
            for (ExpectedValue t : r.dataset().tests()) {
                out.add(datasetTest(p, item, t, chosen));
            }
            return out;
        }
        ReportParser.Result r = ReportParser.parse(body);
        Report report = r.report();
        if (report == null) {
            throw new DrishtiException(ErrorCode.REPORT_INVALID, "the report has errors: " + r.firstError());
        }
        for (ExpectedValue t : report.tests()) {
            out.add(reportTest(p, item, report, draftText ? body : null, t, chosen));
        }
        return out;
    }

    // ---- one test ----------------------------------------------------------------------------------------------------

    private Outcome datasetTest(Principal p, BiStore.Item item, ExpectedValue t, String chosen) {
        String role = roleOf(t, chosen);
        try {
            Principal as = as(p, role);
            ModelQuery q = new ModelQuery(t.by(), List.of(t.measure()), filters(t), date(t), date(t), List.of(), 5000, "auto");
            QueryResult r = datasets.ask(as, item, q, false);
            return judge(t, "measure", t.measure(), r, t.measure(), role);
        } catch (DrishtiException e) {
            return new Outcome(t.label(), "measure", t.measure(), t.expectText(), null, "error", e.getMessage(), role);
        }
    }

    private Outcome reportTest(Principal p, BiStore.Item item, Report report, String yaml, ExpectedValue t, String chosen) {
        String role = roleOf(t, chosen);
        String kind = t.visual() != null ? "visual" : "measure";
        String target = t.visual() != null ? t.visual() : t.measure();
        try {
            Principal as = as(p, role);
            if (t.visual() == null) {
                BiReportService.Base home = reports.target(p, item.id(), yaml);
                ModelQuery q = new ModelQuery(t.by(), List.of(t.measure()), filters(t), date(t), date(t), List.of(), 5000, "auto");
                return judge(t, kind, target, datasets.ask(as, home.dsItem(), q, false), t.measure(), role);
            }
            Report.Page page = report.pages().stream().filter(x -> x.visual(t.visual()) != null).findFirst().orElseThrow(
                    () -> new DrishtiException(ErrorCode.REPORT_STATE, "the report has no visual '" + t.visual() + "'"));
            ObjectNode state = JSON.createObjectNode();
            var carry = state.putArray("carry");
            for (ExpectedValue.Cond c : t.filters()) {
                ObjectNode n = carry.addObject();
                n.put("field", c.field());
                n.put("op", c.op());
                var vs = n.putArray("values");
                c.values().forEach(v -> vs.add(String.valueOf(v)));
            }
            if (t.date() != null) {
                state.putObject("dates").put("from", t.date()).put("to", t.date());
            }
            BiReportService.Base b = reports.base(p, item.id(), yaml, page.id(), t.visual(), state);
            if (b.query().measures().isEmpty()) {
                throw new DrishtiException(ErrorCode.REPORT_VISUAL, "the visual '" + t.visual() + "' asks for no measure, so it shows no number");
            }
            String column = t.column() != null ? t.column() : b.query().measures().get(0);
            return judge(t, kind, target, datasets.ask(as, b.dsItem(), b.query(), false), column, role);
        } catch (DrishtiException e) {
            return new Outcome(t.label(), kind, target, t.expectText(), null, "error", e.getMessage(), role);
        }
    }

    /** A model's {@code { sql, expect, tolerance, row, column, role }}: the statement answered as the role, one figure read and compared. */
    private Outcome sqlTest(Principal p, String model, com.fasterxml.jackson.databind.JsonNode node, String chosen) {
        String text = node.path("sql").asText("");
        ObjectNode copy = ((ObjectNode) node).deepCopy();
        copy.remove("sql");
        copy.put("measure", "SQL");
        List<ExpectedValue.Problem> problems = new ArrayList<>();
        List<ExpectedValue> parsed = ExpectedValue.parse(JSON.createArrayNode().add(copy), "tests", false, problems);
        if (parsed.isEmpty()) {
            return new Outcome(node.path("name").asText(text), "sql", text, "", null, "error", problems.isEmpty() ? "the test is not valid" : problems.get(0).message(), null);
        }
        ExpectedValue t = parsed.get(0);
        String role = roleOf(t, chosen);
        String label = t.name() != null && !t.name().isBlank() ? t.name() : text;
        ExpectedValue named = new ExpectedValue(label, null, null, List.of(), t.row(), t.column(), List.of(), null, t.expect(), t.min(), t.max(), t.absolute(), t.percent(), t.role());
        if (sqlTests == null) {
            return new Outcome(label, "sql", text, t.expectText(), null, "error", Branding.sqlName() + " is not available on this server", role);
        }
        try {
            QueryResult r = sqlTests.run(as(p, role), model, text);
            String column = t.column() != null ? t.column() : r.columns().stream().filter(c -> c.kind() != ArrowIpcWriter.Kind.TEXT).map(ArrowIpcWriter.Column::name).findFirst()
                    .orElse(r.columns().isEmpty() ? "" : r.columns().get(0).name());
            return judge(named, "sql", text, r, column, role);
        } catch (RuntimeException e) {
            return new Outcome(label, "sql", text, t.expectText(), null, "error", e.getMessage(), role);
        }
    }

    /** Picks the figure out of the answer and compares it. */
    static Outcome judge(ExpectedValue t, String kind, String target, QueryResult r, String column, String role) {
        ArrowIpcWriter.Column col = r.columns().stream().filter(c -> c.name().equals(column)).findFirst().orElse(null);
        if (col == null) {
            return new Outcome(t.label(), kind, target, t.expectText(), null, "error", "the answer has no column '" + column + "' (columns: "
                    + String.join(", ", r.columns().stream().map(ArrowIpcWriter.Column::name).toList()) + ")", role);
        }
        if (r.meta().masked().contains(column)) {
            return new Outcome(t.label(), kind, target, t.expectText(), null, "error", "'" + column + "' is masked for " + (role == null ? "you" : "the role " + role) + ": a masked figure cannot be checked", role);
        }
        int at = -1;
        if (!t.row().isEmpty()) {
            for (int i = 0; i < r.rows() && at < 0; i++) {
                boolean all = true;
                for (Map.Entry<String, Object> e : t.row().entrySet()) {
                    ArrowIpcWriter.Column rc = r.columns().stream().filter(c -> c.name().equals(e.getKey())).findFirst().orElse(null);
                    all &= rc != null && same(rc.values()[i], e.getValue());
                }
                at = all ? i : -1;
            }
            if (at < 0) {
                return new Outcome(t.label(), kind, target, t.expectText(), null, "fail", "no row with " + t.row(), role);
            }
        } else if (r.rows() == 1) {
            at = 0;
        } else if (r.rows() == 0) {
            return new Outcome(t.label(), kind, target, t.expectText(), null, "fail", "the answer has no rows", role);
        } else {
            return new Outcome(t.label(), kind, target, t.expectText(), null, "error", "the answer has " + r.rows() + " rows: say which one with row: { field: value }, or leave by: out", role);
        }
        Object v = col.values()[at];
        if (!(v instanceof Number n)) {
            return new Outcome(t.label(), kind, target, t.expectText(), null, "fail", "the figure is empty", role);
        }
        double actual = n.doubleValue();
        boolean ok = t.passes(actual);
        return new Outcome(t.label(), kind, target, t.expectText(), actual, ok ? "pass" : "fail", ok ? "" : "expected " + t.expectText() + ", got " + trim(actual), role);
    }

    private static boolean same(Object cell, Object want) {
        if (cell instanceof Number a && want instanceof Number b) {
            return Math.abs(a.doubleValue() - b.doubleValue()) < 1e-9;
        }
        return String.valueOf(cell).equals(String.valueOf(want));
    }

    static String trim(double d) {
        return d == Math.rint(d) && Math.abs(d) < 1e15 ? String.valueOf((long) d) : String.valueOf(Math.round(d * 1e6) / 1e6);
    }

    // ---- the role ----------------------------------------------------------------------------------------------------

    static String roleOf(ExpectedValue t, String chosen) {
        return t.role() != null && !t.role().isBlank() ? t.role() : chosen == null || chosen.isBlank() ? null : chosen;
    }

    /** The reader a test runs as: the caller, or the caller carrying only {@code role}, which they must hold (a bi-steward may run as any). */
    Principal as(Principal p, String role) {
        if (role == null) {
            return p;
        }
        if (!p.roles().contains(role) && !bi.has(p, BiAccess.STEWARD)) {
            throw new DrishtiException(ErrorCode.BI_FORBIDDEN, p.user() + " does not hold the role '" + role + "', so cannot check as it (a bi-steward can check as any role)");
        }
        return new Principal(p.user(), List.of(role), p.embedApp());
    }

    private static List<ModelQuery.Filter> filters(ExpectedValue t) {
        return t.filters().stream().map(c -> new ModelQuery.Filter(c.field(), c.op(), c.values())).toList();
    }

    private static LocalDate date(ExpectedValue t) {
        return t.date() == null ? null : LocalDate.parse(t.date());
    }
}

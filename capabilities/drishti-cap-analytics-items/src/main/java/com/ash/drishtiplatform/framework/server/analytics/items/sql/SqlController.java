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
package com.ash.drishtiplatform.framework.server.analytics.items.sql;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.common.Branding;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.analytics.host.sql.DsqlException;
import com.ash.drishtiplatform.framework.server.analytics.host.sql.SqlService;
import com.ash.drishtiplatform.framework.server.analytics.items.DatasetController;
import com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter;
import com.ash.drishtiplatform.framework.server.items.ItemAccess;
import com.ash.drishtiplatform.framework.server.items.ItemService;
import com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog;
import com.ash.drishtiplatform.framework.server.model.mq.MqBound;
import com.ash.drishtiplatform.framework.server.model.mq.MqException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Drishti SQL over HTTP (docs/guides/API_REFERENCE.md, Drishti SQL, docs/guides/API_REFERENCE.md "Drishti SQL"): {@code POST /bi/sql} answers one read-only statement over a model as the
 * caller ({@code json}, {@code csv} or {@code arrow}; {@code EXPLAIN SELECT ...} answers the plan), {@code POST /bi/sql/validate} checks it without reading
 * data. Free querying needs read on the model (as {@code /bi/mq} does); every statement is audited as {@code bi-sql} with its text.
 */
@RestController
@RequestMapping("/api/v1/bi/sql")
public class SqlController {

    private static final int AUDIT_TEXT = 500;

    private final ItemService bi;
    private final ModelCatalog catalog;
    private final SqlService sql;
    private final AuditLog audit;
    private final org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.analytics.host.runs.RunSources> runs;

    public SqlController(ItemService bi, ModelCatalog catalog, SqlService sql, AuditLog audit,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.analytics.host.runs.RunSources> runs) {
        this.runs = runs;
        this.bi = bi;
        this.catalog = catalog;
        this.sql = sql;
        this.audit = audit;
    }

    /**
     * Body {@code {model, sql, format?}}: the answer (or the plan, for {@code EXPLAIN}); a refusal is {@code 422} with the code, {@code fix} and position.
     * {@code format}: {@code json} (the default), {@code csv}, {@code jsonl} (one row a line, the column names as keys;
     * docs/guides/DATA_GUIDE.md) or {@code arrow}. csv and jsonl answer at once (never as a run).
     */
    @PostMapping
    public ResponseEntity<?> run(@RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p,
            @org.springframework.web.bind.annotation.RequestHeader(value = "Prefer", required = false) String prefer) {
        bi.requirePower(p, ItemAccess.BI);
        enabled();
        String model = text(body, "model");
        String statement = text(body, "sql");
        String format = body.get("format") == null ? "json" : String.valueOf(body.get("format"));
        com.ash.drishtiplatform.framework.server.analytics.host.runs.RunSources r = runs == null ? null : runs.getIfAvailable();
        if (r != null && r.async(prefer) && !"csv".equalsIgnoreCase(format) && !"jsonl".equalsIgnoreCase(format) && !statement.strip().toUpperCase(java.util.Locale.ROOT).startsWith("EXPLAIN")) {
            audit.record(p.user(), "bi-sql", model, "run: " + (statement.length() > AUDIT_TEXT ? statement.substring(0, AUDIT_TEXT) + "..." : statement));
            return com.ash.drishtiplatform.framework.server.analytics.items.runs.RunsController.submit(r, r.sql(p, model, statement, Boolean.TRUE.equals(body.get("interaction")),
                    body.get("supersedes") == null ? null : String.valueOf(body.get("supersedes")), null), prefer, format, p,
                    Boolean.TRUE.equals(body.get("confirm")), body.get("confirmToken") == null ? null : String.valueOf(body.get("confirmToken")));
        }
        MqBound b = catalog.bind(p, model);
        SqlService.Compiled c;
        try {
            c = sql.compile(b, model, statement);
        } catch (DsqlException e) {
            throw e.toMq();
        }
        audit.record(p.user(), "bi-sql", model, (c.explain() ? "EXPLAIN " : "") + c.shape() + ": " + (statement.length() > AUDIT_TEXT ? statement.substring(0, AUDIT_TEXT) + "..."
                : statement));
        if (c.explain()) {
            return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(sql.explain(b, c));
        }
        SqlService.Answer a = sql.run(b, c);
        return switch (format.toLowerCase(java.util.Locale.ROOT)) {
            case "json" -> ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(a.body());
            case "csv" -> ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv; charset=utf-8")).header(HttpHeaders.CACHE_CONTROL, "no-store")
                    .body(csv(a).getBytes(StandardCharsets.UTF_8));
            case "jsonl" -> ResponseEntity.ok().contentType(MediaType.parseMediaType(com.ash.drishtiplatform.framework.server.dist.JsonlWriter.MEDIA_TYPE + "; charset=utf-8"))
                    .header(HttpHeaders.CACHE_CONTROL, "no-store").header("X-Bi-Rows", Integer.toString(a.rows()))
                    .body(jsonl(a));
            case "arrow" -> ResponseEntity.ok().contentType(MediaType.parseMediaType(DatasetController.ARROW)).header(HttpHeaders.CACHE_CONTROL, "no-store")
                    .header("X-Bi-Rows", Integer.toString(a.rows())).body(ArrowIpcWriter.stream(a.columns(), a.rows()));
            default -> throw new MqException(MqException.Problem.of("DRS-9150", "format", "format is json, csv, jsonl or arrow"));
        };
    }

    /** Body {@code {model, sql}}: {@code valid}, the shape, the model queries, the output columns and the plan, or the problems; always {@code 200}. */
    @PostMapping("/validate")
    public Map<String, Object> validate(@RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        bi.requirePower(p, ItemAccess.BI);
        enabled();
        String model = text(body, "model");
        return sql.validate(catalog.bind(p, model), model, text(body, "sql"));
    }

    private void enabled() {
        if (!sql.properties().enabled()) {
            throw new DrishtiException(ErrorCode.BI_OFF, Branding.sqlName() + " is switched off on this server (drishti.analytics.sql.enabled)");
        }
    }

    private static String text(Map<String, Object> body, String key) {
        Object v = body == null ? null : body.get(key);
        if (v == null || String.valueOf(v).isBlank()) {
            throw new MqException(MqException.Problem.of("model".equals(key) ? "DRS-9151" : "DRS-9170", key, "model".equals(key)
                    ? "the model the statement reads: name@major, or table:<name>" : "the statement: SELECT ... FROM <alias> ..."));
        }
        return String.valueOf(v);
    }

    /** RFC 4180 CSV: a header of the column names, then the rows. */
    @SuppressWarnings("unchecked")
    static String csv(SqlService.Answer a) {
        StringBuilder b = new StringBuilder();
        List<Map<String, Object>> cols = (List<Map<String, Object>>) a.body().get("columns");
        b.append(String.join(",", cols.stream().map(c -> cell(c.get("name"))).toList())).append("\r\n");
        for (List<Object> r : (List<List<Object>>) a.body().get("rows")) {
            b.append(String.join(",", r.stream().map(SqlController::cell).toList())).append("\r\n");
        }
        return b.toString();
    }

    /** JSON Lines: one object per row, the column names as keys. */
    @SuppressWarnings("unchecked")
    static byte[] jsonl(SqlService.Answer a) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        List<String> names = ((List<Map<String, Object>>) a.body().get("columns")).stream().map(c -> String.valueOf(c.get("name"))).toList();
        for (List<Object> r : (List<List<Object>>) a.body().get("rows")) {
            Map<String, Object> line = new java.util.LinkedHashMap<>();
            for (int i = 0; i < names.size(); i++) {
                line.put(names.get(i), i < r.size() ? r.get(i) : null);
            }
            out.writeBytes(com.ash.drishtiplatform.framework.server.dist.JsonlWriter.line(line).getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    private static String cell(Object v) {
        if (v == null) {
            return "";
        }
        String s = String.valueOf(v);
        return com.ash.drishtiplatform.tools.csv.CsvWriter.quote(s, ',');
    }
}

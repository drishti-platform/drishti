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
package com.ash.drishtiplatform.framework.server.pivot;

import com.ash.drishtiplatform.framework.server.analytics.host.pivot.KindSources;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotInline;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotSessions;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotViews;
import com.ash.drishtiplatform.framework.engine.pivot.PivotProperties;
import com.ash.drishtiplatform.api.analytics.preview.CellKey;
import com.ash.drishtiplatform.engines.analytics.core.PivotCore;
import com.ash.drishtiplatform.api.analytics.preview.PivotView;
import com.ash.drishtiplatform.engines.analytics.export.PivotExport;
import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The pivot engine's API, {@code /api/v1/pivot} (rupaka/PIVOT.md, API_REFERENCE.md "Pivot"): sources and their catalogues, a view's answer, the
 * scan estimate, a node opened lazily, two dates compared, a cell by reference, a cell's member rows, provenance, saved and shared views,
 * and exports (xlsx with outline and formulas only where a measure adds up, CSV, Arrow, the definition as YAML). Every figure comes from the
 * analytics engine ({@code engine-analytics}); entitlements and masks apply before aggregation (the providers read only what the person may see). Every
 * view run and every export is audited, never with its values.
 */
@RestController
@RequestMapping("/api/v1/pivot")
public class PivotController implements PivotSessions {

    /** The command word. */
    public static final String WORD = PivotInline.WORD;
    private static final Pattern FIELD = Pattern.compile("[A-Za-z_][A-Za-z0-9_.]*(?![A-Za-z0-9_.]*\\()");
    private static final Pattern REF = Pattern.compile("pivot://([^/]+)/([^@/]+)(?:@(\\d+))?/([^\\[]+)\\[(.*)]");

    private final PivotCore core;
    private final PivotViews views;
    private final PivotProperties props;
    private final AuditLog audit;
    private final PivotInline door;
    private final KindSources kinds;
    private final com.ash.drishtiplatform.framework.server.security.Entitlements entitlements;
    private final com.ash.drishtiplatform.framework.engine.source.SourceRegistry registry;

    private com.ash.drishtiplatform.framework.server.data.InternalOnlyExits exits;

    /** The exits a live lookup's answer may not leave by: an export of a lookup cache kind waits for the terms acknowledgement. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void exits(com.ash.drishtiplatform.framework.server.data.InternalOnlyExits exits) {
        this.exits = exits;
    }

    public PivotController(PivotCore core, PivotViews views, PivotProperties props, AuditLog audit, PivotInline door, KindSources kinds,
            com.ash.drishtiplatform.framework.server.security.Entitlements entitlements,
            com.ash.drishtiplatform.framework.engine.source.SourceRegistry registry) {
        this.registry = registry;
        this.door = door;
        this.kinds = kinds;
        this.entitlements = entitlements;
        this.core = core;
        this.views = views;
        this.props = props;
        this.audit = audit;
    }

    @Override
    public Viewer on(Principal p) {
        return door.on(p);
    }

    /** The view of a body: {@code {"view": {...}}}, {@code {"view": "owner/name"}} (a saved view), or the view itself. */
    @SuppressWarnings("unchecked")
    @Override
    public PivotView view(Principal p, Map<String, Object> body) {
        Object v = body == null ? null : body.get("view");
        if (v instanceof String id) {
            return views.open(p, id);
        }
        if (v instanceof Map<?, ?> m) {
            return PivotView.parse((Map<String, Object>) m);
        }
        return PivotView.parse(body);
    }

    private void audited(Principal p, String action, PivotView v, String extra) {
        audit.record(p.user(), action, v.source(), "rows=" + v.rows() + "; columns=" + v.columns() + "; values="
                + v.values().stream().map(PivotView.Value::measure).toList() + "; date=" + (v.date() == null ? "latest" : v.date()) + extra);
    }

    @GetMapping("/sources")
    public Map<String, Object> sources(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        Viewer v = on(p);
        return Map.of("sources", core.sources(v));
    }

    @GetMapping("/catalogue")
    public Map<String, Object> catalogue(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestParam String source,
            @RequestParam(required = false) String date) {
        // the field list waits for a source's document sample a bounded time, then answers from the source's metadata and says so (i9a)
        return kinds.catalogueWithin(KindSources.CATALOGUE_SAMPLE_WAIT, () -> core.catalogue(on(p), source, date));
    }

    @PostMapping("/query")
    public Map<String, Object> query(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body) {
        Viewer v = on(p);
        PivotView view = view(p, body);
        Map<String, Object> a = core.query(v, view, com.ash.drishtiplatform.engines.analytics.core.ScaleOptions.parse(body));   // "exact": exact on request
        if (body.get("view") instanceof String id) {
            a.put("savedView", id);
        }
        // a source (a trading system's connector) with no load for the date answers from its newest earlier one: said, per source
        a.put("asOfNotices", kinds.asOfNotices(view.source(), view.date()));
        audited(p, "pivot.query", view, "; cells=" + a.get("cellCount"));
        return a;
    }

    /**
     * A pivot as a chart: {@code {...the pivot view..., chart: {kind, measure, budget, topN}}}. The pivot is computed on the server as ever;
     * its series are then thinned once for every visual kind ({@link com.ash.drishtiplatform.engines.analytics.scale.ChartAsk}) and the answer
     * carries {@code marks}: {@code partial}, {@code thinned}, how many points in and out, the method and the rule in words.
     */
    @PostMapping("/chart")
    @SuppressWarnings("unchecked")
    public Map<String, Object> chart(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body) {
        Viewer v = on(p);
        PivotView view = view(p, body);
        Map<String, Object> a = core.query(v, view, com.ash.drishtiplatform.engines.analytics.core.ScaleOptions.parse(body));
        Map<String, Object> out = com.ash.drishtiplatform.engines.analytics.scale.ChartAsk.of(a,
                body.get("chart") instanceof Map<?, ?> c ? (Map<String, Object>) c : Map.of());
        out.put("exactness", a.get("exactness"));
        out.put("provenance", a.get("provenance"));
        // the data is behind its stale-after (the connector's own rule): the marks say since when
        com.ash.drishtiplatform.engines.analytics.scale.ScaleMarks.stampStale((Map<String, Object>) out.get("marks"), registry.staleSince(view.source()).orElse(null));
        com.ash.drishtiplatform.framework.server.data.QualityStamp.stamp((Map<String, Object>) out.get("marks"), view.source());   // held or checks failed: the pills
        audited(p, "pivot.chart", view, "; kind=" + out.get("kind") + "; marks=" + out.get("marks"));
        return out;
    }

    /** One split of a decomposition tree: the node's figure, each member's own, and the gap (Σ members − node) for a measure that does not add. */
    @PostMapping("/decompose")
    public Map<String, Object> decompose(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body) {
        Map<String, Object> a = com.ash.drishtiplatform.engines.analytics.core.PivotDecomposition.answer(core, on(p), body);
        audit.record(p.user(), "pivot.decompose", String.valueOf(a.get("source")), "measure=" + a.get("measure") + "; split=" + a.get("split") + "; path=" + a.get("path"));
        return a;
    }

    @PostMapping("/estimate")
    public Map<String, Object> estimate(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body) {
        Viewer v = on(p);
        return core.estimate(v, view(p, body));
    }

    /** A node opened: {@code {view, axis, path: [[dim, value], ...], by}}. */
    @PostMapping("/expand")
    @SuppressWarnings("unchecked")
    public Map<String, Object> expand(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body) {
        Viewer v = on(p);
        PivotView view = view(p, body);
        List<List<String>> path = new ArrayList<>();
        if (body.get("path") instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof List<?> pair && pair.size() == 2) {
                    path.add(List.of(String.valueOf(pair.get(0)), String.valueOf(pair.get(1))));
                }
            }
        }
        Object by = body.get("by");
        Map<String, Object> a = core.expand(v, view, String.valueOf(body.getOrDefault("axis", "rows")), path, by == null || String.valueOf(by).isBlank() ? null
                : String.valueOf(by));
        viewed(p, view, "expand " + body.getOrDefault("axis", "rows") + " " + path + (by == null ? "" : " by " + by), a.get("cellCount"));
        return a;
    }

    private com.ash.drishtiplatform.framework.server.security.ViewAudit viewAudit = com.ash.drishtiplatform.framework.server.security.ViewAudit.off();

    /** The view audit (ARCHITECTURE.md section 18): a pivot read of a kind whose contract says {@code audit: every-view} that writes no pivot line of its own. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void viewAudit(com.ash.drishtiplatform.framework.server.security.ViewAudit v) {
        if (v != null) {
            this.viewAudit = v;
        }
    }

    /** The view audit's line of a pivot read (nothing for a source that is not an audited kind); {@code rows} is the cells answered. */
    private void viewed(Principal p, PivotView v, String what, Object cells) {
        if (!viewAudit.audited(v.source())) {
            return;
        }
        viewAudit.viewed(p, new com.ash.drishtiplatform.framework.server.security.ViewAudit.View("pivot", v.source(), null, what + "; rows=" + v.rows()
                + "; columns=" + v.columns() + "; values=" + v.values().stream().map(PivotView.Value::measure).toList(),
                cells instanceof Number n ? Long.valueOf(n.longValue()) : null, v.date() == null ? null : String.valueOf(v.date()),
                com.ash.drishtiplatform.framework.server.security.ViewAudit.through(p)));
    }

    /** The view on its date and on {@code otherDate}, cell by cell. */
    @PostMapping("/compare")
    public Map<String, Object> compare(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body) {
        Viewer v = on(p);
        Object other = body.get("otherDate");
        if (other == null || String.valueOf(other).isBlank()) {
            throw new DrishtiException(ErrorCode.PIVOT_BAD_VIEW, "compare needs otherDate: the date to compare the view's date with");
        }
        PivotView view = view(p, body);
        audited(p, "pivot.compare", view, "; otherDate=" + other);
        return core.compare(v, view, String.valueOf(other));
    }

    /** A cell by reference ({@code pivot://owner/name@version/Measure[DIM=V, DIM2=V2]}): its figure, from its own members. */
    @GetMapping("/cells")
    public Map<String, Object> cell(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestParam String ref) {
        Viewer v = on(p);
        Matcher m = REF.matcher(ref.strip());
        if (!m.matches()) {
            throw new DrishtiException(ErrorCode.PIVOT_BAD_VIEW, "not a cell reference: " + ref + " (pivot://owner/name@version/Measure[DIM=V, ...])");
        }
        String id = m.group(1) + "/" + m.group(2);
        Map<String, Object> saved = views.get(p, id).orElseThrow(() -> new DrishtiException(ErrorCode.PIVOT_NOT_FOUND, "no saved pivot view "
                + id + " that you may open"));
        PivotView view = views.open(p, id);
        Map<String, String> coords = new LinkedHashMap<>();
        String inner = m.group(5).strip();
        if (!inner.isEmpty()) {
            for (String part : inner.split(",\\s*")) {
                int eq = part.indexOf('=');
                if (eq <= 0) {
                    throw new DrishtiException(ErrorCode.PIVOT_BAD_VIEW, "a coordinate is DIM=value, not " + part);
                }
                coords.put(part.substring(0, eq).strip(), part.substring(eq + 1).strip());
            }
        }
        String measure = m.group(4).strip();
        Map<String, Object> out = new LinkedHashMap<>(core.cell(v, view, coords));
        out.put("ref", ref);
        out.put("measure", measure);
        Object vals = out.get("values");
        if (vals instanceof Map<?, ?> vm) {
            if (!vm.containsKey(measure)) {
                throw new DrishtiException(ErrorCode.PIVOT_NOT_FOUND, measure + " is not a value of " + id + "; its values: " + vm.keySet());
            }
            out.put("value", vm.get(measure));
        } else {
            out.put("value", null);
        }
        int version = ((Number) saved.getOrDefault("version", 1)).intValue();
        if (m.group(3) != null && Integer.parseInt(m.group(3)) < version) {
            out.put("newerVersion", version);
        }
        viewed(p, view, "cell " + ref, 1L);
        return out;
    }

    @GetMapping("/cells/{owner}/{name}/{*rest}")
    public Map<String, Object> cellPath(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @PathVariable String owner, @PathVariable String name,
            @PathVariable String rest) {
        return cell(p, "pivot://" + owner + "/" + name + URLDecoder.decode(rest, StandardCharsets.UTF_8));
    }

    /**
     * The document paths people typed on a source, most used first, with how each becomes a column read (ARCHITECTURE.md section 26.4):
     * an administrator's suggestions to promote a path in the connector's layout or to add it to a BI dataset.
     */
    @GetMapping("/paths")
    public Map<String, Object> paths(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestParam String source) {
        on(p);
        if (kinds == null || !entitlements.isAdmin(p)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "the most used document paths are an administrator's suggestions");
        }
        return Map.of("source", source, "paths", kinds.typedPaths(source));
    }

    /**
     * A pivot of rows the caller already holds and may see (a chart of a table's shown rows: rupaka/TABLES_AND_MODELS.md, Rows held in memory):
     * {@code {fields: [{name, type}], rows: [[...]], view}} ({@link com.ash.drishtiplatform.engines.analytics.rows.InlinePivot}, at most
     * {@link com.ash.drishtiplatform.engines.analytics.rows.InlinePivot#MAX_ROWS} rows), aggregated here by the engine's own functions so the browser never
     * adds up a figure. The rows come from the caller, so nothing is read and no mask is needed beyond the ones they already carry.
     */
    @PostMapping("/inline")
    public Map<String, Object> inline(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body) {
        return door.inline(p, body);
    }

    /** A cell's member rows (drill-through), paged: {@code {view, coords: {DIM: value}, offset, limit}}. */
    @PostMapping("/rows")
    @SuppressWarnings("unchecked")
    public Map<String, Object> rows(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body) {
        Viewer v = on(p);
        PivotView view = view(p, body);
        Map<String, String> coords = new LinkedHashMap<>();
        if (body.get("coords") instanceof Map<?, ?> c) {
            c.forEach((k, x) -> coords.put(String.valueOf(k), String.valueOf(x)));
        }
        int offset = body.get("offset") instanceof Number n ? n.intValue() : 0;
        int limit = body.get("limit") instanceof Number n ? n.intValue() : 200;
        PivotProvider.Rows r = core.drill(v, view, coords, offset, limit);
        audited(p, "pivot.rows", view, "; cell=" + CellKey.of(coords).canonical() + "; rows=" + r.rows().size());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("columns", r.columns());
        out.put("rows", r.rows());
        out.put("total", r.total());
        out.put("offset", offset);
        out.put("note", r.note());
        // a request over the page cap is cut, and the answer says so in words; the rows are always in one fixed order
        com.ash.drishtiplatform.engines.analytics.scale.ScaleMarks marks = com.ash.drishtiplatform.engines.analytics.scale.ScaleMarks.of()
                .order(com.ash.drishtiplatform.engines.analytics.scale.CutOrder.WORDS).asOf(view.date()).count(r.total())
                .staleSince(registry.staleSince(view.source()).orElse(null));
        if (limit > PivotCore.DRILL_PAGE_MAX && r.total() - offset > PivotCore.DRILL_PAGE_MAX) {
            marks.cut(com.ash.drishtiplatform.engines.analytics.scale.ScaleMarks.Partial.rowCap(PivotCore.DRILL_PAGE_MAX, r.total() - offset, "rows"));
        }
        out.put("marks", marks.toMap());
        return out;
    }

    @GetMapping("/provenance/{id}")
    public Map<String, Object> provenance(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @PathVariable String id,
            @RequestParam(required = false) String cell) {
        on(p);
        Map<String, Object> out = core.provenance(id, cell);
        kept(p, String.valueOf(out.get("source")));
        for (Object f : out.get("functions") instanceof List<?> l ? l : List.of()) {
            Matcher m = f instanceof Map<?, ?> fn ? FIELD.matcher(String.valueOf(fn.get("function"))) : null;
            while (m != null && m.find()) {
                if (entitlements.masked(p, m.group())) {
                    throw new DrishtiException(ErrorCode.FORBIDDEN, m.group() + " is hidden for you: figures over it are not shown");
                }
            }
        }
        return out;
    }

    /** What was computed earlier is given again only while its kind is open to the person: figures over all its records are not read back under a row rule, nor after the kind was closed. */
    void kept(Principal p, String source) {
        String[] at = source.split("/", 3);
        String kind = "panel".equals(at[0]) && at.length > 1 ? at[1] : source;
        if (entitlements.limited(p, kind) || kinds.serves(kind)) {
            entitlements.requireOpen(p, kind);
        }
    }

    @GetMapping("/views")
    public Map<String, Object> listViews(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        on(p);
        return Map.of("views", views.list(p));
    }

    @PostMapping("/views")
    public Map<String, Object> saveView(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body) {
        on(p);
        Map<String, Object> saved = views.save(p, body);
        audit.record(p.user(), "pivot.view.save", String.valueOf(saved.get("id")), "version=" + saved.get("version") + "; sharedWith="
                + saved.get("sharedWith"));
        return saved;
    }

    @GetMapping("/views/{owner}/{name}")
    public Map<String, Object> getView(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @PathVariable String owner, @PathVariable String name) {
        on(p);
        return views.get(p, owner + "/" + name).orElseThrow(() -> new DrishtiException(ErrorCode.PIVOT_NOT_FOUND, "no saved pivot view " + owner
                + "/" + name + " that you may open"));
    }

    @DeleteMapping("/views/{name}")
    public ResponseEntity<Void> deleteView(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @PathVariable String name) {
        on(p);
        if (!views.delete(p, name)) {
            throw new DrishtiException(ErrorCode.PIVOT_NOT_FOUND, "you have no saved pivot view " + name);
        }
        audit.record(p.user(), "pivot.view.delete", p.user() + "/" + name, "");
        return ResponseEntity.noContent().build();
    }

    /**
     * An export, streamed: {@code {view, what: pivot|rows|definition, format: xlsx|csv|jsonl|arrow|yaml, shape: cells|grid, delimiter, bom, coords}}.
     * Audited with what, the format and the size, never the values.
     */
    @PostMapping("/export")
    @SuppressWarnings("unchecked")
    public void export(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body, HttpServletResponse res)
            throws IOException {
        Viewer v = on(p);
        PivotView view = view(p, body);
        if (exits != null) {
            exits.checkKind(view.source(), com.ash.drishtiplatform.framework.server.data.InternalOnlyExits.PIVOT_EXPORT);   // a lookup cache kind
        }
        String what = String.valueOf(body.getOrDefault("what", "pivot"));
        String format = String.valueOf(body.getOrDefault("format", "xlsx"));
        String delim = String.valueOf(body.getOrDefault("delimiter", ","));
        char d = "tab".equals(delim) || "\\t".equals(delim) ? '\t' : delim.isEmpty() ? ',' : delim.charAt(0);
        boolean bom = Boolean.TRUE.equals(body.get("bom"));
        String base = "pivot-" + view.source() + (view.date() == null ? "" : "-" + view.date());
        long[] size = {0};
        String detail;
        switch (what) {
            case "definition" -> {
                byte[] y = PivotExport.definition(view.toMap()).getBytes(StandardCharsets.UTF_8);
                start(res, "application/yaml", base + ".yaml");
                res.getOutputStream().write(y);
                size[0] = y.length;
                detail = "definition";
            }
            case "rows" -> {
                Map<String, String> coords = new LinkedHashMap<>();
                if (body.get("coords") instanceof Map<?, ?> c) {
                    c.forEach((k, x) -> coords.put(String.valueOf(k), String.valueOf(x)));
                }
                PivotProvider.Rows r = core.drill(v, view, coords, 0, props.rowsMax());
                if ("jsonl".equals(format)) {
                    start(res, "application/x-ndjson; charset=utf-8", base + "-rows.jsonl");
                    PivotExport.rowsJsonl(r, counting(res.getOutputStream(), size));
                } else {
                    start(res, "text/csv; charset=utf-8", base + "-rows.csv");
                    PivotExport.rowsCsv(r, counting(res.getOutputStream(), size), d, bom);
                }
                detail = "rows " + r.rows().size() + " of " + r.total() + "; cell=" + CellKey.of(coords).canonical();
            }
            default -> {
                Map<String, Object> a = core.query(v, view);
                List<Map<String, Object>> rows = (List<Map<String, Object>>) a.get("rows");
                if ("xlsx".equals(format)) {
                    if (rows.size() > props.xlsxMaxRows()) {
                        throw new DrishtiException(ErrorCode.PIVOT_TOO_MANY_CELLS, "the pivot has " + rows.size() + " rows, more than an xlsx "
                                + "export writes (drishti.pivot.export.xlsx-max-rows " + props.xlsxMaxRows() + "): export it as CSV or Arrow");
                    }
                    start(res, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", base + ".xlsx");
                    PivotExport.xlsx(a, counting(res.getOutputStream(), size), p.user(), Instant.now().toString());
                } else if ("jsonl".equals(format)) {
                    start(res, "application/x-ndjson; charset=utf-8", base + ".jsonl");
                    PivotExport.jsonl(a, counting(res.getOutputStream(), size));
                } else if ("arrow".equals(format)) {
                    byte[] arrow = arrow(a);
                    start(res, "application/vnd.apache.arrow.stream", base + ".arrow");
                    res.getOutputStream().write(arrow);
                    size[0] = arrow.length;
                } else {
                    start(res, "text/csv; charset=utf-8", base + ".csv");
                    PivotExport.csv(a, counting(res.getOutputStream(), size), String.valueOf(body.getOrDefault("shape", "cells")), d, bom);
                }
                detail = "pivot " + rows.size() + " rows x " + ((List<?>) a.get("columns")).size() + " columns";
            }
        }
        res.flushBuffer();
        audited(p, "pivot.export", view, "; what=" + what + "; format=" + format + "; " + detail + "; bytes=" + size[0]);
    }

    private static void start(HttpServletResponse res, String type, String file) {
        res.setStatus(200);
        res.setContentType(type);
        res.setHeader("Content-Disposition", "attachment; filename=\"" + file.replaceAll("[^A-Za-z0-9._-]", "_") + "\"");
        res.setHeader("Cache-Control", "no-store");
    }

    private static OutputStream counting(OutputStream out, long[] size) {
        return new java.io.FilterOutputStream(out) {
            @Override
            public void write(int b) throws IOException {
                out.write(b);
                size[0]++;
            }

            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                out.write(b, off, len);
                size[0] += len;
            }

            @Override
            public void close() throws IOException {
                flush();
            }
        };
    }

    /** The answer's cells as an Arrow stream: one record per cell and measure (row, column, coordinates, measure, value, members). */
    static byte[] arrow(Map<String, Object> a) {
        Cells c = cells(a);
        return ArrowIpcWriter.write(c.columns(), c.rows(), Map.of("provenance", String.valueOf(a.get("provenance")), "source", String.valueOf(a.get("source"))));
    }

    /** An answer's cells as columns: what the Arrow export writes and what Arrow Flight sends for {@code form: pivot}. */
    public record Cells(List<ArrowIpcWriter.Column> columns, int rows) {}

    /** The cells of an answer, one record per cell and measure: ROW, COLUMN, each dimension, MEASURE, VALUE, MEMBERS. */
    @SuppressWarnings("unchecked")
    public static Cells cells(Map<String, Object> a) {
        List<String> dims = new ArrayList<>((List<String>) a.get("rowDimensions"));
        dims.addAll((List<String>) a.get("columnDimensions"));
        Map<String, Map<String, Object>> cells = (Map<String, Map<String, Object>>) a.get("cells");
        List<Map<String, Object>> measures = (List<Map<String, Object>>) a.get("measures");
        int n = cells.size() * measures.size();
        Object[] row = new Object[n];
        Object[] col = new Object[n];
        Object[][] dv = new Object[dims.size()][n];
        Object[] meas = new Object[n];
        Object[] val = new Object[n];
        Object[] mem = new Object[n];
        int i = 0;
        for (Map.Entry<String, Map<String, Object>> e : cells.entrySet()) {
            String[] rc = e.getKey().split("\\|", 2);
            Map<String, String> coords = (Map<String, String>) e.getValue().get("coords");
            Map<String, Object> values = (Map<String, Object>) e.getValue().get("values");
            for (Map<String, Object> m : measures) {
                row[i] = rc[0];
                col[i] = rc.length > 1 ? rc[1] : "*";
                for (int k = 0; k < dims.size(); k++) {
                    String x = coords.get(dims.get(k));
                    dv[k][i] = x == null ? null : CellKey.OTHERS.equals(x) ? "Others" : x;
                }
                meas[i] = String.valueOf(m.get("label"));
                Object x = values.get(String.valueOf(m.get("label")));
                val[i] = x instanceof Number num ? num.doubleValue() : null;
                mem[i] = ((Number) e.getValue().getOrDefault("members", 0)).longValue();
                i++;
            }
        }
        List<ArrowIpcWriter.Column> cols = new ArrayList<>();
        cols.add(new ArrowIpcWriter.Column("ROW", ArrowIpcWriter.Kind.TEXT, row));
        cols.add(new ArrowIpcWriter.Column("COLUMN", ArrowIpcWriter.Kind.TEXT, col));
        for (int k = 0; k < dims.size(); k++) {
            cols.add(new ArrowIpcWriter.Column(dims.get(k), ArrowIpcWriter.Kind.TEXT, dv[k]));
        }
        cols.add(new ArrowIpcWriter.Column("MEASURE", ArrowIpcWriter.Kind.TEXT, meas));
        cols.add(new ArrowIpcWriter.Column("VALUE", ArrowIpcWriter.Kind.FLOAT64, val));
        cols.add(new ArrowIpcWriter.Column("MEMBERS", ArrowIpcWriter.Kind.INT64, mem));
        return new Cells(cols, n);
    }
}

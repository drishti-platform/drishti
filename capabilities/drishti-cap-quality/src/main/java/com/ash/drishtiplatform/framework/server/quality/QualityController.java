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
package com.ash.drishtiplatform.framework.server.quality;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * Data quality over HTTP (docs/guides/DATA_QUALITY.md, section 6): a kind's state on a date, its results and rules, "Check again", and
 * the data holds. Every answer is for a person who may open the kind; sample keys only for a reader no row rule or mask of whose touches
 * the kind, and no figure of a rule over a column masked for them.
 */
@RestController
@RequestMapping("/api/v1/quality")
public class QualityController {

    private final QualityService quality;
    private final Entitlements entitlements;

    public QualityController(QualityService quality, Entitlements entitlements) {
        this.quality = quality;
        this.entitlements = entitlements;
    }

    @GetMapping("/state")
    public Map<String, Object> state(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestParam String kind, @RequestParam String date) {
        entitlements.requireOpen(p, kind);
        LocalDate d = date(date);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", kind);
        m.put("date", d.toString());
        m.putAll(QualityService.words(quality.dateState(kind, d)));
        m.put("fourEyes", quality.settings().fourEyes());          // a release asks for approval (the page's release dialog says so)
        return m;
    }

    @GetMapping("/results")
    public Map<String, Object> results(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestParam String kind, @RequestParam(required = false) String date,
            @RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String rule,
            @RequestParam(defaultValue = "500") int limit) {
        entitlements.requireOpen(p, kind);
        List<QualityStore.Stored> rows;
        if (date != null) {
            rows = quality.latest(kind, date(date));
        } else {
            if (from == null || to == null) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "name date, or from and to");
            }
            rows = quality.results(kind, date(from), date(to), rule, Math.min(Math.max(1, limit), 5000));
        }
        List<Map<String, Object>> out = new ArrayList<>();
        rows.forEach(s -> out.add(result(p, s)));
        return Map.of("kind", kind, "results", out, "count", out.size());
    }

    @GetMapping("/rules")
    public Map<String, Object> rules(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestParam String kind) {
        entitlements.requireOpen(p, kind);
        RuleCompiler.Compiled c = quality.rules(kind);
        List<Map<String, Object>> rs = new ArrayList<>();
        for (Rule r : c.rules()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", r.name());
            m.put("rule", r.word());
            m.put("onFail", r.onFail());
            m.put("tolerance", r.tolerance());
            m.put("fields", r.fields());
            m.put("implied", r.implied());
            m.put("words", r.words());
            rs.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", kind);
        out.put("rules", rs);
        out.put("problems", c.problems());
        out.put("owner", c.owner());
        return out;
    }

    /** "Check again": {@code {kind, date}}; queued, the state is checking until it ends. */
    @PostMapping("/run")
    public Map<String, Object> run(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body) {
        String kind = required(body, "kind");
        LocalDate d = date(required(body, "date"));
        return Map.of("kind", kind, "date", d.toString(), "queued", quality.ask(p, kind, d), "state", quality.state(kind, d).word());
    }

    @GetMapping("/holds")
    public Map<String, Object> holds(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestParam(required = false) String kind,
            @RequestParam(required = false) String date, @RequestParam(defaultValue = "true") boolean active) {
        List<Map<String, Object>> out = quality.holds(p, blank(kind), date == null ? null : date(date), active).stream().map(QualityService::hold).toList();
        return Map.of("holds", out, "count", out.size());
    }

    /** Places a data hold by hand: {@code {kind, date, reason}}. */
    @PostMapping("/holds")
    public Map<String, Object> place(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body) {
        return QualityService.hold(quality.place(p, required(body, "kind"), date(required(body, "date")), required(body, "reason")));
    }

    /** Releases a data hold: the reason as {@code ?reason=} or {@code {reason}}; with four-eyes on, asks for the release. */
    @DeleteMapping("/holds/{id}")
    public Map<String, Object> release(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @PathVariable String id, @RequestParam(required = false) String reason,
            @RequestBody(required = false) Map<String, Object> body) {
        String why = reason != null ? reason : body == null ? null : text(body, "reason");
        return QualityService.hold(quality.release(p, id, why));
    }

    /**
     * One result as this reader may see it. A reader no row rule or mask of whose touches the rule sees it whole: the counts, the measured
     * figure, the limit, the words and the sample keys. A reader with a row rule on the kind (or limited on it, or by node grants: {@code Entitlements.limitedReader}) or with a column of the rule
     * masked sees the state, the rule's name and its columns only: no count, no figure, no limit, no key. The run counts every row of the
     * kind and date (not only theirs), and a figure over a masked column is that column's data.
     */
    Map<String, Object> result(Principal p, QualityStore.Stored s) {
        RuleResult r = s.result();
        boolean limited = entitlements.limitedReader(p, s.kind());     // a row rule, a limited role or node grants short of every node
        boolean masked = r.fields().stream().anyMatch(f -> entitlements.masked(p, f));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("runId", s.runId());
        m.put("date", s.date().toString());
        m.put("loadId", s.loadId());
        m.put("rule", r.rule());
        m.put("ruleKind", r.word());
        m.put("onFail", r.onFail());
        m.put("state", r.state());
        boolean whole = !limited && !masked;
        m.put("checked", whole ? r.checked() : null);
        m.put("failing", whole ? r.failing() : null);
        m.put("value", whole ? r.value() : null);
        m.put("limit", whole ? r.limit() : null);
        m.put("words", whole ? r.words() : neutralWords(r.state(), masked));
        m.put("fields", r.fields());
        m.put("sampleKeys", whole ? r.sampleKeys() : List.of());
        m.put("keysHidden", !whole && !r.sampleKeys().isEmpty());
        m.put("countsHidden", !whole);
        m.put("source", r.source());
        m.put("at", java.time.Instant.ofEpochMilli(s.atMs()).toString());
        return m;
    }

    /** A result's words for a reader who may not see its counts: the state in words and why there is no count. Never a digit. */
    static String neutralWords(String state, boolean masked) {
        String said = switch (state == null ? "" : state) {
            case RuleResult.PASS -> "passes";
            case RuleResult.WARN -> "fails (warn)";
            case RuleResult.FAIL -> "fails (hold)";
            case RuleResult.NOT_RUN -> "not run";
            default -> state;
        };
        return said + (masked ? " (a column of the rule is masked for you: no count or figure is shown)"
                : " (your access covers part of the rows: no count is shown)");
    }

    static LocalDate date(String s) {
        try {
            return LocalDate.parse(s.strip());
        } catch (DateTimeParseException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a date is ISO (2026-12-24), not '" + s + "'");
        }
    }

    private static String text(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v == null ? null : blank(String.valueOf(v));
    }

    private static String required(Map<String, Object> b, String k) {
        String v = b == null ? null : text(b, k);
        if (v == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, k + " is required");
        }
        return v;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}

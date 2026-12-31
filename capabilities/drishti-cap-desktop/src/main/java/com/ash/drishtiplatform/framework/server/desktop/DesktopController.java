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
package com.ash.drishtiplatform.framework.server.desktop;

import com.ash.drishtiplatform.api.kernel.preview.DesktopSource;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.ViewAudit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Desktop data for browser analytics (docs/guides/DATA_GUIDE.md "Desktop analysis"; API_REFERENCE, Desktop):
 * <ul>
 *   <li>{@code GET /api/v1/desktop/policy}: {@code {enabled, caps{rows, grantMb, pageMb, idleMinutes}, sources[{id, title, kinds, columns[{name,
 *       type, unit}]}]}}: only the sources and columns this person could be granted now;</li>
 *   <li>{@code POST /api/v1/desktop/estimates} {@code {source, scope, columns, asOf}}: {@code {rows, bytes, columns, asOf, dataVersion,
 *       refusals[{code, words}]}}; counts only, no rows, no view line;</li>
 *   <li>{@code POST /api/v1/desktop/grants} (the same body): the Arrow IPC stream, or a refusal in words;</li>
 *   <li>{@code GET /api/v1/admin/desktop} (administrators): the settings and the last 50 grants, from the audit trail.</li>
 * </ul>
 * The checks, in order, the first failure winning: a person's console session; the switch (off: 404); the source known and open to the person
 * (else 404, the same words); the steward's list and {@code desktop: never} for every kind (DSK-403); the columns (DSK-404, DSK-405); the
 * limits (429); busy protection; the build (DSK-413); the audit lines (DSK-503); the stream. Browser analytics only adds marked previews: the
 * server's own engines, routes and figures stay the official ones.
 */
@RestController
public class DesktopController {

    private static final int ADMIN_LIST = 50;
    /** The audit action of a refused ask (DSK-401, DSK-403, DSK-405): who, the source, the code; never a value. */
    public static final String REFUSED = "data.desktop-refused";
    private static final String SOURCE_ATTRIBUTE = "drishti.desktop.source";
    private static final java.util.Set<String> AUDITED_REFUSALS = java.util.Set.of(DesktopRefusal.SESSION, DesktopRefusal.KIND, DesktopRefusal.MASKED);
    /** A grant's line, read from its own end (the scope inside it is the person's words): greedy, anchored at the line's last fields. */
    private static final Pattern LINE = Pattern.compile("(?s)query=grant=(\\S+) source=(\\S+) .*; rows=(\\d+); bytes=(\\d+); date=([^;]*)(?:; through=[^;]*)?$");

    private final DesktopPolicy policy;
    private final DesktopSources sources;
    private final DesktopGrants grants;
    private final Entitlements entitlements;
    private final AuditLog audit;

    DesktopController(DesktopPolicy policy, DesktopSources sources, DesktopGrants grants, Entitlements entitlements, AuditLog audit) {
        this.policy = policy;
        this.sources = sources;
        this.grants = grants;
        this.entitlements = entitlements;
        this.audit = audit;
    }

    @GetMapping("/api/v1/desktop/policy")
    public ResponseEntity<Map<String, Object>> policy(HttpServletRequest request, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        policy.requireConsoleSession(request, p);
        policy.requireOn();
        DesktopSettings s = policy.settings();
        List<Map<String, Object>> list = new ArrayList<>();
        for (DesktopSource src : sources.all()) {
            if (!policy.visible(p, src) || policy.kindRefusal(p, src).isPresent()) {
                continue;
            }
            List<DesktopSource.Column> cols = policy.grantable(p, src);
            if (cols.isEmpty()) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", src.id());
            m.put("title", src.title());
            m.put("kinds", src.kinds());
            m.put("columns", cols.stream().map(DesktopGrants::column).toList());
            list.add(m);
        }
        Map<String, Object> caps = new LinkedHashMap<>();
        caps.put("rows", s.maxRows());
        caps.put("grantMb", s.maxGrantMb());
        caps.put("pageMb", s.maxPageMb());
        caps.put("idleMinutes", s.idleMinutes());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", true);
        out.put("caps", caps);
        out.put("sources", list);
        return ResponseEntity.ok().headers(noStore()).body(out);
    }

    /** The checks 1 to 4 of an ask, and its parsed form with its source. */
    private record Checked(DesktopSource source, DesktopSource.Ask ask) {}

    private Checked checked(HttpServletRequest request, Principal p, Map<String, Object> body) {
        policy.requireConsoleSession(request, p);
        policy.requireOn();
        DesktopSource.Ask ask = ask(body);
        request.setAttribute(SOURCE_ATTRIBUTE, ask.source());
        DesktopSource src = sources.find(ask.source()).filter(s -> policy.visible(p, s)).orElseThrow(DesktopRefusal::notFound);
        policy.kindRefusal(p, src).ifPresent(r -> {
            throw r;
        });
        return new Checked(src, ask);
    }

    /** The asked columns in order, as the source declares them (each known: check 5 passed). */
    private static List<DesktopSource.Column> asked(Principal p, DesktopSource src, List<String> names) {
        Map<String, DesktopSource.Column> byName = new LinkedHashMap<>();
        src.columns(p).forEach(c -> byName.putIfAbsent(c.name(), c));
        return names.stream().map(byName::get).toList();
    }

    @PostMapping("/api/v1/desktop/estimates")
    public ResponseEntity<Map<String, Object>> estimate(HttpServletRequest request, @RequestAttribute(Principal.ATTRIBUTE) Principal p,
            @RequestBody(required = false) Map<String, Object> body) {
        Checked c = checked(request, p, body);
        List<DesktopSource.Column> declared = c.source().columns(p);
        List<DesktopRefusal> refusals = policy.columnRefusals(p, c.source(), c.ask().columns(), declared);
        Map<String, Object> out;
        if (!refusals.isEmpty()) {
            out = new LinkedHashMap<>();
            out.put("rows", null);
            out.put("bytes", null);
            out.put("columns", List.of());
            out.put("refusals", refusals.stream().map(DesktopRefusal::asMap).toList());
        } else {
            out = grants.estimate(p, c.source(), c.ask(), asked(p, c.source(), c.ask().columns()));
        }
        return ResponseEntity.ok().headers(noStore()).body(out);
    }

    @PostMapping("/api/v1/desktop/grants")
    public void grant(HttpServletRequest request, @RequestAttribute(Principal.ATTRIBUTE) Principal p,
            @RequestBody(required = false) Map<String, Object> body, HttpServletResponse res) throws IOException {
        Checked c = checked(request, p, body);
        List<DesktopRefusal> refusals = policy.columnRefusals(p, c.source(), c.ask().columns(), c.source().columns(p));
        if (!refusals.isEmpty()) {
            throw refusals.get(0);
        }
        grants.grant(p, c.source(), c.ask(), asked(p, c.source(), c.ask().columns()), res);
    }

    /** Administrators: the settings, the grants in flight on this node and the last 50 grants from the audit trail (who, source, rows, MB, when). */
    @GetMapping("/api/v1/admin/desktop")
    public ResponseEntity<Map<String, Object>> admin(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        DesktopSettings s = policy.settings();
        Map<String, Map<String, Object>> byGrant = new LinkedHashMap<>();
        List<AuditLog.Event> events = new ArrayList<>();
        for (String kind : s.kinds()) {
            events.addAll(audit.recent(500, kind));
        }
        events.addAll(audit.recent(2_000, null));      // the trail's newest lines: a kind taken off the list since still shows its grants
        {
            for (AuditLog.Event e : events) {
                if (!ViewAudit.ACTION.equals(e.action()) || e.detail() == null || !e.detail().startsWith("surface=" + ViewAudit.DESKTOP + ";")) {
                    continue;
                }
                Matcher m = LINE.matcher(e.detail());
                if (!m.find()) {
                    continue;
                }
                Map<String, Object> g = byGrant.computeIfAbsent(m.group(1), id -> {
                    Map<String, Object> x = new LinkedHashMap<>();
                    x.put("at", e.at().toString());
                    x.put("user", e.actor());
                    x.put("grant", id);
                    x.put("source", m.group(2));
                    x.put("kinds", new ArrayList<String>());
                    x.put("rows", Long.parseLong(m.group(3)));
                    x.put("bytes", Long.parseLong(m.group(4)));
                    x.put("date", m.group(5).strip());
                    return x;
                });
                @SuppressWarnings("unchecked")
                List<String> kinds = (List<String>) g.get("kinds");
                if (!kinds.contains(e.subject())) {
                    kinds.add(e.subject());
                }
            }
        }
        List<Map<String, Object>> list = byGrant.values().stream().sorted(Comparator.comparing((Map<String, Object> x) -> (String) x.get("at")).reversed())
                .limit(ADMIN_LIST).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", s.enabled());
        out.put("kinds", s.kinds().stream().sorted().toList());
        out.put("caps", Map.of("rows", s.maxRows(), "grantMb", s.maxGrantMb(), "pageMb", s.maxPageMb(), "grantsPerMinute", s.grantsPerMinute(),
                "inFlight", s.maxInFlight(), "idleMinutes", s.idleMinutes()));
        out.put("inFlight", grants.inFlight());
        out.put("grants", list);
        out.put("note", "Grants of the listed kinds and of the trail's newest lines; the audit trail keeps every grant");
        return ResponseEntity.ok().headers(noStore()).body(out);
    }

    /** The body of an estimate or a grant. */
    static DesktopSource.Ask ask(Map<String, Object> body) {
        if (body == null) {
            throw new DesktopRefusal(400, DesktopRefusal.ASK, "Send {source, scope, columns, asOf}");
        }
        Object source = body.get("source");
        Object scope = body.get("scope");
        Object columns = body.get("columns");
        Object asOf = body.get("asOf");
        if (!(source instanceof String s) || s.isBlank()) {
            throw new DesktopRefusal(400, DesktopRefusal.ASK, "Name the source (GET /api/v1/desktop/policy lists yours)");
        }
        if (scope != null && !(scope instanceof Map<?, ?>)) {
            throw new DesktopRefusal(400, DesktopRefusal.ASK, "The scope is an object of the source's own keys");
        }
        if (!(columns instanceof List<?> cols)) {
            throw new DesktopRefusal(400, DesktopRefusal.ASK, "Name the columns to analyse, as a list: nothing is sent that was not asked for");
        }
        if (asOf != null && !(asOf instanceof String)) {
            throw new DesktopRefusal(400, DesktopRefusal.ASK, "asOf is a date (2026-12-29) or left out for the latest");
        }
        for (String k : body.keySet()) {
            if (!List.of("source", "scope", "columns", "asOf").contains(k)) {
                throw new DesktopRefusal(400, DesktopRefusal.ASK, "Unknown key '" + k + "': send {source, scope, columns, asOf}");
            }
        }
        Map<String, Object> sc = new LinkedHashMap<>();
        if (scope instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (e.getKey() == null || e.getValue() == null) {
                    throw new DesktopRefusal(400, DesktopRefusal.ASK, "The scope's key '" + e.getKey() + "' has no value: leave it out or give one");
                }
                sc.put(String.valueOf(e.getKey()), e.getValue());
            }
        }
        List<String> names = new ArrayList<>();
        for (Object x : cols) {
            if (!(x instanceof String n) || n.isBlank()) {
                throw new DesktopRefusal(400, DesktopRefusal.ASK, "Each column is a name: " + (x == null ? "null" : "'" + x + "'") + " is not one");
            }
            names.add(n);
        }
        return new DesktopSource.Ask(s, sc, names, (String) asOf);
    }

    private static HttpHeaders noStore() {
        HttpHeaders h = new HttpHeaders();
        h.setCacheControl("no-store");
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Cross-Origin-Resource-Policy", "same-origin");
        return h;
    }

    @ExceptionHandler(DesktopRefusal.class)
    ResponseEntity<Map<String, Object>> refused(DesktopRefusal r, HttpServletRequest request) {
        if (request != null && audit != null && AUDITED_REFUSALS.contains(r.code())) {   // the usual denied-access line: who, source, code
            Principal p = request.getAttribute(Principal.ATTRIBUTE) instanceof Principal x ? x : null;
            Object source = request.getAttribute(SOURCE_ATTRIBUTE);
            String src = source == null ? "-" : source.toString();
            try {
                audit.record(p == null ? "anonymous" : p.user(), REFUSED, src, "code=" + r.code() + "; source=" + src);
            } catch (RuntimeException e) {
                // the refusal stands without its line: the audit store reports its own failure
            }
        }
        HttpHeaders h = noStore();
        if (r.retryAfter() > 0) {
            h.set(HttpHeaders.RETRY_AFTER, Long.toString(r.retryAfter()));
        }
        return ResponseEntity.status(r.status()).headers(h).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(r.problem());
    }
}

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
package com.ash.drishtiplatform.framework.server.api;

import com.ash.drishtiplatform.framework.server.http.AsOfResolver;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.security.ViewAudit;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.AsyncHandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Records every read of data that succeeded into the access log: views, raw documents, history, searches and CSV
 * exports, with who, what and which business date. After the response, never in its way. The console's own service
 * identity is not recorded (it only verifies sign-ins). {@code drishti.access-log.enabled=false} turns it off.
 *
 * <p>It is also where these reads reach the view audit ({@link ViewAudit}): a read of a kind whose contract says {@code audit: every-view}
 * writes one {@code data.view} line to the audit trail, whatever {@code drishti.access-log.enabled} says (ARCHITECTURE.md section 18).
 */
@Configuration
public class AccessRecorder implements WebMvcConfigurer, AsyncHandlerInterceptor {

    /** Route pattern to the action recorded. */
    static final Map<String, String> ACTIONS = Map.ofEntries(
            Map.entry("/api/v1/views/{kind}/{id}", "view"),                    // its live stream is the same look: not recorded again
            Map.entry("/api/v1/entities/{kind}/{id}/raw", "raw"),
            Map.entry("/api/v1/history/{kind}/{id}", "history"),
            Map.entry("/api/v1/history/{kind}/~", "history"),
            Map.entry("/api/v1/history/{kind}/{id}/diff", "history"),
            Map.entry("/api/v1/history/{kind}/{id}/series", "history"),
            Map.entry("/api/v1/search", "search"),
            Map.entry("/api/v1/search/compare", "search"),
            Map.entry("/api/v1/search/columns/{kind}", "search"),              // Calc's drishti.columns(): the fields read are the detail
            Map.entry("/api/v1/search/csv", "export"),
            Map.entry("/api/v1/search/jsonl", "export"));

    /** Route pattern to the view audit's surface: every route that answers data of a kind (a page's clicks and its live stream are reads too). */
    static final Map<String, String> SURFACES = Map.ofEntries(
            Map.entry("/api/v1/views/{kind}/{id}", "record"),
            Map.entry("/api/v1/views/{kind}/{id}/stream", "live"),
            Map.entry("/api/v1/views/{kind}/{id}/events", "record"),
            Map.entry("/api/v1/views/{kind}/{id}/panels/{panel}/children", "record"),
            Map.entry("/api/v1/views/{kind}/{id}/explain", "explain"),
            Map.entry("/api/v1/views/{kind}/{id}/ask", "ask"),
            Map.entry("/api/v1/entities/{kind}/{id}/raw", "raw"),
            Map.entry("/api/v1/history/{kind}/{id}", "history"),
            Map.entry("/api/v1/history/{kind}/~", "history"),
            Map.entry("/api/v1/history/{kind}/{id}/diff", "history"),
            Map.entry("/api/v1/history/{kind}/{id}/series", "history"),
            Map.entry("/api/v1/search", "search"),
            Map.entry("/api/v1/search/compare", "search"),
            Map.entry("/api/v1/search/columns/{kind}", "search"),
            Map.entry("/api/v1/search/csv", "export"),
            Map.entry("/api/v1/search/jsonl", "export"));

    /** A view opened through a share's link carries this header: the access-log row says {@code share:sh_...}, and the recipient's open is recorded. */
    public static final String SHARE_HEADER = "X-Drishti-Share";

    private final ObjectProvider<AccessLog> log;
    private final boolean enabled;
    private final ObjectProvider<com.ash.drishtiplatform.framework.server.collab.ShareService> shares;
    private final ObjectProvider<ViewAudit> views;

    public AccessRecorder(ObjectProvider<AccessLog> log, @Value("${drishti.access-log.enabled:true}") boolean enabled,
            ObjectProvider<com.ash.drishtiplatform.framework.server.collab.ShareService> shares, ObjectProvider<ViewAudit> views) {
        this.log = log;
        this.enabled = enabled;
        this.shares = shares;
        this.views = views;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // always on: the access log may be off, the view audit of a contract that asks for it never is
        registry.addInterceptor(this).addPathPatterns("/api/v1/views/**", "/api/v1/entities/**", "/api/v1/history/**", "/api/v1/search/**",
                "/api/v1/search");
    }

    /** A live view's stream answered: its first view is sent, so it is a read (its end is not). */
    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (response.getStatus() / 100 == 2) {
            audit(request);
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (ex != null || response.getStatus() / 100 != 2) {
            return;
        }
        if (request.getDispatcherType() != jakarta.servlet.DispatcherType.ASYNC) {   // a stream's end: audited when it opened
            audit(request);
        }
        if (!enabled) {
            return;
        }
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String action = pattern == null ? null : ACTIONS.get(pattern.toString());
        Principal who = request.getAttribute(Principal.ATTRIBUTE) instanceof Principal p ? p : null;
        AccessLog sink = log.getIfAvailable();
        if (action == null || who == null || who.roles().contains("service") || sink == null) {
            return;
        }
        @SuppressWarnings("unchecked")
        Map<String, String> vars = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        String kind = vars == null ? null : vars.get("kind");
        String id = vars == null ? null : vars.get("id");
        String detail = action.equals("history") ? historyDetail(request)
                : request.getParameter("q") != null ? request.getParameter("q") : request.getParameter("paths");
        String date = request.getHeader(AsOfResolver.HEADER);
        if (date == null || date.isBlank()) {
            date = request.getParameter("asOf");
        }
        String share = request.getHeader(SHARE_HEADER);
        if ("view".equals(action) && share != null && com.ash.drishtiplatform.framework.identity.collab.Ulid.valid(share.trim(), "sh_")) {
            detail = "share:" + share.trim();
            com.ash.drishtiplatform.framework.server.collab.ShareService svc = shares.getIfAvailable();
            if (svc != null) {
                svc.opened(share.trim(), who.user());
            }
        }
        if (who.embedApp() != null) {
            detail = "embed:" + who.embedApp();                // which host application showed it to this user
        }
        if (kind == null && detail != null) {                    // a search: its mnemonic or kind is the first word
            kind = detail.trim().split("\\s+", 2)[0];
        }
        if (request.getAttribute("drishti.net.claims") instanceof com.ash.drishtiplatform.framework.net.security.OnBehalfOf.Claims c) {
            // Drishti*net: a request another node forwarded for its user: both nodes and the request id, as the forwarding node records it
            detail = (detail == null ? "" : detail + " ") + "net:from " + c.origin() + " request " + c.request();
        }
        sink.record(new AccessLog.Event(Instant.now(), who.user(), action, kind, id, detail, date == null || date.isBlank() ? null : date));
    }

    /** The view audit's line of an answered read (nothing unless the kind's contract says {@code audit: every-view}). */
    private void audit(HttpServletRequest request) {
        ViewAudit va = views.getIfAvailable();
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String surface = pattern == null ? null : SURFACES.get(pattern.toString());
        if (va == null || surface == null || !(request.getAttribute(Principal.ATTRIBUTE) instanceof Principal who)) {
            return;
        }
        @SuppressWarnings("unchecked")
        Map<String, String> vars = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        String id = vars == null ? null : vars.get("id");
        String query = request.getParameter("q") != null ? request.getParameter("q")
                : surface.equals("history") ? historyDetail(request) : request.getParameter("paths");
        String kind = vars == null ? null : vars.get("kind");
        if (kind == null && query != null) {                     // a search: its mnemonic or kind is the first word
            kind = query.trim().split("\\s+", 2)[0];
        }
        if (!va.audited(kind)) {
            return;                                             // a plain kind: nothing more is done
        }
        Long rows = request.getAttribute(ViewAudit.ROWS) instanceof Long n ? n : id != null && !surface.equals("history") ? 1L : null;
        String share = request.getHeader(SHARE_HEADER);
        String through = share != null && com.ash.drishtiplatform.framework.identity.collab.Ulid.valid(share.trim(), "sh_") ? "share " + share.trim()
                : ViewAudit.through(request, who);
        va.viewed(who, new ViewAudit.View(surface, kind, id, query, rows, date(request), through));
    }

    private static String date(HttpServletRequest request) {
        String date = request.getHeader(AsOfResolver.HEADER);
        return date == null || date.isBlank() ? request.getParameter("asOf") : date;
    }

    /**
     * Records a read a typed kernel call made for a person (KERNEL_AND_MODULES.md section 2.3): the row its REST path would have written
     * ({@code raw}, {@code history}, {@code search}), so a module's reads are in the access log as a client's are, and the view audit's line.
     */
    public void record(Principal who, String action, String kind, String id, String detail, String date) {
        record(who, action, kind, id, detail, date, null);
    }

    /** As {@link #record(Principal, String, String, String, String, String)}, with the rows the call answered for the view audit. */
    public void record(Principal who, String action, String kind, String id, String detail, String date, Long rows) {
        ViewAudit va = views.getIfAvailable();
        if (va != null && who != null) {
            String k = kind == null && detail != null ? detail.trim().split("\\s+", 2)[0] : kind;
            Long n = rows != null ? rows : id != null && !"history".equals(action) ? Long.valueOf(1) : null;
            va.viewed(who, new ViewAudit.View(action, k, id, detail, n, date, ViewAudit.through(null, who)));
        }
        AccessLog sink = log.getIfAvailable();
        if (!enabled || who == null || who.roles().contains("service") || sink == null) {
            return;
        }
        String said = who.embedApp() != null ? "embed:" + who.embedApp() : detail;
        String k = kind == null && said != null ? said.trim().split("\\s+", 2)[0] : kind;
        sink.record(new AccessLog.Event(Instant.now(), who.user(), action, k, id, said, date == null || date.isBlank() ? null : date));
    }

    /** The series' path, or a history's range as asked ({@code days=30}, {@code range=3M}, {@code from=..&to=..}). */
    private static String historyDetail(HttpServletRequest request) {
        if (request.getParameter("path") != null) {
            return request.getParameter("path");
        }
        StringBuilder b = new StringBuilder();
        for (String k : new String[] {"days", "range", "from", "to", "fields", "knownAt"}) {
            String v = request.getParameter(k);
            if (v != null && !v.isBlank()) {
                b.append(b.length() == 0 ? "" : "&").append(k).append('=').append(v);
            }
        }
        return b.length() == 0 ? null : b.toString();
    }
}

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
package com.ash.drishtiplatform.framework.server.compute;

import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.compute.lookup.LookupHost;
import com.ash.drishtiplatform.framework.compute.lookup.LookupHub;
import com.ash.drishtiplatform.framework.compute.lookup.LookupSourcePlugin;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The explicit live lookup (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"): {@code POST /api/v1/lookup/{kind}/{id}} looks ONE id up for the
 * person, who must hold {@link LookupHost#PERMISSION} (checked here before anything runs, and again by the connector); the answer is the
 * document, or the words of why not. {@code GET /api/v1/lookup} is each lookup connector's health and the doctor's checks, fetching nothing
 * (administrators).
 */
@RestController
@RequestMapping("/api/v1")
public class LookupController {

    private final Entitlements entitlements;
    private final LookupHub hub = LookupHub.get();
    /** The connectors' board: a lookup connector's health is the registry's (its state, then its own check through the one guard). */
    private final SourceRegistry registry;

    public LookupController(Entitlements entitlements, SourceRegistry registry) {
        this.entitlements = entitlements;
        this.registry = registry;
    }

    @PostMapping("/lookup/{kind}/{id}")
    public Map<String, Object> lookup(@PathVariable String kind, @PathVariable String id, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        if (!entitlements.mayOpen(p, kind)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " may not open kind " + kind);
        }
        entitlements.requirePermission(p, LookupHost.PERMISSION);
        LookupSourcePlugin c = hub.forKind(kind).orElseThrow(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND,
                "live lookup is off on this site for kind " + kind + " (an administrator turns it on: DRISHTI_NEWS_LOOKUP_ENABLED with DRISHTI_NEWS_LOOKUP_INTERNAL_OK)"));
        LookupSourcePlugin.Outcome o = c.lookup(new EntityRef(kind, id), ReactiveHostImpl.viewerOf(p));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", kind);
        out.put("id", id);
        out.put("status", o.status());
        out.put("fetched", o.fetched());
        if (o.doc() != null) {
            out.put("document", o.doc());
        }
        if (!o.words().isBlank()) {
            out.put("why", o.words());
        }
        out.put("connector", c.name());
        return out;
    }

    /**
     * What this person is offered for one id ({@code GET /api/v1/lookup/offer?id=QUOTE-TSLA[&kind=quote]}): the console's Look up live and
     * LOOKUP draw it. Without a kind, the kind whose ids start {@code <KIND>-} among the running lookup connectors'. {@code lookup: false}
     * (with the words of why) when no lookup takes the id; else {@code offered}, the words of why not, and the notice of where the name goes.
     * Fetches nothing.
     */
    @GetMapping("/lookup/offer")
    public Map<String, Object> offer(@org.springframework.web.bind.annotation.RequestParam String id,
            @org.springframework.web.bind.annotation.RequestParam(required = false, defaultValue = "") String kind,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        String k = kind.isBlank() ? inferred(id) : kind.strip();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        java.util.Optional<LookupSourcePlugin> c = k == null ? java.util.Optional.empty() : hub.forKind(k);
        if (c.isEmpty()) {
            out.put("lookup", false);
            out.put("why", k == null
                    ? "No live lookup takes " + id + " on this site (a quote is QUOTE-<ticker>, headlines NEWS-<name>; an administrator turns lookup on: "
                            + "DRISHTI_NEWS_LOOKUP_ENABLED with DRISHTI_NEWS_LOOKUP_INTERNAL_OK)."
                    : "Live lookup is off on this site for " + k + " (an administrator turns it on: DRISHTI_NEWS_LOOKUP_ENABLED with DRISHTI_NEWS_LOOKUP_INTERNAL_OK).");
            return out;
        }
        out.put("lookup", true);
        out.put("kind", k);
        out.put("connector", c.get().name());
        LookupSourcePlugin.Offer o = c.get().offer(new EntityRef(k, id), ReactiveHostImpl.viewerOf(p));
        boolean open = entitlements.mayOpen(p, k);
        out.put("offered", o.offered() && open);
        out.put("why", open ? o.why() : "You may not open " + k + ".");
        out.put("notice", o.notice());
        out.put("source", o.source());
        return out;
    }

    /** The kind of an id among the running lookup connectors' kinds: QUOTE-TSLA is quote's; null when none takes it. */
    private String inferred(String id) {
        for (LookupSourcePlugin c : hub.connectors()) {
            for (String k : new java.util.TreeSet<>(c.manifest().kinds())) {
                String prefix = k.toUpperCase(java.util.Locale.ROOT) + "-";
                if (id.regionMatches(true, 0, prefix, 0, prefix.length()) && id.length() > prefix.length()) {
                    return k;
                }
            }
        }
        return null;
    }

    @GetMapping("/lookup")
    public Map<String, Object> status(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> out = new LinkedHashMap<>();
        for (LookupSourcePlugin c : hub.connectors()) {
            var h = registry.health(c.name());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("health", h.state().name());
            m.put("reasons", h.reasons());
            m.put("checks", c.checks());
            m.put("stats", c.cacheStats());
            out.put(c.name(), m);
        }
        return Map.of("connectors", out, "running", List.copyOf(out.keySet()));
    }
}

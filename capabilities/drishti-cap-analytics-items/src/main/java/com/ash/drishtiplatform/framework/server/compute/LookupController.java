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

    public LookupController(Entitlements entitlements) {
        this.entitlements = entitlements;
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

    @GetMapping("/lookup")
    public Map<String, Object> status(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> out = new LinkedHashMap<>();
        for (LookupSourcePlugin c : hub.connectors()) {
            var h = c.health();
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

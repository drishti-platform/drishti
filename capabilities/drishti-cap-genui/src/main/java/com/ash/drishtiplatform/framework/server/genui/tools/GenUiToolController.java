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
package com.ash.drishtiplatform.framework.server.genui.tools;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.genui.GenUiAppCheck;
import com.ash.drishtiplatform.framework.server.genui.GenUiApps;
import com.ash.drishtiplatform.framework.server.genui.GenUiController;
import com.ash.drishtiplatform.framework.server.genui.GenUiException;
import com.ash.drishtiplatform.framework.server.genui.GenUiLayers;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the GenUI tools' Drishti backend asks before it hands a model anything (docs/guides/GENUI_GUIDE.md, the tools):
 * <ul>
 *   <li>{@code GET /api/v1/genui/language}: the caller's card facts: the layers usable for this person now (sutra always; {@code elements}
 *   when the site offers it and at least one kind; {@code code} when the site offers it, its sandbox is healthy and the person holds
 *   {@code genui:code}), the Elements kinds offered, whether AI is on, the application limits, and the permissions the caller holds among
 *   those their applications name ({@link #permissions}: what a driven session's reader starts with). A layer that is off is absent, never "off"
 *   (Rachana LEVEL-1.12 2.20.8); the kit writes the card from these facts with the same writer as its standalone backend;</li>
 *   <li>{@code GET /api/v1/genui/elements} ({@code query}, {@code limit}, {@code library}) and {@code GET /api/v1/genui/elements/{kind}}: the
 *   offered Elements kinds ({@link GenUiElements}); with the elements layer not usable for the caller they answer nothing
 *   ({@code RGK-214}).</li>
 * </ul>
 * Reads only, as the caller; never a row. Needs {@code drishti.genui.enabled}.
 */
@RestController
@RequestMapping("/api/v1/genui")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiToolController {

    /** The permission a person needs for code panels (contract addendum A1). */
    public static final String CODE_PERMISSION = "genui:code";

    private final GenUiLayers layers;
    private final GenUiElements elements;
    private final GenUiApps apps;
    private final boolean ai;

    public GenUiToolController(GenUiLayers layers, GenUiElements elements, GenUiApps apps, @Value("${drishti.ai.enabled:false}") boolean ai) {
        this.layers = layers;
        this.elements = elements == null ? GenUiElements.none() : elements;
        this.apps = apps;
        this.ai = ai;
    }

    /** The layers this person may use now, lowest first. */
    public List<String> usable(Principal who) {
        List<String> out = new ArrayList<>();
        out.add(GenUiLayers.SUTRA);
        if (layers.allows(GenUiLayers.ELEMENTS) && !elements.offered().isEmpty()) {
            out.add(GenUiLayers.ELEMENTS);
        }
        if (layers.allows(GenUiLayers.CODE) && apps.signInOn() && apps.holds(who, CODE_PERMISSION)) {
            out.add(GenUiLayers.CODE);
        }
        return out;
    }

    @GetMapping("/language")
    public Map<String, Object> language(@RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        List<String> on = usable(who);
        GenUiAppCheck check = apps.checker();
        Map<String, Object> limits = new LinkedHashMap<>();
        limits.put("pages", check.limits().pages());
        limits.put("panels_per_page", check.limits().panels());
        limits.put("files", check.limits().files());
        limits.put("file_bytes", check.limits().fileBytes());           // review S15 R2: the largest file of an application folder
        limits.put("code_panels_per_page", check.limits().codePanels());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("layers", on);
        out.put("kinds", on.contains(GenUiLayers.ELEMENTS) ? elements.offered() : List.of());
        out.put("ai", ai ? "on" : "off");
        out.put("limits", limits);
        out.put("permissions", permissions(who));
        return out;
    }

    /**
     * The permissions the caller holds among those the applications they see name (an application's {@code requires} and its pages'), and
     * {@code genui:code} when held (review S15 R1 3.6): the reader a driven session starts as holds these and no more. Names only, sorted.
     */
    public List<String> permissions(Principal who) {
        java.util.TreeSet<String> named = new java.util.TreeSet<>();
        named.add(CODE_PERMISSION);
        for (List<GenUiApps.Version> versions : apps.list(who).values()) {
            for (GenUiApps.Version v : versions) {
                named.addAll(v.capability().requires());
                v.capability().pages().forEach(pg -> {
                    if (pg.requires() != null) {
                        named.add(pg.requires());
                    }
                });
            }
        }
        List<String> out = new ArrayList<>();
        for (String p : named) {
            if (apps.holds(who, p)) {
                out.add(p);
            }
        }
        return out;
    }

    @GetMapping("/elements")
    public Map<String, Object> search(@RequestParam(name = "query", required = false) String query, @RequestParam(name = "limit", required = false) Integer limit,
            @RequestParam(name = "library", required = false) String library, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!usable(who).contains(GenUiLayers.ELEMENTS)) {
            out.put("results", List.of());
            out.put("count", 0);
            out.putAll(GenUiController.error("RGK-214", "the elements layer is not on your card here: get_language lists the layers you may use"));
            return out;
        }
        List<Map<String, Object>> hits = elements.search(cut(query, 200), limit == null ? 10 : limit, cut(library, 64));
        out.put("results", hits);
        out.put("count", hits.size());
        out.put("hint", "get_element gives a kind's typed props, events, binds and its option schema");
        return out;
    }

    @GetMapping("/elements/{kind}")
    public Map<String, Object> one(@PathVariable String kind, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        if (!usable(who).contains(GenUiLayers.ELEMENTS) || kind == null || !kind.matches("el\\.[a-z][a-z0-9-]{0,62}")) {
            throw GenUiException.notFound("element");
        }
        Map<String, Object> out = elements.get(kind);
        if (!Boolean.TRUE.equals(out.get("found"))) {               // the words of a kind not offered: the Core construct to write
            throw new GenUiException(404, "DRS-404", "element not found" + (out.get("use") != null ? ": write " + out.get("use") : ""));
        }
        return out;
    }

    private static String cut(String s, int max) {
        return s == null ? "" : s.length() > max ? s.substring(0, max) : s;
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }
}

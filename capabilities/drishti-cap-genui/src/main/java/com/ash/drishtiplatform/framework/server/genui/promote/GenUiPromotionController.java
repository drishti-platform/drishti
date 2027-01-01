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
package com.ash.drishtiplatform.framework.server.genui.promote;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.server.genui.GenUiApps;
import com.ash.drishtiplatform.framework.server.genui.GenUiAudit;
import com.ash.drishtiplatform.framework.server.genui.GenUiController;
import com.ash.drishtiplatform.framework.server.genui.GenUiException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Promotion (docs/guides/GENUI_GUIDE.md, promotion):
 * <ul>
 *   <li>{@code GET /api/v1/genui/promoted}: the promoted applications of the installed modules the caller may open; for an approver also the
 *   refused ones with their reasons;</li>
 *   <li>{@code POST /api/v1/genui/apps/{app}/versions/{version}/promotion} ({@code {module, note}}): request that the approved version go into
 *   a module (a token with {@code genui:drive}, or a person); {@code GET /api/v1/genui/promotions}: the requests; {@code POST
 *   /api/v1/genui/promotions/{id}/decline} ({@code {comment}}): an approver declines one;</li>
 *   <li>{@code POST /api/v1/genui/apps/{app}/versions/{version}/export}: an approver takes the approved version as the folder a module ships
 *   (token-never).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/genui")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiPromotionController {

    private final GenUiPromotion promotion;
    private final GenUiPromoted promoted;
    private final GenUiApps apps;
    private final GenUiAudit audit;

    public GenUiPromotionController(GenUiPromotion promotion, GenUiPromoted promoted, GenUiApps apps, GenUiAudit audit) {
        this.promotion = promotion;
        this.promoted = promoted;
        this.apps = apps;
        this.audit = audit;
    }

    @GetMapping("/promoted")
    public Map<String, Object> promoted(@RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiPromoted.State s = promoted.now();
        List<Map<String, Object>> open = s.apps().values().stream().filter(a -> promoted.mayOpen(who, a)).map(GenUiPromoted.App::toMap).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("apps", open);
        out.put("count", open.size());
        if (apps.mayDecide(who)) {
            out.put("refused", s.refused().stream().map(GenUiPromoted.Refused::toMap).toList());
        }
        return out;
    }

    @PostMapping("/apps/{app}/versions/{version}/promotion")
    public Map<String, Object> request(@PathVariable String app, @PathVariable String version, @RequestBody(required = false) Map<String, Object> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        Map<String, Object> b = body == null ? Map.of() : body;
        GenUiPromotion.Request r = promotion.request(who, app, version, str(b.get("module")), str(b.get("note")));
        audit.app(who, "genui.app.promotion-request", r.app(), "version=" + r.version() + " module=" + r.module() + " request=" + r.id(), true);
        return r.toMap();
    }

    @GetMapping("/promotions")
    public Map<String, Object> requests(@RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        List<Map<String, Object>> list = promotion.requests(who).stream().map(GenUiPromotion.Request::toMap).toList();
        return Map.of("requests", list, "count", list.size());
    }

    @PostMapping("/promotions/{id}/decline")
    public Map<String, Object> decline(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiPromotion.Request r = promotion.decline(who, id, body == null ? null : str(body.get("comment")));
        audit.app(who, "genui.app.promotion-decline", r.app(), "version=" + r.version() + " module=" + r.module() + " request=" + r.id(), true);
        return r.toMap();
    }

    @PostMapping("/apps/{app}/versions/{version}/export")
    public Map<String, Object> export(@PathVariable String app, @PathVariable String version, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        Map<String, String> folder = promotion.export(who, app, version);
        // where the newest request (not a declined one) wants it: the core's applications folder holds <app>/ itself, a module apps/<app>/
        boolean core = promotion.requests(who).stream().filter(r -> r.app().equals(app) && r.version().equals(version) && !GenUiPromotion.DECLINED.equals(r.state()))
                .findFirst().map(r -> ModuleManifest.CORE.equals(r.module())).orElse(false);
        audit.app(who, "genui.app.export", app, "version=" + version + " files=" + folder.size(), true);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("app", app);
        out.put("version", version);
        out.put("folder", core ? app + "/" : "apps/" + app + "/");
        out.put("files", folder);
        out.put("next", core ? "drishti.py module app-add <this answer as a file> --kernel <the core's applications folder, kernel/apps>"
                : "drishti.py module app-add <this answer as a file> --module <module folder>, then module pack");
        return out;
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> unreadable(Exception e) {
        return ResponseEntity.status(400).body(GenUiController.error("DRS-400", "the request is not readable: a JSON object body"));
    }
}

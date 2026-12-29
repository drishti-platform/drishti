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
package com.ash.drishtiplatform.framework.server.genui;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /api/v1/genui/local-app} (docs/guides/API_REFERENCE.md, GenUI): a local model drafts an L1 application one page at a time over a server-made plan
 * ({@link GenUiLocalApp}). {@code GET}: whether it is offered here, why not, the ship rule's verdict and numbers, the recipes (no model call). {@code POST}
 * {@code {request, recipe?}}: the draft ({@code outcome}, {@code message}, {@code experimental}, {@code plan}, {@code app} the application document, {@code pages}
 * each with its Sutra, tries and seconds). Nothing is stored. The routes exist only while {@code drishti.genui.enabled}, {@code drishti.ai.enabled} and
 * {@code drishti.genui.local-app.enabled} are all true (off = absent, 404); with them on, the draft still answers {@code switched-off} until the ship rule passes.
 */
@RestController
@RequestMapping("/api/v1/genui")
@ConditionalOnProperty(name = {"drishti.genui.enabled", "drishti.ai.enabled", "drishti.genui.local-app.enabled"}, havingValue = "true")
public class GenUiLocalAppController {

    static final int MAX_REQUEST = GenUiAskController.MAX_QUESTION;
    private final GenUiLocalApp app;

    public GenUiLocalAppController(GenUiLocalApp app) {
        this.app = app;
    }

    @GetMapping("/local-app")
    public Map<String, Object> state() {
        Map<String, Object> out = new java.util.LinkedHashMap<>(app.state());
        out.put("max_request", MAX_REQUEST);
        return out;
    }

    @PostMapping("/local-app")
    public Map<String, Object> build(@RequestBody(required = false) Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        if (body == null || !(body.get("request") instanceof String r) || r.isBlank()) {
            throw GenUiException.bad("request is required: what the application is for, in words");
        }
        if (r.length() > MAX_REQUEST) {
            throw GenUiException.bad("request is at most " + MAX_REQUEST + " characters");
        }
        Object recipe = body.get("recipe");
        if (recipe != null && !(recipe instanceof String)) {
            throw GenUiException.bad("recipe is a recipe id, as GET /api/v1/genui/local-app lists them");
        }
        return app.build(who, r, (String) recipe).json();
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> unreadable(Exception e) {
        return ResponseEntity.status(400).body(GenUiController.error("DRS-400", "the request is not readable: a JSON object body with request"));
    }
}

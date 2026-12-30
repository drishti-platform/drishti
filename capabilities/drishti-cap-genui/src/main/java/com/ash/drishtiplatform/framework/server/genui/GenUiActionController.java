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
import com.fasterxml.jackson.databind.JsonNode;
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
 * The GenUI endpoint set, part 4 (docs/guides/API_REFERENCE.md, GenUI actions): the action contracts offered to the caller ({@link GenUiActions}).
 * {@code GET /actions} lists them (names, words and the input's shape, never a value); {@code GET /actions/{id}} answers one;
 * {@code POST /actions/{id}/dry-run} runs every check as the caller and submits nothing (the agents' way, scope {@code genui:use});
 * {@code POST /actions/{id}} submits through the write-back front door and answers the one {@code FormAnswer} (token-never: a person
 * confirms it). An action that is not offered to the caller answers {@code 404 DRS-404}, as an unknown one does.
 */
@RestController
@RequestMapping("/api/v1/genui/actions")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiActionController {

    private final GenUiActions actions;

    public GenUiActionController(GenUiActions actions) {
        this.actions = actions;
    }

    @GetMapping
    public Map<String, Object> list(@RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        List<Map<String, Object>> offered = actions.describe(who);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("actions", offered);
        out.put("count", offered.size());
        return out;
    }

    @GetMapping("/{id}")
    public Map<String, Object> one(@PathVariable String id, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return actions.describe(who, id);
    }

    @PostMapping("/{id}/dry-run")
    public Map<String, Object> dryRun(@PathVariable String id, @RequestBody(required = false) JsonNode body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return actions.dryRun(who, id, body);
    }

    /** {@code 202} when sent (the change is queued or awaits approval), {@code 422} when refused (nothing was submitted). */
    @PostMapping("/{id}")
    public ResponseEntity<Map<String, Object>> submit(@PathVariable String id, @RequestBody(required = false) JsonNode body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        Map<String, Object> out = actions.submit(who, id, body);
        boolean sent = out.get("answer") instanceof Map<?, ?> a && "sent".equals(a.get("outcome"));
        return ResponseEntity.status(sent ? 202 : 422).body(out);
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> unreadable() {
        return ResponseEntity.status(400).body(GenUiController.error("DRS-400", "the body is not JSON"));
    }
}

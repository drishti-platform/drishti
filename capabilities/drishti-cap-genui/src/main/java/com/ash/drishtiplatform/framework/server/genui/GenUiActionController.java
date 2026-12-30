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
 *
 * <p>A service action ({@code handler:}, KV-D1) is confirmed first: {@code POST /actions/{id}/confirm} runs every check as the person and
 * answers the server's words and a single-use token; {@code POST /actions/{id}} with {@code confirmation: <token>} then runs it (or files the
 * request for approval). Both are person only (token-never). Refusals carry {@code ACT-} codes: 400, 404, 409, 410, 412, 422, 423, 428, 429, 503.
 * A {@code job} answers {@code 202} with {@code job: <run id>} ({@link GenUiRunController} follows it); an {@code upload} contract's door is
 * {@code POST /actions/{id}/upload} ({@link GenUiUploadController}).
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

    /** A service action's confirmation: {@code 200} with the words and the token, {@code 422} with the problems (no token). */
    @PostMapping("/{id}/confirm")
    public ResponseEntity<Map<String, Object>> confirm(@PathVariable String id, @RequestBody(required = false) JsonNode body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        Map<String, Object> out = actions.confirm(who, id, body);
        return ResponseEntity.status(Boolean.TRUE.equals(out.get("ok")) ? 200 : 422).headers(GenUiActionController::noStore).body(out);
    }

    /**
     * {@code 202} when sent (the change is queued, awaits approval, or a service action is done), {@code 422} when refused (nothing was
     * submitted), {@code 409} when a request of the same service action and subject already waits.
     */
    @PostMapping("/{id}")
    public ResponseEntity<Map<String, Object>> submit(@PathVariable String id, @RequestBody(required = false) JsonNode body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        Map<String, Object> out = actions.submit(who, id, body);
        boolean sent = out.get("answer") instanceof Map<?, ?> a && "sent".equals(a.get("outcome"));
        int refused = switch (String.valueOf(out.get("code"))) {
            case "ACT-409" -> 409;
            case "ACT-423" -> 423;
            case "ACT-429" -> 429;
            case "ACT-503" -> 503;
            default -> 422;
        };
        return ResponseEntity.status(sent ? 202 : refused).headers(GenUiActionController::noStore).body(out);
    }

    /**
     * No answer of a confirmation or a submit is kept by a cache or a proxy (a submit may carry a value shown once; a confirmation a token):
     * {@code Cache-Control: no-store} and {@code Pragma: no-cache} on every one, refusals included.
     */
    static void noStore(org.springframework.http.HttpHeaders h) {
        h.setCacheControl("no-store");
        h.setPragma("no-cache");
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).headers(GenUiActionController::noStore).body(GenUiController.error(e.code(), e.getMessage()));
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> unreadable() {
        return ResponseEntity.status(400).headers(GenUiActionController::noStore).body(GenUiController.error("DRS-400", "the body is not JSON"));
    }
}

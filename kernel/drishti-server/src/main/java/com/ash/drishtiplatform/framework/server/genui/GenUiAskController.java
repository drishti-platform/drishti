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

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/v1/genui/ask} (docs/guides/API_REFERENCE.md section 41, Ask): {@code {question}} in, the loop's answer out ({@link GenUiAsk}): {@code outcome}
 * {@code published} or {@code fallback} with the author's own board and its {@code url}, {@code declined} or {@code ask} with words, {@code refused} when the AI policy
 * or the model said no, {@code switched-off} when the prompt card was refused or no model is configured. The route exists only while both
 * {@code drishti.genui.enabled} and {@code drishti.ai.enabled} are true (off = absent, 404). It writes one board of the caller's own (counted against their cap).
 */
@RestController
@RequestMapping("/api/v1/genui")
@ConditionalOnProperty(name = {"drishti.genui.enabled", "drishti.ai.enabled"}, havingValue = "true")
public class GenUiAskController {

    static final int MAX_QUESTION = 400;
    private final GenUiAsk ask;
    private final String urlTemplate;

    public GenUiAskController(GenUiAsk ask, @Value("${drishti.genui.board-url:}") String urlTemplate) {
        this.ask = ask;
        this.urlTemplate = urlTemplate == null ? "" : urlTemplate.strip();
    }

    /**
     * Whether Ask is here: an answer (with the route present only while both switches are on) is the console's one cheap read to decide whether its command bar
     * offers {@code ask}. It runs no model, writes no board and logs no event; a server with GenUI or AI off, with no model configured or with a refused prompt card answers 404 (server-wide facts only, so the console may keep the answer per server).
     */
    @org.springframework.web.bind.annotation.GetMapping("/ask")
    public Map<String, Object> available() {
        if (!ask.available()) {
            throw GenUiException.notFound("ask");                        // no usable card or no model: Ask is absent, as with the switches off
        }
        return Map.of("available", true, "max_question", MAX_QUESTION);
    }

    @PostMapping("/ask")
    public Map<String, Object> ask(@RequestBody(required = false) Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        if (body == null || !(body.get("question") instanceof String q) || q.isBlank()) {
            throw GenUiException.bad("question is required: the question in words");
        }
        if (q.length() > MAX_QUESTION) {
            throw GenUiException.bad("question is at most " + MAX_QUESTION + " characters");
        }
        GenUiAsk.Answer a = ask.ask(who, q);
        Map<String, Object> out = new java.util.LinkedHashMap<>(a.json());
        if (a.board() != null) {
            out.put("url", GenUiBoardController.boardUrl(urlTemplate, a.board().id()));
        }
        return out;
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> unreadable(Exception e) {
        return ResponseEntity.status(400).body(GenUiController.error("DRS-400", "the request is not readable: a JSON object body with question"));
    }
}

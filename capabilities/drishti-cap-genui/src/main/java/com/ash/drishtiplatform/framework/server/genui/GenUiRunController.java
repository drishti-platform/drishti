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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The runs of job actions (KV-D1 D1-10; docs/guides/API_REFERENCE.md, GenUI runs). {@code GET /runs} lists the runs the caller sees (their own,
 * an administrator's every run, and the runs of contracts whose {@code watch} roles they hold), newest first, filtered by {@code action} and
 * {@code state}; {@code GET /runs/{id}} answers one ({@code 404 ACT-404} for a run the caller does not see, as for an unknown one).
 * {@code POST /runs/{id}/cancel/confirm} answers the server's words and a single-use token; {@code POST /runs/{id}/cancel} with
 * {@code {confirmation}} asks the run to stop (cooperative: the run stops at its next check). Refusals: 403 (may watch, may not cancel), 404, 409
 * (ended), 410, 428. Cancel is a person's (token-never). The same rows are the live read {@code kernel.job-runs}.
 */
@RestController
@RequestMapping("/api/v1/genui/runs")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiRunController {

    private final GenUiJobs jobs;

    public GenUiRunController(GenUiJobs jobs) {
        this.jobs = jobs;
    }

    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) String action, @RequestParam(required = false) String state,
            @RequestParam(defaultValue = "100") int limit, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        List<Map<String, Object>> rows = jobs.rows(who, blank(action), blank(state), limit);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("runs", rows);
        out.put("count", rows.size());
        return out;
    }

    @GetMapping("/{id}")
    public Map<String, Object> one(@PathVariable String id, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return jobs.one(who, id);
    }

    @PostMapping("/{id}/cancel/confirm")
    public Map<String, Object> confirm(@PathVariable String id, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return jobs.confirmCancel(who, id);
    }

    @PostMapping("/{id}/cancel")
    public Map<String, Object> cancel(@PathVariable String id, @RequestBody(required = false) JsonNode body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        String token = body != null && body.path("confirmation").isTextual() ? body.path("confirmation").asText() : null;
        return jobs.cancel(who, id, token);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }
}

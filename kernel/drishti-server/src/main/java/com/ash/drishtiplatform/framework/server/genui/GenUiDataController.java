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
 * The GenUI endpoint set, part 2 (docs/guides/API_REFERENCE.md section 41): {@code GET /api/v1/genui/tables} and {@code /tables/{name}} (the
 * tables the caller may use, their columns, masks and the contract's words; names only, never a row) and {@code POST /api/v1/genui/check} (a
 * posted Sutra compiled as the caller; a read-post, so a read token may call it). A table the caller may not read answers exactly as an
 * unknown one ({@code 404 DRS-404}, never 403). Errors are {@code {error:{code,message}}}.
 */
@RestController
@RequestMapping("/api/v1/genui")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiDataController {

    private final GenUiTables tables;
    private final GenUiCheck check;
    private final GenUiAudit audit;

    public GenUiDataController(GenUiTables tables, GenUiCheck check, GenUiAudit audit) {
        this.tables = tables;
        this.check = check;
        this.audit = audit;
    }

    @GetMapping("/tables")
    public Map<String, Object> list(@RequestParam(name = "query", required = false) String query, @RequestParam(name = "domain", required = false) String domain,
            @RequestParam(name = "limit", required = false) Integer limit, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return tables.list(who, query, domain, limit);
    }

    @GetMapping("/tables/{name}")
    public Map<String, Object> one(@PathVariable String name, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return tables.one(who, name).orElseThrow(() -> GenUiException.notFound("table"));
    }

    @PostMapping("/check")
    public Map<String, Object> check(@RequestBody(required = false) Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        Object sutra = body == null ? null : body.get("sutra");
        if (!(sutra instanceof String text)) {
            throw GenUiException.bad("sutra is required: the text of the Sutra");
        }
        Map<String, Object> result = check.check(who, text);
        audit.check(who, "genui.check", null, result);
        return result;
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }

    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class, org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String, Object>> unreadable(Exception e) {
        return ResponseEntity.status(400).body(GenUiController.error("DRS-400", "the request is not readable: a JSON object body, a whole-number limit"));
    }
}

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
import java.util.LinkedHashMap;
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
 * The GenUI endpoint set for outside agents (docs/guides/API_REFERENCE.md, GenUI), present only while {@code drishti.genui.enabled} is true.
 * This part: the fragment catalogue. {@code POST /api/v1/genui/fragments/search} (words and the shape of the caller's tables; a read-post, so
 * a read token may call it) and {@code GET /api/v1/genui/fragments/{library}/{name}}. Every answer is filtered to what the caller sees; a
 * fragment the caller may not see answers exactly as an unknown one does ({@code 404 DRS-404}, never 403), so search cannot map what exists.
 * Errors are {@code {error:{code,message}}}, the shape the Rachana kit's Drishti backend reads. No route here returns a row.
 */
@RestController
@RequestMapping("/api/v1/genui")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiController {

    private final GenUiCatalogue catalogue;
    private final GenUiVisibility visibility;

    public GenUiController(GenUiCatalogue catalogue, GenUiVisibility visibility) {
        this.catalogue = catalogue;
        this.visibility = visibility;
    }

    @PostMapping("/fragments/search")
    public Map<String, Object> search(@RequestBody(required = false) Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return catalogue.search(GenUiCatalogue.Query.of(body), visibility.of(who)).json();
    }

    @GetMapping("/fragments/{library}/{name}")
    public Map<String, Object> fragment(@PathVariable String library, @PathVariable String name,
            @RequestParam(name = "major", required = false) Integer major, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return catalogue.get(library, name, major, Map.of(), visibility.ofCall(who)).orElseThrow(() -> GenUiException.notFound("fragment"));
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(error(e.code(), e.getMessage()));
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> unreadable(org.springframework.http.converter.HttpMessageNotReadableException e) {
        return ResponseEntity.status(400).body(error("DRS-400", "the body is not a JSON object"));
    }

    public static Map<String, Object> error(String code, String message) {
        Map<String, Object> inner = new LinkedHashMap<>();
        inner.put("code", code);
        inner.put("message", message);
        return Map.of("error", inner);
    }
}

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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * Published reads (docs/guides/API_REFERENCE.md, GenUI reads; {@link GenUiReads}): {@code GET /reads} lists the reads offered to the caller
 * (names, words, columns; never a row); {@code GET /reads/{table}?start&size&sort&q&filter.<column>} answers one window as the caller. A read
 * that is not offered answers {@code 404 ACT-404}, as an unknown one does. Person only: no token reads them (security settings' token-never).
 */
@RestController
@RequestMapping("/api/v1/genui/reads")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiReadController {

    private final GenUiReads reads;

    public GenUiReadController(GenUiReads reads) {
        this.reads = reads;
    }

    @GetMapping
    public Map<String, Object> list(@RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (GenUiData.Table t : reads.tables(who)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("table", t.name());
            m.put("title", t.title());
            if (!t.words().isEmpty()) {
                m.put("about", t.words());
            }
            m.put("key", t.grain());
            m.put("live", t.live());
            m.put("columns", t.columns().stream().map(GenUiReadController::column).toList());
            out.add(m);
        }
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("reads", out);
        answer.put("count", out.size());
        return answer;
    }

    private static Map<String, Object> column(GenUiData.Col c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", c.name());
        m.put("type", c.type());
        if (c.words() != null && !c.words().isEmpty()) {
            m.put("words", c.words());
        }
        if (c.masked()) {
            m.put("masked", true);
        }
        return m;
    }

    @GetMapping("/{table:.+}")
    public Map<String, Object> page(@PathVariable String table, @RequestParam Map<String, String> params, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return reads.page(who, table, params);
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }
}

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
package com.ash.drishtiplatform.framework.server.issues;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The issues over HTTP (docs/guides/DATA_QUALITY.md, section 5): the list a person may see, one issue, opening one by hand and the
 * five actions. The conversation is the thread API on the issue's kind and {@code issue:<id>}.
 */
@RestController
@RequestMapping("/api/v1/issues")
public class IssueController {

    private final IssueService issues;

    public IssueController(IssueService issues) {
        this.issues = issues;
    }

    @GetMapping
    public Map<String, Object> list(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestParam(required = false) String state,
            @RequestParam(required = false) String kind, @RequestParam(defaultValue = "false") boolean mine, @RequestParam(defaultValue = "200") int limit) {
        List<Map<String, Object>> rows = issues.list(p, blank(state), blank(kind), mine, Math.min(Math.max(1, limit), 1000)).stream().map(i -> issues.view(p, i)).toList();
        return Map.of("issues", rows, "count", rows.size());
    }

    @GetMapping("/{id}")
    public Map<String, Object> one(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @PathVariable String id) {
        return issues.view(p, issues.visible(p, id));
    }

    /** Opens an issue by hand: {@code {pack, kind, date, rule?, title, severity?}}. */
    @PostMapping
    public Map<String, Object> open(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body) {
        Issue i = issues.open(p, text(body, "pack"), required(body, "kind"), date(required(body, "date")), text(body, "rule"), required(body, "title"),
                text(body, "severity"));
        return issues.view(p, i);
    }

    /** {@code acknowledge}, {@code resolve}, {@code waive}, {@code reopen} or {@code assign}: {@code {reason?, user?, until?}}. */
    @PostMapping("/{id}/{action}")
    public Map<String, Object> act(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @PathVariable String id, @PathVariable String action,
            @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> b = body == null ? Map.of() : body;
        String until = text(b, "until");
        return issues.view(p, issues.act(p, id, action, text(b, "reason"), text(b, "user"), until == null ? null : date(until)));
    }

    private static String text(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v == null ? null : blank(String.valueOf(v));
    }

    private static String required(Map<String, Object> b, String k) {
        String v = text(b, k);
        if (v == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, k + " is required");
        }
        return v;
    }

    static LocalDate date(String s) {
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a date is ISO (2026-12-24), not '" + s + "'");
        }
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}

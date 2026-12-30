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
package com.ash.drishtiplatform.framework.server.genui.tools;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.genui.GenUiController;
import com.ash.drishtiplatform.framework.server.genui.GenUiException;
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
 * The stream routes ({@link GenUiStreams}): {@code POST /api/v1/genui/streams} ({@code {head, plan?, title?}}),
 * {@code POST /api/v1/genui/streams/{id}/panels} ({@code {panel}}), {@code POST /api/v1/genui/streams/{id}/end}; and for the stream's owner
 * (the console's board page) {@code GET /api/v1/genui/streams/{id}/ops?after=N}. A token needs {@code genui:use}. Needs
 * {@code drishti.genui.enabled}.
 */
@RestController
@RequestMapping("/api/v1/genui/streams")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiStreamController {

    private final GenUiStreams streams;

    public GenUiStreamController(GenUiStreams streams) {
        this.streams = streams;
    }

    @PostMapping
    public Map<String, Object> begin(@RequestBody(required = false) Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return streams.begin(who, body);
    }

    @PostMapping("/{id}/panels")
    public Map<String, Object> panel(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return streams.panel(who, id, body);
    }

    @PostMapping("/{id}/end")
    public Map<String, Object> end(@PathVariable String id, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return streams.end(who, id);
    }

    @GetMapping("/{id}/ops")
    public Map<String, Object> ops(@PathVariable String id, @RequestParam(name = "after", required = false, defaultValue = "0") long after,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiStreams.Ops ops = streams.ops(who, id, after);
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("stream", id);
        out.put("after", after);
        out.put("from", ops.from());                        // past after: the ops between were dropped (the board page reloads the board)
        out.put("ops", ops.ops());
        out.put("next", ops.next());
        out.put("state", ops.state());
        return out;
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }

    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String, Object>> unreadable() {
        return ResponseEntity.status(400).body(GenUiController.error("DRS-400", "the request is not readable: a JSON object body"));
    }
}

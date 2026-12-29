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
package com.ash.drishtiplatform.framework.server.genui.drive;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.genui.GenUiController;
import com.ash.drishtiplatform.framework.server.genui.GenUiException;
import com.fasterxml.jackson.databind.JsonNode;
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
 * Driven sessions (docs/guides/GENUI_GUIDE.md, drive and test): {@code GET /api/v1/genui/drive/{app}/versions/{version}} answers the session's
 * material (files, scenarios in the one format, synthetic rows from the contracts' samples for the tables offered to the caller);
 * {@code POST /api/v1/genui/drive/{app}/versions/{version}/actions/{action}} is a write of the session: always a dry run of the checks only.
 * A token needs {@code genui:drive}. Needs {@code drishti.genui.enabled}; the AI layer is not needed.
 */
@RestController
@RequestMapping("/api/v1/genui/drive")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiDriveController {

    private final GenUiDrive drive;

    public GenUiDriveController(GenUiDrive drive) {
        this.drive = drive;
    }

    @GetMapping("/{app}/versions/{version}")
    public Map<String, Object> open(@PathVariable String app, @PathVariable String version, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return drive.open(who, app, version);
    }

    @PostMapping("/{app}/versions/{version}/actions/{action}")
    public Map<String, Object> action(@PathVariable String app, @PathVariable String version, @PathVariable String action,
            @RequestBody(required = false) JsonNode body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return drive.action(who, app, version, action, body);
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> unreadable(Exception e) {
        return ResponseEntity.status(400).body(GenUiController.error("DRS-400", "the request is not readable: a JSON object body"));
    }
}

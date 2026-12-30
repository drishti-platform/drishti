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
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The door of an {@code upload} contract (KV-D1 D1-11; docs/guides/API_REFERENCE.md, GenUI uploads): {@code POST /actions/{id}/upload?name=<the
 * file's name>} with the file's raw bytes as the body (any content type; the server decides the type by content and ending, never by the header).
 * The length is checked before a byte is read when the client sends it, and again while reading. Answers {@code 201} with
 * {@code {handle, name, bytes, mediaType, checks, sha256}}; refusals 404, 409 (another file of yours is travelling to it), 413, 415, 422, 429, 503
 * (a cluster without the shared folder). Person only (token-never): no agent, no code panel sends a file.
 */
@RestController
@RequestMapping("/api/v1/genui/actions")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiUploadController {

    private final GenUiUploads uploads;

    public GenUiUploadController(GenUiUploads uploads) {
        this.uploads = uploads;
    }

    @PostMapping("/{id}/upload")
    public ResponseEntity<Map<String, Object>> upload(@PathVariable String id, @RequestParam(defaultValue = "") String name, HttpServletRequest request,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) throws IOException {
        try (InputStream in = request.getInputStream()) {
            return ResponseEntity.status(201).body(uploads.receive(who, id, name, request.getContentLengthLong(), in));
        }
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }
}

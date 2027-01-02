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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.genui.GenUiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The sandbox routes (L3 contract 1.0, section 4.1), reached through the console edge: {@code GET status}, {@code POST mount}, {@code POST
 * bridge}, {@code POST confirm} under the person's identity, and {@code GET frame/<token>}, the one path that carries no identity (addendum A2,
 * Q3: the token filter lets exactly this path through, and this route refuses a request that carries a cookie or an authorisation header).
 * {@code POST bundles} stores a checked bundle for an author. Every answer of the four calls is HTTP 200 with {@code ok}, except 401 (the token
 * filter), 413 (a body over 1 MB) and 429 (rate). A cross-site call is refused ({@code BR-403}): the browser never talks to this server
 * directly, and a call the console forwards carries no {@code Sec-Fetch-Site} of its own.
 */
@RestController
@RequestMapping("/api/v1/genui/sandbox")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class SandboxController {

    /** The header the console edge adds on {@code mount}: the page's own origin. */
    public static final String PAGE_ORIGIN = "X-Drishti-Page-Origin";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final SandboxService sandbox;

    public SandboxController(SandboxService sandbox) {
        this.sandbox = sandbox;
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return sandbox.status();
    }

    @PostMapping("/mount")
    public ResponseEntity<Map<String, Object>> mount(HttpServletRequest req, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        JsonNode body = body(req);
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(sandbox.mount(who, body, req.getHeader(PAGE_ORIGIN)));
    }

    @PostMapping("/bridge")
    public ResponseEntity<Map<String, Object>> bridge(HttpServletRequest req, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        JsonNode body = body(req);
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(sandbox.bridge(who, body));
    }

    @PostMapping("/confirm")
    public ResponseEntity<Map<String, Object>> confirm(HttpServletRequest req, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        JsonNode body = body(req);
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(sandbox.confirm(who, body));
    }

    @PostMapping("/bundles")
    public Map<String, Object> bundle(HttpServletRequest req, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        JsonNode body = body(req);
        bundleBody(body);
        return sandbox.publish(who, body.get("script").textValue(), body.get("panel"));
    }

    /** {@code {script, panel}}, as {@code /bundles} and the harness route take it. */
    static void bundleBody(JsonNode body) {
        if (!body.path("script").isTextual() || !body.path("panel").isObject() || body.size() != 2) {
            throw GenUiException.bad("{script, panel}: the bundle's text and the code panel's declaration in its stored form");
        }
    }

    /** The frame document (contract 4.4): no identity; the facts the console edge saw travel as headers and are checked again here. */
    @GetMapping("/frame/{token}")
    public ResponseEntity<String> frame(@PathVariable String token, HttpServletRequest req) {
        SandboxService.FrameAnswer a = sandbox.frame(token, new SandboxService.FrameFacts(req.getHeader("X-Drishti-Frame-Site"), req.getHeader("X-Drishti-Frame-Dest"),
                req.getHeader("X-Drishti-Frame-Cookie"), req.getHeader("X-Drishti-Frame-Auth"), req.getHeader(HttpHeaders.COOKIE) != null,
                req.getHeader(HttpHeaders.AUTHORIZATION) != null));
        ResponseEntity.BodyBuilder b = ResponseEntity.status(a.status());
        a.headers().forEach(b::header);
        return b.body(a.body());
    }

    /** The JSON body: a cross-site call, a body that is not JSON or one over 1 MB is refused before anything is read into a decision. */
    static JsonNode body(HttpServletRequest req) {
        String site = req.getHeader("Sec-Fetch-Site");
        if (site != null && !site.equals("same-origin")) {
            throw new SandboxService.Refusal(200, "BR-403", "not the console origin");
        }
        String type = req.getContentType() == null ? "" : req.getContentType().split(";")[0].strip().toLowerCase(java.util.Locale.ROOT);
        if (!type.equals("application/json")) {
            throw new SandboxService.Refusal(200, "BR-400", "send JSON with Content-Type: application/json");
        }
        if (req.getContentLengthLong() > SandboxService.MAX_BYTES) {
            throw new SandboxService.Refusal(413, "BR-413", "the body is over 1 MB");
        }
        byte[] raw;
        try (InputStream in = req.getInputStream()) {
            raw = in.readNBytes(SandboxService.MAX_BYTES + 1);
        } catch (IOException e) {
            throw new SandboxService.Refusal(200, "BR-400", "the body could not be read");
        }
        if (raw.length > SandboxService.MAX_BYTES) {
            throw new SandboxService.Refusal(413, "BR-413", "the body is over 1 MB");
        }
        try {
            JsonNode n = JSON.readTree(new String(raw, StandardCharsets.UTF_8));
            if (n == null || !n.isObject()) {
                throw new SandboxService.Refusal(200, "BR-400", "the body is not a JSON object");
            }
            return n;
        } catch (IOException e) {
            throw new SandboxService.Refusal(200, "BR-400", "the body is not JSON");
        }
    }

    @ExceptionHandler(SandboxService.Refusal.class)
    ResponseEntity<Map<String, Object>> refused(SandboxService.Refusal r) {
        return answer(r);
    }

    static ResponseEntity<Map<String, Object>> answer(SandboxService.Refusal r) {
        ResponseEntity.BodyBuilder b = ResponseEntity.status(r.status()).header(HttpHeaders.CACHE_CONTROL, "no-store");
        if (r.status() == 429) {
            b.header(HttpHeaders.RETRY_AFTER, "60");
        }
        return b.body(r.body());
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> genui(GenUiException e) {
        return answer(e);
    }

    static ResponseEntity<Map<String, Object>> answer(GenUiException e) {
        return ResponseEntity.status(e.status()).body(Map.of("error", Map.of("code", e.code(), "message", e.getMessage() == null ? e.code() : e.getMessage())));
    }
}

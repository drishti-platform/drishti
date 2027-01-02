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
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The containment suite's one route (harness mode only): {@code POST /api/v1/genui/sandbox/harness/bundles}, the body of {@code /bundles},
 * stores a bundle without {@code check_code} so the suite tests the sandbox even where the checker would refuse the bundle. It exists only
 * while {@code drishti.genui.sandbox.harness} is true (otherwise a plain 404); harness mode is refused on a production site; a bundle stored
 * here is never served once the mode is off; and the health row and start-up line say harness mode. Audited as {@code genui.code.harness-bundle}.
 */
@RestController
@RequestMapping("/api/v1/genui/sandbox/harness")
@ConditionalOnProperty(name = {"drishti.genui.enabled", "drishti.genui.sandbox.harness"}, havingValue = "true")
public class SandboxHarnessController {

    private final SandboxService sandbox;

    public SandboxHarnessController(SandboxService sandbox) {
        this.sandbox = sandbox;
    }

    @PostMapping("/bundles")
    public Map<String, Object> bundle(HttpServletRequest req, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        JsonNode body = SandboxController.body(req);
        SandboxController.bundleBody(body);
        return sandbox.publishUnchecked(who, body.get("script").textValue(), body.get("panel"));
    }

    @ExceptionHandler(SandboxService.Refusal.class)
    ResponseEntity<Map<String, Object>> refused(SandboxService.Refusal r) {
        return SandboxController.answer(r);
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> genui(GenUiException e) {
        return SandboxController.answer(e);
    }
}

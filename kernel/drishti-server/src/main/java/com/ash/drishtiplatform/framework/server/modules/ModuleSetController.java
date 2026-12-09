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
package com.ash.drishtiplatform.framework.server.modules;

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Add and remove a module (contract {@value ModuleClusterView#CONTRACT}; API_REFERENCE.md "Admin → Modules"). Administrators who hold the
 * permission {@code modules:install} (every administrator does unless the site narrows it), never a token. The calls check and audit here
 * ({@link ModuleSetCoordinator}); the action goes through the one {@link ModuleSetService}, which answers {@code 503 DRS-1032} while no
 * runtime stands behind it. On a production installation both calls make a proposal for a second administrator (Approvals, kind
 * {@code module}); the answer's {@code mode} says {@code proposed}.
 */
@RestController
public class ModuleSetController {

    /** The body of an add: an id of an available package, or a file path, and why. */
    public record AddBody(String module, String file, String entitle, String reason, List<String> goWithout) {}

    /** The body of a remove. */
    public record RemoveBody(String module, String reason) {}

    private final ModuleSetCoordinator coordinator;
    private final Entitlements entitlements;

    public ModuleSetController(ModuleSetCoordinator coordinator, Entitlements entitlements) {
        this.coordinator = coordinator;
        this.entitlements = entitlements;
    }

    /** The packages in the module folders that the module set does not name. */
    @GetMapping("/api/v1/admin/modules/available")
    public Map<String, Object> available(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("contract", ModuleClusterView.CONTRACT);
        out.put("folders", coordinator.folders().stream().map(Object::toString).toList());
        out.put("available", coordinator.available().stream().map(ModuleSetCoordinator.Available::toMap).toList());
        return out;
    }

    @PostMapping("/api/v1/admin/modules/add")
    public Map<String, Object> add(@RequestBody AddBody b, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        entitlements.requirePermission(p, ModuleSetCoordinator.PERMISSION);
        return coordinator.add(new ModuleSetService.Add(b == null ? null : b.module(), b == null ? null : b.file(), b == null ? null : b.entitle(),
                b == null ? null : b.reason(), b == null ? null : b.goWithout()), p.user()).toMap();
    }

    @PostMapping("/api/v1/admin/modules/remove")
    public Map<String, Object> remove(@RequestBody RemoveBody b, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        entitlements.requirePermission(p, ModuleSetCoordinator.PERMISSION);
        return coordinator.remove(new ModuleSetService.Remove(b == null ? null : b.module(), b == null ? null : b.reason()), p.user()).toMap();
    }
}

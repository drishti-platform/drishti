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
package com.ash.drishtiplatform.framework.server.doors;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.module.runtime.ModuleWord;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The doors table over HTTP ({@link ModuleDoors}): {@code GET /api/v1/modules/doors} as the caller; {@code GET /api/v1/modules/doors/open} where
 * a door that picks its record opens now; {@code GET /api/v1/modules/{id}/first-use} the first-use panel's facts; {@code GET
 * /api/v1/admin/modules/doors} every door with the missing ones first (administrators); {@code GET /public/modules/doors} the addresses the
 * console's menus and cards are drawn from (no person, no record id).
 */
@RestController
public class ModuleDoorsController {

    private final ModuleDoors doors;
    private final Entitlements entitlements;

    public ModuleDoorsController(ModuleDoors doors, Entitlements entitlements) {
        this.doors = doors;
        this.entitlements = entitlements;
    }

    @GetMapping("/api/v1/modules/doors")
    public Map<String, Object> mine(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return table(doors.of(p));
    }

    @GetMapping("/api/v1/modules/doors/open")
    public Map<String, Object> open(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestParam String module, @RequestParam String kind,
            @RequestParam String id) {
        String key = module.toLowerCase(Locale.ROOT);
        String address = doors.open(p, key, kind, id).orElseThrow(() -> refused(p, key, kind, id));
        return Map.of("address", address);
    }

    /** A door that opens nothing for the person: 403 with the door's words when it is not theirs (a kind their roles do not open), else 404. */
    private DrishtiException refused(Principal p, String module, String kind, String id) {
        return doors.of(p).stream().filter(r -> r.module().equals(module) && r.kind().equals(kind) && r.id().equals(id) && r.state().equals("not-for-you"))
                .findFirst().map(r -> new DrishtiException(ErrorCode.FORBIDDEN, r.reason()))
                .orElseGet(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the module " + module + " offers you no " + kind + " " + id));
    }

    @GetMapping("/api/v1/modules/{id}/first-use")
    public Map<String, Object> firstUse(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @PathVariable String id) {
        String key = id.toLowerCase(Locale.ROOT);
        Map<String, Object> out = doors.mine(p).contains(key) ? doors.firstUse(key) : Map.of();   // the person's module first: a door's state is not a right
        if (out.isEmpty()) {
            throw new DrishtiException(ErrorCode.MODULE_OFF, ModuleWord.none(id));
        }
        return out;
    }

    @GetMapping("/api/v1/admin/modules/doors")
    public Map<String, Object> admin(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return table(doors.site());
    }

    @GetMapping("/public/modules/doors")
    public Map<String, Object> site() {
        return table(doors.site());
    }

    private static Map<String, Object> table(List<ModuleDoors.Row> rows) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("doors", rows.stream().map(ModuleDoors.Row::json).toList());
        out.put("missing", rows.stream().filter(r -> r.state().equals("missing")).map(ModuleDoors.Row::json).toList());
        Map<String, Long> counts = new LinkedHashMap<>();
        rows.forEach(r -> counts.merge(r.state(), 1L, Long::sum));
        out.put("counts", counts);
        return out;
    }
}

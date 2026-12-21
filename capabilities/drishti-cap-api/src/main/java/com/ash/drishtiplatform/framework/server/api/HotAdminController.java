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
package com.ash.drishtiplatform.framework.server.api;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.hot.Tier;
import com.ash.drishtiplatform.api.kernel.hot.DeleteResult;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotMemory;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import com.ash.drishtiplatform.api.kernel.hot.ScheduleId;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.server.hot.HotConfig;
import com.ash.drishtiplatform.framework.server.hot.HotKeyAliases;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The hot memory for admins (HM section 3, the one admin surface; the CLI and the console call these routes and nothing else): status with
 * filters, load (now, or at a time when {@code at} is given), pin, unpin, delete and the schedules. Admin role only; every change is audited
 * with its target, date and variant. Hot files are node-local, so every call acts on this server.
 */
@RestController
@RequestMapping("/api/v1/admin/hot")
public class HotAdminController {

    private final HotMemory hot;
    private final Entitlements entitlements;
    private final UserService users;

    private org.springframework.core.env.Environment env;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEnvironment(org.springframework.core.env.Environment env) {
        this.env = env;
    }

    public HotAdminController(HotMemory hot, Entitlements entitlements, UserService users) {
        this.hot = hot;
        this.entitlements = entitlements;
        this.users = users;
    }

    /** Tiers, bytes and one row per entry (module, target, date, variant, state, tier, pinned, leases, stamp), filtered. */
    @GetMapping
    public HotStatus status(@RequestParam(required = false) String module, @RequestParam(required = false) String target,
            @RequestParam(required = false) String date, @RequestParam(required = false) String variant,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return hot.status(filter(module, target, date, variant));
    }

    /** The {@code drishti.hot.*} budgets the memory bar is drawn against: resident bytes, the disk cap (GB, 0 = none) and the free-space floor. */
    @GetMapping("/budgets")
    public Map<String, Object> budgets(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> out = new LinkedHashMap<>();
        if (env == null) {
            return out;
        }
        HotConfig c = HotConfig.from(HotKeyAliases.apply(env::getProperty, m -> { }),
                java.nio.file.Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.api.pluginkit.Roots.data())));
        out.put("residentMaxBytes", c.residentMaxMb() << 20);
        out.put("diskMaxGb", c.diskMaxGb());
        out.put("diskMinFreePct", c.diskMinFreePct());
        return out;
    }

    /** UP / DEGRADED / DOWN with the reasons in words. */
    @GetMapping("/health")
    public Object health(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return hot.health();
    }

    /**
     * A target's window, newest first: per date its tier and state (built, building, failed with why and when it is tried again, waiting, on-request,
     * cold). Build a date now with {@code /load}; retire one with {@code DELETE ?target=&date=} (its hot files only, never the lake).
     */
    @GetMapping("/window")
    public Map<String, Object> window(@RequestParam String target, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        if (!(hot instanceof com.ash.drishtiplatform.framework.server.hot.HotMemoryService s)) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "this server's hot memory does not list its windows");
        }
        return run(() -> s.window(target));
    }

    /** The schedules waiting to run. */
    @GetMapping("/schedules")
    public Map<String, Object> schedules(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        List<ScheduleId> ids = hot.schedules();
        return Map.of("schedules", ids.stream().map(ScheduleId::id).toList());
    }

    /** Warms the entry now (it joins a build in flight), or with {@code at} schedules it at that instant in {@code tier} (mapped or resident). */
    @PostMapping("/load")
    public Map<String, Object> load(@RequestParam String target, @RequestParam String date, @RequestParam(required = false) String variant,
            @RequestParam(required = false, defaultValue = "mapped") String tier, @RequestParam(required = false) String at,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        LocalDate d = date(date);
        String v = variant == null ? "" : variant.trim();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("target", target);
        out.put("date", d.toString());
        out.put("variant", v);
        if (at != null && !at.isBlank()) {
            Instant when;
            try {
                when = Instant.parse(at.trim());
            } catch (DateTimeParseException e) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "at is an instant (2026-12-31T22:00:00Z), not '" + at + "'");
            }
            Tier t = tier(tier);
            ScheduleId id = run(() -> hot.schedule(target, d, t, when));
            audit(p, "hot-scheduled", target, d, v, t + " at " + when);
            out.put("scheduled", id.id());
            out.put("tier", t.name());
            out.put("at", when.toString());
            return out;
        }
        run(() -> hot.warm(target, d, v));
        audit(p, "hot-loaded", target, d, v, "warm");
        out.put("state", "warming");
        return out;
    }

    /** Pins the date (every variant) in RESIDENT or MAPPED: exempt from the roll and from clean-up. */
    @PostMapping("/pin")
    public Map<String, Object> pin(@RequestParam String target, @RequestParam String date, @RequestParam(required = false, defaultValue = "resident") String tier,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        LocalDate d = date(date);
        Tier t = tier(tier);
        run(() -> {
            hot.pin(target, d, t);
            return null;
        });
        audit(p, "hot-pinned", target, d, "", t.name());
        return Map.of("target", target, "date", d.toString(), "pinned", t.name());
    }

    @PostMapping("/unpin")
    public Map<String, Object> unpin(@RequestParam String target, @RequestParam String date, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        LocalDate d = date(date);
        run(() -> {
            hot.unpin(target, d);
            return null;
        });
        audit(p, "hot-unpinned", target, d, "", "");
        return Map.of("target", target, "date", d.toString(), "pinned", "none");
    }

    /** Deletes the matching entries (leased ones are marked and go on release). At least one filter is required; {@code all=true} for everything. */
    @DeleteMapping
    public Map<String, Object> delete(@RequestParam(required = false) String module, @RequestParam(required = false) String target,
            @RequestParam(required = false) String date, @RequestParam(required = false) String variant,
            @RequestParam(required = false, defaultValue = "false") boolean all, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        HotFilter f = filter(module, target, date, variant);
        if (!all && f.module().isEmpty() && f.target().isEmpty() && f.date().isEmpty() && f.variant().isEmpty()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "name what to delete (module, target, date or variant), or all=true for every hot entry");
        }
        DeleteResult r = run(() -> hot.delete(f));
        users.recordAudit(p.user(), "hot-deleted", target == null ? (module == null ? "*" : module) : target,
                "date=" + date + " variant=" + variant + " deleted=" + r.deleted() + " marked=" + r.marked() + " bytes=" + r.bytes());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("deleted", r.deleted());
        out.put("marked", r.marked());
        out.put("bytes", r.bytes());
        out.put("refused", r.refused());
        return out;
    }

    private void audit(Principal p, String action, String target, LocalDate d, String variant, String detail) {
        users.recordAudit(p.user(), action, target, "date=" + d + (variant.isEmpty() ? "" : " variant=" + variant) + (detail.isEmpty() ? "" : " " + detail));
    }

    private static <T> T run(Supplier<T> s) {
        try {
            return s.get();
        } catch (IllegalArgumentException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, e.getMessage());
        }
    }

    private static HotFilter filter(String module, String target, String date, String variant) {
        return new HotFilter(opt(module), opt(target), date == null || date.isBlank() ? Optional.empty() : Optional.of(date(date)), opt(variant));
    }

    private static Optional<String> opt(String s) {
        return s == null || s.isBlank() ? Optional.empty() : Optional.of(s.trim());
    }

    private static LocalDate date(String s) {
        try {
            return LocalDate.parse(s.trim());
        } catch (DateTimeParseException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "date is a business date (2026-09-30), not '" + s + "'");
        }
    }

    private static Tier tier(String s) {
        try {
            Tier t = Tier.valueOf(s.trim().toUpperCase(java.util.Locale.ROOT));
            if (t != Tier.COLD) {
                return t;
            }
        } catch (IllegalArgumentException e) {
            // falls through to the refusal
        }
        throw new DrishtiException(ErrorCode.BAD_REQUEST, "tier is resident or mapped, not '" + s + "'");
    }
}

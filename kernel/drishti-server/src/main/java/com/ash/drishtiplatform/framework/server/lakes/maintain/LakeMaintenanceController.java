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
package com.ash.drishtiplatform.framework.server.lakes.maintain;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin, Lakes, Maintain ({@code /api/v1/admin/lakes/maintenance}, docs/guides/API_REFERENCE.md): the tables with their owner and settings,
 * dry runs and runs in the background (progress, cancel), the settings per table, the schedules and the history. Administrators only,
 * every call; changes and runs are audited. See {@link LakeMaintenanceService}.
 */
@RestController
@RequestMapping("/api/v1/admin/lakes/maintenance")
public class LakeMaintenanceController {

    private final LakeMaintenanceService service;
    private final Entitlements entitlements;
    private final AuditLog audit;

    LakeMaintenanceController(LakeMaintenanceService service, Entitlements entitlements, AuditLog audit) {
        this.service = service;
        this.entitlements = entitlements;
        this.audit = audit;
    }

    /** {@code {tables[{root, table, owned, owner, reason, settings, files, size}], schedules[], history[] (last 50), configFile, zone, running[]}}. */
    @GetMapping
    public Map<String, Object> overview(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return service.overview();
    }

    /** {@code {tables: {root: [domain/table]}, dryRun}} gives {@code {command}}: the {@code lake maintain} line doing the same from a terminal or cron. */
    @PostMapping("/command")
    public Map<String, Object> command(@RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return service.command(body);
    }

    /** {@code {tables: {root: [domain/table]}, dryRun}} gives {@code 202} and the run; poll {@code GET /runs/{id}}. */
    @PostMapping("/runs")
    public ResponseEntity<Map<String, Object>> start(@RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> run = service.start(body, p, null, null);
        note(p, "lake.maintain.run", String.valueOf(run.get("id")), Boolean.TRUE.equals(run.get("dryRun")) ? "dry run" : "run");
        return ResponseEntity.accepted().body(run);
    }

    /** One run's progress, and its results once it ends; {@code 404 DRS-5061} for no such run. */
    @GetMapping("/runs/{id}")
    public Map<String, Object> run(@PathVariable("id") String id, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return service.run(id);
    }

    /** Stops the run before its next table (the table in hand finishes). */
    @PostMapping("/runs/{id}/cancel")
    public Map<String, Object> cancel(@PathVariable("id") String id, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> run = service.cancel(id);
        note(p, "lake.maintain.cancel", id, "cancel");
        return run;
    }

    /** {@code {tables, settings: {keep-business-days, target-file-mb, checkpoint, vacuum-hours}}} gives {@code {saved, warnings, tables}}. */
    @PutMapping("/settings")
    public Map<String, Object> settings(@RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> out = service.saveSettings(body);
        note(p, "lake.maintain.settings", "settings", String.valueOf(out.get("saved")));
        return out;
    }

    /** {@code {name, tables: {root: [domain/table]}, days: [mon..sun], at: HH:MM | cron: text | afterBuild: true}} gives {@code 201} and the schedule. */
    @PostMapping("/schedules")
    public ResponseEntity<Map<String, Object>> addSchedule(@RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> out = service.addSchedule(body, p);
        note(p, "lake.maintain.schedule.add", String.valueOf(out.get("name")), String.valueOf(out.get("when")));
        return ResponseEntity.status(201).body(out);
    }

    /** {@code {root, name, paused}}. */
    @PostMapping("/schedules/pause")
    public Map<String, Object> pauseSchedule(@RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> out = service.pauseSchedule(body);
        note(p, "lake.maintain.schedule.pause", String.valueOf(body.get("name")), String.valueOf(out.get("paused")));
        return out;
    }

    /** {@code {root, name}}: the schedule removed from the file. */
    @PostMapping("/schedules/delete")
    public Map<String, Object> deleteSchedule(@RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> out = service.deleteSchedule(body);
        note(p, "lake.maintain.schedule.delete", String.valueOf(body.get("name")), "deleted");
        return out;
    }

    private void note(Principal p, String action, String target, String detail) {
        if (audit != null) {
            try {
                audit.record(p.user(), action, "lake-maintenance/" + target, detail);
            } catch (RuntimeException e) {
                // the change is made either way
            }
        }
    }
}

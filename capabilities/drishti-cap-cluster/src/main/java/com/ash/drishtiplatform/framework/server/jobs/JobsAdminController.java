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
package com.ash.drishtiplatform.framework.server.jobs;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.preview.JobView;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Drishti Jobs for administrators: every job of this node with its state, schedule, next fire, last run and health; Run now, pause,
 * resume, skip the next fire, and cancel a run, each with a reason in the audit log. A pause is an entry of the switches ledger (scope
 * {@link SwitchLedger#JOB}, off), so it holds on every node and across restarts; this controller is its one writer. An administrator only.
 */
@RestController
@RequestMapping("/api/v1/admin/jobs")
public class JobsAdminController {

    /** The longest reason kept. */
    static final int MAX_REASON = 500;
    /** The longest name of a switch (the ledger's column); a longer job id is kept as its head and a hash. */
    static final int MAX_NAME = 64;

    /** {@code {reason}}. */
    public record Reason(String reason) {}

    private final JobService jobs;
    private final Entitlements entitlements;

    public JobsAdminController(JobService jobs, Entitlements entitlements) {
        this.jobs = jobs;
        this.entitlements = entitlements;
    }

    /** Every job of this node, by module then id. */
    @GetMapping
    public Map<String, Object> list(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jobs", jobs.list());
        out.put("health", jobs.health());
        out.put("doctor", jobs.doctor());
        return out;
    }

    /** One job, and its runs in flight here. */
    @GetMapping("/{module}/{name}")
    public Map<String, Object> show(@PathVariable String module, @PathVariable String name, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        String id = module + "/" + name;
        JobView v = known(() -> jobs.show(id));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("job", v);
        out.put("running", jobs.running(id));
        return out;
    }

    /** Run now: the run's id ({@code waiting} when it waits for a slot). */
    @PostMapping("/{module}/{name}/run")
    public Map<String, Object> run(@PathVariable String module, @PathVariable String name, @RequestBody(required = false) Reason body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        String id = module + "/" + name;
        return Map.of("run", known(() -> jobs.runNow(id, p.user(), reason(body))));
    }

    @PostMapping("/{module}/{name}/pause")
    public JobView pause(@PathVariable String module, @PathVariable String name, @RequestBody(required = false) Reason body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        String id = module + "/" + name;
        known(() -> {
            jobs.pause(id, p.user(), reason(body));
            return null;
        });
        return jobs.show(id);
    }

    @PostMapping("/{module}/{name}/resume")
    public JobView resume(@PathVariable String module, @PathVariable String name, @RequestBody(required = false) Reason body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        String id = module + "/" + name;
        known(() -> {
            jobs.resume(id, p.user(), reason(body));
            return null;
        });
        return jobs.show(id);
    }

    @PostMapping("/{module}/{name}/skip-next")
    public JobView skipNext(@PathVariable String module, @PathVariable String name, @RequestBody(required = false) Reason body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        String id = module + "/" + name;
        known(() -> {
            jobs.skipNext(id, p.user(), reason(body));
            return null;
        });
        return jobs.show(id);
    }

    /** Cancels a run in flight on this node; {@code cancelled: false} when no such run is in flight here. */
    @PostMapping("/runs/{runId}/cancel")
    public Map<String, Object> cancel(@PathVariable String runId, @RequestBody(required = false) Reason body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return Map.of("cancelled", jobs.cancel(runId, p.user(), reason(body)));
    }

    /** The jobs of one module (the page's group-by-module view reads the list; this is its filter for the command line). */
    @GetMapping(params = "module")
    public List<JobView> ofModule(@RequestParam String module, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return jobs.list().stream().filter(v -> v.module().equals(module)).toList();
    }

    private static String reason(Reason body) {
        String r = body == null || body.reason() == null ? "" : body.reason().strip();
        if (r.length() > MAX_REASON) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a reason of at most " + MAX_REASON + " characters");
        }
        return r;
    }

    private static <T> T known(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (NoSuchElementException e) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, e.getMessage());
        }
    }

    /**
     * The pauses in the switches ledger: a job is paused while its entry (scope {@link SwitchLedger#JOB}) is off. Written here only (the
     * ledger's rule: only an Admin controller writes it), read by the scheduler on every fire.
     */
    static JobService.PauseLedger pauses(SwitchLedger ledger) {
        return new JobService.PauseLedger() {
            @Override
            public Optional<Pause> paused(String job) {
                return ledger.find(SwitchLedger.JOB, switchName(job)).filter(e -> !e.on()).map(e -> new Pause(e.actor(), e.at(), e.reason()));
            }

            @Override
            public void set(String job, boolean paused, String by, String reason) {
                ledger.set(List.of(new SwitchLedger.Change(SwitchLedger.JOB, switchName(job), !paused)), reason == null ? "" : reason, by);
            }
        };
    }

    /** The ledger's name of a job: its id, or for an id over {@link #MAX_NAME} characters its head and 8 hex of its SHA-256. */
    static String switchName(String job) {
        if (job.length() <= MAX_NAME) {
            return job;
        }
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(job.getBytes(StandardCharsets.UTF_8));
            return job.substring(0, MAX_NAME - 9) + "~" + HexFormat.of().formatHex(d, 0, 4);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

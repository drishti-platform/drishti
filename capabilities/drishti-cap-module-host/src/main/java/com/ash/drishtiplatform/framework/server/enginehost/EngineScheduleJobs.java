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
package com.ash.drishtiplatform.framework.server.enginehost;

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.api.kernel.preview.JobResult;
import com.ash.drishtiplatform.api.kernel.preview.JobSchedule;
import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.jobs.JobService;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * The engines' {@code schedule} triggers as Drishti Jobs jobs: one job per trigger, {@code engines/<engine>-schedule-<n>} (n = its place
 * among the engine file's schedule triggers), target {@code engine} with its asks, on every node that runs the engine (each node's engine
 * answers its own asks, as before). {@code every} is measured from fire to fire; a {@code cron} line is read in the trigger's zone (UTC
 * when it names none). A fire while the trigger's last asks still run is journalled skipped. No scheduler (a test's host): nothing fires.
 */
final class EngineScheduleJobs implements EngineHost.ScheduleTriggers {

    /** The module part of the jobs' ids: the engines group of the Jobs page. */
    static final String MODULE = "engines";

    private final Supplier<JobService> jobs;
    private final Map<String, List<String>> ids = new ConcurrentHashMap<>();

    EngineScheduleJobs(Supplier<JobService> jobs) {
        this.jobs = jobs;
    }

    /** The job of one trigger. */
    static JobDefinition definition(EngineHost.ScheduledTrigger t) {
        JobSchedule when = t.every() != null ? JobSchedule.every(t.every(), null, true) : JobSchedule.at(t.cron(), t.zone());
        return JobDefinition.hostChore(MODULE + "/" + t.engine() + "-schedule-" + t.index(), t.engine() + ": " + String.join(", ", t.asks()), when,
                JobDefinition.Target.engine(t.engine(), String.join(",", t.asks())), JobDefinition.Where.EVERY_NODE);
    }

    @Override
    public void add(EngineHost.ScheduledTrigger trigger, EngineHost.ScheduledFire fire) {
        JobService j = jobs.get();
        if (j == null) {
            return;
        }
        JobDefinition def = definition(trigger);
        j.register(def, ctx -> {
            String why = fire.fire();
            return why == null ? JobResult.ok("asked " + String.join(", ", trigger.asks())) : JobResult.skipped(why);
        });
        ids.computeIfAbsent(trigger.engine(), k -> new CopyOnWriteArrayList<>()).add(def.id());
    }

    @Override
    public void remove(String engine) {
        List<String> mine = ids.remove(engine);
        JobService j = jobs.get();
        if (mine != null && j != null) {
            mine.forEach(j::remove);
        }
    }

    @Override
    public int count(String engine) {
        return ids.getOrDefault(engine, List.of()).size();
    }
}

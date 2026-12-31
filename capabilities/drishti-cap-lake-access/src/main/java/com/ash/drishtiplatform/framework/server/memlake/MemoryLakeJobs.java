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
package com.ash.drishtiplatform.framework.server.memlake;

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.api.kernel.preview.JobResult;
import com.ash.drishtiplatform.api.kernel.preview.JobSchedule;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.lake.memory.MemoryLake;
import com.ash.drishtiplatform.lake.memory.MemoryLakeSettings;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The in-memory lake's table refills as jobs of the node's scheduler (Drishti Jobs): the lake runs without a schedule of its own
 * ({@link MemoryLake#startDriven}) and each table filled on this node (its store owned here) gets the job
 * {@code host/memory-lake-<table>}: by its {@code every} from fire to fire, the first one period after the start, or by its {@code cron}
 * line in the JVM's zone, as the lake's own clock did. A refill fired while the table's last one still runs waits for it (one waits, as
 * the lake's queue did). The warm-up, the signals, idle trim and compaction stay the lake's.
 */
public final class MemoryLakeJobs implements AutoCloseable {

    private final JobService jobs;
    private final List<String> ids = new ArrayList<>();

    private MemoryLakeJobs(JobService jobs) {
        this.jobs = jobs;
    }

    /** Starts the lake driven by {@code jobs} and registers a job per table filled here; with no scheduler the lake keeps its own clock. */
    public static MemoryLakeJobs start(MemoryLake lake, MemoryLakeSettings settings, JobService jobs) {
        MemoryLakeJobs out = new MemoryLakeJobs(jobs);
        if (jobs == null) {
            lake.start();
            return out;
        }
        lake.startDriven();
        for (MemoryLakeSettings.TableSpec t : settings.tables()) {
            JobDefinition d = definition(t, ZoneId.systemDefault());
            if (d == null || !lake.here(t.name())) {
                continue;
            }
            jobs.register(d, ctx -> result(lake.refillNow(t.name(), "schedule", jobs.next(d.id()).orElse(null))));
            out.ids.add(d.id());
        }
        return out;
    }

    /** The job of a table, or null for a table with neither {@code every} nor {@code cron} (filled at start, on a signal and on demand only). */
    static JobDefinition definition(MemoryLakeSettings.TableSpec t, ZoneId zone) {
        Duration every = every(t.every());
        JobSchedule when;
        if (every != null) {
            when = JobSchedule.every(every, every, true);
        } else if (t.cron() != null && !t.cron().isBlank()) {
            when = JobSchedule.at(t.cron().trim(), zone);
        } else {
            return null;
        }
        return JobDefinition.hostChore(jobId(t.name()), "Memory lake: refill " + t.name(), when, JobDefinition.Target.host("memory-lake-refill"),
                JobDefinition.Where.EVERY_NODE).concurrency(new JobDefinition.Concurrency(JobDefinition.Overlap.QUEUE, null, 1));
    }

    /** The job id of a table. */
    static String jobId(String table) {
        return "host/memory-lake-" + JobDefinition.idPart(table);
    }

    private static JobResult result(MemoryLake.Refill r) {
        return switch (r.outcome()) {
            case "ok" -> JobResult.ok(r.rows() + " rows, version " + r.version(), r.rows());
            case "not here" -> JobResult.skipped(r.message());
            case "refused" -> JobResult.refused(r.message());
            default -> JobResult.failed(r.message() == null ? r.outcome() : r.message());
        };
    }

    /** A table's {@code every} ({@code 30s}, {@code 15m}, {@code 1h}, {@code 1d}, a bare number of minutes, or ISO {@code PT15M}), as the lake reads it. */
    static Duration every(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String t = text.trim().toLowerCase(Locale.ROOT);
        if (t.startsWith("pt")) {
            return Duration.parse(t.toUpperCase(Locale.ROOT));
        }
        long n = Long.parseLong(t.replaceAll("[^0-9]", ""));
        return switch (t.replaceAll("[0-9]", "")) {
            case "s" -> Duration.ofSeconds(n);
            case "m", "" -> Duration.ofMinutes(n);
            case "h" -> Duration.ofHours(n);
            case "d" -> Duration.ofDays(n);
            default -> throw new IllegalArgumentException("every: '" + text + "' is not a duration (30s, 15m, 1h)");
        };
    }

    /** The table jobs registered. */
    public List<String> ids() {
        return List.copyOf(ids);
    }

    /** Removes the table jobs (the engine turned off, the server stopping). */
    @Override
    public void close() {
        if (jobs != null) {
            ids.forEach(jobs::remove);
        }
        ids.clear();
    }
}

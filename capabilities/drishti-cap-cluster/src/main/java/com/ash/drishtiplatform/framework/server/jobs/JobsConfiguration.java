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

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.jobs.run.JobSettings;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunJournal;
import com.ash.drishtiplatform.framework.packs.PackPaths;
import com.ash.drishtiplatform.framework.server.net.RunCluster;
import com.ash.drishtiplatform.framework.server.placement.PlacementService;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;

/**
 * Drishti Jobs on a node: the one run layer ({@link RunExecutor}: the journal under {@code <data>/jobs/journal}, one file per node and
 * month, settings {@code drishti.jobs.*}) and the one scheduler ({@link JobService}) over it, with the host's answers: the node's name,
 * placement for cluster-once jobs, pauses in the switches ledger (written by {@link JobsAdminController} only), the audit log, the business
 * zone and calendars, and whether a job's module is on. Jobs register while the server starts; the clock starts once it is ready, after
 * the catch-up of the jobs that missed a fire while the node was down.
 */
@Configuration(proxyBeanMethods = false)
public class JobsConfiguration {

    /** The run layer of the node: job actions (GenUI job mode) and scheduled jobs share it; a previous life's open runs end as failed. */
    @Bean(destroyMethod = "close")
    public RunExecutor runExecutor(Environment env, ObjectProvider<RunCluster> cluster) {
        JobSettings settings = JobSettings.of(env::getProperty);
        Path root = Path.of(PackPaths.dataDir(env), "jobs", "journal");
        RunJournal journal = new RunJournal(root, node(cluster).get(), Clock.systemUTC(), settings.keep());
        return new RunExecutor(journal, settings, Clock.systemUTC()).start();
    }

    /** The scheduler: started when the server is ready ({@link JobsClock}). */
    @Bean(destroyMethod = "close")
    public JobService jobService(RunExecutor executor, Environment env, ObjectProvider<RunCluster> cluster, ObjectProvider<PlacementService> placement,
            SwitchLedger ledger, AuditLog audit, ObjectProvider<BusinessDates> dates, ObjectProvider<JobService.ActiveCheck> active) {
        Supplier<String> node = node(cluster);
        JobService.OwnerCheck owner = job -> ownsHere(placement.getIfAvailable(), job);
        JobService.BusinessDates business = businessDates(dates.getIfAvailable());
        List<JobService.ActiveCheck> checks = active.orderedStream().toList();
        JobService.ActiveCheck anyOff = job -> checks.stream().map(c -> c.notActive(job)).flatMap(Optional::stream).findFirst();
        JobService.Ports ports = new JobService.Ports(node, owner, JobsAdminController.pauses(ledger),
                (action, job, by, node1, reason) -> audit.record(by, "job-" + action, job, reason == null || reason.isBlank() ? "on " + node1 : reason + " (on " + node1 + ")"),
                business, anyOff);
        return new JobService(ports, executor, JobService.Budgets.of((k, d) -> env.getProperty(k, d)), Clock.systemUTC());
    }

    /**
     * The connectors' clocks: each connector's {@code scheduler()} is timed by the node's scheduler (a task of 30 s or more is a job,
     * {@code host/source-<connector>-<n>}); the work runs on the source registry's pool.
     */
    @Bean
    public com.ash.drishtiplatform.framework.engine.source.SourceClocks sourceClocks(JobService jobs) {
        return (name, work) -> new com.ash.drishtiplatform.framework.jobs.JobsScheduler(jobs, name, work);
    }

    /** Starts the scheduler's clock once the server is ready (every job registered at start is in by then). */
    @Bean
    public JobsClock jobsClock(JobService jobs) {
        return new JobsClock(jobs);
    }

    /** The clock's start, when the application is ready. */
    public static final class JobsClock {
        private final JobService jobs;

        JobsClock(JobService jobs) {
            this.jobs = jobs;
        }

        @EventListener(ApplicationReadyEvent.class)
        public void ready() {
            jobs.start();
        }
    }

    /**
     * Placement's answer for a cluster-once job: with an owner key, the owner of that key; without one, a module's job follows the module's
     * placement ({@code ownsModuleFeed}) and a host job is owned by its id. No placement (a single node): true.
     */
    static boolean ownsHere(PlacementService placement, JobDefinition job) {
        if (placement == null) {
            return true;
        }
        if (job.owner() != null) {
            return placement.ownsSingleton(job.owner());
        }
        return "host".equals(job.module()) ? placement.ownsSingleton(job.id()) : placement.ownsModuleFeed(job.module());
    }

    private static Supplier<String> node(ObjectProvider<RunCluster> cluster) {
        return () -> {
            RunCluster c = cluster.getIfAvailable();
            return c != null && c.on() ? c.self() : "local";
        };
    }

    private static JobService.BusinessDates businessDates(BusinessDates dates) {
        return new JobService.BusinessDates() {
            @Override
            public ZoneId zone() {
                return dates == null ? ZoneId.of("America/New_York") : dates.zone();
            }

            @Override
            public BusinessCalendar calendar(String name) {
                return name == null || name.isBlank() ? (dates == null ? BusinessCalendar.of("USNY") : dates.calendar()) : BusinessCalendar.of(name);
            }

            /** The site's business today when the run starts (as every clock before Jobs read it); no business dates: the fire's date in the zone. */
            @Override
            public LocalDate businessDate(Instant at) {
                return dates == null ? at.atZone(zone()).toLocalDate() : dates.current();
            }
        };
    }
}

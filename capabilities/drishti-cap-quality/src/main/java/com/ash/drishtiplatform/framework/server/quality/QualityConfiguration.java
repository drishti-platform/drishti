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
package com.ash.drishtiplatform.framework.server.quality;

import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.issues.IssueService;
import com.ash.drishtiplatform.framework.server.loads.ExpectationService;
import com.ash.drishtiplatform.framework.server.loads.LoadNotifier;
import com.ash.drishtiplatform.framework.server.loads.LoadService;
import com.ash.drishtiplatform.framework.server.loads.LoadsConfig;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Data quality's beans (docs/guides/DATA_QUALITY.md, section 7): the store, the service (wired to the load step, the load
 * expectations, the business calendar and the load notice list), the four-eyes approval source and the housekeeping (results past their
 * kept days, the daily overdue notice). Every setting is in CONFIGURATION.md.
 */
@Configuration
public class QualityConfiguration {

    @Bean
    QualityStore qualityStore(com.zaxxer.hikari.HikariDataSource identityDataSource) {
        return new QualityStore(identityDataSource);
    }

    @Bean
    QualityOverrides qualityOverrides(@Value("${drishti.quality.dir:}") String dir) {   // application.yaml: <data>/quality
        return new QualityOverrides(Path.of(dir == null || dir.isBlank() ? com.ash.drishtiplatform.api.pluginkit.DataDir.under("quality") : dir));
    }

    @Bean(destroyMethod = "close")
    @SuppressWarnings("java:S107")
    QualityService qualityService(QualityStore store, DataViewService data, PackRegistry packs, QualityOverrides overrides, IssueService issues, AuditLog audit,
            Entitlements entitlements, LoadService loads, ExpectationService expectations, LoadNotifier notifier, BusinessDates dates,
            @Value("${drishti.quality.enabled:true}") boolean enabled, @Value("${drishti.quality.threads:1}") int threads,
            @Value("${drishti.quality.run.timeout:PT60S}") Duration timeout, @Value("${drishti.quality.link.max-rows:5000000}") long linkMaxRows,
            @Value("${drishti.quality.rules.max:200}") int maxRules, @Value("${drishti.quality.results.keep-days:400}") int keepDays,
            @Value("${drishti.quality.hold.enabled:true}") boolean holdEnabled,
            @Value("${drishti.quality.release.four-eyes:false}") boolean fourEyes, @Value("${drishti.quality.unique.max-keys:5000000}") long uniqueMaxKeys) {
        QualityService.Settings s = new QualityService.Settings(enabled, threads, timeout, linkMaxRows, maxRules, keepDays, holdEnabled, fourEyes, uniqueMaxKeys);
        QualityService q = new QualityService(store, new LakeRowReader(data), packs, overrides, issues, audit, entitlements, s, Clock.systemUTC());
        q.businessDays(d -> dates.calendar().next(d));
        q.stampMarks();                                       // the pills on every answer of a held or failed date (taken out at close)
        loads.qualityOnLoad(r -> q.queue(r.kind(), r.businessDate(), r.id(), r.rows(), r.receivedBy()));
        q.notices((job, words) -> packs.packs().stream().filter(p -> p.name().equals(job.pack())).findFirst().ifPresent(p -> {
            LoadsConfig cfg = loads.configs().effective(p);
            LoadsConfig inboxOnly = new LoadsConfig(cfg.notifyRoles(), cfg.notifyUsers(), false, cfg.smoke(), cfg.expect(), cfg.origin());
            notifier.tell(inboxOnly, p.name(), job.kind(), job.date(), QualityService.NOTICE, words, "quality:" + p.name() + ":" + job.kind() + ":" + job.date(), job.by());
        }));
        expectations.onState(st -> {
            if (!enabled) {
                return;
            }
            if (st.attention()) {
                issues.raise(new IssueService.Raise("load", st.pack(), st.kind(), st.businessDate(), "load:expected", st.kind() + " " + st.businessDate() + " is " + st.state(),
                        List.of(), List.of(), "warn", 0, st.loadId(), overrides.owner(st.pack(), st.kind()), null));
            } else if (ExpectationService.ON_TIME.equals(st.state()) || ExpectationService.LANDED_LATE.equals(st.state())) {
                issues.passed(st.kind(), st.businessDate(), "load:expected", st.loadId());
            }
        });
        return q;
    }

    @Bean
    QualityApprovals qualityApprovals(QualityService quality, Entitlements entitlements) {
        return new QualityApprovals(quality, entitlements);
    }

    /**
     * The hourly housekeeping of data quality (remind overdue issues, then purge): the job {@value #JOB} of the node's scheduler, on each node,
     * ten minutes after the start, then an hour after the end of each run.
     */
    public static final class Housekeeping implements AutoCloseable {
        /** The housekeeping's job (Drishti Jobs). */
        public static final String JOB = "host/quality-housekeeping";
        private final AutoCloseable job;

        Housekeeping(QualityService quality, IssueService issues, com.ash.drishtiplatform.framework.jobs.JobService jobs) {
            this.job = jobs == null ? null : jobs.everyOnEachNode(JOB, "Data quality: remind overdue issues and purge", java.time.Duration.ofHours(1),
                    java.time.Duration.ofMinutes(10), () -> {
                        try {
                            issues.remindOverdue();
                            quality.purge();
                        } catch (RuntimeException e) {
                            org.slf4j.LoggerFactory.getLogger(QualityConfiguration.class).warn("data quality housekeeping failed: {}", e.getMessage());
                            throw e;
                        }
                    });
        }

        @Override
        public void close() throws Exception {
            if (job != null) {
                job.close();
            }
        }
    }

    @Bean(destroyMethod = "close")
    Housekeeping qualityHousekeeping(QualityService quality, IssueService issues,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs) {
        return new Housekeeping(quality, issues, jobs.getIfAvailable());
    }
}

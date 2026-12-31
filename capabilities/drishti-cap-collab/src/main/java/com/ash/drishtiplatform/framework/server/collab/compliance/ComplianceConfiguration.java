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
package com.ash.drishtiplatform.framework.server.collab.compliance;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.collab.CollabProperties;
import com.ash.drishtiplatform.framework.identity.collab.CollabTx;
import com.ash.drishtiplatform.framework.identity.collab.HoldStore;
import com.ash.drishtiplatform.framework.identity.collab.ShareStore;
import com.ash.drishtiplatform.framework.identity.collab.ThreadStore;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Retention, legal holds, the compliance export and chain verification (ARCHITECTURE.md §31, Retention, legal hold and export). */
@Configuration(proxyBeanMethods = false)
public class ComplianceConfiguration {

    @Bean
    public HoldService holdService(HoldStore store, ThreadStore threads, Entitlements entitlements, AuditLog audit, CollabProperties props) {
        return new HoldService(store, threads, entitlements, audit, props, Clock.systemUTC());
    }

    @Bean
    public ChainVerifier chainVerifier(ThreadStore threads, ShareStore shares, HoldStore holds, com.ash.drishtiplatform.framework.identity.collab.Seal.Store seals,
            com.ash.drishtiplatform.framework.identity.JpaAuditLog audit) {
        return new ChainVerifier(threads, shares, holds, seals, audit);
    }

    /** Runs on a schedule only when some retention is configured (the default keeps everything forever). */
    @Bean(destroyMethod = "close")
    public CollabPurge collabPurge(CollabProperties props, ThreadStore threads, ShareStore shares, HoldService holds, PackAccess packs,
            Entitlements entitlements, AuditLog audit, CollabTx tx, ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs) {
        CollabPurge purge = new CollabPurge(props, threads, shares, holds, packs, entitlements, audit, tx, Clock.systemUTC());
        purge.start(jobs.getIfAvailable());
        return purge;
    }

    @Bean(destroyMethod = "close")
    public ExportService exportService(CollabProperties props, ThreadStore threads, ShareStore shares, HoldStore holds, UserService users,
            Entitlements entitlements, AuditLog audit, ChainVerifier verifier, ObjectProvider<BuildProperties> build,
            com.ash.drishtiplatform.framework.identity.collab.InboxStore inbox, com.ash.drishtiplatform.framework.identity.collab.OutboxStore outbox) {
        BuildProperties b = build.getIfAvailable();
        return new ExportService(props, threads, shares, () -> holds.list(false), users, entitlements, audit, verifier, Clock.systemUTC(),
                b == null ? null : b.getVersion(), inbox, outbox);
    }
}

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
package com.ash.drishtiplatform.framework.server.issues;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.collab.InboxHub;
import com.ash.drishtiplatform.framework.server.collab.InboxService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The issue lifecycle's beans: always present (data quality, loads and later compares raise issues through it). */
@Configuration
public class IssueConfiguration {

    @Bean
    IssueStore issueStore(com.zaxxer.hikari.HikariDataSource identityDataSource) {
        return new IssueStore(identityDataSource);
    }

    @Bean
    IssueService issueService(IssueStore store, Entitlements entitlements, AuditLog audit, InboxService inbox, InboxHub hub,
            @Value("${drishti.quality.issue.due.hold:1}") int dueHold, @Value("${drishti.quality.issue.due.warn:5}") int dueWarn) {
        return new IssueService(store, entitlements, audit, inbox, hub, Clock.systemUTC(), dueHold, dueWarn);
    }
}

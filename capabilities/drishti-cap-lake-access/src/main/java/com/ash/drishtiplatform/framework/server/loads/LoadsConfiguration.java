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
package com.ash.drishtiplatform.framework.server.loads;

import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.collab.CollabProperties;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.collab.InboxHub;
import com.ash.drishtiplatform.framework.server.collab.InboxService;
import com.ash.drishtiplatform.framework.server.collab.Principals;
import com.ash.drishtiplatform.framework.server.collab.mail.EmailNotifier;
import com.ash.drishtiplatform.framework.server.collab.mail.NotifyPrefs;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Data loads: the "batch landed" signal, its history, and the expectations that flag late data. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LoadsProperties.class)
public class LoadsConfiguration {

    @Bean
    public LoadStore loadStore(LoadsProperties props, com.ash.drishtiplatform.framework.identity.content.ContentStore content,
            org.springframework.core.env.Environment env) {
        boolean files = "file".equalsIgnoreCase(env.getProperty("drishti.loads.store", "content").trim());
        return new LoadStore(Path.of(props.dir()), props.keep(), files ? null : content);
    }

    @Bean
    public LoadsConfig.Overrides loadsOverrides(LoadsProperties props, com.ash.drishtiplatform.framework.identity.content.ContentStore content,
            org.springframework.core.env.Environment env) {
        // an override saved through Admin applies on every node (DATA_ARCHITECTURE.md › The content store: user content every node reaches, section 11); "file" keeps it in this node's folder
        boolean files = "file".equalsIgnoreCase(env.getProperty("drishti.loads.config-store", "content").trim());
        return new LoadsConfig.Overrides(Path.of(props.dir()), props.defaultNotifyRoles(), props.smokeMax(), files ? null : content);
    }

    @Bean
    public LoadNotifier loadNotifier(UserService users, Principals principals, Entitlements entitlements, InboxService inbox, InboxHub hub, EmailNotifier email) {
        return new LoadNotifier(users, principals, entitlements, inbox, hub, email, Clock.systemUTC());
    }

    @Bean
    @SuppressWarnings("java:S107")
    public LoadService loadService(PackRegistry packs, LoadStore store, LoadsConfig.Overrides configs, LoadsProperties props, SourceRegistry sources,
            SourceRouter router, ViewPipeline pipeline, LoadNotifier notifier, BusinessDates dates, AuditLog audit) {
        return new LoadService(packs, store, configs, props, sources, router, pipeline, notifier, dates, audit, Clock.systemUTC());
    }

    @Bean(destroyMethod = "close")
    public ExpectationService expectationService(LoadService loads, LoadNotifier notifier, BusinessDates dates, LoadsProperties props,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs) {
        ExpectationService s = new ExpectationService(loads, notifier, dates, Clock.systemUTC());
        return props.scheduler() ? s.start(jobs.getIfAvailable()) : s;
    }

    /** The email of a load or of late data. */
    @Bean
    public LoadItemRenderer loadItemRenderer(LoadStore store, Entitlements entitlements, NotifyPrefs prefs, CollabProperties collab) {
        return new LoadItemRenderer(store, entitlements, prefs, collab.consoleUrl());
    }
}

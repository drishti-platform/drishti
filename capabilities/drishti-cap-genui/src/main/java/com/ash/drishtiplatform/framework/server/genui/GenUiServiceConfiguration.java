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
package com.ash.drishtiplatform.framework.server.genui;

import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.preview.ReadProvider;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.server.collab.Principals;
import com.ash.drishtiplatform.framework.server.edit.ChangeRequests;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.zaxxer.hikari.HikariDataSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Service actions and published reads: the handlers and providers the capabilities and Java modules install (beans of
 * {@link ActionHandler} and {@link ReadProvider}), the kernel's own declarations ({@link GenUiDeclarations}), the confirmations, the requests
 * that wait in the approvals queue and their place in it. {@link GenUiActions} is still the only class that runs an action.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiServiceConfiguration {

    /** The module is open to the person; the core (the kernel's own declarations) is always on, so its contracts' rights alone decide. */
    static BiPredicate<Principal, String> moduleOpen(GenUiVisibility visibility) {
        return (p, module) -> ModuleManifest.CORE.equals(module) || visibility.moduleOpen(p, module);
    }

    /** The handlers by id; a second handler with an id is refused at start-up (one handler per id). */
    static Map<String, ActionHandler> byId(List<ActionHandler> handlers) {
        Map<String, ActionHandler> out = new LinkedHashMap<>();
        for (ActionHandler h : handlers) {
            if (out.putIfAbsent(h.id(), h) != null) {
                throw new IllegalStateException("two action handlers have the id " + h.id());
            }
        }
        return out;
    }

    @Bean
    GenUiActionRequests genUiActionRequests(HikariDataSource identityDataSource) {
        return new GenUiActionRequests(new ChangeRequests(identityDataSource));
    }

    @Bean
    GenUiConfirmations genUiConfirmations() {
        return new GenUiConfirmations(System::currentTimeMillis);
    }

    @Bean
    GenUiServiceActions genUiServiceActions(ObjectProvider<ActionHandler> handlers, GenUiVisibility visibility, GenUiActionRequests requests,
            GenUiConfirmations confirmations, GenUiAudit audit, Principals principals) {
        Map<String, ActionHandler> installed = byId(handlers.orderedStream().toList());
        return new GenUiServiceActions(id -> Optional.ofNullable(installed.get(id)), moduleOpen(visibility), requests, confirmations, audit,
                fresh(principals));
    }

    /** A person as they are now, for a decision: the minute-old cache is dropped first; null for a user who no longer exists. */
    static GenUiServiceActions.People fresh(Principals principals) {
        return user -> {
            principals.invalidate(user);
            return principals.user(user).isPresent() ? principals.of(user) : null;
        };
    }

    @Bean
    GenUiReads genUiReads(ObjectProvider<ReadProvider> providers, ObjectProvider<GenUiDeclarations> declarations, GenUiVisibility visibility,
            Entitlements entitlements, GenUiAudit audit) {
        Map<String, ReadProvider> installed = new LinkedHashMap<>();
        providers.orderedStream().forEach(r -> {
            if (installed.putIfAbsent(r.id(), r) != null) {
                throw new IllegalStateException("two read providers have the id " + r.id());
            }
        });
        return new GenUiReads(() -> {
            List<GenUiReads.Declared> out = new ArrayList<>();
            declarations.orderedStream().forEach(d -> d.reads().forEach(r -> out.add(new GenUiReads.Declared(d.module(), r.table(d.tablePrefix()), r))));
            return out;
        }, id -> Optional.ofNullable(installed.get(id)), moduleOpen(visibility), entitlements::masked, audit);
    }

    // ------------------------------------------------------------------------------------------------------------ the modes

    /** The words why this node may not keep uploads or run jobs: one node of a cluster whose data folder is not the shared one; else null. */
    static java.util.function.Supplier<String> clusterRefusal(ObjectProvider<com.ash.drishtiplatform.framework.server.net.RunCluster> cluster, boolean shared) {
        return () -> {
            var c = cluster.getIfAvailable();
            if (c != null && c.on() && !shared) {
                return "this server is one node of a cluster, and its data folder is on this node's own disk: another node would not find the file "
                        + "or the run. An administrator puts the data folder on the storage every node shares (the same path everywhere) and sets "
                        + "drishti.sources.personal-shared: true";
            }
            return null;
        };
    }

    /**
     * The run layer of the job mode: the journal under {@code <data>/jobs/journal} (one file per node and month), the settings
     * {@code drishti.jobs.*} ({@link com.ash.drishtiplatform.framework.server.jobs.run.JobSettings}); started with the server, its open runs of
     * a previous life of this node ended as failed ("the node stopped").
     */
    @Bean(destroyMethod = "close")
    com.ash.drishtiplatform.framework.server.jobs.run.RunExecutor genUiRunExecutor(org.springframework.core.env.Environment env,
            ObjectProvider<com.ash.drishtiplatform.framework.server.net.RunCluster> cluster) {
        var settings = com.ash.drishtiplatform.framework.server.jobs.run.JobSettings.of(env::getProperty);
        var c = cluster.getIfAvailable();
        String node = c != null && c.on() ? c.self() : "local";
        java.nio.file.Path root = java.nio.file.Path.of(com.ash.drishtiplatform.framework.packs.PackPaths.dataDir(env), "jobs", "journal");
        var journal = new com.ash.drishtiplatform.framework.server.jobs.run.RunJournal(root, node, java.time.Clock.systemUTC(), settings.keep());
        return new com.ash.drishtiplatform.framework.server.jobs.run.RunExecutor(journal, settings, java.time.Clock.systemUTC()).start();
    }

    /**
     * The contract-upload area: in the upload space, apart from the personal files, with its own quota per person
     * ({@code drishti.uploads.max-live-mb}, default 1024; {@code drishti.uploads.max-live-handles}, default 64) and the site's scan hook (a bean of
     * {@link com.ash.drishtiplatform.api.kernel.preview.UploadScan}; at most one).
     */
    @Bean
    com.ash.drishtiplatform.framework.common.sources.ContractUploads genUiContractUploads(
            ObjectProvider<com.ash.drishtiplatform.framework.common.sources.UploadSpace> space, org.springframework.core.env.Environment env,
            ObjectProvider<com.ash.drishtiplatform.api.kernel.preview.UploadScan> scanners,
            ObjectProvider<com.ash.drishtiplatform.framework.common.sources.ContractUploads.ArchiveCheck> archives) {
        var s = space.getIfAvailable(() -> new com.ash.drishtiplatform.framework.common.sources.UploadSpace(
                java.nio.file.Path.of(com.ash.drishtiplatform.framework.packs.PackPaths.dataDir(env),
                        com.ash.drishtiplatform.framework.common.sources.UploadSpace.ROOT),
                new com.ash.drishtiplatform.framework.common.sources.UploadSpace.Limits(200L * 1_048_576L, 2048L * 1_048_576L, 90, 30),
                java.time.Clock.systemUTC()));
        var quota = new com.ash.drishtiplatform.framework.common.sources.ContractUploads.Quota(
                env.getProperty("drishti.uploads.max-live-mb", Long.class, 1024L) * 1_048_576L, env.getProperty("drishti.uploads.max-live-handles", Integer.class, 64));
        List<com.ash.drishtiplatform.api.kernel.preview.UploadScan> all = scanners.orderedStream().toList();
        if (all.size() > 1) {
            throw new IllegalStateException("two upload scanners are installed: a site has at most one");
        }
        var scan = all.isEmpty() ? null : all.get(0);
        com.ash.drishtiplatform.framework.common.sources.ContractUploads.Scanner scanner = scan == null ? null : (file, media, limit) -> {
            var v = scan.scan(file, media, limit);
            return v != null && v.clean() ? null : v == null || v.words().isBlank() ? "the scanner refused the file" : v.words();
        };
        // an archive is checked by the loaders' own caps where Drishti Lake installs that check; none is installed yet: every archive passes the hook
        return new com.ash.drishtiplatform.framework.common.sources.ContractUploads(s, java.time.Clock.systemUTC(), quota, scanner, scan == null ? null : scan.id(),
                archives.getIfAvailable(() -> com.ash.drishtiplatform.framework.common.sources.ContractUploads.ArchiveCheck.NONE));
    }

    @Bean
    GenUiUploads genUiUploads(GenUiActions actions, GenUiVisibility visibility, com.ash.drishtiplatform.framework.common.sources.ContractUploads area,
            org.springframework.core.env.Environment env, ObjectProvider<com.ash.drishtiplatform.framework.server.net.RunCluster> cluster, GenUiAudit audit,
            GenUiServiceActions services) {
        boolean shared = env.getProperty("drishti.sources.personal-shared", Boolean.class, false);
        long site = env.getProperty("drishti.sources.max-file-mb", Long.class, 200L) * 1_048_576L;
        java.time.Duration scanLimit = java.time.Duration.ofSeconds(env.getProperty("drishti.uploads.scan.time-limit-seconds", Integer.class, 60));
        GenUiUploads u = new GenUiUploads(actions::declaredNow, moduleOpen(visibility), area, clusterRefusal(cluster, shared), site, scanLimit, audit,
                env.getProperty("drishti.uploads.scan.required", Boolean.class, false));
        actions.uploads(u);
        services.uploads(u);
        return u;
    }

    @Bean
    GenUiJobs genUiJobs(com.ash.drishtiplatform.framework.server.jobs.run.RunExecutor executor, GenUiServiceActions services, GenUiUploads uploads,
            GenUiActions actions, org.springframework.core.env.Environment env, ObjectProvider<com.ash.drishtiplatform.framework.server.net.RunCluster> cluster,
            GenUiConfirmations confirmations, GenUiAudit audit, Principals principals, Entitlements entitlements) {
        boolean shared = env.getProperty("drishti.sources.personal-shared", Boolean.class, false);
        GenUiJobs j = new GenUiJobs(executor, services, uploads, actions::declaredNow, clusterRefusal(cluster, shared), confirmations, audit,
                fresh(principals), entitlements::isAdmin);
        executor.onEnd(r -> audit.actionWritten(new Principal(r.by(), List.of()), "genui.job.end", r.job(), "job=" + r.runId() + " state=" + r.state()
                + " node=" + r.node()));
        services.jobs(j);
        return j;
    }

    /** The sweep of the contract-upload area: every 10 minutes, keeping what a waiting run or request still needs. */
    @Bean(destroyMethod = "shutdownNow")
    java.util.concurrent.ScheduledExecutorService genUiUploadSweep(GenUiUploads uploads, GenUiJobs jobs) {
        var ex = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("drishti-contract-upload-sweep").factory());
        ex.scheduleWithFixedDelay(() -> {
            try {
                uploads.area().sweep(jobs::stillNeeds);
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(GenUiServiceConfiguration.class).warn("contract-upload sweep: {}", e.getClass().getSimpleName());
            }
        }, 10, 10, java.util.concurrent.TimeUnit.MINUTES);
        return ex;
    }

    /**
     * Notices modules raise: the kinds every installed module's manifest and the kernel declare, in the inbox; at most
     * {@code drishti.notices.max-per-hour} (default 60) from one module to one person in an hour.
     */
    @Bean
    com.ash.drishtiplatform.framework.server.collab.ModuleNotices genUiModuleNotices(com.ash.drishtiplatform.framework.registry.AccessRegistry registry,
            ObjectProvider<GenUiDeclarations> kernel, com.ash.drishtiplatform.framework.server.collab.InboxService inbox,
            com.ash.drishtiplatform.framework.identity.collab.InboxStore store, Principals principals,
            ObjectProvider<com.ash.drishtiplatform.framework.identity.PreferenceStore> preferences, org.springframework.core.env.Environment env) {
        java.util.function.Supplier<List<com.ash.drishtiplatform.framework.server.collab.ModuleNotices.Kind>> kinds = () -> {
            List<com.ash.drishtiplatform.framework.server.collab.ModuleNotices.Kind> out = new ArrayList<>();
            kernel.orderedStream().forEach(k -> k.notices().forEach(n -> out.add(new com.ash.drishtiplatform.framework.server.collab.ModuleNotices.Kind(k.module(), n))));
            for (var m : registry.modules()) {
                registry.manifest(m.id()).ifPresent(mf -> mf.notices().forEach(n -> out.add(new com.ash.drishtiplatform.framework.server.collab.ModuleNotices.Kind(m.id(), n))));
            }
            return out;
        };
        GenUiServiceActions.People people = fresh(principals);
        return new com.ash.drishtiplatform.framework.server.collab.ModuleNotices(kinds, inbox, store, people::now, preferences.getIfAvailable(),
                java.time.Clock.systemUTC(), env.getProperty("drishti.notices.max-per-hour", Integer.class, 60));
    }

    /** The kernel's reads and handlers of the job and notice modes (declared in the kernel's contracts). */
    @Bean
    ReadProvider genUiJobRunsRead(ObjectProvider<GenUiJobs> jobs) {
        return new GenUiKernelModes.JobRuns(jobs::getIfAvailable);
    }

    @Bean
    ReadProvider genUiNoticesRead(com.ash.drishtiplatform.framework.server.collab.ModuleNotices notices) {
        return new GenUiKernelModes.Notices(notices);
    }

    @Bean
    ActionHandler genUiCancelRunHandler(ObjectProvider<GenUiJobs> jobs) {
        return new GenUiKernelModes.CancelRun(jobs::getIfAvailable);
    }

    @Bean
    ActionHandler genUiMarkReadHandler(com.ash.drishtiplatform.framework.server.collab.ModuleNotices notices) {
        return new GenUiKernelModes.MarkRead(notices);
    }

    @Bean
    ActionHandler genUiSubscribeHandler(com.ash.drishtiplatform.framework.server.collab.ModuleNotices notices) {
        return new GenUiKernelModes.Subscribe(notices);
    }

    @Bean
    GenUiActionApprovals genUiActionApprovals(GenUiActions actions, GenUiActionRequests requests, Entitlements entitlements) {
        return new GenUiActionApprovals(actions, requests, entitlements::isAdmin);
    }
}

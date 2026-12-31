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
package com.ash.drishtiplatform.framework.server.admin;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.EmbedAppStore;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.identity.collab.ShareStore;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.packs.PackPaths;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.connectors.ConnectorManager;
import com.ash.drishtiplatform.framework.server.items.ItemFolder;
import com.ash.drishtiplatform.framework.server.items.ItemProperties;
import com.ash.drishtiplatform.framework.server.lifecycle.PackOverlay;
import com.ash.drishtiplatform.framework.server.lifecycle.PackReloader;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Admin, Artifacts: the catalogue, the impact reader, the archive of uninstalled artifacts and the daily pruning of it. Settings:
 * {@code drishti.admin.uninstalled-dir} (default {@code <data>/uninstalled}), {@code drishti.admin.uninstalled-keep} (default 30d; 0 keeps
 * everything), {@code drishti.admin.uninstalled-prune-interval} (default 1d), {@code drishti.admin.hidden-bi-file} (default
 * {@code <data>/admin/bi-hidden.txt}) and {@code drishti.admin.bi-upload-max-bytes} (default 1 MiB).
 */
@Configuration(proxyBeanMethods = false)
public class ArtifactConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(ArtifactConfiguration.class);

    @Bean
    public ArtifactPaths artifactPaths(ConfigurableEnvironment env, ConnectorManager connectors, ItemProperties bi) {
        return new ArtifactPaths(Path.of(PackPaths.packsDir(env)), Path.of(PackPaths.installedDir(env)), connectors.files().dir(), Path.of(bi.dir()),
                PackPaths.resourceDirs(env).get("tables").site(), () -> PackPaths.resolution(env))
                .withUploads(Path.of(uploadsDir(env), "bi"), Path.of(uploadsDir(env), "tables"))
                .withScan(kind -> PackPaths.scan(env, kind))
                .withOverrides(() -> com.ash.drishtiplatform.framework.common.resolution.ModuleOverrides.dirs(env.getProperty(com.ash.drishtiplatform.framework.common.resolution.ModuleOverrides.SETTING),
                        com.ash.drishtiplatform.api.pluginkit.Roots.home()));
    }

    /** Drishti's own folder of BI files uploaded in Admin ({@code drishti.admin.bi-uploads-dir}, default {@code <data>/admin/bi-uploads}); never the operator's folder. */
    public static String uploadsDir(org.springframework.core.env.Environment env) {
        return com.ash.drishtiplatform.framework.common.sources.UploadSpace.adminDir(com.ash.drishtiplatform.framework.packs.PackPaths.dataDir(env), env.getProperty("drishti.admin.bi-uploads-dir"));
    }

    @Bean
    public ArtifactArchive artifactArchive(ConfigurableEnvironment env) {
        return new ArtifactArchive(Path.of(env.getProperty("drishti.admin.uninstalled-dir", PackPaths.dataDir(env) + "/uninstalled")), Clock.systemUTC());
    }

    @Bean
    public ArtifactImpact artifactImpact(PackRegistry packs, ConnectorManager connectors, ItemFolder folder, ItemStore bi, PreferenceStore prefs,
            ObjectProvider<EmbedAppStore> embeds, ObjectProvider<ShareStore> shares) {
        return new ArtifactImpact(packs, connectors, folder, bi, prefs, embeds, shares);
    }

    @Bean
    public ArtifactCatalog artifactCatalog(ArtifactPaths paths, PackRegistry packs, PackAccess access, ConfigurableEnvironment env, ConnectorManager connectors,
            ItemFolder folder, AuditLog audit) {
        return new ArtifactCatalog(paths, packs, access, new PackOverlay(Path.of(PackPaths.overlay(env))), connectors, folder, audit);
    }

    @Bean
    public ArtifactService artifactService(ArtifactPaths paths, ArtifactArchive archive, ArtifactImpact impact, PackRegistry packs, PackAccess access, PackReloader reloader,
            ConfigurableEnvironment env, ConnectorManager connectors, ItemFolder folder, AuditLog audit) {
        Duration keep = env.getProperty("drishti.admin.uninstalled-keep", Duration.class, Duration.ofDays(30));
        Path hidden = Path.of(env.getProperty("drishti.admin.hidden-bi-file", PackPaths.dataDir(env) + "/admin/bi-hidden.txt"));
        ArtifactService s = new ArtifactService(paths, archive, impact, packs, access, reloader, new PackOverlay(Path.of(PackPaths.overlay(env))), connectors, folder, audit, hidden,
                keep, com.ash.drishtiplatform.framework.packs.PackPaths.enabled(env), env.getProperty("drishti.admin.bi-upload-max-bytes", Integer.class, 1_048_576));
        s.start();
        return s;
    }

    /** Prunes the archive once a day (and a minute after start): archives older than the retention are deleted for good. */
    @Bean(destroyMethod = "close")
    public ArtifactPruner artifactPruner(ArtifactService service, ConfigurableEnvironment env,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs) {
        Duration every = env.getProperty("drishti.admin.uninstalled-prune-interval", Duration.class, Duration.ofDays(1));
        return new ArtifactPruner(service, every, jobs.getIfAvailable());
    }

    /**
     * The daily pruning of the archive: the job {@value #JOB} of the node's scheduler, on each node, a minute after the start and then every
     * {@code drishti.admin.uninstalled-prune-interval} (at least a minute) after the end of each run; none when the interval is zero.
     */
    public static final class ArtifactPruner implements AutoCloseable {

        /** The prune's job (Drishti Jobs). */
        public static final String JOB = "host/artifact-prune";
        private final AutoCloseable job;

        ArtifactPruner(ArtifactService service, Duration every, com.ash.drishtiplatform.framework.jobs.JobService jobs) {
            if (jobs == null || every.isZero() || every.isNegative()) {
                job = null;
                return;
            }
            job = jobs.everyOnEachNode(JOB, "Uninstalled archive: prune", Duration.ofSeconds(Math.max(60, every.toSeconds())), Duration.ofSeconds(60), () -> {
                try {
                    service.prune();
                } catch (RuntimeException e) {
                    LOG.warn("pruning the uninstalled archive failed: {}", e.getMessage());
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
}

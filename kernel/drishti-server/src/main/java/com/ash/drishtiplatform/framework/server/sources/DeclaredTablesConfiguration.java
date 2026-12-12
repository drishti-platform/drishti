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
package com.ash.drishtiplatform.framework.server.sources;

import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import com.ash.drishtiplatform.framework.common.sources.UploadSpace;
import com.ash.drishtiplatform.framework.identity.content.ContentStore;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.function.Function;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The declared-entry store as the server's {@link com.ash.drishtiplatform.framework.tables.catalog.PersonalTables}: the tables service takes it
 * from here, so a person's declared tables are in their catalogue and nobody else's. Limits (decision D8, in megabytes):
 * {@code drishti.sources.max-file-mb} (200) and {@code drishti.sources.max-user-mb} (2048); 0 is no limit.
 */
@Configuration(proxyBeanMethods = false)
public class DeclaredTablesConfiguration {

    @Bean
    public DeclaredTables declaredTables(ContentStore content, UploadSpace space, Environment env) {
        long file = env.getProperty("drishti.sources.max-file-mb", Long.class, 200L) * 1_048_576L;
        long user = env.getProperty("drishti.sources.max-user-mb", Long.class, 2048L) * 1_048_576L;
        return new DeclaredTables(content, () -> roots(env, space), Clock.systemUTC(), file, user);
    }

    /**
     * The upload space (k6): {@code <data>/personal/<person>/files}. Settings (decision D8): {@code drishti.sources.max-file-mb} (200),
     * {@code max-user-mb} (2048), {@code retention-unused-days} (90) and {@code retention-grace-days} (30), 0 is no limit (days: no retention);
     * {@code drishti.sources.uploads-enabled} (true) is the site switch, false makes the {@code personal} root refuse in words.
     */
    @Bean
    public UploadSpace uploadSpace(Environment env) {
        long file = env.getProperty("drishti.sources.max-file-mb", Long.class, 200L) * 1_048_576L;
        long user = env.getProperty("drishti.sources.max-user-mb", Long.class, 2048L) * 1_048_576L;
        int unused = env.getProperty("drishti.sources.retention-unused-days", Integer.class, 90);
        int grace = env.getProperty("drishti.sources.retention-grace-days", Integer.class, 30);
        return new UploadSpace(Path.of(com.ash.drishtiplatform.framework.packs.PackPaths.dataDir(env), UploadSpace.ROOT),
                new UploadSpace.Limits(file, user, unused, grace), Clock.systemUTC());
    }

    /**
     * The columnar read branch of declared tables (k4): the query engine reads their files in place; CSV and JSON Lines through the Parquet layer
     * under {@code <data>/columnar-cache} ({@code drishti.sources.columnar-cache}, an absolute folder, to put it elsewhere).
     */
    @Bean
    public ColumnarLayer columnarLayer(DeclaredTables store, UploadSpace space, Environment env) {
        long file = env.getProperty("drishti.sources.max-file-mb", Long.class, 200L) * 1_048_576L;
        String dir = env.getProperty("drishti.sources.columnar-cache", "");
        Path cache = dir.isBlank() ? Path.of(com.ash.drishtiplatform.api.pluginkit.DataDir.under("columnar-cache")) : Path.of(dir);
        return new ColumnarLayer(store, () -> roots(env, space), cache, file);
    }

    private static SourceRoots roots(Environment springEnv, UploadSpace space) {
        Path dir = com.ash.drishtiplatform.lake.config.Lakes.dir(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime());
        Map<String, String> settings = com.ash.drishtiplatform.lake.config.Lakes.environment(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime());
        Function<String, String> env = k -> settings.getOrDefault(k, System.getenv(k));
        String data = springEnv.getProperty("drishti.data.dir", com.ash.drishtiplatform.api.pluginkit.Roots.data());
        SourceRoots read = SourceRoots.read(dir, env, SourceRoots.Reserved.standard(Path.of(data), dir, springEnv.getProperty("drishti.identity.database-url")));
        return springEnv.getProperty("drishti.sources.uploads-enabled", Boolean.class, true) ? read.withPersonal(space) : read;
    }
}

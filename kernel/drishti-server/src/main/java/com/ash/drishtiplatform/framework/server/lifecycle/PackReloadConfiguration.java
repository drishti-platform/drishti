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
package com.ash.drishtiplatform.framework.server.lifecycle;

import com.ash.drishtiplatform.framework.engine.command.Mnemonics;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.packs.SamplePolicy;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.framework.server.connectors.ConnectorManager;
import java.nio.file.Path;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.ConfigurableEnvironment;

/** Live pack reload: the reloader that watches the packs folder and serves Admin &rarr; Packs Load and Unload. */
@Configuration(proxyBeanMethods = false)
public class PackReloadConfiguration {

    @Bean(destroyMethod = "close")
    public PackReloader packReloader(ConfigurableEnvironment env, PackRegistry registry, ConnectorManager connectors, SutraRegistry sutras,
            Mnemonics mnemonics, AuditLog audit, SamplePolicy samples, org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.common.LiveSettings> live) {
        PackReloader r = new PackReloader(env, registry, connectors, sutras, mnemonics,
                new PackOverlay(Path.of(com.ash.drishtiplatform.framework.packs.PackPaths.overlay(env))), audit, samples, () -> live.orderedStream().toList());
        return r;                               // the watch starts once the modules have loaded (PackReloader#modulesLoaded)
    }

    /** What is failing and being retried, across packs, connectors, AI providers and MCP servers; and Retry now. */
    @Bean
    public RetryService retryService(PackReloader packs, com.ash.drishtiplatform.framework.engine.source.SourceRegistry sources, com.ash.drishtiplatform.framework.ai.LlmRegistry llm,
            com.ash.drishtiplatform.framework.ai.McpRegistry mcp, AuditLog audit) {
        return new RetryService(packs, sources, llm, mcp, audit);
    }
}

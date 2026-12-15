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
package com.ash.drishtiplatform.framework.server.ai;

import com.ash.drishtiplatform.ai.api.AiRuntime;
import com.ash.drishtiplatform.ai.api.CallContext;
import com.ash.drishtiplatform.ai.api.LlmGateway;
import com.ash.drishtiplatform.ai.api.LlmRegistry;
import com.ash.drishtiplatform.ai.api.McpClientFactory;
import com.ash.drishtiplatform.ai.api.McpGateway;
import com.ash.drishtiplatform.ai.api.McpRegistry;
import com.ash.drishtiplatform.ai.api.PolicySettings;
import com.ash.drishtiplatform.ai.api.ProviderFactory;
import com.ash.drishtiplatform.ai.api.llm.LLMFactory;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.node.DirectoryWatcher;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Wires the AI layer through the Drishti AI API: one {@link AiRuntime} built from {@code drishti.ai.*} and {@code drishti.mcp.*} (the Drishti AI jar,
 * found by ServiceLoader, supplies the implementation; without it the runtime is the "AI off" one and nothing fails to wire), the registries and
 * gateways as beans, and the folder watchers that reload them. Everything is off by default and one switch turns it on: {@code drishti.ai.enabled}.
 * While it is off no provider or MCP file is read, no key is asked for and no model is called.
 */
@Configuration
@EnableConfigurationProperties({AiProperties.class, McpProperties.class})
public class AiConfiguration {

    /** Provider and MCP client types supplied as Spring beans join those the AI jar lists in META-INF/services. */
    @Bean(destroyMethod = "close")
    AiRuntime aiRuntime(AiProperties ai, McpProperties mcp, SecurityProperties security, Environment env, ObjectProvider<ProviderFactory> providers,
            ObjectProvider<McpClientFactory> mcpClients, ObjectProvider<AccessLog> accessLog) {
        AiProperties.Policy p = ai.policy();
        Map<String, Set<String>> roles = new HashMap<>();
        Map<String, Integer> perMin = new HashMap<>();
        p.features().forEach((f, v) -> {
            roles.put(f, new HashSet<>(v.roles()));
            if (v.perUserPerMinute() != null) {
                perMin.put(f, v.perUserPerMinute());
            }
        });
        PolicySettings ps = new PolicySettings(p.maskRedacted(), p.maskPatterns(), p.audit(), p.perUserPerMinute(), p.perUserPerDay(),
                p.costPerUserPerDay(), roles, perMin);
        Map<String, Set<String>> sr = new HashMap<>();
        Map<String, Set<String>> tr = new HashMap<>();
        Map<String, Set<String>> sf = new HashMap<>();
        mcp.serverRoles().forEach((k, v) -> sr.put(k, Set.copyOf(v)));
        mcp.toolRoles().forEach((k, v) -> tr.put(k, Set.copyOf(v)));
        mcp.serverFeatures().forEach((k, v) -> sf.put(k, Set.copyOf(v)));
        McpGateway.Settings ms = new McpGateway.Settings(sr, tr, sf, Set.copyOf(security.redact()), mcp.audit());
        return AiRuntime.open(new AiRuntime.Settings(ai.enabled(), Path.of(ai.dir()), ai.defaultModel(), ps, security.redact(), env::getProperty, a -> {
            AccessLog sink = accessLog.getIfAvailable();
            if (sink != null) {
                sink.record(new AccessLog.Event(Instant.now(), a.user(), "ai", a.feature(), a.provider() + "/" + a.model(),
                        a.outcome() + " chars=" + a.promptChars() + "/" + a.answerChars() + " tokens=" + a.promptTokens() + "/" + a.completionTokens()
                                + " ms=" + a.millis(), null));
            }
        }, mcp.enabled(), Path.of(mcp.dir()), ms, a -> {
            AccessLog sink = accessLog.getIfAvailable();
            if (sink != null && recorded(a)) {
                sink.record(new AccessLog.Event(Instant.now(), a.user(), "mcp", a.feature(), a.server() + "/" + a.tool(),
                        a.outcome() + " chars=" + a.argChars() + "/" + a.resultChars() + " ms=" + a.millis(), null));
            }
        }, providers.orderedStream().toList(), mcpClients.orderedStream().toList()));
    }

    /** The identity of the host's own MCP feed calls (the live tables' feeds; the same word as {@code McpFeeds.HOST_USER}, a guard test keeps the two equal). */
    public static final String MCP_FEEDS_HOST = "mcp-feeds";

    /**
     * Whether an MCP call is written to the access log: every call, except a feed's successful read ({@code sajha_stream_read}, ok, as the host
     * {@value #MCP_FEEDS_HOST}): a feed makes one read every few seconds, which would bury the calls of people. Opens, closes and every failure are recorded.
     */
    public static boolean recorded(McpGateway.AuditRecord a) {
        return !(MCP_FEEDS_HOST.equals(a.user()) && MCP_FEEDS_HOST.equals(a.feature()) && "sajha_stream_read".equals(a.tool()) && "ok".equals(a.outcome()));
    }

    @Bean(destroyMethod = "")
    LlmRegistry llmRegistry(AiRuntime runtime) {
        return runtime.llm();
    }

    @Bean(destroyMethod = "")
    LlmGateway llmGateway(AiRuntime runtime) {
        return runtime.gateway();
    }

    /** The canonical door (docs/guides/ADMIN_GUIDE.md section 27.1.10): {@code LLMModel}s with the policy applied, over the same gateway. */
    @Bean
    LLMFactory llmFactory(LlmGateway gateway) {
        return gateway.factory(null);
    }

    @Bean(destroyMethod = "")
    McpRegistry mcpRegistry(AiRuntime runtime) {
        return runtime.mcp();
    }

    @Bean(destroyMethod = "")
    McpGateway mcpGateway(AiRuntime runtime) {
        return runtime.mcpGateway();
    }

    /** Starts the folder watchers (live reload, like connectors) and stops them with the application. */
    @Bean(destroyMethod = "close")
    AiWatchers aiWatchers(AiProperties ai, McpProperties mcp, LlmRegistry llm, McpRegistry mcpRegistry) {
        AiWatchers w = new AiWatchers();
        if (ai.enabled()) {
            w.add(new DirectoryWatcher(Path.of(ai.dir()), ai.watch(), ai.pollMs(), llm::reload, "drishti-ai-watch"));
        }
        if (mcp.enabled() && ai.enabled()) {                      // the MCP client is part of the AI layer: one switch, drishti.ai.enabled
            w.add(new DirectoryWatcher(Path.of(mcp.dir()), mcp.watch(), mcp.pollMs(), mcpRegistry::reload, "drishti-mcp-watch"));
        }
        return w;
    }

    /** The watchers, started on creation. */
    public static final class AiWatchers implements AutoCloseable {
        private final List<DirectoryWatcher> list = new ArrayList<>();

        void add(DirectoryWatcher w) {
            w.start();
            list.add(w);
        }

        @Override
        public void close() {
            list.forEach(DirectoryWatcher::close);
        }
    }

    /** The call context for a signed-in user. */
    public static CallContext context(String user, List<String> roles, String feature) {
        return new CallContext(user, Set.copyOf(roles), feature);
    }
}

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
package com.ash.drishtiplatform.framework.server.collab.bridge;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.collab.CollabProperties;
import com.ash.drishtiplatform.framework.identity.collab.OutboxStore;
import com.ash.drishtiplatform.framework.identity.collab.ShareStore;
import com.ash.drishtiplatform.framework.identity.collab.ThreadStore;
import com.ash.drishtiplatform.framework.server.collab.LinkBuilder;
import com.ash.drishtiplatform.framework.server.collab.PanelTitles;
import com.ash.drishtiplatform.framework.server.collab.Principals;
import com.ash.drishtiplatform.framework.server.collab.RateLimits;
import com.ash.drishtiplatform.framework.server.collab.mail.MailContentPolicy;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.time.Clock;
import java.util.function.Function;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The bridges (ARCHITECTURE.md §31, build step 9): the registry, the outbox channel and the notifier. */
@Configuration(proxyBeanMethods = false)
public class BridgeConfiguration {

    /** Where bridge URLs and secrets are read from: the process environment, unless a test supplies another source. */
    @FunctionalInterface
    public interface Env extends Function<String, String> {}

    @Bean
    public BridgeRegistry bridgeRegistry(CollabProperties props, ObjectProvider<Env> env) {
        Env e = env.getIfAvailable(() -> System::getenv);
        return new BridgeRegistry(props, e);
    }

    @Bean
    public BridgeNotifier bridgeNotifier(CollabProperties props, BridgeRegistry registry, OutboxStore outbox, PackAccess packs) {
        return new BridgeNotifier(props, registry, outbox, packs, Clock.systemUTC());
    }

    @Bean
    public BridgeItemRenderer bridgeItemRenderer(ShareStore shares, ThreadStore threads, Principals principals, Entitlements entitlements,
            MailContentPolicy policy, PanelTitles titles, LinkBuilder links, CollabProperties props,
            com.ash.drishtiplatform.framework.server.collab.thread.CommentRenderer comments, @Value("${drishti.branding.product:}") String product) {
        return new BridgeItemRenderer(shares, threads, principals, entitlements, policy, titles, links, props, comments, product, Clock.systemUTC());
    }

    @Bean
    public BridgeSender bridgeSender(BridgeRegistry registry, BridgeItemRenderer renderer, RateLimits limits, CollabProperties props, AuditLog audit,
            ObjectProvider<com.ash.drishtiplatform.framework.identity.AccessLog> accessLog, @Value("${drishti.access-log.enabled:true}") boolean accessLogOn,
            @Value("${drishti.branding.product:}") String product) {
        return new BridgeSender(registry, renderer, new BridgeClient(props.bridges().timeout()), limits, props, audit,
                accessLogOn ? accessLog.getIfAvailable() : null, Clock.systemUTC(), product);
    }
}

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
package com.ash.drishtiplatform.framework.server.compute;

import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue;
import com.ash.drishtiplatform.framework.compute.functions.WebGet;
import com.ash.drishtiplatform.framework.compute.lookup.LookupHub;
import com.ash.drishtiplatform.framework.engine.source.OfflineMode;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The live lookup's wiring (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"): the web broker {@code host/web-get@1} (added to the one function
 * catalogue by {@link ComputeConfiguration}), and the server's {@link LookupHostImpl} installed in the shared {@link LookupHub} the
 * {@code lookup} connector plugin finds. Offline mode ({@code drishti.offline.enabled}) is read on every call: the broker then refuses all.
 */
@Configuration(proxyBeanMethods = false)
public class LookupConfiguration {

    /** The broker: offline mode refuses everything; the JVM's proxy settings, no cookie, no redirect off the allow-list. */
    @Bean
    public WebGet webGet(Environment env, ObjectProvider<AuditLog> audit) {
        WebGet w = new WebGet(() -> OfflineMode.of(env::getProperty).enabled());
        AuditLog log = audit.getIfAvailable();
        if (log != null) {
            w.audit(log::record);
        }
        return w;
    }

    @Bean
    public LookupHostImpl lookupHost(Entitlements entitlements, FunctionCatalogue catalogue, ObjectProvider<ComputeService> compute, WebGet web,
            ObjectProvider<AuditLog> audit, Environment env, com.ash.drishtiplatform.framework.common.Scope scope) {
        LookupHostImpl h = new LookupHostImpl(entitlements, catalogue, compute.getIfAvailable(), web, audit.getIfAvailable(),
                () -> OfflineMode.of(env::getProperty).enabled());
        scope.hold(LookupHub.get().install(h));
        return h;
    }
}

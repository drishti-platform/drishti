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
package com.ash.drishtiplatform.framework.server.desktop;

import com.ash.drishtiplatform.api.kernel.preview.DesktopSource;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.module.runtime.Contributions;
import com.ash.drishtiplatform.framework.server.admission.AdmissionGate;
import com.ash.drishtiplatform.framework.server.data.DataViewController;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.edition.EditionCommands;
import com.ash.drishtiplatform.framework.server.modules.host.ModuleSpi;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.ViewAudit;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The desktop capability's wiring: its settings, policy, sources and grants, and the port {@link DesktopSource} modules register through. */
@Configuration
public class DesktopConfiguration {

    @Bean
    DesktopSettings desktopSettings(@Value("${drishti.desktop.analytics.enabled:false}") boolean enabled,
            org.springframework.core.env.Environment env,
            @Value("${drishti.desktop.analytics.max-rows:1000000}") long maxRows,
            @Value("${drishti.desktop.analytics.max-grant-mb:256}") long maxGrantMb,
            @Value("${drishti.desktop.analytics.max-page-mb:512}") long maxPageMb,
            @Value("${drishti.desktop.analytics.grants-per-minute:6}") int grantsPerMinute,
            @Value("${drishti.desktop.analytics.max-in-flight:2}") int maxInFlight,
            @Value("${drishti.desktop.analytics.idle-minutes:15}") int idleMinutes) {
        // the list as YAML writes it (kinds[0], kinds[1] ...) or as one comma-separated value (an environment variable)
        List<String> kinds = org.springframework.boot.context.properties.bind.Binder.get(env).bind("drishti.desktop.analytics.kinds",
                org.springframework.boot.context.properties.bind.Bindable.listOf(String.class)).orElse(List.of());
        return new DesktopSettings(enabled, Set.copyOf(kinds), maxRows, maxGrantMb, maxPageMb, grantsPerMinute, maxInFlight, idleMinutes);
    }

    @Bean
    DesktopPolicy desktopPolicy(DesktopSettings settings, Entitlements entitlements, EditionCommands edition, DataViewService data) {
        return new DesktopPolicy(settings, entitlements, edition, data);
    }

    @Bean
    DesktopSources desktopSources(DataViewService data, ObjectProvider<DataViewController> dataView, SourceRouter router, Entitlements entitlements) {
        return new DesktopSources(data, dataView.getIfAvailable(), router, entitlements);
    }

    @Bean
    DesktopGrants desktopGrants(DesktopSettings settings, ViewAudit audit, ObjectProvider<AdmissionGate> gate) {
        return new DesktopGrants(settings, audit, gate::getIfAvailable, System::currentTimeMillis);
    }

    /** A module's desktop sources are collected while it is loaded (its beans and service entries). */
    @Bean
    ModuleSpi desktopSourceSpi() {
        return new ModuleSpi(DesktopSource.class, Contributions.Surface.SPI);
    }
}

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
package com.ash.drishtiplatform.framework.server.api;

import com.ash.drishtiplatform.framework.module.runtime.Contributions;
import com.ash.drishtiplatform.framework.server.analytics.items.ProductPorts;
import com.ash.drishtiplatform.framework.server.modules.host.ModuleSpi;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The port of the BI items a pack carries ({@link PackBiContent}), declared with the pack deployment that uses it (this package) and not with the BI item store's
 * {@link ProductPorts}, so the item store names nothing above it. The module {@code rupaka} provides the object; the facade answers as a site without BI when it is off.
 */
@Configuration
public class PackBiContentPort {

    @Bean
    ModuleSpi packBiContentSpi() {
        return new ModuleSpi(PackBiContent.class, Contributions.Surface.SPI);
    }

    /** The summary a module gives of what a pack upload carries of it (BI items): read by the upload check, which no longer sees the module's own context. */
    @Bean
    ModuleSpi packPartSpi() {
        return new ModuleSpi(com.ash.drishtiplatform.framework.server.deploy.PackPart.class, Contributions.Surface.SPI);
    }

    /** The kinds a report reads, for routing a report's query to the node that holds its data. */
    @Bean
    ModuleSpi reportKindsSpi() {
        return new ModuleSpi(com.ash.drishtiplatform.framework.server.net.ReportKinds.class, Contributions.Surface.SPI);
    }

    /** The BI items a pack carries: loaded through the product's bundle import; on a site without it, not loaded. */
    @Bean
    PackBiContent packBiContent() {
        return ProductPorts.facade(PackBiContent.class, new PackBiContent() {
            @Override
            public boolean present() {
                return false;
            }

            @Override
            public Map<String, Object> preview(com.ash.drishtiplatform.api.kernel.security.Principal p, java.nio.file.Path packRoot, String pack, String version) {
                return Map.of();
            }

            @Override
            public Map<String, Object> load(com.ash.drishtiplatform.api.kernel.security.Principal p, java.nio.file.Path packRoot, String pack, String version, boolean force) {
                return Map.of("items", 0);
            }
        });
    }
}

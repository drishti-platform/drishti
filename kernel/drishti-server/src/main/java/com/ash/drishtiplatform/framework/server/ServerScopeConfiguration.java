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
package com.ash.drishtiplatform.framework.server;

import com.ash.drishtiplatform.framework.common.Scope;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The server context's {@link Scope}: what it registers in the process and the threads it starts go with it at close. */
@Configuration(proxyBeanMethods = false)
public class ServerScopeConfiguration {

    @Bean(destroyMethod = "close")
    Scope serverScope(org.springframework.core.env.Environment env) {
        Scope scope = new Scope();
        scope.hold(() -> com.ash.drishtiplatform.framework.packs.PackPaths.releaseProcessResolution(env));   // the process-wide resolution reaches the registry and the context
        return scope;
    }
}

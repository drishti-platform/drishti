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

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The packs this process runs (the enabled ones, read from the environment): one bean, shared by the server and the {@code sutra} command line. */
@Configuration(proxyBeanMethods = false)
public class PackRegistryConfiguration {

    @Bean
    public com.ash.drishtiplatform.framework.packs.PackRegistry packRegistry(org.springframework.core.env.Environment env) {
        return new com.ash.drishtiplatform.framework.packs.PackRegistry(env);
    }
}

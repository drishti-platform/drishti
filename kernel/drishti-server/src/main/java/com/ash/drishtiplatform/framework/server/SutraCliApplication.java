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
package com.ash.drishtiplatform.framework.server.cli;

import com.ash.drishtiplatform.framework.engine.EngineConfiguration;
import com.ash.drishtiplatform.framework.server.PackRegistryConfiguration;
import org.springframework.context.annotation.Import;

/**
 * The application of the {@code sutra} command line (compile, lint, test, shape, design, preview): the configuration classes those commands
 * need, listed here and nowhere else, and no component scan, no auto-configuration. The server ({@code DrishtiApplication}) scans its whole package tree
 * and starts about forty configurations (web, security, engine host, Flight, identity seeding, caches, clustering ...), which a command
 * that reads Sutras and packs does not use: that start-up was most of the command's twelve seconds.
 *
 * <p>This is an allow-list. A configuration is added only when a command needs a bean of it; {@code SutraCliApplicationGuardTest} refuses the web,
 * security, engine-host, Flight and identity ones. It is deliberately not a stereotype ({@code @Configuration}, {@code @Component}), so the
 * server's scan never picks it up. Modules and their packs' formats do not need a configuration of their own here: the environment
 * post-processors of {@code drishti-packs} (module snapshot, pack folders, formats files) run for any Spring application.
 */
@Import({EngineConfiguration.class,            // the engine; imports Common, Rachana (Sutras, formats, About), Inference and Graph configurations
        PackRegistryConfiguration.class})      // the enabled packs
public final class SutraCliApplication {

    private SutraCliApplication() {}
}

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
package com.ash.drishtiplatform.framework.server.console;

import com.ash.drishtiplatform.framework.server.edition.LensFiles;
import java.util.Map;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** The console's lens files: the one resolution's {@code lenses} folders ({@link ConsoleDistribution}). */
@Component
public class ConsoleLensFiles implements LensFiles {

    private final Environment env;

    public ConsoleLensFiles(Environment env) {
        this.env = env;
    }

    @Override
    public Map<String, String> files() {
        return ConsoleDistribution.resolvedLensFiles(env);
    }

    @Override
    public Map<String, Object> lens(String name) {
        return ConsoleDistribution.resolvedLens(env, name);
    }
}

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
package com.ash.drishtiplatform.framework.enginehost;

import com.ash.drishtiplatform.api.engine.host.PythonEngines;
import java.nio.file.Path;

/**
 * The engines one module that is on ships, as its manifest names them: engine JARs in its {@code engines/} folder, Python engines, or both.
 *
 * @param module  the module's id
 * @param engines its {@code engines/} folder
 * @param jars    whether the manifest names engine JARs ({@code engines.jars})
 * @param python  its Python engines ({@code engines.python}), or null for none
 */
public record ShippedEngines(String module, Path engines, boolean jars, PythonEngines.Source python) {

    public ShippedEngines {
        engines = engines.toAbsolutePath().normalize();
    }
}

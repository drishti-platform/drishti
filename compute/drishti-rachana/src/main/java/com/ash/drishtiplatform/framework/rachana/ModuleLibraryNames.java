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

package com.ash.drishtiplatform.framework.rachana;

import java.util.Collection;

/**
 * The library names the installed modules list ({@code module.yaml libraries:}), as the module host reads them: the union over every
 * INSTALLED module, switched on or off, so a switch never changes it and only an install or a removal does. Rachana reads it to decide which
 * of the libraries in its jars to resolve; it knows no module. Who may see a resolved library is decided elsewhere, per person.
 */
public interface ModuleLibraryNames {

    /** The names (no {@code @major}), now. */
    Collection<String> names();

    /** Runs {@code r} when the set of installed modules may have changed; the handle's {@code close()} removes it. */
    AutoCloseable onChange(Runnable r);
}

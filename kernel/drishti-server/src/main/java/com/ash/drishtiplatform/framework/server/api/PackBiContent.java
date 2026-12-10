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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.nio.file.Path;
import java.util.Map;

/**
 * The BI items a pack carries, as the pack deploy asks for them (a port: the bundle import and its impact checks belong to the {@code rupaka} module). On a
 * site without the module {@link #present()} is false and a pack's BI items are not loaded.
 */
public interface PackBiContent {

    /** True when the product is on and takes a pack's BI items. */
    default boolean present() {
        return true;
    }

    /** What loading the pack's BI content would do, as a dry run of the import. */
    Map<String, Object> preview(Principal p, Path packRoot, String pack, String version);

    /** Loads the pack's BI content through the bundle import; the answer counts the items. */
    Map<String, Object> load(Principal p, Path packRoot, String pack, String version, boolean force);
}

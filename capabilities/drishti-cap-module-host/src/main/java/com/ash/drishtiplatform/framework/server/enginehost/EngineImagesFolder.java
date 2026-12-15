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
package com.ash.drishtiplatform.framework.server.enginehost;

import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.server.disk.DiskBudget;
import java.nio.file.Path;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The engines' kept images in the disk budget: one folder for every engine, capped by {@code drishti.engine-lib.kept-max-gb} (0: half the
 * disk holding it), its size read from the engines' inventories (no walk), freed least recently used first across the engines, never an
 * image in use.
 */
@Component
public class EngineImagesFolder implements DiskBudget.Folder {

    private final ObjectProvider<EngineHost> host;

    public EngineImagesFolder(ObjectProvider<EngineHost> host) {
        this.host = host;
    }

    @Override
    public String name() {
        return "engines (kept images)";
    }

    @Override
    public Path path() {
        EngineHost h = host.getIfAvailable();
        return h == null ? Path.of(com.ash.drishtiplatform.api.pluginkit.DataDir.under("cache")).resolve("engine-images") : h.keptRoot();
    }

    @Override
    public long limitBytes() {
        EngineHost h = host.getIfAvailable();
        return h == null ? 0 : h.keptLimitBytes();
    }

    @Override
    public long usedBytes() {
        EngineHost h = host.getIfAvailable();
        return h == null ? 0 : h.keptBytes();
    }

    @Override
    public long free(long target) {
        EngineHost h = host.getIfAvailable();
        return h == null ? 0 : h.freeKept(target);
    }

    @Override
    public String oldest() {
        EngineHost h = host.getIfAvailable();
        return h == null ? "" : h.keptOldest();
    }
}

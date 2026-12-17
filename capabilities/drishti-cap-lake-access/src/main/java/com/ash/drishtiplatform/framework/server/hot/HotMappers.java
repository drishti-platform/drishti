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
package com.ash.drishtiplatform.framework.server.hot;

import com.ash.drishtiplatform.api.kernel.hot.HotMapper;
import com.ash.drishtiplatform.api.kernel.hot.HotMapping;
import com.ash.drishtiplatform.framework.common.support.FileMaps;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;

/** The production mapper: {@link FileMaps} (safe map and unmap), at most 2 GB per mapping. */
public final class HotMappers {
    private HotMappers() {
    }

    public static HotMapper files() {
        return file -> {
            try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
                FileMaps.Mapping m = FileMaps.map(ch, 0, ch.size());
                return new HotMapping(m.buffer(), m::release);
            }
        };
    }
}

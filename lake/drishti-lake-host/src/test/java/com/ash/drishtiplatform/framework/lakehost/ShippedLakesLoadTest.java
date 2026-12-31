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
package com.ash.drishtiplatform.framework.lakehost;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ash.drishtiplatform.lake.config.Lakes;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Every lake the jar ships is read in a home with no lake files of its own: one lake that cannot be read fails every connector that names any lake. */
@Tag("kernel")
class ShippedLakesLoadTest {

    @TempDir Path tmp;

    private static Lakes lakes(Map<String, String> settings, Path dir) {
        return Lakes.current(DrishtiLake.build(k -> Lakes.PROPERTY.equals(k) ? dir.toString() : settings.get(k), settings::keySet));
    }

    @Test
    void withNoSettingsAtAll() {
        Lakes l = lakes(Map.of(), tmp);
        assertTrue(l.all().keySet().containsAll(List.of("demo", "newslake", "capitalmarket")), l.all().keySet().toString());
    }

    @Test
    void underTheDataFolderTheHostNames() {
        Lakes l = lakes(Map.of("drishti.data.dir", tmp.resolve("d").toString()), tmp);
        for (String name : List.of("demo", "newslake", "capitalmarket")) {
            assertTrue(l.all().get(name).root().startsWith(tmp.resolve("d").toString()), name + " " + l.all().get(name).root());
        }
    }
}

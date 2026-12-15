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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.host.KeptImages;
import com.ash.drishtiplatform.framework.server.disk.DiskBudget;
import com.ash.drishtiplatform.framework.server.disk.DiskProperties;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/**
 * The disk guard of an image build's scratch rows (engine API 0.1.10): the host's {@code drishti.disk.*} guard decides, in words that name
 * its keys; without the disk budget the folder's free space does.
 */
@Tag("kernel")
class KeptRoomWiringTest {

    private static ObjectProvider<DiskBudget> provider(DiskBudget b) {
        StaticListableBeanFactory f = new StaticListableBeanFactory();
        if (b != null) {
            f.addBean("b", b);
        }
        return f.getBeanProvider(DiskBudget.class);
    }

    @Test
    void aDiskWhoseGuardWouldBePassedRefusesWithEng5003AndNamesTheGuardKeys(@TempDir Path dir) {
        DiskBudget tight = new DiskBudget(new DiskProperties(0.0, 1.0e9, null, null, null), dir);       // a guard of a billion GB: nothing fits
        KeptImages.Room room = EngineHostConfiguration.keptRoom(provider(tight));
        assertThatThrownBy(() -> room.check(dir, 200L << 20)).isInstanceOfSatisfying(EngineException.class, e -> {
            assertThat(e.code()).isEqualTo("ENG-5003");
            assertThat(e.kind()).isEqualTo(EngineException.Kind.LIMIT);
            assertThat(e.getMessage()).contains("the kept images' disk cannot hold this build").contains("drishti.disk.min-free-gb")
                    .contains("drishti.disk.min-free-percent").contains("Admin > Caches");
        });
    }

    @Test
    void aRoomyDiskPassesAndWithoutTheBudgetTheFolderSFreeSpaceDecides(@TempDir Path dir) throws Exception {
        DiskBudget roomy = new DiskBudget(new DiskProperties(0.0, 0.0, null, null, null), dir);
        EngineHostConfiguration.keptRoom(provider(roomy)).check(dir, 200L << 20);
        EngineHostConfiguration.keptRoom(provider(null)).check(dir, 1L << 20);                  // KeptImages.Room.FREE_SPACE: a megabyte fits any test disk
    }
}

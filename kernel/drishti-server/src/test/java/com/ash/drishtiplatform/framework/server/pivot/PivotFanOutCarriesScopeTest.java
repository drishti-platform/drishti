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
package com.ash.drishtiplatform.framework.server.pivot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.ash.drishtiplatform.api.hot.HotScope;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** i12 H8-4: the pivot cluster route's fan-out runs on a virtual-thread pool; each task carries the request's hot reader scope onto its worker. */
@Tag("kernel")
class PivotFanOutCarriesScopeTest {

    @Test
    void aFanOutTaskRunsInTheRequestsScopeAndOutsideOneWithoutIt() throws Exception {
        ExecutorService pool = PivotScaleConfiguration.carrying(Executors.newVirtualThreadPerTaskExecutor());
        try {
            try (HotScope scope = HotScope.open("request")) {
                assertEquals("request", pool.submit(HotScope::currentName).get());
            }
            assertFalse(pool.submit(HotScope::active).get(), "a task of no request has no scope");
        } finally {
            pool.shutdownNow();
        }
    }
}

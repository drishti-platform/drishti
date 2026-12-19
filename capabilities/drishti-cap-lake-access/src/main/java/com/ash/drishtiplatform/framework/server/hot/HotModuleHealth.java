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

import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotHealth;
import com.ash.drishtiplatform.api.kernel.hot.HotMemory;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The hot memory's health as one module sees it (i12 H12): the node-wide reasons and those of the module's own targets; none for a module without a target. */
public final class HotModuleHealth {

    private HotModuleHealth() {
    }

    /** DEGRADED with the reasons when the hot memory is not UP for this module; {@code null} when it is well or the module has no target. */
    public static Health of(HotMemory hot, String module, Instant at) {
        HotHealth h = hot.health();
        if (h.level() == HotHealth.Level.UP) {
            return null;
        }
        Set<String> mine = new HashSet<>();
        Set<String> others = new HashSet<>();
        for (HotStatus.Target t : hot.status(new HotFilter(Optional.empty(), Optional.empty(), Optional.empty())).targets()) {
            (t.module().equals(module) ? mine : others).add(t.target());
        }
        if (mine.isEmpty()) {
            return null;
        }
        List<String> reasons = new ArrayList<>();
        for (String r : hot.problems()) {                     // what is wrong, not the notes
            boolean foreign = others.stream().anyMatch(t -> !mine.contains(t) && (r.startsWith(t + ":") || r.startsWith(t + " ")));
            if (!foreign) {
                reasons.add(r);
            }
        }
        return reasons.isEmpty() ? null : Health.degraded(at, reasons);
    }
}

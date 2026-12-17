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

import com.ash.drishtiplatform.api.kernel.hot.Tier;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The window roll (i12 hybrid memory design H5): over the dates a target's tables HOLD (business dates with data, so weekends and holidays
 * never waste a slot), newest first, the newest K are RESIDENT, the next N-K MAPPED, the rest COLD. A pin adds its date to the tier it
 * names (never below the roll's tier) and is outside the roll: the roll never demotes it.
 */
final class HotWindow {
    private HotWindow() {
    }

    /** The wanted tier of every date that is hot (RESIDENT or MAPPED); a date absent from the result is COLD. */
    static Map<LocalDate, Tier> plan(List<LocalDate> held, int residentDates, int windowDates, Map<LocalDate, Tier> pins) {
        Map<LocalDate, Tier> out = new TreeMap<>(Comparator.reverseOrder());
        List<LocalDate> newest = held.stream().distinct().sorted(Comparator.reverseOrder()).toList();
        for (int i = 0; i < newest.size() && i < windowDates; i++) {
            out.put(newest.get(i), i < residentDates ? Tier.RESIDENT : Tier.MAPPED);
        }
        pins.forEach((d, t) -> out.merge(d, t, (a, b) -> a == Tier.RESIDENT || b == Tier.RESIDENT ? Tier.RESIDENT : Tier.MAPPED));
        return out;
    }
}

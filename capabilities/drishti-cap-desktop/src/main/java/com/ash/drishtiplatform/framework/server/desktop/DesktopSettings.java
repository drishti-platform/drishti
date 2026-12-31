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
package com.ash.drishtiplatform.framework.server.desktop;

import java.util.List;
import java.util.Set;

/**
 * The eight settings of desktop data ({@code drishti.desktop.analytics.*}, application.yaml; CONFIGURATION.md): the switch (lock 1, off by
 * default), the steward's list of kinds (lock 2, empty by default) and the caps.
 *
 * @param enabled         lock 1
 * @param kinds           lock 2: the stored kinds allowed on the desktop
 * @param maxRows         most rows a grant holds
 * @param maxGrantMb      most Arrow body megabytes a grant holds
 * @param maxPageMb       told to the page (64 to 2048)
 * @param grantsPerMinute grants a person may take a minute on this node
 * @param maxInFlight     grants built or sent at once on this node
 * @param idleMinutes     told to the page
 */
public record DesktopSettings(boolean enabled, Set<String> kinds, long maxRows, long maxGrantMb, long maxPageMb, int grantsPerMinute,
        int maxInFlight, int idleMinutes) {

    public DesktopSettings {
        kinds = kinds == null ? Set.of() : Set.copyOf(kinds.stream().map(String::strip).filter(s -> !s.isEmpty()).toList());
        maxRows = Math.max(1, maxRows);
        maxGrantMb = Math.max(1, maxGrantMb);
        maxPageMb = Math.max(64, Math.min(2048, maxPageMb));
        grantsPerMinute = Math.max(1, grantsPerMinute);
        maxInFlight = Math.max(1, maxInFlight);
        idleMinutes = Math.max(1, idleMinutes);
    }

    /** The defaults: off, nothing listed, 1 000 000 rows, 256 MB a grant, 512 MB a page, 6 a minute, 2 in flight, 15 idle minutes. */
    public static DesktopSettings defaults() {
        return new DesktopSettings(false, Set.of(), 1_000_000, 256, 512, 6, 2, 15);
    }

    /** The settings with the switch and the list given (tests, the owner stack). */
    public DesktopSettings with(boolean on, List<String> allowed) {
        return new DesktopSettings(on, Set.copyOf(allowed), maxRows, maxGrantMb, maxPageMb, grantsPerMinute, maxInFlight, idleMinutes);
    }

    /** Most Arrow body bytes of a grant. */
    public long maxGrantBytes() {
        return maxGrantMb * 1024L * 1024L;
    }
}

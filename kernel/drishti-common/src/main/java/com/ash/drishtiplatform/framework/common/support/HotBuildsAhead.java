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
package com.ash.drishtiplatform.framework.common.support;

import java.time.LocalDate;

/**
 * A builder of a module's files that builds only some dates of its window ahead on this node (on a cluster, the one member a date falls to): the
 * hot memory's roll builds the others only when somebody asks for them here. The window itself, its tiers and its clean-up are the same on every node.
 */
public interface HotBuildsAhead {

    /** True when this node builds the date ahead (before anybody asks); false leaves it to a request or another member. */
    boolean buildsAhead(LocalDate date);

    /**
     * The node's warm-up has started: alone at once, on a Drishti*net member once its members have settled ({@code HotClusterGate}); a builder
     * declared after that hears it when it is declared. From then {@link #buildsAhead} answers for the members that are, so work a module does
     * once per cluster at start (the official capture of the newest date) waits for this and runs only where the date is built ahead. Each builder
     * hears it once; the default does nothing.
     */
    default void settled() {
    }
}

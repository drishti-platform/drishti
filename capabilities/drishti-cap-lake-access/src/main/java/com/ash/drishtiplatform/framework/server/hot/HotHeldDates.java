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

import java.util.List;
import java.time.LocalDate;
import com.ash.drishtiplatform.api.kernel.hot.HotSpec;

/** The business dates a target tables hold, newest or any order (from LakeTables, the one version watcher). */
@FunctionalInterface
public interface HotHeldDates {
    List<LocalDate> held(HotSpec spec);
}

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

import com.ash.drishtiplatform.api.kernel.hot.HotStamp;
import java.time.LocalDate;
import java.util.List;

/** The {@code hot.refreshed} event: one (target, date) was rebuilt because its inputs changed. The live layer coalesces and pushes it under the live-redraw rule. */
public record HotRefreshed(String module, String target, LocalDate date, HotStamp stamp, List<String> changedTables) {
}

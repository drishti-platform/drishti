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
package com.ash.drishtiplatform.framework.server.reports;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;

/** A saved search run as a person and written out, for a scheduled report; given by the search API. */
public interface SearchExport {

    /** The search as CSV: a header row, then one row per entity. */
    String csv(String q, AsOf asOf, Principal person);

    /** The search as JSON Lines: one entity a line. */
    String jsonl(String q, AsOf asOf, Principal person);
}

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
package com.ash.drishtiplatform.framework.server.live.api;

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.util.Map;

/**
 * Level of detail for a chart over a live table, the port {@code live-tables} owns: a chart of millions of rows asks the server for what
 * it can draw (at most four points per pixel column for {@code m4}, one count per bin for {@code bins}) instead of the rows. A table's
 * data lives behind other modules (the pivot engine, the lake), so they answer through this port: the host asks each form in order for
 * the first that {@link #can(String) can} answer the table. Entitlements, row rules and masks apply to the rows read before any
 * binning, as on the JSON path; the same request has the same answer whichever module gives it.
 */
public interface DetailForm {

    /** {@code m4} or {@code bins}. */
    String form();

    /** Whether this module holds the table and can answer a request on it. */
    boolean can(String table);

    /** The answer ({@link Detail}): refused in words ({@code DrishtiException}) when the request cannot be answered for this person. */
    Map<String, Object> answer(String table, Map<String, Object> request, Principal person);
}

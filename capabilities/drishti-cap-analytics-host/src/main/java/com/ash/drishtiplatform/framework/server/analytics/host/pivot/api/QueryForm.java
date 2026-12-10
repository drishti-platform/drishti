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
package com.ash.drishtiplatform.framework.server.analytics.host.pivot.api;

import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import java.util.Map;

/**
 * One kind of request the pivot engine answers beyond a view's own query: one request kind, one class, found by its {@link #form() name}
 * ({@link com.ash.drishtiplatform.framework.server.analytics.host.pivot.QueryForms}). The first is {@code blocks}: the grid's server-side block request (Elements'
 * {@code ServerRef}). A form never reads data around the engine: entitlements, row rules and masks apply before any grouping, sorting or
 * paging, as on every pivot answer.
 */
public interface QueryForm {

    /** The request kind's name (lower case, no spaces): the word the host finds this class by. */
    String form();

    /** The answer to a request as the viewer; refused in words ({@code DrishtiException}) when the request cannot be answered. */
    Map<String, Object> answer(Viewer viewer, Map<String, Object> request);
}

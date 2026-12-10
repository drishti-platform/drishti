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
package com.ash.drishtiplatform.framework.server.analytics.host.pivot;

import com.ash.drishtiplatform.api.analytics.preview.PivotView;
import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.Map;

/**
 * What the pivot's explainer and function approvals ask of the pivot door (W5.3 step 9 port): the viewer of a person, and the view a request body
 * names. The pivot controller (a web class in drishti-server) implements it.
 */
public interface PivotSessions {

    /** The pivot viewer of a person: the provider's entitlements, row rules and masks apply to it. */
    Viewer on(Principal p);

    /** The view of a body: {@code {"view": {...}}}, {@code {"view": "owner/name"}} (a saved view), or the view itself. */
    PivotView view(Principal p, Map<String, Object> body);
}

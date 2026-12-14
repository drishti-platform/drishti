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
package com.ash.drishtiplatform.framework.server.pivot;

import com.ash.drishtiplatform.framework.server.data.ChartMarks;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotInline;
import com.ash.drishtiplatform.engines.analytics.core.PivotCore;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** The {@code bins} level of detail over a pivot source ({@link PivotDetailForm}). */
@Component("pivotBinsForm")
@Order(20)
public class BinsForm extends PivotDetailForm {

    public BinsForm(PivotCore core, PivotInline door, Entitlements entitlements, ChartMarks marks, @Value("${drishti.live.detail.max-rows:5000000}") long maxRows) {
        super(core, door, entitlements, marks, "bins", maxRows);
    }
}

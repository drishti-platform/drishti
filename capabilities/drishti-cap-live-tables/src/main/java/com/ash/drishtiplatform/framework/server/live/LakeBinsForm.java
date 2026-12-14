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
package com.ash.drishtiplatform.framework.server.live;

import com.ash.drishtiplatform.framework.server.data.ChartMarks;
import com.ash.drishtiplatform.framework.server.data.DataViewController;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** The {@code bins} level of detail over a lake table ({@link LakeDetailForm}). */
@Component("lakeBinsForm")
@Order(10)
public class LakeBinsForm extends LakeDetailForm {

    public LakeBinsForm(DataViewController data, ChartMarks marks, @Value("${drishti.live.detail.max-rows:5000000}") long maxRows) {
        super(data, marks, "bins", maxRows);
    }
}

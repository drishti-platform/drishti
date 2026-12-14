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
package com.ash.drishtiplatform.framework.server.analytics.host.query;

import com.ash.drishtiplatform.engines.analytics.formula.FormulaFunction;
import com.ash.drishtiplatform.engines.analytics.formula.FormulaLowering;
import com.ash.drishtiplatform.framework.server.model.mq.FormulaProbe;
import java.util.List;

/** The model layer's port to the formula engine (engine-analytics): scalar names and the plain-sum test, as {@code BiMeasures} asked of it before the split. */
public final class EngineFormulaProbe implements FormulaProbe {

    @Override
    public boolean scalar(String name) {
        return FormulaLowering.SCALARS.containsKey(name);
    }

    @Override
    public boolean plainSum(String measure, String formula, List<String> fields) {
        try {
            return FormulaFunction.of(measure, formula, fields).plainSum();
        } catch (FormulaLowering.FormulaException e) {
            throw new Refused(e.getMessage());
        }
    }
}

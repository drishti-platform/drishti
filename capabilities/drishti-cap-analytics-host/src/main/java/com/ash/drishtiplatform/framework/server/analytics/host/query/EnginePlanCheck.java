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

import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.Dialect;
import com.ash.drishtiplatform.framework.server.model.dataset.ReaderScope;
import com.ash.drishtiplatform.framework.server.model.mq.QueryPlanCheck;

/** The model checker's port to the SQL compiler: plans the request as the reader, so what a query would refuse is said while the model or measure is written. */
public final class EnginePlanCheck implements QueryPlanCheck {

    @Override
    public void plan(Dataset ds, ModelQuery q, ReaderScope reader) {
        new SqlCompiler(ds, Dialect.DUCKDB).plan(q, reader);
    }
}

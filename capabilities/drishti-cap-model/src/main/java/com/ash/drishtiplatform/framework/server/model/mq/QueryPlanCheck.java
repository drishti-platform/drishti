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
package com.ash.drishtiplatform.framework.server.model.mq;

import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.ReaderScope;
import java.util.ServiceLoader;

/**
 * The port through which the model checker asks the query engine whether it would plan a request (a measure that aggregates two facts with no path between
 * them is refused, {@code DRS-9156}, while the measure is written and while a query is checked, not when it is run). The engine implements it and names
 * itself in {@code META-INF/services/com.ash.drishtiplatform.framework.server.model.mq.QueryPlanCheck}; without one the check is skipped.
 */
public interface QueryPlanCheck {

    /** Plans the request over the dataset as the reader; a request the engine refuses throws {@code DrishtiException} ({@code QUERY_INVALID}). */
    void plan(Dataset ds, ModelQuery q, ReaderScope reader);

    /** The engine's check, or null when none is on the class path (looked up once). */
    static QueryPlanCheck engine() {
        return Holder.ENGINE;
    }

    /** Holds the provider found on first use. */
    final class Holder {
        private static final QueryPlanCheck ENGINE = ServiceLoader.load(QueryPlanCheck.class).findFirst().orElse(null);

        private Holder() {
        }
    }
}

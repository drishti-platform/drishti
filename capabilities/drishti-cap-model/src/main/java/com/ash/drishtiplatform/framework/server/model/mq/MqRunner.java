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

import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;

/** Runs one engine request against a dataset as the bound reader (the model's dataset, or it with local and guard measures). */
public interface MqRunner {
    QueryResult run(Dataset ds, com.ash.drishtiplatform.api.analytics.ModelQuery q, boolean explain);

    /** What the request would read, from metadata only (BI runs' planner); empty when this runner cannot say (staged or compatibility models). Opaque to the model layer: the engine's footprint, read by the analytics side. */
    default java.util.Optional<Object> footprint(Dataset ds, com.ash.drishtiplatform.api.analytics.ModelQuery q) {
        return java.util.Optional.empty();
    }

    /**
     * The reader was given an answer to {@code q} that read {@code tables} (computed now or served from a cache): what the view audit of a contract's
     * {@code audit: every-view} writes its one line from. Called once per question, whatever number of requests it took.
     */
    default void viewed(Dataset ds, com.ash.drishtiplatform.api.analytics.ModelQuery q, java.util.List<String> tables, int rows) {
    }
}

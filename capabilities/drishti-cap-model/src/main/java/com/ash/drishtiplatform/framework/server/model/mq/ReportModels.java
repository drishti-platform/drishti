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

/**
 * What the model layer needs to know of a report (a port: the report grammar and its parser belong to BI). A report names the model, or the dataset, it
 * reads; its {@link Envelope} is what a reader without read on the model may ask through it.
 */
public interface ReportModels {

    /** A parsed report. */
    interface Ref {
        /** The model the report names ({@code model:}); null when it reads a dataset. */
        String model();

        /** The dataset the report names ({@code dataset:}); null when it names a model. */
        String dataset();

        /** The report's envelope on a model ({@code view} is null for a report that names none). */
        Envelope envelope(String consumerId, ModelView view);
    }

    /** The report in {@code body}; null when the text has errors. */
    Ref parse(String body);

    /** True for a board (a 2.3 board, or a report whose board pages show other reports). */
    boolean isBoard(String kind, String body);
}

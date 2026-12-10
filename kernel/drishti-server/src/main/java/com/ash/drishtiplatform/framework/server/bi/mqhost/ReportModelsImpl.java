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
package com.ash.drishtiplatform.framework.server.bi.mqhost;

import com.ash.drishtiplatform.framework.server.bi.mq.Envelope;
import com.ash.drishtiplatform.framework.server.bi.mq.ModelView;
import com.ash.drishtiplatform.framework.server.bi.mq.ReportModels;
import com.ash.drishtiplatform.framework.server.bi.board.ReportBoards;
import com.ash.drishtiplatform.framework.server.bi.report.Report;
import com.ash.drishtiplatform.framework.server.bi.report.ReportParser;

/** The report grammar's side of the model layer: what a report names, and its envelope on a model. */
public final class ReportModelsImpl implements ReportModels {

    @Override
    public Ref parse(String body) {
        Report r = ReportParser.parse(body).report();
        if (r == null) {
            return null;
        }
        return new Ref() {
            @Override
            public String model() {
                return r.model();
            }

            @Override
            public String dataset() {
                return r.dataset();
            }

            @Override
            public Envelope envelope(String consumerId, ModelView view) {
                return ReportEnvelopes.of(consumerId, r, view);
            }
        };
    }

    @Override
    public boolean isBoard(String kind, String body) {
        return ReportBoards.isBoard(kind, body);
    }
}

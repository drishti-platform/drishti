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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.data.ChartMarks;
import com.ash.drishtiplatform.framework.server.data.DataViewController;
import com.ash.drishtiplatform.framework.server.live.api.Detail;
import com.ash.drishtiplatform.framework.server.live.api.DetailForm;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;

/**
 * A chart's level of detail over a lake table (it lives in live-tables, which reads lake-access: the port is live-tables', so the lake cannot name it): the rows are the Data view's own read of the stored kind (the same checks and masks as a
 * download, a masked column refused in words), streamed once or twice and reduced by {@link Detail}, so the server holds one bucket per
 * pixel column and never the table. Answers for the tables of the loaded packs; storage parity (Delta, Iceberg, files) is the
 * connector's, as for a download.
 */
public abstract class LakeDetailForm implements DetailForm {

    private final DataViewController data;
    private final ChartMarks marks;
    private final String form;
    private final long maxRows;

    protected LakeDetailForm(DataViewController data, ChartMarks marks, String form, long maxRows) {
        this.data = data;
        this.marks = marks;
        this.form = form;
        this.maxRows = maxRows;
    }

    @Override
    public String form() {
        return form;
    }

    @Override
    public boolean can(String table) {
        return data.holds(table);
    }

    @Override
    public Map<String, Object> answer(String table, Map<String, Object> request, Principal person) {
        Detail.Request r = Detail.Request.of(form, request, maxRows);
        try {
            return Detail.answer(table, r, (columns, sink) -> data.detailRead(person, table, r.date(), columns, sink), marks);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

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
package com.ash.drishtiplatform.framework.server.quality;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.framework.server.data.DataSelection;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * The quality engine's reader on the server: the Data view's own one pass over a day ({@link DataViewService#walk}), as the server, with
 * no row rule or mask (counts are facts about the load; what a person is shown is cut later), only the columns asked: a column read of
 * the mapped table where the source keeps columns, else its documents streamed.
 */
public final class LakeRowReader implements RowReader {

    private final DataViewService data;

    public LakeRowReader(DataViewService data) {
        this.data = data;
    }

    @Override
    public Read read(String kind, LocalDate date, List<String> columns, long deadline, Sink sink) throws IOException {
        DataViewService.Dataset ds;
        try {
            ds = data.dataset(kind);
        } catch (DrishtiException e) {
            return new Read(0, false, false);                    // the kind is not stored here
        }
        DataViewService.Walk w = data.walk(ds, date, DataSelection.parse(List.of(), List.of()), columns, null, false, deadline, sink::row);
        return new Read(w.seen(), w.stopped(), w.seen() > 0);
    }

    @Override
    public Set<String> columns(String kind) {
        Set<String> c = data.sourceColumns(kind);
        return c.isEmpty() ? null : c;
    }

    @Override
    public String key(String kind) {
        try {
            return data.dataset(kind).key();
        } catch (DrishtiException e) {
            return null;
        }
    }
}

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

import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotInline;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.engines.analytics.core.PivotCore;
import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.api.analytics.preview.PivotView;
import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.data.ChartMarks;
import com.ash.drishtiplatform.framework.server.live.api.Detail;
import com.ash.drishtiplatform.framework.server.live.api.DetailForm;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A chart's level of detail over a pivot source (a table the engine pivots, a cube): the rows are the engine's own drill of the whole
 * source in pages, as the person (entitlements, row rules and masks are the provider's, before anything is binned); {@link Detail}
 * reduces them one pixel column at a time. A column the person may not see is refused in words (403), never silently empty.
 */
public abstract class PivotDetailForm implements DetailForm {

    private static final int PAGE = 10_000;

    private final PivotCore core;
    private final PivotInline door;
    private final Entitlements entitlements;
    private final ChartMarks marks;
    private final String form;
    private final long maxRows;

    protected PivotDetailForm(PivotCore core, PivotInline door, Entitlements entitlements, ChartMarks marks, String form, long maxRows) {
        this.marks = marks;
        this.core = core;
        this.door = door;
        this.entitlements = entitlements;
        this.form = form;
        this.maxRows = maxRows;
    }

    @Override
    public String form() {
        return form;
    }

    @Override
    public boolean can(String table) {
        try {
            core.provider(table);
            return true;
        } catch (DrishtiException e) {
            return false;
        }
    }

    @Override
    public Map<String, Object> answer(String table, Map<String, Object> request, Principal person) {
        Detail.Request r = Detail.Request.of(form, request, maxRows);
        Viewer v = door.on(person);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("source", table);
        view.put("date", r.date());
        view.put("values", List.of(Map.of("measure", "count()", "as", "n")));
        PivotView pv = PivotView.parse(view);
        try {
            return Detail.answer(table, r, (columns, sink) -> {
                int[] at = null;
                for (int offset = 0;; offset += PAGE) {
                    PivotProvider.Rows page = core.drill(v, pv, new LinkedHashMap<>(), offset, PAGE);
                    if (at == null) {
                        at = new int[columns.size()];
                        for (int i = 0; i < at.length; i++) {
                            at[i] = page.columns().indexOf(columns.get(i));
                            if (at[i] < 0) {
                                throw entitlements.masked(person, columns.get(i))
                                        ? new DrishtiException(ErrorCode.PIVOT_MASKED, columns.get(i) + " is masked for you: a chart cannot draw it")
                                        : new DrishtiException(ErrorCode.PIVOT_BAD_VIEW, columns.get(i) + " is not a column of " + table
                                                + " (its columns: " + page.columns() + ")");
                            }
                        }
                    }
                    for (List<Object> row : page.rows()) {
                        Object[] out = new Object[at.length];
                        for (int i = 0; i < at.length; i++) {
                            out[i] = at[i] < row.size() ? row.get(at[i]) : null;
                        }
                        sink.accept(out);
                    }
                    if (page.rows().size() < PAGE || offset + PAGE >= page.total()) {
                        return;
                    }
                }
            }, marks);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

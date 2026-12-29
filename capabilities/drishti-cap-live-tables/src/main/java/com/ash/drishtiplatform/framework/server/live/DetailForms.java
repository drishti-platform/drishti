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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.data.ChartMarks;
import com.ash.drishtiplatform.framework.server.live.api.DetailForm;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** The level-of-detail forms by name and table: every {@link DetailForm} bean, asked in order (the lake's before the pivot engine's). */
@Component
public class DetailForms {

    private final List<DetailForm> forms;

    private final com.ash.drishtiplatform.framework.engine.source.SourceRegistry registry;

    private final ChartMarks chartMarks;

    public DetailForms(List<DetailForm> forms, com.ash.drishtiplatform.framework.engine.source.SourceRegistry registry, ChartMarks chartMarks) {
        this.forms = List.copyOf(forms);
        this.registry = registry;
        this.chartMarks = chartMarks;
    }

    /** The answer of the first module that holds the table; refused in words when the form is unknown or no module holds the table. */
    public Map<String, Object> answer(String table, Map<String, Object> request, Principal person) {
        String form = request.get("form") == null ? "" : String.valueOf(request.get("form")).strip().toLowerCase(java.util.Locale.ROOT);
        if (forms.stream().noneMatch(f -> f.form().equals(form))) {
            throw new DrishtiException(ErrorCode.PIVOT_BAD_VIEW, "form is m4 or bins, not '" + form + "'");
        }
        for (DetailForm f : forms) {
            if (f.form().equals(form) && f.can(table)) {
                Map<String, Object> out = f.answer(table, request, person);
                // a live source behind its stale-after: the marks say since when (the connector's own rule)
                if (out.get("marks") instanceof Map<?, ?>) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> marks = (Map<String, Object>) out.get("marks");
                    chartMarks.stampStale(marks, registry.staleSince(table).orElse(null));
                    com.ash.drishtiplatform.framework.server.data.QualityStamp.stamp(marks, table);   // held or checks failed: the pills
                }
                return out;
            }
        }
        throw new DrishtiException(ErrorCode.PIVOT_NOT_FOUND, "no table '" + table + "' to draw here (GET /api/v1/rdp/tables lists the tables)");
    }
}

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
import com.ash.drishtiplatform.framework.server.bi.report.Report;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The {@link Envelope} of a report: what its visuals, slicers, drills, filters, bookmarks and links can ask (the report grammar is BI's, the envelope is the model layer's). */
public final class ReportEnvelopes {

    private ReportEnvelopes() {
    }

    /** The envelope of a report on a model (hierarchies are expanded to their levels, so a drill stays inside). */
    public static Envelope of(String consumer, Report r, ModelView v) {
        Set<String> fields = new LinkedHashSet<>();
        Set<String> measures = new LinkedHashSet<>();
        Set<String> filters = new LinkedHashSet<>();
        Map<String, List<String>> hierarchies = v == null ? Map.of() : v.def().hierarchies();
        r.filters().forEach(f -> filters.add(Envelope.base(f.field())));
        r.links().forEach(l -> l.fields().forEach(x -> filters.add(Envelope.base(x))));
        r.bookmarks().forEach(b -> b.filters().forEach(f -> filters.add(Envelope.base(f.field()))));
        for (Report.Page p : r.pages()) {
            p.filters().forEach(f -> filters.add(Envelope.base(f.field())));
            if (p.drillThrough() != null) {
                p.drillThrough().fields().forEach(x -> filters.add(Envelope.base(x)));
            }
            for (Report.Visual vis : p.visuals()) {
                vis.wells().values().forEach(items -> items.forEach(x -> (Envelope.isField(x, v) ? fields : measures).add(Envelope.isField(x, v) ? Envelope.base(x) : x)));
                vis.filters().forEach(f -> {
                    filters.add(Envelope.base(f.field()));
                    if (f.by() != null) {
                        measures.add(f.by());
                    }
                });
                if (vis.sort() != null && vis.sort().by() != null) {
                    (Envelope.isField(vis.sort().by(), v) ? fields : measures).add(Envelope.isField(vis.sort().by(), v) ? Envelope.base(vis.sort().by()) : vis.sort().by());
                }
                if (vis.hierarchy() != null) {
                    hierarchies.getOrDefault(vis.hierarchy(), List.of()).forEach(x -> fields.add(Envelope.base(x)));
                }
                if (vis.drillThrough() != null && vis.drillThrough().field() != null) {
                    filters.add(Envelope.base(vis.drillThrough().field()));
                }
            }
        }
        for (List<String> levels : hierarchies.values()) {                       // a hierarchy any visual shows: every level is reachable by drilling
            if (levels.stream().anyMatch(x -> fields.contains(Envelope.base(x)))) {
                levels.forEach(x -> fields.add(Envelope.base(x)));
            }
        }
        filters.addAll(fields);                                                  // selecting a mark (cross-filter, drill) filters on the visual's fields
        return new Envelope(consumer, fields, measures, filters);
    }
}

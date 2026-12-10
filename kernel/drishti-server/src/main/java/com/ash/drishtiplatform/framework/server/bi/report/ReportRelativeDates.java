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
package com.ash.drishtiplatform.framework.server.bi.report;

import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import com.ash.drishtiplatform.framework.server.bi.mq.RelativeDates;
import java.time.LocalDate;

/** The report side of the relative dates: works out a report's relative-date slicers (the date arithmetic is {@link RelativeDates}, in the model capability). */
public final class ReportRelativeDates {

    private ReportRelativeDates() {
    }

    /**
     * Works out the relative-date slicers of a report (bi/REPORTS.md › Reports: the YAML, the visuals and how they behave, section 4.6): a slicer's choice {@code {relative: "last-30-days"}}, or its {@code default}
     * when the person made none, becomes {@code {from, to, day: true}} from the report's as-of date (the end of its dates, else the current business date) and
     * the business-day calendar. Done on the server, so a screen, an export and a subscription mean the same dates.
     */
    public static ReportState apply(Report report, ReportState state, java.util.function.Supplier<LocalDate> current, BusinessCalendar calendar) {
        java.util.Map<String, com.fasterxml.jackson.databind.JsonNode> slicers = null;
        LocalDate asOf = null;
        for (Report.Page page : report.pages()) {
            for (Report.Visual v : page.visuals()) {
                if (!"slicer".equals(v.type()) || !"relative-date".equals(v.format().get("mode"))) {
                    continue;
                }
                if (slicers == null) {
                    slicers = new java.util.LinkedHashMap<>(state.slicers());
                }
                com.fasterxml.jackson.databind.JsonNode chosen = slicers.get(v.id());
                if (chosen != null && chosen.isObject() && !chosen.has("relative")) {
                    continue;                                                       // already dates
                }
                String name = chosen == null || chosen.isNull() ? (v.format().get("default") == null ? "all" : String.valueOf(v.format().get("default")))
                        : chosen.isTextual() ? chosen.asText() : chosen.path("relative").asText("");
                if (!RelativeDates.valid(name)) {
                    throw new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.REPORT_STATE,
                            "'" + name + "' is not a relative date for the slicer '" + v.id() + "'");
                }
                if (asOf == null) {
                    String end = state.to() != null ? state.to() : state.from() != null ? state.from() : report.dates() != null && report.dates().to() != null ? report.dates().to()
                            : report.dates() != null && report.dates().from() != null ? report.dates().from() : null;
                    try {
                        asOf = end == null ? current.get() : LocalDate.parse(end);
                    } catch (java.time.format.DateTimeParseException e) {
                        asOf = current.get();
                    }
                }
                RelativeDates.Window w = RelativeDates.resolve(name, asOf, calendar);
                if (w == null) {
                    slicers.remove(v.id());
                } else {
                    slicers.put(v.id(), new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode().put("from", w.from().toString()).put("to", w.to().toString()).put("day", true));
                }
            }
        }
        return slicers == null ? state : state.withSlicers(slicers);
    }

}

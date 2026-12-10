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
package com.ash.drishtiplatform.framework.server.dist;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * What exports and subscriptions ask of the BI product for a report as a target (a port: the report grammar, its visuals and the page-exact statements
 * belong to the {@code rupaka} module). A view is exported by the platform; a report goes through this. On a site without the module a report target is
 * refused in words.
 */
public interface ReportExports {

    /** No product: a report cannot be exported. */
    ReportExports NONE = new ReportExports() {
        @Override
        public void check(Principal who, String reportId) {
            throw off();
        }

        @Override
        public ExportDoc build(Principal who, String reportId, String page, String visual, JsonNode state, String date) {
            throw off();
        }

        @Override
        public ContentExporter.Output statement(Principal who, ContentExporter.Target t, ContentExporter.Format f, long maxBytes) {
            return null;
        }

        private DrishtiException off() {
            return new DrishtiException(ErrorCode.EXPORT_FAILED, "a report can be exported only where the rupaka module is on; it is off on this site");
        }
    };

    /** Throws when {@code who} cannot use the report at all; nothing is rendered. */
    void check(Principal who, String reportId);

    /** The report, one page or one visual of it, as an export document made for {@code who}. */
    ExportDoc build(Principal who, String reportId, String page, String visual, JsonNode state, String date);

    /** A statement page as page-exact PDF or Excel for one reader; null when the target is not a statement (or the format is not one a statement takes). */
    ContentExporter.Output statement(Principal who, ContentExporter.Target t, ContentExporter.Format f, long maxBytes);
}

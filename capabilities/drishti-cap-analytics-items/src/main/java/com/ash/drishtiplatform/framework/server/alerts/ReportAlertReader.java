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
package com.ash.drishtiplatform.framework.server.alerts;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.alerts.AlertLogic.Reading;
import java.time.LocalDate;

/**
 * What the alert service asks of the BI product for the sources that are the product's own (a port: reports, their visuals, board tiles and Python
 * measures belong to the {@code rupaka} module): a visual of a report and the level of a board tile. A dataset, a model query and a field of a Sutra
 * entity are the platform's and are read here. On a site without the module an alert on a visual or a tile reads as an error that says so.
 */
public interface ReportAlertReader {

    /** Reads the number of a report's visual as {@code who} (a Python visual goes to the product's Python runtime). */
    Reading visual(AlertSpec.Source s, Principal who, LocalDate date);

    /** Reads the level of a board tile as {@code who}. */
    Reading tile(AlertSpec.Source s, Principal who, LocalDate date);

    /** Reads a dataset's Python measure; null when the measure is not a Python one (the platform then reads it). */
    Reading pythonMeasure(AlertSpec.Source s, Principal who, LocalDate date);

    /** Throws when {@code who} cannot watch the visual (the report has no such visual, or they cannot open it). */
    void checkVisual(AlertSpec.Source s, Principal who);

    /** A number that grows each time the visual (or the tile when {@code tile}) changes, or {@code -1} when nothing is live behind it. */
    long generation(AlertSpec spec, Principal who, boolean tile);
}

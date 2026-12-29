/*
 * Drishti Elements
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY.
 *
 * This file is the proprietary property of Ashutosh Sinha.
 * Copying, use, modification or distribution of this file, via any medium,
 * is not permitted except with the express prior written permission of the
 * copyright holder.
 *
 * See the LICENSE file in the root of this repository.
 */
/* drishti-chart-report: the charts of a report page, drawn from the server's answers (drawReport, reportMap, the sparkline under a card's figure,
   an option the server gave, the option of "Chart any table"), and the one-engine-instance chart they share. Loaded on demand: a page that
   draws report visuals loads it beside drishti-chart-core; load('drishti-chart-report') still does. */
export * from './drishti_chart-report.js';
export { PANEL_REPORT_TYPES, viaReport, panelVisual, panelOption, drawPanel } from './drishti_chart-report-panel.js';
export { nearBar } from './drishti_chart-report-hit.js';

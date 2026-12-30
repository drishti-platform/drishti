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
/* drishti-views-kinds: the standard kinds of contract 1, each registered with drishti-views-core's registry (defineKind) as it loads: the tables (table, ladder,
   pivot), the tabs, the page kinds (group, prose, image, alert, host), the charts (the engine's kinds, bullet, hbar, gauge) and the kinds that read a dataset or a
   flow (grid, tree, chart, live, spans, sequence, thread, board; their painters are the makers part). */
export { PAGE_ROWS, tableView, numberOfText, parseCondition, presentOf, textOf as cellText, labelOf as cellLabel, cellPasses } from './drishti_views-tables.js';
export { MAX_NESTING } from './drishti_views-tabs.js';
export { PAGE_KINDS } from './drishti_views-pagekinds.js';
export { CHART_KINDS, chartTable } from './drishti_views-charts.js';
export { DATASET_KINDS, FLOW_KINDS, FLOW_REQUIRED, gridColumns, chartSpec, gridChart } from './drishti_views-datakinds.js';

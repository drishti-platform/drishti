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
/* drishti-grid-charts: charts of a grid, docked beside or under it (a lazy part a grid loads when its option charts is on). A range chart follows the
   grid's last range; a pivot chart follows its pivot and, with cross-filter, a click on a mark filters the grid; both come down as an image. Option
   `charts: {open: 'range' | 'pivot', dock: 'right' | 'bottom'}` on the grid, or attach(grid, options) by hand; the controller is grid.charts. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { GridCharts } from './drishti_chart-dock.js';
import { PIVOT_CHART_KINDS, pivotMembers, pivotChartSpec, markFilters } from './drishti_pivot-chart.js';
import { RANGE_CHART_ROWS, lastRange, rangeTable, rangeChartSpec } from './drishti_range-chart.js';

export { GridCharts } from './drishti_chart-dock.js';
export { PIVOT_CHART_KINDS, pivotMembers, pivotChartSpec, markFilters } from './drishti_pivot-chart.js';
export { RANGE_CHART_ROWS, lastRange, rangeTable, rangeChartSpec } from './drishti_range-chart.js';

/**
 * Gives a grid its charts (grid.charts) and opens one when the options say so.
 * @param {Object} grid the Grid (drishti-grid-view)
 * @param {Object} [options] see GridCharts; open: 'range' or 'pivot' docks a chart at once
 * @returns {GridCharts}
 */
export function attach(grid, options) {
  const o = Object.assign({}, options === true ? {} : options);
  const c = grid.charts = new GridCharts(grid, o);
  if (o.open) { c.open(o.open === true ? undefined : o.open, o.choice); }
  return c;
}

provide('grid.charts', 'charts', Object.freeze({ attach: attach, GridCharts: GridCharts, pivotChartSpec: pivotChartSpec, rangeChartSpec: rangeChartSpec }));

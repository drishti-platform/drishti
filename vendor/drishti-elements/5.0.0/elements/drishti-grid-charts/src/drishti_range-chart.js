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
/* The pure half of a range chart (E30): the cells of the grid's last range as a table, and the chart spec of that table and the reader's choice (the
   table chart of drishti-chart-core: what goes across, the series, the kind). Values are the cells' own (a number stays a number), the headings the
   shown columns'. A range of many rows draws at most RANGE_CHART_ROWS of them and says so. */
import { tg } from '../../drishti-kernel/src/drishti_index.js';
import { tableChartSpec } from '../../drishti-chart-core/src/drishti_index.js';

/** The most rows of a range a chart draws. */
export const RANGE_CHART_ROWS = 500;

/**
 * The last range of a grid model, normalised, or null when there is none.
 * @param {Object} model the GridModel
 * @returns {?{r1: number, r2: number, c1: number, c2: number}}
 */
export function lastRange(model) {
  const g = model.selection.ranges[model.selection.ranges.length - 1];
  return g ? { r1: Math.min(g.r1, g.r2), r2: Math.max(g.r1, g.r2), c1: Math.min(g.c1, g.c2), c2: Math.max(g.c1, g.c2) } : null;
}

/**
 * A range's cells as a table of headings and rows (values as the model holds them; a group or pivot row's figures too).
 * @param {Object} model
 * @param {{r1: number, r2: number, c1: number, c2: number}} range
 * @returns {{columns: string[], rows: Array<Array<*>>, truncated: number}}
 */
export function rangeTable(model, range) {
  const cols = model.shownColumns(), columns = [], rows = [];
  for (let c = range.c1; c <= range.c2; c++) { const col = cols[c]; columns.push(col ? String(col.header || col.id) : 'Column ' + (c + 1)); }
  const last = Math.min(range.r2, range.r1 + RANGE_CHART_ROWS - 1);
  for (let r = range.r1; r <= last; r++) {
    const row = model.rowAt(r);
    if (!row || row.kind === 'loading') { continue; }
    const line = [];
    for (let c = range.c1; c <= range.c2; c++) { const v = model.cellValue(r, c); line.push(v === undefined ? null : v); }
    rows.push(line);
  }
  return { columns: columns, rows: rows, truncated: Math.max(0, range.r2 - last) };
}

/**
 * The chart of a range.
 * @param {Object} model
 * @param {{r1: number, r2: number, c1: number, c2: number}} range
 * @param {{kind: string, x: string, series: string[]}} [choice] left out: the smart default of the table chart
 * @returns {{spec: Object, fields: Object[], choice: Object, table: Object}}
 */
export function rangeChartSpec(model, range, choice) {
  const table = rangeTable(model, range);
  table.title = table.columns.length > 1 ? tg('Range {first} to {last}', { first: table.columns[0], last: table.columns[table.columns.length - 1] }) : tg('Range {first}', { first: table.columns[0] });
  return Object.assign(tableChartSpec(table, choice), { table: table });
}

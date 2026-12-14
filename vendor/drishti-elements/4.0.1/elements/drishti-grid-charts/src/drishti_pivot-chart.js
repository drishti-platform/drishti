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
/* The pure half of a pivot chart (E31): the grid's pivot answer as a chart spec, and the filter a mark stands for. The categories are the row members of
   one level (the first by default), the series the column members of the first level (or the grand total when the pivot has no columns), each figure
   the answer's own: a figure the server still owes is a gap, never a sum made here. Nothing here draws or reads the page. */
import { cellValue } from '../../drishti-grid-model/src/drishti_index.js';

/** The kinds a pivot is offered as. */
export const PIVOT_CHART_KINDS = Object.freeze(['bar', 'line', 'area', 'pie']);

/**
 * The members a pivot chart draws on its axes.
 * @param {Object} answer a pivot answer
 * @param {{level: number}} [c] level: the row level the categories are (1 = the outermost)
 * @returns {{categories: Object[], series: Object[]}} row entries (a header or node; a total of an open group stands for it) and column entries
 */
export function pivotMembers(answer, c) {
  const level = Math.max(1, (c && c.level) || 1), seen = new Set(), categories = [];
  ((answer && answer.rows) || []).forEach((r) => {
    if (r.kind === 'grand' || (r.depth || 0) !== level || seen.has(r.key)) { return; }
    if (r.kind === 'total') { return; }                                          // an open group's total shares its header's key
    seen.add(r.key);
    categories.push(r);
  });
  const cols = ((answer && answer.columns) || []);
  const first = cols.filter((e) => e.kind !== 'grand' && (e.depth || 0) === 1);
  const seenCols = new Set(), series = [];
  first.forEach((e) => { if (!seenCols.has(e.key)) { seenCols.add(e.key); series.push(e); } });
  if (!series.length) { cols.filter((e) => e.kind === 'grand').forEach((e) => series.push(e)); }
  return { categories: categories, series: series };
}

/**
 * The chart spec of a pivot answer.
 * @param {Object} answer
 * @param {{kind: string, measure: string, level: number}} [choice] left out: a bar of the first measure over the first level
 * @returns {{spec: ?Object, choice: Object, measures: string[], levels: number, members: Object}} spec is null when the answer has nothing to draw
 */
export function pivotChartSpec(answer, choice) {
  const c = choice || {};
  const measures = ((answer && answer.measures) || []).map((m) => m.label);
  const measure = measures.indexOf(c.measure) >= 0 ? c.measure : measures[0];
  const levels = Math.max(1, ((answer && answer.rowDimensions) || []).length);
  const level = Math.min(levels, Math.max(1, c.level || 1));
  const kind = PIVOT_CHART_KINDS.indexOf(c.kind) >= 0 ? c.kind : 'bar';
  const members = pivotMembers(answer, { level: level });
  const out = { spec: null, choice: { kind: kind, measure: measure, level: level }, measures: measures, levels: levels, members: members };
  if (!measure || !members.categories.length || !members.series.length) { return out; }
  const name = (e) => (e.kind === 'grand' ? measure : e.kind === 'total' ? e.value : e.label);
  const names = members.series.map(name);
  const rows = members.categories.map((r) => {
    const o = { category: r.label, __row: r.coords };
    members.series.forEach((s, i) => { const v = cellValue(answer, r.key, s.key, measure).value; o[names[i]] = typeof v === 'number' && isFinite(v) ? v : null; });
    return o;
  });
  const base = { kind: kind, title: measure + ' by ' + (answer.rowDimensions[level - 1] || 'total'), data: { rows: rows }, legend: names.length > 1 ? 'bottom' : false };
  if (kind === 'pie') { Object.assign(base, { category: { field: 'category' }, value: { field: names[0] } }); }
  else { Object.assign(base, { x: { field: 'category', type: 'category' }, series: names.map((n) => ({ field: n, name: n })) }); }
  out.spec = base;
  out.members.names = names;
  return out;
}

/**
 * The member filters a mark stands for: the row dimension's member of its category and, when the pivot has columns, the column dimension's member of
 * its series, as {dimension: member}.
 * @param {{rows: Object[], series: string}} mark the mark's data rows (the spec's, with their coordinates) and its series name
 * @param {Object} members pivotChartSpec's members
 * @returns {Object<string, string>}
 */
export function markFilters(mark, members) {
  const out = {}, row = mark.rows && mark.rows[0];
  if (row && row.__row) { Object.keys(row.__row).forEach((d) => { if (row.__row[d] !== '*others*') { out[d] = row.__row[d]; } }); }
  const i = (members.names || []).indexOf(mark.series);
  const col = i >= 0 ? members.series[i] : null;
  if (col && col.kind !== 'grand' && col.kind !== 'others' && col.coords) { Object.keys(col.coords).forEach((d) => { out[d] = col.coords[d]; }); }
  return out;
}

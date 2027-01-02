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
/* E11: the pivot over the columnar model, run where the data is. The operation "pivot" of the data worker (registerOp) filters the table by the
   model's query (the same kernels as the rows) and then runs pivotLocal of drishti-grid-model over the ROW NUMBERS, reading each field from its
   vector: no row object is made, and a table of millions of rows is pivoted in the worker while the page stays alive. The page's thread runs
   the same function when there is no worker (a small table, a page that forbids workers, a worker that failed), so the answer is the same either way
   and equals the client model's answer on the same rows, figure for figure. A field that is not a plain vector (a value getter, a restricted column)
   is not eligible: pivotColumnar answers null and the grid's own path computes the pivot. */
import { parseMeasure, pivotLocal, PivotState } from '../../drishti-grid-model/src/drishti_index.js';
import { registerOp, runQuery, queryable } from '../../drishti-data-core/src/drishti_index.js';

/**
 * The worker's operation: the pivot of a table put under m.key.
 * @param {{key: string, view: Object, filters: Array, quick: string, quickFields: Array, state: Object, nonAdditive: string[]}} m
 * @param {{tableOf: function(string): Object}} ctx
 * @returns {Object} a pivot answer (plain data)
 */
export function pivotOp(m, ctx) {
  const table = ctx.tableOf(m.key);
  const rows = runQuery(table, { filters: m.filters || [], quick: m.quick || '', quickFields: m.quickFields || [], sort: [], group: null }).view;
  const vecs = {};
  const vec = (f) => (vecs[f] || (vecs[f] = table.vector(f)));
  const non = new Set(m.nonAdditive || []);
  return pivotLocal(rows, m.view, { state: PivotState.fromPlain(m.state), value: (r, f) => { if (typeof r !== 'number') { return r[f]; } const v = vec(f); return v ? v.get(r) : undefined; },       // (an object: a changed row's old state, read by a later update by difference)
    column: (f) => (non.has(f) ? { additive: false } : null) });
}
registerOp('pivot', pivotOp);

/** @private the fields a view reads */
function fieldsOf(view) {
  const out = new Set(view.rows.concat(view.columns, Object.keys(view.filters || {})));
  (view.valueFilters || []).forEach((f) => out.add(f.dim));
  view.values.forEach((x) => { const p = parseMeasure(x.measure); if (p && p.field) { out.add(p.field); } });
  return Array.from(out);
}

/**
 * Pivots a columnar model's rows (filtered as the grid is filtered): in the data worker for a large table, else on the page's thread.
 * @param {Object} model the ColumnarRowModel
 * @param {Object} view a PivotView (normalised or not)
 * @param {{state: PivotState, nonAdditive: string[]}} o
 * @returns {(Object|Promise<Object>|null)} the answer at once on the page's thread, a promise for the worker's, or null when the view reads a field that is not a plain vector (the caller computes it)
 */
export function pivotColumnar(model, view, o) {
  const spec = model.querySpec();
  if (!spec || !view.values.length) { return null; }
  const table = model.table;
  if (fieldsOf(view).some((f) => !queryable(table.vector(f)))) { return null; }
  const payload = { view: view, filters: spec.filters, quick: spec.quick, quickFields: spec.quickFields, state: o.state.toPlain(), nonAdditive: o.nonAdditive || [] };
  const here = () => pivotOp(Object.assign({ key: '' }, payload), { tableOf: () => table });
  const dw = model.dataWorker();
  if (!dw) { return here(); }
  const e = model.engine;
  if (e.sent !== table) { e.sent = table; e.ready = dw.putTable(e.key, table); }
  return e.ready.then(() => dw.run('pivot', e.key, payload)).catch(() => here());      // a worker that cannot (no such operation, stopped): the page's thread answers
}

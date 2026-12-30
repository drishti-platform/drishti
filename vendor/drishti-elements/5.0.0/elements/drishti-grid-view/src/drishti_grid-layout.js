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
/* Row layout (grid parity E34): the height a row takes by a rule, a full-width row, and a cell that spans following columns. Pure functions of a row:
 * the body asks them while it draws (nothing here touches the page). */
import { compileRule, ROW_HEIGHT_MIN, ROW_HEIGHT_MAX } from '../../drishti-grid-model/src/drishti_index.js';

const clamp = (n) => Math.max(ROW_HEIGHT_MIN, Math.min(ROW_HEIGHT_MAX, Math.round(n)));

/**
 * The height a leaf row takes: the option `getRowHeight(row, index)` (px, or nothing for the usual height), or `rowHeightRules`, a list of
 * `{when: rule, height: px}` of which the first that holds gives the height (a rule is the class rules' data form: {field, op, value}, a list, {any}, {not}).
 * @param {Object} o the grid's options
 * @returns {?function(Object, number): ?number} null when the grid has neither
 */
export function rowHeightRule(o) {
  if (typeof o.getRowHeight === 'function') {
    return (row, i) => { try { const n = Number(o.getRowHeight(row, i)); return Number.isFinite(n) && n > 0 ? clamp(n) : null; } catch (e) { return null; } };
  }
  if (!Array.isArray(o.rowHeightRules) || !o.rowHeightRules.length) { return null; }
  const rules = o.rowHeightRules.map((r) => ({ test: compileRule(r.when, false), height: clamp(Number(r.height)) }));
  return (row, i) => { for (const r of rules) { try { if (r.test(row, row, i)) { return r.height; } } catch (e) { /* a rule that fails does not hold */ } } return null; };
}

/**
 * The text of a full-width row (one cell over the whole width, no figure cells): the option `fullWidthRow` as a function (row, index) giving the text or
 * nothing, or data `{when: rule, text: field}` (the field's value is the text; omitted: the first field's).
 * @param {Object} o the grid's options
 * @returns {?function(Object, number): ?string} null when the grid has none
 */
export function fullWidthRule(o) {
  const f = o.fullWidthRow;
  if (typeof f === 'function') { return (row, i) => { try { const t = f(row, i); return t === null || t === undefined || t === false ? null : String(t); } catch (e) { return null; } }; }
  if (!f || typeof f !== 'object' || !f.when) { return null; }
  const test = compileRule(f.when, false);
  return (row, i) => {
    try { if (!test(row, row, i)) { return null; } } catch (e) { return null; }
    const v = f.text ? row[f.text] : row[Object.keys(row)[0]];
    return v === null || v === undefined ? '' : String(v);
  };
}

/**
 * How many columns a cell spans (1: its own): a column's `colSpan` is a number, a function (row, index), or data `{when: rule, span: n}`.
 * @param {Object} col
 * @param {Object} row
 * @param {number} index
 * @returns {number} at least 1
 */
export function colSpanOf(col, row, index) {
  const s = col.colSpan;
  if (s === undefined || s === null || !row) { return 1; }
  try {
    const n = typeof s === 'function' ? s(row, index) : typeof s === 'object' ? (compileRule(s.when, false)(row, row, index) ? s.span : 1) : s;
    return Number.isFinite(+n) && +n > 1 ? Math.floor(+n) : 1;
  } catch (e) { return 1; }
}

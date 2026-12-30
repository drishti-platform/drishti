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
/* The order of a pivot answer's rows and columns, applied to any answer (a local one or the server's): the rows ordered by the figure of ONE
   column of the pivot (a heading's click: the rows of each level ordered by "Net in the 2026-Q2 column", not only by the grand total), and the
   column totals placed before or after the members they total. Both move entries only: a figure is never read twice or made here, a cell is found by
   its row and column keys, so the answer's cells stay as they are. */
import { cellValue } from './drishti_pivot-answer.js';

/**
 * Splits entries (all at one level or deeper) into the blocks of that level: an entry with what follows it (its children, and for an open group of
 * the "below" layout its total).
 * @private
 * @param {Object[]} list
 * @returns {Array<{head: Object, items: Object[], inner: Object[], tail: ?Object}>}
 */
function blocksOf(list) {
  const out = [];
  let i = 0;
  while (i < list.length) {
    const e = list[i];
    let j = i + 1, tail = null;
    if (e.kind === 'header') {                                                     // group, its members, then its total (the same key)
      while (j < list.length && !(list[j].kind === 'total' && list[j].key === e.key)) { j++; }
      if (j < list.length) { tail = list[j]; }
      out.push({ head: e, inner: list.slice(i + 1, j), tail: tail });
      i = j + 1;
    } else {
      while (j < list.length && (list[j].depth || 0) > (e.depth || 0)) { j++; }
      out.push({ head: e, inner: list.slice(i + 1, j), tail: null });
      i = j;
    }
  }
  return out;
}

/**
 * Orders the rows of every level by the figure of one pivot column: sort = {dimension: {by: a measure's label, desc, column: a column entry's key}}.
 * A dimension with no `column` (or by "label") is left as the answer has it (the view's own sort did it). A member with no figure goes last
 * whichever way the order runs; an Others row stays last; the grand total rows stay where the answer put them.
 * @param {Object} answer a pivot answer (its rows changed in place)
 * @param {Object<string, {by: string, desc: boolean, column: string}>} [sort]
 * @returns {boolean} whether an order was applied
 */
export function sortPivotRows(answer, sort) {
  if (!answer || !answer.rows || !sort) { return false; }
  const dims = answer.rowDimensions || [];
  const rules = dims.map((d) => { const s = sort[d]; return s && s.column !== undefined && s.column !== null && s.by && s.by !== 'label' ? s : null; });
  if (!rules.some(Boolean)) { return false; }
  const figure = (b, r) => { const v = cellValue(answer, b.head.key, r.column, r.by).value; return typeof v === 'number' && isFinite(v) ? v : null; };
  const emit = (list, level, out) => {
    const blocks = blocksOf(list), r = rules[level];
    if (r) {
      const movable = blocks.filter((b) => b.head.kind !== 'others'), rest = blocks.filter((b) => b.head.kind === 'others');
      const keyed = movable.map((b, i) => ({ b: b, i: i, v: figure(b, r) }));
      keyed.sort((x, y) => (x.v === null ? (y.v === null ? 0 : 1) : y.v === null ? -1 : (r.desc ? y.v - x.v : x.v - y.v)) || x.i - y.i);
      blocks.splice(0, blocks.length, ...keyed.map((k) => k.b), ...rest);
    }
    blocks.forEach((b) => { out.push(b.head); emit(b.inner, level + 1, out); if (b.tail) { out.push(b.tail); } });
    return out;
  };
  const grand = (e) => e.kind === 'grand';
  const first = answer.rows.findIndex((e) => !grand(e));
  if (first < 0) { return false; }
  let last = answer.rows.length - 1;
  while (last > first && grand(answer.rows[last])) { last--; }
  const body = answer.rows.slice(first, last + 1);
  answer.rows = answer.rows.slice(0, first).concat(emit(body, 0, []), answer.rows.slice(last + 1));
  return true;
}

/**
 * Puts the column totals (the total of an open column group, the grand total) before the members they total, or after (the answer's own way).
 * @param {Object} answer a pivot answer (its columns changed in place)
 * @param {('before'|'after')} [where]
 * @returns {boolean} whether a column moved
 */
export function placeColumnTotals(answer, where) {
  if (!answer || !answer.columns || where !== 'before') { return false; }
  const cols = answer.columns;
  let moved = false;
  for (let t = 0; t < cols.length; t++) {
    const T = cols[t];
    if (T.kind !== 'total' && T.kind !== 'grand') { continue; }
    const under = (e) => (T.key === '' ? e !== T : e.key !== undefined && String(e.key).indexOf(T.key + '\u001f') === 0);
    let s = t;
    while (s > 0 && under(cols[s - 1])) { s--; }
    if (s < t) { cols.splice(t, 1); cols.splice(s, 0, T); moved = true; }
  }
  return moved;
}

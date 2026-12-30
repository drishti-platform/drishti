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
/* drishti-grid-tools, row spanning (grid parity E34): a column's `rowSpan` (a number, a function (row, index) giving how many rows its cell takes, or data
   {when: rule, span: n}) makes the cell of a row take the rows after it in the same column: it is drawn as one tall cell and the cells it covers are hidden.
   The rows must keep one height (the density's or rowHeight); a span that starts above the rows in view is drawn from the first row in view with the
   words of its first row. Marks only: no value, sort or selection changes. */
import { compileRule } from '../../drishti-grid-model/src/drishti_index.js';

/** @private the most rows a span reaches back to when the first row of it is above the view */
const REACH = 200;

/**
 * How many rows a column's cell takes at a row (1: its own).
 * @param {Object} col a normalized column
 * @param {Object} row the record
 * @param {number} index the row's place
 * @returns {number} at least 1
 */
export function rowSpanOf(col, row, index) {
  const s = col.rowSpan;
  if (s === undefined || s === null || !row) { return 1; }
  try {
    const n = typeof s === 'function' ? s(row, index) : typeof s === 'object' ? (compileRule(s.when, false)(row, row, index) ? s.span : 1) : s;
    return Number.isFinite(+n) && +n > 1 ? Math.floor(+n) : 1;
  } catch (e) { return 1; }
}

/**
 * Where the span that covers a row starts, and its length.
 * @param {function(number): number} spanAt the span a row's own cell asks for (1: none)
 * @param {number} r the row
 * @param {number} lo the first row to look at
 * @returns {{start: number, span: number}} start === r with span 1 when no span covers it
 */
export function spanCovering(spanAt, r, lo) {
  for (let k = r; k >= Math.max(0, lo); k--) {
    const n = spanAt(k);
    if (n > 1 && k + n > r) { return { start: k, span: n }; }
    if (k < r && n > 1) { break; }
  }
  return { start: r, span: spanAt(r) };
}

/**
 * Puts row spanning on a grid.
 * @param {Object} view the Grid
 * @returns {{mark: function(): void}}
 */
export function attach(view) {
  const m = view.model, sc = view.body.scroller;
  const mark = () => {
    if (m.pivotMode) { return; }
    const cols = m.shownColumns(), rh = m.viewport.rowHeight, spanCols = cols.map((c, i) => (c.rowSpan !== undefined && c.rowSpan !== null ? i : -1)).filter((i) => i >= 0);
    sc.querySelectorAll('.dg-rspan, .dg-rspanned').forEach((e) => { e.classList.remove('dg-rspan', 'dg-rspanned'); e.removeAttribute('aria-rowspan'); e.removeAttribute('aria-hidden'); e.style.removeProperty('height'); if (e.dataset.rspanText !== undefined) { const t = e.querySelector('.dg-text'); if (t) { t.textContent = m.cellText(+e.dataset.r, +e.dataset.c); } delete e.dataset.rspanText; } });
    if (!spanCols.length) { return; }
    const rowEls = Array.from(sc.querySelectorAll('.dg-rows > .dg-row')).filter((e) => e._dgRow !== undefined);
    if (!rowEls.length) { return; }
    const first = Math.min.apply(null, rowEls.map((e) => e._dgRow)), last = Math.max.apply(null, rowEls.map((e) => e._dgRow));
    const cellAt = (r, c) => { const row = rowEls.find((e) => e._dgRow === r); return row ? row.querySelector('.dg-cell[data-c="' + c + '"]') : null; };
    spanCols.forEach((c) => {
      const col = cols[c], spanAt = (k) => { const x = m.rowAt(k); return x && x.row ? rowSpanOf(col, x.row, k) : 1; };
      const done = new Set();
      for (let r = first; r <= last; r++) {
        const cov = spanCovering(spanAt, r, r === first ? first - REACH : first - 1);
        if (cov.span <= 1 || done.has(cov.start)) { if (cov.span > 1 && cov.start !== r) { const e = cellAt(r, c); if (e) { e.classList.add('dg-rspanned'); e.setAttribute('aria-hidden', 'true'); } } continue; }
        done.add(cov.start);
        const head = Math.max(cov.start, first), end = Math.min(cov.start + cov.span - 1, last), el = cellAt(head, c);
        if (!el) { continue; }
        el.classList.add('dg-rspan'); el.setAttribute('aria-rowspan', String(end - head + 1));
        el.style.setProperty('height', ((end - head + 1) * rh) + 'px');
        if (head !== cov.start) { el.dataset.rspanText = '1'; const t = el.querySelector('.dg-text'); if (t) { t.textContent = m.cellText(cov.start, c); } }
        for (let k = head + 1; k <= end; k++) { const e = cellAt(k, c); if (e) { e.classList.add('dg-rspanned'); e.setAttribute('aria-hidden', 'true'); } }
        r = end;
      }
    });
  };
  view.paintHooks = (view.paintHooks || []).concat(mark);
  mark();
  return { mark: mark };
}

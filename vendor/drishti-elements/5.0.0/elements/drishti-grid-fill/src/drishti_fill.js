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
/* The fill handle on a grid model (no DOM): fill a range's lines further (series or copy, four directions) or copy its first line through it
   (Ctrl+D, Ctrl+R). Cells that cannot be edited are skipped and said; each value is validated by the column's own rules; one transaction,
   so one undo. */
import { series } from './drishti_series.js';

/** @private the words of a result */
export function fillWords(res, verb) {
  const bits = [verb + ' ' + res.filled + (res.filled === 1 ? ' cell' : ' cells')];
  if (res.skipped) { bits.push(res.skipped + ' cannot be edited'); }
  if (res.problems.length) { bits.push(res.problems.length + ' not valid: ' + res.problems[0].message); }
  return bits.join('; ');
}

/** @private plan and apply the cells */
function commit(model, cells, skipped) {
  const plan = model.editing.plan(cells);
  return model.editing.apply(plan.edits, 'api').then((tx) => ({ transaction: tx.edits.length ? tx : null, filled: plan.edits.length, skipped: skipped, problems: plan.problems }));
}

/** @private the cell writes for a list of lines: each line is the cells [r, c] of the source in the direction of the fill, then the cells to write */
function writes(model, lines, mode) {
  const cells = [];
  let skipped = 0;
  lines.forEach((ln) => {
    const src = ln.source.map((p) => model.cellValue(p[0], p[1]));
    const vals = mode === 'copy' ? ln.target.map((x, k) => src[0]) : series(src, ln.target.length).values;
    ln.target.forEach((p, k) => {
      if (vals[k] === null || vals[k] === undefined) { return; }
      if (!model.editing.canEdit(p[0], p[1])) { skipped++; return; }
      cells.push({ r: p[0], c: p[1], value: vals[k] });
    });
  });
  return { cells: cells, skipped: skipped };
}

/**
 * Fills a range further: its cells continue as a series (numbers by their step, dates by days) or repeat, over count more lines.
 * @param {Object} model the GridModel
 * @param {{r1: number, r2: number, c1: number, c2: number}} range
 * @param {('down'|'up'|'left'|'right')} dir
 * @param {number} count lines to add
 * @returns {Promise<{transaction: ?Object, filled: number, skipped: number, problems: Array}>}
 */
export function fillRange(model, range, dir, count) {
  const R = model.rowCount(), C = model.shownColumns().length, vertical = dir === 'down' || dir === 'up', lines = [];
  const a = vertical ? range.c1 : range.r1, b = vertical ? range.c2 : range.r2;
  for (let x = a; x <= b; x++) {
    const source = [], target = [];
    if (dir === 'down') { for (let r = range.r1; r <= range.r2; r++) { source.push([r, x]); } for (let k = 1; k <= count && range.r2 + k < R; k++) { target.push([range.r2 + k, x]); } }
    if (dir === 'up') { for (let r = range.r2; r >= range.r1; r--) { source.push([r, x]); } for (let k = 1; k <= count && range.r1 - k >= 0; k++) { target.push([range.r1 - k, x]); } }
    if (dir === 'right') { for (let c = range.c1; c <= range.c2; c++) { source.push([x, c]); } for (let k = 1; k <= count && range.c2 + k < C; k++) { target.push([x, range.c2 + k]); } }
    if (dir === 'left') { for (let c = range.c2; c >= range.c1; c--) { source.push([x, c]); } for (let k = 1; k <= count && range.c1 - k >= 0; k++) { target.push([x, range.c1 - k]); } }
    lines.push({ source: source, target: target });
  }
  const w = writes(model, lines, 'series');
  return commit(model, w.cells, w.skipped);
}

/**
 * Ctrl+D and Ctrl+R: the first row (down) or column (right) of the range copied through the rest of it.
 * @param {Object} model
 * @param {{r1: number, r2: number, c1: number, c2: number}} range
 * @param {('down'|'right')} dir
 * @returns {Promise<{transaction: ?Object, filled: number, skipped: number, problems: Array}>}
 */
export function fillCopy(model, range, dir) {
  const lines = [];
  if (dir === 'down') { for (let c = range.c1; c <= range.c2; c++) { const t = []; for (let r = range.r1 + 1; r <= range.r2; r++) { t.push([r, c]); } lines.push({ source: [[range.r1, c]], target: t }); } }
  else { for (let r = range.r1; r <= range.r2; r++) { const t = []; for (let c = range.c1 + 1; c <= range.c2; c++) { t.push([r, c]); } lines.push({ source: [[r, range.c1]], target: t }); } }
  const w = writes(model, lines, 'copy');
  return commit(model, w.cells, w.skipped);
}

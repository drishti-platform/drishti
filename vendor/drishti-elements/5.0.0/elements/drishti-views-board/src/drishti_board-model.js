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
/* The board's model: rows bucketed into columns (and lanes), the order the host gave, the "Other" column, the host's counts (never a sum of a
   partial set presented as the total), the cards a transaction moved, the table alternative. Pure: no document. */
import { tx } from '../../drishti-kernel/src/drishti_index.js';
import { isMasked, maskText } from '../../drishti-values/src/drishti_index.js';

/** The key of the "Other" column (a column value that is not in the host's order). */
export const OTHER = '\u0000other';

const SEP = '\u001f';
const text = (v) => (v === null || v === undefined ? '' : isMasked(v) ? maskText(v) : String(v));

/**
 * @typedef {Object} BoardColumns
 * @property {string} field the row's field that names its column
 * @property {string[]} order the column values, left to right
 * @property {Object<string, string>} [labels] the words of a column value
 * @property {('show'|'hide')} [other='show'] rows whose value is not in `order`: an "Other" column, or left out and counted
 */

/** The board's data. */
export class BoardModel {
  /**
   * @param {{rows: Object[], key?: string, columns: BoardColumns, lanes?: {field: string, order?: string[], labels?: Object<string, string>}, card?: Object,
   *   counts?: (Object|function(string, ?string): ?number), otherLabel?: string}} o
   */
  constructor(o) {
    this.o = o; this.key = o.key || 'id'; this.byId = new Map(); this.listeners = new Set(); this.cache = null; this.counts = o.counts || null;
    (o.rows || []).forEach((r) => { if (r && r[this.key] !== undefined) { this.byId.set(text(r[this.key]), r); } });
  }

  /** @param {function(): void} fn @returns {function(): void} */
  onChange(fn) { this.listeners.add(fn); return () => this.listeners.delete(fn); }

  /** @private */
  changed() { this.cache = null; this.listeners.forEach((f) => f()); }

  /** @returns {number} the cards held */
  get size() { return this.byId.size; }

  /** @param {string} id @returns {?Object} the row */
  get(id) { return this.byId.get(text(id)) || null; }

  /** @param {(Object|function)} c the host's counts @returns {void} */
  setCounts(c) { this.counts = c || null; this.changed(); }

  /** @private where a row is: its column key (OTHER when its value is not listed, or is restricted) and lane value */
  place(r) {
    const c = this.o.columns, v = r[c.field], listed = !isMasked(v) && c.order.map(text).indexOf(text(v)) >= 0;
    const l = this.o.lanes ? r[this.o.lanes.field] : null;
    return { column: listed ? text(v) : OTHER, lane: this.o.lanes ? (isMasked(l) ? '(restricted)' : text(l)) : '' };
  }

  /** @private */
  build() {
    if (this.cache) { return this.cache; }
    const c = this.o.columns, laneOpt = this.o.lanes, cells = new Map(), laneSeen = [];
    let left = 0, anyOther = false;
    this.byId.forEach((r, id) => {
      const p = this.place(r);
      if (p.column === OTHER) { if (c.other === 'hide') { left++; return; } anyOther = true; }
      if (this.o.lanes && laneSeen.indexOf(p.lane) < 0) { laneSeen.push(p.lane); }
      const k = p.lane + SEP + p.column;
      if (!cells.has(k)) { cells.set(k, []); }
      cells.get(k).push(id);
    });
    const lbl = (map, v) => (map && map[v] !== undefined ? map[v] : v);
    const columns = c.order.map((v) => ({ value: text(v), label: lbl(c.labels, text(v)), other: false }));
    if (anyOther) { columns.push({ value: OTHER, label: this.o.otherLabel || tx('Other'), other: true }); }
    let lanes = [{ value: '', label: '' }];
    if (laneOpt) {
      const first = (laneOpt.order || []).map(text);
      const rest = laneSeen.filter((v) => first.indexOf(v) < 0);
      lanes = first.concat(rest).map((v) => ({ value: v, label: lbl(laneOpt.labels, v) }));
    }
    this.cache = { columns: columns, lanes: lanes, cells: cells, left: left };
    return this.cache;
  }

  /** @returns {Array<{value: string, label: string, other: boolean}>} the columns drawn, in order */
  columns() { return this.build().columns; }

  /** @returns {Array<{value: string, label: string}>} the lanes (one unnamed lane when the board has none) */
  lanes() { return this.build().lanes; }

  /** @returns {number} the rows left out because their column is not listed and `other` is "hide" */
  get leftOut() { return this.build().left; }

  /** @param {string} lane @param {string} column @returns {string[]} the ids of the cards in a cell, in the order given */
  ids(lane, column) { return this.build().cells.get(lane + SEP + column) || []; }

  /** @param {string} lane @param {string} column @returns {Object[]} the rows of a cell */
  rows(lane, column) { return this.ids(lane, column).map((id) => this.byId.get(id)); }

  /**
   * The number a header shows: the host's when it gave one (for a column, or a lane's cell), else the cards held, said to be only those.
   * @param {string} column
   * @param {?string} [lane] a lane value for one cell; absent: the whole column
   * @returns {{n: number, host: boolean, held: number}}
   */
  count(column, lane) {
    const held = lane === undefined || lane === null ? this.lanes().reduce((s, l) => s + this.ids(l.value, column).length, 0) : this.ids(lane, column).length;
    const c = this.counts, name = column === OTHER ? 'Other' : column;
    let given;
    if (typeof c === 'function') { given = c(name, lane === undefined ? null : lane); } else if (c && typeof c === 'object') {
      const nested = (l) => (c[l] && typeof c[l] === 'object' ? c[l][name] : undefined);
      if (lane !== undefined && lane !== null) { given = nested(lane); } else if (typeof c[name] === 'number') { given = c[name]; } else {
        const all = this.lanes().map((l) => nested(l.value));
        given = this.o.lanes && all.length && all.every((x) => typeof x === 'number') ? all.reduce((s, x) => s + x, 0) : undefined;
      }
    }
    const host = typeof given === 'number' && given >= 0;
    return { n: host ? given : held, host: host, held: held };
  }

  /**
   * Adds, replaces and removes cards; answers the cards whose cell changed.
   * @param {{add?: Object[], update?: Object[], remove?: string[]}} t
   * @returns {Array<{id: string, from: {column: string, lane: string}, to: {column: string, lane: string}}>}
   */
  applyTransaction(t) {
    t = t || {};
    const moved = [];
    (t.add || []).concat(t.update || []).forEach((r) => {
      if (!r || r[this.key] === undefined) { return; }
      const id = text(r[this.key]), was = this.byId.get(id), next = Object.assign({}, was || {}, r);
      this.byId.set(id, next);
      if (was) { const a = this.place(was), b = this.place(next); if (a.column !== b.column || a.lane !== b.lane) { moved.push({ id: id, from: a, to: b }); } }
    });
    (t.remove || []).forEach((id) => this.byId.delete(text(id)));
    this.changed();
    return moved;
  }

  /**
   * The cards as table rows: Lane, Column, then the card's title, chips and measure as text.
   * @param {function(Object): string[]} cells the card's text cells (the view's)
   * @returns {string[][]}
   */
  table(cells) {
    const out = [];
    this.lanes().forEach((l) => this.columns().forEach((c) => this.rows(l.value, c.value).forEach((r) => out.push([l.label, c.label].concat(cells(r))))));
    return out;
  }
}

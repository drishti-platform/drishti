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
/* The kernels over column vectors (drishti_vectors.js): pure functions of typed arrays, so the page and a worker run the same code and give the same
/* The window row model: the rows a viewer holds of a set that a server keeps current. The server's rows come as a snapshot (load) and then as changes
   (merge): a row is held by its key and replaced only by a newer version (an older or equal one, a replayed or reordered event, is harmless), a
   remove drops it, and a set larger than what the viewer holds is windowed: a row the viewer does not hold is not added unless the server lists it as
   `top`. The held rows are sorted, filtered and grouped here as the client row model does (this model is its subclass); what is new is the set's
   own total and sequence, `paged` (the viewer holds less than the set), the ids of the window to tell the server (windowIdsOf), and the merge as one
   function (mergeWindow) that LiveRows of drishti-grid-live uses too: one way to merge. The server's rules (rights, masks, four eyes) are never decided here. */
import { ClientRowModel } from '../../drishti-grid-model/src/drishti_index.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';

/** The most rows the page window names at once (the server's page is 5,000); a set larger than the grid holds is windowed (drishti-grid-live exports it as WINDOW_ROWS). */
const WINDOW_ROWS = 400;

/**
 * Merges one rows event into the held rows by key and version.
 * @param {Map<string, Object>} byId the held rows by key
 * @param {{upserts: Object[], removes: string[], top: string[]}} ev the server's change
 * @param {{rowOf: function(Object): Object, key: string, version: string, paged: boolean}} o rowOf: a server row as the held row; key and version: the
 *   held row's properties of those names; paged: the viewer holds only a window of the set
 * @returns {{add: Object[], update: Object[], remove: string[], stale: number}} the grid's transaction
 */
export function mergeWindow(byId, ev, o) {
  const add = [], update = [], remove = [], top = new Set((ev.top || []).map(String));
  let stale = 0;
  (ev.upserts || []).forEach((r) => {
    const g = o.rowOf(r), held = byId.get(g[o.key]);
    if (held && g[o.version] >= 0 && held[o.version] >= g[o.version]) { stale++; return; }
    if (!held && o.paged && !top.has(g[o.key])) { return; }
    byId.set(g[o.key], g);
    (held ? update : add).push(g);
  });
  (ev.removes || []).forEach((id) => { if (byId.delete(String(id))) { remove.push(String(id)); } });
  return { add: add, update: update, remove: remove, stale: stale };
}

/**
 * The ids a stream's window names: the rows in view and a margin, in the order shown; null (the viewer holds every row) when the set fits.
 * @param {string[]} shown the ids in display order
 * @param {number} first the first visible index
 * @param {number} last the last visible index
 * @param {boolean} paged whether the viewer holds less than the set
 * @param {number} [rows] the rows the window names (default WINDOW_ROWS)
 * @returns {?string[]}
 */
export function windowIdsOf(shown, first, last, paged, rows) {
  if (!paged) { return null; }
  const margin = (rows || WINDOW_ROWS) / 2, from = Math.max(0, first - margin), to = Math.min(shown.length - 1, last + margin);
  return shown.slice(from, to + 1);
}

/**
 * The window row model.
 */
export class WindowRowModel extends ClientRowModel {
  /**
   * @param {{columns: Object, rows: Object[], windowKey: string, windowVersion: string, windowRow: function(Object): Object, windowTotal: number, windowSeq: number}} o
   *   rows: the held rows (as the grid shows them); windowKey and windowVersion: their properties of those names (default __id and __v); windowRow: a
   *   server row as a held row (default: it is one already); windowTotal and windowSeq: the set's size and the stream's sequence at the snapshot
   */
  constructor(o) {
    super(Object.assign({}, o, { getRowId: (r) => String(r[o.windowKey || '__id']) }));
    this.capabilities = Object.freeze(Object.assign({}, this.capabilities, { live: 'source', selectAll: 'here' }));
    this.total = o.windowTotal === undefined ? this.byId.size : o.windowTotal;
    this.seq = o.windowSeq || 0;
  }

  /**
   * Sets what the key properties and the row maker are before the first rows are held.
   * @protected
   * @param {Object} o the options as given
   * @returns {void}
   */
  init(o) {
    this.key = o.windowKey || '__id';
    this.version = o.windowVersion || '__v';
    this.makeRow = o.windowRow || ((r) => r);
    this.byId = new Map();
  }

  /**
   * Replaces every row (the held rows and the index by key).
   * @param {Object[]} rows held rows
   * @returns {void}
   */
  setRows(rows) {
    this.byId = new Map();
    (rows || []).forEach((r) => { this.byId.set(String(r[this.key]), r); });
    super.setRows(rows);
  }

  /** @returns {number} how many rows are held */
  get size() { return this.byId.size; }

  /** @returns {boolean} whether the viewer holds less than the set */
  get paged() { return this.total > this.byId.size; }

  /**
   * Holds exactly these server rows (a snapshot or a resync): the set's total and sequence are the snapshot's. The rows are not drawn until setRows (the
   * grid's setRows) is given the result.
   * @param {Object[]} rows server rows
   * @param {number} [total] the set's size
   * @param {number} [seq]
   * @returns {Object[]} the held rows
   */
  load(rows, total, seq) {
    this.byId.clear();
    (rows || []).forEach((r) => { const g = this.makeRow(r); this.byId.set(String(g[this.key]), g); });
    this.total = total === undefined ? this.byId.size : total;
    this.seq = seq || 0;
    return Array.from(this.byId.values());
  }

  /**
   * Merges one rows event by key and version; the grid applies the returned transaction.
   * @param {{upserts: Object[], removes: string[], top: string[], total: number, seq: number}} ev
   * @param {boolean} [paged] the viewer holds only a window of the set (default: whether it does)
   * @returns {{add: Object[], update: Object[], remove: string[], stale: number}}
   */
  merge(ev, paged) {
    const tx = mergeWindow(this.byId, ev, { rowOf: this.makeRow, key: this.key, version: this.version, paged: paged === undefined ? this.paged : paged });
    if (ev.total !== undefined) { this.total = ev.total; }
    if (ev.seq !== undefined) { this.seq = ev.seq; }
    return tx;
  }

  /**
   * The ids of the window to tell the server: the rows in view and a margin in the order shown; null when every row of the set is held.
   * @param {number} first the first visible display index
   * @param {number} last the last visible display index
   * @returns {?string[]}
   */
  windowIds(first, last) {
    if (!this.paged) { return null; }
    const shown = [];
    for (let i = 0; i < this.rowCount(); i++) { const x = this.rowAt(i); if (x && x.kind === 'leaf') { shown.push(x.id); } }
    return windowIdsOf(shown, first, last, true);
  }
}

provide('grid.rowModel', 'window', {
  name: 'window',
  title: 'The rows a viewer holds of a set the server keeps current',
  priority: 10,
  match: () => false,
  create: (o, columns) => new WindowRowModel({ columns: columns, rows: o.rows || [], clientAggregation: o.clientAggregation, groupDefaultExpanded: o.groupDefaultExpanded, groupFooters: o.groupFooters, groupFooterLabel: o.groupFooterLabel,
    windowKey: o.windowKey, windowVersion: o.windowVersion, windowRow: o.windowRow, windowTotal: o.windowTotal, windowSeq: o.windowSeq })
}, { replace: true });

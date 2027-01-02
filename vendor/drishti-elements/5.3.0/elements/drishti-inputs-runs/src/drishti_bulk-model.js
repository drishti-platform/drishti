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
/* The model of a bulk change (Elements 5.3; Rachana level 1.13, 2.21.6): pending cell changes gathered by row key as records
   {key, values, version?}, never more than max rows, and the server's problems (`records[i].<field>`) mapped back to the rows and cells of
   the records that were sent. No DOM. */

/** The most records a bulk contract takes (2.21.6). */
export const BULK_MAX = 500;

/**
 * The row limit: a whole number in 1..500, else 500.
 * @param {*} v
 * @returns {number}
 */
export function bulkMax(v) { const n = Math.floor(Number(v)); return n >= 1 ? Math.min(n, BULK_MAX) : BULK_MAX; }

/** Pending changes by row key, in the order the rows were first changed. */
export class Pending {
  /** @param {number} max */
  constructor(max) { this.max = bulkMax(max); this.rows = new Map(); }

  /** @returns {number} the rows changed */
  get count() { return this.rows.size; }

  /**
   * One cell's new value; a value equal to the original takes the change back.
   * @param {string} key the row's key
   * @param {string} field
   * @param {*} value
   * @param {{original: *, version: *}} [o]
   * @returns {boolean} false: a new row past the limit, or no key or field
   */
  change(key, field, value, o) {
    if (key === undefined || key === null || key === '' || !field) { return false; }
    const k = String(key), had = this.rows.get(k), back = !!o && 'original' in o && o.original === value;
    if (back) {
      if (had) { had.values.delete(field); if (!had.values.size) { this.rows.delete(k); } }
      return true;
    }
    if (!had && this.rows.size >= this.max) { return false; }
    const row = had || { values: new Map(), version: o ? o.version : undefined };
    row.values.set(field, value);
    this.rows.set(k, row);
    return true;
  }

  /**
   * The changed rows to send, one record per row: its key, the changed values and the version it was read at.
   * @returns {Array<{key: string, values: Object, version: *}>}
   */
  records() {
    return Array.from(this.rows, ([key, r]) => Object.assign({ key: key, values: Object.fromEntries(r.values) }, r.version === undefined ? {} : { version: r.version }));
  }

  /**
   * Forgets every change.
   * @returns {void}
   */
  clear() { this.rows.clear(); }

  /**
   * The cells not saved yet, for the table or grid to mark: [{key, field}] in the order the rows were first changed.
   * @returns {Array<{key: string, field: string}>}
   */
  cells() { const out = []; this.rows.forEach((r, key) => r.values.forEach((v, field) => out.push({ key: key, field: field }))); return out; }

  /**
   * Whether a cell (or, without a field, any cell of the row) is not saved yet.
   * @param {string} key
   * @param {string} [field]
   * @returns {boolean}
   */
  has(key, field) { const r = this.rows.get(String(key)); return !!r && (field === undefined || r.values.has(field)); }
}

/**
 * The server's problems against the records sent: those naming `records[i].<field>` go to the cell, the rest are general words.
 * @param {Object<string, string>} problems
 * @param {Array<{key: string}>} sent
 * @returns {{cells: Array<{key: string, field: string, words: string}>, general: string[]}}
 */
export function bulkProblems(problems, sent) {
  const cells = [], general = [];
  Object.keys(problems || {}).forEach((path) => {
    const words = String(problems[path]), m = /^records\[(\d+)\](?:\.(.+))?$/.exec(path), rec = m && sent[Number(m[1])];
    if (rec && m[2]) { cells.push({ key: rec.key, field: m[2], words: words }); } else { general.push(rec ? rec.key + ': ' + words : words); }
  });
  return { cells: cells, general: general };
}

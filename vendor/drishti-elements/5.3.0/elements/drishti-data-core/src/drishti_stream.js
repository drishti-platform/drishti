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
/* Arrow streaming ingest (grid parity E06): an Arrow IPC stream read batch by batch into a table held by column, so a grid paints the first rows
   when the first batch lands and the row count grows as the rest arrive. Nothing is turned into row objects: each batch's columns are read the way
   drishti_arrow.js reads a whole table (a 64-bit integer is a number while it is safe and exact text past 2^53, a decimal exact text, words a
   dictionary), straight from the batch's buffers: numbers stay the buffer, words are codes into one dictionary per column (each word made once),
   lists of floats views. A table is handed out when the first batch lands, then each time the rows have doubled, and at the end; its columns read
   each cell from its batch and are joined into one array only when a kernel asks for it, so the stream is the one copy.

   A masked cell: the stream's columns `<name>$masked` (a boolean per row) and `<name>$reason` (words, optional) are not data columns; they make
   `<name>` a MaskedVector, whose cell is {$masked: true, reason} where the mask is set (the value the grid draws as the restricted chip, never
   sorted, filtered or summed). The Data Protocol's field metadata (rachana.masked = <name>, rachana.reason = <name>) names the same columns. */
import { readColumn, vectorOfArrow } from './drishti_arrow.js';
import { vectorOfColumn, NumberVector, DictVector, ArrayVector, ColumnTable, concatVectors, joined } from './drishti_vectors.js';

/** A column whose cells may be masked: the cell is {$masked: true, reason?} where the mask is set, the inner vector's value elsewhere. Not read by the query kernels. */
export class MaskedVector {
  /**
   * @param {Object} inner the column's vector
   * @param {Uint8Array} mask 1 where the cell is masked
   * @param {?Array} reasons a reason word per row (null where there is none), or null
   */
  constructor(inner, mask, reasons) { this.inner = inner; this.mask = mask; this.reasons = reasons; this.length = inner.length; this.kind = 'masked'; }
  /**
   * The cell of row i.
   * @param {number} i
   * @returns {*}
   */
  get(i) {
    if (this.mask[i] !== 1) { return this.inner.get(i); }
    const why = this.reasons ? this.reasons[i] : null;
    return why !== null && why !== undefined && why !== '' ? { $masked: true, reason: String(why) } : { $masked: true };
  }
  /**
   * Whether the cell is masked or empty.
   * @param {number} i
   * @returns {boolean}
   */
  isNull(i) { return this.mask[i] === 1 || this.inner.isNull(i); }
  /**
   * The bytes the vector holds.
   * @returns {number}
   */
  bytes() { return this.inner.bytes() + this.mask.byteLength; }
}


/** @private a class of vector over its batches' own vectors (pc, starting at rows s): a cell is read from its batch; the arrays named lazy are
    joined only when asked for, by a kernel */
function pieced(Base, lazy, join) {
  class P extends Base {
    at(i) { const s = this.s; let k = this.k; while (k > 0 && i < s[k]) { k--; } while (k < s.length - 2 && i >= s[k + 1]) { k++; } this.k = k; return this.pc[k]; }
    get(i) { return this.pc ? this.at(i).get(i - this.s[this.k]) : super.get(i); }
    bytes() { return this.pc ? this.pc.reduce((s, p) => s + p.bytes(), 0) : super.bytes(); }
  }
  lazy.forEach((f) => Object.defineProperty(P.prototype, f, { configurable: true, set(v) { void this[f]; this['$' + f] = v; },
    get() { if (this.pc) { const w = join(this.pc, this); this.pc = null; lazy.forEach((g) => { this['$' + g] = w[g]; }); } return this['$' + f]; } }));
  return P;
}
const PiecedNumbers = pieced(NumberVector, ['data', 'nulls'], concatVectors), PiecedWords = pieced(DictVector, ['codes'], (pc, v) => ({ codes: joined(Int32Array, pc.map((p) => p.codes), v.length) }));

/** @private one column's batches as one vector without copying them; words coded into the stream's dictionary share it (a copy of its words so far) */
function lazyJoin(parts, dict) {
  const C = parts[0].constructor, W = C === DictVector, P = W ? PiecedWords : C === NumberVector && parts[1] && PiecedNumbers;
  if (!P || parts.some((p) => p.constructor !== C || (W && p.dict !== dict))) { return concatVectors(parts); }
  const v = new P([], W ? dict.slice() : null);
  v.pc = parts.slice(); v.s = [0]; v.k = 0;
  parts.forEach((p, k) => v.s.push(v.s[k] + p.length));
  v.length = v.s[parts.length];
  return v;
}

/** @private words to codes for one column over a stream: dict (in order of first appearance), code(word) (-1: null) */
function wordCoder() {
  const dict = [], seen = new Map();
  return { dict: dict, code: (w) => { if (w === null) { return -1; } if (!seen.has(w)) { seen.set(w, dict.push(w) - 1); } return seen.get(w); } };
}

/** @private the base name of a sidecar column, and which one it is */
function sidecar(f) {
  const md = f.metadata;
  if (md && md.has && md.has('rachana.masked')) { return { base: md.get('rachana.masked'), kind: 'mask' }; }
  if (md && md.has && md.has('rachana.reason')) { return { base: md.get('rachana.reason'), kind: 'reason' }; }
  const m = /^(.+)\$(masked|reason)$/.exec(f.name);
  return m ? { base: m[1], kind: m[2] === 'masked' ? 'mask' : 'reason' } : null;
}

/** Reads an Arrow stream into tables as it arrives. */
export class TableStream {
  /**
   * @param {{Arrow: Object, first: number, grow: number, onTable: function(ColumnTable, {rows: number, batches: number, final: boolean}): void}} o
   *   Arrow: Arrow JS (required: drishti-data's arrowLib finds it); first: rows at which the first table is handed out (default 1: at once); grow: the table is
   *   handed out again when the rows have grown by this factor (default 2); onTable: called with each table
   */
  constructor(o) {
    this.o = Object.assign({ first: 1, grow: 2 }, o);
    this.names = null; this.cols = null; this.words = new Map(); this.masks = new Map(); this.reasons = new Map(); this.side = new Set();
    this.rows = 0; this.batches = 0; this.handed = 0;
  }

  /** @private */
  begin(schema) {
    this.names = []; this.cols = new Map();
    schema.fields.forEach((f) => {
      const s = sidecar(f);
      if (s) { this.side.add(f.name); (s.kind === 'mask' ? this.masks : this.reasons).set(s.base, { name: f.name, parts: [] }); return; }
      this.names.push(f.name);
      this.cols.set(f.name, []);
      this.words.set(f.name, wordCoder());
    });
  }

  /**
   * Takes one record batch.
   * @param {Object} batch an Arrow RecordBatch
   * @returns {void}
   */
  add(batch) {
    const A = this.o.Arrow;
    if (!this.names) { this.begin(batch.schema); }
    batch.schema.fields.forEach((f, i) => {
      const vec = batch.getChildAt(i), n = batch.numRows;
      if (this.side.has(f.name)) {
        const col = readColumn(vec, f, A);
        this.masks.forEach((m) => { if (m.name === f.name) { m.parts.push(Uint8Array.from({ length: n }, (_, k) => (col.get(k) === true ? 1 : 0))); } });
        this.reasons.forEach((r) => { if (r.name === f.name) { r.parts.push(Array.from({ length: n }, (_, k) => col.get(k))); } });
        return;
      }
      this.cols.get(f.name).push(vectorOfArrow(vec, f, A, this.words.get(f.name)) || vectorOfColumn(readColumn(vec, f, A), n));
    });
    this.rows += batch.numRows;
    this.batches++;
    if (this.o.onTable && this.rows >= (this.handed ? this.handed * this.o.grow : this.o.first)) { this.hand(false); }
  }

  /** @private hands the table so far to onTable */
  hand(final) {
    this.handed = Math.max(1, this.rows);
    this.o.onTable(this.table(), { rows: this.rows, batches: this.batches, final: final });
  }

  /**
   * The table of every batch so far.
   * @returns {ColumnTable}
   */
  table() {
    if (!this.names) { return new ColumnTable([], []); }
    const vecs = this.names.map((name) => {
      const p = this.cols.get(name), v = p && p.length ? lazyJoin(p, this.words.get(name).dict) : new ArrayVector([]), m = this.masks.get(name);
      if (!m) { return v; }
      const mask = joined(Uint8Array, m.parts, this.rows), r = this.reasons.get(name);
      return new MaskedVector(v, mask, r ? [].concat.apply([], r.parts) : null);
    });
    return new ColumnTable(this.names, vecs);
  }

  /**
   * Reads a whole stream: every batch, then the final table.
   * @param {(Response|ReadableStream|ArrayBuffer|Uint8Array|AsyncIterable)} source
   * @returns {Promise<ColumnTable>}
   */
  async read(source) {
    const A = this.o.Arrow, body = source && source.body && typeof source.arrayBuffer === 'function' ? source.body : source;
    const reader = await A.RecordBatchReader.from(body);
    if (reader.open) { await reader.open(); }
    for await (const b of reader) { this.add(b); await Promise.resolve(); }
    if (!this.names && reader.schema) { this.begin(reader.schema); }
    if (this.o.onTable) { this.hand(true); }
    return this.table();
  }
}

/**
 * Reads an Arrow IPC stream batch by batch into a table by column, calling onTable as it grows (see the top of this file).
 * @param {(Response|ReadableStream|ArrayBuffer|Uint8Array)} source a fetch Response (its body is read as it arrives), a stream or the bytes
 * @param {{Arrow: Object, first: number, grow: number, onTable: function(ColumnTable, {rows: number, batches: number, final: boolean}): void}} o
 * @returns {Promise<ColumnTable>} the table of every row
 */
export function streamTable(source, o) { return new TableStream(o).read(source); }

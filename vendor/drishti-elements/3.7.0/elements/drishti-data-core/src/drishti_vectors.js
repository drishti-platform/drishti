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
/* Column vectors: a table held by column, never by row. A number column is a typed array (and a byte per row for the nulls, only when there are
   any), a text column is dictionary encoded (one Int32 code per row into the list of distinct words; -1 is a null), a boolean column is a byte
   per row, anything else (a date object, a list, a record) a plain array. A row is then only its number: rowView(i) makes the small object a
   grid or a host wants for one row, and the grid asks for the forty in view, never for a million. The vectors are pure (no DOM, no Arrow), so
   a worker holds the same ones; the kernels that read them are in drishti_kernels.js. */

/** A column of numbers: a typed array, and where some are null a byte per row (1 = null; the array then holds NaN there when it can). */
export class NumberVector {
  /**
   * @param {(Float64Array|Float32Array|Int32Array|Uint32Array|Int16Array|Uint16Array|Int8Array|Uint8Array)} data
   * @param {?Uint8Array} [nulls] 1 where the row has no value
   */
  constructor(data, nulls) { this.data = data; this.nulls = nulls || null; this.length = data.length; this.kind = 'number'; }
  /**
   * The value of row i (null for a null).
   * @param {number} i
   * @returns {?number}
   */
  get(i) { return this.nulls !== null && this.nulls[i] === 1 ? null : this.data[i]; }
  /**
   * Whether row i is null.
   * @param {number} i
   * @returns {boolean}
   */
  isNull(i) { return this.nulls !== null && this.nulls[i] === 1; }
  /**
   * The bytes the vector holds.
   * @returns {number} the bytes the vector holds
   */
  bytes() { return this.data.byteLength + (this.nulls ? this.nulls.byteLength : 0); }
}

/** A column of words: one code per row into the distinct words (-1: null). */
export class DictVector {
  /**
   * @param {Int32Array} codes
   * @param {string[]} dict the distinct words, in the order they first came
   */
  constructor(codes, dict) { this.codes = codes; this.dict = dict; this.length = codes.length; this.kind = 'text'; }
  /**
   * The value of row i (null for a null).
   * @param {number} i
   * @returns {?string}
   */
  get(i) { const c = this.codes[i]; return c < 0 ? null : this.dict[c]; }
  /**
   * Whether row i is null.
   * @param {number} i
   * @returns {boolean}
   */
  isNull(i) { return this.codes[i] < 0; }
  /**
   * The bytes the codes hold (the words are shared strings).
   * @returns {number} the bytes the codes hold (the words are shared strings)
   */
  bytes() { return this.codes.byteLength; }
}

/** A column of booleans: a byte per row (0, 1; 2 is a null). */
export class BoolVector {
  /**
   * Reads it.
   * @param {Uint8Array} bits
   */
  constructor(bits) { this.bits = bits; this.length = bits.length; this.kind = 'boolean'; }
  /**
   * The value of row i (null for a null).
   * @param {number} i
   * @returns {?boolean}
   */
  get(i) { const b = this.bits[i]; return b === 2 ? null : b === 1; }
  /**
   * Whether row i is null.
   * @param {number} i
   * @returns {boolean}
   */
  isNull(i) { return this.bits[i] === 2; }
  /**
   * The bytes the vector holds.
   * @returns {number}
   */
  bytes() { return this.bits.byteLength; }
}

/** A column of anything else: a plain array of values. */
export class ArrayVector {
  /**
   * Reads it.
   * @param {Array} values
   */
  constructor(values) { this.values = values; this.length = values.length; this.kind = 'any'; }
  /**
   * The value of row i (null for a null).
   * @param {number} i
   * @returns {*}
   */
  get(i) { return this.values[i]; }
  /**
   * Whether row i is null.
   * @param {number} i
   * @returns {boolean}
   */
  isNull(i) { const v = this.values[i]; return v === null || v === undefined; }
  /**
   * The bytes the vector holds.
   * @returns {number}
   */
  bytes() { return this.values.length * 8; }
}

const NUMERIC = [Float64Array, Float32Array, Int32Array, Uint32Array, Int16Array, Uint16Array, Int8Array, Uint8Array];

/**
 * The vector for n values read by get(i): numbers become a Float64Array, words a dictionary, booleans bytes; anything mixed stays an array.
 * @param {function(number): *} get
 * @param {number} n
 * @returns {(NumberVector|DictVector|BoolVector|ArrayVector)}
 */
export function vectorOf(get, n) {
  let kind = null, nulls = 0;
  const vals = new Array(n);
  for (let i = 0; i < n; i++) {
    const v = get(i);
    vals[i] = v;
    if (v === null || v === undefined) { nulls++; continue; }
    const k = typeof v === 'number' ? 'number' : typeof v === 'string' ? 'text' : typeof v === 'boolean' ? 'boolean' : 'any';
    if (kind === null) { kind = k; } else if (kind !== k) { kind = 'any'; }
    if (kind === 'any') { return new ArrayVector(Array.from({ length: n }, (_, j) => get(j))); }
  }
  if (kind === null) { return new ArrayVector(vals); }                                       // every value null
  if (kind === 'number') {
    const data = new Float64Array(n), mask = nulls ? new Uint8Array(n) : null;
    for (let i = 0; i < n; i++) { const v = vals[i]; if (v === null || v === undefined) { data[i] = NaN; mask[i] = 1; } else { data[i] = v; } }
    return new NumberVector(data, mask);
  }
  if (kind === 'text') {
    const codes = new Int32Array(n), dict = [], seen = new Map();
    for (let i = 0; i < n; i++) {
      const v = vals[i];
      if (v === null || v === undefined) { codes[i] = -1; continue; }
      let c = seen.get(v);
      if (c === undefined) { c = dict.length; dict.push(v); seen.set(v, c); }
      codes[i] = c;
    }
    return new DictVector(codes, dict);
  }
  const bits = new Uint8Array(n);
  for (let i = 0; i < n; i++) { const v = vals[i]; bits[i] = v === null || v === undefined ? 2 : v ? 1 : 0; }
  return new BoolVector(bits);
}

/**
 * A frame's column (drishti_arrow.js: {data, get, type}) as a vector: a typed array of numbers is kept as it is (no copy) unless it has nulls,
 * which are found once; words are encoded; everything else is read through get.
 * @param {{data: *, get: function(number): *, type: string}} col
 * @param {number} n
 * @returns {(NumberVector|DictVector|BoolVector|ArrayVector)}
 */
export function vectorOfColumn(col, n) {
  const d = col.data;
  if (col.type === 'number' && d && NUMERIC.some((T) => d instanceof T) && d.length === n) {
    let nulls = null;
    for (let i = 0; i < n; i++) { if (col.get(i) === null) { if (!nulls) { nulls = new Uint8Array(n); } nulls[i] = 1; } }
    return new NumberVector(d, nulls);
  }
  if (col.type === 'text') {                                                  // a text column is words: a 64-bit integer that was safe (a number) beside exact text is text too
    return vectorOf((i) => { const v = col.get(i); return v === null || v === undefined || typeof v === 'string' ? v : String(v); }, n);
  }
  return vectorOf((i) => col.get(i), n);
}

/**
 * A vector's arrays as plain parts to send to a worker (null for a column of anything else, which the query kernels do not read). The arrays are
 * the vector's own: a message copies them (or shares them when they sit on a SharedArrayBuffer).
 * @param {Object} vec
 * @returns {?Object}
 */
export function vectorParts(vec) {
  if (vec.kind === 'number') { return { kind: 'number', data: vec.data, nulls: vec.nulls }; }
  if (vec.kind === 'text') { return { kind: 'text', codes: vec.codes, dict: vec.dict }; }
  if (vec.kind === 'boolean') { return { kind: 'boolean', bits: vec.bits }; }
  return null;
}

/**
 * The vector that vectorParts described.
 * @param {Object} p
 * @returns {(NumberVector|DictVector|BoolVector)}
 */
export function vectorFromParts(p) {
  if (p.kind === 'number') { return new NumberVector(p.data, p.nulls); }
  if (p.kind === 'text') { return new DictVector(p.codes, p.dict); }
  if (p.kind === 'boolean') { return new BoolVector(p.bits); }
  throw new Error('a vector of kind ' + p.kind + ' cannot be rebuilt');
}

/**
 * A table held by column: names, one vector each, a length.
 */
export class ColumnTable {
  /**
   * @param {string[]} names
   * @param {Array} vectors one per name, all of the same length
   */
  constructor(names, vectors) {
    this.names = names.slice();
    this.vectors = vectors;
    this.length = vectors.length ? vectors[0].length : 0;
    this.byName = new Map(names.map((n, i) => [n, vectors[i]]));
    vectors.forEach((v, i) => { if (v.length !== this.length) { throw new Error('column ' + names[i] + ' has ' + v.length + ' rows, not ' + this.length); } });
    this.View = null;
  }

  /**
   * A table from row objects (a copy by column; the rows may then be dropped).
   * @param {Object[]} rows
   * @param {string[]} [names] the columns (default: the keys of every row, in order of first appearance)
   * @returns {ColumnTable}
   */
  static fromRows(rows, names) {
    let keys = names && names.filter((k) => k !== '$i');                       // $i is a view's place, never a column (a row copied from a view carries it as its own key)
    if (!keys) {                                                              // a frame's row is a view: its columns are on its prototype, and $i (its place) is not one
      keys = [];
      const seen = new Set();                                                 // every key of any row, in order of first appearance: a row that lacks a field is a blank, a field only a later row has is still a column
      for (let i = 0; i < rows.length; i++) { for (const k in rows[i]) { if (k !== '$i' && !seen.has(k) && typeof rows[i][k] !== 'function') { seen.add(k); keys.push(k); } } }
    }
    return new ColumnTable(keys, keys.map((k) => vectorOf((i) => rows[i][k], rows.length)));
  }

  /**
   * A table from a DataFrame (drishti_arrow.js): its typed arrays kept, its words encoded.
   * @param {{names: string[], length: number, cols: Object}} frame
   * @returns {ColumnTable}
   */
  static fromFrame(frame) {
    return new ColumnTable(frame.names, frame.names.map((n) => vectorOfColumn(frame.cols[n], frame.length)));
  }

  /**
   * The column's vector.
   * @param {string} name
   * @returns {?Object} the column's vector
   */
  vector(name) { return this.byName.get(name) || null; }

  /**
   * One value of the column.
   * @param {string} name
   * @param {number} i
   * @returns {*} one value
   */
  value(name, i) { const v = this.byName.get(name); return v ? v.get(i) : undefined; }

  /**
   * The bytes the columns hold.
   * @returns {number} the bytes the columns hold
   */
  bytes() { return this.vectors.reduce((s, v) => s + v.bytes(), 0); }

  /**
   * One row as a small object whose properties read the columns when asked (toObject() copies it).
   * @param {number} i
   * @returns {Object}
   */
  rowView(i) {
    if (!this.View) {
      const byName = this.byName, names = this.names;
      function View(n) { this.$i = n; }
      this.names.forEach((n) => Object.defineProperty(View.prototype, n, { get() { return byName.get(n).get(this.$i); }, enumerable: true, configurable: true }));
      View.prototype.toObject = function () { const o = {}; names.forEach((n) => { o[n] = this[n]; }); return o; };
      View.prototype.toJSON = View.prototype.toObject;
      this.View = View;
    }
    return new this.View(i);
  }
}

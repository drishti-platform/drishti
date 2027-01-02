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
   per row, a fixed-size list of floats one typed array (ListVector: a row is a view on it), anything else (a date object, a record) a plain
   array. A row is then only its number: rowView(i) makes the small object a grid or a host wants for one row, and the grid asks for the forty
   in view, never for a million. The vectors are pure (no DOM, no Arrow), so a worker holds the same ones; the kernels that read them are in
   drishti_kernels.js. */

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

/** @private (read by kind 'list') a column of fixed-size number lists (a P&L over scenarios): one typed array of length × size, a row a view on it */
export class ListVector extends NumberVector {
  constructor(data, size, nulls, n) { super(data, nulls); this.size = size; this.length = n; this.kind = 'list'; }
  get(i) { const s = this.size; return this.isNull(i) ? null : this.data.subarray(i * s, i * s + s); }
}

/** @private a class of row views (a view holds its row number, $i): each name a property read by get(name, row), set by set(view, name, value)
    when given; toObject() (and toJSON) a plain copy */
export function viewClass(names, get, set) {
  function View(i) { this.$i = i; }
  names.forEach((n) => Object.defineProperty(View.prototype, n, { get() { return get(n, this.$i); }, set: set && function (v) { set(this, n, v); }, enumerable: true, configurable: true }));
  View.prototype.toObject = function () { const o = {}; names.forEach((n) => { o[n] = this[n]; }); return o; };
  View.prototype.toJSON = View.prototype.toObject;
  return View;
}

/** @private typed arrays joined into one of n */
export function joined(T, pieces, n) { const out = new T(n); let at = 0; pieces.forEach((p) => { out.set(p, at); at += p.length; }); return out; }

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
  /* every value null */
  if (kind === null) { return new ArrayVector(vals); }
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
  /* a list column's vector, read straight from Arrow */
  if (col.vector) { return col.vector; }
  const d = col.data;
  if (col.type === 'number' && d && NUMERIC.some((T) => d instanceof T) && d.length === n) {
    let nulls = null;
    for (let i = 0; i < n; i++) { if (col.get(i) === null) { if (!nulls) { nulls = new Uint8Array(n); } nulls[i] = 1; } }
    return new NumberVector(d, nulls);
  }
  /* a text column is words: a 64-bit integer that was safe (a number) beside exact text is text too */
  if (col.type === 'text') {
    return vectorOf((i) => { const v = col.get(i); return v === null || v === undefined || typeof v === 'string' ? v : String(v); }, n);
  }
  return vectorOf((i) => col.get(i), n);
}

/**
 * Vectors of one column, one per batch, as one vector. Numbers keep a typed array (of the common type, else Float64), words are one dictionary,
 * booleans stay bytes, lists of one size one typed array; pieces of different kinds (a 64-bit column that was exact text in one batch and a number in another) become exact text.
 * @param {Array} parts the batches' vectors, in order
 * @returns {Object}
 */
export function concatVectors(parts) {
  if (parts.length === 1) { return parts[0]; }
  const n = parts.reduce((s, p) => s + p.length, 0), kinds = new Set(parts.map((p) => p.kind));
  const size = parts[0].size, list = kinds.has('list') && parts.every((p) => p.size === size);
  if (kinds.size === 1 && (list || kinds.has('number'))) {
    const T = parts[0].data.constructor, same = parts.every((p) => p.data.constructor === T), Out = same ? T : Float64Array;
    const nulls = parts.some((p) => p.nulls !== null) ? joined(Uint8Array, parts.map((p) => p.nulls || new Uint8Array(p.length)), n) : null;
    const data = joined(Out, parts.map((p) => p.data), n * (size || 1));
    return list ? new ListVector(data, size, nulls, n) : new NumberVector(data, nulls);
  }
  if (kinds.size === 1 && kinds.has('text')) {
    const dict = [], seen = new Map(), codes = new Int32Array(n);
    let at = 0;
    parts.forEach((p) => {
      const map = new Int32Array(p.dict.length);
      p.dict.forEach((w, d) => { let c = seen.get(w); if (c === undefined) { c = dict.length; dict.push(w); seen.set(w, c); } map[d] = c; });
      for (let i = 0; i < p.length; i++, at++) { const c = p.codes[i]; codes[at] = c < 0 ? -1 : map[c]; }
    });
    return new DictVector(codes, dict);
  }
  if (kinds.size === 1 && kinds.has('boolean')) { return new BoolVector(joined(Uint8Array, parts.map((p) => p.bits), n)); }
  /* numbers beside words: all words (exact) */
  const mixed = kinds.has('text') || kinds.has('number');
  const all = [];
  parts.forEach((p) => { for (let i = 0; i < p.length; i++) { const v = p.get(i); all.push(mixed && v !== null && v !== undefined && typeof v !== 'string' ? String(v) : v); } });
  return vectorOf((i) => all[i], n);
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
    /* $i is a view's place, never a column (a row copied from a view carries it as its own key) */
    let keys = names && names.filter((k) => k !== '$i');
    /* a frame's row is a view: its columns are on its prototype, and $i (its place) is not one */
    if (!keys) {
      keys = [];
      /* every key of any row, in order of first appearance: a row that lacks a field is a blank, a field only a later row has is still a column */
      const seen = new Set();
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
    this.View = this.View || viewClass(this.names, (n, r) => this.byName.get(n).get(r));
    return new this.View(i);
  }
}

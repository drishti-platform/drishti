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
/* drishti-math, the shared ground: the error type, the conversion of inputs to Float64Array, the compensated sum, the row-major matrix
   and the checks every family uses. Nothing here touches a document. */

/** The error every function of the library throws for an input it refuses (an empty vector where a value is needed, a NaN where a
    rule forbids one, a size that does not match). The message says what was wrong in words. */
export class MathError extends Error {
  /** @param {string} message */
  constructor(message) { super(message); this.name = 'MathError'; }
}

/**
 * The values as a Float64Array: a Float64Array is returned as it is (read in place, never changed); any other array-like of numbers is copied.
 * A null or undefined element becomes NaN (a hole, then each function's NaN rule applies); any other element that is not a number is a MathError.
 * @param {ArrayLike<number>} x
 * @param {string} [name] the argument's name for the error message
 * @returns {Float64Array}
 */
export function f64(x, name) {
  if (x instanceof Float64Array) { return x; }
  if (x == null || typeof x !== 'object' || typeof x.length !== 'number') { throw new MathError((name || 'the values') + ' must be an array of numbers'); }
  const out = new Float64Array(x.length);
  for (let i = 0; i < x.length; i++) {
    const v = x[i];
    if (typeof v === 'number') { out[i] = v; } else if (v == null) { out[i] = NaN; } else { throw new MathError((name || 'the values') + ' must hold numbers: index ' + i + ' is ' + typeof v); }
  }
  return out;
}

/**
 * @private checks that a required word is one of the allowed ones (the server's constant names)
 * @param {*} v
 * @param {ReadonlyArray<string>} allowed
 * @param {string} name
 * @returns {string}
 */
export function required(v, allowed, name) {
  if (!allowed.includes(v)) { throw new MathError(name + ' must be one of ' + allowed.join(', ') + ': ' + v); }
  return v;
}

/**
 * Whether any value is NaN.
 * @param {ArrayLike<number>} x
 * @returns {boolean}
 */
export function hasNaN(x) {
  for (let i = 0; i < x.length; i++) { if (x[i] !== x[i]) { return true; } }
  return false;
}

/** @private refuses NaN with a message naming the operation */
export function refuseNaN(x, what) {
  if (hasNaN(x)) { throw new MathError('the values contain NaN: ' + what + ' of data with a hole is refused'); }
}

/** @private refuses an empty vector */
export function refuseEmpty(x, what) {
  if (x.length === 0) { throw new MathError(what + ' needs at least one value'); }
}

/** @private refuses vectors of different lengths */
export function sameLength(x, y) {
  if (x.length !== y.length) { throw new MathError('the vectors differ in length: ' + x.length + ' and ' + y.length); }
}

/** @private checks an integer argument */
export function integer(v, name, min) {
  if (typeof v !== 'number' || !Number.isInteger(v) || v < min) { throw new MathError(name + ' must be an integer of at least ' + min + ': ' + v); }
  return v;
}

/**
 * The compensated (Neumaier) sum: the rounding error of each addition is carried and added back, so the result is within a few units in the
 * last place of the exact sum whatever the order and the magnitudes. 0 for no values; NaN when any value is NaN; an infinity when the
 * values hold one (and no NaN or opposite infinity).
 * @param {ArrayLike<number>} x
 * @returns {number}
 */
export function sum(x) {
  x = f64(x, 'x');
  let s = 0, c = 0, plain = 0;
  for (let i = 0; i < x.length; i++) {
    const v = x[i];
    plain += v;
    const t = s + v;
    c += Math.abs(s) >= Math.abs(v) ? (s - t) + v : (v - t) + s;
    s = t;
  }
  const r = s + c;
  return Number.isFinite(r) ? r : plain;
}

/** @private a compensated accumulator for a running sum */
export class Kahan {
  constructor() { this.s = 0; this.c = 0; this.plain = 0; }
  /** @param {number} v */
  add(v) { this.plain += v; const t = this.s + v; this.c += Math.abs(this.s) >= Math.abs(v) ? (this.s - t) + v : (v - t) + this.s; this.s = t; }
  /** @returns {number} */
  value() { const r = this.s + this.c; return Number.isFinite(r) ? r : this.plain; }
}

/**
 * A dense matrix, row-major: element (i, j) is `data[i * cols + j]`. Every matrix argument of the library is one of these or an array of
 * equal-length rows (copied into one).
 */
export class Matrix {
  /**
   * @param {number} rows
   * @param {number} cols
   * @param {ArrayLike<number>} [data] rows * cols values, row-major (default zeros); a Float64Array is kept, not copied
   */
  constructor(rows, cols, data) {
    integer(rows, 'rows', 0); integer(cols, 'cols', 0);
    this.rows = rows; this.cols = cols;
    this.data = data ? f64(data, 'data') : new Float64Array(rows * cols);
    if (this.data.length !== rows * cols) { throw new MathError('a ' + rows + ' by ' + cols + ' matrix needs ' + rows * cols + ' values, not ' + this.data.length); }
  }
  /**
   * The element (i, j).
   * @param {number} i
   * @param {number} j
   * @returns {number}
   */
  get(i, j) { return this.data[i * this.cols + j]; }
  /**
   * Sets the element (i, j).
   * @param {number} i
   * @param {number} j
   * @param {number} v
   * @returns {void}
   */
  set(i, j, v) { this.data[i * this.cols + j] = v; }
  /**
   * A copy of row i.
   * @param {number} i
   * @returns {Float64Array}
   */
  row(i) { return this.data.slice(i * this.cols, (i + 1) * this.cols); }
  /**
   * A copy of column j.
   * @param {number} j
   * @returns {Float64Array}
   */
  column(j) { const c = new Float64Array(this.rows); for (let i = 0; i < this.rows; i++) { c[i] = this.data[i * this.cols + j]; } return c; }
  /**
   * The rows as plain arrays (for display and JSON).
   * @returns {number[][]}
   */
  toRows() { const out = []; for (let i = 0; i < this.rows; i++) { out.push(Array.from(this.row(i))); } return out; }
  /**
   * A copy.
   * @returns {Matrix}
   */
  clone() { return new Matrix(this.rows, this.cols, this.data.slice()); }
  /**
   * A matrix from an array of equal-length rows.
   * @param {ArrayLike<ArrayLike<number>>} rows
   * @returns {Matrix}
   */
  static fromRows(rows) {
    const r = rows.length, c = r ? rows[0].length : 0;
    const m = new Matrix(r, c);
    for (let i = 0; i < r; i++) {
      if (rows[i].length !== c) { throw new MathError('row ' + i + ' has ' + rows[i].length + ' values, not ' + c); }
      const row = f64(rows[i], 'row ' + i);
      for (let j = 0; j < c; j++) { m.data[i * c + j] = row[j]; }
    }
    return m;
  }
  /**
   * The identity matrix.
   * @param {number} n
   * @returns {Matrix}
   */
  static identity(n) { const m = new Matrix(n, n); for (let i = 0; i < n; i++) { m.data[i * n + i] = 1; } return m; }
}

/**
 * A Matrix from a Matrix (returned as it is) or an array of rows.
 * @param {Matrix|ArrayLike<ArrayLike<number>>} a
 * @param {string} [name]
 * @returns {Matrix}
 */
export function asMatrix(a, name) {
  if (a instanceof Matrix) { return a; }
  if (a && typeof a.rows === 'number' && typeof a.cols === 'number' && a.data) { return new Matrix(a.rows, a.cols, a.data); }
  if (a && typeof a.length === 'number') { return Matrix.fromRows(a); }
  throw new MathError((name || 'the matrix') + ' must be a Matrix or an array of rows');
}

/**
 * The values sorted ascending in a new Float64Array (the input is not changed). NaN sorts last.
 * @param {ArrayLike<number>} x
 * @returns {Float64Array}
 */
export function sorted(x) {
  const s = Float64Array.from(f64(x, 'x'));
  s.sort();
  return s;
}

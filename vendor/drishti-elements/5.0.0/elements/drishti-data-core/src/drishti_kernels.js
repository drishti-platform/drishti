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
   answer. A filter is a bitmap per column (one bit per row) and the bitmaps are anded; a text column's test runs once per distinct word, not once per
   row. A sort is an index permutation (the data is never moved) over one typed key per column: a number's own value, or a word's rank among the
   column's distinct words; blanks are NaN and sort last either way, ties keep the rows' order. */

/** A bitmap of n bits (one 32-bit word per 32 rows). */
export class BitSet {
  /**
   * @param {number} n the rows
   * @param {boolean} [full] every bit set
   */
  constructor(n, full) {
    this.n = n;
    this.words = new Uint32Array((n + 31) >>> 5);
    if (full) { this.words.fill(0xFFFFFFFF); this.trim(); }
  }
  /** @private clears the bits past n in the last word */
  trim() { const r = this.n & 31; if (r && this.words.length) { this.words[this.words.length - 1] &= (1 << r) - 1; } }
  /**
   * Sets the bit of row i.
   * @param {number} i
   * @returns {void}
   */
  set(i) { this.words[i >>> 5] |= 1 << (i & 31); }
  /**
   * Whether the bit of row i is set.
   * @param {number} i
   * @returns {boolean}
   */
  has(i) { return (this.words[i >>> 5] & (1 << (i & 31))) !== 0; }
  /**
   * Keeps only the bits set in both.
   * @param {BitSet} o
   * @returns {BitSet} this
   */
  and(o) { const a = this.words, b = o.words; for (let i = 0; i < a.length; i++) { a[i] &= b[i]; } return this; }
  /**
   * How many bits are set.
   * @returns {number} how many bits are set
   */
  count() {
    let c = 0;
    for (let i = 0; i < this.words.length; i++) { let w = this.words[i]; w -= (w >>> 1) & 0x55555555; w = (w & 0x33333333) + ((w >>> 2) & 0x33333333); c += (((w + (w >>> 4)) & 0x0F0F0F0F) * 0x01010101) >>> 24; }
    return c;
  }
  /**
   * The numbers of the set bits, ascending.
   * @returns {Uint32Array} the numbers of the set bits, ascending
   */
  toIndex() {
    const out = new Uint32Array(this.count());
    let k = 0;
    for (let wi = 0; wi < this.words.length; wi++) {
      let w = this.words[wi];
      while (w !== 0) { const low = w & -w, bit = 31 - Math.clz32(low); out[k++] = (wi << 5) + bit; w ^= low; }
    }
    return out;
  }
}

/**
 * The rows of a vector whose value passes a test.
 * @param {Object} vec a vector of drishti_vectors.js
 * @param {function(*): boolean} test given a value (null for a null)
 * @returns {BitSet}
 */
export function columnBits(vec, test) {
  const n = vec.length, out = new BitSet(n), w = out.words;
  if (vec.kind === 'text') {
    const codes = vec.codes, pass = new Uint8Array(vec.dict.length);
    for (let d = 0; d < pass.length; d++) { pass[d] = test(vec.dict[d]) ? 1 : 0; }
    const blank = test(null);
    for (let i = 0; i < n; i++) { const c = codes[i]; if (c < 0 ? blank : pass[c] === 1) { w[i >>> 5] |= 1 << (i & 31); } }
  } else if (vec.kind === 'number') {
    const data = vec.data, nulls = vec.nulls, blank = test(null);
    for (let i = 0; i < n; i++) { if ((nulls !== null && nulls[i] === 1 ? blank : test(data[i]))) { w[i >>> 5] |= 1 << (i & 31); } }
  } else {
    for (let i = 0; i < n; i++) { if (test(vec.get(i))) { w[i >>> 5] |= 1 << (i & 31); } }
  }
  return out;
}

/**
 * One typed sort key per row for a vector: a number's value, a word's rank among the vector's distinct words under compare; NaN where blank.
 * @param {Object} vec
 * @param {function(*, *): number} compare the order of two non-blank values
 * @param {boolean} [numeric] read a text vector's words as numbers (+word) instead of ranking them
 * @returns {Float64Array}
 */
export function sortKeyOf(vec, compare, numeric) {
  const n = vec.length;
  if (vec.kind === 'number') {
    if (vec.data instanceof Float64Array && vec.nulls === null) { return vec.data; }
    const keys = new Float64Array(n);
    for (let i = 0; i < n; i++) { keys[i] = vec.nulls !== null && vec.nulls[i] === 1 ? NaN : vec.data[i]; }
    return keys;
  }
  if (vec.kind === 'text') {
    const dict = vec.dict, rank = new Float64Array(dict.length);
    if (numeric) { for (let d = 0; d < dict.length; d++) { rank[d] = dict[d] === '' ? NaN : +dict[d]; } }
    else {
      const order = Array.from({ length: dict.length }, (_, d) => d).filter((d) => dict[d] !== '').sort((a, b) => compare(dict[a], dict[b]));
      for (let r = 0, k = 0; r < order.length; r++) { if (r > 0 && compare(dict[order[r - 1]], dict[order[r]]) !== 0) { k++; } rank[order[r]] = k; }
      for (let d = 0; d < dict.length; d++) { if (dict[d] === '') { rank[d] = NaN; } }
    }
    const keys = new Float64Array(n), codes = vec.codes;
    for (let i = 0; i < n; i++) { const c = codes[i]; keys[i] = c < 0 ? NaN : rank[c]; }
    return keys;
  }
  if (vec.kind === 'boolean') {
    const keys = new Float64Array(n);
    for (let i = 0; i < n; i++) { const b = vec.bits[i]; keys[i] = b === 2 ? NaN : b; }
    return keys;
  }
  return null;
}

/**
 * Sorts row numbers in place by typed keys: blanks (NaN) last whichever way, ties in the rows' order.
 * @param {Uint32Array} idx the rows to order
 * @param {Float64Array[]} keys one per sort column, indexed by row number
 * @param {number[]} dirs 1 ascending, -1 descending, one per key
 * @returns {Uint32Array} idx
 */
export function sortIndex(idx, keys, dirs) {
  const n = keys.length;
  if (n === 1) {
    const k = keys[0], dir = dirs[0];
    return idx.sort((a, b) => {
      const x = k[a], y = k[b];
      if (x !== x || y !== y) { if (x !== x && y !== y) { return a - b; } return x !== x ? 1 : -1; }
      return x !== y ? (x - y) * dir : a - b;
    });
  }
  return idx.sort((a, b) => {
    for (let j = 0; j < n; j++) {
      const x = keys[j][a], y = keys[j][b];
      if (x !== x || y !== y) { if (x !== x && y !== y) { continue; } return x !== x ? 1 : -1; }
      if (x !== y) { return (x - y) * dirs[j]; }
    }
    return a - b;
  });
}

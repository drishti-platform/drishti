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
/* drishti-math, statistics: moments, quantiles under the nine rules of Hyndman and Fan, ranks, covariance and correlation, weighted
   moments and histograms. The definitions are drishti-math's (the server's maths): the same names, the same divisors, the same
   NaN and empty-input rules; the shared test vectors are written from its implementation. */
import { MathError, f64, refuseNaN, refuseEmpty, sameLength, integer, required, sum, Kahan, Matrix, asMatrix, sorted } from './drishti_math-core.js';

/** The quantile rules, R1 to R9 (Hyndman and Fan 1996, as R's `quantile(type = )`): `[a, b, discrete]`. */
const RULES = {
  R1: [0, 0, 1], R2: [0, 0, 2], R3: [0, 0, 3], R4: [0, 1, 0], R5: [0.5, 0.5, 0], R6: [0, 0, 0], R7: [1, 1, 0], R8: [1 / 3, 1 / 3, 0], R9: [3 / 8, 3 / 8, 0]
};
const FUZZ = 4 * Number.EPSILON;

/** The names of the quantile rules. */
export const QUANTILE_RULES = Object.freeze(Object.keys(RULES));

/** @private the central sums of the values: count, mean, m2, m3, m4 (about the first value, so a large mean costs no digits; compensated) */
function central(x) {
  const n = x.length, shift = Number.isFinite(x[0]) ? x[0] : 0;
  const k0 = new Kahan();
  for (let i = 0; i < n; i++) { k0.add(x[i] - shift); }
  let m = k0.value() / n;
  if (!Number.isFinite(m)) { return { n, mean: m + shift, m2: NaN, m3: NaN, m4: NaN }; }
  const k1 = new Kahan();
  for (let i = 0; i < n; i++) { k1.add(x[i] - shift - m); }
  m += k1.value() / n;
  const s2 = new Kahan(), s3 = new Kahan(), s4 = new Kahan();
  for (let i = 0; i < n; i++) { const d = x[i] - shift - m, d2 = d * d; s2.add(d2); s3.add(d2 * d); s4.add(d2 * d2); }
  return { n, mean: m + shift, m2: s2.value(), m3: s3.value(), m4: s4.value() };
}

/**
 * Every descriptive figure of the values: count, mean, min, max, the sample and population variances, and the sample (G1, G2) and population
 * (g1, g2) skewness and excess kurtosis. No values: count 0 and NaN for the rest; any NaN: NaN for every figure but the count.
 * @param {ArrayLike<number>} x
 * @returns {{count: number, mean: number, min: number, max: number, sampleVariance: number, populationVariance: number, sampleSkewness: number,
 *   sampleExcessKurtosis: number, populationSkewness: number, populationExcessKurtosis: number}}
 */
export function summary(x) {
  x = f64(x, 'x');
  const n = x.length, q = NaN;
  const nan = { count: n, mean: q, min: q, max: q, sampleVariance: q, populationVariance: q, sampleSkewness: q, sampleExcessKurtosis: q, populationSkewness: q, populationExcessKurtosis: q };
  if (n === 0) { return nan; }
  let lo = Infinity, hi = -Infinity;
  for (let i = 0; i < n; i++) { const v = x[i]; if (v !== v) { return nan; } if (v < lo) { lo = v; } if (v > hi) { hi = v; } }
  const c = central(x);
  let g1 = NaN, g2 = NaN;
  if (c.m2 > 0 && n > 1) { g1 = Math.sqrt(n) * c.m3 / Math.pow(c.m2, 1.5); g2 = n * c.m4 / (c.m2 * c.m2) - 3; }
  return {
    count: n, mean: c.mean, min: lo, max: hi,
    sampleVariance: n > 1 ? c.m2 / (n - 1) : NaN, populationVariance: c.m2 / n,
    sampleSkewness: n > 2 ? g1 * Math.sqrt(n * (n - 1)) / (n - 2) : NaN,
    sampleExcessKurtosis: n > 3 ? (n - 1) / ((n - 2) * (n - 3)) * ((n + 1) * g2 + 6) : NaN,
    populationSkewness: g1, populationExcessKurtosis: g2
  };
}

/**
 * The arithmetic mean; NaN for no values or when any value is NaN.
 * @param {ArrayLike<number>} x
 * @returns {number}
 */
export function mean(x) { return summary(x).mean; }

/**
 * The variance with divisor `n - ddof` (1 the sample variance, 0 the population variance); NaN when `n <= ddof` or a value is NaN.
 * @param {ArrayLike<number>} x
 * @param {number} ddof
 * @returns {number}
 */
export function variance(x, ddof) {
  integer(ddof, 'ddof', 0);
  const s = summary(x);
  if (s.count <= ddof) { return NaN; }
  if (ddof === 0) { return s.populationVariance; }
  return ddof === 1 ? s.sampleVariance : s.populationVariance * s.count / (s.count - ddof);
}

/**
 * The standard deviation, the square root of `variance`.
 * @param {ArrayLike<number>} x
 * @param {number} ddof
 * @returns {number}
 */
export function stdDev(x, ddof) { return Math.sqrt(variance(x, ddof)); }

/** The bias forms of the shape statistics (the server's Bias). */
export const BIAS = Object.freeze(['SAMPLE', 'POPULATION']);

/** @private true for SAMPLE */
function bias(b) { return required(b, BIAS, 'bias') === 'SAMPLE'; }

/**
 * The skewness: 'SAMPLE' is the adjusted G1 (NaN below three values), 'POPULATION' the moment form g1; NaN for zero variance.
 * @param {ArrayLike<number>} x
 * @param {'SAMPLE'|'POPULATION'} b
 * @returns {number}
 */
export function skewness(x, b) { const s = summary(x); return bias(b) ? s.sampleSkewness : s.populationSkewness; }

/**
 * The excess kurtosis (0 for a normal distribution): 'SAMPLE' is G2 (NaN below four values), 'POPULATION' g2; NaN for zero variance.
 * @param {ArrayLike<number>} x
 * @param {'SAMPLE'|'POPULATION'} b
 * @returns {number}
 */
export function excessKurtosis(x, b) { const s = summary(x); return bias(b) ? s.sampleExcessKurtosis : s.populationExcessKurtosis; }

/**
 * The smallest value; NaN if any value is NaN. No values: a MathError.
 * @param {ArrayLike<number>} x
 * @returns {number}
 */
export function min(x) {
  x = f64(x, 'x'); refuseEmpty(x, 'the minimum');
  let m = Infinity;
  for (let i = 0; i < x.length; i++) { const v = x[i]; if (v !== v) { return NaN; } if (v < m) { m = v; } }
  return m;
}

/**
 * The largest value; NaN if any value is NaN. No values: a MathError.
 * @param {ArrayLike<number>} x
 * @returns {number}
 */
export function max(x) {
  x = f64(x, 'x'); refuseEmpty(x, 'the maximum');
  let m = -Infinity;
  for (let i = 0; i < x.length; i++) { const v = x[i]; if (v !== v) { return NaN; } if (v > m) { m = v; } }
  return m;
}

/** @private the order statistic position and blend of a quantile */
function plan(n, p, rule) {
  const r = RULES[rule];
  if (!r) { throw new MathError('unknown quantile rule ' + rule + ' (R1 to R9)'); }
  if (n < 1) { throw new MathError('a quantile needs at least one value'); }
  if (!(p >= 0 && p <= 1)) { throw new MathError('the probability must lie in [0, 1]: ' + p); }
  if (r[2] !== 0) {
    const nppm = rule === 'R3' ? n * p - 0.5 : n * p;
    const j = Math.floor(nppm + FUZZ);
    let h;
    if (r[2] === 1) { h = nppm > j ? 1 : 0; } else if (r[2] === 2) { h = ((nppm > j ? 1 : 0) + 1) / 2; } else { h = (nppm !== j || (j & 1) === 1) ? 1 : 0; }
    return [j, h];
  }
  const nppm = r[0] + p * (n + 1 - r[0] - r[1]);
  const j = Math.floor(nppm + FUZZ);
  let h = nppm - j;
  if (Math.abs(h) < FUZZ) { h = 0; }
  return [j, h];
}

/** @private blends the order statistics k = j and j + 1 (1-based) of sorted values */
function blend(pl, s) {
  const n = s.length;
  const lo = Math.min(Math.max(pl[0], 1), n), hi = Math.min(Math.max(pl[0] + 1, 1), n), h = pl[1];
  if (h === 0 || lo === hi) { return s[lo - 1]; }
  if (h === 1) { return s[hi - 1]; }
  const a = s[lo - 1], b = s[hi - 1];
  return a === b ? a : (1 - h) * a + h * b;
}

/**
 * The quantile of `p` (0..1) under a rule of Hyndman and Fan (named, no default): 'R7' (R, NumPy and PERCENTILE.INC), 'R1' (the inverse of the
 * empirical distribution: the k-th worst scenario), 'R6' (PERCENTILE.EXC), 'R8' (median-unbiased) and the others. No values, a probability outside
 * [0, 1] or any NaN: a MathError.
 * @param {ArrayLike<number>} x
 * @param {number} p
 * @param {string} rule
 * @returns {number}
 */
export function quantile(x, p, rule) {
  x = f64(x, 'x');
  const pl = plan(x.length, p, rule);
  refuseNaN(x, 'a quantile');
  return blend(pl, sorted(x));
}

/**
 * Several quantiles of the same values, from one sort.
 * @param {ArrayLike<number>} x
 * @param {ArrayLike<number>} ps
 * @param {string} rule
 * @returns {Float64Array}
 */
export function quantiles(x, ps, rule) {
  x = f64(x, 'x'); ps = f64(ps, 'ps');
  refuseNaN(x, 'a quantile');
  const s = sorted(x), out = new Float64Array(ps.length);
  for (let i = 0; i < ps.length; i++) { out[i] = blend(plan(s.length, ps[i], rule), s); }
  return out;
}

/**
 * The quantile of values already sorted ascending (the order is trusted, not checked): O(1).
 * @param {ArrayLike<number>} s
 * @param {number} p
 * @param {string} rule
 * @returns {number}
 */
export function quantileSorted(s, p, rule) { return blend(plan(s.length, p, rule), s); }

/**
 * The median: the quantile of 0.5 under R7 (the mean of the two middle values for an even count).
 * @param {ArrayLike<number>} x
 * @returns {number}
 */
export function median(x) { return quantile(x, 0.5, 'R7'); }

/** @private the means and centred cross sums of two vectors */
function centred(x, y) {
  x = f64(x, 'x'); y = f64(y, 'y'); sameLength(x, y);
  const n = x.length, mx = sum(x) / n, my = sum(y) / n;
  const sxy = new Kahan(), sxx = new Kahan(), syy = new Kahan();
  for (let i = 0; i < n; i++) { const dx = x[i] - mx, dy = y[i] - my; sxy.add(dx * dy); sxx.add(dx * dx); syy.add(dy * dy); }
  return [n, sxy.value(), sxx.value(), syy.value()];
}

/**
 * The covariance with divisor `n - ddof`; NaN when the divisor is not positive.
 * @param {ArrayLike<number>} x
 * @param {ArrayLike<number>} y
 * @param {number} ddof
 * @returns {number}
 */
export function covariance(x, y, ddof) {
  integer(ddof, 'ddof', 0);
  const t = centred(x, y), div = t[0] - ddof;
  return div > 0 ? t[1] / div : NaN;
}

/**
 * The Pearson correlation, clamped to [-1, 1]; NaN for fewer than two values or a constant vector.
 * @param {ArrayLike<number>} x
 * @param {ArrayLike<number>} y
 * @returns {number}
 */
export function correlation(x, y) {
  const t = centred(x, y);
  if (t[0] < 2 || !(t[2] > 0) || !(t[3] > 0)) { return NaN; }
  return Math.max(-1, Math.min(1, t[1] / Math.sqrt(t[2] * t[3])));
}

/**
 * The covariance matrix of the columns of `data` (rows are observations), divisor `rows - ddof`; symmetric by construction.
 * @param {Matrix|ArrayLike<ArrayLike<number>>} data
 * @param {number} ddof
 * @returns {Matrix}
 */
export function covarianceMatrix(data, ddof) {
  const d = asMatrix(data, 'data'), k = d.cols, out = new Matrix(k, k), cols = [];
  for (let j = 0; j < k; j++) { cols.push(d.column(j)); }
  for (let i = 0; i < k; i++) { for (let j = i; j < k; j++) { const c = covariance(cols[i], cols[j], ddof); out.set(i, j, c); out.set(j, i, c); } }
  return out;
}

/**
 * The correlation matrix of the columns of `data`: unit diagonal, entries in [-1, 1] (NaN where a column is constant).
 * @param {Matrix|ArrayLike<ArrayLike<number>>} data
 * @returns {Matrix}
 */
export function correlationMatrix(data) {
  const d = asMatrix(data, 'data'), k = d.cols, out = new Matrix(k, k), cols = [];
  for (let j = 0; j < k; j++) { cols.push(d.column(j)); }
  for (let i = 0; i < k; i++) {
    out.set(i, i, d.rows >= 2 && variance(cols[i], 0) > 0 ? 1 : NaN);
    for (let j = i + 1; j < k; j++) { const c = correlation(cols[i], cols[j]); out.set(i, j, c); out.set(j, i, c); }
  }
  return out;
}

/** The tie rules of rank (the server's TieRule). */
export const TIES = Object.freeze(['AVERAGE', 'MIN', 'MAX']);

/**
 * The rank of each value, 1 for the smallest; ties by the rule: 'AVERAGE', 'MIN' or 'MAX'. NaN: a MathError.
 * @param {ArrayLike<number>} x
 * @param {'AVERAGE'|'MIN'|'MAX'} ties
 * @returns {Float64Array}
 */
export function rank(x, ties) {
  required(ties, TIES, 'ties');
  x = f64(x, 'x'); refuseNaN(x, 'a rank');
  const n = x.length, idx = new Array(n);
  for (let i = 0; i < n; i++) { idx[i] = i; }
  idx.sort((a, b) => x[a] - x[b] || a - b);
  const r = new Float64Array(n);
  for (let i = 0; i < n;) {
    let j = i + 1;
    while (j < n && x[idx[j]] === x[idx[i]]) { j++; }
    const v = ties === 'MIN' ? i + 1 : ties === 'MAX' ? j : (i + 1 + j) / 2;
    for (let k = i; k < j; k++) { r[idx[k]] = v; }
    i = j;
  }
  return r;
}

/**
 * The Spearman rank correlation: the Pearson correlation of the average ranks.
 * @param {ArrayLike<number>} x
 * @param {ArrayLike<number>} y
 * @returns {number}
 */
export function spearman(x, y) { return correlation(rank(x, 'AVERAGE'), rank(y, 'AVERAGE')); }

/**
 * A histogram of `bins` equal-width bins over [lo, hi] (NaN for either takes the values' own minimum or maximum): counts[i] holds the values in
 * edges[i] <= v < edges[i + 1], the last bin also holding hi; values outside the range are not counted (outside says how many). NaN in the values: a
 * MathError. A single repeated value with no range given gets [v - 0.5, v + 0.5]; with one bound
 * given and equal to the data's, the other is set 1 beyond it (a given bound is never changed). No server twin.
 * @example histogram([1, 2, 2, 3, 9], 4, 0, 8)   // → {edges: [0, 2, 4, 6, 8], counts: [1, 3, 0, 0], outside: 1}
 * @param {ArrayLike<number>} x
 * @param {number} bins at least 1
 * @param {number} lo NaN for the minimum
 * @param {number} hi NaN for the maximum
 * @returns {{edges: Float64Array, counts: Float64Array, outside: number}}
 */
export function histogram(x, bins, lo, hi) {
  x = f64(x, 'x'); refuseNaN(x, 'a histogram'); integer(bins, 'bins', 1);
  if (typeof lo !== 'number' || typeof hi !== 'number') { throw new MathError('lo and hi must be numbers (NaN for the data range): ' + lo + ', ' + hi); }
  const own = lo !== lo || hi !== hi;
  if (own && x.length === 0) { throw new MathError('a histogram of no values needs lo and hi'); }
  const given = { lo: lo === lo, hi: hi === hi };
  if (lo !== lo) { lo = min(x); }
  if (hi !== hi) { hi = max(x); }
  if (!Number.isFinite(lo) || !Number.isFinite(hi) || hi < lo) { throw new MathError('the histogram range must be finite with lo <= hi: ' + lo + ', ' + hi); }
  if (lo === hi) { if (!own) { throw new MathError('the histogram range is empty: ' + lo); } if (given.lo) { hi += 1; } else if (given.hi) { lo -= 1; } else { lo -= 0.5; hi += 0.5; } }
  const huge = !Number.isFinite(hi - lo), w = huge ? hi / bins - lo / bins : (hi - lo) / bins;   // huge: bounds of opposite sign near the largest number
  const edges = new Float64Array(bins + 1), counts = new Float64Array(bins);
  for (let i = 0; i <= bins; i++) { edges[i] = i === bins ? hi : huge ? lo * (1 - i / bins) + hi * (i / bins) : lo + i * w; }
  let outside = 0;
  for (let i = 0; i < x.length; i++) {
    const v = x[i];
    if (v < lo || v > hi) { outside++; continue; }
    let b = v === hi ? bins - 1 : Math.min(bins - 1, Math.floor(huge ? v / w - lo / w : (v - lo) / w));
    while (b > 0 && v < edges[b]) { b--; }
    while (b < bins - 1 && v >= edges[b + 1]) { b++; }
    counts[b]++;
  }
  return Object.freeze({ edges, counts, outside });
}

/** The weight kinds of weightedVariance (the server's WeightKind). */
export const WEIGHT_KINDS = Object.freeze(['FREQUENCY', 'RELIABILITY']);

/** @private sums of w, w x, w^2 and w (x - c)^2 */
function weighted(x, w, c) {
  x = f64(x, 'x'); w = f64(w, 'w'); sameLength(x, w);
  const sw = new Kahan(), swx = new Kahan(), sww = new Kahan(), swd = new Kahan();
  for (let i = 0; i < x.length; i++) {
    if (w[i] < 0) { throw new MathError('a weight must not be negative (index ' + i + ' is ' + w[i] + ')'); }
    const d = x[i] - c; sw.add(w[i]); swx.add(w[i] * x[i]); sww.add(w[i] * w[i]); swd.add(w[i] * d * d);
  }
  return [sw.value(), swx.value(), sww.value(), swd.value()];
}

/**
 * The weighted mean sum(w x) / sum(w); NaN when the weights sum to zero. Weights must not be negative.
 * @param {ArrayLike<number>} x
 * @param {ArrayLike<number>} w
 * @returns {number}
 */
export function weightedMean(x, w) { const t = weighted(x, w, 0); return t[1] / t[0]; }

/**
 * The weighted variance about the weighted mean: 'FREQUENCY' divides by sum(w) - ddof, 'RELIABILITY' by sum(w) - sum(w^2) / sum(w) (ddof
 * ignored); NaN when the divisor is not positive.
 * @param {ArrayLike<number>} x
 * @param {ArrayLike<number>} w
 * @param {'FREQUENCY'|'RELIABILITY'} kind
 * @param {number} ddof
 * @returns {number}
 */
export function weightedVariance(x, w, kind, ddof) {
  required(kind, WEIGHT_KINDS, 'kind'); integer(ddof, 'ddof', 0);
  const t = weighted(x, w, 0), m = t[1] / t[0], u = weighted(x, w, m);
  const div = kind === 'FREQUENCY' ? t[0] - ddof : t[0] - t[2] / t[0];
  return div > 0 ? u[3] / div : NaN;
}

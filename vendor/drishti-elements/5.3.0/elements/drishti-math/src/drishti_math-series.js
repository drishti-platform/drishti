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
/* drishti-math, time series: EWMA and the EWMA variance, differences, rolling windows and the interpolating curve, as drishti-math has them
   (the same arguments, lengths and errors); and, with no server twin (each says so), relative and log changes, cumulative sums and returns, drawdown and
   resampling, whose definitions are written on each function. */
import { MathError, f64, sameLength, required, Kahan } from './drishti_math-core.js';

/** @private refuses a value that is not finite */
function finite(x, what) {
  for (let i = 0; i < x.length; i++) { if (!Number.isFinite(x[i])) { throw new MathError((what || 'the series') + ' has a value that is not finite at index ' + i); } }
}

/**
 * The exponentially weighted moving average: s[0] = x[0], s[t] = alpha x[t] + (1 - alpha) s[t - 1]; 0 < alpha <= 1. A NaN propagates.
 * @param {ArrayLike<number>} x
 * @param {number} alpha
 * @returns {Float64Array}
 */
export function ewma(x, alpha) {
  if (!(alpha > 0 && alpha <= 1)) { throw new MathError('alpha must be in (0, 1]: ' + alpha); }
  x = f64(x, 'x');
  const s = new Float64Array(x.length);
  for (let t = 0; t < x.length; t++) { s[t] = t === 0 ? x[0] : alpha * x[t] + (1 - alpha) * s[t - 1]; }
  return s;
}

/**
 * The EWMA variance of returns: h[0] = initial, h[t + 1] = lambda h[t] + (1 - lambda) r[t]^2, so n + 1 values; 0 <= lambda < 1. An initial
 * of NaN starts from the mean square of the first min(n, 30) returns.
 * @param {ArrayLike<number>} returns
 * @param {number} lambda e.g. 0.94
 * @param {number} initial the first variance, or NaN
 * @returns {Float64Array}
 */
export function ewmaVariance(returns, lambda, initial) {
  if (!(lambda >= 0 && lambda < 1)) { throw new MathError('lambda must be in [0, 1): ' + lambda); }
  if (typeof initial !== 'number') { throw new MathError('initial must be a number (NaN to start from the first returns): ' + initial); }
  const r = f64(returns, 'returns'), n = r.length;
  let h0 = initial;
  if (h0 !== h0) { const m = Math.min(n, 30); let s = 0; for (let i = 0; i < m; i++) { s += r[i] * r[i]; } h0 = m === 0 ? NaN : s / m; }
  const h = new Float64Array(n + 1);
  h[0] = h0;
  for (let t = 0; t < n; t++) { h[t + 1] = lambda * h[t] + (1 - lambda) * r[t] * r[t]; }
  return h;
}

/**
 * The lag-`lag` difference applied `order` times: each pass gives x[i + lag] - x[i], `lag` values shorter.
 * @param {ArrayLike<number>} x
 * @param {number} lag at least 1
 * @param {number} order not negative
 * @returns {Float64Array}
 */
export function difference(x, lag, order) {
  if (!Number.isInteger(lag) || lag < 1 || !Number.isInteger(order) || order < 0) { throw new MathError('lag must be at least 1 and order not negative: ' + lag + ', ' + order); }
  const a = Float64Array.from(f64(x, 'x'));
  let len = a.length;
  for (let o = 0; o < order; o++) { len = Math.max(0, len - lag); for (let i = 0; i < len; i++) { a[i] = a[i + lag] - a[i]; } }
  return a.slice(0, len);
}

/** @private checks a window */
function window(n, w) {
  if (!Number.isInteger(w) || w < 1 || w > n) { throw new MathError('the window must be between 1 and the series length ' + n + ': ' + w); }
}

/**
 * The mean of each full window of w values: n - w + 1 values (the first is the mean of x[0..w-1]). Values must be finite.
 * @param {ArrayLike<number>} x
 * @param {number} w
 * @returns {Float64Array}
 */
export function rollingMean(x, w) {
  x = f64(x, 'x'); window(x.length, w); finite(x);
  const m = x.length - w + 1, out = new Float64Array(m);
  let s = 0;
  for (let i = 0; i < m; i++) {
    if (i % w === 0) { s = 0; for (let k = 0; k < w; k++) { s += x[i + k]; } } else { s += x[i + w - 1] - x[i - 1]; }
    out[i] = s / w;
  }
  return out;
}

/**
 * The variance of each full window of w values, divisor w - ddof (0 <= ddof < w): n - w + 1 values. Values must be finite.
 * @param {ArrayLike<number>} x
 * @param {number} w
 * @param {number} ddof
 * @returns {Float64Array}
 */
export function rollingVariance(x, w, ddof) {
  x = f64(x, 'x'); window(x.length, w);
  if (!Number.isInteger(ddof) || ddof < 0 || ddof >= w) { throw new MathError('ddof must be in [0, w): ' + ddof); }
  finite(x);
  const m = x.length - w + 1, out = new Float64Array(m);
  let ref = 0, mean = 0, m2 = 0;
  for (let i = 0; i < m; i++) {
    if (i % w === 0) {
      ref = x[i]; mean = 0;
      for (let k = 0; k < w; k++) { mean += x[i + k] - ref; }
      mean /= w; m2 = 0;
      for (let k = 0; k < w; k++) { const d = x[i + k] - ref - mean; m2 += d * d; }
    } else {
      const add = x[i + w - 1] - ref, rem = x[i - 1] - ref, nm = mean + (add - rem) / w;
      m2 += (add - rem) * (add - nm + rem - mean);
      mean = nm;
    }
    out[i] = Math.max(m2, 0) / (w - ddof);
  }
  return out;
}

/** @private the extreme of each window by a monotone queue: O(n) */
function rollingExtreme(x, w, better) {
  x = f64(x, 'x'); window(x.length, w); finite(x);
  const n = x.length, out = new Float64Array(n - w + 1), q = new Int32Array(n);
  let head = 0, tail = 0;
  for (let i = 0; i < n; i++) {
    while (tail > head && !better(x[q[tail - 1]], x[i])) { tail--; }
    q[tail++] = i;
    if (q[head] <= i - w) { head++; }
    if (i >= w - 1) { out[i - w + 1] = x[q[head]]; }
  }
  return out;
}

/**
 * The largest value of each full window: n - w + 1 values. Values must be finite.
 * @param {ArrayLike<number>} x
 * @param {number} w
 * @returns {Float64Array}
 */
export function rollingMax(x, w) { return rollingExtreme(x, w, (a, b) => a > b); }

/**
 * The smallest value of each full window: n - w + 1 values. Values must be finite.
 * @param {ArrayLike<number>} x
 * @param {number} w
 * @returns {Float64Array}
 */
export function rollingMin(x, w) { return rollingExtreme(x, w, (a, b) => a < b); }

/** @private checks that every value of a change is positive and finite */
function positiveValues(x) {
  x = f64(x, 'values');
  for (let i = 0; i < x.length; i++) { if (!(x[i] > 0) || !Number.isFinite(x[i])) { throw new MathError('a change needs positive finite values (index ' + i + ' is ' + x[i] + ')'); } }
  return x;
}

/**
 * Relative changes of a series: r[i] = values[i + 1] / values[i] - 1 (n - 1 values). Values must be positive and finite. No server twin.
 * @example relativeChanges([100, 110, 99])   // → [0.1, -0.1]
 * @param {ArrayLike<number>} values
 * @returns {Float64Array}
 */
export function relativeChanges(values) {
  values = positiveValues(values);
  const out = new Float64Array(Math.max(0, values.length - 1));
  for (let i = 0; i < out.length; i++) { out[i] = (values[i + 1] - values[i]) / values[i]; }
  return out;
}

/**
 * Log changes of a series: r[i] = ln(values[i + 1] / values[i]) (n - 1 values). Values must be positive and finite. No server twin.
 * @example logChanges([100, 110, 99])   // → [0.09531017980432493, -0.10536051565782628]
 * @param {ArrayLike<number>} values
 * @returns {Float64Array}
 */
export function logChanges(values) {
  values = positiveValues(values);
  const out = new Float64Array(Math.max(0, values.length - 1));
  for (let i = 0; i < out.length; i++) { out[i] = Math.log(values[i + 1] / values[i]); }
  return out;
}

/**
 * The running compensated sum: c[i] = x[0] + ... + x[i]; a NaN makes every later value NaN. No server twin.
 * @example cumulativeSum([1, 2, 3, -4])   // → [1, 3, 6, 2]
 * @param {ArrayLike<number>} x
 * @returns {Float64Array}
 */
export function cumulativeSum(x) {
  x = f64(x, 'x');
  const out = new Float64Array(x.length), k = new Kahan();
  for (let i = 0; i < x.length; i++) { k.add(x[i]); out[i] = k.value(); }
  return out;
}

/**
 * The cumulative return of simple returns: c[i] = (1 + r[0]) ... (1 + r[i]) - 1 (a return of -1 ends at -1; below -1 is refused). Values must
 * be finite. No server twin.
 * @example cumulativeReturns([0.1, -0.1, 0.05])   // → [0.1, -0.01, 0.0395]
 * @param {ArrayLike<number>} r
 * @returns {Float64Array}
 */
export function cumulativeReturns(r) {
  r = f64(r, 'returns'); finite(r, 'the returns');
  const out = new Float64Array(r.length), k = new Kahan();
  for (let i = 0; i < r.length; i++) {
    if (r[i] === -1) { out.fill(-1, i); return out; }
    if (r[i] < -1) { throw new MathError('a simple return below -100% at index ' + i + ': ' + r[i]); }
    k.add(Math.log1p(r[i])); out[i] = Math.expm1(k.value());
  }
  return out;
}

/**
 * The drawdown of a series of positive values (a price, a wealth index): dd[i] = x[i] / max(x[0..i]) - 1 (0 at a new high); with absolute true
 * (any sign, a cumulative P&L) dd[i] = x[i] - max(x[0..i]). Also the maximum drawdown (the most negative, 0 when none) and the indexes of its
 * peak and trough (-1 when none). Values must be finite. No server twin.
 * @example drawdown([100, 120, 90, 130], false)   // → {drawdown: [0, 0, -0.25, 0], maxDrawdown: -0.25, peak: 1, trough: 2}
 * @example drawdown([0, 5, -3, 2], true)   // → {drawdown: [0, 0, -8, -3], maxDrawdown: -8, peak: 1, trough: 2} (a cumulative P&L)
 * @param {ArrayLike<number>} x
 * @param {boolean} absolute
 * @returns {{drawdown: Float64Array, maxDrawdown: number, peak: number, trough: number}}
 */
export function drawdown(x, absolute) {
  x = f64(x, 'x'); finite(x);
  if (typeof absolute !== 'boolean') { throw new MathError('absolute must be true or false: ' + absolute); }
  if (!absolute) { for (let i = 0; i < x.length; i++) { if (!(x[i] > 0)) { throw new MathError('a relative drawdown needs positive values (index ' + i + ' is ' + x[i] + ')'); } } }
  const dd = new Float64Array(x.length);
  let hi = -Infinity, hiAt = -1, worst = 0, peak = -1, trough = -1;
  for (let i = 0; i < x.length; i++) {
    if (x[i] > hi) { hi = x[i]; hiAt = i; }
    dd[i] = absolute ? x[i] - hi : x[i] / hi - 1;
    if (dd[i] < worst) { worst = dd[i]; peak = hiAt; trough = i; }
  }
  return Object.freeze({ drawdown: dd, maxDrawdown: worst, peak, trough });
}

/** The kinds of interpolation of curve (the server's InterpolationKind). */
export const INTERPOLATION_KINDS = Object.freeze(['LINEAR', 'LOG_LINEAR', 'NATURAL_CUBIC', 'NOT_A_KNOT_CUBIC', 'MONOTONE_CUBIC']);
/** What a curve does outside its nodes (the server's Extrapolation). */
export const EXTRAPOLATIONS = Object.freeze(['ERROR', 'FLAT', 'LINEAR']);

/** @private the tridiagonal solve (Thomas) */
function thomas(lo, di, up, rhs) {
  const k = di.length, cp = new Float64Array(k), dp = new Float64Array(k), x = new Float64Array(k);
  cp[0] = up[0] / di[0]; dp[0] = rhs[0] / di[0];
  for (let i = 1; i < k; i++) { const den = di[i] - lo[i] * cp[i - 1]; cp[i] = up[i] / den; dp[i] = (rhs[i] - lo[i] * dp[i - 1]) / den; }
  x[k - 1] = dp[k - 1];
  for (let i = k - 2; i >= 0; i--) { x[i] = dp[i] - cp[i] * x[i + 1]; }
  return x;
}

/** @private the spline's second derivatives at the nodes */
function secondDerivatives(h, delta, notAKnot) {
  const n = h.length + 1, m = new Float64Array(n);
  if (notAKnot && n === 3) { m.fill(2 * (delta[1] - delta[0]) / (h[0] + h[1])); return m; }
  const k = n - 2, lo = new Float64Array(k), di = new Float64Array(k), up = new Float64Array(k), rhs = new Float64Array(k);
  for (let i = 1; i <= k; i++) { lo[i - 1] = h[i - 1]; di[i - 1] = 2 * (h[i - 1] + h[i]); up[i - 1] = h[i]; rhs[i - 1] = 6 * (delta[i] - delta[i - 1]); }
  if (!notAKnot) { m.set(thomas(lo, di, up, rhs), 1); return m; }
  di[0] += h[0] * (1 + h[0] / h[1]);
  up[0] -= h[0] * h[0] / h[1];
  const hl = h[n - 2], hp = h[n - 3];
  di[k - 1] += hl * (1 + hl / hp);
  lo[k - 1] -= hl * hl / hp;
  m.set(thomas(lo, di, up, rhs), 1);
  m[0] = m[1] * (1 + h[0] / h[1]) - m[2] * h[0] / h[1];
  m[n - 1] = m[n - 2] * (1 + hl / hp) - m[n - 3] * hl / hp;
  return m;
}

/** @private the end slope of the monotone cubic */
function pchipEnd(h0, h1, d0, d1) {
  const s = ((2 * h0 + h1) * d0 - h0 * d1) / (h0 + h1);
  if (Math.sign(s) !== Math.sign(d0)) { return 0; }
  if (Math.sign(d0) !== Math.sign(d1) && Math.abs(s) > 3 * Math.abs(d0)) { return 3 * d0; }
  return s;
}

/** @private the slopes of the monotone cubic (Fritsch and Butland) */
function pchipSlopes(h, delta) {
  const n = h.length + 1, s = new Float64Array(n);
  for (let k = 1; k < n - 1; k++) {
    if (delta[k - 1] * delta[k] > 0) { const w1 = 2 * h[k] + h[k - 1], w2 = h[k] + 2 * h[k - 1]; s[k] = (w1 + w2) / (w1 / delta[k - 1] + w2 / delta[k]); }
  }
  s[0] = pchipEnd(h[0], h[1], delta[0], delta[1]);
  s[n - 1] = pchipEnd(h[n - 2], h[n - 3], delta[n - 2], delta[n - 3]);
  return s;
}

/** An interpolating curve through nodes, made by curve(). */
export class Curve {
  /** @private */
  constructor(xs, ys, a, b, c, d, kind, extrapolation) {
    this.xs = xs; this.ys = ys; this.a = a; this.b = b; this.c = c; this.d = d; this.kind = kind; this.extrapolation = extrapolation; this.log = kind === 'LOG_LINEAR';
  }

  /** @private */
  check(x) {
    if (typeof x !== 'number' || x !== x) { throw new MathError('the argument is not a number: ' + x); }
    const xs = this.xs;
    if (this.extrapolation === 'ERROR' && (x < xs[0] || x > xs[xs.length - 1])) { throw new MathError('x = ' + x + ' is outside the nodes [' + xs[0] + ', ' + xs[xs.length - 1] + '] and extrapolation is not allowed'); }
  }

  /** @private the segment holding x */
  segment(x) {
    let lo = 0, hi = this.xs.length - 2;
    while (lo < hi) { const mid = (lo + hi + 1) >>> 1; if (this.xs[mid] <= x) { lo = mid; } else { hi = mid - 1; } }
    return lo;
  }

  /** @private */
  edgeSlope(left) {
    const n = this.xs.length;
    if (this.log) { const s = left ? 0 : n - 2; return this.b[s] * this.ys[left ? 0 : n - 1]; }
    if (left) { return this.b[0]; }
    const h = this.xs[n - 1] - this.xs[n - 2];
    return this.b[n - 2] + h * (2 * this.c[n - 2] + 3 * h * this.d[n - 2]);
  }

  /**
   * The interpolated value at x.
   * @param {number} x
   * @returns {number}
   */
  value(x) {
    this.check(x);
    const xs = this.xs, n = xs.length;
    if (x < xs[0] || x > xs[n - 1]) {
      const left = x < xs[0], edge = left ? xs[0] : xs[n - 1], y = left ? this.ys[0] : this.ys[n - 1];
      if (this.extrapolation === 'FLAT') { return y; }
      if (this.log) { const s = left ? 0 : n - 2; return Math.exp(this.a[s] + this.b[s] * (x - xs[s])); }
      return y + this.edgeSlope(left) * (x - edge);
    }
    const i = this.segment(x), t = x - xs[i];
    const v = this.a[i] + t * (this.b[i] + t * (this.c[i] + t * this.d[i]));
    return this.log ? Math.exp(v) : v;
  }

  /**
   * The values at every point.
   * @param {ArrayLike<number>} points
   * @returns {Float64Array}
   */
  values(points) { const p = f64(points, 'points'), out = new Float64Array(p.length); for (let i = 0; i < p.length; i++) { out[i] = this.value(p[i]); } return out; }
}

/**
 * The interpolating curve through the nodes (x[i], y[i]): x strictly increasing and finite, at least two nodes. Kinds: 'LINEAR', 'LOG_LINEAR'
 * (straight in ln y; y positive), 'NATURAL_CUBIC', 'NOT_A_KNOT_CUBIC' (reproduces every cubic), 'MONOTONE_CUBIC' (never overshoots the data).
 * Cubic kinds with two nodes are straight lines. Outside the nodes: 'ERROR' (a MathError), 'FLAT' (the end value) or 'LINEAR' (the end tangent).
 * @param {ArrayLike<number>} x
 * @param {ArrayLike<number>} y
 * @param {string} kind
 * @param {string} extrapolation
 * @returns {Curve}
 */
export function curve(x, y, kind, extrapolation) {
  required(kind, INTERPOLATION_KINDS, 'kind'); required(extrapolation, EXTRAPOLATIONS, 'extrapolation');
  x = Float64Array.from(f64(x, 'x')); y = Float64Array.from(f64(y, 'y'));
  const n = x.length;
  if (n !== y.length) { throw new MathError('there are ' + n + ' x values and ' + y.length + ' y values'); }
  if (n < 2) { throw new MathError('an interpolation needs at least two nodes, there are ' + n); }
  for (let i = 0; i < n; i++) {
    if (!Number.isFinite(x[i]) || !Number.isFinite(y[i])) { throw new MathError('the nodes must be finite (node ' + i + ')'); }
    if (i > 0 && !(x[i] > x[i - 1])) { throw new MathError('the x values must be strictly increasing (node ' + i + ': ' + x[i - 1] + ' then ' + x[i] + ')'); }
  }
  const h = new Float64Array(n - 1);
  for (let i = 0; i < n - 1; i++) { h[i] = x[i + 1] - x[i]; }
  const v = Float64Array.from(y);
  if (kind === 'LOG_LINEAR') {
    for (let i = 0; i < n; i++) { if (!(y[i] > 0)) { throw new MathError('log-linear interpolation needs positive values (node ' + i + ' is ' + y[i] + ')'); } v[i] = Math.log(y[i]); }
  }
  const delta = new Float64Array(n - 1), a = new Float64Array(n - 1), b = new Float64Array(n - 1), c = new Float64Array(n - 1), d = new Float64Array(n - 1);
  for (let i = 0; i < n - 1; i++) { delta[i] = (v[i + 1] - v[i]) / h[i]; a[i] = v[i]; b[i] = delta[i]; }
  if ((kind === 'NATURAL_CUBIC' || kind === 'NOT_A_KNOT_CUBIC') && n > 2) {
    const m = secondDerivatives(h, delta, kind === 'NOT_A_KNOT_CUBIC');
    for (let i = 0; i < n - 1; i++) { b[i] = delta[i] - h[i] * (2 * m[i] + m[i + 1]) / 6; c[i] = m[i] / 2; d[i] = (m[i + 1] - m[i]) / (6 * h[i]); }
  } else if (kind === 'MONOTONE_CUBIC' && n > 2) {
    const s = pchipSlopes(h, delta);
    for (let i = 0; i < n - 1; i++) { b[i] = s[i]; c[i] = (3 * delta[i] - 2 * s[i] - s[i + 1]) / h[i]; d[i] = (s[i] + s[i + 1] - 2 * delta[i]) / (h[i] * h[i]); }
  }
  return new Curve(x, y, a, b, c, d, kind, extrapolation);
}

/**
 * Resamples a series observed at times t (strictly increasing) onto new times: 'LINEAR' interpolates between the observations, 'PREVIOUS'
 * carries the last observation at or before each time forward. Outside the observed span: NaN (nothing is invented). No server twin.
 * @example resample([0, 1, 3], [10, 20, 40], [0.5, 2, 4], 'LINEAR')   // → [15, 30, NaN]
 * @example resample([0, 1, 3], [10, 20, 40], [0.5, 2, 4], 'PREVIOUS')   // → [10, 20, NaN]
 * @param {ArrayLike<number>} t
 * @param {ArrayLike<number>} values
 * @param {ArrayLike<number>} at
 * @param {'LINEAR'|'PREVIOUS'} method
 * @returns {Float64Array}
 */
export function resample(t, values, at, method) {
  required(method, ['LINEAR', 'PREVIOUS'], 'method');
  t = f64(t, 't'); values = f64(values, 'values'); at = f64(at, 'at'); sameLength(t, values);
  for (let i = 1; i < t.length; i++) { if (!(t[i] > t[i - 1])) { throw new MathError('the times must be strictly increasing (index ' + i + ')'); } }
  const out = new Float64Array(at.length), n = t.length;
  for (let k = 0; k < at.length; k++) {
    const x = at[k];
    if (n === 0 || !(x >= t[0] && x <= t[n - 1])) { out[k] = NaN; continue; }
    let lo = 0, hi = n - 1;
    while (lo < hi) { const mid = (lo + hi + 1) >>> 1; if (t[mid] <= x) { lo = mid; } else { hi = mid - 1; } }
    if (method === 'PREVIOUS' || t[lo] === x || lo === n - 1) { out[k] = values[lo]; continue; }
    out[k] = values[lo] + (x - t[lo]) / (t[lo + 1] - t[lo]) * (values[lo + 1] - values[lo]);
  }
  return out;
}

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
/* drishti-math-finance: the server's risk maths, to the letter. Historical value at risk and expected shortfall of a P&L vector with the
   server's order (worst first; ties and near ties, within 1e-12 of the largest absolute value, by index, the older scenario first), its tail
   rank max(1, min(n, ceil(n (1 - alpha) - 1e-9))) and its two rank rules; the parametric forms of ParametricForms; the year fraction
   days / 365. Gains are positive in a P&L vector; value at risk and expected shortfall are positive losses. */
import { MathError, f64, Matrix, asMatrix, gemv, normal, studentT } from '../../drishti-math/src/drishti_index.js';

/** The rank rules of historicalVar, the server's names: the k-th worst value, or the interpolation between the order statistics around n (1 - alpha). */
export const RANK_RULES = Object.freeze(['KTH_WORST', 'INTERPOLATED']);

const EPS = 1e-9;
const NEAR_TIE = 1e-12;

/**
 * The tail rank k = max(1, min(n, ceil(n (1 - alpha) - 1e-9))): the 6th worst of 509 scenarios at 99 %, the 3rd of 250. The 1e-9 keeps
 * n (1 - alpha) that is an integer in exact arithmetic from rounding up. At least 1, also for n = 0, as on the server.
 * @param {number} n the number of scenarios, an integer of at least 0
 * @param {number} alpha the confidence, in (0, 1)
 * @returns {number}
 */
export function tailRank(n, alpha) {
  if (!Number.isInteger(n) || n < 0) { throw new MathError('n must be an integer of at least 0: ' + n); }
  confidence(alpha);
  return Math.max(1, Math.min(n, Math.ceil(n * (1.0 - alpha) - EPS)));
}

/** @private refuses a confidence outside (0, 1) */
function confidence(alpha) {
  if (!(typeof alpha === 'number' && alpha > 0 && alpha < 1)) { throw new MathError('the confidence must lie in (0, 1): ' + alpha); }
  return alpha;
}

/** @private a P&L vector: refuses NaN (a hole in a P&L vector has no place in a tail) */
function pnlVector(pnl) {
  const v = f64(pnl, 'pnl');
  for (let i = 0; i < v.length; i++) {
    if (v[i] !== v[i]) { throw new MathError('the P&L vector holds NaN at ' + i + ': a tail measure of data with a hole is refused'); }
  }
  return v;
}

/** @private the server's order: indices from the worst value to the best; exact ties by index, then near ties grouped by index */
function order(v) {
  const n = v.length;
  let idx = new Int32Array(n), tmp = new Int32Array(n);
  for (let i = 0; i < n; i++) { idx[i] = i; }
  for (let width = 1; width < n; width *= 2) {                      // bottom-up merge sort, the server's
    for (let lo = 0; lo < n - width; lo += 2 * width) {
      const mid = lo + width, hi = Math.min(lo + 2 * width, n);
      let i = lo, j = mid, k = lo;
      while (i < mid && j < hi) {
        const a = idx[i], b = idx[j];
        if (v[a] < v[b] || (v[a] === v[b] && a < b)) { tmp[k++] = a; i++; } else { tmp[k++] = b; j++; }
      }
      while (i < mid) { tmp[k++] = idx[i++]; }
      while (j < hi) { tmp[k++] = idx[j++]; }
      for (let t = lo; t < hi; t++) { idx[t] = tmp[t]; }
    }
  }
  let m = 0;
  for (let i = 0; i < n; i++) { if (Number.isFinite(v[i])) { m = Math.max(m, Math.abs(v[i])); } }
  const tol = NEAR_TIE * m;
  if (tol > 0) {
    for (let i = 0; i < n;) {
      let j = i + 1;
      while (j < n && v[idx[j]] - v[idx[j - 1]] <= tol) { j++; }
      if (j - i > 1) { idx.subarray(i, j).sort(); }
      i = j;
    }
  }
  return idx;
}

/**
 * Historical value at risk of a P&L vector (gains positive), returned as a positive loss, the server's definition. 'KTH_WORST': minus the
 * k-th worst value, k = tailRank(n, alpha). 'INTERPOLATED': with pos = n (1 - alpha), lo = max(1, floor(pos)), hi = min(n, lo + 1) and
 * w = clamp(pos - lo, 0, 1), minus ((1 - w) x(lo) + w x(hi)) of the values from the worst. An empty vector gives 0, as on the server; a NaN
 * is refused. The 10-day figure of a 1-day vector by the square-root-of-time rule is this times Math.sqrt(10). A preview figure.
 * @param {ArrayLike<number>} pnl
 * @param {number} alpha the confidence, e.g. 0.99
 * @param {'KTH_WORST'|'INTERPOLATED'} rule
 * @returns {number}
 */
export function historicalVar(pnl, alpha, rule) {
  const v = pnlVector(pnl), n = v.length;
  confidence(alpha);
  if (!RANK_RULES.includes(rule)) { throw new MathError("rule must be 'KTH_WORST' or 'INTERPOLATED': " + rule); }
  if (n === 0) { return 0; }
  const o = order(v);
  if (rule === 'INTERPOLATED') {
    const pos = n * (1.0 - alpha), lo = Math.max(1, Math.floor(pos)), hi = Math.min(n, lo + 1), w = Math.min(1.0, Math.max(0.0, pos - lo));
    return -((1 - w) * v[o[lo - 1]] + w * v[o[hi - 1]]);
  }
  return -v[o[tailRank(n, alpha) - 1]];
}

/**
 * Expected shortfall of a P&L vector (gains positive) as a positive loss, the server's definition: minus the mean of the k worst values,
 * k = tailRank(n, alpha), summed from the worst. An empty vector (no worst value) and a NaN are refused. A preview figure.
 * @param {ArrayLike<number>} pnl
 * @param {number} alpha the confidence, e.g. 0.975
 * @returns {number}
 */
export function expectedShortfall(pnl, alpha) {
  const v = pnlVector(pnl), n = v.length;
  confidence(alpha);
  if (n === 0) { throw new MathError('expected shortfall needs at least one P&L value'); }
  const o = order(v), k = tailRank(n, alpha);
  let s = 0;
  for (let i = 0; i < k; i++) { s += v[o[i]]; }
  return -s / k;
}

/** @private checks a mean, a standard deviation and a confidence as the server does */
function check(mean, sigma, c) {
  if (typeof mean !== 'number' || !Number.isFinite(mean) || !(sigma >= 0) || sigma === Infinity) {
    throw new MathError('need a finite mean and a finite standard deviation >= 0: ' + mean + ', ' + sigma);
  }
  if (!(c > 0 && c < 1)) { throw new MathError('the confidence level must lie in (0, 1): ' + c); }
}

/** @private R w and sqrt(w' R w) with the server's checks: square, one row per exposure, finite exposures, symmetric to 1e-12, w' R w not clearly negative */
function quadratic(exposures, cov) {
  const w = f64(exposures, 'exposures'), r = asMatrix(cov, 'cov'), n = w.length;
  if (r.rows !== r.cols || r.rows !== n) { throw new MathError('the matrix must be square with one row per input: ' + r.rows + ' x ' + r.cols + ' for ' + n + ' inputs'); }
  let big = 0;
  for (let i = 0; i < n; i++) {
    if (!Number.isFinite(w[i])) { throw new MathError('the input ' + i + ' is not finite: ' + w[i]); }
    for (let j = 0; j < n; j++) { big = Math.max(big, Math.abs(r.data[i * n + j])); }
  }
  for (let i = 0; i < n; i++) {
    for (let j = 0; j < i; j++) {
      if (Math.abs(r.data[i * n + j] - r.data[j * n + i]) > 1e-12 * Math.max(big, 1e-300)) {
        throw new MathError('the matrix is not symmetric at (' + i + ', ' + j + '): ' + r.data[i * n + j] + ' and ' + r.data[j * n + i]);
      }
    }
  }
  const rw = gemv(1, r, w, 0), prod = new Float64Array(n);
  let mag = 0;
  for (let i = 0; i < n; i++) { prod[i] = w[i] * rw[i]; mag += Math.abs(prod[i]); }
  const q = gemv(1, new Matrix(1, n, prod), new Float64Array(n).fill(1), 0)[0];   // the server's pairwise sum
  if (q < -1e-12 * mag) { throw new MathError('the quadratic form is negative (' + q + '): the matrix is not positive semi-definite; repair it first'); }
  return { w, rw, root: Math.sqrt(Math.max(q, 0)) };
}

/**
 * The normal value at risk of a portfolio of exposures w with covariance cov of the risk factors, mean zero: z(c) sqrt(w' cov w), the
 * server's ParametricForms.normalPortfolioVar. Refuses a matrix that is not square, not symmetric or clearly not positive semi-definite.
 * @param {ArrayLike<number>} exposures
 * @param {Matrix|ArrayLike<ArrayLike<number>>} cov
 * @param {number} c the confidence, in (0, 1)
 * @returns {number}
 */
export function normalPortfolioVar(exposures, cov, c) {
  check(0, 0, c);
  return normal(0, 1).quantile(c) * quadratic(exposures, cov).root;
}

/**
 * The component value at risk of each exposure under the normal model, z(c) w_i (cov w)_i / sqrt(w' cov w) (Euler allocation): the
 * components add up to normalPortfolioVar; all zeros when the portfolio's standard deviation is zero.
 * @param {ArrayLike<number>} exposures
 * @param {Matrix|ArrayLike<ArrayLike<number>>} cov
 * @param {number} c the confidence, in (0, 1)
 * @returns {Float64Array}
 */
export function componentNormalVar(exposures, cov, c) {
  check(0, 0, c);
  const z = normal(0, 1).quantile(c), { w, rw, root } = quadratic(exposures, cov), out = new Float64Array(w.length);
  if (root > 0) { for (let i = 0; i < w.length; i++) { out[i] = w[i] * rw[i] / root * z; } }
  return out;
}

/** @private the scale of a Student t whose standard deviation is sigma */
function tScale(sigma, nu) {
  if (!(nu > 2) || nu === Infinity) { throw new MathError('the degrees of freedom must exceed 2 and be finite for the standard deviation to exist: ' + nu); }
  return sigma * Math.sqrt((nu - 2) / nu);
}

/**
 * The value at risk of a Student t distribution with nu degrees of freedom scaled to standard deviation sigma:
 * -mean + sigma sqrt((nu - 2) / nu) t(c; nu); mean is the expected profit. Tends to the normal figure as nu grows.
 * @param {number} mean
 * @param {number} sigma
 * @param {number} nu more than 2
 * @param {number} c the confidence, in (0, 1)
 * @returns {number}
 */
export function studentTVar(mean, sigma, nu, c) {
  check(mean, sigma, c);
  return -mean + tScale(sigma, nu) * studentT(nu).quantile(c);
}

/**
 * The expected shortfall of the scaled Student t: -mean + s f(q) (nu + q^2) / ((nu - 1)(1 - c)), q = t(c; nu), s = sigma sqrt((nu - 2) / nu).
 * @param {number} mean
 * @param {number} sigma
 * @param {number} nu more than 2
 * @param {number} c the confidence, in (0, 1)
 * @returns {number}
 */
export function studentTExpectedShortfall(mean, sigma, nu, c) {
  check(mean, sigma, c);
  const s = tScale(sigma, nu), t = studentT(nu), q = t.quantile(c);
  return -mean + s * t.pdf(q) * (nu + q * q) / ((nu - 1) * (1 - c));
}

/**
 * The Cornish-Fisher value at risk: the normal quantile z corrected for skewness S and excess kurtosis K,
 * z + (z^2 - 1) S / 6 + (z^3 - 3z) K / 24 - (2 z^3 - 5 z) S^2 / 36, then -mean + sigma z_cf. Refused in words where the expansion is not
 * increasing at z (heavy skewness or kurtosis: it does not give a quantile).
 * @param {number} mean
 * @param {number} sigma
 * @param {number} skewness
 * @param {number} excessKurtosis
 * @param {number} c the confidence, in (0, 1)
 * @returns {number}
 */
export function cornishFisherVar(mean, sigma, skewness, excessKurtosis, c) {
  check(mean, sigma, c);
  if (!Number.isFinite(skewness) || !Number.isFinite(excessKurtosis)) {
    throw new MathError('the skewness and the excess kurtosis must be finite: ' + skewness + ', ' + excessKurtosis);
  }
  const z = normal(0, 1).quantile(c);
  const slope = 1 + z * skewness / 3 + (3 * z * z - 3) * excessKurtosis / 24 - (6 * z * z - 5) * skewness * skewness / 36;
  if (!(slope > 0)) {
    throw new MathError('the Cornish-Fisher expansion is not increasing at the ' + c + ' quantile for skewness ' + skewness + ' and excess kurtosis ' + excessKurtosis + ': it does not give a quantile');
  }
  const zcf = z + (z * z - 1) * skewness / 6 + (z * z * z - 3 * z) * excessKurtosis / 24 - (2 * z * z * z - 5 * z) * skewness * skewness / 36;
  return -mean + sigma * zcf;
}

/**
 * The year fraction of a number of days, days / 365 (actual/365 fixed, the one convention the server uses). No other day count and no
 * built-in 252: an annualisation factor is always the caller's argument. NaN gives NaN.
 * @param {number} days
 * @returns {number}
 */
export function yearFraction(days) {
  if (typeof days !== 'number') { throw new MathError('days must be a number: ' + days); }
  return days / 365.0;
}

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
/* drishti-math, regression: ordinary least squares by Householder QR (no normal equations, so no squared condition number), with the
   classical standard errors, t statistics, two-sided p values from Student's t, and R squared, as drishti-math's Regression.ols. */
import { MathError, f64, asMatrix } from './drishti_math-core.js';
import { studentT } from './drishti_math-distributions.js';

/**
 * Ordinary least squares of y on the columns of x (rows are observations), with a leading intercept column when `intercept` is true. More
 * observations than parameters are needed, and the columns must be independent (a MathError otherwise). R squared is about the mean with an
 * intercept and about zero without; NaN when y has no spread.
 * @param {Matrix|ArrayLike<ArrayLike<number>>} x
 * @param {ArrayLike<number>} y
 * @param {boolean} intercept
 * @returns {{coefficients: Float64Array, standardErrors: Float64Array, tStatistics: Float64Array, pValues: Float64Array, rSquared: number,
 *   adjustedRSquared: number, residualVariance: number, observations: number, degreesOfFreedom: number, intercept: boolean}}
 */
export function ols(x, y, intercept) {
  if (typeof intercept !== 'boolean') { throw new MathError('intercept must be true or false: ' + intercept); }
  const X = asMatrix(x, 'x'), Y = f64(y, 'y'), n = X.rows, p = X.cols, k = p + (intercept ? 1 : 0);
  if (Y.length !== n) { throw new MathError('y has ' + Y.length + ' values, x has ' + n + ' rows'); }
  if (n <= k) { throw new MathError('a fit of ' + k + ' parameters needs more than ' + k + ' observations, there are ' + n); }
  const a = new Float64Array(n * k), b = Float64Array.from(Y);   // the design, row-major
  for (let i = 0; i < n; i++) {
    let c = 0;
    if (intercept) { a[i * k] = 1; c = 1; }
    for (let j = 0; j < p; j++) { a[i * k + c + j] = X.data[i * p + j]; }
  }
  for (let i = 0; i < n * k; i++) { if (!Number.isFinite(a[i])) { throw new MathError('x must hold finite numbers'); } }
  for (let i = 0; i < n; i++) { if (!Number.isFinite(b[i])) { throw new MathError('y must hold finite numbers (index ' + i + ')'); } }
  let scale = 0;
  for (let j = 0; j < k; j++) {   // Householder reflections, column by column; Q' is applied to b as it goes
    let norm = 0;
    for (let i = j; i < n; i++) { norm = Math.hypot(norm, a[i * k + j]); }
    scale = Math.max(scale, norm);
    if (norm <= 1e-13 * scale || norm === 0) { throw new MathError('the columns of the design are not independent (column ' + j + ')'); }
    const alpha = a[j * k + j] > 0 ? -norm : norm, v0 = a[j * k + j] - alpha;
    a[j * k + j] = v0;
    let vv = v0 * v0;
    for (let i = j + 1; i < n; i++) { vv += a[i * k + j] * a[i * k + j]; }
    for (let c = j + 1; c < k; c++) {
      let s = 0;
      for (let i = j; i < n; i++) { s += a[i * k + j] * a[i * k + c]; }
      const f = 2 * s / vv;
      for (let i = j; i < n; i++) { a[i * k + c] -= f * a[i * k + j]; }
    }
    let s = 0;
    for (let i = j; i < n; i++) { s += a[i * k + j] * b[i]; }
    const f = 2 * s / vv;
    for (let i = j; i < n; i++) { b[i] -= f * a[i * k + j]; }
    a[j * k + j] = alpha;   // R's diagonal (the reflector below it is no longer needed)
  }
  const beta = new Float64Array(k);
  for (let j = k - 1; j >= 0; j--) { let s = b[j]; for (let c = j + 1; c < k; c++) { s -= a[j * k + c] * beta[c]; } beta[j] = s / a[j * k + j]; }
  let sse = 0;
  for (let i = k; i < n; i++) { sse += b[i] * b[i]; }
  const rinv = new Float64Array(k * k);   // R^-1 (upper), then diag((R'R)^-1) = row sums of squares of R^-1
  for (let j = 0; j < k; j++) {
    rinv[j * k + j] = 1 / a[j * k + j];
    for (let i = j - 1; i >= 0; i--) { let s = 0; for (let c = i + 1; c <= j; c++) { s += a[i * k + c] * rinv[c * k + j]; } rinv[i * k + j] = -s / a[i * k + i]; }
  }
  let mean = 0;
  if (intercept) { for (let i = 0; i < n; i++) { mean += Y[i]; } mean /= n; }
  let sst = 0;
  for (let i = 0; i < n; i++) { const d = Y[i] - mean; sst += d * d; }
  const df = n - k, sigma2 = sse / df, dist = studentT(df);
  const se = new Float64Array(k), t = new Float64Array(k), pv = new Float64Array(k);
  for (let j = 0; j < k; j++) {
    let d = 0;
    for (let c = j; c < k; c++) { d += rinv[j * k + c] * rinv[j * k + c]; }
    se[j] = Math.sqrt(sigma2 * d); t[j] = beta[j] / se[j];
    pv[j] = Number.isNaN(t[j]) ? NaN : 2 * dist.survival(Math.abs(t[j]));
  }
  const r2 = sst > 0 ? 1 - sse / sst : NaN;
  const adj = r2 === r2 ? 1 - (1 - r2) * (intercept ? n - 1 : n) / df : NaN;
  return Object.freeze({ coefficients: beta, standardErrors: se, tStatistics: t, pValues: pv, rSquared: r2, adjustedRSquared: adj, residualVariance: sigma2,
    observations: n, degreesOfFreedom: df, intercept });
}

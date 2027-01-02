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
/* drishti-math: maths in the browser, for previews and presentation. Every official figure (stored, exported, reported, used for a limit) is
   the server's; a figure this library computes is a preview, and a page shows it with the preview marker (markPreview). The functions mirror
   drishti-math, the server's domain-neutral maths: the same names, the same definitions (quantile rules, divisors, NaN and empty-input
   rules), checked against shared test vectors written from its implementation. Everything works on Float64Array (any array of numbers is
   copied into one), has no dependency and gives the same answer every run. */
export { MathError, f64, hasNaN, sum, Matrix, asMatrix, sorted } from './drishti_math-core.js';
export {
  QUANTILE_RULES, BIAS, TIES, WEIGHT_KINDS, summary, mean, variance, stdDev, skewness, excessKurtosis, min, max, quantile, quantiles,
  quantileSorted, median, covariance, correlation, covarianceMatrix, correlationMatrix, rank, spearman, weightedMean, weightedVariance, histogram
} from './drishti_math-stats.js';
export { ols } from './drishti_math-regression.js';
export {
  lnGamma, gamma, lnBeta, erf, erfc, normalCdf, normalQuantile, regularizedGammaP, regularizedGammaQ, regularizedBeta,
  normal, lognormal, studentT, chiSquared, exponential
} from './drishti_math-distributions.js';
export {
  ewma, ewmaVariance, difference, rollingMean, rollingVariance, rollingMax, rollingMin, INTERPOLATION_KINDS, EXTRAPOLATIONS, Curve, curve,
  relativeChanges, logChanges, cumulativeSum, cumulativeReturns, drawdown, resample
} from './drishti_math-series.js';
export { dot, gemm, gemv, cholesky, lu, solve, qr, leastSquares, symmetricEigen } from './drishti_math-linalg.js';
export { NELDER_MEAD_DEFAULTS, findRoot, minimiseScalar, nelderMead, simpson, integrate } from './drishti_math-numerics.js';
export { MATH_WORKER, MathRunner } from './drishti_math-runner.js';
export { PREVIEW_TEXT, markPreview, unmarkPreview } from './drishti_math-preview.js';

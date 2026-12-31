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
/* drishti-math 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface Distribution {
  name: string;
  params: Record<string, any>;
  pdf: ((a0: number) => number);
  cdf: ((a0: number) => number);
  survival: ((a0: number) => number);
  quantile: ((a0: number) => number);
  mean: (() => number);
  variance: (() => number);
}
export interface Cholesky {
  order: number;
  l: Matrix;
  logDeterminant: number;
  solve: ((a0: ArrayLike<number>) => Float64Array);
}
export interface Lu {
  order: number;
  packed: Matrix;
  permutation: Int32Array;
  singular: boolean;
  determinant: number;
  solve: ((a0: ArrayLike<number>) => Float64Array);
}
export interface LeastSquares {
  x: Float64Array;
  residualNorm: number;
}
export interface Qr {
  rows: number;
  cols: number;
  q: Matrix;
  r: Matrix;
  applyQt: ((a0: ArrayLike<number>) => Float64Array);
  leastSquares: ((a0: ArrayLike<number>) => LeastSquares);
}
export interface SymmetricEigen {
  order: number;
  values: Float64Array;
  vectors: Matrix;
  sweeps: number;
}
export interface RootResult {
  root: number;
  value: number;
  iterations: number;
  converged: boolean;
}
export interface MinResult {
  x: Float64Array;
  value: number;
  iterations: number;
  evaluations: number;
  converged: boolean;
}
export interface NelderMeadOptions {
  step: number;
  restartStep: number;
  fTolerance: number;
  xTolerance: number;
  maxIterations: number;
  maxRuns: number;
}
export interface IntegralResult {
  value: number;
  error: number;
  evaluations: number;
  intervals: number;
  converged: boolean;
}
export interface IntegrateOptions {
  tolerance: number;
  relTolerance: number;
  maxIntervals: number;
}
/** The error every function of the library throws for an input it refuses (an empty vector where a value is needed, a NaN where a rule forbids one, a size that does not match). The message says what was wrong in words. */
export declare class MathError {
  constructor(message: string);
  [member: string]: any;
}
/** The values as a Float64Array: a Float64Array is returned as it is (read in place, never changed); any other array-like of numbers is copied. A null or undefined element becomes NaN (a hole, then each function's NaN rule applies); any other element that is not a number is a MathError. */
export declare function f64(x: ArrayLike<number>, name?: string): Float64Array;
/** Whether any value is NaN. */
export declare function hasNaN(x: ArrayLike<number>): boolean;
/** The compensated (Neumaier) sum: the rounding error of each addition is carried and added back, so the result is within a few units in the last place of the exact sum whatever the order and the magnitudes. 0 for no values; NaN when any value is NaN; an infinity when the values hold one (and no NaN or opposite infinity). */
export declare function sum(x: ArrayLike<number>): number;
/** A dense matrix, row-major: element (i, j) is `data[i * cols + j]`. Every matrix argument of the library is one of these or an array of equal-length rows (copied into one). */
export declare class Matrix {
  constructor(rows: number, cols: number, data?: ArrayLike<number>);
  /** The element (i, j). */
  get(i: number, j: number): number;
  /** Sets the element (i, j). */
  set(i: number, j: number, v: number): void;
  /** A copy of row i. */
  row(i: number): Float64Array;
  /** A copy of column j. */
  column(j: number): Float64Array;
  /** The rows as plain arrays (for display and JSON). */
  toRows(): number[][];
  /** A copy. */
  clone(): Matrix;
  /** A matrix from an array of equal-length rows. */
  static fromRows(rows: ArrayLike<ArrayLike<number>>): Matrix;
  /** The identity matrix. */
  static identity(n: number): Matrix;
  [member: string]: any;
}
/** A Matrix from a Matrix (returned as it is) or an array of rows. */
export declare function asMatrix(a: Matrix | ArrayLike<ArrayLike<number>>, name?: string): Matrix;
/** The values sorted ascending in a new Float64Array (the input is not changed). NaN sorts last. */
export declare function sorted(x: ArrayLike<number>): Float64Array;
/** The names of the quantile rules. */
export declare const QUANTILE_RULES: any;
/** The bias forms of the shape statistics (the server's Bias). */
export declare const BIAS: readonly string[];
/** The tie rules of rank (the server's TieRule). */
export declare const TIES: readonly string[];
/** The weight kinds of weightedVariance (the server's WeightKind). */
export declare const WEIGHT_KINDS: readonly string[];
/** Every descriptive figure of the values: count, mean, min, max, the sample and population variances, and the sample (G1, G2) and population (g1, g2) skewness and excess kurtosis. No values: count 0 and NaN for the rest; any NaN: NaN for every figure but the count. */
export declare function summary(x: ArrayLike<number>): { count: number; mean: number; min: number; max: number; sampleVariance: number; populationVariance: number; sampleSkewness: number; sampleExcessKurtosis: number; populationSkewness: number; populationExcessKurtosis: number };
/** The arithmetic mean; NaN for no values or when any value is NaN. */
export declare function mean(x: ArrayLike<number>): number;
/** The variance with divisor `n - ddof` (1 the sample variance, 0 the population variance); NaN when `n <= ddof` or a value is NaN. */
export declare function variance(x: ArrayLike<number>, ddof: number): number;
/** The standard deviation, the square root of `variance`. */
export declare function stdDev(x: ArrayLike<number>, ddof: number): number;
/** The skewness: 'SAMPLE' is the adjusted G1 (NaN below three values), 'POPULATION' the moment form g1; NaN for zero variance. */
export declare function skewness(x: ArrayLike<number>, b: 'SAMPLE' | 'POPULATION'): number;
/** The excess kurtosis (0 for a normal distribution): 'SAMPLE' is G2 (NaN below four values), 'POPULATION' g2; NaN for zero variance. */
export declare function excessKurtosis(x: ArrayLike<number>, b: 'SAMPLE' | 'POPULATION'): number;
/** The smallest value; NaN if any value is NaN. No values: a MathError. */
export declare function min(x: ArrayLike<number>): number;
/** The largest value; NaN if any value is NaN. No values: a MathError. */
export declare function max(x: ArrayLike<number>): number;
/** The quantile of `p` (0..1) under a rule of Hyndman and Fan (named, no default): 'R7' (R, NumPy and PERCENTILE.INC), 'R1' (the inverse of the empirical distribution: the k-th worst scenario), 'R6' (PERCENTILE.EXC), 'R8' (median-unbiased) and the others. No values, a probability outside [0, 1] or any NaN: a MathError. */
export declare function quantile(x: ArrayLike<number>, p: number, rule: string): number;
/** Several quantiles of the same values, from one sort. */
export declare function quantiles(x: ArrayLike<number>, ps: ArrayLike<number>, rule: string): Float64Array;
/** The quantile of values already sorted ascending (the order is trusted, not checked): O(1). */
export declare function quantileSorted(s: ArrayLike<number>, p: number, rule: string): number;
/** The median: the quantile of 0.5 under R7 (the mean of the two middle values for an even count). */
export declare function median(x: ArrayLike<number>): number;
/** The covariance with divisor `n - ddof`; NaN when the divisor is not positive. */
export declare function covariance(x: ArrayLike<number>, y: ArrayLike<number>, ddof: number): number;
/** The Pearson correlation, clamped to [-1, 1]; NaN for fewer than two values or a constant vector. */
export declare function correlation(x: ArrayLike<number>, y: ArrayLike<number>): number;
/** The covariance matrix of the columns of `data` (rows are observations), divisor `rows - ddof`; symmetric by construction. */
export declare function covarianceMatrix(data: Matrix | ArrayLike<ArrayLike<number>>, ddof: number): Matrix;
/** The correlation matrix of the columns of `data`: unit diagonal, entries in [-1, 1] (NaN where a column is constant). */
export declare function correlationMatrix(data: Matrix | ArrayLike<ArrayLike<number>>): Matrix;
/** The rank of each value, 1 for the smallest; ties by the rule: 'AVERAGE', 'MIN' or 'MAX'. NaN: a MathError. */
export declare function rank(x: ArrayLike<number>, ties: 'AVERAGE' | 'MIN' | 'MAX'): Float64Array;
/** The Spearman rank correlation: the Pearson correlation of the average ranks. */
export declare function spearman(x: ArrayLike<number>, y: ArrayLike<number>): number;
/** The weighted mean sum(w x) / sum(w); NaN when the weights sum to zero. Weights must not be negative. */
export declare function weightedMean(x: ArrayLike<number>, w: ArrayLike<number>): number;
/** The weighted variance about the weighted mean: 'FREQUENCY' divides by sum(w) - ddof, 'RELIABILITY' by sum(w) - sum(w^2) / sum(w) (ddof ignored); NaN when the divisor is not positive. */
export declare function weightedVariance(x: ArrayLike<number>, w: ArrayLike<number>, kind: 'FREQUENCY' | 'RELIABILITY', ddof: number): number;
/** A histogram of `bins` equal-width bins over [lo, hi] (NaN for either takes the values' own minimum or maximum): counts[i] holds the values in edges[i] <= v < edges[i + 1], the last bin also holding hi; values outside the range are not counted (outside says how many). NaN in the values: a MathError. A single repeated value with no range given gets [v - 0.5, v + 0.5]; with one bound given and equal to the data's, the other is set 1 beyond it (a given bound is never changed). No server twin. */
export declare function histogram(x: ArrayLike<number>, bins: number, lo: number, hi: number): { edges: Float64Array; counts: Float64Array; outside: number };
/** Ordinary least squares of y on the columns of x (rows are observations), with a leading intercept column when `intercept` is true. More observations than parameters are needed, and the columns must be independent (a MathError otherwise). R squared is about the mean with an intercept and about zero without; NaN when y has no spread. */
export declare function ols(x: Matrix | ArrayLike<ArrayLike<number>>, y: ArrayLike<number>, intercept: boolean): { coefficients: Float64Array; standardErrors: Float64Array; tStatistics: Float64Array; pValues: Float64Array; rSquared: number; adjustedRSquared: number; residualVariance: number; observations: number; degreesOfFreedom: number; intercept: boolean };
/** The natural logarithm of the absolute value of the gamma function (Lanczos, g = 7; the reflection formula below 1/2); NaN at zero, the negative integers and NaN. */
export declare function lnGamma(x: number): number;
/** The gamma function; for a positive integer n, (n - 1)!; NaN at zero and the negative integers. */
export declare function gamma(x: number): number;
/** The logarithm of the beta function, ln B(a, b) = lnGamma(a) + lnGamma(b) - lnGamma(a + b) (a, b > 0); NaN outside. */
export declare function lnBeta(a: number, b: number): number;
/** The error function. */
export declare function erf(x: number): number;
/** The complementary error function, 1 - erf(x), accurate in the far right tail. */
export declare function erfc(x: number): number;
/** The standard normal distribution function. */
export declare function normalCdf(x: number): number;
/** The standard normal quantile (the inverse of normalCdf): -Infinity at 0, Infinity at 1, NaN outside [0, 1] (as the server). */
export declare function normalQuantile(p: number): number;
/** The regularized lower incomplete gamma function P(a, x) (a > 0, x >= 0); NaN outside. */
export declare function regularizedGammaP(a: number, x: number): number;
/** The regularized upper incomplete gamma function Q(a, x) = 1 - P(a, x), accurate in the right tail. */
export declare function regularizedGammaQ(a: number, x: number): number;
/** The regularized incomplete beta function I_x(a, b) (0 <= x <= 1, a, b > 0); NaN outside. */
export declare function regularizedBeta(x: number, a: number, b: number): number;
/** The normal distribution with mean mu and standard deviation sigma. */
export declare function normal(mu: number, sigma: number): Distribution;
/** The lognormal distribution: ln X is normal with mean mu and standard deviation sigma. */
export declare function lognormal(mu: number, sigma: number): Distribution;
/** Student's t distribution with nu degrees of freedom (nu > 0, not necessarily whole). */
export declare function studentT(nu: number): Distribution;
/** The chi-square distribution with k degrees of freedom (k > 0). */
export declare function chiSquared(k: number): Distribution;
/** The exponential distribution with the given rate (mean 1 / rate). */
export declare function exponential(rate: number): Distribution;
/** The exponentially weighted moving average: s[0] = x[0], s[t] = alpha x[t] + (1 - alpha) s[t - 1]; 0 < alpha <= 1. A NaN propagates. */
export declare function ewma(x: ArrayLike<number>, alpha: number): Float64Array;
/** The EWMA variance of returns: h[0] = initial, h[t + 1] = lambda h[t] + (1 - lambda) r[t]^2, so n + 1 values; 0 <= lambda < 1. An initial of NaN starts from the mean square of the first min(n, 30) returns. */
export declare function ewmaVariance(returns: ArrayLike<number>, lambda: number, initial: number): Float64Array;
/** The lag-`lag` difference applied `order` times: each pass gives x[i + lag] - x[i], `lag` values shorter. */
export declare function difference(x: ArrayLike<number>, lag: number, order: number): Float64Array;
/** The mean of each full window of w values: n - w + 1 values (the first is the mean of x[0..w-1]). Values must be finite. */
export declare function rollingMean(x: ArrayLike<number>, w: number): Float64Array;
/** The variance of each full window of w values, divisor w - ddof (0 <= ddof < w): n - w + 1 values. Values must be finite. */
export declare function rollingVariance(x: ArrayLike<number>, w: number, ddof: number): Float64Array;
/** The largest value of each full window: n - w + 1 values. Values must be finite. */
export declare function rollingMax(x: ArrayLike<number>, w: number): Float64Array;
/** The smallest value of each full window: n - w + 1 values. Values must be finite. */
export declare function rollingMin(x: ArrayLike<number>, w: number): Float64Array;
/** The kinds of interpolation of curve (the server's InterpolationKind). */
export declare const INTERPOLATION_KINDS: readonly string[];
/** What a curve does outside its nodes (the server's Extrapolation). */
export declare const EXTRAPOLATIONS: readonly string[];
/** An interpolating curve through nodes, made by curve(). */
export declare class Curve {
  /** The interpolated value at x. */
  value(x: number): number;
  /** The values at every point. */
  values(points: ArrayLike<number>): Float64Array;
  [member: string]: any;
}
/** The interpolating curve through the nodes (x[i], y[i]): x strictly increasing and finite, at least two nodes. Kinds: 'LINEAR', 'LOG_LINEAR' (straight in ln y; y positive), 'NATURAL_CUBIC', 'NOT_A_KNOT_CUBIC' (reproduces every cubic), 'MONOTONE_CUBIC' (never overshoots the data). Cubic kinds with two nodes are straight lines. Outside the nodes: 'ERROR' (a MathError), 'FLAT' (the end value) or 'LINEAR' (the end tangent). */
export declare function curve(x: ArrayLike<number>, y: ArrayLike<number>, kind: string, extrapolation: string): Curve;
/** Relative changes of a series: r[i] = values[i + 1] / values[i] - 1 (n - 1 values). Values must be positive and finite. No server twin. */
export declare function relativeChanges(values: ArrayLike<number>): Float64Array;
/** Log changes of a series: r[i] = ln(values[i + 1] / values[i]) (n - 1 values). Values must be positive and finite. No server twin. */
export declare function logChanges(values: ArrayLike<number>): Float64Array;
/** The running compensated sum: c[i] = x[0] + ... + x[i]; a NaN makes every later value NaN. No server twin. */
export declare function cumulativeSum(x: ArrayLike<number>): Float64Array;
/** The cumulative return of simple returns: c[i] = (1 + r[0]) ... (1 + r[i]) - 1 (a return of -1 ends at -1; below -1 is refused). Values must be finite. No server twin. */
export declare function cumulativeReturns(r: ArrayLike<number>): Float64Array;
/** The drawdown of a series of positive values (a price, a wealth index): dd[i] = x[i] / max(x[0..i]) - 1 (0 at a new high); with absolute true (any sign, a cumulative P&L) dd[i] = x[i] - max(x[0..i]). Also the maximum drawdown (the most negative, 0 when none) and the indexes of its peak and trough (-1 when none). Values must be finite. No server twin. */
export declare function drawdown(x: ArrayLike<number>, absolute: boolean): { drawdown: Float64Array; maxDrawdown: number; peak: number; trough: number };
/** Resamples a series observed at times t (strictly increasing) onto new times: 'LINEAR' interpolates between the observations, 'PREVIOUS' carries the last observation at or before each time forward. Outside the observed span: NaN (nothing is invented). No server twin. */
export declare function resample(t: ArrayLike<number>, values: ArrayLike<number>, at: ArrayLike<number>, method: 'LINEAR' | 'PREVIOUS'): Float64Array;
/** The dot product of two vectors of equal length, summed pairwise over blocks of 128 (relative error about (log2(n/128) + 130) eps times the sum of |x y|). 0 for two empty vectors; NaN when any product is NaN. */
export declare function dot(x: ArrayLike<number>, y: ArrayLike<number>): number;
/** The general matrix product alpha A B + beta C, in a new Matrix (C is read, never changed; it may be omitted when beta is 0). Each cell of A B is the pairwise dot product of a row of A and a column of B (the server's gemm gives the same bits). */
export declare function gemm(alpha: number, a: Matrix | ArrayLike<ArrayLike<number>>, b: Matrix | ArrayLike<ArrayLike<number>>, beta: number, c?: Matrix | ArrayLike<ArrayLike<number>> | null): Matrix;
/** The matrix-vector product alpha A x + beta y, in a new Float64Array (y is read, never changed; it may be omitted when beta is 0). Each value is alpha times the pairwise dot product of a row of A and x. */
export declare function gemv(alpha: number, a: Matrix | ArrayLike<ArrayLike<number>>, x: ArrayLike<number>, beta: number, y?: ArrayLike<number> | null): Float64Array;
/** The Cholesky factorisation A = L L^T of a symmetric positive definite matrix (only the lower triangle is read); backward error ||A - L L^T|| <= 8 n eps ||A||. Refuses, with a MathError naming the row, a matrix that is not positive definite (a pivot not above zero), a matrix that is not square, and one holding NaN or an infinity. */
export declare function cholesky(a: Matrix | ArrayLike<ArrayLike<number>>): Cholesky;
/** The LU factorisation P A = L U with partial pivoting (the largest absolute value of the column, the first on a tie); backward error ||P A - L U|| <= 8 n eps ||A|| on well-scaled matrices. An exactly singular matrix is factored and flagged (singular), not refused; a matrix that is not square or holds NaN or an infinity is refused. */
export declare function lu(a: Matrix | ArrayLike<ArrayLike<number>>): Lu;
/** Solves A x = b by LU with partial pivoting (relative residual ||A x - b|| / (||A|| ||x||) <= 8 n eps on well-conditioned systems). Refuses a singular matrix and a b of the wrong length. */
export declare function solve(a: Matrix | ArrayLike<ArrayLike<number>>, b: ArrayLike<number>): Float64Array;
/** The Householder QR factorisation A = Q R of an m by n matrix; ||A - Q R|| <= 8 m n eps ||A||. Refuses NaN or an infinity in a column. */
export declare function qr(a: Matrix | ArrayLike<ArrayLike<number>>): Qr;
/** The least-squares solution of A x = b (m >= n) by Householder QR: the residual is orthogonal to the columns of A to 8 m n eps. Refuses a rank-deficient matrix, fewer rows than columns and a b of the wrong length. */
export declare function leastSquares(a: Matrix | ArrayLike<ArrayLike<number>>, b: ArrayLike<number>): LeastSquares;
/** The eigenvalues (ascending) and eigenvectors of a symmetric matrix by the cyclic Jacobi method (only the lower triangle is read): ||A V - V diag(w)|| <= 30 n eps ||A|| and ||V^T V - I|| <= 30 n eps. Refuses a matrix that is not square, holds NaN or an infinity, or has not converged in 60 sweeps. */
export declare function symmetricEigen(a: Matrix | ArrayLike<ArrayLike<number>>): SymmetricEigen;
/** The Nelder-Mead defaults, the same as drishti-math's NelderMeadOptions.defaults(). */
export declare const NELDER_MEAD_DEFAULTS: any;
/** A root of f in [a, b] by Brent's method (bisection, secant and inverse quadratic interpolation; never worse than bisection). f(a) and f(b) must differ in sign, or one of them be zero; otherwise, and for a NaN at either end, a MathError. The root is within 2 eps |x| + tolerance / 2 of an exact root of the bracket; at most 300 iterations (converged false after them, or when f gives NaN inside). */
export declare function findRoot(f: ((a0: number) => number), a: number, b: number, tolerance: number): RootResult;
/** The minimiser of f in [a, b] by Brent's method (golden section with parabolic interpolation): a local minimum of a unimodal function, the position accurate to about 1.5e-8 |x| + tolerance / 3 (the limit of any method that compares values). At most 500 iterations. Refuses a > b or a tolerance that is not positive. */
export declare function minimiseScalar(f: ((a0: number) => number), a: number, b: number, tolerance: number): MinResult;
/** Minimises f from start by the Nelder-Mead simplex (reflection 1, expansion 2, contraction 1/2, shrink 1/2), restarted from the best point while a restart still improves the value. Needs no derivatives; use it up to about ten variables. The objective receives a Float64Array it must not keep. Refuses an empty start or a start holding NaN. */
export declare function nelderMead(f: ((a0: Float64Array) => number), start: ArrayLike<number>, options: NelderMeadOptions): MinResult;
/** The composite Simpson rule on n equal intervals (n even, at least 2): (h / 3) (f0 + 4 f1 + 2 f2 + ... + 4 f(n-1) + fn). The error is -(b - a) h^4 f''''(xi) / 180, so cubics are exact. a > b gives the negative of the integral over [b, a]; a = b gives 0. Finite bounds only; a NaN from f gives NaN. No server twin. */
export declare function simpson(f: ((a0: number) => number), a: number, b: number, n: number): number;
/** The integral of f over [a, b] by the adaptive Gauss-Kronrod 7-15 rule: the interval of largest error estimate (the first on a tie) is halved until the total error estimate is at most max(tolerance, relTolerance |value|), or the partition reaches maxIntervals (converged false). Either bound may be infinite: [a, inf) is mapped by x = a + t / (1 - t), (-inf, b] by x = b - (1 - t) / t, (-inf, inf) by x = t / (1 - t^2). The rule never evaluates an end point, so an integrable end-point singularity is handled by the bisection. A NaN from f gives value NaN and converged false. a > b gives the negative of the integral over [b, a]. Deterministic. No server twin. */
export declare function integrate(f: ((a0: number) => number), a: number, b: number, options: IntegrateOptions): IntegralResult;
/** The worker's file, relative to the static root. */
export declare const MATH_WORKER: string;
/** Runs maths off the page's thread. */
export declare class MathRunner {
  constructor(o?: { url?: string; Worker?: (...args: any[]) => any; worker?: boolean });
  /** Whether a worker does the work (false before the first run when none can start, and after a failure). */
  usesWorker(): boolean;
  /** The names run() accepts: the functions of values (not the distributions, curve, or anything taking a callback: call those on the page). */
  names(): string[];
  /** Runs a function by name, e.g. run('quantiles', [x, [0.01, 0.99], 'R7']). The arguments are copied to the worker; with transfer true the typed arrays among them are moved instead (faster for large arrays; do not use them after). Resolves with the answer; rejects with a MathError when the function refuses its input or the name is unknown. */
  run(name: string, args: any[], o?: { transfer?: boolean }): Promise<any>;
  /** Stops what is running: the worker is ended (its waiting answers reject) and a new one starts on the next run. */
  cancel(): void;
  /** Ends the worker for good. */
  destroy(): void;
  [member: string]: any;
}
/** The marker's words in English: the keys of the page's word table (the words hook, tx), which says them in the page's language. */
export declare const PREVIEW_TEXT: any;
/** Marks an element as showing a browser-computed preview: sets data-drishti-preview="true" on it and adds (once) a "Preview" mark after its content, whose title and aria-description carry the longer words. Calling it again changes the words; unmarkPreview takes it away. */
export declare function markPreview(el: HTMLElement, o?: { label?: string; description?: string }): HTMLElement;
/** Takes the preview mark away (the element now shows the server's figure). */
export declare function unmarkPreview(el: HTMLElement): void;

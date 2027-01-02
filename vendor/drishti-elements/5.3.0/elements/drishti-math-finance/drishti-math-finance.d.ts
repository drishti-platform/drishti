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
/* drishti-math-finance 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The rank rules of historicalVar, the server's names: the k-th worst value, or the interpolation between the order statistics around n (1 - alpha). */
export declare const RANK_RULES: readonly string[];
/** The tail rank k = max(1, min(n, ceil(n (1 - alpha) - 1e-9))): the 6th worst of 509 scenarios at 99 %, the 3rd of 250. The 1e-9 keeps n (1 - alpha) that is an integer in exact arithmetic from rounding up. At least 1, also for n = 0, as on the server. */
export declare function tailRank(n: number, alpha: number): number;
/** Historical value at risk of a P&L vector (gains positive), returned as a positive loss, the server's definition. 'KTH_WORST': minus the k-th worst value, k = tailRank(n, alpha). 'INTERPOLATED': with pos = n (1 - alpha), lo = max(1, floor(pos)), hi = min(n, lo + 1) and w = clamp(pos - lo, 0, 1), minus ((1 - w) x(lo) + w x(hi)) of the values from the worst. An empty vector gives 0, as on the server; a NaN is refused. The 10-day figure of a 1-day vector by the square-root-of-time rule is this times Math.sqrt(10). A preview figure. */
export declare function historicalVar(pnl: ArrayLike<number>, alpha: number, rule: 'KTH_WORST' | 'INTERPOLATED'): number;
/** Expected shortfall of a P&L vector (gains positive) as a positive loss, the server's definition: minus the mean of the k worst values, k = tailRank(n, alpha), summed from the worst. An empty vector (no worst value) and a NaN are refused. A preview figure. */
export declare function expectedShortfall(pnl: ArrayLike<number>, alpha: number): number;
/** The normal value at risk of a portfolio of exposures w with covariance cov of the risk factors, mean zero: z(c) sqrt(w' cov w), the server's ParametricForms.normalPortfolioVar. Refuses a matrix that is not square, not symmetric or clearly not positive semi-definite. */
export declare function normalPortfolioVar(exposures: ArrayLike<number>, cov: import('../drishti-math/drishti-math').Matrix | ArrayLike<ArrayLike<number>>, c: number): number;
/** The component value at risk of each exposure under the normal model, z(c) w_i (cov w)_i / sqrt(w' cov w) (Euler allocation): the components add up to normalPortfolioVar; all zeros when the portfolio's standard deviation is zero. */
export declare function componentNormalVar(exposures: ArrayLike<number>, cov: import('../drishti-math/drishti-math').Matrix | ArrayLike<ArrayLike<number>>, c: number): Float64Array;
/** The value at risk of a Student t distribution with nu degrees of freedom scaled to standard deviation sigma: -mean + sigma sqrt((nu - 2) / nu) t(c; nu); mean is the expected profit. Tends to the normal figure as nu grows. */
export declare function studentTVar(mean: number, sigma: number, nu: number, c: number): number;
/** The expected shortfall of the scaled Student t: -mean + s f(q) (nu + q^2) / ((nu - 1)(1 - c)), q = t(c; nu), s = sigma sqrt((nu - 2) / nu). */
export declare function studentTExpectedShortfall(mean: number, sigma: number, nu: number, c: number): number;
/** The Cornish-Fisher value at risk: the normal quantile z corrected for skewness S and excess kurtosis K, z + (z^2 - 1) S / 6 + (z^3 - 3z) K / 24 - (2 z^3 - 5 z) S^2 / 36, then -mean + sigma z_cf. Refused in words where the expansion is not increasing at z (heavy skewness or kurtosis: it does not give a quantile). */
export declare function cornishFisherVar(mean: number, sigma: number, skewness: number, excessKurtosis: number, c: number): number;
/** The year fraction of a number of days, days / 365 (actual/365 fixed, the one convention the server uses). No other day count and no built-in 252: an annualisation factor is always the caller's argument. NaN gives NaN. */
export declare function yearFraction(days: number): number;

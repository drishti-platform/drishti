<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Robust

## `double mad(Vec x, boolean normalConsistent)`

The median absolute deviation `median |x - median x|`; with `normalConsistent` multiplied by 1.4826 so that it estimates the standard deviation of normal data. NaN for no values.

- since: 0.1.0
- complexity: O(n log n) time, O(n) memory (two sorts)
- accuracy: exact up to the final rounding of the medians; equals scipy.stats.median_abs_deviation on the tables; breakdown point 50 percent

## `double trimmedMean(Vec x, double proportion)`

The mean after discarding the `floor(proportion n)` smallest and the same number of largest values; `proportion` in [0, 0.5).

- since: 0.1.0
- complexity: O(n log n) time, O(n) memory
- accuracy: equals scipy.stats.trim_mean on the tables to 1e-14 relative; breakdown point equal to the proportion

## `double[] winsorise(Vec x, double proportion)`

The values with the `floor(proportion n)` smallest raised to the next smallest kept value and the same number of largest lowered likewise, in the original order.

- since: 0.1.0
- complexity: O(n log n) time, O(n) memory
- accuracy: exact (values are moved, never computed); equals scipy.stats.mstats.winsorize on the tables

## `double huberLocation(Vec x, double c)`

Huber's M-estimate of location: the `mu` that solves `sum psi((x - mu) / s) = 0` for `psi(u) = clamp(u, -c, c)`, with the scale `s = 1.4826 MAD` fixed, by iteratively reweighted means started at the median (`c` 1.345 for 95 percent efficiency at normal data). A zero MAD returns the median. Fails in words when it has not converged in 500 iterations.

- since: 0.1.0
- complexity: O(n) per iteration, 5 to 30 iterations; O(n) memory
- accuracy: the root of the estimating equation to 1e-12 of the scale; against scipy.optimize on the Huber loss to 1e-8 relative

## `Line theilSen(Vec x, Vec y)`

The Theil-Sen line: the slope is the median of `(y_j - y_i) / (x_j - x_i)` over all pairs with different x, the intercept `median y - slope median x`. Breakdown point about 29 percent. The median slope is selected exactly without storing the `n (n - 1) / 2` slopes. Fails in words when all x are equal.

- since: 0.1.0
- complexity: O(n^2) time per round, 2 to 4 rounds; O(1) memory beyond the data (a 65536-bin histogram)
- accuracy: exact: equals scipy.stats.theilslopes on the tables to the last rounding of the median of two slopes

## `RobustCovariance tCovariance(Mat data, double nu)`

A robust covariance: the maximum likelihood estimate of location and scatter of the multivariate t distribution with `nu` degrees of freedom, by the weighted fixed-point iteration `w_i = (nu + p) / (nu + d_i^2)` with `d_i` the Mahalanobis distance, `mu = sum w x / sum w`, `S = sum w (x - mu)(x - mu)' / n`. A small `nu` (4 to 6) downweights outliers strongly; as `nu` grows the result tends to the sample mean and the covariance with divisor n. Positive definite by construction. Fails in words when the data are singular or the iteration has not converged in 1000 iterations.

- since: 0.1.0
- complexity: O(n p^2 + p^3) per iteration, 20 to 200 iterations; O(n p) memory
- accuracy: fixed point of the estimating equations to 1e-11 relative; against an independent numpy iteration on seeded data to 1e-8; nu = 1e9 equals the sample covariance (divisor n) to 1e-6

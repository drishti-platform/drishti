---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Statistics, part 3: regression, principal components, robust statistics, time series"
covers: math-core 0.1.0 (pure Java), packages com.ash.drishtiplatform.math.stats (.descriptive, .sketch, .distribution, .test, .regression, .multivariate, .robust, .series) and .special
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Statistics, part 3

Parts 1 and 2 ([descriptive statistics and sketches](STATISTICS.md), [distributions, tests and random numbers](STATISTICS-2.md)) and the
[numerics guides](NUMERICS-2.md) are the foundation: regression is built on the QR factorisation, the SVD and the Cholesky factor, principal
components on the SVD, the symmetric eigen decomposition and the covariance accumulator, p values on the Student distribution, the periodogram on the FFT.
The signatures are in the generated [reference](../reference/README.md) (`Regression`, `Pca`, `Robust`, `Series`, `Garch`); the result types
(`RegressionFit`, `PcaResult`, `ArFit`, `GarchFit`, `Line`, `RobustCovariance`) and the accumulator are described here. The hands-on version is
[Tutorial 6](../tutorials/06-tall-regression.md), whose code and output are checked against `math-examples`.

**How the numbers are checked.** `python tools/math_tables.py s6` (numpy and scipy, run by hand, nothing is installed by it) writes
`java/math-core/src/test/resources/tables/s6.jsonl`: seeded data and the answers of `numpy.linalg.lstsq` and `scipy.stats.t` (regression, p values),
`numpy.linalg.eigh` (principal components), `scipy.stats` (median absolute deviation, trimmed mean, winsorising, Theil-Sen), `numpy.fft` (periodogram),
`scipy.optimize` (Huber location, GARCH likelihood) and short independent numpy iterations where no library has the estimator (Huber regression, the t covariance, the
Yule-Walker systems). The tests read the file and need no Python; Apache Commons Math 3.6.1 (test scope only) is a second reference for ordinary least squares.
Tolerances are relative to the value unless stated.

## 1. Regression (`Regression`, `RegressionFit`, `RegressionAccumulator`)

**Model.** `y = b0 + b1 x1 + ... + bp xp + e` with `n` observations in the rows of a matrix `X` and the response `y`; `intercept = false` drops `b0`.
Every function returns a `RegressionFit`: coefficients (intercept first), standard errors, t statistics, two-sided p values, `R^2`, adjusted `R^2`,
the error variance estimate, the number of observations and the degrees of freedom. With an intercept `R^2 = 1 - SSE / SST` is about the mean, without
about zero (the uncentred form, as statsmodels and R report it); `adjusted R^2 = 1 - (1 - R^2)(n - 1)/(n - k)` (with `n` in place of `n - 1` without an intercept), `k` the number of parameters.

**Ordinary least squares (`ols`).** `A = [1 X]` is factorised `A = Q R` by Householder reflections ([Numerics, part 2](NUMERICS-2.md)), `b` solves `R b = (Q'y)[0..k)`,
`SSE` is the squared norm of the rest of `Q'y` (so it does not suffer cancellation when the fit is nearly exact), `sigma^2 = SSE / (n - k)` and the
standard errors are `sigma sqrt(diag((R'R)^-1))`, with `R^-1` from back substitution. The normal equations are never formed, so the condition number of the
problem is `cond(A)`, not `cond(A)^2`. A rank-deficient design fails in words (naming the diagonal element of `R`). The p value of `t` is `2 S(|t|)` for the survival function `S` of
Student's distribution with `n - k` degrees of freedom. *Accuracy:* coefficients, standard errors, `R^2` against `numpy.linalg.lstsq` and `scipy.stats.t` on 60 seeded rows to `1e-11` (t `1e-10`, p `1e-10`
relative); against Commons Math `OLSMultipleLinearRegression` with a regressor near 100 on 500 rows to `1e-9`; the NIST StRD exact polynomial Wampler 1 (a degree-5 polynomial with
coefficients all 1 on `x = 0..20`, condition number about `1e13`) recovered to `1e-7` (`R^2` to `1e-14`). *Complexity:* `O(2 n k^2)` time, `O(n k)` memory.

**Weighted least squares (`wls`).** Minimises `sum w_i (y_i - x_i b)^2`: the rows (and the intercept column) are multiplied by `sqrt(w_i)` and ordinary least squares is
applied; `SST = sum w (y - ybar_w)^2` with the weighted mean. Weights must be finite and not negative; rows of weight zero are ignored and not counted.
With all weights 1 the result is bit-identical to `ols` (tested). *Accuracy:* as `ols`, against numpy on seeded data to `1e-11`. *Complexity:* as `ols`.

**Ridge regression (`ridge`).** Minimises `|y - b0 - X b|^2 + lambda |b|^2`; the intercept is not penalised, which is achieved by centring the columns and the response
(the intercept is then `ybar - xbar'b`). With the SVD `Xc = U D V'` of the centred regressors, `b = V diag(d / (d^2 + lambda)) U' yc` exactly; no `X'X` is formed. The effective number of parameters is
`edf = sum d^2 / (d^2 + lambda)`, the degrees of freedom `n - edf - 1` (with an intercept), and the error variance `SSE / df`. A ridge estimate is biased, so
there are no classical standard errors, t statistics or p values (they are NaN). The columns are *not* rescaled: standardise them first (or use
`Pca.fit(..., true)`) when their units differ. `lambda = 0` equals `ols` to `1e-10` (tested) and the slopes shrink monotonically as `lambda` grows (tested). *Accuracy:* against the closed
form `(Xc'Xc + lambda I)^-1 Xc'yc` solved by numpy on seeded data to `1e-11`. *Complexity:* `O(n p min(n, p))` per Jacobi sweep, 6 to 10 sweeps.

**Huber regression (`huber`).** Huber's M-estimator minimises `sum rho(r_i / s)` with `rho(u) = u^2/2` for `|u| <= c` and `c |u| - c^2/2` beyond. It is computed by iteratively reweighted
least squares: start at `ols`; with residuals `r`, the scale `s = median |r| / 0.6745` (the median absolute residual scaled to a normal standard deviation, re-estimated every iteration), weights
`min(1, c s / |r_i|)`, a weighted least squares step; stop when the largest relative coefficient change is below `1e-10` (it fails in words after 200 iterations). `c = 1.345` gives 95 percent efficiency at normal
errors. A residual of exactly zero everywhere (`s = 0`) returns the least squares fit. Standard errors use Huber's asymptotic formula
`s^2 [sum psi(u)^2 / (n - k)] / [mean psi'(u)]^2 (X'X)^-1` with `psi(u) = clamp(u, -c, c)`; the p values use `n - k` degrees of freedom; `R^2` is that of the final residuals (not downweighted). The error variance reported is `s^2`. With
a few percent of responses wrong by many standard deviations the Huber coefficients stay near the truth where least squares does not (Tutorial 6). Breakdown is
good for outliers in the response and none for leverage points (outliers in `X`). *Accuracy:* the coefficients against an independent numpy implementation of the same iteration to `1e-8`. *Complexity:* `O(2 n k^2)` per iteration, 10 to 30 iterations.

**`residuals(x, y, fit)`** gives `y - X b` in row order; `RegressionFit.predict(row)` the fitted value of one row.

**Tall data (`RegressionAccumulator`, `olsOfSpan`).** The accumulator is an `Accumulator` ([Statistics, part 1](STATISTICS.md)): rows of `p + 1` values (regressors then response) in chunks of any length
(a chunk may end inside a row), `merge` of two accumulators equals the accumulator of the union, `result()` can be read at any time. The state is a `CovarianceAccumulator` of the `p + 1` columns: the mean and the matrix `C` of centred cross-products, about the first row and in blocks of 128 rows
combined by Pebay's formulas, so a large level of a variable costs no digits and the chunk lengths change no bit. With an intercept `S_xx b = S_xy` is solved by Cholesky, `b0 = ybar - xbar'b`,
`SSE = S_yy - b'S_xy`, `SST = S_yy` and `Var(b0) = sigma^2 (1/n + xbar' S_xx^-1 xbar)`, `Var(b_j) = sigma^2 (S_xx^-1)_jj`. Without an intercept the raw
cross-products are recovered exactly from the centred ones (`G = S_xx + n xbar xbar'`, `g = S_xy + n xbar ybar`, `yy = S_yy + n ybar^2`) and `G b = g` is solved. The price of the normal equations is the squared condition number
and the subtraction `SSE = S_yy - b'S_xy` (which loses digits when `R^2` is within `1e-10` of 1): use `Regression.ols` when the columns are nearly collinear or the fit nearly exact and the data fit in memory. Weighted tall regression:
multiply each row (regressors, intercept excluded, and response) by `sqrt(w)` before adding it. `olsOfSpan(span, p, intercept)` reads a `Span` (for example a mapped file, [Memory](../MEMORY.md)) chunk by chunk through the accumulator.
*Accuracy:* equals `ols` on the seeded data to `1e-9` (coefficients, `R^2`) and `1e-8` (standard errors); the result is bit-identical whatever the chunk lengths and merges of two halves agree to `1e-11`; a regressor at level `1e6` with spread 0.3 gives the slope of `ols` to `1e-8`
(tested). *Complexity:* `O(n p^2)` time, `O(p^2)` memory, independent of `n`.

## 2. Principal components (`Pca`, `PcaResult`)

**Maths.** For data with rows `x_i`, mean `m` and (optionally) standard deviations `s_j`, the centred (standardised) matrix `Z = (X - m)/s` has sample covariance `Z'Z/(n - 1)`; its eigenvectors, ordered by decreasing eigenvalue, are the principal
components and the eigenvalues are the variances along them. `standardise = true` analyses the correlation matrix (a constant column then fails in words). Each component is a unit vector whose sign is fixed so that its entry of largest magnitude is positive (the first such entry), so that the same
data always give the same signs.

**`fit(data, standardise)`.** The SVD `Z/sqrt(n - 1) = U D V'` by one-sided Jacobi ([Numerics, part 2](NUMERICS-2.md)): the columns of `V` are the components and `D^2` the variances, so small variances keep their relative accuracy (the covariance matrix is
never formed). `min(n, p)` components come back. The column means use a second pass to remove the rounding of the first. *Accuracy:* variances against `numpy.linalg.eigh` of the covariance and correlation matrix of 200 seeded rows from correlated columns
of very different scale to `1e-10` relative, components to `1e-8` absolute. *Complexity:* `O(n p min(n, p))` per sweep, `O(n p)` memory.

**`ofCovariance(summary, standardise)`.** For data streamed through a `CovarianceAccumulator` ([Statistics, part 1](STATISTICS.md)): the eigen decomposition of `summary.covariance(1)` (or the correlation matrix) by cyclic Jacobi, reordered descending, tiny negative values clamped to zero. Same
result as `fit` to `1e-9` relative in the variances and `1e-6` in the components in the tests; the squares of the data's singular values are not available, so variances below about `1e-8` of the largest are accurate only in absolute terms. *Complexity:* `O(p^3)` per sweep, `O(p^2)` memory, independent of `n`.

**`PcaResult`.** `variances` (descending), `explainedRatio` (each over the total), `components` (a `p x k` matrix, one per column), the `mean` and `scale` used. `componentsFor(fraction)` is the smallest number of components that carries the fraction
of the variance; `transform(data, k)` gives the scores `((x - mean)/scale) V_k`; `inverseTransform(scores)` rebuilds rows from the first `k` columns of scores (with all components the data are rebuilt to `1e-10`, tested), the basis of dimension reduction and of
risk factor models.

## 3. Robust statistics (`Robust`, `Line`, `RobustCovariance`)

An estimator is robust when a few wild observations cannot move it far; the *breakdown point* is the largest fraction of the data that can be replaced by arbitrary values before the estimate can be taken anywhere. The mean breaks down at `1/n`, the median at 50 percent.
NaN in the data is refused by every function here.

**`mad(x, normalConsistent)`.** The median absolute deviation `median |x - median x|` (breakdown 50 percent), multiplied by `1/0.6744897501960817 = 1.4826` with `normalConsistent` so that it estimates the standard deviation of normal data. Medians are the average of the two middle values for even `n` (quantile
rule 7, [Statistics, part 1](STATISTICS.md)). *Accuracy:* equals `scipy.stats.median_abs_deviation` (raw and `scale="normal"`) to `1e-13`. *Complexity:* `O(n log n)`.

**`trimmedMean(x, proportion)`.** Sort, discard `g = floor(proportion n)` values at each end, average the rest; `proportion` in `[0, 0.5)`, breakdown equal to the proportion. *Accuracy:* equals `scipy.stats.trim_mean` to `1e-12`. **`winsorise(x, proportion)`.** The `g` smallest values are raised to the
`(g + 1)`-th smallest and the `g` largest lowered to the `(g + 1)`-th largest, in the original order (exact: values are moved, never computed); equals `scipy.stats.mstats.winsorize` on the tables. *Complexity:* `O(n log n)`, `O(n)` memory.

**`huberLocation(x, c)`.** The `mu` that solves `sum psi((x_i - mu)/s) = 0`, `psi(u) = clamp(u, -c, c)`, with `s = 1.4826 MAD` held fixed, by iteratively reweighted means from the median: `mu <- sum w x / sum w`, `w = min(1, c s/|x - mu|)`; the objective is convex, so the iteration converges
to the unique root, stopped at a change below `1e-13 s` (fails in words after 500 iterations); a zero MAD returns the median. *Accuracy:* against `scipy.optimize.minimize_scalar` on the Huber loss to `1e-8` (the tests also assert that on 100 values with three gross outliers it lies nearer the centre of the bulk than the mean). *Complexity:* `O(n)` per iteration, 5 to 30 iterations.

**`theilSen(x, y)`.** The line with slope the median of `(y_j - y_i)/(x_j - x_i)` over all pairs with `x_i != x_j` and intercept `median y - slope median x` (the convention of `scipy.stats.theilslopes`); breakdown about 29 percent; pairs with equal `x` are skipped. The `n(n - 1)/2` slopes are never stored: the median (one rank, or the mean of two) is selected exactly by repeated histogramming. Each round counts the slopes of the current range into 65,536 equal bins in one pass over the pairs, locates the bin holding the wanted rank, and either sorts that bin's contents (when at most `2^20`
values) or restarts with the range narrowed to that bin's smallest and largest value; because bin index is monotone in the slope, the rank bookkeeping is exact, ties and all-equal slopes included (a range of one value returns at once). A slope that is not finite (x values so close that the quotient overflows) is refused. *Accuracy:* exact (selection, not
estimation): equals scipy on 150 seeded points with tied x and 10 outliers to `1e-12`; the selection equals a full sort for every rank tested at memory budgets from 16 values to `2^20`. *Complexity:* `O(n^2)` per round, 2 to 4 rounds, `O(1)` memory beyond the data; for `n` beyond about `3e4` the quadratic time is the limit (subsample, or use `huber`).

**`tCovariance(data, nu)`.** A robust location `mu` and scatter `S` for the rows of a matrix: the maximum likelihood estimate for the multivariate t distribution with `nu` degrees of freedom, by the fixed point of
`d_i^2 = (x_i - mu)' S^-1 (x_i - mu)`, `w_i = (nu + p)/(nu + d_i^2)`, `mu = sum w x / sum w`, `S = (1/n) sum w (x - mu)(x - mu)'`
(the EM iteration; Kent, Tyler and Vardi 1994). Observations far from the bulk get small weights (returned), `S` is positive definite by construction (a singular data set fails in words) and the iteration is started at the sample mean and covariance. With `nu` between 3 and 6 it resists a few percent of
contamination (the breakdown point of this M-estimator is at most `1/(p + 1)`, below that of the MCD); as `nu` grows the weights tend to 1 and the result to the sample mean and covariance with divisor `n` (to `1e-6` at `nu = 1e9`, tested). Stops when the largest relative change of `mu` and `S` is below `1e-12`
(fails in words after 1000 iterations). *Accuracy:* against an independent numpy iteration on 300 seeded rows (6 shifted by 25) to `1e-8`. *Complexity:* `O(n p^2 + p^3)` per iteration, 20 to 200 iterations.

## 4. Time series (`Series`, `ArFit`)

All functions take the observations in time order. Rolling windows return the `n - w + 1` windows wholly inside the data; value `i` is the window ending at observation `i + w - 1`.

**Exponentially weighted averages.** `ewma(x, alpha)`: `s_0 = x_0`, `s_t = alpha x_t + (1 - alpha) s_{t-1}`. `ewmaVariance(returns, lambda, initial)`: the variance forecast `h_{t+1} = lambda h_t + (1 - lambda) r_t^2` of the RiskMetrics family, returned as `n + 1` values `h_0 ... h_n` (`h_0 = initial`; the last is the forecast for the period after the data); a
NaN `initial` is replaced by the mean square of the first `min(n, 30)` returns. The recursion has only positive terms, so the relative error stays below `n eps`. The decay `lambda = 0.94` is the usual daily choice; `lambda` in `[0, 1)`. *Complexity:* `O(n)`.

**`difference(x, lag, order)`.** `order` passes of `y_t = x_t - x_{t-lag}`; `n - lag * order` values (none if the series is too short). Removes a trend (`lag` 1, order 1 or 2) or a season (`lag` = the period).

**Rolling windows.** `rollingMean` keeps a running sum, adds the new value, subtracts the leaving one and recomputes the sum from scratch every `w` steps, so rounding cannot accumulate beyond `w` steps (cost amortised `O(1)`). `rollingVariance(x, w, ddof)` tracks the mean and the sum of squared deviations
`M2` of the window about the first value of the current block of `w` windows (so a level of `1e9` costs no digits) with the exact replacement update `mean' = mean + (a - r)/w`, `M2' = M2 + (a - r)(a - mean' + r - mean)` for the entering `a` and leaving `r`, recomputed
exactly every `w` steps; the divisor is `w - ddof`. `rollingMax` and `rollingMin` use a monotone queue (each value enters and leaves once; exact). Values must be finite for the mean and variance, not NaN for the extremes (refused in words).
*Accuracy:* mean to `1e-6` and variance to `1e-9` relative against the two-pass computation per window on 1000 values at level `1e9` with spread 10 and window 17; extremes exact. *Complexity:* `O(n)` time, `O(w)` extra for the extremes.

**Autocorrelation (`autocorrelation`).** With `d_t = x_t - mean`, `gamma_k = (1/n) sum_{t=k}^{n-1} d_t d_{t-k}` (divisor `n` at every lag, which keeps the autocovariance sequence positive semidefinite) and `rho_k = gamma_k / gamma_0` for lags `0 ... maxLag` (`maxLag < n`);
all NaN for a constant series. Direct sums: `O(n maxLag)`; for `maxLag` of the order of `n` use the periodogram below, which is the same information. *Accuracy:* against numpy on 1200 seeded values to `1e-12`. **`partialAutocorrelation`.** The Durbin-Levinson recursion on `rho`: `phi_kk = (rho_k - sum_{j<k} phi_{k-1,j} rho_{k-j}) / (1 - sum_{j<k} phi_{k-1,j} rho_j)`,
`phi_kj = phi_{k-1,j} - phi_kk phi_{k-1,k-j}`; the value at lag `k` is `phi_kk`, the correlation of `x_t` and `x_{t-k}` after removing the linear effect of the lags in between. For an autoregression of order `p` it cuts off after lag `p`. *Accuracy:* against numpy solving each Yule-Walker system to `1e-11` absolute.
*Complexity:* `O(n maxLag + maxLag^2)`.

**Autoregression (`autoregression`, `ArFit`).** The model `x_t - mu = sum_{j=1..p} phi_j (x_{t-j} - mu) + e_t` is fitted by the Yule-Walker equations `Gamma phi = gamma` (Toeplitz in the autocovariances above), solved by the Durbin-Levinson recursion; with divisor `n` the fitted model is always stationary. The noise variance is
`gamma_0 prod (1 - phi_kk^2)`. A constant series fails in words. `ArFit.forecast(history, steps)` forecasts recursively from the last `p` values: each step uses the forecasts before it, so the forecast decays to the mean. *Accuracy:* the coefficients against numpy solving the Yule-Walker system to `1e-10`; the generating
`(0.6, -0.25)` recovered within the sampling error on 1200 values. *Complexity:* `O(n p + p^2)`. Yule-Walker is consistent and fast; for short series with roots near the unit circle, least squares on the lagged values (`Regression.ols`) has less bias.

**Preview** (may still change): returns, cumulative figures, `drawdown` and `resample`.

**Changes and cumulative figures.** `relativeChanges(p)`: `p_{i+1} / p_i - 1`; `logChanges(p)`: `ln(p_{i+1} / p_i)`; `n - 1` values, values positive and finite. `cumulativeSum(x)`: the running sum with Neumaier compensation; a NaN stays NaN from there on. `cumulativeReturns(r)`: `(1 + r_0) ... (1 + r_i) - 1`, computed as `expm1` of the running sum of `log1p` so small returns keep their digits; a return of -1 ends at -1 for good, below -1 is refused.

**`drawdown(x, absolute)`.** Relative (positive values: a price or a wealth index): `x_i / max(x_0 ... x_i) - 1`. Absolute (any sign, a cumulative profit and loss): `x_i - max(x_0 ... x_i)`. The result (`Drawdown`) holds the series, the most negative value (0 when there is none) and the indexes of its peak and trough (-1 when there is none, the first on a tie).

**`resample(t, values, at, method)`.** Values at other times from observations at strictly increasing `t`: `LINEAR` interpolates, `PREVIOUS` carries the last observation at or before the time. Outside the observed span the value is NaN. For curves with other shapes or extrapolation use `Interpolate.curve` ([Applied maths](APPLIED.md)).

**Periodogram and seasonality (`periodogram`, `dominantPeriod`).** `P_k = |X_k|^2 / n` for the discrete Fourier transform `X` of the mean-removed series, `k = 0 ... n/2` (frequency `k/n` cycles per observation); the FFT of any length ([Numerics, part 2](NUMERICS-2.md)). Parseval: the variance (divisor `n`) equals `(1/n)` times the sum over all `n` frequencies, i.e. twice each
`P_k` for `1 <= k < n/2` and once `P_{n/2}` for even `n` (tested to `1e-10`). A cycle of period `T` observations appears as a peak at `k = n/T`; `dominantPeriod` returns `n/k` for the largest `P_k`, `k >= 1`: exact for a period that divides `n` (a 12-observation season in 240 values gives 12), within the spacing of the frequencies otherwise.
*Accuracy:* against `numpy.fft.rfft` to `1e-12` of the largest value. *Complexity:* `O(n log n)`.

## 5. GARCH(1,1) (`Garch`, `GarchFit`)

**Model.** Zero-mean returns `r_t = sqrt(h_t) z_t` with independent standard normal `z_t` and `h_t = omega + alpha r_{t-1}^2 + beta h_{t-1}`, `omega, alpha, beta > 0`, `alpha + beta < 1`; the long-run variance is `omega / (1 - alpha - beta)` and a shock to the variance halves in
`ln(1/2) / ln(alpha + beta)` periods. Subtract a mean first if the returns have one.

**Estimation.** Gaussian quasi maximum likelihood: maximise `-1/2 sum_t [ln 2 pi + ln h_t + r_t^2/h_t]` with `h_0` the mean square of the returns. The returns are divided by their root mean square before the search and `omega` multiplied back (so the optimiser always sees unit scale). The constraints are met by
construction: the search runs over `a = ln omega`, `b = logit(alpha + beta)` and `c = logit(alpha / (alpha + beta))`, so `omega > 0`, `alpha, beta > 0` and `alpha + beta < 1` for every point. The optimiser is `Optimise.nelderMead` of [Applied maths](APPLIED.md), a simplex (reflection 1, expansion 2, contraction 1/2, shrink 1/2; no derivatives) started at
`omega = 0.05, alpha = 0.05, beta = 0.9` and restarted from its best point with a smaller simplex until a restart improves the likelihood by less than `1e-12` relative (at most 6 runs of at most 2000 iterations); `converged` reports whether the last simplex met its tolerances (spread of values `1e-14` relative, size `1e-7`).
At least 50 returns are needed; all-zero returns fail in words. *Accuracy:* the likelihood is flat along the ridge of constant persistence, so the parameters are known only to about their standard errors (a few hundredths on 2000 returns, strongly negatively correlated) whatever the optimiser does; the log likelihood at the optimum agrees with `scipy` SLSQP on the same 2000 seeded returns to `1e-6`
absolute (they differ by `2e-12`), with `alpha` and `beta` within 0.02 and 0.03; on 40,000 simulated returns with `omega = 2e-6, alpha = 0.08, beta = 0.9` the estimates are within 0.015 and 0.02 (tested). *Complexity:* `O(n)` per likelihood evaluation, a few hundred to a few thousand evaluations. (`Garch` calls the one `Optimise.nelderMead` with step 0.3, restart step 0.05, tolerances `1e-14` and `1e-7`, 2000 iterations and 6 runs.)

**`GarchFit`.** `omega, alpha, beta`, `logLikelihood`, `iterations`, `converged`; `persistence()`, `unconditionalVariance()`; `variances(returns)` is the recursion `h_0 ... h_n` over the sample (`h_n` the forecast for the next period); `forecastVariance(returns, steps)` is the variance `steps` periods ahead,
`h_unc + (alpha + beta)^(steps - 1) (h_n - h_unc)`, which decays to the long-run variance.

## 6. What is not here

Multivariate and exponentially weighted covariance forecasts, GARCH with other lags or with asymmetric terms, ARMA and ARIMA fitting by likelihood, unit-root tests and the minimum covariance determinant are not provided; the value-at-risk family that uses these tools is the quant part.

See also: [Tutorial 11](../tutorials/11-spectra-and-low-rank.md) (periodogram and SVD), the [cookbook](../COOKBOOK.md) (recipes 5, 6, 10, 16, 19) and [pitfalls and memory](PITFALLS.md).

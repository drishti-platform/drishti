<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Series

## `double[] ewma(Vec x, double alpha)`

Exponentially weighted moving average `s_0 = x_0`, `s_t = alpha x_t + (1 - alpha) s_{t-1`} with `alpha` in (0, 1]; NaN propagates.

- since: 0.1.0
- complexity: O(n) time, O(n) memory (the result)
- accuracy: one multiply-add per step, error below n eps relative for positive data

## `double[] ewmaVariance(Vec returns, double lambda, double initial)`

The exponentially weighted variance forecast `h_{t+1` = lambda h_t + (1 - lambda) r_t^2} (the recursion of the RiskMetrics family), `lambda` in [0, 1). Returns `n + 1` values: `h_0 = initial` and one forecast after each return, the last being the forecast for the period after the data. A NaN `initial` means the mean square of the first `min(n, 30)` returns.

- since: 0.1.0
- complexity: O(n) time, O(n) memory (the result)
- accuracy: one multiply-add per step; all terms positive, so the relative error is below n eps

## `double[] difference(Vec x, int lag, int order)`

The `order`-th difference at `lag`: apply `y_t = x_t - x_{t-lag`} `order` times; `n - lag * order` values (none when the series is too short).

- since: 0.1.0
- complexity: O(n order) time, O(n) memory
- accuracy: one subtraction per value and pass: exact when the operands are within a factor of two

## `double[] rollingMean(Vec x, int w)`

The mean of every window of `w` consecutive values; the running sum is recomputed exactly every `w` steps, so rounding does not accumulate. Values must be finite.

- since: 0.1.0
- complexity: O(n) time, O(n) memory (the result)
- accuracy: within 2 w eps of the window's own mean relative to the largest value in it

## `double[] rollingVariance(Vec x, int w, int ddof)`

The variance of every window of `w` values with divisor `w - ddof`, by the exact update of mean and sum of squares about the mean, recomputed from scratch every `w` steps. Values must be finite.

- since: 0.1.0
- complexity: O(n) time, O(n) memory (the result)
- accuracy: within 4 w eps of the two-pass variance of the window relative to the variance plus the squared mean change within it

## `double[] rollingMax(Vec x, int w)`

The largest value of every window of `w` values (a monotone queue, each value enters and leaves once). Values must not be NaN.

- since: 0.1.0
- complexity: O(n) time, O(w) memory beyond the result
- accuracy: exact (values are selected, never computed)

## `double[] rollingMin(Vec x, int w)`

The smallest value of every window of `w` values. Values must not be NaN.

- since: 0.1.0
- complexity: O(n) time, O(w) memory beyond the result
- accuracy: exact (values are selected, never computed)

## `double[] autocorrelation(Vec x, int maxLag)`

The sample autocorrelations at lags 0 to `maxLag` (lag 0 is 1): autocovariance with divisor `n` at every lag over the variance; all NaN for a constant series.

- since: 0.1.0
- complexity: O(n maxLag) time, O(n) memory
- accuracy: against an independent numpy computation on seeded data to 1e-12 absolute; the divisor n at every lag keeps the autocorrelation matrix positive semidefinite

## `double[] partialAutocorrelation(Vec x, int maxLag)`

The partial autocorrelations at lags 0 to `maxLag` (lag 0 is 1) by the Durbin-Levinson recursion on the sample autocorrelations.

- since: 0.1.0
- complexity: O(n maxLag + maxLag^2) time, O(n) memory
- accuracy: against numpy solving each Yule-Walker system on seeded data to 1e-11 absolute

## `ArFit autoregression(Vec x, int order)`

Fits an autoregression of the given order by the Yule-Walker equations (Durbin-Levinson on the autocovariances with divisor `n`), which always give a stationary model; the noise variance is `gamma_0 prod (1 - phi_kk^2)`. Fails in words for a constant series.

- since: 0.1.0
- complexity: O(n order + order^2) time, O(n) memory
- accuracy: against numpy solving the Yule-Walker system on seeded data to 1e-11 absolute; on 20000 simulated values the coefficients are within three standard errors of the generating ones

## `double[] periodogram(Vec x)`

The periodogram `|X_k|^2 / n` of the mean-removed series at frequencies `k / n` cycles per observation, `k = 0 ... n / 2`, by the FFT (any length). The variance of the series (divisor n) is `1 / n` times the sum over all `n` frequencies (Parseval): twice each value for `1 <= k < n / 2` and once the value at `k = n / 2` of an even length. A cycle of period `P` observations shows as a peak at `k = n / P`.

- since: 0.1.0
- complexity: O(n log n) time, O(n) memory
- accuracy: FFT accuracy: 4 log2(n) eps relative to the total power; against numpy rfft on seeded data to 1e-12 relative

## `double dominantPeriod(Vec x)`

The period, in observations, of the strongest cycle: `n / k` for the largest periodogram value at `k >= 1` (the first on a tie). The resolution is the spacing of the `n / k`; NaN for fewer than 4 values.

- since: 0.1.0
- complexity: O(n log n) time, O(n) memory
- accuracy: exact for a cycle whose period divides n; otherwise within the frequency spacing 1 / n

## `double[] relativeChanges(Vec values)`

PREVIEW: Relative changes of a series, `r[i] = x[i + 1] / x[i] - 1`: `n - 1` values (none for fewer than two values). Values must be positive and finite.

- since: 0.4.0
- complexity: O(n) time, O(n) memory (the result)
- accuracy: one subtraction and one division per value; against exact BigDecimal references to 1e-12 relative

## `double[] logChanges(Vec values)`

PREVIEW: Log changes of a series, `r[i] = ln(x[i + 1] / x[i])`: `n - 1` values (none for fewer than two values). Values must be positive and finite.

- since: 0.4.0
- complexity: O(n) time, O(n) memory (the result)
- accuracy: log1p of the relative change while the two values are within a factor of two, so small changes keep their digits; against exact BigDecimal references to 1e-12 relative

## `double[] cumulativeSum(Vec x)`

PREVIEW: The running compensated sum `c_i = x_0 + ... + x_i`; a NaN makes every later value NaN.

- since: 0.4.0
- complexity: O(n) time, O(n) memory (the result)
- accuracy: Neumaier compensation: each value within a few units in the last place of the exact running sum unless the terms cancel heavily

## `double[] cumulativeReturns(Vec returns)`

PREVIEW: The cumulative return of simple returns, `c_i = (1 + r_0) ... (1 + r_i) - 1`. A return of -1 ends at -1 for good; a return below -1 (met before that) is refused. Returns must be finite.

- since: 0.4.0
- complexity: O(n) time, O(n) memory (the result)
- accuracy: the compensated sum of log1p, then expm1: small changes keep their digits; against exact BigDecimal references to 1e-12 relative

## `Drawdown drawdown(Vec x, boolean absolute)`

PREVIEW: The drawdown of a series. With `absolute` false the values must be positive (a price, a wealth index) and `dd_i = x_i / max(x_0 ... x_i) - 1`; with `absolute` true (any sign, a cumulative profit and loss) `dd_i = x_i - max(x_0 ... x_i)`. The maximum drawdown is the most negative value (0 when there is none), with the indexes of its peak and trough (-1 when there is none; the first on a tie). Values must be finite.

- since: 0.4.0
- complexity: O(n) time, O(n) memory (the result)
- accuracy: one subtraction and at most one division per value; against exact BigDecimal references to 1e-12 relative

## `double[] resample(Vec t, Vec values, Vec at, ResampleMethod method)`

PREVIEW: Resamples a series observed at times `t` (strictly increasing) onto the times `at`: `ResampleMethod#LINEAR` interpolates between the observations, `ResampleMethod#PREVIOUS` carries the last observation at or before each time forward. Outside the observed span (and with no observations) the value is NaN: nothing is invented.

- since: 0.4.0
- complexity: O(n + m log n) time for n observations and m new times, O(m) memory (the result)
- accuracy: exact at the observation times; between them one linear interpolation, against exact BigDecimal references to 1e-12 relative

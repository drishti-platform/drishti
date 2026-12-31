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

<!--
  Drishti Elements

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY.

  This file is the proprietary property of Ashutosh Sinha.
  Copying, use, modification or distribution of this file, via any medium,
  is not permitted except with the express prior written permission of the
  copyright holder.

  See the LICENSE file in the root of this repository.
-->

# drishti-math

Maths in the browser for previews and presentation, with the server maths' names and definitions: statistics (compensated sums, moments, quantiles under the nine rules, ranks, covariance and correlation, weighted moments, least squares, histograms), special functions and distributions, time series (EWMA, rolling windows, differences, curves, returns, drawdown, resampling), a worker runner for large arrays and the preview marker

Bundle `elements/drishti-math/drishti_math.js`, global `Drishti.elements.math`, declarations `elements/drishti-math/drishti-math.d.ts`; layer 1, stability [preview](../POLICY.md#stability-tiers), since 5.0.0, bundle 88,437 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |

## drishti_math-core.js

### class `MathError`

The error every function of the library throws for an input it refuses (an empty vector where a value is needed, a NaN where a rule forbids one, a size that does not match). The message says what was wrong in words.

#### `new MathError(message)`

| Parameter | Type | Meaning |
|---|---|---|
| `message` | `string` |  |

### `f64(x, name)`

The values as a Float64Array: a Float64Array is returned as it is (read in place, never changed); any other array-like of numbers is copied. A null or undefined element becomes NaN (a hole, then each function's NaN rule applies); any other element that is not a number is a MathError.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `[name]` | `string` | the argument's name for the error message |

Returns `Float64Array`.

### `hasNaN(x)`

Whether any value is NaN.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |

Returns `boolean`.

### `sum(x)`

The compensated (Neumaier) sum: the rounding error of each addition is carried and added back, so the result is within a few units in the last place of the exact sum whatever the order and the magnitudes. 0 for no values; NaN when any value is NaN; an infinity when the values hold one (and no NaN or opposite infinity).

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |

Returns `number`.

### class `Matrix`

A dense matrix, row-major: element (i, j) is `data[i * cols + j]`. Every matrix argument of the library is one of these or an array of equal-length rows (copied into one).

#### `new Matrix(rows, cols, data)`

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `number` |  |
| `cols` | `number` |  |
| `[data]` | `ArrayLike&lt;number&gt;` | rows * cols values, row-major (default zeros); a Float64Array is kept, not copied |

#### `Matrix.get(i, j)`

The element (i, j).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |
| `j` | `number` |  |

Returns `number`.

#### `Matrix.set(i, j, v)`

Sets the element (i, j).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |
| `j` | `number` |  |
| `v` | `number` |  |

Returns `void`.

#### `Matrix.row(i)`

A copy of row i.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `Float64Array`.

#### `Matrix.column(j)`

A copy of column j.

| Parameter | Type | Meaning |
|---|---|---|
| `j` | `number` |  |

Returns `Float64Array`.

#### `Matrix.toRows()`

The rows as plain arrays (for display and JSON).

Returns `number[][]`.

#### `Matrix.clone()`

A copy.

Returns `Matrix`.

#### `static Matrix.fromRows(rows)`

A matrix from an array of equal-length rows.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` |  |

Returns `Matrix`.

#### `static Matrix.identity(n)`

The identity matrix.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `Matrix`.

### `asMatrix(a, name)`

A Matrix from a Matrix (returned as it is) or an array of rows.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` |  |
| `[name]` | `string` |  |

Returns `Matrix`.

### `sorted(x)`

The values sorted ascending in a new Float64Array (the input is not changed). NaN sorts last.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |

Returns `Float64Array`.

## drishti_math-stats.js

### `QUANTILE_RULES`

The names of the quantile rules.

### `BIAS`

The bias forms of the shape statistics (the server's Bias).

### `TIES`

The tie rules of rank (the server's TieRule).

### `WEIGHT_KINDS`

The weight kinds of weightedVariance (the server's WeightKind).

### `summary(x)`

Every descriptive figure of the values: count, mean, min, max, the sample and population variances, and the sample (G1, G2) and population (g1, g2) skewness and excess kurtosis. No values: count 0 and NaN for the rest; any NaN: NaN for every figure but the count.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |

Returns `{count: number, mean: number, min: number, max: number, sampleVariance: number, populationVariance: number, sampleSkewness: number, sampleExcessKurtosis: number, populationSkewness: number, populationExcessKurtosis: number}`.

### `mean(x)`

The arithmetic mean; NaN for no values or when any value is NaN.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |

Returns `number`.

### `variance(x, ddof)`

The variance with divisor `n - ddof` (1 the sample variance, 0 the population variance); NaN when `n &lt;= ddof` or a value is NaN.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `ddof` | `number` |  |

Returns `number`.

### `stdDev(x, ddof)`

The standard deviation, the square root of `variance`.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `ddof` | `number` |  |

Returns `number`.

### `skewness(x, b)`

The skewness: 'SAMPLE' is the adjusted G1 (NaN below three values), 'POPULATION' the moment form g1; NaN for zero variance.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `b` | `'SAMPLE'\|'POPULATION'` |  |

Returns `number`.

### `excessKurtosis(x, b)`

The excess kurtosis (0 for a normal distribution): 'SAMPLE' is G2 (NaN below four values), 'POPULATION' g2; NaN for zero variance.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `b` | `'SAMPLE'\|'POPULATION'` |  |

Returns `number`.

### `min(x)`

The smallest value; NaN if any value is NaN. No values: a MathError.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |

Returns `number`.

### `max(x)`

The largest value; NaN if any value is NaN. No values: a MathError.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |

Returns `number`.

### `quantile(x, p, rule)`

The quantile of `p` (0..1) under a rule of Hyndman and Fan (named, no default): 'R7' (R, NumPy and PERCENTILE.INC), 'R1' (the inverse of the empirical distribution: the k-th worst scenario), 'R6' (PERCENTILE.EXC), 'R8' (median-unbiased) and the others. No values, a probability outside [0, 1] or any NaN: a MathError.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `p` | `number` |  |
| `rule` | `string` |  |

Returns `number`.

### `quantiles(x, ps, rule)`

Several quantiles of the same values, from one sort.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `ps` | `ArrayLike&lt;number&gt;` |  |
| `rule` | `string` |  |

Returns `Float64Array`.

### `quantileSorted(s, p, rule)`

The quantile of values already sorted ascending (the order is trusted, not checked): O(1).

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `ArrayLike&lt;number&gt;` |  |
| `p` | `number` |  |
| `rule` | `string` |  |

Returns `number`.

### `median(x)`

The median: the quantile of 0.5 under R7 (the mean of the two middle values for an even count).

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |

Returns `number`.

### `covariance(x, y, ddof)`

The covariance with divisor `n - ddof`; NaN when the divisor is not positive.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `y` | `ArrayLike&lt;number&gt;` |  |
| `ddof` | `number` |  |

Returns `number`.

### `correlation(x, y)`

The Pearson correlation, clamped to [-1, 1]; NaN for fewer than two values or a constant vector.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `y` | `ArrayLike&lt;number&gt;` |  |

Returns `number`.

### `covarianceMatrix(data, ddof)`

The covariance matrix of the columns of `data` (rows are observations), divisor `rows - ddof`; symmetric by construction.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` |  |
| `ddof` | `number` |  |

Returns `Matrix`.

### `correlationMatrix(data)`

The correlation matrix of the columns of `data`: unit diagonal, entries in [-1, 1] (NaN where a column is constant).

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` |  |

Returns `Matrix`.

### `rank(x, ties)`

The rank of each value, 1 for the smallest; ties by the rule: 'AVERAGE', 'MIN' or 'MAX'. NaN: a MathError.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `ties` | `'AVERAGE'\|'MIN'\|'MAX'` |  |

Returns `Float64Array`.

### `spearman(x, y)`

The Spearman rank correlation: the Pearson correlation of the average ranks.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `y` | `ArrayLike&lt;number&gt;` |  |

Returns `number`.

### `weightedMean(x, w)`

The weighted mean sum(w x) / sum(w); NaN when the weights sum to zero. Weights must not be negative.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `w` | `ArrayLike&lt;number&gt;` |  |

Returns `number`.

### `weightedVariance(x, w, kind, ddof)`

The weighted variance about the weighted mean: 'FREQUENCY' divides by sum(w) - ddof, 'RELIABILITY' by sum(w) - sum(w^2) / sum(w) (ddof ignored); NaN when the divisor is not positive.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `w` | `ArrayLike&lt;number&gt;` |  |
| `kind` | `'FREQUENCY'\|'RELIABILITY'` |  |
| `ddof` | `number` |  |

Returns `number`.

### `histogram(x, bins, lo, hi)`

A histogram of `bins` equal-width bins over [lo, hi] (NaN for either takes the values' own minimum or maximum): counts[i] holds the values in edges[i] &lt;= v &lt; edges[i + 1], the last bin also holding hi; values outside the range are not counted (outside says how many). NaN in the values: a MathError. A single repeated value with no range given gets [v - 0.5, v + 0.5]; with one bound given and equal to the data's, the other is set 1 beyond it (a given bound is never changed). No server twin.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `bins` | `number` | at least 1 |
| `lo` | `number` | NaN for the minimum |
| `hi` | `number` | NaN for the maximum |

Returns `{edges: Float64Array, counts: Float64Array, outside: number}`.

```js
histogram([1, 2, 2, 3, 9], 4, 0, 8)   // → {edges: [0, 2, 4, 6, 8], counts: [1, 3, 0, 0], outside: 1}
```

## drishti_math-regression.js

### `ols(x, y, intercept)`

Ordinary least squares of y on the columns of x (rows are observations), with a leading intercept column when `intercept` is true. More observations than parameters are needed, and the columns must be independent (a MathError otherwise). R squared is about the mean with an intercept and about zero without; NaN when y has no spread.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` |  |
| `y` | `ArrayLike&lt;number&gt;` |  |
| `intercept` | `boolean` |  |

Returns `{coefficients: Float64Array, standardErrors: Float64Array, tStatistics: Float64Array, pValues: Float64Array, rSquared: number, adjustedRSquared: number, residualVariance: number, observations: number, degreesOfFreedom: number, intercept: boolean}`.

## drishti_math-distributions.js

### `lnGamma(x)`

The natural logarithm of the absolute value of the gamma function (Lanczos, g = 7; the reflection formula below 1/2); NaN at zero, the negative integers and NaN.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |

Returns `number`.

### `gamma(x)`

The gamma function; for a positive integer n, (n - 1)!; NaN at zero and the negative integers.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |

Returns `number`.

### `lnBeta(a, b)`

The logarithm of the beta function, ln B(a, b) = lnGamma(a) + lnGamma(b) - lnGamma(a + b) (a, b &gt; 0); NaN outside.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `number` |  |
| `b` | `number` |  |

Returns `number`.

### `erf(x)`

The error function.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |

Returns `number`.

### `erfc(x)`

The complementary error function, 1 - erf(x), accurate in the far right tail.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |

Returns `number`.

### `normalCdf(x)`

The standard normal distribution function.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |

Returns `number`.

### `normalQuantile(p)`

The standard normal quantile (the inverse of normalCdf): -Infinity at 0, Infinity at 1, NaN outside [0, 1] (as the server).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `number` |  |

Returns `number`.

### `regularizedGammaP(a, x)`

The regularized lower incomplete gamma function P(a, x) (a &gt; 0, x &gt;= 0); NaN outside.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `number` |  |
| `x` | `number` |  |

Returns `number`.

### `regularizedGammaQ(a, x)`

The regularized upper incomplete gamma function Q(a, x) = 1 - P(a, x), accurate in the right tail.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `number` |  |
| `x` | `number` |  |

Returns `number`.

### `regularizedBeta(x, a, b)`

The regularized incomplete beta function I_x(a, b) (0 &lt;= x &lt;= 1, a, b &gt; 0); NaN outside.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `a` | `number` |  |
| `b` | `number` |  |

Returns `number`.

### `normal(mu, sigma)`

The normal distribution with mean mu and standard deviation sigma.

| Parameter | Type | Meaning |
|---|---|---|
| `mu` | `number` |  |
| `sigma` | `number` |  |

Returns `Distribution`.

### `lognormal(mu, sigma)`

The lognormal distribution: ln X is normal with mean mu and standard deviation sigma.

| Parameter | Type | Meaning |
|---|---|---|
| `mu` | `number` |  |
| `sigma` | `number` |  |

Returns `Distribution`.

### `studentT(nu)`

Student's t distribution with nu degrees of freedom (nu &gt; 0, not necessarily whole).

| Parameter | Type | Meaning |
|---|---|---|
| `nu` | `number` |  |

Returns `Distribution`.

### `chiSquared(k)`

The chi-square distribution with k degrees of freedom (k &gt; 0).

| Parameter | Type | Meaning |
|---|---|---|
| `k` | `number` |  |

Returns `Distribution`.

### `exponential(rate)`

The exponential distribution with the given rate (mean 1 / rate).

| Parameter | Type | Meaning |
|---|---|---|
| `rate` | `number` |  |

Returns `Distribution`.

## drishti_math-series.js

### `ewma(x, alpha)`

The exponentially weighted moving average: s[0] = x[0], s[t] = alpha x[t] + (1 - alpha) s[t - 1]; 0 &lt; alpha &lt;= 1. A NaN propagates.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `alpha` | `number` |  |

Returns `Float64Array`.

### `ewmaVariance(returns, lambda, initial)`

The EWMA variance of returns: h[0] = initial, h[t + 1] = lambda h[t] + (1 - lambda) r[t]^2, so n + 1 values; 0 &lt;= lambda &lt; 1. An initial of NaN starts from the mean square of the first min(n, 30) returns.

| Parameter | Type | Meaning |
|---|---|---|
| `returns` | `ArrayLike&lt;number&gt;` |  |
| `lambda` | `number` | e.g. 0.94 |
| `initial` | `number` | the first variance, or NaN |

Returns `Float64Array`.

### `difference(x, lag, order)`

The lag-`lag` difference applied `order` times: each pass gives x[i + lag] - x[i], `lag` values shorter.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `lag` | `number` | at least 1 |
| `order` | `number` | not negative |

Returns `Float64Array`.

### `rollingMean(x, w)`

The mean of each full window of w values: n - w + 1 values (the first is the mean of x[0..w-1]). Values must be finite.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `w` | `number` |  |

Returns `Float64Array`.

### `rollingVariance(x, w, ddof)`

The variance of each full window of w values, divisor w - ddof (0 &lt;= ddof &lt; w): n - w + 1 values. Values must be finite.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `w` | `number` |  |
| `ddof` | `number` |  |

Returns `Float64Array`.

### `rollingMax(x, w)`

The largest value of each full window: n - w + 1 values. Values must be finite.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `w` | `number` |  |

Returns `Float64Array`.

### `rollingMin(x, w)`

The smallest value of each full window: n - w + 1 values. Values must be finite.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `w` | `number` |  |

Returns `Float64Array`.

### `INTERPOLATION_KINDS`

The kinds of interpolation of curve (the server's InterpolationKind).

### `EXTRAPOLATIONS`

What a curve does outside its nodes (the server's Extrapolation).

### class `Curve`

An interpolating curve through nodes, made by curve().

#### `Curve.value(x)`

The interpolated value at x.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |

Returns `number`.

#### `Curve.values(points)`

The values at every point.

| Parameter | Type | Meaning |
|---|---|---|
| `points` | `ArrayLike&lt;number&gt;` |  |

Returns `Float64Array`.

### `curve(x, y, kind, extrapolation)`

The interpolating curve through the nodes (x[i], y[i]): x strictly increasing and finite, at least two nodes. Kinds: 'LINEAR', 'LOG_LINEAR' (straight in ln y; y positive), 'NATURAL_CUBIC', 'NOT_A_KNOT_CUBIC' (reproduces every cubic), 'MONOTONE_CUBIC' (never overshoots the data). Cubic kinds with two nodes are straight lines. Outside the nodes: 'ERROR' (a MathError), 'FLAT' (the end value) or 'LINEAR' (the end tangent).

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `y` | `ArrayLike&lt;number&gt;` |  |
| `kind` | `string` |  |
| `extrapolation` | `string` |  |

Returns `Curve`.

### `relativeChanges(values)`

Relative changes of a series: r[i] = values[i + 1] / values[i] - 1 (n - 1 values). Values must be positive and finite. No server twin.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `ArrayLike&lt;number&gt;` |  |

Returns `Float64Array`.

```js
relativeChanges([100, 110, 99])   // → [0.1, -0.1]
```

### `logChanges(values)`

Log changes of a series: r[i] = ln(values[i + 1] / values[i]) (n - 1 values). Values must be positive and finite. No server twin.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `ArrayLike&lt;number&gt;` |  |

Returns `Float64Array`.

```js
logChanges([100, 110, 99])   // → [0.09531017980432493, -0.10536051565782628]
```

### `cumulativeSum(x)`

The running compensated sum: c[i] = x[0] + ... + x[i]; a NaN makes every later value NaN. No server twin.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |

Returns `Float64Array`.

```js
cumulativeSum([1, 2, 3, -4])   // → [1, 3, 6, 2]
```

### `cumulativeReturns(r)`

The cumulative return of simple returns: c[i] = (1 + r[0]) ... (1 + r[i]) - 1 (a return of -1 ends at -1; below -1 is refused). Values must be finite. No server twin.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `ArrayLike&lt;number&gt;` |  |

Returns `Float64Array`.

```js
cumulativeReturns([0.1, -0.1, 0.05])   // → [0.1, -0.01, 0.0395]
```

### `drawdown(x, absolute)`

The drawdown of a series of positive values (a price, a wealth index): dd[i] = x[i] / max(x[0..i]) - 1 (0 at a new high); with absolute true (any sign, a cumulative P&L) dd[i] = x[i] - max(x[0..i]). Also the maximum drawdown (the most negative, 0 when none) and the indexes of its peak and trough (-1 when none). Values must be finite. No server twin.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `absolute` | `boolean` |  |

Returns `{drawdown: Float64Array, maxDrawdown: number, peak: number, trough: number}`.

```js
drawdown([100, 120, 90, 130], false)   // → {drawdown: [0, 0, -0.25, 0], maxDrawdown: -0.25, peak: 1, trough: 2}
```

```js
drawdown([0, 5, -3, 2], true)   // → {drawdown: [0, 0, -8, -3], maxDrawdown: -8, peak: 1, trough: 2} (a cumulative P&L)
```

### `resample(t, values, at, method)`

Resamples a series observed at times t (strictly increasing) onto new times: 'LINEAR' interpolates between the observations, 'PREVIOUS' carries the last observation at or before each time forward. Outside the observed span: NaN (nothing is invented). No server twin.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `ArrayLike&lt;number&gt;` |  |
| `values` | `ArrayLike&lt;number&gt;` |  |
| `at` | `ArrayLike&lt;number&gt;` |  |
| `method` | `'LINEAR'\|'PREVIOUS'` |  |

Returns `Float64Array`.

```js
resample([0, 1, 3], [10, 20, 40], [0.5, 2, 4], 'LINEAR')   // → [15, 30, NaN]
```

```js
resample([0, 1, 3], [10, 20, 40], [0.5, 2, 4], 'PREVIOUS')   // → [10, 20, NaN]
```

## drishti_math-linalg.js

### `dot(x, y)`

The dot product of two vectors of equal length, summed pairwise over blocks of 128 (relative error about (log2(n/128) + 130) eps times the sum of \|x y\|). 0 for two empty vectors; NaN when any product is NaN.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `ArrayLike&lt;number&gt;` |  |
| `y` | `ArrayLike&lt;number&gt;` |  |

Returns `number`.

### `gemm(alpha, a, b, beta, c)`

The general matrix product alpha A B + beta C, in a new Matrix (C is read, never changed; it may be omitted when beta is 0). Each cell of A B is the pairwise dot product of a row of A and a column of B (the server's gemm gives the same bits).

| Parameter | Type | Meaning |
|---|---|---|
| `alpha` | `number` |  |
| `a` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` | m by k |
| `b` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` | k by n |
| `beta` | `number` |  |
| `[c]` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;\|null` | m by n; required unless beta is 0 |

Returns `Matrix`: m by n.

### `gemv(alpha, a, x, beta, y)`

The matrix-vector product alpha A x + beta y, in a new Float64Array (y is read, never changed; it may be omitted when beta is 0). Each value is alpha times the pairwise dot product of a row of A and x.

| Parameter | Type | Meaning |
|---|---|---|
| `alpha` | `number` |  |
| `a` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` | m by n |
| `x` | `ArrayLike&lt;number&gt;` | n values |
| `beta` | `number` |  |
| `[y]` | `ArrayLike&lt;number&gt;\|null` | m values; required unless beta is 0 |

Returns `Float64Array`: m values.

### `cholesky(a)`

The Cholesky factorisation A = L L^T of a symmetric positive definite matrix (only the lower triangle is read); backward error \|\|A - L L^T\|\| &lt;= 8 n eps \|\|A\|\|. Refuses, with a MathError naming the row, a matrix that is not positive definite (a pivot not above zero), a matrix that is not square, and one holding NaN or an infinity.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` |  |

Returns `Cholesky`.

### `lu(a)`

The LU factorisation P A = L U with partial pivoting (the largest absolute value of the column, the first on a tie); backward error \|\|P A - L U\|\| &lt;= 8 n eps \|\|A\|\| on well-scaled matrices. An exactly singular matrix is factored and flagged (singular), not refused; a matrix that is not square or holds NaN or an infinity is refused.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` |  |

Returns `Lu`.

### `solve(a, b)`

Solves A x = b by LU with partial pivoting (relative residual \|\|A x - b\|\| / (\|\|A\|\| \|\|x\|\|) &lt;= 8 n eps on well-conditioned systems). Refuses a singular matrix and a b of the wrong length.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` | n by n |
| `b` | `ArrayLike&lt;number&gt;` | n values |

Returns `Float64Array`: x.

### `qr(a)`

The Householder QR factorisation A = Q R of an m by n matrix; \|\|A - Q R\|\| &lt;= 8 m n eps \|\|A\|\|. Refuses NaN or an infinity in a column.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` |  |

Returns `Qr`.

### `leastSquares(a, b)`

The least-squares solution of A x = b (m &gt;= n) by Householder QR: the residual is orthogonal to the columns of A to 8 m n eps. Refuses a rank-deficient matrix, fewer rows than columns and a b of the wrong length.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` | m by n |
| `b` | `ArrayLike&lt;number&gt;` | m values |

Returns `LeastSquares`.

### `symmetricEigen(a)`

The eigenvalues (ascending) and eigenvectors of a symmetric matrix by the cyclic Jacobi method (only the lower triangle is read): \|\|A V - V diag(w)\|\| &lt;= 30 n eps \|\|A\|\| and \|\|V^T V - I\|\| &lt;= 30 n eps. Refuses a matrix that is not square, holds NaN or an infinity, or has not converged in 60 sweeps.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `Matrix\|ArrayLike&lt;ArrayLike&lt;number&gt;&gt;` |  |

Returns `SymmetricEigen`.

## drishti_math-numerics.js

### `NELDER_MEAD_DEFAULTS`

The Nelder-Mead defaults, the same as drishti-math's NelderMeadOptions.defaults().

### `findRoot(f, a, b, tolerance)`

A root of f in [a, b] by Brent's method (bisection, secant and inverse quadratic interpolation; never worse than bisection). f(a) and f(b) must differ in sign, or one of them be zero; otherwise, and for a NaN at either end, a MathError. The root is within 2 eps \|x\| + tolerance / 2 of an exact root of the bracket; at most 300 iterations (converged false after them, or when f gives NaN inside).

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `function(number): number` |  |
| `a` | `number` |  |
| `b` | `number` |  |
| `tolerance` | `number` | positive (required, as on the server) |

Returns `RootResult`.

### `minimiseScalar(f, a, b, tolerance)`

The minimiser of f in [a, b] by Brent's method (golden section with parabolic interpolation): a local minimum of a unimodal function, the position accurate to about 1.5e-8 \|x\| + tolerance / 3 (the limit of any method that compares values). At most 500 iterations. Refuses a &gt; b or a tolerance that is not positive.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `function(number): number` |  |
| `a` | `number` |  |
| `b` | `number` |  |
| `tolerance` | `number` | positive (required, as on the server) |

Returns `MinResult`.

### `nelderMead(f, start, options)`

Minimises f from start by the Nelder-Mead simplex (reflection 1, expansion 2, contraction 1/2, shrink 1/2), restarted from the best point while a restart still improves the value. Needs no derivatives; use it up to about ten variables. The objective receives a Float64Array it must not keep. Refuses an empty start or a start holding NaN.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `function(Float64Array): number` |  |
| `start` | `ArrayLike&lt;number&gt;` |  |
| `options` | `NelderMeadOptions` | all six options (required, as on the server); start from NELDER_MEAD_DEFAULTS |

Returns `MinResult`.

### `simpson(f, a, b, n)`

The composite Simpson rule on n equal intervals (n even, at least 2): (h / 3) (f0 + 4 f1 + 2 f2 + ... + 4 f(n-1) + fn). The error is -(b - a) h^4 f''''(xi) / 180, so cubics are exact. a &gt; b gives the negative of the integral over [b, a]; a = b gives 0. Finite bounds only; a NaN from f gives NaN. No server twin.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `function(number): number` |  |
| `a` | `number` |  |
| `b` | `number` |  |
| `n` | `number` | the number of intervals, even |

Returns `number`.

```js
simpson((x) => x * x * x, 0, 2, 2)   // → 4 (a cubic is exact)
```

### `integrate(f, a, b, options)`

The integral of f over [a, b] by the adaptive Gauss-Kronrod 7-15 rule: the interval of largest error estimate (the first on a tie) is halved until the total error estimate is at most max(tolerance, relTolerance \|value\|), or the partition reaches maxIntervals (converged false). Either bound may be infinite: [a, inf) is mapped by x = a + t / (1 - t), (-inf, b] by x = b - (1 - t) / t, (-inf, inf) by x = t / (1 - t^2). The rule never evaluates an end point, so an integrable end-point singularity is handled by the bisection. A NaN from f gives value NaN and converged false. a &gt; b gives the negative of the integral over [b, a]. Deterministic. No server twin.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `function(number): number` |  |
| `a` | `number` |  |
| `b` | `number` |  |
| `options` | `IntegrateOptions` |  |

Returns `IntegralResult`.

```js
integrate((x) => Math.exp(-x * x), -Infinity, Infinity, { tolerance: 1e-12, relTolerance: 1e-12, maxIntervals: 200 })   // → {value: 1.7724538509055159, converged: true} (√π; error, evaluations and intervals also)
```

## drishti_math-runner.js

### `MATH_WORKER`

The worker's file, relative to the static root.

### class `MathRunner`

Runs maths off the page's thread.

#### `new MathRunner(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{url?: string, Worker?: function, worker?: boolean}` | url: the worker's address (default: the static one); Worker: the class to start (default the page's); worker: false keeps everything on the page's thread (a page whose policy forbids workers) |

#### `MathRunner.usesWorker()`

Whether a worker does the work (false before the first run when none can start, and after a failure).

Returns `boolean`.

#### `MathRunner.names()`

The names run() accepts: the functions of values (not the distributions, curve, or anything taking a callback: call those on the page).

Returns `string[]`.

#### `MathRunner.run(name, args, o)`

Runs a function by name, e.g. run('quantiles', [x, [0.01, 0.99], 'R7']). The arguments are copied to the worker; with transfer true the typed arrays among them are moved instead (faster for large arrays; do not use them after). Resolves with the answer; rejects with a MathError when the function refuses its input or the name is unknown.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `args` | `Array` |  |
| `[o]` | `{transfer?: boolean}` |  |

Returns `Promise&lt;*&gt;`.

#### `MathRunner.cancel()`

Stops what is running: the worker is ended (its waiting answers reject) and a new one starts on the next run.

Returns `void`.

#### `MathRunner.destroy()`

Ends the worker for good.

Returns `void`.

## drishti_math-preview.js

### `PREVIEW_TEXT`

The marker's words in English: the keys of the page's word table (the words hook, tx), which says them in the page's language.

### `markPreview(el, o)`

Marks an element as showing a browser-computed preview: sets data-drishti-preview="true" on it and adds (once) a "Preview" mark after its content, whose title and aria-description carry the longer words. Calling it again changes the words; unmarkPreview takes it away.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the element showing the figure |
| `[o]` | `{label?: string, description?: string}` | other words (a translation) |

Returns `HTMLElement`: the mark.

### `unmarkPreview(el)`

Takes the preview mark away (the element now shows the server's figure).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |

Returns `void`.

## Types of drishti-math

### `Distribution` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `params` | `Object` |  |
| `pdf` | `function(number): number` | the density |
| `cdf` | `function(number): number` | P(X &lt;= x) |
| `survival` | `function(number): number` | P(X &gt; x), accurate in the right tail |
| `quantile` | `function(number): number` | the inverse of cdf; NaN outside [0, 1] |
| `mean` | `function(): number` |  |
| `variance` | `function(): number` |  |

### `Cholesky` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `order` | `number` | the order n of the matrix |
| `l` | `Matrix` | the lower-triangular factor L, A = L L^T (the strict upper triangle is zero) |
| `logDeterminant` | `number` | the natural logarithm of the determinant of A, 2 sum log L[i][i] |
| `solve` | `function(ArrayLike&lt;number&gt;): Float64Array` | solves A x = b by a forward and a backward substitution |

### `Lu` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `order` | `number` | the order n of the matrix |
| `packed` | `Matrix` | L (below the diagonal, unit diagonal implied) and U (on and above it) in one matrix |
| `permutation` | `Int32Array` | row i of P A is row permutation[i] of A |
| `singular` | `boolean` | true when a pivot was exactly zero (solve then refuses) |
| `determinant` | `number` | the sign of the permutation times the product of the diagonal of U (0 when singular) |
| `solve` | `function(ArrayLike&lt;number&gt;): Float64Array` | solves A x = b; refuses when singular |

### `LeastSquares` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `x` | `Float64Array` | the coefficients that minimise \|\|A x - b\|\| |
| `residualNorm` | `number` | \|\|A x - b\|\| |

### `Qr` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `rows` | `number` | m |
| `cols` | `number` | n |
| `q` | `Matrix` | the thin Q, m by min(m, n), orthonormal columns |
| `r` | `Matrix` | the upper-triangular R, min(m, n) by n |
| `applyQt` | `function(ArrayLike&lt;number&gt;): Float64Array` | Q^T b (all m values) |
| `leastSquares` | `function(ArrayLike&lt;number&gt;): LeastSquares` | the least-squares solution (m &gt;= n; refuses a rank-deficient matrix) |

### `SymmetricEigen` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `order` | `number` | the order n of the matrix |
| `values` | `Float64Array` | the eigenvalues in ascending order |
| `vectors` | `Matrix` | the eigenvectors as the columns of an n by n matrix, in the order of values |
| `sweeps` | `number` | the sweeps the iteration needed (a diagnostic; typically 6 to 10) |

### `RootResult` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `root` | `number` | the root found (NaN when the function gave NaN inside the bracket) |
| `value` | `number` | the function at the root |
| `iterations` | `number` | the iterations used |
| `converged` | `boolean` | true when the bracket shrank below the tolerance |

### `MinResult` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `x` | `Float64Array` | the minimiser |
| `value` | `number` | the function at x |
| `iterations` | `number` | the iterations used |
| `evaluations` | `number` | the function evaluations used |
| `converged` | `boolean` | true when the tolerance was met |

### `NelderMeadOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `step` | `number` | the initial simplex step (0.1 in the defaults) |
| `restartStep` | `number` | the step of each restart (0.02) |
| `fTolerance` | `number` | the relative spread of the vertex values that ends a run (1e-12) |
| `xTolerance` | `number` | the largest coordinate distance of a vertex from the best that ends a run (1e-8) |
| `maxIterations` | `number` | the iteration limit of one run (5000) |
| `maxRuns` | `number` | the most runs, the first included (4) |

### `IntegralResult` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `value` | `number` | the integral |
| `error` | `number` | the estimated absolute error (the sum over the intervals of \|Kronrod 15 - Gauss 7\|) |
| `evaluations` | `number` | the function evaluations used |
| `intervals` | `number` | the intervals of the final partition |
| `converged` | `boolean` | true when the error estimate met the tolerance within maxIntervals |

### `IntegrateOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `tolerance` | `number` | the absolute tolerance (0 for none) |
| `relTolerance` | `number` | the relative tolerance (0 for none); the run stops when error &lt;= max(tolerance, relTolerance \|value\|) |
| `maxIntervals` | `number` | the most intervals of the partition (200 is a good start) |

---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Statistics, part 1: descriptive statistics, quantiles, ranks, covariance, sketches"
covers: math-core 0.1.0 (pure Java), packages com.ash.drishtiplatform.math.stats (.descriptive, .sketch, .distribution, .test, .regression, .multivariate, .robust, .series) and .special
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Statistics, part 1

This layer sits on the views and the one summation order of [Numerics part 1](NUMERICS.md) (`PairwiseSum`, blocks of 128). Notation: `n` the
number of values, `u = 2^-53` (the tests call it `eps`), `p` the number of variables. The signatures are in the generated
[reference](../reference/README.md); the hands-on version is [Tutorial 4](../tutorials/04-quantiles-and-sketches.md), whose code and output are
checked against `math-examples`. Tests compare against Apache Commons Math 3.6.1 (test scope only, never shipped) or against a direct,
independent computation (exact `BigDecimal`, sorted arrays), as named below; random data come from a seeded `SplittableRandom`.

**The shape of a streaming statistic.** Every one-pass statistic is an `Accumulator<A, R>`: `add(chunk)`, `add(span)`, `merge(other)`,
`result()`. Input is cut into fixed blocks of 128 from the first value, so the **chunk lengths never change the result, bit for bit**; merging
two accumulators is exact in the mathematics (and within a few `u` in floating point) but the bits then depend on how the data was split.
Heap use does not grow with the number of values. Reading `result()` does not disturb the state.

## 1. Moments: mean, variance, skewness, kurtosis

**Maths.** With central moments `m_k = (1/n) sum (x_i - mean)^k`: population variance `m2`; sample variance `n m2 / (n - 1)`; skewness
`g1 = m3 / m2^(3/2)`, adjusted `G1 = g1 sqrt(n (n - 1)) / (n - 2)`; excess kurtosis `g2 = m4 / m2^2 - 3`, adjusted
`G2 = (n - 1) / ((n - 2)(n - 3)) ((n + 1) g2 + 6)`. `Bias.SAMPLE` gives `G1`, `G2` (the forms of Excel and Commons Math), `Bias.POPULATION`
gives `g1`, `g2`. `variance(x, ddof)` divides by `n - ddof`.

**Algorithm.** Each block of 128 values is summarised by two passes (mean, then the sums of powers 2 to 4 of the deviations) and the block is
folded into the running state by the exact pairwise update of Pebay (2008) for `M2`, `M3`, `M4`. The moments are kept about the first value
of the stream (a shift), so a mean of 10^9 with a spread of 1 costs no digits. The one-pass textbook form `sum x^2 - n mean^2` is never used.

**Accuracy.** Variance of 5,000 values around 10^9: relative error below 1e-12 against an exact `BigDecimal` two-pass computation.
Skewness and kurtosis agree with Commons Math `Skewness` and `Kurtosis` to 1e-10 relative for `n` from 4 to 12,345. Chunked and one-array
results are identical; merged halves agree to 1e-13 (variance, mean) and 1e-10 (kurtosis).

**Complexity.** `O(n)` time, `O(1)` memory (128 values and a few numbers). `summary` returns everything in one pass; `mean`, `variance`,
`stdDev`, `skewness`, `excessKurtosis` each call it, so they agree with it exactly.

**Edge cases.** No values: count 0, the rest NaN. Fewer values than a figure needs (variance 2, `G1` 3, `G2` 4) or zero variance for the
shapes: NaN. A NaN among the values makes every figure NaN; an infinity gives NaN or infinity as the arithmetic does.

**Weighted forms.** `weightedMean = sum(w x) / sum(w)`. `weightedVariance` is `sum(w (x - m)^2) / D` about the weighted mean `m`, with
`D = sum(w) - ddof` for `WeightKind.FREQUENCY` (weights are counts: the result equals the variance of the repeated values) and
`D = sum(w) - sum(w^2) / sum(w)` for `WeightKind.RELIABILITY` (the unbiased form). Two passes with pairwise sums; negative weights are
refused; a non-positive divisor gives NaN. Relative error `<= (log2(n/128) + 130) u` for positive weights; unit weights match `variance`
to 1e-12.

**Histogram (`histogram`)**, preview (may still change). `histogram(x, bins, lo, hi)`: `bins` equal-width bins over `[lo, hi]`, NaN for `lo` or `hi` taking the values' own minimum or maximum. Bin `i` counts `edge_i <= v < edge_{i+1}` and the last bin also holds `hi`; values outside the range are only counted in `outside`. A single repeated value with no range given gets `[v - 0.5, v + 0.5]`. NaN in the values is refused. `O(n)` time.

## 2. Quantiles

**Maths.** For sorted values `x(1) <= ... <= x(n)` and a probability `p`, the nine definitions of Hyndman and Fan (1996) (`QuantileRule.R1`
to `R9`, numbered as in the paper and in R's `quantile(type = )`):

| Rule | Definition | Position |
|---|---|---|
| R1 | inverse empirical distribution function | `x(ceil(n p))` |
| R2 | R1, averaging at the jumps | mean of `x(n p)`, `x(n p + 1)` when `n p` is an integer |
| R3 | nearest even order statistic | `x(round_even(n p))` |
| R4 | linear in the empirical distribution function | `h = n p` |
| R5 | piecewise linear through the midpoints of the steps | `h = n p + 1/2` |
| R6 | Weibull; Excel PERCENTILE.EXC | `h = (n + 1) p` |
| R7 | default of R, NumPy, Excel PERCENTILE.INC | `h = (n - 1) p + 1` |
| R8 | median-unbiased for any distribution (recommended) | `h = (n + 1/3) p + 1/3` |
| R9 | approximately unbiased for the normal | `h = (n + 1/4) p + 3/8` |

For R4 to R9, `h = a + p (n + 1 - a - b)` with `(a, b)` per rule, `j = floor(h)`, `g = h - j`, and the quantile is
`(1 - g) x(j) + g x(j + 1)` with `x(0) = x(1)` and `x(n + 1) = x(n)`. R1 to R3 pick `x(j)` or `x(j + 1)` or their mean by the rule's weight
(0, 1/2 or 1). A fuzz of `4u` on `h` makes `n p` exact when it is an integer in the mathematics (the way R does it). The rule is an option of
one function, never a second function; the regulatory choice of a rule (for example R1 for "the k-th worst scenario") belongs to the caller.

**Algorithm.** `quantile(Vec)` finds the two needed order statistics with the library's `select` (`O(n)` expected, no full sort);
`quantiles` sorts once and answers any number of probabilities; `quantileSorted` reads two elements of data already sorted (`O(1)`).
`quantileOfSpan` is exact on a span of any length with bounded heap: the values are mapped to signed 64-bit keys that sort like the IEEE
total order, and a histogram of 4,096 buckets over the key range locates the bucket that holds the wanted rank; the range shrinks by a factor
of 4,096 per pass, so at most six passes are needed (usually two for floating-point data) and the memory is the 32 KiB histogram.

**Accuracy.** Exact: the result is an order statistic or a two-term blend of two. Compared with Commons Math `Percentile` `R_1` to `R_9`
at 540 random probabilities to 1e-12, and with hand-worked values (for the numbers -50 to 49, `p = 0.05`: R1 -46, R6 -45.95, R7 -45.05, R8
-45.65). `quantileOfSpan` equals `quantile` bit for bit on five awkward shapes (random, all equal, few distinct values with both zeros and
signs, a dynamic range of 10^600 with infinities, one value) cut into three chunks, for all nine rules.

**Complexity.** `quantile`: `O(n)` time, `O(n)` memory (a key per value). `quantiles`: `O(n log n)`. `quantileOfSpan`: `O(n * passes)`,
`O(1)` memory.

**Edge cases.** `p` outside `[0, 1]` or NaN, no values, and any NaN among the values are refused in words (a quantile of data with a hole has
no meaning; screen the data, or use `Sorting` directly if NaN as "greatest" is what you want). `-0.0` sorts before `+0.0`.

## 3. Ranks and rank correlation

`rank(x, TieRule)` gives 1 for the smallest. Tied values share the mean of their positions (`AVERAGE`), the lowest (`MIN`), the highest
(`MAX`) or distinct ranks in order of appearance (`ORDINAL`). `spearman` is the Pearson correlation of the average ranks. Complexity
`O(n log n)` time and `O(n)` memory (one stable argsort). NaN is refused in words. `spearman` agrees with Commons Math `SpearmansCorrelation`
to 1e-12 on data with ties; a monotone relation gives exactly 1.

## 4. Covariance and correlation

**Maths.** `cov(x, y) = sum (x_i - mx)(y_i - my) / (n - ddof)`; `corr = cov / (sx sy)` clamped to `[-1, 1]`. For `p` variables the matrix
`C = sum (x_i - mean)(x_i - mean)^T / (n - ddof)`, symmetric positive semi-definite.

**Algorithm.** The pair functions use two passes with pairwise sums (the mean, then the centred products). The matrix and the streaming form
(`CovarianceAccumulator`) take a row-major stream of observations, cut it into blocks of 128 rows, centre each block by its own mean,
accumulate the upper triangle of the cross-products, and combine blocks by the exact update of Chan, Golub and LeVeque
`C = C_A + C_B + (mean_B - mean_A)(mean_B - mean_A)^T n_A n_B / (n_A + n_B)`. Values are shifted by the first row (as in section 1). Only the
upper triangle is computed and mirrored, so the result is symmetric exactly. The stream may end chunks inside a row.
`covarianceOfSpan` reads a span (for example a 1M x 509 store mapped from a file) chunk by chunk; the heap is `p^2 + 128 p` doubles
(about 2.1 MB for 509 variables) whatever the number of rows. `CovarianceSummary` holds `n`, the means and the cross-products and gives the
covariance for any `ddof` and the correlation.

**Accuracy.** Pair: compared with Commons Math `Covariance` and `PearsonsCorrelation` to 1e-12. Matrix: entries within 1e-10 (relative to
`1 + |c|`) of Commons Math for 2 to 1,001 rows and `p = 6`; correlations to 1e-12; data around 10^9 within 1e-9. Chunking, including cuts
inside rows, changes no bit; two halves merged agree to 1e-10.

**Complexity.** `O(n p^2 / 2)` time, `O(p^2)` memory beyond the block.

**Edge cases.** A constant variable has correlation NaN with every variable (its diagonal entry too); fewer than two observations give NaN
correlation; `n <= ddof` gives NaN covariance. A stream that stops inside a row is refused in words when the result is read; merging
accumulators of different `p` is refused.

## 5. Sketches

All four are mergeable, take a `Span`, are deterministic (the one random choice in KLL comes from a seeded generator), and refuse NaN where
it would corrupt the structure. The one-call forms (`Sketches.kllQuantile`, `digestQuantile`, `distinctCount`, `heavyHitters`) build, fill
and read a sketch; keep the sketch classes to merge partitions.

**KLL quantile sketch (`KllSketch`).** Karnin, Lang and Liberty (2016). Items sit in levels, an item of level `h` weighing `2^h`. When the
sketch holds more than its capacity (levels shrink by a factor 2/3 below the top, the top holds `k`), the lowest full level is sorted and
every second item, from a random parity, moves up one level; the expected rank of every value is unchanged. About `3k` items are kept
whatever `n`. *Accuracy:* normalised rank error about `1.65 / k` at 99% confidence (0.83% for `k = 200`); tested at 150,000 normal values:
worst rank error over the quantiles 0.01 to 0.99 below `2 * 1.65 / k`. *Complexity:* `O(log(1/eps))` amortised per update, `O(k)` memory.
Merging two sketches of the same `k` concatenates levels and compacts.

**t-digest (`TDigest`).** Dunning and Ertl (2019), the merging variant. Centroids (mean, weight) sorted by mean; a centroid may span at most
one unit of the scale `k(q) = compression / (2 pi) asin(2q - 1)`, which forces tiny centroids near `q = 0` and `q = 1`. Values wait in a
buffer of `5 * compression` and are merged in one sorted pass. At most `compression` centroids are kept. Quantiles interpolate between
centroid means (the first and last half-centroids reach to the exact minimum and maximum, which are kept). *Accuracy:* compression 200 on
100,000 normal values: rank error below 0.5% at `p` from 0.1 to 0.9 and below 0.15% at 0.001, 0.01, 0.99, 0.999. No worst-case guarantee as
for KLL: use KLL when a bound matters and the t-digest for extreme quantiles. *Complexity:* `O(log compression)` amortised, `O(compression)`
memory.

**HyperLogLog (`HyperLogLog`).** Flajolet et al. (2007) with the improved estimator of Ertl (2017). A 64-bit hash (the finaliser of
MurmurHash3) of the value's bit pattern picks one of `2^p` registers by its top `p` bits; the register keeps the largest position of the
first 1 bit in the remaining bits. Ertl's estimator needs no bias tables and no small- or large-range switch. *Accuracy:* standard error
`1.04 / sqrt(2^p)` (0.81% at `p = 14`, 16 KiB); tested from 1 to 100,000 distinct values within four standard errors (exact for 1, 10).
`-0.0` counts as `0.0` and every NaN as one value. Merging is the register-wise maximum (exact for the union). *Complexity:* `O(1)` per value.

**Space-Saving (`SpaceSaving`).** Metwally et al. (2005). `capacity` counters; a counted item increments, a new item replaces the counter
with the smallest count and adds one (that count becomes its `maxError`). Every item with true frequency above `n / capacity` is among the
counters; each reported count is an upper bound and exceeds the truth by at most `maxError <= n / capacity`. The counters live in arrays with a
min-heap and an open-addressing table, so no object is allocated per update. Merging adds counts (an item missing from a full sketch gets
that sketch's smallest count as count and error) and keeps the largest `capacity` (Agarwal et al., 2012). *Complexity:* `O(log capacity)` per
value, `O(capacity)` memory.

See also: [Tutorial 12](../tutorials/12-ranks-and-tests.md) (ranks), [Tutorial 10](../tutorials/10-arrow-in-and-out.md) (summaries of Arrow batches), the [cookbook](../COOKBOOK.md) (recipes 3, 14, 15, 20) and [pitfalls and memory](PITFALLS.md).

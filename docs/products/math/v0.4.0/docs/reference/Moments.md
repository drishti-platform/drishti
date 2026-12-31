<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Moments

## `Summary summary(Vec x)`

All descriptive figures of the values in one pass (count, mean, min, max, variances, skewness, excess kurtosis).

- since: 0.1.0
- complexity: O(n) time, O(1) memory (one pass; a span is read chunk by chunk)
- accuracy: mean and variance within a few eps of the exact value for blocks combined by Pebay's formulas; skewness and kurtosis compared with Apache Commons Math 3.6.1 to 1e-10 relative

## `Summary summaryOfSpan(Span x)`

As `summary` for a chunked span; the chunk borders do not change a bit of the result.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: bit-identical to the summary of the same values in one vector

## `double mean(Vec x)`

Arithmetic mean; NaN for no values.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: relative error <= a few eps (blockwise two-pass, then pairwise combination)

## `double variance(Vec x, int ddof)`

Variance with divisor `n - ddof` (`ddof` 1 is the sample variance, 0 the population variance); NaN when `n <= ddof`.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: relative error <= a few eps; compared with a two-pass BigDecimal computation in the tests, no cancellation for data with a large mean

## `double stdDev(Vec x, int ddof)`

Standard deviation, the square root of `variance`.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: as variance

## `double skewness(Vec x, Bias bias)`

Skewness, with the moment or the small-sample form; NaN when undefined (zero variance, too few values).

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: compared with Apache Commons Math 3.6.1 Skewness (sample form) to 1e-10 relative

## `double excessKurtosis(Vec x, Bias bias)`

Excess kurtosis (0 for a normal distribution), with the moment or the small-sample form; NaN when undefined.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: compared with Apache Commons Math 3.6.1 Kurtosis (sample form) to 1e-10 relative

## `double weightedMean(Vec x, Vec w)`

Weighted mean `sum(w x) / sum(w)`; NaN when the weights sum to zero. Weights must not be negative.

- since: 0.1.0
- complexity: O(n) time, O(log n) memory
- accuracy: relative error <= (log2(n/128) + 130) eps for positive weights (pairwise sums)

## `double weightedVariance(Vec x, Vec w, WeightKind kind, int ddof)`

Weighted variance about the weighted mean. `WeightKind#FREQUENCY`: `sum(w (x-m)^2) / (sum(w) - ddof)`; `WeightKind#RELIABILITY`: `sum(w (x-m)^2) / (sum(w) - sum(w^2)/sum(w))` (ddof is ignored). NaN when the divisor is not positive.

- since: 0.1.0
- complexity: O(n) time (two passes), O(log n) memory
- accuracy: relative error <= (log2(n/128) + 130) eps; unit weights agree with variance to 1e-12 in the tests

## `Histogram histogram(Vec x, int bins, double lo, double hi)`

PREVIEW: A histogram of `bins` equal-width bins over `[lo, hi]`; NaN for `lo` or `hi` takes the values' own minimum or maximum. Bin `i` counts the values with `edge_i <= v < edge_{i+1`}, the last bin also holding `hi`; values outside the range are counted only in `outside`. A single repeated value with no range given gets `[v - 0.5, v + 0.5]`. NaN in the values is refused, as are no values without both bounds.

- since: 0.4.0
- complexity: O(n) time, O(bins) memory
- accuracy: counts are exact against the returned edges; each edge is lo + i (hi - lo) / bins in double and the last is hi

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Quantiles

## `double quantile(Vec x, double p, QuantileRule rule)`

The quantile of `p` (0..1) of the values under the rule.

- since: 0.1.0
- complexity: O(n) expected time (two selects), O(n) memory (8 bytes per value)
- accuracy: exact order statistics; the interpolation is one multiply-add pair; compared with Apache Commons Math 3.6.1 Percentile R_1..R_9 to 1e-12

## `double[] quantiles(Vec x, double[] p, QuantileRule rule)`

Several quantiles of the same values, from one sort.

- since: 0.1.0
- complexity: O(n log n + m) time for m probabilities, O(n) memory
- accuracy: identical to quantile for each probability

## `double quantileSorted(Vec sorted, double p, QuantileRule rule)`

The quantile of values already sorted ascending, without copying them: O(1) per call. The order is trusted, not checked.

- since: 0.1.0
- complexity: O(1) time, O(1) memory
- accuracy: identical to quantile

## `double median(Vec x)`

The median: the quantile of 0.5 under R7 (the mean of the two middle values for an even count).

- since: 0.1.0
- complexity: O(n) expected time, O(n) memory
- accuracy: exact

## `double quantileOfSpan(Span x, double p, QuantileRule rule)`

The quantile of the values of a span, exact, with bounded heap: the k-th smallest value is found by up to six passes that each narrow the range of order-preserving keys by a factor of 4096 (a histogram select). The span may be far larger than the heap.

- since: 0.1.0
- complexity: O(n * passes) time, passes <= 6 (about 2 for typical data), O(1) memory (32 KiB histogram)
- accuracy: exact: bit-identical to quantile of the same values in one vector

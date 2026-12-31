<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Sketches

## `double kllQuantile(Span x, double p, int k)`

The approximate quantile of probability `p` of the values of a span by a KLL sketch of parameter `k` (200: rank error about 0.8%).

- since: 0.1.0
- complexity: O(n log k) time, O(k) memory (about 3k values)
- accuracy: normalised rank error about 1.65 / k at 99% confidence; tested against the exact quantile

## `double digestQuantile(Span x, double p, double compression)`

The approximate quantile of probability `p` by a t-digest: best in the tails (relative rank error shrinks toward 0 and 1).

- since: 0.1.0
- complexity: O(n log compression) time, O(compression) memory
- accuracy: rank error below 1 / compression in the middle and far smaller in the tails; tested against the exact quantile

## `double distinctCount(Span x, int precision)`

The estimated number of distinct values of a span by HyperLogLog with `2^precision` registers.

- since: 0.1.0
- complexity: O(n) time, O(2^precision) bytes
- accuracy: standard error 1.04 / sqrt(2^precision) (0.81% at precision 14); tested within 4 standard errors

## `HeavyHitter[] heavyHitters(Span x, int capacity)`

The values that occur most often in a span, found by Space-Saving with `capacity` counters, largest count first.

- since: 0.1.0
- complexity: O(n log capacity) time, O(capacity) memory
- accuracy: every value with frequency above n / capacity is reported; each count is an upper bound within maxError of the truth

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Reduce

## `double sum(Vec x)`

Sum of the elements; `0.0` for an empty view; NaN if any element is NaN.

- since: 0.1.0
- complexity: O(n) time, O(log n) memory
- accuracy: absolute error <= (log2(n/128) + 127) eps sum |x|; compared with an exact BigDecimal sum in the tests

## `double asum(Vec x)`

Sum of the absolute values.

- since: 0.1.0
- complexity: O(n) time, O(log n) memory
- accuracy: as sum; the terms are exact

## `double dot(Vec x, Vec y)`

Dot product `sum x[i] * y[i]`; the products are rounded one by one (no fused multiply-add).

- since: 0.1.0
- complexity: O(n) time, O(log n) memory
- accuracy: relative error <= (log2(n/128) + 128) eps * sum |x y|; compared with an exact BigDecimal dot in the tests

## `double norm2(Vec x)`

Euclidean norm, computed with a scale so that it does not overflow or underflow where the result is representable: NaN if any element is NaN, positive infinity if any element is infinite (and none is NaN), `0.0` for an empty or all-zero view.

- since: 0.1.0
- complexity: O(n) time (two passes), O(log n) memory
- accuracy: relative error about (log2(n/128) + 130) eps; no overflow for finite inputs with a representable norm

## `int argmin(Vec x)`

Index of the smallest element, the first one on a tie (`-0.0` and `0.0` are tied); if any element is NaN, the index of the first NaN. Empty views are an error.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: exact

## `int argmax(Vec x)`

Index of the largest element, the first one on a tie; if any element is NaN, the index of the first NaN.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: exact

## `double min(Vec x)`

Smallest element; NaN if any element is NaN. Empty views are an error.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: exact

## `double max(Vec x)`

Largest element; NaN if any element is NaN. Empty views are an error.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: exact

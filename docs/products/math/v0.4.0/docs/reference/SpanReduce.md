<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# SpanReduce

## `double sum(Span x)`

Sum of the values, in the order of `Reduce#sum`.

- since: 0.1.0
- complexity: O(n) time, O(log n) memory; reads each chunk once, in order
- accuracy: bit-identical to Reduce.sum of the same values in one array

## `double asum(Span x)`

Sum of the absolute values, in the order of `Reduce#asum`.

- since: 0.1.0
- complexity: O(n) time, O(log n) memory
- accuracy: bit-identical to Reduce.asum of the same values in one array

## `double dot(Span x, Span y)`

Dot product of two spans of the same length, in the order of `Reduce#dot`; the chunks of the two need not line up.

- since: 0.1.0
- complexity: O(n) time, O(log n) memory
- accuracy: bit-identical to Reduce.dot of the same values in two arrays

## `double min(Span x)`

Smallest value; NaN if any value is NaN. An empty span is an error.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: exact

## `double max(Span x)`

Largest value; NaN if any value is NaN. An empty span is an error.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: exact

## `void gemvRows(Span a, int rows, int cols, Vec x, MutableVec y)`

`y := A x` where `A` is a row-major `rows x cols` matrix held in one span (a mapped P&amp;L store, one row per position); each `y[i]` is the dot product of row `i` with `x`, bit-identical to `Reduce#dot`. The matrix is read once, row by row, through one heap row of `cols` values.

- since: 0.1.0
- complexity: O(rows cols) time, O(cols) heap; the matrix is read once, in order
- accuracy: each element bit-identical to Reduce.dot of its row and x

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# ParallelReduce

## `double sum(Span x, ChunkPool pool, CancelToken token)`

Sum of the values, bit-identical to `Reduce.sum` of the same values in one array.

- since: 0.1.0
- complexity: O(n/threads) time, O(n/131072) heap
- accuracy: bit-identical to Reduce.sum, for any thread count; stops with CancelledException when the token is cancelled

## `double asum(Span x, ChunkPool pool, CancelToken token)`

Sum of the absolute values, bit-identical to `Reduce.asum` of the same values in one array.

- since: 0.1.0
- complexity: O(n/threads) time, O(n/131072) heap
- accuracy: bit-identical to Reduce.asum, for any thread count

## `double dot(Span x, Span y, ChunkPool pool, CancelToken token)`

Dot product of two spans of the same length, bit-identical to `Reduce.dot`; the chunks of the two need not line up.

- since: 0.1.0
- complexity: O(n/threads) time, O(n/131072) heap
- accuracy: bit-identical to Reduce.dot, for any thread count; no fused multiply-add

## `double min(Span x, ChunkPool pool, CancelToken token)`

Smallest value; NaN if any value is NaN. An empty span is an error. Exact, so any order gives the same bits.

- since: 0.1.0
- complexity: O(n/threads) time, O(n/131072) heap
- accuracy: exact

## `double max(Span x, ChunkPool pool, CancelToken token)`

Largest value; NaN if any value is NaN. An empty span is an error. Exact, so any order gives the same bits.

- since: 0.1.0
- complexity: O(n/threads) time, O(n/131072) heap
- accuracy: exact

## `void gemvRows(Span a, int rows, int cols, Vec x, MutableVec y, ChunkPool pool, CancelToken token)`

`y := A x` for a row-major `rows x cols` matrix in one span; rows are independent, so they are shared between the threads in fixed groups. Each `y[i]` is bit-identical to `Reduce.dot` of row `i` and `x`. Heap: one row of `cols` values per thread.

- since: 0.1.0
- complexity: O(rows cols / threads) time, O(cols) heap per thread
- accuracy: each element bit-identical to Reduce.dot of its row and x

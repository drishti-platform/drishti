---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Parallel chunk execution, the SIMD module and the benchmarks"
covers: math-core 0.1.0 (parallel), math-simd 0.1.0, math-bench
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Parallel chunk execution

Package `com.ash.drishtiplatform.math.parallel`. Hands-on: [Tutorial 14](../tutorials/14-parallel-chunks.md). Functions: [reference](../reference/ParallelReduce.md).

## The pool and the token

- **`ChunkPool.create(threads)`** (1 to 256). The caller is one of the threads, so a pool of `n` starts `n - 1` threads named `drishti-math-chunk-<pool>.<k>`;
  `ChunkPool.serial()` starts none. The host creates the pool, decides its size and closes it; the library never starts a thread by itself, there is no
  common pool and no static executor. The threads are not daemons: an unclosed pool keeps the process alive, which is the point of the rule.
- A pool serves several callers at once. A call made from one of the pool's own threads is refused (`IllegalStateException`), because it could wait for itself.
  A call on a closed pool is refused.
- **`CancelToken`** is a volatile flag. Workers read it before every block of 128 values. `cancel()` from any thread makes every call that uses the token end
  with `CancelledException` (a `MathException`); the pool stays usable. `CancelToken.none()` is never cancelled. Interrupting the calling thread cancels its
  call the same way and restores the interrupt flag. A worker failure (a closed lease, a bad range) stops the other workers and reaches the caller unchanged.

## Functions

`ParallelReduce.sum`, `asum`, `dot` (two spans whose chunks need not line up), `min`, `max`, `gemvRows`. Each equals its serial counterpart (`Reduce`, `SpanReduce`)
bit for bit.

## Why the bits do not change

The library's one summation order is fixed-block pairwise ([`PairwiseSum`](NUMERICS.md)): blocks of 128 terms, combined like a binary counter. Two facts make it parallel
without changing a bit:

1. The terms are also cut into **segments** of 1,024 blocks (131,072 values), counted from the first term. The cut depends on the data length only, never on the thread count.
2. A binary counter that has been fed exactly 2^k blocks holds one entry, of height k, and that entry is the sum its tree gives. So a segment is a subtree of the
   serial tree. Workers take segments from a shared counter (any order, any timing) and write each segment sum to its own slot. The caller then pushes the slots, **in segment order**,
   into the same counter with height 10, and folds the leftovers from the newest to the oldest. A last segment of fewer than 1,024 blocks is folded first (its entries are all lower than 10, so they could never merge with older entries in the serial run either).

The tests prove it for segments of 1, 2, 4, 8 and 16 blocks and every length around the boundaries, on 1, 2, 8 and 24 threads; `min` and `max` are exact, so any order gives the same bits; `gemvRows`
shares independent rows. There is no fused multiply-add and no reordering anywhere.

## Memory and heap

One block of 128 values per input and thread, plus one double per segment (8 bytes per 131,072 values: 128 KB for a 2 GiB span). A span over 2 GiB is read chunk by chunk through the mapped views.
The large-data suite runs with `-Xmx256m`.

## `math-simd`

Package `com.ash.drishtiplatform.math.simd`: `Elementwise` (add, sub, mul, div, axpy, scale, abs, sqrt, clamp, exp, log on `double[]` ranges). The loops are counted loops over primitive arrays with no data-dependent branch, which the JIT
auto-vectorises; there is **no `--enable-preview` and no `--add-modules jdk.incubator.vector`**. Every element costs one rounding, so the result equals the scalar twin on every JVM (`StrictMath` for `exp` and `log`). The JDK Vector API
(an incubator module on Java 25) stays unused until the benchmark shows a gain of 1.5 times or more over these loops for a kernel; it would then be a separate, optional build with a scalar twin of the same order. Reductions are not in this module: their order is the pairwise order above, which a vector lane layout would change.

## Benchmarks

`math-bench` (JMH 1.37 and the large-data suite) is built only with `-Pbench`, never by the default build or the tests, and runs only on a quiet machine (`python tools/math.py bench --quiet-machine`).
The layout of the results is [BENCHMARK](../BENCHMARK.md).

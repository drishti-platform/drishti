---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 14: parallel chunks with the same bits, cancellation and element-wise kernels"
needs: math-core 0.1.0, math-simd 0.1.0
runs-as-test: java/math-examples (ParallelChunks), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 14: parallel chunks with the same bits

A risk number must be the same number on a laptop and on a 24-core server, and the same number tomorrow. This tutorial shows how the parallel
reductions keep that promise, how a call is stopped, and what the SIMD module is. The model is in the [Parallel guide](../guide/PARALLEL.md). Every block of
code is a region of `java/math-examples/.../ParallelChunks.java`; every output block is what that class prints. `out` is the page's output writer. Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

## 1. The same bits on 1, 2, 8 and 24 threads

The values below span eight orders of magnitude, so adding them in a different order would change the last bits. The span has three chunks of lengths that are
not multiples of 128. A `ChunkPool` is the only way to get threads: you create it, size it and close it (`try` with resources); nothing else in the library starts a thread.

<!-- include: ParallelChunks#same-bits -->
```java
Random random = new Random(13);
double[] pnl = new double[1_000_003];
for (int i = 0; i < pnl.length; i++) {
    pnl[i] = random.nextGaussian() * Math.pow(10, random.nextInt(9) - 4); // magnitudes over eight orders
}
Span store = Span.of(Vec.of(pnl, 0, 400_000, 1), Vec.of(pnl, 400_000, 333_333, 1), Vec.of(pnl, 733_333, 266_670, 1));
long serial = Double.doubleToLongBits(Reduce.sum(Vec.of(pnl)));
for (int threads : new int[] {1, 2, 8, 24}) {
    try (ChunkPool pool = ChunkPool.create(threads)) {
        double total = ParallelReduce.sum(store, pool, CancelToken.none());
        out.printf("%2d threads: same bits as the serial sum: %b%n", threads, Double.doubleToLongBits(total) == serial);
    }
}
```

The result is bit-identical to the serial `Reduce.sum` of the same values in one array, whatever the chunk lengths and the thread count ([why](../guide/PARALLEL.md#why-the-bits-do-not-change)).

## 2. Stopping a call

A `CancelToken` is shared between the caller and the workers. Workers look at it before every block of 128 values, so a cancelled call ends within microseconds
and throws `CancelledException`; no partial result is returned and the pool stays usable. Interrupting the calling thread has the same effect. Here the token is
cancelled before the call so that the output does not depend on timing; in an application another thread cancels while the call runs.

<!-- include: ParallelChunks#cancel -->
```java
Vec chunk = Vec.of(new double[1 << 20]);
Vec[] parts = new Vec[400];
Arrays.fill(parts, chunk); // 400 views of one 8 MB array: 419 million values, read-only
Span big = Span.of(parts);
CancelToken token = CancelToken.create();
token.cancel(); // normally another thread does this, for example when the user closes the page
try (ChunkPool pool = ChunkPool.create(4)) {
    ParallelReduce.sum(big, pool, token);
} catch (CancelledException e) {
    out.println("stopped: " + e.getMessage());
}
```

## 3. Rows of a store, shared between threads

`gemvRows` multiplies a row-major `rows x cols` store held in one span by a vector. Rows are independent, so they are handed out in fixed groups of 64; each
`y[i]` is the bits of `Reduce.dot` of its row and the vector. Each thread holds one row of 509 values on the heap, never the store.

<!-- include: ParallelChunks#rows -->
```java
int rows = 2_000;
int cols = 509;
double[] matrix = new double[rows * cols];
for (int i = 0; i < matrix.length; i++) {
    matrix[i] = ((i * 31) % 801 - 400) * 0.25;
}
double[] w = new double[cols];
Arrays.fill(w, 0.5);
double[] y = new double[rows];
try (ChunkPool pool = ChunkPool.create(8)) {
    ParallelReduce.gemvRows(Span.of(Vec.of(matrix)), rows, cols, Vec.of(w), MutableVec.of(y), pool, CancelToken.none());
}
out.printf("row 0 %.2f, row 1999 %.2f, smallest %.2f%n", y[0], y[rows - 1], Arrays.stream(y).min().orElse(Double.NaN));
```

## 4. Element-wise kernels (`math-simd`)

`Elementwise` holds counted loops over `double[]` ranges (add, sub, mul, div, axpy, scale, abs, sqrt, clamp, exp, log). They are written so that the JIT
vectorises them, they need no JVM flag, and every element is one rounding (no fused multiply-add), so the bits equal a scalar loop. `exp` and `log` call
`StrictMath`, which gives the same bits on every JVM and CPU. The explicit JDK Vector API is an incubator module on Java 25 and is not used.

<!-- include: ParallelChunks#elementwise -->
```java
double[] returns = {0.01, -0.02, 0.015, 0.0};
double[] growth = new double[returns.length];
Elementwise.exp(returns, 0, growth, 0, returns.length);
Elementwise.axpy(100.0, growth, 0, returns, 0, returns.length); // returns[i] = returns[i] + 100 * growth[i]
out.println("growth " + Arrays.toString(growth) + ", then " + Arrays.toString(returns));
```

## Output

<!-- output: ParallelChunks -->
```
 1 threads: same bits as the serial sum: true
 2 threads: same bits as the serial sum: true
 8 threads: same bits as the serial sum: true
24 threads: same bits as the serial sum: true
stopped: the call was cancelled
row 0 -260.75, row 1999 90.38, smallest -370.25
growth [1.010050167084168, 0.9801986733067553, 1.015113064615719, 1.0], then [101.0150167084168, 97.99986733067553, 101.52630646157189, 100.0]
```

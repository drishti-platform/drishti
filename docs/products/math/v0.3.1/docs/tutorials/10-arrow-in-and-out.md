---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 10: Arrow columns in, Arrow columns out"
needs: math-core 0.1.0, math-arrow 0.1.0
runs-as-test: java/math-examples (ArrowInAndOut), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 10: Arrow columns in, Arrow columns out

Data reaches Drishti Math as Apache Arrow columns more often than as Java arrays: a Lake scan, an Arrow Flight stream or an IPC file all deliver float64
columns in record batches. This tutorial reads such columns without copying them, treats four record batches as one sequence, handles nulls, shows what the
lease protects, and writes a result back to Arrow. Every block of code is a region of `java/math-examples/.../ArrowInAndOut.java` and the output at the
end is what that class prints; `DocsExamplesTest` compares the page with the code. `out` is the page's output writer. Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

The model behind this page (who owns which memory, the six rules) is [MEMORY.md](../MEMORY.md); the signatures are in the
[ArrowViews reference](../reference/ArrowViews.md). `math-arrow` is the only module that imports Arrow; `math-core` never does.

## 1. A column is a view

A float64 Arrow column keeps its values in one contiguous little-endian data buffer, which is exactly the layout a `Vec` reads. `ArrowViews.vec` therefore
wraps that buffer as a read-only `Vec`: the cost is O(1) whatever the column length, and no value is copied. The proof is that a write the host makes
through the Arrow column is visible through the view (a view does not snapshot). The corollary is the rule of the whole library: **the host owns the memory
and must keep the column open and unchanged while a call that holds the view is running.** Between calls the host may do what it likes.

<!-- include: ArrowInAndOut#column -->
```java
Float8Vector pnl = new Float8Vector("pnl", allocator);
pnl.allocateNew(1000);
for (int i = 0; i < 1000; i++) {
    pnl.set(i, Math.sin(i * 0.37) * 1000 + (i % 17) - 8); // a profit-and-loss column of 1000 values, written once
}
pnl.setValueCount(1000);
Vec view = ArrowViews.vec(pnl); // no copy: the view reads the Arrow data buffer itself
out.printf("length %d, element 5 %.6f, sum %.6f%n", view.length(), view.get(5), Reduce.sum(view));
pnl.set(5, 12345.0); // the host changes the buffer ...
out.printf("after the host writes 12345.0 at 5, the view reads %.1f (it is the same memory)%n", view.get(5));
pnl.set(5, Math.sin(5 * 0.37) * 1000 + 5 - 8);
```

## 2. Nulls are refused, not read

An Arrow column with nulls stores *something* under each null slot (often zero, sometimes leftovers), and a view would read it as data. Because a wrong number
that looks plausible is worse than an error, `vec` refuses a column with a null count above zero and names the column and the remedy. Two honest ways out:

- `ArrowViews.nullsAsNaN` copies the column into a heap array with NaN for every null (8 bytes per value on the heap). Statistics that cannot accept NaN then
  refuse it in words, so the hole stays visible rather than being averaged away; the frames guide shows the null-aware route for tabular work.
- Fill or drop the nulls upstream (in the engine that produced the column) and pass the clean column on as a view, with no copy at all.

<!-- include: ArrowInAndOut#nulls -->
```java
Float8Vector gappy = new Float8Vector("gappy", allocator);
gappy.allocateNew(6);
double[] raw = {4.0, 0, 7.0, 0, 5.0, 8.0};
for (int i = 0; i < 6; i++) {
    if (i == 1 || i == 3) {
        gappy.setNull(i);
    } else {
        gappy.set(i, raw[i]);
    }
}
gappy.setValueCount(6);
try {
    ArrowViews.vec(gappy);
} catch (MathException e) {
    out.println("refused: " + e.getMessage());
}
double[] copy = ArrowViews.nullsAsNaN(gappy);
out.println("nullsAsNaN: " + java.util.Arrays.toString(copy));
double[] kept = java.util.Arrays.stream(copy).filter(d -> !Double.isNaN(d)).toArray();
out.printf("mean of the %d values that are present: %.4f%n", kept.length, Moments.mean(Vec.of(kept)));
```

## 3. Four record batches, one span

A scan that returns many record batches gives many `Float8Vector`s of the same column. Concatenating them would copy the data; a `Span` instead keeps one
chunk per batch and addresses them by a `long`, so the total may exceed 2 GiB. `ArrowViews.span` takes a `Lease`, the host's promise that the storage is alive,
and every access through the span checks it. The statistics that accept a span (`Moments.summaryOfSpan`, `Quantiles.quantileOfSpan`, the covariance,
regression and sketch accumulators, `SpanReduce`) read it once, in order, through a 128-value block, so their working memory is a few kilobytes whatever the
length. Chunk boundaries never change a bit of the result: the summary of four batches of 250 equals the summary of one column of 1000.

<!-- include: ArrowInAndOut#batches -->
```java
Float8Vector[] batch = new Float8Vector[4];
for (int b = 0; b < 4; b++) { // the same 1000 values as four record batches of 250
    batch[b] = new Float8Vector("pnl", allocator);
    batch[b].allocateNew(250);
    for (int i = 0; i < 250; i++) {
        batch[b].set(i, pnl.get(b * 250 + i));
    }
    batch[b].setValueCount(250);
}
Lease lease = Lease.open("the four batches of pnl");
Span span = ArrowViews.span(lease, List.of(batch));
Summary s = Moments.summaryOfSpan(span);
Summary whole = Moments.summary(view);
out.printf("%d values in %d chunks: mean %.6f, sd %.6f, min %.3f, max %.3f%n", span.length(), span.chunkCount(), s.mean(),
        s.sampleStdDev(), s.min(), s.max());
out.printf("same bits as the one-column summary: %b%n", Double.doubleToLongBits(s.mean()) == Double.doubleToLongBits(whole.mean())
        && Double.doubleToLongBits(s.sampleVariance()) == Double.doubleToLongBits(whole.sampleVariance()));
out.printf("1%% and 99%% quantiles (R7) of the batches: %.3f and %.3f%n", Quantiles.quantileOfSpan(span, 0.01, QuantileRule.R7),
        Quantiles.quantileOfSpan(span, 0.99, QuantileRule.R7));
```

## 4. The lease protects you from a released buffer

Arrow memory is off-heap and owned by an allocator; when the host closes a batch, reading through an old view would touch freed memory and, at worst, crash the
process. A span made with a lease checks `lease.requireOpen()` on every access instead. The host closes the lease *before* it releases the batches, and from
then on a stale span fails with a message that names the storage. (A bare `Vec` over a column has no lease to check: this is why long-lived references to
views are a bug, and why the library never stores one past the call that received it.)

<!-- include: ArrowInAndOut#lease -->
```java
lease.close(); // the host is about to release the batches
try {
    span.get(0);
} catch (MathException e) {
    out.println("after the lease closed: " + e.getMessage());
}
```

## 5. A result back to Arrow

`ArrowViews.toArrow` copies a vector into a new `Float8Vector` allocated from the allocator you pass, so the caller decides where the memory comes from and
when it is freed (`close()`). Arrow rounds buffers up to powers of two, which is why 1000 values (8000 bytes) account for 8192. If the result is large, the caller
should instead allocate the Arrow vector first and have the algorithm write into it through a `MutableVec`; `toArrow` is the convenience form for results
that fit comfortably in memory.

<!-- include: ArrowInAndOut#back -->
```java
Vec scaled = Vec.of(java.util.stream.IntStream.range(0, 1000).mapToDouble(i -> view.get(i) / 1000.0).toArray());
long before = allocator.getAllocatedMemory();
Float8Vector result = ArrowViews.toArrow(scaled, "pnl_thousands", allocator);
out.printf("result column %s: %d values, %d bytes allocated for it%n", result.getName(), result.getValueCount(),
        allocator.getAllocatedMemory() - before);
out.printf("first values %.6f %.6f %.6f%n", result.get(0), result.get(1), result.get(2));
result.close();
```

## What to take away

- **Memory:** a view costs a few dozen bytes; a span costs one `Vec` per batch; `nullsAsNaN` and `toArrow` are the only copies and cost 8 bytes per value.
- **Accuracy:** nothing is converted, so the numbers are the same bits as the column holds; sums use the library's one pairwise order, so the same column
  gives the same sum as a heap array, a mapped file or a different batching.
- **Pitfalls:** a column with nulls (refused); a view kept after the host released the batch (use a span with a lease); float32 or decimal columns (not
  views: cast them upstream or copy through the frame layer); big-endian Arrow buffers are not produced by the Java library, but a raw big-endian file read through `Vec.ofBytes`
  must be given the right byte order.

## The whole output

<!-- output: ArrowInAndOut -->
```text
length 1000, element 5 958.275203, sum 946.145640
after the host writes 12345.0 at 5, the view reads 12345.0 (it is the same memory)
refused: the column gappy has 2 nulls: fill or drop them first, or copy it with ArrowViews.nullsAsNaN
nullsAsNaN: [4.0, NaN, 7.0, NaN, 5.0, 8.0]
mean of the 4 values that are present: 6.0000
1000 values in 4 chunks: mean 0.946146, sd 703.950581, min -996.000, max 995.998
same bits as the one-column summary: true
1% and 99% quantiles (R7) of the batches: -995.413 and 995.343
after the lease closed: the storage of the four batches of pnl was released (its lease is closed); a view must not be used after the call that received it
result column pnl_thousands: 1000 values, 8192 bytes allocated for it
first values -0.008000 0.354615 0.668288
```

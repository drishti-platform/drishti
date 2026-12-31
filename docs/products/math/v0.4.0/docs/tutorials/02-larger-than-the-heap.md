---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 2: larger than the heap (mapped store, workspace spill, Arrow batches)"
needs: math-core 0.1.0, math-arrow 0.1.0
runs-as-test: java/math-examples (LargerThanTheHeap), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 2: larger than the heap

Every block of code on this page is a region of `java/math-examples/.../LargerThanTheHeap.java`, and every output block is what that class
prints; the module's tests compare the page with the code. `out` is the page's output writer and `dir` a temporary folder the example removes
afterwards. The test fork runs with `-Xmx256m`. Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

The model behind it is in [Memory](../MEMORY.md). The store here is 10,000 positions by 509 scenarios (about 41 MB), the default size of these
tutorials; the same code reads a store of 200,000 positions (0.8 GB) or one above 2 GiB, because nothing below depends on the size of the file.

## 1. Write a P&L store as a mapped file

A `MappedFile` is a file of float64 values seen as a `Span` of chunks. Here the chunks are 2^20 values (8 MiB), so the 5,090,000 values are five
chunks; the default is 2^27 values (1 GiB). Rows are written one at a time through a heap row of 509 values: the store is never in memory as a whole.
The values are multiples of 0.25, so every sum below is exact and the printed figures do not depend on rounding.

<!-- include: LargerThanTheHeap#store -->
```java
int positions = 10_000;
int scenarios = 509;
Path storeFile = dir.resolve("pnl_store.bin");
long values = (long) positions * scenarios;
try (MappedFile store = MappedFile.create(storeFile, values, ByteOrder.LITTLE_ENDIAN, 1 << 20)) {
    double[] row = new double[scenarios];
    for (int i = 0; i < positions; i++) {
        for (int j = 0; j < scenarios; j++) {
            row[j] = ((i * 31 + j * 17) % 801 - 400) * 0.25;
        }
        store.mutableSpan().write((long) i * scenarios, row, 0, scenarios);
    }
    store.flush();
    out.printf("store: %d values in %d chunks, %d MB on disk%n", store.length(), store.span().chunkCount(), Files.size(storeFile) / 1_000_000);
}
```

<!-- output: LargerThanTheHeap -->
```
store: 5090000 values in 5 chunks, 40 MB on disk
smallest -100.00, largest 100.00, sum -90.75
weighted row 0: -337.75, row 9999: -650.50
same bits as Reduce.dot on a heap row: true
small: spilled false; large: spilled true
health while spilled: DEGRADED
spill files left: 0, health: UP
column: 3003 values in 3 chunks, sum 9755.5
```

The block above is the output of the whole tutorial; each section below explains its own lines.

## 2. Read it back: reductions and a matrix-vector product over chunks

The file is opened read-only (any chunk length may be used when reading; it need not equal the one used for writing). `SpanReduce` reads the span in
blocks of 128 counted from its first value, so a block that straddles two chunks is no problem and the result has the same bits as `Reduce` on one array:
the line "same bits as Reduce.dot" says so for row 0. `gemvRows` computes `y = A x` row by row, one heap row of 509 values at a time; this is how a
weight vector is applied to a P&L store with one row per position.

<!-- include: LargerThanTheHeap#read -->
```java
try (MappedFile store = MappedFile.openReadOnly(storeFile, ByteOrder.LITTLE_ENDIAN, 1 << 20)) {
    Span all = store.span();
    out.printf("smallest %.2f, largest %.2f, sum %.2f%n", SpanReduce.min(all), SpanReduce.max(all), SpanReduce.sum(all));
    double[] weights = new double[scenarios];
    for (int j = 0; j < scenarios; j++) {
        weights[j] = (j % 4) * 0.5;
    }
    double[] y = new double[positions];
    SpanReduce.gemvRows(all, positions, scenarios, Vec.of(weights), MutableVec.of(y));
    out.printf("weighted row 0: %.2f, row 9999: %.2f%n", y[0], y[positions - 1]);
    double[] row0 = all.toArray(0, scenarios);
    out.println("same bits as Reduce.dot on a heap row: " + (Reduce.dot(Vec.of(row0), Vec.of(weights)) == y[0]));
}
```

Heap in this section: one block or one row (1 to 4 KiB) plus the weights and the 10,000 results. Resident memory follows the pages the loop has touched.

## 3. A workspace with a cap and a spill folder

A `Workspace` hands out zero-filled scratch from pooled off-heap slabs up to a cap (1 MiB here). The 100,000-value request (800 kB, rounded up to a
power of two) fits; the 262,144-value request (2 MiB) does not, so it goes to a mapped spill file in the folder named in the options, and the workspace reports
DEGRADED while it is spilled. Closing the scratch removes the file and the health returns to UP. A host that forbids spill gives no folder, and the request is refused in
words instead.

<!-- include: LargerThanTheHeap#workspace -->
```java
Workspace.Options limits = Workspace.Options.withSpill(1 << 20, dir.resolve("scratch"), 64L << 20);
try (Workspace ws = new Workspace(limits)) {
    try (Workspace.Scratch small = ws.allocate(100_000); Workspace.Scratch large = ws.allocate(262_144)) {
        out.printf("small: spilled %b; large: spilled %b%n", small.spilled(), large.spilled());
        large.span().set(262_143, 42.0);
        out.println("health while spilled: " + ws.health().state());
    }
    try (Stream<Path> left = Files.list(dir.resolve("scratch"))) {
        out.println("spill files left: " + left.count() + ", health: " + ws.health().state());
    }
}
```

## 4. Arrow record batches as one span

A column that arrives as several Arrow record batches is one `Span` with one chunk per batch, built without copying the values. The lease is the host's: closing it
makes later access throw. Here three batches of 1,000, 1,001 and 1,002 values are summed through the same `SpanReduce.sum`.

<!-- include: LargerThanTheHeap#arrow -->
```java
try (RootAllocator arrow = new RootAllocator(16L << 20)) {
    List<Float8Vector> batches = new ArrayList<>();
    try {
        for (int b = 0; b < 3; b++) {
            double[] v = new double[1000 + b];
            for (int i = 0; i < v.length; i++) {
                v[i] = (i % 10) * 0.5 + b;
            }
            batches.add(ArrowViews.toArrow(Vec.of(v), "pnl", arrow));
        }
        Span column = ArrowViews.span(Lease.open("three record batches"), batches);
        out.printf("column: %d values in %d chunks, sum %.1f%n", column.length(), column.chunkCount(), SpanReduce.sum(column));
    } finally {
        batches.forEach(Float8Vector::close);
    }
}
```

## What to try next

Change `1 << 20` to `1000` in both `MappedFile` calls: the store becomes 5,090 chunks and every figure is unchanged. Lower the workspace cap to 64 KiB: the small request spills too.
Pass no spill folder (`Workspace.Options.inMemory(1 << 20)`): the large request is refused with a message that names the cap and says no spill folder is configured.

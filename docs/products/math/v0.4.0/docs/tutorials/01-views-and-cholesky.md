---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 1: views, one summation order, matrix products, a Cholesky solve"
needs: math-core 0.1.0
runs-as-test: java/math-examples (ViewsAndCholesky), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 1: views, one summation order, matrix products, a Cholesky solve

Every block of code on this page is a region of `java/math-examples/.../ViewsAndCholesky.java`, and every output block is what that class
prints. The module's tests compare the page with the code, so the page cannot drift. `out` is the page's output writer. Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

The build needs only the JDK 25 and the Maven cache; drishti-math is built from source and is not published (see the README).

## 1. Views: the same numbers from a heap array and from a direct buffer

A `Vec` is a read-only window on storage that somebody else owns. It copies nothing. Here the same four numbers live in a heap array
and in a direct byte buffer (the shape of a mapped file); a stride gives every second element without a copy.

<!-- include: ViewsAndCholesky#views -->
```java
double[] data = {1.5, 2.5, 3.0, 4.0};
Vec heap = Vec.of(data);
ByteBuffer bytes = ByteBuffer.allocateDirect(4 * 8).order(ByteOrder.nativeOrder());
for (int i = 0; i < data.length; i++) {
    bytes.putDouble(i * 8, data[i]);
}
Vec direct = Vec.ofBytes(bytes);
out.printf("sum: heap %.1f, direct %.1f%n", Reduce.sum(heap), Reduce.sum(direct));
out.println("every second element: " + Arrays.toString(heap.strided(2).toArray()));
```

## 2. One summation order

A left-to-right loop over a million tenths drifts from the true sum; `Reduce.sum` cuts the terms into blocks of 128 and adds the block
sums pairwise, so its error is far smaller, and it is the same on every view kind and every machine (see the guide, section 3).
The truth below is computed exactly with `BigDecimal`.

<!-- include: ViewsAndCholesky#order -->
```java
double[] tenths = new double[1_000_000];
Arrays.fill(tenths, 0.1);
double naive = 0.0;
for (double v : tenths) {
    naive += v;
}
BigDecimal truth = BigDecimal.ZERO;
for (double v : tenths) {
    truth = truth.add(new BigDecimal(v));
}
double exact = truth.doubleValue();
double library = Reduce.sum(Vec.of(tenths));
out.printf("error of a left-to-right loop: %.1e%n", Math.abs(naive - exact));
out.printf("error of Reduce.sum:           %.1e%n", Math.abs(library - exact));
```

## 3. A matrix product

`Blas.gemm` computes `C = alpha * A * B + beta * C`. Every cell of `C` is, bit for bit, the `Reduce.dot` of its row and column: one
summation order everywhere.

<!-- include: ViewsAndCholesky#gemm -->
```java
Mat a = Mat.ofRows(new double[] {1, 2, 3}, new double[] {4, 5, 6});
Mat b = Mat.ofRows(new double[] {7, 8}, new double[] {9, 10}, new double[] {11, 12});
MutableMat c = MutableMat.zeros(2, 2);
Blas.gemm(1.0, a, b, 0.0, c);
out.println("A * B = " + Arrays.toString(c.asMat().toRowMajorArray()));
out.println("same bits as the dot product of row 0 and column 0: "
        + (Reduce.dot(a.row(0), b.col(0)) == c.get(0, 0)));
```

## 4. A Cholesky factor and a solve

For a symmetric positive definite matrix `A`, `Decompose.cholesky` gives the lower triangular `L` with `A = L L^T`. The classic textbook
matrix below has the integer factor `L = [[2,0,0],[6,1,0],[-8,5,3]]`. With `b = A (1, 2, 3)` the solve returns `(1, 2, 3)`.

<!-- include: ViewsAndCholesky#cholesky -->
```java
Mat spd = Mat.ofRows(new double[] {4, 12, -16}, new double[] {12, 37, -43}, new double[] {-16, -43, 98});
Cholesky f = Decompose.cholesky(spd);
out.println("L = " + Arrays.toString(f.l().toRowMajorArray()));
double[] x = f.solve(Vec.of(-20, -43, 192));
out.printf("x = [%.6f, %.6f, %.6f]%n", x[0], x[1], x[2]);
out.printf("log det A = %.6f%n", f.logDeterminant());
```

`log det A` is `2 * (ln 2 + ln 1 + ln 3) = ln 36`.

## 5. Sorting and selecting scenario P&L

Sort, argsort, select and top-k share one order (NaN last, ties by lower index). The two worst of six scenario P&Ls are the positions
2 and 5 (both -7.0; the lower index first); the element at sorted position 3 is 0.0.

<!-- include: ViewsAndCholesky#sort -->
```java
Vec pnl = Vec.of(-3.5, 1.25, -7.0, 0.0, 2.5, -7.0);
out.println("worst two scenarios: " + Arrays.toString(Sorting.topK(pnl, 2, false)));
out.println("element at sorted position 3: " + Sorting.select(pnl, 3));
```

## 6. Health

<!-- include: ViewsAndCholesky#health -->
```java
out.println("health: " + DrishtiMath.health().state());
```

## The whole output

<!-- output: ViewsAndCholesky -->
```text
sum: heap 11.0, direct 11.0
every second element: [1.5, 3.0]
error of a left-to-right loop: 1.3e-06
error of Reduce.sum:           2.3e-10
A * B = [58.0, 64.0, 139.0, 154.0]
same bits as the dot product of row 0 and column 0: true
L = [2.0, 0.0, 0.0, 6.0, 1.0, 0.0, -8.0, 5.0, 3.0]
x = [1.000000, 2.000000, 3.000000]
log det A = 3.583519
worst two scenarios: [2, 5]
element at sorted position 3: 0.0
health: UP
```

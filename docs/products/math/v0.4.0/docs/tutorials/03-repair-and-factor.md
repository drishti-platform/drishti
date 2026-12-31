---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 3: repair a correlation matrix, factor, fit, solve sparse, transform"
needs: math-core 0.1.0
runs-as-test: java/math-examples (RepairAndFactor), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 3: repair a correlation matrix, factor, fit, solve sparse, transform

Every block of code on this page is a region of `java/math-examples/.../RepairAndFactor.java`, and the output block at the end is exactly what
that class prints; the module's tests compare the page with the code. `out` is the page's output writer. Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

The functions used are described, with their maths and accuracy, in [the numerics guide, part 2](../guide/NUMERICS-2.md) and
listed in the [reference](../reference/README.md). Sizes are tiny on purpose: every number can be checked by hand.

## 1. A correlation matrix that cannot exist

Three assets, pairwise correlations 0.9, -0.9 and 0.9: asset 0 moves with asset 1 and asset 1 with asset 2, yet asset 0 moves against asset 2.
No set of random variables has these correlations, so the matrix is not positive semi-definite and Cholesky, which a correlated simulation
needs, fails in words. `nearestCorrelation` finds the closest valid correlation matrix in the Frobenius norm (Higham's method); its floor on
the smallest eigenvalue (1e-8 by default) makes the result strictly positive definite so that Cholesky then works.

<!-- include: RepairAndFactor#repair -->
```java
Mat broken = Mat.ofRows(new double[] {1, 0.9, -0.9}, new double[] {0.9, 1, 0.9}, new double[] {-0.9, 0.9, 1});
try {
    Decompose.cholesky(broken);
} catch (MathException e) {
    out.println("Cholesky refuses it: " + e.getMessage());
}
RepairedCorrelation fixed = Decompose.nearestCorrelation(broken, RepairOptions.defaults());
out.printf("repaired in %d iterations, converged %b, distance %.4f%n", fixed.iterations(), fixed.converged(), fixed.distance());
out.println("r(0,1) = " + String.format("%.4f", fixed.matrix().get(0, 1)) + ", r(0,2) = " + String.format("%.4f", fixed.matrix().get(0, 2)));
out.println("Cholesky accepts it, order " + Decompose.cholesky(fixed.matrix()).order());
```

## 2. A covariance matrix of lower rank

Four assets that are made of two risk factors have a covariance matrix of rank 2: plain Cholesky stops at the first zero pivot, but
pivoted Cholesky chooses the largest remaining variance at each step, stops at the rank and gives a factor `L` with only two columns. Two
independent normals are then enough to draw all four assets, and `times` returns the draw in the order of the original assets.

<!-- include: RepairAndFactor#rank -->
```java
Mat b = Mat.ofRows(new double[] {1, 0}, new double[] {0, 1}, new double[] {1, 1}, new double[] {2, 1});
double[] cov = new double[16];
for (int i = 0; i < 4; i++) {
    for (int j = 0; j < 4; j++) {
        cov[i * 4 + j] = b.row(i).get(0) * b.row(j).get(0) + b.row(i).get(1) * b.row(j).get(1);
    }
}
PivotedCholesky pc = Decompose.pivotedCholesky(Mat.rowMajor(cov, 4, 4), -1);
out.println("a 4 x 4 covariance of rank " + pc.rank() + ", pivot order " + Arrays.toString(pc.permutation()));
double[] draw = pc.times(Vec.of(1.0, -1.0));
out.println("the draw for z = (1, -1): " + String.format("%.4f %.4f %.4f %.4f", draw[0], draw[1], draw[2], draw[3]));
```

## 3. Least squares

Fitting a line to four points is `A x ~ b` with a column of ones and a column of times. The QR route never forms `A^T A` (which squares the
condition number); the residual norm comes with the solution.

<!-- include: RepairAndFactor#lsq -->
```java
Mat design = Mat.ofRows(new double[] {1, 0}, new double[] {1, 1}, new double[] {1, 2}, new double[] {1, 3});
LeastSquares fit = Decompose.leastSquares(design, Vec.of(1.1, 2.9, 5.2, 6.8));
out.printf("intercept %.4f, slope %.4f, residual norm %.4f%n", fit.x()[0], fit.x()[1], fit.residualNorm());
```

## 4. Principal components and the condition number

A symmetric matrix's eigenvalues, ascending, give the variance carried by each principal direction; the SVD gives the condition number
`s_max / s_min`, the factor by which errors in the data can grow in a solve.

<!-- include: RepairAndFactor#eigen -->
```java
Mat sigma = Mat.ofRows(new double[] {4, 2, 0}, new double[] {2, 3, 1}, new double[] {0, 1, 2});
SymmetricEigen eig = Decompose.symmetricEigen(sigma);
double[] w = eig.values();
out.printf("eigenvalues %.4f %.4f %.4f, the largest explains %.1f%% of the variance%n", w[0], w[1], w[2], 100 * w[2] / (w[0] + w[1] + w[2]));
out.printf("condition number from the SVD: %.3f%n", Decompose.svd(sigma).condition());
```

## 5. A sparse system

A one-dimensional Laplacian stores 13 of 25 entries here and 3n - 2 of n^2 in general. Conjugate gradient needs only products with the matrix;
in exact arithmetic it finishes in at most n iterations (5 here).

<!-- include: RepairAndFactor#sparse -->
```java
int n = 5;
int[] r = {0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4};
int[] c = {0, 1, 0, 1, 2, 1, 2, 3, 2, 3, 4, 3, 4};
double[] v = {2, -1, -1, 2, -1, -1, 2, -1, -1, 2, -1, -1, 2};
Csr lap = Csr.fromTriplets(n, n, r, c, v);
MutableVec rhs = MutableVec.zeros(n);
Sparse.multiply(lap, Vec.of(1, 2, 3, 4, 5), rhs);
CgResult cg = Sparse.conjugateGradient(lap, rhs.asVec(), CgOptions.defaults());
out.println("stored " + lap.nonZeros() + " of " + n * n + " entries; solution " + Arrays.toString(Arrays.stream(cg.x()).map(Math::rint).toArray())
        + " in " + cg.iterations() + " iterations");
```

## 6. Fourier transform and convolution

`convolve` multiplies the transforms of two sequences and transforms back: a moving average of 4 values with the kernel (0.5, 0.5). The
second block transforms a unit impulse of length 6 (not a power of two, so Bluestein's algorithm runs): its spectrum is flat.

<!-- include: RepairAndFactor#fft -->
```java
double[] smooth = {1, 2, 3, 4};
double[] kernel = {0.5, 0.5};
double[] avg = Fft.convolve(smooth, kernel);
out.println("moving average by FFT: " + String.format("%.4f %.4f %.4f %.4f %.4f", avg[0], avg[1], avg[2], avg[3], avg[4]));
double[] re = {1, 0, 0, 0, 0, 0};
double[] im = new double[6];
Fft.forward(re, im);
out.println("transform of a unit impulse, length 6: all real parts 1.0 = " + Arrays.stream(re).allMatch(x -> Math.abs(x - 1.0) < 1e-15));
```

## The whole output

<!-- output: RepairAndFactor -->
```text
Cholesky refuses it: the matrix is not positive definite: the pivot of row 2 is -15.200000000000003
repaired in 21 iterations, converged true, distance 0.9798
r(0,1) = 0.5000, r(0,2) = -0.5000
Cholesky accepts it, order 3
a 4 x 4 covariance of rank 2, pivot order [3, 1, 2, 0]
the draw for z = (1, -1): 1.3416 -0.4472 0.8944 2.2361
intercept 1.0900, slope 1.9400, residual norm 0.2864
eigenvalues 0.8549 2.4760 5.6691, the largest explains 63.0% of the variance
condition number from the SVD: 6.631
stored 13 of 25 entries; solution [1.0, 2.0, 3.0, 4.0, 5.0] in 5 iterations
moving average by FFT: 0.5000 1.5000 2.5000 3.5000 2.0000
transform of a unit impulse, length 6: all real parts 1.0 = true
```

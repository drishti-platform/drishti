---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 11: low rank by the SVD, cycles by the FFT, a large sparse system by conjugate gradient"
needs: math-core 0.1.0
runs-as-test: java/math-examples (SpectraAndLowRank), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 11: low rank, cycles and a large sparse system

Three tools of [Numerics, part 2](../guide/NUMERICS-2.md) that [Tutorial 3](03-repair-and-factor.md) only touches: the singular value decomposition on data with
hidden structure, the Fourier transform for periods and for long convolutions, and conjugate gradient on a system too large to store densely. Every block of code
is a region of `java/math-examples/.../SpectraAndLowRank.java`, and the output block at the end is what that class prints. `out` is the page's output writer.
Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

## 1. How many factors does the data have?

Forty observations of six series that are really driven by two factors (a level and a tilt) plus a little noise. The SVD `A = U diag(s) V^T` orders the
singular values; each squared singular value is the energy carried by one direction, so a drop in the list is the number of real factors. Here two values are
large (43 and 26) and four are about 0.3, so two components carry 99.985% of the energy.

Two ranks appear in the output and they answer different questions. `svd.rank()` counts the values above `max(m, n) u s_1`, the level where rounding noise
could have produced them: 6, because noise is not rounding error. `svd.rank(0.5)` counts the values above a level *you* choose from the data's units, and gives
2. The first is a property of the matrix, the second is a modelling decision; never use the first to find factors in noisy data.

The Eckart-Young theorem says the best rank-2 approximation in the Frobenius norm keeps the two largest triplets, and its error equals the square root of the
sum of the squared discarded values. The two numbers in the last line agree to all printed digits: a cheap check that `U`, `s` and `V` rebuild the matrix.

<!-- include: SpectraAndLowRank#lowrank -->
```java
int m = 40;
int n = 6;
double[] a = new double[m * n];
for (int i = 0; i < m; i++) {
    double level = normal(gen);
    double tilt = normal(gen);
    for (int j = 0; j < n; j++) { // six series driven by two factors, plus a little noise
        a[i * n + j] = 3 * level + tilt * (j - 2.5) + 0.05 * normal(gen);
    }
}
Svd svd = Decompose.svd(Mat.rowMajor(a, m, n));
double[] s = svd.values();
out.println("singular values " + fmt(s));
double total = 0;
for (double v : s) {
    total += v * v;
}
out.printf("energy in the first two: %.5f; numerical rank %d, rank above 0.5: %d, condition %.1f%n", (s[0] * s[0] + s[1] * s[1]) / total,
        svd.rank(), svd.rank(0.5), svd.condition());
double err = 0;
for (int i = 0; i < m; i++) {
    for (int j = 0; j < n; j++) {
        double r = 0;
        for (int k = 0; k < 2; k++) {
            r += svd.u().get(i, k) * s[k] * svd.v().get(j, k);
        }
        err += (a[i * n + j] - r) * (a[i * n + j] - r);
    }
}
double dropped = 0;
for (int k = 2; k < n; k++) {
    dropped += s[k] * s[k];
}
out.printf("rank-2 rebuild error %.6f, square root of the dropped energy %.6f (equal, Eckart-Young)%n", Math.sqrt(err), Math.sqrt(dropped));
```

**Cost and accuracy.** One-sided Jacobi costs O(m n^2) per sweep and 6 to 12 sweeps, with `m n + n^2` doubles of memory: tall thin matrices (many
observations, few series) are cheap, while a 100,000 by 50 matrix needs 40 MB. It computes small singular values to high *relative* accuracy, which is why
the 0.19 at the bottom is trustworthy. For many observations of few variables it is cheaper to accumulate the covariance in one pass
(`CovarianceAccumulator`) and decompose the small matrix; `Pca.ofCovariance` does that ([Tutorial 6](06-tall-regression.md)).

## 2. A fit with no unique answer

If two columns of the design are identical, the least squares problem has infinitely many solutions, and a QR-based solver rightly refuses it. The SVD gives the
one of minimum norm by dividing only by the singular values above a tolerance: here the second singular value is zero, the rank is 1, and the weight is shared
equally between the two columns. This is the stable choice for collinear regressors; the cost is that you must pick the tolerance (`1e-10` times the largest value is
a reasonable default for well-scaled data).

<!-- include: SpectraAndLowRank#minnorm -->
```java
Mat dup = Mat.ofRows(new double[] {1, 1}, new double[] {2, 2}, new double[] {3, 3}); // two identical columns: no unique fit
Svd sd = Decompose.svd(dup);
double[] x = sd.solve(Vec.of(2, 4, 6), 1e-10);
out.printf("rank %d; the minimum-norm solution of the duplicated-column fit is %.4f %.4f (the weight is shared)%n", sd.rank(), x[0], x[1]);
```

## 3. A period in a noisy series

A 360-day series with a trend of 0.02 a day, a sine of period 30 and standard normal noise. `Series.dominantPeriod` finds the strongest peak of the
periodogram: 30.0 days. After one difference, which removes the trend, the answer is 29.9. The autocorrelation of the differenced series, at lags 15 and 30, is
printed too: a period-30 cycle should be at its most negative near lag 15 and positive again at lag 30. With this much noise only the second shows (0.148 at lag 30
against -0.016 at lag 15), which is a fair warning: the periodogram sums the evidence of 360 values at one frequency and finds the cycle clearly, while a single
autocorrelation lag uses one pair of points per day and finds it faintly.

Doing it by hand with the transform shows the one thing everyone trips on: the frequency grid. Padding to 512 values gives bins spaced 1/512 apart, so the
period is `512 / bin`, and bin 17 means 30.1 days, bin 18 would mean 28.4. A period that does not divide the length falls between bins: the resolution is
the bin spacing, and `dominantPeriod` has exactly the same limit (documented: within 1/n). Without the difference, the trend puts almost all the power in
bin 1 and the by-hand search would answer "512 days": **remove trends before reading a spectrum.**

<!-- include: SpectraAndLowRank#cycle -->
```java
int days = 360;
double[] series = new double[days];
for (int t = 0; t < days; t++) {
    series[t] = 0.02 * t + 3 * Math.sin(2 * Math.PI * t / 30.0) + normal(gen); // a trend, a 30-day cycle, noise
}
out.printf("dominant period %.1f days%n", Series.dominantPeriod(Vec.of(series)));
double[] detrended = Series.difference(Vec.of(series), 1, 1);
out.printf("after one difference: %.1f days; autocorrelation at lag 15 %.3f, at lag 30 %.3f%n", Series.dominantPeriod(Vec.of(detrended)),
        Series.autocorrelation(Vec.of(detrended), 30)[15], Series.autocorrelation(Vec.of(detrended), 30)[30]);
double[] re = Arrays.copyOf(detrended, 512); // the differenced series, padded with zeros to a power of two
double[] im = new double[512];
Fft.forward(re, im);
int best = 1;
for (int k = 2; k < 256; k++) {
    if (re[k] * re[k] + im[k] * im[k] > re[best] * re[best] + im[best] * im[best]) {
        best = k;
    }
}
out.printf("by hand on the differenced series padded to 512: strongest bin %d, period %.1f (bin spacing 1/512, so the answer is coarse)%n", best, 512.0 / best);
```

## 4. A long convolution

A moving average of 251 values over 4000 is `4000 x 251` multiply-adds directly (a million) and `O(n log n)` by the FFT; the cost difference grows with the
kernel. `Fft.convolve` returns the full convolution of `4000 + 251 - 1 = 4250` values. The check against the direct sum at index 1500 agrees to 12 printed
digits; the documented bound is the FFT's `4 log2(n)` machine epsilons relative to the total power, so a very small value next to very large ones loses
relative precision (use the direct sum there). The transform works on any length (Bluestein for lengths that are not powers of two) and needs up to four
times the length in extra memory.

<!-- include: SpectraAndLowRank#convolve -->
```java
double[] big = new double[4000];
for (int i = 0; i < big.length; i++) {
    big[i] = normal(gen);
}
double[] kernel = new double[251];
Arrays.fill(kernel, 1.0 / 251);
double[] smooth = Fft.convolve(big, kernel);
double direct = 0;
for (int j = 0; j < 251; j++) {
    direct += big[1500 - j] * kernel[j];
}
out.printf("%d + %d - 1 = %d values; entry 1500 by FFT %.12f, by the sum %.12f%n", big.length, kernel.length, smooth.length, smooth[1500], direct);
```

## 5. Three thousand six hundred unknowns

The five-point Laplacian on a 60 by 60 grid, with a coefficient that varies by node (the matrix `D L D`), is symmetric positive definite and nearly empty:
17,760 non-zeros of 12,960,000 cells (0.14%). Compressed sparse row stores them in 227,524 bytes, against 103,680,000 bytes dense, 455 times less; a
dense Cholesky of the same system would take about `n^3 / 3` = 1.6e10 operations, while one conjugate gradient iteration costs one pass over the 17,760
entries. We build the right-hand side from a known solution so the error can be measured: the largest error is 3e-9 for tolerance 1e-10 relative to the right-hand side.

The Jacobi preconditioner, which divides by the diagonal, brings the iterations from 454 to 195 here because the scaling `D` made the diagonal vary; on the
unscaled grid, whose diagonal is constant, it changes nothing (try `D = I`, both runs take 201). It is a cheap equaliser of row scales, not a general
accelerator: for harder systems an incomplete factorisation would be needed and is not in 0.1.0. The cap on iterations defaults to the order of the matrix, since
in exact arithmetic conjugate gradient finishes by then; `CgResult.converged()` tells you if it did within the tolerance.

<!-- include: SpectraAndLowRank#poisson -->
```java
int g = 60; // a 60 x 60 grid: 3600 unknowns, the five-point Laplacian
int order = g * g;
int[] ri = new int[5 * order];
int[] ci = new int[5 * order];
double[] val = new double[5 * order];
int e = 0;
for (int i = 0; i < g; i++) {
    for (int j = 0; j < g; j++) {
        int p = i * g + j;
        ri[e] = p;
        ci[e] = p;
        val[e++] = 4;
        int[][] nb = {{i - 1, j}, {i + 1, j}, {i, j - 1}, {i, j + 1}};
        for (int[] q : nb) {
            if (q[0] >= 0 && q[0] < g && q[1] >= 0 && q[1] < g) {
                ri[e] = p;
                ci[e] = q[0] * g + q[1];
                val[e++] = -1;
            }
        }
    }
}
for (int k = 0; k < e; k++) { // the same grid with a coefficient that varies from node to node: D L D with D = 1, 2, ..., 5, 1, ...
    val[k] *= (1 + ri[k] % 5) * (1 + ci[k] % 5);
}
Csr lap = Csr.fromTriplets(order, order, Arrays.copyOf(ri, e), Arrays.copyOf(ci, e), Arrays.copyOf(val, e));
double[] truth = new double[order];
for (int i = 0; i < order; i++) {
    truth[i] = Math.sin(i * 0.01);
}
MutableVec rhs = MutableVec.zeros(order);
Sparse.multiply(lap, Vec.of(truth), rhs);
CgResult plain = Sparse.conjugateGradient(lap, rhs.asVec(), new CgOptions(1e-10, 0, false));
CgResult jacobi = Sparse.conjugateGradient(lap, rhs.asVec(), CgOptions.defaults());
double worst = 0;
for (int i = 0; i < order; i++) {
    worst = Math.max(worst, Math.abs(jacobi.x()[i] - truth[i]));
}
out.printf("%d unknowns, %d stored entries (%.2f%% of %d), %d bytes against %d dense%n", order, lap.nonZeros(), 100.0 * lap.nonZeros() / ((double) order * order),
        (long) order * order, 12L * lap.nonZeros() + 4L * (order + 1), 8L * order * order);
out.printf("conjugate gradient: %d iterations plain, %d with the Jacobi scaling; largest error of the solution %.2e%n", plain.iterations(), jacobi.iterations(), worst);
```

## Pitfalls collected

- Rank from the SVD of noisy data needs a tolerance chosen from the units, not the machine default.
- A spectrum of a trending series is the trend; difference or detrend first. Peak positions have the resolution of the bin spacing.
- Conjugate gradient needs a symmetric positive definite matrix and does not check it; a non-symmetric input fails to converge or converges to nonsense.
  Convergence is judged on the residual, not on the error: an ill-conditioned system can have a small residual and a poor solution.
- The sparse matrix is built from triplets (duplicates are summed); the dense `Mat` equivalent would not fit for large grids.

## The whole output

<!-- output: SpectraAndLowRank -->
```text
singular values 43.3937 26.0771 0.3865 0.3345 0.2950 0.1949
energy in the first two: 0.99985; numerical rank 6, rank above 0.5: 2, condition 222.7
rank-2 rebuild error 0.621452, square root of the dropped energy 0.621452 (equal, Eckart-Young)
rank 1; the minimum-norm solution of the duplicated-column fit is 1.0000 1.0000 (the weight is shared)
dominant period 30.0 days
after one difference: 29.9 days; autocorrelation at lag 15 -0.016, at lag 30 0.148
by hand on the differenced series padded to 512: strongest bin 17, period 30.1 (bin spacing 1/512, so the answer is coarse)
4000 + 251 - 1 = 4250 values; entry 1500 by FFT -0.012604231811, by the sum -0.012604231811
3600 unknowns, 17760 stored entries (0.14% of 12960000), 227524 bytes against 103680000 dense
conjugate gradient: 454 iterations plain, 195 with the Jacobi scaling; largest error of the solution 3.25e-09
```

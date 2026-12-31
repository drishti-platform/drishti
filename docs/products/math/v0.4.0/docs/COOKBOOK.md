---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Cookbook: twenty short recipes"
needs: math-core 0.1.0
runs-as-test: java/math-examples (Cookbook), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Cookbook

Twenty short recipes for jobs that come up again and again. Each is a region of `java/math-examples/.../Cookbook.java`; the output at the end is what the
class prints, one line per recipe (the line number is the recipe number), and `DocsExamplesTest` compares both with this page. The inputs are generated
with fixed seeds, so every number is reproducible. Recipes 1 to 4 use the same 1000 scenarios of profit and loss (`pnl`, mean about 2,000, standard
deviation about 20,000). To pick a function for a job that is not here, see [choosing the right function](guide/CHOOSING.md); for the traps, see
[pitfalls and memory](guide/PITFALLS.md). `out` is the page's output writer.

Imports follow the package layout of the code: `core`, `memory`, `linalg`, `stats.descriptive`, `stats.regression`,
`stats.series`, `stats.sketch`, `stats.robust`, `stats.multivariate`, `stats.distribution`, `special`, `interp`, `optim`, `random`, `sim`.

## 1. Add a very long column accurately

`Reduce.sum` uses the library's fixed-block pairwise order, so the error grows like `log n` rather than `n`, and the answer is the same bits on a heap array, a direct buffer or a mapped file. A plain loop that starts with a huge value loses the small ones one by one (here 0.05 in the last digits). Line 01 of the output. See [Numerics part 1, section 3](guide/NUMERICS.md).

<!-- include: Cookbook#r01 -->
```java
double[] parts = new double[2_000_000];
Arrays.fill(parts, 0.1);
parts[0] = 1e9; // one huge value ahead of two million small ones
double naive = 0;
for (double d : parts) {
    naive += d;
}
out.printf("01 plain loop %.4f, Reduce.sum %.4f, exact %.4f%n", naive, Reduce.sum(Vec.of(parts)), 1e9 + 1_999_999 * 0.1);
```

## 2. The k worst (or best) items without a full sort

`Sorting.topK` returns the indices, ties resolved by the lower index, in O(n log k). Use it for the worst scenarios, the largest positions or the closest matches. Line 02.

<!-- include: Cookbook#r02 -->
```java
int[] worst = Sorting.topK(pnl, 3, false);
out.printf("02 three worst scenarios: %d (%.0f), %d (%.0f), %d (%.0f)%n", worst[0], pnl.get(worst[0]), worst[1], pnl.get(worst[1]), worst[2],
        pnl.get(worst[2]));
```

## 3. Median and a quantile, and which rule

The nine Hyndman-Fan rules differ in how they interpolate between order statistics: R7 (the default of R, NumPy and Excel's `PERCENTILE.INC`) interpolates, R1 takes an actual observation (the choice of a historical VaR that must be a real scenario). Say which one you used. Line 03; [Statistics part 1, section 2](guide/STATISTICS.md).

<!-- include: Cookbook#r03 -->
```java
out.printf("03 median %.0f, 5%% quantile %.0f (R7), %.0f (R1)%n", Quantiles.median(pnl), Quantiles.quantile(pnl, 0.05, QuantileRule.R7),
        Quantiles.quantile(pnl, 0.05, QuantileRule.R1));
```

## 4. A tail quantile and the mean of the smallest values

`Quantiles.quantile` with a rule gives the 1% point of a sample; the mean of the `k = ceil(0.01 n)` smallest values (`Sorting.topK`) is the tail average. The numbers in the output are for 1000 values, so `k` is exactly 10. Finance measures built on these are Drishti Quant's (drishti-risk `docs/quant/README.md`). Line 04.

<!-- include: Cookbook#r04 -->
```java
int k = (int) Math.ceil(0.01 * pnl.length());
double smallest = 0;
for (int i : Sorting.topK(pnl, k, false)) {
    smallest += pnl.get(i);
}
out.printf("04 1%% quantile %.0f (R7), mean of the %d smallest %.0f%n", Quantiles.quantile(pnl, 0.01, QuantileRule.R7), k, smallest / k);
```

## 5. Rolling volatility

`Series.rollingVariance(x, w, ddof)` returns `n - w + 1` windows (no padding): window `i` covers values `i` to `i + w - 1`, so align it to the end of its window when you attach it to dates. Line 05.

<!-- include: Cookbook#r05 -->
```java
double[] roll = Series.rollingVariance(pnl, 20, 1);
out.printf("05 %d windows of 20 from %d values; standard deviation of the first %.0f, of the last %.0f%n", roll.length, pnlData.length, Math.sqrt(roll[0]),
        Math.sqrt(roll[roll.length - 1]));
```

## 6. An exponentially weighted volatility

`ewmaVariance(returns, lambda, initial)`: `h_t = lambda h_{t-1} + (1 - lambda) r_{t-1}^2`; give NaN for `initial` to start from the first squared return. The output has `n + 1` values, the last being the forecast for the next period. Line 06.

<!-- include: Cookbook#r06 -->
```java
double[] ew = Series.ewmaVariance(pnl, 0.94, Double.NaN);
out.printf("06 EWMA(0.94) volatility after %d values: %.0f (plain standard deviation %.0f)%n", pnlData.length, Math.sqrt(ew[ew.length - 1]), Moments.stdDev(pnl, 1));
```

## 7. A correlation matrix and its Cholesky factor

`Covariance.correlationMatrix` takes an observations-by-variables `Mat`; the factor `L` with `L L^T = R` is what turns independent normals into correlated ones. If Cholesky refuses the matrix, repair it first ([Tutorial 3](tutorials/03-repair-and-factor.md)). Line 07.

<!-- include: Cookbook#r07 -->
```java
double[] ab = new double[3 * 400];
for (int i = 0; i < 400; i++) {
    double z1 = gen.nextGaussian();
    double z2 = gen.nextGaussian();
    ab[3 * i] = z1;
    ab[3 * i + 1] = 0.6 * z1 + 0.8 * z2;
    ab[3 * i + 2] = -0.3 * z1 + 0.2 * z2 + 0.9 * gen.nextGaussian();
}
Mat corr = Covariance.correlationMatrix(Mat.rowMajor(ab, 400, 3));
Mat low = Decompose.cholesky(corr).l();
out.printf("07 correlations %.3f %.3f %.3f; Cholesky first column %.3f %.3f %.3f%n", corr.get(0, 1), corr.get(0, 2), corr.get(1, 2), low.get(0, 0),
        low.get(1, 0), low.get(2, 0));
```

## 8. Correlated normal draws

`Draws.multivariateNormal(stream, mean, lower, count)` uses one stream (`Philox4x32(seed)`), so the draws are reproducible and independent of thread count. The sample correlation of 20,000 draws matches the target to about 0.01, as sampling error says it should (1/sqrt(n) = 0.007). Line 08.

<!-- include: Cookbook#r08 -->
```java
Mat draws = Draws.multivariateNormal(new Philox4x32(8), Vec.of(0, 0, 0), low, 20_000);
out.printf("08 sample correlation of 20000 draws, first pair %.3f (target %.3f)%n", Covariance.correlation(draws.col(0), draws.col(1)), corr.get(0, 1));
```

## 9. Solve a linear system

`Decompose.solve` is LU with partial pivoting; use it for one right-hand side. For several, factor once with `Decompose.lu` and reuse it; for a symmetric positive definite matrix prefer `cholesky`. Line 09.

<!-- include: Cookbook#r09 -->
```java
double[] sol = Decompose.solve(Mat.ofRows(new double[] {2, 1, 1}, new double[] {1, 3, 2}, new double[] {1, 0, 0}), Vec.of(4, 5, 6));
out.printf("09 solution %.4f %.4f %.4f%n", sol[0], sol[1], sol[2]);
```

## 10. Fit a line with standard errors

`Regression.ols(x, y, intercept)` with the regressors as columns of a `Mat` returns coefficients, standard errors, t statistics and R squared. Here the true values are 3 and 0.5. Line 10; [Statistics part 3](guide/STATISTICS-3.md).

<!-- include: Cookbook#r10 -->
```java
double[] xs = new double[200];
double[] ys = new double[200];
for (int i = 0; i < 200; i++) {
    xs[i] = i / 20.0;
    ys[i] = 3 + 0.5 * xs[i] + gen.nextGaussian();
}
RegressionFit line = Regression.ols(Mat.rowMajor(xs, 200, 1), Vec.of(ys), true);
out.printf("10 intercept %.3f (se %.3f), slope %.3f (se %.3f), R squared %.3f%n", line.coefficients()[0], line.standardErrors()[0], line.coefficients()[1],
        line.standardErrors()[1], line.rSquared());
```

## 11. Interpolate a curve of nodes

`MONOTONE_CUBIC` never overshoots between nodes (a rate curve that rises stays rising); `Extrapolation.FLAT` holds the last value beyond the nodes, which is a convention you must choose on purpose. Line 11; see [Applied maths](guide/APPLIED.md).

<!-- include: Cookbook#r11 -->
```java
Curve zero = Interpolate.curve(Vec.of(0.25, 1, 2, 5, 10), Vec.of(0.031, 0.034, 0.036, 0.040, 0.043), InterpolationKind.MONOTONE_CUBIC, Extrapolation.FLAT);
out.printf("11 rate at 3 years %.5f, at 7 years %.5f, at 30 years (flat) %.5f%n", zero.value(3), zero.value(7), zero.value(30));
```

## 12. Find where a function crosses a level

`Optimise.findRoot(f, a, b, tol)` is Brent's method and needs `f(a)` and `f(b)` of opposite sign (otherwise it fails in words rather than guessing). The closed form is printed beside it. Line 12.

<!-- include: Cookbook#r12 -->
```java
RootResult breakEven = Optimise.findRoot(x -> 1000 * Math.exp(-0.05 * x) - 600, 0, 20, 1e-12);
out.printf("12 the value falls to 600 after %.6f years (closed form %.6f), converged %b%n", breakEven.root(), Math.log(1000.0 / 600) / 0.05, breakEven.converged());
```

## 13. Minimise a function without derivatives

`nelderMead` for a few parameters and a noisy or non-smooth objective; use `lbfgs` with a gradient when you have one, `levenbergMarquardt` for a sum of squared residuals. Line 13.

<!-- include: Cookbook#r13 -->
```java
MinResult bowl = Optimise.nelderMead(p -> Math.pow(p[0] - 1, 2) + 10 * Math.pow(p[1] + 2, 2) + 3, new double[] {0, 0}, NelderMeadOptions.defaults());
out.printf("13 minimum %.4f at (%.4f, %.4f)%n", bowl.value(), bowl.x()[0], bowl.x()[1]);
```

## 14. Count distinct values in a huge column

`Sketches.distinctCount(span, precision)` uses 2^precision registers (about 16 KiB at 14) whatever the column length, with a relative error about 1.04 / sqrt(2^precision) = 0.8%. Here 49,976 against 50,000. Line 14.

<!-- include: Cookbook#r14 -->
```java
double[] ids = new double[200_000];
for (int i = 0; i < ids.length; i++) {
    ids[i] = (i * 7919L) % 50_000; // 200000 trade rows over 50000 distinct ids
}
out.printf("14 distinct ids (HyperLogLog, precision 14): %.0f of 50000%n", Sketches.distinctCount(Span.ofArrays(ids), 14));
```

## 15. An approximate quantile in a single pass

The KLL sketch keeps about 3k values (600 at k = 200) and a rank error of about 0.8%: its answer is the value of *some* point near the 99% rank, and in a thin tail such a rank error is a large difference in value, as the line shows. Use it for medians and for streams; use the exact `Quantiles.quantileOfSpan` (32 KiB of heap) when the tail matters. Line 15.

<!-- include: Cookbook#r15 -->
```java
double approx = Sketches.kllQuantile(Span.ofArrays(pnlData), 0.99, 200);
int below = 0;
for (double d : pnlData) {
    below += d <= approx ? 1 : 0;
}
out.printf("15 KLL 99%% quantile %.0f against exact %.0f; the sketch's value is really the %.1f%% point (rank error 0.8%% allowed)%n", approx,
        Quantiles.quantile(pnl, 0.99, QuantileRule.R7), 100.0 * below / pnlData.length);
```

## 16. Clip extreme values

`Robust.winsorise(x, p)` replaces the lowest and highest `p` fraction by the nearest retained value; it keeps the count (unlike trimming), which suits ratios. Line 16.

<!-- include: Cookbook#r16 -->
```java
double[] clipped = Robust.winsorise(pnl, 0.01);
out.printf("16 range before %.0f to %.0f, after winsorising 1%% each side %.0f to %.0f%n", Reduce.min(pnl), Reduce.max(pnl), Reduce.min(Vec.of(clipped)),
        Reduce.max(Vec.of(clipped)));
```

## 17. A bootstrap standard error

`Simulate.resample(data, stream, count, blockLength)`: block length 1 for independent data, longer to keep serial correlation. Resampling 300 times reproduces the textbook `sd / sqrt(n)`; its worth is for statistics that have no formula (a VaR, a quantile). Line 17.

<!-- include: Cookbook#r17 -->
```java
double[] means = new double[300];
Philox4x32 boot = new Philox4x32(17, 1);
for (int b = 0; b < means.length; b++) {
    means[b] = Moments.mean(Vec.of(Simulate.resample(pnl, boot, pnlData.length, 1)));
}
out.printf("17 mean %.0f; bootstrap standard error %.0f (formula %.0f)%n", Moments.mean(pnl), Moments.stdDev(Vec.of(means), 1),
        Moments.stdDev(pnl, 1) / Math.sqrt(pnlData.length));
```

## 18. A normal probability and its inverse

`Special.normalCdf`, `normalQuantile` and `erfc` (accurate far in the tail, where `1 - erf` would be zero). Line 18.

<!-- include: Cookbook#r18 -->
```java
out.printf("18 P(Z <= -2.326) = %.5f; the 97.5%% point is %.5f; erfc(1) = %.6f%n", Special.normalCdf(-2.326), Special.normalQuantile(0.975), Special.erfc(1));
```

## 19. How many factors drive a set of rates

`Pca.fit(data, standardise)` returns `explainedRatio` in descending order; pass `true` to work on correlations when the series have different units. Line 19.

<!-- include: Cookbook#r19 -->
```java
double[] rates = new double[300 * 3];
for (int i = 0; i < 300; i++) {
    double level = gen.nextGaussian();
    for (int j = 0; j < 3; j++) {
        rates[3 * i + j] = level + (j - 1) * 0.3 * gen.nextGaussian();
    }
}
double[] share = Pca.fit(Mat.rowMajor(rates, 300, 3), false).explainedRatio();
out.printf("19 share of variance: %.3f %.3f %.3f%n", share[0], share[1], share[2]);
```

## 20. Skewness and kurtosis, and the bias forms

`Bias.SAMPLE` is the adjusted estimator (Excel's `SKEW` and `KURT`); `Bias.POPULATION` the plain moment ratio. They differ by under 1% at n = 500 and by a lot at n = 10. A lognormal with sigma 0.8 has skewness 3.7 and excess kurtosis 24 (the sample values are near). Line 20.

<!-- include: Cookbook#r20 -->
```java
double[] skewed = new double[500];
for (int i = 0; i < skewed.length; i++) {
    skewed[i] = Math.exp(0.8 * gen.nextGaussian());
}
out.printf("20 skewness %.3f (population %.3f), excess kurtosis %.3f%n", Moments.skewness(Vec.of(skewed), Bias.SAMPLE),
        Moments.skewness(Vec.of(skewed), Bias.POPULATION), Moments.excessKurtosis(Vec.of(skewed), Bias.SAMPLE));
```

## The whole output

<!-- output: Cookbook -->
```text
01 plain loop 1000199999.9477, Reduce.sum 1000199999.9000, exact 1000199999.9000
02 three worst scenarios: 400 (-57046), 206 (-53810), 33 (-53656)
03 median 2161, 5% quantile -29711 (R7), -29736 (R1)
04 1% quantile -45351 (R7), mean of the 10 smallest -50501
05 981 windows of 20 from 1000 values; standard deviation of the first 18340, of the last 18354
06 EWMA(0.94) volatility after 1000 values: 19858 (plain standard deviation 19781)
07 correlations 0.550 -0.402 -0.073; Cholesky first column 1.000 0.550 -0.402
08 sample correlation of 20000 draws, first pair 0.548 (target 0.550)
09 solution 6.0000 15.0000 -23.0000
10 intercept 3.262 (se 0.144), slope 0.474 (se 0.025), R squared 0.643
11 rate at 3 years 0.03758, at 7 years 0.04160, at 30 years (flat) 0.04300
12 the value falls to 600 after 10.216512 years (closed form 10.216512), converged true
13 minimum 3.0000 at (1.0000, -2.0000)
14 distinct ids (HyperLogLog, precision 14): 49976 of 50000
15 KLL 99% quantile 52521 against exact 46025; the sketch's value is really the 99.4% point (rank error 0.8% allowed)
16 range before -57046 to 58337, after winsorising 1% each side -45333 to 45984
17 mean 2642; bootstrap standard error 606 (formula 626)
18 P(Z <= -2.326) = 0.01001; the 97.5% point is 1.95996; erfc(1) = 0.157299
19 share of variance: 0.960 0.030 0.010
20 skewness 3.739 (population 3.727), excess kurtosis 24.579
```

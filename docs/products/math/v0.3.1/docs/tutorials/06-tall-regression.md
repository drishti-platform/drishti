---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 6: regression on tall data, robust fits, principal components and time series"
needs: math-core 0.1.0
runs-as-test: java/math-examples (TallRegression), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 6: regression on tall data, robust fits, principal components and time series

Every block of code on this page is a region of `java/math-examples/.../TallRegression.java`, and the output block at the end is exactly what
that class prints; the module's tests compare the page with the code. `out` is the page's output writer, `gen` a `Philox4x32` stream and `normal(gen)`
a standard normal draw (Box-Muller, in the class). Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

The maths, algorithms, accuracy and cost of every function used here are in [the statistics guide, part 3](../guide/STATISTICS-3.md); the
signatures are in the [reference](../reference/README.md).

## 1. A regression on rows that do not fit

A `RegressionAccumulator` is the shape every streaming statistic of the library has: `add` a chunk, `merge` another accumulator, read `result()`. Rows
arrive as `p + 1` numbers (the regressors, then the response) in chunks of any length; the state is the table of centred cross-products of the
`p + 1` columns, `16` numbers here, however many rows pass through. The first regressor sits near 100 with spread 5, the situation that spoils
normal equations built from raw sums `X'X`; centring about the data keeps the digits. The coefficients should be about `3, 0.02, -1.5, 0.8`, and the
two halves of the data, accumulated separately and merged, give the same answer as the whole.

<!-- include: TallRegression#tall -->
```java
int rows = 60_000; // a stand-in for a table that does not fit: the rows are made and consumed 5000 at a time
int chunkRows = 5_000;
Philox4x32 gen = new Philox4x32(2026, 6);
RegressionAccumulator whole = new RegressionAccumulator(3, true);
RegressionAccumulator firstHalf = new RegressionAccumulator(3, true);
RegressionAccumulator secondHalf = new RegressionAccumulator(3, true);
double[] chunk = new double[chunkRows * 4]; // x1, x2, x3, y per row
for (int done = 0; done < rows; done += chunkRows) {
    for (int i = 0; i < chunkRows; i++) {
        double x1 = 100 + 5 * normal(gen); // a large level: the cross-products are centred, so it costs no digits
        double x2 = normal(gen);
        double x3 = 0.5 * x1 / 100 + normal(gen);
        chunk[4 * i] = x1;
        chunk[4 * i + 1] = x2;
        chunk[4 * i + 2] = x3;
        chunk[4 * i + 3] = 3 + 0.02 * x1 - 1.5 * x2 + 0.8 * x3 + 0.5 * normal(gen);
    }
    whole.add(Vec.of(chunk));
    (done < rows / 2 ? firstHalf : secondHalf).add(Vec.of(chunk));
}
RegressionFit fit = whole.result();
out.printf("%d rows, intercept %.4f (se %.4f), slopes %.4f, %.4f, %.4f%n", fit.observations(), fit.coefficients()[0], fit.standardErrors()[0],
        fit.coefficients()[1], fit.coefficients()[2], fit.coefficients()[3]);
out.printf("R squared %.4f, residual standard error %.4f, t statistic of x2 %.1f%n", fit.rSquared(), Math.sqrt(fit.residualVariance()), fit.tStatistics()[2]);
firstHalf.merge(secondHalf);
out.printf("two halves merged give the same slope to 1e-12: %b%n", Math.abs(firstHalf.result().coefficients()[2] - fit.coefficients()[2]) < 1e-12);
```

## 2. In memory: ordinary and ridge

When the table fits, `Regression.ols` uses Householder QR on the design matrix, never forming `X'X`, so a nearly collinear design (the third regressor is built from
the first) costs half the digits instead of all of them. Ridge adds a penalty `lambda` on the sum of squared slopes (the intercept is left alone) and is computed from
the SVD of the centred regressors; the slopes shrink towards zero, most for the directions the data pin down least.

<!-- include: TallRegression#inmemory -->
```java
double[] sample = new double[400 * 3];
double[] y = new double[400];
for (int i = 0; i < 400; i++) {
    sample[3 * i] = normal(gen);
    sample[3 * i + 1] = normal(gen);
    sample[3 * i + 2] = normal(gen) + 0.9 * sample[3 * i];
    y[i] = 1 + 2 * sample[3 * i] - sample[3 * i + 1] + 0.5 * sample[3 * i + 2] + 0.3 * normal(gen);
}
Mat x = Mat.rowMajor(sample, 400, 3);
RegressionFit ols = Regression.ols(x, Vec.of(y), true);
RegressionFit ridge = Regression.ridge(x, Vec.of(y), 50.0, true);
out.printf("OLS   slopes %.4f %.4f %.4f%n", ols.coefficients()[1], ols.coefficients()[2], ols.coefficients()[3]);
out.printf("ridge slopes %.4f %.4f %.4f (shrunk towards zero, intercept not penalised)%n", ridge.coefficients()[1], ridge.coefficients()[2], ridge.coefficients()[3]);
```

## 3. When some responses are wrong

Five percent of the responses are moved by 40. Least squares is dragged towards them (its intercept is off by 2); Huber regression downweights residuals
beyond `1.345` robust standard deviations and ends close to the truth. `Robust.theilSen` takes the median of all pairwise slopes, which no single wild
value can move, and the trimmed mean and Huber location do the same for a single column.

<!-- include: TallRegression#robust -->
```java
double[] dirty = y.clone();
for (int i = 0; i < 20; i++) {
    dirty[i] += 40; // five percent of the responses are wrong by a large amount
}
RegressionFit olsDirty = Regression.ols(x, Vec.of(dirty), true);
RegressionFit huber = Regression.huber(x, Vec.of(dirty), 1.345, true);
out.printf("true intercept 1, slope 2: OLS %.3f, %.3f; Huber %.3f, %.3f%n", olsDirty.coefficients()[0], olsDirty.coefficients()[1],
        huber.coefficients()[0], huber.coefficients()[1]);
double[] line = new double[200];
double[] t = new double[200];
for (int i = 0; i < 200; i++) {
    t[i] = i * 0.05;
    line[i] = 4 + 1.5 * t[i] + 0.2 * normal(gen) + (i % 10 == 0 ? 25 : 0);
}
Line ts = Robust.theilSen(Vec.of(t), Vec.of(line));
RegressionFit olsLine = Regression.ols(Mat.rowMajor(t, 200, 1), Vec.of(line), true);
out.printf("slope (true 1.5): Theil-Sen %.3f, OLS %.3f; scaled median absolute deviation of the data %.3f%n", ts.slope(), olsLine.coefficients()[1],
        Robust.mad(Vec.of(line), true));
out.printf("mean %.3f, 10%% trimmed mean %.3f, Huber location %.3f of the same values%n", com.ash.drishtiplatform.math.stats.descriptive.Moments.mean(Vec.of(line)),
        Robust.trimmedMean(Vec.of(line), 0.1), Robust.huberLocation(Vec.of(line), 1.345));
```

## 4. Principal components

Four rates are driven by a level factor, a slope factor and noise. The first component is the parallel shift (equal weights, sign fixed so the largest entry is
positive) and carries 97 percent of the variance; two components carry 99.9 percent. `Pca.fit` takes the SVD of the centred data matrix; for streamed data,
`CovarianceAccumulator` summarises the rows and `Pca.ofCovariance` reads the components from the summary: the variances agree.

<!-- include: TallRegression#pca -->
```java
int n = 5000;
double[] data = new double[n * 4];
for (int i = 0; i < n; i++) {
    double level = normal(gen);
    double slope = 0.4 * normal(gen);
    for (int j = 0; j < 4; j++) { // four rates driven by a level and a slope factor, plus noise
        data[4 * i + j] = 0.03 + 0.01 * level + 0.004 * slope * (j - 1.5) + 0.0005 * normal(gen);
    }
}
Mat rates = Mat.rowMajor(data, n, 4);
PcaResult pca = Pca.fit(rates, false);
out.printf("explained: %.3f %.3f %.3f %.3f; two components carry %.4f%n", pca.explainedRatio()[0], pca.explainedRatio()[1], pca.explainedRatio()[2],
        pca.explainedRatio()[3], pca.explainedRatio()[0] + pca.explainedRatio()[1]);
out.printf("first component %.3f %.3f %.3f %.3f (a parallel shift)%n", pca.components().get(0, 0), pca.components().get(1, 0), pca.components().get(2, 0),
        pca.components().get(3, 0));
CovarianceAccumulator acc = new CovarianceAccumulator(4);
acc.add(Span.ofArrays(data)); // the same analysis from streamed cross-products
out.printf("same first variance from the covariance summary: %b%n", Math.abs(Pca.ofCovariance(acc.result(), false).variances()[0] - pca.variances()[0]) < 1e-12);
```

## 5. Time series: autocorrelation, GARCH and EWMA

Returns with volatility clustering have no linear dependence (lag-1 autocorrelation of the returns is near 0.035) but their squares do (0.18). `Garch.fit` recovers
the generating `omega = 0.0001, alpha = 0.1, beta = 0.85` to within the sampling error of 1500 returns (alpha and beta are individually uncertain by several hundredths
and strongly negatively correlated; their sum, the persistence, is better determined), and the long-run volatility to within 10 percent. The next-day volatility forecast of the fitted model and the exponentially weighted one with decay 0.94 are close.

<!-- include: TallRegression#series -->
```java
int days = 1500;
double[] ret = new double[days];
double h = 0.0001 / (1 - 0.1 - 0.85);
for (int i = 0; i < days; i++) {
    ret[i] = Math.sqrt(h) * normal(gen);
    h = 0.0001 + 0.1 * ret[i] * ret[i] + 0.85 * h;
}
double[] sq = new double[days];
for (int i = 0; i < days; i++) {
    sq[i] = ret[i] * ret[i];
}
out.printf("autocorrelation at lag 1: returns %.3f, squared returns %.3f%n", Series.autocorrelation(Vec.of(ret), 1)[1], Series.autocorrelation(Vec.of(sq), 1)[1]);
GarchFit g = Garch.fit(Vec.of(ret));
out.printf("GARCH(1,1): alpha %.3f, beta %.3f, persistence %.3f, long-run volatility %.4f (true 0.0447), converged %b%n", g.alpha(), g.beta(),
        g.persistence(), Math.sqrt(g.unconditionalVariance()), g.converged());
double[] ewma = Series.ewmaVariance(Vec.of(ret), 0.94, Double.NaN);
double[] garchVar = g.variances(Vec.of(ret));
out.printf("next-day volatility: GARCH %.4f, EWMA(0.94) %.4f%n", Math.sqrt(garchVar[days]), Math.sqrt(ewma[days]));
```

## The whole output

<!-- output: TallRegression -->
```text
60000 rows, intercept 2.8997 (se 0.0408), slopes 0.0210, -1.4995, 0.7972
R squared 0.9212, residual standard error 0.5003, t statistic of x2 -734.8
two halves merged give the same slope to 1e-12: true
OLS   slopes 2.0151 -1.0167 0.4933
ridge slopes 1.7067 -0.8855 0.5966 (shrunk towards zero, intercept not penalised)
true intercept 1, slope 2: OLS 3.041, 1.884; Huber 1.077, 2.005
slope (true 1.5): Theil-Sen 1.502, OLS 1.434; scaled median absolute deviation of the data 6.162
mean 13.974, 10% trimmed mean 12.357, Huber location 12.438 of the same values
explained: 0.968 0.031 0.001 0.001; two components carry 0.9988
first component 0.497 0.499 0.501 0.503 (a parallel shift)
same first variance from the covariance summary: true
autocorrelation at lag 1: returns 0.035, squared returns 0.179
GARCH(1,1): alpha 0.127, beta 0.781, persistence 0.908, long-run volatility 0.0475 (true 0.0447), converged true
next-day volatility: GARCH 0.0621, EWMA(0.94) 0.0565
```

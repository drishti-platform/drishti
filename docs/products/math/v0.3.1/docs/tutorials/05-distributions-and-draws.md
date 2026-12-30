---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 5: special functions, distributions, random streams, Sobol points, correlated draws and tests"
needs: math-core 0.1.0
runs-as-test: java/math-examples (DistributionsAndDraws), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 5: special functions, distributions, random streams, Sobol points, correlated draws and tests

Every block of code on this page is a region of `java/math-examples/.../DistributionsAndDraws.java`, and the output block at the end is
exactly what that class prints; the module's tests compare the page with the code. `out` is the page's output writer. Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

The maths, algorithms, accuracy and cost of every function used here are in [the statistics guide, part 2](../guide/STATISTICS-2.md); the
signatures are in the [reference](../reference/README.md).

## 1. Special functions with the digits where they matter

`Special` holds the functions the distributions are built from. The point is where they stay accurate: `erfc(5)` is `1.5e-12`, and computing it as `1 - erf(5)`
leaves only four correct digits (the line prints both). `normalQuantile` is the inverse of the normal cumulative distribution, the number behind every
normal VaR multiplier; `regularizedGammaQ(k/2, x/2)` is the survival function of the chi-squared distribution with `k` degrees of freedom.

<!-- include: DistributionsAndDraws#special -->
```java
out.printf("Gamma(1/2) = %.12f (sqrt(pi) = %.12f)%n", Special.gamma(0.5), Math.sqrt(Math.PI));
out.printf("erfc(5) = %.6e, 1 - erf(5) = %.6e (the second has lost its digits)%n", Special.erfc(5), 1 - Special.erf(5));
out.printf("99%% and 99.9%% normal quantiles: %.6f and %.6f%n", Special.normalQuantile(0.99), Special.normalQuantile(0.999));
out.printf("P(chi-squared with 10 degrees of freedom > 18.307) = %.6f%n", Special.regularizedGammaQ(5, 18.307 / 2));
```

## 2. Distributions

`Distributions.studentT(4)` and the other factories return a `Distribution` with `pdf`, `cdf`, `survival`, `quantile`, `mean`, `variance`. A fat-tailed distribution
puts its 99.9% point more than twice as far out as the normal one: this is the arithmetic behind "the normal VaR is too small". The generalised Pareto distribution is the
model of the excesses over a high threshold; `survival` is accurate where the cdf is close to 1. The binomial distribution answers the backtesting question: how many exceptions are
normal in 250 days at a 99% VaR.

<!-- include: DistributionsAndDraws#distributions -->
```java
Distribution t4 = Distributions.studentT(4);
Distribution normal = Distributions.normal(0, 1);
out.printf("99.9%% quantile: normal %.4f, Student t(4) %.4f, ratio %.3f%n", normal.quantile(0.999), t4.quantile(0.999),
        t4.quantile(0.999) / normal.quantile(0.999));
Distribution tail = Distributions.gpd(0, 0.8, 0.25); // excesses over a threshold, heavy tail
out.printf("generalised Pareto (xi = 0.25): 99%% excess %.4f, mean %.4f, P(excess > 10) = %.5f%n", tail.quantile(0.99), tail.mean(), tail.survival(10));
Distribution breaks = Distributions.binomial(250, 0.01);
out.printf("exceptions in 250 days at a 99%% VaR: mean %.2f, P(5 or more) = %.4f, 95%% limit %.0f%n", breaks.mean(), breaks.survival(4), breaks.quantile(0.95));
```

## 3. Reproducible streams

A random number is a function of a seed and a position. `Philox4x32` makes that literal: stream number `id` of a seed is `stream(id)`, and `seek(n)` jumps to position `n` in constant
time, so a parallel run that gives scenario block `b` the stream number `b` gives the same numbers on one thread or sixty-four. `Xoshiro256PlusPlus` is the cheaper sequential
generator; `nextStream()` hands out lanes `2^128` numbers apart.

<!-- include: DistributionsAndDraws#streams -->
```java
Philox4x32 left = new Philox4x32(2026, 0);
Philox4x32 right = left.stream(1);
long a = left.nextLong();
long b = right.nextLong();
Philox4x32 again = new Philox4x32(2026, 0);
again.seek(0);
out.printf("stream 0 and 1 differ: %b; stream 0 repeats: %b%n", a != b, again.nextLong() == a);
Philox4x32 third = new Philox4x32(2026, 0);
third.seek(1_000_000); // constant time, no draws are made on the way
out.printf("the millionth number of stream 0 is available at once: %b%n", third.nextLong() != 0);
Xoshiro256PlusPlus lane = new Xoshiro256PlusPlus(7);
Xoshiro256PlusPlus lane2 = lane.nextStream(); // 2^128 numbers apart, no overlap
out.printf("two xoshiro lanes start differently: %b%n", lane.nextLong() != lane2.nextLong());
```

## 4. Sobol points against pseudo-random numbers

The integral of the product of `(pi / 2) sin(pi x_j)` over the six-dimensional unit cube is exactly 1. With `2^14` points a pseudo-random estimate has a standard error of 0.0124; the Sobol
estimate is about six times closer than that standard error (the figure for the pseudo-random run is one draw from its error, so it can be close by luck; the Sobol figure is the same on every run).

<!-- include: DistributionsAndDraws#sobol -->
```java
int dim = 6;
int n = 1 << 14;
Sobol sobol = new Sobol(dim);
double[] point = new double[dim];
double qmc = 0;
for (int i = 0; i < n; i++) {
    sobol.next(point);
    qmc += integrand(point);
}
Philox4x32 pseudo = new Philox4x32(5);
double mc = 0;
for (int i = 0; i < n; i++) {
    for (int j = 0; j < dim; j++) {
        point[j] = pseudo.nextDouble();
    }
    mc += integrand(point);
}
out.printf("integral (true value 1): Sobol %.4f, pseudo-random %.4f, Monte Carlo standard error %.4f%n", qmc / n, mc / n,
        Math.sqrt(Math.pow(Math.PI * Math.PI / 8, dim) - 1) / Math.sqrt(n));
```

## 5. Correlated and fat-tailed draws

`Draws.multivariateNormal` takes the lower Cholesky factor of the covariance matrix; here volatilities of 20% and 30% with correlation 0.3. `multivariateT` gives the same dependence with fat tails: the
sample correlation is the same, but the largest move of the second variable in 50,000 draws is eleven times larger than for the normal draws.

<!-- include: DistributionsAndDraws#correlated -->
```java
Mat cov = Mat.ofRows(new double[] {0.04, 0.018}, new double[] {0.018, 0.09}); // volatilities 20% and 30%, correlation 0.3
Mat l = Decompose.cholesky(cov).l();
Mat draws = Draws.multivariateNormal(new Philox4x32(11), Vec.of(0, 0), l, 50_000);
Mat sample = Covariance.correlationMatrix(draws);
out.printf("50000 correlated draws: sample correlation %.3f (target 0.300)%n", sample.get(0, 1));
Mat fat = Draws.multivariateT(new Philox4x32(12), Vec.of(0, 0), l, 4, 50_000);
out.printf("same with 4 degrees of freedom: sample correlation %.3f, largest move %.2f against %.2f for normal draws%n",
        Covariance.correlationMatrix(fat).get(0, 1), maxAbs(fat.col(1)), maxAbs(draws.col(1)));
```

## 6. Tests

Draws from a Student t(3) distribution are not normal, and the Kolmogorov-Smirnov and Jarque-Bera tests say so (the Jarque-Bera statistic is so large that its p-value `exp(-JB/2)` underflows to 0). The Kupiec test asks whether 8 exceptions in 250 days are compatible with a 99% VaR: no, at the 5% level. The
t test reads the same draws' mean against zero.

<!-- include: DistributionsAndDraws#tests -->
```java
double[] pnl = new double[2000];
Distribution fatTail = Distributions.studentT(3);
Philox4x32 gen = new Philox4x32(99);
for (int i = 0; i < pnl.length; i++) {
    pnl[i] = fatTail.sample(gen);
}
TestResult ks = HypothesisTests.kolmogorovSmirnov(Vec.of(pnl), normal);
TestResult jb = HypothesisTests.jarqueBera(Vec.of(pnl));
out.printf("t(3) draws against the normal distribution: KS p = %.2e, Jarque-Bera p = %.2e%n", ks.pValue(), jb.pValue());
TestResult kupiec = HypothesisTests.kupiecProportionOfFailures(250, 8, 0.01);
out.printf("8 exceptions in 250 days at 99%%: LR %.3f, p %.4f, rejected at 5%%: %b%n", kupiec.statistic(), kupiec.pValue(), kupiec.rejects(0.05));
TestResult t = HypothesisTests.tTest(Vec.of(pnl), 0, Alternative.TWO_SIDED);
out.printf("mean of the draws against 0: t = %.3f with %.0f degrees of freedom, p = %.3f%n", t.statistic(), t.degreesOfFreedom(), t.pValue());
```

## The whole output

<!-- output: DistributionsAndDraws -->
```text
Gamma(1/2) = 1.772453850906 (sqrt(pi) = 1.772453850906)
erfc(5) = 1.537460e-12, 1 - erf(5) = 1.537437e-12 (the second has lost its digits)
99% and 99.9% normal quantiles: 2.326348 and 3.090232
P(chi-squared with 10 degrees of freedom > 18.307) = 0.050001
99.9% quantile: normal 3.0902, Student t(4) 7.1732, ratio 2.321
generalised Pareto (xi = 0.25): 99% excess 6.9193, mean 1.0667, P(excess > 10) = 0.00345
exceptions in 250 days at a 99% VaR: mean 2.50, P(5 or more) = 0.1078, 95% limit 5
stream 0 and 1 differ: true; stream 0 repeats: true
the millionth number of stream 0 is available at once: true
two xoshiro lanes start differently: true
integral (true value 1): Sobol 1.0019, pseudo-random 0.9924, Monte Carlo standard error 0.0124
50000 correlated draws: sample correlation 0.302 (target 0.300)
same with 4 degrees of freedom: sample correlation 0.299, largest move 13.85 against 1.25 for normal draws
t(3) draws against the normal distribution: KS p = 7.23e-06, Jarque-Bera p = 0.00e+00
8 exceptions in 250 days at 99%: LR 7.734, p 0.0054, rejected at 5%: true
mean of the draws against 0: t = 1.793 with 1999 degrees of freedom, p = 0.073
```

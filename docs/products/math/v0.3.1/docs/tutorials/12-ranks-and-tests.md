---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 12: ranks, rank correlation and the hypothesis tests on a profit-and-loss series"
needs: math-core 0.1.0
runs-as-test: java/math-examples (RanksAndTests), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 12: ranks and the tests

[Tutorial 5](05-distributions-and-draws.md) shows one test of each kind on the way to something else. This one is about *reading* the tests: what each null
hypothesis is, what the printed p value does and does not say, and which test to reach for. The formulas and accuracy of every test are in
[Statistics, part 2](../guide/STATISTICS-2.md) (section 3); the ranks are in [part 1](../guide/STATISTICS.md) (section 3). Every block of code is a region of
`java/math-examples/.../RanksAndTests.java`, and the output block at the end is what that class prints. `out` is the page's output writer. Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

A test returns a `TestResult`: the statistic, the p value, the degrees of freedom (NaN when the test has none) and `rejects(significance)`. The p value is the
probability, **if the null hypothesis were true**, of a statistic at least as extreme as the one seen. It is not the probability that the null is true.

## 1. Ranks, ties and Spearman

The rank of a value is its position in the sorted order, 1 for the smallest. Equal values need a rule: `AVERAGE` (the default of statistics: the three 20s share
positions 2, 3 and 4 and each gets 3), `MIN` (competition ranking: 2), `MAX` (4), and `ORDINAL` (distinct ranks in the order of appearance: 2, 3, 4). Spearman's
correlation is the Pearson correlation of the average ranks, so it measures *monotone* association and ignores the shape of the relation and the size of
outliers. The example is a perfect monotone relation `y = exp(x)` with one wild value: Pearson says 0.23 (the wild value and the curvature dominate), Spearman says 1.0000
(every rank is in order). Use Spearman when you care about ordering (do larger exposures go with larger losses?), Pearson when you care about linear
scale (a hedge ratio). NaN is refused for ranks in words, since a hole has no position. Cost: O(n log n), memory O(n).

<!-- include: RanksAndTests#ranks -->
```java
Vec v = Vec.of(30, 10, 20, 20, 40, 20);
for (TieRule rule : TieRule.values()) {
    out.println(rule + ": " + Arrays.toString(Ranks.rank(v, rule)));
}
double[] x = new double[100];
double[] y = new double[100];
for (int i = 0; i < 100; i++) {
    x[i] = 0.05 * (i + 1);
    y[i] = Math.exp(x[i]); // a perfect monotone relation that is far from a line
}
y[99] = 5000; // and one wild value
out.printf("Pearson %.4f, Spearman %.4f%n", Covariance.correlation(Vec.of(x), Vec.of(y)), Ranks.spearman(Vec.of(x), Vec.of(y)));
```

## 2. Is the mean different from zero? Is one desk better than another?

`tTest` tests a mean against a value (`mu0`) with `n - 1` degrees of freedom; `welchTTest` compares two means without assuming equal variances, with the
Welch-Satterthwaite degrees of freedom (91.8 here, not 118: the variances differ). The alternative says what you are looking for: `TWO_SIDED` (different),
`GREATER`, `LESS`; choose it **before** looking at the data, since a one-sided p value is half of the two-sided one and choosing after the fact doubles
your false positives.

Desk A earns 0.4 a day on a standard deviation of 2, so its true mean is about 1.5 standard errors (2 / sqrt(60) = 0.26) above zero, and the sixty days we have measured it at 0.530:
t = 1.84, p = 0.07, which does *not* reject at 5%. This is the usual disappointment of a real effect on a short history: 60 days cannot tell a Sharpe ratio of
about 3 per year from luck at 5%. The second test, A against B with the one-sided alternative that A is larger, gets p = 0.38, no evidence either way, because B
is noisier. **Not rejecting is not confirming**: the test says the data are compatible with the null, not that the null holds.

<!-- include: RanksAndTests#means -->
```java
double[] a = new double[60];
double[] b = new double[60];
for (int i = 0; i < 60; i++) {
    a[i] = 0.4 + 2.0 * gen.nextGaussian(); // a desk that earns 0.4 a day on a standard deviation of 2
    b[i] = 0.0 + 3.5 * gen.nextGaussian(); // a desk with no edge and more noise
}
TestResult t = HypothesisTests.tTest(Vec.of(a), 0.0, Alternative.TWO_SIDED);
out.printf("desk A: mean %.3f, t %.3f on %.0f degrees, p %.4f, rejects zero at 5%%: %b%n", Moments.mean(Vec.of(a)), t.statistic(),
        t.degreesOfFreedom(), t.pValue(), t.rejects(0.05));
TestResult w = HypothesisTests.welchTTest(Vec.of(a), Vec.of(b), Alternative.GREATER);
out.printf("A against B (A larger): t %.3f, %.1f degrees, p %.4f%n", w.statistic(), w.degreesOfFreedom(), w.pValue());
```

## 3. Is it normal? Is it the same distribution?

`jarqueBera` tests normality from the skewness and the excess kurtosis (statistic `n/6 (S^2 + K^2/4)`, chi-squared with 2 degrees of freedom under the null).
On 1000 normal numbers it gives 5.65 (p = 0.059: a borderline result by chance alone); on 1000 Student t(3) numbers, scaled to unit variance so that the
standard deviation hides nothing, it gives 5423 and a p value that underflows to zero. The Kolmogorov-Smirnov test measures the largest gap between the
empirical distribution and a *fully specified* reference (`Distributions.normal(0, 1)`); the same two samples give p = 0.25 and p = 4e-9. The two-sample
form compares two samples with each other: the calm and fat samples differ (p = 2e-5), and a plain shift of 0.3 in the calm sample is detected as well (p = 2e-8).

Three traps. (1) If you estimate the reference's parameters from the same sample, the KS p value is too large (the fit has already pulled the reference toward the
data): use the Lilliefors adjustment or compare against a reference fixed in advance. (2) With thousands of observations, every test rejects every real data
set for some trivial departure: look at *how much* (a QQ-plot, the kurtosis itself) before concluding. (3) The last line shows why a standard deviation is a poor
summary of tails: 0.962 for the t(3) sample (the true value is 1 but the sample variance of a distribution with infinite fourth moment converges slowly), against
a scaled MAD of 0.635; for such data, quantile-based measures are the right ones ([Tutorial 6](06-tall-regression.md), robust statistics).

<!-- include: RanksAndTests#shape -->
```java
double[] calm = new double[1000];
double[] fat = new double[1000];
for (int i = 0; i < 1000; i++) {
    calm[i] = gen.nextGaussian();
    fat[i] = Distributions.studentT(3).sample(gen) / Math.sqrt(3.0); // unit variance, heavy tails
}
out.printf("Jarque-Bera, normal sample: %.2f (p %.3f); Student t(3) sample: %.1f (p %.1e)%n", HypothesisTests.jarqueBera(Vec.of(calm)).statistic(),
        HypothesisTests.jarqueBera(Vec.of(calm)).pValue(), HypothesisTests.jarqueBera(Vec.of(fat)).statistic(),
        HypothesisTests.jarqueBera(Vec.of(fat)).pValue());
out.printf("Kolmogorov-Smirnov against N(0,1): normal p %.3f, t(3) p %.1e%n",
        HypothesisTests.kolmogorovSmirnov(Vec.of(calm), Distributions.normal(0, 1)).pValue(),
        HypothesisTests.kolmogorovSmirnov(Vec.of(fat), Distributions.normal(0, 1)).pValue());
out.printf("same distribution? calm against fat: p %.1e; calm against calm shifted by 0.3: p %.1e%n",
        HypothesisTests.kolmogorovSmirnovTwoSample(Vec.of(calm), Vec.of(fat)).pValue(),
        HypothesisTests.kolmogorovSmirnovTwoSample(Vec.of(calm), Vec.of(Arrays.stream(calm).map(d -> d + 0.3).toArray())).pValue());
out.printf("robust spread of the t(3) sample: standard deviation %.3f, scaled MAD %.3f%n", Moments.stdDev(Vec.of(fat), 1), Robust.mad(Vec.of(fat), true));
```

## 4. Counts: are the exceptions evenly spread?

`chiSquaredGoodnessOfFit` compares observed counts with expected counts: `sum (O - E)^2 / E` with `k - 1 - estimated` degrees of freedom (`estimated` is the
number of parameters fitted from the data to get the expectations; 0 here, because the expectation is simply 260 / 5). Exceptions by weekday of 61, 45, 38, 50, 66
give 10.115 on 4 degrees, p = 0.0385. The rule of thumb is to have an expected count of at least 5 in every cell; below it the chi-squared approximation is
unreliable and an exact test is needed (not in 0.1.0).

<!-- include: RanksAndTests#counts -->
```java
Vec weekday = Vec.of(61, 45, 38, 50, 66); // exceptions by weekday over a year, Monday to Friday
Vec expect = Vec.of(52, 52, 52, 52, 52);
TestResult c = HypothesisTests.chiSquaredGoodnessOfFit(weekday, expect, 0);
out.printf("exceptions by weekday: chi-squared %.3f on %.0f degrees, p %.4f%n", c.statistic(), c.degreesOfFreedom(), c.pValue());
```

## 5. Do exceptions come in clusters?

Kupiec's test counts exceptions only: 15 in 500 days at a 5% level (25 expected) rejects at p = 0.027, being *too few*. The Christoffersen independence test asks
a different question: given that today was an exception, is tomorrow more likely to be one? Our series has five bursts of three consecutive days, and the
likelihood ratio is 59.9, p = 1e-14: a clear rejection of independence. The conditional coverage test combines both (LR 64.8). A backtest that
passes the count and fails independence is the typical sign of a model that reacts too slowly to a change in volatility (the traffic-light backtest is Drishti Quant's: drishti-risk `docs/quant/README.md`).
The input is a vector of 0 and 1; the first exception has no predecessor, so it contributes to no transition.

<!-- include: RanksAndTests#clusters -->
```java
double[] hits = new double[500];
for (int i = 0; i < 500; i++) {
    hits[i] = (i % 100 == 40 || i % 100 == 41 || i % 100 == 42) ? 1 : 0; // five bursts of three consecutive exceptions: 15 in 500
}
out.printf("%d exceptions in 500 days: Kupiec p %.4f", 15, HypothesisTests.kupiecProportionOfFailures(500, 15, 0.05).pValue());
TestResult ind = HypothesisTests.christoffersenIndependence(Vec.of(hits));
TestResult cc = HypothesisTests.christoffersenConditionalCoverage(Vec.of(hits), 0.05);
out.printf("; independence LR %.2f (p %.1e); conditional coverage LR %.2f (p %.1e)%n", ind.statistic(), ind.pValue(), cc.statistic(), cc.pValue());
```

## Choosing a test, in one paragraph

Means: `tTest` for one sample, `welchTTest` for two. Shape: `jarqueBera` for normality of residuals, Kolmogorov-Smirnov against a fixed reference or between two
samples. Counts: `chiSquaredGoodnessOfFit`. Backtests: Kupiec for the count, Christoffersen for the clustering; the regulatory traffic light is Drishti Quant's (drishti-risk `risk-quant`). Always report the statistic, the sample size and the p value together.

## The whole output

<!-- output: RanksAndTests -->
```text
AVERAGE: [5.0, 1.0, 3.0, 3.0, 6.0, 3.0]
MIN: [5.0, 1.0, 2.0, 2.0, 6.0, 2.0]
MAX: [5.0, 1.0, 4.0, 4.0, 6.0, 4.0]
ORDINAL: [5.0, 1.0, 2.0, 3.0, 6.0, 4.0]
Pearson 0.2325, Spearman 1.0000
desk A: mean 0.530, t 1.837 on 59 degrees, p 0.0712, rejects zero at 5%: false
A against B (A larger): t 0.305, 91.8 degrees, p 0.3805
Jarque-Bera, normal sample: 5.65 (p 0.059); Student t(3) sample: 5423.5 (p 0.0e+00)
Kolmogorov-Smirnov against N(0,1): normal p 0.252, t(3) p 4.1e-09
same distribution? calm against fat: p 2.3e-05; calm against calm shifted by 0.3: p 2.0e-08
robust spread of the t(3) sample: standard deviation 0.962, scaled MAD 0.635
exceptions by weekday: chi-squared 10.115 on 4 degrees, p 0.0385
15 exceptions in 500 days: Kupiec p 0.0271; independence LR 59.91 (p 9.9e-15); conditional coverage LR 64.80 (p 8.5e-15)
```

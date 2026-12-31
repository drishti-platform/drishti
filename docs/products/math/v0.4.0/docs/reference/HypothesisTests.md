<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# HypothesisTests

## `TestResult tTest(Vec x, double mu0, Alternative alternative)`

One-sample t test of the mean against `mu0`: t = (mean - mu0) / (s / sqrt(n)) with n - 1 degrees of freedom.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: statistic as Moments (1e-12); p-value relative 1e-12 against Commons Math 3.6.1 TTest

## `TestResult welchTTest(Vec x, Vec y, Alternative alternative)`

Welch's t test of equal means for two samples with unequal variances (Welch-Satterthwaite degrees of freedom).

- since: 0.1.0
- complexity: O(n + m) time, O(1) memory
- accuracy: statistic and degrees of freedom to 1e-12; p-value relative 1e-12 against Commons Math 3.6.1 TTest

## `TestResult pairedTTest(Vec x, Vec y, Alternative alternative)`

Paired t test of `x - y`: t = mean(d) / (sd(d) / sqrt(n)), d = x - y, n - 1 degrees of freedom.

- since: 0.1.0
- complexity: O(n) time, O(n) memory
- accuracy: against scipy.stats.ttest_rel to 1e-12 absolute

## `TestResult pooledTTest(Vec x, Vec y, Alternative alternative)`

Two-sample t test assuming equal variances: pooled variance, n_x + n_y - 2 degrees of freedom.

- since: 0.1.0
- complexity: O(n + m) time, O(1) memory
- accuracy: against scipy.stats.ttest_ind (equal_var) to 1e-12 absolute

## `TestResult fTest(Vec x, Vec y, Alternative alternative)`

F test of equal variances: F = s_x^2 / s_y^2 with (n_x - 1, n_y - 1) degrees of freedom; two sided is twice the smaller tail, capped at 1.

- since: 0.1.0
- complexity: O(n + m) time, O(1) memory
- accuracy: against scipy.stats.f to 1e-12 absolute

## `TestResult zTest(Vec x, double mu0, double sigma, Alternative alternative)`

z test of the mean against `mu0`: z = (mean - mu0) / (sigma / sqrt(n)); `sigma` NaN takes the sample standard deviation (n - 1), otherwise it is the known standard deviation (greater than zero). The degrees of freedom are NaN.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: against scipy.stats.norm to 1e-12 absolute

## `TestResult chiSquaredGoodnessOfFit(Vec observed, Vec expected, int estimated)`

Pearson's chi-squared test of observed counts against expected counts: sum (O - E)^2 / E with `k - 1 - estimated` degrees of freedom (`estimated` is the number of parameters fitted from the data to get the expected counts).

- since: 0.1.0
- complexity: O(k) time, O(1) memory
- accuracy: statistic to 1e-13; p-value relative 1e-12 against Commons Math 3.6.1 ChiSquareTest

## `TestResult kolmogorovSmirnov(Vec sample, Distribution reference)`

Kolmogorov-Smirnov test of a sample against a continuous distribution: D = max |F_n(x) - F(x)|; the p-value is exact (Marsaglia, Tsang and Wang) unless n d^2 is above 7.24, where their closed approximation 2 exp(-(2.000071 + 0.331 / sqrt(n) + 1.409 / n) n d^2) is used.

- since: 0.1.0
- complexity: O(n log n + (n d)^3 log n) time, O(n + (n d)^2) memory
- accuracy: D exact; p-value to 1e-9 against Commons Math 3.6.1 KolmogorovSmirnovTest(exact) for n up to 25, within 2% of its asymptotic series beyond

## `TestResult kolmogorovSmirnovTwoSample(Vec x, Vec y)`

Two-sample Kolmogorov-Smirnov test: D = max |F_n(x) - G_m(x)|, p-value by the asymptotic Kolmogorov series with Stephens' correction.

- since: 0.1.0
- complexity: O((n + m) log(n + m)) time, O(n + m) memory
- accuracy: D exact; p-value approximate (about 1e-3 absolute for n m / (n + m) of 10, better for larger samples)

## `TestResult jarqueBera(Vec x)`

Jarque-Bera test of normality: n / 6 (S^2 + K^2 / 4) with the moment skewness S and excess kurtosis K; chi-squared with 2 degrees of freedom.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: statistic to 1e-10 (the moments of Moments); p-value exp(-JB / 2) is exact for the chi-squared distribution with 2 degrees of freedom

## `TestResult kupiecProportionOfFailures(int trials, int exceptions, double p)`

Kupiec's proportion-of-failures test: the likelihood ratio of `exceptions` in `trials` against the expected rate `p` (for an exceedance rate of 1 percent, 0.01); chi-squared with one degree of freedom.

- since: 0.1.0
- complexity: O(1) time and memory
- accuracy: statistic to 1e-13 against the closed form; p-value relative 1e-12

## `TestResult christoffersenIndependence(Vec hits)`

Christoffersen's independence test: whether an exceedance (1) follows an exceedance more often than a non-exceedance (0) does; chi-squared with one degree of freedom.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: statistic to 1e-13 against the closed form on the transition counts; p-value relative 1e-12

## `TestResult christoffersenConditionalCoverage(Vec hits, double p)`

Christoffersen's conditional coverage test: the Kupiec statistic plus the independence statistic; chi-squared with two degrees of freedom.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: sum of the two statistics above; p-value exp(-LR / 2), exact for 2 degrees of freedom

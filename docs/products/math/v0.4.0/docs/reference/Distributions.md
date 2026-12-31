<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Distributions

## `Distribution normal(double mu, double sigma)`

Normal distribution with mean `mu` and standard deviation `sigma`.

- since: 0.1.0
- complexity: O(1) per function call, O(1) memory
- accuracy: cdf relative 3e-15 in both tails, quantile relative 2e-15, tested against mpmath

## `Distribution studentT(double nu)`

Student's t distribution with `nu` degrees of freedom (real, positive).

- since: 0.1.0
- complexity: O(sqrt(nu)) per cdf call, a few cdf calls per quantile
- accuracy: cdf and pdf relative 1e-12 for nu from 1 to 400 (worst measured 1.2e-13), quantile relative 1e-11 (worst measured 7e-15); tested against mpmath

## `Distribution chiSquared(double k)`

Chi-squared distribution with `k` degrees of freedom (real, positive): the gamma distribution with shape k/2 and scale 2.

- since: 0.1.0
- complexity: O(sqrt(k)) per cdf call
- accuracy: as the gamma distribution

## `Distribution fDist(double d1, double d2)`

F distribution with `d1` and `d2` degrees of freedom (real, positive).

- since: 0.1.0
- complexity: O(sqrt(max(d1, d2))) per cdf call
- accuracy: cdf and pdf relative 1e-12 (worst measured 7e-15), quantile relative 1e-11 (worst measured 8e-15); tested against mpmath

## `Distribution gamma(double shape, double scale)`

Gamma distribution with shape `shape` and scale `scale` (mean shape times scale).

- since: 0.1.0
- complexity: O(sqrt(shape)) per cdf call
- accuracy: cdf and pdf relative 1e-12 for shape from 0.5 to 400 (worst measured 5e-14), quantile relative 1e-11 (worst measured 5e-15); tested against mpmath

## `Distribution beta(double a, double b)`

Beta distribution on (0, 1) with shapes `a` and `b`.

- since: 0.1.0
- complexity: O(sqrt(max(a, b))) per cdf call
- accuracy: cdf and pdf relative 1e-12 for shapes from 0.5 to 70 (worst measured 1.4e-14), quantile relative 1e-11; the tables stop at 70, the cdf grid of Special.regularizedBeta goes to 1e3

## `Distribution lognormal(double mu, double sigma)`

Lognormal distribution: exp(X) for X normal with mean `mu` and standard deviation `sigma`.

- since: 0.1.0
- complexity: O(1) per call
- accuracy: as the normal distribution on the log scale

## `Distribution exponential(double rate)`

Exponential distribution with rate `rate` (mean 1 / rate).

- since: 0.1.0
- complexity: O(1) per call
- accuracy: relative 1e-15 (log1p and expm1 forms)

## `Distribution weibull(double shape, double scale)`

Weibull distribution with shape `shape` and scale `scale`.

- since: 0.1.0
- complexity: O(1) per call
- accuracy: relative 1e-14 (log1p and expm1 forms)

## `Distribution gev(double mu, double sigma, double xi)`

Generalised extreme value distribution (location `mu`, scale `sigma`, shape `xi`; xi = 0 is the Gumbel distribution).

- since: 0.1.0
- complexity: O(1) per call
- accuracy: cdf, pdf and quantile relative 1e-12 (worst measured 1e-15); tested against mpmath

## `Distribution gpd(double mu, double sigma, double xi)`

Generalised Pareto distribution of the excesses over `mu` (scale `sigma`, shape `xi`; xi = 0 is the exponential distribution).

- since: 0.1.0
- complexity: O(1) per call
- accuracy: cdf, pdf and quantile relative 1e-12 (worst measured 4e-16); tested against mpmath

## `Distribution binomial(int n, double p)`

Binomial distribution: the number of successes in `n` trials of probability `p`.

- since: 0.1.0
- complexity: O(sqrt(n)) per cdf call, a few cdf calls per quantile
- accuracy: mass relative 1e-12 (saddle-point form, worst measured 1.3e-13), cdf relative 1e-12 (through the incomplete beta, worst measured 1.6e-14); quantile exact; tested against mpmath

## `Distribution poisson(double lambda)`

Poisson distribution with mean `lambda`.

- since: 0.1.0
- complexity: O(sqrt(lambda)) per cdf call, a few cdf calls per quantile
- accuracy: mass relative 1e-12 (saddle-point form, worst measured 3.5e-14), cdf relative 1e-12 (through the incomplete gamma); quantile exact; tested against mpmath

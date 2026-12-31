---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Statistics, part 2: special functions, distributions, tests, random streams, Sobol points, correlated draws"
covers: math-core 0.1.0 (pure Java), packages com.ash.drishtiplatform.math.stats (.distribution, .test, .regression, .multivariate, .robust, .series), .random and .sim
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Statistics, part 2

Part 1 ([Statistics, part 1](STATISTICS.md)) covers descriptive statistics, quantiles, covariance and sketches. This part builds on the
special functions that every distribution needs, then the distributions, the classical tests, the random number generators and the
low-discrepancy sequence that feed simulations, and the correlated draws built from them. The signatures of the static functions are in the
generated [reference](../reference/README.md) (`Special`, `Distributions`, `HypothesisTests`, `Draws`, `Philox4x32`); the instance methods of
`Distribution`, the generators and `Sobol` are described here. The hands-on version is
[Tutorial 5](../tutorials/05-distributions-and-draws.md), whose code and output are checked against `math-examples`.

**How the numbers are checked.** `tools/math_tables.py` (Python with mpmath and SciPy, run by hand; nothing is installed by it) writes the
tables in `java/math-core/src/test/resources/tables/`: about 490 values of special functions and about 940 values of distribution functions
computed by mpmath at 40 digits and rounded to the nearest double, the known-answer points of the generators, and SciPy's unscrambled
Sobol points. The tests read them and need no Python. Where a second Java implementation exists the tests also compare with Apache Commons Math
3.6.1 (test scope only). "Relative error" below is `|got - want| / |want|`; the worst measured value is given with the tolerance the test
enforces.

## 1. Special functions (`Special`)

**Gamma family.** `lnGamma(x)` is `ln |Gamma(x)|`. For `x >= 15` the Stirling series
`(x - 1/2) ln x - x + ln sqrt(2 pi) + sum B_2k / (2k (2k - 1) x^(2k-1))` with eight terms (error below `1e-20`); below 15 the argument is
raised by the recurrence `Gamma(x) = Gamma(x + n) / (x (x + 1) ... (x + n - 1))`; below 1/2 the reflection
`Gamma(x) Gamma(1 - x) = pi / sin(pi x)` is used, with `sin(pi x)` evaluated after reducing `x` to `[-1/2, 1/2]` so the argument of `sin` is exact.
`gamma(x)` uses the same recurrence and the exponential of the Stirling series (exact products for integers up to 23); `digamma(x)` the
asymptotic series `ln x - 1/(2x) - sum B_2k / (2k x^2k)` after raising `x` to 10, and reflection below 0. `lnBeta(a, b) = lnGamma(a) + lnGamma(b) - lnGamma(a + b)`.
*Accuracy:* `lnGamma` relative `1e-13` or absolute `5e-15`, whichever is larger (the product that raises the argument limits the result to a few
`1e-15` absolute, which only matters beside the zeros at 1 and 2), worst measured relative `1.6e-16` away from the zeros; `gamma` relative
`1e-13` (worst `1.2e-14`) from 0.5 to 170.5; `digamma` relative `1e-14` (worst `2e-16`); `lnBeta` relative `1e-13` (worst `1e-15`). Poles of `gamma` and
`digamma` give NaN, of `lnGamma` plus infinity. *Complexity:* `O(1)`.

**Error function.** `erf` for `|x| < 1.5` by the series `2 x e^(-x^2) / sqrt(pi) sum (2 x^2)^n / (1 3 5 ... (2n + 1))` (positive terms, no
cancellation); `erfc(x)` for `x >= 1.5` by the continued fraction of the upper incomplete gamma function `Q(1/2, x^2)` (modified Lentz method)
with the prefactor `x e^(-x^2) / sqrt(pi)` computed with the exponent split (`x` rounded to a multiple of 1/16, so `x^2` is not rounded):
the relative accuracy therefore holds in the far tail, to the underflow at `x = 27`. Negative arguments by symmetry. *Accuracy:* `erf` `2.5e-16`,
`erfc` `8e-15` worst measured, tolerance `1e-14`. `erfInv(y)` and `erfcInv(c)`: the inverse of the normal quantile (below); for `|y| < 1/2` `erfInv`
starts from the series of the inverse and refines with Halley's method on `erf` itself (so `erfInv(1e-12)` is accurate to the relative `1e-15`); above 1/2 it is `erfcInv(1 - y)`,
and `1 - y` is exact there. *Accuracy:* `1.2e-15`, tolerance `2e-15`, `erfcInv` down to `c = 1e-300`.

**Normal distribution.** `normalCdf(x)`: inside `|x| <= 3` half of `erfc(-x / sqrt 2)`; beyond, the tail by the continued fraction for Mills'
ratio `P(Z > x) = phi(x) / (x + 1/(x + 2/(x + 3/(x + ...))))` with the exponent split (this form has no rounding of `x / sqrt 2`, which would cost
`1e-13` at `x = 30`). `normalQuantile(p)`: the rational approximation of Acklam (relative error `1.2e-9`) followed by up to three Halley steps on
the relative error of the cdf, `e = (Phi(x) - p) sqrt(2 pi) e^(x^2/2)`, `x <- x - e / (1 + x e / 2)`; for `p > 1/2` the symmetry `-normalQuantile(1 - p)`
(`1 - p` is exact for `p >= 1/2`). *Accuracy:* cdf `2.4e-15` worst measured relative (tolerance `3e-15`) from `x = -30` to 8; quantile `6.8e-16` (tolerance `2e-15`) from
`p = 1e-300` to `1 - 1e-12`. *Complexity:* `O(1)`.

**Incomplete gamma.** `regularizedGammaP(a, x)` is `P(a, x) = (1 / Gamma(a)) integral_0^x t^(a-1) e^-t dt` and `regularizedGammaQ = 1 - P` (no
cancellation: each is computed from its own series). For `x < a + 1` the series `P = D(a, x) sum_n x^n / ((a + 1)(a + 2) ... (a + n))`, else the
Legendre continued fraction for `Q`. `D(a, x) = e^-x x^a / Gamma(a + 1)` is the Poisson mass, computed by the saddle-point form of Loader
(2000): `exp(-stirlerr(a) - bd0(a, x)) / sqrt(2 pi a)`, where `stirlerr(n) = lnGamma(n + 1) - (n + 1/2) ln n + n - ln sqrt(2 pi)` (series for `n > 15`)
and `bd0(a, x) = a ln(a / x) + x - a` is evaluated by its own series when `a` and `x` are within 10 percent. This avoids the cancellation
of `a ln x - x - lnGamma(a)`, which loses `a u` relative accuracy for large `a`. *Accuracy:* relative `1e-13` for `a` from 0.1 to `1e4` and `x / a`
from 0.01 to 2, worst measured `5.5e-14`. *Complexity:* `O(sqrt(a))` iterations near `x = a`, `O(1)` memory.

**Incomplete beta.** `regularizedBeta(x, a, b) = I_x(a, b)`: the continued fraction of Lentz, started on the side `x < (a + 1) / (a + b + 2)` and
reflected by `I_x(a, b) = 1 - I_(1-x)(b, a)` otherwise, with prefactor `x^a (1 - x)^b / B(a, b)`: for `a + b < 30` by logarithms, above by the
saddle-point form `sqrt(a b / (2 pi (a + b))) exp(stirlerr(a + b) - stirlerr(a) - stirlerr(b) - bd0(a, (a + b) x) - bd0(b, (a + b)(1 - x)))`. The upper tail
(`1 - I`) is taken from the same fraction without subtraction. *Accuracy:* relative `1e-12` for `a`, `b` from 0.5 to `1e3` on a grid of `x` around
the mean (worst measured `2.3e-13`). *Complexity:* `O(sqrt(max(a, b)))` iterations.

**Inverses.** `inverseRegularizedGammaP(a, p)` and `inverseRegularizedBeta(p, a, b)` solve `P(a, x) = p` and `I_x(a, b) = p`: Newton's method
kept inside a shrinking bracket (the function is monotone), from the Wilson-Hilferty start (gamma) or the normal approximation (beta); a step that
leaves the bracket becomes a bisection step (halving, or division by 100 towards 0, or doubling towards infinity). For `p > 1/2` the equation is
solved on the upper tail `1 - p`, which is exact, so the answer is as good in the upper tail as in the lower. Stops when the step is below `8e-16`
relative. *Accuracy:* the direct image reproduces `p` to `1e-12` (gamma) and `1e-11` (beta) of `min(p, 1 - p)` on random parameters; the quantile
tables below hold to `1e-11` (worst measured `8e-15`). *Complexity:* about 6 evaluations on average.

## 2. Distributions (`Distributions`, `Distribution`)

A `Distribution` offers `pdf` (the mass for the discrete ones), `logPdf`, `cdf`, `survival` (`1 - cdf`, accurate when small), `quantile`, `mean`,
`variance`, `isDiscrete`, and the draws `sample` and `fromUniform`. Instances are immutable. The factory refuses a parameter outside its domain in words.

| Factory | Parameters | cdf from | quantile | mean, variance |
|---|---|---|---|---|
| `normal(mu, sigma)` | `sigma > 0` | `normalCdf` | `mu + sigma normalQuantile(p)` | `mu`, `sigma^2` |
| `studentT(nu)` | `nu > 0` real | `1 - I_z(nu/2, 1/2)/2`, `z = nu/(nu + x^2)` | closed form for `nu = 1` (`tan`), `nu = 2`; else safeguarded Newton on the tail | 0 (`nu > 1`), `nu/(nu - 2)` (`nu > 2`) |
| `chiSquared(k)` | `k > 0` real | gamma with shape `k/2`, scale 2 | as gamma | `k`, `2k` |
| `fDist(d1, d2)` | `> 0` real | `I_y(d1/2, d2/2)`, `y = d1 x/(d1 x + d2)` | inverse beta on the near tail, `x = d2 y / (d1 (1 - y))` | `d2/(d2 - 2)` (`d2 > 2`), the usual form (`d2 > 4`) |
| `gamma(shape, scale)` | `> 0` | `P(shape, x / scale)` | `scale * inverseRegularizedGammaP` | `shape scale`, `shape scale^2` |
| `beta(a, b)` | `> 0` | `I_x(a, b)` | `inverseRegularizedBeta` | `a/(a + b)`, `ab/((a + b)^2 (a + b + 1))` |
| `lognormal(mu, sigma)` | `sigma > 0` | `Phi((ln x - mu)/sigma)` | `exp(mu + sigma Phi^-1(p))` | `e^(mu + sigma^2/2)`, `(e^(sigma^2) - 1) e^(2 mu + sigma^2)` |
| `exponential(rate)` | `> 0` | `-expm1(-rate x)` | `-log1p(-p) / rate` | `1/rate`, `1/rate^2` |
| `weibull(shape, scale)` | `> 0` | `-expm1(-(x/scale)^shape)` | `scale (-log1p(-p))^(1/shape)` | with `Gamma(1 + 1/shape)`, `Gamma(1 + 2/shape)` |
| `gev(mu, sigma, xi)` | `sigma > 0` | `exp(-t^(-1/xi))`, `t = 1 + xi (x - mu)/sigma`; Gumbel for `xi = 0` | `mu + sigma expm1(-xi ln(-ln p)) / xi` | with `Gamma(1 - xi)`, `Gamma(1 - 2 xi)` (`xi < 1`, `xi < 1/2`) |
| `gpd(mu, sigma, xi)` | `sigma > 0` | `1 - t^(-1/xi)` by `log1p`/`expm1`; exponential for `xi = 0` | `mu + sigma expm1(-xi log1p(-p)) / xi` | `mu + sigma/(1 - xi)`, `sigma^2/((1 - xi)^2 (1 - 2 xi))` |
| `binomial(n, p)` | `n >= 0`, `0 <= p <= 1` | `1 - I_p(k + 1, n - k)` | search on the cdf | `np`, `np(1 - p)` |
| `poisson(lambda)` | `> 0` | `Q(k + 1, lambda)` | search on the cdf | `lambda`, `lambda` |

Moments that do not exist give NaN and those that diverge give plus infinity (`studentT(2).variance()`). Outside its support a density is 0, the cdf 0 or 1.

**Draws are inverse transforms.** `sample(stream)` is `quantile(stream.nextDouble())`: one uniform number in the open interval (0, 1) per draw,
for every family. A pseudo-random stream and a quasi-random point are then interchangeable (`fromUniform(u)` is the same function for a caller that
supplies the point), a seed reproduces a run exactly, and draws are monotone in the stream's numbers (useful for common random numbers and variance
reduction). The price is that gamma, beta, t and F draws cost a few evaluations of the cdf; for normals the quantile is a rational
function and two Halley steps.

**Discrete quantile.** The smallest integer `k` with `cdf(k) >= p`: start at the normal approximation `round(mean + sd Phi^-1(p))`, then step down while
`cdf(k - 1) >= p`, or up while `cdf(k) < p`. The mass is the saddle-point form of Loader (binomial: `sqrt(n / (2 pi k (n - k))) exp(stirlerr(n) - stirlerr(k) - stirlerr(n - k) - bd0(k, np) - bd0(n - k, nq))`;
Poisson `dpoisRaw`), accurate to the relative `1e-13` far from the centre, where a ratio of factorials would overflow.

*Accuracy (tables, 12 probabilities and 5 abscissae per parameter set):* every cdf and pdf within `1e-12` relative (worst measured: Student t pdf `1.2e-13`, binomial mass `1.3e-13`,
Poisson `3.5e-14`, gamma pdf `4.8e-14`, the rest below `3e-14`); quantiles within `1e-11` (worst `1.7e-15` for the continuous ones, exact for the discrete ones).
The probabilities go from `1e-10` to `1 - 1e-6`. Property tests: `cdf(quantile(p)) = p`, `cdf + survival = 1`, the density integrates to the cdf difference,
the quantile integral reproduces the mean, the discrete masses add up to the cdf. *Complexity:* `O(sqrt(parameter))` per cdf, a few cdf calls per quantile, `O(1)` memory.

## 3. Hypothesis tests (`HypothesisTests`)

Each returns a `TestResult(name, statistic, pValue, degreesOfFreedom)`; `rejects(alpha)` is `pValue < alpha`. NaN in the data is refused in words.
`Alternative` (`TWO_SIDED`, `LESS`, `GREATER`) says how the p-value is read.

- **`tTest(x, mu0, alternative)`**: `t = (mean - mu0) / (s / sqrt n)`, `n - 1` degrees of freedom. **`welchTTest`**: `t = (mean_x - mean_y) / sqrt(s_x^2/n + s_y^2/m)` with the Welch-Satterthwaite
  `nu = (a + b)^2 / (a^2/(n - 1) + b^2/(m - 1))`, `a = s_x^2 / n`, `b = s_y^2 / m`. Both match Commons Math 3.6.1 `TTest` to `1e-12`. `O(n)`.
- **`pairedTTest(x, y, alternative)`**: `t = mean(d) / (sd(d) / sqrt n)` with `d = x - y`, `n - 1` degrees of freedom; equal lengths, `n >= 2`. **`pooledTTest(x, y, alternative)`**: pooled variance
  `((n_x - 1) s_x^2 + (n_y - 1) s_y^2) / (n_x + n_y - 2)`, `n_x + n_y - 2` degrees of freedom. Both agree with scipy 1.18.1 (`ttest_rel`, `ttest_ind` with equal variances) to `1e-12` absolute. `O(n)`.
- **`fTest(x, y, alternative)`**: `F = s_x^2 / s_y^2` with `(n_x - 1, n_y - 1)` degrees of freedom; `LESS` is `cdf(F)`, `GREATER` is `1 - cdf(F)`, `TWO_SIDED` is twice the smaller tail, capped at 1; a second sample
  without spread is refused in words. **`zTest(x, mu0, sigma, alternative)`**: `z = (mean - mu0) / (sigma / sqrt n)`, p from the normal distribution; `sigma` NaN takes the sample standard deviation,
  otherwise it must be greater than zero; the degrees of freedom are NaN. Both agree with scipy 1.18.1 (`stats.f`, `stats.norm`) to `1e-12` absolute.
- **`chiSquaredGoodnessOfFit(observed, expected, estimated)`**: `sum (O - E)^2 / E` against the chi-squared distribution with `k - 1 - estimated` degrees of freedom; matches `ChiSquareTest` to `1e-12`.
- **`kolmogorovSmirnov(sample, distribution)`**: `D = max_i max(i/n - F(x_i), F(x_i) - (i - 1)/n)`. The p-value is `1 - P(D_n < d)`, with `P` the exact distribution by the matrix-power
  method of Marsaglia, Tsang and Wang (2003): a `(2k - 1)` square matrix with `k = floor(n d) + 1`, raised to the power `n` by repeated squaring with the exponent kept apart so nothing overflows.
  For `n d^2 > 7.24` (or `> 3.76` with `n > 99`) their closed approximation `2 exp(-(2.000071 + 0.331/sqrt n + 1.409/n) n d^2)` is used, which agrees with the asymptotic series of Commons Math to 2 percent in the region where it applies.
  Tested against the exact p-value of Commons Math to `1e-9` for `n <= 25` (its exact method uses `BigFraction` matrices and is too slow beyond), and against its asymptotic series for larger `n`.
  *Complexity:* `O(n log n + (n d)^3 log n)`, with `n d` small whenever the p-value is not negligible.
- **`kolmogorovSmirnovTwoSample(x, y)`**: `D` between the two empirical distributions; p-value by the Kolmogorov series `2 sum (-1)^(k-1) e^(-2 k^2 lambda^2)` with `lambda = (sqrt(ne) + 0.12 + 0.11/sqrt(ne)) D`, `ne = nm/(n + m)`
  (Stephens' correction): approximate, about `1e-3` absolute for small samples.
- **`jarqueBera(x)`**: `n/6 (S^2 + K^2/4)` with the moment skewness and excess kurtosis; chi-squared with 2 degrees of freedom, whose survival function is `exp(-JB/2)`.
- **`kupiecProportionOfFailures(trials, exceptions, p)`**: the likelihood ratio `-2 ln[(1 - p)^(n - x) p^x / ((1 - x/n)^(n - x) (x/n)^x)]`, with `0 ln 0 = 0`, chi-squared with 1 degree of freedom.
  **`christoffersenIndependence(hits)`**: with the transition counts `n00, n01, n10, n11` of the 0/1 sequence, `pi01 = n01/(n00 + n01)`, `pi11 = n11/(n10 + n11)`, `pi = (n01 + n11)/(n00 + n01 + n10 + n11)`,
  `LR = -2 ln[(1 - pi)^(n00 + n10) pi^(n01 + n11) / ((1 - pi01)^n00 pi01^n01 (1 - pi11)^n10 pi11^n11)]`, chi-squared with 1 degree of freedom.
  **`christoffersenConditionalCoverage(hits, p)`**: the sum of the two statistics, chi-squared with 2 degrees of freedom (p-value `exp(-LR/2)`). The tests compare with the closed forms written out in the test source.

## 4. Random streams (`com.ash.drishtiplatform.math.random`)

`RandomStream` is the one interface: `nextLong()` and, built from it, `nextDouble()` (the top 53 bits plus one half, times `2^-53`: in the open interval (0, 1), never 0 or 1), `nextGaussian()`
(the normal quantile of one uniform number, so a normal costs one number of the stream), `fillUniform`, `fillGaussian`. A stream is not thread safe: give each thread its own.

- **`SplitMix64`**: Steele, Lea and Flood (2014): state `+= 0x9E3779B97F4A7C15`, then the finaliser `z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9`, `(z ^ z >>> 27) * 0x94D049BB133111EB`, `z ^ z >>> 31`. Used to seed the others; any seed is good.
- **`Philox4x32`**: the counter-based generator Philox4x32-10 of Salmon, Moraes, Dror and Shaw (SC 2011). A block of four 32-bit words is a pure function of a 128-bit counter and a 64-bit key by ten rounds of
  two 32 x 32 bit multiplications (constants `0xD2511F53`, `0xCD9E8D57`, key increments `0x9E3779B9`, `0xBB67AE85`). Key = seed; the high counter word is the stream number, the low one the block count. So:
  `stream(id)` makes stream number `id` of the same seed (2^64 streams of 2^65 numbers, never overlapping), `seek(n)` moves to the `n`-th number in constant time, and a parallel run
  that gives each scenario block its own stream number returns the same numbers on any number of threads. *Verification:* the three published Random123 known-answer vectors and one more computed by an independent
  implementation in `tools/math_tables.py` (exact).
- **`Xoshiro256PlusPlus`**: Blackman and Vigna (2018): period `2^256 - 1`, `rotl(s0 + s3, 23) + s0`. `jump()` advances `2^128` numbers, `longJump()` `2^192` (the characteristic polynomials are the published constants);
  `nextStream()` returns a copy at the present position and jumps this generator on, so repeated calls make non-overlapping streams. Seeded from SplitMix64. *Verification:* 8 outputs and 4 outputs after a jump for two seeds
  against the independent implementation, and the first output for the state `1, 2, 3, 4` against the hand computation (`41943041`). Statistical check in the tests: 2,000 uniform and normal numbers of each generator pass a Kolmogorov-Smirnov test at the 0.1% level.

## 5. Sobol sequence (`Sobol`)

**Maths.** A Sobol sequence in `s` dimensions is a digital sequence in base 2: the `i`-th point has coordinate `j` equal to `v_1 b_1 xor v_2 b_2 xor ...` over the bits `b` of the Gray code of `i`, where
`v_k = m_k 2^-k` are the direction numbers of dimension `j`, defined by the recurrence `m_k = 2 a_1 m_(k-1) xor ... xor 2^(s_j - 1) a_(s_j - 1) m_(k - s_j + 1) xor 2^(s_j) m_(k - s_j) xor m_(k - s_j)` from a primitive polynomial of degree `s_j` and
odd initial numbers. Dimension 1 is the van der Corput sequence (`m_k = 1`). The primitive polynomials and initial numbers are the "new-joe-kuo-6.21201" set of Joe and Kuo (2008), chosen for good two-dimensional projections; the
first 1,023 dimensions are the data file `sobol-joe-kuo.txt` in the library (licence in THIRD-PARTY-NOTICES.md).

**Algorithm.** Gray-code order (Antonov and Saleev): point `i` is point `i - 1` xor the direction number at the position of the lowest set bit of `i` (`Long.numberOfTrailingZeros`), one xor per coordinate. `seek(n)` rebuilds the state
for any index in `O(32 s)`. 32-bit numbers: a sequence holds `2^32` points. Each coordinate is reported as `(x + 1/2) 2^-32` in (0, 1), so the first point (all zeros) can pass through an inverse distribution function; the shift by half the smallest step
keeps the discrepancy. The optional random digital shift (`new Sobol(dim, stream)`) xors one random 32-bit mask per dimension into every point: each point is then uniform on its own, so independent shifts give independent unbiased estimates whose spread measures
the error (randomised quasi-Monte Carlo); the stratification of every dyadic block is kept.

**Accuracy and verification.** The points equal SciPy's unscrambled `Sobol` exactly (offset by the half step) for the first 40 points of dimensions 1 to 8 and of all 1,023 dimensions (first 4 points of every dimension, 40 of the last 20). In the tests: the first `2^10` points of each of 20
dimensions put exactly one point in each interval of length `2^-10`; a six-dimensional smooth integral at `2^14` points has an error under half the Monte Carlo standard error (measured about 1/6). The advantage over pseudo-random numbers is for smooth integrands of modest effective dimension; it shrinks as the dimension grows and for
integrands with jumps. *Complexity:* `O(s)` per point, `O(s)` memory (the 32 direction numbers of the dimensions are shared and loaded once).

## 6. Correlated draws (`Draws`)

`multivariateNormal(stream, mean, L, count)`: for each row, `z` of independent normals (one stream number each), `mean + L z`; `L` is a lower Cholesky factor (`Decompose.cholesky(...).l()`, or the `times` of `pivotedCholesky` for a matrix of deficient rank, see
[Numerics, part 2](NUMERICS-2.md)). `multivariateT(stream, mean, L, nu, count)`: the same normal vector divided by `sqrt(w / nu)`, where `w` is an independent chi-squared draw with `nu` degrees of freedom
(`p + 1` stream numbers per row); the covariance is `nu / (nu - 2) L L^T`. `correlatedNormals(uniforms, mean, L)` maps given points (a Sobol block, or any uniforms) through the normal quantile and `L`, so quasi-random scenarios keep their stratification. A uniform number outside (0, 1) is refused.
*Accuracy:* exact given the stream and `L` (left-to-right sums); statistically: 40,000 draws reproduce a 3 x 3 covariance to 0.06 (the `1/sqrt n` scale), the same covariance from `2^14` Sobol points to 0.005. *Complexity:* `O(count p^2)` time, `O(count p)` memory for the result.

## 7. What is not here

Resampling (bootstrap), Brownian bridges and path generators are with the simulation layer of the quant part; regression, robust statistics and time series are in [Statistics, part 3](STATISTICS-3.md).

See also: [Tutorial 12](../tutorials/12-ranks-and-tests.md) (reading the tests), [choosing the right function](CHOOSING.md) and [pitfalls and memory](PITFALLS.md).

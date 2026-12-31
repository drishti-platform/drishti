<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Special

## `double lnGamma(double x)`

Natural logarithm of the absolute value of the gamma function.

- since: 0.1.0
- complexity: O(1) time and memory
- accuracy: relative 1e-13 or absolute 5e-15, whichever is larger (the absolute floor matters near the zeros at 1 and 2), tested against mpmath at 40 digits

## `double gamma(double x)`

The gamma function, with its sign for negative arguments; poles give NaN.

- since: 0.1.0
- complexity: O(1) time and memory
- accuracy: relative 1e-13 for 0.5 <= x <= 170.5 (worst measured 1.2e-14), tested against mpmath

## `double digamma(double x)`

The digamma function, the derivative of lnGamma; poles give NaN.

- since: 0.1.0
- complexity: O(1) time and memory
- accuracy: relative 1e-14 (worst measured 2e-16) away from its zero near 1.4616, tested against mpmath; Commons Math 3.6.1 digamma is only good to 3e-9

## `double lnBeta(double a, double b)`

ln B(a, b) = lnGamma(a) + lnGamma(b) - lnGamma(a + b), for positive a and b.

- since: 0.1.0
- complexity: O(1) time and memory
- accuracy: relative 1e-13 (worst measured 1e-15) for the tested range up to a + b = 4000, tested against mpmath

## `double regularizedGammaP(double a, double x)`

The regularised lower incomplete gamma function P(a, x) = (1 / Gamma(a)) times the integral of t^(a-1) e^-t from 0 to x.

- since: 0.1.0
- complexity: O(sqrt(a)) iterations for large a, O(1) memory
- accuracy: relative 1e-13 for a from 0.1 to 1e4 (worst measured 5.5e-14), tested against mpmath on a grid of a and x/a

## `double regularizedGammaQ(double a, double x)`

The regularised upper incomplete gamma function Q(a, x) = 1 - P(a, x), accurate in the upper tail.

- since: 0.1.0
- complexity: O(sqrt(a)) iterations for large a, O(1) memory
- accuracy: relative 1e-13 for a from 0.1 to 1e4 including the far tail (worst measured 3.6e-14), tested against mpmath

## `double erf(double x)`

The error function, 2 / sqrt(pi) times the integral of e^(-t^2) from 0 to x.

- since: 0.1.0
- complexity: O(1) time and memory
- accuracy: relative 1e-15 (worst measured 2.5e-16), tested against mpmath at 40 digits

## `double erfc(double x)`

The complementary error function 1 - erf(x), accurate in the upper tail (down to the underflow of the double range).

- since: 0.1.0
- complexity: O(1) time and memory
- accuracy: relative 1e-14 out to x = 27 (worst measured 8e-15), tested against mpmath at 40 digits

## `double normalCdf(double x)`

The standard normal cumulative distribution function.

- since: 0.1.0
- complexity: O(1) time and memory
- accuracy: relative 3e-15 in both tails (Mills' continued fraction beyond 3 standard deviations, erfc inside), tested against mpmath

## `double normalQuantile(double p)`

The quantile of the standard normal distribution: the x with normalCdf(x) = p. For p &lt; 0 or p &gt; 1 NaN; 0 and 1 give -/+ infinity.

- since: 0.1.0
- complexity: O(1) time and memory (a rational start and two Halley steps)
- accuracy: relative 2e-15 from p = 1e-300 up to 1 - 1e-12 (the upper half by symmetry, exact in 1 - p for p >= 0.5; worst measured 7e-16), tested against mpmath

## `double erfcInv(double c)`

The inverse complementary error function: the x with erfc(x) = c, for c in [0, 2].

- since: 0.1.0
- complexity: O(1) time and memory
- accuracy: relative 2e-15 including c down to 1e-300 (worst measured 1.1e-15), tested against mpmath

## `double erfInv(double y)`

The inverse error function: the x with erf(x) = y, for y in [-1, 1].

- since: 0.1.0
- complexity: O(1) time and memory
- accuracy: relative 2e-15, including y near 0 (Halley on erf) and near 1 (through erfcInv of the exact 1 - y), tested against mpmath

## `double regularizedBeta(double x, double a, double b)`

The regularised incomplete beta function I_x(a, b), the cumulative distribution function of the beta distribution.

- since: 0.1.0
- complexity: O(sqrt(max(a, b))) iterations, O(1) memory
- accuracy: relative 1e-12 for a, b from 0.5 to 1e3 (worst measured 2.3e-13), tested against mpmath on a grid; the symmetry I_x(a,b) = 1 - I_(1-x)(b,a) picks the stable side

## `double inverseRegularizedGammaP(double a, double p)`

The x with P(a, x) = p: the quantile of the gamma distribution with unit scale.

- since: 0.1.0
- complexity: O(1) evaluations of P on average (Newton with bisection kept as a fallback)
- accuracy: P(a, result) = p to relative 1e-12 of min(p, 1 - p) (p below 1/2: on P; above: on Q = 1 - p, exact for p >= 1/2); quantile tables tested against mpmath

## `double inverseRegularizedBeta(double p, double a, double b)`

The x with I_x(a, b) = p: the quantile of the beta distribution.

- since: 0.1.0
- complexity: O(1) evaluations of I on average (Newton with bisection kept as a fallback)
- accuracy: I(result) = p to relative 1e-11 of min(p, 1 - p); for p above 1/2 the equation is solved on the upper tail 1 - p; tested against mpmath

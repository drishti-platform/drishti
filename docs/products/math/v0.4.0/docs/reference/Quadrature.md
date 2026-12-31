<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Quadrature

## `double simpson(Scalar f, double a, double b, int n)`

PREVIEW: The composite Simpson rule on `n` equal intervals (`n` even, at least 2): `(h / 3) (f0 + 4 f1 + 2 f2 + ... + 4 f(n-1) + fn)`, so cubics are exact. `a > b` gives the negative of the integral over `[b, a]`; `a = b` gives 0. The bounds must be finite.

- since: 0.4.0
- complexity: n + 1 evaluations, O(1) memory
- accuracy: the error of the rule is -(b - a) h^4 f''''(xi) / 180: exact for cubics, against closed forms

## `IntegralResult integrate(Scalar f, double a, double b, IntegrateOptions options)`

PREVIEW: The integral of `f` over `[a, b]` by the adaptive Gauss-Kronrod 7-15 rule: the interval of largest error estimate (the first on a tie) is halved until the total estimate meets the tolerance, or the partition reaches `maxIntervals` (`converged` false). Either bound may be infinite: `[a, inf)` is mapped by `x = a + t / (1 - t)`, `(-inf, b]` by `x = b - (1 - t) / t`, `(-inf, inf)` by `x = t / (1 - t^2)`. No end point is ever evaluated, so an integrable end-point singularity is handled by the bisection. `a > b` gives the negative of the integral over `[b, a]`.

- since: 0.4.0
- complexity: at most 15 (2 maxIntervals - 1) evaluations, O(maxIntervals^2) time beyond them, O(maxIntervals) memory
- accuracy: closed-form integrals (finite, infinite and singular end points) to 1e-12 relative, 1e-9 with an end-point singularity; the error returned is an estimate, not a bound

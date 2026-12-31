---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Applied maths: interpolation, surfaces, optimisation, simulation, quadratic forms"
covers: math-core 0.1.0 (pure Java), packages com.ash.drishtiplatform.math.linalg (QuadraticForms), .interp, .optim and .sim
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Applied maths

The functions of `Interpolate` (with `Curve` and `Surface`), `Optimise`, `Simulate` and `QuadraticForms`. They take numbers and views and return numbers: the nodes of a
curve are values the caller supplies, nothing here builds a curve from instruments, prices a payoff or reads a calendar. They stand on the
[numerics guides](NUMERICS.md) (tridiagonal and dense solves, eigen decomposition), the [statistics guides](STATISTICS-2.md) (the normal quantile, the random streams, Sobol points)
The signatures are in the generated [reference](../reference/README.md) (`Interpolate`, `Optimise`, `Simulate`, `QuadraticForms`); the hands-on versions are
[Tutorial 7](../tutorials/07-quadratic-forms.md) and [Tutorial 8](../tutorials/08-curves-and-draws.md), whose code and output are checked against `math-examples`. Finance measures (value-at-risk, expected shortfall, backtests, SIMM, FRTB, exposure) are Drishti Quant's, in drishti-risk `risk-quant` (`docs/quant/README.md`).

**How the numbers are checked.** `python tools/math_tables.py s8` (numpy and scipy, run by hand, nothing is installed by it) writes
`java/math-core/src/test/resources/tables/s8.jsonl`: node sets of 2, 3, 4 and 9 points with the values, slopes and integrals of `scipy.interpolate.interp1d`,
`CubicSpline` (natural and not-a-knot), `PchipInterpolator` and its antiderivative; grids with `RectBivariateSpline(kx=3, ky=3, s=0)` and `RegularGridInterpolator`;
`scipy.optimize.least_squares` fits (the Levenberg-Marquardt "lm" method) of an exponential decay and a saturating curve; `scipy.optimize.linprog` (HiGHS) objective values of random
bounded linear programs; and `scipy.optimize.minimize` (SLSQP) minimum-variance quadratic programs. The tests read the file and need no Python. Every function also has
closed-form or by-hand cases (exact cubics, the classic Rosenbrock and Nocedal-Wright examples, the covariance of the Brownian construction to 1e-14).

## 1. Interpolation of curves (`Interpolate.curve`, `Curve`)

Given nodes `(x_i, y_i)`, `i = 0 .. n-1`, with `x` strictly increasing, the curve is a polynomial `a_i + b_i t + c_i t^2 + d_i t^3` on each segment, `t = x - x_i`, `h_i = x_{i+1} - x_i`,
`delta_i = (y_{i+1} - y_i) / h_i`. Construction is `O(n)` time and memory; one evaluation is a binary search over the nodes (`O(log n)`) and a Horner step. A `Curve` is immutable and
shared freely between threads. Beyond the nodes the rule of `Extrapolation` applies: `ERROR` refuses in words, `FLAT` holds the end value (slope 0), `LINEAR` continues along the tangent at the end
node (the end slope). The integral over the extrapolated parts is exact for both.

| Kind | Definition | Continuity | Use |
|---|---|---|---|
| `LINEAR` | `y = y_i + delta_i t` | value | the plain choice; no overshoot; kinks at nodes |
| `LOG_LINEAR` | `ln y` is linear: `y = y_i exp(s_i t)`, `s_i = ln(y_{i+1}/y_i) / h_i` | value | positive quantities with a constant growth rate between nodes; all `y > 0` |
| `NATURAL_CUBIC` | cubic spline, `C2`, second derivative 0 at both ends | value, slope, curvature | smooth data; the ends are straightened |
| `NOT_A_KNOT_CUBIC` | cubic spline, `C2`, third derivative continuous at nodes 1 and `n-2` | value, slope, curvature | smooth data; reproduces every cubic exactly (scipy's default) |
| `MONOTONE_CUBIC` | PCHIP: Hermite cubic with Fritsch-Butland slopes | value, slope | data that must not overshoot, flat runs stay flat |

**Splines.** With second derivatives `m_i` at the nodes the spline is `b_i = delta_i - h_i (2 m_i + m_{i+1}) / 6`, `c_i = m_i / 2`, `d_i = (m_{i+1} - m_i) / (6 h_i)`, and continuity of the first derivative gives the
tridiagonal system `h_{i-1} m_{i-1} + 2 (h_{i-1} + h_i) m_i + h_i m_{i+1} = 6 (delta_i - delta_{i-1})`. The natural spline sets `m_0 = m_{n-1} = 0`. The not-a-knot spline asks that the third derivative `(m_{i+1} - m_i) / h_i`
is continuous at nodes 1 and `n-2`, which eliminates `m_0 = m_1 (1 + h_0/h_1) - m_2 h_0/h_1` (and the mirror at the other end) and leaves a tridiagonal system in `m_1 .. m_{n-2}`; with three nodes it is the parabola through them, with two the line.
*Algorithm:* the Thomas algorithm, without pivoting, which is stable here because the systems are strictly diagonally dominant. *Accuracy:* the values, slopes and integrals equal scipy's to `1e-12` relative on
the table nodes; a not-a-knot spline reproduces any cubic to rounding; natural end conditions bend the end of a cubic (the test shows it). *Complexity:* `O(n)` build.

**Monotone cubic (PCHIP).** At an interior node the slope is the weighted harmonic mean of the neighbouring secant slopes, `s_k = (w_1 + w_2) / (w_1/delta_{k-1} + w_2/delta_k)` with `w_1 = 2 h_k + h_{k-1}`, `w_2 = h_k + 2 h_{k-1}`, and zero where the secants change sign or either is zero.
The end slopes use the three-point formula, set to zero if the sign is wrong and to `3 delta` if the secants change sign and the slope is more than three times larger. The Hermite cubic then never leaves the range of its two end values,
so monotone data give a monotone curve (tested on a staircase with a flat run). The price is a continuous first derivative only.

**Slope and integral.** `slope(x)` is the derivative of the segment on the right of `x` (at the last node, of the last segment); `integral(a, b)` integrates the polynomials in closed form (for `LOG_LINEAR`, `(y_{i+1} - y_i) h_i / ln(y_{i+1}/y_i)`, and `y_i h_i` when the ends are equal) and
is negative when `b < a`; adding pieces gives the same total (tested). `values(Vec)` evaluates many points.

## 2. Surfaces (`Interpolate.surface`, `Surface`)

The grid values `z(i, j)` sit at `(x_i, y_j)` (rows follow `x`). The interpolant is the separable one: along `y` in each grid row with the chosen curve kind, then along `x` through the `n_x` values so obtained. For `LINEAR` this is **bilinear**
interpolation (exact on `a + bx + cy + dxy`), for `NATURAL_CUBIC` and `NOT_A_KNOT_CUBIC` it is **bicubic** (the tensor-product spline; the not-a-knot one is exact on every polynomial of degree 3 in each variable, and equals scipy's
`RectBivariateSpline(kx=3, ky=3, s=0)` to `1e-12`). Only these three kinds are allowed: `LOG_LINEAR` and `MONOTONE_CUBIC` are not linear in the data, so a second pass through slopes would not be the slope of the first. `slopeX` and `slopeY` are the exact partial derivatives
of the interpolant. Extrapolation applies per axis. *Complexity:* `O(n_x n_y)` build; one value costs `O(n_x + n_y)` (a spline over the `n_x` row values is built per call).

## 3. Optimisation (`Optimise`)

All functions are deterministic (same inputs, same bits) and use the library's own linear algebra. The objective and residual functions are small interfaces of this package (`Scalar`, `Objective`, `GradientFn`, `Residuals`); they must not keep the array they are given.

**Brent's root finder (`findRoot`).** Needs a bracket `[a, b]` with `f(a) f(b) <= 0`. Each step tries inverse quadratic interpolation or the secant step and falls back to bisection when the step leaves the bracket or shrinks it too slowly, so it never needs more
than about `3 log2((b - a)/tol)` evaluations and usually 8 to 12. Stops when the bracket is `2 eps |x| + tol/2` wide. A root at an end is returned at once; a bracket without a sign change fails in words. *Accuracy:* to the stated width (a root of odd multiplicity is as sharp as the function values allow).

**Brent's minimiser (`minimiseScalar`).** Golden-section steps with parabolic interpolation through the three best points, on a bracket `[a, b]` holding a local minimum of a unimodal function. *Accuracy:* about `sqrt(eps) |x|` (1.5e-8): near a minimum the function is flat to second order, so values cannot tell closer points apart. `O(1)` memory, 10 to 40 evaluations.

**Nelder-Mead (`nelderMead`).** The derivative-free simplex of `n + 1` points: reflect the worst point through the centroid of the others (factor 1), expand (2) if it is a new best, contract (1/2, outside or inside) if it is not better than the second worst, shrink towards the best (1/2) if the contraction fails.
A run stops when the spread of the vertex values is at most `fTolerance (1 + |f|)` and no vertex is farther than `xTolerance` from the best in any coordinate; a run that improved the best value by more than `1e-12` relative is followed by a restart from the best point with the (smaller) restart step, up to `maxRuns`, which cures the premature collapse of the simplex. The initial step is absolute: scale the variables first.
*Accuracy:* the Rosenbrock minimum to `1e-4`, the value to `1e-8`. *Complexity:* `O(n)` evaluations and `O(n log n)` work per iteration; practical to about ten variables. `Garch.fit` uses this function (the private simplex of the first statistics release is gone): its results are unchanged.

**L-BFGS (`lbfgs`).** Limited-memory BFGS: the search direction is `-H_k g_k` with `H_k` the inverse-Hessian approximation built from the last `m` pairs `(s_i, y_i)` by the two-loop recursion (scaled by `s'y / y'y`); the step length satisfies the strong Wolfe conditions (`c1 = 1e-4`, `c2 = 0.9`) by bracketing and bisection zoom, which guarantees `s'y > 0` so every pair is usable (a pair that fails the test is dropped). With no gradient function it uses central differences with steps
`cbrt(eps) max(1, |x|)` (`2n` evaluations per gradient, accurate to about `1e-10` relative). Stops when the largest gradient component is at most `gradientTolerance max(1, |f|)`. *Accuracy:* the Rosenbrock function in 2, 10 and 40 variables to `1e-5` in each coordinate; an ill-conditioned quadratic (condition number `1e6`) to `1e-6`. *Complexity:* `O(m n)` work and memory per iteration plus the evaluations (usually one or two per iteration).

**Levenberg-Marquardt (`levenbergMarquardt`).** Minimises `1/2 sum r_i(p)^2` for residuals `r`. With the Jacobian `J` (central differences, `2n` residual evaluations per iteration), each step solves `(J'J + lambda diag(J'J)) d = -J'r`; if the cost falls the step is taken and `lambda` divided by 10, otherwise `lambda` is multiplied by 10 and the step recomputed. It converges quadratically near a zero-residual solution and like Gauss-Newton on small residuals, and degrades gracefully to scaled gradient descent far away. Stops on a relative cost gain below `fTolerance`, a step below `xTolerance (1 + |p|)`, or a gradient below `gradientTolerance`.
*Accuracy:* parameters equal scipy's `least_squares(method="lm")` to `1e-6` relative on the exponential and saturating fits, the cost to `1e-9`; an exactly fitting model is recovered to `1e-7`. *Complexity:* `O(count n^2 + n^3)` per iteration.

**Linear programs (`linearProgram`).** Minimise `c.x` subject to `A_ub x <= b_ub`, `A_eq x = b_eq`, `x >= 0` (either block may be null). Two-phase dense tableau simplex: rows with negative right sides are negated, slack, surplus and artificial variables are added, phase 1 minimises the sum of artificials (a positive minimum means `INFEASIBLE`),
phase 2 minimises `c`; **Bland's rule** (the lowest-index entering variable, ties in the ratio test to the lowest basis index) prevents cycling. An unbounded direction gives `UNBOUNDED`; redundant equality rows are handled (their artificial variable stays at zero). *Accuracy:* an exact vertex up to the pivot tolerance 1e-9; the objective of the random test problems equals HiGHS's to `1e-8`. *Complexity:* `O(rows (rows + n))` per pivot; for problems up to a few hundred rows (larger ones belong to a sparse solver, a later native module).

**Quadratic programs (`quadraticProgram`).** Minimise `1/2 x'Hx + q'x` subject to `A_eq x = b_eq`, `G x <= h` for symmetric positive semi-definite `H`. The **primal active-set method**: a feasible start from `linearProgram` (the variables split into positive and negative parts), an empty working set,
then each step solves the KKT system `[H A'; A 0] [p; mu] = [-g; 0]` for the equality and working constraints. If `p = 0`, a negative multiplier of a working inequality releases it (the most negative first); if none is negative the point is optimal. Otherwise the step is cut at the nearest constraint that would be violated, which joins the working set.
`H` must be positive definite on the null space of the working constraints; otherwise (a linear objective with nothing to bound it) the call fails in words. *Accuracy:* the KKT conditions to `1e-9` of the data scale; the long-only minimum-variance problems of the table match SLSQP's value to `1e-9` and its weights to `1e-5`; the Nocedal-Wright example 16.4 gives `(1.4, 1.7)` to `1e-10`. *Complexity:* `O((n + m)^3)` per step.

## 4. Simulation (`Simulate`)

Every function takes its standard normal numbers as a matrix (rows are paths or draws), so a pseudo-random stream (`standardNormals`) and a Sobol sequence mapped through `Special.normalQuantile` drive the same code, and the numbers used are those of the caller's stream (one per entry, reproducible).

**Factor draws (`pcaLoadings`, `factorDraws`).** For a covariance matrix `C = V diag(lambda) V'`, the loadings `A` hold the columns `sqrt(lambda_j) v_j` of the `k` largest eigenvalues; `mean + A z` with `z` standard normal has covariance `A A' = sum_{j<=k} lambda_j v_j v_j'`, equal to `C` when all components are kept and
the part of `C` the factors explain otherwise. Unlike a Cholesky factor this works for any positive semi-definite matrix, including one of deficient rank (tested on a rank-2 matrix in four dimensions: the draws satisfy the linear relations exactly). Negative eigenvalues from rounding are treated as zero. *Accuracy:* `A A'` reproduces `C` to `1e-13`. *Complexity:* `O(p^3)` (Jacobi), `O(count p k)` for the draws.

**Resampling (`resampleIndices`, `resample`).** `count` indices `floor(u n)` drawn with replacement (one stream number each; the bias of the multiplication is below `2^-53 n`). With `blockLength > 1` the **circular block bootstrap**: blocks of consecutive indices (wrapping at the end) start at drawn positions, the last block is cut to fit, which keeps the serial dependence inside a block.
Use it for the standard error of any statistic of a sample (Tutorial 8 resamples a value-at-risk).

**Brownian paths (`brownianPaths`).** Standard Brownian motion on `0 < t_1 < .. < t_m` from `m` normals per path. `SEQUENTIAL`: `W(t_i) = W(t_{i-1}) + sqrt(t_i - t_{i-1}) z_i`. `BRIDGE`: `z_1` gives the endpoint `W(t_m) = sqrt(t_m) z_1`; then the midpoint index `k` between indices `l < r`
already placed is `W_k = ((t_r - t_k) W_l + (t_k - t_l) W_r) / (t_r - t_l) + sqrt((t_k - t_l)(t_r - t_k)/(t_r - t_l)) z`, filled breadth-first (the midpoint of the whole interval, then of each half, ...). Both give paths of the same distribution, `cov(W(s), W(t)) = min(s, t)`; the bridge concentrates the variance in the first coordinates, which is what makes a Sobol sequence
(whose first dimensions are the best distributed) more accurate on path-dependent averages: Tutorial 8 shows the error of `E[S(1)]` falling from 0.11 to 0.02 with 1024 points. The tests check the covariance exactly: feeding the `m` unit vectors, `sum_k W_{ki} W_{kj} = min(t_i, t_j)` to `1e-14` for both orders, for 1 to 33 times.

**Geometric Brownian motion (`geometricBrownianPaths`).** `S(t) = s_0 exp((mu - sigma^2/2) t + sigma W(t))`: the exact transition, with no time-stepping error at any grid, with `W` from `brownianPaths`. `E S(t) = s_0 e^{mu t}` and `Var ln S(t) = sigma^2 t` hold (tested on 40,000 paths within four standard errors, both orders; the zero-normals path equals the closed form to `1e-12`).

**Mean-reverting Gaussian process (`meanRevertingPaths`).** `dX = a (m(t) - X) dt + sigma dW` (Ornstein-Uhlenbeck; with a level that changes by step it is the Vasicek and Hull-White short-rate form) with the level constant on each step: `X(t_{i+1}) = m_i + (X(t_i) - m_i) e^{-a dt} + sigma sqrt((1 - e^{-2 a dt}) / (2 a)) z`, the exact transition, with `1 - e^{-2 a dt}` taken as `-expm1(-2 a dt)` for accuracy at small `a dt`.
For `a = 0` it is Brownian motion whose drift is the level. The step variance and mean equal their closed forms (tested). *Complexity of all path functions:* `O(paths m)` time and memory.

## 5. Quadratic forms (`QuadraticForms`)

**Root (`root`).** `K = sqrt(w' R w)` for weights `w` and a symmetric matrix `R` (a correlation or covariance matrix). `R` must be square with `w`'s length and symmetric to `1e-12` relative to its largest entry; the form is computed in the library's pairwise order; a form that is negative by more than
rounding (`1e-12` of the sum of the absolute terms) means `R` is not positive semi-definite and the call is refused in words (repair it with `nearestCorrelation` of [Numerics, part 2](NUMERICS-2.md)); a smaller negative is zero. Correlation 0 gives the root of the sum of squares, 1 the plain sum, -1 the difference. *Accuracy:* relative `1e-13` against numpy on seeded matrices of 1, 2, 5 and 12 parts. `O(m^2)` time, `O(m)` memory.

**Euler shares (`eulerShares`).** The parts `w_i (R w)_i / K`: they add up to `K` (tested to `1e-13`) and each is the derivative of `K` with respect to scaling part `i`. All zeros when `K = 0`.

**Two levels (`bucketedRoot`).** Parts in groups `b` with within-group matrices `R_b` and a matrix `G` between groups: `K_b = sqrt(s_b' R_b s_b)`, `S_b` = the sum of group `b`'s parts, clamped to `[-K_b, K_b]` when asked, and
`total = sqrt(sum_b K_b^2 + sum_{b != c} G_bc S_b S_c)` (the diagonal of `G` is ignored). The result (`BucketedRoot`) holds the total, each `K_b` and each (clamped) `S_b`. Clamping keeps the total real when the sums of the groups are large compared with their
roots; without it, or with a `G` that is not a correlation matrix, the final argument can be negative and is refused in words. With one group the total equals `root` exactly. `O(sum m_b^2 + B^2)`.

**Reduction (`rootReduction`).** `1 - K / sum(parts)`: the fraction of the plain sum that the correlations remove; 0 for perfect correlation. The parts must be non-negative with a positive sum.

## 6. Integration (`Quadrature`)

Preview: may still change. The integrand is a `Scalar` (a function of one variable).

**Simpson (`simpson(f, a, b, n)`).** `n` equal intervals, `n` even and at least 2, finite bounds: `(h/3)(f_0 + 4 f_1 + 2 f_2 + ... + 4 f_{n-1} + f_n)`; exact for cubics, error `-(b - a) h^4 f''''(xi) / 180`.

**Adaptive (`integrate(f, a, b, options)`).** The 7-point Gauss rule embedded in the 15-point Kronrod rule; the interval of largest error estimate is halved until the total estimate is at most `max(tolerance, relTolerance |value|)`, or there are `maxIntervals` intervals (`converged` false). Either bound may be infinite (the range is mapped onto a finite one), and no end point is evaluated, so an integrable end-point singularity is handled. The result (`IntegralResult`) holds the value, the error estimate, the evaluations, the intervals and `converged`. The error is an estimate, not a bound: a feature much narrower than the interval can be missed. *Accuracy:* closed-form integrals to `1e-12` relative, `1e-9` with an end-point singularity. Deterministic; a NaN from `f` gives NaN.

## Not provided

Sparse and interior-point solvers, constrained nonlinear optimisation, global optimisers, stochastic volatility paths and any pricing from the draws are out (the last by design: this library takes numbers and returns numbers). There are no native or SIMD versions of the dense kernels used here.

See also: the [cookbook](../COOKBOOK.md) (recipes 11, 12, 13, 17), [choosing the right function](CHOOSING.md) and [pitfalls and memory](PITFALLS.md).

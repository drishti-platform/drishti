<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Optimise

## `RootResult findRoot(Scalar f, double a, double b, double tolerance)`

A root of `f` in `[a, b]` by Brent's method (bisection, secant and inverse quadratic interpolation, never worse than bisection). `f(a)` and `f(b)` must differ in sign (or one of them be zero).

- since: 0.1.0
- complexity: at most about 3 log2((b - a) / tolerance) evaluations; O(1) memory
- accuracy: the root is within 2 eps |x| + tolerance / 2 of an exact root of the bracket

## `MinResult minimiseScalar(Scalar f, double a, double b, double tolerance)`

The minimiser of `f` in `[a, b]` by Brent's method (golden section with parabolic interpolation). It finds a local minimum of a unimodal function; the position is accurate to about `sqrt(eps)` relative, the limit of any method that compares values.

- since: 0.1.0
- complexity: about 10 to 40 evaluations; O(1) memory
- accuracy: position within 1.5e-8 |x| + tolerance / 3 of a local minimum of a smooth function

## `MinResult nelderMead(Objective f, double[] start, NelderMeadOptions options)`

Minimises `f` from `start` by the Nelder-Mead simplex (reflection 1, expansion 2, contraction 1/2, shrink 1/2), restarted from the best point while a restart still improves the value (see `NelderMeadOptions`). It needs no derivatives and tolerates noise at the level of the tolerances; it is slow in many variables (use it up to about ten) and can stall on ridges, which is what the restarts are for.

- since: 0.1.0
- complexity: O(n) evaluations per iteration, O(n^2) memory
- accuracy: value within fTolerance of a local minimum on smooth problems; the point is accurate to about sqrt(fTolerance) relative on a non-degenerate minimum (the Rosenbrock and Powell tables)

## `double[] numericalGradient(Objective f, double[] x)`

The gradient of `f` at `x` by central differences with steps `cbrt(eps) max(1, |x_i|)`.

- since: 0.1.0
- complexity: 2n evaluations; O(n) memory
- accuracy: relative error about eps^(2/3) (3.7e-11) times the third derivative scale on smooth functions

## `MinResult lbfgs(Objective f, GradientFn gradient, double[] start, LbfgsOptions options)`

Minimises a smooth function by limited-memory BFGS: the inverse Hessian is built from the last `memory` steps by the two-loop recursion, the step length satisfies the strong Wolfe conditions (so the curvature pairs are always usable). `gradient` may be null, then central differences are used (2n evaluations per gradient).

- since: 0.1.0
- complexity: O(n memory) work per iteration plus the gradient and 1 to 5 function evaluations; O(n memory) memory
- accuracy: the gradient's largest component is at most gradientTolerance max(1, |f|) at convergence (the Rosenbrock and quadratic tables)

## `MinResult levenbergMarquardt(Residuals residuals, int count, double[] start, LmOptions options)`

Minimises `1/2 sum r_i(p)^2` by the Levenberg-Marquardt method: the step solves `(J^T J + lambda diag(J^T J)) d = -J^T r`, `lambda` falls tenfold after a step that lowers the cost and rises tenfold after one that does not. The Jacobian `J` is taken by central differences (2n residual evaluations). `count` is the number of residuals.

- since: 0.1.0
- complexity: O(count n^2 + n^3) per iteration plus 2n residual evaluations; O(count n) memory
- accuracy: parameters of an exactly fitting model to 1e-8 relative, of a noisy fit to the accuracy of the finite-difference Jacobian (the exponential and rational fit tables against scipy)

## `ConstrainedResult linearProgram(Vec c, Mat aUb, Vec bUb, Mat aEq, Vec bEq)`

Solves `minimise c.x subject to A_ub x <= b_ub, A_eq x = b_eq, x >= 0` by the two-phase simplex method on a dense tableau with Bland's rule (no cycling). Either constraint block may be null. Meant for small problems (up to a few hundred variables and constraints); it reports infeasible and unbounded problems in the status.

- since: 0.1.0
- complexity: O(rows (rows + n)) per pivot, usually O(rows) pivots; O(rows (rows + n)) memory
- accuracy: exact vertex up to the pivot tolerance 1e-9 of the scaled data; the objective of the test problems matches scipy's HiGHS to 1e-9

## `ConstrainedResult quadraticProgram(Mat h, Vec q, Mat aEq, Vec bEq, Mat g, Vec hUb)`

Solves `minimise 1/2 x.H x + q.x subject to A_eq x = b_eq, G x <= h` for a symmetric positive semi-definite `H` by the primal active-set method. A feasible start comes from `linearProgram` (variables split into positive and negative parts), the working set starts empty, and each step solves the KKT system of the equality and working constraints. `H` must be positive definite on the null space of the working constraints at every step (a strictly convex problem always is); otherwise the call fails with a `MathException`. Either constraint block may be null. Meant for small problems.

- since: 0.1.0
- complexity: O((n + m)^3) per active-set step, at most a few times n + m steps; O((n + m)^2) memory
- accuracy: the KKT conditions hold to 1e-9 of the data scale; the long-only minimum-variance tables match scipy SLSQP's value to 1e-9

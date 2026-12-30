<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Regression

## `RegressionFit ols(Mat x, Vec y, boolean intercept)`

Ordinary least squares by QR, with the classical standard errors, t statistics, p values and R squared.

- since: 0.1.0
- complexity: O(2 n k^2) time, O(n k) memory for n rows and k parameters
- accuracy: Wampler 1 (a degree-5 polynomial in the exact-fit test of the NIST StRD set) recovered to 1e-7 relative; against numpy lstsq and scipy t p values on seeded data to 1e-11 relative; cross-checked with Apache Commons Math 3.6.1 OLS to 1e-9

## `RegressionFit wls(Mat x, Vec y, Vec weights, boolean intercept)`

Weighted least squares: minimises `sum w_i (y_i - x_i b)^2`; weights must be finite and not negative, rows of weight zero are ignored.

- since: 0.1.0
- complexity: O(2 n k^2) time, O(n k) memory
- accuracy: as ols on the rows scaled by sqrt(w); with equal weights bit-identical to ols; against numpy on seeded data to 1e-11 relative

## `RegressionFit ridge(Mat x, Vec y, double lambda, boolean intercept)`

Ridge regression: minimises `||y - b0 - X b||^2 + lambda ||b||^2`; the intercept is not penalised (the columns and the response are centred first) and the columns are not rescaled, so standardise them beforehand if their units differ. The degrees of freedom are the residual count less the effective parameters `sum d_j^2 / (d_j^2 + lambda)`; there are no classical standard errors (NaN).

- since: 0.1.0
- complexity: O(n p min(n, p)) time per Jacobi sweep, O(n p) memory
- accuracy: closed form (X'X + lambda I)^-1 X'y through the SVD, no squared condition number; against numpy solve on seeded data to 1e-11 relative; lambda 0 equals ols

## `RegressionFit huber(Mat x, Vec y, double c, boolean intercept)`

Huber's M-estimator of regression by iteratively reweighted least squares: weights `min(1, c s / |r|)` for residual `r` and the scale `s = median |r| / 0.6745` re-estimated every iteration, started at the least squares fit; `c` 1.345 gives 95 percent efficiency at normal errors. Standard errors use Huber's asymptotic formula `s^2 mean(psi^2) / mean(psi')^2 (X'X)^-1`. Fails in words when it has not converged in 200 iterations.

- since: 0.1.0
- complexity: O(2 n k^2) per iteration, typically 10 to 30 iterations; O(n k) memory
- accuracy: fixed point reached to 1e-10 relative in the coefficients; against an independent numpy implementation of the same iteration on seeded data to 1e-8 relative

## `double[] residuals(Mat x, Vec y, RegressionFit fit)`

The residuals `y - X b` of a fitted model, in the order of the rows.

- since: 0.1.0
- complexity: O(n p) time, O(n) memory
- accuracy: one multiply-add per term, left to right

## `RegressionFit olsOfSpan(Span rows, int regressors, boolean intercept)`

Ordinary least squares of a table larger than the heap: the span holds rows of `regressors + 1` values (the regressors, then the response), read chunk by chunk through a `RegressionAccumulator` in constant memory.

- since: 0.1.0
- complexity: O(n k^2) time, O(k^2) memory
- accuracy: see RegressionAccumulator: normal equations on centred cross-products, 1e-9 relative on well-conditioned problems, bit-identical whatever the chunk lengths

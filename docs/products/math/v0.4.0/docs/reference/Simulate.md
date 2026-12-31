<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Simulate

## `Mat standardNormals(RandomStream stream, int rows, int cols)`

A `rows x cols` matrix of standard normal numbers, row by row, one stream number each.

- since: 0.1.0
- complexity: O(rows cols) time and memory
- accuracy: exact given the stream (the normal quantile of each uniform number)

## `Mat pcaLoadings(Mat covariance, int components)`

The loadings `A` (p x k) of the `k` largest principal components of a covariance matrix: column j is `sqrt(lambda_j) v_j`, so `A A^T` is the covariance matrix restricted to those components, and `mean + A z` with standard normal `z` (length k) has that covariance. The factor works for any positive semi-definite matrix, including one of deficient rank, where a Cholesky factor does not exist.

- since: 0.1.0
- complexity: O(p^3) time, O(p^2) memory (Jacobi eigen decomposition)
- accuracy: A A^T reproduces the covariance matrix to 8 p eps ||C|| when all components are kept; tiny negative eigenvalues of rounding are treated as zero

## `Mat factorDraws(Mat normals, Vec mean, Mat loadings)`

Draws `mean + A z` for every row `z` of `normals` (`count x k`); the result is `count x p`.

- since: 0.1.0
- complexity: O(count p k) time, O(count p) memory
- accuracy: exact (left to right sums)

## `int[] resampleIndices(RandomStream stream, int n, int count, int blockLength)`

Bootstrap indices into a sample of `n`: `count` indices drawn with replacement, one stream number each (`floor(u n)`). With `blockLength > 1` the circular block bootstrap: blocks of consecutive indices (wrapping around the end) starting at uniformly drawn positions, the last block cut to fit, which keeps the serial dependence of a time series.

- since: 0.1.0
- complexity: O(count) time and memory
- accuracy: exact given the stream; the index floor(u n) has probability within 2^-53 n of 1/n

## `double[] resample(Vec data, RandomStream stream, int count, int blockLength)`

The values of `data` at `resampleIndices` drawn from the stream: one resample of `count` values.

- since: 0.1.0
- complexity: O(count) time and memory
- accuracy: exact given the stream

## `Mat brownianPaths(Mat normals, Vec times, PathOrder order)`

Standard Brownian motion on the grid `0 < t_1 < ... < t_m` from standard normals: row `r` of `normals` (`paths x m`) gives the path `W(t_1) ... W(t_m)` of row `r` of the result, with `W(0) = 0`. The two orders give paths of the same distribution (`cov(W(s), W(t)) = min(s, t)`) from different numbers; see `PathOrder`.

- since: 0.1.0
- complexity: O(paths m) time and memory
- accuracy: the covariance of the paths given by the unit normals is min(s, t) to 4 eps, in both orders (tested exactly)

## `Mat geometricBrownianPaths(Mat normals, Vec times, double s0, double drift, double volatility, PathOrder order)`

Geometric Brownian motion `dS = mu S dt + sigma S dW` sampled exactly at the times: `S(t) = s0 exp((mu - sigma^2/2) t + sigma W(t))` with the Brownian paths of `brownianPaths`. No time-stepping error at any grid.

- since: 0.1.0
- complexity: O(paths m) time and memory
- accuracy: exact transition: E[S(t)] = s0 e^(mu t) and Var[ln S(t)] = sigma^2 t hold for the quantiles of the generating normals (tested against the closed forms)

## `Mat meanRevertingPaths(Mat normals, Vec times, double x0, double speed, Vec levels, double volatility)`

The mean-reverting Gaussian process `dX = a (m(t) - X) dt + sigma dW` (Ornstein-Uhlenbeck; with a time-dependent level it is the Vasicek and Hull-White form) sampled exactly at the times, with the level `m` constant on each step: `X(t_{i+1`) = m_i + (X(t_i) - m_i) e^(-a dt) + sigma sqrt((1 - e^(-2 a dt)) / (2 a)) z}. `levels` holds one level per step (the level in force from `t_i` to `t_{i+1`}, `t_0 = 0`). With speed `a = 0` it is Brownian motion whose drift is the level.

- since: 0.1.0
- complexity: O(paths m) time and memory
- accuracy: exact transition: mean and variance of every step equal the closed forms (tested); one-step variance computed with expm1 for small a dt

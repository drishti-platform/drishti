---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Choosing the right function"
covers: math-core 0.1.0, math-arrow 0.1.0, math-frame 0.1.0
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Choosing the right function

The library has several functions for most jobs, because the jobs differ in what they assume about the data and how much memory they may use. This page
starts from the job. The first column is the question, the second is the function to use, the third says when to use something else. The memory column
speaks of the heap of the calling process: "O(1)" means a constant independent of the data length; "span" means the function reads a `Span` chunk by
chunk and so works on data larger than the heap and larger than 2 GiB. The signatures, accuracy and cost of every function are in the generated
[reference](../reference/README.md); short examples are in the [cookbook](../COOKBOOK.md); the traps are in [pitfalls and memory](PITFALLS.md).

## 1. Sums, sorting and reductions

| I want | Use | Instead use / note |
|---|---|---|
| The sum of a column | `Reduce.sum(Vec)` | `SpanReduce.sum(Span)` for data in chunks or mapped files; both give the same bits for the same values |
| A dot product, a norm | `Reduce.dot`, `Reduce.norm2` | `Blas.gemv` for many dot products against one vector |
| The smallest or largest value, and where | `Reduce.min/max`, `argmin/argmax` | NaN is ordered by the IEEE total order in sorting, but is an error in statistics: clean first |
| A sorted copy, the order of the values | `Sorting.sorted`, `Sorting.argsort` | `Sorting.select(x, k)` when you need one order statistic (O(n) expected) |
| The k worst items | `Sorting.topK(x, k, largest)` | a full sort only if you need all of them |

## 2. Matrices

| I want | Use | Instead use / note |
|---|---|---|
| A matrix product, `A x` | `Blas.gemm`, `Blas.gemv` | `Sparse.multiply` when most entries are zero |
| Solve `A x = b`, A square | `Decompose.solve` (LU) | `cholesky(A).solve` if A is symmetric positive definite (half the work, and a failure tells you it is not); `Csr` + `conjugateGradient` for a large sparse symmetric positive definite A |
| Solve a least squares problem | `Decompose.leastSquares` (QR) | `Svd.solve` when the columns may be collinear (minimum-norm answer); `Regression.ols` when you also need standard errors |
| The factor of a covariance for draws | `Decompose.cholesky(cov).l()` | `pivotedCholesky` when the matrix is only semi-definite (rank below its order); `nearestCorrelation` first when it is not a valid correlation matrix |
| A repaired correlation matrix | `Decompose.nearestCorrelation` | do not clip eigenvalues by hand: the result is no longer a correlation matrix |
| Principal axes of a covariance | `Decompose.symmetricEigen` | `Pca.fit` for observations, `Pca.ofCovariance` for a summary accumulated in one pass |
| Rank, condition number, low-rank approximation | `Decompose.svd` | rank from the SVD needs a tolerance chosen from the units of the data ([Tutorial 11](../tutorials/11-spectra-and-low-rank.md)) |
| A transform, a period, a long convolution | `Fft.forward`, `Series.dominantPeriod`, `Fft.convolve` | the direct sum for a short kernel; remove trends before reading a spectrum |

## 3. Descriptive statistics

| I want | Use | Instead use / note |
|---|---|---|
| Mean, variance, skewness, kurtosis in one pass | `Moments.summary` | `MomentsAccumulator` to merge partial results of shards; `summaryOfSpan` for chunked data |
| An exact quantile of data in memory | `Quantiles.quantile(x, p, rule)` | `quantiles` for many probabilities (sorts once); `quantileSorted` if you already sorted |
| An exact quantile of data not in memory | `Quantiles.quantileOfSpan` | a sketch if two passes over the data are too many |
| An approximate quantile in one pass | `Sketches.kllQuantile` (rank error), `digestQuantile` (accurate in the tails) | the exact function when the tail value matters more than the rank |
| Distinct values, heavy hitters | `Sketches.distinctCount`, `Sketches.heavyHitters` | a hash set when the count fits in memory and must be exact |
| Correlation of two variables | `Covariance.correlation` | `Ranks.spearman` for monotone but non-linear relations or outliers |
| A covariance matrix | `Covariance.covarianceMatrix(Mat)` | `covarianceOfSpan` or `CovarianceAccumulator` for rows streamed in chunks |
| Weighted mean or variance | `Moments.weightedMean`, `weightedVariance` | state the weight kind: frequency, reliability, or none |

## 4. Distributions, tests and random numbers

| I want | Use | Instead use / note |
|---|---|---|
| A probability, a density or a quantile | `Distributions.normal(...)` and the 12 other families: `cdf`, `pdf`, `quantile` | `Special.normalCdf/normalQuantile` for the standard normal without an object |
| Independent draws | `Philox4x32(seed, stream)` with `Distribution.sample` | one stream per task: streams of different numbers never overlap, so results do not depend on the thread count |
| A low-discrepancy sequence | `Sobol` | the advantage is for smooth integrands of modest effective dimension and shrinks as the dimension grows; use the random digital shift (`new Sobol(dim, stream)`) to get an error estimate from independent repeats; pseudo-random draws otherwise |
| Correlated normal or Student draws | `Draws.multivariateNormal`, `multivariateT` | `Simulate.factorDraws` with PCA loadings when 10 factors explain 99% of 500 variables |
| Compare a mean with a value, or two means | `HypothesisTests.tTest`, `welchTTest` | `Ranks`-based tests are not in 0.1.0 |
| Is the sample normal, or from a given distribution | `jarqueBera`, `kolmogorovSmirnov` | `kolmogorovSmirnovTwoSample` to compare two samples |
| Counts against expected counts | `chiSquaredGoodnessOfFit` | expected counts below 5 need an exact test (not in 0.1.0) |
| Is a rate of exceedances the expected one, and are they independent | `HypothesisTests.kupiecProportionOfFailures`, `christoffersenIndependence` | the regulatory traffic light is Drishti Quant's (drishti-risk `docs/quant/README.md`) |

## 5. Regression, time series and robustness

| I want | Use | Instead use / note |
|---|---|---|
| A linear fit with standard errors, data in memory | `Regression.ols` | `wls` for known weights; `ridge` for collinear regressors |
| The same on millions of rows | `Regression.olsOfSpan`, `RegressionAccumulator` | memory is O(k^2), independent of the rows ([Tutorial 6](../tutorials/06-tall-regression.md)) |
| A fit that outliers must not pull | `Regression.huber` | `Robust.theilSen` for a single regressor (breakdown 29%) |
| A typical value with outliers | `Robust.huberLocation`, `trimmedMean`, `mad` | the plain mean when the data are known to be clean |
| Replace the extremes | `Robust.winsorise` | trimming removes values and changes the count |
| A covariance with heavy tails | `Robust.tCovariance` | `Covariance` when the data are close to normal |
| Relative changes, cumulative figures, drawdown | `Series.relativeChanges`, `logChanges`, `cumulativeSum`, `cumulativeReturns`, `drawdown` | |
| A series on other times | `Series.resample` | `Interpolate.curve` for splines or extrapolation |
| A histogram | `Moments.histogram` | `Quantiles` when only cut points are needed |
| Smoothed or rolling statistics | `Series.rollingMean/Variance/Max/Min`, `ewma`, `ewmaVariance` | the frame windows when the data are in a frame ([Tutorial 9](../tutorials/09-frames-to-maths.md)) |
| Persistence, an autoregression | `Series.autocorrelation`, `partialAutocorrelation`, `autoregression` | |
| Time-varying volatility | `Series.ewmaVariance` (one parameter, fixed) | `Garch.fit` (estimates the parameters; needs at least 50 returns, and the parameters are only as accurate as the estimator allows, about 0.01 for 2000 returns) |

## 6. Applied maths

| I want | Use | Instead use / note |
|---|---|---|
| The root of a quadratic form, its shares, a two-level root | `QuadraticForms.root`, `eulerShares`, `bucketedRoot` | `rootReduction` for the fraction the correlations remove; finance measures are Drishti Quant's (drishti-risk `docs/quant/README.md`) |
| Values between nodes | `Interpolate.curve` | `MONOTONE_CUBIC` to avoid overshoot, `NOT_A_KNOT_CUBIC` for smoothness, `LINEAR` for what the market convention says |
| A surface | `Interpolate.surface` | bilinear for robustness, bicubic for smoothness |
| Solve for a level, minimise | `Optimise.findRoot`, `minimiseScalar` | `nelderMead` (no gradient), `lbfgs` (gradient), `levenbergMarquardt` (residuals), `linearProgram`, `quadraticProgram` |
| An integral | `Quadrature.integrate` | `Quadrature.simpson` for a fixed number of evaluations of a smooth function |
| Paths | `Simulate.geometricBrownianPaths`, `brownianPaths`, `meanRevertingPaths` | `PathOrder` chooses the construction: Brownian bridge puts the first Sobol dimensions on the large moves |
| A standard error of any statistic | `Simulate.resample` | block length above 1 for serially correlated data |

## 7. Tables of data

| I want | Use | Note |
|---|---|---|
| Filter, group, join, pivot, window a table, then run the maths | `Frame` and `LazyFrame` (Java engine) | a float64 column is a `Vec`: no copy into the maths ([Tutorial 9](../tutorials/09-frames-to-maths.md)); the contract is [FRAME-CONTRACT](../FRAME-CONTRACT.md) |
| Columns from Arrow | `ArrowViews.vec`, `span` | [Tutorial 10](../tutorials/10-arrow-in-and-out.md) |
| Data larger than the heap | `MappedFile`, `Workspace`, `Span` | [MEMORY.md](../MEMORY.md), [Tutorial 2](../tutorials/02-larger-than-the-heap.md) |

## Coming

The Python runtime is built in the platform repositories (the worker seam, the SDK and the framework's compute module), not in this library; nothing on this page depends on it.

- **Native libraries** are built: `math-native-openblas` runs BLAS and LAPACK through OpenBLAS behind the same functions, with the Java code as the reference and the fallback; see
  [Native linear algebra](NATIVE-LINALG.md), [NATIVE.md](../NATIVE.md) and [Tutorial 13](../tutorials/13-native-or-java.md).
- **The Python runtime.** Pack-declared Python functions called from Java and from the engine, with one SDK, a function manifest, a defined mapping of types
  and nulls, a memory limit and a security model; Arrow Flight for workers on another machine is a design only. The runtime is [PYTHON-RUNTIME.md](../PYTHON-RUNTIME.md) and
  [PYTHON-FLIGHT.md](../PYTHON-FLIGHT.md). The recorded rule for risk numbers is that official figures are computed in Java on the server and Python is for
  analytics, transforms and models; this library's measures are the Java ones.
- **A Polars frame engine** reached through the Python runtime, with the Java engine as the fallback: designed in the frames guide, section 5, and [FRAME-CONTRACT](../FRAME-CONTRACT.md).

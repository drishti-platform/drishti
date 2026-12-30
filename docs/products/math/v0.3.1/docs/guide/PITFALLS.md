---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Memory on large data, numerical accuracy and pitfalls, area by area"
covers: math-core 0.1.0, math-arrow 0.1.0, math-frame 0.1.0
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Memory on large data, accuracy and pitfalls

For each public area: what happens to memory when the data is large, how accurate the answer is and why, and the mistakes people make. The costs are
the `complexity` lines of the [reference](../reference/README.md), collected; the formulas are in the guides named at each heading. **n** is the number of
values or rows, **p** the number of columns, **k** the number of parameters. "Heap" is the Java heap of the caller; "off-heap" is memory the host or the
[Workspace](../MEMORY.md) owns. Nothing here changes behaviour: it is where to look before a long run.

## The rules that hold everywhere

1. A `Vec`, `Mat` or `Span` argument is **never copied** unless the function says so in its complexity line (its "memory" figure then includes the copy).
2. **One summation order** (fixed blocks of 128, pairwise) is used by every sum, dot product, mean, variance and matrix product, so the same values give the same bits
   whatever the storage (heap, direct, mapped, Arrow), the chunking or the machine. Error grows like `log n`, not `n`.
3. A function that takes a `Span` reads it **once or a few times, in order**; its heap use does not grow with the data. A function that takes only a `Vec` may need
   a heap copy (for example anything that sorts: `Quantiles.quantile`, `Var`, `Robust`).
4. NaN is **refused in words** by the statistics rather than passed through; an infinite value is refused where it has no meaning. Clean data before the call, or
   use `ArrowViews.nullsAsNaN` and decide what the hole means.
5. Results that are small (a number, a `Summary`, a `Mat` of order p) live on the heap; results that are as long as the input (`Series.rolling...`, `Simulate.*Paths`, `Draws`) are the
   caller's to size: 10 million draws of 20 factors is 1.6 GB.

## Core numerics ([NUMERICS](NUMERICS.md), [Tutorial 1](../tutorials/01-views-and-cholesky.md))

| | |
|---|---|
| **Memory** | reductions O(log n) on a view of any size; `sorted`, `argsort`, `select` copy the data (8n bytes); `topK` n + k; `gemm` O(1) beyond the result (a tile on the stack) |
| **Accuracy** | each `gemm` cell equals the dot product of its row and column bit for bit; sums are pairwise, error about `log2(n / 128)` times the unit round-off times the sum of absolute values |
| **Pitfalls** | NaN sorts last under the total order and `-0.0` before `0.0`; a `Vec` view of a `MutableVec` sees later writes; stride-1 views are fastest, a transposed view of a large matrix in a `gemm` is slower, not wrong; a 100,000 square matrix has 80 GB: it will not fit and `Mat` is limited to `int` dimensions, so use a `Span` and the chunked reductions |

## Memory and Arrow ([MEMORY](../MEMORY.md), [Tutorials 2](../tutorials/02-larger-than-the-heap.md) and [10](../tutorials/10-arrow-in-and-out.md))

| | |
|---|---|
| **Memory** | a `Span` of mapped files: resident memory follows what is read; the `Workspace` has a byte cap and spills to a mapped file above it (or refuses, in words, if no spill folder is given); leases are O(1) per access |
| **Accuracy** | nothing is converted: Arrow float64 and mapped float64 data are read as the same bits |
| **Pitfalls** | keeping a `Vec` after the host released the buffer (spans check a lease, bare views cannot); an Arrow column with nulls is refused; the off-heap slabs count against `-XX:MaxDirectMemorySize` (the host sets it from the workspace cap); spill files `drishti_math_scratch_<pid>_<n>.bin` are removed on `close()`, so a crash leaves them in the spill folder the host named |

## Decompositions, sparse systems and FFT ([NUMERICS-2](NUMERICS-2.md), [Tutorials 3](../tutorials/03-repair-and-factor.md) and [11](../tutorials/11-spectra-and-low-rank.md))

| | |
|---|---|
| **Memory** | the dense factorisations hold the whole matrix and a factor, O(n^2) or O(m n); QR and SVD are tall-thin friendly (m n + n^2); the eigen decomposition and `nearestCorrelation` are O(n^2) memory but O(n^3) per iteration: a 2,000 by 2,000 repair is minutes, not seconds; `Csr` is 12 bytes per entry; FFT up to 4 times the length for lengths that are not powers of two |
| **Accuracy** | backward errors are of the order of `max(m, n)` times the round-off times the norm (the bounds are in the guide and enforced by the tests); the Jacobi eigen and singular value methods keep small eigenvalues and singular values to high relative accuracy; the FFT is accurate to `4 log2(n)` round-offs relative to the total power |
| **Pitfalls** | Cholesky needs a positive definite matrix and says so (do not add a "small number to the diagonal" until you know why it failed: repair or use the pivoted form); the numerical rank is a decision about noise; conjugate gradient assumes symmetric positive definite and judges convergence on the residual; a spectrum of a trending series is the trend |

## Descriptive statistics and sketches ([STATISTICS](STATISTICS.md), [Tutorials 4](../tutorials/04-quantiles-and-sketches.md) and [12](../tutorials/12-ranks-and-tests.md))

| | |
|---|---|
| **Memory** | moments, covariance and regression accumulators: O(1) or O(p^2) whatever the rows, and **mergeable** (shards on several machines combine into the same answer); `quantileOfSpan` uses a 32 KiB histogram and about two passes; exact quantiles of a `Vec` copy it; sketches: KLL about 3k values, t-digest the compression, HyperLogLog `2^precision` bytes, space-saving the capacity |
| **Accuracy** | moments use a shifted, blocked update (no catastrophic cancellation for data with a large mean); the nine quantile rules are exact; sketches are approximate in rank (KLL: 1.65 / k), relative (HyperLogLog: 1.04 / sqrt(2^precision)) or in the tails (t-digest: best at the extremes) |
| **Pitfalls** | the quantile rule changes the answer by one scenario for a historical VaR: name it; `ddof` 0 or 1; sample and population skewness differ; a sketch's quantile is a value near a *rank*, which in a thin tail is a wide band of values; a correlation of two constant series is NaN, not 0 |

## Special functions, distributions, tests and random numbers ([STATISTICS-2](STATISTICS-2.md), [Tutorials 5](../tutorials/05-distributions-and-draws.md) and [12](../tutorials/12-ranks-and-tests.md))

| | |
|---|---|
| **Memory** | O(1) per call; draws need `count x p` doubles on the heap unless you generate in blocks and reduce each block |
| **Accuracy** | the functions are checked against tables computed at high precision (mpmath, SciPy; the tolerance of each function is in its guide section and its reference entry); `erfc` stays accurate where `1 - erf` would be zero |
| **Pitfalls** | the p value is not the probability that the null is true; a Kolmogorov-Smirnov test against parameters fitted to the same data is too lenient; chi-squared needs expected counts of about 5; one `Philox4x32` per task and per stream number, never one shared generator across threads |

## Regression, PCA, robust statistics, time series ([STATISTICS-3](STATISTICS-3.md), [Tutorial 6](../tutorials/06-tall-regression.md))

| | |
|---|---|
| **Memory** | `olsOfSpan` and the accumulators: O(k^2) for any number of rows; `ols` keeps the n by k design (and a QR of it); `Pca.ofCovariance` is independent of the rows; `theilSen` never stores the n(n-1)/2 slopes (a 65,536-bin histogram) but is O(n^2) time; `tCovariance` iterates 20 to 200 times over the data |
| **Accuracy** | least squares through QR, not the normal equations, so the condition number enters once, not squared; checked against numpy and scipy; GARCH parameters are only as good as the estimator (the likelihood is flat along a ridge) |
| **Pitfalls** | collinear regressors give huge standard errors, not an error: look at the condition number or use ridge; R squared of a fit without an intercept is not comparable with one that has it; the rolling and autoregression functions require finite values; a rolling window is not aligned to a date, it starts at its first value |

## Applied maths: interpolation, optimisation, simulation, quadratic forms ([APPLIED](APPLIED.md), [Tutorial 7](../tutorials/07-quadratic-forms.md), [Tutorial 8](../tutorials/08-curves-and-draws.md))

| | |
|---|---|
| **Memory** | curves and surfaces: O(n) and O(nx ny) to build and O(log n) per evaluation; Levenberg-Marquardt keeps `count x n`; paths are `paths x steps` doubles, so 1,000,000 paths of 252 steps is 2 GB: generate and reduce in blocks |
| **Accuracy** | splines reproduce their nodes exactly and a cubic to rounding; monotone cubic never overshoots; the optimisers stop on tolerances you give and return `converged`: **read it**; GBM and mean-reverting paths use the exact transition, not an Euler step, so the step size does not bias the result |
| **Pitfalls** | `QuadraticForms.root` refuses a matrix that is not positive semi-definite instead of returning a negative variance (repair it with `nearestCorrelation` first); extrapolation is a decision (`FLAT`, `LINEAR` or an error); a not-a-knot spline rings near a jump: use monotone cubic; Nelder-Mead on more than 10 or so parameters is slow and local; a root needs a sign change; a quadratic program whose matrix is not positive definite on the null space of the active constraints fails in words |

## Frames ([FRAMES](FRAMES.md), [FRAME-CONTRACT](../FRAME-CONTRACT.md), [Tutorial 9](../tutorials/09-frames-to-maths.md))

| | |
|---|---|
| **Memory** | a float64 column made from a `Vec` is that vector (no copy); other types are arrays; the Java engine materialises each step of a plan (there is no streaming on larger-than-memory input in 0.1.0); pivot with many distinct values makes one column per value |
| **Accuracy** | a frame aggregate calls the same function as the maths layer on the column, so the bits agree; `int64` overflow raises an error and never wraps |
| **Pitfalls** | nulls are not NaN (an aggregate skips nulls, NaN is a value); groups come out in order of first appearance, not sorted; an as-of join needs both sides sorted by the key (checked); pivot column names are the text of the values |

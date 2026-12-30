---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Numerics, part 2: QR, eigen, SVD, pivoted Cholesky, correlation repair, sparse, FFT"
covers: math-core 0.1.0 (pure Java)
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Numerics, part 2

Part 1 ([NUMERICS.md](NUMERICS.md)) covered views, reductions, BLAS, Cholesky and LU. This part adds the other dense decompositions, the
repair of a correlation matrix, sparse matrices and the Fourier transform. Same notation: `u = 2^-53` (the tests call it `eps`), matrices
are `m x n`, `k = min(m, n)`. The signatures are in the generated [reference](../reference/README.md); the hands-on version is
[Tutorial 3](../tutorials/03-repair-and-factor.md), whose code and output are checked against `math-examples`. Everything is pure Java, on the
same views; results that are matrices are returned as new heap views and the inputs are never changed.

All tests compare against Apache Commons Math 3.6.1 (test scope only, never shipped) or against a direct, independent computation, as named
below; the seeded random matrices come from `SplittableRandom`.

## 1. QR and least squares

**Maths.** `A = Q R` with `Q` (`m x k`) having orthonormal columns and `R` (`k x n`) upper triangular. For `m >= n` the least squares problem
`min ||A x - b||_2` has the solution of `R x = (Q^T b)[0..n)`, and the residual norm is the norm of the remaining `m - n` entries of `Q^T b`.
The normal equations `A^T A x = A^T b` give the same answer in exact arithmetic but square the condition number; QR does not.

**Algorithm.** Householder reflections `H = I - tau v v^T` (the LAPACK `dlarfg` form: `v` has a unit first entry and is stored below the
diagonal, `beta = -sign(alpha) ||x||` avoids cancellation). `Q` is never formed unless `q()` is called; `applyQt` and `leastSquares` apply the
reflections directly. The column norm uses `Reduce.norm2` (scaled, no overflow).

**Accuracy.** `||A - Q R||_F <= 8 m n u ||A||_F` and `||Q^T Q - I||_F <= 8 m n u`, tested for shapes 1x1, 5x5, 40x7, 7x40 and 60x60. The
least squares residual is orthogonal to every column of `A` to 1e-12 on a seeded 50 x 4 problem, and a known line fit is exact to 1e-13.

**Complexity.** `2 m n^2 - 2 n^3 / 3` flops, `m n` memory.

**Edge cases.** A NaN or infinite column fails in words. Least squares fails in words ("rank deficient") when a diagonal element of `R` is not
above `m u' ||R||_F` (`u'` the machine epsilon): use `Svd.solve` with a tolerance for those problems, which returns the minimum-norm answer.
`m < n` is accepted by `qr` but refused by `leastSquares`.

## 2. Symmetric eigen decomposition

**Maths.** For symmetric `A`, `A = V diag(w) V^T` with `V` orthogonal and the eigenvalues `w` real. Returned ascending, eigenvectors as columns.

**Algorithm.** Cyclic Jacobi: sweep over all pairs `(p, q)`, rotating by the angle that zeroes `a_pq`
(`theta = (a_qq - a_pp) / (2 a_pq)`, `t = sign(theta) / (|theta| + sqrt(theta^2 + 1))`); a pair is skipped when
`|a_pq| <= u sqrt(|a_pp a_qq|)` and the iteration ends when a whole sweep rotates nothing (6 to 10 sweeps; 60 is the cap, after which it
fails in words). Chosen over tridiagonal QL for accuracy (Demmel and Veselic: small eigenvalues keep their relative accuracy for scaled
positive definite matrices) and for being short enough to audit; it costs about 4 times the flops. Only the lower triangle is read.

**Accuracy.** `||A V - V diag(w)||_F <= 30 n u ||A||_F` and `||V^T V - I||_F <= 30 n u` for n = 1, 4, 25, 60 on seeded symmetric matrices;
eigenvalues agree with Commons Math's `EigenDecomposition` to 1e-12; `[[2,1],[1,2]]` gives 1 and 3.

**Complexity.** `O(n^3)` per sweep (about `6 n^3`), `n^2` memory. Eigenvectors of repeated eigenvalues are an orthonormal basis of the
eigenspace, not a unique one.

**Edge cases.** NaN or infinity fails in words; a non-square matrix is an `IllegalArgumentException`; the empty matrix gives no eigenvalues.

## 3. Singular value decomposition

**Maths.** `A = U diag(s) V^T`, thin form: `U` is `m x k`, `V` is `n x k`, `s` non-negative and descending. The 2-norm condition number is
`s_1 / s_k`, the rank is the number of singular values above `max(m, n) u' s_1`, and `Svd.solve(b, tol)` is the minimum-norm least squares
solution `V diag(1/s) U^T b` over the singular values above `tol`.

**Algorithm.** One-sided Jacobi (Hestenes): rotate pairs of columns of a working copy of `A` until all are pairwise orthogonal (the skip
rule is the de Rijk / Demmel-Veselic one: a pair is orthogonal when `|a_p . a_q| <= sqrt(m) u |a_p| |a_q|`, plus columns shorter than `u ||A||_F` are rounding noise and are left alone); the column norms are the singular values and the
normalised columns are `U`; the rotations accumulate in `V`. A wide matrix is transposed first. It computes small singular values to high
relative accuracy, which a bidiagonalisation does not guarantee, and is short.

**Accuracy.** `||A - U diag(s) V^T||_F <= 30 max(m, n) u ||A||_F`, `||V^T V - I||_F <= 30 max(m, n) u`, singular values equal to Commons
Math's `SingularValueDecomposition` to 1e-12, for shapes 1x1, 6x6, 30x5 and 5x30; a rank-2 3 x 3 matrix has rank 2 and condition above 1e14.

**Complexity.** `O(m n^2)` per sweep, 6 to 12 sweeps; `m n + n^2` memory.

**Edge cases.** Columns of `U` for zero singular values are zero vectors (they are not needed to rebuild `A`, and `U` is then not orthonormal
there); `condition()` is positive infinity for a zero smallest value; NaN fails in words.

## 4. Pivoted Cholesky

**Maths.** For symmetric positive semi-definite `A` of rank `r`, `P A P^T = L L^T` with `L` of shape `n x r`, lower trapezoidal. The pivoting
chooses at each step the largest remaining diagonal element of the Schur complement, so the rank shows as the step where it falls to zero.

**Algorithm.** The textbook outer-product form with complete (diagonal) pivoting, without touching `A`: the remaining diagonal `d` is kept,
the row of `L` is swapped with the pivot row, and the new column is `(a_ik - L_i . L_k) / L_kk` by `Reduce.dot`. It stops when the largest
remaining `d` is not above the tolerance (a negative argument means `n u' max(diag A)`). `times(z)` multiplies `L z` and undoes the pivoting:
with `z` standard normal and `A` a covariance matrix this is a correlated draw even when `A` is singular, which plain Cholesky cannot do.

**Accuracy.** `||P A P^T - L L^T||_F <= 8 n u ||A||_F` on a seeded 12 x 12 matrix `B B^T` of rank 4 (the rank is found exactly); a positive
definite matrix gets full rank and the zero matrix rank 0.

**Complexity.** `n^2 r` time (about `n^2 r - n r^2 + r^3 / 3` flops), `n^2` memory during the factorisation, `n r` kept.

**Edge cases.** The rank depends on the tolerance: a matrix that is only nearly singular is cut at the tolerance, which is what a risk
engine wants for a noisy covariance estimate; pass an explicit tolerance to choose. NaN on the diagonal fails in words.

## 5. Repairing a correlation matrix

**Maths.** Given a symmetric `A` that is not positive semi-definite, find the correlation matrix `X` (symmetric, unit diagonal, `X >= 0`)
closest to it in the Frobenius norm. This is the intersection of two convex sets, the matrices with unit diagonal `U` and the positive
semi-definite matrices `S`.

**Algorithm.** Higham's alternating projections with Dykstra's correction (Higham 2002): `R = Y - dS`, `X = P_S(R)`, `dS = X - R`,
`Y = P_U(X)`, where `P_S` is a symmetric eigen decomposition with the eigenvalues clipped from below (here at the floor
`minEigenvalue`, default 1e-8) and `P_U` sets the diagonal to 1. It stops when the relative change of `Y` is below `tolerance` (default
1e-10) or after `maxIterations` (default 500; reaching it is reported by `converged = false`, not an error). The final `X` is rescaled to an
exactly unit diagonal. The convergence is linear; each iteration costs one eigen decomposition.

**Accuracy.** Higham's 3 x 3 example `[[1,1,0],[1,1,1],[0,1,1]]` gives `r12 = r23 = 0.7607` and `r13 = 0.1573` to 1e-4; the diagonal is 1 to
1e-15; a valid correlation matrix comes back after one iteration unchanged to 1e-13; an impossible one (`0.9, -0.9, 0.9`) becomes one that
`Decompose.cholesky` accepts.

**Complexity.** `O(n^3)` per iteration with the Jacobi eigen solver (about `6 n^3`), `4 n^2` memory. For a few hundred assets this is seconds;
a larger matrix wants the LAPACK eigen solver that the native module brings later, behind the same function.

**Edge cases.** The input is symmetrised as `(A + A^T) / 2`. A positive floor is what makes the result factorable by plain Cholesky; a floor of
0 gives a result that is semi-definite to rounding and is for `pivotedCholesky`. NaN fails in words.

## 6. Sparse matrices and conjugate gradient

**Maths and layout.** Compressed sparse row: `rowPtr[i] .. rowPtr[i+1]` index the entries of row `i`, with strictly increasing columns.
`Csr.fromTriplets` takes entries in any order and adds duplicates in the order given. `Sparse.multiply` is `y := A x` (each row sums left to
right in column order), `multiplyDense` is `C := A B` column by column. The conjugate gradient method solves `A x = b` for symmetric positive
definite `A` by minimising the energy `x^T A x / 2 - b^T x` over growing Krylov subspaces: in exact arithmetic it ends in at most `n`
iterations, and in practice the iteration count depends on the spread of the eigenvalues, so the optional Jacobi preconditioner (divide by the
diagonal) helps when the diagonal varies.

**Algorithm.** The standard preconditioned recurrence from `x = 0`; the inner products use `Reduce.dot`. It stops when `||r|| <= tol ||b||`
(default 1e-10) or after `n` iterations (or `maxIterations`); the residual in the result is recomputed from `x` (`b - A x`), not taken from
the recurrence, so rounding drift is visible. A non-positive curvature `p^T A p` fails in words: the matrix is not positive definite.

**Accuracy.** The product equals the dense `gemv` / `gemm` to 1e-14 on a 30 x 30 tridiagonal matrix; the solver meets the tolerance on a
200 x 200 Laplacian (final residual below `1e-9 ||b||`, solution to 1e-6, the Laplacian's condition number being about 1.6e4) and refuses
an indefinite `[[1,2],[2,1]]`.

**Complexity.** `O(nnz)` per iteration and `O(n)` memory beyond the matrix. The matrix is held in heap arrays; a mapped form
for matrices larger than the heap follows the dense one's design (`Span`, see [MEMORY.md](../MEMORY.md)) when a consumer needs it.

**Edge cases.** An index outside the shape fails in words; `b = 0` returns `x = 0` at once with `converged = true`; a zero or negative diagonal
element with the preconditioner on fails in words.

## 7. Fast Fourier transform

**Maths.** `X_k = sum_{j=0}^{n-1} x_j exp(-2 pi i j k / n)`; the inverse has the opposite sign and the factor `1/n`. Data are two arrays
(real parts and imaginary parts), transformed in place; there is no complex type to allocate.

**Algorithm.** For a power of two, iterative radix-2 decimation in time with a bit-reversal permutation. For any other length, Bluestein's
chirp-z identity `j k = (j^2 + k^2 - (k - j)^2) / 2` turns the transform into a circular convolution with the chirp `w_k = exp(-i pi k^2 / n)`,
computed with radix-2 transforms of the next power of two at least `2 n - 1`; the exponent `k^2` is reduced modulo `2 n` in integers before
the angle is formed, which keeps the chirp accurate for large `n`. Twiddle factors are `sin` and `cos` of the exact angle for every index
(no recurrence), so the error grows only with `log2 n`. `convolve` is the linear convolution of two real sequences by transforms of the next
power of two at least the output length. A mixed-radix transform would save time for lengths with small prime factors and is not needed
yet.

**Accuracy.** `||X - X_exact||_2 <= 4 log2(n) u ||X||_2`, tested for n in {2, 3, 5, 8, 12, 64, 100, 127, 256, 1000} against an `O(n^2)`
transform with exactly reduced angles, and the round trip `inverse(forward(x))` to the same bound; for n = 128 the result agrees with
Commons Math's transformer to 1e-12; `convolve` agrees with the direct sum to 1e-13 on a 37 by 20 case.

**Complexity.** `O(n log n)` time; `O(n)` memory for a power of two and up to `4 n` doubles more for Bluestein.

**Edge cases.** Length 0 and 1 are returned unchanged; real and imaginary arrays of different lengths fail with an
`IllegalArgumentException`; a NaN spreads through every output element, as it must.

## 8. What is not here yet

Element-wise kernels (exp, log, erf), condition estimates for LU without a full SVD, native BLAS and LAPACK behind these same functions,
statistics and quant functions. Functions that have a native provider later keep the Java code as the reference the parity tests compare to.

See also: [Tutorial 11](../tutorials/11-spectra-and-low-rank.md) (SVD, spectra, a large sparse system), [choosing the right function](CHOOSING.md) and [pitfalls and memory](PITFALLS.md).

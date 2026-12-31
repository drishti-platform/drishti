<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Sparse

## `void multiply(Csr a, Vec x, MutableVec y)`

`y := A x`; each row sums its products left to right in increasing column order.

- since: 0.1.0
- complexity: O(nnz) time, O(cols) memory
- accuracy: each element: relative error <= nnz(row) eps * sum |a x|; equal to the dense product on small known matrices

## `void multiplyDense(Csr a, Mat b, MutableMat c)`

`C := A B` for a sparse A and a dense B (each column of B is one `multiply`).

- since: 0.1.0
- complexity: O(nnz * cols(B)) time, O(rows(B)) memory
- accuracy: each column equals the sparse-times-vector product of that column

## `CgResult conjugateGradient(Csr a, Vec b, CgOptions options)`

Solves `A x = b` for a symmetric positive definite A by the (optionally Jacobi preconditioned) conjugate gradient method, starting from zero. Fails in words when a direction of non-positive curvature shows A is not positive definite.

- since: 0.1.0
- complexity: O(nnz) per iteration, at most n iterations in exact arithmetic, O(n) memory
- accuracy: the recomputed residual meets the tolerance on seeded Laplacian and random diagonally dominant systems

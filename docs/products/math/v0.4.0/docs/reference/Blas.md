<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Blas

## `void axpy(double alpha, Vec x, MutableVec y)`

`y := alpha * x + y`; the product and the sum are rounded separately.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: each element is correctly rounded twice (product, sum)

## `void scal(double alpha, MutableVec x)`

`x := alpha * x`.

- since: 0.1.0
- complexity: O(n) time, O(1) memory
- accuracy: each element is correctly rounded

## `void gemv(double alpha, Mat a, Vec x, double beta, MutableVec y)`

`y := alpha * A * x + beta * y`, with A of shape m x n, x of length n and y of length m.

- since: 0.1.0
- complexity: O(m n) time, O(log n) memory
- accuracy: each element: relative error <= (log2(n/128) + 130) eps * sum |a x|, from the dot-product order

## `void ger(double alpha, Vec x, Vec y, MutableMat a)`

`A := A + alpha * x * y^T` (rank-one update), A of shape m x n, x of length m, y of length n.

- since: 0.1.0
- complexity: O(m n) time, O(1) memory
- accuracy: each element is rounded twice (product, sum)

## `void gemm(double alpha, Mat a, Mat b, double beta, MutableMat c)`

`C := alpha * A * B + beta * C`, with A of shape m x k, B of shape k x n and C of shape m x n. Computed in 32 x 32 tiles of C over blocks of 128 along k, with the tiles packed into small heap arrays (about 40 KiB of heap in all, whatever the matrix sizes and view kinds). The result is `alpha * S + beta * c` where S is the pairwise sum of the products; `alpha * S` is rounded once.

- since: 0.1.0
- complexity: O(m n k) time, O(1) memory (a tile and a stack of log2(k/128) tiles)
- accuracy: each cell: relative error <= (log2(k/128) + 130) eps * sum |a b|; bit-identical to the dot product of its row and column

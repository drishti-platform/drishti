---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Numerics, part 1: views, reductions, sorting, BLAS, Cholesky and LU"
covers: math-core 0.1.0 (pure Java)
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Numerics, part 1

This part describes the first layer of Drishti Math: the views every function reads, the one summation order, reductions, sort and
select, BLAS levels 1 to 3, and the Cholesky and LU decompositions (part 2 continues with the other decompositions, sparse and FFT). For each family: the maths, the algorithm and why it was chosen, the
accuracy and the reference it is tested against, the complexity, and the edge cases. The signatures, with their complexity and accuracy
lines, are in the generated [reference](../reference/README.md); the hands-on version is [Tutorial 1](../tutorials/01-views-and-cholesky.md).
Everything here is pure Java; native libraries come later behind the same functions.

Notation: `u = 2^-53` is the unit roundoff of float64 (the tests call it `eps`); `fl(.)` is the rounded value; `gamma_k = k u / (1 - k u)`.

## 1. Views

**What.** `Vec` is a read-only window on `length` float64 values, element `i` at `offset + i * stride` of its storage. `Mat` is a window
on a `rows x cols` matrix, element `(i, j)` at `offset + i * rowStride + j * colStride`. `MutableVec` and `MutableMat` are the writable
types; `asVec()` / `asMat()` give a read-only view of the same storage, and a read-only view can never be turned back into a writable one.

**Storage.** A heap `double[]`, a `DoubleBuffer`, or a `ByteBuffer` read as float64 (heap, direct or memory-mapped). The view copies nothing and
keeps nothing: it is valid while its storage is, and the host owns the storage. A buffer's own position and limit select the window at
construction (position to limit) and are never moved afterwards.

**Why strides.** Row-major, column-major, a transpose, one column of a row-major matrix, the diagonal and every second element are the same
type with different numbers, so none of them copies. `Mat.transpose()` is therefore the way to ask for `A^T` in `gemm`; there are no
transpose flags.

**Edge cases.** A view that does not fit its storage is refused when it is made, with the sizes in the message. Indexing outside a view
throws `IndexOutOfBoundsException`. Sizes are `int` for a view; the chunked `Span` for data above 2 GiB or in several pieces, mapped files, the workspace and leases are in [Memory](../MEMORY.md).

**Heap.** Kernels read a heap run directly and read other views through one block of 128 values (1 KiB) per operand.

## 2. Health and the entry point

`DrishtiMath.health()` returns a `MathHealth`: state `UP`, `DEGRADED` or `DOWN`, reasons in words, and the time of the check, the same
shape as the Drishti engine API's `Health` (this library has no Drishti dependency; the consumer adapts the type). Each provider reports
its own health and the library reports the worst. The pure-Java provider runs a known-answer self-test (a sum, a dot product and a sort
order) and is `DOWN` with the failing check named if one is wrong; it never throws. A native provider that is absent or fell back to Java is
`DEGRADED` with the reason, never `DOWN`. `DrishtiMath.providers()` lists the providers (`java`, and `openblas` when `math-native-openblas` is on the class path: see [Native linear algebra](NATIVE-LINALG.md)).

## 3. The summation order

**Maths.** The sum of `n` terms `x_1 .. x_n` added left to right has a worst-case error `gamma_(n-1) * sum |x_i|`, which grows with `n`. A
balanced tree has error `gamma_(ceil(log2 n)) * sum |x_i|`. Drishti Math fixes **one** order for every sum, so that results are
reproducible across machines, thread counts, view kinds and (later) native and Java paths.

**Algorithm: fixed-block pairwise.** The terms are cut into blocks of 128 from the first term. Each block is summed left to right from
`0.0`. The block sums are combined like a binary counter: push the new block sum with level 0; while the two newest entries have equal
level, replace them by `older + newer` with the level raised by one. At the end, fold the remaining entries from the newest to the oldest:
`acc = older + acc`. The class `PairwiseSum` is exactly this, for any number of independent sums at once (`gemm` carries one per matrix cell).

**Why this.** A block of 128 is cache-resident and cheap (the inner loop is a plain loop the JIT can unroll); the tree above it costs
O(log n) memory and no allocation per term; the order depends only on the sequence of terms, never on how the data was chunked: `SpanReduce` counts the blocks from the start of the span, so chunks of any length give the same bits
(see [Memory](../MEMORY.md), section 3). There is no fused multiply-add: products are rounded before they are added.

**Accuracy.** `|fl(sum) - sum| <= (127 + ceil(log2(n/128))) u * sum |x_i|` (the block contributes `gamma_127`, each tree level one more
rounding). Tested against an exact `BigDecimal` sum for n = 1, 127, 128, 129, 1000 and 20000 (seeded values over seven orders of
magnitude), and by showing it is at least ten times closer to the truth than a left-to-right loop on 2^20 copies of 0.1. The bits are
identical for heap, direct, byte-buffer and strided views of the same terms.

**Complexity.** O(n) time, O(log n) memory (at most a few hundred bytes), one pass.

**Edge cases.** The sum of nothing is `0.0`; a NaN term gives NaN; infinities follow IEEE; the sum of `{-0.0}` is `+0.0` because the
block starts from `+0.0`.

## 4. Reductions

| Function | Definition | Notes |
|---|---|---|
| `sum` | the pairwise sum of section 3 | |
| `asum` | the same over `|x_i|` | terms are exact |
| `dot` | the same over the products `x_i * y_i` | each product rounded alone; relative error `<= (127 + ceil(log2(n/128)) + 1) u * sum |x_i y_i|`; lengths must agree |
| `norm2` | `scale * sqrt(sum (x_i / scale)^2)`, `scale = max |x_i|` | two passes; no overflow or underflow where the result is representable; NaN if any NaN, `+Inf` if any infinity, `0.0` if empty or all zero |
| `argmin`, `argmax` | first index of the extreme | `-0.0` and `0.0` tie; if any NaN, the index of the first NaN |
| `min`, `max` | the element at that index | empty view is a `MathException` |

`dot` is tested against an exact `BigDecimal` dot product. The norm is tested at `1e200` and `1e-200`, where the naive sum of squares
overflows or underflows. Time O(n), memory O(log n) (O(1) for the extremes).

## 5. Sort, select, top-k

**One order.** The IEEE total order: `-Inf < ... < -0.0 < +0.0 < ... < +Inf < NaN`, every NaN one value. Each value is mapped to a signed
64-bit key whose integer order is exactly this order (flip the lower 63 bits of negative values), so every comparison is an integer comparison.
Ties are broken by the lower index everywhere, so each function is deterministic.

| Function | Algorithm | Time | Memory |
|---|---|---|---|
| `sorted` | sort the keys (dual-pivot quicksort), map back | O(n log n) | O(n) |
| `argsort` | stable bottom-up merge sort of the indices by key | O(n log n) | O(n) |
| `select(x, k)` | Hoare-partition quickselect with median of three; after `2 log2 n + 4` rounds it falls back to sorting the remaining range (introselect), so the worst case is O(n log n) | O(n) expected | O(n) |
| `topK(x, k, largest)` | a binary heap of the `k` best seen, worst at the root, then popped from the back | O(n log k) | O(n + k) |

**Accuracy.** Exact; the results are values or positions of the input. Tested against `Arrays.sort` and against each other (`argsort`,
`sorted`, `topK`) on seeded data with many ties, on all-equal and already-sorted data, and with NaN and signed zero.

**Memory.** Each call copies the keys (8 bytes per element). A bounded-heap, chunked form over a mapped file (a histogram select) comes with
the statistics guides; the VaR rank rules of Drishti Risk are built on top of these functions and keep their own tie rules.

## 6. BLAS

**Level 1.** `axpy` (`y := alpha x + y`) and `scal` (`x := alpha x`) are in `Blas`; the reductions (dot, norm, absolute sum, position of the
extreme) are in `Reduce` and nowhere else. Each element is rounded twice (product, sum) in `axpy`, once in `scal`.

**Level 2.** `gemv`: `y := alpha A x + beta y`. Each element is `alpha * dot(row_i, x)` plus `beta * y_i`, with `dot` as in section 4. `ger`:
`A := A + alpha x y^T`.

**Level 3.** `gemm`: `C := alpha A B + beta C`, `A` is `m x k`, `B` is `k x n`.

*Algorithm.* `C` is cut into tiles of 32 x 32. For each tile, `k` is cut into blocks of 128; the tile of `A` and of `B` for the block are packed into
two small heap arrays, and a 32 x 32 partial sum is accumulated left to right in `k` (each cell is a plain loop over products, no fused
multiply-add). Each partial tile is then pushed into a `PairwiseSum` that carries one sum per cell. Because every cell sees the same blocks
in the same order, **each cell of `C` equals `Reduce.dot(row_i, column_j)` bit for bit** (tested on a 37 x 300 by 300 x 41 product, with a
column-major `B`). Then `c = alpha * S` is rounded once and `beta * c_old` added; when `beta` is zero `C` is not read, so a NaN in it is
overwritten (as in the reference BLAS).

*Why this.* The tile and block sizes keep the working set near 40 KiB (L1 resident) whatever the matrix size or view kind, the order is
independent of the tiling, and the same order is what a later native `dgemm` will be compared against (relative 1e-12 per cell).

*Accuracy.* Per cell, relative error `<= (127 + ceil(log2(k/128)) + 1) u * sum |a_ip b_pj|`. Known answers and the dot-product identity above
are tested; `A^T A` through a transpose view is tested.

*Complexity.* 2mnk flops, O(1) heap beyond the result. Not yet tuned: no threads, no vector API (the order is
already defined so that threads or the vector API cannot change the bits).

*Edge cases.* `k = 0` gives `C := beta C` (or zeros when `beta = 0`); shapes that do not match are an `IllegalArgumentException`
naming the shapes; output views must not overlap the inputs.

## 7. Cholesky

**Maths.** A symmetric positive definite `A` has a unique lower triangular `L` with positive diagonal and `A = L L^T`. Only the lower
triangle of `A` is read. `solve(b)` does a forward substitution `L y = b` and a backward substitution `L^T x = y`; `logDeterminant` is
`2 sum ln L_ii`.

**Algorithm.** Row by row (Cholesky-Banachiewicz): `L_ij = (A_ij - sum_(k<j) L_ik L_jk) / L_jj` for `j < i`, and
`L_ii = sqrt(A_ii - sum_(k<i) L_ik^2)`. The inner sums use `Reduce.dot` (the library's one order); the substitutions sum left to right.
Row-oriented access matches the row-major factor.

**Accuracy.** Backward error `||A - L L^T||_F <= 8 n u ||A||_F`, tested for n = 1, 2, 5, 30 and 90 on seeded `B B^T + n I` matrices (the product
formed with `gemm`); solutions are compared with the known `x` to 1e-10. The textbook matrix `[[4,12,-16],[12,37,-43],[-16,-43,98]]` has the
integer factor `[[2,0,0],[6,1,0],[-8,5,3]]` and is a known-answer test.

**Complexity.** n^3/3 flops, n^2 memory (the factor).

**Edge cases.** A pivot that is not positive (not positive definite, or any NaN) throws `MathException` naming the row and the pivot value; a
non-square matrix is an `IllegalArgumentException`. Pivoted Cholesky for semi-definite matrices and repair of a matrix that is not positive
definite come with the second part.

## 8. LU

**Maths.** For a square `A`, `P A = L U` with `P` a row permutation, `L` unit lower triangular and `U` upper triangular. `determinant` is
`sign(P) * prod U_ii`; `solve(b)` is a permuted forward substitution then a backward one.

**Algorithm.** Right-looking elimination with partial pivoting (the pivot is the entry of largest absolute value in the column, the first
on a tie); the trailing update subtracts `l_ik * u_kj` in increasing `k`. `L` and `U` are returned packed in one matrix with the permutation.

**Accuracy.** `||P A - L U||_F <= 8 n u ||A||_F` on seeded random matrices (n = 1, 3, 20, 80); this holds when the growth factor is small, which partial
pivoting gives in practice. `solve` is tested on a 3 x 3 system with a known solution.

**Complexity.** 2n^3/3 flops, n^2 memory.

**Edge cases.** A pivot that is exactly zero marks the factorisation singular (`isSingular()`, determinant `0.0`) and `solve` throws
`MathException`; a nearly singular matrix is not detected here (a condition estimate comes with the second part). There is no `inverse`:
solve instead.

## 9. What follows

QR, least squares, symmetric eigen, SVD, pivoted Cholesky, the repair of a correlation matrix, sparse matrices with conjugate gradient and
the FFT are in [part 2](NUMERICS-2.md). Element-wise kernels, native BLAS and LAPACK, statistics and quant functions come in later releases.

See also: [choosing the right function](CHOOSING.md), [pitfalls and memory](PITFALLS.md) and the [cookbook](../COOKBOOK.md) (recipes 1, 2, 7 and 9).

---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Native linear algebra: the seam, the guarantees and the tolerances"
needs: math-core 0.1.0, math-native-openblas 0.1.0 (optional)
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Native linear algebra

`DrishtiMath.linearAlgebra()` is the one place a caller reaches BLAS and LAPACK through when it wants the fastest provider that is safe. It returns a `LinearAlgebra`: the products `gemm`,
`gemv`, `dot`, `axpy` and the factorisations `cholesky`, `lu`, `qr`, `symmetricEigen`, `svd`. The pure-Java implementation (`JavaLinearAlgebra`: the `Blas` and `Decompose` functions behind the
interface) is always present; `math-native-openblas` adds OpenBLAS and LAPACKE behind guards. Which one answers is chosen once, by the class path and by the mode; a caller never picks.
Libraries, platforms, flags and checks are in [NATIVE.md](../NATIVE.md); a worked example is [Tutorial 13](../tutorials/13-native-or-java.md).

The static functions (`Blas.gemm`, `Decompose.cholesky`, ...) stay as they are: they are the Java kernels, with the fixed summation order of [Numerics, part 1](NUMERICS.md) section 3, and give the same
bits on every machine. The seam is for the code that wants speed on large operands and accepts the tolerance below; the two are not mixed in one result.

## 1. The calls and their conventions

| Call | Result | Notes |
|---|---|---|
| `gemm(alpha, A, B, beta, C)` | `C := alpha A B + beta C` | with `beta == 0` the output is not read (a NaN in it is overwritten) |
| `gemv(alpha, A, x, beta, y)` | `y := alpha A x + beta y` | same rule |
| `dot(x, y)`, `axpy(alpha, x, y)` | the product, the update | |
| `cholesky(A)` | `Mat L`, lower, `A = L L^T` | only the lower triangle is read; "not positive definite" in words |
| `lu(A)` | `LuFactors(packed, permutation, singular)` | square; row `i` of `P A` is row `permutation[i]` of `A`; `singular` is an exactly zero pivot |
| `qr(A)` | `QrFactors(q, r)` | thin: `Q` is `m x k`, `R` is `k x n`, `k = min(m, n)` |
| `symmetricEigen(A)` | `EigenFactors(values, vectors)` | ascending values; the columns of `vectors` are orthonormal |
| `svd(A)` | `SvdFactors(values, u, v)` | thin; descending, non-negative values; `v` is V, not its transpose |

Shapes are checked before anything else, with the same messages from every provider. Input holding a NaN or an infinity is refused in words by the factorisations, whichever provider serves: the native
path hands such a matrix to Java, which defines what is refused. Output views must not overlap the inputs.

## 2. Tolerances: what "the same" means

| Kind | Native against Java |
|---|---|
| `gemm`, `gemv`, `dot`, `axpy` | elementwise difference at most 1e-12 of the largest magnitude of the Java result (at least 1) |
| `cholesky` | the factor is unique (positive diagonal): the same 1e-12 elementwise |
| `lu` | the same pivot rows and the same `singular` flag; `P A - L U` within 1e-12 |
| `qr` | `A - Q R` and `Q^T Q - I` within 1e-12; `|R(i,i)|` equal. **Signs** of the columns of `Q` and rows of `R` may differ |
| `symmetricEigen` | values within 1e-12; the residual `A V - V diag(w)` within 1e-11. **Signs** of the vectors may differ (and the basis of a repeated eigenvalue) |
| `svd` | values within 1e-12; `A - U diag(s) V^T` within 1e-12. Signs may differ; the columns of `U` of a zero singular value are arbitrary (the Java ones are zero) |

Native and Java do not give the same last bits: OpenBLAS uses blocked kernels and fused multiply-add, and the Java kernels fix one summation order for reproducibility. Compare results through
what they rebuild, never through a vector's sign. A result that must be bit-identical on every machine uses the static Java functions.

## 3. Guards and fallbacks

The guards, in the order they act, are in [NATIVE.md](../NATIVE.md) section 3. The guarantees to a caller: a native fault never ends the call with a native error (Java redoes it, from the original output);
a native refusal is confirmed by Java; after a trip every call is on Java until a retest passes; `health()` is `DEGRADED` with the reason and never `DOWN`; and `setMode(JAVA)` is immediate.

## 4. Cost and when it pays

JavaCPP passes heap arrays without strides, so operands are copied into column-major arrays and results copied back: O(size) work against O(size^1.5) or more for the call. A product or factorisation
pays from a few dozen rows; for a vector update or a small matrix the Java kernels are as fast, and the seam is not worth the copy. Operands over the size bound run on Java. The copy goes when the views over
direct and mapped buffers can be handed to the library by address, which is the next step of the memory model ([Memory](../MEMORY.md)).

## 5. Writing a provider

A provider implements `LinearAlgebraProvider` (name, health, `linearAlgebra()`, optionally `nativeInfo()` and `retest()`) and is listed in
`META-INF/services/com.ash.drishtiplatform.math.spi.MathProvider`. Wrap it in `GuardedLinearAlgebra` (shape guards, divergence check, per-call fallback, breaker, canary) so that it fails the same way
every native does. Only the one class that calls the library may import its binding; `ImportRulesTest` enforces it.

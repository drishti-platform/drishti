---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Native libraries: what is bundled, where it runs, how to switch it and how to check it"
needs: math-native-openblas 0.1.0
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Native libraries

Every native capability of Drishti Math sits behind a Java interface whose pure-Java implementation always works. A native library is a run-time optimisation: the
two paths are tested for equal results, one test lane runs with every native switched off, and **nothing here can stop a program from starting**. This page is for
whoever runs a server or builds a launcher; how to call the functions is the [guide](guide/NATIVE-LINALG.md) and [Tutorial 13](tutorials/13-native-or-java.md).

## 1. What is bundled

| Library | Used for | Module | Version | Licence |
|---|---|---|---|---|
| OpenBLAS with LAPACKE | BLAS 1 to 3 (`gemm`, `gemv`, `dot`, `axpy`) and Cholesky, LU, QR, symmetric eigen, SVD | `math-native-openblas` | 0.3.34 in JavaCPP presets 1.5.14 (`org.bytedeco:openblas` 0.3.34-1.5.14) | BSD 3-Clause |

The libraries come in the jars of the two classifiers `linux-x86_64` and `windows-x86_64`; `openblas-platform` is never used. **Nothing is installed on a server**: JavaCPP unpacks
the library from the jar on first use. JavaCPP 1.5.14 is the only code that loads it; Drishti Math writes no JNI. The pinned jar was checked to expose LAPACKE
(`LAPACKE_dpotrf`, `dgetrf`, `dgeqrf`, `dorgqr`, `dsyev`, `dgesdd`, `dgels` and the rest), and the parity suite runs every factorisation through it.

| Platform | Serves |
|---|---|
| Linux x86-64 (64-bit Java 25) | OpenBLAS |
| Windows x86-64 (64-bit Java 25; DLLs are unpacked by Java, no `.exe` is involved) | OpenBLAS |
| macOS, ARM, 32-bit Java | the Java kernels, with a `DEGRADED` health that names the platform |

## 2. What the host must set

| Setting | Meaning |
|---|---|
| `-Dorg.bytedeco.javacpp.cachedir=<folder>` | **Required for native**: the folder the library is unpacked into (a folder the host names, never `~/.javacpp` or `/tmp`). Without it nothing is unpacked, the Java kernels serve, and `health()` says so. |
| `--enable-native-access=ALL-UNNAMED` | Java 25 warns without it; a later JDK blocks native loading without it. The module's jar carries `Enable-Native-Access` for an executable jar. |
| `-Dorg.bytedeco.javacpp.maxPhysicalBytes=0` | Optional: turns off JavaCPP's resident-memory check when the host runs its own limits. |
| `-Ddrishti.math.native=auto`, `java` or `ffm` | The mode at start-up: `auto` (default) serves native where it can, `java` serves Java only and raises no warning, `ffm` (preview, section 6) serves only the FFM provider. |
| `-Ddrishti.math.native.canary-hours=6` | Hours between the canary runs (0 switches the canary off). |
| `-Ddrishti.math.native.max-call-mb=2048` | A call whose operands pass this many megabytes runs on Java (native copies stay bounded). |

OpenBLAS runs **one thread per call**: the host's own pools provide parallelism, and a native call does not compete with them.

## 3. The guards, in the order they act

1. **Platform and folder**: an unsupported platform, or no named folder, leaves the provider `DEGRADED` with the reason; Java serves.
2. **Start-up self-test**: the native kernels are compared with Java on seeded random matrices (products to a relative 1e-12, factorisations by their backward errors). A failure leaves the provider
   `DEGRADED`; Java serves.
3. **Input guards**: shapes are checked in Java before every native call, with the messages of the Java kernels, so a bad argument never reaches native code (a fault there would end the JVM).
4. **Per-call fallback**: any `Throwable` from a native call (a link error, an out-of-memory) redoes that call on Java, from the caller's original output, and trips the breaker.
5. **Divergence**: a NaN or an infinity in a native result from finite inputs does the same. A native refusal such as "not positive definite" is confirmed by Java, which has the last word.
6. **Circuit breaker**: once tripped, every later call runs on Java. One event per trip reaches the listeners (`OpenBlasProvider.onTrip`): the host logs the banner, raises its alert and counts the metric.
7. **Canary**: the self-test again every six hours; a failure trips the breaker.
8. **Size bound**: a call over the bound runs on Java without tripping anything.

`DrishtiMath.setMode(JAVA)` is the live switch: Java only, immediately, no restart, no warning (an explicit choice). `setMode(AUTO)` runs the self-test again first and serves native only if it passes.
Cluster-wide switching and its audit trail belong to the host that calls it.

## 4. How to check

| Question | Answer |
|---|---|
| Is native serving? | `DrishtiMath.linearAlgebra().name()` is `openblas`, and `isNative()` is true |
| Which library, which file? | `DrishtiMath.natives()`: name, version, the file JavaCPP loaded, platform, loaded, serving, and the reason in words when it is not |
| Why not? | the `reason` of that entry, and the reasons of `DrishtiMath.health()` (state `DEGRADED`) |
| Is it correct on this machine? | `DrishtiMath.setMode(AUTO)` returns the health after a fresh self-test |
| Run with every native off | start with `-Ddrishti.math.native=java`; the test lane `-Pjava-only` does the same for the module's tests |

## 4a. The `double[]` seam, for hosts that hold arrays

The same provider serves a second seam, `DrishtiMath.arrayBlas()` (`ArrayBlas`): column-major `dgemm`, `dgemv`, `ddot`, `daxpy` on plain `double[]`, with offsets and leading dimensions, as Fortran BLAS
has them. It is what a host with arrays already in hand (the risk kernel, the framework's compute module) calls; the view seam above is for code that works on `Vec` and `Mat`. The two share the provider's
**one breaker**, its self-test, its canary and its live switch: a trip, a `setMode(JAVA)` or a failed retest moves both to Java, and `health()` tells it once.

The Java kernels of this seam are the **reference loop orders**, kept bit for bit from the code they replace (a dot product adds in index order from zero; `dgemm` adds `op(B)(l, j) * op(A)(:, l)` in `l` order and skips
a zero; `dgemv` adds columns in order). They are not the pairwise sums of the view seam, and the two are not meant to agree to the bit. The native kernels are checked against them to a relative 1e-12 of the
largest value. Two settings belong to this seam alone: `drishti.math.native.array-max-call-mb` (default 256: a call whose operands pass it runs on Java without tripping anything) and the shared
`drishti.math.native.canary-hours`.

A host that must know the bundled library before loading it (to record a verdict about it) reads `OpenBlasProvider.bundledVersion()`, `bundledLibraryHash()` and `platformBundled()`; none of them loads anything.

## 5. Not native, on purpose

FFT, random numbers and quasi-random sequences, statistics and sparse algebra have no native path: they are as fast in Java. SuiteSparse and OR-Tools are designed
and arrive only if a consumer needs them. The Vector API is a preview (section 7).

## 6. Preview: OpenBLAS over the foreign-function API (`math-native-ffm`)

A second provider of the same library, **not the default and not wired into anything**. It binds the twelve functions the JavaCPP provider uses
(`cblas_dgemm`, `dgemv`, `ddot`, `daxpy`, `LAPACKE_dpotrf`, `dgetrf`, `dgeqrf`, `dorgqr`, `dsyev`, `dgesdd`, `openblas_set_num_threads`, `openblas_get_num_threads`, plus
`openblas_get_config` for the version) with downcall handles written by hand (`java.lang.foreign`; no generated binding, no JNI library).

| Question | Answer |
|---|---|
| Which library file? | the **same** `libopenblas` the bundled `org.bytedeco:openblas` jars carry (they are only the carrier): copied out of the jar into `<cachedir>/drishti-math-ffm/<first 16 hex digits of its SHA-256>/` and opened with `SymbolLookup.libraryLookup`. Linux: `libopenblas.so.0` with `libgfortran.so.5`, `libquadmath.so.0`, `libgcc_s.so.1` beside it (its run path is `$ORIGIN`); Windows: `libopenblas.dll`. No new binary, no `.exe`. |
| How is it chosen? | only explicitly: `-Ddrishti.math.native=ffm` at start-up or `DrishtiMath.setMode(FFM)` live. In `auto` the JavaCPP provider serves exactly as before and the FFM provider is not even loaded; its registry entry says `preview: serves only in mode ffm`. In `ffm` only the FFM provider may serve (Java if it cannot, with the reason); a missing `math-native-ffm` jar is a `DEGRADED` health that says so. |
| Memory | every handle is linked `critical(true)`: `double[]` operands are passed in place, **an offset is a slice, not a copy** (the JavaCPP path copies an operand at an offset other than 0); direct and mapped buffers (`DirectView`) are passed as segments, no copy. A critical call holds the garbage collector for its duration, as JNI does when it pins an array. |
| Guards | the JavaCPP provider's own classes, unchanged: input guards, size bounds, per-call fallback, divergence, the one circuit breaker of both seams, start-up self-test, canary, live retest; the same settings (`canary-hours`, `max-call-mb`, `array-max-call-mb`) and the same unpack folder setting. |
| Which provider answers? | `DrishtiMath.arrayBlas().name()` and `linearAlgebra().name()` are `openblas-ffm`; in `DrishtiMath.natives()` the serving entry (at most one) is `openblas-ffm`, with the version read from the library itself and the file opened; the JavaCPP entry says `not selected (mode ffm)`. |
| Parity | against Java: the canaries of the JavaCPP provider and the BLAS rule (every scenario total of a 3,000 x 509 store within a relative 1e-12 of the largest total, measured at most 5e-15; the same selected scenario at the 1% rank and the minimum, near-ties by index). Against the JavaCPP provider: the **same bits** for every BLAS call (all shapes, both transposes, offsets) and every factorisation. |
| Flags | `--enable-native-access=ALL-UNNAMED`, as for the JavaCPP provider; the jar carries `Enable-Native-Access`. A host that shades both provider jars into one must merge `META-INF/services` (both register a `MathProvider`). |

The tests of this provider run on Linux x86-64; it has not been run on Windows yet. The bench rows are in [BENCHMARK.md](BENCHMARK.md).

## 7. Preview: the Vector API (`math-simd-vector`)

`WidenedSums.addRowsInto` sums rows of a little-endian float32 segment (a mapped file, the shape of a host's mapped scenario matrix) into float64 accumulators, column by column in row
order, on `jdk.incubator.vector`; `addRowsIntoScalar` is its scalar twin. The order per column is the same, so the bits are the same (tested on every width around the vector lengths,
row remainders, unaligned starts, mapped files, NaN, infinities, signed zeros and subnormals; a NaN equals a NaN, as Java leaves NaN payloads open). The Vector API is still an
**incubator module on Java 25**: only this module compiles and tests with `--add-modules jdk.incubator.vector` (the JVM then prints `WARNING: Using incubator modules`), and no launcher,
server or other module depends on it. Kernels that change a summation order (a striped sum) are not added: they would change published figures.

---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Consumer notes: calling Drishti Math from a host that holds arrays"
needs: math-core 0.1.0, math-native-openblas 0.1.0
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Consumer notes

The first two consumers are plain Java hosts that hold `double[]`: the risk kernel (Drishti Risk) and the framework's compute module (Drishti). Both use the `ArrayBlas` seam of this library
(Java kernels, OpenBLAS binding, guards, self-test) and keep no copy of their own. This page is what a third host needs to do the same.

## 1. Depend on two jars, pinned exactly

`math-core` (the seam and the Java kernels) and `math-native-openblas` (OpenBLAS and the guards; it brings the `org.bytedeco` libraries). One property in the host's parent pom names the version, in
`dependencyManagement` for both; nothing else in the host names a native library, and a guard in the host's tests can say so (no class of the host depends on `org.bytedeco`). **To move to another version the host changes that one property**, rebuilds, and the golden vectors below must still pass.

An engine JAR that merges its private libraries merges both jars and leaves `org.bytedeco` to the host (one copy per JVM), as it did with its own binding.

## 2. Call the seam, never a kernel

```java
ArrayBlas la = DrishtiMath.arrayBlas();      // follows the mode, the guards and the live switch; keep the reference
ArrayBlas exact = DrishtiMath.javaArrayBlas(); // Java, always: the option "force the exact path", the reference of a parity test
la.dgemm(false, false, m, n, k, 1.0, a, 0, m, b, 0, k, 0.0, c, 0, m);   // column-major, offsets and leading dimensions
```

A call site that holds engine views or leases (`DoubleVectors`, mapped buffers) instead of `double[]` copies to `double[]` first, exactly as the old native binding already copied,; no adapter is built for it here.

## 3. Bit for bit

The Java kernels of `ArrayBlas` are the reference loop orders of the code they replaced; moved measures keep their bits. The proof a host keeps is a **golden-vector test recorded before the old copy is deleted**: the
output of every routine on seeded inputs of several shapes (all four transpose combinations, `beta` of 0, 0.5 and 1, operands at offsets inside larger arrays, leading dimensions above the row counts), stored as the
hex of the IEEE bits. The Java path must match exactly; the native path is checked to the parity bound (a relative 1e-12 of the largest value), because a native kernel's last bit follows the machine's CPU.

## 4. Health, in the host's words

`DrishtiMath.health()` is `UP`, `DEGRADED` (the library is absent or fell back, with the reason; the Java kernels serve) or `DOWN`. It never knows the host's health type, so each host writes the **adapter** in
a few lines and decides where the state shows: Drishti Risk maps it to the engine API's `Health` and reports `DEGRADED` from the market-risk engine when `auto` fell back to Java (Java chosen by option stays `UP`);
the framework maps it to the same type for the server's health and keeps its Admin switch, cluster agreement and trip alert on top (`DrishtiMath.setMode`, `OpenBlasProvider.onTrip`).

## 5. What the host names, and when

The provider reads its settings once, when `DrishtiMath` first loads. A host therefore names, before its first call: `org.bytedeco.javacpp.cachedir` (the unpack folder; without it nothing is unpacked and Java
serves, saying so), `org.bytedeco.javacpp.maxPhysicalBytes`, and where it wants them `drishti.math.native.canary-hours` (whole hours, 0 = off) and `drishti.math.native.array-max-call-mb`. To keep the library
unloaded until a check elsewhere has passed (a child process that proves it first), the host does not touch `DrishtiMath` until then; `OpenBlasProvider.bundledVersion()` and `bundledLibraryHash()` identify the
library for a recorded verdict without loading it.

## 6. Engines and Sutra

An engine reads host vectors as Drishti Math views through the engine API's `MathViews` adapter (zero copy; the engine's lease is followed through `Lease.watching`, which polls the owner's lease at every
access). The engine developer guide ("Drishti Math in an engine", "Declared functions") has the code. Sutra and expression users reach Drishti Math through the Rachana functions of the analytics engine,
listed in the generated `docs/guides/FUNCTIONS.md` of the framework; this repository holds no copy of those tables.

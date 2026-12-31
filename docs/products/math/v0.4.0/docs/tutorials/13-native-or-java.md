---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 13: the same calls, native or Java"
needs: math-core 0.1.0 (math-native-openblas 0.1.0 optional)
runs-as-test: java/math-examples (NativeOrJava), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 13: the same calls, native or Java

[Numerics, part 1](../guide/NUMERICS.md) and [part 2](../guide/NUMERICS-2.md) describe the Java kernels. This tutorial is about the seam above them:
`DrishtiMath.linearAlgebra()` gives one object with the BLAS products and the LAPACK factorisations, and **which implementation answers is decided once, by
what is on the class path and by one switch** (never by the caller). The guide is [Native linear algebra](../guide/NATIVE-LINALG.md); the libraries,
platforms, flags and checks for operators are in [NATIVE.md](../NATIVE.md). Every block of code is a region of `java/math-examples/.../NativeOrJava.java`,
and the output block at the end is what that class prints. Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

`math-examples` has no native module on its class path, so you see the Java provider. To see OpenBLAS answer the same calls, add the module and name the folder
the library is unpacked into (section 4); the numbers do not change, only the provider line.

## 1. One object, the same results

The calls are the ones you know, on views: `cholesky`, `lu`, `qr`, `symmetricEigen`, `svd`, `gemm`, `gemv`, `dot`, `axpy`. A factorisation returns a small record
(`LuFactors`, `QrFactors`, `EigenFactors`, `SvdFactors`) with row-major views, so the code that reads a result does not know which provider made it. A matrix
that is not positive definite is refused in words by both providers, and a native refusal is always confirmed by Java before it reaches you.

<!-- include: NativeOrJava#seam -->
```java
LinearAlgebra la = DrishtiMath.linearAlgebra();
Mat sigma = Mat.ofRows(new double[] {4, 2, 0}, new double[] {2, 5, 1}, new double[] {0, 1, 3});
out.println("provider: " + la.name() + ", native: " + la.isNative());
Mat l = la.cholesky(sigma);
out.printf("Cholesky L: %.4f | %.4f %.4f | %.4f %.4f %.4f%n", l.get(0, 0), l.get(1, 0), l.get(1, 1), l.get(2, 0), l.get(2, 1), l.get(2, 2));
EigenFactors eig = la.symmetricEigen(sigma);
out.printf("eigenvalues %.4f %.4f %.4f%n", eig.values()[0], eig.values()[1], eig.values()[2]);
SvdFactors svd = la.svd(sigma);
out.printf("singular values %.4f %.4f %.4f%n", svd.values()[0], svd.values()[1], svd.values()[2]);
try {
    la.cholesky(Mat.ofRows(new double[] {1, 2}, new double[] {2, 1}));
} catch (MathException e) {
    out.println("refused in words: " + e.getMessage().substring(0, 36));
}
```

## 2. Checking a native answer against the Java one

`DrishtiMath.javaLinearAlgebra()` is always the pure-Java kernels, whatever serves: the reference. Products agree to a relative 1e-12; factorisations to their backward
errors (the eigenvectors, singular vectors and the columns of Q are defined up to a sign, so compare what they rebuild, not the vectors themselves). The library
runs the same check on itself at start-up and every six hours (the canary), and a native provider that fails it stops serving.

<!-- include: NativeOrJava#parity -->
```java
SplittableRandom rnd = new SplittableRandom(7);
double[] av = new double[60 * 40];
double[] bv = new double[40 * 50];
for (int i = 0; i < av.length; i++) {
    av[i] = rnd.nextDouble() - 0.5;
}
for (int i = 0; i < bv.length; i++) {
    bv[i] = rnd.nextDouble() - 0.5;
}
Mat a = Mat.rowMajor(av, 60, 40);
Mat b = Mat.rowMajor(bv, 40, 50);
MutableMat viaSeam = MutableMat.zeros(60, 50);
MutableMat viaJava = MutableMat.zeros(60, 50);
la.gemm(1.0, a, b, 0.0, viaSeam);
DrishtiMath.javaLinearAlgebra().gemm(1.0, a, b, 0.0, viaJava);
double worst = 0.0;
for (int i = 0; i < 60; i++) {
    for (int j = 0; j < 50; j++) {
        worst = Math.max(worst, Math.abs(viaSeam.get(i, j) - viaJava.get(i, j)));
    }
}
out.println("60 x 40 times 40 x 50: largest difference from the Java kernels is within 1e-12: " + (worst <= 1e-12));
```

## 3. The switch and the registry

`setMode(JAVA)` serves Java only, at once, with no restart, and reports no warning: it is a choice. `setMode(AUTO)` runs the native self-test again first, and serves
native only if it passes. A reference to `linearAlgebra()` that you keep follows the switch, so nothing needs to be re-fetched. `natives()` lists each native library with
its version, platform, whether it is loaded and whether it is serving, and the reason in words when it is not. An absent or failed library is `DEGRADED` in `health()`
with that reason, never `DOWN`: Drishti does not fail to start over a native library.

<!-- include: NativeOrJava#switch -->
```java
DrishtiMath.setMode(DrishtiMath.Mode.JAVA);
out.println("mode java: provider " + la.name() + ", health " + DrishtiMath.health().state());
DrishtiMath.setMode(DrishtiMath.Mode.AUTO);
out.println("mode auto: health " + DrishtiMath.health().state() + ", native libraries registered: " + DrishtiMath.natives().size());
for (NativeInfo n : DrishtiMath.natives()) {
    out.println(n.name() + " " + n.version() + " on " + n.platform() + ", serving " + n.serving() + " " + n.reason());
}
```

## 4. Turning the native module on

Add `math-native-openblas` next to `math-core`, name the folder for the unpacked library, and start the JVM with native access allowed:

```
java --enable-native-access=ALL-UNNAMED -Dorg.bytedeco.javacpp.cachedir=/var/lib/drishti/native-cache ...
```

With that, the first line reads `provider: openblas, native: true`, the registry lists `openblas 0.3.34 on linux-x86_64`, and every other line is as below. Without the folder
named nothing is unpacked, the provider line stays `java`, and `health()` says why. To run with every native off, start with `-Ddrishti.math.native=java`.

## The whole output

<!-- output: NativeOrJava -->
```text
provider: java, native: false
Cholesky L: 2.0000 | 1.0000 2.0000 | 0.0000 0.5000 1.6583
eigenvalues 2.0000 3.2679 6.7321
singular values 6.7321 3.2679 2.0000
refused in words: the matrix is not positive definite:
60 x 40 times 40 x 50: largest difference from the Java kernels is within 1e-12: true
mode java: provider java, health UP
mode auto: health UP, native libraries registered: 0
```

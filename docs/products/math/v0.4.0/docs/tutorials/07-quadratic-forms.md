---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 7: quadratic forms by hand and by the library"
needs: math-core 0.1.0
runs-as-test: java/math-examples (QuadraticFormsByHand), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 7: quadratic forms by hand and by the library

Every block of code on this page is a region of `java/math-examples/.../QuadraticFormsByHand.java`, and the output block at the end is exactly what that class
prints; the module's tests compare the page with the code. `out` is the page's output writer. Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

The maths, algorithms, accuracy and cost of every function used here are in [the applied maths guide](../guide/APPLIED.md); the signatures are in the
[reference](../reference/README.md).

## 1. The root of a quadratic form

Three parts 100, 80 and 60 with pairwise factors 0.5 (parts 1 and 2), 0.2 (1 and 3) and 0.4 (2 and 3) combine as `sqrt(w' R w)`, not as their sum 240. By hand, the
form is the sum of the squares plus twice each cross term: `100^2 + 80^2 + 60^2 + 2 (0.5 x 100 x 80 + 0.2 x 100 x 60 + 0.4 x 80 x 60)`, and `root` returns its square root.
`rootReduction` is the fraction of the plain sum the factors remove.

<!-- include: QuadraticFormsByHand#root -->
```java
Vec parts = Vec.of(100, 80, 60);
Mat rho = Mat.ofRows(new double[] {1, 0.5, 0.2}, new double[] {0.5, 1, 0.4}, new double[] {0.2, 0.4, 1});
double root = QuadraticForms.root(parts, rho);
double byHand = Math.sqrt(100 * 100 + 80 * 80 + 60 * 60 + 2 * (0.5 * 100 * 80 + 0.2 * 100 * 60 + 0.4 * 80 * 60));
out.printf("root %.3f (by hand %.3f), the parts add to 240, the reduction is %.1f%%%n", root, byHand, 100 * QuadraticForms.rootReduction(parts, root));
```

## 2. Which part carries it

The Euler shares `w_i (R w)_i / K` add up to the root and each is the rate at which the root grows when that part is scaled up.

<!-- include: QuadraticFormsByHand#shares -->
```java
double[] share = QuadraticForms.eulerShares(parts, rho);
out.printf("shares %.3f %.3f %.3f, their sum %.3f%n", share[0], share[1], share[2], share[0] + share[1] + share[2]);
```

## 3. Two levels

Parts in groups: each group has its own root `K_b` from its own matrix, and a matrix between groups combines the groups' sums `S_b` (clamped to `[-K_b, K_b]` when asked).
With one group the total is that group's own root exactly.

<!-- include: QuadraticFormsByHand#buckets -->
```java
Vec[] groups = {Vec.of(100, 80), Vec.of(60)};
Mat[] within = {Mat.ofRows(new double[] {1, 0.5}, new double[] {0.5, 1}), Mat.ofRows(new double[] {1})};
Mat across = Mat.ofRows(new double[] {1, 0.3}, new double[] {0.3, 1});
BucketedRoot b = QuadraticForms.bucketedRoot(groups, within, across, true);
out.printf("two levels: total %.3f from group roots %.3f and %.3f%n", b.total(), b.bucket()[0], b.bucket()[1]);
```

## The whole output

<!-- output: QuadraticFormsByHand -->
```text
root 185.041 (by hand 185.041), the parts add to 240, the reduction is 22.9%
shares 82.144 66.580 36.316, their sum 185.041
two levels: total 183.367 from group roots 156.205 and 60.000
```

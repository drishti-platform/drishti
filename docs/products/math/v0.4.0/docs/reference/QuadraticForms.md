<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# QuadraticForms

## `double root(Vec w, Mat r)`

The root `sqrt(w' R w)`. A tiny negative form (within rounding) is read as zero; a clearly negative one is refused.

- since: 0.1.0
- complexity: O(m^2) time, O(m) memory for m inputs
- accuracy: relative 1e-13 against numpy on seeded inputs; exact for one input (the absolute value times the square root of its variance)

## `double[] eulerShares(Vec w, Mat r)`

The Euler shares of the root: `w_i (R w)_i / sqrt(w' R w)`. The shares add up to `root` and each is the derivative of it with respect to scaling weight `i`. All zeros when the root is zero.

- since: 0.1.0
- complexity: O(m^2) time, O(m) memory
- accuracy: the shares sum to the root to 1e-13 relative (tested); checked against numpy

## `BucketedRoot bucketedRoot(Vec[] parts, Mat[] within, Mat across, boolean clamp)`

Two-level root. `parts[b]` are the weights of group `b`, `within[b]` their matrix. Each group gives `K_b = sqrt(s' R_b s)`; the groups then combine through `across` (the matrix between groups, zero or ignored on the diagonal): `total = sqrt(sum_b K_b^2 + sum_{b != c` across[b][c] S_b S_c)}, where `S_b` is the sum of the group's weights, clamped to the interval `[-K_b, K_b]` when `clamp` is true. A negative argument of the final root (beyond rounding) is refused.

- since: 0.1.0
- complexity: O(sum m_b^2 + B^2) time, O(max m_b + B) memory
- accuracy: relative 1e-13 against numpy on seeded groups; with one group the total equals its own root exactly

## `double rootReduction(Vec parts, double root)`

The reduction of a root against its parts: `1 - root / sum(parts)`, the fraction of the plain sum that the matrix removes. The parts must not be negative and must have a positive sum.

- since: 0.1.0
- complexity: O(m) time, O(1) memory
- accuracy: one subtraction and one division, exact to rounding

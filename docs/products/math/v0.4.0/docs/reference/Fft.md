<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Fft

## `void forward(double[] re, double[] im)`

The forward transform, in place.

- since: 0.1.0
- complexity: O(n log n) time, O(n) memory (O(m) with m < 4n for Bluestein)
- accuracy: ||X - X_exact||_2 <= 4 log2(n) eps ||X||_2 against an O(n^2) transform with exact angle reduction, n up to 1000

## `void inverse(double[] re, double[] im)`

The inverse transform, in place, scaled by `1/n`.

- since: 0.1.0
- complexity: O(n log n) time, O(n) memory
- accuracy: inverse(forward(x)) returns x to 4 log2(n) eps ||x||_2

## `double[] convolve(double[] a, double[] b)`

The linear convolution of two real sequences, of length `a.length + b.length - 1`, by transforms.

- since: 0.1.0
- complexity: O(m log m) time for m the next power of two of the result length, O(m) memory
- accuracy: absolute error <= 12 log2(m) eps ||a||_2 ||b||_2 against the direct O(n^2) sum

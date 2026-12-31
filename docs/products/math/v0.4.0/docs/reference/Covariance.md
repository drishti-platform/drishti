<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Covariance

## `double covariance(Vec x, Vec y, int ddof)`

Covariance of two vectors with divisor `n - ddof`; NaN when `n <= ddof`.

- since: 0.1.0
- complexity: O(n) time (two passes), O(log n) memory
- accuracy: relative error <= a few eps of sum |dx dy| / (n - ddof); compared with Apache Commons Math 3.6.1 Covariance to 1e-12

## `double correlation(Vec x, Vec y)`

Pearson correlation of two vectors, clamped to [-1, 1]; NaN when either is constant or there are fewer than two values.

- since: 0.1.0
- complexity: O(n) time (two passes), O(log n) memory
- accuracy: absolute error <= a few eps; compared with Apache Commons Math 3.6.1 PearsonsCorrelation to 1e-12

## `Mat covarianceMatrix(Mat data, int ddof)`

The covariance matrix of the columns of `data`, divisor `rows - ddof`; symmetric by construction.

- since: 0.1.0
- complexity: O(n p^2) time, O(p^2) memory beyond the 128-row block
- accuracy: each entry within a few eps (n/128 blocks combined exactly); compared with Apache Commons Math 3.6.1 Covariance to 1e-12

## `Mat correlationMatrix(Mat data)`

The correlation matrix of the columns of `data`: unit diagonal, entries in [-1, 1].

- since: 0.1.0
- complexity: O(n p^2) time, O(p^2) memory
- accuracy: as covarianceMatrix; compared with Apache Commons Math 3.6.1 PearsonsCorrelation to 1e-12

## `CovarianceSummary covarianceOfSpan(Span rowMajor, int columns)`

The mean vector and centred cross-products of a span holding `p` columns in row-major order, read chunk by chunk (a 1M x 509 store mapped from a file is never held in the heap). The summary gives covariance and correlation and can be merged with others through `CovarianceAccumulator`.

- since: 0.1.0
- complexity: O(n p^2) time, O(p^2 + 128 p) memory
- accuracy: bit-identical to the same rows given as one matrix, whatever the chunk lengths

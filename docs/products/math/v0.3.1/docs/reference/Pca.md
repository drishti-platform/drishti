<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Pca

## `PcaResult fit(Mat data, boolean standardise)`

The components of `data` (rows are observations): the right singular vectors of `(X - mean) / (scale sqrt(n - 1))`, so that the squared singular values are the variances. With `standardise` each column is divided by its standard deviation (a PCA of the correlation matrix); a constant column then fails in words. At most `min(n, p)` components are returned.

- since: 0.1.0
- complexity: O(n p min(n, p)) time per Jacobi sweep, 6 to 10 sweeps; O(n p) memory
- accuracy: variances against numpy eigh of the covariance matrix to 1e-10 relative on seeded data, small variances to high relative accuracy; X V V' reproduces the centred data to 8 min(n, p) eps

## `PcaResult ofCovariance(CovarianceSummary summary, boolean standardise)`

The components of a streamed data set from its `CovarianceSummary`: the eigenvectors of the covariance matrix (divisor n - 1), or of the correlation matrix with `standardise`. The squares of the data's singular values are not available, so variances much smaller than `1e-8` of the largest are only accurate in absolute terms.

- since: 0.1.0
- complexity: O(p^3) time per Jacobi sweep, O(p^2) memory (independent of the number of rows)
- accuracy: variances within 30 p eps of the largest to the SVD route's; eigenvectors to the same bound divided by the gap between neighbouring variances

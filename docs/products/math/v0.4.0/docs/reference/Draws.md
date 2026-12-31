<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Draws

## `Mat multivariateNormal(RandomStream stream, Vec mean, Mat lower, int count)`

`count` draws of the normal distribution with mean `mean` and covariance `L L^T`, one stream number per normal.

- since: 0.1.0
- complexity: O(count p^2) time, O(count p) memory
- accuracy: exact given the stream: the normal quantile of the uniform numbers, then L z (left to right sums)

## `Mat multivariateT(RandomStream stream, Vec mean, Mat lower, double nu, int count)`

`count` draws of the multivariate Student's t distribution with `nu` degrees of freedom, location `mean` and scale matrix `L L^T`: the normal draw divided by the square root of an independent chi-squared draw over `nu`.

- since: 0.1.0
- complexity: O(count p^2) time, O(count p) memory
- accuracy: exact given the stream (p + 1 uniform numbers per draw)

## `Mat correlatedNormals(Mat uniforms, Vec mean, Mat lower)`

Turns each row of `uniforms` (points in (0, 1), for example from a Sobol sequence) into a correlated normal draw: quantile, then `mean + L z`.

- since: 0.1.0
- complexity: O(rows p^2) time, O(rows p) memory
- accuracy: normal quantile relative 1e-15, then L z; a uniform of 0 or 1 is refused

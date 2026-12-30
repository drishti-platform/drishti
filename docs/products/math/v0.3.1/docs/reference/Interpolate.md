<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Interpolate

## `Curve curve(Vec x, Vec y, InterpolationKind kind, Extrapolation extrapolation)`

Builds the interpolating curve through the nodes `(x_i, y_i)`; the `x` must be strictly increasing and finite, there must be at least two, and `InterpolationKind#LOG_LINEAR` needs positive `y`. Cubic kinds with two nodes are straight lines and with three nodes (not-a-knot) the parabola through them.

- since: 0.1.0
- complexity: O(n) time and memory to build (the spline systems are tridiagonal); O(log n) per evaluation
- accuracy: reproduces scipy's interp1d, CubicSpline (natural and not-a-knot) and PchipInterpolator to 1e-13 relative on the table nodes; linear kinds exact at the nodes

## `Surface surface(Vec x, Vec y, Mat z, InterpolationKind kind, Extrapolation extrapolation)`

Builds the interpolating surface through the grid values `z(i, j)` at `(x_i, y_j)` (rows follow `x`, columns follow `y`). The kind is `InterpolationKind#LINEAR` (bilinear), `InterpolationKind#NATURAL_CUBIC` or `InterpolationKind#NOT_A_KNOT_CUBIC` (bicubic); the other kinds are not linear in the data and are refused.

- since: 0.1.0
- complexity: O(nx ny) time and memory to build; O(nx + ny) per evaluation
- accuracy: the not-a-knot surface reproduces scipy's RectBivariateSpline(kx=3, ky=3, s=0) and every bicubic polynomial to 1e-12; bilinear exact on bilinear functions

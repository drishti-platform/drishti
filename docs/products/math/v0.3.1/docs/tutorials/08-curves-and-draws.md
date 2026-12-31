---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 8: curves, surfaces, fits, programs and draws"
needs: math-core 0.1.0
runs-as-test: java/math-examples (CurvesAndDraws), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 8: curves, surfaces, fits, programs and draws

Every block of code on this page is a region of `java/math-examples/.../CurvesAndDraws.java`, and the output block at the end is exactly what that class
prints; the module's tests compare the page with the code. `out` is the page's output writer. Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

The maths, algorithms, accuracy and cost of every function used here are in [the applied maths guide](../guide/APPLIED.md); the signatures are in the
[reference](../reference/README.md). Everything takes numbers: the nodes of a curve are values you supply, and nothing here builds a curve from instruments.

## 1. A curve through seven nodes

Seven supplied nodes, the same data under four kinds of interpolation. Linear joins them with straight lines; log-linear joins them with lines in the logarithm
(a constant growth rate between nodes); the natural cubic spline and the monotone cubic (PCHIP) are smooth. The values between the nodes differ in the second
decimal, the slopes more, and the area under the curve from 1 to 10 by about 0.5 (2 percent). A plain line beyond the last node follows the last segment
(`LINEAR` extrapolation: 3.5 plus 10 times the slope 0.005); `FLAT` holds the last value.

<!-- include: CurvesAndDraws#curve -->
```java
Vec tenor = Vec.of(0.25, 0.5, 1, 2, 5, 10, 30);
Vec level = Vec.of(1.2, 1.5, 1.9, 2.4, 3.1, 3.4, 3.5); // supplied nodes: a curve of levels against time
for (InterpolationKind kind : new InterpolationKind[] {InterpolationKind.LINEAR, InterpolationKind.LOG_LINEAR, InterpolationKind.NATURAL_CUBIC,
    InterpolationKind.MONOTONE_CUBIC}) {
    Curve c = Interpolate.curve(tenor, level, kind, Extrapolation.FLAT);
    out.printf("%-14s at 3.0: %.4f, at 7.5: %.4f, slope at 3.0: %.4f, area 1 to 10: %.4f%n", kind, c.value(3), c.value(7.5), c.slope(3), c.integral(1, 10));
}
Curve flat = Interpolate.curve(tenor, level, InterpolationKind.MONOTONE_CUBIC, Extrapolation.FLAT);
Curve tangent = Interpolate.curve(tenor, level, InterpolationKind.LINEAR, Extrapolation.LINEAR);
out.printf("beyond the last node (40): flat %.4f, along the last segment %.4f%n", flat.value(40), tangent.value(40));
```

## 2. A jump: the spline rings, the monotone cubic does not

The not-a-knot spline through a step from 0 to 10 overshoots on both sides (about 13 percent of the jump) because a smooth function has to bend to get through
the corner. The monotone cubic keeps every value between the neighbouring nodes: 0 to 10, no more. Choose it when the data are levels that must not leave their
range, and the spline when the data come from a smooth function (it reproduces every cubic exactly).

<!-- include: CurvesAndDraws#overshoot -->
```java
Vec stepX = Vec.of(0, 1, 2, 3, 4, 5);
Vec stepY = Vec.of(0, 0, 0, 10, 10, 10); // a jump: the cubic spline rings, the monotone one does not
Curve ring = Interpolate.curve(stepX, stepY, InterpolationKind.NOT_A_KNOT_CUBIC, Extrapolation.FLAT);
Curve calm = Interpolate.curve(stepX, stepY, InterpolationKind.MONOTONE_CUBIC, Extrapolation.FLAT);
double lowest = 0;
double highest = 10;
double lowestCalm = 0;
double highestCalm = 10;
for (double x = 0; x <= 5; x += 0.01) {
    lowest = Math.min(lowest, ring.value(x));
    highest = Math.max(highest, ring.value(x));
    lowestCalm = Math.min(lowestCalm, calm.value(x));
    highestCalm = Math.max(highestCalm, calm.value(x));
}
out.printf("a jump from 0 to 10: spline range %.3f to %.3f, monotone range %.3f to %.3f%n", lowest, highest, lowestCalm, highestCalm);
```

## 3. A surface on a grid

A grid of values at four expiries and five strikes: a smile that rises with the square root of the expiry. `LINEAR` is bilinear, `NOT_A_KNOT_CUBIC` is bicubic (the
spline in one direction through the splines in the other). The formula that generated the grid gives 0.22733 at (1.5, 93); the bicubic value is within
2e-4 and the bilinear within 4e-5 here, and the bicubic surface also has slopes in both directions (`slopeX`, `slopeY`).

<!-- include: CurvesAndDraws#surface -->
```java
Vec expiry = Vec.of(0.5, 1, 2, 5);
Vec strike = Vec.of(80, 90, 100, 110, 120);
double[] grid = new double[expiry.length() * strike.length()];
for (int i = 0; i < expiry.length(); i++) {
    for (int j = 0; j < strike.length(); j++) {
        double m = (strike.get(j) - 100) / 100;
        grid[i * strike.length() + j] = 0.20 + 0.15 * m * m - 0.03 * m + 0.02 * Math.sqrt(expiry.get(i)); // a smile that rises with expiry
    }
}
Mat values = Mat.rowMajor(grid, expiry.length(), strike.length());
Surface bilinear = Interpolate.surface(expiry, strike, values, InterpolationKind.LINEAR, Extrapolation.FLAT);
Surface bicubic = Interpolate.surface(expiry, strike, values, InterpolationKind.NOT_A_KNOT_CUBIC, Extrapolation.FLAT);
double exact = 0.20 + 0.15 * 0.0049 - 0.03 * -0.07 + 0.02 * Math.sqrt(1.5);
out.printf("at (1.5, 93): bilinear %.5f, bicubic %.5f, formula %.5f; bicubic slope in strike %.5f%n", bilinear.value(1.5, 93), bicubic.value(1.5, 93), exact,
        bicubic.slopeY(1.5, 93));
```

## 4. Fitting a model: Levenberg-Marquardt and the simplex

Twenty-five noisy observations of `2.5 exp(-1.3 t) + 0.5`, with noise of 0.02. Levenberg-Marquardt takes the residual function and the number of residuals, builds the
Jacobian by central differences and converges in a handful of iterations; the parameters are within the noise of the truth and the root-mean-square residual is
the noise level. The derivative-free Nelder-Mead simplex minimises the same cost to the same value in a few hundred evaluations.

<!-- include: CurvesAndDraws#fit -->
```java
double[] t = new double[25];
double[] y = new double[25];
Philox4x32 noise = new Philox4x32(8, 1);
for (int i = 0; i < t.length; i++) {
    t[i] = 0.2 * i;
    y[i] = 2.5 * Math.exp(-1.3 * t[i]) + 0.5 + 0.02 * noise.nextGaussian();
}
MinResult fit = Optimise.levenbergMarquardt((p, r) -> {
    for (int i = 0; i < t.length; i++) {
        r[i] = p[0] * Math.exp(-p[1] * t[i]) + p[2] - y[i];
    }
}, t.length, new double[] {1, 1, 0}, LmOptions.defaults());
out.printf("Levenberg-Marquardt: height %.3f, rate %.3f, floor %.3f (truth 2.5, 1.3, 0.5), rms residual %.4f, %d iterations%n", fit.x()[0], fit.x()[1],
        fit.x()[2], Math.sqrt(2 * fit.value() / t.length), fit.iterations());
MinResult simplex = Optimise.nelderMead(p -> {
    double s = 0;
    for (int i = 0; i < t.length; i++) {
        double r = p[0] * Math.exp(-p[1] * t[i]) + p[2] - y[i];
        s += 0.5 * r * r;
    }
    return s;
}, new double[] {1, 1, 0}, NelderMeadOptions.defaults());
out.printf("Nelder-Mead reaches the same cost %.6f (against %.6f) in %d evaluations%n", simplex.value(), fit.value(), simplex.evaluations());
```

## 5. Roots and one-dimensional minima

Brent's method finds where the spline curve of section 1 crosses 3.0 inside the bracket 1 to 10, to 1e-12, in seven iterations. The same curve through
`minimiseScalar` (the squared distance from 3.0) finds the same place (4.3022), but only to about 1e-8: a minimum is only as sharp as the square root of the machine precision.

<!-- include: CurvesAndDraws#roots -->
```java
Curve decay = Interpolate.curve(tenor, level, InterpolationKind.NOT_A_KNOT_CUBIC, Extrapolation.ERROR);
RootResult when = Optimise.findRoot(x -> decay.value(x) - 3.0, 1, 10, 1e-12);
MinResult bottom = Optimise.minimiseScalar(x -> Math.pow(decay.value(x) - 3.0, 2), 1, 10, 1e-10);
out.printf("the curve crosses 3.0 at %.6f (%d iterations); the least distance from 3.0 is at %.4f%n", when.root(), when.iterations(), bottom.x()[0]);
```

## 6. Programs: a minimum-variance portfolio and a small linear program

A long-only portfolio of three assets with budget 1 and expected return at least 5 percent, minimising the variance `w' C w` (half of it is the objective of the
quadratic program, so the variance printed is twice the value). The active-set method starts from a feasible vertex (found by the simplex), drops and adds
constraints, and stops when the multipliers are non-negative. The linear program is the classic two-variable example with the vertex at (3, 1).

<!-- include: CurvesAndDraws#programs -->
```java
Mat covariance = Mat.ofRows(new double[] {0.040, 0.006, 0.002}, new double[] {0.006, 0.025, 0.004}, new double[] {0.002, 0.004, 0.010});
double[] expected = {0.09, 0.06, 0.03};
ConstrainedResult weights = Optimise.quadraticProgram(covariance, Vec.of(0, 0, 0), Mat.ofRows(new double[] {1, 1, 1}), Vec.of(1),
        Mat.ofRows(new double[] {-0.09, -0.06, -0.03}, new double[] {-1, 0, 0}, new double[] {0, -1, 0}, new double[] {0, 0, -1}), Vec.of(-0.05, 0, 0, 0));
double expectedReturn = expected[0] * weights.x()[0] + expected[1] * weights.x()[1] + expected[2] * weights.x()[2];
out.printf("long-only minimum variance with a 5%% target: weights %.4f %.4f %.4f, return %.4f, variance %.6f%n", weights.x()[0], weights.x()[1], weights.x()[2],
        expectedReturn, 2 * weights.value());
ConstrainedResult mix = Optimise.linearProgram(Vec.of(-3, -2), Mat.ofRows(new double[] {1, 1}, new double[] {1, 3}, new double[] {1, 0}), Vec.of(4, 6, 3), null, null);
out.printf("linear program: %s at (%.1f, %.1f), objective %.1f after %d pivots%n", mix.status(), mix.x()[0], mix.x()[1], mix.value(), mix.iterations());
```

## 7. Correlated draws from factors

A Cholesky factor needs a positive definite matrix; the principal-component loadings serve any positive semi-definite one and let you keep the few factors
that matter. Two factors keep 3.954 of the variance 4 of the first variable (99 percent), and the covariances of the draws follow.

<!-- include: CurvesAndDraws#factors -->
```java
Mat cov = Mat.ofRows(new double[] {4, 2.4, 1.2}, new double[] {2.4, 3, 0.9}, new double[] {1.2, 0.9, 1});
Mat loadings = Simulate.pcaLoadings(cov, 2); // two components carry most of the variance
Mat z = Simulate.standardNormals(new Philox4x32(11, 1), 20000, 2);
Mat draws = Simulate.factorDraws(z, Vec.of(0, 0, 0), loadings);
double v0 = 0;
double c01 = 0;
for (int r = 0; r < draws.rows(); r++) {
    v0 += draws.get(r, 0) * draws.get(r, 0);
    c01 += draws.get(r, 0) * draws.get(r, 1);
}
out.printf("two factors: sample variance of x0 %.3f (matrix 4, factors keep %.3f), covariance of x0 and x1 %.3f (matrix 2.4)%n", v0 / draws.rows(),
        loadings.get(0, 0) * loadings.get(0, 0) + loadings.get(0, 1) * loadings.get(0, 1), c01 / draws.rows());
```

## 8. Paths: the bridge with Sobol points, and mean reversion

Geometric Brownian motion is sampled exactly (no time-stepping error). With 1024 Sobol points and the Brownian bridge order, the first coordinate fixes the
terminal value, so the mean of `S(1)` is accurate to 0.02 where 1024 pseudo-random paths reach 0.1. (A random digital shift keeps the Sobol points off the corner
of the cube, where the normal quantile is infinite.) The mean-reverting process uses its exact transition too: a level of 0.03, a start of 0.02 and a speed of
1.5 give `0.03 - 0.01 e^-1.5` after a year.

<!-- include: CurvesAndDraws#paths -->
```java
Vec times = Vec.of(0.25, 0.5, 0.75, 1.0);
int n = 1024;
Sobol sobol = new Sobol(4, new Philox4x32(5)); // a random digital shift keeps the points off the corner of the cube
double[] u = new double[4];
double[] qz = new double[n * 4];
for (int r = 0; r < n; r++) {
    sobol.next(u);
    for (int j = 0; j < 4; j++) {
        qz[r * 4 + j] = Special.normalQuantile(u[j]);
    }
}
Mat bridge = Simulate.geometricBrownianPaths(Mat.rowMajor(qz, n, 4), times, 100, 0.05, 0.2, PathOrder.BRIDGE);
Mat pseudo = Simulate.geometricBrownianPaths(Simulate.standardNormals(new Philox4x32(5, 2), n, 4), times, 100, 0.05, 0.2, PathOrder.SEQUENTIAL);
double exactMean = 100 * Math.exp(0.05);
out.printf("E[S(1)] = %.4f: Sobol with the bridge %.4f (error %.4f), pseudo-random %.4f (error %.4f)%n", exactMean, mean(bridge, 3), Math.abs(mean(bridge, 3) - exactMean),
        mean(pseudo, 3), Math.abs(mean(pseudo, 3) - exactMean));
Mat rate = Simulate.meanRevertingPaths(Simulate.standardNormals(new Philox4x32(6, 1), 4000, 4), times, 0.02, 1.5, Vec.of(0.03, 0.03, 0.03, 0.03), 0.01);
out.printf("mean-reverting level after 1 year: %.4f (closed form %.4f)%n", mean(rate, 3), 0.03 + (0.02 - 0.03) * Math.exp(-1.5));
```

## 9. Resampling: how sure is a tail quantile?

Resample a 500-day history 200 times, take the 1 percent quantile of each resample (as a loss), and look at the spread. The standard error (about 10 percent of the
estimate) is the honest width of a tail quantile taken from 500 days; the resample mean (2335) differs from the history's own figure (2259) by less than half of it.

<!-- include: CurvesAndDraws#resample -->
```java
Philox4x32 world = new Philox4x32(21, 1);
double[] pnl = new double[500];
for (int i = 0; i < pnl.length; i++) {
    pnl[i] = 1000 * world.nextGaussian();
}
Vec history = Vec.of(pnl);
Philox4x32 resampler = new Philox4x32(21, 2);
double[] quantiles = new double[200];
for (int b = 0; b < quantiles.length; b++) {
    quantiles[b] = -Quantiles.quantile(Vec.of(Simulate.resample(history, resampler, pnl.length, 1)), 0.01, QuantileRule.R7);
}
double m = mean(Mat.rowMajor(quantiles, quantiles.length, 1), 0);
double s = 0;
for (double v : quantiles) {
    s += (v - m) * (v - m);
}
out.printf("1%% quantile of the history %.0f; over 200 resamples mean %.0f, standard error %.0f%n", -Quantiles.quantile(history, 0.01, QuantileRule.R7), m,
        Math.sqrt(s / (quantiles.length - 1)));
```

## The whole output

<!-- output: CurvesAndDraws -->
```text
LINEAR         at 3.0: 2.6333, at 7.5: 3.2500, slope at 3.0: 0.2333, area 1 to 10: 26.6500
LOG_LINEAR     at 3.0: 2.6137, at 7.5: 3.2465, slope at 3.0: 0.2230, area 1 to 10: 26.5840
NATURAL_CUBIC  at 3.0: 2.7321, at 7.5: 3.3111, slope at 3.0: 0.2702, area 1 to 10: 27.0807
MONOTONE_CUBIC at 3.0: 2.7097, at 7.5: 3.3058, slope at 3.0: 0.2776, area 1 to 10: 27.0392
beyond the last node (40): flat 3.5000, along the last segment 3.5500
a jump from 0 to 10: spline range -1.283 to 11.283, monotone range 0.000 to 10.000
at (1.5, 93): bilinear 0.22729, bicubic 0.22746, formula 0.22733; bicubic slope in strike -0.00051
Levenberg-Marquardt: height 2.500, rate 1.323, floor 0.507 (truth 2.5, 1.3, 0.5), rms residual 0.0210, 7 iterations
Nelder-Mead reaches the same cost 0.005507 (against 0.005507) in 416 evaluations
the curve crosses 3.0 at 4.302175 (7 iterations); the least distance from 3.0 is at 4.3022
long-only minimum variance with a 5% target: weights 0.2222 0.2222 0.5556, return 0.0500, variance 0.008370
linear program: OPTIMAL at (3.0, 1.0), objective -11.0 after 2 pivots
two factors: sample variance of x0 3.984 (matrix 4, factors keep 3.954), covariance of x0 and x1 2.375 (matrix 2.4)
E[S(1)] = 105.1271: Sobol with the bridge 105.1053 (error 0.0218), pseudo-random 105.0205 (error 0.1066)
mean-reverting level after 1 year: 0.0278 (closed form 0.0278)
1% quantile of the history 2259; over 200 resamples mean 2335, standard error 214
```

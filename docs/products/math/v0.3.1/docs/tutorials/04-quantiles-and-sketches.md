---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 4: quantiles, descriptive statistics, covariance and sketches"
needs: math-core 0.1.0
runs-as-test: java/math-examples (QuantilesAndSketches), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 4: quantiles, descriptive statistics, covariance and sketches

Every block of code on this page is a region of `java/math-examples/.../QuantilesAndSketches.java`, and the output block at the end is
exactly what that class prints; the module's tests compare the page with the code. `out` is the page's output writer. Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

The maths, algorithms, accuracy and cost of every function used here are in [the statistics guide](../guide/STATISTICS.md); the signatures
are in the [reference](../reference/README.md).

## 1. One quantile, nine definitions

A sample of 100 scenario profits and losses has no single "5% quantile": the definition decides how the gap between the 5th and 6th worst
value is treated. The library names the nine definitions of Hyndman and Fan as `QuantileRule.R1` to `R9`; the rule is an argument, never a
different function. With the numbers -50 to 49 each once, the 5th smallest is -46 and the 6th is -45. R1 takes the 5th (the "5th worst scenario"
rule), R7 (the default of R, NumPy and Excel) interpolates at position `(n - 1) p + 1 = 5.95`, R6 at `(n + 1) p = 5.05`, R8 at 5.35.
`quantiles` answers several probabilities from one sort.

<!-- include: QuantilesAndSketches#rules -->
```java
double[] pnl = new double[100];
for (int i = 0; i < 100; i++) {
    pnl[i] = (i * 37) % 100 - 50; // a shuffled set of the numbers -50 .. 49
}
Vec scenarios = Vec.of(pnl);
for (QuantileRule rule : new QuantileRule[] {QuantileRule.R1, QuantileRule.R6, QuantileRule.R7, QuantileRule.R8}) {
    out.printf("5%% quantile under %s: %.4f%n", rule, Quantiles.quantile(scenarios, 0.05, rule));
}
double[] tails = Quantiles.quantiles(scenarios, new double[] {0.01, 0.99}, QuantileRule.R7);
out.printf("median %.1f, 1%% and 99%% under R7: %.2f and %.2f%n", Quantiles.median(scenarios), tails[0], tails[1]);
```

## 2. An exact quantile of data that does not fit in one array

`quantileOfSpan` reads a `Span` (here three chunks; in real use chunks of a mapped file) and finds the exact order statistics by a histogram
select over order-preserving keys: a few passes over the data, 32 KiB of heap, no copy and no sort. It returns the same bits as the quantile
of the same values in one vector, whatever the chunk lengths.

<!-- include: QuantilesAndSketches#span -->
```java
double[] big = new double[30_000];
SplittableRandom rnd = new SplittableRandom(2026);
for (int i = 0; i < big.length; i++) {
    big[i] = Math.sqrt(-2 * Math.log(1 - rnd.nextDouble())) * Math.cos(2 * Math.PI * rnd.nextDouble());
}
Span chunks = Span.ofArrays(Arrays.copyOfRange(big, 0, 11_111), Arrays.copyOfRange(big, 11_111, 20_000), Arrays.copyOfRange(big, 20_000, big.length));
double exactSpan = Quantiles.quantileOfSpan(chunks, 0.99, QuantileRule.R7);
double exactVec = Quantiles.quantile(Vec.of(big), 0.99, QuantileRule.R7);
out.printf("99%% quantile of 30000 values in 3 chunks: %.6f, same bits as one vector: %b%n", exactSpan, exactSpan == exactVec);
```

## 3. Descriptive statistics, one pass, mergeable

`summary` gives the count, mean, extremes, both variances and the skewness and excess kurtosis in one pass over the data. The same figures
come from a `MomentsAccumulator`: two accumulators that saw different parts of the data merge into the accumulator of the whole, which is how
partitions or threads combine without a second pass. The sample forms (divisors `n - 1`, and the adjusted `G1` and `G2`) are the ones of
spreadsheets and Commons Math; `Bias.POPULATION` gives the moment forms.

<!-- include: QuantilesAndSketches#moments -->
```java
Summary s = Moments.summary(Vec.of(big));
out.printf("n %d, mean %.4f, sd %.4f, skewness %.4f, excess kurtosis %.4f%n", s.count(), s.mean(), s.sampleStdDev(), s.sampleSkewness(),
        s.sampleExcessKurtosis());
MomentsAccumulator left = new MomentsAccumulator();
MomentsAccumulator right = new MomentsAccumulator();
left.add(Vec.of(Arrays.copyOfRange(big, 0, 12_345)));
right.add(Vec.of(Arrays.copyOfRange(big, 12_345, big.length)));
left.merge(right);
out.printf("two halves merged: sd %.4f, skewness %.4f (Bias.%s form)%n", left.result().sampleStdDev(), left.result().sampleSkewness(), Bias.SAMPLE);
```

## 4. Covariance and correlation

Rows are observations, columns are variables. The second column here is about twice the first, so their correlation is close to 1; the third
runs the other way. For data that is too large for a matrix in memory use `Covariance.covarianceOfSpan` or a `CovarianceAccumulator`
(memory `p^2 + 128 p` doubles, whatever the number of rows).

<!-- include: QuantilesAndSketches#covariance -->
```java
Mat data = Mat.ofRows(new double[] {1, 2, 9}, new double[] {2, 4, 7}, new double[] {3, 6.5, 8}, new double[] {4, 8, 4}, new double[] {5, 10.5, 2});
Mat cov = Covariance.covarianceMatrix(data, 1);
Mat cor = Covariance.correlationMatrix(data);
out.printf("cov(0,1) = %.4f, cov(0,0) = %.4f%n", cov.get(0, 1), cov.get(0, 0));
out.printf("corr(0,1) = %.4f, corr(0,2) = %.4f, corr(1,2) = %.4f%n", cor.get(0, 1), cor.get(0, 2), cor.get(1, 2));
```

## 5. Sketches: approximate answers in small memory

A KLL sketch and a t-digest answer quantiles from a few hundred numbers; the t-digest is the more accurate in the far tails, KLL has a
guaranteed rank error. HyperLogLog counts distinct values in 16 KiB, Space-Saving finds the frequent values with a bound on every count. All
of them merge, so a sketch per partition becomes one sketch of the whole.

<!-- include: QuantilesAndSketches#sketches -->
```java
KllSketch kll = new KllSketch(200);
kll.update(chunks);
TDigest digest = new TDigest(100);
digest.update(chunks);
out.printf("kept %d of %d values; KLL median %.4f, t-digest median %.4f, KLL 99%% %.4f, t-digest 99%% %.4f, exact 99%% %.4f%n", kll.retained(),
        kll.count(), kll.quantile(0.5), digest.quantile(0.5), kll.quantile(0.99), digest.quantile(0.99), exactVec);
double[] ids = new double[50_000];
for (int i = 0; i < ids.length; i++) {
    ids[i] = i % 7_000; // 7000 distinct values, each seen 7 or 8 times
}
HyperLogLog hll = new HyperLogLog(14);
hll.add(Span.ofArrays(ids));
out.printf("distinct values: about %.0f (true 7000, standard error %.2f%%)%n", hll.estimate(), 100 * hll.standardError());
double[] skew = new double[10_000];
for (int i = 0; i < skew.length; i++) {
    skew[i] = i % 4 == 0 ? 1 : i % 4 == 1 ? 2 : 100 + (i % 977); // 1 and 2 are each a quarter of the data
}
HeavyHitter[] top = Sketches.heavyHitters(Span.ofArrays(skew), 20);
out.println("most frequent: " + top[0].itemAsDouble() + " x " + top[0].count() + ", then " + top[1].itemAsDouble() + " x " + top[1].count()
        + " (error at most " + top[0].maxError() + ")");
```

## The whole output

<!-- output: QuantilesAndSketches -->
```text
5% quantile under R1: -46.0000
5% quantile under R6: -45.9500
5% quantile under R7: -45.0500
5% quantile under R8: -45.6500
median -0.5, 1% and 99% under R7: -49.01 and 48.01
99% quantile of 30000 values in 3 chunks: 2.352328, same bits as one vector: true
n 30000, mean -0.0008, sd 1.0024, skewness 0.0385, excess kurtosis -0.0536
two halves merged: sd 1.0024, skewness 0.0385 (Bias.SAMPLE form)
cov(0,1) = 5.2500, cov(0,0) = 2.5000
corr(0,1) = 0.9977, corr(0,2) = -0.9220, corr(1,2) = -0.9018
kept 547 of 30000 values; KLL median 0.0028, t-digest median -0.0058, KLL 99% 2.4071, t-digest 99% 2.3663, exact 99% 2.3523
distinct values: about 6986 (true 7000, standard error 0.81%)
most frequent: 1.0 x 2500, then 2.0 x 2500 (error at most 0)
```

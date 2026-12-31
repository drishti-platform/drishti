---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Tutorial 9: a frame prepares the data, the maths reads it"
needs: math-core 0.1.0, math-frame 0.1.0
runs-as-test: java/math-examples (FramesToMaths), checked by DocsExamplesTest
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Tutorial 9: a frame prepares the data, the maths reads it

Every block of code on this page is a region of `java/math-examples/.../FramesToMaths.java`, and the output block at the end is exactly what that class
prints; the module's tests compare the page with the code. `out` is the page's output writer. Run it yourself:

```
java/mvnw -f java/pom.xml -pl math-examples -am test
```

The contract of every operation (null rules, output order, errors) is [FRAME-CONTRACT.md](../FRAME-CONTRACT.md); the algorithms and costs are in
[the frames guide](../guide/FRAMES.md); the signatures are in the [reference](../reference/README.md). A frame never reads the lake and never prices
anything: it shapes numbers that the maths families then read.

## 1. A frame from arrays

Twenty-four observations on three desks over eight days: an exposure, an interest rate (two readings are missing, so two nulls) and a loss. A float64 column
is a `Vec` underneath, so a column built from a `Vec` is that vector itself and nothing is copied; the other types are arrays.

<!-- include: FramesToMaths#build -->
```java
int n = 24; // three desks, eight days each: observations of a loss against an exposure and a rate
String[] desk = new String[n];
long[] day = new long[n];
double[] exposure = new double[n];
Double[] rate = new Double[n];
double[] loss = new double[n];
for (int i = 0; i < n; i++) {
    desk[i] = new String[] {"rates", "fx", "credit"}[i % 3];
    day[i] = i / 3 + 1;
    exposure[i] = 10 + 3 * Math.sin(i) + i % 5;
    rate[i] = i == 7 || i == 19 ? null : 0.02 + 0.001 * ((i * 7) % 11); // two missing readings
    loss[i] = 5 + 2 * exposure[i] - 40 * (rate[i] == null ? 0.025 : rate[i]) + 0.05 * Math.cos(3.0 * i);
}
Vec view = Vec.of(exposure); // a float64 column can be a view: the frame holds this vector itself, not a copy
Frame obs = Frame.of(Column.strings("desk", desk), Column.longs("day", day), Column.doubles("exposure", view),
        Column.of("rate", (Object[]) rate), Column.doubles("loss", loss));
out.printf("%d rows, columns %s%n", obs.rows(), obs.names());
out.printf("the exposure column is the vector we gave it: %b%n", obs.column("exposure").vec() == view);
```

## 2. A lazy plan

Nothing runs while the plan is built. Each step is checked against the columns and types as it is added (try `Expr.col("nope")`: it fails at once with the names that
exist). `explain` shows the optimised plan, source at the bottom: the filter stays below the group-by, and a filter placed after a sort would move below it.
Groups come out in order of first appearance, the sort is stable, and the aggregates skip nulls, so `fx` has six days (the two missing readings were filtered out)
while the other desks have eight.

<!-- include: FramesToMaths#lazy -->
```java
LazyFrame perDesk = obs.lazy("obs")
        .filter(Expr.col("rate").isNotNull())
        .withColumns(Expr.col("exposure").div(10).alias("scaled"))
        .groupBy("desk")
        .agg(Expr.len().alias("days"), Expr.col("scaled").mean().alias("mean_scaled"), Expr.col("loss").sum().alias("total_loss"),
                Expr.col("loss").std(1).alias("loss_sd"))
        .sort(SortKey.desc("total_loss"));
out.println(perDesk.explain());
out.println(perDesk.collect().show(10));
```

## 3. The plan as text

The plan is a tree of operations that writes as canonical JSON (keys in alphabetical order, no white space), so equal plans have equal text. Reading it back and
running it on the same sources gives the same frame: this is the form that another engine receives.

<!-- include: FramesToMaths#plantext -->
```java
String text = perDesk.plan().toJson();
Frame again = JavaFrameEngine.INSTANCE.execute(Plan.fromJson(text), perDesk.sources());
out.printf("the plan is %d characters of JSON; read back and run, it gives the same frame: %b%n", text.length(), again.sameAs(perDesk.collect()));
```

## 4. Wide to long and back

`pivot` turns the days into columns (one row per desk, a cell is the sum of the losses of that desk and day); `unpivot` turns them back into rows. The pivoted columns are
named by the text of the values, so the days come back as text.

<!-- include: FramesToMaths#reshape -->
```java
Frame wide = obs.lazy("obs").filter(Expr.col("day").le(4))
        .pivot(List.of("desk"), "day", "loss", Aggregation.SUM).collect();
out.println(wide.show(5));
Frame longAgain = wide.lazy("w").unpivot(List.of("desk"), List.of("1", "2", "3", "4"), "day", "loss").sort(SortKey.asc("desk"), SortKey.asc("day")).limit(4).collect();
out.println(longAgain.show(4));
```

## 5. An as-of join

A limit takes effect on a given day and stays until the next one. `joinAsof` gives each loss the limit that was in force on its day: the last row of the limits at or
before the day. Both sides must be sorted by the key (this is checked).

<!-- include: FramesToMaths#asof -->
```java
Frame limits = Frame.of(Column.longs("day", 1, 4, 7), Column.doubles("limit", 20.0, 26.0, 31.0)); // a limit takes effect on a day
Frame breach = obs.lazy("obs").filter(Expr.col("desk").eq(Expr.lit("fx")))
        .joinAsof(limits.lazy("limits"), "day")
        .select(Expr.col("day"), Expr.col("loss"), Expr.col("limit"), Expr.col("loss").gt(Expr.col("limit")).alias("over"))
        .collect();
out.println(breach.show(8));
```

## 6. Windows

A rolling mean over the last three days is null until three days exist; the running sum continues down the rows.

<!-- include: FramesToMaths#window -->
```java
Frame trend = obs.lazy("obs").filter(Expr.col("desk").eq(Expr.lit("rates")))
        .select(Expr.col("day"), Expr.col("loss").rollingMean(3).alias("avg3"), Expr.col("loss").cumSum().alias("running"))
        .collect();
out.println(trend.show(5));
```

## 7. A frame feeding a regression

The two rows with a missing rate are dropped, the regressors are laid side by side for the ordinary least squares fit, and the loss column goes in as the vector it is. The
fit recovers the formula that made the data (5, 2, -40) up to the wobble that was added.

<!-- include: FramesToMaths#regression -->
```java
Frame clean = obs.lazy("obs").filter(Expr.col("rate").isNotNull()).collect();
double[] cells = new double[2 * clean.rows()]; // the two regressors side by side, column-major
for (int i = 0; i < clean.rows(); i++) {
    cells[i] = clean.column("exposure").vec().get(i);
    cells[clean.rows() + i] = clean.column("rate").vec().get(i);
}
Vec y = clean.column("loss").vec(); // a view: the frame's own column, no copy
RegressionFit fit = Regression.ols(Mat.colMajor(cells, clean.rows(), 2), y, true);
out.printf("%d rows: loss = %.3f + %.3f exposure %+.3f rate (truth 5, 2, -40), R squared %.5f%n", fit.observations(), fit.coefficients()[0],
        fit.coefficients()[1], fit.coefficients()[2], fit.rSquared());
```

## 8. A frame aggregate is the maths call

The mean of a column in a frame is computed by `Moments.mean` on the column's vector, so the two agree to the last bit, and so do sum, standard deviation, median and quantile.
There is no second implementation of any of them.

<!-- include: FramesToMaths#asmaths -->
```java
Frame stats = obs.lazy("obs").select(Expr.col("loss").mean().alias("mean"), Expr.col("loss").median().alias("median")).collect();
Vec all = obs.column("loss").vec();
out.printf("frame mean %.6f and the maths mean of the same column %.6f are the same bits: %b%n", stats.column("mean").getDouble(0),
        com.ash.drishtiplatform.math.stats.descriptive.Moments.mean(all),
        Double.doubleToLongBits(stats.column("mean").getDouble(0)) == Double.doubleToLongBits(com.ash.drishtiplatform.math.stats.descriptive.Moments.mean(all)));
```

## The whole output

<!-- output: FramesToMaths -->
```text
24 rows, columns [desk, day, exposure, rate, loss]
the exposure column is the vector we gave it: true
SORT by=[total_loss], descending=[total_loss], nulls_last=true
  GROUP_BY keys=[desk], alias(len(), name=days), alias(mean(col(scaled)), name=mean_scaled), alias(sum(col(loss)), name=total_loss), alias(std(col(loss), ddof=1), name=loss_sd)
    WITH_COLUMNS alias(div(col(exposure), 10.0), name=scaled)
      FILTER is_not_null(col(rate))
        SCAN source=obs
desk:string | days:int64 | mean_scaled:float64 | total_loss:float64 | loss_sd:float64
rates | 8 | 1.1927 | 222.5298 | 3.8228
credit | 8 | 1.1888 | 222.2638 | 7.4806
fx | 6 | 1.1665 | 164.2361 | 4.3145
the plan is 1133 characters of JSON; read back and run, it gives the same frame: true
desk:string | 1:float64 | 2:float64 | 3:float64 | 4:float64
rates | 24.2500 | 30.6012 | 24.1965 | 34.3381
fx | 30.9193 | 27.4614 | 31.9145 | 20.7836
credit | 33.5838 | 18.3285 | 36.1174 | 20.1994
desk:string | day:string | loss:float64
credit | 1 | 33.5838
credit | 2 | 18.3285
credit | 3 | 36.1174
credit | 4 | 20.1994
day:int64 | loss:float64 | limit:float64 | over:bool
1 | 30.9193 | 20.0000 | true
2 | 27.4614 | 20.0000 | true
3 | 31.9145 | 20.0000 | true
4 | 20.7836 | 26.0000 | false
5 | 32.6143 | 26.0000 | true
6 | 24.3606 | 26.0000 | false
7 | 32.9443 | 31.0000 | true
8 | 28.0969 | 31.0000 | false
day:int64 | avg3:float64 | running:float64
1 | null | 24.2500
2 | null | 54.8512
3 | 26.3492 | 79.0477
4 | 29.7119 | 113.3858
5 | 27.7429 | 138.0800
... 8 rows
22 rows: loss = 5.027 + 2.000 exposure -40.956 rate (truth 5, 2, -40), R squared 0.99995
frame mean 28.078686 and the maths mean of the same column 28.078686 are the same bits: true
```

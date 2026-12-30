---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Frames: the Frame API, the lazy plan and the Java frame engine"
covers: math-frame 0.1.0 (pure Java), packages com.ash.drishtiplatform.math.frame and .frame.model
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Frames

`math-frame` is the programmatic frame layer: a way to shape tables of numbers, text and flags before the maths families read them. It is not a second SQL engine (SQL text over lake
tables is DuckDB's job), it never reads or writes the lake (Drishti Lake hands it Arrow batches, later), and it knows nothing of trades or instruments. The behaviour of every
operation is fixed by the [Frame contract](../FRAME-CONTRACT.md) (types, null rules, output order, errors, the plan format and the parity fixture); this guide gives the algorithm and
cost of each operation in the Java engine and the edge cases. The signatures are in the generated [reference](../reference/README.md) (`Frame`, `Column`, `Expr`, `LazyFrame`, `Plan`, `FrameEngine`,
`FrameParity`); the hands-on version is [Tutorial 9](../tutorials/09-frames-to-maths.md), whose code and output are checked against `math-examples`.

**How the behaviour is checked.** The parity fixture `java/math-frame/src/test/resources/parity/core.jsonl` holds 78 cases, one line each, with the expected frame worked out by hand and
stated in the case name: every operation of the contract at least once, every null rule, the edge cases (empty input, all-null groups, `-0.0` and NaN as keys, duplicate join keys)
and one case for each refusal. A test checks that every operation named in the contract has a case, so the fixture cannot fall behind the contract. Every engine is run against the same file.

## 1. Columns and frames

A `Column` is immutable: a name, one of four types (`FLOAT64`, `INT64`, `BOOL`, `STRING`) and a position-wise null mark. A float64 column holds a `Vec`, so `Column.doubles(name, vec)` is
that vector itself (heap, direct, mapped, or Arrow-backed through `math-arrow`) and `column.vec()` hands the same view to any maths family without a copy; `vec()` refuses a column that holds
nulls and `vecNaN()` copies with NaN in their place. A `Frame` is an ordered list of columns of one length with distinct names; operations return new frames and share the columns they do not change.
Row selection (`take`) copies the selected values once, column by column.

## 2. Expressions and plans

An `Expr` is a tree of an operation, argument expressions and attributes. Building one checks the arity and the required attributes; typing is checked when it meets a schema. A `LazyFrame` is a
plan plus the frames of its sources, and each method adds one node after checking it against the schema of its input (`Schemas.infer`): an unknown column, a predicate that is not bool, a text
column in a sum, a column that is neither a key nor inside an aggregate in `group_by`, two output columns of one name, join keys of different types, are all refused when the step is added, in words,
with the names that exist. After a `pivot` the columns depend on the data, so `schema()` is null and the later steps are checked when the plan runs. A `Plan` writes as canonical JSON
(`toJson`, keys alphabetical, no white space) and reads back with `Plan.fromJson`, which refuses an unknown version, operation, arity or missing attribute; the format is section 2 of the contract.

`collect()` runs the plan on the Java engine; `collect(engine)` on another `FrameEngine`, after asking it `unsupported(plan)`. The optimiser merges adjacent filters into one conjunction and moves a
filter below a sort; neither changes the result (a filter keeps a subsequence, a stable sort keeps the relative order, and `and` of two predicates is true exactly where both are), only the work.

## 3. The operations of the Java engine

| Operation | Algorithm | Time | Extra memory |
|---|---|---|---|
| `select`, `with_columns` | each expression evaluated over whole columns (vectorised loops); a length-1 result broadcasts | O(rows) per expression | one column per expression |
| `filter` | predicate column, then one `take` of the true rows | O(rows) | the kept rows |
| arithmetic, comparison, logic | one loop; `int64` with `Math.*Exact` (overflow is an error); `and`/`or` by the Kleene table | O(rows) | one column |
| `sum`, `mean`, `std`, `var`, `median`, `quantile` | the values of each group are gathered (non-null) and passed to `Reduce.sum`, `Moments`, `Quantiles`: **the same bits as the same call on the vector** | O(rows) (median and quantile: expected O(n) per group) | one group's values |
| `min`, `max` | one pass under the IEEE total order (NaN is the largest) | O(rows) | none |
| `group_by` | hash of the normalised key row (a `-0.0` is `0.0`, all NaNs equal, a null is a key); groups in order of first appearance | O(rows) expected | the groups' row numbers |
| `join` (inner, left) | hash of the right side's key rows (null keys left out), probe in left order; matches in right order | O(left + right + output) | the hash |
| `join_asof` | per key group the right rows are sorted by `on` (checked): a binary search for the last row at or below the left value; tolerance applies after | O((left + right) log right) | the groups |
| `sort` | stable merge sort of row numbers by the keys (total order for floats, code points for text) | O(rows log rows) | the permutation |
| `concat`, `unpivot`, `pivot` | one gather per output column; pivot aggregates each (row, column) cell with the same aggregate code as `group_by` | O(output) | the output |
| `rolling_*` | each window is gathered and passed to the maths function (no sliding recurrence, so no drift) | O(rows x window) | one window |
| `cum_sum`, `shift` | one pass | O(rows) | one column |

**Choices to know.** (1) Division is always float64. (2) A float64 `sum` is the library's pairwise sum, so it does not depend on the group's size or position; a running `cum_sum` is a plain left-to-right sum
(each step is one addition, which is what a running total is). (3) The `std` of fewer than `ddof + 1` values is null, not NaN. (4) `median` and `quantile` refuse NaN in the values, as the quantile family does; filter them first.
(5) Text is ordered by code point, not by UTF-16 unit. (6) Group-by, join and sort are in memory: the Java frame engine has no streaming form for input larger than memory; the Polars-backed frame engine (`math-frame-polars`) answers a frame larger than memory.
(7) `rolling_*` of an `int64` column keeps `int64` for sum, min and max and gives float64 for mean and std.

## 4. Edge cases

| Case | Result |
|---|---|
| No rows | every operation returns a frame with the right columns; aggregates give 0 for sum and count, null for the rest |
| All nulls | sum 0, count 0, mean null, min null, a group of only nulls is still a group |
| One row | `std` with ddof 1 is null; a rolling window of 1 gives null for `rolling_std` |
| `-0.0`, NaN as keys | one key each (group-by, join, n_unique); sort puts `-0.0` before `0.0` and NaN last |
| Duplicate join keys on both sides | the product of the matches, left row order, right row order inside |
| Mixed int and float in one expression | float64; `int64` only when every input is `int64` |
| Overflow of `int64` in add, sub, mul, sum, cum_sum, rolling_sum, neg of the minimum | `MathException`, never a wrap |
| A plan that names a source that was not given | refused in words before anything runs |

## 5. Engines, health and parity

A `FrameEngine` has `execute(plan, sources)`, `unsupported(plan)` (what it cannot run, in words), `health()` and a `name()`. The Java engine is always present, runs the whole contract and
is UP. A later engine (Polars through the Python runtime) will be preferred when installed and will report DEGRADED with the reason when the Java engine serves instead; it is held to
the same results by `FrameParity.run(engine, fixture)`, which returns the cases that differ, with the reason, and counts an unsupported case as skipped, never as passed. A frame result and
the maths on its columns can be mixed freely because they are the same functions on the same views.

## 6. The Polars engine (module `math-frame-polars`)

`PolarsFrameEngine` runs a plan in Polars, in a worker the host provides (route R1). The module knows no host: the host implements the small interface `FrameWorker` (`run(planJson, sources, streaming, timeout)`
and `health()`), and the engine does the rest.

- **Data in.** Each source is written once as an Arrow IPC file by `FrameArrow.write` (record batches of at most 65,536 rows; float64, int64, bool and utf8, every column nullable). A source that
  itself came from a file (a previous Polars result, or `FrameArrow.open(file)`) is handed over by that file and not written again. The files the call wrote are deleted when it returns.
- **Data out.** The worker answers one Arrow IPC file with one record batch (a file with more is refused: "a frame result is one record batch; this file has N"). The file is mapped, not read into the heap:
  a float64 column is a `Vec` view over the map (**zero copy**; a column with nulls adds a copy of its validity), while int64, bool and text columns are decoded into the column's arrays (**a copy**).
  The file is deleted when the result `Frame` is unreachable.
- **What it cannot run.** Polars has one quantile rule that the contract shares exactly, R7 (and `median`). A plan with another rule is listed by `unsupported(plan)` with the words "quantile rule R1 needs the Java
  frame engine", and `LazyFrame.collect(engine)` refuses it; the host then runs that plan on the Java engine. Integer overflow of int64 arithmetic is an error in the contract, and the worker checks it; an
  operation the worker cannot check on a machine is added to the unsupported list by `unsupportedOperations`.
- **Checks.** `Plan.check(sources)` runs the schema checks of the contract (unknown column, wrong type, a missing source) before any file is written, with the same words as the Java engine.

## 7. Larger than memory

A source that is a file is never read into the heap. `FrameArrow.open(file)` maps a one-batch Arrow IPC file; its float64 columns are views over the map and its text and integer columns are decoded
only when read in Java. The Polars engine hands such a file to the worker by its path.

- **The streaming rule.** The engine adds up the sizes of the source files of one call. At or above `streamingAbove` (the host's `compute.frames.streaming-above`, 256 MB unless set) the worker runs
  the plan in Polars' streaming engine, which works through the file in pieces; below it the plan runs in the ordinary engine. The answers are the same: the parity fixture runs both ways.
- **What must fit.** The worker's private memory is capped by its pool (`memory`), and the mapped input is not counted against it (file pages are the operating system's to drop and reload).
  The answer must fit: it is one record batch of at most 2 GB. A `pivot` collects its input before it spreads it, so the input of a pivot must fit in memory; filter or aggregate it first.
- **Measured.** A `group_by` with 1,000 groups over 100,000,000 rows of two float64 columns (1.6 GB, one record batch) runs in a pool of 512 MB; the 1,000 sums equal one pass of Java over the same
  mapped views within a relative 1e-9, and the JVM allocates under 1 MB for the call (`FrameStreamingTest`).
- **As a person.** The host runs the same call as the caller (`FrameService.collect(lazyFrame, viewer)`), so the scheduling limits of the pool count the person and not the system user. Which rows
  and columns a person may see is decided before the file is handed over, never by the worker.

## 8. The in-process option (R2)

The Polars engine runs in a worker process (route R1: the host writes the sources as Arrow files, asks the pool, and maps the answer file). The alternative, R2, is a Rust library called inside the host's own process, which would
save the trip to the worker. Whether that is worth building was decided by measurement, not by argument: the framework's benchmark document (section "Frame engines") runs six plans (a grouped aggregate with a quantile, a filter with a computed column,
a join with a filter, a two-key sort, a rolling mean with a running sum, and an as-of join) over 100,000, 1,000,000 and 10,000,000 trades on the Java engine, on Polars through the pool, on Polars in one process (the collect alone) and on DuckDB, with
every answer checked equal to a relative 1e-9.

**The rule.** The hop share of a plan is the time through the pool minus the time of the in-process collect, divided by the time through the pool. R2 is recommended only if the median hop share over the six plans is at least 30% at 1,000,000 rows
**and** at least 15% at 10,000,000 rows; otherwise the recommendation is to stay on R1.

| Rows | Median hop share, the rule's measure | Rule needs | With the host's Arrow write of the sources taken out | With that and the write of the answer taken out |
|---:|---:|---:|---:|---:|
| 100,000 | 68.2% | not counted | 61.3% | 29.7% |
| 1,000,000 | 82.9% | at least 30% | 60.9% | 36.6% |
| 10,000,000 | 94.3% | at least 15% | 61.7% | 44.0% |

**Verdict.** The median hop share is 82.9% at 1,000,000 rows and 94.3% at 10,000,000 rows, above both thresholds, so by the rule R2 would be worth building. It is not built.

**How to read it.** The figure the rule counts is an upper bound on what R2 saves, because the pool's time also holds work that any engine pays when it is given a heap frame: the Arrow write of the sources (0.5 s to 1 s for a plan's sources at 10,000,000 rows), Polars' conversion and write of the answer, and
the decoding of an answer's text and integer columns into the heap. With both writes taken out the share is still 36.6% and 44.0% at the two sizes, above the thresholds, so the verdict does not depend on that choice. Two things the table does not say. A fresh process starts Polars' thread pool in its first collect, which makes the in-process figure a little higher than a warm library's, so the share is, if anything, understated. And no engine wins every plan: at 100,000 rows the Java engine
is faster than Polars through the pool for all six plans (8.5 to 62 ms against 110 to 170 ms); at 10,000,000 rows the in-process Polars collect is the fastest for five plans (39 to 526 ms) and DuckDB for the grouped aggregate (55 ms against 351 ms), and
DuckDB's rolling and running sums take 2.6 s against 75 ms for Polars. The full table, the memory figures and the command to run it again are in the benchmark document.

See also: [choosing the right function](CHOOSING.md) and [pitfalls and memory](PITFALLS.md).

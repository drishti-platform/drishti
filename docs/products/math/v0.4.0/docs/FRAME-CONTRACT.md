<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# The Frame contract, the plan format and the parity fixture

This page is the contract that every frame engine meets: the Java frame engine in `math-frame` (always present) and, later, the engine
that sends plans to Polars through the Python runtime. It fixes three things: what a frame is and how it behaves (section 1), the plan
that engines receive (section 2) and the fixture that holds every engine to the same results (section 3). The user guide is
[guide/FRAMES.md](guide/FRAMES.md); the generated list of types and methods is in [reference/](reference/README.md).

## 0. Where frames sit

| Job | The one way |
|---|---|
| SQL text over lake tables | DuckDB (the analytics engine, unchanged) |
| Programmatic frames that prepare data for the maths | `Frame` (this contract) |
| Reading and writing the lake | Drishti Lake; it hands Arrow batches to `Frame`; `Frame` never touches the lake |
| Maths on a column | the maths families (`Reduce`, `Moments`, `Regression`, ...) on the `Vec` view of the column |

A frame engine is a function from a plan and named input frames to a result frame. The engine is chosen once by the host. The Java engine
runs the core subset below; an operation outside the subset is refused before anything runs, in words ("needs the native frame engine").
Nothing is installed for the operator.

## 1. The contract

### 1.1 Frames, columns, types

A frame is an ordered list of named columns of equal length. Names are unique and non-empty. A column has one type and may hold nulls.

| Type | JSON name | Values | Notes |
|---|---|---|---|
| `FLOAT64` | `float64` | IEEE double | a `Vec` view, no copy; NaN is a value, not a null |
| `INT64` | `int64` | 64-bit integer | overflow is an error (`MathException`), never a wrap |
| `BOOL` | `bool` | true or false | |
| `STRING` | `string` | text | compared by code point order |

Date and time types, decimals, lists and structs are not in the contract (they wait for a decision with the Polars engine).

### 1.2 Nulls and NaN

- A null propagates through arithmetic and through a comparison (the result is null). `and` and `or` follow three-valued (Kleene) logic:
  `false and null` is false, `true or null` is true.
- `filter` keeps a row only where the predicate is true; null is false.
- Aggregates skip nulls. `count` counts the non-null values; `len` counts rows. The `sum` of nothing is 0; every other aggregate of nothing
  (mean, min, max, std, median, quantile, first, last) is null; `n_unique` of nothing is 0.
- NaN is an ordinary float value. Comparisons follow IEEE (every comparison with NaN is false, `ne` is true). Sorting uses the total
  order of the maths library (`-0.0` before `0.0`, NaN after every number). Grouping and joining treat `-0.0` and `0.0` as one key and all
  NaNs as one key.
- Group keys and sort keys may be null: a null key forms its own group and sorts last (first when `nulls_last` is false). A null join key
  never matches.

### 1.3 Expressions

An expression is a tree evaluated over the rows of a frame. A column reference gives the column; a literal gives one value that broadcasts.
A result of length 1 broadcasts against a result of length n where the two meet (an arithmetic operator, `select`, `with_columns`).

| Group | Operations | Result type |
|---|---|---|
| Arithmetic | `add`, `sub`, `mul`, `neg`, `abs` | int64 if every input is int64, else float64 |
| | `div` (true division), `sqrt`, `ln`, `exp` | float64 |
| Comparison | `eq`, `ne`, `lt`, `le`, `gt`, `ge` | bool; numbers compare with numbers, strings with strings, bools with bools |
| Logic | `and`, `or`, `not` | bool |
| Null | `is_null`, `is_not_null`, `fill_null(value)` | bool, bool, the common type |
| Type | `cast(type)` | the named type: int64 to float64 (exact within 2^53); float64 to int64 (truncates toward zero, refuses NaN, infinity and out of range); bool to int64 or float64 (1 or 0); int64, float64 or bool to string. Text to a number and anything to bool are refused (compare instead) |
| Naming | `alias(name)` | the input's type |
| Aggregate | `sum`, `mean`, `min`, `max`, `count`, `len`, `std(ddof)`, `var(ddof)`, `median`, `quantile(p, rule)`, `first`, `last`, `n_unique` | below |
| Window | `rolling_sum`, `rolling_mean`, `rolling_min`, `rolling_max`, `rolling_std(window)`, `cum_sum`, `shift(n)` | below |

Aggregate result types: `sum` keeps int64 or float64; `min`, `max`, `first`, `last` keep the input type; `count`, `len`, `n_unique` are
int64; `mean`, `std`, `var`, `median`, `quantile` are float64. Float aggregates are computed by the maths library (`Reduce.sum`,
`Moments`, `Quantiles`), so a frame aggregate and the same call on the column's `Vec` give the same bits. `quantile` takes the nine rules
of the quantile family (R1..R9); the default is R7.

Window expressions work down the rows in the order of the frame. `rolling_*` look back over the last `window` rows including the current one;
a row with fewer than `window` rows behind it is null (so is a window that holds a null). `cum_sum` is the running sum (a null input gives
a null at that row and the sum continues). `shift(n)` moves values down by n rows (negative n moves up) and fills with null.

An aggregate inside `group_by` runs per group; an aggregate in `select` or `with_columns` runs over the whole frame and broadcasts. A
column that is neither a group key nor inside an aggregate is an error in `group_by`. Window expressions are refused inside `group_by`.

### 1.4 Operations

| Operation | Meaning | Output order |
|---|---|---|
| `scan(name)` | a named input frame | the input's |
| `select(exprs)` | exactly these columns, named by the expression (a column keeps its name, otherwise `alias` is required) | the given order |
| `filter(predicate)` | rows where the predicate is true | input order |
| `with_columns(exprs)` | add or replace columns | existing columns keep their place, new ones go last |
| `group_by(keys).agg(exprs)` | one row per distinct key | **groups in order of first appearance**; keys first, then aggregates |
| `join(other, how, on)` | `inner` or `left` on equal key columns (same names on both sides) | **left row order; the matches of one left row in right row order** |
| `join_asof(other, on, by, tolerance)` | each left row takes the last right row whose `on` value is at or below its own (backward), among rows with equal `by` keys, within `tolerance` if given; both sides must be sorted ascending by `on` (checked) | left row order |
| `sort(by)` | stable sort by keys, each ascending or descending, nulls last or first | |
| `limit(n)` | the first n rows | |
| `concat(inputs)` | rows of the inputs one after the other; names and types must match | |
| `unpivot(index, on, variable, value)` | wide to long: for each input row and each column in `on`, one row (`index` columns, then `variable` holds the column name, `value` its value); the `on` columns must share a type | row by row, columns in the given order |
| `pivot(index, on, values, agg)` | long to wide: one row per distinct `index` combination, one column per distinct `on` value (named by its text), cells from `agg` (`sum`, `mean`, `min`, `max`, `first`, `last`, `count`) of `values` | rows and columns in order of first appearance; a missing cell is null (`count` and `sum` give null too) |

A join output holds the left columns, then the right columns that are not keys; a right column whose name already exists gets the suffix
`_right`. `join_asof` is the same with the as-of rule in place of equality on `on`.

### 1.5 Laziness, explain, errors

Every operation builds a plan; nothing runs until `collect`. `explain` returns the plan as an indented tree after the optimiser has run.
The optimiser changes cost, never results: adjacent filters merge into one `and`, and a filter moves below a sort. Errors are `MathException`
with a message in words, raised either when the plan is built (unknown column, wrong type, an expression that cannot work there) or when
it runs (integer overflow, a sort-order check). Both engines raise at the same stage for the same reason; the fixture checks the message
for the key phrase only. After a `pivot` the columns depend on the data, so `schema()` is unknown and the steps above it are checked when the plan runs.

### 1.6 Health and capability

`FrameEngine.health()` follows the library's `MathHealth`: UP when the engine serves its whole subset, DEGRADED with the reason when a
preferred engine is absent and the Java engine serves, DOWN when no engine can run. `FrameEngine.unsupported(plan)` lists, in words,
what the engine cannot run (empty for the Java engine on every plan this contract defines).

## 2. The plan format (version 1)

A plan is a tree. Every node has the same shape, so every engine reads and writes it the same way; the canonical text is JSON.

```
Plan  = {"v": 1, "root": Node}
Node  = {"op": string, "inputs": [Node...], "exprs": [Expr...], "attrs": {name: value...}}
Expr  = {"op": string, "args": [Expr...], "attrs": {name: value...}}
```

Values in `attrs` are JSON strings, integers, numbers, booleans or arrays of strings. Keys are written in alphabetical order, with no
white space, so equal plans have equal text (the fixture and the plan cache rely on it). A reader refuses an unknown `v`, an unknown
`op`, a wrong number of inputs, args or a missing attribute, in words.

### 2.1 Node operations

| `op` | inputs | exprs | attrs |
|---|---|---|---|
| `scan` | 0 | | `source` (string) |
| `select` | 1 | the columns | |
| `filter` | 1 | one predicate | |
| `with_columns` | 1 | the columns | |
| `group_by` | 1 | the aggregates | `keys` (strings) |
| `join` | 2 | | `how` (`inner`, `left`), `on` (strings) |
| `join_asof` | 2 | | `on` (string), `by` (strings), `tolerance` (number, optional) |
| `sort` | 1 | | `by` (strings), `descending` (strings, the subset of `by` sorted downward), `nulls_last` (bool) |
| `limit` | 1 | | `n` (integer) |
| `concat` | 1 or more | | |
| `unpivot` | 1 | | `index`, `on` (strings), `variable`, `value` (strings) |
| `pivot` | 1 | | `index` (strings), `on` (string), `values` (string), `agg` (string) |

### 2.2 Expression operations

| `op` | args | attrs |
|---|---|---|
| `col` | 0 | `name` |
| `lit` | 0 | `type`, `value` (a float64 that is not finite is written as the string `NaN`, `Infinity` or `-Infinity`) |
| `add` `sub` `mul` `div` `eq` `ne` `lt` `le` `gt` `ge` `and` `or` | 2 | |
| `neg` `abs` `sqrt` `ln` `exp` `not` `is_null` `is_not_null` | 1 | |
| `fill_null` | 2 (the input, the fill) | |
| `cast` | 1 | `type` |
| `alias` | 1 | `name` |
| `sum` `mean` `min` `max` `count` `median` `first` `last` `n_unique` | 1 | |
| `len` | 0 | |
| `std` `var` | 1 | `ddof` (integer) |
| `quantile` | 1 | `p` (number), `rule` (`R1`..`R9`) |
| `rolling_sum` `rolling_mean` `rolling_min` `rolling_max` `rolling_std` | 1 | `window` (integer, at least 1) |
| `cum_sum` | 1 | |
| `shift` | 1 | `n` (integer) |

### 2.3 What a translator must do

A translator (the Polars one in F2) maps each node and expression to the engine's call and is the only code that touches the engine's API.
Where an engine's default differs from this contract, the translator sets the engine's option so that the result is the contract's:
order of groups (`maintain_order`), order of join output, nulls last in a sort, the `ddof` of `std`, the quantile interpolation, the type of a
division. Where an engine cannot do it, `unsupported` says so.

## 3. The parity fixture

One fixture, run against every engine. It is the way to prove "same results"; no engine passes by being reviewed.

### 3.1 Files

`math-frame/src/test/resources/parity/*.jsonl`, one case per line, UTF-8, each line a JSON object:

```
{"name": string, "sources": {name: Frame...}, "plan": Plan, "expect": Frame, "tol": number}
{"name": string, "sources": {name: Frame...}, "plan": Plan, "error": string}
Frame = {"columns": [{"name": string, "type": "float64"|"int64"|"bool"|"string", "values": [...]}...]}
```

A value is a JSON number, string, boolean or `null`; a non-finite float64 is the string `NaN`, `Infinity` or `-Infinity`. `error` is a phrase
that the engine's message must contain. `tol` is optional (default `1e-12`).

### 3.2 The comparison

A result equals the expectation when: the column names and types are equal and in the same order; the row counts are equal; every null
sits in the same place; int64, bool and string values are equal; float64 values are equal when `|a - b| <= tol * max(1, |a|, |b|)`, and a NaN
meets a NaN, an infinity the same infinity. Row and column order are part of the contract (section 1.4), so the comparison does not sort.

### 3.3 What the fixture holds

At least one case for every node operation and every expression operation, the null rules of 1.2 (each rule once), the edge cases (empty
input, one row, all null, duplicate keys on both sides of a join, a group with all nulls, NaN and `-0.0` as keys), and one error case per
refusal in sections 1 and 2. Expected values are worked by hand and stated in the case's `name`; they are not produced by running an engine.
Each case is a small frame (at most 12 rows), so the whole fixture runs in well under a second.

### 3.4 The harness

`FrameParity.run(engine, fixture)` runs every case through `engine.execute(plan, sources)` and returns a report of the cases that differ,
each with the reason in words. The Java engine runs it in the build. The Polars engine (F2) runs the same files, so the Java engine
and Polars are held to one set of results, on the installed version of Polars. A case that an engine reports as `unsupported` is listed as
skipped, never as passed.

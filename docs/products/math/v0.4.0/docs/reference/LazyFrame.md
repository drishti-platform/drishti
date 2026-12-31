<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# LazyFrame

A lazy frame: a plan and the frames of its sources. Every method adds one operation, checks it against the columns and types (unknown column, wrong type) and returns a new lazy frame; nothing runs until `collect()`.

## `static LazyFrame scan(String name, Frame frame)`

A plan that reads the frame under the source name.

## `LazyFrame select(Expr... exprs)`

Keeps exactly these columns, each named by its expression (use alias for a computed one).

## `LazyFrame filter(Expr predicate)`

Keeps the rows where the predicate is true (null counts as false).

## `LazyFrame withColumns(Expr... exprs)`

Adds columns, or replaces columns of the same name.

## `Grouped groupBy(String... keys)`

Groups by the key columns; call `Grouped#agg` for the aggregates.

## `LazyFrame agg(Expr... aggregates)`

One row per distinct key, in order of first appearance: the keys, then the aggregates.

## `LazyFrame join(LazyFrame other, JoinKind how, String... on)`

Joins on equal key columns of the same names; the output order is the left rows' order.

## `LazyFrame joinAsof(LazyFrame other, String on, String... by)`

Each left row takes the last right row at or before its `on` value, among rows with equal `by` keys; both sides sorted by `on`.

## `LazyFrame joinAsofWithin(LazyFrame other, double tolerance, String on, String... by)`

As `joinAsof` but a match further back than `tolerance` (in the units of `on`) counts as none.

## `LazyFrame sort(SortKey... keys)`

A stable sort by the keys, nulls last.

## `LazyFrame sort(boolean nullsLast, SortKey... keys)`

A stable sort by the keys; nulls last or first.

## `LazyFrame limit(int n)`

The first n rows.

## `LazyFrame concat(LazyFrame... others)`

This frame's rows followed by the others' rows; names, types and order of columns must match.

## `LazyFrame unpivot(List<String> index, List<String> on, String variable, String value)`

Wide to long: for each row and each column of `on`, one row of the index columns, the column's name and its value.

## `LazyFrame pivot(List<String> index, String on, String values, Aggregation agg)`

Long to wide: one row per distinct index, one column per distinct value of `on`, cells from the aggregate of `values`.

## `Map<String, DataType> schema()`

The column names and types the result will have, or null after a pivot (its columns depend on the data).

## `Plan plan()`

The plan as built (without optimisation).

## `Map<String, Frame> sources()`

The frames of the sources, by name.

## `String explain()`

The optimised plan as an indented tree.

## `Frame collect()`

Runs the plan on the Java engine.

## `Frame collect(FrameEngine engine)`

Runs the plan on the engine.

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Frame

An ordered list of named columns of equal length, immutable.

## `static Frame of(Column... columns)`

A frame of the columns, which must have one length and distinct names.

## `static Frame of(List<Column> columns)`

A frame of the columns, which must have one length and distinct names.

## `int rows()`

The number of rows.

## `int width()`

The number of columns.

## `List<String> names()`

The column names in order.

## `List<Column> columns()`

The columns in order.

## `boolean has(String name)`

True when the frame has a column of that name.

## `Column column(String name)`

The column of that name; an unknown name is refused with the names that exist.

## `Frame take(int[] idx)`

The rows at the given positions, every column; a position of -1 gives nulls.

## `LazyFrame lazy(String name)`

Starts a lazy plan that reads this frame under the source name `name`.

## `boolean sameAs(Frame o)`

True when both frames have the same columns in the same order with `Column#sameAs` data.

## `String show(int maxRows)`

A text table of the first rows (floats to four decimals), for tutorials and error messages.

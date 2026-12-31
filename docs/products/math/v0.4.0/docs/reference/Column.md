<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Column

One named, typed column, immutable. A float64 column is a `Vec` view (heap, direct or mapped), so the maths families read it without a copy; the other types are arrays. A null is a position marked invalid; the stored value there is a filler (0, false, empty text) that no operation reads.

## `static Column doubles(String name, double... values)`

A float64 column over a copy of the values.

## `static Column doubles(String name, Vec view)`

A float64 column that is the given view itself: no copy, so a mapped or Arrow-backed vector stays where it is.

## `static Column longs(String name, long... values)`

An int64 column.

## `static Column bools(String name, boolean... values)`

A bool column.

## `static Column strings(String name, String... values)`

A string column; a Java null is a null.

## `static Column of(String name, Object... values)`

A column from boxed values: Double, Float, Integer, Long, Boolean, String, or null. The type is the type of the values (integers and doubles together make float64); a column of only nulls is float64; a mix of text with numbers or booleans is refused.

## `Column withValidity(boolean[] keep)`

This column with nulls at the positions where `keep` is false.

## `String name()`

The column name.

## `DataType type()`

The type.

## `int length()`

The number of rows.

## `boolean isNull(int i)`

True where the value is null.

## `int nullCount()`

The number of nulls.

## `double getDouble(int i)`

A float64 value (undefined at a null: check `isNull` first).

## `long getLong(int i)`

An int64 value; the column must be int64.

## `boolean getBool(int i)`

A bool value; the column must be bool.

## `String getString(int i)`

A string value; the column must be string.

## `Object get(int i)`

The value as an object (Double, Long, Boolean, String) or null.

## `Vec vec()`

The float64 values as a view without a copy; refuses an int64 or other column and a column that holds nulls.

## `Vec vecNaN()`

The numeric values as a new float64 vector, nulls as NaN.

## `Column rename(String newName)`

The same data under another name.

## `Column take(int[] idx)`

The rows at the given positions, in that order; a position of -1 gives a null.

## `boolean sameAs(Column o)`

True when the two columns have the same name, type, nulls and values (float64 by bits, so NaN equals NaN and -0.0 differs from 0.0).

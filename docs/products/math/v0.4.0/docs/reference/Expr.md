<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Expr

An expression: a tree of an operation, argument expressions and attributes, evaluated over the rows of a frame. The operations and their meaning are in `docs/FRAME-CONTRACT.md`; the same tree is the plan format's expression, so it writes and reads as JSON.

## `static Expr col(String name)`

The column of that name.

## `static Expr lit(double v)`

A float64 literal.

## `static Expr lit(long v)`

An int64 literal.

## `static Expr lit(boolean v)`

A bool literal.

## `static Expr lit(String v)`

A string literal.

## `static Expr len()`

The number of rows (of the group, inside a group-by).

## `Expr add(Expr o)`

This plus the other.

## `Expr add(double o)`

This plus a number.

## `Expr sub(Expr o)`

This minus the other.

## `Expr sub(double o)`

This minus a number.

## `Expr mul(Expr o)`

This times the other.

## `Expr mul(double o)`

This times a number.

## `Expr div(Expr o)`

True division: always float64.

## `Expr div(double o)`

True division by a number.

## `Expr neg()`

The negative.

## `Expr abs()`

The absolute value.

## `Expr sqrt()`

The square root (float64; NaN below zero).

## `Expr ln()`

The natural logarithm (float64).

## `Expr exp()`

The exponential (float64).

## `Expr eq(Expr o)`

True where equal; null where either is null.

## `Expr eq(double o)`

True where equal to a number.

## `Expr ne(Expr o)`

True where not equal.

## `Expr lt(Expr o)`

True where less than.

## `Expr lt(double o)`

True where less than a number.

## `Expr le(Expr o)`

True where less than or equal.

## `Expr le(double o)`

True where less than or equal to a number.

## `Expr gt(Expr o)`

True where greater than.

## `Expr gt(double o)`

True where greater than a number.

## `Expr ge(Expr o)`

True where greater than or equal.

## `Expr ge(double o)`

True where greater than or equal to a number.

## `Expr and(Expr o)`

Three-valued conjunction.

## `Expr or(Expr o)`

Three-valued disjunction.

## `Expr not()`

Negation of a bool.

## `Expr isNull()`

True where null.

## `Expr isNotNull()`

True where not null.

## `Expr fillNull(Expr other)`

This, with the other where this is null.

## `Expr cast(DataType type)`

This converted to the type (int64 to float64 exact within 2^53; float64 to int64 truncates toward zero and refuses NaN and out of range).

## `Expr alias(String name)`

This under the name.

## `Expr sum()`

The sum of the non-null values (0 for none); int64 stays int64 and overflow is refused.

## `Expr mean()`

The mean of the non-null values.

## `Expr min()`

The smallest non-null value.

## `Expr max()`

The largest non-null value.

## `Expr count()`

The number of non-null values.

## `Expr median()`

The median (quantile 0.5 under R7).

## `Expr first()`

The first value (null if the first is null).

## `Expr last()`

The last value.

## `Expr nUnique()`

The number of distinct non-null values.

## `Expr std(int ddof)`

The standard deviation with divisor n - ddof.

## `Expr var(int ddof)`

The variance with divisor n - ddof.

## `Expr quantile(double p, QuantileRule rule)`

The quantile of p (0..1) under the rule.

## `Expr rollingSum(int window)`

The sum of the last `window` rows, null until a full window.

## `Expr rollingMean(int window)`

The mean of the last `window` rows, null until a full window.

## `Expr rollingMin(int window)`

The minimum of the last `window` rows.

## `Expr rollingMax(int window)`

The maximum of the last `window` rows.

## `Expr rollingStd(int window)`

The sample standard deviation (ddof 1) of the last `window` rows.

## `Expr cumSum()`

The running sum.

## `Expr shift(int n)`

The values moved down by n rows (up if negative), null where nothing moves in.

## `String outputName()`

The name this expression gives its column: an alias, a column name, or the name of its first argument; otherwise it needs an alias.

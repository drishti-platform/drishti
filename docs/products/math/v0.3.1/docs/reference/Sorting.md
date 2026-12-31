<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Sorting

## `double[] sorted(Vec x)`

The elements in ascending order, as a new array.

- since: 0.1.0
- complexity: O(n log n) time, O(n) memory
- accuracy: exact

## `int[] argsort(Vec x)`

The positions that sort the elements ascending (stable: equal elements keep their order).

- since: 0.1.0
- complexity: O(n log n) time, O(n) memory
- accuracy: exact

## `double select(Vec x, int k)`

The element that would be at position `k` (0-based) if the elements were sorted ascending.

- since: 0.1.0
- complexity: O(n) expected time, O(n log n) worst case (introselect), O(n) memory
- accuracy: exact

## `int[] topK(Vec x, int k, boolean largest)`

The positions of the `k` largest (or smallest) elements, best first; on equal elements the lower index comes first. NaN is the greatest value, so it leads the largest. Fewer than `k` positions are returned when the view is shorter.

- since: 0.1.0
- complexity: O(n log k) time, O(n + k) memory
- accuracy: exact

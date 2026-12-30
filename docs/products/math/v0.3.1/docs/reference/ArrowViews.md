<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# ArrowViews

## `Vec vec(Float8Vector column)`

A read-only view of the values of a float64 column; the column must have no nulls.

- since: 0.1.0
- complexity: O(1) time, no copy
- accuracy: exact (the same bits)

## `Span span(Lease lease, List<Float8Vector> columns)`

One span over the columns of several record batches (chunk i is column i); every access checks `lease`.

- since: 0.1.0
- complexity: O(chunks) time, no copy of values
- accuracy: exact (the same bits)

## `double[] nullsAsNaN(Float8Vector column)`

A copy of a float64 column as a heap array, with NaN for every null.

- since: 0.1.0
- complexity: O(n) time, 8n bytes of heap
- accuracy: exact

## `Float8Vector toArrow(Vec values, String name, BufferAllocator allocator)`

Copies a view into a new Arrow column (named `name`) allocated from `allocator`; the caller closes the column.

- since: 0.1.0
- complexity: O(n) time, 8n bytes off-heap
- accuracy: exact

## `Span span(MappedArrowFile file, String column, Lease lease)`

One span over a float64 column of a mapped Arrow file: one chunk per record batch, read in place from the map, every access checking `lease`. The column must be float64 and have no nulls (`nullsAsNaN(MappedArrowFile, String, int)` is the copy).

- since: 0.1.0
- complexity: O(batches) time, no copy of values
- accuracy: exact (the same bits)

## `Mat mat(MappedArrowFile file, String column, int batch)`

A row-major matrix over a fixed-size-list float64 column of one record batch of a mapped file: `rows x width`, no copy.

- since: 0.1.0
- complexity: O(1) time, no copy
- accuracy: exact (the same bits)

## `double[] nullsAsNaN(MappedArrowFile file, String column, int batch)`

A copy of a float64 column of one batch of a mapped file as a heap array, NaN for every null (the one copy).

- since: 0.1.0
- complexity: O(n) time, 8n bytes of heap
- accuracy: exact

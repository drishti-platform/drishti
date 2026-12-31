<!--
  Drishti Elements

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY.

  This file is the proprietary property of Ashutosh Sinha.
  Copying, use, modification or distribution of this file, via any medium,
  is not permitted except with the express prior written permission of the
  copyright holder.

  See the LICENSE file in the root of this repository.
-->

# drishti-grid-columnar

The columnar row model: rows held by column (typed arrays, dictionary-encoded words), filtered and sorted by the data kernels, drawn as row views

Bundle `elements/drishti-grid-columnar/drishti_grid_columnar.js`, global `Drishti.elements.grid_columnar`, declarations `elements/drishti-grid-columnar/drishti-grid-columnar.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 21,181 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-grid-model`](drishti-grid-model.md), [`drishti-data-core`](drishti-data-core.md) |
| Provides | `grid.rowModel`: `columnar` |

## drishti_columnar-rows.js

### class `ColumnarRowModel`

The columnar row model.  Filter, sort, group and aggregate are the query kernels of drishti-data-core (runQuery), run in the data worker for a large table and on the page's thread for a small one or when there is no worker: the same function, so the same answers either way. A request in the worker is answered later, and a newer request supersedes it (an answer of a superseded request is never drawn); until it lands the rows shown are the last answer's. `idle()` is a promise that settles when no request is waiting, and `ensureRange` waits for it. A worker that fails is given up and the page's thread answers. The option `worker` is false (never), true (whenever the page has a Worker) or a DataWorker (shared with others); by default a table of workerRows (100,000) or more uses one.

#### `new ColumnarRowModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{columns: Object, table: ColumnTable, frame: Object, rows: Object[], getRowId: function(Object, number): string, idField: string, openLevels: number, clientAggregation: boolean}` | the data as a ColumnTable, as a frame of drishti-data (typed arrays kept, words encoded), or as row objects (copied by column, then dropped); idField names the column that identifies a row |

#### `ColumnarRowModel.init(o)`

Sets the table before the first refresh; ids come from idField or getRowId, else the row's number.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | the options as given |

Returns `void`.

#### `ColumnarRowModel.reindexIds()`

Forgets the ids found so far (they are found again when one is asked).

Returns `void`.

#### `ColumnarRowModel.rowOf(i)`

The row's view (a small object over the columns, made now, not kept).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `Object`.

#### `ColumnarRowModel.value(row, col)`

A row's value in a column: from its vector (the row is its number here); a value getter reads the row's view.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `(number\|Object)` | the row's number (or a view) |
| `col` | `Object` |  |

Returns `*`.

#### `ColumnarRowModel.matching()`

The rows that pass the filters: a bitmap per filtered column, anded; the quick filter, which reads every shown column, on what is left.

Returns `Uint32Array`.

#### `ColumnarRowModel.sortKeys(idx, col)`

One typed key per row: a number column's values, a text column's words ranked once; anything else the client model's way.

| Parameter | Type | Meaning |
|---|---|---|
| `idx` | `Uint32Array` | the rows to order |
| `col` | `Object` |  |

Returns `Float64Array`.

#### `ColumnarRowModel.querySpec()`

The query as a plain specification for the kernels, or null when a column it needs is not read straight from a vector of numbers, words or booleans (a value getter, a column's own comparator, a restricted column, a mixed column): then the client model's own way answers.

Returns `?Object`.

#### `ColumnarRowModel.dataWorker()`

The data worker this model queries through, when the table is large enough (or the option says so) and the page has one; null otherwise.

Returns `?DataWorker`.

#### `ColumnarRowModel.refresh(reason)`

Filters, sorts, groups and flattens again: in the worker (answered later) or on the page.

| Parameter | Type | Meaning |
|---|---|---|
| `[reason]` | `string` |  |

Returns `void`.

#### `ColumnarRowModel.pivotAsync(view, o)`

E11: the pivot of the rows that pass the filters, in the data worker for a large table (else on the page's thread); null when the view reads a field the kernels cannot (the grid then computes it from row views).

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | a PivotView |
| `o` | `{state: Object, nonAdditive: string[]}` | the open state and the fields that are not additive |

Returns `(Object\|Promise&lt;Object&gt;\|null)`: the answer when the page's thread made it, a promise for the worker's, null when not eligible.

#### `ColumnarRowModel.idle()`

A promise that settles when no request is waiting for its answer (the rows shown are then the newest request's).

Returns `Promise&lt;void&gt;`.

#### `ColumnarRowModel.ensureRange()`

The rows of a range are in when no request is waiting: the contract's ensureRange.

Returns `Promise&lt;void&gt;`.

#### `ColumnarRowModel.grow(table)`

The table grew at its end (rows are only added, the rows already here keep their numbers): the rows shown stay valid while the answer for the longer table is found, so a grid that is scrolled, sorted or filtered while an Arrow stream loads does not jump.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `ColumnTable` | the longer table |

Returns `void`.

#### `ColumnarRowModel.stream(source, o)`

Fills the model from an Arrow IPC stream as it arrives: the first batch makes the first rows, the row count grows with the rest (see TableStream). Emits `loading` {rows, batches, final} with every table and returns the final table. Scrolling, sorting and filtering work meanwhile.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `(Response\|ReadableStream\|ArrayBuffer\|Uint8Array)` |  |
| `o` | `{Arrow: Object, first: number, grow: number}` | Arrow JS and the TableStream's options |

Returns `Promise&lt;ColumnTable&gt;`.

#### `ColumnarRowModel.applyTransaction(t)`

Adds, updates (by id) and removes (by id) rows, with the client model's result. The columns are made again from the rows as they are after the change (a cost of the row count, once per transaction: a feed of many small changes belongs to the window model or to a grid with `rowModel: 'client'`); the sort, the filter and the groups then apply to the new table as they did to the old one.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `{add: Object[], update: Object[], remove: Array&lt;(Object\|string)&gt;}` |  |

Returns `{added: number, updated: number, removed: number, changes: Array&lt;{id: string, cells: Object}&gt;, staleGroups: string[][]}`.

#### `ColumnarRowModel.destroy()`

Ends the worker this model started (a shared one is left to its owner) and forgets the table in it.

Returns `void`.

#### `ColumnarRowModel.bytes()`

The bytes the columns hold.

Returns `number`.

#### `ColumnarRowModel.rowsForServer()`

The rows that pass the filters as plain objects of their own fields (a row of this model is a view over the columns: its fields are on its prototype, so a host's `Object.assign({}, row)` or spread would get nothing).

Returns `Object[]`.

#### `ColumnarRowModel.setRows(rows)`

Replaces every row. Row objects (what a page, a feed and the AG adapter hand over) are copied by column into a new table; the row numbers of the model's own steps (a Uint32Array into the table held) are taken as they are.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]\|Uint32Array` |  |

Returns `void`.

#### `ColumnarRowModel.setTable(table)`

Replaces the data.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `ColumnTable` |  |

Returns `void`.

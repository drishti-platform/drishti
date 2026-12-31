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

# drishti-data-core

Data: one data-source contract (in memory, REST pages, server-side rows, Arrow, live: any feed, a drishti-events subscription among them), the Arrow client with rows as views over the columns, the compute kernels and the data worker

Bundle `elements/drishti-data-core/drishti_data_core.js`, global `Drishti.elements.data_core`, declarations `elements/drishti-data-core/drishti-data-core.d.ts`; layer 2, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 62,574 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md) |

## drishti_arrow.js

### `ARROW_MEDIA`

The media type of an Arrow IPC stream.

### `ARROW_VENDOR`

The vendored Arrow JS, relative to the static root.

### `arrowLib(given)`

Arrow JS: the one given, the page's, or the vendored one loaded now.

| Parameter | Type | Meaning |
|---|---|---|
| `[given]` | `Object` |  |

Returns `Promise&lt;Object&gt;`.

### `readColumn(vec, field, A)`

One Arrow vector as a column: data (the Arrow buffer where it can be: a Float64Array with no nulls), get(i) (the JSON value), and its type for a grid (number, text, date, boolean). A fixed-size list of floats: each row a Float32Array or Float64Array view of its numbers (vector: the column's list vector).

| Parameter | Type | Meaning |
|---|---|---|
| `vec` | `Object` | an Arrow Vector |
| `field` | `Object` | its Field |
| `A` | `Object` | Arrow JS |

Returns `{data: (Array\|Float64Array), get: function(number): *, type: string, copied: boolean}`.

### class `DataFrame`

A table, column by column, from Arrow or from JSON: the same API either way.

#### `new DataFrame(p)`

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{format: string, names: string[], length: number, columns: Object&lt;string, {data: *, get: function(number): *, type: string}&gt;, meta: Object, bytes: number}` |  |

#### `DataFrame.column(name)`

A column's data (a typed array for numbers where it can be).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `*`.

#### `DataFrame.value(name, i)`

One cell, as JSON would have it.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `i` | `number` |  |

Returns `*`.

#### `DataFrame.fields()`

The columns' types for a grid.

Returns `Array&lt;{name: string, type: string}&gt;`.

#### `DataFrame.rows()`

The rows as views: each holds its row number and reads the columns when a property is asked (row.MTM); toObject() makes a plain copy.

Returns `Object[]`.

#### `DataFrame.objects()`

The rows as plain objects (a copy).

Returns `Object[]`.

#### `DataFrame.toGrid(o)`

What a drishti-grid needs: column definitions from the types and the row views.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{id: string, formats: Object&lt;string, string&gt;, headers: Object&lt;string, string&gt;}` | id: the column that identifies a row |

Returns `{columns: Object[], rows: Object[], getRowId: ?function(Object): string}`.

### `fromArrow(buf, A)`

A frame from Arrow IPC bytes (the metadata drishti.answer, when the server wrote one, is its meta).

| Parameter | Type | Meaning |
|---|---|---|
| `buf` | `(ArrayBuffer\|Uint8Array)` |  |
| `A` | `Object` | Arrow JS |

Returns `DataFrame`.

### `fromArrowTable(tb, A, bytes)`

A frame from an Arrow Table.

| Parameter | Type | Meaning |
|---|---|---|
| `tb` | `Object` |  |
| `A` | `Object` |  |
| `[bytes]` | `number` |  |

Returns `DataFrame`.

### `fromJson(json, bytes)`

A frame from JSON rows: records ([{a: 1}]) or a {columns, rows} answer.

| Parameter | Type | Meaning |
|---|---|---|
| `json` | `(Object[]\|{columns: Array, rows: Array})` |  |
| `[bytes]` | `number` |  |

Returns `DataFrame`.

### `readResponse(r, o)`

Reads a fetch Response as a frame: Arrow when it is Arrow (batch by batch to onBatch when asked), JSON otherwise; a problem (status 400 and up) rejects with the server's words (.status, .code, .detail).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `Response` |  |
| `[o]` | `{Arrow: Object, onBatch: function(number, number): void}` | onBatch(rowsSoFar, batches) |

Returns `Promise&lt;DataFrame&gt;`.

### `fetchFrame(url, o)`

Fetches a table: Arrow over HTTP where the server can, JSON where it cannot.

| Parameter | Type | Meaning |
|---|---|---|
| `url` | `string` |  |
| `[o]` | `{method: string, body: Object, headers: Object, fetch: Function, Arrow: Object, signal: AbortSignal, onBatch: function(number, number): void}` |  |

Returns `Promise&lt;DataFrame&gt;`.

### class `ArrowClient`

A server's data, read the best way it offers: Flight over HTTP (a ticket POSTed to its do-get address) when its capabilities say so, Arrow over HTTP otherwise.

#### `new ArrowClient(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{capabilitiesUrl: string, flight: (boolean\|{doGet: string}), fetch: Function, Arrow: Object, headers: Object}` | capabilitiesUrl: where the server says what it offers ({flightHttp: {doGet: url}}), default the configured endpoint `capabilities` (with none, Arrow over HTTP only); flight: false never asks, an object names it |

#### `ArrowClient.capabilities()`

What the server offers: {flightHttp: ?{doGet: string}} (asked once; a server that does not answer offers Arrow over HTTP only).

Returns `Promise&lt;{flightHttp: ?{doGet: string}}&gt;`.

#### `ArrowClient.read(req)`

Reads a request: {ticket} through Flight over HTTP when offered, else {url} (and body) as Arrow over HTTP.

| Parameter | Type | Meaning |
|---|---|---|
| `req` | `{ticket: Object, url: string, method: string, body: Object, onBatch: function(number, number): void, signal: AbortSignal}` |  |

Returns `Promise&lt;DataFrame & {via: string}&gt;`.

## drishti_data-compute.js

### `binCounts(values, o)`

Counts numbers into equal-width bins over their range (or the extent given); NaN and values outside the extent are left out.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `(Float64Array\|number[])` |  |
| `[o]` | `{bins: number, extent: number[]}` | bins default 20 |

Returns `{x0: number, width: number, counts: Uint32Array, n: number}`.

## drishti_data-worker-client.js

### `DATA_WORKER`

The worker's file, relative to the static root.

### `frameFromWorker(p)`

A DataFrame from what the worker decoded.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{names: string[], length: number, columns: Array&lt;{name: string, type: string, data: *}&gt;, meta: Object, bytes: number}` |  |

Returns `DataFrame`.

### class `DataWorker`

Decoding and binning off the page's thread.

#### `new DataWorker(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{url: string, Worker: function, arrow: Object, worker: boolean}` | url: the worker's address (default: the static one); worker: false forces the page's thread (a test, a page whose policy forbids workers) |

#### `DataWorker.usesWorker()`

Whether a worker is doing the work.

Returns `boolean`.

#### `DataWorker.decode(buffer)`

Arrow IPC bytes as a DataFrame (the bytes are transferred to the worker: do not use them after).

| Parameter | Type | Meaning |
|---|---|---|
| `buffer` | `ArrayBuffer` |  |

Returns `Promise&lt;DataFrame&gt;`.

#### `DataWorker.bin(values, options)`

Counts numbers into equal-width bins (a Float64Array is transferred to the worker: do not use it after).

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Float64Array` |  |
| `[options]` | `{bins: number, extent: number[]}` |  |

Returns `Promise&lt;{x0: number, width: number, counts: Uint32Array, n: number}&gt;`.

#### `DataWorker.putTable(key, table)`

Hands a table to the worker, one column per message (a column is copied, or shared when its array sits on a SharedArrayBuffer), so no single message holds the page's thread for long. Only columns of numbers, words and booleans are sent (the query kernels read no others). A table put again under the same key replaces the first.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |
| `table` | `import('./drishti_vectors.js').ColumnTable` |  |

Returns `Promise&lt;void&gt;`: resolved when every column has been posted.

#### `DataWorker.dropTable(key)`

Lets the worker forget a table.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |

Returns `void`.

#### `DataWorker.query(key, spec)`

Filters, sorts and groups a table put with putTable by a specification (drishti_query.js), in the worker, or on the page's thread when there is none. The answer is { view, groups }, or { cancelled: true } when a newer query of the table or cancelQuery superseded this one before it ran.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |
| `spec` | `Object` |  |

Returns `Promise&lt;Object&gt;`: the promise carries requestId, for cancelQuery.

#### `DataWorker.run(op, key, payload)`

Runs an operation a library added to the worker (registerOp) over a table put with putTable: in the worker, or on the page's thread when there is none (the operation must be registered on the page too: its library's module does that).

| Parameter | Type | Meaning |
|---|---|---|
| `op` | `string` | the operation's name |
| `key` | `string` | the table |
| `[payload]` | `Object` | plain data the operation reads |

Returns `Promise&lt;*&gt;`.

#### `DataWorker.cancelQuery(p)`

Asks the worker to skip a query that has not begun (one that is running cannot be stopped; its answer is dropped by whoever asked).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Promise` | what query returned |

Returns `void`.

#### `DataWorker.destroy()`

Ends the worker.

Returns `void`.

## drishti_sources.js

### `rowRequest(r)`

A request with every default filled in.

| Parameter | Type | Meaning |
|---|---|---|
| `[r]` | `Object` |  |

Returns `RowRequest`.

### `memorySource(rows, o)`

Rows in the page as a source: filtered, sorted, grouped (a level's members with their counts and sums) and windowed here.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `[o]` | `{delay: number, columns: Array&lt;{id: string, field: string, comparator: Function}&gt;}` | delay: ms before answering (a fixture that behaves like a server); columns: what the quick filter searches (default every property of the first row) |

Returns `DataSource & {calls: RowRequest[], setRows: function(Object[]): void}`.

### `restSource(url, o)`

A REST service as a source, a page at a time.

| Parameter | Type | Meaning |
|---|---|---|
| `url` | `string` |  |
| `[o]` | `{method: ('POST'\|'GET'), fetch: Function, headers: Object, map: function(Object, RowRequest): {rows: Object[], rowCount: number}}` | POST (default): the request as JSON; GET: offset, limit, sort (colId:asc,colId:desc) and filter (JSON) as query parameters; map: the answer to {rows, rowCount} (default: {rows, rowCount} or {items, total}) |

Returns `DataSource`.

### `serverSideSource(url, o)`

Drishti's server-side rows as a source: the grid's request POSTed as it is, {rows, rowCount} back (groups and pivots on the server).

| Parameter | Type | Meaning |
|---|---|---|
| `url` | `string` |  |
| `[o]` | `{fetch: Function, headers: Object, source: string, date: string, asOf: string, arrow: boolean, Arrow: Object}` |  |

Returns `DataSource`.

### `arrowSource(src, o)`

An Arrow table as a source: fetched once (or given as a DataFrame) and served from memory as row views; with paged, each window is its own request (offset and limit parameters) answered as Arrow.

| Parameter | Type | Meaning |
|---|---|---|
| `src` | `(string\|Object)` | a url or a DataFrame |
| `[o]` | `{paged: boolean, fetch: Function, Arrow: Object, rowCount: function(Object): number}` | rowCount: from a page's frame (default its meta.rowCount) |

Returns `DataSource & {frame: function(): Promise&lt;Object&gt;}`.

### `liveSource(source, feed)`

A source with a live feed: getRows from the source, subscribe from the feed (a drishti-events subscription, or any {subscribe}), so a grid connects both.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `DataSource` |  |
| `feed` | `{subscribe: function(function(Object): void): function(): void}` |  |

Returns `DataSource`.

### `readAll(source, req, o)`

Every row a request matches, a page at a time up to a limit (what a chart reads from a source).

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `DataSource` |  |
| `[req]` | `Object` | the sort, filter and groups (startRow and endRow are set here) |
| `[o]` | `{pageSize: number, limit: number}` | pageSize default 5,000; limit default 100,000 rows |

Returns `Promise&lt;{rows: Object[], rowCount: number, truncated: boolean}&gt;`.

## drishti_vectors.js

### class `NumberVector`

A column of numbers: a typed array, and where some are null a byte per row (1 = null; the array then holds NaN there when it can).

#### `new NumberVector(data, nulls)`

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `(Float64Array\|Float32Array\|Int32Array\|Uint32Array\|Int16Array\|Uint16Array\|Int8Array\|Uint8Array)` |  |
| `[nulls]` | `?Uint8Array` | 1 where the row has no value |

#### `NumberVector.get(i)`

The value of row i (null for a null).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `?number`.

#### `NumberVector.isNull(i)`

Whether row i is null.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `boolean`.

#### `NumberVector.bytes()`

The bytes the vector holds.

Returns `number`: the bytes the vector holds.

### class `DictVector`

A column of words: one code per row into the distinct words (-1: null).

#### `new DictVector(codes, dict)`

| Parameter | Type | Meaning |
|---|---|---|
| `codes` | `Int32Array` |  |
| `dict` | `string[]` | the distinct words, in the order they first came |

#### `DictVector.get(i)`

The value of row i (null for a null).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `?string`.

#### `DictVector.isNull(i)`

Whether row i is null.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `boolean`.

#### `DictVector.bytes()`

The bytes the codes hold (the words are shared strings).

Returns `number`: the bytes the codes hold (the words are shared strings).

### class `BoolVector`

A column of booleans: a byte per row (0, 1; 2 is a null).

#### `new BoolVector(bits)`

Reads it.

| Parameter | Type | Meaning |
|---|---|---|
| `bits` | `Uint8Array` |  |

#### `BoolVector.get(i)`

The value of row i (null for a null).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `?boolean`.

#### `BoolVector.isNull(i)`

Whether row i is null.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `boolean`.

#### `BoolVector.bytes()`

The bytes the vector holds.

Returns `number`.

### class `ArrayVector`

A column of anything else: a plain array of values.

#### `new ArrayVector(values)`

Reads it.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Array` |  |

#### `ArrayVector.get(i)`

The value of row i (null for a null).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `*`.

#### `ArrayVector.isNull(i)`

Whether row i is null.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `boolean`.

#### `ArrayVector.bytes()`

The bytes the vector holds.

Returns `number`.

### class `ColumnTable`

A table held by column: names, one vector each, a length.

#### `new ColumnTable(names, vectors)`

| Parameter | Type | Meaning |
|---|---|---|
| `names` | `string[]` |  |
| `vectors` | `Array` | one per name, all of the same length |

#### `static ColumnTable.fromRows(rows, names)`

A table from row objects (a copy by column; the rows may then be dropped).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `[names]` | `string[]` | the columns (default: the keys of every row, in order of first appearance) |

Returns `ColumnTable`.

#### `static ColumnTable.fromFrame(frame)`

A table from a DataFrame (drishti_arrow.js): its typed arrays kept, its words encoded.

| Parameter | Type | Meaning |
|---|---|---|
| `frame` | `{names: string[], length: number, cols: Object}` |  |

Returns `ColumnTable`.

#### `ColumnTable.vector(name)`

The column's vector.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?Object`: the column's vector.

#### `ColumnTable.value(name, i)`

One value of the column.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `i` | `number` |  |

Returns `*`: one value.

#### `ColumnTable.bytes()`

The bytes the columns hold.

Returns `number`: the bytes the columns hold.

#### `ColumnTable.rowView(i)`

One row as a small object whose properties read the columns when asked (toObject() copies it).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `Object`.

### `vectorOf(get, n)`

The vector for n values read by get(i): numbers become a Float64Array, words a dictionary, booleans bytes; anything mixed stays an array.

| Parameter | Type | Meaning |
|---|---|---|
| `get` | `function(number): *` |  |
| `n` | `number` |  |

Returns `(NumberVector\|DictVector\|BoolVector\|ArrayVector)`.

### `vectorOfColumn(col, n)`

A frame's column (drishti_arrow.js: {data, get, type}) as a vector: a typed array of numbers is kept as it is (no copy) unless it has nulls, which are found once; words are encoded; everything else is read through get.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `{data: *, get: function(number): *, type: string}` |  |
| `n` | `number` |  |

Returns `(NumberVector\|DictVector\|BoolVector\|ArrayVector)`.

### `vectorParts(vec)`

A vector's arrays as plain parts to send to a worker (null for a column of anything else, which the query kernels do not read). The arrays are the vector's own: a message copies them (or shares them when they sit on a SharedArrayBuffer).

| Parameter | Type | Meaning |
|---|---|---|
| `vec` | `Object` |  |

Returns `?Object`.

### `vectorFromParts(p)`

The vector that vectorParts described.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` |  |

Returns `(NumberVector\|DictVector\|BoolVector)`.

### `concatVectors(parts)`

Vectors of one column, one per batch, as one vector. Numbers keep a typed array (of the common type, else Float64), words are one dictionary, booleans stay bytes, lists of one size one typed array; pieces of different kinds (a 64-bit column that was exact text in one batch and a number in another) become exact text.

| Parameter | Type | Meaning |
|---|---|---|
| `parts` | `Array` | the batches' vectors, in order |

Returns `Object`.

## drishti_kernels.js

### class `BitSet`

A bitmap of n bits (one 32-bit word per 32 rows).

#### `new BitSet(n, full)`

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` | the rows |
| `[full]` | `boolean` | every bit set |

#### `BitSet.set(i)`

Sets the bit of row i.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `void`.

#### `BitSet.has(i)`

Whether the bit of row i is set.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `boolean`.

#### `BitSet.and(o)`

Keeps only the bits set in both.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `BitSet` |  |

Returns `BitSet`: this.

#### `BitSet.count()`

How many bits are set.

Returns `number`: how many bits are set.

#### `BitSet.toIndex()`

The numbers of the set bits, ascending.

Returns `Uint32Array`: the numbers of the set bits, ascending.

### `columnBits(vec, test)`

The rows of a vector whose value passes a test.

| Parameter | Type | Meaning |
|---|---|---|
| `vec` | `Object` | a vector of drishti_vectors.js |
| `test` | `function(*): boolean` | given a value (null for a null) |

Returns `BitSet`.

### `sortKeyOf(vec, compare, numeric)`

One typed sort key per row for a vector: a number's value, a word's rank among the vector's distinct words under compare; NaN where blank.

| Parameter | Type | Meaning |
|---|---|---|
| `vec` | `Object` |  |
| `compare` | `function(*, *): number` | the order of two non-blank values |
| `[numeric]` | `boolean` | read a text vector's words as numbers (+word) instead of ranking them |

Returns `Float64Array`.

### `sortIndex(idx, keys, dirs)`

Sorts row numbers in place by typed keys: blanks (NaN) last whichever way, ties in the rows' order.

| Parameter | Type | Meaning |
|---|---|---|
| `idx` | `Uint32Array` | the rows to order |
| `keys` | `Float64Array[]` | one per sort column, indexed by row number |
| `dirs` | `number[]` | 1 ascending, -1 descending, one per key |

Returns `Uint32Array`: idx.

## drishti_query.js

### `queryable(vec)`

Whether a vector can be read by the query kernels (a column of plain numbers, words or booleans).

| Parameter | Type | Meaning |
|---|---|---|
| `vec` | `Object` |  |

Returns `boolean`.

### `runQuery(table, spec)`

Filters, sorts and groups a table by a specification (see the top of this file).

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `import('./drishti_vectors.js').ColumnTable` |  |
| `spec` | `Object` |  |

Returns `{view: Uint32Array, groups: ?Object}`.

### `answerBuffers(a)`

The buffers of an answer, to hand to postMessage as the transfer list.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `{view: Uint32Array, groups: ?Object}` |  |

Returns `ArrayBuffer[]`.

## drishti_worker-ops.js

### `OPS`

The operations added to the data worker, by name (registerOp fills it; the worker and the page's thread read it).

### `registerOp(name, fn)`

Adds an operation to the data worker (and to the page's thread, for a table held without a worker).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object, {tableOf: function(string): Object}): *` |  |

Returns `void`.

## drishti_stream.js

### class `MaskedVector`

A column whose cells may be masked: the cell is {$masked: true, reason?} where the mask is set, the inner vector's value elsewhere. Not read by the query kernels.

#### `new MaskedVector(inner, mask, reasons)`

| Parameter | Type | Meaning |
|---|---|---|
| `inner` | `Object` | the column's vector |
| `mask` | `Uint8Array` | 1 where the cell is masked |
| `reasons` | `?Array` | a reason word per row (null where there is none), or null |

#### `MaskedVector.get(i)`

The cell of row i.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `*`.

#### `MaskedVector.isNull(i)`

Whether the cell is masked or empty.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `boolean`.

#### `MaskedVector.bytes()`

The bytes the vector holds.

Returns `number`.

### class `TableStream`

Reads an Arrow stream into tables as it arrives.

#### `new TableStream(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{Arrow: Object, first: number, grow: number, onTable: function(ColumnTable, {rows: number, batches: number, final: boolean}): void}` | Arrow: Arrow JS (required: drishti-data's arrowLib finds it); first: rows at which the first table is handed out (default 1: at once); grow: the table is handed out again when the rows have grown by this factor (default 2); onTable: called with each table |

#### `TableStream.add(batch)`

Takes one record batch.

| Parameter | Type | Meaning |
|---|---|---|
| `batch` | `Object` | an Arrow RecordBatch |

Returns `void`.

#### `TableStream.table()`

The table of every batch so far.

Returns `ColumnTable`.

#### `TableStream.read(source)`

Reads a whole stream: every batch, then the final table.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `(Response\|ReadableStream\|ArrayBuffer\|Uint8Array\|AsyncIterable)` |  |

Returns `Promise&lt;ColumnTable&gt;`.

### `streamTable(source, o)`

Reads an Arrow IPC stream batch by batch into a table by column, calling onTable as it grows (see the top of this file).

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `(Response\|ReadableStream\|ArrayBuffer\|Uint8Array)` | a fetch Response (its body is read as it arrives), a stream or the bytes |
| `o` | `{Arrow: Object, first: number, grow: number, onTable: function(ColumnTable, {rows: number, batches: number, final: boolean}): void}` |  |

Returns `Promise&lt;ColumnTable&gt;`: the table of every row.

## Types of drishti-data-core

### `RowRequest` : `Object`

A request for rows (the grid's BlockRequest).

| Name | Type | Meaning |
|---|---|---|
| `startRow` | `number` | the first row wanted (from 0) |
| `endRow` | `number` | exclusive |
| `[sortModel]` | `Array&lt;{colId: string, sort: string}&gt;` | the columns sorted, in order |
| `[filterModel]` | `Object&lt;string, Object&gt;` | the filter of each column |
| `[quickFilter]` | `string` | the words every row must contain |
| `[rowGroupCols]` | `string[]` | the columns grouped by, in order |
| `[groupKeys]` | `string[]` | the group values above the rows wanted |
| `[valueCols]` | `Array&lt;{colId: string, agg: string}&gt;` | the figures of a group (`agg`; the earlier key `aggFunc` is sent beside it until 6.0.0) |
| `[signal]` | `AbortSignal` | aborted when the answer is no longer wanted |

### `DataSource` : `Object`

A data source.

| Name | Type | Meaning |
|---|---|---|
| `getRows` | `function(RowRequest): Promise&lt;{rows: Object[], rowCount: number}&gt;` | answers one block of rows and the total count |
| `capabilities` | `{sort: boolean, filter: boolean, group: boolean, pivot: boolean, live: boolean}` | what the source can do; the component offers only that |
| `[subscribe]` | `function(function(Object): void): function(): void` | live messages (a liveSource) |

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
# Server data and row models

Components compute in the browser. When the rows are too many to send, or a figure belongs to the server, give the component a way to ask.

## A grid that reads from your server

A `datasource` is an object with one function. The grid calls it for each block of rows it needs, with the sort and filters in force.

```js
const datasource = {
  getRows: async (request) => {
    // request: startRow, endRow, sortModel, filterModel, quickFilter, rowGroupCols, groupKeys, valueCols, signal
    const answer = await fetch('/api/orders', { method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ ...request, signal: undefined }), signal: request.signal });
    return answer.json();          // { rows, rowCount }
  }
};
grid.options = { columns, datasource };
```

`drishti-data-core` has ready-made sources: `memorySource` (rows in the page), `restSource(url)` (GET or POST), `serverSideSource(url)` (groups and totals from the server, Arrow when offered) and `arrowSource`.

### Arrow stays columnar

`arrowSource` and `TableStream` keep Arrow's columns. A dictionary column is read as codes into one dictionary, and a number column stays a
view on the batch's buffer until a sort, a filter or a group needs it as one array. A fixed-size list of floats (a scenario vector, say) is a list
column: each cell is a `Float32Array` or `Float64Array` view of its row's numbers, a null row is `null` and a null number inside a row is
`NaN`. Read a cell as numbers; a list column is not filtered, sorted or searched as text in the page, so ask your row source for that.
`concatVectors` joins list columns of one size.

Pass `signal` to your request so an answer that is no longer wanted is cancelled.

## Who computes what

- The server owns totals, group figures and anything that does not add up (a percentile, a ratio, a diversified figure). A component shows these as given; it never recomputes them.
- Mark such a column or measure as not additive (`additive: false`), so nothing sums it.
- A grid on plain or columnar rows groups and sums additive columns itself.

## Trees, charts and views

- Tree: `serverMeasures` asks for the figures of the nodes that lack them; `loadChildren` asks for a branch when it opens.
- Chart: `fetch` reads a spec's `data.source`.
- Painted views: datasets may point at `pages`, `arrow` or `server` addresses on the page's own origin.

## Live changes

Send changes by row id, not whole tables: `applyTransaction` on grids and graphs, `apply` on charts, rows patches on views. The events libraries carry them over SSE or WebSocket ([EVENTS.md](../EVENTS.md)).

The shapes the server answers with are in [CONTRACTS.md](../CONTRACTS.md).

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
# Performance

Most screens need no tuning. When one is large or live, these are the choices that matter, in the order to try them.

## Load only what you use

Each library is one bundle that names what it requires. Pack just the libraries your page needs (see the getting-started guide). Parts that are rarely needed (grid export, grid formulas, chart studio parts) load the first time they are used.

## Grid: choose the row store

| You have | Use |
|---|---|
| up to a few thousand rows | the default |
| many rows with repeated words, grouping or pivot | `rowModel: 'columnar'` (load `drishti-grid-columnar`) |
| rows the server holds | a `datasource` (see the server data guide) |
| Arrow in the page, with scenario vectors | `arrowSource` or `TableStream`: the columns are kept ([Arrow stays columnar](server-data.md#arrow-stays-columnar)) |
| many small changes per second | `'client'` or `'window'`, not columnar |

A grid draws only the rows in view. From 100,000 rows the columnar model does heavy work (sorting, filtering, pivot) in a data worker, so the page stays responsive; a page needs `worker-src 'self'` for that. Measured figures are in the [benchmark](../BENCHMARK.md).

## Live data: limit the drawing, not the data

Data may arrive much faster than a person can read. Components draw at most once per window and always with the newest values.

- Chart: `spec.live: { throttleMs: 200 }`, and `apply({ add, update, remove })` for changes by row id.
- Painted view: `paint(el, viewModel, { liveMinMs: 250 })`.
- Graph: the `live: { throttleMs }` option with `applyTransaction`.

## Large graphs and trees

- Graph: layout runs in a module worker from 3,000 nodes and edges (`layoutWorker`). Group or filter before showing thousands of nodes.
- Tree: give `loadChildren` so branches load when first opened, and `serverMeasures` for figures that do not add up.

## Keep the screen small

Draw fewer panels rather than faster ones. A hidden tab, a collapsed branch or a panel out of view can be left until it is shown.

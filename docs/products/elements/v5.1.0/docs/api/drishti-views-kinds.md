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

# drishti-views-kinds

The standard kinds of contract 1 beyond words: tables, ladders and pivots, tabs, the page kinds, charts and maps (the chart engine loaded only when a view has a chart) and the kinds that read a dataset or a flow

Bundle `elements/drishti-views-kinds/drishti_views_kinds.js`, global `Drishti.elements.views_kinds`, declarations `elements/drishti-views-kinds/drishti-views-kinds.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 57,059 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-views-core`](drishti-views-core.md) |

## drishti_views-tables.js

### `PAGE_ROWS`

Rows drawn at first, and added by each "Show more".

### `tableView(body, panel, ctx, o)`

A table drawn into a body (the drill table draws one per level): sort, filter box, paging; `onDrill(place)` is called for a row that carries `drill`.

| Parameter | Type | Meaning |
|---|---|---|
| `body` | `HTMLElement` |  |
| `panel` | `Object` | a PanelView of kind table |
| `ctx` | `Object` | the painter's context |
| `[o]` | `{ladder?: boolean, onDrill?: function(number): void}` |  |

Returns `{update: function(Object): void, dispose: function(): void}`.

### `numberOfText(t)`

The number a formatted text shows ("1,234.5", "-4.2%", "(1,200)", "12.3m"), or NaN: the order of a numeric column.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `string` |  |

Returns `number`.

### `parseCondition(t)`

A number column's condition as drishti-core's filter model ("&gt; 1m", "&lt;= 250k", "= 0", "1.5m"), or null when it is not one.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `string` |  |

Returns `?{type: string, op: string, value: number}`.

### `presentOf(ctx, panel)`

The presentation layout.place asks of a table panel (tiles, line, chips), or null: drawn as a table.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context (its place) |
| `panel` | `Object` | the specification's PanelView |

Returns `?string`.

### `cellText`

The text of a cell for sort, search, condition and chart: a masked cell (contract 1.3) reads as '' whatever text the producer sent.

### `cellLabel`

What a cell is called where a person reads it (a funnel value, a row's aria-label): the mask's words for a masked cell, else its text.

### `cellPasses(text, numeric, f, shown)`

Whether a cell passes a column's filter (tableTools.filters): the values kept (a set of texts, BLANK for an empty cell), a number condition, or both.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | the cell's text for a condition (a masked cell: '') |
| `numeric` | `boolean` | whether the column is a number column |
| `f` | `?{keep?: Set&lt;string&gt;, cond?: Object}` | the column's filter |
| `[shown]` | `string` | what the cell is called in the funnel (a masked cell: the mask's words); the text when omitted |

Returns `boolean`.

## drishti_views-tabs.js

### `MAX_NESTING`

How deep tabs may nest panels.

## drishti_views-pagekinds.js

### `PAGE_KINDS`

The kinds the pages part draws.

## drishti_views-charts.js

### `CHART_KINDS`

The kinds drawn by drishti-chart's panel charts (hbar only in its donut shape).

### `chartTable(kind, d, messages)`

The rows of a chart's data table: its column heads and rows of text (at most 500 rows).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `d` | `Object` | the panel's data |
| `[messages]` | `Object&lt;string, string&gt;` | the view's words over the painter's |

Returns `{columns: string[], rows: string[][]}`.

## drishti_views-datakinds.js

### `DATASET_KINDS`

The kinds drawn from a dataset (contract 1.1; live 1.2).

### `FLOW_KINDS`

The kinds of contract 1.4 that read a dataset and draw a flow: spans, sequence, thread, board (their painters are in the makers part).

### `FLOW_REQUIRED`

The fields each flow kind must name (a field of the dataset).

### `gridColumns(d, ds)`

drishti-grid's columns of a grid panel: its columns, or every field of its dataset; each formats its raw values with the field's fmt.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `Object` | the panel's data (Grid) |
| `ds` | `Object` | the dataset |

Returns `Object[]`.

### `chartSpec(d, ds, rows)`

drishti-chart's spec of a chart panel over rows already derived (grouped and combined).

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `Object` | the panel's data (DataChart) |
| `ds` | `Object` | the dataset |
| `rows` | `Object[]` |  |

Returns `Object`.

### `gridChart(ctx, panel, cols)`

Chart any table on a grid (the host's tableTools.chart): the grid's "Chart the range" (its context menu) opens the range as a chart in a dialog beside the grid, the row's first column across. Without the tool the grid only raises chartRequested.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the painter's context |
| `panel` | `Object` |  |
| `cols` | `Object[]` | the grid's columns |

Returns `?function(Object): void`: drishti-grid's chart option.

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

# drishti-grid-charts

The grid's charts: a chart docked beside or under the grid, linked to its last range or to its pivot, with a settings pane; a mark of a pivot chart filters the grid; the picture comes down as a PNG or an SVG; a lazy part loaded by a grid whose charts option is on

Bundle `elements/drishti-grid-charts/drishti_grid_charts.js`, global `Drishti.elements.grid_charts`, declarations `elements/drishti-grid-charts/drishti-grid-charts.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 4.0.0, bundle 19,294 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-inputs-core`](drishti-inputs-core.md), [`drishti-grid-model`](drishti-grid-model.md), [`drishti-chart-core`](drishti-chart-core.md) |
| Provides | `grid.charts`: `charts` |

## drishti_chart-dock.js

### class `GridCharts`

The charts of one grid. attach(grid, options) makes it (grid.charts); open('range' \| 'pivot') docks a chart, close() takes it away.

#### `new GridCharts(grid, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` | the Grid (drishti-grid-view) |
| `[o]` | `{dock: ('right'\|'bottom'), mode: ('range'\|'pivot'), kind: string, crossFilter: boolean, chart: Object, height: number, download: function}` | dock: where the chart sits (a narrow page puts it under the grid whatever this says); chart: the chart's own options; height: its drawing's height |

#### `GridCharts.open(mode, choice)`

Docks a chart.

| Parameter | Type | Meaning |
|---|---|---|
| `[mode]` | `('range'\|'pivot')` | default: the pivot when the grid is in pivot mode, else the range |
| `[choice]` | `Object` | the kind, what goes across and the series (range), or the kind, measure and level (pivot) |

Returns `Promise&lt;void&gt;`: when the chart is drawn.

#### `GridCharts.dockAt(where)`

Puts the chart beside (right) or under (bottom) the grid.

| Parameter | Type | Meaning |
|---|---|---|
| `where` | `('right'\|'bottom')` |  |

Returns `void`.

#### `GridCharts.set(change)`

Changes the reader's choice (kind, across, series, value, level) and draws again.

| Parameter | Type | Meaning |
|---|---|---|
| `change` | `Object` |  |

Returns `Promise&lt;void&gt;`.

#### `GridCharts.refresh()`

Draws the chart again from the grid's range or pivot as they are now.

Returns `Promise&lt;void&gt;`.

#### `GridCharts.filterGrid(members)`

Filters the grid to members, {dimension: member}: set filters on those columns (a filter the grid already had on one is put back by clearFilter).

| Parameter | Type | Meaning |
|---|---|---|
| `members` | `Object&lt;string, string&gt;` |  |

Returns `Promise&lt;void&gt;`.

#### `GridCharts.clearFilter(quiet)`

Takes the cross-filter away (the filters the grid had before come back).

| Parameter | Type | Meaning |
|---|---|---|
| `[quiet]` | `boolean` | do not draw (a new filter follows) |

Returns `Promise&lt;void&gt;`.

#### `GridCharts.image(what)`

The chart as a picture, not downloaded.

| Parameter | Type | Meaning |
|---|---|---|
| `[what='png']` | `('png'\|'svg')` |  |

Returns `?Object} {what, data, file, type, title, summary`: or null when no chart is drawn.

#### `GridCharts.close()`

Takes the chart away (the grid fills its place again).

Returns `void`.

## drishti_pivot-chart.js

### `PIVOT_CHART_KINDS`

The kinds a pivot is offered as.

### `pivotMembers(answer, c)`

The members a pivot chart draws on its axes.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` | a pivot answer |
| `[c]` | `{level: number}` | level: the row level the categories are (1 = the outermost) |

Returns `{categories: Object[], series: Object[]}`: row entries (a header or node; a total of an open group stands for it) and column entries.

### `pivotChartSpec(answer, choice)`

The chart spec of a pivot answer.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` |  |
| `[choice]` | `{kind: string, measure: string, level: number}` | left out: a bar of the first measure over the first level |

Returns `{spec: ?Object, choice: Object, measures: string[], levels: number, members: Object}`: spec is null when the answer has nothing to draw.

### `markFilters(mark, members)`

The member filters a mark stands for: the row dimension's member of its category and, when the pivot has columns, the column dimension's member of its series, as {dimension: member}.

| Parameter | Type | Meaning |
|---|---|---|
| `mark` | `{rows: Object[], series: string}` | the mark's data rows (the spec's, with their coordinates) and its series name |
| `members` | `Object` | pivotChartSpec's members |

Returns `Object&lt;string, string&gt;`.

## drishti_range-chart.js

### `RANGE_CHART_ROWS`

The most rows of a range a chart draws.

### `lastRange(model)`

The last range of a grid model, normalised, or null when there is none.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object` | the GridModel |

Returns `?{r1: number, r2: number, c1: number, c2: number}`.

### `rangeTable(model, range)`

A range's cells as a table of headings and rows (values as the model holds them; a group or pivot row's figures too).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object` |  |
| `range` | `{r1: number, r2: number, c1: number, c2: number}` |  |

Returns `{columns: string[], rows: Array&lt;Array&lt;*&gt;&gt;, truncated: number}`.

### `rangeChartSpec(model, range, choice)`

The chart of a range.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object` |  |
| `range` | `{r1: number, r2: number, c1: number, c2: number}` |  |
| `[choice]` | `{kind: string, x: string, series: string[]}` | left out: the smart default of the table chart |

Returns `{spec: Object, fields: Object[], choice: Object, table: Object}`.

## drishti_index.js

### `attach(grid, options)`

Gives a grid its charts (grid.charts) and opens one when the options say so.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` | the Grid (drishti-grid-view) |
| `[options]` | `Object` | see GridCharts; open: 'range' or 'pivot' docks a chart at once |

Returns `GridCharts`.

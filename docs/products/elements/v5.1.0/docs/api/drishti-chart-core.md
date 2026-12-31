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

# drishti-chart-core

The chart's core: one engine-neutral spec over the vendored ECharts (the spec and its checks, the axis kinds, layers and the map kind, the card and studio modes, the map's ranking and table modes), Explain on any mark, the data table, export, linked selection and live updates, and &lt;drishti-chart&gt;

Bundle `elements/drishti-chart-core/drishti_chart_core.js`, global `Drishti.elements.chart_core`, declarations `elements/drishti-chart-core/drishti-chart-core.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 145,114 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md), [`drishti-inputs-core`](drishti-inputs-core.md) |
| Custom elements | `<drishti-chart>` |

## drishti_chart-spec.js

### `registerKind(name, def, o)`

Registers a kind (a domain library's too). A name already taken is refused unless replace is said.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `def` | `KindDef` |  |
| `[o]` | `{replace: boolean}` |  |

Returns `void`.

### `kindOf(name)`

A registered kind, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?KindDef`.

### `kindList()`

The registered kinds in the order they were registered: name, label and family.

Returns `Array&lt;{name: string, label: string, family: string, cartesian: boolean}&gt;`.

### `checkSpec(spec)`

A spec's problems, each with its path: an unknown kind, a missing field, a condition that does not read, a value of the wrong kind.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |

Returns `Array&lt;{path: string, message: string}&gt;`.

### `normalizeSpec(spec)`

A spec ready to draw: x, y and value as objects, the defaults filled in (legend at the bottom, click to Explain, every export, the data table on). The spec given is not changed.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |

Returns `Object`.

### `specText(spec, o)`

The spec as people read it: two-space JSON with the keys in a stable order (kind, title, data first); inline rows shortened to their count so the spec stays readable beside the chart.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `[o]` | `{rows: boolean}` | rows: keep inline rows whole (copy spec does) |

Returns `string`.

## drishti_chart-data.js

### `rowsOf(data)`

The rows of a spec's data as objects.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `*` | an array of objects, {rows: [...]} (objects, or arrays with columns), {values: [...]} or a server answer {columns: [names or {name}], rows: [[...]]} |

Returns `Object[]`.

### `fieldOf(enc)`

The name of the field an encoding names: "DESK", {field: "DESK"}, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `enc` | `*` |  |

Returns `?string`.

### `num(v)`

A number, or null when the value is not one.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `?number`.

### `members(rows, field, order)`

The members of a field in the order they first appear (or the order given; members not in it follow).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `field` | `string` |  |
| `[order]` | `string[]` |  |

Returns `string[]`.

### `sumBy(rows, key, field)`

The sum of a field over rows grouped by keys (a wide table from long rows): {key: sum}.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `key` | `function(Object): string` |  |
| `field` | `string` |  |

Returns `Map&lt;string, number&gt;`.

### `bin(values, o)`

The bins of a histogram: equal widths over the values' range (or the extent given), each with its count.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `number[]` |  |
| `[o]` | `{bins: number, extent: number[]}` | bins default 20 (Sturges' rule when "auto") |

Returns `Array&lt;{x0: number, x1: number, count: number}&gt;`.

### `quantile(sorted, p)`

A quantile of sorted numbers (linear between the two nearest, as R's type 7).

| Parameter | Type | Meaning |
|---|---|---|
| `sorted` | `number[]` | ascending |
| `p` | `number` | 0 to 1 |

Returns `?number`.

### `boxStats(values)`

The five figures of a box (whiskers at the furthest values within 1.5 IQR) and the values beyond them.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `number[]` |  |

Returns `?{box: number[], outliers: number[], n: number}`: box: [low whisker, Q1, median, Q3, high whisker].

### `quantileBreaks(values, classes)`

The class breaks of a quantile scale: classes - 1 breaks, each the value at its quantile of the values with a figure.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Array&lt;?number&gt;` | null: no data |
| `[classes=5]` | `number` |  |

Returns `{breaks: number[], min: ?number, max: ?number}`.

### `classOf(v, breaks)`

The class of a value under quantile breaks: 0 to breaks.length, or -1 for no data.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `breaks` | `number[]` |  |

Returns `number`.

### `compileCondition(text)`

Reads a condition into a function of a row: comparisons (&lt; &lt;= &gt; &gt;= == != === !==) of numbers, strings and fields (a bare name, or datum.name and datum['name'] as Vega-Lite writes them), arithmetic (+ - * /, unary minus), !, && and \|\|, and brackets. Nothing else (no calls, no assignments): an unreadable condition is an error with its place.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | for example "hypothetical &lt; -var99" or "datum.MTM &lt; 0" |

Returns `function(Object): *`.

### `conditionFields(text)`

The fields a condition reads (for the data table and the spec's checks).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string[]`.

## drishti_chart-theme.js

### `CHART_DENSITIES`

The densities: font size, the chart's inner padding, the symbol size and the line width.

### `chartTheme(o)`

The chart's theme: drishti-core's visualTheme (tokens, palette, tones, ramps) and the chart's sizes at the density.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{element: Element, theme: string, density: string, tokens: Object&lt;string, string&gt;}` | as visualTheme's |

Returns `ChartTheme`.

### `textStyle(th, colour)`

The text style of the chart's words at the density.

| Parameter | Type | Meaning |
|---|---|---|
| `th` | `ChartTheme` |  |
| `[colour]` | `string` | default: faint |

Returns `Object`.

### `axisOf(th, base, fmt)`

An axis of the theme: its line, ticks, split lines and labels with their formatter.

| Parameter | Type | Meaning |
|---|---|---|
| `th` | `ChartTheme` |  |
| `base` | `Object` | the ECharts axis (type, data, name ...) |
| `[fmt]` | `function(*): string` | the labels' formatter (value axes) |

Returns `Object`.

## drishti_visual.js

### `blend(a, b, f)`

A colour between two (each a hex or rgb() colour), as rgb().

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `string` |  |
| `b` | `string` |  |
| `f` | `number` | 0 is a, 1 is b |

Returns `string`.

### `alpha(c, a)`

A colour with an alpha, as rgba().

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `string` |  |
| `a` | `number` | 0 to 1 |

Returns `string`.

### `toneColour(th, tone, i)`

A tone a spec names (good, bad, warn, accent, muted ...) as its colour, or the colour itself, or the palette's nth.

| Parameter | Type | Meaning |
|---|---|---|
| `th` | `VisualTheme` |  |
| `tone` | `*` | a name, a colour, or a number (the palette's index) |
| `[i]` | `number` | the palette's index when tone is empty |

Returns `string`.

### `rampColour(ramp, v, lo, hi)`

The colour of a value on a ramp (five colours) between lo and hi.

| Parameter | Type | Meaning |
|---|---|---|
| `ramp` | `string[]` |  |
| `v` | `number` |  |
| `lo` | `number` |  |
| `hi` | `number` |  |

Returns `string`.

### `formatterFor(f)`

A formatter for a spec's format: a drishti-core named format (amount0, pct2, compact ...), money (compact, two decimals), number, integer, percent, bp, date, {currency: 'USD'}, or a function. Nothing given: a compact figure for large values, else up to two decimals.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `*` |  |

Returns `function(*): string`.

## drishti_chart-interval.js

### `INTERVAL_CAP`

The cap's length in pixels.

### `boundsOf(rows, e, iv)`

The bounds of one point, from its one row (none when the point folded several rows).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `e` | `?{r: number[]}` | the point's entry |
| `iv` | `ChartInterval` |  |

Returns `{low: ?number, high: ?number}`.

### `boundsText(value, b, fmt, label)`

A point's value in words with its bounds: "0.8% (≤ 2.1%)", "(≥ 0.1%)" or "(0.1% to 2.1%)", the label first inside the brackets.

| Parameter | Type | Meaning |
|---|---|---|
| `value` | `string` | the value, formatted |
| `b` | `{low: ?number, high: ?number}` |  |
| `fmt` | `function(*): string` |  |
| `[label]` | `string` |  |

Returns `string`.

### `intervalSeries(p)`

The helper series that draws a series' bounds, over its points.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{name: string, colour: string, horizontal: boolean, xs: Array&lt;*&gt;, bounds: Array&lt;{low: ?number, high: ?number}&gt;, values: Array&lt;?number&gt;, given: string[]}` | xs: each point's place on the category or time axis (an index for categories), values: its value, given: which bounds the data has ('low', 'high') |

Returns `Object`: an ECharts custom series.

## drishti_chart-kinds.js

### `rowId(spec, row, i)`

The id of a row (the spec's id field, else its index).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `row` | `Object` |  |
| `i` | `number` |  |

Returns `string`.

### `frame(spec, env, xAxis, yAxis, series, extra)`

The shared frame of a cartesian kind: animation, text, grid, the axis-pointer tooltip and the hidden legend, around the kind's axes and series (for the kinds of drishti-chart-kinds, not for pages).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `env` | `Object` |  |
| `xAxis` | `Object` |  |
| `yAxis` | `Object\|Object[]` |  |
| `series` | `Object[]` |  |
| `[extra]` | `Object` | options merged over the frame |

Returns `Object`: the engine's option.

### `xAxisOf(spec, env, type, cats)`

An x axis of the spec's type: categories, time or values (for the kinds of drishti-chart-kinds, not for pages).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `env` | `Object` |  |
| `type` | `string` | category, time, value or log |
| `[cats]` | `Array` | the categories of a category axis |

Returns `Object`: the engine's axis.

### `yAxisOf(spec, env, extra)`

The value axis for y: its format, title, minimum and maximum, log scale (for the kinds of drishti-chart-kinds, not for pages).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `env` | `Object` |  |
| `[extra]` | `Object` | options merged over the axis |

Returns `Object`: the engine's axis.

### `heatScale(spec, vals, env)`

The colour scale of a heatmap or a calendar: the range of the values (centred on spec.scale.mid when diverging) and the legend.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `vals` | `number[]` |  |
| `env` | `Object` |  |

Returns `{lo: number, hi: number, visualMap: Object}`.

### `seriesDefs(spec, rows)`

The series a spec draws over x: a list of fields (wide rows), one series per member of a field ({by}: long rows, y.field the value), or y's field alone.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `rows` | `Object[]` |  |

Returns `Array&lt;{name: string, field: string, test: ?function(Object): boolean, def: Object}&gt;`.

### `annotationMarks(spec, rows, th, o)`

The annotations of a spec as ECharts mark lines, mark areas and mark points of a series (the first one drawn).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `rows` | `Object[]` |  |
| `th` | `Object` | the chart theme |
| `o` | `{horizontal: boolean, fmt: function(*): string, xfmt: function(*): string}` |  |

Returns `Object} {markLine, markArea, markPoint`: for the series.

### `buildSeriesChart(spec, rows, env)`

Line, area and bar: categories (or time, or values) on one axis, one series per field or member, with stacks, percent stacks, negated series, dashed styles, a right-hand axis, conditional marks and annotations.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `rows` | `Object[]` |  |
| `env` | `{theme: Object, fmt: function(*): string, xfmt: function(*): string}` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildScatter(spec, rows, env)`

Scatter and bubble: two value axes, a series per colour member, a size field scaled by area for bubbles.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildHistogram(spec, rows, env)`

Histogram: the values of a field in equal bins (a value axis, so lines at a value, VaR's for one, sit where they belong), with the tail beyond a value in its own tone.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | bins (a count or "auto"), binned (the server's bins {edges, counts}: drawn as they are, no rows needed), tail {below\|above: a number or a field of the first row, tone} |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildWaterfall(spec, rows, env)`

Waterfall: each step's change from the one before, as floating bars, with totals (the first, the last, or rows marked by a field) drawn from zero; increases and decreases in their tones.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | category, value, totals (['first', 'last'] or {field}), up and down (tones; default good and bad) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildBoxplot(spec, rows, env)`

Box plot: the five figures of a field's values per category (whiskers at 1.5 IQR) and the values beyond them as points. Or the server's figures as they are (spec.boxes names the fields of low, q1, median, q3, high and n in one row per category).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | category, value, boxes ({low, q1, median, q3, high, n}: field names) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildHeatmap(spec, rows, env)`

Heatmap: a value at each (x, y) pair of categories, coloured on a sequential or diverging scale (diverging is centred on mid, 0 by default), with the legend's scale under it; or coloured by a category (value.type 'category': a tone each, the legend's keys); with annotation tracks on either axis (drishti_chart-tracks.js).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x, y ({field, order, domain: every member in order (an empty one too), labels: false hides the axis's words}), value ({field, type, tones, order}), scale {type: 'sequential'\|'diverging', mid}, labels, tracks, trackSize |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `overviewStrip(option, spec, xs, th)`

A heatmap's overview strip: a window over its columns (the heatmap and every x track move together) with a slider under it, for a wide matrix on a narrow screen. spec.zoom: true, or {window: [first, last]} (column indexes).

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | changed in place |
| `spec` | `Object` |  |
| `xs` | `string[]` | the columns |
| `th` | `Object` |  |

Returns `void`.

### `buildCandlestick(spec, rows, env)`

Candlestick: open, close, low and high of each date, up in the good tone and down in the bad one.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x (the date), open, close, low, high (fields) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildLayers(spec, rows, env, kindOf, rowsOfSpec)`

Layers: several cartesian specs over the same axes (a strip of dots with a tick at each median; bars with a line), the data and the encodings a layer leaves out taken from the spec around it, categories the union of every layer's.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | layers: [specs] |
| `rows` | `Object[]` | the spec's rows (a layer with no data of its own uses them) |
| `env` | `Object` |  |
| `kindOf` | `function(string): ?Object` | the kind registry's lookup |
| `rowsOfSpec` | `function(Object): Object[]` | a layer's rows |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `registerAxisKinds()`

Registers the kinds of this module (the library's entry calls it once).

Returns `void`.

## drishti_chart-tracks.js

### `trackValues(t, rows, keyField, keys)`

The values of a track by member: its values, or its field read from the first row of each member.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `HeatTrack` |  |
| `rows` | `Object[]` | the heatmap's rows |
| `keyField` | `string` | the field of the track's axis (x or y) |
| `keys` | `string[]` | the axis's members, in order |

Returns `Array&lt;*&gt;`: one value per member (null where none).

### `trackColour(t, vals, th)`

How a track's (or category cells') values are coloured: a function of a value to its colour, and the legend's keys for a category.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `HeatTrack` |  |
| `vals` | `Array&lt;*&gt;` |  |
| `th` | `Object` | the chart theme |

Returns `{colour: function(*): ?string, category: boolean, keys: Array&lt;{name: string, colour: string, style: string}&gt;}`.

### `categoryCells(spec, rows, th)`

Category cells: the heatmap's cells coloured by a category (spec.value.type 'category') rather than a scale.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | the heatmap's spec (value: {field, type: 'category', tones, order}) |
| `rows` | `Object[]` |  |
| `th` | `Object` |  |

Returns `{colour: function(*): ?string, keys: Array&lt;{name: string, colour: string, style: string}&gt;, codes: string[]}`: codes: the categories in order (a cell's number is its index).

### `addTracks(option, spec, rows, axes, env, table)`

Adds a heatmap's tracks to its option: the heatmap's grid keeps index 0 (its axes too, so a selection's outline lands on it), and each track is a grid of its own on the same members, sharing the heatmap's left and right edges (x) or top and bottom (y). The heatmap's grid is laid out with room for them; the data table gains a column (x: a row) per track. Changes option and table in place.

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | the heatmap's option (one grid, one x and one y axis) |
| `spec` | `Object` | its spec (tracks, trackSize: a strip's thickness in pixels, default 10) |
| `rows` | `Object[]` |  |
| `axes` | `{xs: string[], ys: string[], xf: string, yf: string}` | the heatmap's members and fields |
| `env` | `Object` | {theme, fmt} |
| `table` | `{columns: Array, rows: Array}` | the data table (rows by y member) |

Returns `Array&lt;{name: string, colour: string, style: string}&gt;`: the legend's keys of the category tracks.

## drishti_chart-overlays.js

### `segmentOf(segs, v)`

The segment a value falls in (by from and to, the segments in order), or -1.

| Parameter | Type | Meaning |
|---|---|---|
| `segs` | `Array&lt;{from: number, to: number}&gt;` |  |
| `v` | `number` |  |

Returns `number`.

### `scatterOverlays(option, spec, rows, env)`

Adds a scatter's segments, top labels and surface to its option (in place); the first series carries the bands.

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | the scatter's option |
| `spec` | `Object` | segments, labelTop, surface (above) |
| `rows` | `Object[]` |  |
| `env` | `Object` | {theme, fmt} |

Returns `Array&lt;{name: string, colour: string, style: string}&gt;`: legend keys it adds (none today).

## drishti_chart-frames.js

### `frameValues(rows, frames)`

The frames of a field: the values given, or the field's distinct values (numbers ascending, else text order).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `frames` | `ChartFrames` |  |

Returns `Array&lt;*&gt;`.

### `frameRows(rows, frames, values, index)`

The rows drawn at a frame: the frame's own (mode only) or every frame's up to it (mode upto).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `frames` | `ChartFrames` |  |
| `values` | `Array&lt;*&gt;` | the frames in order |
| `index` | `number` | the frame's index |

Returns `Object[]`.

### `reducedMotion(win)`

Whether the person asked for reduced motion (Play is then not offered).

| Parameter | Type | Meaning |
|---|---|---|
| `[win]` | `Window` |  |

Returns `boolean`.

### class `FrameBar`

The frames' bar in a chart's card: Play (or Pause), the slider and the frame's words. It tells its owner the index chosen.

#### `new FrameBar(doc, onFrame)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `onFrame` | `function(number, {playing: boolean}): void` | called with the index chosen (by the slider, a key or Play) |

#### `FrameBar.set(frames, values)`

Sets the frames (a new spec or new rows); keeps the frame shown when it is still there.

| Parameter | Type | Meaning |
|---|---|---|
| `frames` | `ChartFrames` |  |
| `values` | `Array&lt;*&gt;` |  |

Returns `number`: the index shown.

#### `FrameBar.go(i)`

Shows a frame by its index (clamped).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `void`.

#### `FrameBar.play()`

Plays the frames from the one shown (from the first when the last is shown), one each interval, and stops at the last.

Returns `boolean`: false when Play is not offered (reduced motion, or no frames).

#### `FrameBar.stop()`

Stops playing.

Returns `void`.

## drishti_chart-parts.js

### `valueText(p, fmt)`

A mark's figure in words, by its series type (a bar's value, a box's five figures, a bin's range and count, a flow's value).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` | an engine event's params (seriesType, value, data, percent) |
| `fmt` | `function(*): string` | the value format |

Returns `string`.

### `tooltipElement(doc, params, o)`

The tooltip: a heading (the axis value or the mark's name) and one line per series with its swatch; an element, built with the DOM.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `params` | `(Object\|Object[])` | the engine's params (an array for an axis tooltip) |
| `o` | `{fmt: function(*): string, xfmt: function(*): string, names: function(Object): string}` |  |

Returns `HTMLElement`.

### `dataTable(doc, table, caption, o)`

The data table: a caption (the chart's description), the columns' headings and every row formatted as on the chart; the first column is the row's heading.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `table` | `{columns: Array&lt;{header: string, format: *}&gt;, rows: Array&lt;Array&lt;*&gt;&gt;}` |  |
| `caption` | `string` |  |
| `[o]` | `{limit: number}` | limit: the most rows drawn (default 2,000; the CSV has every row) |

Returns `HTMLElement`.

### `legendElement(doc, entries, o)`

The legend's entries: buttons that hide and show their series (aria-pressed), or plain keys where the entries are not series.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `entries` | `Array&lt;{name: string, colour: string, style: string}&gt;` |  |
| `o` | `{toggles: boolean, hidden: Set&lt;string&gt;, onToggle: function(string): void}` |  |

Returns `HTMLElement`.

### `markSelection(option, ids, th)`

Marks the selected rows' marks: an outline over each (a cartesian chart), or the slices selected (a pie). Rows are matched by id.

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | the engine's option (changed in place) |
| `ids` | `Set&lt;string&gt;` | the selected row ids |
| `th` | `Object` | the chart theme |

Returns `number`: how many marks are marked.

### `addZoom(option, spec, built, th)`

The overview window of a cartesian chart: an 'inside' zoom on the wheel and a slider with the series' shape under the chart (the card adds drag-to-zoom: dragBrush). A window of indexes ([150, 250]) or values.

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | changed in place |
| `spec` | `Object` |  |
| `built` | `Object` | the kind's answer (its table gives an index's value) |
| `th` | `Object` |  |

Returns `boolean`: whether the chart zooms.

### `dragBrush(engine, active, colour)`

Drag-to-zoom on a chart's plot: a drag across draws a band and zooms the x axis to it when the mouse is let go (a click, with no drag, stays a click on a mark).

| Parameter | Type | Meaning |
|---|---|---|
| `engine` | `Object` | the chart's engine instance |
| `active` | `function(): boolean` | whether the chart zooms now |
| `colour` | `string` | the band's fill |

Returns `void`.

### `rangeBrush(engine, active, colour, onBrush, axis)`

A drag on the grid that picks a range of the axis (linked brushing): a band while it moves, onBrush(from, to) with the axis's own values at the end; the band stays until the returned function clears it.

| Parameter | Type | Meaning |
|---|---|---|
| `engine` | `Object` | the chart's engine instance |
| `active` | `function(): boolean` | whether the chart brushes now |
| `colour` | `string` | the band's fill |
| `onBrush` | `function(*, *): void` | given the axis values at the two ends, lower first |
| `[axis='x']` | `('x'\|'y')` |  |

Returns `function(): void`: clears the band.

### `rectBrush(engine, active, look, onBrush)`

The rectangle brush: a drag on a plot draws a rectangle and, when the mouse is let go, gives the values of both axes at its corners, lower first (a click, with no drag, stays a click on a mark). The rectangle stays until the next drag or the clear function.

| Parameter | Type | Meaning |
|---|---|---|
| `engine` | `Object` | the chart's engine instance |
| `active` | `function(): boolean` | whether the chart brushes now |
| `look` | `{fill: string, stroke: string}` | the rectangle's fill and edge |
| `onBrush` | `function({x: Array&lt;number&gt;, y: Array&lt;number&gt;}): void` | given {x: [low, high], y: [low, high]} in the axes' values |

Returns `function(): void`: clears the rectangle.

### `idsInBox(option, box)`

The marks of an option inside a rectangle of axis values: the row ids of every point of the first grid whose x and y fall in it.

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | the engine's option (its series' items carry ids) |
| `box` | `{x: Array&lt;number&gt;, y: Array&lt;number&gt;}` |  |

Returns `string[]`.

### `svgOf(E, option, width, height)`

The chart as SVG text, drawn off screen by the engine's server-side renderer at the card's size (the export's SVG).

| Parameter | Type | Meaning |
|---|---|---|
| `E` | `Object` | the engine (echarts) |
| `option` | `Object` |  |
| `width` | `number` |  |
| `height` | `number` |  |

Returns `string`.

## drishti_chart-studio.js

### class `Studio`

The studio mode's frame around a Chart: the kind rail, the table under the chart, the spec and its options.

#### `new Studio(chart)`

| Parameter | Type | Meaning |
|---|---|---|
| `chart` | `Object` | the Chart (its card goes in the middle) |

#### `Studio.update(built)`

Draws the rail, the options and the spec for what the chart shows now.

| Parameter | Type | Meaning |
|---|---|---|
| `built` | `Object` | the kind's answer (its table goes under the chart) |

Returns `void`.

#### `Studio.destroy()`

Leaves the studio (the chart goes back to a card).

Returns `void`.

## drishti_chart-table.js

### `TABLE_CHART_KINDS`

The kinds a table is offered as.

### `TABLE_CHART_SERIES`

The most series drawn by default.

### `tableChartData(table)`

A table's fields and rows as values: each column's type from its cells, numbers read from their text.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `{columns: string[], rows: Array&lt;Array&lt;*&gt;&gt;}` | the headings and each row's cells (text as shown, or numbers) |

Returns `{fields: Array&lt;{name: string, type: ('number'\|'date'\|'text')}&gt;, rows: Object[]}`.

### `tableChartSpec(table, choice)`

The chart spec of a table and the reader's choice: what goes across (x), the series, the kind. Left out: the smart default.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `{columns: string[], rows: Array&lt;Array&lt;*&gt;&gt;, title: string}` |  |
| `[choice]` | `{kind: string, x: string, series: string[]}` |  |

Returns `{spec: Object, fields: Object[], choice: {kind: string, x: string, series: string[]}}`.

### class `TableChart`

A table opened as a chart: the dialog, its settings and drishti-chart's card. new TableChart(root, table, options).open().

#### `new TableChart(root, table, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `(Element\|ShadowRoot)` | where the dialog goes (the view's root, so its sheets style it) |
| `table` | `{columns: string[], rows: Array&lt;Array&lt;*&gt;&gt;, title: string}` |  |
| `[o]` | `{opener: HTMLElement, chart: Object, choice: Object, onClose: function(): void}` | opener: gets the focus back; chart: the chart's own options (ChartOptions); choice: the kind, x and series to start with |

#### `TableChart.open()`

Shows the dialog with the chart drawn.

Returns `Promise&lt;TableChart&gt;`: once the chart is drawn.

#### `TableChart.choose(choice)`

Draws another choice (kind, x, series).

| Parameter | Type | Meaning |
|---|---|---|
| `choice` | `{kind: string, x: string, series: string[]}` |  |

Returns `Promise&lt;void&gt;`.

#### `TableChart.shut()`

Closes the dialog (the focus goes back to the opener).

Returns `void`.

### `openTableChart(root, table, o)`

Opens a table as a chart in a dialog inside root.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `(Element\|ShadowRoot)` |  |
| `table` | `{columns: string[], rows: Array&lt;Array&lt;*&gt;&gt;, title: string}` |  |
| `[o]` | `Object` | TableChart's options |

Returns `TableChart`.

```js
openTableChart(view.shadowRoot, { title: 'Flows', columns: ['Date', 'Amount'], rows: [['2026-01-02', '1.5m']] }, { opener: btn })
```

## drishti_chart-view.js

### `CHART_EVENTS`

Every event a chart emits (on chart.events and as DOM events drishti:&lt;kebab-name&gt; on its element).

### `CHART_MODES`

The modes of a chart: card (the default) and studio .

### class `Chart`

A chart: the spec drawn in its card (or studio), with its tools, Explain, selection, export and live data.

#### `new Chart(el, spec, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | where the chart lives |
| `spec` | `Object` | the chart's spec (drishti_chart-spec.js) |
| `[o]` | `ChartOptions` |  |

#### `Chart.setSpec(spec, o)`

Replaces the spec (the studio's kind rail does; a page may too) and draws it.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `[o]` | `{draw: boolean}` | draw default true |

Returns `Promise&lt;void&gt;`.

#### `Chart.draw()`

Draws the chart again from its rows (after a theme, density, data or selection change; live updates come here throttled).

Returns `Promise&lt;void&gt;\|void`: a promise when the kind first loads an engine of its own (trace3d: ECharts GL).

#### `Chart.setNotices(list)`

Sets the notices under the title: [{id, text, tone}] (tone ok is good). The slot is a polite live region: a notice is read once, when its id first appears or its words change, and a list set again unchanged touches nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;{id: string, text: string, tone: ?string}&gt;` |  |

Returns `void`.

#### `Chart.emit(name, detail)`

Emits an event on chart.events and as a DOM event drishti:&lt;kebab-name&gt; on the element.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of CHART_EVENTS |
| `[detail]` | `Object` |  |

Returns `void`.

#### `Chart.clearBrush()`

Clears the rectangle brush's rectangle and the selection it made.

Returns `void`.

#### `Chart.setFrame(v)`

Shows a frame: by its value (a round, a date) or, given a number that is no frame's value, by its index.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`: whether there is such a frame.

#### `Chart.frame()`

The frame shown: its value and index (null when the spec has no frames).

Returns `?{value: *, index: number, of: number}`.

#### `Chart.play()`

Plays the frames (Play's own action): false when the spec has none or the person asked for reduced motion.

Returns `boolean`.

#### `Chart.pause()`

Stops playing the frames.

Returns `void`.

#### `Chart.markContext(p)`

The context of a mark, as the Explain hook gets it.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` | the engine's event params (seriesIndex, dataIndex, data, name, value) |

Returns `Object} {kind, title, series, field, value, text, category, rows, ids`.

#### `Chart.setSelection(ids, o)`

Selects rows by id: their marks are outlined; tells the linked grid (unless silent).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |
| `[o]` | `{silent: boolean}` | silent: a selection that came from the link (not sent back) |

Returns `void`.

#### `Chart.selection()`

The ids selected.

Returns `string[]`.

#### `Chart.explain(ctx)`

Explains a mark through the hook, in the side sheet (the grid's drawing of an ExplainResult).

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | a mark's context (markContext) |

Returns `Promise&lt;*&gt;`.

#### `Chart.toggleTable(open)`

Shows or hides the data table (the accessible alternative) in place of the drawing.

| Parameter | Type | Meaning |
|---|---|---|
| `[open]` | `boolean` | default: the other state |

Returns `void`.

#### `Chart.toggleSeries(name)`

Hides or shows a series (a legend entry).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `void`.

#### `Chart.setMode(mode)`

Switches the mode: card  or studio .

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('card'\|'studio')` |  |

Returns `void`.

#### `Chart.setMapMode(mode)`

Switches a map's mode: ranking  or table ; nothing for other kinds.

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('ranking'\|'table')` |  |

Returns `void`.

#### `Chart.setDensity(d)`

Switches the density: comfortable, compact or terminal (the grid's three).

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `('comfortable'\|'compact'\|'terminal')` |  |

Returns `void`.

#### `Chart.destroy()`

Stops the chart: the engine, the observers, the link.

Returns `void`.

## drishti_chart-io.js

### class `ChartIO`

A chart's export and live data; every member works on Chart's own fields.

#### `ChartIO.snapshot(what)`

The chart as a picture, not downloaded: a PNG at twice the pixels (a data URL) or an SVG drawn off screen (its text), with what a reader needs beside it (the title, the one-line summary, the data's date). Export uses it; so does Explain's snapshot attachment.

| Parameter | Type | Meaning |
|---|---|---|
| `[what='png']` | `('png'\|'svg')` |  |

Returns `{what: string, data: string, file: string, type: string, title: string, summary: string, asOf: ?string}`.

#### `ChartIO.export(what)`

Exports the chart: a PNG at twice the pixels, an SVG drawn off screen, the data as CSV, or the spec (copied, and handed back).

| Parameter | Type | Meaning |
|---|---|---|
| `what` | `('png'\|'svg'\|'csv'\|'spec')` |  |

Returns `string`: the content (a data URL for PNG).

#### `ChartIO.apply(tx)`

Applies a transaction by row id (the spec's id field): rows added, updated (merged) and removed; drawn again, throttled.

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{add: Object[], update: Object[], remove: Array&lt;(string\|Object)&gt;}` |  |

Returns `{added: number, updated: number, removed: number}`.

#### `ChartIO.append(rows)`

Appends rows (a feed's new points), drawn again throttled; the spec's live.keep caps how many stay.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `void`.

#### `ChartIO.replace(rows)`

Replaces every row.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `void`.

#### `ChartIO.pointAt(index)`

Shows the crosshair and the tooltip at a row (a page's selected row followed by the chart); it comes back there after a resize.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` | the row's index in the chart's rows (the category's, for one series by category) |

Returns `void`.

## drishti_bullet.js

### `bullet(doc, o)`

A bullet bar as SVG.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `BulletOptions` |  |

Returns `SVGElement`.

```js
bullet(document, {value: 82, limit: 100, bands: [{to: 70, tone: 'ok'}, {to: 90, tone: 'warn'}, {to: 120, tone: 'bad'}]})
```

### `bulletScale(o)`

The scale a bullet is drawn on: its start, its end, and a function from a figure to a place 0..100 along the bar.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `BulletOptions` |  |

Returns `{min: number, max: number, at: function(number): number}`.

### `bulletSummary(o)`

The words of a bullet for a screen reader and the title ("VaR 99% 1d: 82 of a limit of 100, 82% used").

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `BulletOptions` |  |

Returns `string`.

## drishti_chart-scale.js

### `colourScale(o)`

A colour scale: colour(v) for a figure, the domain it covers and a legend element.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `ScaleOptions` |  |

Returns `{type: string, lo: number, hi: number, mid: ?number, colour: function(number): string, legend: function(Document): SVGElement}`.

## drishti_chart-multiples.js

### `linkCrosshair(charts, E)`

Links the crosshair (and tooltip) of charts: pointing at a place on one shows it in all.

| Parameter | Type | Meaning |
|---|---|---|
| `charts` | `Chart[]` | charts that are drawn (their engines exist) |
| `[E]` | `Object` | the engine (default: the first chart's) |

Returns `function(): void`: takes the link off.

### `facets(host, spec, by, o)`

One chart per member of a field (small multiples): the spec's rows split by the field, each panel titled with the member, the same y scale in all (so they compare), the crosshair linked. The panels sit in a grid of columns that wraps on a phone.

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `spec` | `Object` | a spec with its rows in data.rows |
| `by` | `string` | the field to split by |
| `[o]` | `FacetOptions` |  |

Returns `{charts: Chart[], members: string[], ready: Promise&lt;void&gt;, destroy: function(): void}`.

## drishti_topics.js

### `selectionTopic(channel)`

The topic of a linked selection channel: 'ui.selection.&lt;channel&gt;'. Its payload is {channel, ids, source}.

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |

Returns `string`.

### `filterTopic(channel)`

The topic of a filter channel: 'ui.filter.&lt;channel&gt;' (default channel 'default'). Its payload is {source, model, quickFilter}.

| Parameter | Type | Meaning |
|---|---|---|
| `[channel]` | `string` |  |

Returns `string`.

## drishti_link.js

### `linkGrid(grid, o)`

Links a drishti-grid (the Grid, the element's grid, or its GridModel) to a selection channel: its row selection is published, and a selection published by a chart selects the grid's rows.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` |  |
| `o` | `{channel: string, bus: Object}` | the channel the charts share; bus default drishti-core's; also coordinator (a drishti-linked LinkCoordinator, handed in by the page): the grid's selection then goes to its selectIds (channel = group), the old topic is emitted from there; id: the grid's panel id on it (default made here); panel: {entry, view, ask} for the coordinator when the grid is new to it |

Returns `function(): void`: unlinks.

### `publishSelection(channel, ids, o)`

Publishes a selection on a channel (a page's own control, a test).

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |
| `ids` | `string[]` |  |
| `[o]` | `{bus: Object, source: *}` |  |

Returns `void`.

## drishti_chart-element.js

### `CHART_ELEMENT`

The element's tag name.

### `defineChartElement(registry, win)`

Defines &lt;drishti-chart&gt; in a registry (once; the bundle does it when it loads in a page).

| Parameter | Type | Meaning |
|---|---|---|
| `[registry]` | `CustomElementRegistry` | default: the window's |
| `[win]` | `Window` | the window whose HTMLElement the element extends |

Returns `boolean`: whether it was defined now.

### `chartIn(host, spec, o)`

A chart in a host element: a &lt;drishti-chart&gt; made there once (the host's content replaced), its spec set, and set again on the next call. What a page that draws a spec it was given (a report visual, a Python answer) calls instead of building a chart itself.

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `spec` | `Object` | a drishti-chart spec |
| `[o]` | `Object` | density (default compact), height (px; default: the host's height less the card's chrome, at least 140), and any Chart option |

Returns `Object`: the Chart (el.chart), its ready promise as chart.ready.

## drishti_index.js

### `install(root)`

Starts drishti-chart-core in a page (the bundle calls it when it loads; nothing happens without a document): defines &lt;drishti-chart&gt;.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-chart-core

### `ChartFrames` : `Object`

A chart's frames.

| Name | Type | Meaning |
|---|---|---|
| `field` | `string` | the field each row's frame is read from |
| `[values]` | `Array&lt;*&gt;` | the frames in order (default: the field's values, numbers ascending, else text order) |
| `[at]` | `*` | the frame shown first (default: the first) |
| `[play=true]` | `boolean` | offer Play |
| `[interval=900]` | `number` | milliseconds between frames while playing |
| `[mode='only']` | `('only'\|'upto')` | only: the rows of the frame; upto: the rows of every frame up to it |
| `[label]` | `string` | the word before the frame's value ("Round") |
| `[playText='Play']` | `string` | the Play button's words ("Play the rounds") |

### `ChartInterval` : `Object`

A series' interval: the fields holding its bounds.

| Name | Type | Meaning |
|---|---|---|
| `[low]` | `string` | the field of the lower bound |
| `[high]` | `string` | the field of the upper bound |
| `[label]` | `string` | words for the bounds in the tooltip ("95%"): shown inside the brackets before the bound |

### `FacetOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[columns]` | `number` | panels per row (default: as many as fit 240 px, at most 4) |
| `[shareY=true]` | `boolean` | one y scale for every panel |
| `[linkCrosshair=true]` | `boolean` | a crosshair followed across the panels |
| `[height=160]` | `number` | each panel's drawing height |
| `[chart]` | `ChartOptionsLike` | options for each Chart (explain, link, echarts ...) |

### `ChartOptionsLike` : `Object&lt;string, *&gt;`

### `ScaleOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[type='sequential']` | `('sequential'\|'diverging')` | 'sequential' runs from low to high; 'diverging' is symmetric about the midpoint |
| `domain` | `number[]` | the lowest and the highest figure |
| `[midpoint=0]` | `number` | diverging: the figure drawn in the middle colour; the scale is symmetric about it |
| `ramp` | `string[]` | the colours, low to high (diverging: negative, middle, positive); the theme's ramp (ChartTheme.sequential, .diverging) |
| `[format]` | `function(number): string` | how a figure is written in the legend |

### `KindDef` : `Object`

A kind: how a spec of that kind is drawn.

| Name | Type | Meaning |
|---|---|---|
| `build` | `function(Object, Object[], Object): BuiltChart` | the spec (normalised), its rows and the environment ({theme, fmt}) to what the engine draws |
| `[label]` | `string` | the kind's name in the studio's rail |
| `[family='general']` | `('general'\|'risk'\|'map'\|string)` | the rail's group (a domain library's name for its kinds) |
| `[cartesian]` | `boolean` | x and y axes (zoom and the crosshair apply) |
| `[sample]` | `function(): Object` | a small spec with data, for the studio and the gallery |
| `[view]` | `function(Object): Object` | the kind's own view inside a chart card (the map's), made from the Chart: it loads, draws, remounts and answers a click; the kind is drawn by it, not by build |
| `[studio]` | `string[]` | the studio's own options the kind offers beyond the general ones: 'log' (a log x axis), 'zoom' |

### `BuiltChart` : `Object`

What a kind builds.

| Name | Type | Meaning |
|---|---|---|
| `option` | `Object` | the drawing engine's option (ECharts) |
| `table` | `{columns: Array&lt;{header: string, format: *}&gt;, rows: Array&lt;Array&lt;*&gt;&gt;}` | the data table and the CSV |
| `legend` | `Array&lt;{name: string, colour: string, style: string}&gt;` | the entries (style: line, dash, box, dot) |
| `summary` | `string` | one line a screen reader reads ("Line chart, 3 series, 250 points, from 2025-11-11 to 2026-11-06") |
| `[badge]` | `Object` | a status the card shows beside its title ({tone, text}: the backtest's zone) |
| `[notes]` | `string[]` | words about what the kind did not draw, and why (a bound on a stacked series) |

### `ChartAxis` : `(string\|{field: string, type: ('value'\|'category'\|'time'\|'log'\|'temporal'\|'quantitative'\|'nominal'\|'ordinal'), title: string, format: (string\|import('../../drishti-values/src/drishti_index.js').NumberOptions), domain: Array&lt;(number\|string\|null)&gt;, labels: boolean, order: string[], scale: string, min: number, max: number, tones: Object&lt;string, string&gt;, legend: Array&lt;{name: string, value: (string\|number\|boolean\|null)}&gt;})`

An axis or a channel of a spec (x, y, value, size, colour, category, z, axes): a field's name, or the field with how it is drawn.

### `ChartSeries` : `Object`

One series of a spec: a field drawn as a line, bars or points, or a constant (a limit line).

| Name | Type | Meaning |
|---|---|---|
| `[field]` | `string` | the field drawn |
| `[name]` | `string` | its name in the legend (default: the field) |
| `[value]` | `number` | a constant series (a limit line) |
| `[type]` | `string` | the drawing when it differs from the kind's (line, bar) |
| `[style]` | `('solid'\|'dashed'\|'dotted')` |  |
| `[tone]` | `string` | good, warn, bad, link or a theme tone |
| `[negate]` | `boolean` | drawn below zero (a VaR against P&L) |
| `[stack]` | `(boolean\|string)` | stacked with the others (a name: its own stack) |
| `[axis]` | `('left'\|'right')` | the value axis it reads (right: a second axis, titled by y2) |
| `[area]` | `boolean` | filled below |
| `[smooth]` | `boolean` |  |
| `[opacity]` | `number` | 0 to 1 |
| `[width]` | `number` | the line's width in pixels |
| `[interval]` | `{low: string, high: string, label: string}` | the fields of the series' own bounds (one-sided, never summed) |

### `ChartData` : `Object`

A chart's data given as an object: rows (or values with their columns), or source, the address of a server answer the chart reads (the host's: a Sutra never names it).

| Name | Type | Meaning |
|---|---|---|
| `[rows]` | `Object[]` | the rows |
| `[values]` | `Object[]` | the rows as value lists, with columns |
| `[columns]` | `string[]` | the names of the values' places |
| `[source]` | `string` | the address of a server answer (same origin; read by the chart's fetch) |

### `ChartSpec` : `Object`

What a chart draws: one engine-neutral spec. The keys every kind reads, then the keys of the chart libraries' own kinds (a domain library's registered kind reads keys of its own, not listed here). checkSpec says what is wrong with one.

| Name | Type | Meaning |
|---|---|---|
| `kind` | `('line'\|'area'\|'bar'\|'scatter'\|'bubble'\|'histogram'\|'waterfall'\|'boxplot'\|'heatmap'\|'candlestick'\|'pie'\|'donut'\|'gauge'\|'treemap'\|'sankey'\|'radar'\|'violin'\|'ridgeline'\|'curve'\|'density'\|'lollipop'\|'trace3d'\|'segmented'\|'matrix'\|'map'\|'calendar'\|'layer')` | the kind (BUILT_IN: the kinds of drishti-chart-core, drishti-chart-kinds and drishti-chart-maps) |
| `[title]` | `string` |  |
| `[subtitle]` | `string` |  |
| `[asOf]` | `string` | the data's date, for the status line |
| `[data]` | `(Object[]\|ChartData)` | the rows, or {source}: the address of a server answer |
| `[id]` | `string` | the field that names a row (selection, live updates, Explain) |
| `[x]` | `ChartAxis` |  |
| `[y]` | `ChartAxis` |  |
| `[y2]` | `ChartAxis` | the second value axis (a series with axis right) |
| `[value]` | `ChartAxis` |  |
| `[size]` | `ChartAxis` |  |
| `[colour]` | `ChartAxis` |  |
| `[category]` | `ChartAxis` |  |
| `[z]` | `ChartAxis` | 3D trace: the third axis |
| `[axes]` | `ChartAxis` | radar: the field naming each spoke |
| `[series]` | `(string\|{by: string}\|ChartSeries[])` | the series: a list, or one per member of a field (by) |
| `[stack]` | `(boolean\|'percent')` | stacked; percent: stacked to 100 % |
| `[orient]` | `('vertical'\|'horizontal')` |  |
| `[horizontal]` | `boolean` | bars across (the same as orient horizontal) |
| `[sort]` | `(string\|boolean)` | the categories' order: asc, desc, by value (value-desc); false: as given |
| `[marks]` | `Array&lt;{when: string, field: string, as: string, tone: string, name: string}&gt;` | points that match a condition over the row's fields |
| `[colourWhen]` | `Array&lt;{when: string, tone: string}&gt;` | bars or points coloured by a condition |
| `[annotations]` | `Array&lt;{type: ('line'\|'band'\|'point'\|'text'), axis: ('x'\|'y'), value: (string\|number\|boolean\|null), from: (string\|number\|boolean\|null), to: (string\|number\|boolean\|null), text: string, label: string, tone: string}&gt;` |  |
| `[legend]` | `('bottom'\|'top'\|'right'\|'none'\|false)` |  |
| `[zoom]` | `(boolean\|{window: Array&lt;(number\|string)&gt;})` | zoom, and the window shown at the start ([start, end]) |
| `[onClick]` | `('explain'\|'select'\|'none')` |  |
| `[export]` | `Array&lt;('png'\|'svg'\|'csv'\|'spec')&gt;` |  |
| `[a11y]` | `{table: boolean}` | the data table beside the drawing |
| `[tracks]` | `Array&lt;{axis: ('x'\|'y'), title: string, field: string, values: Object&lt;string, (string\|number\|boolean\|null)&gt;, tones: ?Object&lt;string, string&gt;}&gt;` | heatmap: strips of cells along an axis |
| `[trackSize]` | `number` | heatmap: a track's height in pixels |
| `[brush]` | `('rect'\|{type: 'rect'})` | a rectangle that selects points (a scatter) |
| `[frames]` | `{field: string, play: boolean, interval: number, mode: ('only'\|'upto'), label: string}` | steps a field of the rows with a slider and Play |
| `[format]` | `(string\|import('../../drishti-values/src/drishti_index.js').NumberOptions)` | the values' format |
| `[tooltipFormat]` | `(string\|import('../../drishti-values/src/drishti_index.js').NumberOptions)` |  |
| `[labels]` | `boolean` | a label on each bar or point |
| `[scale]` | `{type: ('sequential'\|'diverging'\|'quantile'), mid: number, classes: number}` | the colour scale (heatmap, calendar, map) |
| `[live]` | `{throttleMs: number}` | live updates: at most one draw per window |
| `[opacity]` | `number` | the marks' opacity, 0 to 1 |
| `[smooth]` | `boolean` | lines drawn smooth |
| `[step]` | `(boolean\|string)` | a step line (true: middle; start or end) |
| `[markers]` | `boolean` | points on a line (default: up to 60 points) |
| `[symbol]` | `('circle'\|'rect'\|'tick-v'\|'tick-h')` | a scatter's point |
| `[tone]` | `string` | the marks' tone |
| `[bins]` | `(number\|'auto')` | histogram: how many bins |
| `[binned]` | `{edges: number[], counts: number[]}` | histogram: the server's bins, drawn as they are |
| `[extent]` | `number[]` | histogram: the range binned |
| `[tail]` | `{below: (number\|string), above: (number\|string), tone: string}` | histogram: the tail beyond a value marked |
| `[totals]` | `(string[]\|{field: string})` | waterfall: the total bars (first, last, or a field that marks them) |
| `[up]` | `string` | waterfall: the tone of a rise (default good) |
| `[down]` | `string` | waterfall: the tone of a fall (default bad) |
| `[total]` | `string` | waterfall: the tone of a total (default link) |
| `[boxes]` | `{low: string, q1: string, median: string, q3: string, high: string, n: string}` | boxplot: the fields of the server's figures |
| `[open]` | `string` | candlestick: the field of the open |
| `[close]` | `string` | candlestick: the field of the close |
| `[low]` | `string` | candlestick: the field of the low |
| `[high]` | `string` | candlestick: the field of the high |
| `[donut]` | `boolean` | pie: with a hole |
| `[top]` | `number` | pie: the slices kept, the rest in Others (default 12) |
| `[min]` | `number` | gauge: the dial's start |
| `[max]` | `number` | gauge: the dial's end; radar: the spokes' end |
| `[bands]` | `Array&lt;{name: string, from: number, to: number, tone: string}&gt;` | gauge: stretches of the dial; lollipop: stretches of the axis |
| `[levels]` | `string[]` | treemap: the fields, outermost first |
| `[source]` | `string` | sankey: the field of a flow's start |
| `[target]` | `string` | sankey: the field of a flow's end |
| `[points]` | `number` | violin, ridgeline: the points of each curve (default 48) |
| `[overlap]` | `number` | ridgeline: how far the curves overlap (default 1.6 rows) |
| `[shape]` | `('square'\|'hex')` | density: the bins' shape |
| `[cell]` | `{x: number, y: number}` | density: the bin size |
| `[length]` | `number` | lollipop: the axis's end |
| `[gap]` | `number` | heatmap, matrix: the gap between cells in pixels |
| `[order]` | `string` | 3D trace: the field the points are joined by |
| `[turn]` | `boolean` | 3D trace: turned by a drag |
| `[fallback]` | `('flat'\|'table')` | 3D trace: what is drawn where three dimensions cannot be |
| `[selected]` | `string[]` | 3D trace: the ids drawn larger |
| `[gl]` | `boolean` | 3D trace: force the drawing on or off |
| `[segments]` | `(Array&lt;{name: string, from: number, to: number}&gt;\|{values: string[], tones: Object&lt;string, string&gt;})` | segmented: the named parts of the axis |
| `[thresholds]` | `Array&lt;{value: number, label: string, tone: string}&gt;` | segmented: lines across the value axis |
| `[labelTop]` | `{field: string, n: number}` | segmented: the top n points labelled by a field |
| `[surface]` | `{cell: number[], field: string}` | segmented: a surface of values under the points |
| `[place]` | `string` | map: the field holding the place's code |
| `[level]` | `string` | map: the level drawn (world, or a country's ISO alpha-3) |
| `[drill]` | `string` | map: what a double-click opens (regions) |
| `[metrics]` | `Array&lt;{field: string, title: string, format: (string\|import('../../drishti-values/src/drishti_index.js').NumberOptions)}&gt;` | map: the figures a reader can switch between |
| `[bubbles]` | `(string\|{field: string, lon: string, lat: string, label: string, title: string})` | map: bubbles sized by a field (at a place, or at lon and lat) |
| `[flows]` | `{from: string, to: string, value: string, title: string, rows: Object[]}` | map: lines between two places sized by a figure |
| `[disclaimer]` | `(boolean\|string)` | map: the words on borders (true: the standard words) |
| `[layers]` | `ChartSpec[]` | layer: specs drawn over one another |

### `ChartTheme` : `Object`

The chart's theme: a VisualTheme (drishti-core) with the chart's sizes.

| Name | Type | Meaning |
|---|---|---|
| `dark` | `boolean` | true when the page's theme is dark |
| `tokens` | `Object&lt;string, string&gt;` | the token values by name without --d- (ink, muted, link ...) |
| `palette` | `string[]` | the categorical colours, in order |
| `density` | `string` | the density the sizes below belong to |
| `size` | `{font: number, pad: number, symbol: number, line: number, title: number}` | the text, padding, point, line and title sizes in pixels at this density |
| `tones` | `Object&lt;string, string&gt;` | good, bad, warn, accent, link, pos, neg, muted, faint, ink |
| `sequential` | `string[]` | five colours from faint to strong |
| `diverging` | `string[]` | five colours, negative to positive through the ground |
| `nodata` | `string` | the colour of a place or cell with no figure |

### `HeatTrack` : `Object`

A track of a heatmap: a strip of cells on one axis's members.

| Name | Type | Meaning |
|---|---|---|
| `[axis='x']` | `('x'\|'y')` | x: a strip above the heatmap per column; y: a strip at its right per row |
| `title` | `string` | the track's name (its label and its column in the data table) |
| `[values]` | `Object&lt;string, *&gt;` | the value of each member (the member as text) |
| `[field]` | `string` | else the value of a member is this field of the first row of that member |
| `[type]` | `('category'\|'value')` | default: value when every value is a number |
| `[tones]` | `Object&lt;string, string&gt;` | a category's tone (good, bad, warn, accent, link, muted ...) or colour |
| `[scale='sequential']` | `('sequential'\|'diverging')` | a number's ramp |
| `[mid=0]` | `number` | the middle of a diverging ramp |
| `[min]` | `number` | the ramp's low end (default: the smallest value) |
| `[max]` | `number` | the ramp's high end (default: the largest value) |

### `ChartOptions` : `Object`

The options of a chart (the spec says what to draw; these say how it lives in its page).

| Name | Type | Meaning |
|---|---|---|
| `[mode='card']` | `('card'\|'studio')` | 'card' is the chart alone; 'studio' adds the choosing of kind and fields |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` | how tight the text, points and padding are |
| `[explain]` | `function(Object): Promise&lt;*&gt;` | the Explain hook (the grid's): a mark's context ({kind, title, series, field, value, category, rows, ids}) to an ExplainResult, words or an element |
| `[link]` | `{channel: string, bus: Object}` | linked selection: the bus (default drishti-core's) and the channel a grid shares; also coordinator (a drishti-linked LinkCoordinator: the selection then goes to its selectIds, channel = group) and id (the chart's panel id on it) |
| `[fetch]` | `function(string): Promise&lt;Object&gt;` | reads a spec's data.source (default: fetch, same origin, JSON) |
| `[echarts]` | `Object` | the engine (default window.echarts) |
| `[mapsBase]` | `string` | the folder of the map shapes (default: vendor/echarts/maps/ beside the elements folder the core bundle was loaded from; else required) |
| `[placeData]` | `function(string): Promise&lt;Object[]&gt;` | a map's rows of a level (a country's ISO alpha-3) when it is drilled |
| `[samples]` | `Object&lt;string, import('./drishti_chart-spec.js').ChartSpec&gt;` | the studio's spec of each kind |
| `[mapMode='ranking']` | `('ranking'\|'table')` | a map's mode (A or B) |
| `[download]` | `function(string, (string\|Blob), string): void` | where exports go (default: a download) |
| `[height]` | `number` | the drawing's height in pixels (default 300; a map 440) |
| `[asOf]` | `string` | the data's date, for the status line |
| `[notices]` | `Array&lt;{id: string, text: string, tone: ?string}&gt;` | facts about the whole chart ("partial data"), one status line under the title; each is announced once (tone ok is good); setNotices changes them |

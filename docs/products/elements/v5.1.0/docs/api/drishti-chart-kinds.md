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

# drishti-chart-kinds

The other kinds of the chart: part-to-whole and flow (pie, donut, gauge, treemap, sankey), distribution (radar, violin, ridgeline, curve, density), sequence and generic (lollipop, the 3D trace, segmented, matrix) and the calendar heatmap

Bundle `elements/drishti-chart-kinds/drishti_chart_kinds.js`, global `Drishti.elements.chart_kinds`, declarations `elements/drishti-chart-kinds/drishti-chart-kinds.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 37,238 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-chart-core`](drishti-chart-core.md) |

## drishti_chart-kinds2.js

### `buildPie(spec, rows, env)`

Pie and donut: a value per category (summed), the largest first unless the spec keeps its order; small slices beyond top folded into "Other".

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | category, value, top (default 12), sort (false: as given) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildGauge(spec, rows, env)`

Gauge: one figure against its range, with bands in tones (a limit's green, amber and red).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | value ({field} of the first row, or {value}), min, max, bands [{to, tone}], format |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildTreemap(spec, rows, env)`

Treemap: a value nested by levels of fields (desk, then book), each top-level member in its palette colour.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | levels (fields, outermost first) or category, value |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildSankey(spec, rows, env)`

Sankey: flows from a source to a target with a value (the links summed), nodes in palette colours.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | source, target, value (fields) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `registerOtherKinds()`

Registers the kinds of this module (the library's entry calls it once).

Returns `void`.

## drishti_chart-kinds4.js

### `buildLollipop(spec, rows, env)`

Lollipop: a stem and a head at each position; the head's colour a category or a number.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x (position), y (height), colour ({field, tones} or {field, scale, mid, legend: [{name, value}]: the keys of a number}), length (the axis's end), bands [{name, from, to}] |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildTrace3d(spec, rows, env)`

A 3D trace: points joined in order, coloured by a figure; flat (x against y) where three dimensions cannot be drawn.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x, y, z, order (the field the points are joined by), colour, id, turn, fallback ('flat', the default: x against y; 'table': the data table shown where three dimensions cannot be drawn), selected (ids drawn larger; the card's selection does it too), gl (true or false forces the drawing; default canDraw3d) |
| `rows` | `Object[]` |  |
| `env` | `Object` | {theme, fmt, still: reduced motion} |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildSegmented(spec, rows, env)`

Segmented scatter: one long axis of named segments, threshold lines, the points past the first threshold in its tone, top labels.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x, y, segments ([{name, from, to}] or {values, tones}), thresholds ([{value, label, tone}]: the first colours the points at or above it), labelTop ({field, n}) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildMatrix(spec, rows, env)`

Matrix: category cells in the given order of rows and columns, every column kept, tracks, the overview strip past 150 columns.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x ({field, domain, labels}), y ({field, domain}), value ({field, tones, order, title}), tracks, zoom |
| `rows` | `Object[]` | the non-empty cells |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `canDraw3d(root)`

Whether three dimensions can be drawn here: ECharts GL loaded and WebGL on.

| Parameter | Type | Meaning |
|---|---|---|
| `[root]` | `Object` | the window |

Returns `boolean`.

### `ensure3d()`

Loads the vendored ECharts GL once (vendor/echarts-gl/); resolves either way (a trace3d is drawn flat without it).

Returns `Promise&lt;boolean&gt;`: whether three dimensions can be drawn.

### `registerSequenceKinds()`

Registers lollipop, trace3d, segmented and matrix.

Returns `void`.

## drishti_chart-kinds3.js

### `kernelDensity(values, o)`

A Gaussian kernel density estimate of numbers on a grid of points (Silverman's rule of thumb for the bandwidth unless given).

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `number[]` |  |
| `[o]` | `{points: number, bandwidth: number, extent: number[]}` | points default 48 |

Returns `Array&lt;{x: number, d: number}&gt;`: the density at each point (d at most 1 after scaling by the peak).

### `tenorDays(label)`

Days a tenor label stands for (ON, 1W, 3M, 10Y, a bare number of days) so a curve's points sit in order; unknown labels go last.

| Parameter | Type | Meaning |
|---|---|---|
| `label` | `string` |  |

Returns `number`.

### `buildRadar(spec, rows, env)`

Radar: one polygon per series over the members of an axes field (the profile of a desk over risk classes).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | axes (the field naming each spoke), value, series ({by}), max |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildViolin(spec, rows, env)`

Violin: the density of a value per category, mirrored about the category's centre.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | category, value, points (default 48), order |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildRidgeline(spec, rows, env)`

Ridgeline: the densities of a value per category stacked, one row each, overlapping slightly.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | category, value, points (default 48), overlap (default 1.6 rows), order |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildCurve(spec, rows, env)`

Curve (term structure): points ordered by tenor (ON, 1W, 3M, 2Y ...), one line per curve (a date, a scenario) to compare.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x (the tenor field), y (the rate), series ({by}: curves to compare) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `buildDensity(spec, rows, env)`

Density: counts in bins as squares or hexagons on two value axes, in a sequential scale. The bins are the server's (x, y the bin centres, value the count); this draws them and never bins the points.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x, y (bin centres), value (the count), shape ('square' or 'hex'), cell ({x, y}: the bin size, default the least step) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### `registerDistributionKinds()`

Registers the kinds of this module (the library's entry calls it once).

Returns `void`.

## drishti_chart-calendar.js

### `buildCalendar(spec, rows, env)`

Calendar: a value per date.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x (the date field), value (the measure field), scale ({type: 'diverging', mid}), title |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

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

# drishti-chart-maps

The chart's map kind and its view: a choropleth of the world, then a country's first-level regions, with the ranking and table modes, the breadcrumb, the drill and Explain on a place

Bundle `elements/drishti-chart-maps/drishti_chart_maps.js`, global `Drishti.elements.chart_maps`, declarations `elements/drishti-chart-maps/drishti-chart-maps.d.ts`; layer 5, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 37,108 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-inputs-core`](drishti-inputs-core.md), [`drishti-chart-core`](drishti-chart-core.md), [`drishti-maps`](drishti-maps.md) |

## drishti_chart-map.js

### `mapMetrics(spec)`

The metrics a map offers (its picker): the spec's metrics, or its value alone.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |

Returns `Array&lt;{field: string, title: string, format: *}&gt;`.

### `placeValues(spec, rows, geo, metric)`

Each place's value on a level: the rows matched to places (by the place field: an ISO code or a name) and summed per place; places without a figure keep null (no data); rows that match no place are counted.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `rows` | `Object[]` |  |
| `geo` | `import('./drishti_chart-geo.js').RegionGeo` |  |
| `metric` | `{field: string}` |  |

Returns `{places: Array&lt;{code: string, name: string, point: boolean, v: ?number, r: number[], ids: string[]}&gt;, unmatched: number}`.

### `mapScale(places, th, scale)`

The choropleth's scale: quantile classes (each with its range, colour and count of places, and the no-data count) or a continuous ramp; colourOf gives a value's colour, classOf its class.

| Parameter | Type | Meaning |
|---|---|---|
| `places` | `Array&lt;{v: ?number}&gt;` |  |
| `th` | `Object` | the chart theme |
| `[scale]` | `{type: ('quantile'\|'continuous'), classes: number}` |  |

Returns `{type: string, classes: Array&lt;{from: number, to: number, colour: string, count: number}&gt;, nodata: number, min: ?number, max: ?number, colourOf: function(?number): ?string, classOf: function(?number): number}`.

### `ranking(places, n)`

The top places by value (largest first), with their share of the level's total.

| Parameter | Type | Meaning |
|---|---|---|
| `places` | `Array&lt;{code: string, name: string, v: ?number}&gt;` |  |
| `[n=10]` | `number` |  |

Returns `Array&lt;{code: string, name: string, v: number, share: number, rank: number}&gt;`.

### `buildMap(spec, rows, geo, env)`

The map as the engine draws it, with what the view shows around it.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | normalised |
| `rows` | `Object[]` |  |
| `geo` | `import('./drishti_chart-geo.js').RegionGeo` | projected shapes of the level |
| `env` | `{theme: Object, mapName: string, metric: Object, highlight: ?number, selected: string[], hatch: *, width: number, height: number}` | mapName: the name the shapes are registered under; highlight: a legend class to keep bright; selected: place codes outlined; hatch: the no-data fill (a pattern; default the theme's no-data colour); width and height: the drawing's size in pixels (the view fits the level to it) |

Returns `Object} {option, places, scale, ranking, table, summary, unmatched, legend`.

### `registerMapKind()`

Registers the map kind: its build needs the shapes, so the view draws it (drishti_map-view.js); the registry lists it for the studio and the spec's checks.

Returns `void`.

## drishti_map-view.js

### `MAP_MODES`

A map's modes: ranking (the default) and table .

### `geoLoader(base, fetchJson)`

The shared loader of a maps folder (one per folder in a page: every map of the page shares its cache).

| Parameter | Type | Meaning |
|---|---|---|
| `base` | `string` |  |
| `[fetchJson]` | `function(string): Promise&lt;Object&gt;` |  |

Returns `Object`.

### class `MapView`

The map's view inside a Chart: the level, its shapes and rows, the legend, ranking, table, breadcrumb and drill.

#### `new MapView(chart)`

| Parameter | Type | Meaning |
|---|---|---|
| `chart` | `Object` | the Chart it draws in |

#### `MapView.remount()`

Attaches to the card again (after the chart's mode changed): the breadcrumb, the metric picker, the side column or the table, events.

Returns `MapView`.

#### `MapView.metric()`

The metric shown (the picker's).

Returns `Object`.

#### `MapView.load()`

Loads the spec's level (the world, or a country's regions) and draws it.

Returns `Promise&lt;void&gt;`.

#### `MapView.drill(iso3)`

Opens a country's first-level regions (loaded once, then from the cache).

| Parameter | Type | Meaning |
|---|---|---|
| `iso3` | `string` |  |

Returns `Promise&lt;void&gt;`.

#### `MapView.say(text)`

A short message at the card's foot (a drill's regions loaded, a country without a regions file).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

#### `MapView.back()`

Back to the world.

Returns `Promise&lt;void&gt;`.

#### `MapView.activate(code)`

Opens a place one level down: a continent its sub-regions, a sub-region its countries, a country its first-level regions.

| Parameter | Type | Meaning |
|---|---|---|
| `code` | `string` | the place's code |

Returns `?Promise&lt;void&gt;`.

#### `MapView.draw()`

Draws the level: the map, the legend, the ranking or the table, the breadcrumb and the status line.

Returns `void`.

#### `MapView.pick(code, o)`

Selects a place: its figure in the side column or card, its rows to a linked grid.

| Parameter | Type | Meaning |
|---|---|---|
| `code` | `string` |  |
| `[o]` | `{explain: boolean}` |  |

Returns `void`.

#### `MapView.setMode(mode)`

Switches the mode: ranking  or table .

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('ranking'\|'table')` |  |

Returns `void`.

#### `MapView.table()`

The table of places (the CSV export).

Returns `{columns: Object[], rows: Array&lt;Array&lt;*&gt;&gt;}`.

#### `MapView.svgOption()`

What the SVG export changes: the hatching (a canvas pattern) drawn as the plain no-data colour.

Returns `Object`.

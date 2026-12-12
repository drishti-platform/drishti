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

# drishti-chart-panels

The painter's charts: what a ViewModel chart panel draws with (the option of each panel kind, its tokens, compact formats and tooltips, and PanelCharts over the page's or the host's ECharts)

Bundle `elements/drishti-chart-panels/drishti_chart_panels.js`, global `Drishti.elements.chart_panels`, declarations `elements/drishti-chart-panels/drishti-chart-panels.d.ts`; layer 3, stability stable, since 3.7.0, bundle 39,737 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md) |

## drishti_chart-panels.js

### `PANEL_KINDS`

The panel kinds drawn with the engine.

### `elementTooltips(option)`

Makes every tooltip of a chart option an element built with the DOM: the engine writes a markup string with style attributes, which a strict content security policy (no 'unsafe-inline' for styles) blocks. A formatter's markup string is parsed inertly with its style attributes dropped; with no formatter, a heading and one line per series with its swatch (set through the DOM's style object).

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | the engine's option (changed and returned) |

Returns `Object`.

### `escapeTip(s)`

Text made safe for a tooltip (the engine writes tooltips as markup).

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `*` |  |

Returns `string`.

### `panelCompact(v)`

An axis tick as the console's charts write it: 1.75m, 250k, −1.2bn (at most two decimals for bn, none past 100m, one for k, two below 10,000; never grouped, as the console never groups a tick; trailing zeros dropped).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |

Returns `string`.

### `panelLineCompact(v)`

The line and area charts' own ticks (the console's view.js): fixed decimals (2.0bn, 1.5m, 250k, 12.5k), a plain minus, and at most two decimals below 10,000.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |

Returns `string`.

### `panelTokens(el)`

The theme's colours as the console names them (--d-ink, --d-link, ...) and its mono font, read from an element of the view.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `Element` |  |

Returns `Object&lt;string, string&gt;`: ink, muted, faint, border, link, accent, neg, pos, ok, warn, bad, surface, bg-2, mono.

### `labelFit(steps, size)`

Where a waterfall's step labels go: flat above the bars, turned up, or none, from the step count and the chart's size.

| Parameter | Type | Meaning |
|---|---|---|
| `steps` | `Array&lt;{text: string}&gt;` |  |
| `[size]` | `{width: number, height: number}` |  |

Returns `{mode: ('flat'\|'up'\|'none'), top: number}`.

### `panelOption(kind, data, tokens, size, view)`

A panel's chart option: the console's, from the panel's data and the theme's tokens (panelTokens).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` | one of PANEL_KINDS but map and graph (line, area, waterfall, histogram, scatter, candlestick, donut, surface; a graph panel is drishti-graph's: PanelCharts hands it over) |
| `data` | `Object` | the panel's data |
| `tokens` | `Object&lt;string, string&gt;` | panelTokens of the view |
| `[size]` | `{width: number, height: number}` | the drawing's size (the waterfall's labels use it) |
| `[view]` | `('heatmap'\|'3d')` | the surface's view (default heatmap) |

Returns `Object`: the engine's option.

## drishti_chart-panel-draw.js

### `drawMap(E, G, el, d, t, onLink, chartsOut)`

Draws a map panel with a map helper; resolves with its clickable places and its note.

| Parameter | Type | Meaning |
|---|---|---|
| `E` | `Object` | the engine (echarts) |
| `G` | `Object` | the map helper (world, region, find, option, codeOf): drishti-chart's geo part (createGeoHelper) or a host's own |
| `el` | `HTMLElement` | the chart's container |
| `d` | `Object` | the map panel's data (mode, region, highlight, shade, link, unit; contract 1.1: points, drawn as the helper's bubbles) |
| `t` | `Object&lt;string, string&gt;` | panelTokens of the view |
| `onLink` | `function(Object): void` | a clicked place that names an entity ({kind, id}) |
| `chartsOut` | `Object[]` | the engine instances drawn (the map's is added) |

Returns `Promise&lt;?{places: Array&lt;{name: string, link: Object, text: string}&gt;, note: string}&gt;`: null when a later draw replaced this one.

### class `PanelCharts`

The panel charts of one rendered view (a shadow root or an element): draw, redraw after a theme change, dispose.

#### `static PanelCharts.state(el)`

Whether a chart container is drawn, still animating, or not drawn yet (a page's settled signal asks; the engine is the page's).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |

Returns `('drawn'\|'animating'\|'none')`.

#### `new PanelCharts(root, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `(ShadowRoot\|Element)` | where the view is drawn |
| `o` | `PanelChartsOptions` |  |

#### `PanelCharts.draw(scope)`

Draws every chart container in a scope (the whole view by default, or one panel a live frame replaced).

| Parameter | Type | Meaning |
|---|---|---|
| `[scope]` | `(ShadowRoot\|Element)` |  |

Returns `Promise&lt;void&gt;`.

#### `PanelCharts.redraw()`

Draws every chart again (a theme change: the colours are read anew).

Returns `Promise&lt;void&gt;`.

#### `PanelCharts.update(el)`

Moves a drawn chart to its container's new data without drawing it anew (a live panel's next point): the option is merged.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | a chart container of this view |

Returns `Promise&lt;void&gt;`.

#### `PanelCharts.instances()`

The engine instances drawn now (tests read their options).

Returns `Object[]`.

#### `PanelCharts.dispose()`

Stops listening and disposes of every chart.

Returns `void`.

### `pointOf(kind, d, p)`

The mark a click on a panel chart chose, when it carries its row (contract 1.2 ev): a line's or an area's point (the series' ev beside x, else the chart's), a surface's cell (its ev), else the record the option item holds (a point, a step, a candle, an event).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `d` | `Object` | the panel's data |
| `p` | `Object` | the engine's click (seriesIndex, dataIndex, data) |

Returns `?{ev: string, series: (string\|undefined), set: (Object\|undefined)}`.

## Types of drishti-chart-panels

### `PanelChartsOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `engine` | `function(): Promise&lt;Object&gt;` | loads the engine (ECharts) and resolves with it (the host's loader: its own policy for scripts) |
| `[gl]` | `function(): Promise&lt;void&gt;` | loads ECharts GL (the surface in 3D); without it a 3D surface is drawn as its heatmap |
| `[geo]` | `function(): Promise&lt;Object&gt;` | resolves with the map helper (loadPart('drishti-chart', 'geo').then((P) =&gt; P.geoHelper()), or a host's own of the same shape); without it a map says it did not load |
| `[graph]` | `function(): Promise&lt;Object&gt;` | loads drishti-graph and resolves with its API (drawGraphPanel draws a graph panel); without it a graph panel says it did not load |
| `[onLink]` | `function(Object, HTMLElement): void` | a point, a node or a place that names an entity was clicked ({kind, id}, the container) |
| `[onPoint]` | `function(Object, HTMLElement): void` | a mark that carries its row was clicked ({ev, series?, set?}, the container; contract 1.2) |
| `[onPlaces]` | `function(HTMLElement, Array&lt;{name: string, link: Object, text: string}&gt;, string): void` | a map's clickable places and its note, for the host to list |
| `[selector='[data-r-chart]` | `string` | '] the chart containers |
| `[specOf]` | `function(HTMLElement): ?{kind: string, data: Object}` | a container's kind and data (default el.__drishti) |
| `[tokensFrom]` | `function(): Element` | the element the colour tokens are read from (default the root's .view, its host, or the page) |
| `[attr='data-r-chart']` | `string` | the attribute that marks a container still to draw (taken off one that cannot be drawn) |
| `[relayout=false]` | `boolean` | a change of size draws again (the waterfall's labels are fitted to the width), not only resizes |

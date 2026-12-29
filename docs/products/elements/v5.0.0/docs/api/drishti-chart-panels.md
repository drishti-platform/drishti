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

Bundle `elements/drishti-chart-panels/drishti_chart_panels.js`, global `Drishti.elements.chart_panels`, declarations `elements/drishti-chart-panels/drishti-chart-panels.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 32,486 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md) |
| Asks the registry for (needs) | `chart.map` |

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

### `panelOption(kind, data, tokens, size, view)`

A panel's chart option: the console's, from the panel's data and the theme's tokens (panelTokens).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` | one of PANEL_KINDS but map, graph and the kinds of VIA_REPORT (A9a: a donut, treemap, ... is drawn by drishti-chart-report's reportOption from panelVisualOf; here: line, area, candlestick, surface; a graph panel is drishti-graph's: PanelCharts hands it over) |
| `data` | `Object` | the panel's data |
| `tokens` | `Object&lt;string, string&gt;` | panelTokens of the view |
| `[size]` | `{width: number, height: number}` | the drawing's size (the waterfall's labels use it) |
| `[view]` | `('heatmap'\|'3d')` | the surface's view (default heatmap) |

Returns `Object`: the engine's option.

## drishti_chart-panel-draw.js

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

The mark a click on a panel chart chose, when it carries its row (contract 1.2 ev): a surface's cell (its ev), else the record the option item holds (a point, a step, a candle, an event).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `d` | `Object` | the panel's data |
| `p` | `Object` | the engine's click (seriesIndex, dataIndex, data) |

Returns `?{ev: string, series: (string\|undefined), set: (Object\|undefined)}`.

## drishti_chart-panels-visual.js

### `VIA_REPORT`

The panel kinds drawn by the report part (the others are PanelCharts' own: candlestick, graph, surface).

### `labelFit(steps, size)`

Where a waterfall's step labels go: flat above the bars, turned up, or none, from the step count and the chart's size.

| Parameter | Type | Meaning |
|---|---|---|
| `steps` | `Array&lt;{text: string}&gt;` |  |
| `[size]` | `{width: number, height: number}` |  |

Returns `{mode: ('flat'\|'up'\|'none'), top: number}`.

### `panelVisualOf(kind, data, env)`

The visual and the answer of a console panel kind, for the report part's reportOption.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` | one of VIA_REPORT |
| `data` | `Object` | the panel's data |
| `[env]` | `Object` | panelReportEnv of the view (a waterfall's colours and the size its labels are fitted to) |

Returns `{spec: Object, res: Object, evs: Array&lt;Object&gt;}} evs: per mark, in the order of the answer's rows, {name, at, s?, i?, ev?, set?, link?`.

### `panelReportEnv(t, size, kind)`

The report part's adapter for a console panel: the view's colour tokens, palette and number words (the panel's figures are the server's text or the compact tick).

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `Object&lt;string, string&gt;` | panelTokens of the view |
| `[size]` | `{width: number, height: number}` | the drawing's size (a waterfall's labels are fitted to it) |
| `[kind]` | `string` | the panel kind (a line's and an area's ticks are the console's own: fixed decimals) |

Returns `Object`: ReportEnv.

## Types of drishti-chart-panels

### `PanelChartsOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `engine` | `function(): Promise&lt;Object&gt;` | loads the engine (ECharts) and resolves with it (the host's loader: its own policy for scripts) |
| `[gl]` | `function(): Promise&lt;void&gt;` | loads ECharts GL (the surface in 3D); without it a 3D surface is drawn as its heatmap |
| `[geo]` | `function(): Promise&lt;Object&gt;` | resolves with the map helper (load('drishti-maps').then((P) =&gt; P.geoHelper()), or a host's own of the same shape); without it a map says it did not load |
| `[graph]` | `function(): Promise&lt;Object&gt;` | loads drishti-graph and resolves with its API (drawGraphPanel draws a graph panel); without it a graph panel says it did not load |
| `[report]` | `function(): Promise&lt;Object&gt;` | loads drishti-chart-report and resolves with its API (reportOption draws the panel kinds of VIA_REPORT: one option builder for a console panel and a report visual); without it such a panel says it did not load |
| `[onLink]` | `function(Object, HTMLElement): void` | a point, a node or a place that names an entity was clicked ({kind, id}, the container) |
| `[onPoint]` | `function(Object, HTMLElement): void` | a mark that carries its row was clicked ({ev, series?, set?}, the container; contract 1.2) |
| `[interactOf]` | `function(HTMLElement): ?Object` | a container's panel's interact mapping ({as, by}); a map with `by` reports the place a click picks through onPoint |
| `[onPlaces]` | `function(HTMLElement, Array&lt;{name: string, link: Object, text: string}&gt;, string): void` | a map's clickable places and its note, for the host to list |
| `[selector='[data-r-chart]` | `string` | '] the chart containers |
| `[specOf]` | `function(HTMLElement): ?{kind: string, data: Object}` | a container's kind and data (default el.__drishti) |
| `[tokensFrom]` | `function(): Element` | the element the colour tokens are read from (default the root's .view, its host, or the page) |
| `[attr='data-r-chart']` | `string` | the attribute that marks a container still to draw (taken off one that cannot be drawn) |
| `[relayout=false]` | `boolean` | a change of size draws again (the waterfall's labels are fitted to the width), not only resizes |

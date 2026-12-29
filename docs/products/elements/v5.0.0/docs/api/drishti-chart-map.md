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

# drishti-chart-map

The painter's map panel, moved out of the chart panels: drawMap draws a map panel with a map helper (world and region modes, shading, links, bubbles, drill with a crumb back to the world); a lazy part loaded by the first map panel

Bundle `elements/drishti-chart-map/drishti_chart_map.js`, global `Drishti.elements.chart_map`, declarations `elements/drishti-chart-map/drishti-chart-map.d.ts`; layer 4, stability [internal](../POLICY.md#stability-tiers), since 4.0.2, bundle 8,651 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-chart-panels`](drishti-chart-panels.md) |
| Asks the registry for (needs) | `chart.map` |
| Provides | `chart.map`: `draw` |

## drishti_chart-map.js

### `drawMap(E, G, el, d, t, onLink, chartsOut, pick)`

Draws a map panel with a map helper; resolves with its clickable places and its note.

| Parameter | Type | Meaning |
|---|---|---|
| `E` | `Object` | the engine (echarts) |
| `G` | `Object` | the map helper (world, region, find, option, codeOf): drishti-chart's geo part (createGeoHelper) or a host's own |
| `el` | `HTMLElement` | the chart's container |
| `d` | `Object` | the map panel's data (mode, region, highlight, shade, link, unit; contract 1.1: points, drawn as the helper's bubbles; contract 1.8: drill, a click on a shaded country zooms the map to that country's regions and a crumb leads back to the world; the painter asks and works out nothing) |
| `t` | `Object&lt;string, string&gt;` | panelTokens of the view |
| `onLink` | `function(Object): void` | a clicked place that names an entity ({kind, id}) |
| `chartsOut` | `Object[]` | the engine instances drawn (the map's is added) |
| `[pick]` | `?{ia: ?Object, emit: function(Object): void}` | given when the panel has an interact mapping: a click on a shaded place reports the point (when the mapping has by), before any drill |

Returns `Promise&lt;?{places: Array&lt;{name: string, link: Object, text: string}&gt;, note: string}&gt;`: null when a later draw replaced this one.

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

# drishti-chart-map-zoom

The map's drill and pick, moved out of drishti-chart-map: the crumb back to the world, the shading of a zoomed country's regions (ISO 3166-2 items of the shade), and the report of a clicked place (interact.by); a lazy part loaded by the first map that says drill or interact.by

Bundle `elements/drishti-chart-map-zoom/drishti_chart_map_zoom.js`, global `Drishti.elements.chart_map_zoom`, declarations `elements/drishti-chart-map-zoom/drishti-chart-map-zoom.d.ts`; layer 1, stability [internal](../POLICY.md#stability-tiers), since 4.0.2, bundle 4,177 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |
| Provides | `chart.map`: `zoom` |

## drishti_chart-map-zoom.js

### `mapCrumb(el, zoom)`

The crumb of a map that drills (Rachana 1.8, SPEC 2.16.2): "World &gt; Australia" with the world a button, only while the map is zoomed to a country.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the map's container (the crumb sits before it) |
| `zoom` | `?{name: string, back: function(): void}` | the country zoomed to, {} when the map drills but shows the world, null when it does not drill |

Returns `void`.

### `regionShade(shade, geo)`

The shade of a map zoomed to a country: the items whose ISO 3166-2 code is a region of it (SPEC 2.16.2), or null when there is none (zoomed means unshaded, as before).

| Parameter | Type | Meaning |
|---|---|---|
| `shade` | `?Object` | the view's shade |
| `geo` | `Object` | the country's regions (by.code) |

Returns `?Object`.

### `pickPlace(pl, code)`

A click on a place: when the panel's interact names a field to filter by (as other than none) and the place is shaded, the painter's point event is given ({field: by[0], value: the place's code, label: its name}) before any drill.

| Parameter | Type | Meaning |
|---|---|---|
| `pl` | `Object` | the map's places ({pick: {ia, emit}, shaded, nameOf}) |
| `code` | `?string` | the clicked place |

Returns `void`.

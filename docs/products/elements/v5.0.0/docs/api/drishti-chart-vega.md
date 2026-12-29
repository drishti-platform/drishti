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

# drishti-chart-vega

Vega-Lite translated into the chart's spec: fromVegaLite, what it refuses, and the alternative it offers

Bundle `elements/drishti-chart-vega/drishti_chart_vega.js`, global `Drishti.elements.chart_vega`, declarations `elements/drishti-chart-vega/drishti-chart-vega.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 20,113 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-values`](drishti-values.md), [`drishti-chart-core`](drishti-chart-core.md) |

## drishti_chart-vega.js

### `colourTone(c)`

A colour as the tone people meant: red is bad, green good, orange or amber accent, grey muted, anything else link.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `string` | a CSS colour (hex or a name) |

Returns `string`.

### `d3Format(f)`

A d3 number format as drishti-core's named format (or a format object): ",.0f" amount0, ",.2f" amount2, ".0%" pct0, ".2%" pct2, "~s" and ".2s" compact, "$,.0f" amount0; null when there is no near match.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `string` |  |

Returns `*`.

### `fromVegaLite(vl, o)`

A Vega-Lite specification as a drishti-chart spec, with every part that did not translate.

| Parameter | Type | Meaning |
|---|---|---|
| `vl` | `Object` | the Vega-Lite specification (data inline; a url is refused) |
| `[o]` | `{rows: Object[], title: string}` | rows: the data when the specification has none (a BI visual's own rows) |

Returns `{spec: ?Object, unsupported: string[], refused: ?string}`: refused: why nothing is drawn (a url, nothing to draw, or the features that do not translate, each with what to use instead); a spec is only given when the whole specification translated.

### `vegaLiteAlternative(path)`

What to use instead of an unsupported Vega-Lite feature, from its path in the specification.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` | a path fromVegaLite listed ("$.facet", "$.layer[1].encoding.text", "$.transform[0]", "$.mark (text)") |

Returns `string`: the alternative, in words.

### `vegaLiteRefusal(unsupported)`

The sentence a refused specification shows: each unsupported feature with what to use instead.

| Parameter | Type | Meaning |
|---|---|---|
| `unsupported` | `string[]` | the paths fromVegaLite listed |

Returns `string`.

### `vegaLiteIn(host, vl, o)`

A Vega-Lite specification drawn in a host by drishti-chart, or refused there in words (each unsupported feature with what to use instead): never drawn wrong. The refusal is a status paragraph (class dc-refused, data-refused holding the unsupported paths).

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `vl` | `Object` | the Vega-Lite specification |
| `[o]` | `Object` | rows (the data when the specification has none), title, and chartIn's options |

Returns `{chart: ?Object, refused: ?string, unsupported: string[], spec: ?Object}`.

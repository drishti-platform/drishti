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

# drishti-visual

Small drawings and the canvas theme: tone and ramp colours, blend and fade, the sparkline, Explain's drawing, the figure tile and the formatter a spec's format names

Bundle `elements/drishti-visual/drishti_visual.js`, global `Drishti.elements.visual`, declarations `elements/drishti-visual/drishti-visual.d.ts`; layer 2, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 20,728 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md) |

## drishti_explain.js

### `sparkline(doc, values, limit, prefix)`

A small line of figures over time, as SVG (the colours are the style sheet's: .&lt;prefix&gt;-spark).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `values` | `number[]` |  |
| `[limit]` | `number` | a dashed line at the limit |
| `[prefix='dx']` | `string` | the class prefix of the component drawing it (dg: the grid, dc: the chart) |

Returns `SVGElement`.

### `renderExplain(el, st, mode, o)`

Draws an Explain state into its place: 'drawer' and 'card' one column, 'split' three panes (the explanation, the worst scenarios, the trend).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the place |
| `st` | `?ExplainState` | nothing yet: the hint of how to ask |
| `mode` | `('drawer'\|'card'\|'split')` |  |
| `[o]` | `{onClose: function(): void, explainable: boolean, prefix: string, hint: string}` | onClose: a close button; prefix: the component's class prefix (default dx); hint: the words shown before anything is asked |

Returns `void`.

## drishti_figure.js

### `deltaTone(d)`

The tone and direction a delta has, from its own fields or its number's sign.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `FigureDelta` |  |

Returns `{tone: string, direction: string}`.

### `figure(doc, o)`

Draws a figure tile.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `FigureOptions` |  |

Returns `HTMLElement`.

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

## drishti_visual.js

### `DENSITIES`

The densities every component shares (the grid's three), in the order a picker lists them.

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

### `visualTheme(o)`

The look every drawing component shares (the chart, the graph, the tree): the tokens it draws with, the categorical palette, the tones a spec names, the ramps of scales and the density.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{element: Element, theme: string, density: string, tokens: Object&lt;string, string&gt;}` | element: read the page's computed tokens on it; theme: read a theme of the table instead; tokens: given outright (tests) |

Returns `VisualTheme`.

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

## Types of drishti-visual

### `BulletOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `value` | `number` | the figure |
| `[limit]` | `number` | the limit, drawn as a marker; a figure above it is drawn over-limit |
| `[min=0]` | `number` | the scale's start |
| `[max]` | `number` | the scale's end (default: the largest of the figure, the limit and the last band, with room) |
| `[bands]` | `Array&lt;{to: number, tone: string}&gt;` | ranges behind the bar, by their upper end, in order (tone: ok, warn, bad, or none) |
| `[orientation='horizontal']` | `('horizontal'\|'vertical')` |  |
| `[label]` | `string` | what it measures ("VaR 99% 1d"), for the reader |
| `[format]` | `function(number): string` | how a figure is written in the label (default: String) |
| `[prefix='dc-bullet']` | `string` | the class prefix, to give a host its own look |

### `ExplainResult` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[title]` | `string` | what is explained ("VaR 99% 1d") |
| `[value]` | `string` | the figure as shown |
| `[scope]` | `string` | where it holds (the members, the date) |
| `[steps]` | `Array&lt;{label: string, value: string}&gt;` | how it was made, in order |
| `[parts]` | `Array&lt;{label: string, value: number, text: string}&gt;` | what it is made of (a bar each; a diversification part too) |
| `[partsTitle]` | `string` | the parts' heading ("Stand-alone by Book") |
| `[scenarios]` | `Array&lt;{label: string, value: string}&gt;` | the worst scenarios (the terminal's middle pane) |
| `[trend]` | `number[]` | the figure over time (the terminal's right pane) |
| `[limit]` | `number` | a limit drawn on the trend |
| `[links]` | `Array&lt;{label: string, href: string}&gt;` | where to go next |
| `[note]` | `string` | a last word (an approximation, a fallback) |

### `ExplainState` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `row` | `number` |  |
| `col` | `number` |  |
| `loading` | `boolean` |  |
| `result` | `?(ExplainResult\|string\|Node)` |  |
| `error` | `?Error` |  |

### `FigureDelta` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `value` | `(number\|string)` | the change ("+2.1", 2.1, "1.4%") |
| `[text]` | `string` | the change as shown, when value is not the words ("+2.1 bp") |
| `[label]` | `string` | against what ("prior day") |
| `[tone]` | `('good'\|'bad'\|'neutral')` | by default from the sign of a number: up good, down bad (goodWhen 'down' flips it) |
| `[direction]` | `('up'\|'down'\|'flat')` | by default from the sign |
| `[goodWhen='up']` | `('up'\|'down')` | which direction is good |

### `FigureOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `label` | `string` | what the figure is ("VaR 99% 1d") |
| `value` | `*` | the figure (text, a number already shown as text, or a restricted value) |
| `[unit]` | `string` | shown small after the value ("USD m") |
| `[delta]` | `FigureDelta` |  |
| `[spark]` | `number[]` | a trend, drawn as a sparkline |
| `[meter]` | `{value: number, limit: number, label: string}` | the figure against a limit, drawn as a native meter |
| `[visual]` | `(Node\|function(Document): Node)` | a visual the host draws (a bullet bar from drishti-chart) |
| `[notices]` | `Array&lt;{id: string, text: string, tone: string}&gt;` | the facts about the whole figure ("as of 10:04") |
| `[href]` | `string` | the tile is a link |
| `[onClick]` | `function(Event): void` | the tile is a button |
| `[id]` | `string` |  |

### `VisualTheme` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `dark` | `boolean` |  |
| `tokens` | `Object&lt;string, string&gt;` | the token values by name without --d- (ink, muted, link ...) |
| `palette` | `string[]` | the categorical colours, in order |
| `density` | `string` |  |
| `tones` | `Object&lt;string, string&gt;` | good, bad, warn, accent, link, pos, neg, muted, faint, ink |
| `sequential` | `string[]` | five colours from faint to strong |
| `diverging` | `string[]` | five colours, negative to positive through the ground |
| `nodata` | `string` |  |

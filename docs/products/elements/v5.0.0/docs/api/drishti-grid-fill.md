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

# drishti-grid-fill

The grid's fill handle: a range dragged on as a series (numbers by their step, dates by days) or copied, in four directions, and Ctrl+D and Ctrl+R, one undo step; a lazy part loaded by a grid whose fillHandle option is on

Bundle `elements/drishti-grid-fill/drishti_grid_fill.js`, global `Drishti.elements.grid_fill`, declarations `elements/drishti-grid-fill/drishti-grid-fill.d.ts`; layer 2, stability [stable](../POLICY.md#stability-tiers), since 4.0.0, bundle 13,307 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md) |
| Provides | `grid.fill`: `fill` |

## drishti_series.js

### `series(values, count)`

The values that continue a line of cells.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Array&lt;*&gt;` | the cells filled from, in the direction of the fill (the last one is nearest the new cells) |
| `count` | `number` | how many cells to make |

Returns `{kind: ('number'\|'date'\|'copy'), values: Array&lt;*&gt;}`: a masked source cell gives null (that target is left alone).

## drishti_fill.js

### `fillRange(model, range, dir, count)`

Fills a range further: its cells continue as a series (numbers by their step, dates by days) or repeat, over count more lines.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object` | the GridModel |
| `range` | `{r1: number, r2: number, c1: number, c2: number}` |  |
| `dir` | `('down'\|'up'\|'left'\|'right')` |  |
| `count` | `number` | lines to add |

Returns `Promise&lt;{transaction: ?Object, filled: number, skipped: number, problems: Array}&gt;`.

### `fillCopy(model, range, dir)`

Ctrl+D and Ctrl+R: the first row (down) or column (right) of the range copied through the rest of it.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object` |  |
| `range` | `{r1: number, r2: number, c1: number, c2: number}` |  |
| `dir` | `('down'\|'right')` |  |

Returns `Promise&lt;{transaction: ?Object, filled: number, skipped: number, problems: Array}&gt;`.

## drishti_fill-ui.js

### `attach(view)`

Puts the fill handle on a grid.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the Grid (drishti-grid-view) |

Returns `{place: function(): void, handle: Element}`.

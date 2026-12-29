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

# drishti-grid-detail

The grid's master-detail panels: a row's detail as a Node, a promise (loaded when the row opens) or a nested grid of the row's own rows, a fixed or automatic height, a panel kept while its row is open; a lazy part loaded when a row's detail is first opened

Bundle `elements/drishti-grid-detail/drishti_grid_detail.js`, global `Drishti.elements.grid_detail`, declarations `elements/drishti-grid-detail/drishti-grid-detail.d.ts`; layer 1, stability [stable](../POLICY.md#stability-tiers), since 4.0.0, bundle 7,685 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |
| Provides | `grid.detail`: `detail` |

## drishti_grid-detail.js

### `detailPanel(body, r, x, dt)`

The panel of an open row: the kept one, or a new one.

| Parameter | Type | Meaning |
|---|---|---|
| `body` | `Object` | the GridBody |
| `r` | `number` | the row's display index |
| `x` | `Object` | the row |
| `dt` | `Object` | the grid's detail option |

Returns `HTMLElement`.

### `dropDetail(body, r)`

Takes a row's panel down (a nested grid is destroyed).

| Parameter | Type | Meaning |
|---|---|---|
| `body` | `Object` |  |
| `r` | `number` |  |

Returns `void`.

### `detailHeight(dt, entry)`

The extra height a row's panel needs now.

| Parameter | Type | Meaning |
|---|---|---|
| `dt` | `Object` | the grid's detail option |
| `entry` | `?Object` | the panel's entry |

Returns `number`.

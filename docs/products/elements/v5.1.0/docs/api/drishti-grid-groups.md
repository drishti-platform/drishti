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

# drishti-grid-groups

The group display of a grouped grid: sticky group rows (the group rows above the first row in view, one per level, kept under the headings; the grid's own rows, no figure computed here), a lazy part loaded by a grid whose stickyGroups option is on

Bundle `elements/drishti-grid-groups/drishti_grid_groups.js`, global `Drishti.elements.grid_groups`, declarations `elements/drishti-grid-groups/drishti-grid-groups.d.ts`; layer 1, stability [stable](../POLICY.md#stability-tiers), since 4.0.0, bundle 3,224 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |
| Provides | `grid.band`: `groups` |

## drishti_sticky.js

### `stickyChain(model, first, limit)`

The group rows above a row that it sits in, outermost first.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `{rowAt: function(number): ?Object}` | a row model (or the grid model): rowAt(i) gives {kind, depth} |
| `first` | `number` | the display index of the row at the top of the body |
| `[limit]` | `number` | how far to look back (LOOK_BACK) |

Returns `number[]`: display indexes of the group rows, outermost first, every one before first; [] for a row at the top level or outside groups.

### `LOOK_BACK`

The most rows looked back over for one chain: a grid scrolled far into one huge group shows the chain found so far (and none when none is found).

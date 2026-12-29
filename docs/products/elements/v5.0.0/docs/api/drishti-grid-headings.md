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

# drishti-grid-headings

The grid's headings dragged and locked: a heading dragged to another place, into a pin zone at an edge (pin left, pin right) or onto the group well, locks (movable, fixedPlace, fixedPin), the keyboard (Alt+Shift+arrows, Home, End) and the group well above the grid; a lazy part loaded by a grid whose headingDrag or groupWell option is on

Bundle `elements/drishti-grid-headings/drishti_grid_headings.js`, global `Drishti.elements.grid_headings`, declarations `elements/drishti-grid-headings/drishti-grid-headings.d.ts`; layer 1, stability [stable](../POLICY.md#stability-tiers), since 4.0.0, bundle 17,150 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |
| Provides | `grid.headings`: `headings` |

## drishti_plan.js

### `planMove(cols, id, target, zone)`

The plan of a move: the new order of every column, and the pin the column gets.

| Parameter | Type | Meaning |
|---|---|---|
| `cols` | `Object[]` | every column, hidden ones too, in order |
| `id` | `string` | the dragged column |
| `target` | `?{id: string, after: boolean}` | the heading dropped on and which side of it (null: only the pin changes) |
| `zone` | `(string\|null\|undefined)` | 'left' \| 'right' \| null (unpinned) \| undefined (the pin is kept) |

Returns `{ok: boolean, why: ?string, order: ?string[], pin: (string\|null\|undefined), changed: boolean}`.

### `applyPlan(columns, id, plan)`

Does a plan: the pin, then the place, as the column model's own calls (each says it changed).

| Parameter | Type | Meaning |
|---|---|---|
| `columns` | `Object` | the grid's ColumnModel |
| `id` | `string` |  |
| `plan` | `{ok: boolean, order: string[], pin: (string\|null\|undefined)}` |  |

Returns `void`.

### `stepTarget(shown, id, dir)`

The heading a step along the shown columns leads to: the neighbour in the same pane (a step never crosses into another pane; pinning does that).

| Parameter | Type | Meaning |
|---|---|---|
| `shown` | `Object[]` | the shown columns in display order (ColumnModel.visible()) |
| `id` | `string` |  |
| `dir` | `number` | -1 or +1 |

Returns `?{id: string, after: boolean}`: null at the end of the pane.

### `canPick(col)`

Whether a heading may be picked up, and if not, why in words.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` | a normalized column |

Returns `{ok: boolean, why: ?string}`.

### `sortRank(sortModel, id)`

The sort badge's number for a column: its place in a sort of several columns (nothing for a sort of one).

| Parameter | Type | Meaning |
|---|---|---|
| `sortModel` | `Array&lt;{colId: string, sort: string}&gt;` |  |
| `id` | `string` |  |

Returns `?number`: 1-based, or null.

## drishti_headings-ui.js

### `attach(view)`

Puts the heading drag, the pin zones, the group well and the keys on a grid.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the Grid (drishti-grid-view) |

Returns `{well: ?Object, move: function(string, number): boolean, pin: function(string, ?string): boolean}`.

### `canGroup(m, id)`

Whether a column may be dropped on the group well, and if not, why in words.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` | the grid model |
| `id` | `string` |  |

Returns `{ok: boolean, why: ?string}`.

### `qualityDots(view, quality)`

Marks the headings of the columns whose data-quality checks failed with a dot; its tooltip and accessible name are the server's words for the column (`columnWords[col]`), else "Checks failed on this column". A summary without columns takes the dots away.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the Grid (drishti-grid-view) |
| `quality` | `?{columns: string[], columnWords: Object&lt;string, string&gt;}` | the data-quality summary of the answer (marks.quality) |

Returns `Object&lt;string, string&gt;`: column id -&gt; the words of its dot.

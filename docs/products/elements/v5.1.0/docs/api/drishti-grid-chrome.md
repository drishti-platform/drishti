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

# drishti-grid-chrome

The grid's chrome beyond the rows: a side panel (Columns with search, show, hide and pin, Filters in words, the host's own panes, autosize all, size to fit), status items, the host's items in the column and cell menus with submenus, overlays (loading, error, custom), tooltips of cells and headings and notes on cells, and the row drag (reorder, several rows, between grids, a drop zone, re-parent in a tree); a lazy part loaded by a grid whose sidePanel, statusItems, menuItems, cellNotes, overlay, rowDrag or a column tooltip is set

Bundle `elements/drishti-grid-chrome/drishti_grid_chrome.js`, global `Drishti.elements.grid_chrome`, declarations `elements/drishti-grid-chrome/drishti-grid-chrome.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 4.0.0, bundle 40,861 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-grid-model`](drishti-grid-model.md) |
| Provides | `grid.chrome`: `sidebar`, `extras`, `rowdrag` |

## drishti_fit.js

### `fitWidths(cols, available)`

The widths of columns that fill `available` px, each in proportion to its own width within its minWidth and maxWidth (a column that hits a limit gives its surplus or shortfall to the others).

| Parameter | Type | Meaning |
|---|---|---|
| `cols` | `Array&lt;{id: string, width: number, minWidth: ?number, maxWidth: ?number}&gt;` |  |
| `available` | `number` | px |

Returns `Object&lt;string, number&gt;`: the new width by column id (the same ids; nothing when there is no room to share).

### `sizeToFit(view)`

Sizes the shown columns to fill the grid's width (the columns that are not data, as the row numbers, keep theirs).

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the Grid |

Returns `{count: number, width: number}`: how many columns were set and the room they share.

## drishti_sidebar.js

### `attachSidebar(view)`

Puts the side panel on a grid.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the Grid |

Returns `{open: function(string): boolean, close: function(): void, toggle: function(string): void, isOpen: function(): ?string, el: ?Element, panes: string[]}`.

## drishti_rowdrag.js

### `attachRowDrag(view)`

Puts the row drag on a grid.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the Grid |

Returns `{move: function(string[], string, string): boolean, remove: function(string[]): number, group: string, accepts: function(): boolean}`.

## drishti_rowplan.js

### `planRowMove(order, moving, target, where)`

The order of the rows' ids after some of them move before or after another.

| Parameter | Type | Meaning |
|---|---|---|
| `order` | `string[]` | the ids in the source's order |
| `moving` | `string[]` | the ids that move (any order; they keep the order they have in `order`) |
| `target` | `string` | the id they land beside |
| `where` | `('before'\|'after')` |  |

Returns `?string[]`: the new order, or null when nothing would change (the target is itself moving, or an id is unknown).

### `planReparent(rows, getId, field, moving, target)`

Makes rows children of another (rows that name their parent): the moved rows get the target as their parent. A row never becomes a child of itself or of one of its own descendants.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` | every row |
| `getId` | `function(Object): string` |  |
| `field` | `string` | the field that names the parent |
| `moving` | `string[]` | ids |
| `target` | `?string` | the new parent's id; null or '' makes them top rows |

Returns `{ok: boolean, why: ?string, rows: ?Object[], changed: number}`: the rows with the moved ones copied and changed (the others are the same objects).

### `withDescendants(rows, getId, parentOf, ids)`

The ids of every row below some rows in a tree of rows that name their parent.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `getId` | `function(Object): string` |  |
| `parentOf` | `function(Object): *` | the parent's id of a row (empty for a top row) |
| `ids` | `string[]` |  |

Returns `Set&lt;string&gt;`: the ids given and all their descendants.

### `dropWhere(y, height, tree)`

Where a pointer is on a row: the top quarter is before it, the bottom quarter after it, the middle is into it (a tree: a child; else the nearer half).

| Parameter | Type | Meaning |
|---|---|---|
| `y` | `number` | the pointer's offset in the row, px |
| `height` | `number` | the row's height, px |
| `tree` | `boolean` | whether the middle means "into" |

Returns `('before'\|'after'\|'into')`.

## drishti_extras.js

### `attachExtras(view)`

Puts the status items, the host's menu items, the overlay, the tooltips and the notes on a grid.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the Grid |

Returns `{setOverlay: function((?string), Object=): void, setNote: function(string, string, ?string): void, getNotes: function(): Object, panels: ?Element}`.

### `tooltipFor(col, value, row)`

The words of a column's tooltip for a cell, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` | a normalized column |
| `value` | `*` |  |
| `row` | `Object` |  |

Returns `?string`.

### `notesStore(start)`

The notes of a grid: a map of `rowId` to `{colId: text}`; empty text takes a note away.

| Parameter | Type | Meaning |
|---|---|---|
| `[start]` | `Object&lt;string, Object&lt;string, string&gt;&gt;` |  |

Returns `{get: function(string, string): ?string, set: function(string, string, ?string): void, all: function(): Object, load: function(Object): void}`.

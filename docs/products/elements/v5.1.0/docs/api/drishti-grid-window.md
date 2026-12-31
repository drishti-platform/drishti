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

# drishti-grid-window

Row models for a set the server keeps current and for pages: the window row model (the rows a viewer holds, merged by key and version from a server's changes, with the window the server is told) and the pager, a presenter over any row model

Bundle `elements/drishti-grid-window/drishti_grid_window.js`, global `Drishti.elements.grid_window`, declarations `elements/drishti-grid-window/drishti-grid-window.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 13,406 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-grid-model`](drishti-grid-model.md) |
| Provides | `grid.rowModel`: `paged`, `window` |

## drishti_window-rows.js

### `mergeWindow(byId, ev, o)`

Merges one rows event into the held rows by key and version.

| Parameter | Type | Meaning |
|---|---|---|
| `byId` | `Map&lt;string, Object&gt;` | the held rows by key |
| `ev` | `{upserts: Object[], removes: string[], top: string[]}` | the server's change |
| `o` | `{rowOf: function(Object): Object, key: string, version: string, paged: boolean}` | rowOf: a server row as the held row; key and version: the held row's properties of those names; paged: the viewer holds only a window of the set |

Returns `{add: Object[], update: Object[], remove: string[], stale: number}`: the grid's transaction.

### `windowIdsOf(shown, first, last, paged, rows)`

The ids a stream's window names: the rows in view and a margin, in the order shown; null (the viewer holds every row) when the set fits.

| Parameter | Type | Meaning |
|---|---|---|
| `shown` | `string[]` | the ids in display order |
| `first` | `number` | the first visible index |
| `last` | `number` | the last visible index |
| `paged` | `boolean` | whether the viewer holds less than the set |
| `[rows]` | `number` | the rows the window names (default WINDOW_ROWS) |

Returns `?string[]`.

### class `WindowRowModel`

The window row model.

#### `new WindowRowModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{columns: Object, rows: Object[], windowKey: string, windowVersion: string, windowRow: function(Object): Object, windowTotal: number, windowSeq: number}` | rows: the held rows (as the grid shows them); windowKey and windowVersion: their properties of those names (default __id and __v); windowRow: a server row as a held row (default: it is one already); windowTotal and windowSeq: the set's size and the stream's sequence at the snapshot |

#### `WindowRowModel.init(o)`

Sets what the key properties and the row maker are before the first rows are held.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | the options as given |

Returns `void`.

#### `WindowRowModel.setRows(rows)`

Replaces every row (the held rows and the index by key).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` | held rows |

Returns `void`.

#### `WindowRowModel.load(rows, total, seq)`

Holds exactly these server rows (a snapshot or a resync): the set's total and sequence are the snapshot's. The rows are not drawn until setRows (the grid's setRows) is given the result.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` | server rows |
| `[total]` | `number` | the set's size |
| `[seq]` | `number` |  |

Returns `Object[]`: the held rows.

#### `WindowRowModel.merge(ev, paged)`

Merges one rows event by key and version; the grid applies the returned transaction.

| Parameter | Type | Meaning |
|---|---|---|
| `ev` | `{upserts: Object[], removes: string[], top: string[], total: number, seq: number}` |  |
| `[paged]` | `boolean` | the viewer holds only a window of the set (default: whether it does) |

Returns `{add: Object[], update: Object[], remove: string[], stale: number}`.

#### `WindowRowModel.windowIds(first, last)`

The ids of the window to tell the server: the rows in view and a margin in the order shown; null when every row of the set is held.

| Parameter | Type | Meaning |
|---|---|---|
| `first` | `number` | the first visible display index |
| `last` | `number` | the last visible display index |

Returns `?string[]`.

## drishti_paged-rows.js

### class `PagedRowModel`

The pager over a row model.

#### `new PagedRowModel(inner, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `inner` | `Object` | any row model |
| `[o]` | `{pageSize: number, sizes: number[], page: number}` | pageSize: rows per page (default 100); sizes: the choices the control offers |

#### `PagedRowModel.rowCount()`

How many rows this page shows.

Returns `number`.

#### `PagedRowModel.rowAt(i)`

The row at an index of this page.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `?Object`.

#### `PagedRowModel.indexOfId(id)`

The index of a row id on this page (-1 when it is on another page or hidden).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `number`.

#### `PagedRowModel.pageOfId(id)`

The page a row id is on (-1 when the id is not shown).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `number`.

#### `PagedRowModel.ensureRange(a, b)`

The rows of a range of this page are in.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `number` |  |
| `b` | `number` |  |

Returns `Promise&lt;void&gt;`.

#### `PagedRowModel.setSortModel(m)`

Sorts as the inner model does, then shows the first page (the order changes which rows come first).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Array&lt;{colId: string, sort: string}&gt;` | the sort model |

Returns `void`.

#### `PagedRowModel.setFilterModel(m)`

Filters as the inner model does, then shows the first page.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` | the filter model |

Returns `void`.

#### `PagedRowModel.setQuickFilter(q)`

Quick-filters as the inner model does, then shows the first page.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` | the words |

Returns `void`.

#### `PagedRowModel.setGrouping(s)`

Groups as the inner model does, then shows the first page.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `Object` | the grouping |

Returns `void`.

#### `PagedRowModel.setGroupBy(ids)`

Groups by columns as the inner model does, then shows the first page.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` | the columns grouped by |

Returns `void`.

#### `PagedRowModel.setPage(n)`

Shows a page.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` | the page, from 0 |

Returns `boolean`: whether the page changed.

#### `PagedRowModel.getPaging()`

The page and its size, to keep with the grid's state (the grid's getState carries them when its row model is a pager).

Returns `{page: number, size: number}`.

#### `PagedRowModel.setPaging(p)`

Gives back a kept page and size (the page stays in range of what there is now; a change of order or rows in the same state does not send it back).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{page: number, size: number}` |  |

Returns `void`.

#### `PagedRowModel.next()`

Shows the next page.

Returns `boolean`: whether the page changed.

#### `PagedRowModel.prev()`

Shows the previous page.

Returns `boolean`: whether the page changed.

#### `PagedRowModel.setPageSize(n)`

Changes how many rows a page holds, keeping the page's first row on the page.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `void`.

#### `PagedRowModel.status()`

The rows and the page in words.

Returns `string`.

#### `PagedRowModel.pageTurn(dir, row)`

What PageDown and PageUp do at the edge of a page: PageDown on the last row opens the next page at its first row, PageUp on the first row the previous page at its last row.

| Parameter | Type | Meaning |
|---|---|---|
| `dir` | `number` | 1 for PageDown, -1 for PageUp |
| `row` | `number` | the focused row of this page |

Returns `?{row: number}`: the row to focus on the new page, or null when the keys scroll within the page as usual.

#### `PagedRowModel.statusControls(doc)`

The pager's controls for the grid's status bar: first, previous, the page in words, next, last and the rows per page.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |

Returns `HTMLElement[]`.

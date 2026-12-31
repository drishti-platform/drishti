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

# drishti-grid-server

The server-side row model, second form: blocks held as frame slices, full and partial level stores, select-all carried as all-except, block transactions and members() asked of the source

Bundle `elements/drishti-grid-server/drishti_grid_server.js`, global `Drishti.elements.grid_server`, declarations `elements/drishti-grid-server/drishti-grid-server.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.8.0, bundle 16,851 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-grid-model`](drishti-grid-model.md), [`drishti-data-core`](drishti-data-core.md) |
| Provides | `grid.rowModel`: `server-blocks` |

## drishti_server-blocks.js

### class `BlockServerRowModel`

The server-side row model, second form.

#### `new BlockServerRowModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | ServerRowModel's options (blockSize is at most 5,000), and: fullBelow (the most rows a level may have to be read whole; 0: never; default 2,000) |

#### `BlockServerRowModel.isFull(keys)`

Whether a level is read whole.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` |  |

Returns `boolean`.

#### `BlockServerRowModel.blockFrame(keys, block)`

The frame a held block came in (null when the block is not held or its level is read whole).

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` |  |
| `block` | `number` |  |

Returns `?Object`.

#### `BlockServerRowModel.setSortModel(m)`

Sorts by a sort model: a full level read unsorted is sorted here, every other level is asked again.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Array` |  |

Returns `void`.

#### `BlockServerRowModel.setFilterModel(m)`

Filters by a filter model: only a leaf level read unfiltered is kept (and filtered here); a selection of all rows is cleared.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |

Returns `void`.

#### `BlockServerRowModel.setQuickFilter(q)`

Filters by words (see setFilterModel).

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

#### `BlockServerRowModel.setGrouping(s)`

Sets the row groups (every level is asked again; the selection is cleared).

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `Object` |  |

Returns `void`.

#### `BlockServerRowModel.refresh(o)`

Drops what is held of a level (or of all) and asks again; a full level becomes partial again.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{keys: string[], purge: boolean}` |  |

Returns `void`.

#### `BlockServerRowModel.invalidateBlock(keys, block)`

Forgets one block (asked again when in view); a block of a full level is the level: the level is asked again.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` |  |
| `block` | `number` |  |

Returns `boolean`.

#### `BlockServerRowModel.selectAll()`

Selects every row of the filtered set, loaded or not (carried as "all except": none yet).

Returns `void`.

#### `BlockServerRowModel.deselectAll()`

Clears the selection.

Returns `void`.

#### `BlockServerRowModel.setSelected(id, on)`

Selects or deselects one row by its id (after select-all it is added to or removed from the exceptions).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[on]` | `boolean` | default true |

Returns `void`.

#### `BlockServerRowModel.isSelected(id)`

Whether a row is selected, loaded or not.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

#### `BlockServerRowModel.selectionState()`

What is selected, in the form a server can be told: {all, ids (picked one by one), except (after select-all), count (null when the set's size is not known: grouped rows), label ('all', 'all except 2', '3 selected', 'none')}.

Returns `{all: boolean, ids: string[], except: string[], count: ?number, label: string}`.

#### `BlockServerRowModel.applyTransaction(tx)`

Changes the rows held of one level ({keys: [] for the top, default}); rows the model does not hold are not touched, the source is not told. update: rows by id, their fields set; remove: ids; add: rows appended to a level whose end is held (or counted). On a partial level a removed id in a block that is not loaded is ignored, so later loaded blocks can be off by one row until the level is refreshed.

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{keys: string[], add: Object[], update: Object[], remove: string[]}` |  |

Returns `{add: Object[], update: Object[], remove: string[]}`: what was done.

#### `BlockServerRowModel.members(colId, limit)`

The values a set filter on a column offers: read from a full, unfiltered top level, else asked of the source's members(column, {limit, filterModel, quickFilter}) (the Data Protocol's distinct), under the other columns' filters.

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `[limit]` | `number` |  |

Returns `Promise&lt;Array&gt;`.

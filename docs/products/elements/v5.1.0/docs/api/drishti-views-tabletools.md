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

# drishti-views-tabletools

The host's tableTools: a table with children drawn as drishti-tree's tree grid or org chart, a table's column menu (sort, hide, pin), and the pivot kind (the matrix the server lays out)

Bundle `elements/drishti-views-tabletools/drishti_views_tabletools.js`, global `Drishti.elements.views_tabletools`, declarations `elements/drishti-views-tabletools/drishti-views-tabletools.d.ts`; layer 5, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 23,079 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-views-core`](drishti-views-core.md), [`drishti-views-kinds`](drishti-views-kinds.md) |
| May load at run time (uses) | [`drishti-tree-grid`](drishti-tree-grid.md) |
| Provides | `views.part`: `tabletools` |

## drishti_tabletools-menu.js

### `headMenu(view, col, opener)`

Opens a column's menu on a table.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the TableView |
| `col` | `number` | the column's index |
| `opener` | `HTMLElement` | the menu button (gets the focus back) |

Returns `void`.

### `freeze(view)`

Keeps the pinned columns in view: each one sticks at the left by the widths of those before it.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the TableView (its pin, the last pinned column) |

Returns `void`.

## drishti_tabletools-tree.js

### `treeTable(body, panel, ctx)`

Draws a table with children as the tree grid or the org chart (loads drishti-tree and its sheets; answers at once, draws when they are there).

| Parameter | Type | Meaning |
|---|---|---|
| `body` | `HTMLElement` | the panel body |
| `panel` | `Object` | a table PanelView |
| `ctx` | `Object` | the painter's context |

Returns `Promise&lt;{update: function(Object): void, dispose: function(): void}&gt;`: settled when the first drawing is done.

### `readTree(panel, ctx)`

A table's rows as drishti-tree's TableTree: each row after the row it is nested under, a subtotal row as the last child of its parent.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |
| `ctx` | `Object` | the painter's context |

Returns `Object} {headers, numeric, rows, foot`.

## drishti_tabletools-pivot.js

### `pivot`

A pivot panel drawn into the body: {update(panel), dispose()}.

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

# drishti-views-makers

The drill table and the painters of the dataset kinds (grid, live, tree, chart) and of the flow kinds (spans, sequence, thread, board)

Bundle `elements/drishti-views-makers/drishti_views_makers.js`, global `Drishti.elements.views_makers`, declarations `elements/drishti-views-makers/drishti-views-makers.d.ts`; layer 5, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 81,040 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-views-core`](drishti-views-core.md), [`drishti-views-kinds`](drishti-views-kinds.md) |
| May load at run time (uses) | [`drishti-grid-columnar`](drishti-grid-columnar.md), [`drishti-grid-view`](drishti-grid-view.md), [`drishti-grid-live`](drishti-grid-live.md), [`drishti-tree-core`](drishti-tree-core.md), [`drishti-tree-spans`](drishti-tree-spans.md), [`drishti-chart-core`](drishti-chart-core.md), [`drishti-chart-kinds`](drishti-chart-kinds.md), [`drishti-chart-report`](drishti-chart-report.md), [`drishti-linked-live`](drishti-linked-live.md) |
| Provides | `views.part`: `makers` |

## drishti_makers.js

### `MAKERS_PART`

The part's name.

### `MAKERS`

Every kind the part draws, with its library and its function.

### `make(kind, box, panel, ds, ctx)`

Draws one panel of a dataset or flow kind: loads the kind's library and its sheets (the host's own libraries first), then its maker.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `box` | `HTMLElement` | the dataset's host element |
| `panel` | `Object` |  |
| `ds` | `Object` | the dataset |
| `ctx` | `Object` | the painter's context |

Returns `Promise&lt;Object&gt;} {component, change(c), destroy()`.

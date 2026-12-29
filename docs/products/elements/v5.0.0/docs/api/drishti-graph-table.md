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

# drishti-graph-table

The graph's tables, each a drishti-grid: the selection under the canvas, the Nodes, Edges and Path tabs of the table mode, and the adjacency table (the text alternative)

Bundle `elements/drishti-graph-table/drishti_graph_table.js`, global `Drishti.elements.graph_table`, declarations `elements/drishti-graph-table/drishti-graph-table.d.ts`; layer 6, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 11,124 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-graph-core`](drishti-graph-core.md), [`drishti-grid-model`](drishti-grid-model.md), [`drishti-grid-view`](drishti-grid-view.md) |
| Provides | `graph.panel`: `tables` |

## drishti_graph-tables.js

### class `GraphTables`

The graph's tables in its shell.

#### `new GraphTables(G, P)`

| Parameter | Type | Meaning |
|---|---|---|
| `G` | `Object` | the Graph |
| `P` | `Object&lt;string, HTMLElement&gt;` | the shell's parts |

#### `GraphTables.diffChanged()`

The diff was set, changed or cleared: the Changes tab appears or goes.

Returns `void`.

#### `GraphTables.refresh(columnsToo)`

Draws the current tab's rows again (after a change of the graph or of the selection).

| Parameter | Type | Meaning |
|---|---|---|
| `[columnsToo]` | `boolean` | the tab changed: its columns too |

Returns `void`.

#### `GraphTables.syncSelection()`

The graph's selection on the Nodes table (not sent back to the graph).

Returns `void`.

#### `GraphTables.showAdjacency(on)`

Shows or hides the adjacency table (the text alternative).

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `GraphTables.setDensity(d)`

The density of the tables.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `string` |  |

Returns `void`.

#### `GraphTables.destroy()`

Removes the tables.

Returns `void`.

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

# drishti-tree-grid

The indented tree with measures, on drishti-grid's tree data, and the table tree (a server's tree table as the tree grid or the org chart)

Bundle `elements/drishti-tree-grid/drishti_tree_grid.js`, global `Drishti.elements.tree_grid`, declarations `elements/drishti-tree-grid/drishti-tree-grid.d.ts`; layer 6, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 28,879 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md), [`drishti-tree-core`](drishti-tree-core.md), [`drishti-grid-view`](drishti-grid-view.md) |
| Provides | `tree.layout`: `grid` |

## drishti_tree-grid.js

### `gridRows(model, o)`

The rows of the grid: one per node (its own row's fields, its path of keys (labels, made unique among siblings), its figures and its children's sums), and a waiting row under a lazy node (__wait: the node's id; its label the words given or why the children failed).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_tree-model.js').HierarchyModel` |  |
| `[o]` | `{lazyText: string}` | the waiting row's words (default "loading…") |

Returns `{rows: Object[], idByKeys: Map&lt;string, string&gt;, keysById: Map&lt;string, string[]&gt;}`.

### class `TreeGrid`

The tree grid of a Tree: a drishti-grid Grid over the hierarchy.

#### `new TreeGrid(host, tree)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `tree` | `Object` | the Tree (its model, theme, text(), select(), explainNode(), proposeMove(), o) |

#### `TreeGrid.idOfRow(r)`

The node id of a display row.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |

Returns `?string`.

#### `TreeGrid.syncOpen()`

The grid's open nodes as the model's.

Returns `void`.

#### `TreeGrid.refresh()`

The figures, the shape (a move) or the marks changed: the rows again.

Returns `void`.

#### `TreeGrid.repaint()`

Redraws the marks (a search, a selection).

Returns `void`.

#### `TreeGrid.select(id)`

Shows and selects a node's row.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `TreeGrid.setDensity(d)`

The density.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `string` |  |

Returns `void`.

#### `TreeGrid.destroy()`

Takes the grid down.

Returns `void`.

## drishti_tree-panel.js

### `PANEL_MODES`

The modes of a table tree: the tree grid (the default) and the org chart.

### `readTableTree(table)`

Reads a server's tree table (table.tbl-tree: tr[data-depth] rows; the first cell's toggle, .tr-tog, says whether it is open).

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `HTMLTableElement` |  |

Returns `TableTree`.

### `isChain(rows)`

Whether a tree is one chain: one top row and every row with at most one row under it (an org chart reads it better than a table).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `TableTreeRow[]` |  |

Returns `boolean`.

### class `TreePanel`

A table tree: the tree grid or the org chart of a server's tree table, with the mode switch and the filter box.

#### `new TreePanel(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the panel fills |
| `options` | `{tree: TableTree, mode: string, label: string, search: boolean, density: string, fitRows: number, state: TreePanelState, onState: function(TreePanelState): void}` | mode: grid, org, or auto (the default: org for a chain); search default true |

#### `TreePanel.setMode(mode)`

Draws the rows in another mode (the open rows and the filter stay).

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('grid'\|'org')` |  |

Returns `void`.

#### `TreePanel.filter(q)`

Keeps the rows that match the words and their ancestors (empty: every row).

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

#### `TreePanel.toggle(id, open)`

Opens or closes a row.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` | default: the other state |

Returns `void`.

#### `TreePanel.getState()`

What the panel keeps for the next drawing of the same table.

Returns `TreePanelState`.

#### `TreePanel.destroy()`

Takes the panel down.

Returns `void`.

### `treeTables(scope, options)`

Draws every server tree table under a scope (table.tbl-tree not yet drawn) as a table tree: the panel goes before the table's wrapper, which stays in the page hidden (print, no scripts). Panels whose table left the page are taken down on the next call.

| Parameter | Type | Meaning |
|---|---|---|
| `scope` | `ParentNode` | a view, a panel a live patch replaced, a shadow root |
| `[options]` | `{memory: Object&lt;string, TreePanelState&gt;, scope: string, density: string, live: TreePanel[], address: TreeAddress}` | memory: the state by table (kept by the host across calls, so a live patch keeps the mode, the open rows and the filter); scope: a prefix of the keys (the page's address); live: the panels drawn before (those whose table left the page are destroyed); address: the host's page address, which carries each panel's filter (a link or a reload shows the same rows) |

Returns `TreePanel[]`: the panels drawn now and still in the page.

## Types of drishti-tree-grid

### `TableTreeRow` : `Object`

One row of a server's tree table.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | its place in the table's order (r0, r1 ...) |
| `parent` | `?string` | the id of the row it is nested under (null at the top) |
| `depth` | `number` | 0 at the top |
| `label` | `string` | the first cell's text |
| `texts` | `string[]` | each cell's text |
| `tones` | `Array&lt;?string&gt;` | each cell's tone class (t-...), or null |
| `cells` | `Array&lt;?Element&gt;` | the server's cells: their content (links, badges) is shown as it is |
| `kids` | `boolean` | whether rows are nested under it |
| `open` | `boolean` | whether the server showed it open (its expand) |
| `highlight` | `boolean` | the row the server marked (hl) |

### `TableTree` : `Object`

A server's tree table, read.

| Name | Type | Meaning |
|---|---|---|
| `headers` | `string[]` | the column headings |
| `numeric` | `boolean[]` | which columns hold figures (right aligned, ordered as numbers) |
| `rows` | `TableTreeRow[]` | in the table's order, each after the row it is nested under |
| `foot` | `string[]` | the footer's rows as text (a total, "n more") |

### `TreePanelState` : `Object`

What a table tree keeps between two drawings of the same table (a live patch).

| Name | Type | Meaning |
|---|---|---|
| `[mode]` | `string` | 'grid' or 'org' |
| `[q]` | `string` | the filter's words |
| `[open]` | `string[]` | the ids of the open rows |

### `TreeAddress` : `Object`

A host's page address for its table trees' filters (treeTables' options.address).

| Name | Type | Meaning |
|---|---|---|
| `read` | `function(string): ?string` | the filter's words in the address for a panel id (null: none) |
| `write` | `function(string, string): void` | the panel's filter's words into the address ('' takes them out) |

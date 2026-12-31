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

# drishti-tree-core

The tree: hierarchies as an org chart, a sunburst and an icicle (the indented tree with measures is drawn by drishti-tree-grid); expand and collapse, search with breadcrumbs, measures on nodes with non-additive ones (◆) asked of the server and never summed, Explain, re-parenting in an edit mode that proposes the move for four eyes, the outline of an authoring screen (marks, a hiding filter, a designer's selection followed both ways, moves by drag or Alt+arrows), export, keyboard and ARIA

Bundle `elements/drishti-tree-core/drishti_tree_core.js`, global `Drishti.elements.tree_core`, declarations `elements/drishti-tree-core/drishti-tree-core.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 94,546 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md), [`drishti-inputs-core`](drishti-inputs-core.md) |
| Asks the registry for (needs) | `tree.layout` |
| Custom elements | `<drishti-tree>` |

## drishti_tree-model.js

### `PATH_SEP`

The separator of a path's keys inside the library.

### class `HierarchyModel`

The hierarchy: nodes, open state, search, measures (additive roll-ups; non-additive figures from the host) and the edit draft.

#### `new HierarchyModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `HierarchySource` |  |

#### `HierarchyModel.load(src)`

Reads the hierarchy again (the open state is kept for the ids still there).

| Parameter | Type | Meaning |
|---|---|---|
| `src` | `HierarchySource` | rows, root, or getPath (the field names of the first reading are kept) |

Returns `void`.

#### `HierarchyModel.addChildren(id, rows)`

The children the host gave for a node read as lazy (lazyField): rows with their ids, each under the node or under another of these rows named by its parent field; a row may be lazy in turn. The open state is kept.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `rows` | `Object[]` |  |

Returns `number`: how many nodes were added.

#### `HierarchyModel.childrenFailed(id, why)`

The host could not give a lazy node's children: the words shown in their place (not asked again until the data is read again).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `why` | `string` |  |

Returns `void`.

#### `HierarchyModel.hasChildren(id)`

Whether a node has children, or children to come (lazy).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

#### `HierarchyModel.node(id)`

A node by its id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?TreeNode`.

#### `HierarchyModel.all()`

Every node, depth first.

Returns `TreeNode[]`.

#### `HierarchyModel.size()`

The number of nodes.

Returns `number`.

#### `HierarchyModel.pathOf(id)`

The nodes from the root down to this one.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `TreeNode[]`.

#### `HierarchyModel.breadcrumbs(id)`

The breadcrumbs of a node: the labels from the root.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `string[]`.

#### `HierarchyModel.isUnder(id, ancestor)`

Whether a node is under another (or is it).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `ancestor` | `string` |  |

Returns `boolean`.

#### `HierarchyModel.measure(field)`

A measure by its field.

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `string` |  |

Returns `?TreeMeasure`.

#### `HierarchyModel.value(id, field)`

A node's figure of a measure: its own, the host's, or (additive) its children's sum; null while a non-additive figure waits.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `field` | `string` |  |

Returns `*`.

#### `HierarchyModel.isPending(id, field)`

Whether a node's non-additive figure is still waiting for the host.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `field` | `string` |  |

Returns `boolean`.

#### `HierarchyModel.childSum(id, field)`

The children's figures of a non-additive measure added up (null unless every child has one): shown beside the node's own figure, never as it.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `field` | `string` |  |

Returns `?number`.

#### `HierarchyModel.requests(ids)`

What the host must give: every node without a figure of a non-additive measure, with its path of ids.

| Parameter | Type | Meaning |
|---|---|---|
| `[ids]` | `string[]` | only these nodes (default: all) |

Returns `Array&lt;{id: string, path: string[], fields: string[]}&gt;`.

#### `HierarchyModel.invalidate(ids)`

Forgets the non-additive figures of some nodes (they changed: a move, a live update) so they are asked again.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

#### `HierarchyModel.setValues(answers)`

Puts the host's answers in (the figures of non-additive measures; any other field too).

| Parameter | Type | Meaning |
|---|---|---|
| `answers` | `Array&lt;{id: string, values: Object&lt;string, *&gt;}&gt;` |  |

Returns `number`: how many nodes took figures.

#### `HierarchyModel.isOpen(id)`

Whether a node is open.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

#### `HierarchyModel.toggle(id, open)`

Opens or closes a node (default: the other state).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` |  |

Returns `boolean`: whether it is open now.

#### `HierarchyModel.expandAll(o)`

Opens every node (under one, or everywhere), or down to a depth.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{under: string, depth: number}` |  |

Returns `void`.

#### `HierarchyModel.collapseAll()`

Closes every node but the roots.

Returns `void`.

#### `HierarchyModel.reveal(id)`

Opens the nodes above one so it shows.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `HierarchyModel.visible()`

The nodes shown (each node whose ancestors are all open), depth first.

Returns `TreeNode[]`.

#### `HierarchyModel.search(q, o)`

Finds the nodes whose label, id or kind holds the words (each word, any case), and opens their branches.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |
| `[o]` | `{open: boolean, limit: number}` | open default true |

Returns `Array&lt;{id: string, label: string, breadcrumbs: string[]}&gt;`.

#### `HierarchyModel.moveProblem(id, to)`

Why a node cannot move under another, in words (null: it can).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `to` | `string` |  |

Returns `?string`.

#### `HierarchyModel.move(id, to)`

Moves a node under a new parent in the draft (shown at once, marked proposed; nothing is sent).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `to` | `string` |  |

Returns `{id: string, from: string, to: string}`: the move.

#### `HierarchyModel.undoMove()`

Undoes the draft's last move.

Returns `?{id: string, from: string, to: string}`: the move undone.

#### `HierarchyModel.proposal()`

The draft as one proposal for review: its moves with each node's label and breadcrumbs before and after.

Returns `{moves: Array&lt;{id: string, label: string, from: string, to: string, fromPath: string[], toPath: string[]}&gt;}`.

#### `HierarchyModel.discardMoves()`

Undoes every move of the draft.

Returns `number`: how many.

#### `HierarchyModel.commitMoves()`

The draft became the hierarchy (the host says it was approved): the marks go.

Returns `number`: how many moves.

#### `HierarchyModel.toJSON()`

The hierarchy nested, as JSON data (id, label, kind, the measures' figures, children).

Returns `Object[]`.

#### `HierarchyModel.toTable()`

One row per node (the path, id, kind and every measure), for drishti-core's toCsv.

Returns `import('../../drishti-values/src/drishti_index.js').ExportTable`.

## drishti_tree-layout.js

### `orgLayout(model, o)`

The org chart's layout of the nodes shown.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_tree-model.js').HierarchyModel` |  |
| `[o]` | `OrgSizes` |  |

Returns `{boxes: Array&lt;{id: string, x: number, y: number, w: number, h: number, depth: number}&gt;, links: Array&lt;{from: string, to: string, shared: boolean, d: string}&gt;, width: number, height: number}`.

### `partition(model, o)`

The partition of the sunburst and the icicle: each node's share of its parent by an additive measure, from a focus node down.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_tree-model.js').HierarchyModel` |  |
| `o` | `{sizeBy: string, focus: string, depth: number}` | sizeBy: the additive measure; focus: the centre (default the first root); depth: rings drawn below it (default 4) |

Returns `TreeSlice[]`.

### `arcPath(cx, cy, r0, r1, a0, a1)`

The SVG path of a ring's slice.

| Parameter | Type | Meaning |
|---|---|---|
| `cx` | `number` |  |
| `cy` | `number` |  |
| `r0` | `number` | inner radius (0: a disc's slice) |
| `r1` | `number` | outer radius |
| `a0` | `number` | start, a share of the turn (0 at the top, clockwise) |
| `a1` | `number` | end |

Returns `string`.

### `statusTone(n, bar)`

The tone of a node's bar: its status (the field `bar.status` of the node, a word the host's server gave, such as a limit's within, near or breach) in the bar's tones. The tree never makes a status of a figure: a node without one has no tone.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `?Object` | a TreeNode (its values first: a host's answer; else the row it was read from) |
| `bar` | `?{status: string, tones: Object&lt;string, string&gt;}` |  |

Returns `?string`: the tone's name, or null without a status (or one the tones do not name).

### `nodeStatus(n, field, tones)`

The status word of a node (its own, the host's word: within, open, failed ...) and the tone the host's `tones` give it, for the chip drawn beside its label (the word is always shown: never the tone alone). The tree never makes a status; a node without one has no chip.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `?Object` | a TreeNode (its values first, else the row it was read from) |
| `[field='status']` | `string` | the node's field holding the word |
| `[tones]` | `Object&lt;string, string&gt;` | word to tone (good, warn, bad, info, muted ...); a word not named has no tone (muted) |

Returns `?{word: string, tone: ?string}`.

## drishti_tree-draw.js

### `svg(doc, tag, attrs, kids)`

An SVG element.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `tag` | `string` |  |
| `[attrs]` | `Object&lt;string, *&gt;` |  |
| `[kids]` | `Array&lt;(Node\|string)&gt;` |  |

Returns `SVGElement`.

### `nodeColour(c, n)`

A node's fill: its own tone word (the toneField option), else the tone of its status on the colourBy measure's bar (none: the no-data colour), else its kind's colour of the palette.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `DrawContext` |  |
| `n` | `Object` | a TreeNode |

Returns `string`.

### `drawOrg(doc, c)`

The org chart : an &lt;svg&gt; holding a group of boxes (role tree) and their links.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `c` | `DrawContext` |  |

Returns `{svg: SVGSVGElement, width: number, height: number, layer: SVGGElement}`.

### `drawPartition(doc, c, shape, size)`

The sunburst or the icicle  of the partition by an additive measure.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `c` | `DrawContext` |  |
| `shape` | `('sunburst'\|'icicle')` |  |
| `size` | `{width: number, height: number}` |  |

Returns `{svg: SVGSVGElement, slices: Array&lt;Object&gt;, layer: SVGGElement}`.

### `partitionTable(doc, c, slices)`

The text alternative of a partition: a table of each slice (its breadcrumbs, its size and share, and every measure).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `c` | `DrawContext` |  |
| `slices` | `Array&lt;Object&gt;` | TreeSlice[] |

Returns `HTMLTableElement`.

## drishti_tree-hooks.js

### `loadOpenChildren(tree)`

Asks the host for the children of every open lazy node not asked yet (TreeOptions.loadChildren); each answer joins the model, a failure is shown in the waiting row. A node read again (new data) while its answer is out is asked again.

| Parameter | Type | Meaning |
|---|---|---|
| `tree` | `Object` | the Tree (its model, o.loadChildren and the map of the answers out) |

Returns `number`: how many were asked now.

## drishti_tree-rdp.js

### `rdpChildren(source, options)`

A `loadChildren` for a Tree, over an rdpSource (any object with getRows; the answer {rows, rowCount}). Called with no node (`fn.root()`) it reads the top level.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `{getRows: function(Object): Promise&lt;{rows: Object[], rowCount: ?number}&gt;}` |  |
| `options` | `RdpChildrenOptions` |  |

Returns `(function(import('./drishti_tree-hooks.js').TreeChildrenRequest): Promise&lt;Object[]&gt;)`: the hook; .root() reads the top level.

## drishti_tree-side.js

### `sideContent(t)`

The side panel's content for a Tree.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `Object` | the Tree (model, selected, editing, mode, theme, text(), o) |

Returns `Node[]`.

### `statusParts(t)`

The status line's parts for a Tree.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `Object` | the Tree |

Returns `Node[]`.

## drishti_tree-io.js

### `TREE_EXPORTS`

The formats a tree exports.

### `svgText(el, o)`

A drawing as SVG text.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `SVGSVGElement` |  |
| `[o]` | `{font: string, ground: string}` | the font family and the background drawn under it |

Returns `string`.

### `pngOf(el, o)`

A drawing as a PNG data URL (2×).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `SVGSVGElement` |  |
| `[o]` | `{font: string, ground: string}` |  |

Returns `Promise&lt;string&gt;`.

### `dataText(model, kind)`

The data of a hierarchy as text: CSV (a row per node) or JSON (nested).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_tree-model.js').HierarchyModel` |  |
| `kind` | `('csv'\|'json')` |  |

Returns `string`.

### `keyMove(key, model, order, at, tree)`

Where a key moves in a drawn mode: the next node to focus, or an action.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` | the KeyboardEvent's key |
| `model` | `Object` | the HierarchyModel |
| `order` | `string[]` | the nodes in the order shown |
| `at` | `?string` | the node focused |
| `[tree=true]` | `boolean` | the org chart (→ and ← open, close and walk the tree); false: a partition (they move like ↓ and ↑) |

Returns `?{to: string, act: string}`: act: focus, open, close, expand-below, explain, select; null: not a key of the tree.

### `exportTree(t, kind)`

Exports a Tree's drawing (png, svg: the org chart and the partitions) or its data (csv, json), through its download option (default drishti-core's download); the tree emits exported.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `Object` | the Tree |
| `kind` | `('png'\|'svg'\|'csv'\|'json')` |  |

Returns `Promise&lt;{name: string, content: string, type: string}&gt;`.

## drishti_tree-view.js

### `TREE_MODES`

The modes of one tree: grid (the default), org (A), sunburst and icicle (C).

### `TREE_EVENTS`

Every event a tree emits (on tree.events, and as drishti:&lt;kebab-name&gt; on its host).

### class `Tree`

The tree: a hierarchy in one of four modes, with the plain JavaScript API every host uses (the web component wraps it).

#### `new Tree(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the tree fills |
| `options` | `TreeOptions` |  |

#### `Tree.text(field, v)`

A measure's figure as text, by its format.

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `string` |  |
| `v` | `*` |  |

Returns `string`.

#### `Tree.on(name, fn)`

Listens to an event of TREE_EVENTS.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`: stops listening.

#### `Tree.setNotices(list)`

Replaces the notices of the card chrome (facts about the whole tree).

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;{id: string, text: string, tone: string}&gt;` |  |

Returns `void`.

#### `Tree.askNow()`

Asks the host now for every non-additive figure the nodes lack.

Returns `Promise&lt;number&gt;`: how many nodes took figures.

#### `Tree.select(id, o)`

Selects a node (null: none), shows it and its breadcrumbs, shares it on the link's channel.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `?string` |  |
| `[o]` | `{silent: boolean, quiet: boolean, from: string}` | silent: not published on the bus; quiet: only marked (the host's own selection followed: nothing opened, no event, nothing announced) |

Returns `void`.

#### `Tree.find(q)`

Finds nodes by words: marks them, opens their branches, selects the first.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `Array&lt;{id: string, label: string, breadcrumbs: string[]}&gt;`.

#### `Tree.explainNode(id, field, fromGrid)`

Explains a node (its figure of a measure, or the node): the host's Explain hook, drawn in the side panel.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[field]` | `?string` | the measure |
| `[fromGrid]` | `boolean` | the grid asked (the grid shows nothing of its own) |

Returns `Promise&lt;*&gt;`.

#### `Tree.setMode(mode)`

Draws the tree in another mode (one engine: the open state, the selection and the draft stay).

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('grid'\|'org'\|'sunburst'\|'icicle')` |  |

Returns `void`.

#### `Tree.setDensity(d)`

Changes the density.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `('comfortable'\|'compact'\|'terminal')` |  |

Returns `void`.

#### `Tree.toggle(id, open)`

Opens or closes a node.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` |  |

Returns `void`.

#### `Tree.expandAll()`

Opens every node.

Returns `void`.

#### `Tree.collapseAll()`

Closes every node but the top.

Returns `void`.

#### `Tree.setData(data)`

New data (the open state and the selection kept where the ids remain); the host's figures asked again.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `import('./drishti_tree-model.js').HierarchySource` |  |

Returns `void`.

#### `Tree.setEditing(on)`

Turns the edit mode on or off (default: the other state).

| Parameter | Type | Meaning |
|---|---|---|
| `[on]` | `boolean` |  |

Returns `void`.

#### `Tree.proposeMove(id, to)`

Proposes a move (the edit mode): drawn at once as a draft; the proposal event carries every move so far.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `to` | `string` | the new parent |

Returns `boolean`: whether it was taken (a refused move says why: moveRefused).

#### `Tree.proposal()`

The draft's proposal (its moves).

Returns `{moves: Array&lt;Object&gt;}`.

#### `Tree.undoMove()`

Undoes the last proposed move.

Returns `void`.

#### `Tree.applyProposal()`

The host's approval came: the draft becomes the hierarchy.

Returns `void`.

#### `Tree.discardProposal()`

The draft is thrown away.

Returns `void`.

#### `Tree.exportAs(kind)`

Exports the drawing (png, svg: the org chart and the partitions) or the data (csv, json).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `('png'\|'svg'\|'csv'\|'json')` |  |

Returns `Promise&lt;{name: string, content: string, type: string}&gt;`.

#### `Tree.destroy()`

Takes the tree down.

Returns `void`.

## drishti_tree-nodes.js

### `flattenTree(nodes, closed)`

Nested nodes as visible rows (depth first), with their level, parent and position.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |
| `[closed]` | `Set&lt;string&gt;` | the ids of closed branches |

Returns `Array&lt;{node: OutlineNode, level: number, parent: ?string, index: number, size: number}&gt;`.

### `findNode(nodes, id)`

Where a nested node is: its parent's id (null at the top), its list and its index.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |
| `id` | `string` |  |

Returns `?{parent: ?string, list: OutlineNode[], index: number, node: OutlineNode}`.

### `isWithin(nodes, id, of)`

Whether `id` is `of` or inside it.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |
| `id` | `string` |  |
| `of` | `string` |  |

Returns `boolean`.

### `moveNode(nodes, id, target, where)`

A nested node moved before or after another, or inside it (as its last child): a new tree (the given one is not changed), or null when the move is impossible (onto itself, or into its own branch).

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |
| `id` | `string` |  |
| `target` | `string` |  |
| `where` | `('before'\|'after'\|'inside')` |  |

Returns `?OutlineNode[]`.

### `nodesSource(nodes)`

Nested nodes as an outline's hierarchy: rows naming their parent, each keeping its node's own fields (its children left out).

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |

Returns `import('./drishti_tree-model.js').HierarchySource`.

## drishti_tree-outline.js

### `OUTLINE_TONES`

The tones a mark may take.

### `outlineFilter(model, q, textOf)`

The filter of an outline: the nodes whose words hold every word of the query (any case), and the nodes to keep (those and every node above them). An empty query keeps everything (keep null).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `HierarchyModel` |  |
| `q` | `string` |  |
| `[textOf]` | `function(import('./drishti_tree-model.js').TreeNode): string` | default: label, id and kind |

Returns `{hits: string[], keep: ?Set&lt;string&gt;}`.

### `outlineKey(key, model, order, at)`

What a key does on an outline's focused node: keyMove's tree keys, with Enter and Space opening or closing a node with children and showing the detail of one without.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |
| `model` | `HierarchyModel` |  |
| `order` | `string[]` | the ids of the rows shown, top to bottom |
| `at` | `string` | the focused node |

Returns `?{to: string, act: ('focus'\|'open'\|'close'\|'detail')}`.

### class `TreeOutline`

The outline: a hierarchy as a compact tree grid (a Tree without its chrome), with marks, a hiding filter, a tree's keys and a detail; for a designer, a Selection followed both ways and moves by drag or Alt+arrows. Its rows carry data-node (the node's id) and the host's data-* attributes. Events (on): move {id, target, where, parent}, open {id} (Enter on a node without children, a double click), toggle {id, open}.

#### `new TreeOutline(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the outline fills |
| `options` | `OutlineOptions` |  |

#### `TreeOutline.on(name, fn)`

Listens to one of its events (move, open, toggle); answers the function that stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

#### `TreeOutline.setNodes(nodes)`

New nested nodes (the design changed): the open state kept, the filter applied again, the selection shown.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |

Returns `void`.

#### `TreeOutline.setData(data)`

New data: the open state kept for the nodes still there (opened by openDepth when none is), the filter applied again.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `import('./drishti_tree-model.js').HierarchySource` |  |

Returns `void`.

#### `TreeOutline.filter(q)`

Keeps the nodes whose words hold the query and the nodes above them (an empty query: every node); their branches open.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `string[]`: the ids of the matching nodes.

#### `TreeOutline.expandAll()`

Opens every node.

Returns `void`.

#### `TreeOutline.collapseAll()`

Closes every node: the top level shows.

Returns `void`.

#### `TreeOutline.nodeAt(el)`

The node of an element inside the outline (a row's cell, its marks), for a host's drag or menu.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `?Element` |  |

Returns `?import('./drishti_tree-model.js').TreeNode`.

#### `TreeOutline.shownIds()`

The ids of the rows shown, top to bottom.

Returns `string[]`.

#### `TreeOutline.focusedId()`

The focused node's id (the grid's focus), or null.

Returns `?string`.

#### `TreeOutline.focusNode(id)`

Moves the grid's focus to a node's row.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `TreeOutline.showDetail(id)`

Shows a node's detail under the tree (the detail option); nothing when the node has none.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`: whether a detail shows.

#### `TreeOutline.closeDetail()`

Closes the detail.

Returns `void`.

#### `TreeOutline.requestMove(id, target, where)`

Asks for a move: the host's canDrop decides, the "move" event asks the host to do it (the outline changes when the host gives it the new nodes).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `target` | `string` |  |
| `where` | `('before'\|'after'\|'inside')` |  |

Returns `boolean`: whether it was asked.

#### `TreeOutline.destroy()`

Takes the outline down.

Returns `void`.

## drishti_tree-element.js

### `TREE_ELEMENT`

The element's tag name.

### `defineTreeElement(registry, win)`

Defines &lt;drishti-tree&gt; in a registry (once; the bundle does it when it loads in a page).

| Parameter | Type | Meaning |
|---|---|---|
| `[registry]` | `CustomElementRegistry` | default: the window's |
| `[win]` | `Window` | the window whose HTMLElement the element extends |

Returns `boolean`: whether it was defined now.

## drishti_index.js

### `install(root)`

Starts drishti-tree-core in a page (the bundle calls it when it loads): defines &lt;drishti-tree&gt;.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-tree-core

### `DrawContext` : `Object`

What a drawing needs: the model, the theme, the formatter of each measure, the view's state.

| Name | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_tree-model.js').HierarchyModel` | the hierarchy and its figures |
| `theme` | `import('../../drishti-visual/src/drishti_index.js').VisualTheme` | the colours of the page |
| `text` | `function(string, *): string` | a measure's figure as text (field, value) |
| `selected` | `?string` | the id of the selected node, or null |
| `hits` | `Set&lt;string&gt;` | the search's matches |
| `colourBy` | `?string` | the measure whose bar's status colours a node (else its kind) |
| `shown` | `string[]` | the measures a box shows |
| `sizeBy` | `?string` | the additive measure of the partition |
| `focus` | `?string` | the partition's centre |
| `editing` | `boolean` | true while a move proposal is being made |
| `[status]` | `{field: string, tones: Object&lt;string, string&gt;}` | where a node's status word is and its tones (the chip beside the label) |
| `[sizes]` | `Object` | OrgSizes |

### `TreeColumn` : `Object`

A column of the tree grid as a host adds or changes it: drishti-grid's ColumnDef members a tree uses.

| Name | Type | Meaning |
|---|---|---|
| `[id]` | `string` | the column's id (default: field) |
| `[field]` | `string` | the node row's property |
| `[header]` | `string` | the heading |
| `[type]` | `('text'\|'number'\|'date'\|'boolean')` |  |
| `[format]` | `(string\|function(*, Object): string)` | a named format (amount0, pct2, compact, dmy), or a page's function (value, row) to text |
| `[width]` | `number` |  |
| `[minWidth]` | `number` |  |
| `[maxWidth]` | `number` |  |
| `[pinned]` | `('left'\|'right'\|null)` |  |
| `[hidden]` | `boolean` |  |
| `[valueGetter]` | `function(Object): *` | the value from the row |
| `[cellClass]` | `string\|function(Object): string` | the cell's classes |
| `[cellRenderer]` | `function(Object): (Node\|string)` | draws the cell from {value, text, row, doc} |

### `TreeGridHooks` : `Object`

The tree grid's hooks for a host (TreeOptions.grid).

| Name | Type | Meaning |
|---|---|---|
| `[labelColumn]` | `TreeColumn` | drishti-grid ColumnDef properties for the node's column (header, width, pinned, cellRenderer given {value, text, row, doc}: the row carries the node's own row's fields) |
| `[columns]` | `TreeColumn[]` | more drishti-grid ColumnDefs after the measures', reading the node's own row's fields (valueGetter, format (value, row), cellClass, cellRenderer); left empty on a waiting row |
| `[rowClass]` | `function(Object): ?string` | more classes for a node's row, from the node's own row (and __id, the node's id) |
| `[rowData]` | `function(Object): ?Object&lt;string, *&gt;` | data-* attributes for a node's row ({key: 'A-1'}: data-key) |
| `[widths]` | `Object&lt;string, number&gt;` | column widths by column id (the node's column is __label, a measure's its field) |
| `[onResize]` | `function(Object&lt;string, number&gt;): void` | a column was resized: every column's width by id (for the host to keep) |
| `[fitRows]` | `number` | the grid as tall as its rows, up to this many (then it scrolls) |
| `[phoneWidth]` | `number` | below this width the grid is drawn for a phone (drishti-grid's; 1: never, a narrow panel is not a phone) |

### `TreeChildrenRequest` : `Object`

What the host's loadChildren hook is given.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the node's id |
| `label` | `string` | the node's words |
| `kind` | `string` | the node's type |
| `path` | `string[]` | the ids from the top |
| `data` | `Object` | the node's own row |

### `OrgSizes` : `Object`

The org chart's sizes.

| Name | Type | Meaning |
|---|---|---|
| `[boxW=176]` | `number` | a box's width |
| `[boxH=74]` | `number` | a box's height |
| `[gapX=18]` | `number` | between boxes side by side |
| `[gapY=46]` | `number` | between levels |

### `TreeSlice` : `Object`

A slice of the partition: a node's share of the whole, from a0 up to (not including) a1, (0 to 1) and its ring (depth below the focus).

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the node's id |
| `a0` | `number` | where the slice starts |
| `a1` | `number` | where the slice ends |
| `depth` | `number` | the ring: 0 for the focus |
| `value` | `number` | the node's size (its leaves' figures added up) |

### `TreeMeasure` : `Object`

A measure of the nodes.

| Name | Type | Meaning |
|---|---|---|
| `field` | `string` | the node's property |
| `[label]` | `string` | its heading (default: the field) |
| `[format]` | `(string\|Object\|function(*): string)` | a drishti-core named format (compact, amount0, pct1 ...), money, percent ... |
| `[additive=true]` | `boolean` | false: never summed here (◆); a node's figure is the host's (TreeOptions.measures hook) |
| `[rollup=true]` | `boolean` | an additive measure: a node with no figure of its own shows its children's sum |
| `[childSum=false]` | `boolean` | a non-additive measure: show the children's figures added up beside it (Σ children, not a figure of the measure: the gap is the diversification) |
| `[bar]` | `{status: string, tones: Object&lt;string, string&gt;, max: number}` | draw the figure as a bar (a ratio such as a limit's use): its tone the node's status (the field `status` names, the host's word such as within, near or breach) in `tones` (status to tone: good, warn, bad ...), none without a status; words (status to the legend's words); max the full bar (default 1) |
| `[column]` | `Object` | drishti-grid ColumnDef properties for its column in the tree grid (header, width, format (value, row), cellClass, cellRenderer: drawn where the tree draws nothing of its own, the waiting mark and the bar) |

### `TreeNode` : `Object`

A node of the hierarchy.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | a unique name for the node |
| `label` | `string` | the words shown |
| `kind` | `string` | its type (a level's name: division, desk, book ...) |
| `parent` | `?TreeNode` | the node above, or null at a root |
| `children` | `TreeNode[]` | the nodes below |
| `also` | `string[]` | further parents' ids (a DAG), shown, never walked |
| `depth` | `number` | 0 at the root |
| `values` | `Object&lt;string, *&gt;` | the measures' figures by field (the data's, the host's answers and the roll-ups) |
| `data` | `Object` | the row it was read from |
| `moved` | `boolean` | part of the draft proposal |
| `lazy` | `boolean` | its children come later, from the host (TreeOptions.loadChildren), the first time it opens |
| `lazyError` | `?string` | why its children did not come (shown in their place) |

### `HierarchySource` : `Object`

How a hierarchy is read.

| Name | Type | Meaning |
|---|---|---|
| `[rows]` | `Object[]` | rows naming their parent (parentField), or each with a path (pathField or getPath) |
| `[root]` | `Object` | nested: a node with its children (childrenField) |
| `[idField='id']` | `string` | the row field holding the node's id |
| `[parentField='parent']` | `string` | the row field naming the parent's id |
| `[labelField='label']` | `string` | the row field holding the words shown |
| `[kindField='kind']` | `string` | the row field holding the node's type |
| `[childrenField='children']` | `string` | the field of a nested node holding its children |
| `[alsoField='also']` | `string` | further parents' ids (a DAG) |
| `[getPath]` | `function(Object): string[]` | a row's path of ids or names from the top (instead of parentField) |
| `[lazyField='lazy']` | `string` | a row's field that is true when the node has children the host gives later (addChildren) |
| `[measures]` | `TreeMeasure[]` | the figures: field, words, format and how they add up |

### `OutlineNode` : `Object`

A nested node of an outline (OutlineOptions.nodes).

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | a unique name for the node |
| `label` | `string` | the words shown |
| `[detail]` | `string` | a short note after the label (its kind, "opens on a click"): a muted mark |
| `[icon]` | `string` | the classes of an icon before the label |
| `[children]` | `OutlineNode[]` | the nodes below |
| `[fixed]` | `boolean` | cannot be dragged (a heading, a "drop here" row: still a place to drop on) |
| `[cls]` | `string` | more classes on its row (the host's look: a drop row, a heading) |
| `[attrs]` | `Object&lt;string, string&gt;` | the host's own data-* attributes on its row (its selectors: data-panel="trades"); other names are left out, the row's role and state stay the outline's |

### `OutlineMark` : `Object`

A mark after a node's label.

| Name | Type | Meaning |
|---|---|---|
| `text` | `string` | the words of the mark |
| `[tone='muted']` | `('muted'\|'accent'\|'link'\|'good'\|'warn'\|'bad')` | its colour |
| `[badge=false]` | `boolean` | drawn as a pill (a role, a state) rather than plain words |
| `[title]` | `string` | the words on hover (the reason, the whole text of a clipped mark) |
| `[mono=false]` | `boolean` | in the monospace face (a type, an example value) |
| `[clip=false]` | `boolean` | long text cut with an ellipsis |
| `[href]` | `string` | a link (Move to the model): drawn after the line, outside its button |
| `[attrs]` | `Object&lt;string, string&gt;` | the host's data-* attributes on the mark (its selectors) |

### `OutlineAction` : `Object`

A small button after a node's line.

| Name | Type | Meaning |
|---|---|---|
| `label` | `string` | its words (a screen reader's name; the text when no icon) |
| `[text]` | `string` | what it shows (default: the label) |
| `[title]` | `string` | the words on hover |
| `[disabled]` | `boolean` | drawn but not clickable |
| `[attrs]` | `Object&lt;string, string&gt;` | the host's data-* attributes |
| `run` | `function(import('./drishti_tree-model.js').TreeNode): void` | what a click does, given the node |

### `OutlineOptions` : `Object`

The options of an outline.

| Name | Type | Meaning |
|---|---|---|
| `[data]` | `import('./drishti_tree-model.js').HierarchySource` | the hierarchy (rows with parents, a nested root, or paths) |
| `[nodes]` | `OutlineNode[]` | or the hierarchy as nested nodes (a designer's structure); neither: an empty outline (setNodes later) |
| `[title='Node']` | `string` | the grid's heading |
| `[label]` | `string` | its name for a screen reader (default: the title) |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` | how tight the rows are |
| `[labelWidth=480]` | `number` | the width of the node's column (its marks included); a narrower panel scrolls across |
| `[openDepth=-1]` | `number` | nodes open down to this depth at the start (-1: all) |
| `[fitRows=24]` | `number` | the tree as tall as its rows, up to this many (then it scrolls) |
| `[marks]` | `function(import('./drishti_tree-model.js').TreeNode): OutlineMark[]` | the marks after a node's label |
| `[rowClass]` | `function(import('./drishti_tree-model.js').TreeNode): ?string` | more classes on a node's row |
| `[text]` | `function(import('./drishti_tree-model.js').TreeNode): string` | the words a filter looks in (default: label, id, kind) |
| `[detail]` | `function(import('./drishti_tree-model.js').TreeNode, HTMLElement): (string[]\|void)` | a node's detail: lines of text to show, or nothing after filling the box itself; no lines and an empty box: the node has no detail |
| `[onKey]` | `function(import('./drishti_tree-model.js').TreeNode, KeyboardEvent): boolean` | the host's keys on the focused node, before the outline's (true: handled) |
| `[button]` | `function(import('./drishti_tree-model.js').TreeNode): ?{label: string, title: string, attrs: Object&lt;string, string&gt;}` | the node's line as a button (its name for a screen reader, its title, the host's data-* attributes), or null: plain text |
| `[activate]` | `function(import('./drishti_tree-model.js').TreeNode, Event): void` | a click on a node's button |
| `[wire]` | `function(import('./drishti_tree-model.js').TreeNode, HTMLElement): void` | the host's own behaviour on a node's line (a drag from a field list), each time it is drawn |
| `[attrs]` | `function(import('./drishti_tree-model.js').TreeNode): ?Object&lt;string, string&gt;` | the host's data-* attributes on a node's line (a table, a folder) when it is not a button |
| `[actions]` | `function(import('./drishti_tree-model.js').TreeNode): OutlineAction[]` | small buttons after a node's line |
| `[startOpen]` | `function(import('./drishti_tree-model.js').TreeNode): boolean` | false: the branch starts closed (a date's parts) |
| `[fill=false]` | `boolean` | the node's column as wide as the panel (it follows the panel's width) |
| `[mono]` | `boolean` | the node's name in the monospace face (default: true with data, false with nodes) |
| `[selection]` | `Object` | a Selection to follow both ways (drishti-designer's: pick, set, list, has, primary, on('change')) |
| `[canDrop]` | `function(string, string, string): (boolean\|string)` | canDrop(id, target, where): true, false, or why not in words; without it a node may go anywhere but inside itself |
| `[movable]` | `boolean` | rows may be dragged and moved with Alt+arrows (default: true when canDrop or selection is given) |
| `[readOnly=false]` | `boolean` | no moves (a design that cannot change) |

### `RdpChildrenOptions` : `Object`

How the tree asks a table for children.

| Name | Type | Meaning |
|---|---|---|
| `parent` | `string` | the column holding the parent's id |
| `[key]` | `string` | the node's field its children name in `parent` (default: the node's id; a node's own row has it as data[key]) |
| `[pageRows=500]` | `number` | rows asked at a time (every page is read, up to maxPages) |
| `[maxPages=100]` | `number` | the most pages read for one node (a node with more children than that is cut, and says so) |

### `TreeOptions` : `Object`

The options of a tree.

| Name | Type | Meaning |
|---|---|---|
| `data` | `import('./drishti_tree-model.js').HierarchySource` | the hierarchy (rows with parents, a nested root, or paths) and its measures |
| `[mode='grid']` | `('grid'\|'org'\|'sunburst'\|'icicle')` | how the hierarchy is drawn: tree grid, org chart, sunburst or icicle |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` | how tight the rows are |
| `[title]` | `string` | the tree's name (the grid's first heading, the status line) |
| `[label]` | `string` | its name for a screen reader (default: the title) |
| `[modes]` | `string[]` | the modes the toolbar offers (default all four; one: no switch) |
| `[serverMeasures]` | `function(Array&lt;{id: string, path: string[], fields: string[]}&gt;): Promise&lt;Array&lt;{id: string, values: Object}&gt;&gt;` | the non-additive figures of the nodes that lack them, asked of the host (debounced), never computed here |
| `[serverDebounceMs=60]` | `number` | how long to wait before asking the host for figures, in milliseconds |
| `[explain]` | `function(Object): Promise&lt;*&gt;` | the Explain hook: given a node's context ({id, label, kind, path, field, measure, value, text, additive, values, childSum}), the explanation (drishti-core's ExplainResult, words or a node) |
| `[link]` | `{channel: string, bus: import('../../drishti-kernel/src/drishti_index.js').EventBus}` | share the selection on drishti-core's bus (a grid, a chart, a graph on the channel) |
| `[editable=false]` | `boolean` | offer the edit mode (✎ Edit (propose)): moves become one proposal for four eyes |
| `[proposalNote]` | `string` | words under the proposal (who approves, the impact) |
| `[sizeBy]` | `string` | the additive measure that sizes a partition (default: the first additive one) |
| `[colourBy]` | `string` | the measure whose bar's status colours the nodes (default: the first bar with a status) |
| `[shown]` | `string[]` | the measures an org chart box shows (default: the first two) |
| `[openDepth=1]` | `number` | nodes open down to this depth at the start (-1: all) |
| `[status]` | `string[]` | more words for the status line (the business date) |
| `[toneField]` | `string` | the node's field holding its tone word (ok, warn, bad, ...): it colours the node's mark (sunburst, icicle) in place of its kind; a node without a known word keeps the default colour |
| `[statusField='status']` | `string` | the node's field holding its status word, drawn as a chip beside the label in the grid, the org chart and the outline (the word is always shown) |
| `[statusTones]` | `Object&lt;string, string&gt;` | the host's status words to tones (good, warn, bad, info, muted): a word not named is drawn muted |
| `[notices]` | `Array&lt;{id: string, text: string, tone: string}&gt;` | facts about the whole tree ("partial data", "as of 10:04"), one status line in the card chrome, announced once (setNotices changes them) |
| `[emptyText]` | `string` | the side panel's words when nothing is selected |
| `[download]` | `function(string, (string\|Blob), string): void` | saves an export (default: drishti-core's download) |
| `[chrome=true]` | `boolean` | false: the view alone (no toolbar, breadcrumbs, side panel or status line), for a screen with its own |
| `[grid]` | `import('./drishti_tree-hooks.js').TreeGridHooks` | the host's look in the tree grid (its columns, a row's class, widths) |
| `[loadChildren]` | `function(import('./drishti_tree-hooks.js').TreeChildrenRequest): Promise&lt;Object[]&gt;` | a lazy node's children (rows, read as the data's), asked the first time it is open |
| `[lazyText='loading…']` | `string` | the waiting row's words while a lazy node's children are asked |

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

# drishti-graph-core

The graph: networks cyclic or acyclic on a canvas for thousands of nodes; force (seeded), layered (DAG), radial, circular and grouped layouts; zoom, pan, minimap and fit; neighbours expanded on demand; the shortest path; groups collapsed by an attribute and filters by type; size and colour by a measure with a legend; pin, multi-select and lasso; a selection panel with Explain; linked selection; export (PNG, SVG, data); keyboard and an adjacency table; live updates; the lineage preset; the view's graph panel

Bundle `elements/drishti-graph-core/drishti_graph_core.js`, global `Drishti.elements.graph_core`, declarations `elements/drishti-graph-core/drishti-graph-core.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 163,328 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md), [`drishti-inputs-core`](drishti-inputs-core.md) |
| Asks the registry for (needs) | `graph.panel` |
| Custom elements | `<drishti-graph>` |

## drishti_graph-model.js

### class `GraphModel`

The graph's nodes and edges with their adjacency.

#### `new GraphModel(data, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[data]` | `GraphData` |  |
| `[o]` | `{bus: EventBus}` | the bus its events go on (default its own) |

#### `GraphModel.setData(data)`

Replaces every node and edge.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `GraphData` |  |

Returns `void`.

#### `GraphModel.applyTransaction(tx)`

Applies a change by id: nodes added, updated (merged) and removed with their edges; edges added, updated and removed.

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `GraphTransaction` |  |

Returns `{addedNodes: string[], removedNodes: string[], addedEdges: string[], removedEdges: string[], updated: number}`.

#### `GraphModel.node(id)`

A node by id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`.

#### `GraphModel.nodeList()`

Every node, in the order given.

Returns `Object[]`.

#### `GraphModel.edgeList()`

Every edge, in the order given.

Returns `Object[]`.

#### `GraphModel.edgesOf(id, dir)`

The edges at a node: out, in or both.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[dir='both']` | `('out'\|'in'\|'both')` |  |

Returns `Object[]`.

#### `GraphModel.neighbours(id, dir)`

A node's neighbours (each once), by direction.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[dir='both']` | `('out'\|'in'\|'both')` |  |

Returns `string[]`.

#### `GraphModel.degree(id)`

How many edges meet a node.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `number`.

#### `GraphModel.types()`

The node types with their counts, in the order first met.

Returns `Array&lt;{type: string, count: number}&gt;`.

#### `GraphModel.fields()`

The attributes (text fields) and measures (number fields) the nodes carry, for the group, size and colour pickers.

Returns `{attributes: string[], measures: string[]}`.

#### `GraphModel.find(words, limit)`

Finds nodes by words in their id or label (case ignored), best first: an exact id, a label that starts with them, then any.

| Parameter | Type | Meaning |
|---|---|---|
| `words` | `string` |  |
| `[limit=20]` | `number` |  |

Returns `Object[]`.

#### `GraphModel.toData()`

The data as given back (for export and a host's save): nodes and edges as plain objects.

Returns `GraphData`.

## drishti_graph-algo.js

### `adjacency(g)`

The adjacency of a node list: for each id its edges out and in.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |

Returns `Map&lt;string, {out: Object[], in: Object[]}&gt;`.

### `shortestPath(g, from, to, o)`

The shortest path between two nodes: the fewest hops (breadth first), or the least cost when cost is given (Dijkstra; a cost is never negative). Directed graphs follow the arrows unless directed is false.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `from` | `string` |  |
| `to` | `string` |  |
| `[o]` | `{directed: boolean, cost: function(Object): number}` | cost: an edge's cost (e.g. (e) =&gt; 1 / e.weight); default one hop |

Returns `?{nodes: string[], edges: string[], cost: number}`: null when there is none.

### `rings(g, root, depth)`

The rings around a node: each node's hops from it (either direction), to a depth.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `root` | `string` |  |
| `[depth=Infinity]` | `number` |  |

Returns `Map&lt;string, number&gt;`.

### `components(g)`

The connected components (arrows ignored), largest first.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |

Returns `string[][]`.

### `layers(g, o)`

The layers of a directed graph: its cycles broken (the edges back to a node still on the walk, found depth first from the nodes nothing points to, are read reversed), then each node on the longest path from a source, then pulled down next to what it feeds. A rank given (rank(node) =&gt; number: the lineage's stages) wins over the computed one.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `{rank: function(Object): ?number}` |  |

Returns `{layer: Map&lt;string, number&gt;, reversed: Set&lt;string&gt;, count: number}`.

### `topBy(nodes, measure, n)`

The nodes largest by a measure (missing values last).

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `Object[]` |  |
| `measure` | `string` |  |
| `n` | `number` |  |

Returns `Object[]`.

## drishti_graph-force.js

### `seededRandom(seed)`

A seeded random generator (mulberry32): the same seed, the same numbers.

| Parameter | Type | Meaning |
|---|---|---|
| `seed` | `number` |  |

Returns `function(): number`: numbers in [0, 1).

### `forceLayout(g, o)`

The force layout's positions.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `{seed: number, iterations: number, start: Map&lt;string, {x: number, y: number}&gt;, fixed: Map&lt;string, {x: number, y: number}&gt;, spacing: number, theta: number}` | theta: Barnes-Hut's accuracy (0.9; lower is slower and closer) |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

### `forceSteps(g, o)`

The force layout step by step (a generator), for a view that lays out a large graph a few steps a frame (the page stays responsive, and the picture settles in front of the user unless motion is reduced): each yield is {step, steps, positions()}; the return value is the final positions, as forceLayout's.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `Object` | as forceLayout's |

Returns `Generator&lt;{step: number, steps: number, positions: function(): Map&lt;string, {x: number, y: number}&gt;}, Map&lt;string, {x: number, y: number}&gt;&gt;`.

## drishti_graph-layout-solve.js

### `packLayoutRequest(name, g, lo)`

Reduces the page's graph and options to a request's plain data. The rank function is evaluated here, on each node, into a number; the order of the nodes and edges is kept (the layout depends on it).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[lo]` | `Object` | the layout's options |

Returns `{name: string, nodes: Object[], edges: Object[], options: Object}`.

### `wireRequest(req, id)`

A request in its wire form: the nodes and edges as typed arrays over one table of distinct values, so the request crosses to the worker as a handful of transferred buffers (no structured clone of 15,000 objects on the page's thread). A value is a table index (-1: absent); numbers that may be absent are NaN.

| Parameter | Type | Meaning |
|---|---|---|
| `req` | `{name: string, nodes: Object[], edges: Object[], options: Object}` | what packLayoutRequest answers |
| `id` | `number` |  |

Returns `{message: Object, transfer: ArrayBuffer[]}`: the message to post and what to transfer with it.

### `unwireRequest(m)`

The plain request a wire message stands for (what solveLayout reads), made in the worker.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `{id: number, name: string, options: Object, wire: Object}` |  |

Returns `LayoutRequest`.

### `solveLayout(m)`

Runs a request: the layout of its graph. Positions come back as [id, x, y] lists (a Map of objects does not cross a worker's boundary as itself).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `LayoutRequest` |  |

Returns `{id: number, ok: boolean, positions: Array&lt;Array&lt;*&gt;&gt;, frames: Object[]}`: the positions as [id, x, y] lists; for a wire request (wireRequest) `ids` and `xy` (a Float64Array of x, y pairs) in place of `positions`.

### `positionsFromList(list)`

Positions from a worker's answer.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;Array&lt;*&gt;&gt;` | [id, x, y] lists |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

### `positionsFromWire(ids, xy)`

Positions from a worker's wire answer.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `Array&lt;*&gt;` |  |
| `xy` | `Float64Array` | x, y pairs in the order of ids |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

## drishti_graph-layout-client.js

### `GRAPH_LAYOUT_WORKER`

The worker's file, relative to the static root.

### `LAYOUT_WORKER_THRESHOLD`

The size (nodes plus edges) from which a layout goes to the worker, unless the option says otherwise.

### class `LayoutClient`

Lays graphs out off the page's thread.

#### `new LayoutClient(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{url: string, Worker: function}` | url: the worker's address (default: the static one); Worker: the class to start (default the page's) |

#### `LayoutClient.usable()`

Whether a worker can take a request (one exists and has not failed).

Returns `boolean`.

#### `LayoutClient.run(name, g, lo)`

Lays a graph out in the worker. Resolves with the positions (a Map) and frames, with null when a newer request superseded this one, and rejects when the worker failed (the caller then lays out on the page).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[lo]` | `Object` | the layout's options |

Returns `Promise&lt;?{positions: Map&lt;string, {x: number, y: number}&gt;, frames: Object[]}&gt;`.

#### `LayoutClient.destroy()`

Ends the worker.

Returns `void`.

## drishti_graph-layout.js

### `LAYOUTS`

The layouts by name, in the order the picker lists them.

### `layout(name, g, o)`

The positions of a layout by name.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of LAYOUTS |
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `LayoutOptions` |  |

Returns `{positions: Map&lt;string, {x: number, y: number}&gt;, frames: Array&lt;{id: string, label: string, x: number, y: number, w: number, h: number}&gt;}`: frames: the grouped layout's group frames (empty for the others).

### `layeredLayout(g, o)`

The layered layout: layers of a directed graph (cycles broken), each ordered by its neighbours' barycentres (sweeps down and up).

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `LayoutOptions` |  |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

### `radialLayout(g, o)`

The radial layout: the root at the centre, each ring of hops on a circle, a ring ordered by its parent's angle; nodes the root cannot reach on an outer ring.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `LayoutOptions` |  |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

### `circularLayout(g, o)`

The circular layout: every node on one circle, by type then label.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `LayoutOptions` |  |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

### `groupedLayout(g, o)`

The grouped layout: a frame per group packed on shelves, the most connected group first, its nodes in a grid of one to three columns inside (the most connected first).

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `LayoutOptions` |  |

Returns `{positions: Map&lt;string, {x: number, y: number}&gt;, frames: Array&lt;{id: string, label: string, x: number, y: number, w: number, h: number}&gt;}`.

### `presetLayout(g)`

The preset layout: the positions the nodes carry (x, y); a node without one is put on a row under the others.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

### `bounds(points)`

The box around positions.

| Parameter | Type | Meaning |
|---|---|---|
| `points` | `Iterable&lt;{x: number, y: number}&gt;` |  |

Returns `{x: number, y: number, w: number, h: number}`.

## drishti_graph-scene.js

### `SHAPES`

The node shapes, in the order types take them.

### `EDGE_LINES`

The line styles of an edge.

### `EDGE_ENDS`

The ends an edge can have at its target.

### `groupId(attr, value)`

The id of a group's node.

| Parameter | Type | Meaning |
|---|---|---|
| `attr` | `string` | the attribute grouped by |
| `value` | `string` | its value |

Returns `string`.

### `visibleGraph(model, st, measures)`

The visible graph: filtered, collapsed and grouped (no encodings yet).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_graph-model.js').GraphModel` |  |
| `st` | `SceneState` |  |
| `measures` | `Object&lt;string, GraphMeasure&gt;` |  |

Returns `{nodes: Object[], edges: Object[], groups: Map&lt;string, string[]&gt;, memberOf: Map&lt;string, string&gt;}`.

### `encode(vis, st, o)`

The encodings of a visible graph: each node's radius, colour and shape, each edge's width, and the legend.

| Parameter | Type | Meaning |
|---|---|---|
| `vis` | `{nodes: Object[], edges: Object[]}` | from visibleGraph |
| `st` | `SceneState` |  |
| `o` | `{theme: import('../../drishti-visual/src/drishti_index.js').VisualTheme, types: Object&lt;string, GraphType&gt;, typeOrder: string[], radius: number[], measures: Object&lt;string, GraphMeasure&gt;, format: function(string, *): string, edgeTypes: Object&lt;string, GraphEdgeType&gt;}` | radius: [smallest, largest] in pixels at zoom 1 |

Returns `{nodes: Map&lt;string, {r: number, colour: string, shape: string}&gt;, edges: Map&lt;string, {width: number, colour: ?string, line: string, end: string, flow: boolean, word: ?string}&gt;, legend: GraphLegend}`.

## drishti_graph-canvas.js

### `pointInPolygon(x, y, poly)`

Whether a point is inside a polygon (even-odd rule).

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `y` | `number` |  |
| `poly` | `Array&lt;{x: number, y: number}&gt;` |  |

Returns `boolean`.

### class `HitIndex`

The buckets of node positions, to find a node under a point without looking at every node.

#### `new HitIndex(items, cell)`

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Array&lt;{id: string, x: number, y: number, r: number}&gt;` |  |
| `[cell=40]` | `number` | the bucket's side in layout units |

#### `HitIndex.at(x, y, slack)`

The nearest item whose circle (grown by slack) holds the point.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` | layout units |
| `y` | `number` |  |
| `[slack=0]` | `number` |  |

Returns `?{id: string, x: number, y: number, r: number}`.

### `shapePath(ctx, shape, x, y, r)`

A node's outline as a path on a 2D context (the caller fills or strokes it).

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `CanvasRenderingContext2D` |  |
| `shape` | `string` | one of SHAPES |
| `x` | `number` |  |
| `y` | `number` |  |
| `r` | `number` |  |

Returns `void`.

### class `CanvasRenderer`

Draws frames of the graph on a canvas.

#### `new CanvasRenderer(canvas)`

| Parameter | Type | Meaning |
|---|---|---|
| `canvas` | `HTMLCanvasElement` |  |

#### `CanvasRenderer.resize(w, h, ratio)`

Sizes the canvas to its box (and the screen's pixel ratio).

| Parameter | Type | Meaning |
|---|---|---|
| `w` | `number` | css pixels |
| `h` | `number` |  |
| `[ratio]` | `number` |  |

Returns `void`.

#### `CanvasRenderer.draw(f, t)`

Draws one frame.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Frame` |  |
| `t` | `Transform` |  |

Returns `void`.

#### `CanvasRenderer.drawMinimap(f, box, view, viewSize)`

Draws the minimap: every node as a dot, and the view's window.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Frame` |  |
| `box` | `{x: number, y: number, w: number, h: number}` | the layout's bounds |
| `view` | `Transform` | the main view's transform |
| `viewSize` | `{w: number, h: number}` | the main view's size in css pixels |

Returns `Transform`: the minimap's own transform (its clicks are read with it).

## drishti_graph-export.js

### `toSvg(f, box, o)`

The graph as drawn, as an SVG document: every visible node and edge at the layout's positions, the labels, arrows on a directed graph, the path and the selection in the accent.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `import('./drishti_graph-canvas.js').Frame` |  |
| `box` | `{x: number, y: number, w: number, h: number}` | the layout's bounds |
| `[o]` | `{title: string}` |  |

Returns `string`.

### `nodesTable(nodes, columns)`

The nodes as a table (the fields given, each with its header), for CSV, Excel or a grid.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `Object[]` |  |
| `columns` | `Array&lt;{field: string, header: string, type: string, format: *}&gt;` |  |

Returns `import('../../drishti-values/src/drishti_index.js').ExportTable`.

### `edgesTable(edges, labelOf, wordsOf)`

The edges as a table: source, target, label, type, weight.

| Parameter | Type | Meaning |
|---|---|---|
| `edges` | `Object[]` |  |
| `[labelOf]` | `function(string): string` | a node's label by id |
| `[wordsOf]` | `function(Object): string` | an edge's type words (the host's labels of its status and type; default its type) |

Returns `import('../../drishti-values/src/drishti_index.js').ExportTable`.

### `graphCsv(nodes, edges, columns, wordsOf)`

The nodes and edges as CSV (two sections in one file: the nodes, a blank line, the edges).

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `Object[]` |  |
| `edges` | `Object[]` |  |
| `columns` | `Array&lt;{field: string, header: string, type: string, format: *}&gt;` | the node columns |
| `[wordsOf]` | `function(Object): string` | an edge's type words |

Returns `string`.

### `adjacencyRows(nodes, edges, directed, wordsOf)`

The adjacency table, the graph's text alternative: one row per node with its type, what it points to and what points to it (each by label, with the edge's label), its degree. Sorted by label.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `Object[]` |  |
| `edges` | `Object[]` |  |
| `directed` | `boolean` | false: one list of neighbours |
| `[wordsOf]` | `function(Object): string` | an edge's type words, added after its label |

Returns `Array&lt;{id: string, label: string, type: string, out: string[], in: string[], degree: number}&gt;`.

## drishti_graph-terminal.js

### `COMMANDS`

The commands, in the order help lists them.

### `FUNCTION_KEYS`

The function keys of the terminal mode and the command each runs.

### `words(line)`

Splits a command line into words (double quotes keep spaces: find "ACME Bank").

| Parameter | Type | Meaning |
|---|---|---|
| `line` | `string` |  |

Returns `string[]`.

### `runCommand(G, line)`

Runs one command line on a Graph; resolves with the lines of its answer (an error is a line, never a throw).

| Parameter | Type | Meaning |
|---|---|---|
| `G` | `Object` | the Graph (model, selection, select, findPath, expand, collapse, setLayout, setGroupBy, setSizeBy, setColourBy, setTypes, pin, unpin, hide, explain, export, fit, clearSelection, clearPath, centerOn, fields, layouts, state) |
| `line` | `string` |  |

Returns `Promise&lt;TerminalLine[]&gt;`.

### `complete(G, line)`

Completes the last word of a line (Tab): the command words first, then what the command takes.

| Parameter | Type | Meaning |
|---|---|---|
| `G` | `Object` | the Graph |
| `line` | `string` |  |

Returns `string[]`: the candidates for the last word, best first (at most 12).

## drishti_graph-diff.js

### `DIFF_MARKS`

The marks of a diff, and the tone and glyph each draws with.

### `addedEdgeId(e)`

The id an added edge will have: its own, else source then an arrow then target.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `Object` |  |

Returns `string`.

### `diffMarks(model, d)`

The marks of a diff against the model: a Map of node ids and a Map of edge ids to 'added', 'removed' or 'changed', the rows of the change table (what, id, label, change, fields) and the ids named that the model does not have (left out of the marks, reported).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_graph-model.js').GraphModel` |  |
| `d` | `GraphDiff` |  |

Returns `{nodes: Map&lt;string, string&gt;, edges: Map&lt;string, string&gt;, rows: Array&lt;{what: string, id: string, label: string, change: string, fields: string}&gt;, unknown: string[]}`.

### `diffCounts(marks)`

How many of each mark a diff has (nodes and edges together).

| Parameter | Type | Meaning |
|---|---|---|
| `marks` | `{nodes: Map&lt;string, string&gt;, edges: Map&lt;string, string&gt;}` |  |

Returns `{added: number, removed: number, changed: number}`.

### `quietNodes(model, marks)`

The nodes a "changes only" view leaves out: those that carry no mark and touch no marked edge.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_graph-model.js').GraphModel` |  |
| `marks` | `{nodes: Map&lt;string, string&gt;, edges: Map&lt;string, string&gt;}` |  |

Returns `string[]`.

## drishti_graph-chrome.js

### `GRAPH_MODES`

The modes of the graph: inspector (the default), table (B) and terminal (C).

## drishti_graph-base.js

### `GRAPH_EVENTS`

The events of the graph, on its bus and as drishti:&lt;kebab-name&gt; DOM events on its host.

### class `GraphBase`

The graph's engine room: options, state, the pipeline and the drawing.

#### `new GraphBase(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the graph fills |
| `options` | `GraphOptions` |  |

#### `GraphBase.recompute(relayout)`

What is visible, its encodings and (when the topology changed) its layout; then a frame.

| Parameter | Type | Meaning |
|---|---|---|
| `relayout` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

#### `GraphBase.draw()`

Draws on the next frame (several changes in one frame draw once).

Returns `void`.

#### `GraphBase.drawNow()`

Draws now: the canvas, the minimap, the status line and the canvas's words for a screen reader.

Returns `void`.

#### `GraphBase.stats()`

What the last frame drew and how long it took, and the layout's time.

Returns `{nodes: number, edges: number, labels: number, frameMs: number, layoutMs: ?number, path: number, hidden: number}`.

#### `GraphBase.toScreen(id)`

A node's place on the screen (css pixels in the canvas), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?{x: number, y: number}`.

#### `GraphBase.toLayout(x, y)`

A screen point in layout units.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `y` | `number` |  |

Returns `{x: number, y: number}`.

#### `GraphBase.fit(ids)`

Fits the whole graph (or the selection's nodes) in the view.

| Parameter | Type | Meaning |
|---|---|---|
| `[ids]` | `string[]` |  |

Returns `void`.

#### `GraphBase.zoomAt(x, y, f)`

Zooms by a factor around a screen point.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `y` | `number` |  |
| `f` | `number` |  |

Returns `void`.

#### `GraphBase.zoomBy(f)`

Zooms by a factor around the middle of the view.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `number` |  |

Returns `void`.

#### `GraphBase.panTo(tx, ty)`

Moves the view.

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `number` |  |
| `ty` | `number` |  |

Returns `void`.

#### `GraphBase.centerOn(id)`

Centres the view on a node.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `GraphBase.nodeAt(x, y)`

The node under a screen point.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `y` | `number` |  |

Returns `?{id: string}`.

#### `GraphBase.state()`

The view's state: mode, density, layout, group, size, colour.

Returns `Object`.

#### `GraphBase.visibleNodes()`

The visible nodes (groups as one node).

Returns `Object[]`.

#### `GraphBase.visibleEdges()`

The visible edges.

Returns `Object[]`.

#### `GraphBase.nodeOrGroup(id)`

A visible node or group by id, else the model's node.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`.

#### `GraphBase.lookOf(id)`

A node's drawn look.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?{r: number, colour: string, shape: string}`.

#### `GraphBase.positionOf(id)`

A node's layout position.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?{x: number, y: number}`.

#### `GraphBase.measureList()`

The measures: those given, then the other numbers the nodes carry.

Returns `import('./drishti_graph-scene.js').GraphMeasure[]`.

#### `GraphBase.measureLabel(f)`

A measure's words.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `string` |  |

Returns `string`.

#### `GraphBase.formatMeasure(f, v)`

A measure's value as text by its format.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `string` |  |
| `v` | `*` |  |

Returns `string`.

#### `GraphBase.typeLabel(t)`

A type's words.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `string` |  |

Returns `string`.

#### `GraphBase.fields()`

The attributes and measures of the nodes.

Returns `{attributes: string[], measures: string[]}`.

#### `GraphBase.legend()`

The legend with the types (counts, drawn or not).

Returns `import('./drishti_graph-scene.js').GraphLegend`.

#### `GraphBase.neighbourList(id)`

A visible node's neighbours with the edge and its direction.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Array&lt;{node: Object, edge: Object, dir: string}&gt;`.

#### `GraphBase.groupCount()`

The groups drawn.

Returns `number`.

#### `GraphBase.edgeWords(e)`

An edge's type words for the tables and the exports: the host's label of its status or type word, else the words themselves (status first).

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `Object` |  |

Returns `string`.

#### `GraphBase.edgeLabel(id)`

An edge's label.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `string`.

#### `GraphBase.on(name, fn)`

Listens to one of GRAPH_EVENTS.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object, string): void` |  |

Returns `function(): void`: stops listening.

## drishti_graph-pointer.js

### `neighbourInDirection(from, candidates, dir)`

The neighbour of a node that lies best in a direction: the smallest angle off the direction, then the nearest.

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `{x: number, y: number}` |  |
| `candidates` | `Array&lt;{id: string, x: number, y: number}&gt;` |  |
| `dir` | `('left'\|'right'\|'up'\|'down')` |  |

Returns `?string`.

## drishti_graph-view.js

### class `Graph`

The graph, drawn: the plain JavaScript API every host uses.

#### `new Graph(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `import('./drishti_graph-base.js').GraphOptions` |  |

#### `Graph.selection()`

The selected node ids.

Returns `string[]`.

#### `Graph.select(ids, o)`

Selects nodes (add: to the selection; silent: not published on the bus).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |
| `[o]` | `{add: boolean, silent: boolean, from: string}` |  |

Returns `void`.

#### `Graph.clearSelection()`

Clears the selection.

Returns `void`.

#### `Graph.setFocus(id, o)`

The keyboard's node (announced, outlined).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `?string` |  |
| `[o]` | `{quiet: boolean}` |  |

Returns `void`.

#### `Graph.highlight(ids, o)`

Marks nodes: each is drawn with a ring and the others are dimmed unless dim is false (null or empty: none marked). The selection is kept.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `?string[]` |  |
| `[o]` | `{label?: string, dim?: boolean}` | label: the words for the mark (shown in the status line, announced); dim false: ring only, nothing dimmed |

Returns `void`.

#### `Graph.findPath(from, to)`

The shortest path between two visible nodes, highlighted (the fewest hops, or the least cost by 1 / weight with weightedPath).

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `string` |  |
| `to` | `string` |  |

Returns `?{nodes: string[], edges: string[], cost: number}`.

#### `Graph.showPath(p)`

Shows a path a host knows (a lineage, a chain of ownership): its nodes and edges drawn as the found path is, the view fitted to it. The edges are optional (the edges between consecutive nodes are used); nodes not drawn are left out.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{nodes: string[], edges?: string[], label?: string}` |  |

Returns `?{nodes: string[], edges: string[], cost: null, label: string}`: null when no node of it is drawn.

#### `Graph.pathNow()`

The path drawn, or null.

Returns `?{nodes: string[], edges: string[], cost: number}`.

#### `Graph.clearPath()`

Clears the path.

Returns `void`.

#### `Graph.expand(id)`

Shows a node's neighbours: the host's lazy hook (expand option) adds them; without one, what was collapsed below or hidden next to it comes back.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Promise&lt;{added: number}&gt;`.

#### `Graph.expandAround(id)`

Expands around a node by the host's `expand` option (the call gets {id, node, ...the node}); what comes back is added by one transaction, and an answer that carries `hidden` (the host's count of edges it did not send) sets the caption. Announced once. Without the option nothing is asked (the quiet `expand` brings back what was hidden).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Promise&lt;{added: number, hidden: ?number}&gt;`.

#### `Graph.setCaption(c, o)`

Sets the caption under the canvas: the host's own text, or its count of edges it did not send ("12 of 40 edges shown; 28 hidden"). The number is the host's: the library never counts what it was not sent. null clears it. The words are announced when they change.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `?{hidden: ?number, text: ?string}` |  |
| `[o]` | `{silent: boolean}` | silent: not announced |

Returns `void`.

#### `Graph.captionText()`

The caption's words now, or an empty text.

Returns `string`.

#### `Graph.setNotices(list)`

Sets the notices under the canvas: [{id, text, tone}] (tone ok is good). The slot is a polite live region: a notice is read once, when its id first appears or its words change, and a list set again unchanged touches nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;{id: string, text: string, tone: ?string}&gt;` |  |

Returns `void`.

#### `Graph.diff(d, o)`

Shows what changed between two states (the host computed it): added nodes and edges join the picture (one transaction the diff owns), removed ones stay drawn ghosted, changed ones are marked, each with a glyph (+ - ~) and a tone; the legend counts them and a Changes table lists them. An earlier diff is cleared first. Ids the model does not have are left out and reported by diffNow().unknown.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `import('./drishti_graph-diff.js').GraphDiff` |  |
| `[o]` | `{label: string}` | words for the status line |

Returns `{added: number, removed: number, changed: number, unknown: string[]}`.

#### `Graph.diffNow()`

The diff now: its counts, the rows of the change table and the ids it named that the graph does not have.

Returns `{active: boolean, label: string, added: number, removed: number, changed: number, rows: Object[], unknown: string[], changesOnly: boolean}`.

#### `Graph.clearDiff(quiet)`

Takes the diff off: what it added leaves (exactly that), the ghosts and marks go, "changes only" is undone. The data is as it was before.

| Parameter | Type | Meaning |
|---|---|---|
| `[quiet]` | `boolean` | no event (a new diff follows) |

Returns `void`.

#### `Graph.setChangesOnly(on)`

Draws only what changed: the unmarked nodes that touch no marked edge are left out (through the hidden set; undone with false).

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `Graph.collapse(id)`

Hides what is below a node (reached only through it).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Promise&lt;void&gt;`.

#### `Graph.setGroupBy(attr)`

Folds the nodes into groups by an attribute (null: none).

| Parameter | Type | Meaning |
|---|---|---|
| `attr` | `?string` |  |

Returns `Promise&lt;void&gt;`.

#### `Graph.openGroup(gid)`

Opens a group: its members drawn.

| Parameter | Type | Meaning |
|---|---|---|
| `gid` | `string` |  |

Returns `Promise&lt;void&gt;`.

#### `Graph.setGroupCounts(counts)`

Sets the size of each group when its members are not all loaded (see GraphOptions.groupCounts); null goes back to counting the members loaded.

| Parameter | Type | Meaning |
|---|---|---|
| `counts` | `?(Object&lt;string, number&gt;\|function(string, string): ?number)` |  |

Returns `Promise&lt;void&gt;`.

#### `Graph.pin(ids)`

Pins nodes where they are (every layout keeps them).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

#### `Graph.unpin(ids)`

Unpins nodes.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

#### `Graph.hide(ids)`

Leaves nodes out of the picture.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `Promise&lt;void&gt;`.

#### `Graph.showAll()`

Draws every node again (hidden and collapsed ones).

Returns `Promise&lt;void&gt;`.

#### `Graph.toggleType(type)`

Draws a type or leaves it out.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |

Returns `Promise&lt;void&gt;`.

#### `Graph.setTypes(types)`

Draws only these types.

| Parameter | Type | Meaning |
|---|---|---|
| `types` | `string[]` |  |

Returns `Promise&lt;void&gt;`.

#### `Graph.setSizeBy(m)`

Node size by a measure (null: one size).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `?string` |  |

Returns `void`.

#### `Graph.setColourBy(f)`

Node colour by an attribute or a measure.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `string` |  |

Returns `void`.

#### `Graph.setLayout(name)`

Switches the layout (pinned nodes stay; the move is animated unless motion is reduced).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of LAYOUTS |

Returns `Promise&lt;void&gt;`.

#### `Graph.setMode(mode)`

Switches the mode (A, B or C; the same graph, selection and layout).

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `string` |  |

Returns `void`.

#### `Graph.setDensity(d)`

Switches the density.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `string` |  |

Returns `void`.

#### `Graph.explain(id)`

Explains a node through the host's hook, drawn in the inspector (A), the card (B) or the answers (C).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Promise&lt;*&gt;`.

#### `Graph.export(kind)`

Exports what is drawn: png (2×), svg, csv (nodes then edges) or json (the data); saved through the download option or the browser.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `('png'\|'svg'\|'csv'\|'json')` |  |

Returns `{name: string, content: (string\|Blob), type: string}`.

#### `Graph.toggleAdjacency(on)`

Shows or hides the adjacency table (the text alternative).

| Parameter | Type | Meaning |
|---|---|---|
| `[on]` | `boolean` |  |

Returns `boolean`: shown.

#### `Graph.toggleLasso()`

The lasso tool on or off (Alt-drag is the lasso without it).

Returns `boolean`.

#### `Graph.setData(data)`

Replaces the data (the view's state stays; a new layout).

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `import('./drishti_graph-model.js').GraphData` |  |

Returns `Promise&lt;void&gt;`.

#### `Graph.applyTransaction(tx)`

A live change by id (nodes and edges added, updated, removed): drawn at most once a throttle window, the picture moving little (the force layout starts from where the nodes are).

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `import('./drishti_graph-model.js').GraphTransaction` |  |

Returns `Promise&lt;void&gt;`: resolves when it is drawn.

#### `Graph.command(line)`

Runs a terminal command (any mode may call it; the terminal mode prints the answer).

| Parameter | Type | Meaning |
|---|---|---|
| `line` | `string` |  |

Returns `Promise&lt;Array&lt;{text: string, tone: string, node: string}&gt;&gt;`.

#### `Graph.getState()`

The view's state for a host to keep (mode, density, layout, encodings, filters, selection, pins).

Returns `Object`.

#### `Graph.setState(s)`

Puts a kept state back.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `Object` |  |

Returns `Promise&lt;void&gt;`.

#### `Graph.destroy()`

Removes the graph from its element.

Returns `void`.

## drishti_graph-lineage.js

### `LINEAGE_STAGES`

The stages of a lineage by default, in their order.

### `lineageOptions(spec, more)`

The graph's options for a lineage: the layered layout left to right with each stage a column, the stages as types (shape, colour, words), directed edges, colour by stage.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `LineageSpec` |  |
| `[more]` | `Object` | options to add (mode, explain, onLink, height ...) |

Returns `import('./drishti_graph-base.js').GraphOptions`.

### `lineageHealth(spec)`

A lineage's health: how many nodes of each status, and the nodes downstream of a bad one (what its failure reaches).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `LineageSpec` |  |

Returns `{counts: Object&lt;string, number&gt;, affected: string[]}`.

## drishti_graph-panel.js

### `panelGraphOptions(data, o)`

The graph's options for a view's graph panel.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `{nodes: Object[], edges: Object[], layout: string, title: string}` | the panel's data |
| `[o]` | `{onLink: function(Object): void, density: string, height: number}` |  |

Returns `import('./drishti_graph-base.js').GraphOptions`.

### `drawGraphPanel(el, data, o)`

Draws a view's graph panel into its container (again, after a theme change or new data: the graph is replaced).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the panel's chart container |
| `data` | `Object` | the panel's data |
| `[o]` | `{onLink: function(Object): void, density: string}` |  |

Returns `Graph`.

## drishti_graph-element.js

### `GRAPH_ELEMENT`

The element's tag name.

### `defineGraphElement(registry, win)`

Defines &lt;drishti-graph&gt; in a registry (once; the bundle does it when it loads in a page).

| Parameter | Type | Meaning |
|---|---|---|
| `[registry]` | `CustomElementRegistry` | default: the window's |
| `[win]` | `Window` | the window whose HTMLElement the element extends |

Returns `boolean`: whether it was defined now.

## drishti_index.js

### `install(root)`

Starts drishti-graph in a page: defines &lt;drishti-graph&gt; (the bundle calls it when it loads; nothing happens without a document).

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-graph-core

### `GraphOptions` : `Object`

The graph's options.

| Name | Type | Meaning |
|---|---|---|
| `data` | `import('./drishti_graph-model.js').GraphData` | the nodes and edges |
| `[mode='inspector']` | `('inspector'\|'table'\|'terminal')` | A (the default), B or C |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` | how tight the toolbar and tables are |
| `[layout='force']` | `('force'\|'layered'\|'radial'\|'circular'\|'grouped'\|'preset')` | how the nodes are placed |
| `[layoutOptions]` | `import('./drishti_graph-layout.js').LayoutOptions` | seed, direction, root, rank, groupBy, spacing |
| `[title]` | `string` | the heading of the card |
| `[types]` | `Object&lt;string, import('./drishti_graph-scene.js').GraphType&gt;` | each type's label, shape and colour |
| `[measures]` | `import('./drishti_graph-scene.js').GraphMeasure[]` | the measures the nodes carry (their words, format, additivity) |
| `[groupBy]` | `?string` | fold the nodes into groups by this attribute |
| `[groupCounts]` | `?(Object&lt;string, number&gt;\|function(string, string): ?number)` | the size of each group when its members are not all loaded: a map by group value (or group id), or a function (value, id) to a count; a group without one shows the members loaded |
| `[toolbar='top']` | `('top'\|'overlay'\|'none')` | the toolbar above the canvas, floating over it, or left out (a host draws its own and calls the API) |
| `[sizeBy]` | `?string` | node size by this measure |
| `[colourBy='type']` | `?string` | node colour by an attribute or a measure |
| `[typesOff]` | `string[]` | types not drawn at first |
| `[link]` | `{channel: string}` | linked selection on drishti-core's bus (a drishti-grid joins with linkGrid, a chart with its link) |
| `[explain]` | `function(Object): Promise&lt;*&gt;` | the Explain hook: a node's context ({kind: 'node', id, label, type, node, members}) to an explanation (drishti-core's ExplainResult); a host's hook |
| `[expand]` | `function(Object): Promise&lt;{nodes: Object[], edges: Object[]}&gt;` | the neighbours of a node, asked on demand (lazy) |
| `[onLink]` | `function(Object, Object): void` | a node that names an entity ({kind, id}) was opened |
| `[edgeTypes]` | `Object&lt;string, import('./drishti_graph-scene.js').GraphEdgeType&gt;` | the look of an edge by its status word, else by its type word: label, tone, line (solid, dashed, dotted), end (arrow, cross, none), flow |
| `[layoutWorker]` | `(boolean\|{threshold: number, url: string, Worker: function})` | lay a graph of threshold (default 3,000) nodes plus edges out in a module worker (needs worker-src 'self'); false: always on the page |
| `[caption]` | `{hidden: ?number, text: ?string}` | the status line under the canvas: the host's own text, or its count of edges not sent (the library never counts what it was not sent) |
| `[notices]` | `Array&lt;{id: string, text: string, tone: ?string}&gt;` | lines the host wants shown on the card, each announced once |
| `[live]` | `{throttleMs: number}` | changes by applyTransaction are drawn at most once a window (default 200 ms) |
| `[minimap=true]` | `boolean` | show the small overview map |
| `[animate=true]` | `boolean` | false (or the page's reduced motion): no animated layout |
| `[tables=true]` | `boolean` | the tables under the canvas (the selection, or the table mode's tabs) |
| `[card=true]` | `boolean` | the table mode's card at the selected node (false: the host shows the selection itself) |
| `[height]` | `number` | the canvas's height in pixels (default by mode) |
| `[openOnClick=false]` | `boolean` | a click on a node that names an entity (link) opens it (the view's graph panel) |
| `[weightedPath=false]` | `boolean` | the shortest path by cost (1 / weight) rather than by hops |
| `[download]` | `function(string): void` | who saves an exported file (name, content, type); default the browser's download |
| `[bus]` | `EventBus` | the bus linked selection goes on (default drishti-core's shared bus) |

### `Transform` : `Object`

The view's transform: screen = layout × k + (tx, ty).

| Name | Type | Meaning |
|---|---|---|
| `k` | `number` | the zoom factor |
| `tx` | `number` | the shift across, in pixels |
| `ty` | `number` | the shift down, in pixels |

### `Frame` : `Object`

What one frame draws.

| Name | Type | Meaning |
|---|---|---|
| `nodes` | `Object[]` | the visible nodes (id, label, status, pinned, _group) |
| `edges` | `Object[]` | the visible edges (id, source, target, label) |
| `pos` | `Map&lt;string, {x: number, y: number}&gt;` | each node's place in layout coordinates, by id |
| `look` | `Map&lt;string, {r: number, colour: string, shape: string}&gt;` | each node's radius, colour and shape, by id |
| `edgeLook` | `Map&lt;string, {width: number, colour: ?string, line: string, end: string, flow: boolean}&gt;` | each edge's width, colour, line, end and flow, by id |
| `frames` | `Array&lt;{id: string, label: string, x: number, y: number, w: number, h: number}&gt;` | group frames |
| `selected` | `Set&lt;string&gt;` | the ids of the selected nodes |
| `path` | `?{nodes: Set&lt;string&gt;, edges: Set&lt;string&gt;}` | the nodes and edges of the shortest path shown, or null |
| `hover` | `?string` | the node under the pointer, or null |
| `focus` | `?string` | the keyboard's node |
| `directed` | `boolean` | draw arrowheads |
| `theme` | `Object` | drishti-core's VisualTheme |
| `labelSize` | `number` | the size of the node names in pixels |
| `lasso` | `?Array&lt;{x: number, y: number}&gt;` | screen points |
| `[highlight]` | `?Set&lt;string&gt;` | nodes a search or a host marked: each drawn with a ring, the others dimmed unless dim is false |
| `[dim=true]` | `boolean` | false: the highlight rings its nodes and dims nothing |
| `[marks]` | `?{nodes: Map&lt;string, string&gt;, edges: Map&lt;string, string&gt;}` | a diff's marks (added, removed, changed) |
| `[phase=0]` | `number` | the dash offset of the edges that flow |

### `GraphDiff` : `Object`

The diff a host computed: what is new, what is gone, what changed (by id, with the names of the fields that changed).

| Name | Type | Meaning |
|---|---|---|
| `[added]` | `{nodes: ?import('./drishti_graph-model.js').GraphNodeInput[], edges: ?import('./drishti_graph-model.js').GraphEdgeInput[]}` | the new nodes and edges |
| `[removed]` | `{nodes: ?string[], edges: ?string[]}` | the ids of the nodes and edges that are gone |
| `[changed]` | `{nodes: ?Array&lt;{id: string, fields: ?string[]}&gt;, edges: ?Array&lt;{id: string, fields: ?string[]}&gt;}` | the ids of what changed, each with the names of the changed fields |

### `LayoutRequest` : `Object`

What a layout request carries.

| Name | Type | Meaning |
|---|---|---|
| `id` | `number` | the request's number; the answer carries it back, so an old answer is dropped |
| `name` | `string` | the layout |
| `nodes` | `Object[]` | {id, label, type, group, pinned, x, y, rank, &lt;the grouped attribute&gt;} |
| `edges` | `Object[]` | {source, target, weight} |
| `options` | `Object` | the layout's options with fixed and start as [id, {x, y}] lists and rank as hasRank |

### `LayoutOptions` : `Object`

A layout's input and result.

| Name | Type | Meaning |
|---|---|---|
| `[seed=7]` | `number` | the force layout's seed (the same seed, the same picture) |
| `[direction='TB']` | `('TB'\|'LR')` | the layered layout's flow: top to bottom or left to right (the lineage) |
| `[root]` | `string` | the radial layout's centre (default the node with most edges) |
| `[rank]` | `function(Object): ?number` | the layered layout's layer of a node (the lineage's stages) |
| `[groupBy]` | `string` | the grouped layout's attribute (default group, else type) |
| `[fixed]` | `Map&lt;string, {x: number, y: number}&gt;` | positions kept (pinned nodes) |
| `[start]` | `Map&lt;string, {x: number, y: number}&gt;` | positions to start from (force: the last picture, so a change moves little) |
| `[iterations]` | `number` | force: the steps (default by size) |
| `[spacing=1]` | `number` | a factor on every gap |

### `LineageSpec` : `Object`

A lineage: nodes with their stage and status, edges from what feeds to what is fed.

| Name | Type | Meaning |
|---|---|---|
| `nodes` | `Array&lt;{id: string, label: string, stage: string, status: string}&gt;` | stage: one of stages (the column); status: a badge |
| `edges` | `Array&lt;{source: string, target: string, label: string}&gt;` | what feeds what; label: words on the edge |
| `[stages]` | `string[]` | the columns, in order (default LINEAGE_STAGES) |
| `[stageLabels]` | `Object&lt;string, string&gt;` | each stage's words (default the stage, capitalised and plural) |
| `[title]` | `string` | the heading of the card |

### `GraphNodeInput` : `Object`

A node as given: any object with an id; label, type and group are read by name (or by the field names in GraphDataOptions), every other field is an attribute (a text) or a measure (a number) the encodings and the tables can use.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | a unique name for the node |
| `[label]` | `string` | default the id |
| `[type]` | `string` | what kind of node it is (a filter and a shape) |
| `[group]` | `string` | a parent group (a frame in the grouped layout) |
| `[link]` | `{kind: string, id: string}` | an entity a click opens (the view's graph panel) |
| `[status]` | `string` | a badge: ok, warn, bad, stale, running (the lineage preset) |
| `[x]` | `number` | a position given (the preset layout) |
| `[y]` | `number` | the position's height, with x |
| `[pinned]` | `boolean` | keeps its place through every layout |

### `GraphEdgeInput` : `Object`

An edge as given: source and target (or from and to) are node ids.

| Name | Type | Meaning |
|---|---|---|
| `[id]` | `string` | default source→target (and a counter for a second edge between the same nodes) |
| `[source]` | `string` | the id of the node the edge starts at |
| `[target]` | `string` | the id of the node the edge ends at |
| `[from]` | `string` | the same as source (the view's graph panel) |
| `[to]` | `string` | the same as target |
| `[weight]` | `number` | the edge's width and the path's cost (when the path asks for weights) |
| `[label]` | `string` | words drawn on the edge |
| `[type]` | `string` | what kind of link it is (the key of edgeTypes) |
| `[directed]` | `boolean` | default the graph's directed option |

### `GraphData` : `Object`

A graph's data.

| Name | Type | Meaning |
|---|---|---|
| `nodes` | `GraphNodeInput[]` | the nodes |
| `[edges]` | `GraphEdgeInput[]` | the edges between them |
| `[directed=true]` | `boolean` | arrows drawn and paths follow the direction |

### `GraphTransaction` : `Object`

A change to the graph's data, by id.

| Name | Type | Meaning |
|---|---|---|
| `[addNodes]` | `GraphNodeInput[]` | nodes to add |
| `[updateNodes]` | `GraphNodeInput[]` | merged into the node of the same id |
| `[removeNodes]` | `string[]` | their edges go too |
| `[addEdges]` | `GraphEdgeInput[]` | edges to add |
| `[updateEdges]` | `GraphEdgeInput[]` | edges to change, by id |
| `[removeEdges]` | `string[]` | ids of the edges to remove |

### `GraphMeasure` : `Object`

A measure the nodes carry: its words, format and whether it adds up.

| Name | Type | Meaning |
|---|---|---|
| `field` | `string` | the name of the number on each node |
| `[label]` | `string` | default the field |
| `[format]` | `*` | a drishti-core format name (money, compact, pct2 ...) |
| `[additive=true]` | `boolean` | false: a group's or a selection's figure is never a sum (the host's hook gives it, or none is shown) |

### `GraphEdgeType` : `Object`

An edge type's (or status word's) look: the host's words, never the library's.

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | its words in the legend |
| `[tone]` | `string` | a tone (accent, good, bad ...); none: the muted colour |
| `[line='solid']` | `('solid'\|'dashed'\|'dotted')` | how the edge is drawn |
| `[end='arrow']` | `('arrow'\|'cross'\|'none')` | the end at the target |
| `[flow=false]` | `boolean` | a moving dash while the view animates |

### `GraphType` : `Object`

A node type's look and words.

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | its words in the legend |
| `[shape]` | `('circle'\|'square'\|'diamond'\|'triangle'\|'hexagon')` | the node's shape |
| `[colour]` | `string` | a tone (accent, good, bad ...) or a colour |

### `SceneState` : `Object`

The view's state the scene is made from.

| Name | Type | Meaning |
|---|---|---|
| `[typesOff]` | `Set&lt;string&gt;` | types not drawn |
| `[hidden]` | `Set&lt;string&gt;` | nodes not drawn |
| `[collapsed]` | `Set&lt;string&gt;` | nodes whose descendants (reached only through them) are not drawn |
| `[groupBy]` | `?string` | an attribute whose members fold into one node each |
| `[openGroups]` | `Set&lt;string&gt;` | groups drawn as their members |
| `[sizeBy]` | `?string` | a measure (null: every node the same) |
| `[colourBy]` | `?string` | an attribute or a measure (default type) |

### `GraphLegend` : `Object`

The legend of a scene.

| Name | Type | Meaning |
|---|---|---|
| `colour` | `?{kind: string, field: string, label: string, items: Array&lt;{value: string, label: string, colour: string, shape: string}&gt;, lo: number, hi: number, loText: string, hiText: string, colours: string[]}` | what the node colours mean: the groups or the scale of the encoding, or null |
| `size` | `?{field: string, label: string, samples: Array&lt;{value: number, text: string, r: number}&gt;}` | what the node sizes mean: sample figures with their radius, or null |
| `types` | `Array&lt;{type: string, label: string, count: number, shown: number, off: boolean, shape: string, colour: string}&gt;` | each node type with its count, how many are drawn and whether it is switched off |
| `[changes]` | `?{label: string, added: number, removed: number, changed: number}` | the diff's counts, while one is shown |
| `edges` | `Array&lt;{key: string, label: string, colour: ?string, line: string, end: string, count: number}&gt;` | the edge words in use, each with its line and end |

### `TerminalLine` : `Object`

One line of a command's answer.

| Name | Type | Meaning |
|---|---|---|
| `text` | `string` | the words of the line |
| `[tone]` | `('ok'\|'error'\|'dim'\|'echo'\|'')` | how the line is coloured |
| `[node]` | `string` | a node the line names (the line is a link that selects it) |

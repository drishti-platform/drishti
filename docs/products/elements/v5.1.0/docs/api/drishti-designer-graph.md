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

# drishti-designer-graph

The graph canvas of a designer: nodes with typed ports and directed edges over a node and edge document, on the designer's own command stack, selection and drag hub (connect by drag or by keyboard, delete and reconnect edges, multi-select and align, auto layout by the graph layouts, validation markers keyed by id, outline sync, a minimap), and path-addressed operations a host patches the YAML text with (loaded only by a page that draws a graph)

Bundle `elements/drishti-designer-graph/drishti_designer_graph.js`, global `Drishti.elements.designer_graph`, declarations `elements/drishti-designer-graph/drishti-designer-graph.d.ts`; layer 6, stability [preview](../POLICY.md#stability-tiers), since 4.0.0, bundle 56,480 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-designer`](drishti-designer.md), [`drishti-graph-core`](drishti-graph-core.md) |

## drishti_graph-doc.js

### `NODE_W`

The width the canvas draws a node with (pixels).

### `NODE_HEAD`

The height of a node's head (pixels).

### `PORT_ROW`

The height of one port row (pixels).

### `NODE_FOOT`

The space under a node's last port row (pixels).

### `GRID_PX`

The step of keyboard moves and the first place of an arranged graph (pixels).

### `nodeSize(node, kinds)`

The size of a node of a kind.

| Parameter | Type | Meaning |
|---|---|---|
| `node` | `Object` |  |
| `kinds` | `Object&lt;string, NodeKind&gt;` |  |

Returns `{w: number, h: number}`.

### `portPoint(node, portId, kinds)`

Where a port of a node is (the middle of its edge: left for an in port, right for an out port).

| Parameter | Type | Meaning |
|---|---|---|
| `node` | `Object` |  |
| `portId` | `string` |  |
| `kinds` | `Object&lt;string, NodeKind&gt;` |  |

Returns `?{x: number, y: number, dir: string}`.

### `splitEnd(end)`

An end of an edge, "node.port", as its two parts (the port is after the last dot).

| Parameter | Type | Meaning |
|---|---|---|
| `end` | `string` |  |

Returns `{node: string, port: string}`.

### `applyOps(text, ops, write)`

Operations applied to the text of a YAML document with the patch primitives of drishti-designer (pass the module: `import * as K`), so the text keeps its comments, its key order and every key the designer does not know. Stops at the first operation the text refuses.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `ops` | `Array&lt;Object&gt;` | from the doc's `ops` event |
| `write` | `{setKey: Function, removeKey: Function, insertItem: Function, removeItem: Function, moveItem: Function}` | the patch primitives |

Returns `{text: string}\|{error: string, op: Object}`.

### class `GraphDoc`

The document. Events: change {how}, ops {ops, how: 'run'\|'undo'\|'redo', label}, markers {count}.

#### `new GraphDoc(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{kinds: Object&lt;string, NodeKind&gt;, stack: import('../../drishti-designer/src/drishti_index.js').CommandStack, rule: function(Object, Object): ?string, nodes: Object[], edges: Object[], itemPath: Object}` | kinds: the kinds of node; stack: the designer's command stack (one per designer; made when not given by the caller, a canvas always passes the page's); rule: the host's own rule for a connection (candidate {from, to, fromNode, toNode}, doc): a reason in words to refuse it, or null; nodes, edges: the document |

#### `GraphDoc.on(name, fn)`

Listens to one of its events; answers the function that stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

#### `GraphDoc.load(d)`

Replaces the document (a new file, text edited in the YAML pane): no step, no operation; the stack forgets nothing (the host clears it).

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `{nodes: Object[], edges: Object[]}` |  |

Returns `void`.

#### `GraphDoc.toDocument()`

The document as plain values (what the YAML holds).

Returns `{nodes: Object[], edges: Object[]}`.

#### `GraphDoc.node(id)`

The node with an id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`: null when there is none.

#### `GraphDoc.edge(id)`

The edge with an id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`: null when there is none.

#### `GraphDoc.has(id)`

Whether a node or an edge has the id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

#### `GraphDoc.typeOf(id)`

What an id names.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?string`: 'node', 'edge' or null.

#### `GraphDoc.portOf(end)`

The port of an end of an edge, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `end` | `string` | "node.port" |

Returns `?{node: Object, port: Object, kind: NodeKind}`.

#### `GraphDoc.box(id)`

The box of a node.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?{x: number, y: number, w: number, h: number}`.

#### `GraphDoc.refuse(from, to, ignoreEdge)`

Whether an out port may be joined to an in port, and if not, why (in words).

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `string` | "node.port" of an out port |
| `to` | `string` | "node.port" of an in port |
| `[ignoreEdge]` | `string` | an edge that is being replaced (reconnect) |

Returns `?string`: null when allowed.

#### `GraphDoc.candidates(end, nodeId)`

The ports of a node that can take a connection from a given port (or give one to it), for the keyboard's "choose a port".

| Parameter | Type | Meaning |
|---|---|---|
| `end` | `string` | "node.port" already chosen |
| `nodeId` | `string` | the other node |

Returns `Array&lt;{end: string, port: Object}&gt;`.

#### `GraphDoc.addNode(kind, at, extra)`

Adds a node of a kind.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `at` | `{x: number, y: number}` |  |
| `[extra]` | `Object` | more keys of the node (label, the host's data) |

Returns `?string`: the new node's id, or null when the kind is unknown.

#### `GraphDoc.remove(ids)`

Takes nodes (and the edges on them) out, or edges.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` | nodes and edges |

Returns `number`: how many items went.

#### `GraphDoc.move(ids, dx, dy, o)`

Moves nodes by an offset (a drag's many moves, or the arrows pressed in a row, are one step: they merge).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |
| `dx` | `number` |  |
| `dy` | `number` |  |
| `[o]` | `{merge: boolean}` | merge: join the step before when it is a move too (the keys); a drag does one move, when it is let go |

Returns `boolean`.

#### `GraphDoc.place(places, label)`

Puts nodes at places (auto layout, align).

| Parameter | Type | Meaning |
|---|---|---|
| `places` | `Object&lt;string, {x: number, y: number}&gt;` |  |
| `label` | `string` |  |

Returns `boolean`.

#### `GraphDoc.connect(from, to)`

Joins an out port to an in port.

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `string` | "node.port" |
| `to` | `string` | "node.port" |

Returns `{ok: boolean, id: ?string, why: ?string}`: why: in words, when refused.

#### `GraphDoc.reconnect(edgeId, end, target)`

Moves one end of an edge to another port.

| Parameter | Type | Meaning |
|---|---|---|
| `edgeId` | `string` |  |
| `end` | `('from'\|'to')` |  |
| `target` | `string` | "node.port" |

Returns `{ok: boolean, why: ?string}`.

#### `GraphDoc.rename(id, label)`

Renames a node.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |

Returns `boolean`.

#### `GraphDoc.align(ids, edge)`

Lines nodes up on an edge of their box (left, right, top, bottom, center, middle); the layout rules of the grid canvas do the sum.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` | at least two nodes |
| `edge` | `string` |  |

Returns `boolean`.

#### `GraphDoc.autoLayout(name, o)`

Arranges every node with a layout of drishti-graph (layered left to right by default), as one step.

| Parameter | Type | Meaning |
|---|---|---|
| `[name='layered']` | `('layered'\|'radial'\|'circular'\|'force'\|'grouped')` |  |
| `[o]` | `{direction: ('LR'\|'TB'), only: string[]}` | only: arrange just these nodes |

Returns `boolean`.

#### `GraphDoc.setMarkers(byId)`

The host's lint: markers by node or edge id. Replaces the markers; the canvas draws and announces them.

| Parameter | Type | Meaning |
|---|---|---|
| `byId` | `Object&lt;string, {level: ('error'\|'warning'), text: string}\|Array&lt;{level: string, text: string}&gt;&gt;` |  |

Returns `{errors: number, warnings: number}`.

#### `GraphDoc.markerCounts()`

The counts of the markers now.

Returns `{errors: number, warnings: number}`.

#### `GraphDoc.outline()`

The nodes as the outline takes them: each node with its outgoing connections as children (a connection's id is the edge's).

Returns `Array&lt;{id: string, label: string, detail: string, children: Array&lt;Object&gt;}&gt;`.

## drishti_graph-canvas.js

### `GRAPH_KEYS`

The keys of the graph canvas (the designer's scheme with the graph's own on top; a binding set to null is removed).

### class `GraphCanvas`

The canvas. Events: select {ids}, open {id}, status {text}, rendered.

#### `new GraphCanvas(el, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the element the canvas fills (it gets a toolbar, the scrolling world and a minimap) |
| `o` | `{doc: import('./drishti_graph-doc.js').GraphDoc, selection: import('../../drishti-designer/src/drishti_index.js').Selection, hub: import('../../drishti-designer/src/drishti_index.js').DragHub, label: string, readOnly: boolean, toolbar: boolean, minimap: boolean}` | doc: the node and edge document; selection and hub: the page's own (the same ones the palette, the outline and the inspector use) |

#### `GraphCanvas.on(name, fn)`

Listens to one of its events; answers the function that stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

#### `GraphCanvas.at(n)`

A node as the canvas draws it now (a drag's preview in place of its place).

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `Object` |  |

Returns `Object`.

#### `GraphCanvas.render()`

Draws the document again: nodes made, placed and labelled, edges drawn, markers shown, the minimap.

Returns `void`.

#### `GraphCanvas.describe(n)`

The words a screen reader says on a node: its label and kind, whether it is selected, its connections and its markers.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `Object` |  |

Returns `string`.

#### `GraphCanvas.say(text)`

Says something: on the line under the toolbar and to a screen reader.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

#### `GraphCanvas.addAt(kind, at)`

Adds a node of a kind at a place and selects it (a palette drop, or the palette's Enter).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `[at]` | `{x: number, y: number}` | default: beside the selected node, or the next free place |

Returns `?string`: the id.

#### `GraphCanvas.run(a, e)`

Does a key's action (also the toolbar's).

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `{type: string}` |  |
| `[e]` | `Event` |  |

Returns `boolean`: whether it was the canvas's.

#### `GraphCanvas.drawHandles()`

Draws the end handles of the selected connection so a pointer can drag them to another port.

Returns `void`.

#### `GraphCanvas.destroy()`

Removes the listeners and the canvas's elements.

Returns `void`.

## Types of drishti-designer-graph

### `NodeKind` : `Object`

A kind of node.

| Name | Type | Meaning |
|---|---|---|
| `label` | `string` | how the palette and the node's head call it |
| `ports` | `Array&lt;{id: string, dir: ('in'\|'out'), type: string, label: string}&gt;` | typed ports; a connection joins an out port to an in port of the same type ('any' joins every type) |
| `[w]` | `number` | width in pixels (default NODE_W) |

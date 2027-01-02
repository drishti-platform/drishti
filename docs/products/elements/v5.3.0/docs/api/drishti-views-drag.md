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

# drishti-views-drag

Drag and drop on a painted view, drawn in place: move, reorder, reparent and drop with typed targets, the keyboard and menu way, and the item dimmed at its target until the host answers

Bundle `elements/drishti-views-drag/drishti_views_drag.js`, global `Drishti.elements.views_drag`, declarations `elements/drishti-views-drag/drishti-views-drag.d.ts`; layer 4, stability [preview](../POLICY.md#stability-tiers), since 5.3.0, bundle 33,046 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-views-core`](drishti-views-core.md) |
| Provides | `views.part`: `drag` |

## drishti_drag-model.js

### `DRAG_EVENTS`

The view events of the drag layer, raised as `elements-view:&lt;name&gt;` (the names the 1.13 painter expects).

### `DRAG_TYPE`

A drag type (LEVEL-1.13 2.21.9).

### `dragFacts(panel)`

What a panel offers to the drag layer, or null when it offers nothing: {panel, kind, title, move: 'board'\|'tree'\|null, reorder, drag, accepts}. A board offers its move only when its `on.move` list is written (a board of an older view stays as it was); `reorder` is `reorder: true` on a table, grid or ladder; a tree's move is `reparent: true`; `drag` the type it offers; `accepts` the types its `drop` takes (1 to 8).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` | a PanelView |

Returns `?{panel: string, kind: string, title: string, move: ?string, reorder: boolean, drag: ?string, accepts: string[]}`.

### `lifts(facts)`

Whether the items of a panel can be picked up (a move, a reorder or a drag).

| Parameter | Type | Meaning |
|---|---|---|
| `facts` | `?Object` | dragFacts |

Returns `boolean`.

### `reorderBefore(keys, key, over, after)`

Where a reorder lands: the key it goes before, '' for the end, or null when it would stay where it is.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` | the panel's keys in the order shown |
| `key` | `string` | the row moved |
| `over` | `?string` | the row under the pointer ('' or null: past the last row) |
| `after` | `boolean` | the pointer is on the lower half of that row |

Returns `?string`.

### `takes(type, accepts, say)`

Whether a target takes a thing of a type, with the words the target shows while it is held over it.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `?string` | the type dragged |
| `accepts` | `string[]` | the target's types |
| `say` | `function(string, Object): string` | the words (tx) |

Returns `{ok: boolean, words: string}`.

### `eventDetail(name, g)`

The detail of a view event, in the shape the 1.13 painter reads: move {panel, key, to, lane?, before?} on a board, move {panel, key, parent, before?} on a tree, reorder {panel, key, before?}, drop {panel (the target), type, key, at?}, move-to {panel, key}. An empty optional field is left out.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of DRAG_EVENTS |
| `g` | `Object` | the gesture's fields |

Returns `Object`.

### `opensMenu(e)`

Whether a key opens "Move to…" on an item: M, Shift+F10 or the menu key (with no other modifier).

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `{key: string, shiftKey?: boolean, ctrlKey?: boolean, altKey?: boolean, metaKey?: boolean}` |  |

Returns `boolean`.

## drishti_drag-layer.js

### class `DragLayer`

The drag layer of one painted view.

#### `new DragLayer(root, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Element` | the view's root (every panel is inside it) |
| `options` | `{emit: function(string, Object): boolean, longPressMs?: number, threshold?: number, edge?: number}` | emit raises a view event and answers false when a listener cancelled it |

#### `DragLayer.panel(id, el, facts, adapter)`

Registers a panel (or registers it again after its facts changed) and marks its items.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `el` | `Element` | the panel's element |
| `facts` | `Object` | dragFacts of its PanelView |
| `[adapter]` | `DragAdapter` |  |

Returns `void`.

#### `DragLayer.forget(id)`

Forgets a panel (it left the view).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `DragLayer.refresh(id)`

Marks a panel's items again after its painter drew them: the hint, the focus order, and every move not yet settled (a pending move is dimmed wherever the host drew the row; a refused one carries its words).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `DragLayer.dismiss(panel, key)`

Takes away a refusal's words (its Dismiss does this).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `string` |  |
| `key` | `string` |  |

Returns `void`.

#### `DragLayer.gesture(panel, name, gesture)`

Raises a gesture as the host would get it from a drag (a host or a test that drives the layer without a pointer, or "Move to…" when the host wants the same pending look): move {key, to, lane?, before?} or {key, parent, before?}, reorder {key, before?}, drop {panel, type, key, at?}.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `string` | the panel of the item |
| `name` | `string` | move, reorder or drop |
| `gesture` | `Object` |  |

Returns `boolean`: false when a listener cancelled it.

#### `DragLayer.answer(panel, key, result)`

The host's answer to a move or a reorder. Without a refusal the item stays at its target until the host draws its data (refresh); with one it goes back where it was and carries the server's words and Dismiss. A drop is answered by its item's panel or by the target panel the drop named; a refused drop's copy leaves the target and the item, which never left, carries the words.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `string` |  |
| `key` | `string` |  |
| `[result]` | `{refused?: (string\|boolean), words?: string}` | refused: the server's words (or true with words) |

Returns `void`.

#### `DragLayer.destroy()`

Takes the layer out of the view.

Returns `void`.

## drishti_drag-view.js

### `BOARD_ADAPTER`

The way the layer reads a board drawn by drishti-views-board.

### `dragPanels(vm)`

The panels of a ViewModel that offer something to the drag layer, nested groups and sections included: [{facts, panel}].

| Parameter | Type | Meaning |
|---|---|---|
| `vm` | `Object` |  |

Returns `Array<{facts: Object, panel: Object}>`.

### `eachActions(vm)`

The actions of a ViewModel that send a selection: [{panel, id, each, max}] (panel: the panel the action is on; each: the panel whose selected rows it sends; max: the input's max, at most 500).

| Parameter | Type | Meaning |
|---|---|---|
| `vm` | `Object` |  |

Returns `Array<{panel: string, id: string, each: string, max: number}>`.

### `eachWhy(n, max)`

Why an action that sends a selection cannot run now, in words, or '' when it can.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` | the rows selected |
| `max` | `number` |  |

Returns `string`.

### `viewDrag(view)`

Binds the drag layer and the selection gate to a view handle: {root, vm, frames: Map&lt;id, {element}&gt;, emit(name, detail), selected(id), on(name, fn)}. Answers null when no panel offers a drag and no action sends a selection, else {layer, update(vm), answer(panel, key, result), gate(), destroy()}.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `{root: Element, vm: Object, frames: Map<string, {element: Element}>, emit: function(string, Object): boolean, selected: function(string): Array, on: function(string, function): function}` |  |

Returns `?{layer: DragLayer, update: function(Object): void, answer: function(string, string, Object): void, gate: function(): void, destroy: function(): void}`.

### `treeDrag(el)`

Binds the drag layer to a &lt;drishti-tree&gt; element that offers re-parenting (its `reparent` option, level 1.13 2.21.9): a node row dragged onto another raises drishti:move {panel, key, parent} on the element (parent '' for the top), and the keyboard way drishti:move-to {panel, key}; the row stays dimmed at its target until the page calls answer(key, result). Rows carry data-dv-key (the element sets it).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `Element` |  |

Returns `{layer: DragLayer, answer: function(string, Object): void, destroy: function(): void}`.

## drishti_index.js

### `DRAG_PART`

The part's name.

## Types of drishti-views-drag

### `DragAdapter` : `Object`

How the layer finds the items of a panel and the places in it.

| Name | Type | Meaning |
|---|---|---|
| `[items='[data-dv-key]` | `string` | '] the selector of an item |
| `[keyOf]` | `function(Element): string` | an item's key (default: its data-dv-key) |
| `[labelOf]` | `function(Element): string` | an item's words (default: its aria-label, else its text, cut to 60) |
| `[slots]` | `string` | a board's cells: the selector of a cell, which carries data-column and data-lane |
| `[roving=true]` | `boolean` | the layer moves the focus between items with the arrows (false: the panel's painter does) |

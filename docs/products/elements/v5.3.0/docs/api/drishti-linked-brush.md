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

# drishti-linked-brush

The brush of a linked panel: a range dragged on a line or area, a rectangle on a scatter, marks picked on bars, rows and points; touch and keys on every kind (loaded only by a page that says interact)

Bundle `elements/drishti-linked-brush/drishti_linked_brush.js`, global `Drishti.elements.linked_brush`, declarations `elements/drishti-linked-brush/drishti-linked-brush.d.ts`; layer 4, stability [preview](../POLICY.md#stability-tiers), since 4.0.0, bundle 31,867 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-linked`](drishti-linked.md) |
| Provides | `linked.part`: `brush` |

## drishti_brush.js

### `specOf(panel, im)`

What a panel can pick, from its ViewModel data as given.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` | a ViewModel panel ({kind, data}) |
| `im` | `{brush: ?string, by: string[]}` | its resolved `interact` (readInteract) |

Returns `?{shape: string, canvas: boolean, kind: string, fields: string[], items: {label: string, value: *, x: ?number, y: ?number}[], order: number[]}`: null: nothing to pick here (the panel only listens); order: item indexes in reading order (a scatter reads by x).

### class `BrushModel`

The brush of one panel: the cursor, the selection, the keys.

#### `new BrushModel(spec)`

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | specOf(...) |

#### `BrushModel.rebind(spec)`

Replaces the data (the panel was drawn again): the selection follows its values.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |

Returns `void`.

#### `BrushModel.selectedValues()`

The values of what is picked, in reading order (a range names a scatter by x).

Returns `Array`.

#### `BrushModel.selectedLabels()`

The labels of what is picked, in reading order.

Returns `string[]`.

#### `BrushModel.words()`

The words of the selection, for the live status ("W10 to W17", "Data, Design").

Returns `string`.

#### `BrushModel.clear()`

Clears the selection.

Returns `boolean`: whether there was one.

#### `BrushModel.move(p)`

Moves the cursor to a reading position (clamped).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `number` |  |

Returns `number`: the position.

#### `BrushModel.pick(item, o)`

A click or tap on a mark by item index.

| Parameter | Type | Meaning |
|---|---|---|
| `item` | `number` |  |
| `[o]` | `{add: boolean}` | add: Shift, Ctrl or Meta, or a second tap on a touch screen |

Returns `void`.

#### `BrushModel.setRange(a, b)`

A drag: an interval of reading positions.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `number` |  |
| `b` | `number` |  |

Returns `void`.

#### `BrushModel.setBox(x0, x1, y0, y1)`

A drag of a rectangle (a scatter, `brush: xy`), in data coordinates.

| Parameter | Type | Meaning |
|---|---|---|
| `x0` | `number` |  |
| `x1` | `number` |  |
| `y0` | `number` |  |
| `y1` | `number` |  |

Returns `void`.

#### `BrushModel.key(e)`

A key on the panel. Arrows move the cursor, Home and End go to the ends, Space and Enter pick, Shift+arrows extend from the anchor, Ctrl+Space adds, Esc clears this panel.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `{key: string, shiftKey: ?boolean, ctrlKey: ?boolean, metaKey: ?boolean}` |  |

Returns `?{moved: boolean, changed: boolean, cleared: boolean}`: null when the key is not the brush's.

#### `BrushModel.context()`

The context the selection stands for (null when nothing is picked): a range of one field, a box over two, or a pick of values.

Returns `?Object`.

#### `BrushModel.adopt(ctx)`

Takes a context back as the selection (undo, a chip removed elsewhere, a page restored).

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `?Object` |  |

Returns `void`.

### `CANVAS_KINDS`

The kinds drawn on a canvas by the chart engine (the brush sits over them); every other kind has marks that are elements.

## drishti_brush-ui.js

### class `PanelBrush`

The brush of one panel.

#### `new PanelBrush(frame, panel, im, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `frame` | `Object` | the view's panel frame ({id, element, head, body}) |
| `panel` | `Object` | the ViewModel panel |
| `im` | `Object` | its resolved `interact` |
| `o` | `{coordinator: Object, announce: ?function(string): void, labels: ?function(string): string}` |  |

#### `PanelBrush.update(panel, im)`

The panel was drawn again: the model follows the data.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |
| `im` | `Object` |  |

Returns `boolean`: whether the panel can brush.

#### `PanelBrush.sync()`

Finds the panel's marks in the body and wires them (idempotent).

Returns `void`.

#### `PanelBrush.setHighlighted(labels)`

The marks the server's answer highlights (their labels), or null for none.

| Parameter | Type | Meaning |
|---|---|---|
| `labels` | `?string[]` |  |

Returns `void`.

#### `PanelBrush.paint()`

Draws the band, the cursor, the picked marks and the dim.

Returns `void`.

#### `PanelBrush.detach()`

Removes what the brush added to the panel.

Returns `void`.

#### `PanelBrush.dispose()`

Stops listening and takes what the brush added out of the panel.

Returns `void`.

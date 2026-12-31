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

# drishti-linked-chips

The chip strip of a linked page (one fixed row, undo and redo, per-panel effects), the Filtered-by badge and the re-asking state of a panel (loaded only by a page that says interact)

Bundle `elements/drishti-linked-chips/drishti_linked_chips.js`, global `Drishti.elements.linked_chips`, declarations `elements/drishti-linked-chips/drishti-linked-chips.d.ts`; layer 4, stability [preview](../POLICY.md#stability-tiers), since 4.0.0, bundle 22,573 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-linked`](drishti-linked.md) |
| Provides | `linked.part`: `chips` |

## drishti_chips.js

### class `ChipStrip`

The chip strip of a page.

#### `new ChipStrip(doc, co, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `co` | `Object` | the page's LinkCoordinator |
| `[o]` | `{host: ?Element, group: ?string, labels: ?function(string): string, announce: ?function(string): void}` |  |

#### `ChipStrip.rows()`

The chips, in the order the brushes were made.

Returns `{id: string, ctx: Object, info: ?Object, mode: string, text: string, badge: string, from: string}[]`.

#### `ChipStrip.render()`

Draws the chips again.

Returns `void`.

#### `ChipStrip.focusChip(id)`

Moves focus to the chip of a panel's brush (the badge of a panel does this).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` | the publishing panel |

Returns `boolean`: whether there was such a chip.

#### `ChipStrip.closeMenu(restore)`

Closes the menu.

| Parameter | Type | Meaning |
|---|---|---|
| `[restore]` | `boolean` | give focus back to the chip |

Returns `void`.

#### `ChipStrip.dispose()`

Stops listening and takes the strip out of the page.

Returns `void`.

### `describeContext(ctx, o)`

A context in words, for a chip and a badge.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | a context |
| `[o]` | `{labels: ?function(string): string, key: ?string[]}` | labels(field): the field's label; key: the publisher's key columns (a keys context) |

Returns `{chip: string, badge: string, fields: string[]}`: chip: "Team is Data"; badge: "Team Data" (after "Filtered by").

## drishti_panel-state.js

### class `PanelState`

The state words of one panel.

#### `new PanelState(frame, co, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `frame` | `Object` | the view's panel frame ({id, element, head, body}) |
| `co` | `Object` | the LinkCoordinator |
| `[o]` | `{group: ?string, labels: ?function(string): string, strip: ?function(): ?Object}` | strip(): the chip strip, when the page has one |

#### `PanelState.refresh()`

Draws the badge from the coordinator's state.

Returns `void`.

#### `PanelState.asking(on)`

The server's figures are being asked again ("re-asking..."): the old figure stays, dimmed, and the panel keeps its height.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `PanelState.release()`

Lets the panel's height go (every figure of a change has come back).

Returns `void`.

#### `PanelState.answered(a)`

The server answered: zero rows says "No rows match".

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `Object` | the answer |

Returns `void`.

#### `PanelState.dispose()`

Takes the badge, the tag and the zero-rows note out of the panel.

Returns `void`.

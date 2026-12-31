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

# drishti-resize

Resize handles for a page's panels and tables

Bundle `elements/drishti-resize/drishti_resize.js`, global `Drishti.elements.resize`, declarations `elements/drishti-resize/drishti-resize.d.ts`; layer 1, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 19,430 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |

## drishti_resize.js

### `installResize(window)`

Starts the resize component in a page (drishti-core's bundle does it on load): binds every data-resize element now and as markup appears, re-applies widths on a mode change and on crossing the phone width, and sets window.Drishti.resize. Idempotent.

| Parameter | Type | Meaning |
|---|---|---|
| `window` | `Window` | the page |

Returns `{scan: function(Element): void, handle: function(Element, Object): Element, reset: function(string): void, phone: function(): boolean}`.

### `scanResize(root)`

Binds every data-resize element under root (done by itself on load and on DOM changes).

| Parameter | Type | Meaning |
|---|---|---|
| `[root]` | `(Element\|Document)` |  |

Returns `void`.

### `resizeHandle(el, opts)`

The low-level handle the others are built on, for a screen with its own model of sizes.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `Element` |  |
| `opts` | `{axis: string, label: string, start: Function, move: Function, end: Function, key: Function, reset: Function, value: Function}` |  |

Returns `Element`.

### `resetResize(key)`

Forgets a remembered width set (all modes) and re-applies the defaults.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` | the data-resize-key |

Returns `void`.

## drishti_index.js

### `install(root)`

Starts the resize component in a page (the bundle calls it when it loads; nothing happens without a document): it binds every data-resize element now and as markup arrives.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

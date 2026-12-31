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

# drishti-keys

The key registry, the key maps and the grid's keys

Bundle `elements/drishti-keys/drishti_keys.js`, global `Drishti.elements.keys`, declarations `elements/drishti-keys/drishti-keys.d.ts`; layer 1, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 12,078 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |

## drishti_keys.js

### `WORKBENCH`

The workbench's scheme of the panel keys.

### `LAYOUT`

Layout mode's scheme of the panel keys.

### `interpretPanelKey(e, scheme)`

A panel key's meaning, or null: {type: 'span', delta}      width in columns             Shift+Left/Right, - and + {type: 'height', delta}    height in rows               Shift+Up/Down {type: 'natural'}          back to the content's height  A {type: 'move', step}       one place up (-1) or down (+1) in its column {type: 'column', area}     to the main or the side column {type: 'hide'}             layout mode: hide or show    H, Delete {type: 'remove'}           workbench: delete the panel  Delete {type: 'select', dir}      workbench: 'prev', 'next', 'main', 'side', 'first', 'last' (plain arrows, Home, End)

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `{key: string, shiftKey: boolean, altKey: boolean, ctrlKey: boolean, metaKey: boolean}` | a KeyboardEvent (or its fields) |
| `scheme` | `string` | LAYOUT or WORKBENCH |

Returns `?Object`.

### `GridKeys`

The panel keys as a page knows them (window.Drishti.GridKeys).

### `keyName(e)`

A key press as one name: modifiers in the order Ctrl, Alt, Shift, Meta, then the key ("Ctrl+Shift+ArrowLeft", "Space", "A"). "Mod" in a key map stands for Ctrl, or Meta on a Mac.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `{key: string, ctrlKey: boolean, altKey: boolean, shiftKey: boolean, metaKey: boolean}` |  |

Returns `string`.

### `normalizeKey(name, o)`

A name written by a person ("shift+left", "Mod+C") in keyName's form.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[o]` | `{mac: boolean}` | mac: Mod is Meta (default: Ctrl) |

Returns `string`.

### `keymap(bindings, o)`

A key map: names (in any case, "Mod" for Ctrl or Cmd) to actions; the returned function gives a key press's action, or undefined.

| Parameter | Type | Meaning |
|---|---|---|
| `bindings` | `Object&lt;string, *&gt;` | for example {'Mod+C': 'copy', 'Shift+ArrowDown': 'extendDown'} |
| `[o]` | `{mac: boolean}` |  |

Returns `function(KeyboardEvent): *`.

```js
const act = keymap({'Mod+A': 'selectAll'}); act({key: 'a', ctrlKey: true})   // 'selectAll'
```

### `KEY_SCOPES`

The scopes of a key registry, most specific first: a dialog's keys beat a panel's, a panel's a screen's, a screen's the page's.

### class `Keys`

The key registry: every key a page, a panel or a dialog binds is registered here with its scope, so a clash is found at once (a second claim of a chord in one scope and area throws, naming both ids), the most specific scope wins, and one list() feeds a keys sheet and the command palette. Chords and sequences ("G P") with a time-out between presses. It looks at the key events it is given; install() lends it a document's. Nothing here names a host's keys.

#### `new Keys(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{mac: boolean, timeout: number, scopes: string[], areaOf: function(Event): string}` | mac: Mod is Meta; timeout: ms between the presses of a sequence (default 1000); scopes: the scope names, most specific first (default KEY_SCOPES; the last is always active); areaOf: the area an event is in (default: the nearest data-keys-area above its target) |

#### `Keys.register(b)`

Registers a binding; the function returned unregisters it.

| Parameter | Type | Meaning |
|---|---|---|
| `b` | `KeyBinding` |  |

Returns `function(): void`.

#### `Keys.list()`

What is registered, for a keys sheet and the palette: one row per binding in registration order ({id, keys (as written: "Ctrl+K", "G then P"), scope, area, group, description, typing}).

Returns `Array&lt;{id: string, keys: string[], scope: string, area: string, group: string, description: string, typing: boolean}&gt;`.

#### `Keys.enter(scope)`

Makes a scope active (a dialog opened, a panel focused); the function returned leaves it. The last scope (global) is always active; a scope is also active for an event whose target sits inside an element with data-keys-scope="&lt;scope&gt;".

| Parameter | Type | Meaning |
|---|---|---|
| `scope` | `string` |  |

Returns `function(): void`.

#### `Keys.handle(e, capturing)`

Gives a key event to the registry; true when a binding ran (or a sequence is waiting for its next press).

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `KeyboardEvent` |  |
| `[capturing]` | `boolean` | the event is in the capture phase (only bindings that asked for capture run) or the bubble phase |

Returns `boolean`.

#### `Keys.reset()`

Forgets a half-pressed sequence.

Returns `void`.

#### `Keys.install(target)`

Listens to a document's key presses (bindings that asked for capture before the page's handlers, the others after, unless a handler already called preventDefault); the function returned stops.

| Parameter | Type | Meaning |
|---|---|---|
| `target` | `(Document\|Window\|Element)` |  |

Returns `function(): void`.

#### `Keys.dispose()`

Stops listening everywhere and forgets every binding.

Returns `void`.

### `createKeys(o)`

A new key registry.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `Object` | see Keys |

Returns `Keys`.

## drishti_index.js

### `install(root)`

Starts drishti-keys in a page: the console's older global name for the grid's keys (window.Drishti.GridKeys).

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-keys

### `KeyBinding` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the binding's name, unique in the registry ("palette.open") |
| `keys` | `(string\|string[])` | one or more key names; a name is a chord ("Mod+K", "Shift+ArrowLeft") or a sequence of chords separated by spaces ("G P": press G, then P) |
| `[scope='global']` | `string` | dialog, panel, screen or global (the registry's own list): the most specific active scope wins |
| `[area='']` | `string` | a part of the page the binding belongs to; it fires only where the event's target sits inside an element with data-keys-area="&lt;area&gt;" (or where the host's areaOf says so). No area: everywhere |
| `[group]` | `string` | the heading of its row in a keys sheet and a palette |
| `[description]` | `string` | what it does, in words (a binding without one is not listed to a person) |
| `[when]` | `function(KeyboardEvent): boolean` | a condition; false lets the next binding or the browser have the key |
| `run` | `function(KeyboardEvent): void` | what it does |
| `[typing=false]` | `boolean` | fires while a text field has the focus (by default a key typed into a field is the field's) |
| `[capture=false]` | `boolean` | heard before the page's own handlers |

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

# drishti-events-inspector

The events inspector: the live topics, the flow and the trace of a drishti-events Events, on drishti-grid (loaded on demand)

Bundle `elements/drishti-events-inspector/drishti_events_inspector.js`, global `Drishti.elements.events_inspector`, declarations `elements/drishti-events-inspector/drishti-events-inspector.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 18,012 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-visual`](drishti-visual.md), [`drishti-events-core`](drishti-events-core.md) |
| May load at run time (uses) | [`drishti-grid-view`](drishti-grid-view.md) |
| Provides | `events.part`: `inspector` |

## drishti_inspector.js

### `INSPECTOR_TABS`

The inspector's tabs.

### `outcomeOf(e)`

What became of a recorded message, in words.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `Object` | a recorder entry |

Returns `string`.

### `messageRows(events, f)`

The Messages tab's rows: the recorder's entries, newest first, filtered by a topic pattern ('prices.&gt;') or words in the topic, kind or outcome; and by direction and outcome.

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` |  |
| `[f]` | `{text: string, dir: string, outcome: string, max: number}` | outcome: 'delivered', 'dropped' or 'none' |

Returns `Object[]`.

### `subscriptionRows(events)`

The Subscriptions tab's rows.

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` |  |

Returns `Object[]`.

### `queueRows(events)`

The Queue tab's rows: what waits for a server, oldest first.

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` |  |

Returns `Object[]`.

### `connectionView(events)`

The Connection tab: the states, newest last, and the figures in words.

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` |  |

Returns `{states: Array&lt;{time: string, state: string, reason: string}&gt;, figures: Array&lt;{label: string, value: string}&gt;}`.

### class `Inspector`

The inspector drawn into an element.

#### `new Inspector(el, events, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | where it is drawn |
| `events` | `Object` | the Events inspected |
| `[o]` | `{refreshMs: number, onClose: function(): void, gridLib: Object}` | gridLib: drishti-grid's API (openInspector gives it) |

#### `Inspector.show(t)`

Shows a tab.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `string` | one of INSPECTOR_TABS |

Returns `void`.

#### `Inspector.refresh()`

Draws the shown tab from the events' state now.

Returns `void`.

#### `Inspector.open(row)`

Opens one message: its header and, when the recorder keeps payloads, its data (as text).

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `(Object\|number)` | a Messages row, or its index |

Returns `void`.

#### `Inspector.close()`

Closes the inspector (its element is emptied).

Returns `void`.

### `openInspector(events, el, o)`

Opens the inspector: into an element (a dock's panel, a page's own place), or else a drawer at the page's side. drishti-grid is loaded first.

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` |  |
| `[el]` | `HTMLElement` | where to draw it |
| `[o]` | `{refreshMs: number}` |  |

Returns `Promise&lt;Inspector&gt;`.

### `inspectorCommand(events)`

A command for drishti-core's command palette: "Open the events inspector".

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` |  |

Returns `{id: string, title: string, run: function(): Promise&lt;Inspector&gt;}`.

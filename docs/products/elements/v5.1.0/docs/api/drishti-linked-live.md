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

# drishti-linked-live

The live and frame part of a linked page: the live-delta adapter of an entry fed by the server's live stream (row-level changes applied to the held rows, every aggregate asked of the server again, never summed, throttled; Paused counts the updates waiting; staleSince drives the stale mark), the live chart (incremental drawing of a line or area, one apply per paint, a rolling window by count or time), the frame consumers (a chart, a map, a tree and a graph take their rows from the page's frame) and the link state of a route (brushes, link groups and as-of kept as text and read back); loaded only by a page that streams or keeps its link state

Bundle `elements/drishti-linked-live/drishti_linked_live.js`, global `Drishti.elements.linked_live`, declarations `elements/drishti-linked-live/drishti-linked-live.d.ts`; layer 4, stability [preview](../POLICY.md#stability-tiers), since 4.0.0, bundle 20,086 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-linked`](drishti-linked.md) |
| Provides | `linked.part`: `live` |

## drishti_live-adapter.js

### class `LiveDeltaAdapter`

The live-delta adapter of one entry.

#### `new LiveDeltaAdapter(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{frame: Object, coordinator: Object, clock: ?Object, entry: string, channel: {subscribe: function(Object): function(): void}, key: ?string, names: ?string[], resnap: ?function(): Promise&lt;Object&gt;, askEvery: ?number, maxQueue: ?number, schedule: ?function(function(), number): *, cancel: ?function(*): void, paint: ?function(function()): *, now: ?function(): number}` | key: the row's key field when a delta row has no id; resnap(): the snapshot again as {rows, names?, seq?, epoch?}; schedule/cancel: the ask throttle's timer; paint: the frame-write timer |

#### `LiveDeltaAdapter.load(m)`

Holds exactly these rows (the snapshot, or the snapshot again after a resync) and shows them.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `{rows: Object[], names: ?string[], seq: ?number, epoch: ?number, version: ?Object}` | rows are {id?, version?, doc?} or plain rows |

Returns `void`.

#### `LiveDeltaAdapter.onRows(ev)`

One rows event from the stream.

| Parameter | Type | Meaning |
|---|---|---|
| `ev` | `{upserts: Object[], removes: string[], seq: ?number, epoch: ?number, staleSince: ?number}` |  |

Returns `void`.

#### `LiveDeltaAdapter.onDelta(fn)`

Listens to the changes of the held rows, once per paint: {add, update, remove} (rows as the server's documents, removes as ids). A live chart takes it.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function({add: Object[], update: Object[], remove: string[]}): void` |  |

Returns `function(): void`: stops listening.

#### `LiveDeltaAdapter.resync(why)`

Re-reads the snapshot (a gap, a new epoch, the server's resync, an overflowed pause) and asks every figure again.

| Parameter | Type | Meaning |
|---|---|---|
| `[why]` | `string` |  |

Returns `Promise&lt;void&gt;`.

#### `LiveDeltaAdapter.onStale(m)`

The server's staleSince (epoch ms) marks the entry stale; null clears it.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `{staleSince: ?number, marks: ?Object, why: ?string}` |  |

Returns `void`.

#### `LiveDeltaAdapter.pause(on)`

Pauses (nothing applied, nothing asked, the changes counted) or resumes (what waited is applied as one batch and every figure asked once).

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `LiveDeltaAdapter.waitingText()`

The waiting count in words.

Returns `string`: "3 updates waiting", or "".

#### `LiveDeltaAdapter.onWaiting(fn)`

Listens to the waiting count.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(number, string): void` |  |

Returns `function(): void`.

#### `LiveDeltaAdapter.mount(host)`

The "N updates waiting" status element (hidden at zero).

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `Element` |  |

Returns `Element`.

#### `LiveDeltaAdapter.dispose()`

Stops: the stream, the clock listeners, the timers.

Returns `void`.

## drishti_live-chart.js

### class `LiveChart`

The incremental drawing of one Chart.

#### `new LiveChart(chart, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `chart` | `Object` | a drishti-chart Chart |
| `[o]` | `{paint: ?function(function()): *}` | paint: the frame timer (default requestAnimationFrame) |

#### `LiveChart.push(rows)`

Rows to add; they are drawn at the next paint with every other row pushed before it.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `void`.

#### `LiveChart.delta(d)`

A live delta {add, update, remove} (what LiveDeltaAdapter.onDelta gives): adds are incremental, a change to a held row is the chart's own path.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `{add: ?Object[], update: ?Object[], remove: ?Array}` |  |

Returns `void`.

#### `LiveChart.flush()`

Draws what waits now (one apply).

Returns `void`.

#### `LiveChart.dispose()`

Stops (what waits is dropped).

Returns `void`.

## drishti_frame-bind.js

### `bindChart(chart, view, o)`

A Chart (or a map) shows a view's rows. The first draw is now; each later change of the view draws once per paint.

| Parameter | Type | Meaning |
|---|---|---|
| `chart` | `Object` |  |
| `view` | `Object` | a FrameView |
| `[o]` | `{paint: ?function(function()): *}` |  |

Returns `function(): void`: stops.

### `bindTree(tree, view, o)`

A Tree shows a view's rows as its hierarchy.

| Parameter | Type | Meaning |
|---|---|---|
| `tree` | `Object` |  |
| `view` | `Object` | a FrameView |
| `[o]` | `{source: ?Object, paint: ?function}` | source: the HierarchySource fields (idField, parentField, labelField, ...), rows are the view's |

Returns `function(): void`: stops.

### `bindGraph(graph, nodes, edges, o)`

A Graph shows the rows of a nodes view and an edges view (an edge row names source and target, or from and to).

| Parameter | Type | Meaning |
|---|---|---|
| `graph` | `Object` |  |
| `nodes` | `Object` | a FrameView |
| `edges` | `Object` | a FrameView |
| `[o]` | `{directed: ?boolean, paint: ?function}` |  |

Returns `function(): void`: stops.

## drishti_link-state.js

### `captureLinkState(co, clock)`

The state of a page's links as an object.

| Parameter | Type | Meaning |
|---|---|---|
| `co` | `Object` | a LinkCoordinator |
| `clock` | `?Object` | a PageClock |

Returns `{v: number, brushes: Array, asOf: *, paused: boolean}`.

### `linkStateText(co, clock)`

The state as text (stable: the same state is the same text).

| Parameter | Type | Meaning |
|---|---|---|
| `co` | `Object` |  |
| `clock` | `?Object` |  |

Returns `string`.

### `restoreLinkState(co, clock, text)`

Reads state back: brushes of panels the page holds and of a well formed context are applied, the clock is moved, the page is paused again.

| Parameter | Type | Meaning |
|---|---|---|
| `co` | `Object` |  |
| `clock` | `?Object` |  |
| `text` | `string\|Object` | the state, as text or as an object |

Returns `{ok: boolean, brushes: number, dropped: number, reason: ?string}`.

### `syncLinkState(co, clock, store)`

Keeps a page's link state in a place the host owns (a route parameter, a view-state value): written when the brushes or the as-of change, read once now.

| Parameter | Type | Meaning |
|---|---|---|
| `co` | `Object` |  |
| `clock` | `?Object` |  |
| `store` | `{read: function(): ?string, write: function(string): void}` |  |

Returns `function(): void`: stops.

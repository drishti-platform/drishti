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

The live-delta adapter of a linked page: one adapter for an entry, fed by the server's live stream; row-level changes applied to the held rows, every aggregate asked of the server again (never summed, throttled), Paused counts the updates waiting and resuming catches up with one re-ask, the server's staleSince drives the stale mark (loaded only by a page whose entries stream)

Bundle `elements/drishti-linked-live/drishti_linked_live.js`, global `Drishti.elements.linked_live`, declarations `elements/drishti-linked-live/drishti-linked-live.d.ts`; layer 4, stability stable, since 3.9.0, bundle 10,857 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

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

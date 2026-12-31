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

# drishti-events-link

Events with a server: the connection (WebSocket or Server-Sent Events), reconnect with backoff and heartbeat, the outbox, the sequence, the status words and badge, the shared hub (a SharedWorker, else the leader tab) and connect()

Bundle `elements/drishti-events-link/drishti_events_link.js`, global `Drishti.elements.events_link`, declarations `elements/drishti-events-link/drishti-events-link.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 107,217 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-events-core`](drishti-events-core.md) |

## drishti_connection.js

### `CONNECTION_STATES`

The connection's states.

### `SECRET_PARAMS`

Query parameters an address may not carry: a secret travels in auth or headers, never in an address.

### class `Connection`

The connection to a server: the 'server' scope of an Events.

#### `new Connection(events, address, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` | the Events it serves |
| `address` | `(string\|function(): string\|Object)` | the server's address, a function asked at every connect, or a provider with transport(context) (the mock server) |
| `[o]` | `ConnectOptions` |  |

#### `Connection.subscribe(sub)`

Holds a subscription at the server ('sub' now when open, and after every reconnect).

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `Object` | a Subscription |

Returns `boolean`: true: it waits for the server's answer.

#### `Connection.unsubscribe(sub)`

Gives a subscription back.

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `Object` |  |

Returns `void`.

#### `Connection.pending(sub)`

Whether a subscription still waits for the server.

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `Object` |  |

Returns `boolean`.

#### `Connection.publish(m, o)`

Publishes a message to the server: sent now, or held (in order) until the connection opens; resolves when acknowledged.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` | the message |
| `o` | `Object` | the publish's options |

Returns `Promise&lt;{acked: boolean}&gt;`.

#### `Connection.request(m, o)`

Sends a request and waits for its answer (res); the Events times it out. Aborting tells the server (cancel).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` | the message |
| `o` | `{timeoutMs: number, signal: AbortSignal}` |  |

Returns `Promise&lt;Object&gt;`: the answer, a message.

#### `Connection.flush()`

Sends what waits now (it is sent on its own when the connection opens).

Returns `Promise&lt;number&gt;`: how many were sent.

#### `Connection.clearOutbox()`

Empties the queue: what waits is not sent (each publish rejects).

Returns `Promise&lt;number&gt;`: how many were dropped.

#### `Connection.signOut()`

The person signs out: the queue emptied, the stream positions forgotten.

Returns `Promise&lt;void&gt;`.

#### `Connection.reconnect()`

Opens again now (a person pressed Reconnect; also after close or refused).

Returns `void`.

#### `Connection.close()`

Closes and stops trying (a WebSocket says bye first).

Returns `void`.

#### `Connection.destroy()`

Closes, rejects what waits and forgets the page's listeners.

Returns `void`.

#### `Connection.metrics()`

The connection's figures.

Returns `Object`.

### `checkAddress(url)`

Throws when an address names a secret in its query (a token, a key, a password...), and says how to send it instead.

| Parameter | Type | Meaning |
|---|---|---|
| `url` | `string` |  |

Returns `string`: the address.

### `base64url(text)`

A token as base64url (a WebSocket sub-protocol's characters).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string`.

## drishti_sequence.js

### `SEQUENCE_LIMITS`

The bounds of section 3.8.

### class `Sequencer`

Orders, deduplicates and repairs the messages of numbered streams.

#### `new Sequencer(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `SequencerOptions` |  |

#### `Sequencer.accept(m)`

Takes one message from the server and says what may be delivered now, in order. A message held for a gap is delivered later through onRelease. A message with no seq is delivered unless its id was seen lately.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` | the message (id, stream, seq ...) |

Returns `Object[]`: the messages to deliver now (possibly none).

#### `Sequencer.serverGap(g)`

A `gap` frame of the server: it did not send this range (a slow client, a trimmed log). A recoverable one is asked for again; one that is not is declared lost, and what follows is delivered.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{stream: string, from: number, to: number, recoverable: boolean}` |  |

Returns `Object[]`: messages to deliver now.

#### `Sequencer.positions()`

Where each stream was: the `after` of a `sub` after a reconnect.

Returns `Object&lt;string, {epoch: ?string, seq: number, token: (string\|undefined)}&gt;`: token: the server's resume token for the position, when it gave one and nothing newer has been heard since.

#### `Sequencer.resumed(streams, recovered)`

The server's answer to a `sub` (`subd`): the streams as they stand now, and whether everything after `after` will follow. A new epoch, or recovered false, starts the stream again from the server's position and asks for a resync.

| Parameter | Type | Meaning |
|---|---|---|
| `streams` | `Object&lt;string, {epoch: string, seq: number}&gt;` |  |
| `recovered` | `boolean` |  |

Returns `string[]`: the streams that must resync.

#### `Sequencer.seed(positions)`

Takes positions heard elsewhere (the tabs of a shared hub that took over): a stream not yet known here resumes after them.

| Parameter | Type | Meaning |
|---|---|---|
| `positions` | `Object&lt;string, {epoch: ?string, seq: number}&gt;` |  |

Returns `number`: how many streams were taken.

#### `Sequencer.forgetStream(name)`

Forgets one stream (the server no longer knows it: a restart that lost the log); its next message starts it again.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `void`.

#### `Sequencer.reset()`

Forgets the numbering (a new session with no resume): positions are empty, held messages are dropped.

Returns `void`.

#### `Sequencer.watch(stream, staleMs)`

Says (onStale, once) when a stream is quiet for longer than it should be, and (onFresh) when it speaks again.

| Parameter | Type | Meaning |
|---|---|---|
| `stream` | `string` |  |
| `staleMs` | `number` | 0 or less: not watched |

Returns `function(): void`: stops watching.

#### `Sequencer.isStale(stream)`

Whether a watched stream is stale now.

| Parameter | Type | Meaning |
|---|---|---|
| `stream` | `string` |  |

Returns `boolean`.

#### `Sequencer.held()`

How many messages wait for a gap, over every stream.

Returns `number`.

## drishti_transport-sse.js

### `parseSse(text)`

Reads Server-Sent Events from text: the whole events and what is left for the next chunk.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `{events: SseEvent[], rest: string}`.

### `readSse(response, o)`

The events of a fetch answer that streams Server-Sent Events, as an async iterator (ends with the answer, or when the signal fires).

| Parameter | Type | Meaning |
|---|---|---|
| `response` | `Response` |  |
| `[o]` | `{signal: AbortSignal}` |  |

Returns `AsyncIterable&lt;SseEvent&gt;`.

## drishti_outbox.js

### `OUTBOX_DEFAULTS`

The queue's bounds by default.

### class `Outbox`

The publishes not yet acknowledged, in the order they were made.

#### `new Outbox(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{clock: Object, options: OutboxOptions, namespace: string, env: Object, onDrop: function(Object, string, string): void}` |  |

#### `Outbox.has(id)`

Whether a message waits.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

#### `Outbox.add(frame, o)`

Holds a publish (refused in words past a bound, unless the oldest may go).

| Parameter | Type | Meaning |
|---|---|---|
| `frame` | `Object` | the pub frame |
| `o` | `{persist: boolean, ttlMs: number, ack: boolean, resolve: Function, reject: Function}` |  |

Returns `Object`: the entry.

#### `Outbox.takeUnsent()`

What waits to be sent, in order (expired messages dropped first); each is marked sent.

Returns `Object[]`: the entries.

#### `Outbox.resend()`

After a reconnect every message not acknowledged is to be sent again.

Returns `number`: how many were sent before.

#### `Outbox.done(id, acked)`

A message was sent and wants no acknowledgement, or it was acknowledged: it leaves the queue (and the disk).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `acked` | `boolean` |  |

Returns `boolean`: whether it was waiting.

#### `Outbox.remove(id, err, reason)`

A message is given up (refused, dropped, aborted, expired): it leaves the queue and its publish is rejected.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `err` | `Error` |  |
| `[reason]` | `string` | counted as a drop with this reason |

Returns `boolean`.

#### `Outbox.sweep()`

Drops what is older than its age or ttl.

Returns `number`: how many.

#### `Outbox.wantsRestore()`

Whether the connection's first opening takes back what an earlier page left (once).

Returns `boolean`.

#### `Outbox.restore(send, holdMs)`

What an earlier page left on disk, taken back (under a Web Lock, so one tab at a time): those messages are sent with the rest. The lock is held until they are acknowledged (or for at most holdMs).

| Parameter | Type | Meaning |
|---|---|---|
| `send` | `function(): void` | called when the restored messages are in the queue |
| `[holdMs=10000]` | `number` |  |

Returns `Promise&lt;number&gt;`: how many were restored.

#### `Outbox.clear()`

Empties the queue (and the disk): every waiting publish is rejected.

Returns `Promise&lt;number&gt;`: how many were dropped.

#### `Outbox.metrics()`

The queue's figures.

Returns `{count: number, bytes: number, unsent: number, persisted: boolean, oldestMs: ?number}`.

#### `Outbox.destroy(err)`

Stops the expiry timer and rejects what waits (the connection is destroyed); the disk keeps persisted messages for the next page.

| Parameter | Type | Meaning |
|---|---|---|
| `err` | `Error` |  |

Returns `void`.

### `memoryStore()`

A store in memory, with the calls of the IndexedDB one (tests; a page that wants none on disk). Kept across connections it stands for a reload.

Returns `OutboxStore`.

### `indexedDbStore(o)`

The IndexedDB store of an application (and a signed-in person: the namespace), or null where there is no IndexedDB.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{namespace: string, indexedDB: Object}` | namespace: part of the database's name; indexedDB: a stand-in |

Returns `?OutboxStore`.

## drishti_shared-hub.js

### `HUB_TIMING`

How often a tab tells the hub it is alive, and how long the hub waits before it forgets a silent tab.

### class `HubHost`

The hub: one Connection serving many tabs (in a SharedWorker or the leader tab).

#### `new HubHost(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{address: *, options: Object, clock: Object, env: Object, id: string, post: function(string, Object): void, auth: function(Object): Promise&lt;Object&gt;}` | post(clientId, frame) sends to a tab; auth (optional) answers auth in place |

#### `HubHost.frame(cid, f)`

A frame from a tab.

| Parameter | Type | Meaning |
|---|---|---|
| `cid` | `string` | the tab |
| `f` | `Object` |  |

Returns `void`.

#### `HubHost.destroy()`

Closes the connection; the tabs are told.

Returns `void`.

### class `HubClient`

A tab's side of the shared hub: the 'server' scope of its Events.

#### `new HubClient(events, link, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` | the tab's Events |
| `link` | `{post: function(Object): void, listen: function(function(Object): void): void, close: function(): void}` |  |
| `o` | `{mode: string, auth: Function, headers: *, clock: Object}` |  |

#### `HubClient.subscribe(sub)`

Holds a subscription at the hub.

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `Object` |  |

Returns `boolean`: true: it waits for the hub's answer.

#### `HubClient.unsubscribe(sub)`

Gives a subscription back.

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `Object` |  |

Returns `void`.

#### `HubClient.pending(sub)`

Whether a subscription still waits for the hub.

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `Object` |  |

Returns `boolean`.

#### `HubClient.publish(m, o)`

Publishes through the hub; resolves when the server acknowledges. Kept until then, and sent again (same id) if the hub changes.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |
| `o` | `Object` |  |

Returns `Promise&lt;{acked: boolean}&gt;`.

#### `HubClient.request(m, o)`

Asks the server through the hub. Aborting tells the hub (which tells the server).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |
| `o` | `{timeoutMs: number, signal: AbortSignal}` |  |

Returns `Promise&lt;Object&gt;`.

#### `HubClient.flush()`

Sends what waits at the hub now.

Returns `Promise&lt;number&gt;`.

#### `HubClient.clearOutbox()`

Empties the hub's queue.

Returns `Promise&lt;number&gt;`.

#### `HubClient.signOut()`

The person signs out: the hub's queue and positions are forgotten, and so are this tab's.

Returns `Promise&lt;void&gt;`.

#### `HubClient.reconnect()`

Opens the shared connection again now.

Returns `void`.

#### `HubClient.close()`

Closes the shared connection (for every tab).

Returns `void`.

#### `HubClient.metrics()`

The figures: the hub's (as last heard) and this tab's.

Returns `Object`.

#### `HubClient.destroy()`

Leaves the hub.

Returns `void`.

### `serveSharedWorker(scope, o)`

Serves the shared hub inside a SharedWorker: every tab's port joins the one HubHost of this worker (the worker's name carries the namespace and the address).

| Parameter | Type | Meaning |
|---|---|---|
| `scope` | `Object` | the worker's global (self) |
| `[o]` | `{clock: Object, env: Object}` |  |

Returns `{host: function(): ?HubHost}`.

### `workerAddress(o)`

The address of the hub's worker file: the option, else beside the loaded bundle.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` |  |

Returns `?string`.

## drishti_status.js

### `ANNOUNCE_EVERY_MS`

How often the badge may speak, in milliseconds.

### `NOTE_SHOWN_MS`

How long the badge keeps "Gap healed at ..." and "Caught up at ..." on show, in milliseconds.

### `timeWords(at)`

A server position (an hlc, or a time in ms) as the time of day in UTC: '10:15:00 UTC'. Null when it cannot be read.

| Parameter | Type | Meaning |
|---|---|---|
| `at` | `(string\|number\|undefined\|null)` |  |

Returns `?string`.

### `healedWords(at, fmt)`

The words for a healed gap: 'Gap healed at 10:15:00 UTC' (no time: 'Gap healed').

| Parameter | Type | Meaning |
|---|---|---|
| `at` | `(string\|number\|undefined\|null)` |  |
| `[fmt]` | `function((string\|number)): ?string` | how a position is written (default timeWords) |

Returns `string`.

### `caughtUpWords(at, fmt)`

The words for a stream read again from the server's position: 'Caught up at 10:15:00 UTC' (no time: 'Caught up').

| Parameter | Type | Meaning |
|---|---|---|
| `at` | `(string\|number\|undefined\|null)` |  |
| `[fmt]` | `function((string\|number)): ?string` |  |

Returns `string`.

### `fidelityNotice(reduced, fmt)`

The notice (the shape of drishti-core's notices: {id, text, tone}) for subscriptions that receive reduced detail, or null when none does.

| Parameter | Type | Meaning |
|---|---|---|
| `reduced` | `{count: number, since: ?number}` | how many subscriptions are reduced, and the earliest start the server gave |
| `[fmt]` | `function((string\|number)): ?string` |  |

Returns `?{id: string, text: string, tone: string}`.

### `badgeView(st, f)`

What the badge shows for a connection and its feeds: the state kit's kind, the words, and the button (pure: the tests read it).

| Parameter | Type | Meaning |
|---|---|---|
| `st` | `{state: string, waitMs: ?number, at: number, reason: ?string, suspended: boolean}` | the last $events.state (at: when) |
| `f` | `{missed: number, waiting: number, now: number, server: boolean, reduced: ({count: number, since: ?number}\|undefined), note: ({text: string}\|undefined)}` | missed: updates lost since the last Refresh; waiting: unsent publishes; reduced: subscriptions on reduced detail; note: words shown for a moment |

Returns `{kind: string, text: string, detail: ?string, fix: ?string, tone: string}`: fix: 'reconnect', 'refresh' or null.

### `statusBadge(el, events, o)`

Draws the connection's and the feeds' state into an element, and keeps it current.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `events` | `Object` | an Events |
| `[o]` | `{refresh: function(): void, tickMs: number, noteMs: number, onNotice: function(?Object): void}` | refresh: what Refresh does after missed updates (default: forget the count); noteMs: how long 'Gap healed at ...' stays (default NOTE_SHOWN_MS); onNotice: told the fidelityNotice (or null) whenever it changes |

Returns `function(): void`: stops it.

## drishti_index.js

### `registerMock(address, server, only)`

Registers (or, with null, forgets) the mock server answering an address such as 'mock:' (the mock part calls this).

| Parameter | Type | Meaning |
|---|---|---|
| `address` | `string` |  |
| `server` | `?Object` | a MockServer, or null |
| `[only]` | `Object` | with null: forget the address only while it still names this server |

Returns `void`.

### `connect(url, options)`

An Events connected to a server (WebSocket for ws: and wss: addresses, Server-Sent Events otherwise), or, with no address and no configured events endpoint, the page and its tabs only. With share: true (and a namespace) the application's tabs share one connection: a SharedWorker holds it, else the leader tab, else each tab connects for itself. Nothing has to be awaited: subscriptions are sent when the connection opens, publishes wait for it, and every reconnect restores both.

| Parameter | Type | Meaning |
|---|---|---|
| `[url]` | `(string\|function(): string\|Object)` | the server's address, a function asked at every connect, or a provider with transport(context) (the mock server); default the endpoint configure({ endpoints: { events } }) names |
| `[options]` | `(import('./drishti_events-hub.js').EventsOptions\|import('./drishti_connection.js').ConnectOptions)` |  |

Returns `import('./drishti_events-hub.js').Events`.

## drishti_events-worker.js

### `IN_SHARED_WORKER`

Whether this script runs as a SharedWorker (it has onconnect and no document).

## Types of drishti-events-link

### `ConnectOptions` : `Object`

The options of connect (with those of an Events: routes, clock, limits, signal, ...).

| Name | Type | Meaning |
|---|---|---|
| `[transport]` | `('websocket'\|'sse'\|'fetch'\|function(Object): Object)` | default by the address: ws: and wss: a WebSocket, else fetch when auth or headers are given, else sse (EventSource); or a function making a transport (a stand-in, the mock server) |
| `[protocol=1]` | `(1\|'raw')` | raw: a server that only sends its own JSON (each value a message by topicOf, seqOf, idOf, keyOf, kindOf) |
| `[auth]` | `function({reason: string, status: number}): Promise&lt;{token: string, expiresAt: number}&gt;` | asked before every connect ('connect'), a minute before the token runs out ('expiring') and once after a refusal ('refused') |
| `[wsAuth='hello']` | `('hello'\|'subprotocol'\|'cookie')` | how a WebSocket carries the token: in the first frame, as a second sub-protocol (bearer.&lt;token, base64url&gt;), or not at all (the site's cookie) |
| `[headers]` | `(Object&lt;string, string&gt;\|function(): Object&lt;string, string&gt;)` | fetch: more headers |
| `[credentials='same-origin']` | `string` | fetch and EventSource ('include': cross-site cookies) |
| `[heartbeatMs]` | `number` | silence allowed before the connection is taken as dead (1.5 times this); default the server's figure from welcome, else 45,000; EventSource cannot see comment lines, so its watch is on only when this is given |
| `[backoff]` | `{baseMs: number, maxMs: number, factor: number, jitter: boolean}` | how long to wait before each new attempt |
| `[subprotocol='events.v1']` | `string` | the WebSocket sub-protocol's name |
| `[outbox]` | `import('./drishti_outbox.js').OutboxOptions` | the offline queue (persist, bounds, overflow, store) |
| `[namespace]` | `string` | differs per application and signed-in person: the queue's database and the tabs' channel carry it |
| `[share=false]` | `boolean` | the application's tabs share one connection (a SharedWorker, else the leader tab); needs a namespace |
| `[worker]` | `(string\|boolean)` | the shared hub's worker file (default drishti_events-worker.js beside the bundle; false: no worker) |
| `[idleCloseMs]` | `number` | a page hidden for longer than this gives its connection back and takes it again when shown (off by default); a page put away (pagehide, freeze) always closes cleanly and opens again when shown (pageshow, resume) |
| `[events]` | `string[]` | raw SSE: the event names that carry values (default every name for fetch, message for EventSource) |
| `[topicOf]` | `function(*, Object): string` | raw: the topic of a value (default 'feed') |
| `[seqOf]` | `function(*, Object): number` | raw |
| `[idOf]` | `function(*, Object): string` | raw |
| `[keyOf]` | `function(*, Object): string` | raw |
| `[kindOf]` | `function(*, Object): string` | raw (default the SSE event's name) |
| `[env]` | `{WebSocket: Function, EventSource: Function, fetch: Function, window: Object}` | the browser's classes and window (stand-ins in tests; default the page's) |

### `OutboxStore` : `Object`

Where persisted publishes rest: IndexedDB, or a stand-in with the same calls.

| Name | Type | Meaning |
|---|---|---|
| `kind` | `string` | 'indexeddb' or 'memory' |
| `put` | `function(Object): Promise&lt;void&gt;` | saves one queued message |
| `delete` | `function(string): Promise&lt;void&gt;` | removes one by its key |
| `all` | `function(): Promise&lt;Object[]&gt;` | everything still queued |
| `clear` | `function(): Promise&lt;void&gt;` | empties the queue |

### `OutboxOptions` : `Object`

The options of the queue (connect's outbox option).

| Name | Type | Meaning |
|---|---|---|
| `[persist=false]` | `boolean` | every publish kept in IndexedDB until acknowledged |
| `[max=1000]` | `number` | messages |
| `[maxBytes=1048576]` | `number` | bytes |
| `[maxAgeMs=86400000]` | `number` | a message older than this is dropped (expired) |
| `[overflow='reject']` | `('reject'\|'drop-oldest')` | past a bound: the publish is refused, or the oldest message goes |
| `[store]` | `OutboxStore` | where persisted messages rest (default IndexedDB; memoryStore() in tests) |
| `[restore]` | `boolean` | take back, when the connection first opens, what an earlier page left on disk (before this page's own publishes); default true when persist is on or a store is given (a page that never persists opens no database) |

### `SequencerOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `clock` | `import('./drishti_timing.js').Clock` | the one clock (timers and the time of the last message) |
| `[gapWaitMs=2000]` | `number` | how long held messages wait for a replay |
| `[maxHeld=5000]` | `number` | held messages per stream |
| `[maxStreams=5000]` | `number` | streams remembered |
| `[idWindow=2048]` | `number` | ids remembered for messages with no seq |
| `[canReplay=true]` | `boolean` | whether the server offers replay (welcome.can); without it a gap resyncs at once |
| `[onReplay]` | `function({stream: string, epoch: ?string, from: number, to: number}): void` | asks the server to send a range again |
| `[onGap]` | `function({stream: string, from: number, to: number, recoverable: boolean}): void` | a range that will not arrive |
| `[onResync]` | `function({stream: string, reason: string, at: (string\|number\|undefined)}): void` | the stream's state must be asked for again (at: the server's position in its own clock, when its subd gave one) |
| `[onHealed]` | `function({stream: string, from: number, to: number, at: (string\|number\|undefined)}): void` | a range that was missing has arrived and the stream is whole again (at: the hlc, else the time, of the last message that closed it) |
| `[onRelease]` | `function(Object[]): void` | messages released later than the call that held them (a replay arrived, or the wait ended) |
| `[onStale]` | `function({stream: string, quietMs: number}): void` | a watched stream was quiet for too long |
| `[onFresh]` | `function(): void` | a stale stream spoke again |

### `SseEvent` : `Object`

An SSE event.

| Name | Type | Meaning |
|---|---|---|
| `event` | `string` | its name (default message) |
| `data` | `string` | its data lines joined by new lines |
| `id` | `?string` | its id (the cursor) |
| `comment` | `boolean` | a comment line alone (a sign of life) |
| `retry` | `(number\|undefined)` | the server's advice on how long to wait before reconnecting, ms |

### `TransportContext` : `Object`

What a transport is given (the connection makes it for each attempt).

| Name | Type | Meaning |
|---|---|---|
| `url` | `string` | the address (for SSE in protocol 1, the events address: /stream and /send are under it) |
| `protocol` | `(1\|'raw')` | 1 for the Events protocol, 'raw' for a server's own JSON |
| `env` | `{WebSocket: Function, EventSource: Function, fetch: Function}` | the browser's classes (stand-ins in tests) |
| `headers` | `Object&lt;string, string&gt;` | fetch: the request's headers (the token's included) |
| `credentials` | `string` | fetch: 'same-origin' by default |
| `protocols` | `string[]` | WebSocket: the sub-protocols |
| `lastEventId` | `?string` | SSE: the last cursor heard |
| `hello` | `Object` | SSE (protocol 1): the hello frame |
| `subs` | `Object[]` | SSE (protocol 1): the sub frames of the subscriptions held |
| `events` | `string[]` | raw SSE: the event names that carry messages |
| `session` | `function(): ?string` | the session the server named (for /send) |
| `onOpen` | `function(): void` | called once the transport is connected |
| `onText` | `function(string, {event: string, id: ?string}): void` | a transport message |
| `onComment` | `function(): void` | an SSE comment line (a heartbeat) |
| `onRetry` | `function(number): void` | SSE's retry: field |
| `onBinary` | `function(): void` | a binary frame (dropped) |
| `onClose` | `function({code: number, status: number, reason: string}): void` | the transport ended (once) |

### `Transport` : `Object`

A transport: sends frames, closes.

| Name | Type | Meaning |
|---|---|---|
| `kind` | `string` | 'websocket', 'sse' or 'fetch' |
| `send` | `function(Object[]): Promise&lt;void&gt;` | sends frames |
| `close` | `function(number): void` | closes with a code |
| `bufferedAmount` | `function(): number` | bytes the transport has not sent yet |

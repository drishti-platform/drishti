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

# drishti-events-core

Events in the page and across tabs: topics with wildcards, publish and subscribe, request and reply, streams as async iterators, typed topics and checked kinds, routes between the page and its tabs, the frame protocol, flow control into a grid, metrics, the trace and one clock for every timer

Bundle `elements/drishti-events-core/drishti_events_core.js`, global `Drishti.elements.events_core`, declarations `elements/drishti-events-core/drishti-events-core.d.ts`; layer 2, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 92,706 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md) |
| Asks the registry for (needs) | `events.part` |

## drishti_events-hub.js

### `SCOPES`

The scopes a message travels in.

### `OWN_TOPICS`

The library's own topics.

### `DEFAULT_LIMITS`

The ceilings of every store, and their defaults (section 3.8 of the design); `limits` changes any of them.

### class `Events`

Events in the page, across tabs and with a server: publish and subscribe, request and reply, streams.

#### `new Events(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `EventsOptions` |  |

#### `Events.routeOf(topic)`

The scopes a topic is published to (the most specific route that matches it).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |

Returns `string[]`.

#### `Events.scopesOf(pattern)`

The scopes a pattern is heard from: every scope a route that some topic of the pattern can take names.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |

Returns `string[]`.

#### `Events.share(pattern, o)`

Routes a pattern to a scope as well ('ui.selection.&gt;' to 'tabs': selections reach the other tabs and still the page).

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `o` | `{to: (string\|string[])}` |  |

Returns `function(): void`: takes the route away.

#### `Events.on(pattern, fn, options)`

Hears every message matching the pattern (as EventBus.on).

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` | 'prices.*.USDCAD', 'prices.&gt;', '$events.state' |
| `fn` | `function(Message&lt;*&gt;): void` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `function(): void`: stops it.

#### `Events.subscribe(pattern, fn, options)`

The same as on, as an object with state, statistics and helpers (a feed for a grid, an async iterator, latest values).

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `[fn]` | `function(Message&lt;*&gt;): void` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `Subscription`.

#### `Events.once(pattern, options)`

The next message matching the pattern.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `[options]` | `{timeoutMs: number, signal: AbortSignal, where: function(Message&lt;*&gt;): boolean, scope: string}` |  |

Returns `Promise&lt;Message&lt;*&gt;&gt;`.

#### `Events.off(pattern, fn)`

Stops one listener, every listener of a pattern, or (with nothing) every listener.

| Parameter | Type | Meaning |
|---|---|---|
| `[pattern]` | `string` |  |
| `[fn]` | `function(Message&lt;*&gt;): void` |  |

Returns `void`.

#### `Events.stream(pattern, options)`

Messages as an async iterator: for await (const m of events.stream('prices.&gt;', { signal })).

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `AsyncIterable&lt;Message&lt;*&gt;&gt;`.

#### `Events.publish(topic, data, options)`

Publishes; resolves when delivered (the page: at once; a server: when it acknowledges).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `data` | `*` | any JSON value |
| `[options]` | `PublishOptions` |  |

Returns `Promise&lt;Receipt&gt;`.

#### `Events.request(topic, data, options)`

Sends and waits for the one answer; rejects with a TimeoutError after timeoutMs (default 10 s).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `data` | `*` |  |
| `[options]` | `RequestOptions` |  |

Returns `Promise&lt;Message&lt;*&gt;&gt;`.

#### `Events.reply(topic, fn)`

Answers requests on a topic or pattern in the page and the tabs (what the function answers is the reply; what it throws is the requester's rejection).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `fn` | `function(Message&lt;*&gt;): (*\|Promise&lt;*&gt;)` |  |

Returns `function(): void`: stops answering.

#### `Events.topic(name, o)`

A typed handle on a topic or pattern: ticks.on(fn), ticks.publish(data), ticks.request(data).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[o]` | `{kind: string, validate: function(*, Message&lt;*&gt;): (boolean\|string), scope: string}` |  |

Returns `Topic`.

#### `Events.define(kind, validate)`

Registers the check of a kind: a message of that kind whose data fails it is dropped on the way in (recorded as invalid) and refused on the way out.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `validate` | `function(*, Message&lt;*&gt;): (boolean\|string)` | true, or words |

Returns `void`.

#### `Events.reconnect()`

Opens the connection again now (a person pressed Reconnect).

Returns `void`.

#### `Events.close()`

Closes the connection and stops trying (subscriptions stay, and are sent again by reconnect()).

Returns `void`.

#### `Events.flush()`

Sends what the queue holds now (it is sent on its own when the connection opens).

Returns `Promise&lt;number&gt;`: how many were sent.

#### `Events.clearOutbox()`

Empties the queue: what waits is not sent.

Returns `Promise&lt;number&gt;`: how many were dropped.

#### `Events.signOut()`

The person signs out: the queue is emptied, the positions in streams are forgotten and the other tabs are told to do the same.

Returns `Promise&lt;void&gt;`.

#### `Events.metrics()`

The figures so far (one plain object).

Returns `Object`.

#### `Events.inspect(el, o)`

Opens the events inspector (its own file, loaded now with drishti-grid): into an element (a dock's panel, a page's place), or a drawer at the page's side. A page of ES modules imports src/drishti_inspector.js and calls openInspector(events, el) itself.

| Parameter | Type | Meaning |
|---|---|---|
| `[el]` | `HTMLElement` |  |
| `[o]` | `{refreshMs: number}` |  |

Returns `Promise&lt;Object&gt;`: the Inspector.

#### `Events.explain(query)`

Why a message did or did not reach this page's listeners, in words: the steps (a listener matched, the route, the subscription, the connection, arrival, validity, kept, the listener ran), the first that failed marked. Draw it with drishti-core's renderExplain.

| Parameter | Type | Meaning |
|---|---|---|
| `query` | `{topic: string, key: string, id: string, since: number}` |  |

Returns `Object`: an ExplainResult (title, value, steps with ok, failed).

#### `Events.destroy()`

Closes the connection, ends every subscription and request, stops answering: the Events is done.

Returns `void`.

### class `ScopedEvents`

The same calls pinned to one scope, whatever the routes say (events.page, events.tabs, events.server).

#### `new ScopedEvents(events, scope)`

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Events` |  |
| `scope` | `string` |  |

#### `ScopedEvents.on(pattern, fn, options)`

As Events.on, in this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `fn` | `function(Message&lt;*&gt;): void` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `function(): void`.

#### `ScopedEvents.subscribe(pattern, fn, options)`

As Events.subscribe, in this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `[fn]` | `function(Message&lt;*&gt;): void` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `Subscription`.

#### `ScopedEvents.once(pattern, options)`

As Events.once, in this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `[options]` | `Object` |  |

Returns `Promise&lt;Message&lt;*&gt;&gt;`.

#### `ScopedEvents.off(pattern, fn)`

As Events.off.

| Parameter | Type | Meaning |
|---|---|---|
| `[pattern]` | `string` |  |
| `[fn]` | `Function` |  |

Returns `void`.

#### `ScopedEvents.publish(topic, data, options)`

As Events.publish, to this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `data` | `*` |  |
| `[options]` | `PublishOptions` |  |

Returns `Promise&lt;Receipt&gt;`.

#### `ScopedEvents.request(topic, data, options)`

As Events.request, in this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `data` | `*` |  |
| `[options]` | `RequestOptions` |  |

Returns `Promise&lt;Message&lt;*&gt;&gt;`.

#### `ScopedEvents.reply(topic, fn)`

As Events.reply.

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `fn` | `function(Message&lt;*&gt;): *` |  |

Returns `function(): void`.

#### `ScopedEvents.stream(pattern, options)`

As Events.stream, in this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `AsyncIterable&lt;Message&lt;*&gt;&gt;`.

#### `ScopedEvents.topic(name, o)`

As Events.topic, in this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[o]` | `Object` |  |

Returns `Topic`.

### class `Topic`

A typed handle on a topic (or a pattern: publishing then names the topic in options.topic).

#### `new Topic(events, name, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Events` |  |
| `name` | `string` |  |
| `o` | `{kind: string, validate: Function, scope: string}` |  |

#### `Topic.on(fn, options)`

Hears this topic's messages.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Message&lt;T&gt;): void` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `function(): void`.

#### `Topic.subscribe(fn, options)`

A subscription to this topic.

| Parameter | Type | Meaning |
|---|---|---|
| `[fn]` | `function(Message&lt;T&gt;): void` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `Subscription`.

#### `Topic.once(options)`

The next message.

| Parameter | Type | Meaning |
|---|---|---|
| `[options]` | `Object` |  |

Returns `Promise&lt;Message&lt;T&gt;&gt;`.

#### `Topic.publish(data, options)`

Publishes data of this topic's kind (options.topic names the topic when the handle is a pattern).

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `T` |  |
| `[options]` | `PublishOptions` |  |

Returns `Promise&lt;Receipt&gt;`.

#### `Topic.request(data, options)`

Asks on this topic.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `T` |  |
| `[options]` | `RequestOptions` |  |

Returns `Promise&lt;Message&lt;*&gt;&gt;`.

#### `Topic.stream(options)`

This topic's messages as an async iterator.

| Parameter | Type | Meaning |
|---|---|---|
| `[options]` | `SubscribeOptions` |  |

Returns `AsyncIterable&lt;Message&lt;T&gt;&gt;`.

### `createEvents(options)`

A new Events with no server: the page and (when given) the tabs.

| Parameter | Type | Meaning |
|---|---|---|
| `[options]` | `EventsOptions` |  |

Returns `Events`.

### `covers(general, specific)`

Says whether every topic of the specific pattern is a topic of the general one.

| Parameter | Type | Meaning |
|---|---|---|
| `general` | `string` |  |
| `specific` | `string` |  |

Returns `boolean`.

## drishti_subscription.js

### `SUBSCRIPTION_STATES`

A subscription's states. `coalesced`: live, but the server sends the latest value per key, not every change (a slow client).

### class `Subscription`

A subscription to a pattern.

#### `new Subscription(events, pattern, fn, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` | the Events it belongs to |
| `pattern` | `string` |  |
| `fn` | `?function(Object): void` |  |
| `o` | `Object` | its options (SubscribeOptions) |

#### `Subscription.latest(key)`

The latest message (of a key, when given; a message's key is what a later one replaces).

| Parameter | Type | Meaning |
|---|---|---|
| `[key]` | `string` |  |

Returns `?Object`.

#### `Subscription.latestAll()`

Every latest message by key, oldest first.

Returns `Object[]`.

#### `Subscription.subscribe(fn)`

A feed: fn hears each message's data (and the message), so drishti-grid's connectLive and drishti-data's liveSource take a subscription as they take any feed.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(*, Object): void` |  |

Returns `function(): void`: stops it.

#### `Subscription.byKind(handlers)`

Handlers by the message's kind ({ rows: fn, resync: fn, ... }; '*' hears the kinds no handler names): each hears the data and the message. With it a subscription is a live-set channel: { subscribe: (h) =&gt; subscription.byKind(h) }.

| Parameter | Type | Meaning |
|---|---|---|
| `handlers` | `Object&lt;string, function(*, Object): void&gt;` |  |

Returns `function(): void`: stops them.

#### `Subscription.toGrid(grid, o)`

Feeds a grid with backpressure: the flow ends in the grid's queueChanges with at most one batch in flight, everything that arrives meanwhile folded by row id (each message's data: a transaction, every row, or a data-changed notice).

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` | a drishti-grid Grid or GridModel (anything with queueChanges) |
| `[o]` | `import('./drishti_flow.js').GridSinkOptions` | getRowId, maxInFlight, highWater, onStats |

Returns `{sink: GridSink, stop: function(): void}`: stop: the grid hears no more.

#### `Subscription.off()`

Ends it: the listeners are stopped, a server is told, iterators end.

Returns `void`.

## drishti_envelope.js

### class `EventError`

A failure of drishti-events, in words: a code and the detail.

#### `new EventError(code, detail, extra)`

| Parameter | Type | Meaning |
|---|---|---|
| `code` | `string` | 'topic.invalid', 'timeout', 'no.responder', 'forbidden', ... (a server may send codes of its own) |
| `detail` | `string` | what happened, in words |
| `[extra]` | `Object` | more fields kept on the error (retry, status) |

### class `TimeoutError`

A wait that ran out of time.

#### `new TimeoutError(detail)`

| Parameter | Type | Meaning |
|---|---|---|
| `detail` | `string` |  |

### class `AbortError`

A wait that was given up (its AbortSignal fired, or the Events was closed).

#### `new AbortError(detail)`

| Parameter | Type | Meaning |
|---|---|---|
| `[detail]` | `string` |  |

### `MAX_ID_LENGTH`

The longest id the protocol allows.

### `isMessage(x)`

Says whether a value is a message made by drishti-events (and not a plain payload some other code put on the page's bus).

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `*` |  |

Returns `boolean`.

### `checkTopic(topic, own)`

Throws when a topic is not one a message may be published on (or, with own, a library's own '$' topic).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `*` |  |
| `[own]` | `boolean` | '$' topics allowed |

Returns `string`: the topic.

### `checkPattern(pattern)`

Throws when a pattern is not one a listener may name ('$events.*' allowed: the library's own topics).

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `*` |  |

Returns `string`: the pattern.

### `matches(pattern, topic)`

Says whether a topic matches a pattern (drishti-core's matcher; a library's own '$' topics too).

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `topic` | `string` |  |

Returns `boolean`.

### `patternsOverlap(a, b)`

Says whether some topic matches both patterns.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `string` |  |
| `b` | `string` |  |

Returns `boolean`.

### `shape(spec)`

A small shape checker: shape({ symbol: 'string', bid: 'number', note: 'string?', legs: [{ side: 'string' }], at: { x: 'number' } }). Types: string, number, boolean, object, array, any, null; a final "?" makes a field optional; an array of one shape is a list of that shape; an object is a nested shape. Fields not named are allowed.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |

Returns `Validator`.

## drishti_timing.js

### `systemClock(o)`

The page's own clock (or Node's): Date.now, setTimeout, requestAnimationFrame, Math.random and the document's visibility.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{document: Object}` | the document whose visibility counts (default the page's) |

Returns `Clock`.

### `testClock(o)`

A clock for tests: time moves only when the test says.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{seed: number, start: number}` | seed default 1; start: the clock's first time (default 1,794,000,000,000) |

Returns `TestClock`.

### `seededRandom(seed)`

A seeded random function (mulberry32): the same seed, the same numbers.

| Parameter | Type | Meaning |
|---|---|---|
| `seed` | `number` |  |

Returns `function(): number`.

### class `Backoff`

Exponential back-off with full jitter: attempt n waits a random time up to min(max, base * factor^n), never under half the base, and never under a floor a server advised (bye's afterMs, SSE's retry:).

#### `new Backoff(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{baseMs: number, maxMs: number, factor: number, jitter: boolean, random: function(): number}` | baseMs default 500; maxMs default 30,000; factor default 2; jitter default true; random: the clock's |

#### `Backoff.next(floorMs)`

The wait before the next attempt (and the attempt counted).

| Parameter | Type | Meaning |
|---|---|---|
| `[floorMs]` | `number` | a server's advice: wait at least this |

Returns `number`: ms.

#### `Backoff.reset()`

A connection held: the next wait starts small again.

Returns `void`.

### class `Heartbeat`

A watchdog on the clock: beat() on every sign of life; when none comes for timeoutMs, onTimeout runs (once until the next beat).

#### `new Heartbeat(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{timeoutMs: number, onTimeout: function(): void, clock: Clock}` | timeoutMs 0: no watch |

#### `Heartbeat.beat()`

A sign of life: the watch starts again.

Returns `void`.

#### `Heartbeat.setTimeoutMs(ms)`

Watches with a new timeout (a server's figure from its welcome).

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `number` |  |

Returns `void`.

#### `Heartbeat.stop()`

Stops watching.

Returns `void`.

## drishti_protocol.js

### `PROTOCOL_VERSION`

The protocol's version.

### `SUBPROTOCOL`

The WebSocket sub-protocol of version 1 (a host that needs its own name gives the option subprotocol).

### `CLIENT_FRAMES`

The frames a client sends.

### `SERVER_FRAMES`

The frames a server sends.

### `ERROR_CODES`

The protocol's own error codes (a server may send any other code of its own).

### `CLOSE_CODES`

WebSocket close codes: 4400 a bad frame, 4401 not authenticated, 4403 forbidden, 4408 no hello in time, 4429 too fast, 4500 the server's fault.

### `encodeFrames(frames)`

One frame or a batch, as the text a transport sends.

| Parameter | Type | Meaning |
|---|---|---|
| `frames` | `Object[]` |  |

Returns `string`.

### `decodeFrames(text, o)`

Reads a transport message: its frames, or why it was dropped (too-large, not-json, not-a-frame). A frame of an unknown type is kept with unknown: true (to be counted and ignored).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[o]` | `{maxBytes: number}` | maxBytes default 1 MB |

Returns `{frames: Object[], bytes: number, error: ?string}`.

### `checkFrame(f)`

Checks a server's frame before use: true, or what is wrong in words.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Object` |  |

Returns `(true\|string)`.

### `hlcWall(hlc)`

The wall-clock part of a server's hybrid logical clock value, in ms since 1970, or null when it cannot be read. Read: a number (ms), a string of digits with an optional counter and node after it ('1794000000123', '1794000000123-0004', '1794000000123:4:node-a'), or an ISO 8601 date-time ('2026-11-28T10:15:00.123Z', with an optional counter after a '#').

| Parameter | Type | Meaning |
|---|---|---|
| `hlc` | `(string\|number\|undefined\|null)` |  |

Returns `?number`.

### `hlcCounter(hlc)`

The logical counter of an hlc (the decimal digits after the wall clock), or 0 when there is none.

| Parameter | Type | Meaning |
|---|---|---|
| `hlc` | `(string\|number\|undefined\|null)` |  |

Returns `number`.

### `compareHlc(a, b)`

Orders two hlc values: negative when a is earlier, 0 when equal, positive when later (wall clock first, then counter). A value that cannot be read orders before one that can.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `(string\|number)` |  |
| `b` | `(string\|number)` |  |

Returns `number`.

### `latencyFrom(msg, offset)`

How long a message took from the server's clock to this page's: receivedAt minus the wall part of its hlc (its time when it has no hlc), in ms, never negative. With `offset` (the heartbeat's estimate of the server's clock minus this page's, metrics().server.offset) the page's clock is corrected first. Null when the message carries neither.

| Parameter | Type | Meaning |
|---|---|---|
| `msg` | `Object` | a Message |
| `[offset]` | `number` | ms the server's clock is ahead of this page's (default 0) |

Returns `?number`.

## drishti_flow.js

### `OVERFLOW_RULES`

The overflow rules of a buffer.

### `HIDDEN_DELIVERY_MS`

How long a hidden page waits between deliveries (it has no animation frames).

### class `Conflater`

The latest value by key: push messages, take what is held in arrival order (a later message with a held key takes the earlier one's place, or is merged into it). Bounded: past max the overflow rule applies.

#### `new Conflater(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{key: (string\|function(Object): ?string), merge: function(Object, Object): Object, max: number, overflow: string, onDrop: function(Object, string): void}` | key: a field of the message ('key', 'topic'), else of its data, or a function (null: not conflated); default the message's key. max default 10,000; overflow default 'conflate' (a message whose key is held replaces it, else the oldest goes); onDrop hears each dropped message and its reason (conflated, overflow) |

#### `Conflater.push(m)`

Adds a message (it may replace a held one with its key, or be dropped by the overflow rule).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |

Returns `boolean`: false: the message was refused (overflow 'error' or 'drop-newest').

#### `Conflater.take()`

Takes everything held, in arrival order.

Returns `Object[]`.

#### `Conflater.clear()`

Forgets everything held.

Returns `void`.

### class `GridSink`

A grid fed with backpressure: at most maxInFlight batches in the grid, everything arriving meanwhile folded by row id. A message's data is {type: 'transaction', add, update, remove}, {type: 'rows', rows} or {type: 'dataChanged', ...}.

#### `new GridSink(target, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `target` | `{queueChanges: function(Object): Promise, setRows: function(Object[]): void, dataChanged: function(Object): void}` | a drishti-grid Grid or GridModel (or anything with those methods) |
| `[o]` | `GridSinkOptions` |  |

#### `GridSink.push(msg)`

One message's data: a transaction, every row, or a data-changed notice.

| Parameter | Type | Meaning |
|---|---|---|
| `msg` | `Object` |  |

Returns `void`.

#### `GridSink.drained()`

Resolves when everything received has reached the grid.

Returns `Promise&lt;void&gt;`.

## drishti_tabs.js

### `TABS_VERSION`

The version of the tab frames.

### class `TabsScope`

The 'tabs' scope of an Events: an adapter over one BroadcastChannel, opened when first used.

#### `new TabsScope(events, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` | the Events it serves |
| `[o]` | `{namespace: string, env: Object}` |  |

#### `TabsScope.publish(m)`

Sends a message to the other tabs.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |

Returns `Promise&lt;{acked: boolean}&gt;`.

#### `TabsScope.request(m, o)`

Asks the other tabs; the first answer wins (the Events times it out). Aborting tells the tab that works on it.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |
| `o` | `{signal: AbortSignal}` |  |

Returns `Promise&lt;Object&gt;`.

#### `TabsScope.subscribe()`

Listening needs the channel open; nothing is asked of anyone.

Returns `boolean`: false: active at once.

#### `TabsScope.unsubscribe()`

Nothing to give back.

Returns `void`.

#### `TabsScope.reply(pattern, fn)`

Answers requests from the other tabs.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `fn` | `function(Object): *` |  |

Returns `function(): void`.

#### `TabsScope.signOut()`

Tells the other tabs the person signed out (each empties its queue and forgets its stream positions).

Returns `Promise&lt;void&gt;`.

#### `TabsScope.metrics()`

The scope's figures.

Returns `Object`.

#### `TabsScope.destroy()`

Closes the channel.

Returns `void`.

### class `Leader`

The leader among the tabs of one namespace: the tab holding a Web Lock. When it closes, the next tab waiting takes over.

#### `new Leader(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{name: string, env: Object, onLead: function(): void}` |  |

#### `Leader.start()`

Waits for the lock; onLead runs when this tab leads (held until stop()).

Returns `void`.

#### `Leader.stop()`

Gives the lock back (the next tab leads).

Returns `void`.

## drishti_metrics.js

### `BUCKETS`

The upper bounds of the histogram's buckets, in milliseconds: 0.01 ms doubling to about 84 s, then one for the rest.

### class `Histogram`

A histogram of durations in fixed log-scale buckets.

#### `new Histogram()`

An empty histogram.

#### `Histogram.add(ms)`

Counts one duration.

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `number` |  |

Returns `void`.

#### `Histogram.quantile(p)`

The duration under which this share of the counts falls (a bucket's upper bound; the largest seen for the last bucket).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `number` | 0.5, 0.99 |

Returns `?number`: null when nothing was counted.

#### `Histogram.summary()`

The figures a metrics object shows.

Returns `{count: number, p50: ?number, p99: ?number, max: ?number}`.

### class `Rate`

Counts per second over the last one and ten seconds (ten one-second slots).

#### `new Rate(clock)`

| Parameter | Type | Meaning |
|---|---|---|
| `clock` | `{now: function(): number}` |  |

#### `Rate.add(n)`

Counts n now.

| Parameter | Type | Meaning |
|---|---|---|
| `[n=1]` | `number` |  |

Returns `void`.

#### `Rate.summary()`

Per second over the last second (the one before this one) and the last ten.

Returns `{total: number, perSecond1s: number, perSecond10s: number}`.

## drishti_trace.js

### class `Recorder`

A ring of message headers and what became of each, with the connection's and the subscriptions' changes beside them.

#### `new Recorder(clock, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `clock` | `{now: function(): number}` |  |
| `[o]` | `RecorderOptions` |  |

#### `Recorder.record(m, dir, scope)`

Records a message coming in or going out.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |
| `dir` | `('in'\|'out')` |  |
| `[scope]` | `string` |  |

Returns `?Object`: the entry.

#### `Recorder.delivered(m, pattern, listeners)`

A message was delivered to a subscription's listeners.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |
| `pattern` | `string` |  |
| `listeners` | `number` |  |

Returns `void`.

#### `Recorder.dropped(m, reason, words, pattern)`

A message stopped: the reason in a word and in words.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `?Object` |  |
| `reason` | `string` |  |
| `words` | `string` |  |
| `pattern` | `?string` |  |

Returns `void`.

#### `Recorder.state(d)`

The connection changed state.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `Object` | $events.state's data |

Returns `void`.

#### `Recorder.note(n)`

Something beside the messages: a subscription's change, a gap, a listener's error.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `Object` | with type |

Returns `void`.

#### `Recorder.find(q)`

The entries matching a filter, newest last.

| Parameter | Type | Meaning |
|---|---|---|
| `[q]` | `{topic: string, key: string, id: string, since: number, dir: string}` | topic may be a pattern |

Returns `Object[]`.

#### `Recorder.clear()`

Forgets everything recorded.

Returns `void`.

#### `Recorder.metrics()`

The recorder's figures.

Returns `{headers: number, max: number, payloads: boolean}`.

### `explainWhy(events, q)`

Why a message did or did not reach the page's listeners: the steps in words, the first that failed marked.

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` | the Events |
| `q` | `{topic: string, key: string, id: string, since: number}` |  |

Returns `import('../../drishti-visual/src/drishti_index.js').ExplainResult`: with failed: the first step that failed (or null) and steps' ok.

## drishti_index.js

### `segment(text)`

Encodes any text as one topic segment (drishti-core's segment): 'Bank of Canada' becomes one segment a topic can carry.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string`.

## Types of drishti-events-core

### `Message` : `Object`

A message.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | unique per publisher; made by the publisher |
| `topic` | `string` | 'prices.fx.USDCAD' |
| `data` | `T` | any JSON value |
| `time` | `number` | the publisher's clock, ms since 1970 |
| `source` | `string` | who published: a server's name, 'page', or 'tab:&lt;id&gt;' |
| `[seq]` | `number` | the position in its stream (a server's messages) |
| `[stream]` | `string` | the stream the seq counts in (default: the topic) |
| `[hlc]` | `(string\|number)` | the server's hybrid logical clock value when it published (read it with hlcWall, order with compareHlc) |
| `[key]` | `string` | what a later message replaces (conflation) |
| `[kind]` | `string` | the name of the data's shape ('tick', 'rows') |
| `[re]` | `string` | the id of the request this answers |
| `[meta]` | `Object&lt;string, string&gt;` | headers (a trace id) |
| `scope` | `('page'\|'tabs'\|'server')` | where it came from (added on receipt) |
| `receivedAt` | `number` | this page's clock (added on receipt) |
| `[retained]` | `boolean` | a last value sent on subscribing |
| `[replayed]` | `boolean` | a message sent again after a gap |
| `[invalid]` | `boolean` | it failed its kind's check and was delivered anyway (onInvalid: 'deliver') |

### `Validator`

A check of a message's data: true, or what is wrong in words.

| Name | Type | Meaning |
|---|---|---|
| `data` | `*` |  |
| `[message]` | `Message&lt;*&gt;` |  |

### `Receipt` : `Object`

What a publish answers once it is delivered.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the message's id |
| `topic` | `string` | the topic published to |
| `time` | `number` | when it was published |
| `to` | `string[]` | the scopes it went to |
| `acked` | `boolean` | a server acknowledged it (always true for the page and the tabs once sent) |
| `[unrouted]` | `string[]` | scopes routed to that this Events does not have (counted as dropped: unrouted) |

### `SubscribeOptions` : `Object`

The options of a subscription (section 2.3 of the design).

| Name | Type | Meaning |
|---|---|---|
| `[scope]` | `('page'\|'tabs'\|'server')` | hear only this scope (default: every scope the routes give) |
| `[signal]` | `AbortSignal` | ends it |
| `[where]` | `function(Message&lt;*&gt;): boolean` | false drops the message (recorded as filtered) |
| `[validate]` | `function(*, Message&lt;*&gt;): (boolean\|string)` | one more check of the data (true, or words) |
| `[onInvalid='drop']` | `('drop'\|'deliver')` | a message that fails its check: dropped, or delivered marked invalid |
| `[conflate]` | `({key: (string\|function(Message&lt;*&gt;): string), merge: function(Message&lt;*&gt;, Message&lt;*&gt;): Message&lt;*&gt;}\|boolean)` | keep only the latest message per key until delivery (key: a field of the message, or of its data, or a function; default the message's key); merge combines an older and a newer one |
| `[deliver='now']` | `('now'\|'frame'\|{everyMs: number})` | when to deliver: at once, once per animation frame, at most this often |
| `[batch=false]` | `boolean` | the listener receives an array per delivery |
| `[buffer]` | `{max: number, overflow: ('conflate'\|'drop-oldest'\|'drop-newest'\|'error')}` | the most messages held undelivered (default 10,000, overflow conflate) |
| `[retained=false]` | `boolean` | ask the server for the last value of each matching topic first |
| `[from='resume']` | `('now'\|'resume')` | after a reconnect: nothing missed, or what was missed |
| `[onGap='replay']` | `('replay'\|'resync'\|'ignore')` | what a gap in a stream does |
| `[staleMs]` | `number` | how long silence is normal |

### `PublishOptions` : `Object`

The options of a publish.

| Name | Type | Meaning |
|---|---|---|
| `[to]` | `(string\|string[])` | the scope or scopes (default: the routes) |
| `[key]` | `string` | what a later message replaces |
| `[kind]` | `string` | the name of the data's shape |
| `[meta]` | `Object&lt;string, string&gt;` | headers |
| `[ack]` | `boolean` | wait for a server's acknowledgement (default true to a server) |
| `[queue='memory']` | `('memory'\|'persist'\|boolean)` | while not connected: held in memory, kept on disk, or false: fail at once |
| `[ttlMs]` | `number` | dropped from the queue when older |
| `[signal]` | `AbortSignal` | aborting it drops a message still waiting in the queue |

### `RequestOptions` : `Object`

The options of a request.

| Name | Type | Meaning |
|---|---|---|
| `[timeoutMs=10000]` | `number` | how long to wait for the answer |
| `[signal]` | `AbortSignal` | aborting tells the server (cancel) |
| `[to]` | `(string\|string[])` | the scope (default: the routes) |
| `[kind]` | `string` | the name of the data's shape |
| `[meta]` | `Object&lt;string, string&gt;` | headers |

### `EventsOptions` : `Object`

The options of an Events.

| Name | Type | Meaning |
|---|---|---|
| `[routes]` | `Object&lt;string, (string\|string[])&gt;` | pattern to scope or scopes ('ui.&gt;': 'page', '&gt;': 'server'); the most specific pattern wins; a topic no route matches takes the default (with a server: 'ui.&gt;' the page, everything else the server; without one: the page) |
| `[clock]` | `Clock` | every timer, time and random number (testClock() in tests) |
| `[bus]` | `EventBus` | the page's bus (default drishti-core's shared bus) |
| `[source='page']` | `string` | the source named on this page's messages |
| `[limits]` | `Object&lt;string, number&gt;` | the ceilings (DEFAULT_LIMITS) |
| `[signal]` | `AbortSignal` | ends the whole Events (a component's life) |
| `[namespace]` | `string` | differs per application and signed-in person: the tabs' channel, the shared hub and the queue's database carry it, so a second person on the same origin shares nothing |
| `[tabs=true]` | `boolean` | false: no 'tabs' scope (it is there wherever the browser has a BroadcastChannel) |
| `[env]` | `Object` | stand-ins for the browser's classes (BroadcastChannel, SharedWorker, locks, WebSocket, ...) in tests |
| `[onError]` | `function(Error, Object): void` | also told of every error published on $events.error |
| `[recorder]` | `(import('./drishti_trace.js').RecorderOptions\|boolean)` | the recorder behind explain and the inspector (false: off) |
| `[onMetrics]` | `function(Object): void` | given events.metrics() once a second (a host's own telemetry) |

### `GridSinkOptions` : `Object`

The options of a grid sink.

| Name | Type | Meaning |
|---|---|---|
| `[getRowId]` | `function(Object): string` | default row.id |
| `[maxInFlight=1]` | `number` | batches in the grid's queueChanges at once |
| `[highWater=10000]` | `number` | pending rows past which the sink says it is behind |
| `[onStats]` | `function(Object): void` | the counts after each batch (received, applied, coalesced, batches, maxQueue, behind, pending) |

### `RawMapping` : `Object`

How raw mode turns a server's own JSON into messages.

| Name | Type | Meaning |
|---|---|---|
| `[topicOf]` | `function(*, {event: string, id: ?string}): string` | default: one topic, 'feed' |
| `[seqOf]` | `function(*, {event: string, id: ?string}): (number\|undefined)` | default: the value's seq, when a number |
| `[idOf]` | `function(*, {event: string, id: ?string}): (string\|undefined)` | default: the SSE event id, else the value's id |
| `[keyOf]` | `function(*, {event: string, id: ?string}): (string\|undefined)` | default: none |
| `[kindOf]` | `function(*, {event: string, id: ?string}): (string\|undefined)` | default: the SSE event name (other than message) |

### `Clock` : `Object`

The clock every part of the library reads.

| Name | Type | Meaning |
|---|---|---|
| `now` | `function(): number` | ms since 1970 |
| `setTimeout` | `function(Function, number): *` | as the platform's setTimeout |
| `clearTimeout` | `function(*): void` | cancels a timer of this clock |
| `requestFrame` | `function(Function): *` | the next animation frame (a timer of 16 ms where the page has none) |
| `cancelFrame` | `function(*): void` | cancels a frame asked for with requestFrame |
| `random` | `function(): number` | a number in [0, 1) |
| `hidden` | `function(): boolean` | whether the page is hidden (no animation frames come then) |

### `TestClock` : `Object`

A clock a test moves by hand.

| Name | Type | Meaning |
|---|---|---|
| `now` | `function(): number` | the test's time in ms |
| `setTimeout` | `function(Function, number): number` | a timer on the test's time |
| `clearTimeout` | `function(*): void` | cancels a timer |
| `requestFrame` | `function(Function): number` | a frame that runs when frame() is called |
| `cancelFrame` | `function(*): void` | cancels a frame |
| `random` | `function(): number` | seeded |
| `hidden` | `function(): boolean` | whether setHidden(true) was last called |
| `tick` | `function(number): number` | moves time on by ms, running every timer that falls due (in time order, timers set on the way included); answers how many ran |
| `frame` | `function(): number` | runs the animation frames asked for so far (time does not move); answers how many ran |
| `runAll` | `function(number): number` | runs timers until none is left (at most `limit`, default 100,000, so a timer that sets itself again cannot hang a test); answers how many ran |
| `setHidden` | `function(boolean): void` | hides or shows the page (a hidden page gets no frames) |
| `pending` | `function(): number` | how many timers wait |

### `RecorderOptions` : `Object`

The options of the recorder.

| Name | Type | Meaning |
|---|---|---|
| `[max=5000]` | `number` | the headers kept |
| `[payloads=false]` | `boolean` | keep each message's data too (for the inspector; a developer's choice) |

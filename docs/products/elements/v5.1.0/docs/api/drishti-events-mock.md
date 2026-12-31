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

# drishti-events-mock

The mock server of drishti-events and MockTabs (several Events in one page joined as if they were tabs), for tests and demos with no server

Bundle `elements/drishti-events-mock/drishti_events_mock.js`, global `Drishti.elements.events_mock`, declarations `elements/drishti-events-mock/drishti-events-mock.d.ts`; layer 4, stability [preview](../POLICY.md#stability-tiers), since 3.7.0, bundle 22,731 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-events-core`](drishti-events-core.md), [`drishti-events-link`](drishti-events-link.md) |

## drishti_mock.js

### class `MockTabs`

Tabs in one page.

#### `new MockTabs(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{clock: Object, worker: boolean}` | clock: delivery on its timers; worker: false leaves the SharedWorker out (the leader tab is then the hub) |

#### `MockTabs.tab(extra)`

The environment of one more tab: give it to createEvents or connect as env.

| Parameter | Type | Meaning |
|---|---|---|
| `[extra]` | `Object` | more of the environment (a WebSocket stand-in, ...) |

Returns `Object`: env, with close() to close the tab.

#### `MockTabs.workerHost(name)`

The hub a mock SharedWorker holds (tests look inside), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `[name]` | `string` | default the first worker |

Returns `?Object`.

#### `MockTabs.close(env)`

Closes a tab: its channels and ports close, its locks are released (the next tab waiting takes them).

| Parameter | Type | Meaning |
|---|---|---|
| `env` | `Object` | a tab's environment |

Returns `void`.

### `MOCK_CAN`

What a MockServer offers in its welcome.

### class `MockServer`

An in-page server that speaks the events protocol, version 1, for tests and demos.

#### `new MockServer(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `MockServerOptions` |  |

#### `MockServer.transport(ctx)`

The transport the client's connection uses (connect(server) calls it for every attempt).

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the connection's transport context (onOpen, onText, onClose) |

Returns `{kind: string, send: function(Object[]): Promise&lt;void&gt;, close: function(number): void, bufferedAmount: function(): number}`.

#### `MockServer.publish(topic, data, o)`

Publishes a message to every connection subscribed to a matching pattern (numbered in its stream, retained, logged).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `data` | `*` |  |
| `[o]` | `{key: string, kind: string, stream: string, meta: Object, id: string, source: string, retain: boolean}` |  |

Returns `Object`: the msg frame.

#### `MockServer.reply(pattern, fn)`

Answers requests on a topic or pattern.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `fn` | `function({topic: string, data: *, id: string, signal: AbortSignal}): *` | what it returns is the answer; what it throws, the error |

Returns `function(): void`: stops answering.

#### `MockServer.every(ms, fn)`

Runs fn every ms on the server's clock (a ticker).

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `number` |  |
| `fn` | `function(): void` |  |

Returns `function(): void`: stops it.

#### `MockServer.drop()`

Drops every connection (as a network would: close 1006).

Returns `void`.

#### `MockServer.partition(ms)`

Drops every connection and refuses new ones for ms.

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `number` |  |

Returns `void`.

#### `MockServer.lose(n)`

The next n messages published are not sent (their numbers are used: the clients see a gap).

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `void`.

#### `MockServer.duplicate(n)`

The next n messages are sent twice.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `void`.

#### `MockServer.delay(ms)`

Every frame, both ways, takes ms (0 to stop).

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `number` |  |

Returns `void`.

#### `MockServer.reorder(n)`

The next n messages are held and sent in reverse order.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `void`.

#### `MockServer.refuse(what, pattern)`

Refuses connections: 'auth' (close 4401: the client asks auth once more), 'forbidden' (4403: it stops), or null to accept again; a pattern for 'subscribe' refuses subscriptions it covers; 'publish' makes the server read only.

| Parameter | Type | Meaning |
|---|---|---|
| `what` | `(?string)` | 'auth', 'forbidden', 'publish', null |
| `[pattern]` | `string` | with 'subscribe': which patterns |

Returns `void`.

#### `MockServer.restart()`

Restarts: a new epoch (the numbering starts again), the log, the retained values and the sessions forgotten, every connection dropped.

Returns `void`.

#### `MockServer.slow(n)`

The next n messages are dropped for every client as a slow client's would be; then a gap frame says so.

| Parameter | Type | Meaning |
|---|---|---|
| `[n=5]` | `number` |  |

Returns `void`.

#### `MockServer.fidelity(mode, pattern)`

Says every subscription that hears `pattern` (default: all) how much detail it now gets: 'full', or 'coalesced' (what a slow client gets). The frame is the protocol's `fidelity`; the mock does not itself reduce what it sends.

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `string` |  |
| `[pattern]` | `string` |  |

Returns `void`.

#### `MockServer.close()`

Stops every timer and connection; the address is free again.

Returns `void`.

## Types of drishti-events-mock

### `MockServerOptions` : `Object`

The options of a MockServer.

| Name | Type | Meaning |
|---|---|---|
| `[clock]` | `Object` | its timers (testClock in tests; default the system's) |
| `[address='mock:']` | `string` | connect(address) finds it; null: not registered |
| `[heartbeatMs=15000]` | `number` | said in welcome |
| `[logSize=10000]` | `number` | the messages kept per stream for replay |
| `[dedupeMs=120000]` | `number` | how long a publish's id is remembered |
| `[auth]` | `function(?string): (boolean\|string)` | checks hello's token: true, or why not (closed with 4401) |
| `[can]` | `string[]` | what welcome offers (default MOCK_CAN) |
| `[name='mock']` | `string` | the source named on its messages |

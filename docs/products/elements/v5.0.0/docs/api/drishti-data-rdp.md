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

# drishti-data-rdp

The Drishti Data Protocol client: a grid's rows from a server that speaks it (pages, filters, sorts, Arrow or NDJSON, a followed change feed), the graph and live-set helpers, and the wire

Bundle `elements/drishti-data-rdp/drishti_data_rdp.js`, global `Drishti.elements.data_rdp`, declarations `elements/drishti-data-rdp/drishti-data-rdp.d.ts`; layer 3, stability [preview](../POLICY.md#stability-tiers), since 3.7.0, bundle 52,264 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-data-core`](drishti-data-core.md) |

## drishti_rdp.js

### `rdpRows(page)`

The rows of a page as objects, from either JSON form (columnar-by-row or objects).

| Parameter | Type | Meaning |
|---|---|---|
| `page` | `Object` | the host's page |

Returns `Object[]`.

### `toRdpFilter(model, o)`

The grid's filter model (and quick filter) as the protocol's filter tree, or null when nothing filters.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object&lt;string, Object&gt;` | column id to its filter (drishti-core's ColumnFilter) |
| `[o]` | `{quickFilter: string, quickColumns: string[], kinds: Object&lt;string, string&gt;}` | quickFilter: words, each of which must be in one of quickColumns (text columns); kinds: a column's type when its filter does not name one (text, number, decimal, date, list; a decimal column's values travel as exact text) |

Returns `?Object`.

### `toRdpSort(sortModel)`

The sort model as the query's sort list.

| Parameter | Type | Meaning |
|---|---|---|
| `sortModel` | `Array&lt;{colId: string, sort: string}&gt;` |  |

Returns `Array&lt;{col: string, dir: string}&gt;`.

### `rdpKeyId(key, row)`

A row's key as text: the key values in key order (the id a grid and a remove patch agree on).

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string[]` | the schema's key columns |
| `row` | `Object` |  |

Returns `string`.

### `rdpSource(o)`

A table of a Data Protocol host as a data source.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` |  |
| `o.base` | `string` | the host's base address |
| `o.table` | `string` | the table's name |
| `[o.query]` | `Object` | a fixed part of every query (columns, filter, sort, params): the grid's own is added to it |
| `[o.asOf]` | `string\|{epoch: string, seq: number}` | read as of a date, a timestamp or a host position (text: needs `asof`, the answer is historical), or the snapshot of a version again (needs `snapshot`: consistent paging, not historical) |
| `[o.origin]` | `string` | the page's origin (default location.origin; outside a page the base's origin must be given here or in allow) |
| `[o.allow]` | `string[]` | other origins the base may be on (PROTOCOL 9: default none, the page's own origin only) |
| `[o.welcomeMs]` | `number` | (bridge) how long baseDocument() waits for the host's welcome (default 2000) |
| `[o.live]` | `boolean` | follow the table's changes in subscribe (needs `changes`) |
| `[o.fetch]` | `Function` | the host's fetch |
| `[o.headers]` | `Object` | extra request headers (a token) |
| `[o.onNotices]` | `function(Object[]): void` | each answer's notices |
| `[o.onRefused]` | `function(string): void` | a refusal in words (a restricted column asked to sort, filter or group) |
| `[o.csrf]` | `string\|function(): string` | sent as X-Rachana-CSRF with a write |
| `[o.form]` | `string` | the row form: 'auto' (default), 'json', 'arrow' or 'ndjson' |
| `[o.arrow]` | `Object` | the Arrow JS module (default: the page's, else the vendored one, loaded on the first Arrow page) |
| `[o.bridge]` | `{post: function(Object), listen: function(function): function}` | the in-process bridge (PROTOCOL 12) instead of fetch |
| `[o.filter]` | `Object` | (live) a filter tree for the change stream: only the matching rows (needs changes.filter) |
| `[o.everyMs]` | `number` | (live) conflate the change stream to at most one message per everyMs (PROTOCOL 8.4) |
| `[o.window]` | `{keys: Array, top: boolean}` | (live) a windowed stream: only the patches of the keys the page shows (needs changes.window) |
| `[o.events]` | `{subscribe: function(string, function, Object): *, on: function(string, function): *}` | a drishti-events hub (duck-typed, nothing imported): the changes follow on the topic rdp.&lt;table&gt; with the hub's resume; wins over `subscribe`, the bridge and the minimal SSE |
| `[o.subscribe]` | `function` | a host's own change stream: (table, after, onFrame, onError, {filter, everyMs, window}) =&gt; stop |

Returns `Object`: a DataSource with schema(), baseDocument(), notices(), historical(), restrictedColumns(), setAsOf(v), write(change), subscribe(fn) and the capabilities the table declares.

### `isRdpSource(s)`

Whether a source is a Data Protocol source (it answers schema and notices).

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `*` |  |

Returns `boolean`.

### `ulid(now)`

A ULID, the id of a change (time, then 80 random bits): sending a change again with its id answers the first answer.

| Parameter | Type | Meaning |
|---|---|---|
| `[now]` | `number` | the time in ms (default: now) |

Returns `string`.

## drishti_rdp-graph.js

### `rdpGraph(o)`

A graph of a Data Protocol host.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | the options of rdpSource (base, fetch, headers, ...) without table, and name: the graph's name |

Returns `{load: function(Object): Promise&lt;Object&gt;, expand: function(Object): Promise&lt;Object&gt;, schema: function(): Promise&lt;Object&gt;, nodes: Object, edgeSource: Object}} load({top, by, keep, filter}) and expand({id, hops, dir, top, by}) answer {nodes, edges, hidden, dropped`: (dropped: edges left out for want of a node the reader may not see).

## drishti_rdp-wire.js

### class `RdpError`

A Data Protocol error: the code (rdp.*), the HTTP status and the host's error object.

#### `new RdpError(status, error)`

| Parameter | Type | Meaning |
|---|---|---|
| `status` | `number` | the HTTP status (0: raised here) |
| `[error]` | `Object` | the host's error object (code, message, ...) |

### class `RdpBridge`

The view's end of the in-process bridge (PROTOCOL 12; a desktop host's web view channel): `hello` first, the host's `welcome` kept (its maskReasons, can and limits: the bridge's base document); requests as bridge messages, each answered once by `res` (or `res.arrow`); subscriptions as `sub` / `unsub`, the host's `msg` frames routed by their `sub` id; `ping` answered by `pong`. Only messages from the given channel are read; a message type not known here is ignored (PROTOCOL 14).

#### `new RdpBridge(ch)`

| Parameter | Type | Meaning |
|---|---|---|
| `ch` | `{post: function(Object), listen: function(function): function}` |  |

#### `RdpBridge.welcome(ms)`

The host's `welcome` (PROTOCOL 12: {v, can?, limits?, maskReasons?}), or null when none came within ms.

| Parameter | Type | Meaning |
|---|---|---|
| `[ms]` | `number` | how long to wait for it (default 2000) |

Returns `Promise&lt;?Object&gt;`.

#### `RdpBridge.request(method, path, body, accept)`

An HTTP-shaped request as its bridge message (tables, a table's schema, its query).

| Parameter | Type | Meaning |
|---|---|---|
| `method` | `string` | the HTTP method it stands for |
| `path` | `string` | /tables, /tables/{name} or /tables/{name}/query |
| `[body]` | `Object` | the query document |
| `[accept]` | `string` | 'arrow' for an Arrow answer |

Returns `Promise&lt;*&gt;`: the body of the answer (Arrow: its bytes).

#### `RdpBridge.subscribe(table, after, filter, everyMs, onFrame, onError, window)`

Follows a table: frames as the HTTP stream gives them (msg, gap; a `subd` first when windowed).

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `string` | the table |
| `after` | `{epoch: string, seq: number}` | the position to follow from |
| `filter` | `?Object` | a filter tree or null |
| `everyMs` | `number` | conflation (0: none) |
| `onFrame` | `function(Object): void` | each frame |
| `onError` | `function(Error): void` | a failure |
| `[window]` | `{keys: Array, top: boolean}` | a windowed stream |

Returns `function(): void`: stops.

#### `RdpBridge.write(table, change)`

A write (PROTOCOL 12 `write`, 16): answered by res whose body is {change, state, message, version?}.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `string` | the table |
| `change` | `Object` | the change |

Returns `Promise&lt;Object&gt;`: the answer.

#### `RdpBridge.window(sub, keys, top)`

A windowed subscription's window changed (PROTOCOL 16 `win`).

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `string` | the subscription (its subd frame) |
| `keys` | `Array` | the keys the page shows |
| `top` | `boolean` | whether it starts at the table's top |

Returns `Promise&lt;void&gt;`.

### `rdpHubSubscribe(hub)`

A drishti-events hub (anything with subscribe(topic, fn, options) and on(topic, fn); nothing is imported) as the `subscribe` hook of rdpFollow: the table on the topic rdp.&lt;table&gt; (PROTOCOL 8.2), each message a frame of the one handler of rdpSource, a resync of the hub for the topic a gap, a change of fidelity a fidelity frame; the hub's own resume is asked for.

| Parameter | Type | Meaning |
|---|---|---|
| `hub` | `{subscribe: function(string, function, Object): *, on: ?function(string, function): *}` |  |

Returns `function(string, Object, function, function, Object): function(): void`: the hook.

### `rdpArrowPage(A, bytes)`

An Arrow IPC stream (PROTOCOL 5.2) as the columnar-by-row JSON page the host would have answered (PROTOCOL 5.1), every protocol fact of the schema metadata kept (page.json `arrowSchemaMetadata`): version {epoch, seq, at?}, historical, total, next, notices. A masked cell is {$masked: true}, with its reason when the host gave one (PROTOCOL 3.2: the `&lt;name&gt;$masked` and `&lt;name&gt;$reason` columns are read, never returned as data columns).

| Parameter | Type | Meaning |
|---|---|---|
| `A` | `Object` | the Apache Arrow JS module (vendored; drishti-data's arrowLib) |
| `bytes` | `Uint8Array` |  |

Returns `Object`.

### `rdpNdjsonPage(text)`

NDJSON text (PROTOCOL 5.3: a header object, then one array of cells per line) as the columnar-by-row JSON page.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `Object`.

### `rdpFollow(o)`

The change stream of a table after a position, the frames (`msg`, `gap`, and `subd` of a windowed stream) parsed, in the minimal SSE form (PROTOCOL 8.2) read with fetch, through a host's own subscription, or over the bridge. The plain stream is `GET {base}/changes?table=&after=&lt;epoch&gt;:&lt;seq&gt;` (the form every host with `changes` offers); a filtered (only the matching rows), conflated (at most one message per everyMs, 8.4) or windowed ({keys, top}: only the patches of the keys the page shows, 16) stream is `POST {base}/changes` with those in the body. Which of them the table declares is the caller's check (rdpSource).

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | {fetch, base, headers, table, after: {epoch, seq}, filter, everyMs, window, bridge, subscribe, onFrame, onError, onEnd} |

Returns `function(): void`: stops.

### `sseFrames(onFrame)`

The frames of an SSE body as they arrive: events end at a blank line, lines end at CR LF, LF or CR (the SSE grammar), `data:` lines joined; each event's data parsed as JSON. A CR LF split between two chunks is one line end.

| Parameter | Type | Meaning |
|---|---|---|
| `onFrame` | `function(Object): void` | each parsed frame |

Returns `{push: function(string): void}`.

## drishti_rdp-live.js

### `rdpSpec(schema, o)`

The declaration LiveSetGrid draws, from a table's schema.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `Object` | the table's schema document |
| `[o]` | `{title: string}` |  |

Returns `Object`.

### `rdpLiveSet(source, o)`

A Data Protocol source as the three things LiveSetGrid takes.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `Object` | an rdpSource (live: true to follow its changes) |
| `[o]` | `{title: string, snapshotRows: number}` |  |

Returns `Promise&lt;{spec: Object, api: Object, channel: Object, source: Object}&gt;`.

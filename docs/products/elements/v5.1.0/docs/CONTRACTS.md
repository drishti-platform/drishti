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
# Contracts with a server

The libraries run with no server. A host that has one tells the libraries where it is with `configure({ endpoints })` and answers in the shapes
below. Anything a component needs and has no address for is off, and says so in words.

```js
Drishti.elements.kernel.configure({ endpoints: { live: '/api/live', changes: '/api/changes', pivotPage: '/pivot', capabilities: '/api/data/capabilities',
                                             events: '/events' } });
```

The shapes a Sutra writes on an element are typed by [option schemas](topics/sutra-options.md).

## The error contract

A failed call is an `ApiError` in words, never a bare status. The server answers a non-2xx status with JSON `{ "code": "<any string>", "detail": "<words>" }`
(a list `issues` names the problems of a refused form, field by field). The client's message is `"<code> <detail>"`, for example `E-1001 No trade IRS-48213 here`. A GET that meets a network
failure or a 502, 503 or 504 is tried again with a growing pause; a 401 calls `onUnauthorized`. The as-of date of a page goes with every call in the
header named by `asOfHeader` (default `X-Drishti-As-Of`).

## The live-set contract (drishti-grid-live, `httpLiveApi`)

`base` is the live-set address (the endpoint `live`) and `id` names one set. Every answer is JSON.

| Call | Request | Answer |
|---|---|---|
| `rows(params)` | `GET <base>/<id>/rows?limit&offset&sort&...` | the rows of the set's snapshot, in order |
| `row(entity)` | `GET <base>/<id>/rows/<entity>` | one record |
| `edit(body)` | `POST <base>/<id>/edit` | the saved record; on a conflict a non-2xx status with the error contract |
| `window(stream, body)` | `POST <base>/<id>/stream/<stream>/window` | the stream's window moved |
| `history(kind, entity)` | `GET <changes>?kind&entity&limit=50` | the change history of a record (`changesUrl`, or the endpoint `changes`) |
| `mine(kind)` | `GET <changes>?mine=true&kind&limit=100` | the signed-in person's own changes |

`pivotHref(layout, live)` links to the endpoint `pivotPage` (`?source=<kind>&lay=<layout JSON>`, and `&live=1`); with none configured it is empty and the
grid draws no Pivot link.

## The data-capabilities contract (drishti-data-core, `ArrowClient`)

`capabilitiesUrl` (default: the endpoint `capabilities`) answers JSON `{ "flightHttp": { "doGet": "<url>" } | null }`. When `flightHttp` is offered the
client POSTs `{ ticket }` to `doGet` and reads an Arrow stream; otherwise it reads Arrow over HTTP (`Accept: application/vnd.apache.arrow.stream`), then
JSON. With no address at all it uses Arrow or JSON over HTTP only.

## Restricted values and notices (every library)

A value the reader may not see travels as `{"$masked": true}` with an optional `"reason": "<word>"`; a table answer may name a restricted
column and its reason in `meta`: `{"masked": ["pnl"], "maskReasons": {"pnl": "<word>"}}`. The server never sends the value. The reason words
are a vocabulary between the server and the host page (the page registers their wording with `registerMaskReasons`); an unregistered word is
drawn as the plain mask. A panel's or an answer's whole-scope facts are `notices: [{"id": "<stable id>", "text": "<words>", "tone":
"info|good|warn|bad"}]`, derived from the scope, never from rows; a client that does not know the field ignores it.

## Explain

A component that offers Explain takes an option `explain` (a function from what was clicked to a promise of the answer). The answer is drishti-visual's
`ExplainResult`: optional `title`, `value`, `scope`, `steps` (label and value), `parts` (label, value and text: a bar each), `partsTitle`, `scenarios`,
`trend`, `limit`, `links` (label and href) and `note`. The drawing is `renderExplain(element, { result })`.

## Pivots

A grid with `clientAggregation: false` computes no figure: its `serverPivot(request, signal, rows)` option receives `{ view }` (rows, columns, values, filters)
and answers in display order with every subtotal and total already computed. A non-additive measure (a ratio, a distinct count, a
percentile) is therefore right at every level and marked in the grid.

The request a server-side row model sends, one shape for rows, groups and pivots:

```json
{ "view": { "rows": ["desk", "book"], "columns": ["region", "currency"], "values": [{"measure": "mtm", "agg": "sum"}],
            "filters": {"trader": {"not": ["L. Duval"]}}, "valueFilters": [{"measure": "var", "op": ">", "value": 400000, "level": "leaf"}],
            "totals": {"rows": "after", "columns": "after", "grand": true} },
  "groupKeys": ["Rates"], "window": {"start": 0, "end": 200}, "sort": [{"by": "var", "column": {"region": "EMEA"}, "dir": "desc"}],
  "expandedColumns": ["Americas", "EMEA"] }
```

The answer holds the rows in display order, the pivot result column keys, the cells with values, texts and tones, the totals, the approximation marks and
the row count.

## The ViewModel (the views libraries)

A screen a server sends to `paint(el, viewModel)` is a **ViewModel**, contract 1.x. Its one home is drishti-rachana's
`spec/1/viewmodel.schema.json`; drishti-views-spec carries a byte-for-byte copy (`elements/drishti-views-spec/spec/drishti_viewmodel.schema.json`)
whose hash is pinned beside it, and `python3 tools/views/gen.py --sync <drishti-rachana checkout>` takes a new one. A view's `contract`
is `major.minor`: the painter draws major 1, ignores what a newer minor adds (an unknown field, an unknown word, an unknown kind is drawn
as a titled panel that says so) and refuses another major in words. A live view's frames are `{seq, generation, patches}` with the ops
`strip`, `panel`, `provenance`, `deleted` and `restored`; frames are applied in `seq` order and an older one is dropped. The
conformance vectors (`elements/drishti-views-spec/spec/drishti_vectors.json`) say what a validator answers for valid and invalid views and
frames. Contract 1.3 (the painter's) adds a mask's reason and the host's reason words: `ViewModel.maskReasons` (`{word: words}`) is registered
for every chip the view draws, and a `Cell.masked` (`{"$masked": true, "reason"?}`) is drawn as drishti-values' mask chip ("Restricted: <words>",
the plain mask for a reason the view does not list); `PanelView.notices` (tones `muted`, `ok`, `warn`, `bad`) are the panel's status line, and
`asOf` with `historical` the past view. A 1.2 view has none of these and is drawn as before.

**A view's live stream.** A painter with the option `live` subscribes the view's topic (`live.topic`, default `views.<ref.id>`) through
drishti-events. Each message's `kind` says what it carries: `view` (a whole ViewModel, painted again), `view.frame` (a frame) or
`view.piece` (one patch). Over the events protocol (below) the stream is ordered, resumed and replayed by it; a gap it cannot fill, or a
new epoch, makes the painter read the view again (`live.resync()`, else the address it was painted from). A server that speaks no
protocol sends Server-Sent Events named `view` (data: a ViewModel) and `frame` (data: a frame), with `id:` for its own resume; the
painter reads them through raw mode (`live: { url, raw: true }`), and every reconnect of such a stream should begin with a `view`.
`sse(write, { topic, raw })` (drishti-views-spec's builders, Node or the browser) writes either form.

**Datasets (contract 1.1).** A view may carry `datasets: {name: Dataset}`; the panels `grid`, `tree` and `chart` read one by name, two
panels may read the same one, and the frame op `rows` (`{op: 'rows', dataset, reset?, remove?, update?, add?}`, applied in that order, by
key; a compound key's fields joined by U+001F) reaches every panel that reads it. A dataset's values are **raw** and printed by the
painter with the field's `fmt` (drishti-values' named formats); a value the reader may not see is `{"$masked": true, "reason": "<word>"}` (the reason optional) and is drawn as drishti-values'
mask chip, with the words the host registered for the reason. Exactly one source, and the painter reads an address only when it is the page's origin, the view's own origin or one the host
allowed (`options.data.allow`: origins, or `'any-https'`):

| Form | The rows | What the server answers |
|---|---|---|
| `values` with `fields` | lists in the order of the fields (what drishti-rachana writes) | |
| `rows` | objects | |
| `name` | the page hands them: `paint(el, vm, { data: { <name>: rows, Arrow bytes or a data source } })` | |
| `arrow` | `{url}` (an Arrow IPC stream or file, read as it arrives) or `{base64}` | Arrow |
| `pages` | `{url, size, mode, total}`: `GET <url>?offset=&limit=` (and `sort=field:asc,...`, `filter=<the filter model as JSON>`), a window at a time as the reader scrolls | `{rows, total}` (or `{items, total}`) |
| `server` | `{url}`: the grid's request POSTed as it is: `{startRow, endRow, sortModel, filterModel, quickFilter, rowGroupCols, groupKeys, valueCols}` | `{rows, rowCount}`; groups and pivots answered by the server |

At most 50,000 inline rows (`limits.rows`); above that, send Arrow, pages or a server source. A grid of pages or a server source holds only
the rows in view; a tree or a chart reads such a source a page at a time up to 100,000 rows. A map panel's `points` (contract 1.1:
`{label, lat, lon, value?, text?, tone?, link?}`) are drawn as the map helper's bubbles; a bubble with a link opens it.

## The map helper (the views option `geo`, `drishti-maps`)

A view's map panels draw with a **map helper**: `drishti-maps` by default (`load('drishti-maps')`, then
`geoHelper({ base })`), or a host's own, given as `paint(el, view, { geo: () => Promise.resolve(helper) })`. A host's helper is an object
with these members (`GeoHelper`, in [drishti-maps](api/drishti-maps.md)):

| Member | Answers |
|---|---|
| `world()` | a promise of the world: `by.iso3`, `by.iso2` (country records `{iso3, iso2, name}`), `list`, `points` |
| `region(iso3)` | a promise of one country's regions: `iso3`, `by.code` (region records `{code, name}` by ISO 3166-2 code); rejects when it has none |
| `find(world, code)` | the country an ISO alpha-3, alpha-2 or English name means (`{iso3, iso2, name}`), or null |
| `option(cfg)` | the ECharts option of a map: `cfg` has `level` ('world' or 'region'), `geo`, `t` (the theme's colours), `items` (`{code, value, text}`), `highlight`, `clickable`, `linked`, `legend`, `unit`, `numText`, `width`, `height` |
| `codeOf(params)` | the place code of an ECharts click on that map (a country's ISO alpha-3, a region's ISO 3166-2 code), or null |

The shapes are files a server serves as they are (no API): `world-countries.json`, `world-points.json` and `regions/<ISO3>.json` under the
maps folder (`vendor/echarts/maps/` in the release tree).

## The events contract (the events libraries, protocol version 1)

A neutral, written contract any server in any language can implement; drishti-events-link is one client of it and names no particular server.
The address is the one given to `connect(url)`, or the endpoint `events`. The mock server (`drishti_events-mock.js`) is the reference, and
the conformance vectors are its test: `node tools/events/conformance.mjs --url <address>` runs `tests/events/protocol-v1.json` against a
server with raw WebSocket clients (never the library's own), skipping a vector whose capability the server's `welcome.can` lacks.

### Rules

- Frames are JSON objects with a type `t`. A transport message may hold one frame or an array of frames (a batch).
- **Versioning.** The client says `v` in `hello`; the server answers the version it will speak in `welcome` or refuses with `bye` (`version`).
  Within a version, unknown fields and unknown frame types are ignored (and counted), so both sides can add. A change that breaks is a new
  version; the WebSocket sub-protocol is `events.v1` (the name is an option for a host that needs its own).
- Times are milliseconds since 1970 UTC. Ids are strings of at most 64 characters. A frame is at most 1 MB unless `welcome` says otherwise.
- Errors are `{ code, detail }`: a code string and words. The protocol's own codes are below; a server may send any other code of its own.

### Frames

**Client to server**

| `t` | Fields | Meaning |
|---|---|---|
| `hello` | `v`, `client`, `session?`, `token?` | first frame; `session` is the previous session when reconnecting |
| `sub` | `id`, `topic`, `after?`, `retained?`, `conflate?` | subscribe to a pattern; `after`: `{ "<stream>": { "epoch", "seq" } }` where the client was; `conflate`: `{ "key": true, "everyMs": 50 }`, a request the server may honour |
| `unsub` | `id` | |
| `pub` | `id`, `topic`, `data`, `key?`, `kind?`, `meta?`, `time`, `ack?` | publish; `id` is the message id and the idempotency key |
| `req` | `id`, `topic`, `data`, `ttl` | a request; the answer is `res` with `re` = `id` |
| `cancel` | `id` | the requester no longer waits |
| `replay` | `stream`, `epoch`, `from`, `to` | send these again |
| `auth` | `token` | a fresh token for the open connection |
| `ping` | `ts` | |
| `bye` | | closing on purpose |

**Server to client**

| `t` | Fields | Meaning |
|---|---|---|
| `welcome` | `v`, `session`, `time`, `heartbeatMs`, `can`, `limits`, `tokenExpiresAt?`, `resumed` | `can`: any of `replay`, `retained`, `conflate`, `request`, `publish`, `batch`, `hlc`, `fidelity`; `limits`: `frameBytes`, `subs`, `publishPerSecond` |
| `subd` | `id`, `streams`, `recovered` | accepted; `streams`: `{ "<stream>": { "epoch", "seq", "token?", "at?" } }` now (`token`: an opaque resume token for that position; `at`: the position in the server's own clock, an hlc); `recovered`: whether everything after `after` will follow |
| `msg` | `id`, `topic`, `data`, `time`, `source`, `stream?`, `seq?`, `key?`, `kind?`, `re?`, `meta?`, `retained?`, `replayed?`, `hlc?` | a message (`hlc`: the server's hybrid logical clock when it published, a string of at most 64 characters or a number; its wall-clock part is the time in ms, optionally followed by `-`, `:` or `.` and a counter, or an ISO 8601 date-time) (its fields are `Message` in [api/drishti-events-core.md](api/drishti-events-core.md)) |
| `ok` | `id` | a `pub` was accepted (or had been already) |
| `res` | `re`, `data` or `error` | the answer to a `req` |
| `err` | `id?`, `code`, `detail`, `retry?` | a `sub`, `pub`, `req` or `replay` failed; with no `id`, the connection's problem |
| `gap` | `stream`, `from`, `to`, `recoverable` | the server did not send these (a slow client, a trimmed log) |
| `fidelity` | `id`, `mode`, `since?` | the detail this subscription now gets: `full` (every change) or `coalesced` (the latest value per key; a slow client); `since`: when it began (ms) |
| `auth` | `expiresAt` or `need: true` | the token was accepted, or a fresh one is wanted |
| `pong` | `ts`, `time` | the client's `ts` back and the server's time |
| `bye` | `code`, `detail`, `reconnect?` | the server is closing; `reconnect`: `{ "afterMs": 2000 }` or `false` |

**The protocol's codes**: `auth.required`, `auth.expired`, `forbidden`, `topic.invalid`, `topic.unknown`, `limit.subs`, `limit.rate`,
`limit.size`, `timeout`, `no.responder`, `replay.unavailable`, `version`, `slow`, `restart`, `internal`.

### Over a WebSocket

Text frames; sub-protocol `events.v1`. The client sends `hello` first; a server closes a socket that has not within its own limit. Close
codes: 1000 and 1001 normal; 4400 a bad frame; 4401 not authenticated; 4403 forbidden; 4408 no `hello` in time; 4429 too fast; 4500 the
server's fault. The client does not try again after 4400 and 4403, asks `auth` after 4401, and backs off after the rest. Binary frames are
reserved.

```
C: {"t":"hello","v":1,"client":"drishti-events/3.0.0","token":"…"}
S: {"t":"welcome","v":1,"session":"s-81f","time":1794000000000,"heartbeatMs":15000,"can":["replay","retained","request","publish","batch"],"limits":{"frameBytes":1048576,"subs":200},"resumed":false}
C: {"t":"sub","id":1,"topic":"prices.fx.*","retained":true}
S: {"t":"subd","id":1,"streams":{"prices.fx":{"epoch":"a1","seq":48213}},"recovered":true}
S: [{"t":"msg","id":"m1","topic":"prices.fx.USDCAD","stream":"prices.fx","seq":48214,"key":"USDCAD","kind":"tick","time":1794000000120,"source":"pricing-1","data":{"bid":1.3612,"ask":1.3614}}]
C: {"t":"req","id":"r7","topic":"quotes.get","data":{"symbol":"CAD"},"ttl":2000}
S: {"t":"res","re":"r7","data":{"bid":1.3612}}
```

### Over Server-Sent Events

Two addresses under the configured one:

- **The stream.** `POST <events>/stream` with `Accept: text/event-stream`, the token in `Authorization`, and a JSON body
  `{ "hello": {...}, "subs": [ {...}, ... ] }` (the `fetch` transport); or `GET <events>/stream?topic=<pattern>&topic=...` with the site's
  cookie (`EventSource`, which can send neither a body nor a header). Each SSE event's name is a frame's `t` and its data is the frame (or an
  array, for `batch`). `id:` is a cursor, opaque to the client. A comment line (`: hb`) every `heartbeatMs` is the heartbeat. The answer
  carries `Cache-Control: no-store` and should not be buffered by a proxy.
- **Sending.** `POST <events>/send` with the header `Events-Session: <session>` and a JSON array of client frames (`sub`, `unsub`, `pub`,
  `req`, `cancel`, `replay`, `auth`); the answer is `202` and the results arrive on the stream. A server that offers only the stream is
  read-only: subscriptions are fixed at connect and changing them reconnects with resume.
- **Resume.** The client sends the last cursor as `Last-Event-ID` (the `fetch` transport sets it; an `EventSource` sends it on its own
  reconnects, and the library adds `lastEventId=` to a fresh one) and, with `fetch`, the per-stream positions in each `sub`'s `after`.

```
event: welcome
data: {"t":"welcome","v":1,"session":"s-81f","heartbeatMs":15000,...}

id: c-9f3a
event: msg
data: {"t":"msg","id":"m1","topic":"prices.fx.USDCAD","stream":"prices.fx","seq":48214,"data":{"bid":1.3612}}

: hb
```

### What a server owes its streams

- `seq` rises by one per message within a stream and an epoch; a stream is a topic by default, or a family of topics the server chooses
  (`subd` and each `msg` name it).
- A new `epoch` whenever the numbering starts again (a restart without the log).
- `epoch: null` in a `sub`'s `after` or in a `replay`: the client has heard no epoch for that stream (a stream born after the subscription is
  first named by a `msg`, which carries none). The server takes it as its current epoch only when the stream began in that epoch; otherwise it
  answers `recovered: false` and the client resyncs.
- A retained value (`retained: true`) is outside the numbering: a snapshot from before the stream's position, delivered once by id.
- `recovered: true` only when every message after `after` will be sent; otherwise `false`, and the client resyncs.
- A server that cannot `replay` or retain says so in `can`; the client then resyncs on a gap instead of asking.
- A server that drops for a slow client sends `gap`.
- A server that conflates for a slow client (offers `fidelity` in `can`) says so with `fidelity` (`coalesced`), and `full` when it stops. A new `subd` starts at `full`.
- A server that offers `hlc` stamps each `msg` and may give `at` per stream in `subd`; the client reads them as "Gap healed at ..." and "Caught up at ..." and measures delivery latency from the hlc. A `token` in a `subd` stream is sent back in `after` (`{ "epoch", "seq", "token" }`) while the client has heard nothing newer on that stream.

### What a server owes a publisher

`ok` when a `pub` is accepted; the same `ok`, and no second publication, when it sees an `id` again within its window (at least two minutes,
or the session). `err` with `retry: false` when trying again cannot help.

### Raw mode: a server that does not speak the protocol

`connect(url, { protocol: 'raw' })` reads a server's own JSON over Server-Sent Events (or a WebSocket): every value is a message on the topic
`feed` (or `topicOf(value)`), its id the SSE `id:` (or `idOf`), its sequence `value.seq` (or `seqOf`), its kind the SSE event's name (or
`kindOf`). A raw connection only listens: publishing and requests need the protocol. To resume, the server reads the last id from
`Last-Event-ID` or, on a fresh `EventSource`, from `lastEventId=` in the address; with `share: true` a tab that takes over the shared
connection resumes from the id the tabs last heard.

## The Data Protocol client (drishti-data-rdp)

`rdpSource` speaks Rachana Data Protocol v1 (the specification is drishti-rachana's `spec/1/PROTOCOL.md`; this client adds no word to it). What it
sends: `POST {base}/tables/{name}/query` with `filter` (a syntax tree: `col`, `lit`, `list`, `op`), `sort` (`[{col, dir}]`), `limit`, `offset` or `cursor`,
`group` (`by`, `values`) and `asOf`; the table's `can` decides what it may use, and a table that lacks a capability is told so in words, never sent
the part. What it reads: the base document's `maskReasons`, the schema's `columns` (`masked`, `maskReason`), `key`, `can` and `version`, an answer's
`rows` or `columns` and `values`, `total`, `next`, `notices` and `historical`, and the change stream's `msg` and `gap` frames (`data` with `add`,
`update` and `remove`; a key in `remove` is a list; `reset`, `top` and `total`; a gap's `expired`). An Arrow page is read into the same answer: the
`<name>$masked` and `<name>$reason` columns give a cell its mask and reason, and the schema metadata `rachana.at`, `rachana.historical` and
`rachana.notices` its `version.at`, `historical` and notices. A written filter never holds text a host could interpret: a text comparison is a `lower`
of the column against a lower-cased literal, a date a `lit` of type `date`, a decimal a `lit` of type `decimal` (exact text), a null key `is-null`.
The plain change stream is `GET {base}/changes?table=&after=<epoch>:<seq>`; a filtered, conflated or windowed one `POST {base}/changes`. A capability
the table does not declare is never used: a text `asOf` needs `asof`, a version `asOf` `snapshot`, a filtered or windowed stream `changes.filter`
or `changes.window`, a write `write`. Over the bridge the host's `welcome` stands for the base document and a `ping` is answered. Only the base on the
page's origin, or on an origin the host lists in `allow`, is called; any other is `rdp.forbidden` before a request is made.

**Graphs, sampling and distinct values (3.5).** `rdpSource.sample({top, by, keep?, around?, filter?})` and `rdpSource.distinct(column, {limit?, search?, counts?, filter?})`
send the query fields `sample`, `around` and `distinct` of PROTOCOL 6.5 and 6.6, only when the table's `can` has the word (else `rdp.query.unsupported`
with the `operation`, and nothing is asked). The answer's `hidden` (the host's count of matching edges it did not send) and `more` are read from the
JSON page and from the Arrow metadata `rachana.hidden` and `rachana.more`. `rdpGraph({base, name})` reads `<name>.edges` by `sample`, then
`<name>.nodes` by `id in [...]` in chunks of 500, and gives drishti-graph-core's `{nodes, edges, hidden}`; its `expand({id, hops?, dir?, top?, by?})` is the
Graph's `expand` option. A plain read (no filter, sort, group, columns or params) is `GET {base}/tables/{name}/rows`; `rdpSource({events: hub})`
follows a table on the topic `rdp.<table>` of a drishti-events-link hub (duck-typed: `subscribe(topic, fn, options)` and `on(topic, fn)`; a resync of the hub
for the topic is a gap, a reduced fidelity a notice).

## Shapes the libraries share, as built

The typed shapes are on each library's page in the [reference](API.md).

* **The `Sequence` API** (`drishti-tree-sequence`, `load('drishti-tree-sequence')`): `SequenceOptions`, `SequenceEvent`,
  `SequenceParticipant` in `drishti-tree-sequence/src/drishti_sequence.js`; methods `select`, `step`, `setAxis`, `foldGroup`, `zoom`, `pan`, `reset`,
  `applyTransaction`, `destroy`, `on`; events `SEQUENCE_EVENTS`; element `<drishti-sequence>` mirroring `<drishti-spans>`.
* **ViewModel contract 1.4 kind records** (the views libraries): the `panel.data` of `spans`, `sequence`, `thread` and `board` (typedefs `SpansKindData`,
  `SequenceKindData`, `ThreadData`, `BoardData` in `drishti_board.js` and `drishti_threads.js`). Every value is a field name of the dataset unless
  said; a row click fires the panel's row event as `grid` does. Also 1.4: `PanelView.load: "visible"`, `PanelView.select: "multi"`, `ActionView.bulk`.
* **Data Protocol v1 additions** (`can: sample, around, distinct`; `drishti-data-rdp`'s `rdpSource` is the only client):
  * `sample`: `{top: 1..pageRows, by: <numeric column>, keep?: <filter tree>}` on a graph's edges table; the answer carries `hidden`;
    `cursor`, `offset`, `group`, `sort`, `limit` with it are `rdp.query.invalid`.
  * `around`: `{node, hops?: 1..3, dir?: "both"|"out"|"in"}`; an unknown or hidden node answers empty rows, 200. May combine with `sample`.
  * `distinct`: `{col, limit?: 1..1000, search?, counts?}`; the answer has `col` (and `count`) ascending, null last, and `more: true` when cut;
    every other query field but `filter`, `asOf`, `params` is `rdp.query.invalid`.
  * A graph is two tables `<name>.nodes` and `<name>.edges` (`source`, `target`); a reader never sends a word the table does not declare.

* **The sequence diagram:** `Sequence` takes `{participants, events, axis, kinds, statuses, critical, groups, formatTime, unit, density, live, height, label}`; a kind marks
  an activation with `opens` / `closes` and a head with `glyph`; `select` carries `{id, event, link}` (`event` is the record the host gave); `on(name, fn)` listens;
  the DOM events are `drishti:sequence-<kebab>`. The library defines `<drishti-sequence>` itself when it loads in a page. `ApprovalPanel` (`drishti-inputs-approval`): `decide({decision, hash, reason, amended})` is given the hash as shown; Edit needs `request.schema` and `check`.

* **The graph and notices:** the key that expands around the focused node is **Shift+E** (`E` alone is Explain, as before); with no `expand` option it explains.
  There is no `announce()` call for notices and changes: the notice slot of drishti-values is itself a live region (`role="status"`, `aria-live="polite"`),
  which says a notice once per id and wording. `rdpSource({events})` takes a hub with `subscribe(topic, fn, options)` (and `on(topic, fn)`). `rdpGraph`'s
  `load` and `expand` answer `{nodes, edges, hidden, dropped}`: `dropped` counts edges left out for want of a node the reader may not see (there is no `have`).
  `setNotices(list)` is a method of `Graph`, `Chart` and the tree; the grid card gets `grid.setNotices` from `drishti_grid-shell.js` of `drishti-grid-view` (the shell wraps the grid).
* **Contract 1.4 in the views libraries:** `CONTRACT` is `"1.4"`, pinned to drishti-rachana's `spec/1/viewmodel.schema.json` at commit b78c3b90 (the copy,
  its SHA-256 pin and the compact form `drishti_views-schema.js` come from `tools/views/gen.py --sync`). `PanelView.select: "multi"` (table, grid and live panels:
  checkboxes or the grid's selection, a bulk bar), `ActionView.bulk: true` (the action's request carries the selected row keys as `keys`; the bar's button is disabled with none selected, and a bulk
  action fired by code with none selected runs with empty `keys`, as the reference runtime's `fire` does), `PanelView.load: "visible"`, `Dataset.rdp {table, query?, base?}` (read through the page's `options.rdp`) and the four kinds are validated by the
  pinned schema and painted; the painter's fire vectors (`tests/support/fire_cases.json`) include the five `fire/flow-kinds` cases.

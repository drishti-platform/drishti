<!-- Copyright (c) 2026 Ashutosh Sinha. Specification licence: ../../LICENSE-SPEC.md. -->
# The Rachana Data Protocol, version 1

**Status: approved.** This text and its schemas are the normative Data Protocol v1; it changes only as section 14 allows.

The decisions behind it are in [Rachana Data Protocol v1: decisions](#rachana-data-protocol-v1-decisions) at the end of this text. The words MUST, MUST NOT, SHOULD and MAY are used as in RFC 2119. Section 8.2 follows the events wire protocol v1.

The machine-readable forms are JSON Schemas (draft 2020-12) in this folder: [schema.json](data-protocol/schema.json) (table schema, base
document, catalogue), [page.json](data-protocol/page.json) (a page of rows), [filter.json](data-protocol/filter.json) (filter tree and query document),
[patch.json](data-protocol/patch.json) (keyed patch and stream frames), [error.json](data-protocol/error.json), [bridge.json](data-protocol/bridge.json). Where text and
schema disagree, that is a defect in one of them. Executable examples: `conformance/1/protocol/` (section 15).

## 1. Scope

The protocol is how a Rachana runtime gets **tables** from a **host** and hears about **changes** to them. It is not a query
language, not an authentication scheme and not a transport for ViewModels. Three transports carry the same messages: HTTP
(sections 4 to 7), a stream for changes (section 8) and an in-process bridge (section 12). A host MUST offer at least
`GET {base}/tables/{name}` and `GET {base}/tables/{name}/rows` (section 4); everything else is declared in `can` and optional.

## 2. Tables and schema

A **table** has a name, a schema, an optional key and capabilities. The **name** is letters, digits, `_` and `-`, with `.` as a
separator, at most 128 characters. The schema document ([schema.json](data-protocol/schema.json)):

| Field | Required | Meaning |
|---|---|---|
| `name` | yes | the table name |
| `columns` | yes | list of columns, at most 2,000 |
| `title` | | words for people |
| `key` | | column names, in key order; unique per row; required for live tables (section 8) |
| `rows` | | the row count, when cheap |
| `can` | | capabilities (below) |
| `version` | | `{ epoch, seq, at? }`: the position in this reader's change stream the schema was read at (section 9.1); `at` names the point of the host's history an answer read (section 6.4) |
| `limits` | | this table's limits (section 13) |
| `append` | | `{ window }`: an append-only table (section 8.6) |
| `graph` | | `{ role, pair, source?, target?, weight? }`: this table is one half of a graph (section 6.5) |

A **column**: `name` and `type` (required); `nullable` (default true), `label`, `fmt` (a Rachana format name), `unit`, `scale`
(decimal), `grain` (date: `day`, `month`, `quarter`, `year`), `items` (list: the element type), `hint`, `masked` (the whole
column is masked for this reader), `maskReason` (with `masked`: the reason word of every cell of the column, section 3.2), `ref` (`{ kind, id? }`: the values of this
column name records of the kind `kind`, section 4.1; with `id`, the sibling column that holds the id when this column is the label). A `list`
column MUST give `items`.

`can` values: `page` (cursor paging), `offset`, `sort`, `filter`, `group` (aggregation push-down), `count` (an exact `total` is
cheap), `snapshot` (consistent paging: `asOf` with a version), `asof` (reading as of a time or a host position, section 6.4), `arrow`,
`arrow.lz4`, `changes`, `changes.filter`, `replay`, `sample`, `around` and `distinct` (sections 6.5 and 6.6), `frame` (section 6.7), and for a live table
(section 16) `changes.window`, `changes.status`, `write` and `narrow`. A reader MUST NOT
use a capability the table does not declare; a table with none is read whole.

## 3. Types and the JSON encoding of values

### 3.1 Types

| Type | JSON form | Arrow type | Rule |
|---|---|---|---|
| `string` | string | Utf8, LargeUtf8 or Dictionary(Utf8) | |
| `integer` | number within ±2^53, otherwise a string of digits | Int8..Int64, UInt8..UInt64 | a reader MUST accept both forms; a writer MUST use a string outside ±2^53 |
| `decimal` | string (`"1250.50"`) or number | Decimal128/256 | exact; `scale` says the digits after the point; a writer SHOULD send a string; a reader of a number accepts double precision |
| `number` | number | Float32/64 | `NaN` and infinities MUST be sent as `null` |
| `boolean` | `true`, `false` | Bool | |
| `date` | `"2026-11-17"` | Date32 | ISO 8601 calendar date |
| `timestamp` | `"2026-11-17T09:30:00.000Z"` | Timestamp(ms or µs, zone) | MUST carry `Z` or an offset |
| `time` | `"09:30:00"` | Time32/64 | |
| `list` | array of the `items` type | List | |
| `object` | object | Struct, or Utf8 holding JSON with field metadata `rachana.type=object` | read with dotted paths |

A null is `null` in JSON and an invalid slot in Arrow, for every type. A cell whose column is not nullable MUST NOT be null.

**The text of a decimal.** A decimal sent as a string is plain digits with an optional `-` and fraction, no exponent, and its
zeros after the point are kept: a column that declares `scale` sends every cell with exactly that many digits after the point
(`"0.10"` for `scale: 2`), and a reader shows the cell as sent (SPEC 4.16 rule 8). An aggregate over a decimal column (6.3)
is exact and sent as text by the same rule: `min` and `max` are the cell chosen, as the table holds it; `sum` has as many
digits after the point as the longest of the values it adds, which is the column's `scale` when the cells carry it (`"1.10"`
and `"2.20"` sum to `"3.30"`, never `"3.3"`; over the three rows with `"0.05"` the total is `"3.35"`). `avg` is exact too: that
sum divided by the count of values as SPEC 4.16 rule 3 divides (decimal128: rounded half to even to 34 significant digits), and,
being a computed value, sent without trailing zeros after the point (`"1"`, `"2"` and `"2"` average to
`"1.666666666666666666666666666666667"`; `"1.00"` and `"3.00"` to `"2"`). Every runtime gives the same digits, and an expression's `avg` over the same values gives them too from level 1.1 (SPEC 4.16 rule 7). The values
an aggregate reads are those of its own group, and for `totals` every row after `filter`.

### 3.2 Masked values

A value the reader may not see is, in JSON, `{ "$masked": true }` (in any column of any type), or `{ "$masked": true, "reason":
"<word>" }` when the host says why. In Arrow it is a null slot plus a `<name>$masked` boolean column (true where masked; field
metadata `rachana.masked` = `<name>`) and, when the host gives reasons, a `<name>$reason` column (Dictionary(Utf8); the reason where
the cell is masked with one, null elsewhere; field metadata `rachana.reason` = `<name>`). Masked is distinct from null. A column with
`masked: true` in the schema is masked in every row, and its `maskReason`, when given, is the reason of every cell. A host MUST
apply masks before values leave it (section 11).

**Reason words.** A reason is one word the host chooses (letters, digits, `-` and `_`, at most 64 characters) and lists in
`maskReasons` of the base document (section 4) with words for people: `{ "<word>": "<words>" }`. The protocol names no reason word.
A host MUST NOT send a reason it does not list. A reason says why this reader may not see the value, decided from the reader's
rights; it never says or depends on what the value is. A reader shows a reason it does not know, and a mask without one, as the
plain mask. A reason is never part of a key, an order, a filter, a group or a total (section 11).

## 4. HTTP resources

All under a base address `{base}` the host chooses. A host SHOULD answer with `Cache-Control: no-store` unless it says otherwise.

| Method and path | Returns |
|---|---|
| `GET {base}` | the base document: `{ "protocol": "rdp", "v": 1, "tables": "{base}/tables", "changes": "{base}/changes", "links"?: "{base}/links", "limits": {…}, "maskReasons"?: {…} }` (`schema.json#/$defs/base`; `maskReasons`: section 3.2; `links`: section 4.1) |
| `GET {base}/tables` | `{ "tables": [ { name, title?, key?, rows?, can? } … ] }`, only the tables **this caller** may read (`schema.json#/$defs/catalogue`) |
| `GET {base}/tables/{name}` | the schema document (section 2) |
| `GET {base}/tables/{name}/rows` | rows (section 5); query parameters below |
| `POST {base}/tables/{name}/query` | rows for a query document (section 6) |
| `GET` or `POST {base}/changes` | the minimal change stream (section 8.2) |
| `GET {base}/links` | optional: the link map of this caller (section 4.1; `links.json`) |

Query parameters of `rows`: `limit`, `cursor`, `offset`, `sort` (`-revenue,region`: a `-` prefix is descending), `columns`
(comma separated), `shape` (`columns`, the default, or `objects`), `schema` (`true`: include the schema document), `asOf` (a time
or a position as text, section 6.4). A host that
does not declare `sort` and receives `sort` MUST answer `rdp.query.unsupported` (naming `sort`); it MUST NOT ignore it.
The same holds for `offset`, `filter` and `group`, as a parameter of `rows` or in a query document (section 6): a host that does
not declare the capability answers `422 rdp.query.unsupported` with `operation` naming it (`offset`, `filter`, `group`) and reads
nothing. A request it only half understood is never answered with other rows than those asked for.

### 4.1 The link map (optional)

A host that can say where a record of some kind opens publishes **one** document, `GET {base}/links`, and names it in the base document
(`"links": "{base}/links"`). It is the only place an address of a record is written: a Sutra, a ViewModel and a stored board hold a kind and an
id, never an address, and a reader (a page, an application, a tool) builds an address from this document and from nothing else
([links.json](data-protocol/links.json)):

```json
{ "links": 1, "version": "9c1e5d02a47b8f13", "base": "https://drishti.example",
  "signIn": { "how": "page" },
  "kinds": { "trade":        { "address": "{base}/v/trade/{id}", "title": "Trade" },
             "counterparty": { "address": "{base}/v/counterparty/{id}" } } }
```

| Field | Meaning |
|---|---|
| `links` | the format version, `1` |
| `version` | a hash of the content; it is also the `ETag` of the answer (quoted) |
| `base` | the origin and path prefix every address of the map begins with, with no trailing `/` |
| `signIn` | optional: how an unsigned reader gets in. `{ "how": "page" }`: the reader only navigates and the host sends an unsigned person to its own sign-in page and back. A reader never puts a token in an address |
| `kinds` | each kind this reader may open: `address` (a template) and optional `title` (words for people) |

**Template.** It begins with `{base}`. Only three names, each in braces: `{base}` (the map's `base`), `{id}` and `{kind}`; no expressions, and no other `{...}`. A reader
replaces `{id}` and `{kind}` with the value percent-encoded as one path segment (so `A/1?x#y` is `A%2F1%3Fx%23y`), and accepts the filled address
only when it is `http` or `https` and begins with `base` followed by `/`, `?` or `#` or ends there. Any other address is not an address: the
value stays text. A kind that is not in the map has no address, and a reader never guesses one.

**Per reader.** The map is the answer for the caller: a kind this caller may not open is absent (not listed as forbidden), and a column's
`ref` (section 2) is left off for the same caller, so the two agree. Whether this caller may open one *record* is decided by the host when the
address is opened. The answer carries `ETag: "<version>"` and `Cache-Control: private, max-age=300`; a request with a matching
`If-None-Match` is answered `304` with no body. A host that publishes no map answers `404 rdp.table.unknown` for the path and has no `links`
in its base document. The map belongs to its host: maps of two hosts are never merged by kind name.

Additive (section 14): a reader that does not know `links` ignores it, and ignores a `ref` it does not know.

## 5. Rows

### 5.1 JSON

The answer ([page.json](data-protocol/page.json)) has `table` and exactly one row form:

- **columnar-by-row** (the default): `columns` (names, in answer order) and `values` (one array per row, in `columns` order);
- **objects**: `rows`, an array of objects (for hand-written hosts), selected with `shape=objects`.

A reader MUST accept both. Other fields: `version` (the change-stream position this answer is a snapshot of, section 8.3),
`total` (when `count` is cheap, otherwise absent), `next` (an opaque cursor; absent on the last page), `totals` (section 6.3),
`schema` (when asked), `notices` (section 11), `historical` (`true` when the answer reads an earlier point, section 6.4). With no `columns` parameter the answer carries every column of the schema, in schema order.

### 5.2 Arrow IPC

`Accept: application/vnd.apache.arrow.stream` returns an Arrow IPC **stream**: the schema message, then record batches of at most
65,536 rows. Protocol facts travel as schema metadata ([page.json](data-protocol/page.json) `arrowSchemaMetadata`): `rachana.table`,
`rachana.key` (JSON text of the key list), `rachana.epoch`, `rachana.seq`, `rachana.at`, `rachana.historical` (`true`),
`rachana.total`, `rachana.next`, `rachana.notices` (JSON text of the list), `rachana.hidden` (the count of section 6.5, as a decimal integer), `rachana.more` (`true`, section 6.6). Per-field metadata:
`rachana.type` (when the Arrow type is not enough), `rachana.fmt`, `rachana.label`, `rachana.unit`. Compression is none or
LZ4 frame (`can` has `arrow.lz4`); a reader MUST NOT require zstd. Paging uses the same `cursor`; `rachana.next` carries the next
one. Decimals and 64-bit integers MUST be read without loss. A host that does not declare `arrow` and is asked for it answers `406`
with `rdp.query.unsupported`.

### 5.3 NDJSON

`Accept: application/x-ndjson` streams one header object (`page.json#/$defs/ndjsonHeader`), then one array of cells per line, in
`columns` order, so the first rows can paint before the last arrive. A host MAY offer it; there is no `can` value for it: a host
that does not offer it answers `406`.

### 5.4 Choosing a form (guidance, not protocol)

Up to about 5,000 rows: JSON, whole table. Up to about 2,000,000: Arrow, in the runtime's worker. More: `query` with push-down; the
runtime never holds the table. A runtime MUST say so ("this needs a server table: 3,200,000 rows") rather than truncate silently.

## 6. Query

`POST {base}/tables/{name}/query` takes a **query document** ([filter.json](data-protocol/filter.json) `$defs/query`), all fields optional:
`columns`, `filter`, `sort`, `limit`, `cursor`, `offset`, `group`, `asOf` (section 6.4), `sample` and `around` (section 6.5), `distinct` (section 6.6), `frame` (section 6.7), `params`. The answer has the form of section 5 (by
`Accept`). A host MUST answer `rdp.query.invalid` for a document that does not validate and `rdp.column.unknown` for a column the
table lacks (also inside `filter`, `sort` and `group`). A field the document does not list is `rdp.query.invalid`: a host does not
ignore a form it cannot answer. (The GET parameters `shape` and `schema` shape the answer and are not part of the document.)

### 6.1 Sorting

`sort` is a list of `{ col, dir, nulls }`: `dir` is `asc` (default) or `desc`; `nulls` is `first` or `last` (default `last`,
independent of `dir`). The host MUST append the table's key (or, with no key, its own stable row identity) as the final
tie-breaker so that pages are stable. Text sorts by Unicode code point order of the UTF-8 form unless the host declares
otherwise in its documentation; numbers and decimals by value; dates and timestamps chronologically.

### 6.2 Paging

By **cursor**: `next` of one page is `cursor` of the next. A cursor is opaque, bound to the query that produced it and MAY expire; a
cursor of another query or an expired one is `rdp.cursor.invalid` (410), and the reader starts again from the first page. A host
with `offset` in `can` also accepts `offset` (not together with `cursor`); without it, `offset` is `rdp.query.unsupported`
(`operation: offset`, section 4). A page carries the `version` it was read at. A host with
`snapshot` pages one consistent snapshot; without it rows may move between pages and a live table is reconciled by the stream.
`limit` above the host's `pageRows` is lowered, not refused.

### 6.3 Grouping

`group` (only when `can` has `group`): `by` (columns), `values` (`{ name, agg, col?, p? }`), `totals`. `agg`: `sum`, `count`,
`min`, `max`, `avg`, `distinct`, `median`, `percentile` (needs `p`, 0 to 1 exclusive). `count` without `col` counts rows; every
other `agg` needs `col`. Over no value (no row, or every cell of `col` null) `sum` is `0` (`"0"` for a decimal column) and `count`
and `distinct` are `0`; every other `agg` is `null`. The answer's columns are the `by` columns then each value's `name`. With `totals: true` the answer has
`totals`: `{ name: value }` over all rows after `filter`. A runtime never sums what it was not sent in full.

`by` names the levels: any number of columns (a group at depth is one `by` list, outermost first; the answer has one row per tuple of
their values, and a runtime that shows a tree reads one level at a time with the first n columns of `by`). The host passes `group` and
`distinct` (6.6) whole to the table that declares them in `can`, at any `by` length. With `group`, `sort` names columns of the grouped
answer (the `by` columns and each value's `name`); one the answer lacks is `rdp.column.unknown`.

### 6.4 Reading as of a time or a position

`asOf` names the point of the table's history to read:

| `asOf` | Needs in `can` | Reads |
|---|---|---|
| a version `{ epoch, seq }` the reader was sent | `snapshot` | the same snapshot again (consistent paging) |
| a date (`yyyy-mm-dd`) or a timestamp with `Z` or an offset (3.1) | `asof` | the rows as they were at the end of that date in the host's calendar, or at that instant |
| any other text: a **position** | `asof` | the point the host named by that text, which it handed out as `version.at`; opaque to the reader |

`rows` takes the text forms as the `asOf` parameter. Every answer of a table with `asof` carries `version.at`, the host's own text
for the point it read, which the reader may send back as a position. An answer read with a time or a position also carries
`historical: true`; its `epoch` and `seq` are those of that point. Every rule of sections 5 to 7 and 11 holds for a historical answer: paging (a cursor keeps its `asOf`), sorting,
filtering, grouping, masks and notices. **Rights are today's:** the rows as they were, seen with the reader's rights as they are now;
a historical read never shows what the reader may not see today.

A host without `asof` that receives a text `asOf` answers `422 rdp.query.unsupported` with `operation: asof` and reads nothing; it
MUST NOT answer the current rows. A time or a position the host does not keep (before its history, after now, or a position it never
handed out) is `410 rdp.asof.unavailable`. Changes are always of now: a subscription that carries `asOf` (in `meta`, the bridge `sub`
or the body of `POST {base}/changes`) is refused with `422 rdp.asof.live`. A reader that shows a historical answer subscribes to
nothing and offers no write or action on it.

### 6.5 Sampling a graph

A **graph** is two ordinary tables: `<name>.nodes` (key `[id]`) and `<name>.edges` (key `[id]`, with the columns `source` and `target`
holding node ids). Each table's schema document MAY carry `graph`: `{ role: "nodes" | "edges", pair: "<the other table>", source?:
"source", target?: "target", weight?: "<column>" }`, where `source` and `target` name the edge columns when they are not the defaults
and `weight` a numeric column a reader may sample by. A reader that does not know `graph` ignores it; nodes are read like any table
(a list of ids is the `in` filter on `id`), so no operation is added for them.

`sample` (only when `can` has `sample`; edges tables) is `{ top, by, keep? }`: `top` is an integer from 1 to the table's `pageRows`, `by`
a numeric column, `keep` a filter tree (section 7). The answer's rows are every edge matching `keep`, then the `top` heaviest of the
rest by `by` descending, ties in key order; all of it after `filter` and after the caller's rights, and never more than `pageRows` rows
(the kept edges come first, and are cut to `pageRows` by the same order when they alone exceed it). The answer carries **`hidden`**: the
count of edges that match `filter` and were not sent; `total` is as always the count that match `filter`. `hidden` and `total` count the
caller's visible rows only (section 9.1): two readers whose scopes hold the same rows are sent the same `hidden`. With `sample`, `cursor`,
`offset`, `group`, `sort` and `limit` are `rdp.query.invalid`; the rows are in the order above.

`around` (only when `can` has `around`; edges tables) is `{ node, hops?, dir? }`: the edges within `hops` (1 to 3, default 1) of the node
`node`, following `dir` (`both`, the default, `out` from source to target, or `in`), after `filter`. It MAY be combined with `sample`,
which then samples inside that set, and the answer then carries `hidden`; without `sample` it is read like any query (paging, `sort`,
`limit` apply). A node that does not exist and a node the caller may not see are answered alike: **empty rows, `200`**, never an error.

### 6.6 Distinct values

`distinct` (only when `can` has `distinct`; any table) is `{ col, limit?, search?, counts? }`: `limit` 1 to 1,000 (default 100), `search` a
text, `counts` a boolean. The answer's columns are `col` and, with `counts`, `count` (the rows holding the value); its rows are the
distinct values of `col` after `filter`, ascending by the order of section 6.1 with null last, and `more: true` when values beyond `limit`
exist. `search` keeps the values whose text form contains it, ignoring case. With `distinct` every other query field except `filter`,
`asOf` and `params` is `rdp.query.invalid`. A masked column is refused as filtering on it is (`rdp.forbidden`, section 11): its values
are never listed. `total` is not sent.

### 6.7 Table steps

`frame` (only when `can` has `frame`; any table the host can read whole) is `{ plan, sources }`: `plan` is a plan of the frame contract of Drishti Math (plan format v1, a JSON
object) and `sources` maps each name its `scan` nodes read to a table of this host. The host reads each source as the caller (its masks and row rules applied, never a column
or row the caller may not read), runs the plan and answers with the rows of the result in the form of section 5. With `frame` only `limit` and `params` may be given besides
(the steps hold the filter, the sort and the group): another field is `rdp.query.invalid`. A plan of more than `frameSteps` nodes, a source table the host lacks
(`rdp.table.unknown`), a plan that reads a column the caller may not read (`rdp.forbidden`), a column or type the plan does not fit, or a source of more than `wholeTableRows` rows or
`wholeTableBytes` bytes (`rdp.limit.rows`) is refused; a run beyond `queryMs` is `rdp.limit.time`. A construct the host's engine lacks is `rdp.query.unsupported`. The answer is one page: at most `limit` rows (default and cap `pageRows`), with `total` the whole answer's rows; it has no `next`. Language level 1.8's
`steps` (SPEC 2.16.6) are written in this form by the Rachana plan; a host MAY serve it to any other client.

## 7. The filter syntax tree

A row condition is compiled by the runtime; controls are replaced by their values; the result travels as a **syntax tree in JSON**
([filter.json](data-protocol/filter.json)). A host MUST NOT accept expression text and MUST NOT interpret any string as an expression.

| Node | Form |
|---|---|
| column | `{ "col": "region" }`; a dotted path reaches into an `object` column (`"legs.rate"`) |
| literal | `{ "lit": value, "type"?: "date" \| "timestamp" \| "decimal" }`; `type` says how a string literal is read and is allowed only on a string: `date` is `yyyy-mm-dd`, `timestamp` carries `Z` or an offset (3.1), `decimal` is digits with an optional `-` and fraction, no exponent |
| list | `{ "list": [ node, … ] }` |
| operation | `{ "op": name, "args": [ node, … ] }` |

Operations and arity (the schema enforces it; `in` and `not-in` take a column or expression then a `list`):

| Arity | Operations |
|---|---|
| 2 exactly | `==` `!=` `<` `<=` `>` `>=` `-` `/` `%` `contains` `starts_with` `ends_with` `has` `any_of` `all_of` `in` `not-in` |
| 2 or more | `&&` `\|\|` `+` `*` |
| 1 exactly | `!` `neg` `is-null` `lower` `upper` `len` `abs` `floor` `ceiling` `year` `quarter` `month` `day` |
| 1 or 2 | `round` (value, digits) |
| 1 or more | `coalesce` |

**What the runtime writes.** Every part of a condition that reads no column of the row is evaluated once by the runtime and
travels as one literal, never as an operation: a literal, a control's value, and any operator or function over only those
(`lower(ctl.q)` with `q` `Late` is `{ "lit": "late" }`; `date('2026-01-01')` is `{ "lit": "2026-01-01" }`). A list value
is a `list`; on the right of `in` a value that is not a list is a list of that one value, and an empty one an empty list. An exact
decimal that a JSON number cannot hold as a whole number within ±2^53 travels as `{ "lit": "<digits>", "type": "decimal" }`.
`x == null` is written `{ "op": "is-null", "args": [x] }`. A chain of `&&`, `||`, `+` or `*` is written as one operation with
all its arguments in order. A condition with any part outside the subset below is not sent in part: the whole condition stays
with the runtime (the plan's `local`, FORMAT 5.10).

This is the **fixed push-down subset of v1**; a new operation is an addition of a minor of the protocol (section 14), never text.
Each operation is the Rachana-EL operator or Core function of the same name, at the arity above; three names differ from
EL's spelling: `neg` is unary `-`, `not-in` is `not in`, and `is-null(x)` is `x == null`. An operation with more than two
arguments is the left fold of its binary form, as Rachana-EL reads a chain: `{ "op": "+", "args": [a, b, c] }` is
`(a + b) + c` (this matters for `+`, which joins text when a side is not a number).
Semantics are those of Rachana-EL ([SPEC](SPEC.md) section 4 and the entries of `functions.yaml`), with a missing or null
value as `empty`: null in, null out for operators and scalar functions, with SPEC's exceptions (`'x' + empty` → `'x'`
(4.5); `contains`, `starts_with`, `ends_with`, `has`, `any_of`, `all_of` answer `false` or `true`, never empty, and
`coalesce` skips empty (5.1)); `empty == empty` is true and `empty != 'X'` is true
(4.6); an ordering comparison against `empty` is false (4.7); `&&`, `||` and `!` follow SPEC 4.8 over truthy values; a row
whose condition is not truthy is excluded; equality is numeric when either side is a number, else exact text; `contains`,
`starts_with` and `ends_with` are as `functions.yaml` defines them (case rules included); `has(list, x)`, `any_of` and
`all_of` work over list columns. A literal of `type: date` against a `timestamp` column compares the timestamp's date in UTC.
A host that cannot honour these semantics for an operation MUST answer `rdp.query.unsupported` with
`operation` naming it; it MUST NOT approximate. The runtime then reports it at the panel, or, when the table is small enough, reads
rows and filters locally. An operation outside the subset over a table that is server-only is `RCH-2074` at author time.

Filtering, sorting or grouping on a masked column is `rdp.forbidden` (section 11).

## 8. Live changes

### 8.1 Patches

A live table is a **stream of keyed row patches**. The stream has an `epoch` (a new one whenever numbering starts again) and a
`seq` that rises by exactly one per message within an epoch. A patch ([patch.json](data-protocol/patch.json)):

```json
{ "table": "sales",
  "remove": [ ["West", "2026-01-01"] ],
  "update": [ { "region": "North", "month": "2026-02-01", "revenue": "140.00" } ],
  "add":    [ { "region": "East",  "month": "2026-02-01", "revenue": "75.00" } ] }
```

A key in `remove` is **always a list of the key values in key order**, even for a one-column key. Keys compare as text after the
value's JSON form (a decimal `"1.50"` is a different key from `"1.5"`; hosts SHOULD send one canonical text). Within one patch the
reader applies, in order: `reset` (an array replaces every row), `remove`, `update` (the fields given are merged into the row with
that key; an unknown key is added with those fields), `add` (an existing key is updated: its given fields are merged). A row
removed and added in one patch is present afterwards. A table without a key cannot be live: `rdp.table.no-key` at subscribe,
`RCH-2072` at compile time. A patch is at most 10,000 rows and 1 MB (section 13).

### 8.2 Transport: the events wire protocol

Changes travel as messages of the events wire protocol v1: `hello`/`welcome`, `sub`/`subd`, `msg`, `gap`, `err`, heartbeats, resume
with `after`, over a WebSocket (sub-protocol `events.v1`) or Server-Sent Events, **exactly as that protocol specifies**. This
protocol fixes only these conventions ([patch.json](data-protocol/patch.json) `$defs`):

| Convention | Value |
|---|---|
| topic of a table | `rdp.<table>`; each dot-separated part of the table name is one topic segment (a part with characters outside the topic grammar is encoded as one segment by the events protocol's `segment` rule) |
| stream | the topic, numbered for the subscription's reader (section 9.1): every reader has its own numbering of the table's stream, also in the minimal SSE form |
| message `kind` | `rows` |
| message `key` | absent (a patch is not conflated by the transport; section 8.4) |
| message `data` | the patch of section 8.1 |
| filtered subscription | `sub` carries `meta: { "filter": <filter tree> }`; the host sends only matching rows and sends `remove` for a row that stops matching, and `update` carrying every field of a row that starts matching (`can` has `changes.filter`; without it `sub` with a filter is refused with `rdp.query.unsupported`) |
| token | the host callback's token goes in `hello` or `auth`, never in an address |

**Minimal SSE form** for a host with nothing else: `GET {base}/changes?table=sales&after=a1:4112` (epoch, colon, seq) answers
`text/event-stream`: one `event: msg` frame per patch whose `data` is the `msg` frame of `patch.json#/$defs/msgFrame` **with
`epoch` present**, a `: hb` comment heartbeat, read-only; `id:` is `<epoch>:<seq>`. Resume is `Last-Event-ID`. A host that cannot
replay answers a `gap` frame with `recoverable: false` and the reader resyncs. A filtered or conflated stream in the minimal form is
`POST {base}/changes` with the body `{ "table", "after": "<epoch>:<seq>", "filter"?: <filter tree>, "conflate"?: { "everyMs": n } }`
(the same stream answered; `GET` MAY also take `everyMs`). A host that cannot replay a filtered stream answers a position other than
the table's current one with the `gap` frame.

### 8.3 Snapshot, resume and gaps

1. The reader reads the rows; the answer's `version` is `{epoch, seq}`, in that reader's numbering (section 9.1).
2. It subscribes to `rdp.<table>` with `after: { "<stream>": { epoch, seq } }`.
3. `subd.recovered: true`: every message after `after` follows; the reader applies each in order. Applied to the rows the reader
   held at `after`, they give the same table as the uninterrupted stream: a host that restates a replayed message for the reader
   (a scope, masks) sends `remove` for a row the reader held at `after` and no longer sees, and nothing for a row outside the
   reader's scope at both ends.
4. A message whose `seq` is not above the last applied is dropped. A message whose `seq` is more than one above is a gap.
5. **Resync** (read the rows again, resume from the new `version`) is required on: `recovered: false`; a `gap` with
   `recoverable: false`; a different `epoch`; a `seq` gap not repaired. Until then the reader keeps the old rows, marked stale.
6. A host without `replay` in `can` MUST say `recovered: false` on every re-subscribe.

### 8.4 Conflation and rate

A runtime applies patches at most once per animation frame (or its platform's equivalent); patches arriving faster are merged by key
in order: a later `remove` cancels an earlier `add` or `update` of that key; a later `add` after a `remove` stands; later fields
win. "Cancels" means the earlier `add` or `update` is left out of the merged patch; **the `remove` itself stays in it**, also when
the key was added inside the merged window: the sender cannot know that the reader never held the key (an `add` of a key the
reader holds is an update, 8.1), and a `remove` of a key the reader does not hold changes nothing. A host MAY do the same for a slow reader and MUST send `gap` if it drops instead. A reader MAY ask in `sub` for
`conflate: { "everyMs": n }`. A message that merges the messages `first` to `seq` carries both (`first` absent: one message); the
reader takes `first` as its start for the rules of 8.3, so a merged message is no gap.

### 8.5 Order and consistency

Messages of one stream are applied in `seq` order and never out of order across epochs. A subscription's own `filter` or `window`
does not change its numbering: a message that carries nothing for them is sent as a patch without rows (section 16). A snapshot and a patch stream are
consistent when the host's snapshot `version` is exact: a host MUST NOT report a `version` newer than the rows it sends.

### 8.6 Appending tables

A table with `append: { window }` carries only `add` patches, needs no key, and readers keep the newest `window` rows.

### 8.7 Feed status

A live table that is fed by something that can stop (a source that is not reachable, a stream that has gone quiet, a feed switched off) can
say so. A table whose `can` has `changes.status` MAY send, on its stream, a message of kind `status` ([patch.json](data-protocol/patch.json)
`$defs/statusFrame`):

```json
{ "t": "msg", "id": "m9", "topic": "rdp.quotes", "stream": "s1", "seq": 41, "kind": "status",
  "data": { "state": "stale", "since": "2026-12-06T09:31:07Z", "reason": "no message for 30 s" } }
```

| `state` | Means | `reason` |
|---|---|---|
| `live` | messages are arriving | absent |
| `waiting` | the source is not reachable, or has sent nothing yet; the rows are kept and are marked stale | the words why |
| `stale` | no message and no heartbeat for longer than the entry's `stale-after` (SPEC 2.13.1), or the host's own limit | the words why |
| `off` | the feed is not configured or is switched off; the table holds what it has | the words why |

Rules. (1) A `status` message takes the next `seq` of the stream, like a patch (8.1), has no `key` (a transport does not conflate it) and
carries no rows; a reader that has applied it need not read the table again. (2) It does not change the rows, the `epoch` or the `version`.
(3) A reader keeps the **latest** status: of several that a conflated stream merges, the last stands. (4) `since` is when the state began;
`reason` never names a source, a tool, an address or a cursor. (5) A reader that does not know the kind ignores it (section 14), and a host
without `changes.status` in `can` never sends one. (6) The view's `Dataset.feed` (ViewModel contract 1.6) is the same object as first
painted: the host sets it from the table's state when it builds the view, and the stream's messages keep it current. (7) A status is
the reader's own: it is sent per subscription, as the rest of the stream is (9.1).

## 9. Authentication and authorisation

The protocol defines **no** sign-in, token format or role model. **Auth is the host's.** HTTP calls use the host page's own `fetch`
(or the HTTP client the host hands the runtime): cookies and `Authorization` headers are the host's; the runtime adds none and
stores none. A stream's token comes from a host callback (section 8.2). Authorisation is per call: `GET {base}/tables` lists only
what the caller may read; rows are filtered and fields masked **for that caller**, also in subscriptions. A runtime calls only the
configured `{base}` and addresses on the host's allow-list (default: the same origin); a Sutra cannot introduce an origin. Knowing a
table's name grants nothing. A host that must not leak a table's existence answers `rdp.table.unknown` instead of `rdp.forbidden`.

### 9.1 Noninterference

What a reader is sent depends only on the rows they may see (their scope, with masks applied) and on what they asked. A row outside
their scope, its changes and its existence change nothing they are sent:

1. **Counts and pages.** `total`, a table's `rows` (catalogue and schema), `totals`, group values and counts, page boundaries, the
   order of rows and `next` cursors are computed over the reader's rows only. A cursor never encodes a row outside the scope.
2. **Numbering.** A table's change stream is numbered per reader: `seq` counts only the messages that carry something for this
   reader, so a change of a row outside their scope is no message for them, no gap and no empty patch. The `version` of every answer
   and the positions of `after` are in that numbering; the `epoch` is the table's. Readers with the same scope and masks may share
   one numbering.
3. **Refusals.** A key, change or table outside the scope is answered as one that does not exist (`rdp.table.unknown`), with the same
   words.
4. **Notices and masks.** Notices are derived from the reader's rights and the request, never from rows (section 11); a masked value
   never picks, orders, filters, groups or counts a row.

So two readers whose scopes hold the same rows with the same masks are sent the same answers and the same messages, field by field,
whatever else the table holds; only texts the host makes per request (a cursor's text, a subscription id, a message's `time`) may
differ. How long an answer takes is outside the protocol.

## 10. Errors

### 10.1 Shape and codes

An HTTP error has the status below and the body `{ "error": { code, message, … } }` ([error.json](data-protocol/error.json)); a stream error is
the events protocol's `err` frame with the same `code` and the words in `detail`. `retry` says whether trying again can help;
`retryAfterMs` when to. Messages MUST NOT contain row values.

| Code | HTTP | Meaning | Panel state |
|---|---|---|---|
| `rdp.auth.required` | 401 | no or expired credentials | `denied` |
| `rdp.forbidden` | 403 | not permitted (the table, or a masked column used in `filter`, `sort` or `group`) | `denied` |
| `rdp.table.unknown` | 404 | no such table; `expired: true` when the host took the table away (section 16) | `error` |
| `rdp.column.unknown` | 422 | a column the table lacks; `column`, `expected` (nearest first) | `error` |
| `rdp.query.invalid` | 422 | the query document or a parameter is malformed | `error` |
| `rdp.query.unsupported` | 422 (`406` for a format) | an operation, parameter or format the table cannot do; `operation` names it (`offset`, `filter`, `group`, `asof`, `sample`, `around`, `distinct`) | local fallback or `error` |
| `rdp.cursor.invalid` | 410 | cursor expired or of another query | re-read from the start |
| `rdp.limit.rows` | 413 | a row or size limit | `error` |
| `rdp.limit.time` | 504 | the time limit | `error`, retry |
| `rdp.limit.rate` | 429 | too many requests | retry after `retryAfterMs` |
| `rdp.table.no-key` | 422 | changes asked of a table without a key | not live |
| `rdp.unavailable` | 503 | the source is down; `retry: true` | `stale` if rows are held, else `error` |
| `rdp.internal` | 500 | the host's fault | `error` |
| `rdp.query.narrow` | 422 | a list of a table with `narrow` that fixes none of its columns; `anyOf` names them (section 16) | the search form |
| `rdp.write.unsupported` | 405 | a write to a table without `can: write` (section 16) | read-only |
| `rdp.write.forbidden` | 403 | a write refused: the site switch is off, no right, a column not editable; the reason in words | read-only |
| `rdp.write.conflict` | 409 | a write on an old version, `current: { version, by, at }`; or a change id used again for other content, `reused: true` (section 16) | re-read the row; a reused id: a new id |
| `rdp.write.invalid` | 422 | a write breaking a field rule; `fields: [{ column, rule, message }]` | show the rules |
| `rdp.asof.unavailable` | 410 | an `asOf` time or position the host does not keep (section 6.4) | `error`; read now or choose another point |
| `rdp.asof.live` | 422 | a subscription that carries `asOf` (section 6.4) | not live |

**The `fields` of `rdp.write.invalid`**: each `{ column, rule, message }`. For a value that breaks the declaration's rules `column`
names the column and `rule` is `required` (no value where one is required), `value` (a value its field refuses: its type, `min`,
`max`, `options`, a pattern; also a decision's `state` that is neither `released` nor `rejected`) or `rule` (a rule of the form over
several fields, `column` then `null` or the field it names). For a write that is not well formed `column` is `null` and `rule` is
the part of the write at fault: `shape`, `id`, `op`, `key`, `set`, `basedOn` (missing, or not the form the table's versions have),
`from` or `reason` (not text, required by the declaration and not given, or a rejection without one). A write that is not well
formed lists every such fault and nothing else; a well formed one lists every rule it breaks, in the declaration's order of fields.

A failed table fails only the panels that read it. A host's own codes in the `rdp.` family MUST be treated by a reader as
`rdp.internal` unless it knows them.

### 10.2 RCH codes

Wire codes are the `rdp.` codes. The runtime reports a failure as a Sutra problem with an `RCH-` code only where SPEC 6.2 has one
for the same fact, and may put it in the error's `rch` field: `rdp.table.unknown` is `RCH-2070`, `rdp.column.unknown`
`RCH-2071`, `rdp.table.no-key` `RCH-2072`, `rdp.query.unsupported` over a server-only table `RCH-2074`; the masked-column
refusal is `RCH-9161`. The other codes are panel states, not problems of the Sutra, and have no `RCH-` code.

## 11. Masking

A host MUST remove or tag a value the caller may not see **before it leaves the host**: in rows, `totals`, patches, Arrow and the
bridge alike. It MUST NOT compute `filter`, `sort`, `group` or `totals` over a masked column (`rdp.forbidden`), since that would
reveal order or content. A reader shows a masked value as a mask and never infers it. A masked cell in a patch has the same tag,
with its reason when the host gives one (3.2).

**Notices.** A rows or query answer MAY carry `notices`: `[{ id, text, tone? }]`, facts about the reader's scope that the answer is
subject to (for example that it counts only the rows the reader may see). A notice is derived from the reader's rights and the
request, never from the rows: the same reader with the same request is sent the same notices whatever the table holds. `id` is a
stable word the host chooses (letters, digits, `-` and `_`); `text` is words for people and never holds a row value; `tone` is
`muted` (the default), `ok`, `warn` or `bad`. A reader shows each notice once with what it read and infers nothing from it. The
protocol names no notice.

## 12. The in-process bridge

For a view in a desktop host (Electron, JCEF, JavaFX WebView, WebView2, CefSharp) the same messages travel over the web view's
message channel. Every message is a JSON object `{ "rdp": 1, "t": …}` ([bridge.json](data-protocol/bridge.json)):

| Direction | `t` | Fields | Meaning |
|---|---|---|---|
| view → host | `hello` | `client`, `v` | first message; answered by `welcome` |
| host → view | `welcome` | `v`, `can?`, `limits?`, `maskReasons?` | `maskReasons` as in the base document (3.2) |
| view → host | `tables`, `schema`, `rows`, `query` | `id`, `table` (not for `tables`), `body?`, `accept?` | a request. `body` is the query-parameter object for `rows` and the query document for `query` |
| host → view | `res` | `re`, `body` or `error` | exactly one answer per request, `body` as the HTTP answer of sections 4 to 6, `error` the error object of section 10 |
| host → view | `res.arrow` | `re`, `buffer` | Arrow IPC bytes (base64 in JSON; a platform with transferable buffers uses them in the same field) |
| view → host | `sub`, `unsub` | `id`, `table`, `after?`, `filter?`, `conflate?` | subscribe to changes, with the position held (absent: from now), an optional filter tree and conflation (8.4); answered by `res` whose `body` is `{ recovered, version }` (`recovered: false`: read the rows again and subscribe from their version); `unsub` (the `id` of the `sub`) by `res` with an empty `body` |
| host → view | `msg` | `sub`, `table`, `epoch`, `seq`, `first?`, `data` | a patch (section 8.1) of the subscription `sub`; the rules of 8.3 apply |
| view → host | `win` | `id`, `sub`, `keys`, `top?` | changes the window of the subscription `sub` (section 16); answered by `res` with an empty `body` |
| view → host | `write` | `id`, `table`, `body` (a change, section 16) | a write (`can: write`); answered by `res` whose `body` is `{ change, state, message, version? }` |
| host → view | `table` | `name`, `schema`, rows (either form), `version?` | **push**: a whole table without being asked |
| view → host | `action` | `view`, `panel?`, `name`, `payload?` | what the reader did; `name` is `select`, `open`, `control`, `key`, `submit`, `ready` or `error` |
| host → view | `control` | `view`, `set: [{ id, value }]` | the host sets control values |
| either | `ping`, `pong` | `ts` | liveness; `pong` returns the `ts` |

Request ids are strings unique per view; the host answers every request exactly once. A message larger than `limits.messageBytes`
(default 8 MB as JSON) MUST use Arrow buffers or paging. The bridge has **no authentication**: both ends are one application; the
view MUST accept bridge messages only from its host channel, never from page content or another frame. A runtime embedded
without a web view uses a plain `TableProvider` interface whose methods have the names of the requests above.

## 13. Limits

Defaults; a host MAY lower or raise them and reports them in `limits` of the base document, the schema or `welcome`.

| Limit (`limits` field) | Default |
|---|---|
| rows per JSON page (`pageRows`) | 10,000 |
| rows per Arrow batch (`arrowBatchRows`) | 65,536 |
| whole-table read without paging (`wholeTableRows`, `wholeTableBytes`) | 2,000,000 rows or 256 MB, whichever first |
| steps in one plan (`frameSteps`) | 32 |
| query document (`queryBytes`) · filter depth (`filterDepth`) · `in` list (`inList`) | 64 KB · 32 · 10,000 values |
| columns per table (`columns`) | 2,000 |
| text cell (`cellBytes`) | 1 MB |
| query time (`queryMs`) | 10,000 ms |
| patch (`patchRows`, `patchBytes`) | 10,000 rows, 1 MB |
| subscriptions per connection (`subscriptions`) | 200 |
| bridge message (`messageBytes`) | 8 MB |
| table name | 128 characters |

A limit hit is `rdp.limit.rows` (size) or `rdp.limit.time`; a query document beyond depth or size is `rdp.query.invalid`.

## 14. Versioning

The major is in the base document (`"v": 1`), the bridge `hello` and, by convention, the path. Within v1 a field, a `can` value, an
operation of section 7 or a message type MAY be added; **both sides MUST ignore fields, `can` values and message types they do not
know**. A change that breaks is v2. A schema change during a stream is a new `epoch`. Writes only under `can: write` (section 16;
other forms submit through the host's own endpoints and signal `submit`). Not in v1: joins (a host exposes a joined table under a name), expression text, binary WebSocket
frames for patches.

## 15. Conformance

`conformance/1/protocol/` holds `protocol` cases (FORMAT 5.12): a fixture table, requests, expected status and body (subset
comparison). The folder `examples/` has two or three cases per message of this protocol. A host under test serves each case's
`fixture` through a **test adapter**; its table has the version `{ epoch: "t1", seq: 0 }` at the start of each case, and cases
that need the live parts use three conventions of the adapter (the cases' paths, relative to `{base}`):

| Path | Meaning in a case |
|---|---|
| `POST /_test/patch` with a patch (section 8.1) | the adapter applies it to the fixture table and publishes it; answers `204` |
| `GET /changes?table=…&after=…` | the minimal SSE form; the **body of the step is the JSON array of the `msg` frames** (the parsed `data:` of each SSE event, in order), read until the stream is idle |
| `POST /_test/bridge` with a view → host bridge message | the body of the answer is the host → view message it produces (one channel per fixture: its subscriptions last until the next fixture) |
| `GET /_test/bridge/out` | the host → view messages the channel pushed since the last read (`msg` of its subscriptions), as a JSON array |

A host with live tables (section 16) adds: `POST /_test/live` (a live-table fixture, FORMAT 5.12: a declaration and its source's
rows; the table's epoch is the host's own), `POST /_test/as` `{ reader, view? }` (later requests are made as that reader; one bridge
channel per reader), `POST /_test/stream` (change the source, push the stream's upserts, deletes, gap or state), `POST /_test/upkeep`
`{ waitMs?, advanceMs? }` (move the host's clock, run retention and idle close), `POST /_test/audit` (the audit events since the
last read) and, for writes, `POST /_test/outbox` `{ flush?, release?, reject?, by?, reason? }` (send the queued changes, or decide a
held one as the host; answers `{ sent, entries }`); a fixture's `edit` names the sink and a reader's view its `editable` columns,
`approve` (the approve right) and `mayDecide` (the host's refusal of a decision).

What the live adapter fixes, so that a case's answers are the same on every host:

- **The clock.** The adapter's clock starts at `2026-11-21T12:00:00Z` with each fixture and moves only by `advanceMs`; every time the
  host writes (`changed-at` of a written row, `at` of a change and of an audit event, retention, idle close) is read from it.
- **The source.** A live fixture's `tier` is how its source can be read: `whole` (the default: read into memory), `columns` (a
  scan of the key and named columns, then rows fetched by key: the paged table) or `query` (the source sorts, filters and pages
  itself); `sourceColumns` names the columns a `columns` source's scan can give (absent: all). `POST /_test/stream` takes `{ source?:
  { put?, remove?, version? }, upsert?, delete?, gap?, state? }`: `source` changes the source's rows (`put`, `remove`) without
  telling the host, or names its new data version (`version`); then the stream's changes are pushed, in that order.
- **The writer.** With `edit.sink: applied` or `outbox`, the case's writer applies a change to the source once per change id: the row's
  version plus one, `changed-by` the change's maker, `changed-at` the clock, and pushes it on the stream. `hold: true` holds every
  change for a decision. The adapter's host refuses a decision on the caller's own change with the message `four eyes: never your
  own change`, and otherwise with the words of the reader's `mayDecide`.
- **The audit events** (`POST /_test/audit`, oldest first): each `{ at, caller, table, event, reason, change?, key?, columns?, from?,
  to?, current?, decidedBy? }`. `event` is `write-submitted` (with `columns`, and `from` and `to`: the values before and asked for),
  then the answer's `write-applied` or `write-held` (a `queued` answer has no second event); `write-refused` (a `403` or `404`, with `reason` in words) and
  `write-conflicted` (a `409`, with `current`); `write-reused` (a `409` for a change id used again with other content, with
  `columns`); and as a queued or held change moves: `write-released` and `write-rejected` (with
  `decidedBy`, the person who decided; from the outbox path its `by`), `write-sent`, `write-failed`. `caller` is who made the request;
  on the events of a change moving it is the change's maker, and `table` the table written to (the tray for a decision refused).
  The audit log itself is the host's (LIVE_TABLES 5); these names and fields are the ones the cases read. An audit event never
  carries a value the caller may not see.

A plain fixture may also give `links` (the link map, 4.1: `{ base, kinds, signIn? }`, served at `/links` with `links` and `version` added), `maskReasons` (served in the base document, 3.2) and `notices` (attached to every rows and query
answer of its table, as the host's rights would, 11); a live fixture's reader view may give `maskReasons` (the reason word of each
column masked for that reader) and `notices`.

A case that needs an addition of version 1 names it in `needs`: `asof` (6.4), `mask-reason` (3.2), `notices` (11),
`reader-numbering` (9.1), `graph-sample` (6.5: `sample` and `around`), `distinct` (6.6), `frame` (6.7) or `links` (4.1). The checker reports such a case `pending` for a host whose entry in
`tools/conformance/protocol_pending.yaml` lists that addition, and runs it for every other host; a pending case is never a pass, and
a release has every list empty.

The adapter's paths exist only under test and are not part of the protocol.

## 16. Live tables (additions under `can`)

A **live table** ([LIVE_TABLES](../../docs/DESIGN.md#live-tables-design)) is a table the host keeps current from a durable snapshot and
a live stream, merged by key and record version: a change at a version not above the key's newest is dropped, also after the
row left (a deletion at version v, or a version that stops holding the table's condition, keeps any later change at v or older
out, in the stream and in a replay; a deletion older than the row held is dropped; `rowVersion` must therefore rise per key across a
deletion, and a deletion whose version the stream does not know is passed as none and keeps the version of the row it removed). A host
keeps these versions for the newest `tombs` keys that left per table (default 100,000, `LiveTables.Options.tombs`) and counts the
ones it let go (`tombsEvicted`): an older version of a key let go can show it again. Everything here is an addition to v1 under new `can` values (section 14);
a reader that does not know them reads the table as any other.

**Schema fields** (section 2; [schema.json](data-protocol/schema.json)): `rowVersion`, `changedBy`, `changedAt` (column names); `live: { state:
up | paused, reason? }` (a paused stream serves its snapshot and is never an error); `capped` (a table read whole stopped at its
row cap); `narrow: { anyOf }`; a column's `heavy` (never in a list page or a patch: read by fetching one row by key); `view: {
sort, groupBy, subtotals, widths }` (the table's own presentation); and, for a reader who may edit, `write: { columns: { <name>:
<field rules> }, reason }`.

**Capabilities.** A live table is served from the host's merged rows, so every live table's schema lists the same `can`, in this
order: `page`, `sort`, `filter`, `count`, `group`, `offset`, `changes`, `changes.filter`, `changes.window`, `replay`, `arrow`; then
`narrow` when its declaration narrows it; then, in the schema a host serves, `write` when the table takes writes (below; the tray:
when the host holds changes for a decision). `can` says what the table can do, for every reader; whether **this** reader may write
is the schema's `write` object, present only for them. A table without a stream still lists `changes` and `replay` (its snapshot's
re-reads are its changes). A table paged from its source (below) does not group: its served schema leaves `group` out.

**A table paged from its source.** A host need not hold a large table whole: it may keep an index of its source's keys and sort
values and overlay the live changes on the source's rows (a changed row shadows the source's, a removed key hides it, a new row
takes its place in the order; totals follow). Two rules make its pages the same on every host. (1) The source is read **at its
data version**: rows that appear in the source are served from the source's next version on (a load announces one), never from
the moment they were written; what changes between versions reaches readers only through the stream. A source that names no
version is read again when the host's index of it is older than its time-to-live (LIVE_TABLES 1.1: `index-ttl`, default 60 s). (2) An order by a column the
host's index of the source cannot give treats that column as null for the source's rows: they sort by `nulls` (6.1: last by
default) and then by key, after the live rows that carry a value; it is never an error and never a partial page.

**Windowed subscription** (`can: changes.window`; [patch.json](data-protocol/patch.json) `$defs/window`): a reader that shows a page of the table
subscribes with `meta.window: { keys: [[…]], top?: bool }` (the bridge `sub` carries `window`), the keys its page shows. It is sent
patches for those keys only, plus its new `total` when rows outside its page changed (a patch with no rows and a `total`). With
`top: true` (its page starts at the first row of the table's own order) and an order that is newest first (descending by
`changedAt` or `rowVersion`), a new or changed row is sent to insert on top and listed in the patch's `top`; any other reader gets
the total only. The window is changed by a `win` message (bridge, events) `{ sub, keys, top }`, or `POST {base}/changes/{sub}/window`
(body `{ keys, top? }`, answered `204`) in the minimal SSE form, whose `POST {base}/changes` body carries `window: { keys, top? }` and
whose first frame is `subd` with the `sub` id. Only the stream's own caller may change it; anyone else gets
`rdp.table.unknown`. A reader whose window falls more than the host's capacity behind gets a `gap` (`recoverable: false`) for itself
only and reads its page again. A subscription without a window gets every patch (section 8).

**Patch fields** (8.1): `total` (the reader's count after the patch) and `top` (keys to insert first). A patch with neither rows
nor these is still sent when the numbering needs it.

**Narrowing** (`can: narrow`): `rows` or `query` without a filter that fixes one of `narrow.anyOf` (an `==` or `in` on the column,
and-ed at the top of the filter) answers `422 rdp.query.narrow` naming them and reads nothing. Heavy columns are left out of list
pages and patches; `query` with a filter fixing the whole key returns them.

**Writes** (`can: write`): `POST {base}/tables/{name}/write`, bridge `t: write`, with `{ id, op: update | add | remove, key, basedOn,
set: { col: value }, from?: { col: value }, reason? }`; answered `{ change, state: applied | queued | held | refused, message,
version? }`. **The same `id` again is never taken twice**: it changes nothing and answers that change as it stands now, which is
the first answer until the change has moved, and afterwards the state it reached: `sent` (with the row's new `version`) once the
host's outbox has sent a `queued` change to the source, `rejected` or `failed` (with `message`). A repeat is answered only to the
change's maker; the same `id` from anyone else is `403 rdp.write.forbidden`. A repeat is the same change only with the same
content (`op`, `key`, `basedOn`, `set`, `from`, `reason`; a number by its value): the same `id` with other content changes nothing
and is `409 rdp.write.conflict` with `reused: true`, audited `write-reused` (a client must make a new `id` for a new change). A write is accepted only when the table's declaration edits the
column, the host's switch is on, the host has a write path and the reader may edit that row and column; a row outside the
reader's scope is `404` (`rdp.table.unknown`) as if absent: the answer never says whether the row exists. The reader's own pending
changes (`queued`, `held`, `failed`) are the table `<name>.changes` (key `change`; columns `state`, `key`, `set`, `by`, `at`,
`message`, `op`, `summary`; newest first), live like any table: a new pending change arrives as an `update`, one that is sent,
rejected or released and sent leaves as a `remove`. `summary` is the change in words: the key values joined by `, `, then `: `, then
`remove`, or (after `add ` for an add) each `column = value` of `set` in its order joined by `, `, a value masked for the reader
written `(masked)`: `b: qty = 8, status = DONE`. Errors: `rdp.write.unsupported`,
`rdp.write.forbidden`, `rdp.write.conflict`, `rdp.write.invalid` (section 10.1).

**Four eyes.** When the host holds changes for a decision, `<name>.changes` takes writes (`can: write`) from an approver (the
host's right): their tray also lists the `held` changes of others whose rows are in their scope (values masked for them masked in
`set` and `summary`), and they decide one with `{ id, key: [<change>], basedOn: held, set: { state: released | rejected }, reason? }`
(a rejection gives its reason, else `422` with `fields: [{ column: null, rule: reason }]`), answered `{ change: <the decision's id>,
state: applied, message }`; a released change is `queued` and sent by the outbox, a rejected one is never sent. Without the right,
or when the host refuses (an approver never decides their own change), `403` with the host's reason as `message`, audited; a change
not listed for them `404` (`rdp.table.unknown`, whether or not it exists); a change no longer held `409` with `current: { version:
<its state>, by: <its maker>, at }`. A decision's `id` repeats as a change's does: the same answer to its maker, `403` to anyone
else. For an approver the tray's schema carries `write: { columns: { state: { type: enum, options: [released, rejected] } }, reason:
optional }`. Otherwise the tray is read only (`405`).

**A table taken away.** A host may take a live table out (a search's result it no longer keeps): its open subscriptions end with
one `gap` frame with `recoverable: false` and `expired: true`, and from then on a read, write or subscription of the name is `404
rdp.table.unknown` with `expired: true` (run what made it again), never a row held before, until the name is declared again.

**Readers.** Every page, total, patch and change is the reader's, numbered for them (9.1): rows outside their scope are never counted, shown or sent;
masked values are `{ "$masked": true }` and never pick, order or filter a row. The rights are the host's alone.

## Rachana Data Protocol v1: decisions

The normative text is [spec/1/data-protocol/PROTOCOL.md](PROTOCOL.md) (tables and schema, types, the HTTP
resources, rows in JSON, Arrow and NDJSON, query, the filter tree, live changes, errors, masking, the bridge, limits, versioning,
conformance). This note keeps only the decisions behind it and repeats none of the rules. Related: [LIVE_TABLES](../../docs/DESIGN.md#live-tables-design),
[DECISIONS](../../docs/DECISIONS.md).

### Small on purpose

A host with a list of dictionaries and one HTTP route can implement the minimum in an afternoon; a host with a hundred million rows
implements push-down and never ships them. The protocol is not a query language, not an authentication scheme and not a transport for
ViewModels. Three transports carry the same messages: HTTP, a stream for changes, and an in-process bridge for desktop hosts.

### The filter is a syntax tree, never text

A Sutra's row condition is compiled by the runtime; controls are replaced by their values; the result travels as the expression's
syntax tree in JSON. No server receives expression text to interpret, so there is nothing to inject into and a host reads the tree
with its own tools (a SQL layer, an index).

### Which form carries rows

Whole-table JSON for small tables, Arrow for large ones, `query` with push-down beyond that, so the runtime never holds a table it
cannot. The thresholds are defaults of the client (`rachana.data.inline-rows`, `rachana.data.client-rows`), not of the protocol. A
panel that would need more rows locally than the threshold says "this needs a server table: n rows"; it is never silently truncated.

### Authentication and authorisation are the host's job

The protocol defines no sign-in, token format or role model. The table client uses the host page's own `fetch`, so cookies and
`Authorization` headers are the host's; a stream's token comes from a host callback inside the `hello` / `auth` frames, never in an
address. Authorisation is per call: lists, rows and masks are decided for that caller, a filtered subscription is evaluated for that
caller. Masking is expressed in the data, so a runtime can show it and refuse to filter or group on it, but can never reveal it. A
Sutra cannot introduce an origin: `url:` sources are checked against the host's allow-list (default: same origin). Knowing a table's
name grants nothing.

### The live part follows the events wire protocol

Live changes are keyed patches over the events wire protocol, so one client serves tables and events.

### A change id names one content

A write's `id` is the client's and makes a retry safe: the same `id` is never taken twice. It is answered from the first answer only
when the content is the same: the host's `ChangeSink` keeps a digest of the content (`Change.digest()`: SHA-256 of the canonical
`table`, `op`, `key`, `basedOn`, `set`, `from`, `reason`; not the `id`, maker or time) with its first answer and gives it back through
`ChangeSink.priorDigest(id)`; the engine compares it with the repeat's. Other content under a used `id` is a client fault, never a
retry: `409 rdp.write.conflict` with `reused: true`, audited `write-reused` so the host can look into it, and the sink never sees it.
A sink that keeps no digest (the default `null`) leaves the engine only its own memory of the ids it answered since it started. A
digest, not the change, keeps the SPI small and lets a host keep one column next to its answers.

### A table taken away answers expired

A host that makes tables of its own (a search's result) takes them out with `LiveTables.undeclare(name)`, so nothing of them stays.
A reader learns it the protocol's way: its stream ends with a `gap` that cannot be recovered (`expired: true`), and reading again is
`404 rdp.table.unknown` with `expired: true`, never a row held before. The engine remembers the last ten thousand names taken away to
say "expired" rather than "unknown"; beyond that a name is simply unknown, which is still never a stale result.

### Noninterference is a numbering per reader

A reader behind a row rule must not learn that hidden rows exist or changed. With one numbering per table, a change of a hidden row
left a hole in that reader's `seq`, which reads as a gap (a resync loop, and a signal); an empty patch in its place is the same
signal. So the numbering, like counts, cursors and refusals, is the reader's own. A host may share one numbering among readers of the
same scope; the epoch stays the table's, since an epoch says nothing about rows.

### `asOf` is a time or an opaque position

A host's history may be addressed by time (a date, an instant) or by its own positions (a log offset, a clock value); the protocol
reads either and interprets neither: a position is the host's text, handed out as `version.at` and sent back unchanged. Historical
answers are marked so a painter offers no action on them, and they are always read with today's rights. A subscription is of now, so
it never takes `asOf`.

### A mask says why, never what

A mask's reason and a notice are the host's words, listed by the host (`maskReasons`) and decided from the reader's rights. Neither
may carry or depend on a hidden value or on rows outside the scope, so showing them reveals nothing a mask hides.

### A graph is two tables

A graph needs no new kind of resource: nodes and edges are tables a host already can serve, with the paging, masks, rights and noninterference
of every table. The schema's `graph` only says which two belong together and where the ends are, so a reader can draw them. What a
large graph needs is not more rows but fewer: `sample` and `around` let the host choose the rows worth drawing, by a number it can sort on.

### The host counts what it hides

A sampled picture must say it is one. `hidden` is the host's own count of the edges it did not send, over the reader's rows only, so that
a view shows "n not shown" truthfully and a reader learns nothing about rows outside their scope.

### Deliberately not in v1


Writes (a form submits through the host's own endpoints and signals `submit`); joins across tables (a host exposes a joined table
under a name); server-side expression text; binary WebSocket frames for Arrow patches (JSON patches only; reserved); schema
evolution during a stream (a schema change is a new `epoch`).

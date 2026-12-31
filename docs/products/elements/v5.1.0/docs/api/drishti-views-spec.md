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

# drishti-views-spec

The specification of views: the pinned copy of contract 1.x (drishti-rachana's spec/1/viewmodel.schema.json), its validator (normal and strict, the bounds, the refused keys) and the fluent builders of views and frames. No DOM, no other library: it runs under Node and on a server as in a page

Bundle `elements/drishti-views-spec/drishti_views_spec.js`, global `Drishti.elements.views_spec`, declarations `elements/drishti-views-spec/drishti-views-spec.d.ts`; layer 0, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 61,172 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

## drishti_views-schema.js

### `CONTRACT` : `string`

The contract the schema describes, major.minor.

### `SCHEMA_SHA256` : `string`

SHA-256 of the copy this form was made from (the pin).

## drishti_views-validate.js

### `LIMITS`

The bounds a view is held to whatever its schema says: panels, strip cells, nesting of tabs inside tabs.

### `FORBIDDEN_KEYS`

Keys no object of a view or a frame may carry: they would reach an object's prototype.

### `validate(value, o)`

Validates a ViewModel (or, with as: 'frame', a frame of its live stream) against the specification: {ok, issues}. ok is false when any issue is an error. Fast enough to run on every load of a view; never run per patch.

| Parameter | Type | Meaning |
|---|---|---|
| `value` | `*` | the parsed JSON |
| `[o]` | `ValidateOptions` |  |

Returns `{ok: boolean, issues: ViewIssue[]}`.

```js
validate(vm).issues.forEach((i) => console.warn(formatIssue(i)))
```

### `formatIssue(issue)`

One issue as a line: its path, what is wrong and what to write instead.

| Parameter | Type | Meaning |
|---|---|---|
| `issue` | `ViewIssue` |  |

Returns `string`.

## drishti_views-build.js

### `KIND_DATA`

The record each kind's data is (contract 1).

### `stampOf(vm)`

The stamp of a ViewModel: 1.1 when it has datasets, a grid, tree or chart panel (in tabs too) or a map with points; else 1.0.

| Parameter | Type | Meaning |
|---|---|---|
| `vm` | `Object` |  |

Returns `string`.

### class `ViewError`

A ViewModel or frame the builders refused: the problems, each with its path and what to write.

#### `new ViewError(message, issues)`

| Parameter | Type | Meaning |
|---|---|---|
| `message` | `string` |  |
| `issues` | `Object[]` | the validator's issues |

### `complete(value, def)`

The value with every field contract 1 requires and the producer left out filled in: null where the schema allows it, otherwise the type's empty value (false, 0, '', [], {}); nested records alike; a ViewModel without a contract speaks this painter's (CONTRACT). Nothing is removed or changed.

| Parameter | Type | Meaning |
|---|---|---|
| `value` | `*` |  |
| `def` | `string` | a record of the schema ("ViewModel", "PanelView", "Frame", "Metric", ...) |

Returns `*`.

### class `ViewBuilder`

The ViewModel builder: view(title) answers one.

#### `new ViewBuilder(title)`

| Parameter | Type | Meaning |
|---|---|---|
| `[title]` | `string` | the title line's words (title.id); a pill is title(pill, id) |

#### `ViewBuilder.ref(kind, id)`

The subject of the view ({kind, id}): links and the live topic name it.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `id` | `string` |  |

Returns `ViewBuilder`.

#### `ViewBuilder.title(pill, id, withCell)`

The title line: its pill, words and the cell beside them.

| Parameter | Type | Meaning |
|---|---|---|
| `pill` | `string` |  |
| `[id]` | `string` |  |
| `[withCell]` | `Object` |  |

Returns `ViewBuilder`.

#### `ViewBuilder.mnemonic(m)`

The mnemonic the view answers to.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `string` |  |

Returns `ViewBuilder`.

#### `ViewBuilder.strip(cells)`

The strip of figures ({label, text, tone?, emphasis?, link?}).

| Parameter | Type | Meaning |
|---|---|---|
| `cells` | `Object[]` |  |

Returns `ViewBuilder`.

#### `ViewBuilder.key(k)`

A function key ({key, label, action, panel?, link?}).

| Parameter | Type | Meaning |
|---|---|---|
| `k` | `Object` |  |

Returns `ViewBuilder`.

#### `ViewBuilder.provenance(p)`

The view's provenance (source, updatedAt, businessDate, live, stale, ...).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` |  |

Returns `ViewBuilder`.

#### `ViewBuilder.layout(l)`

The layout (areas, tabs, sections, the split).

| Parameter | Type | Meaning |
|---|---|---|
| `l` | `Object` |  |

Returns `ViewBuilder`.

#### `ViewBuilder.dataset(name, rows, o)`

A dataset (contract 1.1): rows (objects) written as values in the order of their fields; the fields guessed from the first rows (name and type) unless given. o: {key, fields: [{name, type, label, fmt}], formats: {field: fmt}, labels: {field: label}}; or o.name, o.arrow, o.pages, o.server (rows null) for a dataset read from elsewhere.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `rows` | `?Object[]` |  |
| `[o]` | `Object` |  |

Returns `ViewBuilder`.

#### `ViewBuilder.panel(p)`

A panel of any kind, checked now: {id?, kind, title?, data, span?, height?, ...}. The id is guessed from the title when missing.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` |  |

Returns `ViewBuilder`.

#### `ViewBuilder.toJSON()`

The ViewModel, checked whole (a ViewError when it is not valid).

Returns `Object`.

### `view(title)`

A new ViewModel builder.

| Parameter | Type | Meaning |
|---|---|---|
| `[title]` | `string` |  |

Returns `ViewBuilder`.

```js
view('EMEA').title('Region · Orders').ref('region', 'EMEA').kv('Summary', { fields: [{ label: 'Owner', text: 'Ann' }] }).toJSON()
```

### class `FrameBuilder`

The frame builder: frame(seq) answers one.

#### `new FrameBuilder(seq)`

A frame at its place in the stream.

| Parameter | Type | Meaning |
|---|---|---|
| `[seq]` | `number` |  |

#### `FrameBuilder.generation(g)`

The view's generation the frame belongs to.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `number` |  |

Returns `FrameBuilder`.

#### `FrameBuilder.strip(index, cell)`

A strip cell at its index.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |
| `cell` | `Object` |  |

Returns `FrameBuilder`.

#### `FrameBuilder.panel(panel)`

A whole panel again (by its id).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `FrameBuilder`.

#### `FrameBuilder.provenance(p)`

The view's provenance.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` |  |

Returns `FrameBuilder`.

#### `FrameBuilder.deleted(at)`

The view's subject is gone.

| Parameter | Type | Meaning |
|---|---|---|
| `[at]` | `string` | when (ISO time) |

Returns `FrameBuilder`.

#### `FrameBuilder.restored()`

The view's subject is back.

Returns `FrameBuilder`.

#### `FrameBuilder.rows(dataset, o)`

A dataset's row changes by key (contract 1.1): o = {reset, remove, update, add}.

| Parameter | Type | Meaning |
|---|---|---|
| `dataset` | `string` |  |
| `o` | `{reset: Object[], remove: string[], update: Object[], add: Object[]}` |  |

Returns `FrameBuilder`.

#### `FrameBuilder.toJSON()`

The frame, checked (a ViewError when it is not valid).

Returns `Object`.

### `frame(seq)`

A new frame builder.

| Parameter | Type | Meaning |
|---|---|---|
| `[seq]` | `number` |  |

Returns `FrameBuilder`.

```js
frame(4113).strip(0, { label: 'Booked', text: '18,432,850' }).toJSON()
```

### `sse(write, o)`

Writes a view's live stream as Server-Sent Events through write(text) (a Node response's write, for one): the read-only form of the events protocol (welcome, subd, then msg frames with a rising seq, ids for resume), or with raw the plain form (events named view and frame). The caller sends the headers (Content-Type: text/event-stream, Cache-Control: no-store).

| Parameter | Type | Meaning |
|---|---|---|
| `write` | `function(string): *` |  |
| `[o]` | `{topic: string, raw: boolean, epoch: string, session: string, heartbeatMs: number, now: function(): number}` | topic: default "views.view" |

Returns `{view: function(Object): void, frame: function(Object): void, piece: function(Object): void, beat: function(): void}`.

## drishti_views-stream.js

### `STREAM_OPS`

The streaming ops, besides the six of the base protocol (strip, panel, provenance, deleted, restored, rows).

### `STREAM_LIMITS`

What one stream may do (counted by the painter from the first streaming op of a view).

### `streamProblems(p)`

What is wrong with a streaming op, in words (empty: it keeps the contract). Only the shape the painter relies on is checked; a panel's own content is the view contract's (validate).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` | the patch |

Returns `string[]`.

## Types of drishti-views-spec

### `ViewIssue` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `level` | `('error'\|'warning'\|'note')` | an error makes the view invalid; a warning and a note are drawn past |
| `code` | `string` | what kind of problem: type, required, enum, const, unknown-field, any-of, one-of, pattern, minimum, maximum, max-items, max-length, format, view.version, key.forbidden, limit |
| `path` | `string` | where, as a path into the view ("panels[2].data.rows[0]"; "" is the view itself) |
| `message` | `string` | what is wrong, in words |
| `[fix]` | `string` | what to write instead |

### `ValidateOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[strict=false]` | `boolean` | unknown fields and unknown words of a closed list are errors (a producer's own tests) |
| `[as='view']` | `('view'\|'frame')` | what the value is: a ViewModel or a frame of its live stream |
| `[limits]` | `{panels: number, strip: number, depth: number}` | bounds other than LIMITS |

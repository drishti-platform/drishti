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

# drishti-linked

Linked and live: one columnar frame per page (views over shared columns), typed selection contexts, the one coordinator that applies the other panels' brushes and asks the server for every figure again, the page clock (as-of follow, fixed or a date), the partial, thinned and stale marks, and the marks drawn as pills with popovers (the linked painter a view takes)

Bundle `elements/drishti-linked/drishti_linked.js`, global `Drishti.elements.linked`, declarations `elements/drishti-linked/drishti-linked.d.ts`; layer 3, stability [preview](../POLICY.md#stability-tiers), since 4.0.0, bundle 70,453 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-data-core`](drishti-data-core.md) |

## drishti_interact.js

### `NAMES`

The ViewModel's names for linking and the clock: the only place this library spells them.

### `PAGE_GROUP`

The group a panel joins when its mapping names none: the page's one group.

### `DEFAULT_BRUSH`

What a panel publishes when its mapping says nothing, by kind (the painter's default of each kind; a mapping's `brush` overrides it).

### `readInteract(panel)`

What a panel's `interact` says, resolved.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` | a ViewModel panel ({id, kind, interact?, data?}) |

Returns `?{joins: boolean, as: string, brush: ?string, by: string[], group: string, publishes: boolean, to: Object&lt;string, string&gt;, combine: string}`: to: the mode this panel's brush has on a named target (filter, highlight or none), else `as`; combine: 'single' (one brush in the group at a time) or 'all'; null: the view says nothing (the panel is not linked).

### `entryOf(panel, given)`

The data entry a panel reads: the ViewModel's `PanelView.entry` (the compiler maps panel to base entry; the painter never infers it). A panel of an older view, with no such field, is read by its `data.dataset` reference.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |
| `[given]` | `?string` | the host's own entry for a panel whose view carries none (used only then) |

Returns `?string`.

### `clockWordOf(panel)`

The clock word of a panel's table: follow, fixed or a date (YYYY-MM-DD); null when the Sutra said nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `?string`.

### `fieldLabel`

The words of a field's label when the host gives none: `week_no` reads "Week no".

## drishti_contexts.js

### `keysContext(ids)`

A context of row ids.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `Array` |  |

Returns `{kind: string, ids: Array}`.

### `filterContext(tree)`

A context of a filter tree.

| Parameter | Type | Meaning |
|---|---|---|
| `tree` | `Object` |  |

Returns `{kind: string, tree: Object}`.

### `rangeContext(field, from, to)`

A context of an interval of one field (an end that is null is open).

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `string` |  |
| `from` | `*` |  |
| `to` | `*` |  |

Returns `{kind: string, field: string, from: *, to: *}`.

### `pickContext(by, picks)`

A pick of marks by fields: one value per field, or a list of such picks (several bars): the filter context of "desk in RATES, FX".

| Parameter | Type | Meaning |
|---|---|---|
| `by` | `string[]` |  |
| `picks` | `Array&lt;Array&gt;` | each an array of one value per field of by |

Returns `{kind: string, tree: Object}`.

### `isContext(c)`

Whether a value is a context of a known kind, well formed.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `*` |  |

Returns `boolean`.

### `treeOf(ctx, keyFields)`

The tree a context stands for on an entry whose rows are keyed by `keyFields`.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` |  |
| `keyFields` | `string[]` | the entry's key columns (needed by a keys context) |

Returns `?Object`: the tree, or null when the context selects nothing it can name (a keys context on an entry without a key).

### `andTrees(trees)`

The AND of trees (nulls left out), flattened; null when there is none.

| Parameter | Type | Meaning |
|---|---|---|
| `trees` | `Array&lt;?Object&gt;` |  |

Returns `?Object`.

### `treeKey(t)`

A stable text for a tree (the same filter always gives the same text): a cache key and a test of "did it change".

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `?Object` |  |

Returns `string`.

### `bitsOf(table, tree, o)`

The rows of a table that pass a tree, as a bitmap. A leaf on a field the table lacks passes every row when `lenient` (the field is another entry's; the server applies it), else is refused. A leaf on a masked column is always refused: a brush cannot probe a masked value.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `Object` | a ColumnTable |
| `tree` | `?Object` |  |
| `[o]` | `{lenient: boolean}` |  |

Returns `BitSet`.

### `fieldsOf(t, into)`

The fields a tree names.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `?Object` |  |
| `[into]` | `Set&lt;string&gt;` |  |

Returns `Set&lt;string&gt;`.

### `pruneTree(tree, refuse)`

A tree without the leaves that cannot apply: a leaf `refuse(field)` names (a masked column, a column the entry lacks) is dropped ALONE, and it passes every row, so the rest of the tree keeps its meaning (in an `and` the leaf goes; an `or` holding such a leaf passes every row, so it goes too). Never zero rows: zero rows would say "no data", which is false.

| Parameter | Type | Meaning |
|---|---|---|
| `tree` | `?Object` |  |
| `refuse` | `function(string): ?string` | the code a field is refused with (`masked-column`, `unknown-column`), or null/undefined when it applies |

Returns `{tree: ?Object, dropped: {field: string, code: string}[]}`: tree null: nothing is left to filter by.

### class `FilterRefused`

An error code a caller can read: `masked-column` (the field is masked), `unknown-column`.

#### `new FilterRefused(code, field)`

| Parameter | Type | Meaning |
|---|---|---|
| `code` | `string` |  |
| `field` | `string` |  |

## drishti_marks.js

### `MARK_NAMES`

The names of the server's marks: the only place this library spells them (a renamed mark is one line).

### `marksOf(a)`

The marks of an answer, normalised and frozen.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `?Object` | an answer: the server's marks in `a.marks` (or the same names flat on `a`), and {version, historical, stale, liveOnly, asOfNotices?} on `a` |

Returns `Readonly&lt;{version: ?{epoch: number, seq: number}, partial: boolean, cap: ?number, rowsSeen: ?number, cut: ?string, reason: ?string, why: ?string, order: ?string, thinned: boolean, thinnedIn: ?number, thinnedOut: ?number, method: ?string, rule: ?string, asOf: ?string, staleSince: ?number, count: ?number, highlighted: string[], historical: boolean, stale: boolean, liveOnly: boolean, notices: string[], quality: ?Object}&gt;`: quality: qualityOf(marks.quality).

### `qualityOf(q)`

The data-quality summary of an answer, normalised and frozen, or null when the answer carries none.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `?Object` | the server's `marks.quality` |

Returns `?Readonly&lt;{state: ?string, warn: number, fail: number, notRun: number, held: boolean, runAt: ?string, holds: {id: ?string, reason: ?string, placedBy: ?string, placedAt: ?string, rule: ?string}[], issues: number, links: {issues: ?string, page: ?string}, columns: string[], columnWords: Object&lt;string, string&gt;}&gt;`.

### `withMarks(marks, change)`

The marks with some fields changed (a stale mark set by the coordinator, a partial mark set by the frame when it windows an entry).

| Parameter | Type | Meaning |
|---|---|---|
| `marks` | `Object` |  |
| `change` | `Object` |  |

Returns `Object`.

### `sameVersion(a, b)`

Whether two answers are of one snapshot (the same epoch and seq): what makes the figures of one brush agree.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `?{epoch: number, seq: number}` |  |
| `b` | `?{epoch: number, seq: number}` |  |

Returns `boolean`.

### `markWords(m)`

The marks in words, for a panel's status line (none when nothing is marked). The server's `cut` and `rule` are the words of a partial and a thinned answer, as given; `why` (and `order`) stay on the marks for a tooltip.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` | marksOf(...) |

Returns `string[]`.

### `officialRefusal(m)`

Why an official or sign-off figure cannot be taken from this answer, or null when it can: a partial or thinned answer is refused, never cut.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |

Returns `?string`.

## drishti_clock.js

### class `PageClock`

The one clock of a page.

#### `new PageClock(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{value: *, bus: ?Object}` | value: the first as-of (default live); bus: an EventBus whose `asof.changed` this clock follows |

#### `PageClock.set(v)`

Moves the clock; listeners hear one change when the value is different.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`: whether it changed.

#### `PageClock.pause(on)`

Pauses or resumes. A pause never reads anything again: the value is the same, the page only stops taking live changes.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `boolean`: whether it changed.

#### `PageClock.onPause(fn)`

Listens to a pause or a resume.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object): void` |  |

Returns `function(): void`: stops listening.

#### `PageClock.onChange(fn)`

Listens to changes.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object): void` |  |

Returns `function(): void`: stops listening.

#### `PageClock.resolve(entry, word)`

How an entry reads the clock now.

| Parameter | Type | Meaning |
|---|---|---|
| `entry` | `string` |  |
| `word` | `?string` | follow \| fixed \| YYYY-MM-DD \| null (null: the Sutra said nothing, and following is the default, so it is read as follow) |

Returns `{mode: string, value: *, pinned: boolean}`: mode: follow \| fixed \| date; value: the as-of to ask with; pinned: show the "pinned" chip.

#### `PageClock.follows(word)`

Whether a step of the clock makes the entry read again: an entry that follows it, which is also an entry whose Sutra said nothing (follow is the default).

| Parameter | Type | Meaning |
|---|---|---|
| `word` | `?string` |  |

Returns `boolean`.

#### `PageClock.liveOnly(entry, word, capabilities)`

Whether an entry cannot be shown at the clock now: the clock is in the past and the table cannot answer as-of.

| Parameter | Type | Meaning |
|---|---|---|
| `entry` | `string` |  |
| `word` | `?string` |  |
| `[capabilities]` | `{asOf: boolean}` | what the table can do (absent: assume it can) |

Returns `boolean`.

#### `PageClock.reset()`

Forgets the pins of `fixed` entries (a new page).

Returns `void`.

#### `PageClock.dispose()`

Stops listening to the bus.

Returns `void`.

## drishti_page-frame.js

### class `PageFrame`

The one owner of the columns a page's panels show.

#### `new PageFrame(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{limits: ?Object, reader: ?function(Object): Promise&lt;Object&gt;}` | limits: override of LIMITS; reader: ({entry, query, asOf, signal}) answers an entry (the host's adapter) |

#### `PageFrame.declare(name, spec)`

Declares a data entry of the page.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[spec]` | `{key: ?string[], cap: ?number, detail: ?string, asOf: ?string, capabilities: ?Object, fields: ?string[], masked: ?string[]}` | key: the key columns; cap: the entry's row cap; asOf: follow \| fixed \| a date; capabilities: {asOf: false} for a table that cannot answer as-of; fields, masked: the columns the entry has and the ones masked for this reader, when known before any rows are held (else the held table says) |

Returns `PageFrame`: this.

#### `PageFrame.columnsOf(name)`

The columns of an entry as far as the frame knows: from the table it holds, else from what was declared. Null when unknown (a host table not yet read): a filter on it is then sent and the server's refusal is the drop.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?{names: Set&lt;string&gt;, masked: Set&lt;string&gt;}`.

#### `PageFrame.entry(name)`

What was declared for an entry.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?Object`: what was declared.

#### `PageFrame.entries()`

The declared entries.

Returns `string[]`: the declared entries.

#### `PageFrame.ingest(name, request, answer)`

Keeps an answer. The entry's current slot becomes this one.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `request` | `{query: ?Object, asOf: *}` | what was asked (the key of the slot) |
| `answer` | `Object` | {table \| rows, names?, version, partial, cap, rowsSeen, thinned, rule, historical, stale, liveOnly} |

Returns `Object`: the slot's marks.

#### `PageFrame.slotOf(name)`

The slot an entry now shows.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?Object} the slot: {table, marks, mode, bytes, request`.

#### `PageFrame.has(name, request)`

Whether the frame already holds the answer of this request (a cache hit, no read).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `request` | `{query: ?Object, asOf: *}` |  |

Returns `boolean`.

#### `PageFrame.restore(name, request)`

Makes the held answer of an earlier request the entry's current one again (stepping back to a date already read).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `request` | `{query: ?Object, asOf: *}` |  |

Returns `boolean`: whether it was held.

#### `PageFrame.mark(name, change)`

Sets one entry's marks (the coordinator marks an answer stale).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `change` | `Object` | fields of the marks to change |

Returns `void`.

#### `PageFrame.view(name, o)`

A view over an entry for one panel.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[o]` | `{columns: ?string[], detail: ?string, id: ?string}` |  |

Returns `FrameView`.

#### `PageFrame.snapshot()`

The {epoch, seq} of each entry's answer, by entry: the snapshot a brush reads.

Returns `Object`: the versions by entry.

#### `PageFrame.bytes()`

The bytes of column buffers held.

Returns `number`: the bytes.

#### `PageFrame.dispose()`

Drops everything (sign-out, a change of identity): the frame holds only what this reader may see.

Returns `void`.

### class `FrameView`

A panel's window over an entry's columns.

#### `new FrameView(frame, name, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `frame` | `PageFrame` |  |
| `name` | `string` | the entry |
| `[o]` | `{columns: ?string[], detail: ?string, id: ?string}` |  |

#### `FrameView.setFilter(f)`

Sets the filter (hide) and the highlight (mark) of this view. The change event fires when either differs from before.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `{filter: ?Object, highlight: ?Object}` | trees |

Returns `boolean`: whether anything changed.

#### `FrameView.indices()`

The rows held that pass the filter, in the table's order. A windowed entry is not filtered here (the server filters it).

Returns `Uint32Array`.

#### `FrameView.highlighted()`

The rows held that pass the highlight (a bitmap), or null when nothing is highlighted.

Returns `?Object`: a BitSet.

#### `FrameView.row(i)`

One row as a small object reading the columns (made when asked; nothing else makes row objects).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` | the row number in the table |

Returns `?Object`.

#### `FrameView.rows()`

The rows that pass, as views over the columns (no row is copied: a view reads its cells when asked).

Returns `Object[]`.

#### `FrameView.on(type, fn)`

Listens to changes: `change` {reason: filter \| data \| marks, length}.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` | only 'change' |
| `fn` | `function(Object): void` |  |

Returns `function(): void`: stops listening.

#### `FrameView.dispose()`

Lets go of the view.

Returns `void`.

### `LIMITS`

The proposed caps (C1 and the owner's decision of 2026-12-11): rows and bytes per entry, bytes per page.

## drishti_coordinator.js

### class `LinkCoordinator`

The one coordinator of a page's linking.

#### `new LinkCoordinator(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{frame: Object, clock: ?Object, debounce: ?number, schedule: ?function, cancel: ?function, toWire: ?function(Object): *, fallback: ?Object, bus: ?Object}` | frame: a PageFrame; clock: a PageClock; debounce: ms (default 150); schedule(fn, ms) and cancel(handle): timers (default setTimeout and clearTimeout); toWire(tree): the host's form of a filter tree (default: the tree itself; a Data Protocol host passes drishti-data-rdp's toRdpFilter, the one converter); fallback: the mapping a panel without `interact` takes, FOR THE OLD OPTIONS ONLY (default none: not linked). The Rachana painter never passes it: a page links its panels only when it says so (`interact`), and a panel whose view says nothing stays out; bus: where the old topics are emitted outward (default none: nothing is emitted); retry: {retries: 1, delay: 250}, the one policy of every read of an entry: a failed read (not an abort, not a 4xx answer) is read again `retries` times, `delay` ms apart (a superseded read stops, waiting or not) |

#### `LinkCoordinator.register(panel, o)`

Registers a panel.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` | a ViewModel panel ({id, kind, interact?, asOf?, entry}) |
| `[o]` | `{entry: ?string, view: ?Object, ask: ?function(Object): Promise&lt;Object&gt;, onAnswer: ?function(Object, Object): void}` | entry: only for a panel whose view carries none (the ViewModel's `PanelView.entry` wins: the painter never infers it); view: its FrameView; ask(request): the server's answer for this panel's figures; onAnswer(answer, request) |

Returns `?Object`: the panel's resolved mapping, or null when it is not linked.

#### `LinkCoordinator.unregister(id)`

Removes a panel and its brush.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `LinkCoordinator.publish(id, ctx)`

Publishes a brush of a panel: it replaces the panel's earlier one.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` | the publishing panel |
| `ctx` | `Object` | a context (contexts.js) |

Returns `{ok: boolean, reason: ?string}`.

#### `LinkCoordinator.clear(id, quiet)`

Clears a panel's brush.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[quiet]` | `boolean` | a panel leaving the page: not a step of the history |

Returns `boolean`: whether it had one.

#### `LinkCoordinator.clearMany(ids)`

Clears several panels' brushes as one step of the history ("No rows match" has a Clear beside it).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` | the publishing panels |

Returns `number`: how many brushes went.

#### `LinkCoordinator.clearGroup(group)`

Clears every brush of a group (Shift+Esc).

| Parameter | Type | Meaning |
|---|---|---|
| `[group]` | `string` | default: the page's |

Returns `number`: how many brushes went.

#### `LinkCoordinator.contexts(group)`

The brushes of a group, by panel.

| Parameter | Type | Meaning |
|---|---|---|
| `[group]` | `?string` |  |

Returns `Object&lt;string, Object&gt;`.

#### `LinkCoordinator.filterFor(id)`

What a panel receives: the AND of the other panels' contexts of its group, each resolved with its PUBLISHER's key and then pruned for THIS panel: a leaf on a masked column or on a field the panel's entry lacks is dropped alone (it is neither applied to the held rows nor sent) and listed in `skipped`. An entry whose columns are not known yet (a host table not read) is sent every leaf; the server's refusal is the same drop.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `{filter: ?Object, highlight: ?Object, from: string[], skipped: {from: string, field: ?string, code: string}[]}`: from: the panels whose brush applies; skipped: what did not (code masked-column, unknown-column, or no-key for a keys brush whose publisher has no key columns).

#### `LinkCoordinator.marksFor(id)`

The marks of a panel's last answer (marksOf), as given: the browser infers none.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`.

#### `LinkCoordinator.onMarks(fn)`

Hears every change of a panel's marks (a painter draws them).

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(string, Object, ?Object): void` | (panel id, marks, the earlier marks) |

Returns `function(): void`: stops listening.

#### `LinkCoordinator.selectIds(channel, ids, source, o)`

The old selection options (linkGrid, a chart's, graph's or tree's `link: {channel}`) call this instead of the bus: the ids a panel selected on a channel (channel = group). The panel is registered as a publisher on the channel when it is new; no ids clears its brush. The old topic goes out from here.

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |
| `ids` | `Array` |  |
| `source` | `string` | the selecting panel's id |
| `[o]` | `{entry: ?string, view: ?Object, ask: ?function}` | the panel's entry (a keys brush is resolved with the entry's key) and view, when it is new |

Returns `{ok: boolean, reason: ?string}`.

#### `LinkCoordinator.setFilterModel(channel, payload, source)`

The old filter option (a filter bar's `channel`) calls this instead of the bus: the bar's model {model, quickFilter}. It is kept per channel, the old topic ui.filter.&lt;channel&gt; goes out from here, and `followFilters` listeners (onFilterModel) hear it.

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |
| `payload` | `{model: Object, quickFilter: ?string}` |  |
| `source` | `string` |  |

Returns `void`.

#### `LinkCoordinator.onFilterModel(channel, fn)`

The old `followFilters` calls this: hears the filter model of a channel (and gets the current one at once).

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`: stops listening.

#### `LinkCoordinator.onChange(fn)`

Hears every change of the brushes (a chip strip and the badges draw from it).

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function({type: string, id: ?string, group: string}): void` | type: publish, clear, clearAll, undo or redo |

Returns `function(): void`: stops listening.

#### `LinkCoordinator.onAsk(fn)`

Hears a panel start and stop being asked ("re-asking...").

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(string, boolean): void` | (panel id, asking) |

Returns `function(): void`: stops listening.

#### `LinkCoordinator.onAnswered(fn)`

Hears each answer of the server (the painter draws what the answer says: its count, the marks it highlights).

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(string, Object): void` | (panel id, answer) |

Returns `function(): void`: stops listening.

#### `LinkCoordinator.onSettled(fn)`

Hears the moment every figure of a change has come back (or been dropped): one call per change, with the change and the server's count.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function({change: ?Object, rows: ?number, counts: Object&lt;string, number&gt;}): void` | rows: the count the server gave for the first row-listing panel that gave one, as given (never a sum) |

Returns `function(): void`: stops listening.

#### `LinkCoordinator.state()`

The brushes as they are now (what a route or a view state keeps).

Returns `Array`: [group, panel id, context] each.

#### `LinkCoordinator.setState(snap)`

Puts brushes back (a route read again): what went and what came are emitted and every group is applied again.

| Parameter | Type | Meaning |
|---|---|---|
| `snap` | `Array` | [group, panel id, context] each |

Returns `void`.

#### `LinkCoordinator.undo()`

Undoes the last change of the brushes.

Returns `boolean`: whether there was one.

#### `LinkCoordinator.redo()`

Does the last undone change again.

Returns `boolean`: whether there was one.

#### `LinkCoordinator.panelsOf(group)`

The panels that join a group.

| Parameter | Type | Meaning |
|---|---|---|
| `[group]` | `?string` |  |

Returns `{id: string, title: string, kind: string, publishes: boolean}[]`.

#### `LinkCoordinator.effectOn(pubId, targetId)`

What a brush does to a panel: the publisher's word for it, and whether the panel can take its fields.

| Parameter | Type | Meaning |
|---|---|---|
| `pubId` | `string` | the publishing panel |
| `targetId` | `string` |  |

Returns `{effect: string, mode: ?string, fields: string[], skipped: {field: ?string, code: string}[]}`: effect: own (the publisher), filtered, highlighted, left-out (the Sutra's `none`), not-filtered (no such field), refused (restricted field).

#### `LinkCoordinator.effectsOf(pubId)`

The effect of a brush on every panel of its group, in page order.

| Parameter | Type | Meaning |
|---|---|---|
| `pubId` | `string` |  |

Returns `{id: string, title: string, effect: string, mode: ?string, fields: string[], skipped: Object[]}[]`.

#### `LinkCoordinator.modeOf(pubId)`

The mode of a brush over the panels it reaches: filter, highlight or mixed.

| Parameter | Type | Meaning |
|---|---|---|
| `pubId` | `string` |  |

Returns `string`.

#### `LinkCoordinator.panelInfo(id)`

A registered panel's mapping and title (what a chip says about the publisher).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?{id: string, title: string, kind: string, by: string[], brush: ?string, group: string, entry: ?string}`.

#### `LinkCoordinator.reask(entry)`

A live change on an entry: every figure of the panels on it is asked of the server again (debounced like a brush). The browser adds nothing up; windowed views read the entry again with their filter. Held rows are the live adapter's: it applies the row-level changes itself.

| Parameter | Type | Meaning |
|---|---|---|
| `entry` | `string` |  |

Returns `number`: how many panels will ask.

#### `LinkCoordinator.flush()`

Runs what is due now instead of waiting for the timer, and resolves when everything asked has been answered or dropped.

Returns `Promise&lt;void&gt;`.

#### `LinkCoordinator.dispose()`

Stops listening to the clock and drops every panel and brush.

Returns `void`.

## drishti_mark-pills.js

### class `MarkPills`

The marks of one panel, drawn: a span of pill buttons (put it beside the title) and an inline note (put it under the heading).

#### `new MarkPills(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `{title: string, announce: ?function(string): void, now: ?function(): number, max: ?number}` | title: the panel's name (the popover's and the announcement's) |

#### `MarkPills.set(m, o)`

Draws the marks.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` | marksOf(...) |
| `[o]` | `{rowListing: boolean, title: ?string}` |  |

Returns `Object[]`: the pills.

#### `MarkPills.open(opener, list)`

Opens the popover for some pills: it takes focus; Esc or Close shuts it and returns focus to the button.

| Parameter | Type | Meaning |
|---|---|---|
| `opener` | `HTMLElement` |  |
| `list` | `Object[]` | the pills it explains |

Returns `HTMLElement`.

#### `MarkPills.close(restore)`

Closes the popover.

| Parameter | Type | Meaning |
|---|---|---|
| `[restore]` | `boolean` | return focus to the button that opened it |

Returns `void`.

#### `MarkPills.dispose()`

Closes the popover and takes the pills and the note out of the page.

Returns `void`.

### `pillsOf(m, o)`

The pills of a panel's marks, in the fixed order. Each is {key, word, number, text, glyph, tone, why, fields}: number is the part a warn pill says without a click; why is the server's words as given (never re-worded); fields are the server's marks as name and value.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` | marksOf(...) |
| `[o]` | `{now: ?number}` |  |

Returns `Object[]`.

### `qualityWords(q)`

The words of a data-quality summary (the popover of the held and quality pills): each hold, the counts, the links.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `Object` | qualityOf(...) |

Returns `{holds: string[][], counts: string, links: {href: string, text: string}[]}`: holds: [reason, "Placed by ..., ..."] per hold.

### `partialNote(m)`

The sentence the inline note carries for a partial answer: what the cut does and does not touch.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` | marksOf(...) |

Returns `string`.

### `ageText(ms)`

How long ago, in words ("under 1 min", "4 min", "2 h").

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `number` |  |

Returns `string`.

### `PILL_ORDER`

The fixed order of the pills.

### `ROW_LISTING`

The kinds that list rows (the inline note of a partial answer is for these only).

### `MAX_PILLS`

The pills shown beside a title before "+N".

## drishti_painter.js

### `linkedPainter(o)`

A linked painter.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{live: ?function(): void, parts: ?Object, coordinator: Object, views: ?function(Object): ?Object, ask: ?function(Object): ?function(Object): Promise&lt;Object&gt;, now: ?function(): number, announce: ?function(string): void, strip: ?(boolean\|{host: ?Element, group: ?string}), labels: ?function(string): string, brush: ?boolean}` | strip: the chip strip: false for none, {host} for where it goes (default: the top of the panels' container; it exists only on a page whose panels say `interact`); labels(field): a field's label; brush: false turns the dragging and picking off; coordinator: a LinkCoordinator; views(panel): the panel's FrameView, when the host keeps one; ask(panel): the panel's request function (the server's figures) |

Returns `{coordinator: Object, panel: function(Object, Object): void, gone: function(string): void, pills: function(string): ?Object, dispose: function(): void}`.

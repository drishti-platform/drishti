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

# drishti-grid-live

The live set: live rows over a server table (windows, patches, versions), the record panel, live editing with undo, write-back and four eyes, and the LiveSetGrid that shows them

Bundle `elements/drishti-grid-live/drishti_grid_live.js`, global `Drishti.elements.grid_live`, declarations `elements/drishti-grid-live/drishti-grid-live.d.ts`; layer 6, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 79,342 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-inputs-core`](drishti-inputs-core.md), [`drishti-inputs-forms`](drishti-inputs-forms.md), [`drishti-grid-model`](drishti-grid-model.md), [`drishti-grid-view`](drishti-grid-view.md), [`drishti-grid-window`](drishti-grid-window.md) |

## drishti_live.js

### `manualFeed()`

A feed a page pushes by hand (tests, a page that already has its own connection): push(message) sends one.

Returns `LiveFeed & {push: function(LiveMessage): void}`.

## drishti_live-model.js

### `ROW_KEY`

The grid row's key and version properties (the record's own fields keep their names).

### `ROW_VERSION`

The grid row's version property.

### `WINDOW_ROWS`

The most rows the page window names at once (the server's page is 5,000); a set larger than the grid holds is windowed.

### `gridRow(r)`

A server row as the grid's row: the record's fields, its key and its version.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `{id: string, version: number, doc: Object}` |  |

Returns `Object`.

### `gridColumns(spec, hrefOf)`

The declaration's columns as the grid's: the key pinned, a status drawn by its value, a list joined, the subtotal columns summed in groups.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | the declaration as GET /live describes it |
| `[hrefOf]` | `function({kind: string, id: string}): ?string` | the host's link hook: with it the id column is a link to the record's full page |

Returns `Object[]`.

### class `LiveRows`

The rows a set holds, by key and version.

#### `new LiveRows()`

An empty set of rows.

#### `LiveRows.load(rows, total, seq)`

Holds exactly these rows (a snapshot or a resync).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` | server rows |
| `[total]` | `number` | the set's size |
| `[seq]` | `number` |  |

Returns `Object[]`: the grid rows.

#### `LiveRows.merge(ev, paged)`

Merges one rows event: an upsert replaces a row only when its version is newer (a row not held is added), a remove drops it.

| Parameter | Type | Meaning |
|---|---|---|
| `ev` | `{upserts: Object[], removes: string[], top: string[], total: number, seq: number}` |  |
| `[paged]` | `boolean` | the viewer holds only a window of the set: rows it does not hold are not added, unless the server lists them in {@code top} (new or changed in a newest-first order while the page starts at the first row: they go on top) |

Returns `{add: Object[], update: Object[], remove: string[], stale: number}`: the grid's transaction.

### `windowIds(shown, first, last, paged)`

The ids a stream's window names: the rows in view and a margin, in the order shown; null (the viewer holds every row) when the set fits.

| Parameter | Type | Meaning |
|---|---|---|
| `shown` | `string[]` | the ids in display order |
| `first` | `number` | the first visible index |
| `last` | `number` | the last visible index |
| `paged` | `boolean` | whether the viewer holds less than the set |

Returns `?string[]`.

### `editItems(record, values, fields)`

What a record panel's edit changes: the fields whose value differs from the record, as the edit API names them.

| Parameter | Type | Meaning |
|---|---|---|
| `record` | `Object` | the record's document |
| `values` | `Object` | the form's values, by declaration field id |
| `fields` | `Object[]` | the declaration's editable fields ({id, bind}) |

Returns `Array&lt;{field: string, from: *, to: *}&gt;`.

### `editSchema(spec, record)`

A form schema (drishti-inputs) from the declaration's editable fields: a number, a book code with its pattern, an enum, a reason. A field the server did not send (read-only for this person: the server leaves "fields" out) is not drawn.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `record` | `Object` | the record's document |

Returns `{schema: Object, value: Object}`.

### `pivotLayout(spec, o)`

The Pivot's view for the same set: its kind as the source, the filters as members, the groups as rows and the numeric columns summed.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `[o]` | `{groupBy?: string[], filters?: Object&lt;string, string[]&gt;, values?: string[]}` |  |

Returns `{source: string, view: Object}`.

### `pivotHref(layout, live)`

The address of the Pivot for a layout: the kind, the layout and live refresh when the kind is live. The empty string when the host has configured no pivot page (configure({ endpoints: { pivotPage } })).

| Parameter | Type | Meaning |
|---|---|---|
| `layout` | `{source: string, view: Object}` |  |
| `live` | `boolean` |  |

Returns `string`.

### `linkFor(link, row)`

A link of the declaration for a row: {FIELD} replaced by the row's value, encoded.

| Parameter | Type | Meaning |
|---|---|---|
| `link` | `{label: string, href: string}` |  |
| `row` | `Object` |  |

Returns `{label: string, href: string}`.

### `maskedPaths(doc, base)`

The paths of a record whose value is the mask (shown as masked, never copied).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `*` |  |
| `[base]` | `string` |  |

Returns `string[]`.

### `changedFields(then, now)`

What differs between the record as the panel opened it and now: the fields whose value changed.

| Parameter | Type | Meaning |
|---|---|---|
| `then` | `Object` |  |
| `now` | `Object` |  |

Returns `string[]`.

### `httpLiveApi(o)`

The one way a page reaches a live set on the server (the console's /api/live): methods answer promises of JSON and reject with an Error that carries the server's code, status and words.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{base?: string, changesUrl?: string, id: string, fetch?: Function}` | base: the live-set API (default: the configured endpoint `live`); changesUrl: the change history (default: the endpoint `changes`). With none the calls reject and say which is missing. |

Returns `{rows: Function, row: Function, edit: Function, window: Function, history: Function, mine: Function}`.

### `inferType(rows, field)`

A column's type from the values it holds: number when every value present is a number, date for ISO dates, else text.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `field` | `string` |  |

Returns `string`.

### `digValue(row, field)`

The value at a dotted field of a row: the row's own property of that name first (a flat record), else the nested one.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` |  |
| `field` | `string` |  |

Returns `*`.

### `staticSpec(o)`

The declaration of a static set (a result without a record key): its columns as given or from the first rows' fields (a field starting with an underscore is not a column), never editable, no kind (so no Pivot), no history.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{rows: Object[], columns?: Array&lt;string\|{field: string, label?: string, type?: string}&gt;, title?: string, id?: string, links?: Array&lt;{label: string, href: string}&gt;}` |  |

Returns `Object`.

### `staticApi(rows, keyField)`

The api of a static set: its rows as given (kept in their order), the row's JSON for the panel, no edits, no history.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `[keyField]` | `string` | the field that names a row (else its place, from 1): a page that feeds changes to the grid names the rows it changes by it |

Returns `{rows: Function, row: Function, edit: Function, window: Function, history: Function, mine: Function}`.

## drishti_live-panel.js

### `stateWords(state, needed)`

The words of a change's state, as a reader would say them.

| Parameter | Type | Meaning |
|---|---|---|
| `state` | `string` | awaiting, queued, applying, applied, refused ... |
| `[needed]` | `number` | the approvals asked for |

Returns `string`.

### `isPending(change)`

Whether a change is still open (the tray lists these).

| Parameter | Type | Meaning |
|---|---|---|
| `change` | `{state: string}` |  |

Returns `boolean`.

### `itemsText(change)`

One change's items in a line: "PRICE 2.11 → 2.125".

| Parameter | Type | Meaning |
|---|---|---|
| `change` | `{items: Array&lt;{path: string, from: *, to: *}&gt;}` |  |

Returns `string`.

### class `RecordPanel`

The record panel.

#### `new RecordPanel(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `{spec: Object, api: Object, row: Object, onSaved: function(Object): void, onClose: function(): void, hrefOf: function({kind: string, id: string}): ?string, copy: function(string): Promise&lt;void&gt;}` |  |

#### `RecordPanel.draw()`

Draws the panel's frame and the tab shown.

Returns `void`.

#### `RecordPanel.submit(values)`

Sends the edit on the version the panel opened; the server's answer (applied, queued, waiting for approval) or its refusal (a newer version, no rights) is said in words.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Object` | the form's values, by field id |

Returns `Promise&lt;?Object&gt;`: the server's answer (null when nothing changed).

#### `RecordPanel.copyRaw()`

Copies the record as JSON; a masked field stays the mask (the value was never sent).

Returns `Promise&lt;void&gt;`.

#### `RecordPanel.update(row)`

The grid's row for the record changed (a tick or an edit applied elsewhere).

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` |  |

Returns `void`.

#### `RecordPanel.noteChange()`

Says when the record moved since the panel opened it (its version is not the one the panel read), with Reload.

Returns `void`.

#### `RecordPanel.reload()`

Opens the record again as it is now (an edit made on the older version would be refused).

Returns `void`.

#### `RecordPanel.destroy()`

Takes the panel away.

Returns `void`.

## drishti_live-set.js

### `LIVE_STATES`

The states the status chip shows.

### class `LiveSetGrid`

A live result set in a grid.

#### `new LiveSetGrid(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `LiveSetOptions` |  |

#### `LiveSetGrid.setStale(at)`

The server's staleSince mark: the chip says "STALE since &lt;time&gt;" in the warn tone; null (the source is fresh again) takes it away. The word is the server's: the grid never decides a source is stale by its own clock.

| Parameter | Type | Meaning |
|---|---|---|
| `at` | `?number` | the instant the source went stale (epoch milliseconds), or null |

Returns `void`.

#### `LiveSetGrid.start()`

Loads the snapshot, draws the grid and follows the stream.

Returns `Promise&lt;LiveSetGrid&gt;`.

#### `LiveSetGrid.resync()`

Starts again from a fresh snapshot (the server could not keep up, the connection came back, or a person resumed).

Returns `Promise&lt;void&gt;`.

#### `LiveSetGrid.patch(changes)`

Changes fields of rows the page holds (a static set that a page feeds itself: a monitor's ticks): the grid's rows are updated in place and the open record follows.

| Parameter | Type | Meaning |
|---|---|---|
| `changes` | `Array&lt;{id: string, fields: Object}&gt;` | the row's key and the fields that changed |

Returns `number`: how many rows changed.

#### `LiveSetGrid.pause(on)`

Pauses the grid (rows that arrive are not applied) or resumes it from a fresh snapshot.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `LiveSetGrid.sendWindow()`

Tells the server the page this viewer shows: the ids in view and a margin, or all when the viewer holds the whole set.

Returns `Promise&lt;void&gt;`.

#### `LiveSetGrid.group(field)`

Groups the rows by a field (none: ungrouped); the subtotal columns follow the ticks.

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `string` |  |

Returns `void`.

#### `LiveSetGrid.open(row, peeked)`

Opens a row's record panel (pinned: it docks beside the grid and stays until it is closed).

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` | the grid's row |
| `[peeked]` | `boolean` | the quick card of a hover, a focus or a long-press of the id: it floats over the grid (the grid does not move) and goes away when the pointer or the focus leaves; any use of it, or a click on a cell, pins it |

Returns `void`.

#### `LiveSetGrid.peek(row)`

The quick card of a row: its record panel as a floating card. A panel the person pinned (clicked a cell, used the panel) is never replaced by a hover.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` | the grid's row |

Returns `void`.

#### `LiveSetGrid.close()`

Closes the record panel.

Returns `void`.

#### `LiveSetGrid.loadTray()`

The person's changes still open (waiting for an approver, on their way to the source), in the tray.

Returns `Promise&lt;Object[]&gt;`.

#### `LiveSetGrid.filterMembers()`

The filters on the grid as members of the fields they filter (a set filter), for the Pivot.

Returns `Object&lt;string, string[]&gt;`.

#### `LiveSetGrid.pivotAddress()`

The address of the Pivot for the same kind, filters, grouping and numbers; live when the kind is.

Returns `string`.

#### `LiveSetGrid.toPivot()`

Hands over to the Pivot (the navigate option, else the page's address is set).

Returns `void`.

#### `LiveSetGrid.destroy()`

Stops following and takes the grid and the panel away.

Returns `void`.

## drishti_shared.js

### `ulid(now, rnd)`

A ULID: 26 characters, a time (48 bits) then randomness (80 bits), sortable by creation.

| Parameter | Type | Meaning |
|---|---|---|
| `[now]` | `number` | milliseconds (default: now) |
| `[rnd]` | `function(): number` | a random number in [0, 1) (default: crypto, else Math.random) |

Returns `string`.

## drishti_live-edit-model.js

### `writeSpec(schema)`

What the reader may change, from the table's schema: null when the schema has no `write` (a read-only table: no edit control at all).

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `?Object` | the table's schema document |

Returns `?WriteSpec`.

### `editorFor(rule)`

The editor a column's rule asks for: number, select, date, checkbox, else text.

| Parameter | Type | Meaning |
|---|---|---|
| `rule` | `{type: string, options: ?Array}` |  |

Returns `string`.

### `checkRule(name, rule, v)`

One value against one column's rules, in the host's words: null when fine.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | the column |
| `rule` | `{type: string, required: boolean, min: ?number, max: ?number, pattern: ?string, options: ?Array}` |  |
| `v` | `*` |  |

Returns `?string`.

### `reasonMode(spec, set)`

The reason a change needs: required by the table, or for a rejection in the tray (a decision to reject always says why).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `WriteSpec` |  |
| `set` | `Object` |  |

Returns `('none'\|'optional'\|'required')`.

### `checkChange(spec, set, reason)`

Every problem of a change before it is sent, by column: the rules of the columns set, and the reason. Nothing is sent when any.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `WriteSpec` |  |
| `set` | `Object` | the columns and their new values |
| `reason` | `?string` |  |

Returns `Object&lt;string, string&gt;`: column to message ('reason' for the reason).

### `buildChange(spec, row, set, reason, id)`

The change to send for one row: an update by key, on the version the row shows (the tray: "held").

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `WriteSpec` |  |
| `row` | `Object` |  |
| `set` | `Object` |  |
| `reason` | `?string` |  |
| `id` | `string` | the change's ULID (the same for a retry) |

Returns `{id: string, op: string, key: Array, basedOn: *, set: Object, reason?: string}`.

### `mayEdit(spec, row, column, lockedWhy)`

Which columns of a row the reader may edit now: the write columns, none when the row is read only, never a masked cell.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `WriteSpec` |  |
| `row` | `Object` |  |
| `column` | `string` |  |
| `lockedWhy` | `?string` | the row's lock (403, 405), or null |

Returns `boolean`.

### `outcome(answer, error)`

What a host's answer or refusal means for the screen.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `*` | the write's answer ({change, state, message, version?}) or null |
| `error` | `*` | the DataError (status, error {code, message, fields, current}) or any error |

Returns `{kind: string, message: string, fields: Array&lt;{column: ?string, message: string}&gt;, current: ?{version: *, by: *, at: *}, retry: boolean}`: kind: queued, held, applied (the answer's states), refused, conflict (409), invalid (422), forbidden (403), unsupported (405), gone (404), failed; retry: the same change id may be sent again (the network failed, no answer was seen).

### `changedWords(current)`

Who changed a row and when, in a sentence: the words of a 409.

| Parameter | Type | Meaning |
|---|---|---|
| `current` | `?{version: *, by: *, at: *}` |  |

Returns `string`.

### class `PendingChanges`

The state of the changes a reader sent that wait for the table's patch: by row, until a patch names the row (or the row goes).

#### `new PendingChanges()`

Starts with nothing pending.

#### `PendingChanges.idFor(key, basedOn, set, reason)`

The id to send a change with: the one a failed try used when the same change is sent again, else a new one.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `Array` |  |
| `basedOn` | `*` |  |
| `set` | `Object` |  |
| `reason` | `?string` |  |

Returns `string`.

#### `PendingChanges.settled(key, basedOn, set, reason)`

A definitive answer was seen (not a network failure): the signature's id is not reused.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `Array` |  |
| `basedOn` | `*` |  |
| `set` | `Object` |  |
| `reason` | `?string` |  |

Returns `void`.

#### `PendingChanges.mark(rowId, p)`

Marks a row pending.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `p` | `{id: string, state: string, message: string, columns: string[]}` |  |

Returns `void`.

#### `PendingChanges.get(rowId)`

The row's pending change, if any.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |

Returns `?{id: string, state: string, message: string, columns: string[]}`.

#### `PendingChanges.arrived(rowId)`

The row's patch arrived (or the row left): the mark goes.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |

Returns `boolean`: whether there was a mark.

## drishti_live-edit.js

### class `LiveEdit`

The live edit of one grid.

#### `new LiveEdit(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | where the status, the reason and the record panel go |
| `o` | `Object` |  |
| `o.spec` | `Object` | the WriteSpec (writeSpec(schema)): required |
| `o.mode` | `('cells'\|'beside')` |  |
| `o.table` | `{write: function(Object): Promise&lt;Object&gt;}` | the live table (write answers {change, state, message}; a refusal rejects with status and error) |
| `o.idOf` | `function(Object): string` | the grid's row id of a row |
| `o.rowOf` | `function(string): ?Object` | the row held for an id |
| `o.drop` | `function(string): void` | takes a row away (it is gone: 404) |
| `[o.label]` | `function(string): string` | a column's label |
| `[o.grid]` | `function(): Object` | the grid (the cells mode's editors; the record panel's selection) |

#### `LiveEdit.column(col)`

Makes a column editable by its write rule (cells mode); other columns are returned as they are.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` | a grid column ({field, header, type, ...}) |

Returns `Object`.

#### `LiveEdit.gridOptions()`

The grid options of the edit: the propose hook and Tab to the next editable cell.

Returns `Object`.

#### `LiveEdit.may(row, column)`

Whether a cell of a row may be edited now: a write column, not masked, the row not read only and no change of its own waiting.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` |  |
| `column` | `string` |  |

Returns `boolean`.

#### `LiveEdit.propose(tx)`

The editing model's hook: a transaction's cells as one change per row, checked, then sent (or staged until the reason is given).

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{edits: Array&lt;{rowId: string, colId: string, field: string, value: *}&gt;}` |  |

Returns `Promise&lt;void&gt;`: rejects when a value breaks a rule.

#### `LiveEdit.send(j, reason)`

Sends one row's change and shows the answer.

| Parameter | Type | Meaning |
|---|---|---|
| `j` | `{rowId: string, set: Object, cols: Object}` |  |
| `reason` | `string` |  |

Returns `Promise&lt;Object&gt;`: the outcome (see outcome()).

#### `LiveEdit.patched(rowIds)`

A patch named rows (changed or gone): their pending marks go, and the panel notices a newer version.

| Parameter | Type | Meaning |
|---|---|---|
| `rowIds` | `string[]` |  |

Returns `void`.

#### `LiveEdit.reset()`

The rows were read again (a gap, a resync): nothing waits for a patch any more.

Returns `void`.

#### `LiveEdit.select(ids)`

The grid's selection changed: beside mode opens the record of the one row selected.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

#### `LiveEdit.destroy()`

Takes the edit down.

Returns `void`.

### class `LiveNotices`

The live panel's notices: the paused and stale banners from the table's schema, and "N new" when rows arrive while the page is scrolled down.

#### `new LiveNotices(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `Object` |  |
| `o.scroller` | `function(): ?Object` | the element the rows scroll in |

#### `LiveNotices.state(schema)`

Shows the table's state: paused (with the reason) or stale; nothing when it is up.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `?Object` | the table's schema document |

Returns `void`.

#### `LiveNotices.arrived(n, scrolled)`

Rows arrived above the page: counted while the page is scrolled down.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |
| `[scrolled]` | `number` | how far the page was scrolled before the rows arrived (default: now) |

Returns `void`.

#### `LiveNotices.destroy()`

Takes the notices away.

Returns `void`.

## Types of drishti-grid-live

### `WriteSpec` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `columns` | `Object&lt;string, {type: string, required: boolean, min: ?number, max: ?number, pattern: ?string, options: ?Array&lt;{value: *, label: string}&gt;}&gt;` |  |
| `reason` | `('none'\|'optional'\|'required')` |  |
| `key` | `string[]` | the key columns |
| `version` | `?string` | the row version column (null: the held changes' tray, `basedOn` is "held") |
| `decides` | `boolean` | the tray: the column `state` takes released or rejected |

### `LiveSetOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `spec` | `Object` | the declaration as GET /live describes it (id, title, kind, columns, groupBy, subtotals, sort, links, editable, readOnly, fields, approval, reason, tray) |
| `api` | `Object` | httpLiveApi's shape |
| `channel` | `{subscribe: function(Object): function(): void}` | handlers hello, rows, resync, stale ({staleSince: ms\|null}), gone, error |
| `[layout='wells']` | `('wells'\|'panel'\|'terminal')` |  |
| `[navigate]` | `function(string): void` | where Pivot › goes (default: the page's address is set) |
| `[hrefOf]` | `function({kind: string, id: string}): ?string` | the host's link hook: where a record of the declaration's kind opens (none: the record panel has no Open link) |
| `[copy]` | `function(string): Promise&lt;void&gt;` | the clipboard (default: navigator.clipboard) |
| `[snapshotRows=5000]` | `number` | the most rows held; a larger set is windowed |
| `[onChart]` | `function({title: string, columns: Object[], rows: Object[]}): void` | when given, a Chart button hands the rows held (as the columns draw them) to it |
| `[keyField]` | `string` | STATIC MODE: the field that names a row (default: its place) |
| `[rowActions]` | `Array&lt;{label: string, run: function(Object): void}&gt;` | buttons beside the open record's links (the page decides what they do; given the grid's row) |
| `[offset=0]` | `number` | the first row read (a page of a larger set: the page's rows tick, the rest of the set is not held) |
| `[rows]` | `Object[]` | STATIC MODE: plain rows (no api, no channel needed): a result without a record key (an SQL answer, a preview). The rows are not merged and not edited; the panel shows the row's JSON. The spec may be omitted (the columns come from the rows) or given as {title, columns}. |

### `LiveMessage` : `Object`

A feed message.

| Name | Type | Meaning |
|---|---|---|
| `type` | `('transaction'\|'dataChanged'\|'rows')` |  |
| `[add]` | `Object[]` |  |
| `[update]` | `Object[]` |  |
| `[remove]` | `Array&lt;string&gt;` |  |
| `[rows]` | `Object[]` |  |
| `[purge]` | `boolean` |  |
| `[keys]` | `string[]` |  |
| `[blocks]` | `number[]` |  |

### `LiveFeed` : `Object`

A feed: subscribe(onMessage) gives every message and returns the function that stops it.

| Name | Type | Meaning |
|---|---|---|
| `subscribe` | `function(function(LiveMessage): void): function(): void` |  |

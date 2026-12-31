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

# drishti-grid-model

The grid without a look: columns, the client-side and server-side row models, tree data, the pivot and its answer, the wells model, selection, virtual scrolling, keyboard navigation, the editing model, CSV and Excel export. It draws nothing and runs in Node and in a worker

Bundle `elements/drishti-grid-model/drishti_grid_model.js`, global `Drishti.elements.grid_model`, declarations `elements/drishti-grid-model/drishti-grid-model.d.ts`; layer 2, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 215,393 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-keys`](drishti-keys.md), [`drishti-values`](drishti-values.md) |
| Asks the registry for (needs) | `grid.export`, `grid.formula`, `grid.xlsx` |
| Provides | `grid.rowModel`: `client`, `server` |

## drishti_advanced-filter.js

### `parseAdvanced(text, columns)`

Reads the text of an advanced filter into its tree.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `columns` | `{all: function(): Object[]}` | the grid's columns (its ColumnModel) |

Returns `?Object`: the tree, or null for an empty text.

### `formatAdvanced(tree, columns)`

The text of an advanced filter's tree.

| Parameter | Type | Meaning |
|---|---|---|
| `tree` | `?Object` |  |
| `columns` | `{get: function(string): Object}` |  |

Returns `string`.

### `compileAdvanced(tree, columns, value)`

A test of a row from an advanced filter's tree.

| Parameter | Type | Meaning |
|---|---|---|
| `tree` | `?Object` |  |
| `columns` | `{get: function(string): Object}` |  |
| `value` | `function(Object, Object): *` | a row's value in a column |

Returns `?function(Object): boolean`: null for no tree.

## drishti_columns.js

### `ADDITIVE_FUNCS`

Aggregation functions the browser computes from members (never from other totals).

### `normalizeColumn(def, index)`

A column definition with every default filled in.

| Parameter | Type | Meaning |
|---|---|---|
| `def` | `ColumnDef` |  |
| `[index]` | `number` |  |

Returns `Object`.

### `flexWidths(list, available)`

The widths of the columns when some have a flex share: the fixed ones keep theirs, the rest of `available` is shared by flex within each column's minWidth and maxWidth (a column that hits its limit gives its surplus or shortfall to the others).

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;{col: Object, width: number}&gt;` | the shown columns with their widths |
| `available` | `number` | px |

Returns `number[]`: the widths, in order.

### `restrictedWords(col, what)`

What a restricted column is refused, in words: "Cannot sort by Notional: it is restricted for you (no entitlement to this desk)." The reason words are the host's (registerMaskReasons); a reason it did not register, or none, leaves the plain sentence.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` | a normalized column |
| `what` | `('sort'\|'filter'\|'group'\|'pivot'\|'value')` |  |

Returns `string`.

### `getValue(row, col)`

A column's value in a row.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` |  |
| `col` | `Object` | a normalized column |

Returns `*`.

### `formatValue(v, col, row)`

A value as the column shows it; a nested list or record as words (plain values joined, records counted, a record as JSON).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `col` | `Object` | a normalized column |
| `[row]` | `Object` |  |

Returns `string`.

### `nestedText(v)`

A nested value in one cell (a curve's points, a trade's legs): a list of plain values joined; a list of records counted (the record opens them whole); a record as JSON. Never "[object Object]". Every place that writes a nested value as one line of text uses this (the grid's cells, a live list's list columns, the record panel's plain lists, a chart of a list's rows).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object\|Array` |  |

Returns `string`.

### class `ColumnModel`

The columns of a grid: their order, widths, pinning and visibility, and the field list.

#### `new ColumnModel(defs)`

| Parameter | Type | Meaning |
|---|---|---|
| `defs` | `ColumnDef[]` |  |

#### `ColumnModel.setColumns(defs)`

Replaces every column.

| Parameter | Type | Meaning |
|---|---|---|
| `defs` | `ColumnDef[]` |  |

Returns `void`.

#### `ColumnModel.all()`

Every column, in order (hidden ones too).

Returns `Object[]`.

#### `ColumnModel.get(id)`

A column by id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`.

#### `ColumnModel.visible()`

The shown columns in display order: pinned left, the middle, pinned right.

Returns `Object[]`.

#### `ColumnModel.layout()`

Where each part of the shown columns sits: the pinned ones and the middle, each column's left edge within its part, and widths.

Returns `{left: Object[], center: Object[], right: Object[], centerOffsets: Float64Array, centerWidth: number, leftWidth: number, rightWidth: number}`.

#### `ColumnModel.setWidth(id, width)`

Sets a column's width, within its least and most.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `width` | `number` | px |

Returns `number`: the width set.

#### `ColumnModel.collapsibleGroups()`

The groups that can open and close: those with a column that says showWhen.

Returns `string[]`: the group names, in column order.

#### `ColumnModel.isGroupOpen(name)`

Whether a column group is open (a group nobody closed is open).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `boolean`.

#### `ColumnModel.setGroupOpen(name, open)`

Opens or closes a column group (E19): its 'open' columns show or go, its 'closed' columns the other way.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | the group's name (a column's group) |
| `[open]` | `boolean` | true to open, false to close; omitted: the other state |

Returns `void`.

#### `ColumnModel.getClosedGroups()`

The closed groups, to keep (state) or to give back.

Returns `string[]`.

#### `ColumnModel.setClosedGroups(names)`

Gives back the closed groups (every other column group is open).

| Parameter | Type | Meaning |
|---|---|---|
| `names` | `string[]` | the groups that are closed; every other is open |

Returns `void`.

#### `ColumnModel.setVisible(id, shown)`

Shows or hides a column.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `shown` | `boolean` |  |

Returns `void`.

#### `ColumnModel.pin(id, side)`

Pins a column left or right, or unpins it (null).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `side` | `('left'\|'right'\|null)` |  |

Returns `void`.

#### `ColumnModel.move(id, to)`

Moves a column to a place in the order of all columns.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `to` | `number` | the new index |

Returns `void`.

#### `ColumnModel.fields(search)`

The field list a person picks from to build a view: every column with what it can be used for, filtered by words (all of them, in the header, the id or the description; case and accents ignored), grouped columns kept together.

| Parameter | Type | Meaning |
|---|---|---|
| `[search]` | `string` |  |

Returns `Array&lt;{id: string, header: string, type: string, group: ?string, rowGroup: boolean, pivot: boolean, value: boolean, additive: boolean, description: string}&gt;`.

#### `ColumnModel.getState()`

The columns' state, to keep and give back (widths, order, pinning, visibility).

Returns `Array&lt;{id: string, width: number, pinned: ?string, hidden: boolean}&gt;`.

#### `ColumnModel.setState(state)`

Gives back a kept state (columns it does not name keep theirs, after the named ones).

| Parameter | Type | Meaning |
|---|---|---|
| `state` | `Array&lt;{id: string, width: number, pinned: ?string, hidden: boolean}&gt;` |  |

Returns `void`.

## drishti_aggregate.js

### `AGG_FUNCS`

The functions by name.

### `aggFunc(name)`

A function by its name (the server's: sum, count, count_distinct, avg ...; median and p0..p100 over the members; wavg with a weight column), or a registered one; null when the browser does not compute it.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?AggFunc`.

### `registerAggFunc(name, fn, o)`

Registers a host's own aggregation for client-side rows (a named aggregation a column asks for): it is given every member's value of a cell or total and answers the figure; the state is the list of values, so a total is still made from its own members, never from other cells' figures. A built-in name cannot be replaced. The name must be a plain word (it goes into a measure's text, name(FIELD)).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Array&lt;*&gt;): *` | the figure of the members' values |
| `[o]` | `{label: string, numeric: boolean}` |  |

Returns `AggFunc`.

### `unregisterAggFunc(name)`

Forgets a registered aggregation (a grid that registered it is gone).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `boolean`: whether it was registered.

### `aggregate(values, func)`

The aggregate of some values by a function (a one-off: a selection's figure, a group's, a chart's category). The mask is never summed: a masked member makes every numeric aggregation (sum, min, max, avg) masked, and a distinct count counts all masks as one value.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Iterable&lt;*&gt;` |  |
| `func` | `string` |  |

Returns `*`.

### `isMaskedValue(v)`

Whether a value is the Data Protocol's mask ({"$masked": true}): a value the reader may not see.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

## drishti_aggregate.js

### `parseMeasure(measure)`

A measure's text read: func(field), or count() for the members; null when it is not that simple form (var(99, 1d), ratio(...)).

| Parameter | Type | Meaning |
|---|---|---|
| `measure` | `string` | for example "sum(NOTIONAL_USD)" |

Returns `?{func: string, field: ?string}`.

### `isServerMeasure(measure, column)`

Whether a measure must be asked of the server for every cell and total: the browser does not compute its function, or its field is marked non-additive (VaR, ES, a ratio: their totals are never sums of the parts).

| Parameter | Type | Meaning |
|---|---|---|
| `measure` | `string` |  |
| `[column]` | `function(string): ?Object` | a field's column ({additive}) |

Returns `boolean`.

## drishti_pivot.js

### `SEP`

The unit separator joining a path's values in a key.

### `BLANK`

A blank member's text, as the server writes it.

### `memberText(v)`

A value as a member: text; null, missing and empty text are "(blank)"; whole numbers without ".0" (the server's and the console's).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

### `valueLabel(v)`

A value's label (its as, else the measure's text).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `PivotValue` |  |

Returns `string`.

### `normalizeView(view)`

A view with every default filled in, checked: rows and columns do not repeat a dimension, at least one value.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `PivotView` |  |

Returns `PivotView`.

### `serverRequest(view, o)`

The body of a server pivot request (POST /api/pivot/query on the console): {view} in the server's PivotView shape. Only the server's fields go (valueFilters are the browser's).

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `PivotView` |  |
| `[o]` | `{only: string[]}` | only: the labels of the values to ask (the non-additive ones a local pivot left) |

Returns `{view: Object}`.

### `memberFilters(model)`

Translates a grid filter model into the server's member filters ({in, notIn} per dimension); a filter the server cannot take (text contains, number ranges) is listed in `unsupported`, in words, never dropped silently.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object&lt;string, Object&gt;` | column id to a grid filter |

Returns `{filters: Object&lt;string, {in: string[], notIn: string[]}&gt;, unsupported: string[]}`.

### class `PivotState`

The open state of a pivot's nodes, rows and columns: which members are expanded (by path), what level every node is opened to, and the change of either; toView() puts it in a view. A collapsed column group shows only its total.

#### `new PivotState(view)`

| Parameter | Type | Meaning |
|---|---|---|
| `[view]` | `{expanded: Array, expandTo: Object}` | the state a view holds |

#### `PivotState.toPlain()`

The state as plain data, to cross a message to a worker (PivotState.fromPlain makes it again).

Returns `{expandTo: Object, open: Array, closed: Object}`.

#### `static PivotState.fromPlain(p)`

A state made again from toPlain's data.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` |  |

Returns `PivotState`.

#### `PivotState.isOpen(axis, path)`

Whether a node is open.

| Parameter | Type | Meaning |
|---|---|---|
| `axis` | `('rows'\|'columns')` |  |
| `path` | `string[]` | the node's member values from the top |

Returns `boolean`.

#### `PivotState.toggle(axis, pairs, open, by)`

Opens or closes a node.

| Parameter | Type | Meaning |
|---|---|---|
| `axis` | `('rows'\|'columns')` |  |
| `pairs` | `Array&lt;Array&lt;string&gt;&gt;` | the node's path as (dimension, value) pairs |
| `[open]` | `boolean` | default: the other state |
| `[by]` | `string` | expand by this dimension (expand by..., per member) |

Returns `boolean`: the new state.

#### `PivotState.expandToLevel(axis, level)`

Opens every node of an axis down to a level (1: only level one shown), forgetting single opens and closes on that axis.

| Parameter | Type | Meaning |
|---|---|---|
| `axis` | `('rows'\|'columns')` |  |
| `level` | `number` |  |

Returns `void`.

#### `PivotState.toView(known)`

The state in a view's terms (expanded, expandTo). A node closed below expandTo has no server form: the view opens to level one and names the open nodes it knows (from an answer's entries).

| Parameter | Type | Meaning |
|---|---|---|
| `[known]` | `{rows: Array, columns: Array}` | the entries of the last answer, to name the nodes expandTo opened |

Returns `{expanded: Array, expandTo: {rows: number, columns: number}}`.

### `pivotLocal(records, view, o)`

A pivot of rows the page holds, answered in the server's shape.

| Parameter | Type | Meaning |
|---|---|---|
| `records` | `Object[]` | the rows |
| `view` | `PivotView` |  |
| `[o]` | `Object` |  |
| `[o.value]` | `function(Object, string): *` | a record's value of a field (default: record[field]) |
| `[o.column]` | `function(string): ?Object` | a field's column, for its additive flag |
| `[o.state]` | `PivotState` | the open state (default: the view's) |

Returns `Object} {measures, rowDimensions, columnDimensions, rows, columns, cells, pending, computedBy: 'browser', notes`.

## drishti_pivot-order.js

### `sortPivotRows(answer, sort)`

Orders the rows of every level by the figure of one pivot column: sort = {dimension: {by: a measure's label, desc, column: a column entry's key}}. A dimension with no `column` (or by "label") is left as the answer has it (the view's own sort did it). A member with no figure goes last whichever way the order runs; an Others row stays last; the grand total rows stay where the answer put them.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` | a pivot answer (its rows changed in place) |
| `[sort]` | `Object&lt;string, {by: string, desc: boolean, column: string}&gt;` |  |

Returns `boolean`: whether an order was applied.

### `placeColumnTotals(answer, where)`

Puts the column totals (the total of an open column group, the grand total) before the members they total, or after (the answer's own way).

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` | a pivot answer (its columns changed in place) |
| `[where]` | `('before'\|'after')` |  |

Returns `boolean`: whether a column moved.

## drishti_pivot-answer.js

### `pivotApplyUpdates(answer, updates)`

Changes a local pivot's figures for rows that changed (pivotLocal's answer, in place): each changed row's old values out of every cell it is in, its new ones in, by difference: exact for sums, counts and averages. The other cases (a row moved to another member, a min or max, top N, value filters) answer false: compute the pivot again. Non-additive measures are untouched: ask the server again.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` | pivotLocal's answer |
| `updates` | `Array&lt;{old: Object, value: Object}&gt;` | each changed row before and after |

Returns `{applied: boolean, cells: string[]}`: applied false: compute again; cells: the keys of the cells whose figures changed.

### `mergeAnswer(local, server)`

Puts a server answer's figures into a local answer's pending cells, matched by coordinates; the cells the server did not answer keep their note. Returns how many figures came in.

| Parameter | Type | Meaning |
|---|---|---|
| `local` | `Object` | pivotLocal's answer (changed in place) |
| `server` | `Object` | the server's answer to serverRequest(view, {only: the pending labels}) |

Returns `number`.

### `applyValueFilters(answer, valueFilters)`

Hides the rows of a server answer whose members fail a value filter (with their children); the totals still include them and the answer's notes say so.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` | a server answer (changed in place) |
| `valueFilters` | `Array&lt;{dim: string, by: string, op: string, value: *, valueTo: *}&gt;` |  |

Returns `number`: how many rows were hidden.

### `resultColumns(answer, o)`

The grid's columns of a pivot answer: the row heading column, then one column per (column entry, value): a column member's figures, a collapsed group's total, the grand total; each with its heading path (the members from the top, then the value's label).

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` |  |
| `[o]` | `{hideTotals: boolean}` | hideTotals: leave out the subtotal and grand total columns |

Returns `Array&lt;{id: string, colKey: string, measure: string, headerPath: string[], kind: string, depth: number, server: boolean}&gt;`.

### `cellValue(answer, rowKey, colKey, measure)`

A cell's figure in an answer.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` |  |
| `rowKey` | `string` |  |
| `colKey` | `string` |  |
| `measure` | `string` | the value's label |

Returns `{value: *, note: ?string, members: number}`.

### `measureText(v, m)`

A server answer's figure as the pivot shows it, by the answer's own measure fields (it formats, never computes): a text answer (string_agg, the mode of names) as its text; percentages for a pct show-as; whole numbers for a rank, an ntile bucket and a measure whose unit is count; bn and m for large figures; two decimals otherwise. A grid takes it as its pivotFormat (answerFormat).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `[m]` | `{id: string, unit: ?string, showAs: ?string}` | the answer's measure |

Returns `string`.

### `answerFormat(m)`

The format of an answer's measure for GridOptions.pivotFormat: measureText bound to the measure.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `{id: string, unit: ?string, showAs: ?string}` |  |

Returns `function(*): string`.

### `answerScales(answer)`

Each measure's one unit over an answer (one number format per column: "74.63 m" beside "0.84 m"): drishti-core's columnScale of every cell's figure of the measure. A count, a percentage, a rank and a text answer keep their own forms (no scale).

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` | the server's answer ({measures, cells}) |

Returns `Object&lt;string, {unit: string, size: number}&gt;`: measure label to its scale.

## drishti_wells.js

### `WELLS`

The wells, in the ribbon's order.

### `VALUE_FUNCS`

The aggregations a value can take in the browser (a non-additive column's value is the server's measure).

### `FUNC_LABELS`

The functions in plain words, as the value pickers say them; a name not here reads as itself.

### `FUNC_ARGS`

The functions that take an argument after the field, and what it is: wavg a weight field, percentile a quantile.

### `funcLabel(name)`

A function's label in plain words.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

### class `WellsModel`

The wells of a pivot.

#### `new WellsModel(columns, initial)`

| Parameter | Type | Meaning |
|---|---|---|
| `columns` | `import('./drishti_columns.js').ColumnModel` |  |
| `[initial]` | `{rows: string[], columns: string[], values: WellValue[], filters: Array&lt;{colId: string, filter: Object}&gt;}` |  |

#### `WellsModel.setHierarchies(list)`

The source's hierarchies (the server's catalogue: {id, title, levels: [{field, label}]}); levels the grid has no column for are left out.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;Object&gt;` |  |

Returns `void`.

#### `WellsModel.hierarchyOf(colId)`

The hierarchy a field is a level of, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |

Returns `?Hierarchy`.

#### `WellsModel.segments(well)`

Rows or Columns as the line draws them: consecutive levels of one hierarchy as one item, each other field as its own.

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `('rows'\|'columns')` |  |

Returns `Array&lt;{hierarchy: ?Hierarchy, ids: string[], index: number}&gt;`: index: the first field's place in the well.

#### `WellsModel.stepHierarchy(well, id, dir)`

The level stepper of a hierarchy in a well: down (+1) adds its next level after its deepest one there (the first level when it is not there yet), up (−1) takes its deepest level away.

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `('rows'\|'columns')` |  |
| `id` | `string` | the hierarchy |
| `dir` | `number` | +1 or −1 |

Returns `{ok: boolean, why: ?string}`.

#### `WellsModel.setHierarchyLevels(well, id, levels)`

Puts exactly these levels of a hierarchy in a well (in the hierarchy's order), where its first level was (else at the end).

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `('rows'\|'columns')` |  |
| `id` | `string` | the hierarchy |
| `levels` | `string[]` | level field ids |

Returns `void`.

#### `WellsModel.funcs()`

The aggregations a value may take: the browser's (VALUE_FUNCS), then the server's own (GridOptions.serverFuncs).

Returns `Array&lt;{name: string, label: string, server: boolean}&gt;`.

#### `WellsModel.funcsFor(colId)`

The functions a value of a field may take, in plain words: the column's own list (funcs, the server's catalogue says which are valid for the field) or else the grid's (funcs()) by its type; a function that would mislead is shown off with the reason (a rate is never summed, a text is counted). A measure computed per cell (VaR, ES: a column with a server measure that is not additive) takes none.

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |

Returns `Array&lt;{name: string, label: string, server: boolean, disabled: boolean, why: ?string, arg: ?Object}&gt;`.

#### `WellsModel.funcLabel(name)`

An aggregation's label (Sum, Median), or its name when it is not known.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

#### `WellsModel.fieldList(search)`

The field list, searched (ColumnModel.fields), each field with the wells it is in and its hierarchy.

| Parameter | Type | Meaning |
|---|---|---|
| `[search]` | `string` |  |

Returns `Array&lt;Object&gt;`.

#### `WellsModel.has(well, colId)`

Whether a field is in a well.

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `string` |  |
| `colId` | `string` |  |

Returns `boolean`.

#### `WellsModel.canDrop(colId, well)`

Whether a field may be dropped in a well, and if not, why (in words).

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `well` | `string` |  |

Returns `{ok: boolean, why: ?string}`.

#### `WellsModel.drop(colId, well, index, value)`

Drops a field in a well at a place (moving it from Rows to Columns or back; a field may be a value and a filter as well, and a value several times with different functions).

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `well` | `string` |  |
| `[index]` | `number` | the place (default: the end) |
| `[value]` | `{agg: string, args: Array}` | a value's function and arguments (default: the column's) |

Returns `void`.

#### `WellsModel.remove(well, which)`

Takes a field out of a well (a value by its place, since a field may be a value twice).

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `string` |  |
| `which` | `(string\|number)` | the field, or a value's index |

Returns `void`.

#### `WellsModel.reorder(well, from, to)`

Moves an item within its well.

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `string` |  |
| `from` | `number` |  |
| `to` | `number` |  |

Returns `void`.

#### `WellsModel.setAggregation(index, func, args)`

Sets a value's function (and its arguments: wavg's weight field, percentile's q). A value computed per cell by the server (VaR, ES) keeps its measure whatever is asked, and says so; a function that is not valid for the field is refused with the reason.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` | the value's place |
| `func` | `string` |  |
| `[args]` | `Array&lt;(string\|number)&gt;` |  |

Returns `{ok: boolean, why: ?string}`.

#### `WellsModel.setFormula(index, formula, label)`

Makes a value a custom formula (Rachana, or a custom function's call: wret(RET, W)); the server checks it when it answers.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |
| `formula` | `string` |  |
| `[label]` | `string` |  |

Returns `{ok: boolean, why: ?string}`.

#### `WellsModel.setShowAs(index, showAs)`

Shows a value as (the server's show-as: pct-grand, pct-row, pct-column, pct-parent-row, rank, ntile:4, diff:1:&lt;dim&gt;, pct-change:1:&lt;dim&gt;), or as its figure (null).

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |
| `showAs` | `?string` |  |

Returns `void`.

#### `WellsModel.setFilter(colId, filter)`

Sets a filter field's member filter ({type: 'set', values} or {type: 'set', excluded}).

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `filter` | `?Object` |  |

Returns `void`.

#### `WellsModel.getState()`

The wells' state, to keep and give back.

Returns `{rows: string[], columns: string[], values: WellValue[], filters: Array&lt;{colId: string, filter: Object}&gt;}`.

#### `WellsModel.setState(s)`

Gives back a kept state.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `{rows: string[], columns: string[], values: WellValue[], filters: Array}` |  |

Returns `void`.

#### `WellsModel.measureOf(v)`

A value's measure text: the column's own server measure when it has one, a custom formula as written, else func(field[, args]).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `WellValue` |  |

Returns `string`.

#### `WellsModel.labelOf(v)`

A value's label when it has none of its own: the field's header, with its function in words unless a sum (PV, PV (median), PV (weighted average by NOTIONAL), PV (percentile 0.95)); a custom formula its text; a server measure its header.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `WellValue` |  |

Returns `string`.

#### `WellsModel.toView(extra)`

The pivot view the wells make (with the member filters of the Filters well and of any filter given).

| Parameter | Type | Meaning |
|---|---|---|
| `[extra]` | `Object` | more of the view (expanded, sort, top, subtotals, valueFilters, source) |

Returns `import('./drishti_pivot.js').PivotView`.

## drishti_row-model.js

### `ROW_MODEL_CAPABILITIES`

The capabilities every model states, in order.

### `ROW_MODEL_METHODS`

The methods every model has.

### `rowModelProblems(model)`

What a model lacks of the contract.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object` |  |

Returns `string[]`: words, empty when the model keeps the contract.

### `registerRowModel(name, spec)`

Registers a row model under a name (a second registration of the name replaces the first).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `spec` | `{create: function(Object, Object): Object, match: function(Object): boolean, priority: number, title: string}` | create(options, columns) makes the model; match(options) says this model is the one for those options (default: never, the option rowModel must name it); priority orders matches (higher first, default 0) |

Returns `void`.

### `unregisterRowModel(name)`

Removes a registered model.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `boolean`: whether it was registered.

### `rowModelNames()`

The registered models' names, highest priority first.

Returns `string[]`.

### `rowModelFor(o, columns)`

A grid's row model from its options: the one the option rowModel names ('client' plain rows, 'columnar' columns, 'server', 'window', or 'auto': autoRowModel decides), else the highest-priority registered model whose match(options) is true (server-side rows when there is a datasource, columnar rows when that model is loaded and the rows are not a tree, else plain rows). The model carries `choice` {requested, name, reason}.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | the grid's options (GridOptions) |
| `columns` | `import('./drishti_columns.js').ColumnModel` |  |

Returns `Object`: a row model.

### `autoRowModel(o)`

What the option rowModel 'auto' picks for these options, and why (the choice is visible: the grid model's rowModelChoice). Server rows when there is a datasource, plain rows when there are few rows or the text columns are mostly unique or the rows are a tree, columnar rows otherwise (and plain rows when the columnar model is not loaded).

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | the grid's options |

Returns `{name: string, reason: string}`.

### `AUTO_ROWS`

Rows under which the option rowModel 'auto' keeps plain rows (a grid's option autoRows changes it).

### `AUTO_UNIQUE`

The distinct share of a text column's values (in the first 1000 rows) above which the column is "mostly unique"; when more than half the text columns are, dictionary encoding repays little.

## drishti_client-rows.js

### class `ClientRowModel`

The client-side row model.

#### `new ClientRowModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{columns: import('./drishti_columns.js').ColumnModel, rows: Object[], getRowId: function(Object, number): string, clientAggregation: boolean, treeData: boolean, getTreePath: function(Object): string[], openLevels: number}` | clientAggregation false: no group figure is computed here, every one is left for the server (the console's policy); treeData: the rows make a tree by their paths (drishti_tree-data.js); openLevels: open groups and tree nodes down to this level |

#### `ClientRowModel.init()`

A model that holds its rows another way (the columnar model) sets what it needs here, before the first refresh.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | the options as given |

Returns `void`.

#### `ClientRowModel.rowOf(i)`

The row's data as the grid sees it: the object itself here (a view over column vectors in the columnar model).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` | the row's number in the data |

Returns `Object`.

#### `ClientRowModel.rowTest()`

The filter and the quick filter as one test of a row.

Returns `?function(Object): boolean`: null when every row passes.

#### `ClientRowModel.setAdvancedTest(test)`

The advanced filter's test of a row (E25), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `test` | `?function(Object): boolean` |  |

Returns `void`.

#### `ClientRowModel.matching()`

The numbers of the rows that pass the filters, in the data's order.

Returns `Uint32Array`.

#### `ClientRowModel.ensureRange()`

The rows of a range are in (they all are): the contract's ensureRange.

Returns `Promise&lt;void&gt;`.

#### `ClientRowModel.setGrouping(s)`

Groups by the columns of a grouping state (the contract's setGrouping; the client model has no values or pivot of its own).

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `{rowGroupCols: string[]}` |  |

Returns `void`.

#### `ClientRowModel.setRows(rows)`

Replaces every row.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `void`.

#### `ClientRowModel.changesOf(before, after)`

A row's changed cells: column id to the old and new value and the way a number moved (for a cell's flash).

| Parameter | Type | Meaning |
|---|---|---|
| `before` | `Object` |  |
| `after` | `Object` |  |

Returns `Object&lt;string, {old: *, value: *, dir: ?string}&gt;`.

#### `ClientRowModel.applyTransaction(t)`

Adds, updates (by id) and removes (by id) rows. Updates alone are applied in place: a row whose sort or filter values changed is taken out of the order and merged back where it now belongs (ties keep the rows' order, so the order is stable), and the figures of its groups follow by difference (sums and counts) or from their members (the others); adds and removes refresh the whole view.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `{add: Object[], update: Object[], remove: Array&lt;(Object\|string)&gt;}` |  |

Returns `{added: number, updated: number, removed: number, changes: Array&lt;{id: string, cells: Object}&gt;, staleGroups: string[][]}`.

#### `ClientRowModel.setGroupServerValues(path, values)`

Puts the server's figures of a group in (its non-additive columns: VaR, ES): they are no longer waiting.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string[]` | the group's members from the top |
| `values` | `Object&lt;string, *&gt;` | column id to the server's figure |

Returns `boolean`: whether the group exists.

#### `ClientRowModel.serverGroupColumns()`

The groups and the columns whose figures the server gives (non-additive, or every one when clientAggregation is off).

Returns `Array&lt;{path: string[], columns: string[]}&gt;`.

#### `ClientRowModel.setSortModel(m)`

Sorts by a sort model.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Array&lt;{colId: string, sort: string}&gt;` |  |

Returns `void`.

#### `ClientRowModel.setFilterModel(m)`

Filters by a filter model (column id to its filter).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object&lt;string, Object&gt;` |  |

Returns `void`.

#### `ClientRowModel.setQuickFilter(q)`

Filters by words across the shown columns.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

#### `ClientRowModel.setGroupBy(colIds)`

Groups rows by columns (outermost first); [] for none.

| Parameter | Type | Meaning |
|---|---|---|
| `colIds` | `string[]` |  |

Returns `void`.

#### `ClientRowModel.setExpanded(path, open)`

Opens or closes a group.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string[]` | its members from the top |
| `[open]` | `boolean` | default: the other state |

Returns `void`.

#### `ClientRowModel.isExpanded(path)`

Whether a group is open.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string[]` |  |

Returns `boolean`.

#### `ClientRowModel.expandToLevel(level)`

Opens every group down to a level (0: all closed; Infinity: all open).

| Parameter | Type | Meaning |
|---|---|---|
| `level` | `number` |  |

Returns `void`.

#### `ClientRowModel.refresh(reason)`

Filters, sorts, groups and flattens again.

| Parameter | Type | Meaning |
|---|---|---|
| `[reason]` | `string` |  |

Returns `void`.

#### `ClientRowModel.setGroupFooters(on)`

Shows or hides the footers of the open groups.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

#### `ClientRowModel.getOpen()`

The open state of the groups, to keep: the level opened by default and the groups that differ from it.

Returns `{level: (number\|string), toggled: string[][]}`: level 'all' for every group open.

#### `ClientRowModel.setOpen(o)`

Gives back a kept open state (getOpen's).

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{level: (number\|string), toggled: string[][]}` |  |

Returns `void`.

#### `ClientRowModel.rowCount()`

How many rows are displayed (groups and the rows of open groups).

Returns `number`.

#### `ClientRowModel.filteredCount()`

How many data rows pass the filters.

Returns `number`.

#### `ClientRowModel.rowAt(i)`

The row at a display index.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `?DisplayRow`.

#### `ClientRowModel.indexOfId(id)`

The display index of a row id (-1 when it is filtered out or in a closed group).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `number`.

#### `ClientRowModel.getRowById(id)`

A row's data by its id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`.

#### `ClientRowModel.filteredRows()`

The rows passing the filters, in order (for export and selection of all).

Returns `Object[]`.

#### `ClientRowModel.rowsForServer()`

The rows that pass the filters, as plain objects of their own fields: what a host's function (the server's pivot) is handed.

Returns `Object[]`.

#### `ClientRowModel.members(colId, limit)`

The distinct members of a column among all rows (for a member filter's list), sorted, blanks last, with counts.

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `[limit=10000]` | `number` |  |

Returns `Array&lt;{value: *, text: string, count: number}&gt;`.

## drishti_server-rows.js

### class `ServerRowModel`

The server-side row model.

#### `new ServerRowModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{datasource: Datasource, blockSize: number, maxBlocks: number, getRowId: function(Object, number, string[]): string, treeData: boolean, hasChildren: function(Object): boolean, getTreeKey: function(Object): string, openLevels: number}` | blockSize default 100; maxBlocks default 50 (5,000 rows held); treeData: the server answers a tree one level at a time, hasChildren(row) says a row is a node that opens, getTreeKey(row) its key at its level (the tree column shows it); openLevels: nodes (or row groups) open down to this level as they load (-1: all; default 0) |

#### `ServerRowModel.indexOfId(id)`

The display index of a row id among the rows held now (-1 when it is not loaded, filtered out or in a closed group; the source is not asked).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `number`.

#### `ServerRowModel.setSortModel(m)`

Sorts by a sort model: what is in flight is aborted, the blocks asked again.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Array` |  |

Returns `void`.

#### `ServerRowModel.setFilterModel(m)`

Filters by a filter model: what is in flight is aborted, the blocks asked again.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |

Returns `void`.

#### `ServerRowModel.setQuickFilter(q)`

Filters by words (the server decides where it looks).

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

#### `ServerRowModel.setGrouping(s)`

Sets the row groups, values and pivot the requests carry.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `{rowGroupCols: string[], valueCols: Array, pivotCols: string[], pivotMode: boolean}` |  |

Returns `void`.

#### `ServerRowModel.setExpanded(keys, open)`

Opens or closes a group row (its level loads when it comes into view).

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` | the group's members from the top |
| `[open]` | `boolean` |  |

Returns `void`.

#### `ServerRowModel.expandToLevel(level)`

Opens every group or tree node down to a level as it loads (0: all closed; 99 or Infinity: all), forgetting single opens and closes. A level is asked of the server only when its rows come into view.

| Parameter | Type | Meaning |
|---|---|---|
| `level` | `number` |  |

Returns `void`.

#### `ServerRowModel.refresh(o)`

Drops cached blocks and asks again: every level, or one level and those under it.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{keys: string[], purge: boolean}` | keys: the level; purge default true (forget the row count too) |

Returns `void`.

#### `ServerRowModel.invalidateBlock(keys, block)`

Forgets one block (its rows are asked again when they are in view); the row count is kept.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` | the level's group keys ([] for the top) |
| `block` | `number` |  |

Returns `boolean`: whether the block was held.

#### `ServerRowModel.purge()`

Forgets everything held (blocks, counts, open groups' levels kept open) and aborts what is in flight: the next draw asks again.

Returns `void`.

#### `ServerRowModel.dataChanged(notice)`

A server's "data changed" notice (drishti-data's live feed): {purge: true} forgets everything; {keys} a level (and those under it); {keys, blocks} only those blocks; {rows: [ids]} the blocks holding those rows. The rows on screen are asked again at the next draw.

| Parameter | Type | Meaning |
|---|---|---|
| `notice` | `{purge: boolean, keys: string[], blocks: number[], rows: string[]}` |  |

Returns `string`: what was done: purge, level, blocks, rows or nothing.

#### `ServerRowModel.childKeys(lv, r)`

The keys of the node or group a loaded row opens, or null when it opens nothing (a leaf).

| Parameter | Type | Meaning |
|---|---|---|
| `lv` | `Level` | the row's level |
| `r` | `Object` | the row |

Returns `?string[]`.

#### `ServerRowModel.rowCount()`

How many rows are displayed (an estimate while a level's count is not known).

Returns `number`.

#### `ServerRowModel.rowAt(i)`

The row at a display index: the data when its block is in, else a placeholder ({loading: true}); asks for the block.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `?Object} {kind: 'group'\|'leaf'\|'loading', id, depth, row, keys, expanded, loading`: ; tree data adds tree: true, treeKey (the row's key at its level) and path (a node's keys from the top); a node is a group that is also a row (its id is the row's).

#### `ServerRowModel.ensureRange(first, last)`

Asks for the blocks of a range of display rows (a renderer calls it with the viewport's rows).

| Parameter | Type | Meaning |
|---|---|---|
| `first` | `number` |  |
| `last` | `number` | inclusive |

Returns `Promise&lt;void&gt;`: when those blocks are in (or failed).

#### `ServerRowModel.ensureBlock(levelKey, block)`

Loads one block of a level (once; a block in flight is shared).

| Parameter | Type | Meaning |
|---|---|---|
| `levelKey` | `string` | the level's group keys joined |
| `block` | `number` |  |

Returns `Promise&lt;void&gt;`.

#### `ServerRowModel.cacheStats()`

How many blocks are held, and how many are being asked for.

Returns `{blocks: number, inFlight: number}`.

### `memoryDatasource(rows, o)`

A data source over rows held in memory (tests, demos, and a page that wants the server-side model's paging over local data): sorts, filters and groups as a server would, with an optional delay. With getTreePath it answers tree data a level at a time, as a server would: a request with treeData and groupKeys [k1..kn] gets the children of that node, each the row whose path ends there (or, for a node no row names, {[keyField]: key}) with treeGroup (it has children), treeKey (its key) and childCount; use hasChildren: (r) =&gt; r.treeGroup and getTreeKey: (r) =&gt; r.treeKey.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `[o]` | `{delay: number, columns: import('./drishti_columns.js').ColumnModel, getTreePath: function(Object): string[], keyField: string}` |  |

Returns `Datasource & {calls: BlockRequest[]}`.

## drishti_viewport.js

### `MAX_SCROLL_HEIGHT`

The tallest scrolled height used (px); Firefox's limit is near 17.9 million.

### `columnAt(offsets, x)`

The first index whose left edge is past x (binary search of the edges, offsets[0] = 0, offsets[n] = the total).

| Parameter | Type | Meaning |
|---|---|---|
| `offsets` | `(Float64Array\|number[])` | n + 1 edges |
| `x` | `number` |  |

Returns `number`: the column holding x.

### class `Viewport`

The scroll arithmetic of a grid's body.

#### `new Viewport(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{rowHeight: number, height: number, width: number, overscanRows: number, overscanColumns: number, maxScrollHeight: number}` | rowHeight default 28 (the design's densities pass theirs), overscan: rows and columns drawn beyond the view (default 6 and 2) |

#### `Viewport.setExtra(index, px)`

Makes a row taller than the rest by px (a list cell expanded in place); 0 gives it the usual height back. Virtual scrolling stays exact: the rows' tops, the scrolled height and the rows in view all count the extra.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |
| `px` | `number` |  |

Returns `boolean`: whether anything changed.

#### `Viewport.clearExtras()`

Every row has the usual height again.

Returns `boolean`: whether any was taller.

#### `Viewport.extra(index)`

The px a row is taller than the usual height.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |

Returns `number`.

#### `Viewport.heightOf(index)`

The height of a row (px).

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |

Returns `number`.

#### `Viewport.rowTop(index)`

The real top of a row (px from the first row's top).

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |

Returns `number`.

#### `Viewport.indexAt(y)`

The row holding a real offset (px from the first row's top), clamped to the rows.

| Parameter | Type | Meaning |
|---|---|---|
| `y` | `number` |  |

Returns `number`.

#### `Viewport.resize(width, height)`

Sets the size of the view (px).

| Parameter | Type | Meaning |
|---|---|---|
| `width` | `number` |  |
| `height` | `number` |  |

Returns `void`.

#### `Viewport.setRowCount(n)`

Sets how many rows there are.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `void`.

#### `Viewport.contentHeight()`

The real height of every row (px).

Returns `number`.

#### `Viewport.scrollHeight()`

The height the scroller is given (the real one, capped).

Returns `number`.

#### `Viewport.maxScrollTop()`

The largest scroll position.

Returns `number`: px.

#### `Viewport.scrollTo(top, left)`

Scrolls (clamped).

| Parameter | Type | Meaning |
|---|---|---|
| `top` | `number` |  |
| `[left]` | `number` |  |

Returns `void`.

#### `Viewport.rows()`

The rows to draw now: first to last (inclusive, overscan included), and where the first goes (px from the scroller's top).

Returns `{first: number, last: number, offset: number, firstVisible: number, lastVisible: number}`.

#### `Viewport.scrollToRow(index)`

The scrollTop that shows a row (the least scroll that brings it into view; null when it is in view already).

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |

Returns `?number`.

#### `Viewport.columns(offsets, pinnedWidth)`

The middle columns to draw for the scroll position, given their edges (ColumnModel.layout().centerOffsets) and the room the pinned columns take.

| Parameter | Type | Meaning |
|---|---|---|
| `offsets` | `(Float64Array\|number[])` |  |
| `[pinnedWidth=0]` | `number` |  |

Returns `{first: number, last: number}`: inclusive; last &lt; first when there are none.

## drishti_selection.js

### class `SelectionModel`

Rows and cell ranges selected.

#### `new SelectionModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{mode: ('single'\|'multiple'\|'none')}` | row selection mode (default multiple) |

#### `SelectionModel.clickRow(index, idAt, mods)`

A click on a row: alone it selects only that row; ctrl toggles it; shift selects the run from the anchor.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` | the display index |
| `idAt` | `function(number): ?string` | the id of a display index (null for a group or a placeholder) |
| `[mods]` | `{ctrl: boolean, shift: boolean}` |  |

Returns `void`.

#### `SelectionModel.selectAll(ids)`

Selects every given id (the filtered rows'), or clears.

| Parameter | Type | Meaning |
|---|---|---|
| `[ids]` | `Iterable&lt;string&gt;` | none: clear |

Returns `void`.

#### `SelectionModel.isSelected(id)`

Whether a row is selected.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

#### `SelectionModel.selectedIds()`

The selected ids, in the order they were selected.

Returns `string[]`.

#### `SelectionModel.startRange(row, col, mods)`

Starts a cell range at a cell (ctrl: as another range, else replacing).

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `number` |  |
| `col` | `number` |  |
| `[mods]` | `{ctrl: boolean}` |  |

Returns `void`.

#### `SelectionModel.extendRange(row, col)`

Stretches the last range from its anchor to a cell (a drag, or Shift+click, or Shift+arrows).

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `number` |  |
| `col` | `number` |  |

Returns `void`.

#### `SelectionModel.clearRanges()`

Forgets every range.

Returns `void`.

#### `SelectionModel.inRange(row, col)`

Whether a cell is in a range.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `number` |  |
| `col` | `number` |  |

Returns `boolean`.

### `rangeStats(ranges, valueAt, columnAt)`

The figures of the selected cells for the status line: how many cells, how many numbers, and their sum, average, min and max. When a number comes from a non-additive column (VaR, ES, a ratio) the sum and average are not given (null) and `warning` says why, in words.

| Parameter | Type | Meaning |
|---|---|---|
| `ranges` | `CellRange[]` |  |
| `valueAt` | `function(number, number): *` | the raw value at (display row, shown column) |
| `columnAt` | `function(number): {header: string, additive: boolean}` | the shown column at an index |

Returns `{cells: number, count: number, sum: ?number, avg: ?number, min: ?number, max: ?number, nonAdditive: string[], warning: ?string}`.

### `toTsv(grid)`

Cells as TSV, Excel's paste format: rows by line, cells by tab; a cell with a tab, a line break or a quote is quoted ("" for a quote).

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Array&lt;Array&lt;*&gt;&gt;` | rows of cells (already the text to copy) |

Returns `string`.

### `rangeCells(ranges, textAt, o)`

The cells of the ranges as rows of text (each range's rows under the previous), for a copy.

| Parameter | Type | Meaning |
|---|---|---|
| `ranges` | `CellRange[]` |  |
| `textAt` | `function(number, number): string` | the copied text at (display row, shown column): raw by default for numbers |
| `[o]` | `{headers: function(number): string}` | headers: a first line of the columns' headings |

Returns `Array&lt;Array&lt;string&gt;&gt;`.

## drishti_keyboard.js

### class `GridNavigator`

The focused cell and the keys' meaning.

#### `new GridNavigator(grid)`

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `{rowCount: function(): number, columnCount: function(): number, pageSize: function(): number, isGroup: function(number): boolean, isExpanded: function(number): boolean, explain: boolean}` |  |

#### `GridNavigator.setFocus(row, col)`

Puts the focus on a cell (clamped), or nowhere (null).

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `?number` |  |
| `[col]` | `number` |  |

Returns `?{row: number, col: number}`.

#### `GridNavigator.handleKey(e)`

What a key does.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `{key: string, ctrlKey: boolean, metaKey: boolean, shiftKey: boolean, altKey: boolean}` |  |

Returns `KeyResult`.

#### `static GridNavigator.help()`

The keys as words for a help line ("Arrows: move · Shift+Arrows: select a range · ..."), the same in every layout.

Returns `Array&lt;{keys: string, does: string}&gt;`.

### `keyLabel(e)`

The name of a key press as the help line writes it (drishti-core's keyName).

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `KeyboardEvent` |  |

Returns `string`.

## drishti_grid.js

### class `GridModel`

The grid model.

#### `new GridModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `GridOptions` |  |

#### `GridModel.rowCount()`

How many rows are shown (groups and pivot rows included).

Returns `number`.

#### `GridModel.rowAt(i)`

The row at a display index: a leaf or group of the row model, or a pivot entry ({kind: 'pivot', entry}).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `?Object`.

#### `GridModel.shownColumns()`

The shown columns: in grid mode the visible columns (pinned first); in pivot mode the row heading column, then the pivot's result columns (one per column member, total and value).

Returns `Object[]`.

#### `GridModel.cellValue(r, c)`

A cell's raw value (a group's figure; a pivot cell's figure).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` | display row |
| `c` | `number` | shown column |

Returns `*`.

#### `GridModel.cellText(r, c)`

A cell's text as shown (formatted; a group's first cell its member and count; a pending figure "…").

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `string`.

#### `GridModel.setSortModel(model)`

Sorts by a sort model.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Array&lt;{colId: string, sort: string}&gt;` |  |

Returns `void`.

#### `GridModel.allowed(what, list, idOf)`

What a restricted column is refused: the entries of a sort, filter or group request that name one are dropped, and one `refused` event says so in words ({what, columns, words}); a call that names nothing restricted passes unchanged.

| Parameter | Type | Meaning |
|---|---|---|
| `what` | `('sort'\|'filter'\|'group')` |  |
| `list` | `Array` | the request's entries |
| `idOf` | `function(*): string` | the entry's column id |

Returns `Array`: the entries left.

#### `GridModel.refuse(what, cols)`

A restricted column asked to sort, filter or group: refused, in words, on the `refused` event (the view says it).

| Parameter | Type | Meaning |
|---|---|---|
| `what` | `('sort'\|'filter'\|'group')` |  |
| `cols` | `Object\|Object[]` | the normalized column or columns |

Returns `void`.

#### `GridModel.toggleSort(colId, multi)`

A header click: none, ascending, descending (Shift: adds to the sort).

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `[multi]` | `boolean` |  |

Returns `Array&lt;{colId: string, sort: string}&gt;`: the new model.

#### `GridModel.setFilterModel(model)`

Filters by a filter model.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object&lt;string, Object&gt;` |  |

Returns `void`.

#### `GridModel.setQuickFilter(q)`

Filters by words across the shown columns.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

#### `GridModel.setAdvancedFilter(input)`

Sets the advanced filter (E25): a condition over several columns with AND, OR and NOT, as text (`Desk = 'RATES' AND (Qty &gt; 5 OR Qty &lt; -5)`) or a tree ({join, conditions} / {not, condition} / {column, op, value}); null or an empty text clears it. It narrows the rows beside the column filters.

| Parameter | Type | Meaning |
|---|---|---|
| `input` | `(string\|Object\|null)` |  |

Returns `{ok: boolean, error: ?string, text: string}`: a text that is not a filter changes nothing and says why.

#### `GridModel.getAdvancedFilter()`

The advanced filter's tree (a copy), or null.

Returns `?Object`.

#### `GridModel.advancedText()`

The advanced filter as text ('' for none).

Returns `string`.

#### `GridModel.findCells(text, limit)`

The cells of the rows shown whose text has the words (case and accents ignored), in reading order: what a find in the grid walks.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[limit=100000]` | `number` |  |

Returns `Array&lt;{row: number, col: number}&gt;`.

#### `GridModel.followFilters(bus, o)`

Follows a filter bar (drishti-inputs) or any page part that emits the filter model on a bus under the topic 'ui.filter.&lt;channel&gt;': each payload's filters on this grid's columns (by id or field) become its filter model, and its quick filter the grid's; filters on fields this grid has not are left out.

| Parameter | Type | Meaning |
|---|---|---|
| `bus` | `EventBus` | drishti-core's bus (the page's shared bus, or the filter bar's) |
| `[o]` | `{channel: string, source: string}` | channel default 'default' (the filter channel's name, not the topic); source: follow only the bar of this id; also coordinator (a drishti-linked LinkCoordinator, heard instead of the bus) |

Returns `function(): void`: stops following.

#### `GridModel.setRowGroups(colIds)`

Groups rows (grid mode).

| Parameter | Type | Meaning |
|---|---|---|
| `colIds` | `string[]` |  |

Returns `void`.

#### `GridModel.toggleRow(r, open)`

Opens or closes the group at a display row (a row group or a pivot row).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `[open]` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

#### `GridModel.idAt(r)`

The id of a display row: a leaf's id, a pivot row's (pivot:&lt;kind&gt;:&lt;key&gt;, so the rows of a pivot may be selected too); null for a group, a pivot's heading line or a placeholder.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |

Returns `?string`.

#### `GridModel.detailEnabled()`

Whether the grid has master-detail rows (GridOptions.detail).

Returns `boolean`.

#### `GridModel.key(e)`

A key press on the grid: moves the focus, changes the selection and runs the action the layout needs no part in layout does (copy text to the clipboard, start an edit, show an Explain).

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `KeyboardEvent` |  |

Returns `{handled: boolean, action: ?string, focus: ?Object, copy: ?string}`.

#### `GridModel.edgeOf(r, c, dr, dc)`

Where Ctrl+Arrow goes from a cell, in the direction (dr, dc), as a spreadsheet does: from a filled cell with a filled neighbour to the last filled cell of the run; otherwise to the next filled cell; otherwise to the edge of the grid.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `dr` | `number` | -1, 0 or 1 |
| `dc` | `number` | -1, 0 or 1 |

Returns `{row: number, col: number}`.

#### `GridModel.selectColumn(c, mods)`

Selects a whole column as a cell range (every row, the shown column c); Ctrl adds it to the ranges already selected.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `number` |  |
| `[mods]` | `{ctrl: boolean}` |  |

Returns `?CellRange`.

#### `GridModel.selectRowCells(r, mods)`

Selects a whole row as a cell range (every shown column of the display row r); Ctrl adds it. It is the cells, not the row's selection by id.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `[mods]` | `{ctrl: boolean}` |  |

Returns `?CellRange`.

#### `GridModel.selectRange(r1, c1, r2, c2, mods)`

Selects a rectangle of cells (display rows by shown columns), clamped to the grid; Ctrl adds it to the ranges already selected. The focus goes to its first cell and rangeAnchor to its first corner, so Shift+arrows stretch it.

| Parameter | Type | Meaning |
|---|---|---|
| `r1` | `number` |  |
| `c1` | `number` |  |
| `r2` | `number` |  |
| `c2` | `number` |  |
| `[mods]` | `{ctrl: boolean}` |  |

Returns `?CellRange`: the range as selected.

#### `GridModel.getRanges()`

The cell ranges selected, as copies ({r1, c1, r2, c2}, display rows by shown columns).

Returns `CellRange[]`.

#### `GridModel.selectAll()`

Selects every row that passes the filters (client-side), or clears.

Returns `void`.

#### `GridModel.copyBlock(o)`

The cells to copy as rows of text: the ranges (each under the previous), else the focused cell; numbers raw, so Excel reads them as numbers; a masked cell as its mask words (never the value); the grid's clipboard.processCellForClipboard may change each text.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{headers: boolean}` |  |

Returns `string[][]`.

#### `GridModel.copy(o)`

The selected cells as TSV (the ranges, else the focused cell): numbers raw, so Excel reads them as numbers.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{headers: boolean}` |  |

Returns `string`.

#### `GridModel.rangeStats()`

The figures of the selected range for the status line (count, sum, average, min, max; a non-additive column warns instead of summing).

Returns `Object`.

#### `GridModel.cellContext(r, c)`

A cell's context for Explain: the row (or a pivot cell's coordinates), the column or measure, the value, and whether the figure is additive.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `?GridCellContext`.

#### `GridModel.explain(r, c)`

Explains a cell through the grid's Explain hook (rejects when the grid has none).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `Promise&lt;*&gt;`.

#### `GridModel.on(name, fn)`

Listens to a typed event (GRID_EVENTS) or to changed.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object, string): void` |  |

Returns `function(): void`: stops listening.

#### `GridModel.setEventTarget(el)`

The element the grid's events are dispatched on as DOM CustomEvents (drishti:cell-clicked ...): the web component's host.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `?EventTarget` |  |

Returns `void`.

#### `GridModel.cellClicked(r, c, mods)`

A click on a cell (a layout calls it): focus, the range, the row's selection, and cellClicked.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `[mods]` | `{ctrl: boolean, shift: boolean}` |  |

Returns `void`.

#### `GridModel.cellDoubleClicked(r, c)`

A double click on a cell: cellDoubleClicked (a layout starts an edit or opens a group).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `void`.

#### `GridModel.setCellValue(r, c, value)`

An edit: a leaf's value of an editable column set, validated, as an edit transaction (rows updated by id, cellValueChanged and editTransaction told, kept for undo); the write-back hook, when there is one, hears it.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `value` | `*` |  |

Returns `boolean`: whether the value was set (false: the cell may not be edited, or the value is not valid).

#### `GridModel.applyChanges(changes)`

Adds, changes and removes rows by id at once (rows held in the page); the rowsChanged event says what changed, cell by cell.

| Parameter | Type | Meaning |
|---|---|---|
| `changes` | `{add: Object[], update: Object[], remove: string[]}` |  |

Returns `{added: number, updated: number, removed: number, changes: Array}`.

#### `GridModel.queueChanges(changes)`

Gathers changes with the others of the next few milliseconds and applies them together: a live feed's thousands of updates a second become one refresh.

| Parameter | Type | Meaning |
|---|---|---|
| `changes` | `{add: Object[], update: Object[], remove: string[]}` |  |

Returns `Promise&lt;Object&gt;`: what the batch changed.

#### `GridModel.flushTransactions()`

Applies the gathered changes now.

Returns `?Object`.

#### `GridModel.flashOf(rowId, colId)`

A cell's flash after a live change: up, down or null.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `colId` | `string` |  |

Returns `?string`.

#### `GridModel.connectLive(feed)`

Connects a live feed (drishti_live.js: Server-Sent Events, a WebSocket, or drishti-data's live sources).

| Parameter | Type | Meaning |
|---|---|---|
| `feed` | `{subscribe: function(function(Object): void): function(): void}` |  |

Returns `function(): void`: disconnects.

### `createGridModel(o)`

A new grid model.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `GridOptions` |  |

Returns `GridModel`.

```js
const g = createGridModel({columns: [{field: 'DESK'}, {field: 'PNL', type: 'number', format: 'amount0'}], rows: data});
```

## drishti_grid-model-base.js

### `LAYOUTS`

The layouts a grid is drawn in (the visual shell; the model is the same).

### `DENSITIES`

The densities, with their row heights in px.

### `XLSX_TYPE`

The media type of an Excel workbook (the file the grid's exports hand out).

### `placeGrandRow(answer, where)`

Puts a pivot answer's grand total row where a view asks (its pivotOptions' grandTotalAt): 'top', 'bottom', or 'none' (left out); anything else keeps the answer's own place (with the subtotals: below them at the bottom, above them at the top).

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `?Object` | a pivot answer (its rows changed in place) |
| `[where]` | `('top'\|'bottom'\|'none')` |  |

Returns `void`.

### class `GridModelBase`

The pivot, the export and the kept state of a grid model; GridModel adds the rest (rows, columns, selection, keys, editing).

#### `GridModelBase.setPivotMode(on)`

Turns pivot mode on or off; on, the wells' view is computed (or asked).

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

#### `GridModelBase.setPivotOptions(extra)`

Sets the view's other parts (sort per level, top N, subtotals above or below, value filters, source, provider options).

| Parameter | Type | Meaning |
|---|---|---|
| `extra` | `Object` |  |

Returns `Promise&lt;void&gt;`.

#### `GridModelBase.pivotView()`

The pivot view now: the wells, the grid's member filters, the open state and the options.

Returns `Object`.

#### `GridModelBase.runPivot()`

Computes the pivot: in the browser for client-side rows (the non-additive measures then asked of the server, when serverPivot is given), else asked of the server. A value filter is applied either way.

Returns `Promise&lt;void&gt;`.

#### `GridModelBase.showAnswer(answer, o)`

Shows a pivot answer the host fetched itself (a progressive answer's first, approximate one; a live patch; an answer a page holds), in the server's PivotAnswer shape. A request in flight is left alone when `o.keepAsking` (a progressive answer's exact one follows). With `o.patched` only figures moved: they flash, the open state and the columns stay.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` |  |
| `[o]` | `{patched: boolean, keepAsking: boolean}` |  |

Returns `void`.

#### `GridModelBase.setOpenState(view)`

Sets the pivot's open state from a view (its expanded nodes and expandTo), without computing: a saved view given back.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `{expanded: Array, expandTo: Object}` |  |

Returns `void`.

#### `GridModelBase.togglePivotNode(axis, path, open)`

Opens or closes a pivot row or column group, and computes again.

| Parameter | Type | Meaning |
|---|---|---|
| `axis` | `('rows'\|'columns')` |  |
| `path` | `Array&lt;Array&lt;string&gt;&gt;` | the node's (dimension, value) pairs |
| `[open]` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

#### `GridModelBase.expandPivotTo(axis, level)`

Opens every pivot node of an axis to a level.

| Parameter | Type | Meaning |
|---|---|---|
| `axis` | `('rows'\|'columns')` |  |
| `level` | `number` |  |

Returns `Promise&lt;void&gt;`.

#### `GridModelBase.dataChanged(notice)`

A server's "data changed" notice: server-side rows are asked again (all, a level, blocks, or the blocks holding some rows); a server pivot is computed again.

| Parameter | Type | Meaning |
|---|---|---|
| `notice` | `{purge: boolean, keys: string[], blocks: number[], rows: string[]}` |  |

Returns `string`: what was done.

#### `GridModelBase.applyPivotUpdates(pairs)`

Changes the local pivot's figures for changed rows by difference (false: compute it again).

| Parameter | Type | Meaning |
|---|---|---|
| `pairs` | `Array&lt;{old: Object, value: Object}&gt;` |  |

Returns `boolean`.

#### `GridModelBase.refreshServerMeasures()`

Asks the server again for the pivot's non-additive measures (every cell), and puts the figures in.

Returns `Promise&lt;number&gt;`: how many figures came in.

#### `GridModelBase.toTable()`

The grid as shown, as a table to export: shown columns; in grid mode every filtered row (or the groups and their rows), in pivot mode the pivot's rows, with outline levels.

Returns `import('./drishti_export.js').ExportTable`.

#### `GridModelBase.exportCsv(o)`

CSV text of the grid as shown.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{formatted: boolean}` |  |

Returns `string`.

#### `GridModelBase.exportXlsx(o)`

An Excel workbook of the grid as shown. The first writer (one sheet, stored) of the lazy part drishti-grid-xlsx, loaded on first use.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{sheetName: string}` |  |

Returns `Promise&lt;Uint8Array&gt;`.

#### `GridModelBase.exportWorkbook(o)`

A workbook of the grid as shown, with the second writer (the lazy part drishti-grid-export, loaded on first use): the grid's own sheet with its styles, a title, merged group headings, formulas, a totals row, list validation and deflate, and any more sheets.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{sheetName: string, title: string, groups: Array, totals: (boolean\|Object), more: Array&lt;Object&gt;, deflate: boolean, borders: boolean}` | `more` are further ExportTables (each with a name) written after the grid's sheet; `deflate` (default true) compresses |

Returns `Promise&lt;Uint8Array&gt;`.

#### `GridModelBase.exportPdf(o)`

The grid as shown as a PDF (the lazy part drishti-grid-export, loaded on first use): paper, orientation, margins, fit to the page's width or a scale, the heading row on every page, a title, a header and a footer with {page} {pages} {title} {date}.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{paper: string, orientation: string, margins: (number\|Object), fit: (string\|number), fontSize: number, repeatHeader: boolean, gridlines: boolean, title: string, header: Object, footer: Object, zebra: boolean, dir: string}` |  |

Returns `Promise&lt;Uint8Array&gt;`.

#### `GridModelBase.printLayout(o)`

The page layout a print or PDF of the grid would have: {pages, scale, widths, ...} (drishti-grid-export's layout).

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `Object` | as exportPdf |

Returns `Promise&lt;Object&gt;`.

#### `GridModelBase.printGrid(o)`

The print document of the grid as shown (an HTML document with @page, a repeated heading row and rows that do not split), or, with `dialog`, the browser's print dialog.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `Object` | as exportPdf; dialog: true prints it |

Returns `Promise&lt;(string\|{pages: number})&gt;`.

#### `GridModelBase.exportCsvWith(o)`

CSV of the grid as shown, with the options of drishti-grid-export (separator, quote all, line ending, decimal comma, no heading).

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `Object` | see toCsvWith |

Returns `Promise&lt;string&gt;`.

#### `GridModelBase.exportOnServer(hook, o)`

The file the host's server makes of what the grid shows (every row, not the rows in the page): the hook gets the state and the shown columns.

| Parameter | Type | Meaning |
|---|---|---|
| `hook` | `function(Object): *` |  |
| `[o]` | `{format: ('xlsx'\|'csv'), sheetName: string}` |  |

Returns `Promise&lt;(string\|Uint8Array\|Blob)&gt;`.

#### `GridModelBase.setDensity(d)`

Sets the density (the row height follows).

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `('comfortable'\|'compact'\|'terminal')` |  |

Returns `void`.

#### `GridModelBase.setRowHeight(px)`

Sets a row height of any size (16 to 160 px) in place of the density's, or null to go back to the density's (grid parity E38).

| Parameter | Type | Meaning |
|---|---|---|
| `px` | `?number` |  |

Returns `void`.

#### `GridModelBase.setTheme(params)`

Sets theme parameters of this grid only (see THEME_PARAMETERS): the ones given change, a value of null or '' clears one. Throws on a problem.

| Parameter | Type | Meaning |
|---|---|---|
| `params` | `Object&lt;string, (string\|number\|null)&gt;` |  |

Returns `void`.

#### `GridModelBase.setLayout(l)`

Sets the layout's name (the shell draws it; nothing in the model changes).

| Parameter | Type | Meaning |
|---|---|---|
| `l` | `('wells'\|'panel'\|'terminal')` |  |

Returns `void`.

#### `GridModelBase.aggregateOver(colId, func, scope)`

One figure of a column over some of the rows the grid holds, computed from those rows' own values (never from other figures): the rows that pass the filters (the default) or the selected rows. A weighted average takes the column's aggWeight. Rows the browser does not hold (a server model) give null.

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `[func]` | `string` | a function of drishti-values (default: the column's own agg) |
| `[scope]` | `('filtered'\|'selected')` |  |

Returns `*`: the figure, or null when the browser holds no rows or does not compute the function.

#### `GridModelBase.getState()`

Everything a person set, to keep with a view or a link: columns, sort, filters, wells, pivot mode and open state, layout, density.

Returns `Object`.

#### `GridModelBase.setState(s)`

Gives back a kept state.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `Object` |  |

Returns `Promise&lt;void&gt;`.

#### `GridModelBase.headWidth()`

The pivot's row-header column wide enough for its labels (indented by depth), 220 px at least and 460 at most: full row labels (POS-BOOK-RATES-3~CORP-BOND-ALLY-4.25-2031), a longer one ends with … and its full path in its tooltip.

Returns `number`: px.

## drishti_grid-live.js

### `GRID_EVENTS`

Every event a grid emits, by name.

### `domEventName(name)`

The DOM name of a grid event: "drishti:" and the name in kebab case (cellClicked: drishti:cell-clicked).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

### class `GridLive`

The live side of a grid model: its events, transactions, batching, flashes, the feed and the server's totals.

#### `new GridLive(grid, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` | the GridModel |
| `[o]` | `{asyncWaitMs: number, flashMs: number, serverDebounceMs: number, now: function(): number}` | asyncWaitMs default 50; flashMs default 1000 (how long a change is a flash); serverDebounceMs default 250 (updates gathered before the server is asked again) |

#### `GridLive.emit(name, detail)`

Emits a typed event on the bus and, when there is one, on the grid's element.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of GRID_EVENTS |
| `[detail]` | `Object` |  |

Returns `void`.

#### `GridLive.apply(tx)`

Applies a transaction now and tells everyone (rowsChanged, with every changed cell).

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{add: Object[], update: Object[], remove: string[]}` |  |

Returns `{added: number, updated: number, removed: number, changes: RowChange[]}`.

#### `GridLive.applyAsync(tx)`

Queues a transaction to apply with the others that arrive within asyncWaitMs (one refresh for many updates; a row's last update wins; adds and removes keep their order).

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{add: Object[], update: Object[], remove: string[]}` |  |

Returns `Promise&lt;Object&gt;`: the batch's result, when applied.

#### `GridLive.flush()`

Applies the queued transactions now as one.

Returns `?Object`: the batch's result (null when nothing was queued).

#### `GridLive.flashOf(rowId, colId)`

A cell's flash: up or down while the change is younger than flashMs, else null.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `colId` | `string` |  |

Returns `?string`.

#### `GridLive.askServer()`

Asks the server now for the non-additive figures that went stale (group totals through serverGroupTotals; a pivot's through serverPivot).

Returns `Promise&lt;void&gt;`.

#### `GridLive.connect(feed)`

Connects a live feed (drishti_live.js): transactions are batched into the rows in the page, dataChanged notices refresh server-side rows, a rows message replaces every row.

| Parameter | Type | Meaning |
|---|---|---|
| `feed` | `{subscribe: function(function(Object): void): function(): void}` |  |

Returns `function(): void`: disconnects.

## drishti_renamed.js

### `RENAMED`

Every earlier spelling: old, new, kind, since, removed and (for a changed shape) convert.

### `rulesFromMap(map)`

A class rule map ({className: rule}) as the list form [{when: rule, class: className}].

| Parameter | Type | Meaning |
|---|---|---|
| `map` | `Object&lt;string, (Function\|import('./drishti_grid-look.js').DataRule)&gt;` |  |

Returns `Array&lt;{when: (Function\|import('./drishti_grid-look.js').DataRule), class: string}&gt;`.

### `renamedColumn(def, quiet)`

A column definition with its earlier spellings moved to the new names (the same object when it has none).

| Parameter | Type | Meaning |
|---|---|---|
| `def` | `Object` |  |
| `[quiet]` | `boolean` | true: move without the console line (keys of an older ViewModel contract) |

Returns `Object`.

### `renamedOptions(o, quiet)`

The grid's options (the model's and the view's) with their earlier spellings moved to the new names (the same object when it has none). Also the pivot options (`pivotOptions`), whose `grandTotalAt` is the view option's.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` |  |
| `[quiet]` | `boolean` | true: move without the console line (keys of an older ViewModel contract) |

Returns `Object`.

### `renamedValue(v)`

A wells value ({colId, agg}) with its earlier spelling of the function moved (a saved view written before 5.0.0).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` |  |

Returns `Object`.

### `renamedEvent(name)`

The event's name now: an earlier spelling is said once and answered with its new name.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

### `earlierEvent(name)`

The earlier name of an event (its DOM event is sent under that name too until the removal), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | the new name |

Returns `?string`.

### `renamedMethod(old)`

Says once that an earlier method name was called, with its new name and removal from the table.

| Parameter | Type | Meaning |
|---|---|---|
| `old` | `string` | the earlier name of a GridModel or Grid method (a row of kind method) |

Returns `string`: the new name.

## drishti_grid-edit.js

### `EDITORS`

The editors a column may name; a column without one gets its type's. 'code' is a formula: drishti-inputs' one-line CodeEditor (the column's codeMode, default Rachana, and its complete hook) when that library is on the page, else text.

### `editorOf(col)`

A column's editor: its editor, else checkbox for a boolean, date for a date, number for a number, select when it has options, text.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` | a normalized column |

Returns `string`.

### `parseCellText(col, text, o)`

Text read as a column's value: {value} or {error} in words.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` |  |
| `text` | `string` |  |
| `[o]` | `{locale: string}` |  |

Returns `{value: *, error: ?string}`.

### `validateCell(col, v, row)`

A value's problem in words for a column, or null: required, min, max, maxLength, options, and the column's validate(value, row) (which answers a message, true or null for fine, false for "is not valid").

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` |  |
| `v` | `*` |  |
| `row` | `Object` | the row as it would be |

Returns `?string`.

### `parseTsv(text)`

Tab-separated text (what Excel and the grid copy) as rows of cells: quoted cells may hold tabs, new lines and doubled quotes; a final line break is not an empty row.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string[][]`.

### class `GridEditing`

The editing of a grid model: what may change, transactions, undo and redo, paste, write-back and four eyes.

#### `new GridEditing(grid, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` | the GridModel |
| `[o]` | `{writeBack: function(EditTransaction): Promise&lt;{status: string, proposalId: string, message: string}&gt;, fourEyes: boolean, locale: string, undoLimit: number}` | writeBack: the server hears each transaction (applied, refused, or proposed); fourEyes: every transaction is a proposal until resolveProposal; undoLimit default 100 |

#### `GridEditing.setMark(rowId, colId, mark, note)`

A cell's mark and its words (a live edit's states); a cell with a pending mark is not edited again until it is cleared.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `colId` | `string` |  |
| `mark` | `?string` | sending, queued, held, applied, staged, invalid (null clears) |
| `[note]` | `string` |  |

Returns `void`.

#### `GridEditing.noteOf(rowId, colId)`

A cell's words for its mark, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `colId` | `string` |  |

Returns `?string`.

#### `GridEditing.canEdit(r, c)`

Whether a shown cell may be edited.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `boolean`.

#### `GridEditing.markOf(rowId, colId)`

A cell's mark: edited (changed here), proposed (waiting for a second person), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `colId` | `string` |  |

Returns `?string`.

#### `GridEditing.plan(cells)`

The edits of shown cells as a transaction's cells, validated: {edits, problems}.

| Parameter | Type | Meaning |
|---|---|---|
| `cells` | `Array&lt;{r: number, c: number, value: *}&gt;` |  |

Returns `{edits: CellEdit[], problems: Array&lt;{r: number, c: number, message: string}&gt;}`.

#### `GridEditing.commit(cells, source)`

Applies cell edits as one transaction (validated first: any problem refuses them all), tells the write-back hook.

| Parameter | Type | Meaning |
|---|---|---|
| `cells` | `Array&lt;{r: number, c: number, value: *}&gt;` |  |
| `[source='edit']` | `string` |  |

Returns `Promise&lt;EditTransaction&gt;`: rejects with .problems when a cell is not valid, or the server's refusal.

#### `GridEditing.apply(edits, source)`

Applies prepared edits (by row and column id) as one transaction.

| Parameter | Type | Meaning |
|---|---|---|
| `edits` | `CellEdit[]` |  |
| `source` | `string` |  |

Returns `Promise&lt;EditTransaction&gt;`.

#### `GridEditing.isBatch()`

Whether edits are kept as unsaved changes until commitBatch (the option editing.batch).

Returns `boolean`.

#### `GridEditing.batchEdits(rowIds)`

The unsaved changes: one per cell, from what it held to what it holds now.

| Parameter | Type | Meaning |
|---|---|---|
| `[rowIds]` | `string[]` | only these rows |

Returns `CellEdit[]`.

#### `GridEditing.dirtyRows()`

The rows with unsaved changes.

Returns `string[]`.

#### `GridEditing.batchProblems(rowIds)`

What is wrong with the unsaved changes, in words: {rowId, colId, field, message} per cell the column's rules refuse in its row as it is now.

| Parameter | Type | Meaning |
|---|---|---|
| `[rowIds]` | `string[]` |  |

Returns `Array&lt;{rowId: *, colId: string, field: string, message: string}&gt;`.

#### `GridEditing.commitBatch(rowIds)`

Sends the unsaved changes as one transaction (source batch) to the write-back hook, validated first: a problem sends nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `[rowIds]` | `string[]` | only these rows (one row's changes: a row save) |

Returns `Promise&lt;EditTransaction&gt;`: rejects with .problems, or the server's refusal (the old values come back).

#### `GridEditing.discardBatch(rowIds)`

Puts the old values back and forgets the unsaved changes.

| Parameter | Type | Meaning |
|---|---|---|
| `[rowIds]` | `string[]` | only these rows |

Returns `number`: how many cells went back.

#### `GridEditing.undo()`

Takes the last transaction back (a new transaction, source undo).

Returns `Promise&lt;?EditTransaction&gt;`.

#### `GridEditing.redo()`

Does the last undone transaction again.

Returns `Promise&lt;?EditTransaction&gt;`.

#### `GridEditing.history()`

Whether there is something to undo and to redo.

Returns `{undo: number, redo: number}`.

#### `GridEditing.resolveProposal(proposalId, decision)`

A four-eyes proposal decided: approved keeps the values (marked edited), rejected puts the old ones back.

| Parameter | Type | Meaning |
|---|---|---|
| `proposalId` | `string` |  |
| `decision` | `('approved'\|'rejected')` |  |

Returns `boolean`: whether there was such a proposal.

#### `GridEditing.paste(text, at)`

Pasted text (tab-separated) from a cell down and right; one value over a larger range fills it. Cells that cannot be edited are skipped; values that do not read or are not valid are left out and listed. One transaction.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `at` | `{r: number, c: number, r2: number, c2: number}` | the focus or the range (r2, c2: its far corner) |

Returns `Promise&lt;{transaction: ?EditTransaction, pasted: number, skipped: number, problems: Array&lt;{r: number, c: number, message: string}&gt;}&gt;`.

#### `GridEditing.pasteBlock(grid, at)`

A block of cell text (rows of cells, as read from tab-separated text or an HTML table) pasted from a cell down and right; a block smaller than the range is repeated over it. Several ranges: the block lands in each, a cell once. The grid's clipboard.processCellFromClipboard may change each text. Cells that cannot be edited are skipped; values that do not read or are not valid are left out and listed. One transaction.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `string[][]` |  |
| `at` | `Object` | one range {r, c, r2, c2} (its first cell and far corner) or an array of them |

Returns `Promise&lt;Object&gt;} {transaction, pasted, skipped, problems`.

#### `GridEditing.clear(range)`

Empties the editable cells of a range (Delete); a required cell is left as it is and listed.

| Parameter | Type | Meaning |
|---|---|---|
| `range` | `{r1: number, c1: number, r2: number, c2: number}` |  |

Returns `Promise&lt;{transaction: ?EditTransaction, problems: Array}&gt;`.

#### `GridEditing.clearRanges(ranges, source)`

Empties the editable cells of several ranges as one transaction (a cut: the copy is made first, by the view); a required cell is left as it is and listed.

| Parameter | Type | Meaning |
|---|---|---|
| `ranges` | `Object[]` | {r1, c1, r2, c2} each |
| `[source]` | `string` | the transaction's source (default clear) |

Returns `Promise&lt;Object&gt;} {transaction, problems`.

## drishti_grid-look.js

### `THEME_PARAMETERS`

The theme parameters of a grid and the CSS custom property each one sets on that grid's element only (no other grid, no page).

### `ROW_HEIGHT_MIN`

The smallest row height (px) a grid takes.

### `ROW_HEIGHT_MAX`

The largest row height (px) a grid takes.

### `CLASS_RULE_OPS`

The comparisons a class rule written as data uses.

### `themeProblems(params)`

The parameters of a theme that are not valid, in words (none: an empty list). A value is a plain length or colour (letters, digits, #, %, ., commas, brackets; no url, no expression, no variable that is not a Drishti token).

| Parameter | Type | Meaning |
|---|---|---|
| `params` | `Object&lt;string, string\|number&gt;` |  |

Returns `string[]`.

### `themeStyle(params)`

The style of a theme: custom property to value, for the parameters that are set (a cleared one is left out). Throws on a problem.

| Parameter | Type | Meaning |
|---|---|---|
| `params` | `Object&lt;string, string\|number&gt;` |  |

Returns `Object&lt;string, string&gt;`.

### `rowHeightOf(px)`

A row height in pixels (a whole number, 16 to 160), or null for the density's own.

| Parameter | Type | Meaning |
|---|---|---|
| `px` | `number\|null\|undefined` |  |

Returns `?number`.

### `compileRule(rule, cell)`

One class rule written as data: `{field, op, value}` (a row rule names a field; a cell rule leaves it out and tests the cell's own value), a list of them (all must hold), or `{any: [rules]}`; a function is kept as it is (value or row, and the row).

| Parameter | Type | Meaning |
|---|---|---|
| `rule` | `(Function\|DataRule)` |  |
| `cell` | `boolean` | true for a cell rule (the value is the cell's) |

Returns `function(*, Object, number): boolean`.

### `classesFor(rules, value, row, index, cell)`

The class names whose rule holds for a row or a cell. `rules` is a list of `{when, class}`, the form of a cell's `cellRules` and of a grid's `rowRules` (a class name of letters, digits, - and _ only; the others are dropped); a map `{className: rule}` is read as the same list. A rule that throws does not hold.

| Parameter | Type | Meaning |
|---|---|---|
| `rules` | `(Array&lt;{when: (Function\|DataRule), class: string}&gt;\|Object&lt;string, (Function\|DataRule)&gt;)` |  |
| `value` | `*` | the cell's value (a row rule: the row) |
| `row` | `Object` |  |
| `index` | `number` | the row's place |
| `[cell=false]` | `boolean` |  |

Returns `string`.

## Types of drishti-grid-model

### `DisplayRow` : `Object`

A row as the grid sees it at a display index.

| Name | Type | Meaning |
|---|---|---|
| `kind` | `('leaf'\|'group'\|'footer')` | a footer is the row closing an open group (the option groupFooters): the group's own figures, nothing new summed |
| `id` | `string` | the row's id (a group's: "group:" and its path) |
| `depth` | `number` | 0 for a row without groups; a group's level from 0; a leaf under groups: the number of groups |
| `row` | `?Object` | the data (leaves) |
| `[index]` | `number` | the row's number in the data |
| `[field]` | `string` | a group's column |
| `[value]` | `*` | a group's member |
| `[path]` | `string[]` | a group's members from the top |
| `[count]` | `number` | a group's rows |
| `[expanded]` | `boolean` |  |
| `[aggregates]` | `Object&lt;string, *&gt;` | a group's figures by column id |
| `[pendingServer]` | `string[]` | a group's non-additive columns, left for the server |

### `ColumnDef` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[id]` | `string` | the column's id (default: field) |
| `[field]` | `string` | the row's property |
| `[header]` | `string` | the heading (default: the field) |
| `[type='text']` | `('text'\|'number'\|'date'\|'boolean')` |  |
| `[format]` | `(string\|Object\|function(*, Object): string)` | a named format (amount0, pct2, compact, dmy), number options, or a function |
| `[formula]` | `string` | a calculated column (E39): spreadsheet-style arithmetic over the row's other columns, e.g. "NOTIONAL * RATE / 10000" (drishti-grid-formula); read only, a number unless the column has a type; no pricing, only the values the grid was supplied |
| `[valueGetter]` | `function(Object): *` | the value from the row (default: row[field]) |
| `[comparator]` | `function(*, *): number` | the order of two values |
| `[width=120]` | `number` |  |
| `[minWidth=40]` | `number` |  |
| `[maxWidth]` | `number` |  |
| `[pinned]` | `('left'\|'right'\|null)` |  |
| `[hidden=false]` | `boolean` |  |
| `[sortable=true]` | `boolean` |  |
| `[filterable=true]` | `boolean` |  |
| `[resizable=true]` | `boolean` |  |
| `[editable=false]` | `(boolean\|function(Object, {rowId: string, colId: string, field: string, value: *}): boolean)` | a person may change its values (setCellValue); a function is the rule per row (and says which cell) |
| `[editor]` | `('text'\|'number'\|'date'\|'select'\|'checkbox'\|'code'\|'largeText'\|'datetime'\|string)` | the cell editor (default: by type); 'code' is a one-line formula, 'largeText' several lines, 'datetime' a date and a time; any other name is a host editor, registered in the grid's `editors` option |
| `[loadOptions]` | `function(Object): (Array\|Promise&lt;Array&gt;)` | a select's options asked of the host when the editor opens (the row is given): the search then runs over what came back |
| `[codeMode='rachana']` | `string` | the code editor's mode (rachana, yaml, python, text) for editor 'code' |
| `[complete]` | `function(Object): (Array\|Promise&lt;Array&gt;)` | the code editor's completion hook for editor 'code' (drishti-inputs' CodeEditor) |
| `[agg]` | `string` | how the column's figures combine in a group or a total: sum, count, min, max, avg, first, last, distinct, median, p0..p100, wavg, or the name of a server measure |
| `[aggWeight]` | `string` | the column of the weights when agg is wavg (a weighted average: without it the figure is the server's) |
| `[additive]` | `boolean` | whether its figures may be summed: false for VaR, ES, ratios (a total is asked of the server); default: true for numbers |
| `[aggregate]` | `string` | 'server': the same as additive false |
| `[measure]` | `string` | the server's measure text when it is not func(field) (var(99, 1d)) |
| `[canGroup]` | `boolean` | the reader may group the rows by it (default: yes for text and date columns) |
| `[canPivot]` | `boolean` | the reader may spread it across the columns of a pivot (default: yes for text and date columns) |
| `[canAggregate]` | `boolean` | the reader may put it in the values well and combine its figures (default: yes for numbers) |
| `[group]` | `string` | a heading above several columns |
| `[showWhen]` | `('open'\|'closed')` | for a column under a group heading: 'open' draws it only while the group is open, 'closed' only while the group is closed (a summary column); without it the column is always drawn. A group holding such a column has an open and close toggle |
| `[colSpan]` | `(number\|Function\|{when: (import('./drishti_grid-look.js').DataRule\|Function), span: number})` | the columns a cell takes (itself and those after it in its pane, left or centre; the ones it covers are not drawn): a number, a function of the record and its place, or data {when: rule, span: n} |
| `[movable=true]` | `boolean` | false: its heading cannot be dragged (headingDrag) |
| `[fixedPlace=false]` | `boolean` | the column keeps its place: its heading cannot be dragged, pinned or unpinned, and no other heading can be dropped on the far side of it (headingDrag) |
| `[fixedPin=false]` | `boolean` | the column keeps its pin (left, right or none) and can only be moved within its own pane (headingDrag) |
| `[tooltip]` | `(string\|function(*, Object): ?string)` | the words a cell shows on hover or focus (a function of the value and the row), as a tooltip |
| `[tooltipField]` | `string` | a field of the row whose value is the cell's tooltip |
| `[headerTooltip]` | `string` | the words the heading shows on hover |
| `[rowSpan]` | `(number\|Function\|{when: (import('./drishti_grid-look.js').DataRule\|Function), span: number})` | the rows a cell takes (itself and those after it in the same column; the cells it covers are hidden): a number, a function of the record and its place, or data {when: rule, span: n}; the rows keep one height (the lazy part drishti-grid-tools) |
| `[description]` | `string` | words for the field list |
| `[role]` | `('field'\|'measure')` | the field pickers' group: a field to group or filter by, or a measure (default: a column with a server measure that cannot group rows is a measure) |
| `[folder]` | `string` | its display folder in the pickers and the Fields pane (VaR, Contribution, Limits) |
| `[listHidden=false]` | `boolean` | listed under "More fields" (a hierarchy's level column, the long tail), still usable |
| `[funcs]` | `string[]` | the functions valid for a value of it (the server's catalogue: sum, count, count_distinct, avg, wavg, min, max, median, percentile, var_samp, stddev_samp, a custom function's name); default: the grid's by its type |
| `[perCell]` | `boolean` | its figure is computed per cell by the server (VaR, ES): it takes no function |
| `[unit]` | `string` | money, rate, pct, count: a rate or a percentage is never summed |
| `[cellClass]` | `(string\|function(*, Object): (string\|string[]))` | classes on a row's cell (letters, digits, - and _ only; others are dropped): a name, or a function of the value and the row |
| `[cellRules]` | `Array&lt;{when: (Function\|import('./drishti_grid-look.js').DataRule), class: string}&gt;` | classes a cell takes when its rule holds, in order: `when` is a function of the value and the row, or a data rule ({op, value}; {field, op, value} tests another field of the row; a list means all of them, {any: [...]} one of them, {not: rule} the opposite); `class` is the class name |
| `[cellStyle]` | `(Object\|function(*, Object): Object)` | a row's cell's style, limited to colour, background, font weight and style, text alignment and decoration (anything else is dropped): an object, or a function of the value and the row |
| `[link]` | `(string\|function(Object): string)` | a leaf's text as a link: an address with {FIELD} replaced by the row's value (encoded), or a function of the row (only http, https, mailto and relative addresses are drawn as links; others stay text); opens in the same page |
| `[chips]` | `Object&lt;string, string&gt;` | a leaf's text as a chip, its tone by value ({OPEN: 'good', LATE: 'bad'}: good, warn, bad or info) |
| `[flex]` | `number` | a share of the width the other columns leave (a column with flex 2 takes twice what flex 1 takes), within its minWidth and maxWidth; the grid's own width follows its element. A person who drags its edge gives it a width of its own. |
| `[wrap=false]` | `boolean` | its text wraps and the row grows to fit it (measured as rows are drawn; a long table stays virtual) |
| `[restricted=false]` | `(boolean\|string)` | the reader may not see this column (true, or the reason word the host registered): it is never sorted, filtered, grouped, pivoted or summed, and a try is refused in words (restrictedWords); its cells are the restricted chip |
| `[system=false]` | `boolean` | a column the grid adds itself (a group column): never in the field list |
| `[cellRenderer]` | `function({value: *, text: string, row: Object, doc: Document}): (Node\|string\|null)` | a leaf's cell content drawn by the host (a link, a button); null keeps the formatted text. Copy, export and sort still use the value and its text. |
| `[headerRenderer]` | `function({column: Object, label: string, sort: (string\|null), doc: Document}): (Node\|string\|null)` | a leaf heading's label drawn by the host (a component, an icon with the words): it is drawn in the place of the label, inside the heading, which keeps its sort mark, menu button and resize edge; sort is 'asc', 'desc' or null; null keeps the label. The heading is drawn again when the columns, the sort or the width change. Its accessible name stays the label (the menu button and exports use it), so give the drawing the same words. |

### `CellEdit` : `Object`

One cell's change.

| Name | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `colId` | `string` |  |
| `field` | `string` |  |
| `old` | `*` |  |
| `value` | `*` |  |

### `EditTransaction` : `Object`

An edit transaction.

| Name | Type | Meaning |
|---|---|---|
| `id` | `number` |  |
| `source` | `('edit'\|'paste'\|'clear'\|'undo'\|'redo'\|'api')` |  |
| `edits` | `CellEdit[]` |  |
| `status` | `('applied'\|'proposed'\|'refused'\|'pending')` |  |
| `proposalId` | `?string` | the four-eyes proposal, when one was made |

### `RowChange` : `Object`

A row's update as the grid tells it: the row's id and each changed cell's old and new value and direction.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `cells` | `Object&lt;string, {old: *, value: *, dir: ?string}&gt;` |  |

### `DataRule` : `({field?: string, op: ('eq'\|'ne'\|'gt'\|'ge'\|'lt'\|'le'\|'in'\|'between'\|'empty'\|'filled'), value?: ((string\|number\|boolean\|null)\|Array&lt;(string\|number\|boolean\|null)&gt;)}\|DataRule[]\|{any: DataRule[]}\|{not: DataRule})`

A rule written as data (what compileRule reads): `{field, op, value}` (a row rule names a field; a cell rule leaves it out and tests the cell's own value; in takes a list, between two ends), a list of rules (all must hold), `{any: [rules]}` or `{not: rule}`.

### `GridCellContext` : `Object`

A cell's context (cellContext): what Explain, the rows behind a cell and their events carry. Every key is optional and the object stays open (a host may add its own); the keys named here are typed.

| Name | Type | Meaning |
|---|---|---|
| `[row]` | `number` | the row in the view |
| `[col]` | `number` | the column in the view |
| `[columnId]` | `string` | the column's id |
| `[header]` | `string` | the column's header |
| `[value]` | `*` | the cell's value |
| `[text]` | `string` | the cell's text as shown |
| `[additive]` | `boolean` | whether the figure adds up |
| `[kind]` | `*` | the row's kind: 'pivot', 'group' or 'leaf' |
| `[coords]` | `Object&lt;string, string&gt;` | a pivot cell: its coordinates, field to member |
| `[path]` | `string[]` | a group row: the members of its path, as text (a number or a blank member as the grid shows it) |
| `[measure]` | `*` | a pivot cell: its measure |
| `[members]` | `*` | a pivot cell: its members |
| `[rowId]` | `*` | a leaf (or a tree group) row: its id |
| `[data]` | `*` | a leaf (or a tree group) row: its record |
| `[view]` | `*` | a pivot cell: the pivot's view |

### `GridOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `columns` | `import('./drishti_columns.js').ColumnDef[]` |  |
| `[rows]` | `Object[]` | client-side rows |
| `[datasource]` | `import('./drishti_server-rows.js').Datasource` | server-side rows (instead of rows) |
| `[getRowId]` | `function(Object, number): string` |  |
| `[layout='wells']` | `('wells'\|'panel'\|'terminal')` |  |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` |  |
| `[rowHeight]` | `number` | a row height of any size, 16 to 160 px, in place of the density's |
| `[theme]` | `Object&lt;string, (string\|number)&gt;` | this grid's theme parameters (spacing, headSpacing, fontSize, rowLine, columnLine, stripe, hover, headBackground, accent): each sets one CSS custom property on this grid only; changed with setTheme, no reload |
| `[rowRules]` | `Array&lt;{when: (Function\|import('./drishti_grid-look.js').DataRule), class: string}&gt;` | classes a leaf row takes when its rule holds, in order: `when` is a function of the row and its place, or a data rule ({field, op, value}, a list for all, {any: [...]}, {not: rule}); a column's cellRules does the same for its cells |
| `[serverPivot]` | `function({view: Object}, AbortSignal, Object[]): Promise&lt;Object&gt;` | asks a server pivot (the body of the host's pivot query; the third argument: the rows in the page, for an inline pivot); needed for a pivot of server-side rows, for the non-additive totals of a local pivot, and for every pivot when clientAggregation is false |
| `[clientAggregation=true]` | `boolean` | false: the browser computes no figure (a server's policy): group figures and every pivot are the server's |
| `[explain]` | `function(Object): Promise&lt;*&gt;` | the Explain hook: given a cell's context, the explanation (a layout shows it) |
| `[rowSelection='multiple']` | `('single'\|'multiple'\|'none')` |  |
| `[blockSize]` | `number` | server-side rows per request |
| `[serverGroupTotals]` | `function({groupBy: string[], groups: Array&lt;{path: string[], columns: string[]}&gt;}): Promise&lt;Array&lt;{path: string[], values: Object}&gt;&gt;` | the server's figures of row groups for their non-additive columns (VaR, ES), asked when grouping and again after updates (debounced) |
| `[live]` | `{asyncWaitMs: number, flashMs: number, serverDebounceMs: number}` | the live data's timings (drishti_grid-live.js) |
| `[editing]` | `{writeBack: function(Object): Promise&lt;Object&gt;, fourEyes: boolean, undoLimit: number}` | cell editing (drishti_grid-edit.js): the server's write-back hook (each edit transaction; it answers applied, refused or proposed), four eyes |
| `[locale]` | `string` | how typed and pasted numbers are read (de-DE: 1.250,5) |
| `[serverFuncs]` | `Array&lt;(string\|{name: string, label: string})&gt;` | aggregations only the server computes (median, var_samp, stddev_samp), offered in the wells and menus beside the browser's; a value with one is always asked of the server |
| `[valueFuncs]` | `string[]` | the browser's aggregations offered in the wells and menus (default: every one of VALUE_FUNCS; a server pivot offers those its server knows) |
| `[pivotFormat]` | `function(Object): ?(string\|Object\|function(*, Object): string)` | a pivot measure's format, given the answer's measure ({label, id, kind, unit, showAs}); default: its value column's |
| `[cellFormulas]` | `boolean` | a cell whose supplied value is text that begins with "=" is a formula of its row (E39: spreadsheet-style arithmetic over the row's other columns, NOTIONAL@T7 for another row's; #DIV/0! and the like are values); the part drishti-grid-formula is loaded on first use. A column with `formula` is calculated |
| `[detail]` | `{render: function(Object, Document): (Node\|string\|Promise), load: function(Object, Document): Promise, grid: (Object\|function(Object): Object), height: (number\|string), maxHeight: number, isMaster: function(Object): boolean}` | master-detail rows: a leaf row opens a detail panel under it. The content is render (the row and the document to a Node or text, or a promise of them), load (a promise of a Node or text: the panel says Loading until it lands), or grid (a nested grid, {columns, rows: a function of the row \| field: the row's own array, default "children", maxHeight, options}, its rows at once or by promise); height in pixels (default 160) or "auto" (the content's height, up to maxHeight, 480); isMaster: which rows have one, default all. The twisty in the first cell, Alt+Down opens (again: moves into the panel) and Alt+Up closes the focused row's (inside the panel, Escape or Alt+Up goes back to the row); a sort, a filter or a new answer closes them |
| `[decorateCell]` | `function(Object): ?{cls: string, title: string, style: Object&lt;string, string&gt;, before: Node, content: Node, after: (string\|Node)}` | a host's marks on a cell, given its context (cellContext with value and text): classes (a comment, a change since a date), a hover note, colours (color, background-color, font-weight, font-style: a conditional format), a node before the figure (an icon), a node in its place (a link holding the same text), and a node or words after it (a sparkline, a delta); it shows, it never changes a figure |
| `[treeData=false]` | `boolean` | the rows make a tree by their paths (getTreePath): nodes open and close, a node no row names carries its figures as a group (the server's when clientAggregation is false); the first shown column holds the node's key. With a datasource, the server answers the tree a level at a time (hasChildren, getTreeKey) |
| `[getTreePath]` | `function(Object): string[]` | tree data: the keys from the top of the tree down to the row, as a list |
| `[getParentId]` | `(function(Object): *)\|string` | tree data: rows that name their parent (the parent's row id; none for a top row) instead of a path: a function of the row, or `parentIdField` the field |
| `[getTreeLabel]` | `(function(Object): string)\|string` | tree data with getParentId: the words the tree column shows for a node (default: its id); `treeLabelField` the field |
| `[treeFilterMode='ancestors']` | `('ancestors'\|'descendants')` | tree data: a row that passes the filters keeps the nodes above it; 'descendants' keeps what is below it as well |
| `[treeRollup=false]` | `boolean` | tree data: a node that has a row and children shows the figures of its own row and everything below it (default: its own row's) |
| `[hasChildren]` | `function(Object): boolean` | tree data read from a datasource: true when a row the server sent has rows under it; the tree column shows it as a node, and opening it asks the datasource for the next level (groupKeys: the node's path) |
| `[getTreeKey]` | `function(Object): string` | tree data read from a datasource: the row's own key at its level, shown in the tree column; a node's path is the keys of the nodes above it followed by this one |
| `[openLevels=0]` | `number` | how many levels of groups and tree nodes start open (0: none; -1: every level) |

### `KeyResult` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `focus` | `?{row: number, col: number}` | the new focus (null: unchanged) |
| `action` | `?string` | what the layout does: select-row, toggle-row, select-all, extend-range, copy, edit, open, expand, collapse, expand-all, collapse-all, explain, clear, null |
| `handled` | `boolean` | whether the key was the grid's (the layout then prevents the browser's default) |

### `PivotValue` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `measure` | `string` | the function's text: sum(NOTIONAL), count(), var(99, 1d) |
| `[as]` | `string` | its label (default: the text) |

### `PivotView` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[source]` | `string` | the server's source (a local pivot does not need it) |
| `rows` | `string[]` | row dimensions, outermost first |
| `columns` | `string[]` | column dimensions |
| `values` | `PivotValue[]` |  |
| `[filters]` | `Object&lt;string, {in: string[], notIn: string[]}&gt;` | member filters |
| `[expanded]` | `Array&lt;{axis: string, path: Array&lt;Array&lt;string&gt;&gt;, by: ?string}&gt;` | the open nodes |
| `[expandTo]` | `{rows: number, columns: number}` | every node open down to this level (1: level one only) |
| `[sort]` | `Object&lt;string, {by: string, desc: boolean}&gt;` | per dimension: by "label" or a measure's label |
| `[top]` | `Object&lt;string, {n: number, by: string}&gt;` | per dimension: its top n, the rest in Others |
| `[subtotals='below']` | `('below'\|'above')` |  |
| `[valueFilters]` | `Array&lt;{dim: string, by: string, op: string, value: *, valueTo: *}&gt;` | keep a level's members whose figure passes |
| `[options]` | `Object&lt;string, string&gt;` | the server provider's options |

### `CellRange` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `r1` | `number` | first display row (inclusive) |
| `r2` | `number` | last display row (inclusive) |
| `c1` | `number` | first shown column |
| `c2` | `number` | last shown column |

### `BlockRequest` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `startRow` | `number` | the first row, inclusive |
| `endRow` | `number` | the last, exclusive |
| `sortModel` | `Array&lt;{colId: string, sort: string}&gt;` |  |
| `filterModel` | `Object&lt;string, Object&gt;` |  |
| `quickFilter` | `string` |  |
| `rowGroupCols` | `string[]` | the row group columns, outermost first |
| `groupKeys` | `string[]` | the members of the level asked for (its parents' values); [] for the top |
| `valueCols` | `Array&lt;{colId: string, agg: string}&gt;` | the figures of a group (`agg`; the earlier key `aggFunc` is sent beside it until 6.0.0) |
| `pivotCols` | `string[]` |  |
| `pivotMode` | `boolean` |  |
| `[treeData]` | `boolean` | tree data: groupKeys is the path of the node whose children are asked ([] for the top) |
| `[signal]` | `AbortSignal` |  |

### `BlockAnswer` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` | the rows of the block (a group level's rows are its members: {[groupCol]: value, childCount, ...figures}) |
| `[rowCount]` | `number` | how many rows the level has, when known (else the model grows as blocks come back short) |
| `[grandTotal]` | `Object` | the top level's answer may carry the figures for every row ({column field: figure}): the grid shows them as its grand row (option grandTotalAt) and sums nothing |

### `Datasource` : `Object`

A data source: the one function the model calls.

| Name | Type | Meaning |
|---|---|---|
| `getRows` | `function(BlockRequest): Promise&lt;BlockAnswer&gt;` |  |

### `Level` : `Object`

One level of the server-side rows: the top level, an open group or an open tree node, with the blocks of rows loaded for it.

| Name | Type | Meaning |
|---|---|---|
| `keys` | `string[]` | the group keys (or tree path) of the level; empty at the top |
| `blocks` | `Map&lt;number, {rows: Object[]}&gt;` | the loaded blocks by block number |
| `rowCount` | `?number` | the level's count of rows once the server has said it |
| `knownEnd` | `number` | the row index after the last row loaded |

### `TreeNode` : `Object`

A tree node.

| Name | Type | Meaning |
|---|---|---|
| `id` | `number` |  |
| `path` | `string[]` | the keys from the top |
| `depth` | `number` | path length less one |
| `row` | `number` | the row number it carries, or -1 for a node no row names |
| `children` | `TreeNode[]` |  |
| `aggregates` | `Object&lt;string, *&gt;` | a node without a row: its figures by column id |
| `serverCols` | `string[]` | the columns whose figures are the server's |
| `pendingServer` | `string[]` | those still waiting |

### `WellValue` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `agg` | `string` | its function (custom: a formula) |
| `[args]` | `Array&lt;(string\|number)&gt;` | the function's arguments after the field (wavg: the weight field's id; percentile: q) |
| `[formula]` | `string` | a custom formula (Rachana, or a custom function's call), the measure's text as written |
| `[as]` | `string` | its label |
| `[showAs]` | `string` | how the server shows it (pct-grand, rank, diff:1:MONTH) |

### `Hierarchy` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | MGMT |
| `title` | `string` | Management |
| `levels` | `Array&lt;{id: string, label: string}&gt;` | its level fields, top first (MGMT.DIVISION, MGMT.DESK, MGMT.BOOK) |

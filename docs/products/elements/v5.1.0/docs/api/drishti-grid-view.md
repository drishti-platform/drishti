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

# drishti-grid-view

The grid's look: Grid and &lt;drishti-grid&gt; in three layouts and three densities, the menus and the status bar, the wells UI, cell editors and cell drawings, Explain, the rule builder and saved views

Bundle `elements/drishti-grid-view/drishti_grid_view.js`, global `Drishti.elements.grid_view`, declarations `elements/drishti-grid-view/drishti-grid-view.d.ts`; layer 5, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 259,357 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md), [`drishti-inputs-core`](drishti-inputs-core.md), [`drishti-inputs-forms`](drishti-inputs-forms.md), [`drishti-grid-model`](drishti-grid-model.md), [`drishti-inputs-dates`](drishti-inputs-dates.md), [`drishti-inputs-code`](drishti-inputs-code.md) |
| Asks the registry for (needs) | `grid.band`, `grid.charts`, `grid.clipboard`, `grid.detail`, `grid.fill`, `grid.headings`, `grid.chrome`, `grid.tools` |
| Custom elements | `<drishti-grid>` |

## drishti_grid-fields.js

### `fieldIcon(f)`

The icon of a field in a picker.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Object` | a field (ColumnModel.fields) |

Returns `string`.

### `fieldGroups(w, well)`

The groups of fields for a well: hierarchies, fields by folder, measures by folder, more fields (collapsed).

| Parameter | Type | Meaning |
|---|---|---|
| `w` | `import('./drishti_wells.js').WellsModel` |  |
| `well` | `string` | rows, columns, values or filters |

Returns `Array&lt;import('../../drishti-inputs-core/src/drishti_field-picker.js').PickerGroup&gt;`.

### `pickField(v, well, item, child)`

What a pick in a well's picker (or a check in the Fields pane) does: a hierarchy on or off (its first level), one of its levels on or off, a field in or out; in Values a field is added again (several values of one field) or its last value taken away.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` | the Grid |
| `well` | `string` |  |
| `item` | `Object` | the picked item (a hierarchy's is h:&lt;id&gt;) |
| `child` | `?Object` | the level picked, else null |

Returns `void`.

### `openPicker(v, well, anchor)`

Opens a well's field picker under an anchor (R, C, V, F or a click on the well's name or +).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` | the Grid |
| `well` | `string` |  |
| `anchor` | `Element` |  |

Returns `FieldPicker`.

## drishti_grid-views.js

### class `ViewPicker`

The View picker of a grid.

#### `new ViewPicker(v)`

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` | the Grid |

#### `ViewPicker.hook()`

The host's views hook (GridOptions.views).

Returns `ViewsHook`.

#### `ViewPicker.button()`

The button in front of the line: VIEW and the open view's name (a dot when the layout changed since).

Returns `HTMLElement`.

#### `ViewPicker.isOpen()`

Whether it is open.

Returns `boolean`.

#### `ViewPicker.open(anchor)`

Opens the picker under an anchor (the VIEW button).

| Parameter | Type | Meaning |
|---|---|---|
| `anchor` | `Element` |  |

Returns `Promise&lt;void&gt;`.

#### `ViewPicker.close()`

Closes it.

Returns `void`.

## drishti_grid-editors.js

### class `CellEditor`

The floating cell editor of a drawn grid.

#### `new CellEditor(view)`

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the Grid (drishti_grid-view.js) |

#### `CellEditor.isActive()`

Whether a cell is being edited.

Returns `boolean`.

#### `CellEditor.start(r, c, o)`

Starts editing a cell (when it may be edited); a checkbox turns at once.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `[o]` | `{initial: string}` | initial: a typed character that replaces the value |

Returns `boolean`: whether editing started (or the checkbox turned).

#### `CellEditor.place()`

Puts the editor over its cell again (after the rows were drawn or scrolled); hidden while the cell is out of view.

Returns `void`.

#### `CellEditor.commit(move, leaving)`

Saves the editor's value (validated; a problem keeps the editor open) and moves the focus.

| Parameter | Type | Meaning |
|---|---|---|
| `move` | `?{dr: number, dc: number}` | where the focus goes after (null: it stays) |
| `[leaving]` | `boolean` | the focus left: a value that is not valid is given up, not kept open |

Returns `Promise&lt;boolean&gt;`: whether it was saved.

#### `CellEditor.nextEditable(r, c, dc)`

The next cell after (r, c) that may be edited, going right (dc 1) or left (dc -1) and on to the next or the previous row; null when none.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `dc` | `number` |  |

Returns `?{r: number, c: number}`.

#### `CellEditor.cancel()`

Leaves the cell as it was.

Returns `void`.

## drishti_grid-ui.js

### `VIEW_EVENTS`

The view's own events (the engine's are GRID_EVENTS): dispatched on the element as drishti:&lt;kebab-name&gt; and on the grid's bus.

### `PHONE_WIDTH`

Below this width (px) the grid is drawn for a phone.

### `FUNCTION_KEYS`

The terminal layout's function keys, each an action of the view.

### `CF_TYPES`

The conditional formats a column may take.

### `headerSpans(labels)`

The heading rows of columns given their labels by level: consecutive columns with the same labels down to a level share one span at that level (a member over its children, the value's name at the foot).

| Parameter | Type | Meaning |
|---|---|---|
| `labels` | `Array&lt;string[]&gt;` | per column, its label at each level (all the same length) |

Returns `Array&lt;HeaderSpan[]&gt;`: per level, the spans in order.

### `pivotColumnLabels(col, entry, levels)`

A pivot result column's labels by level: its members from the top (a collapsed group "Total" below its name, an open group's total "Total" under the group), "Grand total" at the top for the grand total, the value's name at the foot.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `{kind: string, colKey: string, measure: string}` | a shown pivot column |
| `entry` | `?Object` | its column entry of the answer (path, kind, depth) |
| `levels` | `number` | how many column dimensions the pivot has |

Returns `string[]`: levels + 1 labels.

### `markGroups(spans, entries)`

Marks the spans that open and close a pivot column group: the span at a level whose members name a group that has children.

| Parameter | Type | Meaning |
|---|---|---|
| `spans` | `Array&lt;HeaderSpan[]&gt;` | headerSpans of the pivot columns |
| `entries` | `Array&lt;?Object&gt;` | per column, its column entry |

Returns `Array&lt;HeaderSpan[]&gt;`: the same spans, with group set where collapsible.

### `isTotalCell(rowKind, colKind, expandable)`

Whether a figure is a total: a pivot row that is a grand total, a subtotal or a group's own line, a total column, a row group.

| Parameter | Type | Meaning |
|---|---|---|
| `rowKind` | `string` | the row's kind (leaf, group, pivot) or the pivot entry's |
| `colKind` | `?string` | the pivot column's kind (node, total, grand, others) or null |
| `[expandable]` | `boolean` | a pivot row with children |

Returns `boolean`.

### `nonAdditiveNote(header, text)`

The hover note of a non-additive total: the figure is the server's own for the whole group, never the sum of its parts.

| Parameter | Type | Meaning |
|---|---|---|
| `header` | `string` | the measure's name |
| `text` | `string` | the figure as shown |

Returns `string`.

### `colourScaleAlpha(v, min, max)`

How strong a colour-scale cell is: 0.08 at the least figure, 0.58 at the most (a line of one figure: the middle).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |
| `min` | `number` |  |
| `max` | `number` |  |

Returns `number`: the share of the colour, 0 to 1.

### `dataBarWidth(v, maxAbs)`

A data bar's length: the figure's share of the largest magnitude, as a percentage of the cell (at most 92, so the figure stays readable).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |
| `maxAbs` | `number` |  |

Returns `number`: 0 to 92.

### `cfBackground(rule, v, range)`

The background of a conditionally formatted cell (a CSS background-image; the colours are the theme's tokens), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `rule` | `ConditionalFormat` |  |
| `v` | `*` | the figure |
| `range` | `{min: number, max: number, maxAbs: number}` | the column's figures |

Returns `?string`.

### `thresholdHit(rule, v)`

Whether a figure meets a threshold rule (op gt, ge, lt, le, eq, between).

| Parameter | Type | Meaning |
|---|---|---|
| `rule` | `ConditionalFormat` |  |
| `v` | `number` |  |

Returns `boolean`.

### `figureRange(values)`

The least, most and largest magnitude of figures (non-numbers left out); null when there are none.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Array&lt;*&gt;` |  |

Returns `?{min: number, max: number, maxAbs: number}`.

### `ruleFor(rules, col)`

The rule that formats a column, if any.

| Parameter | Type | Meaning |
|---|---|---|
| `rules` | `ConditionalFormat[]` |  |
| `col` | `{id: string, measure: string, source: string}` | a shown column (a pivot column: its value's label and source column) |

Returns `?ConditionalFormat`.

### `phoneColumns(display, pivot, measure)`

The columns a phone shows: a grid keeps every column with the first one pinned (it scrolls across); a pivot collapses to its row headings and one value column, the grand total of the measure picked in the switcher.

| Parameter | Type | Meaning |
|---|---|---|
| `display` | `Array&lt;{col: Object, i: number, pin: ?string}&gt;` | the shown columns with their pinning |
| `pivot` | `boolean` |  |
| `[measure]` | `string` | the measure picked (default: the first) |

Returns `Array&lt;{col: Object, i: number, pin: ?string}&gt;`.

### `pivotMeasures(cols)`

The measures of pivot columns, in order, once each.

| Parameter | Type | Meaning |
|---|---|---|
| `cols` | `Object[]` | shown pivot columns |

Returns `string[]`.

### `columnMenuItems(c)`

The column menu's items: sort, filter (members, top N, a value filter), aggregation, hide, autosize, pin, Explain.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `Object` | what the menu is for |
| `c.header` | `string` | the column's heading |
| `c.pivot` | `boolean` | a pivot column |
| `c.sort` | `?string` | its sort now: asc, desc or null |
| `c.numeric` | `boolean` |  |
| `c.additive` | `boolean` |  |
| `[c.aggs]` | `Array&lt;{name: string, label: string}&gt;` | the aggregations it may take |
| `[c.agg]` | `string` | its aggregation now |
| `[c.pinned]` | `?string` | left, right or null |
| `[c.pinTotals]` | `boolean` | the pivot's totals are pinned |
| `[c.explain]` | `boolean` | the grid has an Explain hook |
| `[c.rowHeader]` | `boolean` | the pivot's row heading column |
| `[c.list]` | `boolean` | a list column: it is filtered by contains, any of and all of |

Returns `MenuItem[]`.

### `cellMenuItems(c)`

The context menu's items for a cell: Explain, copy, export, chart the range, the rows behind it, pin, group.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `Object` | what the menu is for |
| `c.explain` | `boolean` | the grid has an Explain hook |
| `c.pivot` | `boolean` |  |
| `c.cells` | `number` | cells in the range |
| `c.drill` | `boolean` | there are rows behind the cell to show |
| `c.groupBy` | `?string` | the field rows would be grouped by (null: none) |
| `c.pinned` | `?string` | the column's pinning (grid mode) |
| `c.pinTotals` | `boolean` | the pivot's totals are pinned |

Returns `MenuItem[]`.

### `commandText(wells)`

The terminal's command line for wells: PIVOT ROWS a b BY c VALUES d:avg FILTER e.

| Parameter | Type | Meaning |
|---|---|---|
| `wells` | `{rows: string[], columns: string[], values: Array&lt;{colId: string, agg: string}&gt;, filters: Array&lt;{colId: string}&gt;}` |  |

Returns `string`.

### `parseCommand(text, fields)`

Reads a command line back into wells: words name fields by id or heading (case ignored; "quoted words" for a heading with spaces); ROWS (or no keyword), BY (columns), VALUES (field:aggregation), FILTER; PIVOT and GO are skipped.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `fields` | `Array&lt;{id: string, header: string}&gt;` |  |

Returns `{wells: ?Object, error: ?string}`.

### `parseCondition(text)`

Reads a value filter's condition as a person types it: "&gt; 400k", "&gt;= 1.5m", "&lt; 0", "= 12"; null when it is not one.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `?{op: string, value: number}`.

### `parseValueList(text)`

Reads a pasted or typed list of values for an "is in a list" filter: values separated by new lines, tabs, semicolons or commas (a column pasted from Excel, a line of ids); a value in double quotes keeps its commas ("Smith, J"); blanks are dropped and a value is kept once, in the order written.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string[]`.

### `conditionText(f, fmt)`

A value filter as words: "VaR &gt; 400,000".

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `{by: string, op: string, value: *, valueTo: *}` |  |
| `[fmt]` | `function(*): string` | the figure's format |

Returns `string`.

### `statusItems(s, fmt)`

The status bar's figures of a range, as words: count, sum, average, min and max (each formatted), or one cell's figure; a warning when a non-additive figure is in it (a sum of VaR is not a VaR).

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `{cells: number, count: number, sum: ?number, avg: ?number, min: ?number, max: ?number, warning: ?string, nonAdditive: string[]}` |  |
| `fmt` | `function(number): string` |  |

Returns `Array&lt;{label: string, value: string, warn: boolean}&gt;`.

### `cellLook(col, value, row)`

A row cell's own classes and style from its column's cellClass and cellStyle (ColumnDef): class names of letters, digits, - and _ only, and only the safe style properties (colour, background, font weight and style, alignment, decoration; no url(), no expression).

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` | a normalized column |
| `value` | `*` |  |
| `row` | `Object` |  |

Returns `{cls: string, style: Object&lt;string, string&gt;}`.

### class `FlashTracker`

Remembers the figures drawn and tells which changed after live data came in: up or down, while the change is younger than flashMs.

#### `new FlashTracker(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{flashMs: number, now: function(): number}` | flashMs default 1000 |

#### `FlashTracker.arm()`

Live data came in: the next figures drawn that differ from the last ones flash.

Returns `void`.

#### `FlashTracker.seen(key, value)`

A figure drawn at a key (a row's identity and a column): returns its flash ({dir, age} or null).

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |
| `value` | `*` |  |

Returns `?{dir: string, age: number}`.

#### `FlashTracker.settle()`

The drawing is over: changes are no longer expected until arm() again.

Returns `void`.

#### `FlashTracker.active()`

Whether some flash is still running (the view draws again when it ends).

Returns `boolean`.

#### `FlashTracker.reset()`

Forgets every figure (a new pivot, new columns).

Returns `void`.

## drishti_grid-dom.js

### class `Menu`

A menu: items (drishti_grid-ui.js MenuItem) as role menu, opened at a point or under an element; the arrows move, Enter or Space runs, Escape and a click outside close; focus goes back to where it was.

#### `new Menu(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `{className: string, onClose: function(): void}` | className: the classes of the menu (default dg-menu) |

#### `Menu.isOpen()`

Whether the menu is open.

Returns `boolean`.

#### `Menu.open(items, at)`

Opens the menu.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Array&lt;Object&gt;\|function(): Array&lt;Object&gt;` | the items, or a function giving them (asked again after a kept item runs) |
| `at` | `{x: number, y: number, anchor: Element, label: string, run: function(string, *): void, theme: Element}` | where (a point, or under an anchor), its name for a reader, and what runs an item (its id and the field's value) |

Returns `HTMLElement`: the menu.

#### `Menu.close(refocus)`

Closes the menu (focus back where it was when asked).

| Parameter | Type | Meaning |
|---|---|---|
| `[refocus]` | `boolean` |  |

Returns `void`.

### class `Notes`

The hover note (a tooltip: role tooltip, described by the cell) and the short message at the grid's foot (role status).

#### `new Notes(host, uid)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the grid's element (the message goes in it) |
| `uid` | `string` | the grid's id prefix |

#### `Notes.showTip(text, el)`

Shows the note under an element.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `el` | `Element` |  |

Returns `void`.

#### `Notes.hideTip()`

Hides the note.

Returns `void`.

#### `Notes.say(text)`

Says something briefly at the grid's foot.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

#### `Notes.destroy()`

Takes the note away from the page.

Returns `void`.

## drishti_grid-explain.js

### `sparkline(doc, values, limit)`

A small line of figures over time, as SVG (the colours are the style sheet's: .dg-spark).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `values` | `number[]` |  |
| `[limit]` | `number` | a dashed line at the limit |

Returns `SVGElement`.

### `renderExplain(el, st, mode, o)`

Draws an Explain state into its place: 'drawer' and 'card' one column, 'split' three panes (the explanation, the worst scenarios, the trend).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the place |
| `st` | `?ExplainState` | nothing yet: the hint of how to ask |
| `mode` | `('drawer'\|'card'\|'split')` |  |
| `[o]` | `{onClose: function(): void, explainable: boolean}` | onClose: a close button |

Returns `void`.

## drishti_cells.js

### `sparklineCell(o)`

A cell renderer drawing the cell's series (an array of numbers: the value, or the row's field) as a sparkline. `kind` picks the line (the default), an area, columns or win/loss squares; `markers` marks the last point, the extremes or every point; the figures are tooltips.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `CellDrawOptions & {values: (string\|function(Object): number[]), limit: (number\|string\|function(Object): number), kind: string, markers: (string\|boolean), format: function(number): string}` | kind: 'line' \| 'area' \| 'column' \| 'winloss'; markers: 'last' \| 'extremes' \| 'all'; format: how a figure reads in a tooltip (default: the number) |

Returns `function({value: *, text: string, row: Object, doc: Document}): ?Node`.

### `bulletCell(o)`

A cell renderer drawing the cell's figure as a bullet against a limit and bands (drishti-chart's bullet).

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `CellDrawOptions & {limit: (number\|string\|function(Object): number), bands: Array&lt;{to: number, tone: string}&gt;, min: number, max: number, orientation: string}` | limit: a number, the row's field or a function |

Returns `function({value: *, text: string, row: Object, doc: Document}): ?Node`.

### `barCell(o)`

A cell renderer drawing the cell's figure as a bar from the scale's start to its end (the bullet without a limit).

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `CellDrawOptions & {min: number, max: (number\|string\|function(Object): number)}` | max: a number, the row's field or a function (default: the figure's own scale) |

Returns `function({value: *, text: string, row: Object, doc: Document}): ?Node`.

## drishti_grid-rules.js

### `ruleText(r)`

The words of a rule ("MTM is more than 1,000,000: bad").

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `import('./drishti_grid-ui.js').ConditionalFormat` |  |

Returns `string`.

### `ruleProblems(r)`

The problems of a rule, in words (none: an empty list).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `import('./drishti_grid-ui.js').ConditionalFormat` |  |

Returns `string[]`.

### `ruleFormSchema(columns)`

The schema of the rule form (drishti-inputs' Form) for the columns of a grid.

| Parameter | Type | Meaning |
|---|---|---|
| `columns` | `Array&lt;{id: string, header: string}&gt;` |  |

Returns `Object`.

### `openRuleBuilder(grid, o)`

Opens the rule builder over a grid: the form in a dialog; Save adds the rule to the grid's conditional formats.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` | a Grid (drishti-grid): its model's columns and setConditionalFormats |
| `[o]` | `{onAdded: function(Object): void}` |  |

Returns `{dialog: HTMLDialogElement, form: Form, close: function(): void}`.

### `encodeView(state)`

A grid's state as text safe in an address (base64url of its JSON, versioned).

| Parameter | Type | Meaning |
|---|---|---|
| `state` | `Object` | a Grid's getState() |

Returns `string`.

### `decodeView(text)`

The state an address's text carries; throws in words when it is not one of ours.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `Object`.

### `shareLink(href, state, key)`

The link that opens a page with a view laid out: the address with the view in its fragment (#grid-view=...), so a server never sees it.

| Parameter | Type | Meaning |
|---|---|---|
| `href` | `string` | the page's address |
| `state` | `Object` | a Grid's getState() |
| `[key='grid-view']` | `string` | the fragment's name (one per grid on a page) |

Returns `string`.

### `readSharedView(href, key)`

The view an address carries, or null when it has none.

| Parameter | Type | Meaning |
|---|---|---|
| `href` | `string` |  |
| `[key='grid-view']` | `string` |  |

Returns `?Object`.

### `heatPivotPreset(measures, o)`

The heat-cell pivot: every value column coloured by its figure on a scale, with the marginal totals (the grand column and the column group totals) and the grand row. Spread into the grid's options: new Grid(el, Object.assign({columns, rows}, heatPivotPreset(['mtm', 'var'])))

| Parameter | Type | Meaning |
|---|---|---|
| `measures` | `string[]` | the value columns (ids or pivot value labels) |
| `[o]` | `{colour: string, pinTotals: boolean}` | colour: a theme token (default --d-accent) |

Returns `Object`: grid options.

## drishti_grid-actions.js

### `localDrill(v, ctx)`

The rows in the page behind a cell's context (a pivot cell's members, a group's path).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` | the Grid |
| `ctx` | `Object` | GridModel.cellContext |

Returns `Object[]`.

## drishti_grid-floating.js

### `parseFloating(col, text)`

The filter a floating cell's text means for a column, or null for no text.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `{type: string}` |  |
| `text` | `string` |  |

Returns `?Object`: a column filter (drishti-values), null when the text is empty.

### `applyFloating(model, col, text)`

Sets a column's filter from its floating text (a bad number or date text keeps the old filter and marks the cell).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object` | the GridModel |
| `col` | `Object` | the column |
| `text` | `string` |  |

Returns `boolean`: false: the text is not a filter of the column's type.

### `floatingRow(body, disp, centerShown, lead, trail, hrh)`

The floating row, one cell per shown column.

| Parameter | Type | Meaning |
|---|---|---|
| `body` | `Object` | the GridBody |
| `disp` | `Object` | the panes' columns |
| `centerShown` | `Object[]` | the center columns in the window |
| `lead` | `number` | px before them |
| `trail` | `number` | px after them |
| `hrh` | `number` | the row's height |

Returns `Element`.

## drishti_grid-layout.js

### `rowHeightRule(o)`

The height a leaf row takes: the option `getRowHeight(row, index)` (px, or nothing for the usual height), or `rowHeightRules`, a list of `{when: rule, height: px}` of which the first that holds gives the height (a rule is the class rules' data form: {field, op, value}, a list, {any}, {not}).

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | the grid's options |

Returns `?function(Object, number): ?number`: null when the grid has neither.

### `fullWidthRule(o)`

The text of a full-width row (one cell over the whole width, no figure cells): the option `fullWidthRow` as a function (row, index) giving the text or nothing, or data `{when: rule, text: field}` (the field's value is the text; omitted: the first field's).

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | the grid's options |

Returns `?function(Object, number): ?string`: null when the grid has none.

### `colSpanOf(col, row, index)`

How many columns a cell spans (1: its own): a column's `colSpan` is a number, a function (row, index), or data `{when: rule, span: n}`.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` |  |
| `row` | `Object` |  |
| `index` | `number` |  |

Returns `number`: at least 1.

## drishti_grid-base.js

### class `GridBase`

What a layout asks of its grid: the columns as drawn and the changes a person makes in the chrome.

#### `GridBase.displayColumns()`

The columns as drawn: each shown column (its index in the model's shown columns, its width, its pane), split into the pinned left, the middle (with each one's left edge) and the pinned right; a phone's subset.

Returns `{all: Object[], left: Object[], center: Object[], right: Object[], offs: Float64Array, leftW: number, centerW: number, rightW: number, byIndex: Object, leftOffset: Object, rightOffset: Object}`.

#### `GridBase.emptyText()`

Why nothing is drawn, in words (null when there are rows).

Returns `?string`.

#### `GridBase.grouped()`

Whether rows are grouped (grid mode): the first column then holds the tree.

Returns `boolean`.

#### `GridBase.checkboxes()`

Whether the rows carry checkboxes.

Returns `boolean`.

#### `GridBase.sortOf(d)`

A shown column's sort as drawn: asc, desc or null (a pivot column: its measure's order of the rows).

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `{col: Object}` |  |

Returns `?string`.

#### `GridBase.sourceOf(col)`

A pivot column's source field (the value's column id), for its conditional format.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` |  |

Returns `?string`.

#### `GridBase.headerOf(id)`

A column's heading by id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `string`.

#### `GridBase.fmtMeasure(label, v)`

A figure of a measure (a pivot value's label) as its column shows it.

| Parameter | Type | Meaning |
|---|---|---|
| `label` | `string` |  |
| `v` | `*` |  |

Returns `string`.

#### `GridBase.levelFigures(dim, by)`

The middle and the top quarter of a measure's figures at one level of the pivot's rows (for a value filter's presets).

| Parameter | Type | Meaning |
|---|---|---|
| `dim` | `string` | the row field |
| `by` | `string` | the measure's label |

Returns `?{median: number, p75: number}`.

#### `GridBase.membersOf(colId)`

A field's members for its filter: the host's (members option) or the rows in the page.

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |

Returns `Array&lt;{text: string, count: number}&gt;`.

#### `GridBase.activeWells()`

The wells being edited: the live ones, or the draft while updates are deferred (panel layout).

Returns `WellsModel`.

#### `GridBase.wellsChanged(what, vars)`

The wells changed: the pivot is on when there is a value; the chrome is drawn again; the change is said.

| Parameter | Type | Meaning |
|---|---|---|
| `what` | `?string` | the change in words, an entry of the grid's word table; with vars its places are written as {name} |
| `vars` | `Object&lt;string, *&gt;=` | the values for the places of what |

Returns `void`.

#### `GridBase.applyDraft()`

Applies the deferred wells (the panel's Update).

Returns `void`.

#### `GridBase.panelSwitch(id, on)`

A switch of the panel layout: pivot mode, the grand total column, subtotals above, deferred update.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` | pivot, grand, above, colbefore or defer |
| `on` | `boolean` |  |

Returns `void`.

#### `GridBase.setPivotOptions(extra, what)`

Sets more of the pivot's view (sort, top N, subtotals, value filters) and computes it again.

| Parameter | Type | Meaning |
|---|---|---|
| `extra` | `Object` |  |
| `[what]` | `string` | the change in words |

Returns `Promise&lt;void&gt;`.

#### `GridBase.setValueFilters(list)`

Replaces the pivot's value filters.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;{dim: string, by: string, op: string, value: number}&gt;` |  |

Returns `Promise&lt;void&gt;`.

#### `GridBase.sortColumn(c, multi)`

Sorts by a shown column (a heading's click): grid mode none, ascending, descending (Shift adds); a pivot orders its rows by the measure (largest first, then smallest, then by name).

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `number` | the shown column |
| `[multi]` | `boolean` |  |

Returns `void`.

#### `GridBase.setColumnWidth(d, w)`

Sets a shown column's width (grid mode: the model's column; a pivot column: kept by the view).

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `{col: Object, i: number}` |  |
| `w` | `number` | px |

Returns `void`.

#### `GridBase.autosize(c)`

Sizes a column to its widest text among the heading and the first rows (all columns when c is -1).

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `number` | the shown column, or -1 |

Returns `void`.

#### `GridBase.switchMeasure(label)`

The phone's measure switcher: the one value column shows this measure.

| Parameter | Type | Meaning |
|---|---|---|
| `label` | `string` |  |

Returns `void`.

#### `GridBase.measures()`

The measures a phone may switch between.

Returns `string[]`.

#### `GridBase.toggleCustomize()`

Customize › (and \): the Fields and Build panes (layout panel, A) from the compact line (B, C), and back to the layout it came from.

Returns `void`.

#### `GridBase.openPicker(well)`

Opens a well's field picker (the keys R, C, V and F).

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `('rows'\|'columns'\|'values'\|'filters')` |  |

Returns `void`.

#### `GridBase.openViews()`

Opens the View picker (Shift+V) when the grid has a views hook.

Returns `boolean`.

#### `GridBase.stepHierarchy(dir, id)`

A hierarchy in Rows (or Columns) a level up (−1) or down (+1): Alt+↑ and Alt+↓, the stepper's ▲ and ▼.

| Parameter | Type | Meaning |
|---|---|---|
| `dir` | `number` |  |
| `[id]` | `string` | the hierarchy (default: the first one in Rows) |

Returns `void`.

#### `GridBase.setHierarchies(list)`

The source's hierarchies (the server's catalogue), each one item of the pickers.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;Object&gt;` |  |

Returns `void`.

## drishti_grid-view.js

### class `Grid`

The grid, drawn: a layout around the engine's model, with the plain JavaScript API every host uses (the web component wraps it).

#### `new Grid(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the grid fills |
| `options` | `GridViewOptions` |  |

#### `Grid.onShell(fn)`

Runs a function now and after every new shell (a layout change draws the regions again): for the regions a lazy part adds.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object, Object): void` | called with the grid and its regions |

Returns `void`.

#### `Grid.tool(name, fn)`

Runs a function with an optional tool of drishti-grid-tools (find, batch, setfilter, advanced): now when the part is loaded, else when it has loaded.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `void`.

#### `Grid.refresh()`

Draws everything again now (the chrome and the rows in view).

Returns `void`.

#### `Grid.renderChrome()`

Draws the chrome again: toolbar, wells, command line, function keys, status bar and the Explain area.

Returns `void`.

#### `Grid.afterFocus(scroll)`

The focus moved (a click or a key): the rows drawn again, the status bar, and Explain following the selection where it is open.

| Parameter | Type | Meaning |
|---|---|---|
| `scroll` | `boolean` | scroll the focus into view |

Returns `void`.

#### `Grid.afterRange()`

A drag across cells ended.

Returns `void`.

#### `Grid.announceRow(r)`

Says a row's new open state to a screen reader.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |

Returns `void`.

#### `Grid.explain(r, c)`

Explains a cell through the Explain hook, in the layout's place for it (drawer, card or split pane).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `Promise&lt;*&gt;`.

#### `Grid.explainFocused()`

Explains the focused cell.

Returns `Promise&lt;*&gt;`.

#### `Grid.closeExplain()`

Closes Explain.

Returns `void`.

#### `Grid.say(text, vars)`

Says something at the grid's foot (a live region), in the page's language.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | the sentence, an entry of the grid's word table; with vars its places are written as {name} |
| `vars` | `Object&lt;string, *&gt;=` | the values for the places of text |

Returns `void`.

#### `Grid.openColumnMenu(c, anchor)`

Opens the column menu of a shown column.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `number` |  |
| `anchor` | `Element` |  |

Returns `void`.

#### `Grid.openCellMenu(r, c, at)`

Opens the context menu of a cell.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `at` | `{x: number, y: number}` |  |

Returns `void`.

#### `Grid.runAction(id, arg)`

Runs one of the view's actions by id (a toolbar button, a function key, a menu item): explain, copy, copy-headers, export-csv, export-xlsx, chart, drill, group, pin-totals, expand-all, collapse-all, toggle-pivot, save-view, ...

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[arg]` | `Object` |  |

Returns `*`.

#### `Grid.startEditing(r, c, o)`

Starts editing a cell (Enter, F2, a double click or typing do it); a checkbox turns at once.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `[o]` | `{initial: string}` | a typed character that replaces the value |

Returns `boolean`: whether editing started.

#### `Grid.stopEditing(cancel)`

Stops editing: saves the value (cancel false) or leaves the cell as it was.

| Parameter | Type | Meaning |
|---|---|---|
| `[cancel]` | `boolean` |  |

Returns `Promise&lt;boolean&gt;`: whether a value was saved.

#### `Grid.undo()`

Takes the last edit transaction back.

Returns `Promise&lt;?Object&gt;`.

#### `Grid.redo()`

Does the last undone edit transaction again.

Returns `Promise&lt;?Object&gt;`.

#### `Grid.pasteText(text)`

Pastes tab-separated text (from Excel) at the focus, or fills the selected range with one value; one transaction.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `Promise&lt;Object&gt;} {transaction, pasted, skipped, problems`.

#### `Grid.pasteRows(rows, text)`

Pastes cells (the rows read from an HTML table, else the tab-separated text) at the focus or over the selected ranges; one transaction.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `?string[][]` |  |
| `text` | `string` | used when rows is null |

Returns `Promise&lt;Object&gt;} {transaction, pasted, skipped, problems`.

#### `Grid.resolveProposal(proposalId, decision)`

A four-eyes proposal of an edit was decided: approved keeps the values, rejected puts them back.

| Parameter | Type | Meaning |
|---|---|---|
| `proposalId` | `string` |  |
| `decision` | `('approved'\|'rejected')` |  |

Returns `boolean`.

#### `Grid.followFilters(bus, o)`

Follows a filter bar's filter model on a bus (GridModel.followFilters).

| Parameter | Type | Meaning |
|---|---|---|
| `bus` | `Object` | drishti-core's EventBus |
| `[o]` | `{channel: string, source: string}` |  |

Returns `function(): void`: stops following.

#### `Grid.setLayout(layout)`

Changes the layout: 'wells', 'panel' or 'terminal'.

| Parameter | Type | Meaning |
|---|---|---|
| `layout` | `('wells'\|'panel'\|'terminal')` |  |

Returns `void`.

#### `Grid.setTheme(params)`

Sets theme parameters of this grid only, with no reload (spacing, headSpacing, fontSize, rowLine, columnLine, stripe, hover, headBackground, accent; null clears one). Throws on a name or a value that is not allowed.

| Parameter | Type | Meaning |
|---|---|---|
| `params` | `Object&lt;string, (string\|number\|null)&gt;` |  |

Returns `void`.

#### `Grid.setRowHeight(px)`

Sets a row height of any size (16 to 160 px) in place of the density's; null goes back to the density's.

| Parameter | Type | Meaning |
|---|---|---|
| `px` | `?number` |  |

Returns `void`.

#### `Grid.setDensity(density)`

Changes the density: 'comfortable', 'compact' or 'terminal'.

| Parameter | Type | Meaning |
|---|---|---|
| `density` | `('comfortable'\|'compact'\|'terminal')` |  |

Returns `void`.

#### `Grid.setPivotMode(on)`

Turns the pivot on or off.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

#### `Grid.setPivot(wells)`

Sets the wells and turns the pivot on.

| Parameter | Type | Meaning |
|---|---|---|
| `wells` | `{rows: string[], columns: string[], values: Array&lt;{colId: string, agg: string}&gt;, filters: Array}` |  |

Returns `Promise&lt;void&gt;`.

#### `Grid.setConditionalFormats(rules)`

Replaces the conditional formats.

| Parameter | Type | Meaning |
|---|---|---|
| `rules` | `import('./drishti_grid-ui.js').ConditionalFormat[]` |  |

Returns `void`.

#### `Grid.setRows(rows)`

Replaces the rows (client-side).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `void`.

#### `Grid.applyChanges(changes)`

Adds, changes and removes rows by id at once; the figures that changed flash.

| Parameter | Type | Meaning |
|---|---|---|
| `changes` | `{add: Object[], update: Object[], remove: string[]}` |  |

Returns `Object`: what changed.

#### `Grid.queueChanges(changes)`

Gathers changes with the others of the next few milliseconds and applies them together (a live feed).

| Parameter | Type | Meaning |
|---|---|---|
| `changes` | `{add: Object[], update: Object[], remove: string[]}` |  |

Returns `Promise&lt;Object&gt;`: what the batch changed.

#### `Grid.connectLive(feed)`

Connects a live feed (drishti_live.js).

| Parameter | Type | Meaning |
|---|---|---|
| `feed` | `{subscribe: function(function(Object): void): function(): void}` |  |

Returns `function(): void`: disconnects.

#### `Grid.cellEl(r, c)`

A cell's element by its place (the grid may sit in a shadow root, where the document does not look).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `?HTMLElement`.

#### `Grid.focusCell(r, c)`

Puts the focus on a cell (and the range there) and scrolls it into view.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `void`.

#### `Grid.getState()`

Everything a person set, to keep and give back: the model's state and the view's (pinned totals, hidden columns, widths, formats).

Returns `Object`.

#### `Grid.setState(s)`

Gives back a kept state.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `Object` |  |

Returns `Promise&lt;void&gt;`.

#### `Grid.on(name, fn)`

Listens to a grid event (GRID_EVENTS) or a view event (VIEW_EVENTS).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object, string): void` |  |

Returns `function(): void`: stops listening.

#### `Grid.emitView(name, detail)`

Emits a view event on the grid's bus and as a DOM event on the element (drishti:&lt;kebab-name&gt;).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of VIEW_EVENTS |
| `[detail]` | `Object` |  |

Returns `void`.

#### `Grid.destroy()`

Takes the grid out of its element: listeners, menus, notes.

Returns `void`.

## drishti_grid-element.js

### `ELEMENT_NAME`

The element's tag name.

### `defineGridElement(registry, win)`

Defines &lt;drishti-grid&gt; in a registry (once; the bundle does it when it loads in a page).

| Parameter | Type | Meaning |
|---|---|---|
| `[registry]` | `CustomElementRegistry` | default: the window's |
| `[win]` | `Window` | the window whose HTMLElement the element extends (default: the page's) |

Returns `boolean`: whether it was defined now (false: no registry, or defined already).

## drishti_grid-words.js

### `tr(text)`

A label in the current language: its entry in the words table keyed "grid:" + the English text, else the English text.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | the English label |

Returns `string`.

### `trItem(it)`

A menu item, its label, heading, note and the reason it is off said in the current language (the item itself when the language is English).

| Parameter | Type | Meaning |
|---|---|---|
| `it` | `Object` | a menu item |

Returns `Object`.

### `directionOf(host, option)`

The direction a grid reads: the option when it says ltr or rtl; else the nearest dir attribute from the element up, else the page's, else the language's.

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `Element` |  |
| `[option]` | `string` | ltr, rtl or auto |

Returns `('ltr'\|'rtl')`.

## drishti_index.js

### `install(root)`

Starts drishti-grid-view in a page (the bundle calls it when it loads; nothing happens without a document): defines &lt;drishti-grid&gt;.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-grid-view

### `CellDrawOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[showValue=false]` | `boolean` | the formatted figure beside the drawing |

### `ExplainState` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `row` | `number` |  |
| `col` | `number` |  |
| `loading` | `boolean` |  |
| `result` | `?(Object\|string\|Node)` | an ExplainResult (drishti-core), words or an element |
| `error` | `?Error` |  |

### `HeaderSpan` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `start` | `number` | the first column (an index into the list given) |
| `end` | `number` | the last column (inclusive) |
| `label` | `string` |  |
| `group` | `?Object` | the pivot column entry it opens and closes (null: not collapsible) |

### `ConditionalFormat` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[column]` | `string` | the column's id (or a pivot value's source column) |
| `[measure]` | `string` | a pivot value's label |
| `type` | `('colourScale'\|'dataBar'\|'threshold'\|'top')` | threshold: a figure compared with value (op gt, ge, lt, le, eq, between with value2); top: the figures in the top percent of the column's range |
| `[colour]` | `string` | a theme token for the scale or the bar (default --d-accent for scales, --d-pos and --d-neg for bars) |
| `[op]` | `string` | threshold: gt, ge, lt, le, eq or between |
| `[value]` | `number` | threshold: the figure compared with |
| `[value2]` | `number` | threshold between: the upper figure |
| `[percent]` | `number` | top: the share of the range, 1 to 100 |
| `[tone]` | `('good'\|'warn'\|'bad')` | threshold and top: the tone drawn (default bad) |

### `MenuItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[id]` | `string` | the action (absent on headings and separators) |
| `[label]` | `string` |  |
| `[key]` | `string` | the shortcut, as words |
| `[icon]` | `string` |  |
| `[checked]` | `boolean` | a check or radio item that is on |
| `[disabled]` | `boolean` |  |
| `[why]` | `string` | why it is disabled, in words |
| `[heading]` | `string` | a heading line instead of an item |
| `[sep]` | `boolean` | a separator |
| `[keep]` | `boolean` | the menu stays open after it runs (a member's check) |
| `[input]` | `{placeholder: string, value: string}` | an item with a field and an Apply button |

### `GridPivotValue` : `Object`

A value of a pivot's wells.

| Name | Type | Meaning |
|---|---|---|
| `colId` | `string` | the column |
| `[agg]` | `string` | how it is aggregated (default: the column's) |

### `GridPivotFilter` : `Object`

A filter of a pivot's wells.

| Name | Type | Meaning |
|---|---|---|
| `colId` | `string` | the column |
| `[filter]` | `?import('../../drishti-values/src/drishti_index.js').ColumnFilter` | what it keeps (null: nothing yet) |

### `GridPivotStart` : `Object`

The wells a grid starts as a pivot with.

| Name | Type | Meaning |
|---|---|---|
| `[rows]` | `string[]` |  |
| `[columns]` | `string[]` |  |
| `[values]` | `GridPivotValue[]` |  |
| `[filters]` | `GridPivotFilter[]` |  |

### `GridPivotSort` : `Object`

The order of a pivot dimension's members.

| Name | Type | Meaning |
|---|---|---|
| `by` | `string` | the value column they are ordered by |
| `[desc]` | `boolean` |  |

### `GridPivotTop` : `Object`

The first n members of a pivot dimension.

| Name | Type | Meaning |
|---|---|---|
| `n` | `number` | how many |
| `[by]` | `string` | the value column they are ranked by |

### `GridPivotValueFilter` : `Object`

A pivot's members kept by their figure.

| Name | Type | Meaning |
|---|---|---|
| `dim` | `string` | the dimension |
| `op` | `string` | the comparison |
| `[by]` | `string` | the value column tested |
| `[value]` | `(string\|number\|boolean\|null)` |  |
| `[valueTo]` | `(string\|number\|boolean\|null)` |  |

### `GridPivotExpand` : `Object`

How deep a pivot is open at the start.

| Name | Type | Meaning |
|---|---|---|
| `[rows]` | `number` |  |
| `[columns]` | `number` |  |

### `GridPivotParts` : `Object`

The pivot view's other parts at the start.

| Name | Type | Meaning |
|---|---|---|
| `[sort]` | `Object&lt;string, GridPivotSort&gt;` | by dimension |
| `[top]` | `Object&lt;string, GridPivotTop&gt;` | by dimension |
| `[subtotals]` | `('below'\|'above')` |  |
| `[valueFilters]` | `GridPivotValueFilter[]` |  |
| `[expandTo]` | `GridPivotExpand` |  |
| `[grandTotalAt]` | `('top'\|'bottom'\|'none')` |  |
| `[columnTotals]` | `boolean` |  |

### `GridPagination` : `Object`

Rows by page.

| Name | Type | Meaning |
|---|---|---|
| `[pageSize=100]` | `number` | rows on a page |
| `[sizes]` | `number[]` | the page sizes offered |
| `[page=0]` | `number` | the page shown at the start (0 is the first) |

### `GridClipboard` : `Object`

A page's functions for what is copied and pasted.

| Name | Type | Meaning |
|---|---|---|
| `[processCellForClipboard]` | `function(Object): string` | changes each copied text |
| `[processCellFromClipboard]` | `function(Object): *` | changes each pasted value |

### `GridEditing` : `Object`

Cell editing.

| Name | Type | Meaning |
|---|---|---|
| `[writeBack]` | `function(Object): Promise&lt;Object&gt;` | writes a transaction |
| `[fourEyes]` | `boolean` |  |
| `[undoLimit]` | `number` |  |
| `[batch]` | `boolean` | edits are kept as unsaved changes until saved |

### `GridHostPane` : `Object`

A pane of the host's own in the side panel.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `render` | `function(HTMLElement, Object): void` |  |

### `GridSidePanel` : `Object`

The side panel.

| Name | Type | Meaning |
|---|---|---|
| `[panes]` | `Array&lt;('columns'\|'filters'\|GridHostPane)&gt;` | the panes, in order |
| `[open]` | `string` | the pane open at the start |

### `GridStatusItem` : `Object`

A status line item of the host's own.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[align]` | `('left'\|'right')` |  |
| `text` | `function(Object): string` |  |

### `GridOverlay` : `Object`

A message over the rows.

| Name | Type | Meaning |
|---|---|---|
| `[kind='custom']` | `('loading'\|'error'\|'custom')` |  |
| `[text]` | `string` | the words shown |
| `[render]` | `function(HTMLElement): void` | draws the host's own content (kind 'custom') |

### `GridRowDrag` : `Object`

Rows dragged by a grip.

| Name | Type | Meaning |
|---|---|---|
| `[group]` | `string` | grids of one group take each other's rows |
| `[multi=true]` | `boolean` | the selected rows go together |
| `[mode]` | `('move'\|'copy')` |  |
| `[managed=true]` | `boolean` | the part changes the grid's own rows |
| `[accept]` | `boolean` | false: rows of another grid are refused |
| `[dropZone]` | `(HTMLElement\|string)` | the host's own drop target |
| `[onDrop]` | `function(Object): void` |  |
| `[canDrop]` | `function(Object): boolean` |  |

### `GridCharts` : `Object`

Charts of the grid.

| Name | Type | Meaning |
|---|---|---|
| `[open]` | `('range'\|'pivot')` | what is charted at the start |
| `[dock]` | `('right'\|'bottom')` |  |
| `[crossFilter]` | `boolean` | a click on a mark of a pivot chart filters the grid |
| `[choice]` | `Object` | the host's chart choice object |

### `GridViewOptions` : `Object`

Everything GridModel takes (columns, rows or datasource, serverPivot, explain, clientAggregation, live ...), and:

| Name | Type | Meaning |
|---|---|---|
| `[layout='wells']` | `('wells'\|'panel'\|'terminal')` | the arrangement (VaR screens: terminal) |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` | row height and spacing: comfortable, compact or terminal |
| `[title]` | `string` | the toolbar's title |
| `[subtitle]` | `string` | words after it (the source, the date) |
| `[label]` | `string` | the grid's name for a screen reader (default: the title) |
| `[pivot]` | `GridPivotStart` | start as a pivot of these wells |
| `[pivotOptions]` | `GridPivotParts` | the view's other parts at the start (sort, top, valueFilters, subtotals) |
| `[pagination]` | `(boolean\|GridPagination)` | rows by page (the lazy part drishti-grid-window): true, or the page's size, the sizes and the page |
| `[clipboard]` | `GridClipboard` | the page's functions for copied and pasted cells |
| `[pinTotals=true]` | `boolean` | the pivot's grand total columns pinned on the right |
| `[grandColumn=true]` | `boolean` | the pivot's grand total column (the total of each row across the column members) |
| `[columnGroupTotals=true]` | `boolean` | the total column of each open pivot column group |
| `[conditionalFormats]` | `import('./drishti_grid-ui.js').ConditionalFormat[]` | colour scales and data bars |
| `[checkboxes=true]` | `boolean` | row checkboxes (when rows may be selected) |
| `[editors]` | `Object&lt;string, function(Object): Object&gt;` | the host's own cell editors by name (a column names one in `editor`): the factory gets {host, value, row, column, label, initial, commit, cancel} and answers {getValue, focus?, destroy?, error?} |
| `[drillThrough]` | `function(Object): (Promise&lt;Object[]&gt;\|Object[])` | the rows behind a cell (default: the rows in the page that match the cell's members) |
| `[members]` | `function(string): (Promise&lt;Array&lt;{text: string, count: number}&gt;&gt;\|Array)` | a field's members for its filter (default: the rows in the page) |
| `[phoneWidth=640]` | `number` | below this width the grid is drawn for a phone |
| `[autoHeight]` | `(boolean\|number)` | the host as tall as its rows (a number: up to that many, default 40, then it scrolls), wrapped rows counted at their own height: a short table on a page needs no hand-set height |
| `[fitRows]` | `number` | the host as tall as its rows, up to this many (then it scrolls): a screen's small table |
| `[pinnedTopRows]` | `Object[]` | rows kept under the headings as the others scroll (a spreadsheet's header rows): drawn by the columns' formats, classes and renderers, not sorted, filtered or counted; a click is pinnedCellClicked |
| `[pinnedBottomRows]` | `Object[]` | rows kept under the body as the others scroll (a grand total the server computed, a footer note): drawn as pinnedTopRows are, in the same columns, not sorted, filtered or counted; a click is pinnedCellClicked with where 'bottom' |
| `[exportServer]` | `function(Object): *` | the host's function that makes the workbook on its server (every row): it gets the state and the shown columns (GridModel.exportOnServer) and answers with the bytes; the menu's styled workbook uses it when it is given |
| `[exportTitle]` | `string` | the title row of the styled workbook (merged across the columns) |
| `[stickyGroups]` | `boolean` | a grouped grid keeps the group rows above the first row in view under the headings (one per level; the grid's own rows, no figure computed; a click scrolls to the group): the part drishti-grid-groups is loaded on first use |
| `[groupFooters]` | `boolean` | a footer row closes each open group (client rows): the group's own figures under its rows, its first cell "Total" and the member; nothing is summed again (the figures are the group row's). A footer is not selectable |
| `[groupFooterLabel='Total']` | `string` | the word before the member in a footer's first cell |
| `[groupDisplay='first']` | `('first'\|'wide')` | how a group row is drawn: 'first' (its member and count in the first column, the figures in their columns) or 'wide' (its member and count over the whole width, no figure cells: with groupFooters or a grand row the figures stay in view) |
| `[grandTotalAt]` | `('top'\|'bottom')` | where the grand row sits, pinned above or below the rows; its figures come from grandTotal (the host's) or, with server rows, from the top level's answer, never from the grid's own sums |
| `[grandTotal]` | `Object&lt;string, (string\|number\|boolean\|null)&gt;` | the grand row's figures by column field (a missing first-column value is grandTotalLabel) |
| `[grandTotalLabel='Total']` | `string` | the grand row's first cell when its figures leave it empty |
| `[fillHandle]` | `boolean` | a handle at the corner of the selected range drags the cells on as a series (numbers by their step, dates by days) or a copy, four ways, and Ctrl+D / Ctrl+R copy the first row or column through the range; one undo step; the part drishti-grid-fill is loaded on first use |
| `[rowNumbers]` | `boolean` | a narrow pinned column of row numbers (the place of each row in the view): a click selects the row's cells, Shift+click takes the rows down to it, a drag down takes the rows between; a group row shows none |
| `[rangeHandle]` | `boolean` | a handle at the corner of the selected range, dragged over cells to stretch the range there (no cell is changed); with fillHandle the one handle fills instead; the part drishti-grid-fill is loaded on first use |
| `[columnGroupsClosed]` | `string[]` | the column groups that start closed (a column's `group` with showWhen columns; the heading has a toggle; the model's columns.setGroupOpen(name, open) does the same by code; kept in the state) |
| `[headingDrag]` | `boolean` | a column heading is dragged (mouse, pen) to another place, into a pin zone at an edge (pin left, pin right) or onto the group well; Alt+Shift+Left/Right moves the focused cell's column, Alt+Shift+Home / End pins it left / right, Alt+Shift+Down unpins it. A column keeps its place with `fixedPlace`, its pin with `fixedPin`, and `movable: false` makes its heading undraggable; the part drishti-grid-headings is loaded on first use |
| `[groupWell]` | `boolean` | a bar above the grid with a chip per row group: a heading dropped on it groups the rows by that column, a chip's button takes it off |
| `[sidePanel]` | `(boolean\|GridSidePanel)` | a panel along the grid's right edge with panes: Columns (show, hide and pin each column, search, Autosize all, Size to fit), Filters (each active filter in words, cleared one by one) and the host's own (`panes: ['columns', 'filters', {id, label, render(el, ctx)}]`; `open` names the one open at the start); the part drishti-grid-chrome is loaded on first use |
| `[statusItems]` | `Array&lt;('rows'\|'selected'\|'filtered'\|GridStatusItem)&gt;` | what the status line under the grid shows, in order: 'rows', 'selected', 'filtered', or an item of the host's own, `{id, align: 'left'\|'right', text(ctx)}` (ctx: the grid and its model) |
| `[menuItems]` | `{column: Array, cell: Array}` | the host's own items of the column menu and the cell menu: `{label, icon, key, run(ctx), disabled(ctx), visible(ctx), why, items: [...]}` (disabled and visible: a value or a function of the menu's context; an item whose visible answers false is left out); an item with `items` opens a submenu |
| `[cellNotes]` | `(boolean\|Object&lt;string, Object&lt;string, string&gt;&gt;)` | notes on cells (true, or the notes `{rowId: {colId: text}}`): a corner mark, the note as the cell's tooltip, "Add or edit a note" in the cell menu; setNote, getNotes |
| `[pinRows]` | `boolean` | "Pin the row to the top" and "Pin the row to the bottom" in the cell menu (the row's data joins pinnedTopRows or pinnedBottomRows), "Unpin the row" on a pinned row; pinRow(rowId, 'top'\|'bottom'\|null) does the same by code |
| `[overlay]` | `('loading'\|'error'\|'custom'\|GridOverlay)` | a message over the rows: 'loading', 'error' or 'custom' with `{text, render(el)}`; setOverlay(kind, o) changes it, setOverlay(null) takes it away |
| `[alignWith]` | `Object[]` | other grids to keep in step with this one, both ways: column widths, places, pins and visibility, and the horizontal scroll (the lazy part drishti-grid-tools; alignGrids does the same after the grids exist) |
| `[rowDrag]` | `(boolean\|GridRowDrag)` | a grip at the left of each row: a row (or the selected rows) is dragged to another place in the grid, to another grid of the same `group`, onto the host's `dropZone` (an element or selector) or, in a tree of rows that name their parent (`parentIdField`), onto the middle of a row to become its child; Ctrl+Alt+Up and Down move the focused row. Options: `group`, `multi` (default on), `mode` 'move'\|'copy', `managed` (default on: the part changes the grid's own rows), `accept` false, `onDrop({rows, ids, zone})`, `canDrop({rows, target, where, to})`; the events rowsMoved and rowsDropped; the part drishti-grid-chrome is loaded on first use |
| `[headingLines=1]` | `number` | the lines (1 to 4) a column heading's text may take: longer text wraps instead of being cut with an ellipsis |
| `[getRowHeight]` | `function(Object, number): ?number` | the height (px, 16 to 160) of a list row by its record and place; nothing: the density's. The scroll stays exact (client rows, up to 100,000) |
| `[rowHeightRules]` | `Array&lt;{when: (import('../../drishti-grid-model/src/drishti_index.js').DataRule\|Function), height: number}&gt;` | the same as data: the first rule that holds gives the row's height; a rule is {field, op, value}, a list (all hold), {any: [...]} or {not: rule} |
| `[fullWidthRow]` | `(function(Object, number): ?string\|{when: (import('../../drishti-grid-model/src/drishti_index.js').DataRule\|Function), text: string})` | a row drawn as one cell over the whole width (a note, a section line): a function giving its text (or nothing for an ordinary row), or {when: rule, text: field}; a list of records |
| `[editing]` | `GridEditing` | cell editing: writeBack(transaction), fourEyes, undoLimit, and batch: true (E27) to keep edits as unsaved changes (dirty marks, a bar with Save changes and Discard, what the rules refuse listed; GridModel.editing.commitBatch(rowIds), discardBatch(rowIds), batchEdits(), batchProblems() do the same by code) |
| `[filterRow]` | `boolean` | a row of filter inputs under the headings, one for each column: text is a contains filter ("=x" equals, "!x" not contains, "^x" starts, "x$" ends), a number or date "&gt;5" "&lt;=5" "=5" "!=5" "5..10", "blank" and "!blank"; a column with a filter shows a mark in its heading, a × clears all; a list of records only (not a pivot) |
| `[advancedFilter]` | `boolean` | a toolbar button for the advanced filter: a condition over several columns with AND, OR and NOT, built from rows or written as text (Desk = 'RATES' AND (Qty &gt; 5 OR Qty &lt; -5)); GridModel.setAdvancedFilter does the same by code; for the rows in the page |
| `[findInGrid]` | `boolean` | Ctrl+F in the grid opens a find bar over the rows shown: matches marked, Enter and Shift+Enter walk them |
| `[getRowClass]` | `function(Object): ?string` | more classes for a leaf's row from its data |
| `[getRowData]` | `function(Object): ?Object&lt;string, *&gt;` | data-* attributes for a leaf's row ({key: 'A-1'}: data-key) |
| `[hierarchies]` | `Array&lt;{id: string, title: string, levels: Array&lt;{field: string, label: string}&gt;}&gt;` | the source's hierarchies (the server's catalogue): one item of the pickers each, its levels side by side in Rows or Columns with a level stepper |
| `[showAs]` | `Array&lt;{id: string, label: string, needs: ?string}&gt;` | the show-as forms the server computes (none: no Show value as) |
| `[views]` | `import('./drishti_grid-views.js').ViewsHook` | the View picker in front of the compact line (C): ready-made, my and shared views, Save view as… |
| `[customize=true]` | `boolean` | Customize › (and \) between the compact line and the panes |
| `[ribbon=true]` | `boolean` | false: the wells ribbon (Rows, Columns, Filters, Values) is not shown until Customize › (a list of records) |
| `[pivotToggle=true]` | `boolean` | false: no Pivot toggle in the toolbar (the host has its own way to the Pivot) |
| `[toolbarItems]` | `HTMLElement[]` | the host's own controls, drawn in the toolbar after the title (one toolbar, not two) |
| `[quietStatus=false]` | `boolean` | true: the status bar keeps the selection's figures and drops the row count the host shows itself |
| `[valueOptions]` | `function(Object, Object): {items: Array&lt;Object&gt;, run: function(string): void}` | a per-cell measure's options in its value menu (the VaR lens: horizon, confidence, scenario set) |
| `[customFunctions]` | `Array&lt;{name: string, label: string}&gt;` | the custom functions the server has enabled, offered as ƒ in the value menus |
| `[formulaEditor]` | `function({formula: string, field: Object, value: Object, done: function(string, string): void}): void` | the host's formula editor for Custom ƒ… (default: a text field; the server checks the formula when it answers) |
| `[charts]` | `(boolean\|GridCharts)` | charts of the grid: a chart docked beside (dock right) or under (bottom) the grid, of its last range or its pivot, with a settings pane; with crossFilter a click on a mark of a pivot chart filters the grid; open docks one at once, else grid.charts.open('range' \| 'pivot') does; the part drishti-grid-charts is loaded on first use |
| `[model]` | `GridModel` | draw this model rather than make one |
| `[chrome=true]` | `boolean` | false: the grid alone, without its layout's chrome (no command line, toolbar, wells, function keys, status bar or Explain drawer): a panel inside a page that has its own (the keys, menus and Explain hook still work) |

### `ViewsHook` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `list` | `function(): Promise&lt;{ready: Array&lt;ViewEntry&gt;, mine: Array&lt;ViewEntry&gt;, shared: Array&lt;ViewEntry&gt;}&gt;` |  |
| `open` | `function(ViewEntry): void` | the host lays the view out (and says so) |
| `save` | `function(string, ('personal'\|'shared'), string): Promise&lt;ViewEntry&gt;` | name, scope, shared with (people or role:x) |
| `current` | `function(): ?{name: string, dirty: boolean}` | the view open now, and whether the layout changed since |
| `[revert]` | `function(): void` | back to the view as it was opened |
| `[title]` | `string` | the picker's words ("the layouts for this cube") |

### `ViewEntry` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `name` | `string` |  |
| `[detail]` | `string` | what it shows (MGMT Desk › Book · VaR, ES) |
| `[badge]` | `string` | personal, shared · desk head |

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

# drishti-grid-tools

The grid's optional tools, moved out of the view: find in the grid, the batch editing bar, the set filter panel and the advanced filter builder; a lazy part the grid asks for the first time each is used

Bundle `elements/drishti-grid-tools/drishti_grid_tools.js`, global `Drishti.elements.grid_tools`, declarations `elements/drishti-grid-tools/drishti-grid-tools.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 4.0.0, bundle 35,723 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-grid-model`](drishti-grid-model.md) |
| Provides | `grid.tools`: `find`, `batch`, `setfilter`, `advanced`, `spans`, `align`, `frameworks` |

## drishti_tools-find.js

### `attachFind(v)`

Puts the find bar on a grid.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` | the Grid |

Returns `{open: function(): void, close: function(): void, bar: Element}`.

## drishti_tools-batch.js

### `attachBatch(v)`

Puts the batch bar on a grid (it shows only while there is something unsaved).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` | the Grid |

Returns `{bar: Element, save: function(): Promise&lt;*&gt;, discard: function(): number, problems: function(): Array}`.

### `batchWords(cells, rows)`

The words of a batch's state.

| Parameter | Type | Meaning |
|---|---|---|
| `cells` | `number` | unsaved cells |
| `rows` | `number` | rows with unsaved cells |

Returns `string`: "" when there is none.

## drishti_tools-setfilter.js

### `openSetFilter(v, col, anchor)`

Opens a column's set filter panel under an anchor.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` | the Grid |
| `col` | `Object` | the column |
| `anchor` | `Element` |  |

Returns `void`.

### `keptBy(f, members)`

What a set filter keeps, as the members' texts.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `?Object` | the column's filter |
| `members` | `Array&lt;{text: string, value: *}&gt;` |  |

Returns `Set&lt;string&gt;`: the texts kept (all of them when the filter is not a set filter).

### `setFilterOf(kept, members)`

The set filter for the members kept (null when all are kept).

| Parameter | Type | Meaning |
|---|---|---|
| `kept` | `Set&lt;string&gt;` | texts |
| `members` | `Array&lt;{text: string, value: *}&gt;` |  |

Returns `?Object`.

## drishti_tools-spans.js

### `attachSpans(view)`

Puts row spanning on a grid.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the Grid |

Returns `{mark: function(): void}`.

### `rowSpanOf(col, row, index)`

How many rows a column's cell takes at a row (1: its own).

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` | a normalized column |
| `row` | `Object` | the record |
| `index` | `number` | the row's place |

Returns `number`: at least 1.

### `spanCovering(spanAt, r, lo)`

Where the span that covers a row starts, and its length.

| Parameter | Type | Meaning |
|---|---|---|
| `spanAt` | `function(number): number` | the span a row's own cell asks for (1: none) |
| `r` | `number` | the row |
| `lo` | `number` | the first row to look at |

Returns `{start: number, span: number}`: start === r with span 1 when no span covers it.

## drishti_tools-align.js

### `alignGrids(views, o)`

Keeps the columns of grids in step.

| Parameter | Type | Meaning |
|---|---|---|
| `views` | `Object[]` | two or more Grids |
| `[o]` | `{scroll: (boolean\|undefined), what: (string[]\|undefined)}` | scroll: follow the horizontal scroll (default true); what: a part of ['width', 'order', 'pinned', 'visible'] (default all four) |

Returns `{release: function(): void, views: Object[]}`.

## drishti_tools-frameworks.js

### `eventName(name)`

The DOM event of a grid event name (cellClicked: drishti:cell-clicked).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

### `propEvent(prop)`

The grid event a React prop stands for (onCellClicked: cellClicked).

| Parameter | Type | Meaning |
|---|---|---|
| `prop` | `string` |  |

Returns `?string`: the event name, or null when the prop is no event handler.

### `bindGrid(el, s)`

Binds &lt;drishti-grid&gt; to options, attributes and event handlers (the one place the three adapters share).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the &lt;drishti-grid&gt; element |
| `[s]` | `{options: Object, layout: string, density: string, on: Object&lt;string, Function&gt;}` | the state to show |

Returns `{set: function(Object): void, release: function(): void}`: set(state) applies a changed state (listeners are swapped, options are set only when they changed).

### `reactGrid(React)`

The React component: reactGrid(React) gives a function component taking options, layout, density, className, style and onCellClicked, onSelectionChanged ... (every on + grid event name); a ref gives the &lt;drishti-grid&gt; element (its .grid once drishti:ready fired).

| Parameter | Type | Meaning |
|---|---|---|
| `React` | `{createElement: Function, forwardRef: Function, useRef: Function, useEffect: Function, useImperativeHandle: Function}` |  |

Returns `Function`.

### `vueGrid(Vue, events)`

The Vue 3 component: vueGrid(Vue) gives a component with props options, layout, density; it re-emits every grid event under its kebab name (@cell-clicked) with the event's detail.

| Parameter | Type | Meaning |
|---|---|---|
| `Vue` | `{defineComponent: Function, h: Function, ref: Function, onMounted: Function, onBeforeUnmount: Function, watch: Function}` |  |
| `events` | `string[]` | the grid event names to re-emit (GRID_EVENTS and VIEW_EVENTS are a good list) |

Returns `Object`.

### `angularGrid(el, zoneRun)`

The Angular binding: an Angular directive cannot be written without Angular's decorators, so this gives the function the application's own directive calls: angularGrid(elementRef.nativeElement, zoneRun) returns {set(state), release()}. In a standalone component: add CUSTOM_ELEMENTS_SCHEMA, put &lt;drishti-grid #g&gt;&lt;/drishti-grid&gt; in the template and call set in ngAfterViewInit and ngOnChanges; zoneRun wraps each handler (NgZone.run) when given.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `[zoneRun]` | `function(Function): *` |  |

Returns `{set: function(Object): void, release: function(): void}`.

## drishti_tools-advanced.js

### `openAdvancedFilter(v)`

Opens the advanced filter dialog.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` | the Grid |

Returns `HTMLDialogElement`.

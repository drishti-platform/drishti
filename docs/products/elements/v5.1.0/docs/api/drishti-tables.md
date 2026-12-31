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

# drishti-tables

Document tables: a page's own tables sorted, filtered, selected and paged without a grid (docTable, docPivot, enhanceDocTables, consoleTables, rowSelection), and the plain renderer that serves tests and print

Bundle `elements/drishti-tables/drishti_tables.js`, global `Drishti.elements.tables`, declarations `elements/drishti-tables/drishti-tables.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 50,151 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-inputs-core`](drishti-inputs-core.md) |

## drishti_plain-render.js

### `renderWindow(grid)`

The window the viewport draws: its rows and columns and every cell's text.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `import('./drishti_grid.js').GridModel` |  |

Returns `{first: number, last: number, columns: Object[], cells: string[][], offset: number}`.

### `renderText(grid)`

The window as text, a line per row, cells by " \| ", headings first.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `import('./drishti_grid.js').GridModel` |  |

Returns `string`.

### `renderHtml(grid)`

The window as plain table markup (escaped), with the grid roles a screen reader needs.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `import('./drishti_grid.js').GridModel` |  |

Returns `string`.

## drishti_doc-table.js

### `docTable(doc, d, hooks)`

A table panel's table (the macro table): plain, or a tree when the data says expand (rows with children, open to that depth).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `d` | `Object` | the panel's data: columns, numeric, rows ({cells, highlight, path, pick, ev, children}), total, more, expand, search |
| `[hooks]` | `DocTableHooks` |  |

Returns `HTMLElement`: div.tbl-wrap holding the table.

### `docPivotable(doc, panel, hooks)`

A table that offers Pivot (the macro pivotable): the table, and under it the link to the pivot screen on the panel's rows when the data names a pivot source.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `panel` | `{id: string, title: string, data: Object}` |  |
| `[hooks]` | `DocTableHooks` |  |

Returns `(HTMLElement\|HTMLElement[])`: the table, or the table and the Pivot link.

### `docDrill(doc, panel, hooks)`

A table whose data has levels (the macro drill): one level shows at a time, the breadcrumb above it, a row opens the rows under it. The behaviour is enhanceDocTables'.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `panel` | `{id: string, title: string, data: Object}` | data: columns, numeric, rows (with children and crumb), levels ({title, columns, numeric} per level under the first), total, more, root, search |
| `[hooks]` | `DocTableHooks` |  |

Returns `HTMLElement`: div.drill.

### `heatBucket(v, lo, hi)`

The heat bucket 0..9 of a figure between the smallest and the largest (5 when the scale is flat), rounded half up as the server rounds.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |
| `lo` | `number` |  |
| `hi` | `number` |  |

Returns `number`.

### `docPivot(doc, d, hooks)`

The pivot kind's table (the macros pivot and pivot_table): rows by one field, or nested by several (the plain table, which a host's pivot grid may redraw from data-pv-tree), with heat buckets, row totals and the totals row.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `d` | `Object` | the panel's data: by, columns, rows ({label, path, group, cells, values, total}), heat, min, max, totals, more, levels |
| `[hooks]` | `DocTableHooks` |  |

Returns `HTMLElement`.

### `docPlainTable(doc, headRow, rows, o)`

The plain Data table a chart keeps (nothing is only in the picture): in a details element whose summary is "Data", a table that is never sorted (data-plain). A heading is a string (numeric after the first) or {text, num}; a row's first cell is its row heading (o.rowHeader draws it, e.g. an entity link), every other cell a figure (td.mono.num) or {content, cls} for a cell of another class (cls null: none). A row heading that is a Node is drawn as it is.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `headRow` | `Array&lt;(string\|{text: string, num: boolean})&gt;` |  |
| `rows` | `Array&lt;Array&lt;*&gt;&gt;` |  |
| `[o]` | `{summary: string, details: boolean, rowHeader: function(*, number): (Node\|string\|Array)}` | details false: the div.tbl-wrap alone, without the details and its summary |

Returns `HTMLElement`: details.xchart-data (or div.tbl-wrap).

## drishti_doc-behave.js

### `pageInfo(total, page, size)`

A pager's state and words: the page kept inside the pages, the rows it shows, "1–25 of 60" or "No rows match".

| Parameter | Type | Meaning |
|---|---|---|
| `total` | `number` | the rows that pass the filter |
| `page` | `number` | the page asked for (0 first) |
| `size` | `number` | rows a page |

Returns `{page: number, pages: number, first: number, last: number, text: string}`: first and last are row indexes (last exclusive).

### `enhanceDocTables(scope, o)`

Enhances the document tables under a scope (a whole view, or one panel drawn again): tree tables, drills and, with tables on, sorting, filtering and paging on every plain table (not a tree, a drill's table, a pivot or a Data table). Each element once.

| Parameter | Type | Meaning |
|---|---|---|
| `scope` | `(Element\|DocumentFragment\|ShadowRoot)` |  |
| `[o]` | `{tables: boolean, sort: boolean, pageSize: number}` | tables default true (false: no sorting, filter boxes or pages at all); sort default true (false: plain tables are left as drawn, no heading buttons, filter box or pager, for a host whose own table tools take them; trees keep their filter box and drills work); pageSize default 25 |

Returns `void`.

## drishti_doc-console.js

### `consoleTables(root, options)`

The console's table behaviours on every table.tbl under a root (the document or a ShadowRoot), now and as panels are swapped in.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `(Document\|ShadowRoot)` |  |
| `[options]` | `{scope: string, chart: boolean, openChart: function(HTMLTableElement, {visible: function(): HTMLTableRowElement[], filtered: boolean}, HTMLElement): void, columnFilters: Object, storageKey: string}` | scope: the page for remembered state (default the path); chart: offer Chart any table inside a shadow root too; openChart: opens a table as a chart (none: no chart button); columnFilters: the funnels ({attach, say, close}); storageKey: where the rows per page are remembered |

Returns `{scan: function(Node): void, dispose: function(): void}`.

## drishti_doc-select.js

### `rowSelection(t, o)`

The selection of a console table, made once per table.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `HTMLTableElement` | a table with data-select |
| `o` | `{rows: function(): HTMLTableRowElement[]}` | rows: the table's body rows (a row filtered out has __out) |

Returns `?{ids: function(): string[], rows: function(): HTMLTableRowElement[], set: function(Iterable&lt;string&gt;): void, clear: function(): void}`.

## Types of drishti-tables

### `DocTableHooks` : `Object`

What the host draws in a document table: a cell's content, its tone class, a row's extra attributes.

| Name | Type | Meaning |
|---|---|---|
| `[content]` | `function(Object): (Node\|string\|Array)` | a cell's drawn value (default: its text) |
| `[tone]` | `function(Object): string` | a cell's tone class, with its leading space (default: ' t-&lt;tone&gt;' or '') |
| `[rowAttrs]` | `function(Object, number): Object` | extra attributes on a plain table's row (null and false are left out) |

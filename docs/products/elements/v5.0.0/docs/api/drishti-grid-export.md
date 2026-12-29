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

# drishti-grid-export

Export of a grid II: a workbook writer with several sheets, fills, fonts, borders, merged headings and a title row, frozen panes, formulas and totals, outline levels, list validation and deflate; CSV options (separator, quoting, line ending, decimal comma, no heading); a server export hook. A lazy part loaded by the first workbook export

Bundle `elements/drishti-grid-export/drishti_grid_export.js`, global `Drishti.elements.grid_export`, declarations `elements/drishti-grid-export/drishti-grid-export.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 4.0.0, bundle 37,483 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-grid-model`](drishti-grid-model.md), [`drishti-grid-xlsx`](drishti-grid-xlsx.md) |
| Provides | `grid.export`: `workbook` |

## drishti_workbook.js

### `toWorkbook(sheets, o)`

The workbook as bytes, every part stored.

| Parameter | Type | Meaning |
|---|---|---|
| `sheets` | `Array&lt;Object&gt;` | see workbookParts |
| `[o]` | `Object` | see workbookParts |

Returns `Uint8Array`.

### `toWorkbookDeflated(sheets, o)`

The workbook as bytes, every part deflated (a context without CompressionStream stores).

| Parameter | Type | Meaning |
|---|---|---|
| `sheets` | `Array&lt;Object&gt;` | see workbookParts |
| `[o]` | `Object` | see workbookParts |

Returns `Promise&lt;Uint8Array&gt;`.

### `WORKBOOK_TYPE`

The media type of an .xlsx file.

## drishti_formats.js

### `toCsvWith`

The table as CSV text, with options: drishti-values' toCsv (separator, quote, eol, decimal, heading, bom, formatted). One writer.

### `serverExport(model, hook, o)`

The file made by the host's server: the hook gets what the grid shows (the state, the shown columns, the format) and answers with the file. Nothing is made in the page.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object` | a grid model |
| `hook` | `function(Object): (Promise&lt;(string\|Uint8Array\|Blob)&gt;\|string\|Uint8Array\|Blob)` |  |
| `[o]` | `{format: ('xlsx'\|'csv'), sheetName: string}` |  |

Returns `Promise&lt;(string\|Uint8Array\|Blob)&gt;`.

### `tableOf(model)`

The table to export from a grid model (shown columns and rows as shown).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `{toTable: function(): Object}` |  |

Returns `Object`.

## drishti_print.js

### `toPdf(table, o)`

The table as a PDF (bytes): a page per layout page, the heading row repeated, the title, header and footer, numbers right-aligned, bold rows (groups, totals).

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `Object` | toTable's answer |
| `[o]` | `Object` | pageSetup's options |

Returns `Uint8Array`.

### `printHtml(table, o)`

A print document for the browser's own print dialog: @page with the paper, orientation and margins, the heading row repeated on every page (thead), rows that do not split, the title, and the header and footer as page margin boxes ({page}, {pages}); numbers right-aligned, bold rows, the first column indented by the row's level.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `Object` |  |
| `[o]` | `Object` | pageSetup's options |

Returns `string`: an HTML document.

### `printTable(table, o)`

Prints the table with the browser's print dialog: a hidden frame holding printHtml, printed, then removed.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `Object` |  |
| `[o]` | `Object` | pageSetup's options, and doc (the Document to print from; default the page's) |

Returns `Promise&lt;{pages: number}&gt;`: when the dialog has been asked for (the page count is the PDF layout's, a guide).

### `layout(table, o)`

Lays a table out on pages: the same answer for the PDF and for a test. Columns are as wide as the grid's own columns (width px) or their content; a table wider than the page is shrunk to it (fit 'width', not below 40 percent, then its columns split) or split into bands of columns with the first column repeated (fit 'none').

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `Object` | toTable's answer: {columns:[{header,type,format,width}], rows, levels, bold} |
| `[o]` | `Object` | pageSetup's options |

Returns `{setup: Object, page: number[], pages: Array&lt;{band: number, from: number, to: number, cols: number[], number: number}&gt;, scale: number, widths: number[], rowHeight: number, headHeight: number, bands: number[][], bodyHeight: number}`.

### `pageSetup(o)`

The page setup with every default filled in and every value checked.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `Object` | paper (a4), orientation (portrait\|landscape; default landscape when the table is wider than tall), margins (mm: a number or {top,right,bottom,left}; default 12), fit ('width': shrink a wide table to the page; 'none': split its columns across pages with the first column repeated; or a scale 0.4..2), fontSize (pt, 8), repeatHeader (true), gridlines (true), title, header and footer ({left, center, right} with {page} {pages} {title} {date}), date, zebra (false), dir (ltr\|rtl) |

Returns `Object`.

### `textWidth(s, size, bold)`

The width of a text in points at a font size.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `string` |  |
| `size` | `number` |  |
| `[bold]` | `boolean` |  |

Returns `number`.

### `PAPER`

The paper sizes in points (portrait).

## drishti_zip.js

### `deflateRaw(bytes)`

Raw deflate of bytes, or null where the platform has no CompressionStream.

| Parameter | Type | Meaning |
|---|---|---|
| `bytes` | `Uint8Array` |  |

Returns `Promise&lt;?Uint8Array&gt;`.

### `zipEntries(files, o)`

The zip of entries: drishti-grid-xlsx's zipStore, each entry deflated first when it gets smaller.

| Parameter | Type | Meaning |
|---|---|---|
| `files` | `Array&lt;{name: string, data: (Uint8Array\|string)}&gt;` |  |
| `[o]` | `{deflate: boolean}` | deflate: compress each entry that gets smaller (default false) |

Returns `Promise&lt;Uint8Array&gt;`.

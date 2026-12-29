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

# drishti-grid-xlsx

The grid's plain Excel writer, moved out of the grid model: one sheet, stored (numbers stay numbers with the column's format, dates are dates, a bold frozen heading row, outline levels), with the zip writer and the Excel number formats the workbook writer of drishti-grid-export builds on; a lazy part loaded by the first Excel export

Bundle `elements/drishti-grid-xlsx/drishti_grid_xlsx.js`, global `Drishti.elements.grid_xlsx`, declarations `elements/drishti-grid-xlsx/drishti-grid-xlsx.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 4.0.2, bundle 14,251 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-grid-model`](drishti-grid-model.md) |
| Provides | `grid.xlsx`: `plain` |

## drishti_xlsx.js

### `crc32(b)`

CRC-32 of bytes (the zip's checksum).

| Parameter | Type | Meaning |
|---|---|---|
| `b` | `Uint8Array` |  |

Returns `number`.

### `zipStore(files)`

A zip archive of files, stored (no compression).

| Parameter | Type | Meaning |
|---|---|---|
| `files` | `Array&lt;{name: string, data: (Uint8Array\|string), method: number, size: number, crc: number}&gt;` | an entry may arrive compressed already (method 8, with its size and crc before compression; drishti-grid-export does that) |

Returns `Uint8Array`.

### `excelFormat(c)`

A column's Excel number format: from its named format (decimals, grouping, a sign always, a percentage), or its options.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `{type: string, format: *}` |  |

Returns `?string`: null: General.

### `toXlsx(t, o)`

The table as an Excel workbook (.xlsx bytes).

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `ExportTable` |  |
| `[o]` | `{sheetName: string, title: string}` | sheetName default "Data" |

Returns `Uint8Array`.

```js
const bytes = toXlsx(table); new Blob([bytes], {type: XLSX_TYPE})
```

## Types of drishti-grid-xlsx

### `ExportTable` : `import('../../drishti-values/src/drishti_files.js').ExportTable`

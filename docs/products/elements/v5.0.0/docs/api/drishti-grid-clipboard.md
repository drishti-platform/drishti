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

# drishti-grid-clipboard

The clipboard's HTML table form of a grid: a block of cells written as a table and a spreadsheet's table read back as cells, a lazy part loaded by a grid on its first copy or paste

Bundle `elements/drishti-grid-clipboard/drishti_grid_clipboard.js`, global `Drishti.elements.grid_clipboard`, declarations `elements/drishti-grid-clipboard/drishti-grid-clipboard.d.ts`; layer 1, stability [stable](../POLICY.md#stability-tiers), since 4.0.0, bundle 4,753 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |
| Provides | `grid.clipboard`: `html` |

## drishti_html.js

### `toHtmlTable(grid)`

Cells as an HTML table (the clipboard's text/html form): one row per line, one cell per td; text only, no style.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Array&lt;Array&lt;*&gt;&gt;` | rows of cell text |

Returns `string`.

### `parseHtmlTable(html)`

The first table of an HTML text as rows of cell text (th and td; a colspan or rowspan repeats the value over the cells it covers); null when there is no table.

| Parameter | Type | Meaning |
|---|---|---|
| `html` | `string` |  |

Returns `?string[][]`.

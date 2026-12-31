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
# Export

```example export-pivot
```

The toolbar's Export menu offers CSV, a workbook, a PDF of the grid as shown and printing. From code:

```js
const csv = grid.model.exportCsv({ formatted: true });            // text of the grid as shown
grid.model.exportXlsx({ sheetName: 'Trades' }).then((bytes) => {   // a Uint8Array: the .xlsx file
  const url = URL.createObjectURL(new Blob([bytes]));
  // offer url as a download
});
```

- The workbook is written in the browser by Elements' own writer, with no dependency; `exportServer` hands the job to your server when every row
  of a server-side grid is wanted, and `exportTitle` titles the workbook.
- `printSetup` sets paper, orientation and fit for the PDF and for printing.
- What is exported is what the reader sees: the same columns, order, filters and groups.

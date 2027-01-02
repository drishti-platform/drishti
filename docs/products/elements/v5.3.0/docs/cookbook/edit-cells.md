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
# Edit cells

```example editing
```

```js
const columns = [
  { field: 'TRADER', header: 'Trader', editable: true, editor: 'select', loadOptions: () => fetchTraders() },
  { field: 'MTM', header: 'MTM', type: 'number', editable: (row) => row.STATUS === 'OPEN' },
];
const grid = new Grid(el, {
  columns, rows, getRowId,
  editing: {
    writeBack: (tx) => fetch('/api/edits', { method: 'POST', body: JSON.stringify(tx) }).then((r) => r.json()),
    undoLimit: 50,
  },
});
grid.on('cellValueChanged', (e) => console.log(e));
```

- `editable` is `true` or a rule per row. `editor` picks the editor (`text`, `number`, `date`, `datetime`, `select`, `checkbox`,
  `largeText`, `code`) or one of your own registered in the `editors` option.
- Enter or F2 starts an edit, Enter commits, Escape cancels, Tab moves to the next editable cell. Ctrl+Z undoes the last edit.
- Each edit becomes a transaction: your `writeBack` hears it and answers; `batch: true` in `editing` keeps edits as unsaved changes until the reader
  saves them, and `fourEyes: true` sends them for approval.
- From code: `grid.model.setCellValue(row, column, value)` (the places of the row and the column in the view) makes the same edit a person would and says whether it was accepted.
- Server-side rows and calculated columns are never editable.

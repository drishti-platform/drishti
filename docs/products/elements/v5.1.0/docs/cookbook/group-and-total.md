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
# Group and total

```example pivot
```

Mark how each figure combines with `agg`, then group by one or more columns:

```js
const columns = [
  { field: 'DESK', header: 'Desk' },
  { field: 'BOOK', header: 'Book' },
  { field: 'NOTIONAL', header: 'Notional', type: 'number', agg: 'sum' },
  { field: 'RATE', header: 'Rate', type: 'number', agg: 'wavg', aggWeight: 'NOTIONAL' },
  { field: 'VAR_99', header: 'VaR 99%', type: 'number', additive: false },   // never summed in the browser
];
const grid = new Grid(el, { columns, rows, getRowId, openLevels: 1, groupFooters: true });
grid.model.setRowGroups(['DESK', 'BOOK']);
```

- `agg` is one of `sum`, `count`, `min`, `max`, `avg`, `first`, `last`, `distinct`, `median` and the others listed in the reference;
  `wavg` with `aggWeight` is a weighted average.
- A figure that cannot be added up (a risk measure, a ratio) says `additive: false`: its group figures come from the server
  (`serverGroupTotals`), never from a sum in the page. Set `clientAggregation: false` to have every figure come from the server.
- `openLevels` says how many levels start open (`-1`: all). `groupFooters` closes each group with a total row; `stickyGroups` keeps the group
  rows in view while scrolling.
- A **grand total row**: `grandTotalAt: 'bottom'` (or `'top'`) with its figures in `grandTotal`, for example the figures your server computed.
- The reader can group by dragging a heading onto the group bar (`groupWell: true`, `headingDrag: true`). `canGroup`, `canPivot` and
  `canAggregate` on a column say what the reader may do with it.
- **A pivot**: `pivot: { rows: ['DESK'], columns: ['CCY'], values: [{ colId: 'NOTIONAL', agg: 'sum' }] }` starts the grid as a cross-table, with
  totals per row and per column group.
- **Tree data**: rows that name their parent use `treeData: true` with `getParentId`; rows that carry their path use `getTreePath`.

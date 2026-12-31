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
# Show a table of data

```example grid
```

Install the release tree (see [Installing and using](../topics/installing.md#install-the-release-tree)) and load the grid library. The page names one script, the kernel;
the loader brings everything the grid requires.

```html
<link rel="stylesheet" href="/vendor/drishti/css/drishti_tokens.css">
<link rel="stylesheet" href="/app.css">                 <!-- your own sheet: #trades { height: 420px; } -->
<script src="/vendor/drishti/elements/drishti-kernel/drishti_kernel.js"></script>
<div id="trades"></div>
<script src="/app.js"></script>
```

```js
// app.js
Drishti.elements.load('drishti-grid-view').then(({ Grid }) => {
  window.grid = new Grid(document.getElementById('trades'), {
    columns: [
      { field: 'TRADE_ID', header: 'Trade' },
      { field: 'DESK', header: 'Desk' },
      { field: 'TRADE_DATE', header: 'Date', type: 'date' },
      { field: 'NOTIONAL', header: 'Notional', type: 'number', format: 'amount0' },
    ],
    rows: trades,                       // an array of plain objects
    getRowId: (row) => row.TRADE_ID,    // a stable id: edits, live updates and selection follow it
  });
});
```

- **A column** is an object: `field` (the row's property), `header`, `type` (`text`, `number`, `date`, `boolean`) and `format` (a named
  format such as `amount0` or `pct2`, number options, or a function of the value and the row). `valueGetter(row)` computes a value;
  `formula: 'NOTIONAL * RATE / 10000'` makes a calculated column.
- **Many rows.** The grid draws only the rows in sight, so a long array is fine. For very large tables hold the rows by column
  (`rowModel: 'columnar'`); for rows that live on a server give a `datasource` instead of `rows` and the grid asks for blocks as the reader scrolls
  (`blockSize`). Which to choose is in [Installing and using](../topics/installing.md#where-a-grids-rows-live-rowmodel).
- **As a web component**: `<drishti-grid>` takes the same object as its `options` property and sends `drishti:ready` with the grid
  ([WEB_COMPONENTS.md](../WEB_COMPONENTS.md)).
- **In a bundler project**: `npm install ./drishti-elements-<version>.tgz` from the release zip, then `import { Grid } from '@drishti/elements/grid-view'`.
  Framework wrappers are described in the framework kits guide (`elements/drishti-kits/`, `docs/api/drishti-kits.md`).
- **Look and layout**: `layout` (`wells`, `panel`, `terminal`), `density` (`comfortable`, `compact`, `terminal`), `title`, and
  `chrome: false` for the grid alone with no toolbar.

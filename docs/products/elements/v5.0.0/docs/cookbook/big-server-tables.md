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
# Page a large table from your server

```example source-memory
```

Give the grid a `datasource` instead of `rows` and it asks for blocks of rows as the reader scrolls. `memorySource` behaves like a server while you build;
swap in `restSource`, `serverSideSource` or `arrowSource` when the endpoint exists.

```js
const source = Drishti.elements.data_core.memorySource(rows, { delay: 30 });
new Drishti.elements.grid_view.Grid(el, { columns, datasource: source, getRowId, blockSize: 100 });
```

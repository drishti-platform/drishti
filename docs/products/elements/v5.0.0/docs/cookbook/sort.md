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
# Sort

```example grid
```

Every column sorts by a click on its heading (ascending, descending, none); Shift+click adds a column to the sort. From code:

```js
grid.model.setSortModel([{ colId: 'DESK', sort: 'asc' }, { colId: 'NOTIONAL', sort: 'desc' }]);
grid.on('sortChanged', (e) => save(e));
```

`sortable: false` on a column turns it off; `comparator(a, b)` gives a column its own order.

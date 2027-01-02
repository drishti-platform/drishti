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
# Let a filter bar drive a grid

```example filter-bar-grid
```

A filter bar and a grid on the same event bus stay in step: the bar says what the reader chose, the grid follows.

```js
const bus = Drishti.elements.kernel.createBus();
const bar = new Drishti.elements.inputs_filters.FilterBar(barHost, { fields, bus });
const grid = new Drishti.elements.grid_view.Grid(gridHost, { columns, rows, getRowId });
const stop = grid.followFilters(bus);   // call stop() when you remove the grid
```

A field's `id` is the column it filters. Load `drishti-inputs-filters` and `drishti-grid-view` first.

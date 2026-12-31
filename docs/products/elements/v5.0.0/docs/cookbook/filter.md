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
# Filter

```example filter-bar-grid
```

Every column filters from its menu (`filterable: false` turns it off). From code, a filter per column id:

```js
grid.model.setFilterModel({
  DESK: { type: 'set', values: ['RATES', 'CREDIT'] },
  NOTIONAL: { type: 'number', op: 'gte', value: 1000000 },
  TRADE_DATE: { type: 'date', op: 'between', value: 'startOfMonth', valueTo: 'today' },
});
grid.model.setQuickFilter('libor');     // words across the shown columns
```

- Filter kinds: `text` (`contains`, `equals`, `startsWith` and others), `number` and `date` (`equals`, `lt`, `lte`, `gt`, `gte`,
  `between`), `set` (the members kept), `blank`, `list`, and `compound` (two conditions of one column joined by `and` or `or`). A date may
  be relative: `today`, `today-7d`, `startOfQuarter`.
- `filterRow: true` adds a row of filter inputs under the headings.
- `advancedFilter: true` adds a builder for conditions over several columns;
  `grid.model.setAdvancedFilter("DESK = 'RATES' AND (QTY > 5 OR QTY < -5)")` sets one from code.
- `grid.on('filterChanged', fn)` tells you when the filter changed.

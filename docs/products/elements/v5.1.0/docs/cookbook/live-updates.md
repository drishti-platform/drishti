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
# Live updates

```example live-feed
```

Give the grid a `getRowId`, then send it changes by id as they arrive from your server:

```js
grid.model.applyChanges({ add: [newRow], update: [changedRow], remove: ['T-1007'] });   // at once
feed.onmessage = (m) => grid.model.queueChanges(JSON.parse(m.data));                  // gathered over a few milliseconds
grid.on('rowsChanged', (e) => console.log(e.changes));                                  // what changed, cell by cell
```

- `queueChanges` turns thousands of updates a second into one refresh; `live: { asyncWaitMs, flashMs }` sets how long it gathers and how long a
  changed cell flashes up or down.
- Sorting, filtering and groups stay right as rows change: a row moves only when its sort or filter values changed.
- The DOM event `drishti:rows-changed` carries the same news to code that listens on the element.
- For live sets that are too large for the page, the window row model and the events libraries keep a moving slice in step with the server
  (see the [grid guide](../guides/grid.md) and the [events guide](../guides/events.md)).

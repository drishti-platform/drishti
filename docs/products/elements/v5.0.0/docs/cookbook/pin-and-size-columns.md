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
# Pin and size columns

```example showcase-blotter-live
```

```js
{ field: 'TRADE_ID', header: 'Trade', pinned: 'left', width: 110, fixedPin: true }
{ field: 'COMMENT', header: 'Comment', flex: 1, minWidth: 160, wrap: true }
{ field: 'NOTIONAL', header: 'Notional', type: 'number', width: 130, resizable: false }
```

- `pinned`: `'left'` or `'right'` keeps the column in view while the others scroll.
- `width`, `minWidth`, `maxWidth` in pixels; `flex` shares the width the other columns leave; `resizable: false` stops dragging the edge.
- `fixedPin` keeps a column in its pinned area; `fixedPlace` keeps it where it is; `movable: false` stops its heading from being dragged.
- `hidden: true` hides a column; the side panel (`sidePanel: true`) lets the reader show, hide, pin and size every column.
- Column groups: `group: 'Risk'` on several columns puts one heading above them; `showWhen: 'open'` or `'closed'` shows a column only while the
  group is open or closed.
- Row height: `density`, or `rowHeight` in pixels; `getRowHeight(row)` or `rowHeightRules` for rows of different heights.
- `grid.on('columnResized', fn)`, `grid.on('columnPinned', fn)` and `grid.on('columnMoved', fn)` tell you what the reader changed.

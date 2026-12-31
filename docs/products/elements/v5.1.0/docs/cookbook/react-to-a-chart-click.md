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
# React to a click on a chart

Draw a chart, then ask the chart object to tell you when a mark is clicked.

```js
const el = document.querySelector('drishti-chart');
el.addEventListener('drishti:ready', (event) => {
  event.detail.chart.on('markClicked', (mark) => {
    console.log(mark.ids);                 // the row ids behind the clicked mark
  });
});
el.spec = { kind: 'bar', data: { rows }, x: 'region', y: 'total' };
```

Add the listener before you set `spec`, so you do not miss `drishti:ready`. A click also selects the mark; Ctrl or Shift adds to the selection. Set `onClick: 'none'` in the spec to leave the selection alone.

```example chart-treemap
```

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
# Server-side drawing

Every library's entry module imports under Node with no `window` and no `document`, and leaves neither behind. So a server-side render, a bundler or a test runner can import them without errors.

Drawing needs a browser: a component is made in the page. In a server-rendered application, render the empty tag on the server and give it its data in the browser, after the page has loaded.

```html
<drishti-chart id="sales"></drishti-chart>
```

```js
document.getElementById('sales').spec = { kind: 'bar', data: { rows }, x: 'region', y: 'total' };
```

What a server can do without a browser:

- Build and check a ViewModel with `drishti-views-spec` (`view()`, `validate()`), then send it to the page to be painted.
- Build a chart's options from a spec in code, for tools that only need the data of a drawing.

In React, Vue, Angular and Svelte use the kit components ([KITS.md](../KITS.md)); they bind properties after the element is on the page.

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
# Getting started

This page takes you from an empty folder to a working grid and a few inputs, in about ten minutes. You need a web server that serves static
files and a browser. There is no build step and nothing is fetched from a public registry or CDN.

## 1. Get the files

Download the release zip and check it against the `SHA256SUMS.txt` published with it, then unzip it where your web server serves static files,
for example `/vendor/drishti/`. (To build the same tree from the repository: `python3 tools/elements/cli.py dist --out dist`.)

```bash
sha256sum --ignore-missing -c SHA256SUMS.txt
```

## 2. Make a page

A page names one script, the kernel. It loads every other library, its style sheets and its engines when you ask.

```html
<!doctype html>
<meta charset="utf-8">
<title>Trades</title>
<link rel="stylesheet" href="/vendor/drishti/css/drishti_tokens.css">
<link rel="stylesheet" href="/app.css">
<script src="/vendor/drishti/elements/drishti-kernel/drishti_kernel.js"></script>
<div id="trades"></div>
<script src="/app.js"></script>
```

```css
/* app.css: a grid fills the height you give it */
#trades { height: 420px; }
```

```js
// app.js
Drishti.elements.load('drishti-grid-view').then(({ Grid }) => {
  new Grid(document.getElementById('trades'), {
    columns: [
      { field: 'TRADE_ID', header: 'Trade' },
      { field: 'DESK', header: 'Desk' },
      { field: 'NOTIONAL', header: 'Notional', type: 'number', format: 'amount0' },
    ],
    rows: [
      { TRADE_ID: 'T-1', DESK: 'Rates', NOTIONAL: 25000000 },
      { TRADE_ID: 'T-2', DESK: 'Credit', NOTIONAL: 5000000 },
      { TRADE_ID: 'T-3', DESK: 'FX', NOTIONAL: 12000000 },
    ],
    getRowId: (row) => row.TRADE_ID,
  });
});
```

Open the page through the web server (not from `file://`). You can sort by clicking a heading, filter from the column menu and move with the
arrow keys. If nothing is drawn, look at the browser's console: the usual cause is a wrong path to the kernel script or a host element with no height.

## 3. Use a component as an HTML tag

Every component with a tag is also a custom element. Load its library, then write the tag; objects go in the `options` property.

```html
<drishti-select id="ccy" label="Reporting currency"></drishti-select>
```

```js
Drishti.elements.load('drishti-inputs-core').then(() => {
  const ccy = document.getElementById('ccy');
  ccy.options = { options: ['USD', 'EUR', 'GBP'], value: 'USD' };
  ccy.addEventListener('drishti:change', (e) => console.log('picked', e.detail.value));
});
```

- Events are DOM events named `drishti:<name>`; the data is in `event.detail`.
- `el.value` reads and sets an input's value; `el.component` is the full programming interface.
- The value inputs are form-associated: with a `name` inside a `<form>` they are submitted, reset and turned off with it
  ([inputs in a form](../guides/inputs.md#in-a-form)). `<drishti-form>` draws a whole form from a schema and gathers its own fields.

## 4. React, Vue, Angular or Svelte

The framework kits wrap the same elements with typed properties and handlers; see [using a framework](../KITS.md). With a bundler, install the
tarball of the release zip from its path (`npm install ./drishti-elements-<version>.tgz`) and import `@drishti/elements/grid-view`.

## 5. Choose what you load

| You want | Load |
|---|---|
| a grid, pivot, export, editing | `drishti-grid-view` |
| everyday controls (select, tabs, buttons ...) | `drishti-inputs-core` |
| date and time fields | `drishti-inputs-dates` |
| forms from a schema | `drishti-inputs-forms` |
| a filter bar for a whole screen | `drishti-inputs-filters` |
| charts | `drishti-chart-core` |

Each brings what it requires. Sizes are listed in [libraries and sizes](../LIBRARIES.md); to ship one script and one sheet, see
"Pick libraries: two files" in the [installation notes](installing.md).

## Where next

- [Theming](theming.md): your colours and densities.
- [Accessibility](accessibility.md): keys and what a screen reader hears.
- [Testing your page](testing.md).
- The [gallery](../../gallery/drishti_gallery.html): every component running, with its code.

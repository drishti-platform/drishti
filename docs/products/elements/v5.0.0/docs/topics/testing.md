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

# Testing your page

Test in three layers: the logic without a browser, the page in a real browser, and accessibility.

## 1. Logic, without a browser

Every library's module can be imported under Node with no `window` and no `document`, and the grid's engine does its sorting, filtering,
grouping and export there. Test your column definitions and totals here: it is fast and needs nothing installed beyond Node.

```js
import test from 'node:test';
import assert from 'node:assert/strict';
import { createGridModel } from './vendor/drishti/elements/drishti-grid-model/src/drishti_index.js';

test('totals by desk', () => {
  const model = createGridModel({
    rows: [{ id: '1', desk: 'Rates', mtm: 10 }, { id: '2', desk: 'Rates', mtm: 5 }, { id: '3', desk: 'FX', mtm: 1 }],
    getRowId: (r) => r.id,
    columns: [{ field: 'desk', header: 'Desk' }, { field: 'mtm', header: 'MTM', type: 'number', agg: 'sum' }],
  });
  model.setRowGroups(['desk']);
  const csv = model.exportCsv({ formatted: false, bom: false });
  assert.match(csv, /Rates,15/);
  assert.match(csv, /FX,1/);
});
```

Run it with `node --test`. Drawing needs a browser; a component is made in the page.

## 2. The page, in a browser

Use your usual browser test tool. Three things make Elements easy to drive:

- **Wait for readiness.** An element raises `drishti:ready` when it has drawn; a grid's carries `detail.grid`. Do not wait a fixed time.
  Listen before the element is added to the page, or check `el.component` first.
- **Act as a person does** (click, type, press keys) and assert on what is shown: find controls by their role and name, such as the button
  "Approve report" or the combobox "Reporting currency".
- **Assert on events** for what your code receives: `drishti:change` carries the new value in `detail`.

```js
const el = document.querySelector('drishti-select');
const next = new Promise((resolve) => el.addEventListener('drishti:change', (e) => resolve(e.detail.value), { once: true }));
// ... drive the control as a reader would, then:
const value = await next;
```

For a server-backed screen, give the component a stand-in function (a `source`, a `datasource`, a `decide` hook) that resolves known data, so the
test needs no server.

## 3. Accessibility

Walk the page with the keyboard in the test (Tab, arrows, Enter, Escape) and assert that focus lands where you expect and that every control has
a name. See [accessibility](accessibility.md) for the keys.

## Strict security policy

Test under the policy you will ship. Elements needs no inline script, no inline style and no `unsafe-eval`:
`default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:`.

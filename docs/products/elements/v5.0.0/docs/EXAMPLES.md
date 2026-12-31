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
# Writing a gallery example

Every example of the gallery, of a component page and of a recipe has one source: its **descriptor** in a demo file
(`gallery/drishti_gallery-demos-*.js`). The gallery draws it, the example frame draws it, the browser test draws it, and the code a reader copies
(plain JavaScript, React, Vue, Angular and Svelte) is written from it. There is no second copy to keep in step.

## A demo and its examples

A demo is one page of the gallery (one component, one options panel); its examples are descriptors.

```js
demos.push({
  id: 'select', library: 'drishti-inputs-core', title: 'Select',
  summary: 'One value from a list: arrows, Home and End, type-ahead, groups; a search on top of a long list.',
  about: 'drishti_select.js', types: ['SelectOptions'],
  examples: [{
    id: 'select-currencies',                                  // unique and stable: pages name it
    title: 'Currencies, G10 and emerging', words: 'Two lines under the heading.',
    element: {
      tag: 'drishti-select',
      attrs: { label: 'Reporting currency' },                 // attributes, by attribute name
      props: { options: { options: { $data: 'currencies' }, value: 'USD', search: 'auto' } },
      on: { change: function (detail, event) { console.log('picked', detail.value); } }
    },
    after: function (el, data) { el.focus(); }                // optional steps once the element is in the page
  }]
});
```

A library with no custom element is shown with a class:

```js
{ id: 'sparkline-pnl', title: 'P&L as a sparkline', component: 'drishti-chart-kinds#Sparkline',
  options: { width: 240 },
  create: function (host, data, options) { return new Drishti.elements.chart_kinds.Sparkline(host, options); } }
```

## Samples: `data.<name>`

Rows, long lists and stand-ins for a server (an Explain call, a search, a datasource) are **samples**, registered once
(`gallery/drishti_gallery-datasets.js`, or at the top of a demo file):

```js
Drishti.gallery.dataset('currencies', { words: '24 currencies, G10 and emerging (your list)', make: (G) => [ /* ... */ ] });
```

A descriptor writes `{ $data: 'currencies' }` where the value goes; the page puts the sample there, and the printed code reads `data.currencies`
with one comment line saying what a real page passes instead.

## The rules

- Functions (handlers, `after`, `create`, functions inside options) are printed from their own text, so they use only their parameters, `data`,
  `Drishti.elements` and the browser. A helper of the demo file inside one is refused by the tests: put it in a sample instead.
- Attributes, properties and events are the element's own (its row in the kits' table, `docs/WEB_COMPONENTS.md`).
- There is no hand-written `code` field: the tests refuse it.
- `node --test tests/elements/examples-code.test.mjs` checks every example in a second; `tests/test_elements_examples_browser.py` draws each one
  in its frame (no page error, a clean keyboard and ARIA check, each handler reached).

## Where an example appears

- In the gallery: its demo's Examples tab, with the five forms, Copy, Open in playground and Edit the code.
- Alone in a frame: `gallery/drishti_example-frame.html#<example id>` (`?theme=light|terminal|contrast`, `?dir=rtl`).
- In a showcase: `gallery/showcase/drishti_showcase-<id>.js` composes examples by id over one set of samples, with a `wire` that joins them;
  the showcase is listed in `gallery/showcase/drishti_showcase-index.js`.
- The landing page's pictures are taken in a browser by `tools/docs/gallery_thumbs.py --write`; `--check` says which are missing or stale.

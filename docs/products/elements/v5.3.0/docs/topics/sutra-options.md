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
# Option schemas and the kinds manifest

Elements publishes, as data, what a screen written in Sutra may say about each custom element: its options and their types, the events it
raises, the places rows go, and what only a page's script may set. A host reads these files to check a screen before it draws it; a Sutra
author reads them to know what to write. They are generated from the components' own JSDoc, so nobody keeps a second copy.

| File in the release | What it holds |
|---|---|
| `elements/drishti_kinds.json` | one manifest per element: `el.<name>`, its tag and library, whether it is offered, each option's class, the events and their details, the two-way binds, the data places, and the SHA-256 of every schema file |
| `elements/<library>/drishti_options.schema.json` | one JSON Schema per element (`$defs/<tag>`), with copies of the types it uses |

The exact format (the fields, the schema subset and the generator) is in the [option schema reference](../../tools/elements/option_schemas/README.md).
The Sutra side is level 1.11 of the Rachana specification, the `elements` profile.

## For a host

- Read `drishti_kinds.json`, check the SHA-256 of each schema file it names, and refuse a manifest version or schema subset you do not know.
- Serve rows through the screen's `data:` entries, and set addresses (a map folder, a route, a live feed) yourself: a Sutra never gives one.
- Set code from your own page script: functions, DOM nodes and live objects (a grid's cell editing, clipboard, editors and server pivot,
  a button's action) are never written in a Sutra.
- The schemas say nothing about where an element runs. A sandboxed code frame keeps its own policy.

Names a screen or a script supplies as attributes pass the kernel's `attrAllowed`: no `on*` handler, `style`, `src`, `srcdoc` or
`formaction`, and only names on its allow-list. Rows are drawn as text. The one option drawn as markup (a comment thread's message bodies)
takes rows of the data entry and draws them as DOM nodes, never as HTML.

## For a Sutra author

Every option has one class:

| Class | You write |
|---|---|
| `value` | a literal (columns, a chart spec, steps) |
| `expression` | a scalar, as a literal or a Rachana expression over the screen |
| `data` | nothing: rows come from the panel's `data:` entry |
| `code-only` | nothing: a page's script sets it |

An option the manifest marks `host` (an address, a folder, a storage key) is refused in a Sutra. A date is text, `yyyy-mm-dd`
(`IsoDate`), which a Sutra's `date` state takes as it is.

A kind is offered when the element is stable and not a frame for Sutras, the Sutra language has no construct of its own for the job (a tree
panel, tabs, a form with steps), and every required option can be written by a Sutra. A kind that has such a construct says which in `use`.
Kinds that are not offered say why.

Two-way binding is declared by the element: the manifest's `bind` names the property, the event and the detail field. For the select it is
`value` from `change`:

```yaml
rachana: 1.11
sutra: pick-currency
version: 1
title: Orders by currency
state:
  ccy: { type: text, default: USD }
panels:
  - id: ccy
    kind: el.select
    title: Currency
    props:
      label: Currency
      options: [ USD, EUR, INR ]
    bind: { value: ccy }
    alt: "The currency of the orders shown"
```

The same element in a page, with no Sutra:

```js
const select = Drishti.elements.libs['drishti-inputs-core'].selectElement(document, { options: ['USD', 'EUR', 'INR'], label: 'Currency' });
select.addEventListener('drishti:change', (e) => console.log(e.detail.value));
document.querySelector('#toolbar').append(select);
```

[Try the select in the gallery](../../gallery/drishti_gallery.html#mode=docs&c=select&tab=examples). Each element's page under
[components](../components/README.md) lists its options with their words.

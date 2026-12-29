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

# drishti-views-pages

The painters of contract 1.5's documents and states (group, prose, image, alert), the whole-page state and the actions of a table's rows

Bundle `elements/drishti-views-pages/drishti_views_pages.js`, global `Drishti.elements.views_pages`, declarations `elements/drishti-views-pages/drishti-views-pages.d.ts`; layer 5, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 22,855 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-views-core`](drishti-views-core.md), [`drishti-views-kinds`](drishti-views-kinds.md) |
| Asks the registry for (needs) | `views.part` |
| Provides | `views.part`: `pages` |

## drishti_pages.js

### `PAGES_PART`

The part's name.

### `PAGE_KINDS`

The kinds the part draws.

### `paint(kind, body, panel, ctx)`

Draws one panel of a page kind into its body.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `body` | `HTMLElement` |  |
| `panel` | `Object` |  |
| `ctx` | `Object` | the painter's context |

Returns `{dispose: function(): void}`.

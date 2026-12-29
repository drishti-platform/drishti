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

# drishti-views-dense

A table panel drawn as tiles, a line or chips (layout.place[panel].present)

Bundle `elements/drishti-views-dense/drishti_views_dense.js`, global `Drishti.elements.views_dense`, declarations `elements/drishti-views-dense/drishti-views-dense.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 7,559 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-views-core`](drishti-views-core.md) |
| Provides | `views.part`: `dense` |

## drishti_dense.js

### `DENSE_PART`

The part's name.

### `present(body, panel, ctx)`

Draws a table panel as tiles, a line or chips.

| Parameter | Type | Meaning |
|---|---|---|
| `body` | `HTMLElement` | the frame's body |
| `panel` | `Object` |  |
| `ctx` | `Object` | the painter's context (its place names the presentation) |

Returns `{update: function(Object): void, dispose: function(): void}`: update(panel), dispose().

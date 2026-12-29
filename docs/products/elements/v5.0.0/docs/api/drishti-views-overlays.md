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

# drishti-views-overlays

Dialogs and drawers over the view (contract 1.5, part B), the form answer, the form fields of password, checklist, radio, file, code and hidden, and an action's menu

Bundle `elements/drishti-views-overlays/drishti_views_overlays.js`, global `Drishti.elements.views_overlays`, declarations `elements/drishti-views-overlays/drishti-views-overlays.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 37,340 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-views-core`](drishti-views-core.md) |
| Provides | `views.part`: `overlays` |

## drishti_overlays.js

### `OVERLAYS_PART`

The part's name.

### `overlays(handle)`

The overlay manager of a view handle.

| Parameter | Type | Meaning |
|---|---|---|
| `handle` | `Object` | the ViewHandle |

Returns `Object`: the page's overlay manager.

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

# drishti-icons

The one icon library of Drishti Elements: one set (Bootstrap Icons, MIT), drawn as aria-hidden SVG in the colour of the text beside it, on a 16 by 16 grid; Rachana's closed set of icon names names them semantically, a host may draw any Bootstrap Icons id

Bundle `elements/drishti-icons/drishti_icons.js`, global `Drishti.elements.icons`, declarations `elements/drishti-icons/drishti-icons.d.ts`; layer 1, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 182,914 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |
| Provides | `views.part`: `icons` |

## drishti_icons.js

### `ICONS_PART`

The part's name.

### `ICON_NAMES`

Rachana's icon names (the closed set of language level 1.4 and its additions), sorted.

### `ICON_IDS`

Every Bootstrap Icons id the part draws, sorted.

### `ICON_TABLE`

Rachana icon name to Bootstrap Icons id: the one table.

### `iconId(name)`

The Bootstrap Icons id a name draws as: a Rachana name's id, else the name itself when it is an id the part has; '' for neither.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

### `hasIcon(name)`

Whether the part draws a name.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | a Rachana icon name or a Bootstrap Icons id |

Returns `boolean`.

### `iconEl(name, doc)`

An icon: an aria-hidden SVG one em square in the colour of the text beside it (fill: currentColor); null for a name the part does not have. The one API of every caller: the painter, the Shell and a host page.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | a Rachana icon name (limit, breach, counterparty, gene) or a Bootstrap Icons id (gear-wide-connected) |
| `[doc]` | `Document` | the document that will own it; default the global one |

Returns `?SVGElement`.

```js
const ic = Drishti.elements.icons.iconEl('limit'); button.prepend(ic);
```

### `icon(slot, name)`

Draws an icon into an (aria-hidden) slot; a name the part does not have removes the slot, so the words beside it stand alone.

| Parameter | Type | Meaning |
|---|---|---|
| `slot` | `HTMLElement` |  |
| `name` | `string` |  |

Returns `boolean`: whether the name is drawn.

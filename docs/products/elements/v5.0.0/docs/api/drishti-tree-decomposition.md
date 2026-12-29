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

# drishti-tree-decomposition

The decomposition tree: one measure split level by level by the dimension the reader picks

Bundle `elements/drishti-tree-decomposition/drishti_tree_decomposition.js`, global `Drishti.elements.tree_decomposition`, declarations `elements/drishti-tree-decomposition/drishti-tree-decomposition.d.ts`; layer 2, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 11,684 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md) |

## drishti_decomposition.js

### class `Decomposition`

The tree: the root's column, then one column per open split.

#### `new Decomposition(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `DecompositionOptions` |  |

#### `Decomposition.load(depth, split, path)`

Asks column depth anew (its split changed, or its parent was opened), drops those to its right.

| Parameter | Type | Meaning |
|---|---|---|
| `depth` | `number` |  |
| `split` | `?string` |  |
| `path` | `Array&lt;{field: string, value: string}&gt;` |  |

Returns `void`.

#### `Decomposition.open(depth, index)`

Opens a member (its children below, by the next unused split or the one already chosen).

| Parameter | Type | Meaning |
|---|---|---|
| `depth` | `number` |  |
| `index` | `number` |  |

Returns `void`.

#### `Decomposition.splitBy(depth, field)`

Splits column depth by a dimension.

| Parameter | Type | Meaning |
|---|---|---|
| `depth` | `number` |  |
| `field` | `?string` |  |

Returns `void`.

#### `Decomposition.draw()`

Draws the whole strip (columns, then the links over them).

Returns `void`.

#### `Decomposition.resize()`

Draws again at the size the host now has.

Returns `void`.

#### `Decomposition.dispose()`

Empties the host.

Returns `void`.

## Types of drishti-tree-decomposition

### `DecompositionAnswer` : `Object`

One column of the answer the host gives.

| Name | Type | Meaning |
|---|---|---|
| `node` | `{value: ?number, component: ?number, note: (string\|undefined)}` | the node's own figures |
| `children` | `Array&lt;{member: ?string, label: string, value: ?number, component: ?number, others: boolean, note: (string\|undefined)}&gt;` | each member's own figures |
| `additive` | `boolean` | whether the measure adds up (a plain sum) |
| `[sumStandalone]` | `number` | Σ of the members' standalone figures (a measure that does not add), from the server |
| `[diversification]` | `number` | Σ members − node, from the server |
| `[componentLabel]` | `?string` | the name of the component measure, when the source has one |
| `[unit]` | `string` | money, count… |

### `DecompositionOptions` : `Object`

The options of a decomposition tree.

| Name | Type | Meaning |
|---|---|---|
| `title` | `string` | the measure's name (the root box and the first heading) |
| `splits` | `Array&lt;{field: string, label: string}&gt;` | the dimensions the reader may split by |
| `load` | `function({split: ?string, path: Array&lt;{field: string, value: string}&gt;}): Promise&lt;DecompositionAnswer&gt;` | one node's answer, asked of the host |
| `[first]` | `string[]` | the dimensions the columns start with (default: none open, the reader picks) |
| `[format]` | `function(?number, string): string` | a figure in words, given the value and the unit (default: compact) |

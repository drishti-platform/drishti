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

# drishti-tree-compare

Run compare: two span waterfalls aligned by a matching the host gives (or by id), on one shared axis and window, with change tones, a changes-only filter, previous and next change, the deltas of duration and figures, and the table of pairs (a part of the tree family, loaded when a page compares two runs)

Bundle `elements/drishti-tree-compare/drishti_tree_compare.js`, global `Drishti.elements.tree_compare`, declarations `elements/drishti-tree-compare/drishti-tree-compare.d.ts`; layer 5, stability [preview](../POLICY.md#stability-tiers), since 4.0.0, bundle 34,113 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md), [`drishti-tree-core`](drishti-tree-core.md), [`drishti-tree-spans`](drishti-tree-spans.md) |
| Provides | `tree.part`: `compare` |
| Custom elements | `<drishti-spans-compare>` |

## drishti_compare-model.js

### `CHANGES`

The changes the compare knows. A host may use other words (they get the tone given in changeTones, else muted).

### `CHANGE_TONES`

The default tone of each change (tone words of the spans: good, warn, bad, info, muted).

### `CHANGE_WORDS`

The word of each change (a change is never told by its tone alone).

### `CHANGE_MARKS`

The mark of each change, drawn beside its word.

### class `CompareModel`

The compare's state: aligned rows with their changes and deltas, the shared window, the filter, and the layout of a row.

#### `new CompareModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `CompareModelOptions` |  |

#### `CompareModel.onChange(fn)`

Listens to every change (the filter, the window).

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object): void` |  |

Returns `function(): void`: stops it.

#### `CompareModel.row(key)`

One row by key, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |

Returns `?Object`.

#### `CompareModel.visible()`

The rows shown: all, or only those that changed.

Returns `Object[]`.

#### `CompareModel.changes()`

The rows that changed.

Returns `Object[]`.

#### `CompareModel.counts()`

Counts of the rows by change word.

Returns `Object&lt;string, number&gt;`.

#### `CompareModel.setChangesOnly(on)`

Turns the "changes only" filter on or off.

| Parameter | Type | Meaning |
|---|---|---|
| `[on]` | `boolean` | default: toggles |

Returns `boolean`: the state now.

#### `CompareModel.step(key, dir)`

The next row that changed after (dir 1) or before (dir -1) a row of the shown ones (none given: from the start or the end). No wrap: null at the end.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `?string` |  |
| `dir` | `number` | 1 or -1 |

Returns `?Object`.

#### `CompareModel.window()`

The window shared by both runs, as offsets from each run's first start.

Returns `[number, number]`.

#### `CompareModel.zoom(factor, about)`

Zooms both runs about a time.

| Parameter | Type | Meaning |
|---|---|---|
| `factor` | `number` |  |
| `[about]` | `number` |  |

Returns `[number, number]`.

#### `CompareModel.pan(dt)`

Moves both runs by a time.

| Parameter | Type | Meaning |
|---|---|---|
| `dt` | `number` |  |

Returns `[number, number]`.

#### `CompareModel.setWindow(t0, t1)`

Shows all of the time again (or a window).

| Parameter | Type | Meaning |
|---|---|---|
| `[t0]` | `number` |  |
| `[t1]` | `number` |  |

Returns `[number, number]`.

#### `CompareModel.timeAt(x, width)`

The time under a pixel.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `width` | `number` |  |

Returns `number`.

#### `CompareModel.bar(row, side, width, y)`

The bars of a row on a side, as SpansModel lays them out (pixels, clipped to the shared window); null for a side the row does not have.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` |  |
| `side` | `('a'\|'b')` |  |
| `width` | `number` |  |
| `y` | `number` | the row's index in the list drawn |

Returns `?Object`.

#### `CompareModel.table()`

Every pair as a table, the text alternative of the drawing: both labels, the change, start and duration in each run (offsets from its first start), the delta, both statuses and per figure A, B and the delta. Restricted values stay restricted (the caller writes them).

Returns `{head: string[], rows: Array&lt;Array&lt;*&gt;&gt;}`.

### `matchById(a, b)`

The matching of two runs by span id: a span with the same id in both is a pair; the order is run A's trace order, a span only in B follows the span its parent is paired with. A span that is in both runs under another parent is still one pair (the model calls it moved).

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `Object[]` | spans of run A |
| `b` | `Object[]` | spans of run B |

Returns `ComparePair[]`.

## drishti_compare-view.js

### `COMPARE_EVENTS`

Every event the compare emits (on compare.events, and as drishti:compare-&lt;kebab-name&gt; on its host).

### class `SpansCompare`

Two runs compared: the aligned waterfalls, the changes, the deltas, with the plain JavaScript API every host uses (the web component wraps it).

#### `new SpansCompare(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `CompareOptions` |  |

#### `SpansCompare.timeText(t)`

The text of an offset on an axis.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `number` |  |

Returns `string`.

#### `SpansCompare.select(key, o)`

Selects a pair (null: none) and says it.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `?string` |  |
| `[o]` | `{silent: boolean}` |  |

Returns `void`.

#### `SpansCompare.setChangesOnly(on)`

Turns "changes only" on or off.

| Parameter | Type | Meaning |
|---|---|---|
| `[on]` | `boolean` | default: toggles |

Returns `boolean`: the state now.

#### `SpansCompare.goChange(dir)`

Moves focus to the next (dir 1) or previous (dir -1) change from the row in focus; says so when there is none.

| Parameter | Type | Meaning |
|---|---|---|
| `dir` | `number` |  |

Returns `?Object`: the row, or null.

#### `SpansCompare.zoom(factor, about)`

Zooms both waterfalls about the middle or a time.

| Parameter | Type | Meaning |
|---|---|---|
| `factor` | `number` |  |
| `[about]` | `number` |  |

Returns `void`.

#### `SpansCompare.pan(fraction)`

Moves both waterfalls by a fraction of the window (negative: earlier).

| Parameter | Type | Meaning |
|---|---|---|
| `fraction` | `number` |  |

Returns `void`.

#### `SpansCompare.reset()`

Shows all of the time again.

Returns `void`.

#### `SpansCompare.destroy()`

Stops the watchers and empties the host.

Returns `void`.

## drishti_compare-element.js

### `COMPARE_ELEMENT`

The element's tag name.

### `defineCompareElement(registry, win)`

Defines &lt;drishti-spans-compare&gt; in a registry (once; the bundle does it when it loads in a page).

| Parameter | Type | Meaning |
|---|---|---|
| `[registry]` | `CustomElementRegistry` | default: the window's |
| `[win]` | `Window` | the window whose HTMLElement the element extends |

Returns `boolean`: whether it was defined now.

## drishti_index.js

### `COMPARE_PART`

The part's name.

### `install(root)`

Starts drishti-tree-compare in a page (the bundle calls it when it loads): defines &lt;drishti-spans-compare&gt;.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-tree-compare

### `ComparePair` : `Object`

One pair of the matching.

| Name | Type | Meaning |
|---|---|---|
| `a` | `?string` | the id of the span in run A (none: the span is only in B) |
| `b` | `?string` | the id of the span in run B (none: only in A) |
| `[change]` | `string` | the host's word (default: derived by the model) |

### `CompareModelOptions` : `Object`

The options of the compare model.

| Name | Type | Meaning |
|---|---|---|
| `a` | `Object[]` | the spans of run A |
| `b` | `Object[]` | the spans of run B |
| `[pairs]` | `ComparePair[]` | the rows in order; default: matchById(a, b) |
| `[measures]` | `Object[]` | the figures carried beside each span; each shows A, B and its change |
| `[now]` | `function(): number` | the clock open spans grow to (in the unit of the times, the same for both runs) |
| `[tones]` | `Object&lt;string, string&gt;` | status word to tone, as for Spans |
| `[changeTones]` | `Object&lt;string, string&gt;` | change word to tone, added to CHANGE_TONES |
| `[tolerance=0]` | `number` | a duration that differs by no more than this is not a change when the model derives the change |
| `[changesOnly=false]` | `boolean` | only the rows that changed |

### `CompareOptions` : `Object`

The options of the run compare.

| Name | Type | Meaning |
|---|---|---|
| `a` | `Object[]` | the spans of run A (the rows of the spans component) |
| `b` | `Object[]` | the spans of run B |
| `[pairs]` | `import('./drishti_compare-model.js').ComparePair[]` | the matching (default: by id) |
| `[labels]` | `{a: string, b: string}` | the names of the two runs (default "Run A", "Run B") |
| `[measures]` | `Object[]` | figures; each shows A, B and its change |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` | how tight the rows are |
| `[height=360]` | `number` | the rows' viewport in pixels |
| `[now]` | `function(): number` | the clock open spans grow to |
| `[tones]` | `Object&lt;string, string&gt;` | status word to tone |
| `[changeTones]` | `Object&lt;string, string&gt;` | change word to tone |
| `[tolerance=0]` | `number` | a difference in time no larger than this is no change (when the change is derived) |
| `[changesOnly=false]` | `boolean` | show only the rows that changed |
| `[formatTime]` | `function(number): string` | an offset from a run's first start as text |
| `[label]` | `string` | the name for a screen reader (default "Run compare") |
| `[chrome=true]` | `boolean` | false: no toolbar |

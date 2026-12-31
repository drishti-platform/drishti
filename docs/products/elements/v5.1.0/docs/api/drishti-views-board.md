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

# drishti-views-board

A board of cards in columns and lanes

Bundle `elements/drishti-views-board/drishti_views_board.js`, global `Drishti.elements.views_board`, declarations `elements/drishti-views-board/drishti-views-board.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 27,319 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md), [`drishti-views-core`](drishti-views-core.md) |
| Provides | `views.part`: `board` |
| Custom elements | `<drishti-board>` |

## drishti_board.js

### `BOARD_PART`

The part's name.

### `install(root)`

Registers &lt;drishti-board&gt; in a page (the part calls it when it loads); nothing under Node.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Object` | the page's window |

Returns `void`.

## Types of drishti-views-board

### `BoardColumns` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `field` | `string` | the row's field that names its column |
| `order` | `string[]` | the column values, left to right |
| `[labels]` | `Object&lt;string, string&gt;` | the words of a column value |
| `[other='show']` | `('show'\|'hide')` | rows whose value is not in `order`: an "Other" column, or left out and counted |

### `BoardOptions` : `Object`

The options of the board component.

| Name | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` | the cards' rows |
| `[key='id']` | `string` | the field that identifies a row |
| `columns` | `import('./drishti_board-model.js').BoardColumns` | which row field says the column, and the columns in order |
| `[lanes]` | `{field: string, order?: string[], labels?: Object&lt;string, string&gt;}` | horizontal bands |
| `card` | `{title: string, chips?: Array&lt;(string\|{field: string, tone?: string})&gt;, measure?: {field: string, format?: function(*): string}, link?: string}` | which fields draw a card |
| `[counts]` | `(Object&lt;string, (number\|Object&lt;string, number&gt;)&gt;\|function(string, ?string): ?number)` | the host's counts per column (or per lane then column) |
| `[paged=false]` | `boolean` | the rows arrive in pages: a count the host did not give is said to be "loaded" |
| `[move=false]` | `boolean` | the keyboard and a drag raise `move` |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` | how tight the cards are |
| `[height=360]` | `number` | the height of a column's scroll window in pixels |
| `[words]` | `Object&lt;string, string&gt;` | the board's words over BOARD_WORDS |
| `[label]` | `string` | the name for a screen reader (default "Board") |
| `[now]` | `function(): number` | the clock (the announcements' pace) |

### `BoardData` : `Object`

The `panel.data` of a `board` panel (ViewModel contract 1.4); `columns` and `counts` are literal, the rest are field names.

| Name | Type | Meaning |
|---|---|---|
| `dataset` | `string` | the dataset of the cards |
| `id` | `string` | the field that identifies a card |
| `column` | `string` | the field that says which column a card is in |
| `title` | `string` | the field with the card's title |
| `columns` | `Array&lt;{value: string, label: string}&gt;` | literal, in order |
| `[lane]` | `string` | the field that puts a card in a horizontal lane |
| `[chips]` | `string[]` | fields shown as chips on a card |
| `[measure]` | `string` | the field with the card's figure |
| `[fmt]` | `string` | the format name of that figure |
| `[counts]` | `{dataset: string, column: string, count: string, lane?: string}` | the host's column counts when not every card is sent |

### `SpansKindData` : `Object`

The `panel.data` of a `spans` panel (carried kind; registered with the three new ones in one views module, one loader helper).

| Name | Type | Meaning |
|---|---|---|
| `dataset` | `string` | the dataset of the spans |
| `id` | `string` | the field that identifies a span |
| `start` | `string` | the field with the start |
| `[end]` | `string` | the field with the end |
| `[parent]` | `string` | the field naming the parent span |
| `label` | `string` | the field with the words |
| `[status]` | `string` | the field with the status word |
| `[kind]` | `string` | the field with the span's type |
| `[after]` | `string` | the field with the ids it waits for |
| `[mode]` | `'tree'\|'gantt'\|'timeline'` | how the spans are arranged |
| `[measures]` | `Array&lt;{field: string, label?: string, fmt?: string, additive?: boolean}&gt;` | the figures shown beside each span |
| `[tones]` | `Object&lt;string, string&gt;` | status word to tone |

### `SequenceKindData` : `Object`

The `panel.data` of a `sequence` panel (`critical` is a boolean field).

| Name | Type | Meaning |
|---|---|---|
| `dataset` | `string` | the dataset of the events |
| `id` | `string` | the field that identifies an event |
| `from` | `string` | the field with the sender |
| `[to]` | `string` | the field with the receiver |
| `at` | `string` | the field with the time or order |
| `label` | `string` | the field with the words on the arrow |
| `[kind]` | `string` | the field with the kind word |
| `[status]` | `string` | the field with the status word |
| `[critical]` | `string` | the boolean field that emphasises an event |
| `[axis]` | `'time'\|'ordinal'` | whether the axis follows real time or equal steps |
| `[participants]` | `{dataset: string, id: string, label: string, group?: string}` | the dataset of the lifelines and its fields |
| `[statuses]` | `Object&lt;string, {label: string, tone?: string, line?: string, end?: string}&gt;` | each status word's look |

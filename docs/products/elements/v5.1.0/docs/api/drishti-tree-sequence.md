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

# drishti-tree-sequence

Sequence diagrams: participants, lifelines, events, statuses

Bundle `elements/drishti-tree-sequence/drishti_tree_sequence.js`, global `Drishti.elements.tree_sequence`, declarations `elements/drishti-tree-sequence/drishti-tree-sequence.d.ts`; layer 5, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 41,424 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md), [`drishti-tree-core`](drishti-tree-core.md), [`drishti-tree-spans`](drishti-tree-spans.md) |
| Provides | `tree.part`: `sequence` |
| Custom elements | `<drishti-sequence>` |

## drishti_sequence.js

### `SEQUENCE_PART`

The part's name.

### `SEQUENCE_EVENTS`

The events a Sequence emits.

### `SEQUENCE_LINES`

Line styles of a status (line style and glyph, never colour alone).

### `SEQUENCE_ENDS`

Arrow ends of a status.

### `SEQUENCE_ELEMENT`

The custom element's tag.

### `install(root)`

Defines &lt;drishti-sequence&gt; in a page (a part has no install hook: this runs when the part loads in a window).

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-tree-sequence

### `SequenceLifeline` : `Object`

One lifeline as laid out.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the participant's id, or "group:&lt;name&gt;" for a folded group |
| `x` | `number` | its centre in pixels |
| `label` | `string` | the words at the head of the line |
| `folded` | `boolean` | a group drawn as one lifeline |
| `group` | `?string` | the group the participant is in |
| `badge` | `number` | events inside a folded group (between its own members) |

### `SequenceRow` : `Object`

One event row as laid out.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the event's id |
| `y` | `number` | top of its row in pixels |
| `fromX` | `number` | where the arrow starts, in pixels |
| `toX` | `number` | where the arrow ends, in pixels |
| `self` | `boolean` | an arrow on its own lifeline |
| `line` | `string` | 'solid', 'dashed' or 'dotted' |
| `end` | `string` | 'arrow', 'cross' or 'none' |
| `glyph` | `string` | the arrow head of the kind ('arrow', 'open', 'dot', 'square', 'none') |
| `tone` | `?string` | the colour word of the arrow, or null |
| `label` | `*` | a text or a restricted value |
| `critical` | `boolean` | one of the events listed as critical |
| `selected` | `boolean` | the picked event |
| `broken` | `boolean` | the time axis was pushed down here to keep two events apart |

### `SequenceParticipant` : `Object`

One participant (a lifeline). Order given is left to right; absent, derived from the events in first-seen order.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | a unique name for the participant |
| `label` | `string` | the words at the head of its lifeline |
| `[group]` | `string` | participants with the same group fold into one lifeline when `groups: 'folded'` |

### `SequenceEvent` : `Object`

One event (an arrow between two lifelines, or a self event when `to` is absent or equals `from`).

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | a unique name for the event |
| `from` | `string` | participant id |
| `[to]` | `string` | the receiving participant's id |
| `at` | `number` | time (epoch ms) or an ordinal; ties keep input order |
| `[kind]` | `string` | a host word, a key of `kinds` |
| `label` | `(string\|import('../../drishti-values/src/drishti_index.js').RestrictedValue)` | may be a restricted value |
| `[status]` | `string` | a host word, a key of `statuses` |
| `[tone]` | `string` | a SPAN_TONES member |
| `[link]` | `string` | where the event leads |
| `[values]` | `Object&lt;string, (string\|number\|boolean\|null\|import('../../drishti-values/src/drishti_index.js').RestrictedValue)&gt;` | other figures the host keeps with the event |

### `SequenceOptions` : `Object`

The options of `new Sequence(host, options)` (contract C2 of the wave-2 specs; lane T builds it, drishti-views' `sequence` kind calls it). Host words (kinds, statuses, tones) are data: the library holds no domain vocabulary.

| Name | Type | Meaning |
|---|---|---|
| `[participants]` | `SequenceParticipant[]` | the lifelines, left to right |
| `events` | `SequenceEvent[]` | the arrows |
| `[axis]` | `'time'\|'ordinal'` | default 'ordinal' (equal steps in `at` order) |
| `[kinds]` | `Object&lt;string, {label: string, glyph?: 'arrow'\|'open'\|'dot'\|'square'\|'none', opens?: boolean, closes?: boolean}&gt;` | default one kind, arrow |
| `[statuses]` | `Object&lt;string, {label: string, tone?: string, line?: 'solid'\|'dashed'\|'dotted', end?: 'arrow'\|'cross'\|'none'}&gt;` | each status word's look |
| `[critical]` | `string[]` | event ids drawn emphasised and listed first in the table alternative |
| `[groups]` | `'open'\|'folded'` | whether groups start folded |
| `[now]` | `function(): number` | the clock (default: the machine's) |
| `[unit]` | `string` | the unit of `at`, when it is not epoch milliseconds |
| `[density]` | `string` | 'comfortable', 'compact' or 'terminal' |
| `[live]` | `{throttleMs: number}` | default 200 |
| `[height]` | `number` | the view's height in pixels (default 420) |
| `[label]` | `string` | the name of the list for a screen reader (default "Sequence diagram") |
| `[formatTime]` | `function(number): string` | a time as text (default: the unit, an ISO time for epoch milliseconds, else the number) |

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

# drishti-views-threads

Threaded discussion over a dataset

Bundle `elements/drishti-views-threads/drishti_views_threads.js`, global `Drishti.elements.views_threads`, declarations `elements/drishti-views-threads/drishti-views-threads.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 29,308 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md), [`drishti-views-core`](drishti-views-core.md) |
| Provides | `views.part`: `threads` |

## drishti_threads.js

### `THREADS_PART`

The part's name.

### `install(root)`

Registers &lt;drishti-threads&gt; in a page (the part calls it when it loads); nothing under Node.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Object` | the page's window |

Returns `void`.

## Types of drishti-views-threads

### `ThreadMessage` : `Object`

One message of a thread, as the component holds it.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[thread]` | `string` | the thread it belongs to (absent: the one unnamed thread) |
| `author` | `*` | text, or a restricted value |
| `[role]` | `string` |  |
| `at` | `(number\|string\|Date)` |  |
| `body` | `*` | text (untrusted), or a restricted value |
| `[state]` | `string` | a host word, a key of `states` |
| `[labels]` | `string[]` |  |
| `[link]` | `string` |  |

### `ThreadsOptions` : `Object`

The options of the threads component.

| Name | Type | Meaning |
|---|---|---|
| `messages` | `import('./drishti_threads-model.js').ThreadMessage[]` |  |
| `[states]` | `Object&lt;string, {label: string, tone?: string, glyph?: string}&gt;` | the host's message states (words are the host's) |
| `[markup='basic']` | `('plain'\|'basic')` | how a body is read (always inert) |
| `[counts]` | `(Object&lt;string, number&gt;\|function(string): ?number)` | the host's message count per thread; without it a thread shows the messages held and says "loaded" |
| `[threadTitle]` | `function(string): string` | a thread's title from its value |
| `[composer]` | `(HTMLElement\|function(HTMLElement): void)` | the host's own composer, put under the threads (the component never posts) |
| `[open='all']` | `('all'\|'last'\|string[])` | which threads are open at the start |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` |  |
| `[height=420]` | `number` | the scroll window's height in pixels |
| `[bodyMax=2000]` | `number` | characters of a body drawn before "Show all" |
| `[words]` | `Object&lt;string, string&gt;` | the component's words over THREADS_WORDS |
| `[label]` | `string` | the name for a screen reader (default "Messages") |
| `[now]` | `function(): number` | the clock (the announcement's pace) |

### `ThreadData` : `Object`

The `panel.data` of a `thread` panel, a dataset kind like `grid` (ViewModel contract 1.4); every value except `markup` and `states` is a field name of the dataset. A row click fires the panel's row event exactly as `grid` does. Bodies are drawn by `inertContent` (no second Markdown code).

| Name | Type | Meaning |
|---|---|---|
| `dataset` | `string` |  |
| `id` | `string` |  |
| `author` | `string` |  |
| `at` | `string` |  |
| `body` | `string` |  |
| `[thread]` | `string` | the field messages group by |
| `[role]` | `string` |  |
| `[state]` | `string` |  |
| `[labels]` | `string` | a list field |
| `[markup]` | `'plain'\|'basic'` |  |
| `[states]` | `Object&lt;string, {label: string, tone?: string}&gt;` |  |

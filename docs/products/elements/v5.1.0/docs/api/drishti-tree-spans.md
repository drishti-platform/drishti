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

# drishti-tree-spans

Spans: a trace, a Gantt chart and a timeline of one shared time axis

Bundle `elements/drishti-tree-spans/drishti_tree_spans.js`, global `Drishti.elements.tree_spans`, declarations `elements/drishti-tree-spans/drishti-tree-spans.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 39,150 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-visual`](drishti-visual.md), [`drishti-tree-core`](drishti-tree-core.md) |
| Custom elements | `<drishti-spans>` |

## drishti_spans-model.js

### `SPAN_MODES`

The modes of one spans component.

### `SPAN_TONES`

The tones a span's status may be drawn in (a status word maps to one through options.tones).

### class `SpansModel`

The spans' state: rows, open state, window (zoom and pan), the cut line, and the layout of a window as pure data.

#### `new SpansModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `SpansModelOptions` |  |

#### `SpansModel.all()`

Every span, in start order (the longer first on a tie).

Returns `Object[]`.

#### `SpansModel.span(id)`

One span by id, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`.

#### `SpansModel.endOf(s)`

The end of a span: its own, or now while it is open.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `Object` |  |

Returns `number`.

#### `SpansModel.duration(s)`

The span's duration in the host's unit.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `Object` |  |

Returns `number`.

#### `SpansModel.hasOpen()`

Whether any span is open (the view then asks again as time passes).

Returns `boolean`.

#### `SpansModel.onChange(fn)`

Listens to every change (a transaction, open, window, cut, mode).

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object): void` |  |

Returns `function(): void`: stops it.

#### `SpansModel.applyTransaction(t)`

Adds, updates and removes spans in one go (a live trace). An update merges the given fields; removing a span removes its children.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `{add: Span[], update: Span[], remove: string[]}` |  |

Returns `{added: number, updated: number, removed: number}`.

#### `SpansModel.setMode(mode)`

Changes the mode: the same rows drawn another way.

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('tree'\|'gantt'\|'timeline')` |  |

Returns `string`: the mode now.

#### `SpansModel.isOpen(id)`

Whether a span is open to show its children.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

#### `SpansModel.toggle(id, open)`

Opens or closes a span.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` | default: toggles |

Returns `boolean`: the new state.

#### `SpansModel.expandTo(depth)`

Opens every span down to a depth.

| Parameter | Type | Meaning |
|---|---|---|
| `depth` | `number` | 0: none, -1 or Infinity: all |

Returns `void`.

#### `SpansModel.reveal(id)`

Opens the ancestors of a span so it shows.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

#### `SpansModel.visible()`

The rows shown, top to bottom: each with its depth and whether it has children and is open.

Returns `Array&lt;{span: Object, depth: number, kids: number, open: boolean}&gt;`.

#### `SpansModel.extent()`

The time all spans cover (open ones to now).

Returns `[number, number]`.

#### `SpansModel.window()`

The window shown: the one set by zoom and pan, else all of it.

Returns `[number, number]`.

#### `SpansModel.zoom(factor, about)`

Zooms the window about a time.

| Parameter | Type | Meaning |
|---|---|---|
| `factor` | `number` | above 1 zooms in, below 1 out |
| `[about]` | `number` | a time (default: the middle) |

Returns `[number, number]`: the window.

#### `SpansModel.pan(dt)`

Moves the window by a time (positive: later), kept within the spans' extent.

| Parameter | Type | Meaning |
|---|---|---|
| `dt` | `number` |  |

Returns `[number, number]`.

#### `SpansModel.setWindow(t0, t1)`

Shows a given window (or all: no arguments).

| Parameter | Type | Meaning |
|---|---|---|
| `[t0]` | `number` |  |
| `[t1]` | `number` |  |

Returns `[number, number]`.

#### `SpansModel.setCut(t)`

Puts the cut line at a time (null: removes it).

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `?number` |  |

Returns `?number`.

#### `SpansModel.atCut()`

The spans running at the cut line (start at or before it, end after it).

Returns `Object[]`.

#### `SpansModel.figure(id, field)`

A figure of a span: its own, or (additive, none of its own) the sum of its children's; a non-additive one is never summed. A restricted value makes a sum restricted.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `field` | `string` |  |

Returns `{value: *, own: boolean, additive: boolean}`.

#### `SpansModel.layout(rows, width, first)`

The layout of the visible rows in a window, as pure data: a bar per row (x and width in pixels, clipped to the window), markers, and in mode gantt the links from the end of what a span waits for to its start.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Array&lt;{span: Object, depth: number}&gt;` | from visible(), or a slice of it |
| `width` | `number` | pixels the axis is wide |
| `[first=0]` | `number` | the index of rows[0] in the whole list (its y) |

Returns `{t0: number, t1: number, bars: Object[], links: Object[], cutX: ?number}`.

#### `SpansModel.timeAt(x, width)`

The time under a pixel of the axis.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `width` | `number` |  |

Returns `number`.

#### `SpansModel.table()`

Every span as a table, the text alternative of the drawing: path, kind, start and end as offsets from the first start, duration, status, one column per figure. A restricted value stays restricted (the caller writes it).

Returns `{head: string[], rows: Array&lt;Array&lt;*&gt;&gt;}`.

### `spanTime(v)`

A time as a number: a number stays, a date text is read (milliseconds since the epoch), anything else is NaN.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `number`.

### `axisTicks(t0, t1, count)`

The steps of a shared axis: round ticks (1, 2 or 5 times a power of ten) inside a window.

| Parameter | Type | Meaning |
|---|---|---|
| `t0` | `number` | window start |
| `t1` | `number` | window end |
| `[count=6]` | `number` | about how many ticks |

Returns `number[]`.

## drishti_spans-view.js

### `SPANS_EVENTS`

Every event the spans component emits (on spans.events, and as drishti:spans-&lt;kebab-name&gt; on its host).

### class `Spans`

The spans component: a trace, a Gantt chart or a timeline of rows on one shared time axis, with the plain JavaScript API every host uses (the web component wraps it).

#### `new Spans(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element it fills |
| `options` | `SpansOptions` |  |

#### `Spans.timeText(t)`

The text of a time on the axis: its offset from the first start.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `number` |  |

Returns `string`.

#### `Spans.toggle(id, open)`

Opens or closes a span.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` |  |

Returns `void`.

#### `Spans.select(id, o)`

Selects a span (null: none) and says it.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `?string` |  |
| `[o]` | `{silent: boolean}` |  |

Returns `void`.

#### `Spans.setMode(mode)`

Changes the mode.

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('tree'\|'gantt'\|'timeline')` |  |

Returns `void`.

#### `Spans.zoom(factor, about)`

Zooms about the middle or a time.

| Parameter | Type | Meaning |
|---|---|---|
| `factor` | `number` |  |
| `[about]` | `number` |  |

Returns `void`.

#### `Spans.pan(fraction)`

Pans by a fraction of the window (negative: earlier).

| Parameter | Type | Meaning |
|---|---|---|
| `fraction` | `number` |  |

Returns `void`.

#### `Spans.reset()`

Shows all of the time again.

Returns `void`.

#### `Spans.setCut(t)`

Puts the cut line at a time (null: removes it) and says what was running there.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `?number` |  |

Returns `void`.

#### `Spans.applyTransaction(t)`

Adds, updates and removes spans (a live trace).

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `{add: Array, update: Array, remove: string[]}` |  |

Returns `Object`.

#### `Spans.destroy()`

Stops the clock and the watchers and empties the host.

Returns `void`.

### `drawSpanBar(d, parent, b, o)`

Draws one bar of a layout (a rect, its clip marks and its markers, in a group) into an SVG: the one drawing of a span's bar, used by the spans component and by the run compare (drishti-tree-compare).

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `Document` |  |
| `parent` | `Element` | the SVG the group is added to |
| `b` | `Object` | a bar of SpansModel.layout() ({x, w, row, hidden, open, tone, clipLeft, clipRight, markers}) |
| `o` | `{rowH: number, id: string, title: string, timeText: function(number): string, selected?: boolean, onClick?: function(): void, tone?: string, cls?: string}` |  |

Returns `?Element`: the group, or null for a bar outside the window.

### `SPAN_ROW_HEIGHTS`

The height of a row in pixels, by density (the run compare draws the same rows).

## drishti_spans-element.js

### `SPANS_ELEMENT`

The element's tag name.

### `defineSpansElement(registry, win)`

Defines &lt;drishti-spans&gt; in a registry (once; the bundle does it when it loads in a page).

| Parameter | Type | Meaning |
|---|---|---|
| `[registry]` | `CustomElementRegistry` | default: the window's |
| `[win]` | `Window` | the window whose HTMLElement the element extends |

Returns `boolean`: whether it was defined now.

## drishti_index.js

### `install(root)`

Starts drishti-tree-spans in a page (the bundle calls it when it loads): defines &lt;drishti-spans&gt;.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-tree-spans

### `Span` : `Object`

One span.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | a unique name for the span |
| `[parent]` | `?string` | the id of the span it is under (mode tree and gantt) |
| `label` | `(string\|import('../../drishti-values/src/drishti_index.js').RestrictedValue)` | its words (a restricted value draws the restricted chip) |
| `[kind]` | `string` | what it is (a call, a load, a task); the kind is the host's word |
| `start` | `(number\|string)` | a number in the host's unit or a date text |
| `[end]` | `?(number\|string)` | when it ended; none: the span is open and grows to now |
| `[status]` | `string` | a word the host maps to a tone (options.tones) |
| `[after]` | `string[]` | the ids this span waits for (a dependency; drawn in mode gantt) |
| `[markers]` | `Array&lt;{at: (number\|string), label: string, tone: string}&gt;` | points in time on the span (a log line, an error) |
| `[values]` | `Object&lt;string, (string\|number\|boolean\|null\|import('../../drishti-values/src/drishti_index.js').RestrictedValue)&gt;` | its figures by field name (a restricted value allowed) |

### `SpanMeasure` : `Object`

A figure of a span.

| Name | Type | Meaning |
|---|---|---|
| `field` | `string` | the key in span.values |
| `[label]` | `string` | the column heading |
| `[additive=true]` | `boolean` | false: never summed, marked with a lozenge, empty on a parent that has none of its own |
| `[format]` | `function(*): string` | a figure as text |

### `SpansModelOptions` : `Object`

The options of the spans model.

| Name | Type | Meaning |
|---|---|---|
| `rows` | `Span[]` | the spans |
| `[mode='tree']` | `('tree'\|'gantt'\|'timeline')` | how the spans are arranged |
| `[measures]` | `SpanMeasure[]` | the figures shown beside each span |
| `[now]` | `function(): number` | the clock open spans grow to (default: Date.now; a number in the host's unit) |
| `[tones]` | `Object&lt;string, string&gt;` | status word to tone, added to the defaults |
| `[openDepth=1]` | `number` | spans open down to this depth at the start (-1: all) |

### `SpansOptions` : `Object`

The options of the spans component.

| Name | Type | Meaning |
|---|---|---|
| `rows` | `import('./drishti_spans-model.js').Span[]` | the spans |
| `[mode='tree']` | `('tree'\|'gantt'\|'timeline')` | trace (parents above children), gantt (plus dependencies), timeline (parents ignored) |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` | how tight the rows are |
| `[label]` | `string` | the name for a screen reader (default "Spans") |
| `[measures]` | `import('./drishti_spans-model.js').SpanMeasure[]` | the figures shown as columns (non-additive ones marked with a lozenge) |
| `[height=360]` | `number` | the rows' viewport in pixels |
| `[now]` | `function(): number` | the clock open spans grow to (a number in the host's unit) |
| `[liveMs=1000]` | `number` | how often a drawing with open spans is made again (0: only on a change) |
| `[tones]` | `Object&lt;string, string&gt;` | status word to tone, added to the defaults |
| `[formatTime]` | `function(number): string` | an offset from the first start as text (default: drishti-core's formatDuration, the unit being milliseconds) |
| `[openDepth=1]` | `number` | spans open down to this depth at the start (-1: all) |
| `[modes]` | `string[]` | the modes the toolbar offers (default all; one: no switch) |
| `[chrome=true]` | `boolean` | false: no toolbar |

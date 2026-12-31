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

# drishti-inputs-filters

The filter bar, the query builder and the what-if controls

Bundle `elements/drishti-inputs-filters/drishti_inputs_filters.js`, global `Drishti.elements.inputs_filters`, declarations `elements/drishti-inputs-filters/drishti-inputs-filters.d.ts`; layer 4, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 28,141 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-inputs-core`](drishti-inputs-core.md), [`drishti-inputs-dates`](drishti-inputs-dates.md), [`drishti-inputs-more`](drishti-inputs-more.md) |
| Custom elements | `<drishti-filter-bar>` |

## drishti_what-if.js

### class `WhatIf`

A slider, stepper or range whose value is asked of the server once it rests. Events: input {value}, change {value}, result {value, result}, error {error}.

#### `new WhatIf(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `WhatIfOptions` |  |

#### `WhatIf.set(v, ask)`

Sets the value (kept within min and max, on the step; a range's ends put in order); with ask, the server is asked once it rests.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `(number\|number[])` |  |
| `[ask=false]` | `boolean` | a person's change: the debounced call and the events |

Returns `void`.

#### `WhatIf.ask()`

Asks the server about the value now (an answer to an older value that arrives later is dropped).

Returns `Promise&lt;void&gt;`.

#### `WhatIf.getValue()`

The value (a number, or [low, high] for a range).

Returns `(number\|number[])`.

#### `WhatIf.setValue(v)`

Sets the value without asking the server or an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `(number\|number[])` |  |

Returns `void`.

#### `WhatIf.focus()`

Moves the focus to the control (the first thumb of the slider, or the stepper's field).

Returns `void`.

#### `WhatIf.destroy()`

Stops a pending call and takes the control out.

Returns `void`.

## drishti_query-builder.js

### `QUERY_OPS`

The operators by field type, with their words.

### `queryText(conds)`

A query as text ("desk = Rates AND var &gt; 100"; a value with a space is quoted; in takes a list: desk in (Rates, FX)).

| Parameter | Type | Meaning |
|---|---|---|
| `conds` | `QueryCondition[]` |  |

Returns `string`.

### `parseQuery(text, fields)`

The conditions of a query text; throws in words at the first thing it cannot read.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[fields]` | `QueryField[]` | when given, a field must be one of them and a number must be a number |

Returns `QueryCondition[]`.

### class `QueryBuilder`

The chips and the add row. Events: change {value, text}.

#### `new QueryBuilder(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `QueryBuilderOptions` |  |

#### `QueryBuilder.remove(i)`

Takes condition i out.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `void`.

#### `QueryBuilder.getValue()`

The conditions.

Returns `QueryCondition[]`.

#### `QueryBuilder.getText()`

The query as text.

Returns `string`.

#### `QueryBuilder.setValue(v)`

Sets the conditions (a list, or a query text), without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `(QueryCondition[]\|string)` |  |

Returns `void`.

## drishti_filter-bar.js

### class `FilterModelBar`

The filter bar's model: fields, the filter model, the chips' words and every edit.

#### `new FilterModelBar(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{fields: FilterField[], model: Object, quickFilter: string}` |  |

#### `FilterModelBar.field(id)`

A field by id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?FilterField`.

#### `FilterModelBar.chips()`

The chips: each filtered field and its words.

Returns `Array&lt;{id: string, label: string, text: string}&gt;`.

#### `FilterModelBar.set(id, filter)`

Sets one field's filter (null takes it away).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `filter` | `?Object` | a ColumnFilter |

Returns `void`.

#### `FilterModelBar.setMembers(id, values)`

Keeps a set's members (none: the filter goes).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `values` | `Array` |  |

Returns `void`.

#### `FilterModelBar.setCondition(id, op, text, textTo)`

A number or text condition; a value that does not read takes nothing and says why.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `op` | `string` |  |
| `text` | `string` |  |
| `[textTo]` | `string` | between's upper end |

Returns `?string`: the problem in words, or null.

#### `FilterModelBar.setDates(id, r)`

A date range: a preset (it moves with the business date) or two ends as typed.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `r` | `{preset: string, from: string, to: string, asOf: string, calendar: string}` |  |

Returns `?string`: the problem in words, or null.

#### `FilterModelBar.clear()`

Takes every filter away (and the quick filter).

Returns `void`.

#### `FilterModelBar.payload()`

What the bar emits: the model (a copy), the quick filter.

Returns `{model: Object, quickFilter: string}`.

### class `FilterBar`

The filter bar. Events: change {model, quickFilter}; the same payload on the bus under the channel.

#### `new FilterBar(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `FilterBarOptions` |  |

#### `FilterBar.render()`

Draws the chips.

Returns `void`.

#### `FilterBar.edit(id, anchor)`

Opens a field's editor under an anchor.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[anchor]` | `Element` |  |

Returns `Promise&lt;void&gt;`.

#### `FilterBar.getValue()`

The filter model and the quick filter.

Returns `{model: Object, quickFilter: string}`.

#### `FilterBar.setValue(v)`

Sets the filters (and tells the bus).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `{model: Object, quickFilter: string}` |  |

Returns `void`.

## drishti_index.js

### `install(root)`

Starts drishti-inputs-filters in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-inputs-filters

### `FilterField` : `Object`

A field the bar may filter.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the column id the model uses |
| `[label]` | `string` |  |
| `[type='set']` | `('set'\|'number'\|'text'\|'date'\|'list')` | list: a list attribute (contains / any of / all of) |
| `[options]` | `Array&lt;(string\|{value: string, label: string})&gt;` | a set's members (strings or {value, label}) |
| `[members]` | `function(string): (Promise&lt;Array&gt;\|Array)` | a set's members from a server, by search text |

### `FilterBarValue` : `Object`

What the bar holds and emits: the filter model (a column id to its filter) and the quick search text.

| Name | Type | Meaning |
|---|---|---|
| `model` | `Object&lt;string, import('../../drishti-values/src/drishti_index.js').ColumnFilter&gt;` |  |
| `quickFilter` | `string` |  |

### `FilterBarOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `fields` | `FilterField[]` | the fields that can be filtered, each with its id, label and type |
| `[model]` | `Object&lt;string, import('../../drishti-values/src/drishti_index.js').ColumnFilter&gt;` | the filters at the start |
| `[bus]` | `import('../../drishti-kernel/src/drishti_index.js').EventBus` | the drishti-core EventBus it emits on (default: the page's shared bus) |
| `[coordinator]` | `Object` | a drishti-linked LinkCoordinator (its setFilterModel, channel = group, instead of the bus) |
| `[channel]` | `string` | the filter channel's name (default 'default'); the topic is 'ui.filter.&lt;channel&gt;' (filterTopic) |
| `[quick=true]` | `boolean` | the quick-search field |
| `[asOf]` | `string` | the business date date presets count from |
| `[calendar]` | `string` | the business calendar of date fields |
| `[label='Filters']` | `string` | the bar's accessible name |

### `QueryField` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[label]` | `string` |  |
| `[type='text']` | `('text'\|'number'\|'enum'\|'date')` |  |
| `[values]` | `string[]` | enum: the values offered |

### `QueryCondition` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `field` | `string` |  |
| `op` | `string` | a key of QUERY_OPS |
| `value` | `(string\|number\|string[])` |  |

### `QueryBuilderOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `fields` | `QueryField[]` |  |
| `[value]` | `QueryCondition[]` | the starting conditions |
| `[label='Filter']` | `string` |  |

### `WhatIfOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[mode='slider']` | `('slider'\|'stepper'\|'range')` | one value by a slider, one by minus and plus, or a low and a high |
| `[label]` | `string` | what is assumed ("Parallel shock") |
| `[min=0]` | `number` |  |
| `[max=100]` | `number` |  |
| `[step=1]` | `number` |  |
| `[value]` | `(number\|number[])` | the starting value (range: [low, high]) |
| `[format]` | `function(number): string` | how a figure is written ("+25 bp") |
| `[call]` | `function((number\|number[])): Promise&lt;*&gt;` | the question to the server for a value: its answer is shown by describe |
| `[describe]` | `function(*): string` | the answer in words ("VaR 99% 1d: 12.4m, +1.1m") |
| `[debounce=300]` | `number` | milliseconds of rest before the call |

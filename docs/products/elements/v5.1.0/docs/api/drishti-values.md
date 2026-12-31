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

# drishti-values

Values and their meaning: the server's number and date formats, business dates, parsing typed numbers, the CSV writer, the filter and sort model, chips for list attributes, aggregation functions, restricted values and their notices, component states, and the as-of value

Bundle `elements/drishti-values/drishti_values.js`, global `Drishti.elements.values`, declarations `elements/drishti-values/drishti-values.d.ts`; layer 1, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 63,720 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |

## drishti_format.js

### `MINUS`

The minus sign every Drishti number uses (U+2212), as the server writes it.

### `EMPTY`

What an empty or missing value reads as on a screen.

### `MASK`

What a value masked for the person reads as (DataNode.MASK on the server).

### `COMPACT_UNITS`

The server's compact units (FormatSpec.compact).

### `plainDigits(a)`

The digits of a number's absolute value as a plain decimal string (never an exponent): the shortest text that reads back as the number, exactly what the server's BigDecimal.valueOf starts from.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `number` | a finite number |

Returns `string`: for example "0.000001" or "1230000000000000000000".

### `roundHalfUp(v, decimals)`

The absolute value rounded half up to a number of decimals, as text: the decimal rule of the server (BigDecimal HALF_UP).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` | a finite number (its sign is ignored) |
| `decimals` | `number` | how many decimals, 0 or more |

Returns `string`: for example roundHalfUp(1.005, 2) is "1.01" and roundHalfUp(2.5, 0) is "3".

### `group(plain, separator)`

Commas every three digits of the whole part of plain digits ("1234567.5" is "1,234,567.5").

| Parameter | Type | Meaning |
|---|---|---|
| `plain` | `string` | digits with an optional decimal point |
| `[separator=',']` | `string` | the group separator |

Returns `string`.

### `formatNumber(v, o)`

A number formatted by the server's rules (FormatSpec.number), with the console's options.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the value: a number, or text that reads as one; anything else is shown as text |
| `[o]` | `NumberOptions` |  |

Returns `string} for example formatNumber(-1234.5, {decimals: 2`: ) is "−1,234.50".

```js
formatNumber(0.1234, {decimals: 1, scale: 100, suffix: '%'})   // "12.3%"
```

### `formatCount(n)`

A count in whole numbers with thousands separators (the way every library writes "1,234 rows"): a number's text without decimals.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `*` |  |

Returns `string`.

```js
formatCount(1234567)   // "1,234,567"
```

### `formatPercent(v, o)`

A fraction as a percentage (0.1234 reads "12.3%").

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the fraction |
| `[o]` | `NumberOptions` | decimals default 1; scale default 100; suffix default "%" |

Returns `string`.

### `formatBasisPoints(v, o)`

Basis points, as the server's bp1 format: one decimal, a sign always, " bp". The value is in basis points already; pass {scale: 10000} for a fraction (0.0012 reads "+12.0 bp").

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the value in basis points (or a fraction with scale 10000) |
| `[o]` | `NumberOptions` |  |

Returns `string`.

### `formatCurrency(v, currency, o)`

An amount of money: the currency's usual decimals (two for USD, none for JPY) and its symbol before the digits when the locale has one ("$1,234.50"), else the code after ("1,234.50 CHF").

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the amount |
| `currency` | `string` | three letters (USD) |
| `[o]` | `NumberOptions & {symbol: boolean}` | symbol false: the code after the digits always |

Returns `string`.

### `formatCompact(v, o)`

A large number in few characters (1,234,567 reads "1.2m"), the server's compact format by default.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the value |
| `[o]` | `CompactOptions` |  |

Returns `string`.

```js
formatCompact(-2.5e9)   // "−2.5bn"
```

### `defineFormats(table)`

Adds or replaces named formats (a pack's or a site's formats.yaml, as the server reads them), for formatNamed.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `Object&lt;string, Object&gt;` | name to {type, decimals, grouping, sign, scale, suffix, pattern} |

Returns `void`.

### `hasFormat(name)`

Whether a named format is known (bundled or defined).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `boolean`.

### `namedFormat(name)`

A named format's spec (a copy), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?{type: string, decimals: number, grouping: boolean, sign: string, scale: number, suffix: ?string, pattern: ?string}`.

### `formatNames()`

The known named formats.

Returns `string[]`.

### `formatSpec(spec, v)`

A value by a format spec, exactly as the server's FormatSpec.format: null reads "" (the server's empty), a masked value its mask, text, date (by a Java-style pattern), compact, or a number.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `{type: string, decimals: number, grouping: boolean, sign: string, scale: number, suffix: ?string, pattern: ?string}` |  |
| `v` | `*` |  |

Returns `string`.

### `formatNamed(name, v)`

A value by a named format (fmt: amount0, signed2, pct2, compact, dmy, ...), the server's Formats.format: an unknown or missing name shows the value as text.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | the format's name |
| `v` | `*` | the value |

Returns `string`.

```js
formatNamed('pct2', 0.01234)   // "1.23%"
```

### `formatter(kind, options)`

A formatter function with its options fixed, for a screen's one-line helpers (const money = formatter('compact', {...})).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `('number'\|'percent'\|'bp'\|'compact'\|'currency')` |  |
| `[options]` | `Object` | the kind's options (currency: {currency, ...}) |

Returns `function(*): string`.

### `formatPythonFloat(x)`

Python's str() of a float, as the server's templates print a raw number: "74.0" for a whole number, exponents from 1e16 and below 1e-4 as Python writes them ("1e+17", "1e-05"). Only for a number the server sent without its text (an older server's candles).

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `*` |  |

Returns `string`.

### `BYTE_UNITS`

The binary sizes of formatBytes, largest first: a kibibyte is 1,024 bytes, as the server and the operating system count files.

### `formatBytes(v, o)`

A size in bytes in few characters: "512 bytes", "12 KB", "3.4 MB", "1.2 GB" (kilobytes whole, larger units with one decimal, half up).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the size in bytes |
| `[o]` | `{decimals: (number\|function(number, string): number), small: string, empty: string}` | decimals: of MB and up (default 1; a function of the size and the unit); small: the word after a size under a kilobyte (default " bytes"); empty: for no size (default —) |

Returns `string`.

```js
formatBytes(3565158)   // "3.4 MB"
```

### `formatDuration(ms, o)`

A duration in words a person reads at a glance: under a second in milliseconds ("640 ms"), else seconds with one decimal ("2.4 s"), from a minute minutes and seconds ("3 min 05 s").

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `*` | the duration in milliseconds |
| `[o]` | `{empty: string}` |  |

Returns `string`.

```js
formatDuration(2400)   // "2.4 s"
```

### `columnScale(values, units)`

One unit for a whole column of figures (a pivot's measure): the largest compact unit the column's largest figure reaches, so every figure of the column reads in it ("74.63 m" beside "0.84 m", never "938,400.00" beside "1.12 m"), the unit said once.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Array&lt;*&gt;` | the column's figures (non-numbers ignored) |
| `[units]` | `Array&lt;Array&lt;*&gt;&gt;` | [suffix, size] largest first (default COMPACT_UNITS without k: a thousand reads in full) |

Returns `{unit: string, size: number}`: unit '' and size 1 when no figure reaches a unit.

### `formatScaled(v, scale, o)`

A figure in a column's unit (columnScale): two decimals, grouped, the unit after a space; a missing figure is blank, never 0.00.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `scale` | `{unit: string, size: number}` |  |
| `[o]` | `NumberOptions` | decimals default 2; empty default '' |

Returns `string`.

## drishti_dates.js

### `parseDate(v)`

A value read as a business date: ISO text (yyyy-MM-dd, a longer timestamp's first ten characters), a Date (its local calendar day) or a BusinessDate. Anything else, or a day that does not exist (2026-02-30), is null.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `?BusinessDate`.

### `daysInMonth(y, m)`

Days in a month.

| Parameter | Type | Meaning |
|---|---|---|
| `y` | `number` |  |
| `m` | `number` | 1 to 12 |

Returns `number`.

### `isoDate(v)`

A business date as ISO text, yyyy-MM-dd.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | anything parseDate reads |

Returns `string`: '' when it is not a date.

### `today(now)`

Today's business date in this browser's calendar, as ISO text.

| Parameter | Type | Meaning |
|---|---|---|
| `[now]` | `Date` | the moment (default: now) |

Returns `string`.

### `formatDate(v, pattern, o)`

A date by a server pattern (dd MMM yyyy reads "07 Nov 2026"). yyyy-MM-dd, the default, returns the ISO text unchanged, as the server does; text that is not a date is returned as it is.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | ISO text, a Date or a BusinessDate |
| `[pattern='yyyy-MM-dd']` | `string` | DateTimeFormatter letters: yyyy yy MMMM MMM MM M dd d EEEE EEE, 'quoted text' |
| `[o]` | `{locale: string}` | month and day names in this locale (default English, as the server) |

Returns `string`.

### `formatDateRange(from, to, o)`

A range of business dates in few words, the shared parts once: "3–7 Nov 2026", "28 Oct – 3 Nov 2026", "28 Dec 2025 – 3 Jan 2026"; one day reads as that day.

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `*` |  |
| `to` | `*` |  |
| `[o]` | `{locale: string}` |  |

Returns `string`.

### `isBusinessDay(v, o)`

Whether a day is a business day: not a Saturday or Sunday and not one of the holidays.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the date |
| `[o]` | `{holidays: string[]}` | ISO dates that are not business days |

Returns `boolean`.

### `addBusinessDays(v, n, o)`

The business date n business days from a date (n may be negative; 0 is the date itself, rolled forward when it is not a business day).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the date |
| `n` | `number` | business days |
| `[o]` | `{holidays: string[]}` |  |

Returns `string`: ISO text.

### `previousBusinessDay(v, o)`

The last business day before a date (a report's usual "previous close").

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `[o]` | `{holidays: string[]}` |  |

Returns `string`: ISO text.

### `businessDaysBetween(from, to, o)`

Business days from one date to another: those after from, up to and including to (negative when to is earlier).

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `*` |  |
| `to` | `*` |  |
| `[o]` | `{holidays: string[]}` |  |

Returns `number`.

### `MONTHS`

The English month names, January first.

## drishti_chips.js

### class `Chips`

Chips over a host element: new Chips(host, {values}); setValues() redraws, toggle() expands or collapses.

#### `new Chips(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `ChipsOptions` |  |

#### `Chips.setValues(values)`

Replaces the values and redraws (collapsed).

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `*` |  |

Returns `void`.

#### `Chips.toggle(open)`

Expands (true), collapses (false) or flips; emits drishti:chips-toggle with {expanded}.

| Parameter | Type | Meaning |
|---|---|---|
| `[open]` | `boolean` |  |

Returns `void`.

#### `Chips.render()`

Draws the chips: collapsed, the first few and "+N more ▾" (compact: the first and a count); expanded, every value and "▴ less".

Returns `void`.

### `chipList(doc, values, options)`

A list attribute as a chips element (a renderer's or a grid cell's one call).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `values` | `*` | the list or its JSON text |
| `[options]` | `ChipsOptions` |  |

Returns `HTMLElement`.

### `listValues(v)`

A list attribute's values as texts: an array's elements, the JSON text of one read as it, a single value a list of one; blanks left out.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string[]`.

### `isListValue(v)`

Whether a value is a list attribute (an array of simple values, or the JSON text of one).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

### `upgradeChips(root)`

Upgrades the list values a server page wrote (span[data-drishti-chips] holding the list's JSON text) into chips, once each.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `ParentNode` |  |

Returns `number`: how many were upgraded.

## drishti_filters.js

### `isBlank(v)`

Whether a value is blank (null, undefined, '' or NaN).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

### `searchWords(q, fold)`

The words of a quick search, the one reader of it for every library: lower-cased (or as `fold` makes them), split at spaces, a "quoted phrase" kept as one word (an unclosed quote takes the rest of the text). A row, node or option matches when every word is found in it.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `*` | what was typed |
| `[fold]` | `function(string): string` | the text's case and accent folding (default: lower case) |

Returns `string[]`.

```js
searchWords('Desk "new york" fx')   // ['desk', 'new york', 'fx']
```

### `hasWords(hay, words)`

Whether folded text holds every word of a search.

| Parameter | Type | Meaning |
|---|---|---|
| `hay` | `string` | the text, folded as the words are |
| `words` | `string[]` | from searchWords |

Returns `boolean`.

### `compareValues(a, b)`

The natural order of two values (blanks are not handled here: see compareRows).

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `*` |  |
| `b` | `*` |  |

Returns `number`.

### `compareRows(model, column, value)`

A comparator of rows by a sort model: each item in turn, blanks last whatever the direction, the column's own comparator when it has one.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `SortItem[]` |  |
| `column` | `function(string): Object` | the column of an id |
| `value` | `function(Object, Object): *` | a row's value in a column |

Returns `?function(Object, Object): number`: null when the model is empty.

### `cycleSort(model, colId, multi)`

The next sort of a column when its header is clicked: none, ascending, descending, none; with multi (Shift) the column is added to the model, else it replaces it.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `SortItem[]` |  |
| `colId` | `string` |  |
| `[multi]` | `boolean` |  |

Returns `SortItem[]`.

### `passes(v, f, ctx)`

Whether a value passes a column's filter.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `f` | `ColumnFilter` |  |
| `[ctx]` | `{now: Date}` | the clock a relative date is read by (default: the real time) |

Returns `boolean`.

### `relativeDate(text, now)`

A relative date as the day it is now (ISO text), or null when the text is no relative date.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `*` | for example 'today', 'today-7d', 'startOfMonth' |
| `[now]` | `Date` | the clock (default: the real time) |

Returns `?string`.

### `rowFilter(model, quick, columns, value, ctx)`

A test of rows by a filter model and a quick filter, or null when nothing filters.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object&lt;string, ColumnFilter&gt;` | column id to its filter |
| `quick` | `string` | words every one of which must appear in one of the columns |
| `columns` | `Object[]` | the columns the quick filter looks in (and the model's) |
| `value` | `function(Object, Object): *` |  |
| `[ctx]` | `{now: Date}` | the clock a relative date is read by |

Returns `?function(Object): boolean`.

### `filterWords(model, header)`

A filter model in words, for the line above a grid ("Desk in RATES, FX; Notional &gt; 1000000").

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object&lt;string, ColumnFilter&gt;` |  |
| `[header]` | `function(string): string` | a column's heading |

Returns `string`.

### `filterRows(rows, model, o)`

The rows that pass a filter model (and a quick filter), each filter's column read as the row's property of that name unless a value function says otherwise: what a chart, an in-memory source or a page without a grid uses.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `model` | `Object&lt;string, ColumnFilter&gt;` |  |
| `[o]` | `{quickFilter: string, columns: Array&lt;{id: string, field: string}&gt;, value: function(Object, Object): *}` | columns: where the quick filter looks (default: the model's columns); value: a row's value in a column (default: row[column.field or column.id]) |

Returns `Object[]`.

### `textSortKey(text)`

A drawn cell's sort key, read as the console's tables read it: an amount (separators, signs with the true minus or a dash, k, m, mm, b, bn, tn, a trailing % or bp) is a number; an ISO date is its time; anything else is its lower-cased text. The document table sorts by it, as the console's server tables do.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | the cell's text as shown |

Returns `{n: number, s: string}`: n for a number or a date, else s.

### `compareTextKeys(a, b)`

The order of two sort keys (textSortKey): numbers and dates before text, numbers by value, text by code point.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `{n: number, s: string}` |  |
| `b` | `{n: number, s: string}` |  |

Returns `number`.

## drishti_aggregate.js

### `AGG_FUNCS`

The functions by name.

### `aggFunc(name)`

A function by its name (the server's: sum, count, count_distinct, avg ...; median and p0..p100 over the members; wavg with a weight column), or a registered one; null when the browser does not compute it.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?AggFunc`.

### `registerAggFunc(name, fn, o)`

Registers a host's own aggregation for client-side rows (a named aggregation a column asks for): it is given every member's value of a cell or total and answers the figure; the state is the list of values, so a total is still made from its own members, never from other cells' figures. A built-in name cannot be replaced. The name must be a plain word (it goes into a measure's text, name(FIELD)).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Array&lt;*&gt;): *` | the figure of the members' values |
| `[o]` | `{label: string, numeric: boolean}` |  |

Returns `AggFunc`.

### `unregisterAggFunc(name)`

Forgets a registered aggregation (a grid that registered it is gone).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `boolean`: whether it was registered.

### `aggregate(values, func)`

The aggregate of some values by a function (a one-off: a selection's figure, a group's, a chart's category). The mask is never summed: a masked member makes every numeric aggregation (sum, min, max, avg) masked, and a distinct count counts all masks as one value.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Iterable&lt;*&gt;` |  |
| `func` | `string` |  |

Returns `*`.

### `isMasked(v)`

Whether a value is the Data Protocol's mask ({"$masked": true}): a value the reader may not see.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

### `mergeMasks(values)`

The aggregate of restricted values: {"$masked": true}, with a reason only when every restricted member names the same one.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Iterable&lt;*&gt;` | (members that are not restricted are ignored) |

Returns `{$masked: true, reason?: string}`.

## drishti_restricted.js

### `registerMaskReasons(table)`

Registers the words each reason word is shown as ("entitlement" shows "your entitlements do not include this"). A later registration of the same word replaces the earlier. Words are plain text; nothing in a library names a reason.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `Object&lt;string, string&gt;` | reason word to the words a reader sees |

Returns `void`.

### `maskReasons()`

The reasons registered, as a copy.

Returns `Object&lt;string, string&gt;`.

### `clearMaskReasons()`

Forgets every registered reason (a page that swaps its host's words, a test).

Returns `void`.

### `restrictedValue(reason)`

A restricted value: {"$masked": true} with the reason when there is one.

| Parameter | Type | Meaning |
|---|---|---|
| `[reason]` | `string` | a reason word |

Returns `{$masked: true, reason?: string}`.

### `maskReason(v)`

The reason word of a restricted value, or '' (not restricted, or no reason given).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

### `maskWords(v)`

The words a reader sees for a restricted value: the registered words of its reason, else '' (an unknown reason is the plain mask: the word itself is never shown, it may be a host's internal name).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

### `maskLabel(v)`

The text of a restricted value for a screen reader and a tooltip: "Restricted" or "Restricted: &lt;words&gt;".

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

### `maskText(v)`

The text of a restricted value in a copy or an export: "Restricted (&lt;reason word&gt;)" for a registered reason, else "Restricted". The value itself was never sent, so nothing else can be written.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

### `maskChip(doc, value, o)`

The one drawing of a restricted value: a chip of dots whose text alternative is "Restricted: &lt;words&gt;". Never throws for a value that is not restricted (it draws the plain mask).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `value` | `*` | the restricted value ({"$masked": true, "reason": "..."}) |
| `[o]` | `MaskChipOptions` |  |

Returns `HTMLElement`.

### `NOTICE_TONES`

The tones a notice may have.

### `normalizeNotices(list)`

A list of notices cleaned: entries without an id or words dropped, a repeated id keeps its last, the protocol's and the contract's tones muted and ok are info and good, an unknown tone is info.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `*` |  |

Returns `Notice[]`.

### `noticeLine(list)`

The notices as one line of text (a tooltip, an export header, a log).

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Notice[]` |  |

Returns `string`.

### class `NoticeSlot`

A panel's notice slot: one status line (a polite live region) the host puts in the card chrome. set() replaces the list; a notice is drawn in place and announced once, when its id first appears or its words change; an unchanged notice is left alone.

#### `new NoticeSlot(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `{label?: string}` | label: the region's name for a screen reader (default "Notices") |

#### `NoticeSlot.set(list)`

Replaces the notices.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Notice[]` |  |

Returns `NoticeSlot`.

#### `NoticeSlot.list()`

The notices now shown.

Returns `Notice[]`.

#### `NoticeSlot.clear()`

Takes every notice off (the slot hides).

Returns `NoticeSlot`.

### `noticeSlot(doc, list)`

A new notice slot with its notices.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[list]` | `Notice[]` |  |

Returns `NoticeSlot`.

## drishti_states.js

### `STATES`

The five states, in the order a component moves through them.

### `skeleton(doc, lines)`

A skeleton: grey bars that shimmer in the place of content to come (a still block under reduced motion).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[lines=3]` | `number` |  |

Returns `HTMLElement`.

### `showState(el, kind, o)`

Fills a block in place with one of the states (the element is kept, so a component's reference and its hidden flag stay).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `kind` | `('empty'\|'loading'\|'error'\|'stale'\|'restricted')` |  |
| `[o]` | `StateOptions` |  |

Returns `HTMLElement`.

### `stateBlock(doc, kind, o)`

A new block in one of the states.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `kind` | `('empty'\|'loading'\|'error'\|'stale'\|'restricted')` |  |
| `[o]` | `StateOptions` |  |

Returns `HTMLElement`.

### `clearState(el)`

Takes the state off a block (it keeps its element, empty).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |

Returns `void`.

## drishti_parse.js

### `parseNumberText(text, locale)`

A number from typed or pasted text: 1,250,000.5; −1.5; (2,000); 1.25m, 300k, 2bn; 12.5%; in a locale whose marks differ (de-DE: 1.250.000,5). Null when it does not read.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[locale]` | `string` |  |

Returns `?number`.

### `numberEditText(v, locale)`

A number as an editor shows it for changing: no grouping, every digit, the locale's decimal mark and the true minus.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `[locale]` | `string` |  |

Returns `string`.

## drishti_files.js

### `toCsv(t, o)`

The table as CSV text.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `ExportTable` |  |
| `[o]` | `{formatted: boolean, separator: string, bom: boolean, quote: ('needed'\|'all'), eol: ('crlf'\|'lf'), decimal: string, heading: boolean}` | formatted: values as shown (named formats), else raw (default); separator default ","; bom default true; quote "all" quotes every value (default "needed"); eol default "crlf"; decimal default "." (a "," with the separator "," is refused); heading false leaves the heading row out. A cell {f, v} (a formula) writes its figure v. |

Returns `string`.

### `download(doc, name, content, type)`

Hands the person a file: text, bytes or a data: URL, through a blob link (nothing leaves the page).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `name` | `string` | the file's name |
| `content` | `(string\|Uint8Array\|Blob)` | text, bytes, a Blob, or a data: URL (a PNG from a canvas) |
| `[type='text/plain']` | `string` | the MIME type of text or bytes |

Returns `void`.

## drishti_asof-model.js

### `ISO_DATE`

A calendar date as text, YYYY-MM-DD (the one test of it: the as-of's date, a filled series).

### `ASOF_TOPIC`

The topic the control publishes on.

### `LIVE`

The value of the present.

### `normalizeAsOf(v)`

The one form of an as-of value: "live", or an object with the keys it has (date, instant, position). A date string or an instant string stands for itself; null, undefined and an empty object mean live.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `(string\|{date: string, instant: string, position: string})`.

### `isHistorical(v)`

Whether the value is a past view (anything but live).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

### `asOfEquals(a, b)`

Whether two values are the same.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `*` |  |
| `b` | `*` |  |

Returns `boolean`.

### `asOfLabel(v)`

The value in words: "Live", "As of 2026-11-27", "As of 2026-11-27 16:00 UTC", "As of position 4812" (more than one key: joined by "and").

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

### `asOfWords(v)`

The value as a person says it, for a time strip and an announcement: "Live", "6 Nov 2026", "6 Nov 2026 16:00 UTC", "position 4812". No "As of": the sentence around it says that.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

### `asOfHeaders(v, names)`

The headers a call carries for a value, named by the host: {date: 'X-As-Of', instant: 'X-Known-At', position: 'X-Position'}. A key the value lacks, or the host did not name, sends nothing; live sends nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `names` | `{date: string, instant: string, position: string}` |  |

Returns `Object&lt;string, string&gt;`.

## Types of drishti-values

### `AggFunc` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `label` | `string` |  |
| `init` | `function(): *` |  |
| `add` | `function(*, *): *` | the state with one more value (returns the state) |
| `merge` | `function(*, *): *` | two states as one |
| `result` | `function(*): *` | the figure |
| `numeric` | `boolean` | whether the values are numbers |

### `ChipsOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[values]` | `Array&lt;string\|number\|boolean&gt;\|string` | the list, or its JSON text (["fx","rates"]) as a promoted column holds it |
| `[max]` | `number` | chips shown collapsed (default 3; compact: 1) |
| `[compact]` | `boolean` | a grid cell's form: the first chip and a count badge |
| `[expanded]` | `boolean` | start expanded |
| `[label]` | `string` | what the list is, for screen readers ("Tags") |

### `BusinessDate` : `Object`

A business date: year, month (1 to 12) and day.

| Name | Type | Meaning |
|---|---|---|
| `y` | `number` |  |
| `m` | `number` | 1 to 12 |
| `d` | `number` | 1 to 31 |

### `ExportTable` : `Object`

A table to export.

| Name | Type | Meaning |
|---|---|---|
| `columns` | `Array&lt;{header: string, type: string, format: *, width: number}&gt;` |  |
| `rows` | `Array&lt;Array&lt;*&gt;&gt;` | raw values, one array per row, in the columns' order |
| `[levels]` | `number[]` | each row's outline level (0: none), for group rows and their members |
| `[bold]` | `boolean[]` | rows drawn bold (group rows and totals) |

### `SortItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `sort` | `('asc'\|'desc')` |  |

### `ColumnFilter` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `type` | `('text'\|'number'\|'date'\|'set'\|'blank'\|'list')` |  |
| `[op]` | `string` | list: has, anyOf, allOf (a list attribute, as Rachana's has / any_of / all_of); text: contains, notContains, equals, notEquals, startsWith, endsWith; number and date: equals, notEquals, lt, lte, gt, gte, between; blank: blank, notBlank |
| `[value]` | `(string\|number\|boolean\|null)` |  |
| `[valueTo]` | `(string\|number\|boolean\|null)` | the upper end of between (inclusive) |
| `[values]` | `Array&lt;(string\|number\|boolean\|null)&gt;` | set: the members kept; list: the values asked for (op has: one; anyOf, allOf: several) |
| `[excluded]` | `Array&lt;(string\|number\|boolean\|null)&gt;` | set: the members left out |
| `[caseSensitive]` | `boolean` | text: compare as typed (default: case ignored) |
| `[ignoreAccents]` | `boolean` | text: compare without accents (é as e; default: accents count) |
| `[join]` | `('and'\|'or')` | compound: how the conditions combine (default and) |
| `[conditions]` | `ColumnFilter[]` | compound (type 'compound'): two or more filters of one column, of any kinds (a text and a set, two numbers)  A date filter's value may be relative to today: today, yesterday, tomorrow, today-7d, today+1m (d days, w weeks, m months, y years), startOfWeek (Monday), startOfMonth, startOfQuarter, startOfYear, endOfMonth, endOfQuarter, endOfYear (see relativeDate). |

### `NumberOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[decimals=0]` | `number` | decimals shown (half up); with maxDecimals, the fewest shown |
| `[maxDecimals]` | `number` | the most decimals shown: trailing zeros beyond decimals are dropped (1.50 reads 1.5) |
| `[grouping=true]` | `boolean` | commas every three digits |
| `[sign='auto']` | `('auto'\|'always'\|'never')` | auto: a minus when negative; always: "+" on a positive value too; never: no sign |
| `[minus='−']` | `string` | the minus sign (the console's few ASCII-minus charts pass '-') |
| `[scaleUpTo]` | `number` | when above 0, `scale` applies only to a figure of at most this size (pct: 0.425 is 42.5%, a 12.5 is already a percent) |
| `[scale=1]` | `number` | multiplied in first (100 for a percentage of a fraction) |
| `[prefix='']` | `string` | before the digits, after the sign ("$") |
| `[suffix='']` | `string` | after the digits ("%", " bp") |
| `[empty='—']` | `string` | what null, undefined, NaN and the infinities read as |
| `[locale]` | `string` | a BCP 47 locale for the group and decimal separators (default: the server's: comma and point) |

### `CompactOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[decimals=1]` | `(number\|function(number, string): number)` | decimals, or a function of (the absolute value, the unit) |
| `[trim=false]` | `(boolean\|string)` | drop trailing zeros (1.50m reads 1.5m); 'small': only below the smallest unit |
| `[units]` | `Array&lt;Array&lt;*&gt;&gt;` | [suffix, size, from] largest first; from (default size) is where the unit starts (the server's: bn, m, k; pass [['tn', 1e12], ...] for trillions) |
| `[smallDecimals]` | `(number\|null)` | decimals below the smallest unit (default: decimals) |
| `[smallGrouping=true]` | `boolean` | commas below the smallest unit |
| `[sign='auto']` | `('auto'\|'always'\|'never')` |  |
| `[minus='−']` | `string` |  |
| `[prefix='']` | `string` | before the digits ("$") |
| `[empty='—']` | `string` |  |

### `RestrictedValue` : `Object`

A value the reader may not see, as it travels.

| Name | Type | Meaning |
|---|---|---|
| `$masked` | `boolean` | true |
| `[reason]` | `string` | the reason's word |

### `MaskChipOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[compact]` | `boolean` | dots only, for a narrow cell (the words stay in the label and the tooltip) |
| `[words]` | `boolean` | show the registered words beside the dots (a record panel, a form field) |

### `Notice` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the notice's identity (the same id is the same notice: announced once, replaced in place) |
| `text` | `string` | the words, a fact about the whole scope ("Partial data: 2 of 5 desks answered") |
| `[tone='info']` | `('info'\|'good'\|'warn'\|'bad')` |  |

### `StateOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[text]` | `string` | the words ("Nothing matches", "This chart could not be drawn: ...") |
| `[detail]` | `string` | a second, quieter line (a code, the cause) |
| `[fix]` | `{label: string, run: function(): void, href: string}` | error and stale: the action ("Retry", "Refresh"); a run function or a link |
| `[compact]` | `boolean` | a row in a list or a cell, not a panel |
| `[overlay]` | `boolean` | laid over its host's content (absolute, the host is positioned): a grid's empty message, a chart's loading |
| `[lines=3]` | `number` | loading: the skeleton's bars |
| `[role]` | `string` | the ARIA role (default: alert for an error, status otherwise; "presentation" inside a listbox) |
| `[reason]` | `string` | restricted: the reason word the host registered (registerMaskReasons); an unknown or no reason is the plain "Restricted" |
| `[since]` | `string` | stale: when the figures were fresh, as the page shows it ("12:04", "3 min ago") |

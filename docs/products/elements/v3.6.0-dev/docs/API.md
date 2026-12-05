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

# Drishti Elements 3.6.0-dev: the API reference

Generated from the libraries' typed JSDoc by `python3 tools/docs/elements_api.py` (do not edit; `--check` refuses a stale copy or a
public symbol without a typed comment). Every library is ES modules under `elements/<library>/src/` and
one bundled file next to them; a page loads drishti-core and then `Drishti.elements.load('<library>')`. Every library has the one Elements
version above (not Drishti's own).

| Library | What it is |
|---|---|
| [drishti-core](#drishti-core) | Formats, theme, API client, events, accessibility, resize, keys, dialogs, drawers and toasts, the filter model every library shares, the element maker and placements, Explain's drawing, chips for list attributes, the CSV writer, reading typed numbers, loading vendored engines |
| [drishti-inputs](#drishti-inputs) | Inputs: business-date and range pickers with holiday calendars, the on/off switch, buttons and button groups, the tree picker, the multi-select, the combobox with server type-ahead (on its own field or a page's), forms from a schema (live or embedded, steps, named fields, hooks, custom widgets, time, date-and-time and money) with four eyes, the time and date-and-time pickers, the filter bar, the code editor over CodeMirror, a resizable split pane, tabs, a searchable grouped list and tree, a column-mapping table, and a page's own date fields and checkbox lists upgraded in place |
| [drishti-grid](#drishti-grid) | The grid: its engine (columns, row models, virtual scrolling, pivot, selection, export, keyboard) and its look (Grid and &lt;drishti-grid&gt; in three layouts and three densities), cell editing with undo, paste, write-back and four eyes, and the AG Grid-style adapter (createGridFromAgOptions) |
| [drishti-tree](#drishti-tree) | The tree: hierarchies as an org chart, an indented tree with measures (on drishti-grid's tree data), a sunburst and an icicle; expand and collapse, search with breadcrumbs, measures on nodes with non-additive ones (◆) asked of the server and never summed, Explain, re-parenting in an edit mode that proposes the move for four eyes, the outline of an authoring screen (marks, a hiding filter, a designer's selection followed both ways, moves by drag or Alt+arrows), export, keyboard and ARIA |
| [drishti-designer](#drishti-designer) | The designer kit: the layout canvas over a layout model (grid or flow: place, move, resize with snap, multi-select, align, distribute, z-order, groups, copy and paste, a phone's order, the keys, undo and redo on one command stack), the palette, the inspector (a form from a schema), the outline (drishti-tree's, drag to re-order or re-parent), the YAML pane kept in step with the model both ways (completion and lint from a JSON Schema) and the designer shell (three panes, Visual / YAML / Both, versions, Validate, Preview, History, Impact, Propose for review) |
| [drishti-data](#drishti-data) | Data: one data-source contract (in memory, REST pages, server-side rows, Arrow, live: any feed, a drishti-events subscription among them), backpressure into a grid, and the Arrow client |
| [drishti-chart](#drishti-chart) | The chart: one engine-neutral spec over the vendored ECharts (the general kinds, the maps from world to every country's first-level regions, the card and studio modes, the map's ranking and table modes), Explain on any mark, the data table, export, linked selection and live updates; Vega-Lite translated into the spec |
| [drishti-graph](#drishti-graph) | The graph: networks cyclic or acyclic on a canvas for thousands of nodes; force (seeded), layered (DAG), radial, circular and grouped layouts; zoom, pan, minimap and fit; neighbours expanded on demand; the shortest path; groups collapsed by an attribute and filters by type; size and colour by a measure with a legend; pin, multi-select and lasso; a selection panel with Explain; linked selection; export (PNG, SVG, data); keyboard and an adjacency table; live updates; the lineage preset; the view's graph panel |
| [drishti-events](#drishti-events) | Events in the page, across tabs and with a server: topics with wildcards, publish and subscribe, request and reply, streams as async iterators, typed topics and checked kinds, routes between the page, the tabs and a server, the library's own events as $events topics, and one clock for every timer (a test clock in tests) |
| [drishti-views](#drishti-views) | Views: whole screens from a ViewModel. The open specification (contract 1.x: a pinned copy of drishti-rachana's spec/1/viewmodel.schema.json) and its validator (normal and strict, the bounds, the refused keys); the painter (paint and its handle): the title line, the strip, the freshness line and the function keys, the panels' frames and their states, the layout (two columns, named areas, tabs, folds, sections, a sticky area, the divider, the container's narrow and medium forms in the phone order); every kind of contract 1 (words, tables, pivots, tabs, charts and maps, the chart engine loaded only when a view has a chart); the frames of the live stream applied by identity in one animation frame, conflated, and a live stream over drishti-events; the &lt;elements-view&gt; element; the fluent builders of views and frames; the registry of panel kinds |

## drishti-core

Bundle `elements/drishti-core/drishti_core.js`, global `Drishti.elements.core`.

### drishti_format.js

#### `MINUS`

The minus sign every Drishti number uses (U+2212), as the server writes it.

#### `EMPTY`

What an empty or missing value reads as on a screen.

#### `MASK`

What a value masked for the person reads as (DataNode.MASK on the server).

#### `COMPACT_UNITS`

The server's compact units (FormatSpec.compact).

#### `plainDigits(a)`

The digits of a number's absolute value as a plain decimal string (never an exponent): the shortest text that reads back as the number, exactly what the server's BigDecimal.valueOf starts from.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `number` | a finite number |

Returns `string`: for example "0.000001" or "1230000000000000000000".

#### `roundHalfUp(v, decimals)`

The absolute value rounded half up to a number of decimals, as text: the decimal rule of the server (BigDecimal HALF_UP).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` | a finite number (its sign is ignored) |
| `decimals` | `number` | how many decimals, 0 or more |

Returns `string`: for example roundHalfUp(1.005, 2) is "1.01" and roundHalfUp(2.5, 0) is "3".

#### `group(plain, separator)`

Commas every three digits of the whole part of plain digits ("1234567.5" is "1,234,567.5").

| Parameter | Type | Meaning |
|---|---|---|
| `plain` | `string` | digits with an optional decimal point |
| `[separator=',']` | `string` | the group separator |

Returns `string`.

#### `formatNumber(v, o)`

A number formatted by the server's rules (FormatSpec.number), with the console's options.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the value: a number, or text that reads as one; anything else is shown as text |
| `[o]` | `NumberOptions` |  |

Returns `string} for example formatNumber(-1234.5, {decimals: 2`: ) is "−1,234.50".

```js
formatNumber(0.1234, {decimals: 1, scale: 100, suffix: '%'})   // "12.3%"
```

#### `formatCount(n)`

A count in whole numbers with thousands separators (the way every library writes "1,234 rows"): a number's text without decimals.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `*` |  |

Returns `string`.

```js
formatCount(1234567)   // "1,234,567"
```

#### `formatPercent(v, o)`

A fraction as a percentage (0.1234 reads "12.3%").

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the fraction |
| `[o]` | `NumberOptions` | decimals default 1; scale default 100; suffix default "%" |

Returns `string`.

#### `formatBasisPoints(v, o)`

Basis points, as the server's bp1 format: one decimal, a sign always, " bp". The value is in basis points already; pass {scale: 10000} for a fraction (0.0012 reads "+12.0 bp").

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the value in basis points (or a fraction with scale 10000) |
| `[o]` | `NumberOptions` |  |

Returns `string`.

#### `formatCurrency(v, currency, o)`

An amount of money: the currency's usual decimals (two for USD, none for JPY) and its symbol before the digits when the locale has one ("$1,234.50"), else the code after ("1,234.50 CHF").

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the amount |
| `currency` | `string` | three letters (USD) |
| `[o]` | `NumberOptions & {symbol: boolean}` | symbol false: the code after the digits always |

Returns `string`.

#### `formatCompact(v, o)`

A large number in few characters (1,234,567 reads "1.2m"), the server's compact format by default.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the value |
| `[o]` | `CompactOptions` |  |

Returns `string`.

```js
formatCompact(-2.5e9)   // "−2.5bn"
```

#### `defineFormats(table)`

Adds or replaces named formats (a pack's or a site's formats.yaml, as the server reads them), for formatNamed.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `Object&lt;string, Object&gt;` | name to {type, decimals, grouping, sign, scale, suffix, pattern} |

Returns `void`.

#### `hasFormat(name)`

Whether a named format is known (bundled or defined).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `boolean`.

#### `namedFormat(name)`

A named format's spec (a copy), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?{type: string, decimals: number, grouping: boolean, sign: string, scale: number, suffix: ?string, pattern: ?string}`.

#### `formatNames()`

The known named formats.

Returns `string[]`.

#### `formatSpec(spec, v)`

A value by a format spec, exactly as the server's FormatSpec.format: null reads "" (the server's empty), a masked value its mask, text, date (by a Java-style pattern), compact, or a number.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `{type: string, decimals: number, grouping: boolean, sign: string, scale: number, suffix: ?string, pattern: ?string}` |  |
| `v` | `*` |  |

Returns `string`.

#### `formatNamed(name, v)`

A value by a named format (fmt: amount0, signed2, pct2, compact, dmy, ...), the server's Formats.format: an unknown or missing name shows the value as text.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | the format's name |
| `v` | `*` | the value |

Returns `string`.

```js
formatNamed('pct2', 0.01234)   // "1.23%"
```

#### `formatter(kind, options)`

A formatter function with its options fixed, for a screen's one-line helpers (const money = formatter('compact', {...})).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `('number'\|'percent'\|'bp'\|'compact'\|'currency')` |  |
| `[options]` | `Object` | the kind's options (currency: {currency, ...}) |

Returns `function(*): string`.

#### `formatPythonFloat(x)`

Python's str() of a float, as the server's templates print a raw number: "74.0" for a whole number, exponents from 1e16 and below 1e-4 as Python writes them ("1e+17", "1e-05"). Only for a number the server sent without its text (an older server's candles).

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `*` |  |

Returns `string`.

#### `BYTE_UNITS`

The binary sizes of formatBytes, largest first: a kibibyte is 1,024 bytes, as the server and the operating system count files.

#### `formatBytes(v, o)`

A size in bytes in few characters: "512 bytes", "12 KB", "3.4 MB", "1.2 GB" (kilobytes whole, larger units with one decimal, half up).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the size in bytes |
| `[o]` | `{decimals: (number\|function(number, string): number), small: string, empty: string}` | decimals: of MB and up (default 1; a function of the size and the unit); small: the word after a size under a kilobyte (default " bytes"); empty: for no size (default —) |

Returns `string`.

```js
formatBytes(3565158)   // "3.4 MB"
```

#### `formatDuration(ms, o)`

A duration in words a person reads at a glance: under a second in milliseconds ("640 ms"), else seconds with one decimal ("2.4 s"), from a minute minutes and seconds ("3 min 05 s").

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `*` | the duration in milliseconds |
| `[o]` | `{empty: string}` |  |

Returns `string`.

```js
formatDuration(2400)   // "2.4 s"
```

#### `columnScale(values, units)`

One unit for a whole column of figures (a pivot's measure): the largest compact unit the column's largest figure reaches, so every figure of the column reads in it ("74.63 m" beside "0.84 m", never "938,400.00" beside "1.12 m"), the unit said once.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Array&lt;*&gt;` | the column's figures (non-numbers ignored) |
| `[units]` | `Array&lt;Array&lt;*&gt;&gt;` | [suffix, size] largest first (default COMPACT_UNITS without k: a thousand reads in full) |

Returns `{unit: string, size: number}`: unit '' and size 1 when no figure reaches a unit.

#### `formatScaled(v, scale, o)`

A figure in a column's unit (columnScale): two decimals, grouped, the unit after a space; a missing figure is blank, never 0.00.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `scale` | `{unit: string, size: number}` |  |
| `[o]` | `NumberOptions` | decimals default 2; empty default '' |

Returns `string`.

### drishti_dates.js

#### `parseDate(v)`

A value read as a business date: ISO text (yyyy-MM-dd, a longer timestamp's first ten characters), a Date (its local calendar day) or a BusinessDate. Anything else, or a day that does not exist (2026-02-30), is null.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `?BusinessDate`.

#### `daysInMonth(y, m)`

Days in a month.

| Parameter | Type | Meaning |
|---|---|---|
| `y` | `number` |  |
| `m` | `number` | 1 to 12 |

Returns `number`.

#### `isoDate(v)`

A business date as ISO text, yyyy-MM-dd.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | anything parseDate reads |

Returns `string`: '' when it is not a date.

#### `today(now)`

Today's business date in this browser's calendar, as ISO text.

| Parameter | Type | Meaning |
|---|---|---|
| `[now]` | `Date` | the moment (default: now) |

Returns `string`.

#### `formatDate(v, pattern, o)`

A date by a server pattern (dd MMM yyyy reads "07 Nov 2026"). yyyy-MM-dd, the default, returns the ISO text unchanged, as the server does; text that is not a date is returned as it is.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | ISO text, a Date or a BusinessDate |
| `[pattern='yyyy-MM-dd']` | `string` | DateTimeFormatter letters: yyyy yy MMMM MMM MM M dd d EEEE EEE, 'quoted text' |
| `[o]` | `{locale: string}` | month and day names in this locale (default English, as the server) |

Returns `string`.

#### `formatDateRange(from, to, o)`

A range of business dates in few words, the shared parts once: "3–7 Nov 2026", "28 Oct – 3 Nov 2026", "28 Dec 2025 – 3 Jan 2026"; one day reads as that day.

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `*` |  |
| `to` | `*` |  |
| `[o]` | `{locale: string}` |  |

Returns `string`.

#### `isBusinessDay(v, o)`

Whether a day is a business day: not a Saturday or Sunday and not one of the holidays.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the date |
| `[o]` | `{holidays: string[]}` | ISO dates that are not business days |

Returns `boolean`.

#### `addBusinessDays(v, n, o)`

The business date n business days from a date (n may be negative; 0 is the date itself, rolled forward when it is not a business day).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the date |
| `n` | `number` | business days |
| `[o]` | `{holidays: string[]}` |  |

Returns `string`: ISO text.

#### `previousBusinessDay(v, o)`

The last business day before a date (a report's usual "previous close").

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `[o]` | `{holidays: string[]}` |  |

Returns `string`: ISO text.

#### `businessDaysBetween(from, to, o)`

Business days from one date to another: those after from, up to and including to (negative when to is earlier).

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `*` |  |
| `to` | `*` |  |
| `[o]` | `{holidays: string[]}` |  |

Returns `number`.

### drishti_theme.js

#### `DEFAULT_THEME`

The default theme (the sheet's :root).

#### `THEME_STORAGE_KEY`

Where a person's last theme is kept in this browser (as the console's start-up script reads it).

#### `TEXT_TOKENS`

The tokens a theme uses for text, each held to 4.5:1 on every ground.

#### `GROUND_TOKENS`

The grounds text sits on.

#### `themes()`

Every theme: its name, light or dark.

Returns `Array&lt;{name: string, scheme: string}&gt;`.

#### `scheme(name)`

Light or dark.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | a theme |

Returns `('light'\|'dark')`.

#### `currentTheme(doc)`

The theme in force on a document (data-theme on &lt;html&gt;, else the default).

| Parameter | Type | Meaning |
|---|---|---|
| `[doc]` | `Document` |  |

Returns `string`.

#### `setTheme(name, o)`

Puts a theme in force: data-theme on &lt;html&gt;, kept in this browser unless persist is false; tells the page (event drishti:theme).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | a theme (themes()) |
| `[o]` | `{persist: boolean, document: Document}` |  |

Returns `void`.

#### `token(token, o)`

A token's value: in a page, as the page's style computes it (on the element given, else &lt;html&gt;); otherwise from the theme table.

| Parameter | Type | Meaning |
|---|---|---|
| `token` | `string` | "--d-ink" (the "--d-" may be left out) |
| `[o]` | `{theme: string, element: Element}` | theme: read the table for that theme, not the page |

Returns `string`: '' when unknown.

#### `tokens(name)`

Every token of a theme.

| Parameter | Type | Meaning |
|---|---|---|
| `[name]` | `string` | default: the theme in force |

Returns `Object&lt;string, string&gt;`.

#### `parseColor(c)`

A colour as red, green, blue (0 to 255) and alpha: #rgb, #rrggbb, rgb() and rgba().

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `string` |  |

Returns `?{r: number, g: number, b: number, a: number}`.

#### `luminance(c)`

WCAG relative luminance.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `string` | a colour |

Returns `number`: 0 (black) to 1 (white).

#### `contrastRatio(a, b)`

The WCAG contrast ratio of two colours, 1 to 21.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `string` |  |
| `b` | `string` |  |

Returns `number`.

#### `readableOn(ground, candidates, min)`

Of some colours, the one that reads best on a ground (the first that reaches the minimum, else the highest).

| Parameter | Type | Meaning |
|---|---|---|
| `ground` | `string` |  |
| `candidates` | `string[]` |  |
| `[min=4.5]` | `number` |  |

Returns `string`.

#### `contrastProblems(name)`

The text tokens of a theme that read under 4.5:1 on one of its grounds (opaque colours only): empty when the theme is accessible.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `Array&lt;{text: string, ground: string, ratio: number}&gt;`.

### drishti_base.js

#### `basePath()`

The base: '' (served at /) or '/drishti' (never a trailing slash). setBase() wins over the page's meta (read once: it is in the head, before every script); a worker reads globalThis.DRISHTI_BASE.

Returns `string`.

#### `setBase(base)`

Names the base for the libraries where the page has no meta (a host application, a worker); null goes back to the page's.

| Parameter | Type | Meaning |
|---|---|---|
| `base` | `?string` | for example '/drishti' |

Returns `void`.

#### `url(path)`

A root-absolute URL of the console under the base: '/api/x' -&gt; '/drishti/api/x'. Anything else (relative, '//host', 'https:', a URL that already carries the base, not a string) comes back as it is, so calling it twice is harmless.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `*` |  |

Returns `*`.

#### `routePath(pathname)`

A path of this page (location.pathname) as the console's routes name it: '/drishti/bi/x' -&gt; '/bi/x'.

| Parameter | Type | Meaning |
|---|---|---|
| `[pathname]` | `string` | default location.pathname |

Returns `string`.

#### `installBase(root)`

In a page: window.drishti_url and window.drishti_route (and Drishti.url, Drishti.routePath, Drishti.basePath) for the console's classic scripts; under a base, a link or form the server drew from data (a menu's href, a guide's link) with a root-absolute URL is put under the base the moment it is used (pressed, focused, submitted), so nothing reaches the host's root.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

### drishti_api.js

#### `AS_OF_HEADER`

The default name of the header that carries the page's as-of date (option asOfHeader).

#### class `ApiError`

A failed call, in words.

##### `new ApiError(message, info)`

| Parameter | Type | Meaning |
|---|---|---|
| `message` | `string` | the words a person reads |
| `[info]` | `{status: number, code: ?string, detail: ?string, body: *, issues: Array, aborted: boolean, timedOut: boolean}` |  |

#### `errorWords(body, status, fallback)`

The words of an error answer: its code and the server's detail ("E-1001 ..."), else the fallback.

| Parameter | Type | Meaning |
|---|---|---|
| `body` | `*` | the answer's JSON ({code, detail} or {error: {code, message}}) |
| `status` | `number` |  |
| `[fallback]` | `string` | words when the server gave none (default "The server answered &lt;status&gt;.") |

Returns `{message: string, code: ?string, detail: ?string}`.

#### class `ApiClient`

An API client.

##### `new ApiClient(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `ClientOptions` |  |

##### `ApiClient.request(method, path, body, c)`

Calls the server; resolves with the answer (JSON by default; null for 204) or rejects with an ApiError in words.

| Parameter | Type | Meaning |
|---|---|---|
| `method` | `string` | GET, POST, PUT, PATCH, DELETE |
| `path` | `string` |  |
| `[body]` | `*` | sent as JSON (FormData as it is) |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

##### `ApiClient.send(method, path, body, c)`

The call's outcome as an envelope that never rejects ({ok, status, body, error}), for code that branches on the status.

| Parameter | Type | Meaning |
|---|---|---|
| `method` | `string` |  |
| `path` | `string` |  |
| `[body]` | `*` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;Envelope&gt;`.

##### `ApiClient.get(path, c)`

A GET (retried on a network failure or a busy server).

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

##### `ApiClient.post(path, body, c)`

A POST (never retried unless asked).

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |
| `[body]` | `*` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

##### `ApiClient.put(path, body, c)`

A PUT.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |
| `[body]` | `*` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

##### `ApiClient.patch(path, body, c)`

A PATCH.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |
| `[body]` | `*` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

##### `ApiClient.del(path, c)`

A DELETE.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

#### `createClient(o)`

A new API client.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `ClientOptions` |  |

Returns `ApiClient`.

#### `api` : `ApiClient`

The client a console page shares: same origin, the browser's session. In the console the as-of date travels in its cookie (the console sends it on as X-Drishti-As-Of); a page that calls a Drishti server directly makes its own client with {asOf}.

#### `call(method, url, body, c)`

One line of a screen's "call and throw in words" helper: the fetch the console's screens used to write each for itself.

| Parameter | Type | Meaning |
|---|---|---|
| `method` | `string` |  |
| `url` | `string` |  |
| `[body]` | `*` |  |
| `[c]` | `CallOptions` |  |

Returns `Promise&lt;*&gt;`.

### drishti_events.js

#### class `EventBus`

An event bus.

##### `new EventBus(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{onError: function(Error, string): void}` | who hears a listener's error (default: console.error) |

##### `EventBus.on(type, fn)`

Listens to an event ("*": every event; a dotted name with "*" for one segment or a last "&gt;" for the rest: a pattern).

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `fn` | `Listener` |  |

Returns `function(): void`: stops listening.

##### `EventBus.once(type, fn)`

Listens to the next event of a type only.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `fn` | `Listener` |  |

Returns `function(): void`: stops listening.

##### `EventBus.off(type, fn)`

Stops a listener (or, without one, every listener of the type).

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `[fn]` | `Listener` |  |

Returns `void`.

##### `EventBus.emit(type, payload)`

Tells every listener of the type, then every "*" listener.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `[payload]` | `*` |  |

Returns `number`: how many listeners heard it.

##### `EventBus.count(type)`

How many listeners a type has.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |

Returns `number`.

##### `EventBus.clear()`

Forgets every listener.

Returns `void`.

#### `createBus(o)`

A new bus.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{onError: function(Error, string): void}` |  |

Returns `EventBus`.

#### `bus`

The bus a page shares.

### drishti_topics.js

#### `MAX_TOPIC_SEGMENTS`

The most segments a topic has.

#### `MAX_TOPIC_LENGTH`

The most characters a topic has.

#### `isTopic(topic)`

Says whether text is a topic (concrete: no wildcards).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `*` |  |

Returns `boolean`.

#### `isPattern(pattern)`

Says whether text is a pattern: a topic whose segments may be "*", and whose last segment may be "&gt;".

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `*` |  |

Returns `boolean`.

#### `hasWildcard(name)`

Says whether a name carries a wildcard segment ("*" or "&gt;") and has more than one segment, or is "&gt;": a lone "*" is not a pattern here, it is the bus's "every event".

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `boolean`.

#### `topicMatches(pattern, topic)`

Says whether a topic matches a pattern.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` | 'prices.*.USDCAD', 'prices.&gt;', 'prices.fx.USDCAD' |
| `topic` | `string` | a concrete topic |

Returns `boolean`.

#### `segment(text)`

Encodes any text as one topic segment: letters, digits, "_", "-" and ":" stay; every other byte of its UTF-8 becomes "~" and two capital hexadecimal digits (so "~" itself is "~7E"); the empty text is "~".

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string`.

#### `unsegment(seg)`

The text a segment encodes (the inverse of segment).

| Parameter | Type | Meaning |
|---|---|---|
| `seg` | `string` |  |

Returns `string`.

#### `DEFAULT_FILTER_CHANNEL`

The channel a filter bar and the grids on it share when none is named.

#### `selectionTopic(channel)`

The topic of a linked selection channel: 'ui.selection.&lt;channel&gt;'. Its payload is {channel, ids, source}.

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |

Returns `string`.

#### `filterTopic(channel)`

The topic of a filter channel: 'ui.filter.&lt;channel&gt;' (default channel 'default'). Its payload is {source, model, quickFilter}.

| Parameter | Type | Meaning |
|---|---|---|
| `[channel]` | `string` |  |

Returns `string`.

### drishti_link.js

#### `linkGrid(grid, o)`

Links a drishti-grid (the Grid, the element's grid, or its GridModel) to a selection channel: its row selection is published, and a selection published by a chart selects the grid's rows.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` |  |
| `o` | `{channel: string, bus: Object}` | the channel the charts share; bus default drishti-core's |

Returns `function(): void`: unlinks.

#### `publishSelection(channel, ids, o)`

Publishes a selection on a channel (a page's own control, a test).

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |
| `ids` | `string[]` |  |
| `[o]` | `{bus: Object, source: *}` |  |

Returns `void`.

### drishti_a11y.js

#### `FOCUSABLE`

What can take focus, in a selector.

#### `focusable(container)`

The elements inside a container that take focus by Tab, in order (hidden ones left out).

| Parameter | Type | Meaning |
|---|---|---|
| `container` | `Element` |  |

Returns `Element[]`.

#### `trapFocus(container, o)`

Keeps Tab and Shift+Tab inside a container until released; focuses its first focusable element (or opts.initial) now, and gives focus back to what had it when released.

| Parameter | Type | Meaning |
|---|---|---|
| `container` | `Element` |  |
| `[o]` | `{initial: Element, returnFocus: boolean}` | returnFocus default true |

Returns `function(): void`: releases the trap.

#### `announce(text, o)`

Says something to a screen reader without moving focus (one shared live region per politeness, made on first use).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[o]` | `{politeness: ('polite'\|'assertive'), document: Document}` |  |

Returns `void`.

#### `rovingIndex(index, count, key, o)`

The index a key moves to in a roving tabindex: arrows by one (by orientation), Home and End to the ends; null when the key does not move.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` | the current index |
| `count` | `number` | how many items |
| `key` | `string` | KeyboardEvent.key |
| `[o]` | `{orientation: ('horizontal'\|'vertical'\|'both'), wrap: boolean, columns: number}` | columns: a grid of that many per row |

Returns `?number`.

#### `rovingTabindex(container, o)`

Makes a container's items one Tab stop: the current item has tabindex 0, the others -1; arrows (and Home, End) move between them.

| Parameter | Type | Meaning |
|---|---|---|
| `container` | `Element` |  |
| `[o]` | `{selector: string, orientation: string, wrap: boolean, columns: number, onMove: function(Element, number): void}` | selector: the items (default: [role=tab], [role=option], [role=menuitem], [role=gridcell], button) |

Returns `{focus: function(number): void, refresh: function(): void, destroy: function(): void, index: function(): number}`.

### drishti_resize.js

#### `installResize(window)`

Starts the resize component in a page (drishti-core's bundle does it on load): binds every data-resize element now and as markup appears, re-applies widths on a mode change and on crossing the phone width, and sets window.Drishti.resize. Idempotent.

| Parameter | Type | Meaning |
|---|---|---|
| `window` | `Window` | the page |

Returns `{scan: function(Element): void, handle: function(Element, Object): Element, reset: function(string): void, phone: function(): boolean}`.

#### `scanResize(root)`

Binds every data-resize element under root (done by itself on load and on DOM changes).

| Parameter | Type | Meaning |
|---|---|---|
| `[root]` | `(Element\|Document)` |  |

Returns `void`.

#### `resizeHandle(el, opts)`

The low-level handle the others are built on, for a screen with its own model of sizes.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `Element` |  |
| `opts` | `{axis: string, label: string, start: Function, move: Function, end: Function, key: Function, reset: Function, value: Function}` |  |

Returns `Element`.

#### `resetResize(key)`

Forgets a remembered width set (all modes) and re-applies the defaults.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` | the data-resize-key |

Returns `void`.

### drishti_pointer.js

#### `trackPointer(e, h, o)`

Tracks one pointer from a press until it is let go.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `PointerEvent` | the pointerdown |
| `h` | `TrackHandlers` |  |
| `[o]` | `{threshold: number, capture: Element}` | threshold: pixels before a press is a drag (default 5; 0: at once); capture: an element that captures the pointer (the moves over frames and outside the window still come here) |

Returns `{cancel: function(): void}`.

### drishti_chips.js

#### class `Chips`

Chips over a host element: new Chips(host, {values}); setValues() redraws, toggle() expands or collapses.

##### `new Chips(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `ChipsOptions` |  |

##### `Chips.setValues(values)`

Replaces the values and redraws (collapsed).

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `*` |  |

Returns `void`.

##### `Chips.toggle(open)`

Expands (true), collapses (false) or flips; emits drishti:chips-toggle with {expanded}.

| Parameter | Type | Meaning |
|---|---|---|
| `[open]` | `boolean` |  |

Returns `void`.

##### `Chips.render()`

Draws the chips: collapsed, the first few and "+N more ▾" (compact: the first and a count); expanded, every value and "▴ less".

Returns `void`.

#### `chipList(doc, values, options)`

A list attribute as a chips element (a renderer's or a grid cell's one call).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `values` | `*` | the list or its JSON text |
| `[options]` | `ChipsOptions` |  |

Returns `HTMLElement`.

#### `listValues(v)`

A list attribute's values as texts: an array's elements, the JSON text of one read as it, a single value a list of one; blanks left out.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string[]`.

#### `isListValue(v)`

Whether a value is a list attribute (an array of simple values, or the JSON text of one).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

#### `upgradeChips(root)`

Upgrades the list values a server page wrote (span[data-drishti-chips] holding the list's JSON text) into chips, once each.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `ParentNode` |  |

Returns `number`: how many were upgraded.

### drishti_keys.js

#### `WORKBENCH`

The workbench's scheme of the panel keys.

#### `LAYOUT`

Layout mode's scheme of the panel keys.

#### `interpretPanelKey(e, scheme)`

A panel key's meaning, or null: {type: 'span', delta}      width in columns             Shift+Left/Right, - and + {type: 'height', delta}    height in rows               Shift+Up/Down {type: 'natural'}          back to the content's height  A {type: 'move', step}       one place up (-1) or down (+1) in its column {type: 'column', area}     to the main or the side column {type: 'hide'}             layout mode: hide or show    H, Delete {type: 'remove'}           workbench: delete the panel  Delete {type: 'select', dir}      workbench: 'prev', 'next', 'main', 'side', 'first', 'last' (plain arrows, Home, End)

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `{key: string, shiftKey: boolean, altKey: boolean, ctrlKey: boolean, metaKey: boolean}` | a KeyboardEvent (or its fields) |
| `scheme` | `string` | LAYOUT or WORKBENCH |

Returns `?Object`.

#### `GridKeys`

The panel keys as a page knows them (window.Drishti.GridKeys).

#### `keyName(e)`

A key press as one name: modifiers in the order Ctrl, Alt, Shift, Meta, then the key ("Ctrl+Shift+ArrowLeft", "Space", "A"). "Mod" in a key map stands for Ctrl, or Meta on a Mac.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `{key: string, ctrlKey: boolean, altKey: boolean, shiftKey: boolean, metaKey: boolean}` |  |

Returns `string`.

#### `normalizeKey(name, o)`

A name written by a person ("shift+left", "Mod+C") in keyName's form.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[o]` | `{mac: boolean}` | mac: Mod is Meta (default: Ctrl) |

Returns `string`.

#### `keymap(bindings, o)`

A key map: names (in any case, "Mod" for Ctrl or Cmd) to actions; the returned function gives a key press's action, or undefined.

| Parameter | Type | Meaning |
|---|---|---|
| `bindings` | `Object&lt;string, *&gt;` | for example {'Mod+C': 'copy', 'Shift+ArrowDown': 'extendDown'} |
| `[o]` | `{mac: boolean}` |  |

Returns `function(KeyboardEvent): *`.

```js
const act = keymap({'Mod+A': 'selectAll'}); act({key: 'a', ctrlKey: true})   // 'selectAll'
```

#### `KEY_SCOPES`

The scopes of a key registry, most specific first: a dialog's keys beat a panel's, a panel's a screen's, a screen's the page's.

#### class `Keys`

The key registry: every key a page, a panel or a dialog binds is registered here with its scope, so a clash is found at once (a second claim of a chord in one scope and area throws, naming both ids), the most specific scope wins, and one list() feeds a keys sheet and the command palette. Chords and sequences ("G P") with a time-out between presses. It looks at the key events it is given; install() lends it a document's. Nothing here names a host's keys.

##### `new Keys(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{mac: boolean, timeout: number, scopes: string[], areaOf: function(Event): string}` | mac: Mod is Meta; timeout: ms between the presses of a sequence (default 1000); scopes: the scope names, most specific first (default KEY_SCOPES; the last is always active); areaOf: the area an event is in (default: the nearest data-keys-area above its target) |

##### `Keys.register(b)`

Registers a binding; the function returned unregisters it.

| Parameter | Type | Meaning |
|---|---|---|
| `b` | `KeyBinding` |  |

Returns `function(): void`.

##### `Keys.list()`

What is registered, for a keys sheet and the palette: one row per binding in registration order ({id, keys (as written: "Ctrl+K", "G then P"), scope, area, group, description, typing}).

Returns `Array&lt;{id: string, keys: string[], scope: string, area: string, group: string, description: string, typing: boolean}&gt;`.

##### `Keys.enter(scope)`

Makes a scope active (a dialog opened, a panel focused); the function returned leaves it. The last scope (global) is always active; a scope is also active for an event whose target sits inside an element with data-keys-scope="&lt;scope&gt;".

| Parameter | Type | Meaning |
|---|---|---|
| `scope` | `string` |  |

Returns `function(): void`.

##### `Keys.handle(e, capturing)`

Gives a key event to the registry; true when a binding ran (or a sequence is waiting for its next press).

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `KeyboardEvent` |  |
| `[capturing]` | `boolean` | the event is in the capture phase (only bindings that asked for capture run) or the bubble phase |

Returns `boolean`.

##### `Keys.reset()`

Forgets a half-pressed sequence.

Returns `void`.

##### `Keys.install(target)`

Listens to a document's key presses (bindings that asked for capture before the page's handlers, the others after, unless a handler already called preventDefault); the function returned stops.

| Parameter | Type | Meaning |
|---|---|---|
| `target` | `(Document\|Window\|Element)` |  |

Returns `function(): void`.

##### `Keys.dispose()`

Stops listening everywhere and forgets every binding.

Returns `void`.

#### `createKeys(o)`

A new key registry.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `Object` | see Keys |

Returns `Keys`.

### drishti_states.js

#### `STATES`

The five states, in the order a component moves through them.

#### `skeleton(doc, lines)`

A skeleton: grey bars that shimmer in the place of content to come (a still block under reduced motion).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[lines=3]` | `number` |  |

Returns `HTMLElement`.

#### `showState(el, kind, o)`

Fills a block in place with one of the states (the element is kept, so a component's reference and its hidden flag stay).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `kind` | `('empty'\|'loading'\|'error'\|'stale'\|'restricted')` |  |
| `[o]` | `StateOptions` |  |

Returns `HTMLElement`.

#### `stateBlock(doc, kind, o)`

A new block in one of the states.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `kind` | `('empty'\|'loading'\|'error'\|'stale'\|'restricted')` |  |
| `[o]` | `StateOptions` |  |

Returns `HTMLElement`.

#### `clearState(el)`

Takes the state off a block (it keeps its element, empty).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |

Returns `void`.

### drishti_route-state.js

#### `ROUTE_MAX`

The longest serialized state (characters) an address may carry.

#### `serializeRoute(state)`

A state as one short string of URL-safe characters.

| Parameter | Type | Meaning |
|---|---|---|
| `state` | `Object` | plain JSON (an object) |

Returns `string`: '' for an empty state.

#### `restoreRoute(text)`

The state a string stands for, or null when it is empty, damaged or not an object (a link somebody edited opens the screen as new).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `?string` |  |

Returns `?Object`.

#### class `RouteState`

The route state of a window: one query parameter of its address.

##### `new RouteState(win, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `win` | `Window` |  |
| `[o]` | `{param: string, push: boolean}` | param: the query parameter (default "s"); push: write adds a history entry (default: replaces the current one, so the back button leaves the screen) |

##### `RouteState.read()`

The state in the address now (null when none or damaged).

Returns `?Object`.

##### `RouteState.write(state, w)`

Writes the state into the address (an empty state takes the parameter off); other parameters stay.

| Parameter | Type | Meaning |
|---|---|---|
| `state` | `Object` |  |
| `[w]` | `{push: boolean}` |  |

Returns `string`: the address now.

##### `RouteState.onChange(fn)`

Hears the back and forward buttons: fn gets the state of the address then.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(?Object): void` |  |

Returns `function(): void`: stops.

##### `RouteState.destroy()`

Stops listening.

Returns `void`.

#### `routeState(win, o)`

A route state for a window.

| Parameter | Type | Meaning |
|---|---|---|
| `win` | `Window` |  |
| `[o]` | `Object` | see RouteState |

Returns `RouteState`.

### drishti_command-line.js

#### `parseCommandLine(text)`

Splits what was typed into its first word and the rest.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `{word: string, arg: string}`.

#### class `CommandLine`

The command line.

##### `new CommandLine(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `Object` |  |
| `[o.mnemonics]` | `Mnemonic[]` | registered at once |
| `[o.suggest]` | `function(string): (Promise&lt;Suggestion[]&gt;\|Suggestion[])` | the host's own suggestions for the text now (a search) |
| `[o.fallback]` | `function(string): *` | what Enter does with words that are no mnemonic and no suggestion was chosen |
| `[o.history]` | `string[]` | words run before, newest first |
| `[o.historyLimit=20]` | `number` |  |
| `[o.onHistory]` | `function(string[]): void` | told when the history changes (a host that keeps it) |
| `[o.limit=8]` | `number` | suggestions shown |
| `[o.label='Command line']` | `string` | the input's name for a screen reader |
| `[o.placeholder='Type a command']` | `string` |  |
| `[o.goLabel='Go']` | `string` | the GO button's words |
| `[o.unknown]` | `string` | the words for an unknown mnemonic with no fallback (a function of the word is allowed) |

##### `CommandLine.register(m)`

Registers a mnemonic; the function returned takes it off.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Mnemonic` |  |

Returns `function(): void`.

##### `CommandLine.mnemonics()`

The mnemonics, by word.

Returns `Array&lt;{word: string, arg: ?{name: string, required: boolean}, title: string}&gt;`.

##### `CommandLine.history()`

The words run before, newest first.

Returns `string[]`.

##### `CommandLine.focus()`

Puts the focus in the line.

Returns `void`.

##### `CommandLine.run(text)`

Runs what was typed (the GO key): a mnemonic with its argument, else the host's fallback.

| Parameter | Type | Meaning |
|---|---|---|
| `[text]` | `string` | default: the input's text |

Returns `Promise&lt;{ok: boolean, kind: string, message: ?string}&gt;`: kind: mnemonic, suggestion, fallback, unknown, missing.

##### `CommandLine.destroy()`

Takes the line out of the page.

Returns `void`.

#### `commandLine(doc, o)`

A new command line.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `Object` | see CommandLine |

Returns `CommandLine`.

### drishti_asof.js

#### `ASOF_TOPIC`

The topic the control publishes on.

#### `LIVE`

The value of the present.

#### `normalizeAsOf(v)`

The one form of an as-of value: "live", or an object with the keys it has (date, instant, position). A date string or an instant string stands for itself; null, undefined and an empty object mean live.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `(string\|{date: string, instant: string, position: string})`.

#### `isHistorical(v)`

Whether the value is a past view (anything but live).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

#### `asOfEquals(a, b)`

Whether two values are the same.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `*` |  |
| `b` | `*` |  |

Returns `boolean`.

#### `asOfLabel(v)`

The value in words: "Live", "As of 2026-11-27", "As of 2026-11-27 16:00 UTC", "As of position 4812" (more than one key: joined by "and").

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `asOfHeaders(v, names)`

The headers a call carries for a value, named by the host: {date: 'X-As-Of', instant: 'X-Known-At', position: 'X-Position'}. A key the value lacks, or the host did not name, sends nothing; live sends nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `names` | `{date: string, instant: string, position: string}` |  |

Returns `Object&lt;string, string&gt;`.

#### class `AsOf`

The as-of control.

##### `new AsOf(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `AsOfOptions` |  |

##### `AsOf.get()`

The value now.

Returns `(string\|Object)`.

##### `AsOf.set(v, source)`

Sets the value; one asof.changed when it differs.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | "live" or {date, instant, position} |
| `[source='api']` | `string` | who changed it (live, field, slider, step, play, keys, api), carried in the event |

Returns `boolean`: whether it changed.

##### `AsOf.step(n)`

Moves by steps (negative: back); from live it starts at the newest place. At either end it stays.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `boolean`.

##### `AsOf.play()`

Starts Play: one step forward each playMs until the newest place, then it stops.

Returns `void`.

##### `AsOf.pause()`

Stops Play.

Returns `void`.

##### `AsOf.toggle()`

Plays when stopped, pauses when playing.

Returns `void`.

##### `AsOf.bindKeys(keys, k)`

Registers the step keys with a key registry (ELM-002): {back, forward, live} are key names (default Alt+ArrowLeft, Alt+ArrowRight, Alt+L); a clash with another binding throws there. Returns a function that takes them off.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `{register: function(Object): function(): void}` |  |
| `[k]` | `{back: string, forward: string, live: string, scope: string, group: string}` |  |

Returns `function(): void`.

##### `AsOf.mark(root)`

Marks a root element as a past view while the value is not live (data-asof-historical), for a host's styling, and keeps it so. Returns a function that stops.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Element` |  |

Returns `function(): void`.

##### `AsOf.destroy()`

Stops Play and the key bindings and takes the control out of the page.

Returns `void`.

#### `asOfControl(doc, o)`

A new as-of control.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `AsOfOptions` |  |

Returns `AsOf`.

### drishti_figure.js

#### `deltaTone(d)`

The tone and direction a delta has, from its own fields or its number's sign.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `FigureDelta` |  |

Returns `{tone: string, direction: string}`.

#### `figure(doc, o)`

Draws a figure tile.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `FigureOptions` |  |

Returns `HTMLElement`.

### drishti_app-shell.js

#### class `AppShell`

The application shell.

##### `new AppShell(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `ShellOptions` |  |

##### `AppShell.on(type, fn)`

Hears an event: tab {id}, bar {id}, action {id}, state {state}.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `('tab'\|'bar'\|'action'\|'state')` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `AppShell.setBar(items)`

Replaces the icon row.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `ShellBarItem[]` |  |

Returns `AppShell`.

##### `AppShell.setCount(id, count)`

Sets the count of one bar item (the bell, the inbox); announced when it grows.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `count` | `number` |  |

Returns `AppShell`.

##### `AppShell.setSubBar(sub)`

Replaces the sub-bar: the facts about the page and its actions.

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `?Object` | {title, facts: [{label, value, tone}], actions: [{id, label, href, run, disabled}]}; null hides it |

Returns `AppShell`.

##### `AppShell.disableActions(disabled, ids)`

Disables or enables the sub-bar's actions that write (a past view is read only): every action with write: true, or all when ids is null.

| Parameter | Type | Meaning |
|---|---|---|
| `disabled` | `boolean` |  |
| `[ids]` | `?string[]` |  |

Returns `AppShell`.

##### `AppShell.setTabs(tabs, current)`

Replaces the link tabs; the current one carries aria-current="page".

| Parameter | Type | Meaning |
|---|---|---|
| `tabs` | `Array&lt;{id: string, label: string, href: string, count: number}&gt;` |  |
| `[current]` | `string` |  |

Returns `AppShell`.

##### `AppShell.setCurrent(id)`

Marks a tab current.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `AppShell`.

##### `AppShell.setFooter(f)`

Replaces the footer.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `?{text: string, items: Array&lt;{text: string, href: string}&gt;}` | null hides it |

Returns `AppShell`.

##### `AppShell.notify(n)`

Shows a notification in the shell's tray (announced politely; it goes by itself).

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `{text: string, tone: string, action: {label: string, run: function(): void}, timeout: number, href: string}` |  |

Returns `?{element: HTMLElement, close: function(): void}`.

##### `AppShell.get()`

The page's state (a copy).

Returns `Object`.

##### `AppShell.setState(patch, w)`

Merges keys into the page's state and writes it to the address (a key set to null leaves it); one state event.

| Parameter | Type | Meaning |
|---|---|---|
| `patch` | `Object` |  |
| `[w]` | `{push: boolean}` |  |

Returns `Object`: the state now.

##### `AppShell.destroy()`

Takes the shell out of the page.

Returns `void`.

#### `appShell(doc, o)`

A new application shell.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `ShellOptions` |  |

Returns `AppShell`.

### drishti_command-palette.js

#### `fuzzyScore(query, text)`

How well a query's letters follow a text, or -1 when they do not occur in order. Runs of letters and letters at the start of a word score higher, an earlier match scores higher.

| Parameter | Type | Meaning |
|---|---|---|
| `query` | `string` |  |
| `text` | `string` |  |

Returns `number`.

#### `rankCommands(commands, query, limit)`

The commands that match a query, best first (title, then synonyms and the detail count less); every command when the query is empty.

| Parameter | Type | Meaning |
|---|---|---|
| `commands` | `PaletteCommand[]` |  |
| `query` | `string` |  |
| `[limit=50]` | `number` |  |

Returns `PaletteCommand[]`.

#### `keymapCommands(registry, doc)`

The commands of the console's keymap registry (Drishti.keys: register/list): each registered key with a description, run by firing its chord at the document, so the registry's own scope and conditions apply.

| Parameter | Type | Meaning |
|---|---|---|
| `registry` | `{list: function(): Array&lt;{id: string, keys: string[], description: string, group: string}&gt;}` |  |
| `doc` | `Document` |  |

Returns `PaletteCommand[]`.

#### class `CommandPalette`

The palette: a dialog with a search box and a list, over a page's registered commands.

##### `new CommandPalette(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `{placeholder: string, label: string, empty: string, limit: number, source: function(): PaletteCommand[], onRun: function(PaletteCommand): void, groupOrder: string[]}` | source: more commands asked for each time it opens (the page's current state); groupOrder: the groups' names in the order the empty query lists them (a group not named follows, in the order its first command was registered) |

##### `CommandPalette.register(commands)`

Registers commands; the function returned takes them off.

| Parameter | Type | Meaning |
|---|---|---|
| `commands` | `(PaletteCommand\|PaletteCommand[])` |  |

Returns `function(): void`.

##### `CommandPalette.isOpen()`

Whether it is open.

Returns `boolean`.

##### `CommandPalette.open()`

Opens it with an empty search (what had the focus gets it back on close).

Returns `void`.

##### `CommandPalette.close()`

Closes it; focus goes back to what had it.

Returns `void`.

##### `CommandPalette.toggle()`

Opens it when closed, closes it when open.

Returns `void`.

##### `CommandPalette.destroy()`

Closes it and takes it out of the page.

Returns `void`.

#### `bindPaletteKey(win, palette, registry)`

Binds Ctrl+K and Cmd+K to a palette: through the console's keymap registry when it is given (so the "?" list shows it and a clash is found), else a keydown on the window. Returns a function that takes the binding off.

| Parameter | Type | Meaning |
|---|---|---|
| `win` | `Window` |  |
| `palette` | `CommandPalette` |  |
| `[registry]` | `{register: function(Object): function(): void}` |  |

Returns `function(): void`.

### drishti_dock.js

#### class `DockModel`

The dock's layout as data.

##### `new DockModel(root)`

| Parameter | Type | Meaning |
|---|---|---|
| `[root]` | `DockNode` | the layout (default: empty) |

##### `static DockModel.of(ids)`

A model with the panels in one group.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `DockModel`.

##### `DockModel.onChange(fn)`

Listens to changes.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(DockModel): void` |  |

Returns `function(): void`: stops listening.

##### `DockModel.panels()`

Every panel id, in layout order.

Returns `string[]`.

##### `DockModel.groupOf(id)`

The tab group holding a panel.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?DockNode`.

##### `DockModel.add(id, besideId)`

Adds a panel as a tab of the group of another (or of the first group).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[besideId]` | `string` |  |

Returns `void`.

##### `DockModel.activate(id)`

Makes a panel the shown one of its group.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

##### `DockModel.close(id)`

Takes a panel out (an emptied group goes, its sibling takes its place).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

##### `DockModel.split(id, dir, besideId, before)`

Splits the group of a panel and puts the panel in the new half (after: right or below; before: left or above).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` | the panel to move into the new half |
| `dir` | `('row'\|'column')` |  |
| `[besideId]` | `string` | the panel whose group is split (default: the panel's own group) |
| `[before=false]` | `boolean` |  |

Returns `void`.

##### `DockModel.moveToGroupOf(id, intoId)`

Moves a panel into the group of another as a tab.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `intoId` | `string` | a panel of the target group |

Returns `void`.

##### `DockModel.setRatio(node, ratio)`

Sets the share of a split (the node as found in root).

| Parameter | Type | Meaning |
|---|---|---|
| `node` | `DockNode` |  |
| `ratio` | `number` |  |

Returns `void`.

##### `DockModel.toJSON()`

The workspace as data, to keep (JSON).

Returns `DockNode`.

##### `static DockModel.fromJSON(saved, known)`

A model from a saved workspace; panels not in `known` are dropped and `known` panels it lacks are added to the first group, so a workspace saved before a panel existed still opens.

| Parameter | Type | Meaning |
|---|---|---|
| `saved` | `DockNode` |  |
| `known` | `string[]` |  |

Returns `DockModel`.

#### class `Dock`

The dock drawn: groups with tabs, splits with handles, a keyboard path for every move.

##### `new Dock(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `DockOptions` |  |

##### `Dock.draw()`

Draws the layout again (the model calls it on every change).

Returns `void`.

##### `Dock.popOut(id)`

Moves a panel into a window of its own; closing that window brings it back as a tab.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Window`.

##### `Dock.destroy()`

Stops listening and takes the dock out (pop-out windows are closed).

Returns `void`.

#### `workspaceStore(key, storage)`

Keeps a workspace in the browser under a key (this person's, this browser's; a failure to store is silent).

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |
| `[storage]` | `Storage` | default localStorage |

Returns `{save: function(DockModel): void, load: function(string[]): ?DockModel, clear: function(): void}`.

### drishti_selection-chip.js

#### class `SelectionHistory`

The last selections of a channel, newest first, each once.

##### `new SelectionHistory(limit)`

| Parameter | Type | Meaning |
|---|---|---|
| `[limit=10]` | `number` |  |

##### `SelectionHistory.push(channel, ids, label)`

Remembers a selection (an empty one is not kept; the same set again moves to the front).

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |
| `ids` | `string[]` |  |
| `[label]` | `string` | words for it ("12 rows") |

Returns `void`.

##### `SelectionHistory.list()`

The history, newest first.

Returns `Array&lt;{channel: string, ids: string[], label: string, at: number}&gt;`.

#### class `SelectionChip`

The chip: the selection now, a Clear, and a History menu that brings an earlier selection back (published on the channel).

##### `new SelectionChip(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `ChipOptions` |  |

##### `SelectionChip.clear()`

Clears the selection of the channel (every card hears it).

Returns `void`.

##### `SelectionChip.restore(index)`

Brings an earlier selection back.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` | its place in the history (0: the newest) |

Returns `void`.

##### `SelectionChip.draw()`

Draws the chip again.

Returns `void`.

##### `SelectionChip.destroy()`

Stops listening and takes the chip out.

Returns `void`.

### drishti_overlay.js

#### `openDialog(dialog, o)`

Opens a &lt;dialog&gt; as a modal (when it is not open already) and focuses its first field (or opts.focus); focus goes back to what had it when the dialog closes.

| Parameter | Type | Meaning |
|---|---|---|
| `dialog` | `HTMLDialogElement` |  |
| `[o]` | `{focus: (Element\|string), within: Element}` | focus: the element (or a selector inside the dialog) to focus; within: look for the first field only inside this part of the dialog (its body) |

Returns `HTMLDialogElement`.

#### `closeDialog(dialog, value)`

Closes a &lt;dialog&gt; when it is open.

| Parameter | Type | Meaning |
|---|---|---|
| `dialog` | `HTMLDialogElement` |  |
| `[value]` | `string` | its returnValue |

Returns `void`.

#### `openDrawer(el, o)`

Opens a drawer (any element): shown, marked open (data-open, aria-hidden false), Tab kept inside, Escape and the returned function close it; focus goes back to what had it.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `[o]` | `{onClose: function(): void, initial: Element, escape: boolean}` | escape default true |

Returns `function(): void`: closes the drawer.

#### class `ToastTray`

A tray of toasts.

##### `new ToastTray(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `Object` |  |
| `[o.parent]` | `Element` | where the tray goes (default: document.body) |
| `[o.className='drishti-toasts']` | `string` | the tray's classes |
| `[o.bare=false]` | `boolean` | no tray element: the toasts go straight into parent |
| `[o.max=3]` | `number` | at most this many at once; more are counted in one "more" toast |
| `[o.single=false]` | `boolean` | a new toast replaces the one shown |
| `[o.timeout=9000]` | `number` |  |
| `[o.more]` | `{href: string, className: string, html: function(number): string, timeout: number}` | the "N more" toast |
| `[o.document]` | `Document` |  |

##### `ToastTray.show(t)`

Shows a toast.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `ToastOptions` |  |

Returns `?{element: HTMLElement, close: function(): void}`: null when the toast was counted in "more".

#### `toast(t)`

Shows a toast in the page's shared tray (made on first use).

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `(ToastOptions\|string)` | the options, or the text |

Returns `?{element: HTMLElement, close: function(): void}`.

### drishti_loader.js

#### `configure(o)`

Where the libraries are: base, the elements folder ("/elements/"); staticBase, the static root the style sheets are named from (default: the folder above base); modules, the domain modules on for the person (a library of any other module is refused; null: the page's own meta, or nothing said). endpoints names the addresses of the host's server for the components that talk to one: live (the live-set API), changes (the change history), pivotPage (the page a pivot opens in), capabilities (what the data server offers). A component with no address for what it needs says so in words and does the rest of its work without it.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{base: string, staticBase: string, modules: ?string[], endpoints: Object&lt;string, string&gt;}` |  |

Returns `void`.

#### `endpoint(name)`

An address the host configured (configure({ endpoints })), or '' when it did not.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | live, changes, pivotPage or capabilities |

Returns `string`.

#### `register(name, o)`

Registers a library that lives outside the manifest (a host's own, or a domain module's): the loader loads it, orders it after what it requires and refuses it by the same rules as the manifest's libraries.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | for example "drishti-extra" |
| `o` | `{base: string, entry: string, bundle: string, requires: string[], css: string[], scripts: string[], module: string}` | base: the folder holding the bundle (default: the elements folder); bundle: the file below it ("drishti-extra/drishti_extra.js", `entry` is the same thing under its older name); requires: library names; css and scripts: addresses below the static root; module: the module it belongs to |

Returns `void`.

#### `manifest()`

The manifest: every library by name, its files and requirements, and the one Elements version.

Returns `{elements: string, libraries: Object&lt;string, Object&gt;}`.

#### `ELEMENTS_VERSION` : `string`

The version of Drishti Elements: one for every library (the manifest's `elements`), not Drishti's own.

#### `libraryVersion(name)`

A library's version: the one Elements version (null when there is no such library).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | for example "drishti-grid" |

Returns `?string`.

#### `requirements(name)`

A library and every library it requires, deepest first, each once.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string[]`.

#### `loaded(name)`

The library's API when it is loaded, else null.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?Object`.

#### `load(names)`

Loads libraries (and what they require) into the page, each once; resolves with the API of the one named, or the APIs in order.

| Parameter | Type | Meaning |
|---|---|---|
| `names` | `(string\|string[])` | for example "drishti-grid" |

Returns `Promise&lt;(Object\|Object[])&gt;`.

```js
Drishti.elements.core.load('drishti-grid').then((grid) => grid.createGridModel({...}))
```

#### `loadPart(name, part)`

Loads a part of a library (a file beside its bundle: drishti-events' inspector), after the library itself; resolves with the part's API.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | the library ("drishti-events") |
| `part` | `string` | the part ("inspector") |

Returns `Promise&lt;Object&gt;`.

#### `refused(name)`

Why a library may not be loaded on this page (its module is not on for the person), or null when it may.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | for example "drishti-extra" |

Returns `?string`.

#### `staticUrl(path)`

The address of a file under the static root (the vendored engines: "vendor/codemirror/codemirror.js").

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` | relative to the static root |

Returns `string`.

#### `loadScript(src)`

Loads a classic script into the page once (a vendored engine a library wraps: ECharts, CodeMirror, Arrow JS); resolves when it has run. A script the page already has (the same address, the query aside) is not loaded again.

| Parameter | Type | Meaning |
|---|---|---|
| `src` | `string` | its address (staticUrl for a vendored file) |

Returns `Promise&lt;void&gt;`.

#### `loadStyle(href)`

Adds a style sheet to the page once (a vendored engine's).

| Parameter | Type | Meaning |
|---|---|---|
| `href` | `string` |  |

Returns `void`.

### drishti_filters.js

#### `isBlank(v)`

Whether a value is blank (null, undefined, '' or NaN).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

#### `searchWords(q, fold)`

The words of a quick search, the one reader of it for every library: lower-cased (or as `fold` makes them), split at spaces, a "quoted phrase" kept as one word (an unclosed quote takes the rest of the text). A row, node or option matches when every word is found in it.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `*` | what was typed |
| `[fold]` | `function(string): string` | the text's case and accent folding (default: lower case) |

Returns `string[]`.

```js
searchWords('Desk "new york" fx')   // ['desk', 'new york', 'fx']
```

#### `hasWords(hay, words)`

Whether folded text holds every word of a search.

| Parameter | Type | Meaning |
|---|---|---|
| `hay` | `string` | the text, folded as the words are |
| `words` | `string[]` | from searchWords |

Returns `boolean`.

#### `compareValues(a, b)`

The natural order of two values (blanks are not handled here: see compareRows).

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `*` |  |
| `b` | `*` |  |

Returns `number`.

#### `compareRows(model, column, value)`

A comparator of rows by a sort model: each item in turn, blanks last whatever the direction, the column's own comparator when it has one.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `SortItem[]` |  |
| `column` | `function(string): Object` | the column of an id |
| `value` | `function(Object, Object): *` | a row's value in a column |

Returns `?function(Object, Object): number`: null when the model is empty.

#### `cycleSort(model, colId, multi)`

The next sort of a column when its header is clicked: none, ascending, descending, none; with multi (Shift) the column is added to the model, else it replaces it.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `SortItem[]` |  |
| `colId` | `string` |  |
| `[multi]` | `boolean` |  |

Returns `SortItem[]`.

#### `passes(v, f)`

Whether a value passes a column's filter.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `f` | `ColumnFilter` |  |

Returns `boolean`.

#### `rowFilter(model, quick, columns, value)`

A test of rows by a filter model and a quick filter, or null when nothing filters.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object&lt;string, ColumnFilter&gt;` | column id to its filter |
| `quick` | `string` | words every one of which must appear in one of the columns |
| `columns` | `Object[]` | the columns the quick filter looks in (and the model's) |
| `value` | `function(Object, Object): *` |  |

Returns `?function(Object): boolean`.

#### `filterWords(model, header)`

A filter model in words, for the line above a grid ("Desk in RATES, FX; Notional &gt; 1000000").

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object&lt;string, ColumnFilter&gt;` |  |
| `[header]` | `function(string): string` | a column's heading |

Returns `string`.

#### `filterRows(rows, model, o)`

The rows that pass a filter model (and a quick filter), each filter's column read as the row's property of that name unless a value function says otherwise: what a chart, an in-memory source or a page without a grid uses.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `model` | `Object&lt;string, ColumnFilter&gt;` |  |
| `[o]` | `{quickFilter: string, columns: Array&lt;{id: string, field: string}&gt;, value: function(Object, Object): *}` | columns: where the quick filter looks (default: the model's columns); value: a row's value in a column (default: row[column.field or column.id]) |

Returns `Object[]`.

#### `textSortKey(text)`

A drawn cell's sort key, read as the console's tables read it: an amount (separators, signs with the true minus or a dash, k, m, mm, b, bn, tn, a trailing % or bp) is a number; an ISO date is its time; anything else is its lower-cased text. The document table sorts by it, as the console's server tables do.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | the cell's text as shown |

Returns `{n: number, s: string}`: n for a number or a date, else s.

#### `compareTextKeys(a, b)`

The order of two sort keys (textSortKey): numbers and dates before text, numbers by value, text by code point.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `{n: number, s: string}` |  |
| `b` | `{n: number, s: string}` |  |

Returns `number`.

### drishti_aggregate.js

#### `AGG_FUNCS`

The functions by name.

#### `aggFunc(name)`

A function by its name (the server's: sum, count, count_distinct, avg ...), or a registered one; null when the browser does not compute it.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?AggFunc`.

#### `registerAggFunc(name, fn, o)`

Registers a host's own aggregation for client-side rows (the AG Grid-style adapter's aggFuncs): it is given every member's value of a cell or total and answers the figure; the state is the list of values, so a total is still made from its own members, never from other cells' figures. A built-in name cannot be replaced. The name must be a plain word (it goes into a measure's text, name(FIELD)).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Array&lt;*&gt;): *` | the figure of the members' values |
| `[o]` | `{label: string, numeric: boolean}` |  |

Returns `AggFunc`.

#### `unregisterAggFunc(name)`

Forgets a registered aggregation (a grid that registered it is gone).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `boolean`: whether it was registered.

#### `aggregate(values, func)`

The aggregate of some values by a function (a one-off: a selection's figure, a group's, a chart's category). The mask is never summed: a masked member makes every numeric aggregation (sum, min, max, avg) masked, and a distinct count counts all masks as one value.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Iterable&lt;*&gt;` |  |
| `func` | `string` |  |

Returns `*`.

#### `isMasked(v)`

Whether a value is the Data Protocol's mask ({"$masked": true}): a value the reader may not see.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

#### `mergeMasks(values)`

The aggregate of restricted values: {"$masked": true}, with a reason only when every restricted member names the same one.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Iterable&lt;*&gt;` | (members that are not restricted are ignored) |

Returns `{$masked: true, reason?: string}`.

### drishti_restricted.js

#### `registerMaskReasons(table)`

Registers the words each reason word is shown as ("entitlement" shows "your entitlements do not include this"). A later registration of the same word replaces the earlier. Words are plain text; nothing in a library names a reason.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `Object&lt;string, string&gt;` | reason word to the words a reader sees |

Returns `void`.

#### `maskReasons()`

The reasons registered, as a copy.

Returns `Object&lt;string, string&gt;`.

#### `clearMaskReasons()`

Forgets every registered reason (a page that swaps its host's words, a test).

Returns `void`.

#### `restrictedValue(reason)`

A restricted value: {"$masked": true} with the reason when there is one.

| Parameter | Type | Meaning |
|---|---|---|
| `[reason]` | `string` | a reason word |

Returns `{$masked: true, reason?: string}`.

#### `maskReason(v)`

The reason word of a restricted value, or '' (not restricted, or no reason given).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `maskWords(v)`

The words a reader sees for a restricted value: the registered words of its reason, else '' (an unknown reason is the plain mask: the word itself is never shown, it may be a host's internal name).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `maskLabel(v)`

The text of a restricted value for a screen reader and a tooltip: "Restricted" or "Restricted: &lt;words&gt;".

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `maskText(v)`

The text of a restricted value in a copy or an export: "Restricted (&lt;reason word&gt;)" for a registered reason, else "Restricted". The value itself was never sent, so nothing else can be written.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `maskChip(doc, value, o)`

The one drawing of a restricted value: a chip of dots whose text alternative is "Restricted: &lt;words&gt;". Never throws for a value that is not restricted (it draws the plain mask).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `value` | `*` | the restricted value ({"$masked": true, "reason": "..."}) |
| `[o]` | `MaskChipOptions` |  |

Returns `HTMLElement`.

#### `NOTICE_TONES`

The tones a notice may have.

#### `normalizeNotices(list)`

A list of notices cleaned: entries without an id or words dropped, a repeated id keeps its last, the protocol's and the contract's tones muted and ok are info and good, an unknown tone is info.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `*` |  |

Returns `Notice[]`.

#### `noticeLine(list)`

The notices as one line of text (a tooltip, an export header, a log).

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Notice[]` |  |

Returns `string`.

#### class `NoticeSlot`

A panel's notice slot: one status line (a polite live region) the host puts in the card chrome. set() replaces the list; a notice is drawn in place and announced once, when its id first appears or its words change; an unchanged notice is left alone.

##### `new NoticeSlot(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `{label?: string}` | label: the region's name for a screen reader (default "Notices") |

##### `NoticeSlot.set(list)`

Replaces the notices.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Notice[]` |  |

Returns `NoticeSlot`.

##### `NoticeSlot.list()`

The notices now shown.

Returns `Notice[]`.

##### `NoticeSlot.clear()`

Takes every notice off (the slot hides).

Returns `NoticeSlot`.

#### `noticeSlot(doc, list)`

A new notice slot with its notices.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[list]` | `Notice[]` |  |

Returns `NoticeSlot`.

### drishti_util.js

#### `isObject(v)`

Whether a value is a plain object (not null, not a list).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

#### `clamp(v, lo, hi)`

A number held between two bounds.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |
| `lo` | `number` |  |
| `hi` | `number` |  |

Returns `number`.

#### `pad(n, width)`

A whole number as text of a width, with leading zeros (pad(7) is "07").

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |
| `[width=2]` | `number` |  |

Returns `string`.

#### `copyText(win, text)`

Writes text to the system clipboard when the page has one; a refusal (no permission, no clipboard) is not an error.

| Parameter | Type | Meaning |
|---|---|---|
| `[win]` | `Window` | default: the global |
| `text` | `string` |  |

Returns `boolean`: whether a write was started.

#### `fetcher(custom, win)`

The fetch to use: the one given, else the page's own, bound to it; null when there is none.

| Parameter | Type | Meaning |
|---|---|---|
| `[custom]` | `function` |  |
| `[win]` | `Object` | default: the global |

Returns `?function`.

#### `now()`

A fine clock in milliseconds (performance.now where there is one, else the date).

Returns `number`.

### drishti_dom.js

#### `h(doc, tag, p, children)`

Makes an element: classes, text, attributes, data, CSSOM styles (never a style attribute), listeners and children.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `tag` | `string` |  |
| `[p]` | `{cls: string, text: string, attrs: Object&lt;string, string&gt;, data: Object&lt;string, string&gt;, style: Object&lt;string, string&gt;, on: Object&lt;string, function(Event): void&gt;}` |  |
| `[children]` | `Array&lt;(Node\|string\|null)&gt;` |  |

Returns `HTMLElement`.

#### `buttonEl(doc, p, children)`

The plain button of drishti-core's own parts (the shell, the as-of control, the command line), which cannot use drishti-inputs' Button: a &lt;button type="button"&gt; made through h.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[p]` | `Object` | as for h (the type attribute is set) |
| `[children]` | `Array&lt;(Node\|string\|null)&gt;` |  |

Returns `HTMLButtonElement`.

#### `escapeHtml(s)`

The one HTML escape of Drishti Elements: text made safe for an element's text and for a quoted attribute value (double or single quotes), and for XML text too (SVG, SpreadsheetML). Escapes & &lt; &gt; " ' ; null and undefined are the empty string.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `*` |  |

Returns `string`.

#### `placeAt(el, x, y)`

Keeps a floating element inside the window: at (x, y), moved left or up when it would leave it.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `x` | `number` |  |
| `y` | `number` |  |

Returns `void`.

#### `placeUnder(el, anchor, o)`

Places a floating element (position: fixed) under an anchor, or above it when there is no room below, inside the window.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `anchor` | `Element` |  |
| `[o]` | `{gap: number, matchWidth: boolean}` | gap default 4 px; matchWidth: at least as wide as the anchor |

Returns `void`.

#### `attrAllowed(name)`

Whether an attribute name may carry a value from data (the allow-list, data-* and aria-*; never on*, style, src, srcdoc, formaction).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `boolean`.

#### `safeUrl(u)`

The address itself when it is safe in an href (control characters and spaces around it ignored), else null.

| Parameter | Type | Meaning |
|---|---|---|
| `u` | `*` |  |

Returns `?string`.

#### `foreignAttrs(doc, href)`

The anchor attributes an address needs: an address on another origin than the page opens in a new tab and carries no opener (target=_blank, rel="noopener noreferrer"); an address of this origin (or a relative one) gets none, so it stays in the same tab.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `href` | `*` |  |

Returns `Object&lt;string, string&gt;`.

### drishti_parse.js

#### `parseNumberText(text, locale)`

A number from typed or pasted text: 1,250,000.5; −1.5; (2,000); 1.25m, 300k, 2bn; 12.5%; in a locale whose marks differ (de-DE: 1.250.000,5). Null when it does not read.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[locale]` | `string` |  |

Returns `?number`.

#### `numberEditText(v, locale)`

A number as an editor shows it for changing: no grouping, every digit, the locale's decimal mark and the true minus.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `[locale]` | `string` |  |

Returns `string`.

### drishti_files.js

#### `toCsv(t, o)`

The table as CSV text.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `ExportTable` |  |
| `[o]` | `{formatted: boolean, separator: string, bom: boolean}` | formatted: values as shown (named formats), else raw (default); separator default ","; bom default true |

Returns `string`.

#### `download(doc, name, content, type)`

Hands the person a file: text, bytes or a data: URL, through a blob link (nothing leaves the page).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `name` | `string` | the file's name |
| `content` | `(string\|Uint8Array\|Blob)` | text, bytes, a Blob, or a data: URL (a PNG from a canvas) |
| `[type='text/plain']` | `string` | the MIME type of text or bytes |

Returns `void`.

### drishti_explain.js

#### `sparkline(doc, values, limit, prefix)`

A small line of figures over time, as SVG (the colours are the style sheet's: .&lt;prefix&gt;-spark).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `values` | `number[]` |  |
| `[limit]` | `number` | a dashed line at the limit |
| `[prefix='dx']` | `string` | the class prefix of the component drawing it (dg: the grid, dc: the chart) |

Returns `SVGElement`.

#### `renderExplain(el, st, mode, o)`

Draws an Explain state into its place: 'drawer' and 'card' one column, 'split' three panes (the explanation, the worst scenarios, the trend).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the place |
| `st` | `?ExplainState` | nothing yet: the hint of how to ask |
| `mode` | `('drawer'\|'card'\|'split')` |  |
| `[o]` | `{onClose: function(): void, explainable: boolean, prefix: string, hint: string}` | onClose: a close button; prefix: the component's class prefix (default dx); hint: the words shown before anything is asked |

Returns `void`.

### drishti_tour.js

#### class `Tour`

A page walked in steps: the parts marked for a step shown, the others hidden, Back and Next and the step in words.

##### `new Tour(root, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Element` | the part of the page the tour walks |
| `[o]` | `TourOptions` |  |

##### `Tour.go(n)`

Shows a step (clamped to the steps there are).

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `number`: the step shown.

##### `Tour.next()`

The next step.

Returns `number`.

##### `Tour.back()`

The step before.

Returns `number`.

##### `Tour.destroy()`

Stops the tour: every part shown again, the controls let go.

Returns `void`.

### drishti_visual.js

#### `DENSITIES`

The densities every component shares (the grid's three), in the order a picker lists them.

#### `blend(a, b, f)`

A colour between two (each a hex or rgb() colour), as rgb().

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `string` |  |
| `b` | `string` |  |
| `f` | `number` | 0 is a, 1 is b |

Returns `string`.

#### `alpha(c, a)`

A colour with an alpha, as rgba().

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `string` |  |
| `a` | `number` | 0 to 1 |

Returns `string`.

#### `visualTheme(o)`

The look every drawing component shares (the chart, the graph, the tree): the tokens it draws with, the categorical palette, the tones a spec names, the ramps of scales and the density.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{element: Element, theme: string, density: string, tokens: Object&lt;string, string&gt;}` | element: read the page's computed tokens on it; theme: read a theme of the table instead; tokens: given outright (tests) |

Returns `VisualTheme`.

#### `toneColour(th, tone, i)`

A tone a spec names (good, bad, warn, accent, muted ...) as its colour, or the colour itself, or the palette's nth.

| Parameter | Type | Meaning |
|---|---|---|
| `th` | `VisualTheme` |  |
| `tone` | `*` | a name, a colour, or a number (the palette's index) |
| `[i]` | `number` | the palette's index when tone is empty |

Returns `string`.

#### `rampColour(ramp, v, lo, hi)`

The colour of a value on a ramp (five colours) between lo and hi.

| Parameter | Type | Meaning |
|---|---|---|
| `ramp` | `string[]` |  |
| `v` | `number` |  |
| `lo` | `number` |  |
| `hi` | `number` |  |

Returns `string`.

#### `formatterFor(f)`

A formatter for a spec's format: a drishti-core named format (amount0, pct2, compact ...), money (compact, two decimals), number, integer, percent, bp, date, {currency: 'USD'}, or a function. Nothing given: a compact figure for large values, else up to two decimals.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `*` |  |

Returns `function(*): string`.

### drishti_index.js

#### `install(root)`

Starts drishti-core in a page (the bundle calls it when it loads; nothing happens without a document): the resize component, and the older global names for what lives here (window.Drishti.resize, window.Drishti.GridKeys) and window.Drishti.elements.load.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

### Types of drishti-core

#### `AggFunc` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `label` | `string` |  |
| `init` | `function(): *` |  |
| `add` | `function(*, *): *` | the state with one more value (returns the state) |
| `merge` | `function(*, *): *` | two states as one |
| `result` | `function(*): *` | the figure |
| `numeric` | `boolean` | whether the values are numbers |

#### `ClientOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[base='']` | `string` | put before every path that does not start with http(s):// or / |
| `[asOf]` | `(string\|function(): ?string)` | the as-of date sent with every call (a function: asked at each call) |
| `[asOfHeader='X-Drishti-As-Of']` | `string` | the name of the header that carries the as-of date |
| `[asOfHeaders]` | `function((string\|Object)): Object&lt;string, string&gt;` | when asOf gives an as-of value ("live" or {date, instant, position}, see drishti_asof.js) the host names the headers it becomes (asOfHeaders(value, names) in drishti_asof.js does it); without it an object value sends its date under asOfHeader |
| `[headers]` | `Object&lt;string, string&gt;` | sent with every call |
| `[credentials='same-origin']` | `string` | the fetch credentials: the browser's session |
| `[retries=2]` | `number` | how many more tries a GET gets after a network failure or 502, 503, 504 |
| `[retryDelay=300]` | `number` | the first pause in ms (then doubled) |
| `[timeout=0]` | `number` | ms before a call is given up (0: none) |
| `[onUnauthorized]` | `function(ApiError): void` | told of a 401 (the session ended) |
| `[fetch]` | `function(string, Object): Promise&lt;Response&gt;` | the fetch to use (default: globalThis.fetch) |
| `[unreachable]` | `string` | the words when the server cannot be reached |
| `[errorFrom]` | `function(*, number): ({code: ?string, detail: ?string, issues: ?Array}\|string\|null\|undefined)` | reads an error answer in the server's own shape: given the body and the status it returns {code, detail, issues?} (or just the words as a string); null or undefined leaves the answer to the two shapes errorWords knows. For an engine or a module that answers errors in its own way |

#### `CallOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[signal]` | `AbortSignal` | aborts the call |
| `[headers]` | `Object&lt;string, string&gt;` |  |
| `[asOf]` | `?string` | this call's as-of date (null: none) |
| `[retries]` | `number` | this call's retries (a POST gets none unless given) |
| `[timeout]` | `number` |  |
| `[fallback]` | `string` | the words of an error without the server's own |
| `[as='json']` | `('json'\|'text'\|'blob'\|'response')` | what the call returns |

#### `Envelope` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `ok` | `boolean` |  |
| `status` | `number` | 0 when the server was not reached |
| `body` | `*` | the JSON answer ({} when there was none); on a failure {detail} at least |
| `error` | `?ApiError` |  |

#### `ShellBarItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` | what it is, in words (the text alternative of an icon) |
| `[icon]` | `(string\|Node\|function(Document): Node)` | a glyph, or the host's own drawing; without one the label shows |
| `[count]` | `number` | a count beside it ("3"); 0 and undefined show none |
| `[href]` | `string` | a link (a safe address only) |
| `[run]` | `function(ShellBarItem): void` | or a button's action |
| `[tone]` | `string` | good, warn or bad: the count's tone |

#### `ShellOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[brand]` | `{text: string, href: string, label: string}` | the product's name and where it goes (the host's, from its config) |
| `[commandLine]` | `(CommandLine\|Object\|Node)` | a CommandLine, the options of one (the shell makes it: mnemonics, suggest, ...), or any node the host puts in the middle of the bar |
| `[asOf]` | `(AsOf\|Object\|Node)` | an AsOf control, the options of one, or any node for the as-of slot |
| `[bar]` | `ShellBarItem[]` | the icon row |
| `[subBar]` | `{facts: Array&lt;{label: string, value: string, tone: string}&gt;, actions: Array&lt;{id: string, label: string, href: string, run: function(): void, disabled: boolean}&gt;, title: string}` |  |
| `[tabs]` | `Array&lt;{id: string, label: string, href: string, count: number}&gt;` |  |
| `[current]` | `string` | the id of the current tab |
| `[footer]` | `{text: string, items: Array&lt;{text: string, href: string}&gt;}` |  |
| `[main]` | `Node` | the content |
| `[route]` | `RouteState` | the page's state in the address |
| `[state]` | `Object` | the state to start with (default: the address's) |
| `[navLabel='Primary']` | `string` | names the bar's navigation for a screen reader |
| `[skipLabel='Skip to content']` | `string` |  |
| `[toastMs=9000]` | `number` |  |

#### `AsOfOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[kind='date']` | `('date'\|'instant'\|'position')` | what the control moves: a business date, an instant, or a host position |
| `[value='live']` | `*` | the value to start with |
| `[min]` | `string` | the earliest (a date or an instant, by kind) |
| `[max]` | `string` | the latest |
| `[step='day']` | `(string\|number)` | the step: day, hour, minute or a number of milliseconds (kind instant); days for date are always 1 |
| `[positions]` | `Array&lt;{id: string, label: string}&gt;` | kind position: the host's positions, oldest first |
| `[markers]` | `Array&lt;{at: string, label: string}&gt;` | marks on the slider: at is a date, an instant or a position id by kind |
| `[playMs=1000]` | `number` | the pause between steps of Play |
| `[bus]` | `EventBus` | where asof.changed is published (default: the page's shared bus) |
| `[onChange]` | `function(Object): void` | also told of a change, with the same payload |
| `[snap]` | `function((string\|Object)): (string\|Object)` | the host moves a value to one it has (the previous business day) |
| `[label='As of']` | `string` | the group's name for a screen reader |

#### `ChipsOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[values]` | `Array&lt;string\|number\|boolean&gt;\|string` | the list, or its JSON text (["fx","rates"]) as a promoted column holds it |
| `[max]` | `number` | chips shown collapsed (default 3; compact: 1) |
| `[compact]` | `boolean` | a grid cell's form: the first chip and a count badge |
| `[expanded]` | `boolean` | start expanded |
| `[label]` | `string` | what the list is, for screen readers ("Tags") |

#### `Mnemonic` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `word` | `string` | the short word typed first ("VAR"); letters and digits, any case |
| `[arg]` | `(string\|{name: string, required: boolean})` | the argument it takes: its name ("desk"), or {name, required} |
| `title` | `string` | what it does, in words ("Open the risk measure of a desk") |
| `go` | `function(string, Object): *` | does it; given the argument text ('' when none) and {mnemonic, text} |

#### `Suggestion` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `title` | `string` |  |
| `[detail]` | `string` |  |
| `go` | `function(): *` |  |

#### `PaletteCommand` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `title` | `string` | what the list shows and the search reads ("Go to the risk measure page") |
| `[group='Commands']` | `string` | Commands, Pages, Words or the page's own |
| `[detail]` | `string` | a quieter second line |
| `[words]` | `string[]` | more words that find it (synonyms) |
| `[keys]` | `string[]` | the key chords to show beside it ("Ctrl+S") |
| `[href]` | `string` | a page: opened with the address (a safe one only) when there is no run |
| `[run]` | `function(PaletteCommand): void` | what it does |

#### `BusinessDate` : `Object`

A business date: year, month (1 to 12) and day.

| Name | Type | Meaning |
|---|---|---|
| `y` | `number` |  |
| `m` | `number` | 1 to 12 |
| `d` | `number` | 1 to 31 |

#### `DockNode` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `type` | `('tabs'\|'split')` |  |
| `[panels]` | `string[]` | tabs: the panel ids, in tab order |
| `[active]` | `string` | tabs: the shown panel |
| `[dir]` | `('row'\|'column')` | split: row puts a left of b, column puts a above b |
| `[ratio]` | `number` | split: a's share, 0.1 to 0.9 |
| `[a]` | `DockNode` |  |
| `[b]` | `DockNode` |  |

#### `DockOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `model` | `DockModel` |  |
| `render` | `function(string): HTMLElement` | the element of a panel (made once; moved between groups, never rebuilt) |
| `[title]` | `function(string): string` | a panel's tab text (default: its id) |
| `[popOut=true]` | `boolean` | the Pop out button |

#### `Listener`

A listener: the event's payload and its name.

| Name | Type | Meaning |
|---|---|---|
| `payload` | `*` |  |
| `type` | `string` |  |

#### `ExplainResult` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[title]` | `string` | what is explained ("risk measure 99% 1d") |
| `[value]` | `string` | the figure as shown |
| `[scope]` | `string` | where it holds (the members, the date) |
| `[steps]` | `Array&lt;{label: string, value: string}&gt;` | how it was made, in order |
| `[parts]` | `Array&lt;{label: string, value: number, text: string}&gt;` | what it is made of (a bar each; a diversification part too) |
| `[partsTitle]` | `string` | the parts' heading ("Stand-alone by Book") |
| `[scenarios]` | `Array&lt;{label: string, value: string}&gt;` | the worst scenarios (the terminal's middle pane) |
| `[trend]` | `number[]` | the figure over time (the terminal's right pane) |
| `[limit]` | `number` | a limit drawn on the trend |
| `[links]` | `Array&lt;{label: string, href: string}&gt;` | where to go next |
| `[note]` | `string` | a last word (an approximation, a fallback) |

#### `ExplainState` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `row` | `number` |  |
| `col` | `number` |  |
| `loading` | `boolean` |  |
| `result` | `?(ExplainResult\|string\|Node)` |  |
| `error` | `?Error` |  |

#### `FigureDelta` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `value` | `(number\|string)` | the change ("+2.1", 2.1, "1.4%") |
| `[text]` | `string` | the change as shown, when value is not the words ("+2.1 bp") |
| `[label]` | `string` | against what ("prior day") |
| `[tone]` | `('good'\|'bad'\|'neutral')` | by default from the sign of a number: up good, down bad (goodWhen 'down' flips it) |
| `[direction]` | `('up'\|'down'\|'flat')` | by default from the sign |
| `[goodWhen='up']` | `('up'\|'down')` | which direction is good |

#### `FigureOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `label` | `string` | what the figure is ("risk measure 99% 1d") |
| `value` | `*` | the figure (text, a number already shown as text, or a restricted value) |
| `[unit]` | `string` | shown small after the value ("USD m") |
| `[delta]` | `FigureDelta` |  |
| `[spark]` | `number[]` | a trend, drawn as a sparkline |
| `[meter]` | `{value: number, limit: number, label: string}` | the figure against a limit, drawn as a native meter |
| `[visual]` | `(Node\|function(Document): Node)` | a visual the host draws (a bullet bar from drishti-chart) |
| `[notices]` | `Array&lt;{id: string, text: string, tone: string}&gt;` | the facts about the whole figure ("as of 10:04") |
| `[href]` | `string` | the tile is a link |
| `[onClick]` | `function(Event): void` | the tile is a button |
| `[id]` | `string` |  |

#### `ExportTable` : `Object`

A table to export.

| Name | Type | Meaning |
|---|---|---|
| `columns` | `Array&lt;{header: string, type: string, format: *, width: number}&gt;` |  |
| `rows` | `Array&lt;Array&lt;*&gt;&gt;` | raw values, one array per row, in the columns' order |
| `[levels]` | `number[]` | each row's outline level (0: none), for group rows and their members |
| `[bold]` | `boolean[]` | rows drawn bold (group rows and totals) |

#### `SortItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `sort` | `('asc'\|'desc')` |  |

#### `ColumnFilter` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `type` | `('text'\|'number'\|'date'\|'set'\|'blank'\|'list')` |  |
| `[op]` | `string` | list: has, anyOf, allOf (a list attribute, as Rachana's has / any_of / all_of); text: contains, notContains, equals, notEquals, startsWith, endsWith; number and date: equals, notEquals, lt, lte, gt, gte, between; blank: blank, notBlank |
| `[value]` | `*` |  |
| `[valueTo]` | `*` | the upper end of between (inclusive) |
| `[values]` | `Array&lt;*&gt;` | set: the members kept; list: the values asked for (op has: one; anyOf, allOf: several) |
| `[excluded]` | `Array&lt;*&gt;` | set: the members left out |

#### `NumberOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[decimals=0]` | `number` | decimals shown (half up); with maxDecimals, the fewest shown |
| `[maxDecimals]` | `number` | the most decimals shown: trailing zeros beyond decimals are dropped (1.50 reads 1.5) |
| `[grouping=true]` | `boolean` | commas every three digits |
| `[sign='auto']` | `('auto'\|'always'\|'never')` | auto: a minus when negative; always: "+" on a positive value too; never: no sign |
| `[minus='−']` | `string` | the minus sign (the console's few ASCII-minus charts pass '-') |
| `[scale=1]` | `number` | multiplied in first (100 for a percentage of a fraction) |
| `[prefix='']` | `string` | before the digits, after the sign ("$") |
| `[suffix='']` | `string` | after the digits ("%", " bp") |
| `[empty='—']` | `string` | what null, undefined, NaN and the infinities read as |
| `[locale]` | `string` | a BCP 47 locale for the group and decimal separators (default: the server's: comma and point) |

#### `CompactOptions` : `Object`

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

#### `KeyBinding` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the binding's name, unique in the registry ("palette.open") |
| `keys` | `(string\|string[])` | one or more key names; a name is a chord ("Mod+K", "Shift+ArrowLeft") or a sequence of chords separated by spaces ("G P": press G, then P) |
| `[scope='global']` | `string` | dialog, panel, screen or global (the registry's own list): the most specific active scope wins |
| `[area='']` | `string` | a part of the page the binding belongs to; it fires only where the event's target sits inside an element with data-keys-area="&lt;area&gt;" (or where the host's areaOf says so). No area: everywhere |
| `[group]` | `string` | the heading of its row in a keys sheet and a palette |
| `[description]` | `string` | what it does, in words (a binding without one is not listed to a person) |
| `[when]` | `function(KeyboardEvent): boolean` | a condition; false lets the next binding or the browser have the key |
| `run` | `function(KeyboardEvent): void` | what it does |
| `[typing=false]` | `boolean` | fires while a text field has the focus (by default a key typed into a field is the field's) |
| `[capture=false]` | `boolean` | heard before the page's own handlers |

#### `ToastOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[text]` | `string` | the message, as text |
| `[html]` | `string` | the message as markup (escape what is not yours) |
| `[href]` | `string` | the toast is a link |
| `[className]` | `string` | the toast's classes |
| `[attrs]` | `Object&lt;string, string&gt;` | more attributes (data-toast ...) |
| `[action]` | `{label: string, run: function(): void, className: string}` | a button in the toast; a click runs it and closes the toast |
| `[timeout]` | `number` | ms before it goes (the tray's default; 0: it stays) |

#### `TrackHandlers` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[start]` | `function(PointerEvent): (boolean\|void)` | the press became a drag; false cancels it |
| `move` | `function(PointerEvent): void` |  |
| `end` | `function(PointerEvent, boolean, boolean): void` | (event, committed, moved): committed is false after Escape or a cancel |

#### `MaskChipOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[compact]` | `boolean` | dots only, for a narrow cell (the words stay in the label and the tooltip) |
| `[words]` | `boolean` | show the registered words beside the dots (a record panel, a form field) |

#### `Notice` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the notice's identity (the same id is the same notice: announced once, replaced in place) |
| `text` | `string` | the words, a fact about the whole scope ("Partial data: 2 of 5 desks answered") |
| `[tone='info']` | `('info'\|'good'\|'warn'\|'bad')` |  |

#### `ChipOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `channel` | `string` | the channel to follow (the one the cards share) |
| `[bus]` | `Object` | default drishti-core's |
| `[describe]` | `function(string[]): string` | the words for a selection ("Desk Rates, Credit") |
| `[history=10]` | `number` |  |

#### `StateOptions` : `Object`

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

#### `TourOptions` : `Object`

The options of a tour.

| Name | Type | Meaning |
|---|---|---|
| `[steps]` | `number` | how many steps (default: the highest step the marks name) |
| `[at=1]` | `number` | the step shown first |
| `[onStep]` | `function(number): void` | told each step shown (after its parts are shown: a chart there may resize) |
| `[words]` | `function(number, number): string` | the step in words (default "Step 2 of 4") |

#### `VisualTheme` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `dark` | `boolean` |  |
| `tokens` | `Object&lt;string, string&gt;` | the token values by name without --d- (ink, muted, link ...) |
| `palette` | `string[]` | the categorical colours, in order |
| `density` | `string` |  |
| `tones` | `Object&lt;string, string&gt;` | good, bad, warn, accent, link, pos, neg, muted, faint, ink |
| `sequential` | `string[]` | five colours from faint to strong |
| `diverging` | `string[]` | five colours, negative to positive through the ground |
| `nodata` | `string` |  |

## drishti-inputs

Bundle `elements/drishti-inputs/drishti_inputs.js`, global `Drishti.elements.inputs`; requires drishti-core.

### drishti_calendar.js

#### `CALENDAR_RULES`

The bundled market calendars as rules (illustrative; a site's own calendars replace them through defineCalendar).

#### `easterSunday(y)`

Easter Sunday of a year (the Gregorian computus).

| Parameter | Type | Meaning |
|---|---|---|
| `y` | `number` |  |

Returns `string`: ISO date.

#### `ruleDate(r, y)`

The day a rule falls on in a year (null when it does not hold that year).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `HolidayRule` |  |
| `y` | `number` |  |

Returns `?string`: ISO date.

#### class `HolidayCalendar`

A business calendar: its weekend, its holidays (from rules and from dates), and the business dates asked of it.

##### `new HolidayCalendar(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{name: string, rules: HolidayRule[], dates: Array&lt;(string\|{date: string, name: string})&gt;, weekend: number[]}` | weekend: the days that are never business days (default [0, 6], Sunday and Saturday); dates: holidays as given (the server's list) |

##### `HolidayCalendar.holidays(y)`

The holidays of a year in order, each with its name.

| Parameter | Type | Meaning |
|---|---|---|
| `y` | `number` |  |

Returns `Array&lt;{date: string, name: string}&gt;`.

##### `HolidayCalendar.holidayName(v)`

A holiday's name, or null when the day is not a holiday (weekends are not holidays).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | a date |

Returns `?string`.

##### `HolidayCalendar.isBusinessDay(v)`

Whether a day is a business day: not a weekend day and not a holiday.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

##### `HolidayCalendar.isWeekend(v)`

Whether a day is a weekend day of this calendar.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

##### `HolidayCalendar.addBusinessDays(v, n)`

The business date n business days away (n negative goes back; 0 rolls a holiday forward to the next business day).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `n` | `number` |  |

Returns `string`.

##### `HolidayCalendar.tMinus(v, n)`

T-n: the n-th business day before a date (T-1 is the previous close).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the day T (default today) |
| `[n=1]` | `number` |  |

Returns `string`.

##### `HolidayCalendar.onOrBefore(v)`

The business day on or before a date (a date that is not a business day rolls back).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

##### `HolidayCalendar.onOrAfter(v)`

The business day on or after a date.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

##### `HolidayCalendar.monthEnd(v)`

The last business day of the month a date is in (month-end).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

##### `HolidayCalendar.monthStart(v)`

The first business day of the month a date is in.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

##### `HolidayCalendar.quarterEnd(v)`

The last business day of the quarter a date is in.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

##### `HolidayCalendar.yearEnd(v)`

The last business day of the year a date is in.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

##### `HolidayCalendar.previousMonthEnd(v)`

The last month-end before a date (the latest month-end that has happened by it, the date itself when it is one).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

##### `HolidayCalendar.businessDaysBetween(from, to)`

Business days after from, up to and including to (negative when to is earlier).

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `*` |  |
| `to` | `*` |  |

Returns `number`.

#### `defineCalendar(name, spec)`

Defines (or replaces) a named calendar: rules, the server's dates, a weekend.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `spec` | `{rules: HolidayRule[], dates: Array&lt;(string\|{date: string, name: string})&gt;, weekend: number[]}` |  |

Returns `HolidayCalendar`.

#### `calendar(name)`

A calendar by name ("US", "UK", "TARGET", "CA", a defined one, "weekends", or a union "US+UK": a day is a holiday in the union when it is one in any), or the calendar itself when one is given.

| Parameter | Type | Meaning |
|---|---|---|
| `[name='weekends']` | `(string\|HolidayCalendar)` |  |

Returns `HolidayCalendar`.

#### `DATE_PRESETS` : `Array&lt;{id: string, label: string}&gt;`

The date-range presets, in the order a picker shows them.

#### `resolvePreset(id, o)`

A preset as dates, from a business date and a calendar: {from, to, label}.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` | one of DATE_PRESETS |
| `[o]` | `{asOf: string, calendar: (string\|HolidayCalendar)}` | asOf: the business date (default today, rolled back to a business day) |

Returns `{from: string, to: string, label: string}`.

#### `parseDateInput(text, o)`

Reads what a person typed as a business date: ISO (2026-11-06), "6 Nov 2026", "Nov 6 2026", T (the business date), T-3 or T+2 (business days), ME, QE, YE (this month's, quarter's, year's last business day), PME (the previous month-end). Null when it does not read.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[o]` | `{asOf: string, calendar: (string\|HolidayCalendar)}` |  |

Returns `?string`: ISO date.

#### `monthGrid(y, m, weekStart)`

The days a month view shows: six weeks of seven days from the week the month starts in.

| Parameter | Type | Meaning |
|---|---|---|
| `y` | `number` |  |
| `m` | `number` | 1 to 12 |
| `[weekStart=1]` | `number` | 0 Sunday, 1 Monday |

Returns `Array&lt;Array&lt;{iso: string, day: number, inMonth: boolean, weekday: number}&gt;&gt;`.

#### `shiftDate(v, n, unit)`

A date moved by whole days, months or years (a month that is shorter keeps its last day: 31 Jan + 1 month is 28 or 29 Feb).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `n` | `number` |  |
| `unit` | `('day'\|'month'\|'year')` |  |

Returns `string`.

### drishti_inputs-dom.js

#### `uid(prefix)`

A new id for an element of a component ("di-&lt;prefix&gt;-&lt;n&gt;").

| Parameter | Type | Meaning |
|---|---|---|
| `prefix` | `string` |  |

Returns `string`.

#### `debounce(fn, ms)`

A function that runs fn once calls stop for ms milliseconds (the last call's arguments); .cancel() drops a pending call, .flush() runs it now.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(...*): void` |  |
| `ms` | `number` |  |

Returns `function(...*): void`.

#### class `InputBase`

The base of every input component: the host element, the options, typed events on a bus and on the element.

##### `new InputBase(host, options, cls)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the component fills |
| `options` | `Object` |  |
| `cls` | `string` | the component's class on the host (di-date, di-multiselect ...) |

##### `InputBase.on(name, fn)`

Listens to one of the component's events.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object, string): void` |  |

Returns `function(): void`: stops listening.

##### `InputBase.emit(name, detail)`

Emits an event on the bus and as a DOM event drishti:&lt;kebab-name&gt; on the host (bubbling).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[detail]` | `Object` |  |

Returns `void`.

##### `InputBase.el(tag, p, children)`

Makes an element of this document.

| Parameter | Type | Meaning |
|---|---|---|
| `tag` | `string` |  |
| `[p]` | `Object` | as drishti-core's h |
| `[children]` | `Array` |  |

Returns `HTMLElement`.

##### `InputBase.destroy()`

Takes the component out of its element.

Returns `void`.

#### class `Popover`

A floating panel under an anchor (position fixed, in the page's body): a click outside and Escape close it; focus goes back to where it was.

##### `new Popover(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `{cls: string, label: string, role: string, onClose: function(): void, theme: Element}` | theme: the element whose density the panel copies |

##### `Popover.isOpen()`

Whether it is open.

Returns `boolean`.

##### `Popover.open(anchor, content, o)`

Opens the panel under an anchor with its content.

| Parameter | Type | Meaning |
|---|---|---|
| `anchor` | `Element` |  |
| `content` | `Node` |  |
| `[o]` | `{focus: boolean}` | focus: keep the focus where it is (a combobox's field keeps it) |

Returns `HTMLElement`.

##### `Popover.place()`

Places the panel again (its content changed size).

Returns `void`.

##### `Popover.close(refocus)`

Closes the panel.

| Parameter | Type | Meaning |
|---|---|---|
| `[refocus]` | `boolean` | give the focus back to what had it |

Returns `void`.

#### class `Listbox`

Options in a list (role listbox): drawn up to a cap, the active one kept by aria-activedescendant on the element that keeps the focus.

##### `new Listbox(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `{multiple: boolean, cap: number, label: string, render: function(Object, HTMLElement): void, onPick: function(Object, Event): void, followActive: boolean}` | cap: options drawn at most (default 300); render: draws an option's content into its element (default: its label and detail); followActive: the active option is the selected one (a menu or a command list: aria-selected follows the keys) |

##### `Listbox.render(items, selected, o)`

Draws options.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Array&lt;{value: *, label: string, detail: string, disabled: boolean, group: string}&gt;` |  |
| `selected` | `function(Object): boolean` | whether an option is selected |
| `[o]` | `{more: number, empty: string}` | more: how many matched beyond these; empty: the words when there are none |

Returns `void`.

##### `Listbox.setActive(i, owner)`

Makes an option the active one (scrolled into view) and tells the focused element.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |
| `[owner]` | `Element` | the element with the focus (its aria-activedescendant) |

Returns `void`.

##### `Listbox.key(e, owner)`

A key from the element with the focus: moves the active option or picks it. Returns whether the key was the list's.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `KeyboardEvent` |  |
| `owner` | `Element` |  |

Returns `boolean`.

#### `normalizeOptions(list)`

Options as the components take them: strings, numbers, or {value, label, detail, disabled, group}.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;(string\|number\|Object)&gt;` |  |

Returns `Array&lt;{value: *, label: string, detail: string, disabled: boolean, group: string}&gt;`.

#### `searchOptions(items, q)`

Options that match a search, best first: the label that is the word, then the label starting with it, then a word of it starting with it, then containing it; the detail last. Every word of the search must match; items that match nothing are left out (items that are plain strings, numbers or {value} are read as their label and come back as given).

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Array&lt;{label: string, detail: string}&gt;` |  |
| `q` | `string` |  |

Returns `Array&lt;Object&gt;`.

### drishti_date-picker.js

#### class `CalendarView`

One or more months of days as a grid (role grid), keyed by the business calendar: what the pickers draw in their popovers.

##### `new CalendarView(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `{calendar: Object, months: number, weekStart: number, businessOnly: boolean, min: string, max: string, focus: string, range: function(): {from: ?string, to: ?string, hover: ?string}, selected: function(string): boolean, onPick: function(string): void, onHover: function(string): void}` | months: how many months side by side (default 1); range: the range to shade (range picker) |

##### `CalendarView.refusal(d)`

Why a day may not be picked, or null when it may.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `string` |  |

Returns `?string`.

##### `CalendarView.render()`

Draws the months from the focused day's.

Returns `void`.

##### `CalendarView.move(n, unit)`

Moves the focused day (and the months shown) and focuses its button.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |
| `unit` | `('day'\|'month'\|'year')` |  |

Returns `void`.

##### `CalendarView.focusDay()`

Puts the keyboard focus on the focused day's button.

Returns `void`.

#### class `DatePicker`

A business-date picker: a field and a calendar. Events: change {value}, invalid {text, reason}, open, close.

##### `new DatePicker(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `DatePickerOptions` |  |

##### `DatePicker.refusal(d)`

Why a date may not be picked, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `string` | ISO |

Returns `?string`.

##### `DatePicker.open()`

Opens the calendar on the value (or the business date).

Returns `void`.

##### `DatePicker.close()`

Closes the calendar.

Returns `void`.

##### `DatePicker.getValue()`

The date (ISO), or null.

Returns `?string`.

##### `DatePicker.setValue(v, emit)`

Sets the date (ISO, a Date or null); change is emitted when a person changed it (or when emit is true).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `[emit]` | `boolean` |  |

Returns `void`.

##### `DatePicker.validate()`

Whether the field holds a date that may be picked (and one when it is required).

Returns `boolean`.

##### `DatePicker.focus()`

Puts the keyboard focus in the field.

Returns `void`.

### drishti_date-range.js

#### class `DateRangePicker`

A date-range picker with presets. Events: change {from, to, preset}, invalid {reason}, open, close.

##### `new DateRangePicker(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `DateRangeOptions` |  |

##### `DateRangePicker.presets()`

The presets this picker offers.

Returns `Array&lt;{id: string, label: string}&gt;`.

##### `DateRangePicker.presetRange(id)`

A preset's dates: a given range as it is, a named one from the business date and the calendar.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `{from: string, to: string}`.

##### `DateRangePicker.text()`

The range in words: "3–7 Nov 2026 · Month to date".

Returns `string`.

##### `DateRangePicker.refusal(from, to)`

Why a range may not be kept, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `?string` |  |
| `to` | `?string` |  |

Returns `?string`.

##### `DateRangePicker.open()`

Opens the panel: presets, two months, the two ends.

Returns `void`.

##### `DateRangePicker.apply()`

Keeps the panel's range (when it may be kept) and closes it.

Returns `boolean`: whether it was kept.

##### `DateRangePicker.close()`

Closes the panel without keeping it.

Returns `void`.

##### `DateRangePicker.getValue()`

The range ({from, to, preset}); a preset's dates as of the business date.

Returns `DateRange`.

##### `DateRangePicker.setValue(v, emit)`

Sets the range: {from, to}, or {preset} (its dates from the business date), or a preset's id.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `(DateRange\|string)` |  |
| `[emit]` | `boolean` | tell listeners (change) |

Returns `void`.

##### `DateRangePicker.setAsOf(asOf)`

Moves the business date: a preset's dates follow it.

| Parameter | Type | Meaning |
|---|---|---|
| `asOf` | `string` |  |

Returns `void`.

### drishti_time-picker.js

#### `parseTime(text)`

Reads a typed time as "HH:MM", or null: 14:05, 14.05, 1405, 905, 9, 2pm, 2:30 pm, 12am, noon, midnight.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `?string`.

#### `parseDateTime(text)`

Reads a date with a time as "YYYY-MM-DDTHH:MM", or null: 2026-12-31T17:00, 2026-12-31 17:00, 2026-12-31 5pm; a date alone is midnight.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `?string`.

#### `timeSlots(step, min, max)`

The times of a day by a step in minutes, between min and max ("HH:MM").

| Parameter | Type | Meaning |
|---|---|---|
| `[step=15]` | `number` |  |
| `[min]` | `string` |  |
| `[max]` | `string` |  |

Returns `string[]`.

#### class `TimePicker`

A time field with the day's times under it. Events: change {value}, invalid {text, reason}.

##### `new TimePicker(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `TimePickerOptions` |  |

##### `TimePicker.open()`

Opens the day's times, the value's (or the nearest) active.

Returns `void`.

##### `TimePicker.close()`

Closes the list.

Returns `void`.

##### `TimePicker.getValue()`

The time ("HH:MM") or null.

Returns `?string`.

##### `TimePicker.setValue(v, emit)`

Sets the time; change is emitted when emit is true and it changed.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `?string` |  |
| `[emit]` | `boolean` |  |

Returns `void`.

##### `TimePicker.validate()`

Whether the field holds a time (and one when it is required).

Returns `boolean`.

##### `TimePicker.focus()`

Puts the keyboard focus in the field.

Returns `void`.

##### `TimePicker.destroy()`

Takes the picker out of its element.

Returns `void`.

#### class `DateTimePicker`

A date and a time with its zone. Events: change {value}, invalid {reason}.

##### `new DateTimePicker(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `DateTimePickerOptions` |  |

##### `DateTimePicker.getValue()`

The value ("YYYY-MM-DDTHH:MM") or null.

Returns `?string`.

##### `DateTimePicker.setValue(v, emit)`

Sets the value.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `?string` |  |
| `[emit]` | `boolean` |  |

Returns `void`.

##### `DateTimePicker.setTimeZone(zone)`

Names the time zone beside the time.

| Parameter | Type | Meaning |
|---|---|---|
| `zone` | `string` |  |

Returns `void`.

##### `DateTimePicker.validate()`

Whether both parts read (and a date when required).

Returns `boolean`.

##### `DateTimePicker.focus()`

Puts the keyboard focus on the date.

Returns `void`.

##### `DateTimePicker.destroy()`

Takes the picker out of its element.

Returns `void`.

### drishti_tree.js

#### class `TreeModel`

A tree with lazy children, tri-state checks and search.

##### `new TreeModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{nodes: TreeNode[], loadChildren: function(TreeNode): Promise&lt;TreeNode[]&gt;, multiple: boolean, value: string[]}` | multiple default true (false: one node is picked) |

##### `TreeModel.setNodes(nodes)`

Replaces the roots (and everything under them).

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `TreeNode[]` |  |

Returns `void`.

##### `TreeModel.node(id)`

A node by id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?TreeNode`.

##### `TreeModel.isBranch(n)`

Whether a node has, or may have, children.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `TreeNode` |  |

Returns `boolean`.

##### `TreeModel.ancestors(id)`

The ids from the root down to a node's parent.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `string[]`.

##### `TreeModel.pathLabel(id)`

The path of labels to a node ("Rates › Swaps").

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `string`.

##### `TreeModel.toggle(id, open)`

Opens or closes a node; opening an unloaded branch asks the loader for its children.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` | default: the other way |

Returns `Promise&lt;void&gt;`.

##### `TreeModel.ensureChildren(n)`

Loads a node's children when they are not known yet.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `TreeNode` |  |

Returns `Promise&lt;void&gt;`.

##### `TreeModel.stateOf(id)`

A node's state: checked (it or an ancestor is), mixed (something under it is), unchecked.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `('checked'\|'mixed'\|'unchecked')`.

##### `TreeModel.check(id, on)`

Checks or unchecks a node (single: picks it alone). The selection stays compact: a parent whose children are all checked becomes the parent; unchecking under a checked parent checks the parent's other children instead.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[on]` | `boolean` | default: the other way (a mixed node becomes checked) |

Returns `void`.

##### `TreeModel.checkAll(on)`

Checks every root (everything), or nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

##### `TreeModel.getValue(o)`

The selection: compact (a checked node stands for everything under it; the default) or the loaded leaves under it.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{mode: ('compact'\|'leaves')}` |  |

Returns `string[]`.

##### `TreeModel.setValue(ids)`

Sets the selection (ids; ids not loaded yet are kept and apply when they load).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

##### `TreeModel.search(q, server)`

Searches: the loaded nodes whose label or detail holds every word, with their ancestors opened. With a server hook, its answer (nodes with their paths) is merged in first.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |
| `[server]` | `function(string): Promise&lt;Array&lt;{node: TreeNode, path: TreeNode[]}&gt;&gt;` |  |

Returns `Promise&lt;number&gt;`: how many matched.

##### `TreeModel.rows()`

The visible rows, in order: the roots and the children of open nodes (only the search's matches and their ancestors while searching).

Returns `TreeRow[]`.

##### `TreeModel.summary(o)`

The selection in words: "Rates, FX › Spot" or "3 selected" past a few; "Everything" when every root is checked.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{max: number, none: string}` | max: names shown before a count (default 2) |

Returns `string`.

### drishti_tree-picker.js

#### class `TreePicker`

A tree picker. Events: change {value, leaves}, open, close, loadFailed {id, error}.

##### `new TreePicker(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `TreePickerOptions` |  |

##### `TreePicker.open()`

Opens the panel (focus in the search field).

Returns `void`.

##### `TreePicker.close()`

Closes the panel.

Returns `void`.

##### `TreePicker.render()`

Draws the tree, the count and the button's words.

Returns `void`.

##### `TreePicker.expand(id, open)`

Opens or closes a node (children from the server the first time).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

##### `TreePicker.checkAll(on)`

Checks everything or nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

##### `TreePicker.getValue(o)`

The checked ids (compact), or the loaded leaves under them.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{mode: ('compact'\|'leaves')}` |  |

Returns `string[]`.

##### `TreePicker.setValue(ids)`

Sets the checked ids.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

##### `TreePicker.setNodes(nodes)`

Replaces the roots.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `import('./drishti_tree.js').TreeNode[]` |  |

Returns `void`.

### drishti_field-picker.js

#### class `FieldPicker`

A field picker.

##### `new FieldPicker(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `{label: string, title: string, hint: string, groups: function(): PickerGroup[], onPick: function(PickerItem, ?PickerItem, {close: boolean}): void, link: {label: string, run: function(): void}, theme: Element, keys: string}` | groups: asked again after each pick; onPick: the item (and the child picked, else null); link: a button in the foot (Customize ›); keys: the foot's words about the keys |

##### `FieldPicker.isOpen()`

Whether it is open.

Returns `boolean`.

##### `FieldPicker.open(anchor)`

Opens the picker under an anchor.

| Parameter | Type | Meaning |
|---|---|---|
| `anchor` | `Element` |  |

Returns `HTMLElement`: the panel.

##### `FieldPicker.close()`

Closes it.

Returns `void`.

##### `FieldPicker.refresh()`

Draws the items again (after a pick changed them), keeping the search and the active item.

Returns `void`.

### drishti_multiselect.js

#### class `MultiSelect`

A multi-select with search, chips and select-all. Events: change {value, added, removed}, open, close.

##### `new MultiSelect(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `MultiSelectOptions` |  |

##### `MultiSelect.open()`

Opens the list.

Returns `void`.

##### `MultiSelect.close()`

Closes the list.

Returns `void`.

##### `MultiSelect.toggle(v)`

Picks or unpicks one value.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `void`.

##### `MultiSelect.selectAll(on)`

Picks every option the search matches (or every option), or none (Clear: every pick, matching or not).

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

##### `MultiSelect.render()`

Draws the chips.

Returns `void`.

##### `MultiSelect.getValue()`

The picked values, in the options' order.

Returns `Array&lt;*&gt;`.

##### `MultiSelect.setValue(values)`

Sets the picked values.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Array&lt;*&gt;` |  |

Returns `void`.

##### `MultiSelect.setOptions(options)`

Replaces the options (picks that are no longer options are dropped).

| Parameter | Type | Meaning |
|---|---|---|
| `options` | `Array` |  |

Returns `void`.

##### `MultiSelect.focus()`

Puts the keyboard focus in the field.

Returns `void`.

### drishti_combobox.js

#### class `TypeAhead`

Options from a source as a person types: debounced, cached, aborted and in order.

##### `new TypeAhead(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{source: (Array\|function(string, AbortSignal): Promise&lt;Array&gt;), debounceMs: number, minChars: number, cacheSize: number, onResult: function({query: string, options: Array, error: ?Error, loading: boolean}): void}` | debounceMs default 200 (0 for a list); minChars default 1 (0 for a list); cacheSize default 50 queries |

##### `TypeAhead.query(q)`

Asks for the options of a query (after the debounce); the answer goes to onResult.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

##### `TypeAhead.abort()`

Aborts the request in flight.

Returns `void`.

##### `TypeAhead.cancel()`

Stops: no answer is given after this.

Returns `void`.

#### class `Combobox`

A combobox with type-ahead. Events: change {value, option}, search {query}, error {error}.

##### `new Combobox(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `ComboboxOptions` |  |

##### `Combobox.isOpen()`

Whether the list is open.

Returns `boolean`.

##### `Combobox.close()`

Closes the list.

Returns `void`.

##### `Combobox.pick(it)`

Picks an option.

| Parameter | Type | Meaning |
|---|---|---|
| `it` | `{value: *, label: string}` |  |

Returns `void`.

##### `Combobox.getValue()`

The value ({value, label}) or null.

Returns `?{value: *, label: string}`.

##### `Combobox.setValue(v, emit, option)`

Sets the value.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `?{value: *, label: string}` |  |
| `[emit]` | `boolean` |  |
| `[option]` | `Object` | the option picked (passed on in change) |

Returns `void`.

##### `Combobox.focus()`

Puts the keyboard focus in the field.

Returns `void`.

##### `Combobox.destroy()`

Stops the type-ahead and takes the combobox out.

Returns `void`.

### drishti_select.js

#### class `Select`

A single-choice select with keyboard, type-ahead and search. Events: change {value, option} (the value changed), pick {value, option} (a person picked, the same value too), open, close.

##### `new Select(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `SelectOptions` |  |

##### `Select.open(at)`

Opens the list (on the picked option, or the first).

| Parameter | Type | Meaning |
|---|---|---|
| `[at]` | `number` | the option to make active (an index of the list drawn) |

Returns `void`.

##### `Select.close(refocus)`

Closes the list.

| Parameter | Type | Meaning |
|---|---|---|
| `[refocus]` | `boolean` | put the focus back on the control |

Returns `void`.

##### `Select.pick(it)`

Picks an option (a disabled one is refused).

| Parameter | Type | Meaning |
|---|---|---|
| `it` | `{value: *, label: string}` |  |

Returns `void`.

##### `Select.getValue()`

The value picked, or null.

Returns `*`.

##### `Select.getOption()`

The option picked ({value, label, detail, group, disabled}), or null (nothing picked, or a value no option has).

Returns `?Object`.

##### `Select.setValue(v, emit)`

Sets the value: an option's value (the option's own value is kept: "0.99" picks the option 0.99), or one no option has (shown as it is).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `[emit]` | `boolean` | emit change when it changed |

Returns `void`.

##### `Select.setOptions(list, value)`

Replaces the options; the value is kept when an option still has it, else value (when given), else the first enabled option.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array` | as the options option |
| `[value]` | `*` |  |

Returns `void`.

##### `Select.setDisabled(off)`

Turns the select on or off.

| Parameter | Type | Meaning |
|---|---|---|
| `off` | `boolean` |  |

Returns `void`.

##### `Select.focus()`

Puts the keyboard focus on the control.

Returns `void`.

#### `selectElement(doc, options, attrs)`

A Select in its own &lt;drishti-select&gt; element, for a screen or a library that draws one in code: the element carries the attributes (an id, a hook, a class), its value and component are as on any page (el.value, el.component, el.disabled, el.focus()), and a pick fires input and change on it as a native select's did. options as the Select's; options.options may be values, [value, label] pairs or objects.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `options` | `SelectOptions` |  |
| `[attrs]` | `Object&lt;string, *&gt;` | attributes of the element (null, undefined and false are left out; true is the empty value) |

Returns `HTMLElement`: the &lt;drishti-select&gt;.

#### `selectProperties(box)`

Gives a &lt;drishti-select&gt; element the properties a native select had, read through its component: value, disabled and focus().

| Parameter | Type | Meaning |
|---|---|---|
| `box` | `HTMLElement` |  |

Returns `void`.

### drishti_split-pane.js

#### class `SplitPane`

A split pane. Events: resize {sizes: {id: share}, px: {id: px}} (on every move; a drag also emits resized {…} when it ends).

##### `new SplitPane(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `SplitPaneOptions` |  |

##### `SplitPane.getSizes()`

The panes' shares of the container, by id (they add up to one).

Returns `Object&lt;string, number&gt;`.

##### `SplitPane.sizesPx()`

The panes' sizes in px as drawn, by id.

Returns `Object&lt;string, number&gt;`.

##### `SplitPane.setSizes(sizes)`

Sets the shares by id (any numbers; they are scaled to add up to one); a pane left out keeps its share. No event.

| Parameter | Type | Meaning |
|---|---|---|
| `sizes` | `Object&lt;string, number&gt;` |  |

Returns `void`.

##### `SplitPane.pane(id)`

A pane's element, to fill or read.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `(HTMLElement\|null)`.

##### `SplitPane.getValue()`

The value is the shares by id.

Returns `Object&lt;string, number&gt;`.

##### `SplitPane.setValue(v)`

Sets the shares (as setSizes).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object&lt;string, number&gt;` |  |

Returns `void`.

##### `SplitPane.destroy()`

Takes the split out of its element (the panes' content stays in the page's hands: it is removed with the element).

Returns `void`.

### drishti_tabs.js

#### class `Tabs`

Tabs. Events: change {value, previous}, close {value} (the tab is removed unless the listener's page keeps it by calling addTab again).

##### `new Tabs(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `TabsOptions` |  |

##### `Tabs.getValue()`

The open tab's id.

Returns `(string\|null)`.

##### `Tabs.setValue(id, tell)`

Opens a tab by id (a disabled or unknown id is ignored).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[tell=false]` | `boolean` | emit change |

Returns `void`.

##### `Tabs.panel(id)`

A tab's panel element.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `(HTMLElement\|null)`.

##### `Tabs.addTab(def, open)`

Adds a tab at the end (an existing id is replaced).

| Parameter | Type | Meaning |
|---|---|---|
| `def` | `TabDef` |  |
| `[open=false]` | `boolean` | open it |

Returns `void`.

##### `Tabs.removeTab(id, quiet)`

Removes a tab; when it was open the next enabled one (or the one before) opens.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[quiet=false]` | `boolean` | no change event for the tab that opens instead |

Returns `void`.

##### `Tabs.setBadge(id, badge)`

Changes a tab's badge (a count or word; empty removes it).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `badge` | `(string\|number)` |  |

Returns `void`.

### drishti_nav-list.js

#### class `NavList`

A navigator. Events: change {value, item}, expand {id, open}, search {query, count}.

##### `new NavList(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `NavListOptions` |  |

##### `NavList.toggle(id, open)`

Opens or closes a branch (no argument: turns it).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` |  |

Returns `void`.

##### `NavList.getValue()`

The picked item's id.

Returns `(string\|null)`.

##### `NavList.setValue(id)`

Picks an item by id, without an event (its parents open).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `(string\|null)` |  |

Returns `void`.

##### `NavList.setItems(items)`

Replaces the items.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `NavItem[]` |  |

Returns `void`.

##### `NavList.setQuery(q)`

Sets the search words (the list filters; same as typing).

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

##### `NavList.focus()`

Moves the focus to the search field (or the list when there is none).

Returns `void`.

### drishti_column-map.js

#### class `ColumnMap`

A column mapping. Events: change {value, problems}.

##### `new ColumnMap(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `ColumnMapOptions` |  |

##### `ColumnMap.matchByName()`

Puts every local column on the caller's column of its name, leaving the rest as they are.

Returns `void`.

##### `ColumnMap.getValue()`

The mapping: {local column: caller's column}, without the unmapped.

Returns `Object&lt;string, string&gt;`.

##### `ColumnMap.setValue(v)`

Sets the mapping (no event).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object&lt;string, string&gt;` |  |

Returns `void`.

##### `ColumnMap.problems()`

The problems of the mapping now, in words.

Returns `Array&lt;{name: string, message: string}&gt;`.

##### `ColumnMap.setColumns(columns)`

Replaces the caller's columns (a mapped column that is gone stays in the mapping and is reported).

| Parameter | Type | Meaning |
|---|---|---|
| `columns` | `Array&lt;(string\|{name: string, type: string})&gt;` |  |

Returns `void`.

### drishti_column-map-rules.js

#### `identityMap(targets, columns)`

The starting mapping: each local column on the caller's column of the same name; failing that of the same name in any case or without spaces, underscores or hyphens (when exactly one column is such). Local columns with no match are left out.

| Parameter | Type | Meaning |
|---|---|---|
| `targets` | `LocalColumn[]` |  |
| `columns` | `Array&lt;(string\|{name: string, type: string})&gt;` |  |

Returns `Object&lt;string, string&gt;`.

#### `mapProblems(spec, value)`

Every problem of a mapping, in words: a required local column not mapped, a column that is not the caller's, a type that does not fit and (with unique) a column used twice.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `{targets: LocalColumn[], columns: Array, unique: boolean}` |  |
| `value` | `Object&lt;string, string&gt;` | local name to the caller's column |

Returns `Array&lt;{name: string, message: string}&gt;`.

#### `typesFit(want, have)`

Whether the type of a caller's column fits what a local column expects. Unknown on either side fits; a string accepts anything; a number accepts an integer; a date-time accepts a date; nothing else crosses.

| Parameter | Type | Meaning |
|---|---|---|
| `want` | `string` | the local column's type |
| `have` | `string` | the caller's column's type |

Returns `boolean`.

### drishti_schema.js

#### `words(key)`

A key in words: tradeDate and TRADE_DATE read "Trade date".

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |

Returns `string`.

#### `pathParts(path)`

A path's parts: "legs[1].notional" is ['legs', 1, 'notional'].

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |

Returns `Array&lt;(string\|number)&gt;`.

#### `getPath(obj, path)`

The value at a path.

| Parameter | Type | Meaning |
|---|---|---|
| `obj` | `Object` |  |
| `path` | `string` |  |

Returns `*`.

#### `setPath(obj, path, value)`

A copy of obj with the value at a path set (objects and arrays on the way are copied, never changed).

| Parameter | Type | Meaning |
|---|---|---|
| `obj` | `Object` |  |
| `path` | `string` |  |
| `value` | `*` |  |

Returns `Object`.

#### `conditionHolds(cond, values, path)`

Whether a condition holds for a field at a path: {field, equals \| notEquals \| in \| notIn \| gt \| gte \| lt \| lte \| truthy \| falsy \| empty}, {all: [...]}, {any: [...]}, {not: {...}}. field is a sibling's key, or "/path" from the root.

| Parameter | Type | Meaning |
|---|---|---|
| `cond` | `Object` |  |
| `values` | `Object` | the whole form's value |
| `path` | `string` | the field the condition belongs to |

Returns `boolean`.

#### `conditionProblems(schema)`

What is wrong with the `when` conditions of a schema, read once with the schema: a condition that is not an object, a test that is none of equals, notEquals, in, notIn, gt, gte, lt, lte, truthy, falsy or empty (or all, any, not around others), a missing or non-text `field`, a `field` that is not a field of the form (a name is a sibling of the field; "/a.b" is from the root), `all` and `any` that are not lists. Each problem names the field and says why: a field with such a condition is shown (never silently hidden) and the form lists it.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `FieldSchema` | an object schema |

Returns `Array&lt;{path: string, field: string, message: string}&gt;`.

#### `fieldsOf(schema, base)`

The fields of an object schema in order, each with its key, path, label and whether it is required.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `FieldSchema` | an object schema |
| `[base]` | `string` | the object's path |

Returns `Array&lt;{key: string, path: string, field: FieldSchema, label: string, required: boolean}&gt;`.

#### `defaults(schema)`

A schema's starting value: every default, objects filled in, arrays at their minItems.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `FieldSchema` |  |

Returns `*`.

#### `fieldProblem(field, v, c)`

One field's problem in words, or null (its own rules; not the fields inside it).

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `FieldSchema` |  |
| `v` | `*` |  |
| `c` | `{label: string, required: boolean, values: Object, path: string, labelOf: function(string): string}` |  |

Returns `?string`.

#### `validate(schema, values)`

Validates a value against a schema: every shown field's problem, by path.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `FieldSchema` | the form's object schema |
| `values` | `Object` |  |

Returns `{ok: boolean, errors: Object&lt;string, string&gt;}`.

#### `visibleValue(schema, values)`

The value without the fields that are hidden (what a form submits).

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `FieldSchema` |  |
| `values` | `Object` |  |

Returns `Object`.

#### `changes(before, after, base)`

What changed between two values, leaf by leaf (a four-eyes proposal's diff); a restricted value on either side is left out.

| Parameter | Type | Meaning |
|---|---|---|
| `before` | `*` |  |
| `after` | `*` |  |
| `[base]` | `string` |  |

Returns `Array&lt;{path: string, old: *, value: *}&gt;`.

#### `parseField(field, text, label)`

Reads typed text as a field's value: numbers with grouping, a true minus, k, m and bn, percentages; integers; booleans; dates (ISO). Returns {value} or {error} in words.

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `FieldSchema` |  |
| `text` | `string` |  |
| `[label]` | `string` |  |

Returns `{value: *, error: ?string}`.

#### `currencyOf(field, values, path)`

A money field's currency: its fixed code, or what the field it names holds.

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `FieldSchema` |  |
| `values` | `Object` | the whole form's value |
| `path` | `string` | the money field's path |

Returns `string`.

#### `offeredValues(field, values, path)`

The values an enum list offers now: those whose parents include a value chosen in the field it depends on (all when none is chosen).

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `FieldSchema` |  |
| `values` | `Object` |  |
| `path` | `string` |  |

Returns `Array`.

### drishti_file-drop.js

#### class `FileDrop`

A file drop zone. Events: pick {file}, refused {name, reason}, progress {loaded, total, percent}, done {status, body}, cancel.

##### `new FileDrop(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `FileDropOptions` |  |

##### `FileDrop.take(file)`

Takes a file, as a drop does (a page that was handed one).

| Parameter | Type | Meaning |
|---|---|---|
| `file` | `File` |  |

Returns `boolean`: false when its type is not accepted.

##### `FileDrop.takeMany(items)`

Takes many files, as a drop or a folder choice does (multiple: true): the accepted ones are kept, the others refused one by one.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Array&lt;{file: File, path: string}&gt;` | the files with their paths below the dropped folder |

Returns `number`: how many were accepted.

##### `FileDrop.sendMany(urlOf, headers)`

Sends the picked files one after another, each as the body of a POST to urlOf(item), the bar following the bytes of all of them. Resolves with each answer [{path, status, body}]; stops at the first failure.

| Parameter | Type | Meaning |
|---|---|---|
| `urlOf` | `function({file: File, path: string}): string` |  |
| `[headers]` | `Object&lt;string, string&gt;` |  |

Returns `Promise&lt;Array&lt;{path: string, status: number, body: *}&gt;&gt;`.

##### `FileDrop.send(url, headers)`

Sends the file as the body of a POST, streamed by the browser, the bar following.

| Parameter | Type | Meaning |
|---|---|---|
| `url` | `string` |  |
| `[headers]` | `Object&lt;string, string&gt;` |  |

Returns `Promise&lt;{status: number, body: *}&gt;`.

##### `FileDrop.showing(name, text)`

The file's line shown in place of the zone.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[text]` | `string` |  |

Returns `void`.

##### `FileDrop.setProgress(loaded, total)`

Moves the bar.

| Parameter | Type | Meaning |
|---|---|---|
| `loaded` | `number` |  |
| `total` | `number` |  |

Returns `void`.

##### `FileDrop.cancel()`

Stops a send under way and shows the zone again.

Returns `void`.

##### `FileDrop.clear()`

Back to the empty zone.

Returns `void`.

##### `FileDrop.setDisabled(on)`

Turns the zone off or on.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

##### `FileDrop.destroy()`

Empties the host, stopping a send under way.

Returns `void`.

#### `acceptedName(name, accept)`

True when a name ends with one of the endings (any case; no endings: every name).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[accept]` | `string[]` |  |

Returns `boolean`.

### drishti_switch.js

#### class `Switch`

A switch. Events: change {value}.

##### `new Switch(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `SwitchOptions` |  |

##### `Switch.getValue()`

The value: on or off.

Returns `boolean`.

##### `Switch.setValue(v)`

Turns it on or off, without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `boolean` | on |

Returns `void`.

##### `Switch.setLabel(text)`

Changes the words beside the track.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | the words |

Returns `void`.

##### `Switch.setDisabled(off)`

Turns the switch off for use, or back on.

| Parameter | Type | Meaning |
|---|---|---|
| `off` | `boolean` | disabled |

Returns `void`.

##### `Switch.focus()`

Moves the focus to the switch.

Returns `void`.

### drishti_button.js

#### class `Button`

A button. Events: click {event}, change {pressed} (a toggle flipped by a click).

##### `new Button(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | a &lt;button&gt; to draw on, or any element to hold a new one |
| `options` | `ButtonOptions` |  |

##### `Button.setLabel(text)`

The words on the button.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

##### `Button.getValue()`

The pressed state of a toggle (false for a button that is not one).

Returns `boolean`.

##### `Button.setValue(on)`

Sets the pressed state, without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

##### `Button.setPressed(on)`

Sets the pressed state (aria-pressed), without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

##### `Button.setSelected(on)`

Sets the selected state of a tab (aria-selected), without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

##### `Button.setDisabled(off)`

Turns the button off for use, or back on.

| Parameter | Type | Meaning |
|---|---|---|
| `off` | `boolean` |  |

Returns `void`.

##### `Button.focus()`

Moves the focus to the button.

Returns `void`.

##### `Button.destroy()`

Takes the component off its element: the listeners stay on a &lt;button&gt; it drew on, so the button is left as it is.

Returns `void`.

#### class `ButtonGroup`

A labelled row of buttons. Events: change {value} (mode single).

##### `new ButtonGroup(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `ButtonGroupOptions` |  |

##### `ButtonGroup.getValue()`

The pressed button's value (mode single).

Returns `string\|null`.

##### `ButtonGroup.setValue(v)`

Presses the button of a value, without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `string` |  |

Returns `void`.

#### `button(doc, options)`

Makes a button element in one call.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `options` | `ButtonOptions` |  |

Returns `HTMLButtonElement`: the button; its Button is on .component.

### drishti_form.js

#### class `Form`

A form from a schema. Events: change {path, value, values}, invalid {errors}, submitted {values, result, action}, proposed {proposal, result}, reset, cancel {values}, step {index, id}.

##### `new Form(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `FormOptions` |  |

##### `Form.render()`

Draws the form again (after an array changed shape); the focus goes back to the field that had it.

Returns `void`.

##### `Form.step()`

The current step (its index), or 0.

Returns `number`.

##### `Form.goTo(i)`

Goes to a step (Back always; forward only through Next, which checks the step's fields).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `void`.

##### `Form.next()`

Checks the current step's fields and, when they hold, goes on.

Returns `boolean`: whether it went on.

##### `Form.refresh()`

Shows and hides fields by their conditions, and shows each touched field's problem.

Returns `void`.

##### `Form.focusField(path)`

Puts the focus on a field.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |

Returns `void`.

##### `Form.validate()`

Validates every shown field (and shows every problem).

Returns `{ok: boolean, errors: Object&lt;string, string&gt;}`.

##### `Form.submit(action)`

Submits: validates, asks the server's checks, then hands the value to onSubmit, or files a proposal when the form has four eyes.

| Parameter | Type | Meaning |
|---|---|---|
| `[action]` | `string` | the named submit action (see the submits option); onSubmit and the events carry it |

Returns `Promise&lt;boolean&gt;`: whether it was submitted (or proposed).

##### `Form.resolveProposal(decision, note)`

The proposal's decision came back: approved keeps the value as the new start; rejected puts the start back. Either way the form is editable again.

| Parameter | Type | Meaning |
|---|---|---|
| `decision` | `('approved'\|'rejected')` |  |
| `[note]` | `string` |  |

Returns `void`.

##### `Form.setField(path, value)`

One field's value set from outside (a page's own control, a server's answer); the field is drawn again.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |
| `value` | `*` |  |

Returns `void`.

##### `Form.setOptions(path, list, labels)`

A list field's values replaced (a server's answer that arrives later: the measures of the model just chosen); the form drawn again, the focus kept. A value no longer offered stays until a person changes it (its check says so).

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` | the field in the schema, an array's item fields by name (filters.field) |
| `list` | `Array` | the values offered |
| `[labels]` | `string[]` | their words |

Returns `void`.

##### `Form.getField(path)`

A field's value.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` |  |

Returns `*`.

##### `Form.getValue()`

The value: the shown fields only.

Returns `Object`.

##### `Form.setValue(v)`

Replaces the value (and the start Reset goes back to).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` |  |

Returns `void`.

##### `Form.reset()`

Puts the start value back.

Returns `void`.

##### `Form.setErrors(errors)`

Problems from elsewhere (a server's answer), by path.

| Parameter | Type | Meaning |
|---|---|---|
| `errors` | `Object&lt;string, string&gt;` |  |

Returns `void`.

##### `Form.setNotes(notes)`

Notes by path that do not stop a submit (a warning: "above the desk limit"), shown where a problem would be when there is none.

| Parameter | Type | Meaning |
|---|---|---|
| `notes` | `Object&lt;string, string&gt;` |  |

Returns `void`.

##### `Form.showErrors(errors)`

Problems from elsewhere shown at once, without marking every field tried (a live check as people type).

| Parameter | Type | Meaning |
|---|---|---|
| `errors` | `Object&lt;string, string&gt;` |  |

Returns `void`.

### drishti_guarded-action.js

#### class `GuardedAction`

A guarded action's dialog. Events (host element, drishti:&lt;kebab&gt;): expired {hash}, answered {answer}, cancelled {}.

##### `new GuardedAction(options)`

| Parameter | Type | Meaning |
|---|---|---|
| `options` | `GuardedActionOptions` |  |

##### `GuardedAction.choose(a, main)`

Chooses an action as the person would: checks the fields, the reason and the typed word, then asks the host's hook.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `{id: string, needsReason?: boolean}` |  |
| `[main]` | `boolean` | the main action (the typed word is asked) |

Returns `Promise&lt;GuardedAnswer&gt;`.

##### `GuardedAction.cancel()`

The person walks away.

Returns `Promise&lt;GuardedAnswer&gt;`.

##### `GuardedAction.destroy()`

Takes the dialog away without an answer.

Returns `void`.

##### `GuardedAction.answer()`

The dialog's answer, once.

Returns `Promise&lt;GuardedAnswer&gt;`.

#### `guardedAction(options)`

Opens a guarded action and answers when the person has chosen or walked away.

| Parameter | Type | Meaning |
|---|---|---|
| `options` | `GuardedActionOptions` |  |

Returns `Promise&lt;GuardedAnswer&gt;`.

### drishti_what-if.js

#### class `WhatIf`

A slider, stepper or range whose value is asked of the server once it rests. Events: input {value}, change {value}, result {value, result}, error {error}.

##### `new WhatIf(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `WhatIfOptions` |  |

##### `WhatIf.set(v, ask)`

Sets the value (kept within min and max, to a step); with ask, the server is asked once it rests.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `(number\|number[])` |  |
| `[ask=false]` | `boolean` | a person's change: the debounced call and the events |

Returns `void`.

##### `WhatIf.ask()`

Asks the server about the value now (an answer to an older value that arrives later is dropped).

Returns `Promise&lt;void&gt;`.

##### `WhatIf.getValue()`

The value (a number, or [low, high] for a range).

Returns `(number\|number[])`.

##### `WhatIf.setValue(v)`

Sets the value without asking the server or an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `(number\|number[])` |  |

Returns `void`.

##### `WhatIf.destroy()`

Stops a pending call and takes the control out.

Returns `void`.

### drishti_query-builder.js

#### `QUERY_OPS`

The operators by field type, with their words.

#### `queryText(conds)`

A query as text ("desk = Rates AND var &gt; 100"; a value with a space is quoted; in takes a list: desk in (Rates, FX)).

| Parameter | Type | Meaning |
|---|---|---|
| `conds` | `QueryCondition[]` |  |

Returns `string`.

#### `parseQuery(text, fields)`

The conditions of a query text; throws in words at the first thing it cannot read.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[fields]` | `QueryField[]` | when given, a field must be one of them and a number must be a number |

Returns `QueryCondition[]`.

#### class `QueryBuilder`

The chips and the add row. Events: change {value, text}.

##### `new QueryBuilder(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `QueryBuilderOptions` |  |

##### `QueryBuilder.remove(i)`

Takes condition i out.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `void`.

##### `QueryBuilder.getValue()`

The conditions.

Returns `QueryCondition[]`.

##### `QueryBuilder.getText()`

The query as text.

Returns `string`.

##### `QueryBuilder.setValue(v)`

Sets the conditions (a list, or a query text), without an event.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `(QueryCondition[]\|string)` |  |

Returns `void`.

### drishti_form-host.js

#### `FORM_HOST_SELECTOR`

The attribute that marks a form host.

#### `formOf(host, extra)`

The Form of a host the server drew (made at the first call; later calls answer the same Form).

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | an element with data-schema: {schema, value, options} |
| `[extra]` | `Object` | options added by the page's script: onSubmit and check join a Form already drawn (they are read when it is submitted); widgets too (the fields are drawn again with them, the values kept); other drawing options count only at the first call |

Returns `Form\|null`.

#### `upgradeForms(root)`

Every form host under a root made a Form (drishti_app.js does it for each page, with upgradeFields).

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `(Document\|HTMLElement)` |  |

Returns `Form[]`.

### drishti_form-fields.js

#### `defineWidget(name, factory)`

Defines a widget every form may name in a field's widget (a form's own widgets option wins over it).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `factory` | `WidgetFactory` |  |

Returns `void`.

#### `defaultWidget(fs)`

A field's widget when the schema names none.

| Parameter | Type | Meaning |
|---|---|---|
| `fs` | `Object` |  |

Returns `string`.

#### `applyHook(el, hook)`

Puts a field's hook on its control: a name gives data-&lt;name&gt;, an object its attributes.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `Element` |  |
| `hook` | `(string\|Object&lt;string, string&gt;)` |  |

Returns `void`.

### drishti_filter-bar.js

#### class `FilterModelBar`

The filter bar's model: fields, the filter model, the chips' words and every edit.

##### `new FilterModelBar(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{fields: FilterField[], model: Object, quickFilter: string}` |  |

##### `FilterModelBar.field(id)`

A field by id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?FilterField`.

##### `FilterModelBar.chips()`

The chips: each filtered field and its words.

Returns `Array&lt;{id: string, label: string, text: string}&gt;`.

##### `FilterModelBar.set(id, filter)`

Sets one field's filter (null takes it away).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `filter` | `?Object` | a ColumnFilter |

Returns `void`.

##### `FilterModelBar.setMembers(id, values)`

Keeps a set's members (none: the filter goes).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `values` | `Array` |  |

Returns `void`.

##### `FilterModelBar.setCondition(id, op, text, textTo)`

A number or text condition; a value that does not read takes nothing and says why.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `op` | `string` |  |
| `text` | `string` |  |
| `[textTo]` | `string` | between's upper end |

Returns `?string`: the problem in words, or null.

##### `FilterModelBar.setDates(id, r)`

A date range: a preset (it moves with the business date) or two ends as typed.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `r` | `{preset: string, from: string, to: string, asOf: string, calendar: string}` |  |

Returns `?string`: the problem in words, or null.

##### `FilterModelBar.clear()`

Takes every filter away (and the quick filter).

Returns `void`.

##### `FilterModelBar.payload()`

What the bar emits: the model (a copy), the quick filter.

Returns `{model: Object, quickFilter: string}`.

#### class `FilterBar`

The filter bar. Events: change {model, quickFilter}; the same payload on the bus under the channel.

##### `new FilterBar(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `FilterBarOptions` |  |

##### `FilterBar.render()`

Draws the chips.

Returns `void`.

##### `FilterBar.edit(id, anchor)`

Opens a field's editor under an anchor.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[anchor]` | `Element` |  |

Returns `Promise&lt;void&gt;`.

##### `FilterBar.getValue()`

The filter model and the quick filter.

Returns `{model: Object, quickFilter: string}`.

##### `FilterBar.setValue(v)`

Sets the filters (and tells the bus).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `{model: Object, quickFilter: string}` |  |

Returns `void`.

### drishti_native.js

#### `upgradeDateInput(input, options)`

Upgrades an `&lt;input type="date"&gt;` to the business-date picker in place (once; a second call answers the same picker). The input becomes a hidden input with its name, id and value; the picker is drawn just after it.

| Parameter | Type | Meaning |
|---|---|---|
| `input` | `HTMLInputElement` |  |
| `[options]` | `UpgradeDateOptions` |  |

Returns `?DatePicker`.

#### `upgradeTimeInput(input, options)`

Upgrades an `&lt;input type="time"&gt;` to the time picker in place ("HH:MM"), as upgradeDateInput does a date.

| Parameter | Type | Meaning |
|---|---|---|
| `input` | `HTMLInputElement` |  |
| `[options]` | `{label: string, stepMinutes: number}` | stepMinutes: default the field's step (seconds) in minutes, else 15 |

Returns `?TimePicker`.

#### `upgradeDateTimeInput(input, options)`

Upgrades an `&lt;input type="datetime-local"&gt;` to the date-and-time picker in place ("YYYY-MM-DDTHH:MM"; data-time-zone names the zone).

| Parameter | Type | Meaning |
|---|---|---|
| `input` | `HTMLInputElement` |  |
| `[options]` | `{label: string, timeZone: string}` |  |

Returns `?DateTimePicker`.

#### `upgradeCheckboxes(group, options)`

Upgrades a group of checkbox labels to the multi-select in place (once). The group stays in the page, hidden, with its checkboxes: the form submits them as before. Each option is a checkbox: its value, and as its label the checkbox's data-text or its label's text.

| Parameter | Type | Meaning |
|---|---|---|
| `group` | `HTMLElement` |  |
| `[options]` | `UpgradeChecksOptions` |  |

Returns `?{picker: MultiSelect, host: HTMLElement, sync: function(): void}`.

#### `upgradeFields(root, options)`

Upgrades every `&lt;input type="date"&gt;`, `"time"` and `"datetime-local"` under a root (not those marked data-native) and every group marked `[data-multiselect]` with more than `small` checkboxes (fewer stay a compact row of checkboxes).

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `(Document\|Element)` |  |
| `[options]` | `{small: number, offClass: string, dates: UpgradeDateOptions}` |  |

Returns `{dates: DatePicker[], checks: Array&lt;Object&gt;, forms: Array&lt;Object&gt;}`: (forms: the server's form hosts made Forms, drishti_form-host.js).

### drishti_code-modes.js

#### `rachanaMode()`

The Rachana expression mode.

Returns `{startState: function(): Object, token: function(Object, Object): ?string, lineComment: string}`.

#### `yamlMode()`

The Rachana YAML mode: comments, keys, quoted strings, numbers, booleans, the Rachana-EL markers ($, @, #index), F1 to F12.

Returns `{startState: function(): Object, token: function(Object, Object): ?string, lineComment: string}`.

#### `MODES`

The built-in languages by name: the CodeMirror mode each is, and whether it is ours (defined here) or vendored (loaded). Frozen: a host's own languages are added by registerMode and read with modes().

#### `registerMode(name, def)`

A language of the host's, added beside the built-in ones: a name, the CodeMirror mode name it is (`cm`), and either `ours` (a function that makes a CodeMirror 5 mode object: startState and token over a StringStream, so tokens() and the diff view highlight it too) or `vendor` (a path under vendor/ of a mode file the host serves). The library knows no language but its own built-ins: a host's language (a policy language, a query language) is registered here, never built in. A built-in name cannot be taken.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | lower-case letters, digits and dashes, starting with a letter |
| `def` | `{cm: string, ours: (function(): Object), vendor: string, label: string}` |  |

Returns `function(): void`: takes the language away again.

```js
// A small policy language of the host's: keywords permit, forbid, when and unless. registerMode('policy', { cm: 'host-policy', label: 'Policy', ours: () => ({ startState: () => ({}), token: (stream) => { if (stream.eatSpace()) { return null; } if (stream.match(/^(permit|forbid|when|unless)\b/)) { return 'keyword'; } if (stream.match('//')) { stream.skipToEnd(); return 'comment'; } stream.next(); return null; } }) }); new CodeEditor(host, { mode: 'policy', value: 'permit (principal, action, resource);' });
```

#### `modes()`

Every language now: the built-in ones and the host's registered ones (a fresh object each time).

Returns `Object&lt;string, {cm: ?string, ours: (function(): Object\|undefined), vendor: (string\|undefined), label: (string\|undefined)}&gt;`.

#### `defineModes(CM)`

Defines our modes on a CodeMirror (once each), the host's registered ones too.

| Parameter | Type | Meaning |
|---|---|---|
| `CM` | `Object` | the CodeMirror global |

Returns `void`.

#### class `MiniStream`

A stream over one line with CodeMirror's StringStream methods (what a mode's token reads).

##### `new MiniStream(line)`

| Parameter | Type | Meaning |
|---|---|---|
| `line` | `string` |  |

##### `MiniStream.sol()`

At the line's start.

Returns `boolean`.

##### `MiniStream.eol()`

At the line's end.

Returns `boolean`.

##### `MiniStream.peek()`

The next character, not taken.

Returns `?string`.

##### `MiniStream.next()`

Takes the next character.

Returns `?string`.

##### `MiniStream.eatSpace()`

Takes white space.

Returns `boolean`: whether any was taken.

##### `MiniStream.skipToEnd()`

Takes the rest of the line.

Returns `void`.

##### `MiniStream.match(pattern, consume)`

Takes text that matches (a string or a regular expression anchored with ^), unless consume is false.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `(string\|RegExp)` |  |
| `[consume=true]` | `boolean` |  |

Returns `*`: the match, or false/null.

##### `MiniStream.current()`

The text taken since the token started.

Returns `string`.

#### `tokens(lang, text)`

Text as tokens by one of our modes, line by line: [{text, style}] per line (style null for plain text).

| Parameter | Type | Meaning |
|---|---|---|
| `lang` | `string` | a built-in or registered language with a mode of ours (python and text come back plain) |
| `text` | `string` |  |

Returns `Array&lt;Array&lt;{text: string, style: ?string}&gt;&gt;`.

### drishti_code-json.js

#### `jsonMode()`

The JSON mode: a CodeMirror 5 mode object (startState and token over a StringStream).

Returns `{startState: function(): Object, token: function(Object, Object): ?string}`.

#### `jsonContext(text, offset)`

Where a cursor is in JSON text: the path to the container it is in, whether a key or a value is expected, the word typed so far and whether that is inside a string. Tolerant: it reads unfinished text.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `offset` | `number` |  |

Returns `{path: Array&lt;(string\|number)&gt;, expect: ('key'\|'value'), key: ?string, seen: string[], word: string, from: number, inString: boolean, closed: boolean}`.

#### `jsonComplete(schema, text, offset)`

Completion at an offset of JSON text, by a schema: the property names valid there (not those already present), or the enum values of the property the cursor is the value of. Entries are CatalogueEntry-shaped ({name, kind, description, insert}) with `from` and `to` (columns of the cursor's line) saying what they replace.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `Object` | a JSON Schema (the words read are listed in this file's header) |
| `text` | `string` |  |
| `offset` | `number` | the cursor's offset in text |

Returns `Array&lt;{name: string, kind: string, description: string, insert: string, from: number, to: number}&gt;`.

#### `jsonLint(schema, text)`

The problems of JSON text: a parse error (with its line), then, when a schema is given, type, required, enum and additionalProperties: false, each with its line. Blank text has none. Shaped as the editor's LintProblem.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `?Object` | a JSON Schema, or none (a parse check only) |
| `text` | `string` |  |

Returns `Array&lt;{line: number, from: number, to: number, severity: string, message: string}&gt;`.

### drishti_code-text.js

#### `wordAt(line, ch)`

The word at a cursor: letters, digits, _, . and a leading $ or @ (a Rachana path); from and to are its columns.

| Parameter | Type | Meaning |
|---|---|---|
| `line` | `string` |  |
| `ch` | `number` | the cursor's column |

Returns `{word: string, from: number, to: number}`.

#### `completions(catalogue, word, limit)`

What completes a word, best first (at most limit): the name starting with it, then a dotted or camel-case part starting with it, then the name containing it; ties by name. The word is matched without case.

| Parameter | Type | Meaning |
|---|---|---|
| `catalogue` | `CatalogueEntry[]` |  |
| `word` | `string` |  |
| `[limit=50]` | `number` |  |

Returns `CatalogueEntry[]`.

#### `insertText(e)`

The text an entry puts in: its insert, or its name with "()" for a function (the cursor goes between them: caret is its place).

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `CatalogueEntry` |  |

Returns `{text: string, caret: number}`.

#### `lineDiff(a, b)`

The lines that changed from a to b (Myers): equal, delete (a line of a only) and insert (a line of b only), in order.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `string` | the original text |
| `b` | `string` | the new text |

Returns `Array&lt;{op: ('equal'\|'delete'\|'insert'), a: ?number, b: ?number, text: string}&gt;`: a and b are 1-based line numbers.

#### `sideBySide(ops)`

A diff as side-by-side rows: equal lines on both sides, a run of deletions paired with the insertions after it (a changed line), the rest alone. Each side {n, text, kind} or null.

| Parameter | Type | Meaning |
|---|---|---|
| `ops` | `Array&lt;{op: string, a: ?number, b: ?number, text: string}&gt;` | lineDiff's answer |

Returns `Array&lt;{left: ?{n: number, text: string, kind: string}, right: ?{n: number, text: string, kind: string}}&gt;`.

#### `diffStats(ops)`

How many lines a diff adds, removes and keeps.

| Parameter | Type | Meaning |
|---|---|---|
| `ops` | `Array&lt;{op: string}&gt;` |  |

Returns `{added: number, removed: number, same: number}`.

### drishti_code-editor.js

#### `ensureCodeMirror(given)`

CodeMirror on the page: the one given, the page's, or the vendored one loaded now (with its style sheet).

| Parameter | Type | Meaning |
|---|---|---|
| `[given]` | `Object` | a CodeMirror to use |

Returns `Promise&lt;Object&gt;`.

#### `yamlIndentAfter(before)`

The indentation of a new YAML line after the text before the cursor: the line's own, a list item's content column, two more after a key that opens a block ("key:", "key: \|").

| Parameter | Type | Meaning |
|---|---|---|
| `before` | `string` |  |

Returns `number`.

#### class `CodeEditor`

The code editor. Events: change {value, origin} (origin 'setValue' when the page set the text), ready, lint {problems}, completed {entry}, cursor {line, ch} (0-based, as the cursor moves).

##### `new CodeEditor(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `CodeEditorOptions` |  |

##### `CodeEditor.refresh()`

Lays the editor out again (after it was hidden: a drawer or a tab opened).

Returns `void`.

##### `CodeEditor.complete(forced)`

Opens the completions at the cursor (forced: even for an empty word).

| Parameter | Type | Meaning |
|---|---|---|
| `[forced]` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

##### `CodeEditor.accept(entry)`

Puts a completion in place of the word at the cursor.

| Parameter | Type | Meaning |
|---|---|---|
| `entry` | `import('./drishti_code-text.js').CatalogueEntry` |  |

Returns `void`.

##### `CodeEditor.runLint()`

Asks the lint hook now and draws its problems.

Returns `Promise&lt;LintProblem[]&gt;`.

##### `CodeEditor.setProblems(problems)`

Draws problems: marks under the text, signs in the gutter, the list under the editor.

| Parameter | Type | Meaning |
|---|---|---|
| `problems` | `LintProblem[]` |  |

Returns `void`.

##### `CodeEditor.goTo(line, ch)`

Puts the cursor at a line (1-based) and column.

| Parameter | Type | Meaning |
|---|---|---|
| `line` | `number` |  |
| `[ch]` | `number` |  |

Returns `void`.

##### `CodeEditor.getValue()`

The text.

Returns `string`.

##### `CodeEditor.setValue(text)`

Replaces the text.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

##### `CodeEditor.updateValue(text)`

Replaces the text where it differs, keeping the cursor, the selection and the scroll (the document changed elsewhere: an undo, the visual side). Answers whether anything changed.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `boolean`.

##### `CodeEditor.highlight(from, to, o)`

Marks lines (0-based, inclusive) as the selected item's, and brings them into view; null clears the mark.

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `?number` |  |
| `[to]` | `number` |  |
| `[o]` | `{scroll: boolean}` | scroll: bring the lines into view (default true) |

Returns `void`.

##### `CodeEditor.cursor()`

The cursor (0-based line and column).

Returns `{line: number, ch: number}`.

##### `CodeEditor.insert(text)`

Puts text in place of the selection (at the cursor), as if typed: a key of the page's own (Shift+Enter: a new line).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

##### `CodeEditor.setInvalid(on)`

Marks the text as not valid (aria-invalid on the input, the editor drawn as an error) or valid again: a host's own check (a formula the server could not read).

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

##### `CodeEditor.setReadOnly(on)`

Makes it read-only, or editable.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

##### `CodeEditor.focus()`

Puts the keyboard focus in the editor.

Returns `void`.

##### `CodeEditor.destroy()`

Takes the editor out.

Returns `void`.

#### class `CodeDiff`

A diff of two texts, side by side or unified, highlighted by the language; no CodeMirror needed. Events: none (read-only).

##### `new CodeDiff(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `{original: string, value: string, mode: string, layout: ('side'\|'unified'), labels: string[]}` | labels: the two sides' names (default Before, After) |

##### `CodeDiff.render()`

Draws the diff again (after setTexts or a layout change).

Returns `void`.

##### `CodeDiff.setTexts(original, value)`

Shows two other texts.

| Parameter | Type | Meaning |
|---|---|---|
| `original` | `string` |  |
| `value` | `string` |  |

Returns `void`.

##### `CodeDiff.stats()`

How many lines were added, removed and kept.

Returns `{added: number, removed: number, same: number}`.

### drishti_code-upgrade.js

#### `upgradeCodeArea(ta, o)`

Makes one text area (or one-line input) a code editor (once); answers the editor.

| Parameter | Type | Meaning |
|---|---|---|
| `ta` | `(HTMLTextAreaElement\|HTMLInputElement)` |  |
| `[o]` | `{mode: string, height: number, complete: Function, completeAfter: Function, lint: Function, keys: Object}` | beside the element's own attributes and drishtiCodeOptions |

Returns `CodeEditor`.

#### `upgradeCodeAreas(root)`

Upgrades every &lt;textarea data-di-code&gt; and &lt;input data-di-code&gt; inside a root (a page, a dialog drawn later).

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `ParentNode` |  |

Returns `CodeEditor[]`.

#### `CODE_AREA_SELECTOR`

The elements upgradeCodeAreas makes code editors (install's observer looks for them).

### drishti_inputs-element.js

#### `INPUT_ELEMENTS`

Every element of drishti-inputs and the class it draws.

#### `defineInputElements(registry, win)`

Defines the elements (once each) on a registry.

| Parameter | Type | Meaning |
|---|---|---|
| `registry` | `CustomElementRegistry` |  |
| `win` | `Window` |  |

Returns `void`.

### drishti_index.js

#### `install(root)`

Starts drishti-inputs in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements and makes the page's code areas (&lt;textarea data-di-code&gt;) code editors.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

### drishti_approval-model.js

#### `APPROVAL_STATES`

The states an earlier approval may be in.

#### `riskyFields(payload, paths)`

Each risky path with its value, or "not in the request" when the payload has nothing there.

| Parameter | Type | Meaning |
|---|---|---|
| `payload` | `*` |  |
| `paths` | `string[]` |  |

Returns `Array&lt;{path: string, present: boolean, value: *}&gt;`.

#### `payloadRows(payload, risky)`

The payload as rows of a tree (every object and array a row with its children after it), each marked when its path is risky.

| Parameter | Type | Meaning |
|---|---|---|
| `payload` | `*` |  |
| `[risky]` | `string[]` |  |

Returns `Array&lt;{path: string, key: string, depth: number, value: *, branch: boolean, risky: boolean, size: number}&gt;`.

#### `approvalRows(list, amended)`

The approvals as the panel lists them: a void one says "void: &lt;reason&gt;", an amended request voids every earlier one on screen only.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `ApprovalEntry[]` |  |
| `[amended]` | `boolean` | the person edited the request here: every earlier approval is void: amended |

Returns `Array&lt;{who: string, at: *, state: string, text: string, void: boolean}&gt;`.

#### `actionKeys(actions, taken)`

The letter that triggers each action (the first letter of its label when unique among the actions and not one of the panel's own keys).

| Parameter | Type | Meaning |
|---|---|---|
| `actions` | `Array&lt;{id: string, label: string}&gt;` |  |
| `[taken]` | `string[]` | letters the panel uses (E, J, K) |

Returns `Object&lt;string, string&gt;`: action id to a lower-case letter.

#### `amendment(before, after)`

What an amendment changed: the leaf changes and the two JSON texts (for a diff).

| Parameter | Type | Meaning |
|---|---|---|
| `before` | `*` |  |
| `after` | `*` |  |

Returns `{rows: Array&lt;{path: string, old: *, value: *}&gt;, before: string, after: string}`.

#### `deadlineMs(v)`

A time as milliseconds, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `?number`.

### drishti_approval.js

#### `APPROVAL_PART`

The part's name.

### Types of drishti-inputs

#### `ApprovalEntry` : `Object`

One earlier decision on the request.

| Name | Type | Meaning |
|---|---|---|
| `who` | `string` |  |
| `[at]` | `(number\|string)` |  |
| `state` | `('approved'\|'void'\|'rejected')` |  |
| `[reason]` | `string` |  |

#### `ApprovalRequest` : `Object`

A request put to someone to decide.

| Name | Type | Meaning |
|---|---|---|
| `subject` | `string` | what is being decided, in words |
| `payload` | `*` | the whole proposal (JSON) |
| `[schema]` | `import('./drishti_schema.js').FieldSchema` | when given (and the panel has `check`), the person may edit the payload |
| `hash` | `string` | an opaque string given by the host (a digest of what is shown), sent back unchanged with the decision |
| `[risky]` | `string[]` | paths into the payload to check first ("legs[1].notional") |
| `[context]` | `Array&lt;{label: string, text: string, tone?: string}&gt;` | further cells |
| `[deadline]` | `(number\|string)` | ISO text or milliseconds since the epoch |
| `[approvals]` | `ApprovalEntry[]` |  |
| `[mayApproveOwnEdit]` | `boolean` | true: the person who edited may also take the main action (default false) |

#### `ApprovalOptions` : `Object`

The options of the approval panel.

| Name | Type | Meaning |
|---|---|---|
| `request` | `import('./drishti_approval-model.js').ApprovalRequest` |  |
| `decide` | `function({decision: string, hash: string, reason: string, amended: (Object\|undefined)}): (Promise&lt;*&gt;\|*)` | the host's hook; a rejection that is stale (see staleCode) makes the panel ask for a reload |
| `[check]` | `function(*): Promise&lt;{hash: string, problems: (Array&lt;{path: string, message: string}&gt;\|undefined)}&gt;` | the host re-hashes an amendment (Edit is offered only when this and request.schema are both given) |
| `[actions]` | `Array&lt;{id: string, label: string, tone: string, needsReason: boolean}&gt;` | the decisions, the first the main one (default Approve and Reject) |
| `[reason='optional']` | `('required'\|'optional'\|'none')` |  |
| `[keys=true]` | `(boolean\|{register: function(Object): function(): void})` | true: the panel's own key registry; a host's registry (its KeysSheet lists them); false: none |
| `[now]` | `function(): number` | the clock in ms (default Date.now), for a test |
| `[staleCode]` | `string` | the error code that means the request changed (default: any error with stale: true) |

#### `ButtonOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | the words |
| `[action]` | `string` | the action's name (data-action) |
| `[variant='plain']` | `string` | plain, primary, link or bare |
| `[pressed]` | `boolean` | a toggle's state (aria-pressed); absent: not a toggle |
| `[toggle=false]` | `boolean` | a click flips pressed (otherwise the caller sets it) |
| `[role]` | `string` | the button's role (tab, menuitem ...) |
| `[selected]` | `boolean` | aria-selected, for a tab |
| `[current]` | `boolean` | aria-current |
| `[title]` | `string` | the tooltip |
| `[disabled=false]` | `boolean` |  |
| `[cls]` | `string` | extra classes |
| `[data]` | `Object&lt;string,string&gt;` | data-* attributes (without the prefix) |
| `[attrs]` | `Object&lt;string,string&gt;` | other attributes (aria-controls, tabindex ...); null or undefined values are left out |
| `[onClick]` | `function(Event): void` | a click listener |

#### `ButtonGroupOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | the group's name (aria-label) |
| `buttons` | `ButtonOptions[]` | each with a value (data-value) in data or action |
| `[mode='none']` | `string` | single: exactly one button is pressed and a click moves it; none: the buttons are left alone |
| `[value]` | `string` | the pressed button's value in mode single (the value of a button is its data.value, else its action) |
| `[cls]` | `string` | extra classes on the group |

#### `HolidayRule` : `Object`

A holiday rule. One of: {fixed: 'MM-DD', roll}, {nth, weekday, month} (nth -1: the last), {before: 'MM-DD', weekday} (the weekday strictly before a day: Victoria Day), {easter: offset} (days from Easter Sunday: -2 Good Friday, 1 Easter Monday). roll for a fixed day on a weekend: 'nearest' (Saturday to Friday, Sunday to Monday), 'monday' (to the next Monday, or Tuesday when Monday is taken), 'none'. from and to bound the years the rule holds.

| Name | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[fixed]` | `string` |  |
| `[roll='none']` | `('nearest'\|'monday'\|'none')` |  |
| `[nth]` | `number` |  |
| `[weekday]` | `number` | 0 Sunday to 6 Saturday |
| `[month]` | `number` | 1 to 12 |
| `[before]` | `string` |  |
| `[easter]` | `number` |  |
| `[from]` | `number` | the first year |
| `[to]` | `number` | the last year |

#### `LintProblem` : `Object`

A lint problem.

| Name | Type | Meaning |
|---|---|---|
| `line` | `number` | 1-based |
| `[from]` | `number` | the first column (0-based; default the line's start) |
| `[to]` | `number` | after the last column (default the line's end) |
| `[severity='error']` | `('error'\|'warning'\|'info')` |  |
| `message` | `string` | in words |

#### `CodeEditorOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[value]` | `string` |  |
| `[mode='rachana']` | `('rachana'\|'yaml'\|'json'\|'python'\|'javascript'\|'html'\|'text')` | a built-in language, or the name of one the host added with registerMode |
| `[readOnly=false]` | `boolean` |  |
| `[lineNumbers=true]` | `boolean` |  |
| `[height=200]` | `(number\|'auto')` | px, or 'auto': the editor grows with its text (a formula bar), between minHeight and maxHeight |
| `[minHeight]` | `number` | px, with height 'auto' |
| `[maxHeight]` | `number` | px, with height 'auto' (past it the editor scrolls) |
| `[catalogue]` | `import('./drishti_code-text.js').CatalogueEntry[]` | the functions completion offers |
| `[complete]` | `function({word: string, line: string, ch: number, mode: string}): (Promise&lt;Array&gt;\|Array)` | the completion hook (the server's catalogue); answers CatalogueEntry objects |
| `[lint]` | `function(string): (Promise&lt;LintProblem[]&gt;\|LintProblem[])` | the lint hook (mode json without one: parse errors, and with jsonSchema the schema's problems) |
| `[jsonSchema]` | `Object` | a JSON Schema for mode json: completion offers the property names valid at the cursor's path (with the schema's description) and, with Ctrl+Space after a colon, the enum values; lint reports type, required, enum and additionalProperties: false, with line numbers. Read: type, properties, required, enum, items, additionalProperties, description and a local $ref (#/$defs/name); every other word is ignored and a remote $ref is never fetched |
| `[lintDelay=400]` | `number` | ms after typing stops |
| `[label]` | `string` |  |
| `[indentUnit=2]` | `number` | spaces an indent is (Python: 4) |
| `[keys]` | `Object&lt;string, function(): *&gt;` | the page's own keys in the editor, CodeMirror's names ('Ctrl-Enter': run, Esc: close); Tab and Shift-Tab indent and dedent a selection |
| `[CodeMirror]` | `Object` | a CodeMirror to use (default: the vendored one) |
| `[completeAfter]` | `function(string): boolean` | also opens the completions when the text before the cursor passes this test (a YAML key's "kind: ", a path's "$.") |
| `[lineWrapping=false]` | `boolean` |  |
| `[tabLeaves=false]` | `boolean` | Tab and Shift+Tab move the focus out of the editor (a small box in a form) instead of indenting |
| `[singleLine=false]` | `boolean` | one line, as a form's text field (a formula, a filter): Enter adds no line (the page's Enter key still runs), a line break pasted or set becomes a space; with height 'auto' it grows as the line wraps |

#### `CatalogueEntry` : `Object`

An entry of the function catalogue (the server's: GET /api/v1/functions, or a page's own).

| Name | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[signature]` | `string` | "var(confidence, horizon)" |
| `[description]` | `string` |  |
| `[kind]` | `string` | function, field, keyword, measure |
| `[insert]` | `string` | the text put in (default: the name, with "(" for a function) |

#### `LocalColumn` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[type]` | `string` | string, number, integer, boolean, date, datetime or time |
| `[required]` | `boolean` |  |
| `[label]` | `string` |  |

#### `ColumnMapOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `targets` | `Array&lt;{name: string, type: string, required: boolean, label: string, description: string}&gt;` | the local columns, in order |
| `columns` | `Array&lt;(string\|{name: string, type: string})&gt;` | the caller's columns |
| `[value]` | `Object&lt;string, string&gt;` | the mapping to start from; local columns left out start on a column of their name when there is one |
| `[autoMatch=true]` | `boolean` | start unmapped local columns on the column of the same name |
| `[unique=false]` | `boolean` | a caller's column may be used for one local column only |
| `[disabled=false]` | `boolean` |  |
| `[label]` | `string` | names the table |
| `[emptyLabel='(not mapped)']` | `string` | the select's words for no column |

#### `ComboboxOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `source` | `(Array\|function(string, AbortSignal): Promise&lt;Array&gt;)` | the options, or a server search: (text, signal) to options |
| `[value]` | `{value: *, label: string}` |  |
| `[debounceMs=200]` | `number` |  |
| `[minChars=1]` | `number` |  |
| `[cacheSize=50]` | `number` | recent answers kept by query (0: every search asks again) |
| `[allowFree=false]` | `boolean` | typed text that is not an option is a value of its own |
| `[label]` | `string` |  |
| `[placeholder]` | `string` |  |
| `[renderOption]` | `function(Object, HTMLElement): void` | draws an option's content |
| `[input]` | `HTMLInputElement` | a field of the page to use (wrapped in place) instead of a new one |
| `[suggest=false]` | `boolean` | suggestions only: the field's text is the page's; Enter and Escape with the list closed are not taken |

#### `DatePickerOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[value]` | `string` | the date (ISO) |
| `[calendar='weekends']` | `(string\|Object)` | the business calendar: US, UK, TARGET, CA, US+UK, a defined one, or a HolidayCalendar |
| `[asOf]` | `string` | the business date T (default today rolled back to a business day) |
| `[businessOnly=true]` | `boolean` | only business days may be picked |
| `[min]` | `string` |  |
| `[max]` | `string` |  |
| `[format='d MMM yyyy']` | `string` | how the field shows the date |
| `[weekStart=1]` | `number` | 0 Sunday, 1 Monday |
| `[shortcuts=true]` | `boolean` | the business date, T-1 and the previous month-end under the calendar |
| `[required=false]` | `boolean` |  |
| `[label]` | `string` | the field's name for a reader |
| `[placeholder]` | `string` |  |

#### `DateRange` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `from` | `?string` | ISO |
| `to` | `?string` | ISO |
| `preset` | `?string` | the preset's id when the range is one (it moves with the business date) |

#### `DateRangeOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[value]` | `DateRange` |  |
| `[calendar='weekends']` | `(string\|Object)` |  |
| `[asOf]` | `string` | the business date the presets count from |
| `[presets=true]` | `(boolean\|Array&lt;(string\|{id: string, label: string, from: string, to: string})&gt;)` | true: every preset; or the ids to offer; or ranges given whole (a server's own presets, already resolved: id, label, from, to), mixed with ids as wished |
| `[businessOnly=false]` | `boolean` | the ends must be business days |
| `[min]` | `string` |  |
| `[max]` | `string` |  |
| `[maxDays]` | `number` | the longest range in calendar days |
| `[openEnded=false]` | `boolean` | one end may stay open (from a day on, or up to a day) |
| `[weekStart=1]` | `number` |  |
| `[label]` | `string` |  |

#### `PickerItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `[detail]` | `string` | muted words after the label (a hierarchy's levels: Division › Desk › Book) |
| `[icon]` | `string` | a mark before it (⋔ a hierarchy, Σ a measure, Aa a text field) |
| `[note]` | `string` | words on the right (in Rows, above the scope) |
| `[checked]` | `boolean` | its check (undefined: no check) |
| `[disabled]` | `boolean` | shown off; why says the reason |
| `[why]` | `string` |  |
| `[children]` | `PickerItem[]` | shown when it is open |
| `[open]` | `boolean` | its children shown at first |

#### `PickerGroup` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `items` | `PickerItem[]` |  |
| `[collapsed]` | `boolean` | closed at first (More fields) |
| `[columns]` | `boolean` | two columns of items (short labels) |

#### `FileDropOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label='Drop a file here']` | `string` | the words on the zone |
| `[hint]` | `string` | the second line (default: the accepted types) |
| `[accept]` | `string[]` | name endings taken ('.jsonl', '.tar.gz'); none: any file |
| `[disabled=false]` | `boolean` |  |
| `[multiple=false]` | `boolean` | many files (and folders, dropped or chosen) in one go: pick carries {files: [{file, path}]}, sendMany() sends them one after another |

#### `FilterField` : `Object`

A field the bar may filter.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the column id the model uses |
| `[label]` | `string` |  |
| `[type='set']` | `('set'\|'number'\|'text'\|'date'\|'list')` | list: a list attribute (contains / any of / all of) |
| `[options]` | `Array` | a set's members (strings or {value, label}) |
| `[members]` | `function(string): (Promise&lt;Array&gt;\|Array)` | a set's members from a server, by search text |

#### `FilterBarOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `fields` | `FilterField[]` |  |
| `[model]` | `Object` | the filters at the start |
| `[bus]` | `Object` | the drishti-core EventBus it emits on (default: the page's shared bus) |
| `[channel]` | `string` | the filter channel's name (default 'default'); the topic is 'ui.filter.&lt;channel&gt;' (filterTopic) |
| `[quick=true]` | `boolean` | the quick-search field |
| `[asOf]` | `string` | the business date date presets count from |
| `[calendar]` | `string` | the business calendar of date fields |
| `[label='Filters']` | `string` |  |

#### `WidgetContext` : `Object`

What a custom widget is given.

| Name | Type | Meaning |
|---|---|---|
| `form` | `Object` | the Form |
| `field` | `Object` | the field's schema |
| `path` | `string` |  |
| `label` | `string` |  |
| `value` | `*` |  |
| `id` | `string` | the id its focusable element should take (the label points at it) |
| `readOnly` | `boolean` |  |
| `required` | `boolean` |  |
| `describedBy` | `string` | the ids of its help and problem, for aria-describedby |
| `set` | `function(*): void` | gives the form a new value |
| `touch` | `function(): void` | marks the field touched (its problem shows) |

#### `WidgetFactory` : `function(WidgetContext): {el: HTMLElement, setValue: function(*): void, focus: function(): void, input: HTMLElement, destroy: function(): void}`

A custom widget: draws a field's control. Returns its element and, as it can, setValue(v), focus(), input (the focusable element) and destroy().

#### `FourEyes` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `submit` | `function({values: Object, changes: Array, comment: string, approver: *}): Promise&lt;{id: string, status: string}&gt;` | files the proposal (the server's approvals); its answer is shown |
| `[approvers]` | `(Array\|function(string, AbortSignal): Promise&lt;Array&gt;)` | who may approve (a list or a server search); none: any approver |
| `[requireComment=true]` | `boolean` |  |

#### `FormOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `schema` | `import('./drishti_schema.js').FieldSchema` | an object schema |
| `[value]` | `Object` | the starting value (default: the schema's defaults) |
| `[onSubmit]` | `function(Object): (Promise&lt;*&gt;\|*)` | the value, when it is valid (and there are no four eyes) |
| `[check]` | `function(Object): Promise&lt;Object&lt;string, string&gt;&gt;` | the server's checks: problems by path |
| `[fourEyes]` | `FourEyes` |  |
| `[submitLabel='Save']` | `string` |  |
| `[doneText='Saved']` | `string` | what the form says once onSubmit answered ('': nothing, for a page that shows the answer itself, such as a check) |
| `[readOnly=false]` | `boolean` |  |
| `[layout='stacked']` | `('stacked'\|'columns'\|'inline')` | inline: the fields side by side in a row (a filter bar's search and lists) |
| `[locale]` | `string` | how numbers are read and shown |
| `[live=false]` | `boolean` | no Save or Reset: each change is the host's at once (a designer's inspector, a property pane) |
| `[embedded=false]` | `boolean` | no &lt;form&gt; element of its own (the fields sit inside a page's server form, which submits the fields that have a name); implies live |
| `[pathAttr='data-path']` | `string` | the attribute each field's block carries its path in (a page whose own controls use data-path names another) |
| `[actions=true]` | `boolean` | the Save and Reset buttons (false: none, the page has its own) |
| `[steps]` | `Array&lt;{id: string, title: string, description: string}&gt;` | the form in steps: a field's step names one; Back and Next, Next checks the step's fields; the last step submits |
| `[widgets]` | `Object&lt;string, import('./drishti_form-fields.js').WidgetFactory&gt;` | custom widgets by name (a field's widget) |
| `[label]` | `string` | the form's name for a reader (default: the schema's title) |
| `[submitHook]` | `string` | a data attribute on the submit button ("lookup-go" is data-lookup-go), for tutorials and tests |
| `[resetButton=true]` | `boolean` | the Reset button |
| `[cancelLabel]` | `string` | a Cancel button with these words (after Submit; no checks, no validation): it emits cancel {values} and calls onCancel with the values as they are |
| `[onCancel]` | `function(Object): *` |  |
| `[submits]` | `Array&lt;{id: string, label: string, tone?: string, primary?: boolean}&gt;` | named submit actions in place of the one button (Approve, Reject, Save draft): each is a button that validates and submits as that action; the primary one (default: the first) is what Enter does; onSubmit(values, id) and the submitted event carry the id |

#### `PreviewItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `text` | `string` | what changes ("Switch off the valuation adjustment engine") |
| `[detail]` | `string` | more words |
| `[blocks]` | `string[]` | what it stops or breaks ("Blocks the nightly valuation adjustment run") |
| `[tone]` | `('info'\|'good'\|'warn'\|'bad')` |  |

#### `GuardedActionOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `title` | `string` |  |
| `[intro]` | `string` | a line under the title |
| `[preview]` | `(PreviewItem[]\|Node)` | the changes, or the host's own node |
| `[form]` | `import('./drishti_schema.js').FieldSchema` | an object schema of the fields the action needs |
| `[value]` | `Object` | the form's starting values |
| `[reason='optional']` | `('required'\|'optional'\|'none')` | whether a reason is asked |
| `[reasonLabel='Reason']` | `string` |  |
| `[typedConfirm]` | `string` | a word the person types before the main action is allowed (compared exactly) |
| `[expiresAt]` | `(number\|string)` | when the preview stops being good (ms since the epoch or an ISO time) |
| `[hash]` | `string` | an opaque string given with the preview, sent back unchanged |
| `[actions]` | `Array&lt;{id: string, label: string, tone?: string, needsReason?: boolean}&gt;` | the named actions, the first the main one (default: one, "Apply"); a secondary action skips the typed word and, unless needsReason, the reason |
| `[cancelLabel='Cancel']` | `string` |  |
| `[fourEyes]` | `import('./drishti_form.js').FourEyes` | the main action files a proposal instead |
| `[host]` | `HTMLElement` | where the dialog is placed (default: the page's body) |
| `[now]` | `function(): number` | the clock, in ms (default Date.now), for a test |
| `[run]` | `function(Object): (Promise&lt;*&gt;\|*)` | the host's hook: called with the answer; its result is the answer's result; a throw keeps the dialog open with the words |

#### `GuardedAnswer` : `Object`

The answer: ok with what was chosen, or not ok with why.

| Name | Type | Meaning |
|---|---|---|
| `ok` | `boolean` |  |
| `[why]` | `string` | "cancelled" or "expired" when not ok |
| `[action]` | `string` |  |
| `[values]` | `Object` |  |
| `[reason]` | `string` |  |
| `[hash]` | `string` |  |
| `[result]` | `*` |  |

#### `MultiSelectOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `options` | `Array&lt;(string\|number\|{value: *, label: string, detail: string, group: string, disabled: boolean})&gt;` |  |
| `[value]` | `Array&lt;*&gt;` | the picked values |
| `[maxChips=3]` | `number` | chips shown before "+N" |
| `[max]` | `number` | the most that may be picked |
| `[selectAll=true]` | `boolean` | the Select all and Clear buttons |
| `[label]` | `string` |  |
| `[placeholder='Any']` | `string` |  |

#### `UpgradeDateOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[calendar]` | `(string\|Object)` | the business calendar; default: the field's data-calendar, or its data-holidays (dates, comma separated, from the server) as a calendar of their own, else weekends only |
| `[businessOnly]` | `boolean` | only business days; default: the field's data-business attribute |
| `[asOf]` | `string` | the business date T; default: the field's data-current |
| `[shortcuts]` | `boolean` | the business date, T-1 and month-end; default true when businessOnly |
| `[label]` | `string` | default: the field's aria-label or its label's text |
| `[placeholder]` | `string` |  |

#### `UpgradeChecksOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | default: the group's aria-label |
| `[offClass]` | `string` | a label with this class is not offered (a dependent list's values that do not apply) |
| `[maxChips]` | `number` |  |
| `[placeholder]` | `string` |  |

#### `NavItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `[detail]` | `string` | a second line of words, searched too |
| `[group]` | `string` | the heading it sits under (top-level items) |
| `[children]` | `NavItem[]` | makes it a branch |
| `[disabled]` | `boolean` |  |

#### `NavListOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `items` | `NavItem[]` |  |
| `[value]` | `string` | the picked item's id |
| `[search=true]` | `boolean` | show the search field |
| `[placeholder]` | `string` | the search field's words |
| `[empty]` | `string` | the words when nothing matches |
| `[label]` | `string` | names the list (aria-label) |
| `[expanded=false]` | `boolean` | branches start open |

#### `QueryField` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[label]` | `string` |  |
| `[type='text']` | `('text'\|'number'\|'enum'\|'date')` |  |
| `[values]` | `string[]` | enum: the values offered |

#### `QueryCondition` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `field` | `string` |  |
| `op` | `string` | a key of QUERY_OPS |
| `value` | `(string\|number\|string[])` |  |

#### `QueryBuilderOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `fields` | `QueryField[]` |  |
| `[value]` | `QueryCondition[]` | the starting conditions |
| `[label='Filter']` | `string` |  |

#### `FieldSchema` : `Object`

A field of a form schema.

| Name | Type | Meaning |
|---|---|---|
| `type` | `('string'\|'number'\|'integer'\|'money'\|'boolean'\|'date'\|'time'\|'datetime'\|'daterange'\|'array'\|'object'\|'columnmap')` | money: a number shown grouped with its currency; time: "HH:MM"; datetime: "YYYY-MM-DDTHH:MM" in its timeZone |
| `[title]` | `string` | the label (default: the key in words) |
| `[description]` | `string` | help under the field |
| `[default]` | `*` |  |
| `[enum]` | `Array` | the values allowed |
| `[enumLabels]` | `string[]` | words for each value |
| `[minimum]` | `number` |  |
| `[maximum]` | `number` |  |
| `[multipleOf]` | `number` |  |
| `[minLength]` | `number` |  |
| `[maxLength]` | `number` |  |
| `[pattern]` | `string` | a regular expression the whole text must match |
| `[patternMessage]` | `string` | the words when it does not ("a book code such as RT-123") |
| `[format]` | `string` | number: a named display format; string: email, textarea, code |
| `[after]` | `string` | date: a field it must be after |
| `[before]` | `string` | date: a field it must be before |
| `[when]` | `Object` | the condition that shows it |
| `[items]` | `FieldSchema` | array: each item's schema |
| `[minItems]` | `number` |  |
| `[maxItems]` | `number` |  |
| `[uniqueItems]` | `boolean` |  |
| `[properties]` | `Object&lt;string, FieldSchema&gt;` | object: its fields |
| `[required]` | `string[]` | object: the keys that must have a value |
| `[order]` | `string[]` | object: the order of its fields (default: as written) |
| `[widget]` | `string` | how it is drawn: text, textarea, select, radio, checkbox, switch, multiselect, combobox, tree, date, daterange, code, formula (one line, options.mode and options.complete), columnmap. An enum with up to three values is radios and with more a select; widget: 'select' (or 'radio') forces the one you want whatever the count |
| `[options]` | `Object` | the widget's options (a combobox's source, a tree's nodes, a code editor's mode; a columnmap's targets, columns and unique) |
| `[readOnly]` | `boolean` |  |
| `[placeholder]` | `string` |  |
| `[currency]` | `string` | money: its currency code (USD), or the key of the field that holds it (a sibling, or "/path") |
| `[timeZone]` | `string` | datetime: the zone named beside it |
| `[stepMinutes]` | `number` | time, datetime: the minutes between the times offered (default 15) |
| `[name]` | `string` | the name a surrounding server form submits the value under (hidden inputs; a native control carries it) |
| `[nameValue]` | `*` | boolean with a name: what is submitted when it is on (default "true") |
| `[hook]` | `(string\|Object&lt;string, string&gt;)` | data attributes on the field's control: "format-title" is data-format-title=""; an object sets each attribute as given (the hooks tutorials and tests find a field by) |
| `[step]` | `string` | the step (of the form's steps) the field belongs to |
| `[dependsOn]` | `string` | enum lists: the field whose chosen values narrow the values offered (see parents) |
| `[parents]` | `Object&lt;string, string[]&gt;` | enum lists: for each value, the values of dependsOn it goes with |
| `[optionHook]` | `string` | checkboxes and radios: each option's control gets data-&lt;optionHook&gt;="&lt;value&gt;" |
| `[allowEmpty]` | `boolean` | select: false leaves out the empty choice |
| `[emptyLabel]` | `string` | select: the words of the empty choice |
| `[lazy]` | `boolean` | text and numbers: the value changes when the field is left or Enter is pressed, not at each key |
| `[noLabel]` | `boolean` | a custom widget that draws its own label |
| `[addLabel]` | `string` | an array of objects: the words of its Add button |
| `[itemHook]` | `(string\|Object&lt;string, string&gt;)` | an array of objects: data attributes on each item's group (as hook) |
| `[addHook]` | `(string\|Object&lt;string, string&gt;)` | an array of objects: data attributes on its Add button (as hook) |
| `[parseMessage]` | `string` | the words when typed text does not read as the field's type (default: the form's own) |

#### `SelectOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[options]` | `Array&lt;(string\|number\|{value: *, label: string, detail: string, group: string, disabled: boolean})&gt;` | default: the host's &lt;option&gt; and &lt;optgroup&gt; children |
| `[value]` | `*` | the value picked (default: the option marked selected, else the first enabled option; null with placeholder) |
| `[label]` | `string` | the control's accessible name |
| `[placeholder]` | `string` | the words while nothing is picked (and nothing is picked at first) |
| `[search='auto']` | `(boolean\|string)` | the search field in the open list: true, false, or auto (more than searchMin options) |
| `[searchMin=8]` | `number` |  |
| `[name]` | `string` | a hidden input of this name carries the value in a plain form |
| `[disabled=false]` | `boolean` |  |
| `[renderOption]` | `function(Object, HTMLElement): void` | draws an option's content |
| `[native=false]` | `boolean` | a change also fires input and change on the host, as a native select's did (a page's own listeners and delegated handlers keep working); selectElement turns it on, and so does the attribute native on a page's &lt;drishti-select&gt; |

#### `SplitPaneDef` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[id]` | `string` | the pane's name (default pane&lt;n&gt;) |
| `[content]` | `(HTMLElement\|string)` | an element put into the pane, or text |
| `[size]` | `number` | its starting share (a number; shares are scaled to add up to one; default: equal) |
| `[min=80]` | `number` | its smallest size in px |
| `[max]` | `number` | its largest size in px |
| `[label]` | `string` | what the separator before it resizes (aria-label), default "Resize &lt;previous&gt; and &lt;this&gt;" |

#### `SplitPaneOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[direction='horizontal']` | `('horizontal'\|'vertical')` | horizontal puts the panes side by side |
| `panes` | `SplitPaneDef[]` | at least two |
| `[persistKey]` | `string` | remember the sizes in local storage under this key |
| `[step=10]` | `number` | px one arrow key moves a separator |
| `[label]` | `string` | names the group (aria-label) |

#### `SwitchOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` | the words beside the track |
| `[help]` | `string` | what the switch does, on its ? (title and aria-description) |
| `[value=false]` | `boolean` | on or off |
| `[disabled=false]` | `boolean` |  |

#### `TabDef` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `[content]` | `(HTMLElement\|string\|function(): (HTMLElement\|string))` | the panel: an element, text or a function called the first time it opens |
| `[badge]` | `(string\|number)` | a small count or word beside the label |
| `[disabled]` | `boolean` |  |
| `[closable]` | `boolean` |  |

#### `TabsOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `tabs` | `TabDef[]` |  |
| `[value]` | `string` | the open tab's id (default the first enabled one) |
| `[orientation='horizontal']` | `('horizontal'\|'vertical')` |  |
| `[manual=false]` | `boolean` | arrows only move the focus; Enter or Space opens |
| `[label]` | `string` | names the tablist |

#### `TimePickerOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[value]` | `string` | "HH:MM" |
| `[step=15]` | `number` | minutes between the times offered |
| `[min]` | `string` |  |
| `[max]` | `string` |  |
| `[required=false]` | `boolean` |  |
| `[label]` | `string` |  |
| `[placeholder]` | `string` |  |

#### `DateTimePickerOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[value]` | `string` | "YYYY-MM-DDTHH:MM" |
| `[timeZone]` | `string` | the zone the time is in, named beside it (America/New_York) |
| `[step=15]` | `number` | the time list's step in minutes |
| `[calendar]` | `(string\|Object)` |  |
| `[businessOnly=false]` | `boolean` |  |
| `[min]` | `string` | "YYYY-MM-DDTHH:MM" |
| `[max]` | `string` | "YYYY-MM-DDTHH:MM" |
| `[required=false]` | `boolean` |  |
| `[label]` | `string` |  |

#### `TreePickerOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `nodes` | `import('./drishti_tree.js').TreeNode[]` | the roots (with children, or hasChildren for the loader) |
| `[loadChildren]` | `function(Object): Promise&lt;Array&gt;` | a node's children from the server, the first time it opens |
| `[search]` | `function(string): Promise&lt;Array&lt;{node: Object, path: Object[]}&gt;&gt;` | search on the server (else the loaded levels) |
| `[multiple=true]` | `boolean` |  |
| `[value]` | `string[]` | the checked ids (compact: a node stands for everything under it) |
| `[inline=false]` | `boolean` | the tree in the page rather than in a panel |
| `[label]` | `string` |  |
| `[placeholder='Everything']` | `string` | the words when nothing is checked |

#### `TreeNode` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | unique across the tree |
| `label` | `string` |  |
| `[detail]` | `string` | words after the label (a count, a code) |
| `[children]` | `TreeNode[]` | the children when known |
| `[hasChildren]` | `boolean` | the node has children the loader brings (lazy) |
| `[disabled]` | `boolean` |  |

#### `TreeRow` : `Object`

A visible row of the tree.

| Name | Type | Meaning |
|---|---|---|
| `node` | `TreeNode` |  |
| `depth` | `number` | 0 for the roots |
| `branch` | `boolean` | whether it has (or may have) children |
| `expanded` | `boolean` |  |
| `state` | `('checked'\|'mixed'\|'unchecked')` |  |
| `status` | `?string` | 'loading' or the error's words while its children are asked for |
| `match` | `boolean` | whether it matched the search |

#### `WhatIfOptions` : `Object`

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
| `[describe]` | `function(*): string` | the answer in words ("risk measure 99% 1d: 12.4m, +1.1m") |
| `[debounce=300]` | `number` | milliseconds of rest before the call |

## drishti-grid

Bundle `elements/drishti-grid/drishti_grid.js`, global `Drishti.elements.grid`; requires drishti-core, drishti-inputs, drishti-chart.

### drishti_columns.js

#### `ADDITIVE_FUNCS`

Aggregation functions the browser computes from members (never from other totals).

#### `normalizeColumn(def, index)`

A column definition with every default filled in.

| Parameter | Type | Meaning |
|---|---|---|
| `def` | `ColumnDef` |  |
| `[index]` | `number` |  |

Returns `Object`.

#### `flexWidths(list, available)`

The widths of the columns when some have a flex share: the fixed ones keep theirs, the rest of `available` is shared by flex within each column's minWidth and maxWidth (a column that hits its limit gives its surplus or shortfall to the others).

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;{col: Object, width: number}&gt;` | the shown columns with their widths |
| `available` | `number` | px |

Returns `number[]`: the widths, in order.

#### `restrictedWords(col, what)`

What a restricted column is refused, in words: "Cannot sort by Notional: it is restricted for you (no entitlement to this desk)." The reason words are the host's (registerMaskReasons); a reason it did not register, or none, leaves the plain sentence.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` | a normalized column |
| `what` | `('sort'\|'filter'\|'group'\|'pivot'\|'value')` |  |

Returns `string`.

#### `getValue(row, col)`

A column's value in a row.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` |  |
| `col` | `Object` | a normalized column |

Returns `*`.

#### `formatValue(v, col, row)`

A value as the column shows it; a nested list or record as words (plain values joined, records counted, a record as JSON).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `col` | `Object` | a normalized column |
| `[row]` | `Object` |  |

Returns `string`.

#### `nestedText(v)`

A nested value in one cell (a curve's points, a trade's legs): a list of plain values joined; a list of records counted (the record opens them whole); a record as JSON. Never "[object Object]". Every place that writes a nested value as one line of text uses this (the grid's cells, a live list's list columns, the record panel's plain lists, a chart of a list's rows).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object\|Array` |  |

Returns `string`.

#### class `ColumnModel`

The columns of a grid: their order, widths, pinning and visibility, and the field list.

##### `new ColumnModel(defs)`

| Parameter | Type | Meaning |
|---|---|---|
| `defs` | `ColumnDef[]` |  |

##### `ColumnModel.setColumns(defs)`

Replaces every column.

| Parameter | Type | Meaning |
|---|---|---|
| `defs` | `ColumnDef[]` |  |

Returns `void`.

##### `ColumnModel.all()`

Every column, in order (hidden ones too).

Returns `Object[]`.

##### `ColumnModel.get(id)`

A column by id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`.

##### `ColumnModel.visible()`

The shown columns in display order: pinned left, the middle, pinned right.

Returns `Object[]`.

##### `ColumnModel.layout()`

Where each part of the shown columns sits: the pinned ones and the middle, each column's left edge within its part, and widths.

Returns `{left: Object[], center: Object[], right: Object[], centerOffsets: Float64Array, centerWidth: number, leftWidth: number, rightWidth: number}`.

##### `ColumnModel.setWidth(id, width)`

Sets a column's width, within its least and most.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `width` | `number` | px |

Returns `number`: the width set.

##### `ColumnModel.setVisible(id, shown)`

Shows or hides a column.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `shown` | `boolean` |  |

Returns `void`.

##### `ColumnModel.pin(id, side)`

Pins a column left or right, or unpins it (null).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `side` | `('left'\|'right'\|null)` |  |

Returns `void`.

##### `ColumnModel.move(id, to)`

Moves a column to a place in the order of all columns.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `to` | `number` | the new index |

Returns `void`.

##### `ColumnModel.fields(search)`

The field list a person picks from to build a view: every column with what it can be used for, filtered by words (all of them, in the header, the id or the description; case and accents ignored), grouped columns kept together.

| Parameter | Type | Meaning |
|---|---|---|
| `[search]` | `string` |  |

Returns `Array&lt;{id: string, header: string, type: string, group: ?string, rowGroup: boolean, pivot: boolean, value: boolean, additive: boolean, description: string}&gt;`.

##### `ColumnModel.getState()`

The columns' state, to keep and give back (widths, order, pinning, visibility).

Returns `Array&lt;{id: string, width: number, pinned: ?string, hidden: boolean}&gt;`.

##### `ColumnModel.setState(state)`

Gives back a kept state (columns it does not name keep theirs, after the named ones).

| Parameter | Type | Meaning |
|---|---|---|
| `state` | `Array&lt;{id: string, width: number, pinned: ?string, hidden: boolean}&gt;` |  |

Returns `void`.

### drishti_aggregate.js

#### `AGG_FUNCS`

The functions by name.

#### `aggFunc(name)`

A function by its name (the server's: sum, count, count_distinct, avg ...), or a registered one; null when the browser does not compute it.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?AggFunc`.

#### `registerAggFunc(name, fn, o)`

Registers a host's own aggregation for client-side rows (the AG Grid-style adapter's aggFuncs): it is given every member's value of a cell or total and answers the figure; the state is the list of values, so a total is still made from its own members, never from other cells' figures. A built-in name cannot be replaced. The name must be a plain word (it goes into a measure's text, name(FIELD)).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Array&lt;*&gt;): *` | the figure of the members' values |
| `[o]` | `{label: string, numeric: boolean}` |  |

Returns `AggFunc`.

#### `unregisterAggFunc(name)`

Forgets a registered aggregation (a grid that registered it is gone).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `boolean`: whether it was registered.

#### `aggregate(values, func)`

The aggregate of some values by a function (a one-off: a selection's figure, a group's, a chart's category). The mask is never summed: a masked member makes every numeric aggregation (sum, min, max, avg) masked, and a distinct count counts all masks as one value.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Iterable&lt;*&gt;` |  |
| `func` | `string` |  |

Returns `*`.

#### `isMaskedValue(v)`

Whether a value is the Data Protocol's mask ({"$masked": true}): a value the reader may not see.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

### drishti_aggregate.js

#### `parseMeasure(measure)`

A measure's text read: func(field), or count() for the members; null when it is not that simple form (var(99, 1d), ratio(...)).

| Parameter | Type | Meaning |
|---|---|---|
| `measure` | `string` | for example "sum(NOTIONAL_USD)" |

Returns `?{func: string, field: ?string}`.

#### `isServerMeasure(measure, column)`

Whether a measure must be asked of the server for every cell and total: the browser does not compute its function, or its field is marked non-additive (risk measure, ES, a ratio: their totals are never sums of the parts).

| Parameter | Type | Meaning |
|---|---|---|
| `measure` | `string` |  |
| `[column]` | `function(string): ?Object` | a field's column ({additive}) |

Returns `boolean`.

### drishti_pivot.js

#### `SEP`

The unit separator joining a path's values in a key.

#### `BLANK`

A blank member's text, as the server writes it.

#### `memberText(v)`

A value as a member: text; null, missing and empty text are "(blank)"; whole numbers without ".0" (the server's and the console's).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `valueLabel(v)`

A value's label (its as, else the measure's text).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `PivotValue` |  |

Returns `string`.

#### `normalizeView(view)`

A view with every default filled in, checked: rows and columns do not repeat a dimension, at least one value.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `PivotView` |  |

Returns `PivotView`.

#### `serverRequest(view, o)`

The body of a server pivot request (POST /api/pivot/query on the console): {view} in the server's PivotView shape. Only the server's fields go (valueFilters are the browser's).

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `PivotView` |  |
| `[o]` | `{only: string[]}` | only: the labels of the values to ask (the non-additive ones a local pivot left) |

Returns `{view: Object}`.

#### `memberFilters(model)`

Translates a grid filter model into the server's member filters ({in, notIn} per dimension); a filter the server cannot take (text contains, number ranges) is listed in `unsupported`, in words, never dropped silently.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object&lt;string, Object&gt;` | column id to a grid filter |

Returns `{filters: Object&lt;string, {in: string[], notIn: string[]}&gt;, unsupported: string[]}`.

#### class `PivotState`

The open state of a pivot's nodes, rows and columns: which members are expanded (by path), what level every node is opened to, and the change of either; toView() puts it in a view. A collapsed column group shows only its total.

##### `new PivotState(view)`

| Parameter | Type | Meaning |
|---|---|---|
| `[view]` | `{expanded: Array, expandTo: Object}` | the state a view holds |

##### `PivotState.isOpen(axis, path)`

Whether a node is open.

| Parameter | Type | Meaning |
|---|---|---|
| `axis` | `('rows'\|'columns')` |  |
| `path` | `string[]` | the node's member values from the top |

Returns `boolean`.

##### `PivotState.toggle(axis, pairs, open, by)`

Opens or closes a node.

| Parameter | Type | Meaning |
|---|---|---|
| `axis` | `('rows'\|'columns')` |  |
| `pairs` | `Array&lt;Array&lt;string&gt;&gt;` | the node's path as (dimension, value) pairs |
| `[open]` | `boolean` | default: the other state |
| `[by]` | `string` | expand by this dimension (expand by..., per member) |

Returns `boolean`: the new state.

##### `PivotState.expandToLevel(axis, level)`

Opens every node of an axis down to a level (1: only level one shown), forgetting single opens and closes on that axis.

| Parameter | Type | Meaning |
|---|---|---|
| `axis` | `('rows'\|'columns')` |  |
| `level` | `number` |  |

Returns `void`.

##### `PivotState.toView(known)`

The state in a view's terms (expanded, expandTo). A node closed below expandTo has no server form: the view opens to level one and names the open nodes it knows (from an answer's entries).

| Parameter | Type | Meaning |
|---|---|---|
| `[known]` | `{rows: Array, columns: Array}` | the entries of the last answer, to name the nodes expandTo opened |

Returns `{expanded: Array, expandTo: {rows: number, columns: number}}`.

#### `pivotLocal(records, view, o)`

A pivot of rows the page holds, answered in the server's shape.

| Parameter | Type | Meaning |
|---|---|---|
| `records` | `Object[]` | the rows |
| `view` | `PivotView` |  |
| `[o]` | `Object` |  |
| `[o.value]` | `function(Object, string): *` | a record's value of a field (default: record[field]) |
| `[o.column]` | `function(string): ?Object` | a field's column, for its additive flag |
| `[o.state]` | `PivotState` | the open state (default: the view's) |

Returns `Object} {measures, rowDimensions, columnDimensions, rows, columns, cells, pending, computedBy: 'browser', notes`.

### drishti_pivot-answer.js

#### `pivotApplyUpdates(answer, updates)`

Changes a local pivot's figures for rows that changed (pivotLocal's answer, in place): each changed row's old values out of every cell it is in, its new ones in, by difference: exact for sums, counts and averages. The other cases (a row moved to another member, a min or max, top N, value filters) answer false: compute the pivot again. Non-additive measures are untouched: ask the server again.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` | pivotLocal's answer |
| `updates` | `Array&lt;{old: Object, value: Object}&gt;` | each changed row before and after |

Returns `{applied: boolean, cells: string[]}`: applied false: compute again; cells: the keys of the cells whose figures changed.

#### `mergeAnswer(local, server)`

Puts a server answer's figures into a local answer's pending cells, matched by coordinates; the cells the server did not answer keep their note. Returns how many figures came in.

| Parameter | Type | Meaning |
|---|---|---|
| `local` | `Object` | pivotLocal's answer (changed in place) |
| `server` | `Object` | the server's answer to serverRequest(view, {only: the pending labels}) |

Returns `number`.

#### `applyValueFilters(answer, valueFilters)`

Hides the rows of a server answer whose members fail a value filter (with their children); the totals still include them and the answer's notes say so.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` | a server answer (changed in place) |
| `valueFilters` | `Array&lt;{dim: string, by: string, op: string, value: *, valueTo: *}&gt;` |  |

Returns `number`: how many rows were hidden.

#### `resultColumns(answer, o)`

The grid's columns of a pivot answer: the row heading column, then one column per (column entry, value): a column member's figures, a collapsed group's total, the grand total; each with its heading path (the members from the top, then the value's label).

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` |  |
| `[o]` | `{hideTotals: boolean}` | hideTotals: leave out the subtotal and grand total columns |

Returns `Array&lt;{id: string, colKey: string, measure: string, headerPath: string[], kind: string, depth: number, server: boolean}&gt;`.

#### `cellValue(answer, rowKey, colKey, measure)`

A cell's figure in an answer.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` |  |
| `rowKey` | `string` |  |
| `colKey` | `string` |  |
| `measure` | `string` | the value's label |

Returns `{value: *, note: ?string, members: number}`.

#### `measureText(v, m)`

A server answer's figure as the pivot shows it, by the answer's own measure fields (it formats, never computes): a text answer (string_agg, the mode of names) as its text; percentages for a pct show-as; whole numbers for a rank, an ntile bucket and a measure whose unit is count; bn and m for large figures; two decimals otherwise. A grid takes it as its pivotFormat (answerFormat).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `[m]` | `{id: string, unit: ?string, showAs: ?string}` | the answer's measure |

Returns `string`.

#### `answerFormat(m)`

The format of an answer's measure for GridOptions.pivotFormat: measureText bound to the measure.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `{id: string, unit: ?string, showAs: ?string}` |  |

Returns `function(*): string`.

#### `answerScales(answer)`

Each measure's one unit over an answer (one number format per column: "74.63 m" beside "0.84 m"): drishti-core's columnScale of every cell's figure of the measure. A count, a percentage, a rank and a text answer keep their own forms (no scale).

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` | the server's answer ({measures, cells}) |

Returns `Object&lt;string, {unit: string, size: number}&gt;`: measure label to its scale.

### drishti_wells.js

#### `WELLS`

The wells, in the ribbon's order.

#### `VALUE_FUNCS`

The aggregations a value can take in the browser (a non-additive column's value is the server's measure).

#### `FUNC_LABELS`

The functions in plain words, as the value pickers say them; a name not here reads as itself.

#### `FUNC_ARGS`

The functions that take an argument after the field, and what it is: wavg a weight field, percentile a quantile.

#### `funcLabel(name)`

A function's label in plain words.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

#### class `WellsModel`

The wells of a pivot.

##### `new WellsModel(columns, initial)`

| Parameter | Type | Meaning |
|---|---|---|
| `columns` | `import('./drishti_columns.js').ColumnModel` |  |
| `[initial]` | `{rows: string[], columns: string[], values: WellValue[], filters: Array&lt;{colId: string, filter: Object}&gt;}` |  |

##### `WellsModel.setHierarchies(list)`

The source's hierarchies (the server's catalogue: {id, title, levels: [{field, label}]}); levels the grid has no column for are left out.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;Object&gt;` |  |

Returns `void`.

##### `WellsModel.hierarchyOf(colId)`

The hierarchy a field is a level of, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |

Returns `?Hierarchy`.

##### `WellsModel.segments(well)`

Rows or Columns as the line draws them: consecutive levels of one hierarchy as one item, each other field as its own.

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `('rows'\|'columns')` |  |

Returns `Array&lt;{hierarchy: ?Hierarchy, ids: string[], index: number}&gt;`: index: the first field's place in the well.

##### `WellsModel.stepHierarchy(well, id, dir)`

The level stepper of a hierarchy in a well: down (+1) adds its next level after its deepest one there (the first level when it is not there yet), up (−1) takes its deepest level away.

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `('rows'\|'columns')` |  |
| `id` | `string` | the hierarchy |
| `dir` | `number` | +1 or −1 |

Returns `{ok: boolean, why: ?string}`.

##### `WellsModel.setHierarchyLevels(well, id, levels)`

Puts exactly these levels of a hierarchy in a well (in the hierarchy's order), where its first level was (else at the end).

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `('rows'\|'columns')` |  |
| `id` | `string` | the hierarchy |
| `levels` | `string[]` | level field ids |

Returns `void`.

##### `WellsModel.funcs()`

The aggregations a value may take: the browser's (VALUE_FUNCS), then the server's own (GridOptions.serverFuncs).

Returns `Array&lt;{name: string, label: string, server: boolean}&gt;`.

##### `WellsModel.funcsFor(colId)`

The functions a value of a field may take, in plain words: the column's own list (funcs, the server's catalogue says which are valid for the field) or else the grid's (funcs()) by its type; a function that would mislead is shown off with the reason (a rate is never summed, a text is counted). A measure computed per cell (risk measure, ES: a column with a server measure that is not additive) takes none.

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |

Returns `Array&lt;{name: string, label: string, server: boolean, disabled: boolean, why: ?string, arg: ?Object}&gt;`.

##### `WellsModel.funcLabel(name)`

An aggregation's label (Sum, Median), or its name when it is not known.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

##### `WellsModel.fieldList(search)`

The field list, searched (ColumnModel.fields), each field with the wells it is in and its hierarchy.

| Parameter | Type | Meaning |
|---|---|---|
| `[search]` | `string` |  |

Returns `Array&lt;Object&gt;`.

##### `WellsModel.has(well, colId)`

Whether a field is in a well.

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `string` |  |
| `colId` | `string` |  |

Returns `boolean`.

##### `WellsModel.canDrop(colId, well)`

Whether a field may be dropped in a well, and if not, why (in words).

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `well` | `string` |  |

Returns `{ok: boolean, why: ?string}`.

##### `WellsModel.drop(colId, well, index, value)`

Drops a field in a well at a place (moving it from Rows to Columns or back; a field may be a value and a filter as well, and a value several times with different functions).

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `well` | `string` |  |
| `[index]` | `number` | the place (default: the end) |
| `[value]` | `{aggFunc: string, args: Array}` | a value's function and arguments (default: the column's) |

Returns `void`.

##### `WellsModel.remove(well, which)`

Takes a field out of a well (a value by its place, since a field may be a value twice).

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `string` |  |
| `which` | `(string\|number)` | the field, or a value's index |

Returns `void`.

##### `WellsModel.reorder(well, from, to)`

Moves an item within its well.

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `string` |  |
| `from` | `number` |  |
| `to` | `number` |  |

Returns `void`.

##### `WellsModel.setAggregation(index, func, args)`

Sets a value's function (and its arguments: wavg's weight field, percentile's q). A value computed per cell by the server (risk measure, ES) keeps its measure whatever is asked, and says so; a function that is not valid for the field is refused with the reason.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` | the value's place |
| `func` | `string` |  |
| `[args]` | `Array&lt;(string\|number)&gt;` |  |

Returns `{ok: boolean, why: ?string}`.

##### `WellsModel.setFormula(index, formula, label)`

Makes a value a custom formula (Rachana, or a custom function's call: wret(RET, W)); the server checks it when it answers.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |
| `formula` | `string` |  |
| `[label]` | `string` |  |

Returns `{ok: boolean, why: ?string}`.

##### `WellsModel.setShowAs(index, showAs)`

Shows a value as (the server's show-as: pct-grand, pct-row, pct-column, pct-parent-row, rank, ntile:4, diff:1:&lt;dim&gt;, pct-change:1:&lt;dim&gt;), or as its figure (null).

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |
| `showAs` | `?string` |  |

Returns `void`.

##### `WellsModel.setFilter(colId, filter)`

Sets a filter field's member filter ({type: 'set', values} or {type: 'set', excluded}).

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `filter` | `?Object` |  |

Returns `void`.

##### `WellsModel.getState()`

The wells' state, to keep and give back.

Returns `{rows: string[], columns: string[], values: WellValue[], filters: Array&lt;{colId: string, filter: Object}&gt;}`.

##### `WellsModel.setState(s)`

Gives back a kept state.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `{rows: string[], columns: string[], values: WellValue[], filters: Array}` |  |

Returns `void`.

##### `WellsModel.measureOf(v)`

A value's measure text: the column's own server measure when it has one, a custom formula as written, else func(field[, args]).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `WellValue` |  |

Returns `string`.

##### `WellsModel.labelOf(v)`

A value's label when it has none of its own: the field's header, with its function in words unless a sum (PV, PV (median), PV (weighted average by NOTIONAL), PV (percentile 0.95)); a custom formula its text; a server measure its header.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `WellValue` |  |

Returns `string`.

##### `WellsModel.toView(extra)`

The pivot view the wells make (with the member filters of the Filters well and of any filter given).

| Parameter | Type | Meaning |
|---|---|---|
| `[extra]` | `Object` | more of the view (expanded, sort, top, subtotals, valueFilters, source) |

Returns `import('./drishti_pivot.js').PivotView`.

### drishti_grid-fields.js

#### `fieldIcon(f)`

The icon of a field in a picker.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Object` | a field (ColumnModel.fields) |

Returns `string`.

#### `fieldGroups(w, well)`

The groups of fields for a well: hierarchies, fields by folder, measures by folder, more fields (collapsed).

| Parameter | Type | Meaning |
|---|---|---|
| `w` | `import('./drishti_wells.js').WellsModel` |  |
| `well` | `string` | rows, columns, values or filters |

Returns `Array&lt;import('../../drishti-inputs/src/drishti_field-picker.js').PickerGroup&gt;`.

#### `pickField(v, well, item, child)`

What a pick in a well's picker (or a check in the Fields pane) does: a hierarchy on or off (its first level), one of its levels on or off, a field in or out; in Values a field is added again (several values of one field) or its last value taken away.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` | the Grid |
| `well` | `string` |  |
| `item` | `Object` | the picked item (a hierarchy's is h:&lt;id&gt;) |
| `child` | `?Object` | the level picked, else null |

Returns `void`.

#### `openPicker(v, well, anchor)`

Opens a well's field picker under an anchor (R, C, V, F or a click on the well's name or +).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` | the Grid |
| `well` | `string` |  |
| `anchor` | `Element` |  |

Returns `FieldPicker`.

### drishti_grid-views.js

#### class `ViewPicker`

The View picker of a grid.

##### `new ViewPicker(v)`

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` | the Grid |

##### `ViewPicker.hook()`

The host's views hook (GridOptions.views).

Returns `ViewsHook`.

##### `ViewPicker.button()`

The button in front of the line: VIEW and the open view's name (a dot when the layout changed since).

Returns `HTMLElement`.

##### `ViewPicker.isOpen()`

Whether it is open.

Returns `boolean`.

##### `ViewPicker.open(anchor)`

Opens the picker under an anchor (the VIEW button).

| Parameter | Type | Meaning |
|---|---|---|
| `anchor` | `Element` |  |

Returns `Promise&lt;void&gt;`.

##### `ViewPicker.close()`

Closes it.

Returns `void`.

### drishti_client-rows.js

#### class `ClientRowModel`

The client-side row model.

##### `new ClientRowModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{columns: import('./drishti_columns.js').ColumnModel, rows: Object[], getRowId: function(Object, number): string, clientAggregation: boolean, treeData: boolean, getDataPath: function(Object): string[], groupDefaultExpanded: number}` | clientAggregation false: no group figure is computed here, every one is left for the server (the console's policy); treeData: the rows make a tree by their paths (drishti_tree-data.js); groupDefaultExpanded: open groups and tree nodes down to this level |

##### `ClientRowModel.setRows(rows)`

Replaces every row.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `void`.

##### `ClientRowModel.changesOf(before, after)`

A row's changed cells: column id to the old and new value and the way a number moved (for a cell's flash).

| Parameter | Type | Meaning |
|---|---|---|
| `before` | `Object` |  |
| `after` | `Object` |  |

Returns `Object&lt;string, {old: *, value: *, dir: ?string}&gt;`.

##### `ClientRowModel.applyTransaction(t)`

Adds, updates (by id) and removes (by id) rows. Updates alone are applied in place: a row whose sort or filter values changed is taken out of the order and merged back where it now belongs (ties keep the rows' order, so the order is stable), and the figures of its groups follow by difference (sums and counts) or from their members (the others); adds and removes refresh the whole view.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `{add: Object[], update: Object[], remove: Array&lt;(Object\|string)&gt;}` |  |

Returns `{added: number, updated: number, removed: number, changes: Array&lt;{id: string, cells: Object}&gt;, staleGroups: string[][]}`.

##### `ClientRowModel.setGroupServerValues(path, values)`

Puts the server's figures of a group in (its non-additive columns: risk measure, ES): they are no longer waiting.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string[]` | the group's members from the top |
| `values` | `Object&lt;string, *&gt;` | column id to the server's figure |

Returns `boolean`: whether the group exists.

##### `ClientRowModel.serverGroupColumns()`

The groups and the columns whose figures the server gives (non-additive, or every one when clientAggregation is off).

Returns `Array&lt;{path: string[], columns: string[]}&gt;`.

##### `ClientRowModel.setSortModel(m)`

Sorts by a sort model.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Array&lt;{colId: string, sort: string}&gt;` |  |

Returns `void`.

##### `ClientRowModel.setFilterModel(m)`

Filters by a filter model (column id to its filter).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object&lt;string, Object&gt;` |  |

Returns `void`.

##### `ClientRowModel.setQuickFilter(q)`

Filters by words across the shown columns.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

##### `ClientRowModel.setGroupBy(colIds)`

Groups rows by columns (outermost first); [] for none.

| Parameter | Type | Meaning |
|---|---|---|
| `colIds` | `string[]` |  |

Returns `void`.

##### `ClientRowModel.setExpanded(path, open)`

Opens or closes a group.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string[]` | its members from the top |
| `[open]` | `boolean` | default: the other state |

Returns `void`.

##### `ClientRowModel.isExpanded(path)`

Whether a group is open.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string[]` |  |

Returns `boolean`.

##### `ClientRowModel.expandToLevel(level)`

Opens every group down to a level (0: all closed; Infinity: all open).

| Parameter | Type | Meaning |
|---|---|---|
| `level` | `number` |  |

Returns `void`.

##### `ClientRowModel.refresh(reason)`

Filters, sorts, groups and flattens again.

| Parameter | Type | Meaning |
|---|---|---|
| `[reason]` | `string` |  |

Returns `void`.

##### `ClientRowModel.rowCount()`

How many rows are displayed (groups and the rows of open groups).

Returns `number`.

##### `ClientRowModel.filteredCount()`

How many data rows pass the filters.

Returns `number`.

##### `ClientRowModel.rowAt(i)`

The row at a display index.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `?DisplayRow`.

##### `ClientRowModel.indexOfId(id)`

The display index of a row id (-1 when it is filtered out or in a closed group).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `number`.

##### `ClientRowModel.getRowById(id)`

A row's data by its id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`.

##### `ClientRowModel.filteredRows()`

The rows passing the filters, in order (for export and selection of all).

Returns `Object[]`.

##### `ClientRowModel.members(colId, limit)`

The distinct members of a column among all rows (for a member filter's list), sorted, blanks last, with counts.

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `[limit=10000]` | `number` |  |

Returns `Array&lt;{value: *, text: string, count: number}&gt;`.

### drishti_server-rows.js

#### class `ServerRowModel`

The server-side row model.

##### `new ServerRowModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{datasource: Datasource, blockSize: number, maxBlocks: number, getRowId: function(Object, number, string[]): string, treeData: boolean, isServerSideGroup: function(Object): boolean, getServerSideGroupKey: function(Object): string, groupDefaultExpanded: number}` | blockSize default 100; maxBlocks default 50 (5,000 rows held); treeData: the server answers a tree one level at a time, isServerSideGroup(row) says a row is a node that opens, getServerSideGroupKey(row) its key at its level (the tree column shows it); groupDefaultExpanded: nodes (or row groups) open down to this level as they load (-1: all; default 0) |

##### `ServerRowModel.setSortModel(m)`

Sorts by a sort model: what is in flight is aborted, the blocks asked again.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Array` |  |

Returns `void`.

##### `ServerRowModel.setFilterModel(m)`

Filters by a filter model: what is in flight is aborted, the blocks asked again.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |

Returns `void`.

##### `ServerRowModel.setQuickFilter(q)`

Filters by words (the server decides where it looks).

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

##### `ServerRowModel.setGrouping(s)`

Sets the row groups, values and pivot the requests carry.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `{rowGroupCols: string[], valueCols: Array, pivotCols: string[], pivotMode: boolean}` |  |

Returns `void`.

##### `ServerRowModel.setExpanded(keys, open)`

Opens or closes a group row (its level loads when it comes into view).

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` | the group's members from the top |
| `[open]` | `boolean` |  |

Returns `void`.

##### `ServerRowModel.expandToLevel(level)`

Opens every group or tree node down to a level as it loads (0: all closed; 99 or Infinity: all), forgetting single opens and closes. A level is asked of the server only when its rows come into view.

| Parameter | Type | Meaning |
|---|---|---|
| `level` | `number` |  |

Returns `void`.

##### `ServerRowModel.refresh(o)`

Drops cached blocks and asks again: every level, or one level and those under it.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{keys: string[], purge: boolean}` | keys: the level; purge default true (forget the row count too) |

Returns `void`.

##### `ServerRowModel.invalidateBlock(keys, block)`

Forgets one block (its rows are asked again when they are in view); the row count is kept.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` | the level's group keys ([] for the top) |
| `block` | `number` |  |

Returns `boolean`: whether the block was held.

##### `ServerRowModel.purge()`

Forgets everything held (blocks, counts, open groups' levels kept open) and aborts what is in flight: the next draw asks again.

Returns `void`.

##### `ServerRowModel.dataChanged(notice)`

A server's "data changed" notice (drishti-data's live feed): {purge: true} forgets everything; {keys} a level (and those under it); {keys, blocks} only those blocks; {rows: [ids]} the blocks holding those rows. The rows on screen are asked again at the next draw.

| Parameter | Type | Meaning |
|---|---|---|
| `notice` | `{purge: boolean, keys: string[], blocks: number[], rows: string[]}` |  |

Returns `string`: what was done: purge, level, blocks, rows or nothing.

##### `ServerRowModel.childKeys(lv, r)`

The keys of the node or group a loaded row opens, or null when it opens nothing (a leaf).

| Parameter | Type | Meaning |
|---|---|---|
| `lv` | `Level` | the row's level |
| `r` | `Object` | the row |

Returns `?string[]`.

##### `ServerRowModel.rowCount()`

How many rows are displayed (an estimate while a level's count is not known).

Returns `number`.

##### `ServerRowModel.rowAt(i)`

The row at a display index: the data when its block is in, else a placeholder ({loading: true}); asks for the block.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `?Object} {kind: 'group'\|'leaf'\|'loading', id, depth, row, keys, expanded, loading`: ; tree data adds tree: true, treeKey (the row's key at its level) and path (a node's keys from the top); a node is a group that is also a row (its id is the row's).

##### `ServerRowModel.ensureRange(first, last)`

Asks for the blocks of a range of display rows (a renderer calls it with the viewport's rows).

| Parameter | Type | Meaning |
|---|---|---|
| `first` | `number` |  |
| `last` | `number` | inclusive |

Returns `Promise&lt;void&gt;`: when those blocks are in (or failed).

##### `ServerRowModel.ensureBlock(levelKey, block)`

Loads one block of a level (once; a block in flight is shared).

| Parameter | Type | Meaning |
|---|---|---|
| `levelKey` | `string` | the level's group keys joined |
| `block` | `number` |  |

Returns `Promise&lt;void&gt;`.

##### `ServerRowModel.cacheStats()`

How many blocks are held, and how many are being asked for.

Returns `{blocks: number, inFlight: number}`.

#### `memoryDatasource(rows, o)`

A data source over rows held in memory (tests, demos, and a page that wants the server-side model's paging over local data): sorts, filters and groups as a server would, with an optional delay. With getDataPath it answers tree data a level at a time, as a server would: a request with treeData and groupKeys [k1..kn] gets the children of that node, each the row whose path ends there (or, for a node no row names, {[keyField]: key}) with treeGroup (it has children), treeKey (its key) and childCount; use isServerSideGroup: (r) =&gt; r.treeGroup and getServerSideGroupKey: (r) =&gt; r.treeKey.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `[o]` | `{delay: number, columns: import('./drishti_columns.js').ColumnModel, getDataPath: function(Object): string[], keyField: string}` |  |

Returns `Datasource & {calls: BlockRequest[]}`.

### drishti_viewport.js

#### `MAX_SCROLL_HEIGHT`

The tallest scrolled height used (px); Firefox's limit is near 17.9 million.

#### `columnAt(offsets, x)`

The first index whose left edge is past x (binary search of the edges, offsets[0] = 0, offsets[n] = the total).

| Parameter | Type | Meaning |
|---|---|---|
| `offsets` | `(Float64Array\|number[])` | n + 1 edges |
| `x` | `number` |  |

Returns `number`: the column holding x.

#### class `Viewport`

The scroll arithmetic of a grid's body.

##### `new Viewport(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{rowHeight: number, height: number, width: number, overscanRows: number, overscanColumns: number, maxScrollHeight: number}` | rowHeight default 28 (the design's densities pass theirs), overscan: rows and columns drawn beyond the view (default 6 and 2) |

##### `Viewport.setExtra(index, px)`

Makes a row taller than the rest by px (a list cell expanded in place); 0 gives it the usual height back. Virtual scrolling stays exact: the rows' tops, the scrolled height and the rows in view all count the extra.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |
| `px` | `number` |  |

Returns `boolean`: whether anything changed.

##### `Viewport.clearExtras()`

Every row has the usual height again.

Returns `boolean`: whether any was taller.

##### `Viewport.extra(index)`

The px a row is taller than the usual height.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |

Returns `number`.

##### `Viewport.heightOf(index)`

The height of a row (px).

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |

Returns `number`.

##### `Viewport.rowTop(index)`

The real top of a row (px from the first row's top).

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |

Returns `number`.

##### `Viewport.indexAt(y)`

The row holding a real offset (px from the first row's top), clamped to the rows.

| Parameter | Type | Meaning |
|---|---|---|
| `y` | `number` |  |

Returns `number`.

##### `Viewport.resize(width, height)`

Sets the size of the view (px).

| Parameter | Type | Meaning |
|---|---|---|
| `width` | `number` |  |
| `height` | `number` |  |

Returns `void`.

##### `Viewport.setRowCount(n)`

Sets how many rows there are.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `void`.

##### `Viewport.contentHeight()`

The real height of every row (px).

Returns `number`.

##### `Viewport.scrollHeight()`

The height the scroller is given (the real one, capped).

Returns `number`.

##### `Viewport.maxScrollTop()`

The largest scroll position.

Returns `number`: px.

##### `Viewport.scrollTo(top, left)`

Scrolls (clamped).

| Parameter | Type | Meaning |
|---|---|---|
| `top` | `number` |  |
| `[left]` | `number` |  |

Returns `void`.

##### `Viewport.rows()`

The rows to draw now: first to last (inclusive, overscan included), and where the first goes (px from the scroller's top).

Returns `{first: number, last: number, offset: number, firstVisible: number, lastVisible: number}`.

##### `Viewport.scrollToRow(index)`

The scrollTop that shows a row (the least scroll that brings it into view; null when it is in view already).

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |

Returns `?number`.

##### `Viewport.columns(offsets, pinnedWidth)`

The middle columns to draw for the scroll position, given their edges (ColumnModel.layout().centerOffsets) and the room the pinned columns take.

| Parameter | Type | Meaning |
|---|---|---|
| `offsets` | `(Float64Array\|number[])` |  |
| `[pinnedWidth=0]` | `number` |  |

Returns `{first: number, last: number}`: inclusive; last &lt; first when there are none.

### drishti_selection.js

#### class `SelectionModel`

Rows and cell ranges selected.

##### `new SelectionModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{mode: ('single'\|'multiple'\|'none')}` | row selection mode (default multiple) |

##### `SelectionModel.clickRow(index, idAt, mods)`

A click on a row: alone it selects only that row; ctrl toggles it; shift selects the run from the anchor.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` | the display index |
| `idAt` | `function(number): ?string` | the id of a display index (null for a group or a placeholder) |
| `[mods]` | `{ctrl: boolean, shift: boolean}` |  |

Returns `void`.

##### `SelectionModel.selectAll(ids)`

Selects every given id (the filtered rows'), or clears.

| Parameter | Type | Meaning |
|---|---|---|
| `[ids]` | `Iterable&lt;string&gt;` | none: clear |

Returns `void`.

##### `SelectionModel.isSelected(id)`

Whether a row is selected.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

##### `SelectionModel.selectedIds()`

The selected ids, in the order they were selected.

Returns `string[]`.

##### `SelectionModel.startRange(row, col, mods)`

Starts a cell range at a cell (ctrl: as another range, else replacing).

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `number` |  |
| `col` | `number` |  |
| `[mods]` | `{ctrl: boolean}` |  |

Returns `void`.

##### `SelectionModel.extendRange(row, col)`

Stretches the last range from its anchor to a cell (a drag, or Shift+click, or Shift+arrows).

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `number` |  |
| `col` | `number` |  |

Returns `void`.

##### `SelectionModel.clearRanges()`

Forgets every range.

Returns `void`.

##### `SelectionModel.inRange(row, col)`

Whether a cell is in a range.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `number` |  |
| `col` | `number` |  |

Returns `boolean`.

#### `rangeStats(ranges, valueAt, columnAt)`

The figures of the selected cells for the status line: how many cells, how many numbers, and their sum, average, min and max. When a number comes from a non-additive column (risk measure, ES, a ratio) the sum and average are not given (null) and `warning` says why, in words.

| Parameter | Type | Meaning |
|---|---|---|
| `ranges` | `CellRange[]` |  |
| `valueAt` | `function(number, number): *` | the raw value at (display row, shown column) |
| `columnAt` | `function(number): {header: string, additive: boolean}` | the shown column at an index |

Returns `{cells: number, count: number, sum: ?number, avg: ?number, min: ?number, max: ?number, nonAdditive: string[], warning: ?string}`.

#### `toTsv(grid)`

Cells as TSV, Excel's paste format: rows by line, cells by tab; a cell with a tab, a line break or a quote is quoted ("" for a quote).

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Array&lt;Array&lt;*&gt;&gt;` | rows of cells (already the text to copy) |

Returns `string`.

#### `rangeCells(ranges, textAt, o)`

The cells of the ranges as rows of text (each range's rows under the previous), for a copy.

| Parameter | Type | Meaning |
|---|---|---|
| `ranges` | `CellRange[]` |  |
| `textAt` | `function(number, number): string` | the copied text at (display row, shown column): raw by default for numbers |
| `[o]` | `{headers: function(number): string}` | headers: a first line of the columns' headings |

Returns `Array&lt;Array&lt;string&gt;&gt;`.

### drishti_export.js

#### `crc32(b)`

CRC-32 of bytes (the zip's checksum).

| Parameter | Type | Meaning |
|---|---|---|
| `b` | `Uint8Array` |  |

Returns `number`.

#### `zipStore(files)`

A zip archive of files, stored (no compression).

| Parameter | Type | Meaning |
|---|---|---|
| `files` | `Array&lt;{name: string, data: (Uint8Array\|string)}&gt;` |  |

Returns `Uint8Array`.

#### `excelFormat(c)`

A column's Excel number format: from its named format (decimals, grouping, a sign always, a percentage), or its options.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `{type: string, format: *}` |  |

Returns `?string`: null: General.

#### `toXlsx(t, o)`

The table as an Excel workbook (.xlsx bytes).

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `ExportTable` |  |
| `[o]` | `{sheetName: string, title: string}` | sheetName default "Data" |

Returns `Uint8Array`.

```js
const bytes = toXlsx(table); new Blob([bytes], {type: XLSX_TYPE})
```

#### `XLSX_TYPE`

The media type of an .xlsx file.

### drishti_keyboard.js

#### class `GridNavigator`

The focused cell and the keys' meaning.

##### `new GridNavigator(grid)`

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `{rowCount: function(): number, columnCount: function(): number, pageSize: function(): number, isGroup: function(number): boolean, isExpanded: function(number): boolean, explain: boolean}` |  |

##### `GridNavigator.setFocus(row, col)`

Puts the focus on a cell (clamped), or nowhere (null).

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `?number` |  |
| `[col]` | `number` |  |

Returns `?{row: number, col: number}`.

##### `GridNavigator.handleKey(e)`

What a key does.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `{key: string, ctrlKey: boolean, metaKey: boolean, shiftKey: boolean, altKey: boolean}` |  |

Returns `KeyResult`.

##### `static GridNavigator.help()`

The keys as words for a help line ("Arrows: move · Shift+Arrows: select a range · ..."), the same in every layout.

Returns `Array&lt;{keys: string, does: string}&gt;`.

#### `keyLabel(e)`

The name of a key press as the help line writes it (drishti-core's keyName).

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `KeyboardEvent` |  |

Returns `string`.

### drishti_grid.js

#### class `GridModel`

The grid model.

##### `new GridModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `GridOptions` |  |

##### `GridModel.rowCount()`

How many rows are shown (groups and pivot rows included).

Returns `number`.

##### `GridModel.rowAt(i)`

The row at a display index: a leaf or group of the row model, or a pivot entry ({kind: 'pivot', entry}).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `?Object`.

##### `GridModel.shownColumns()`

The shown columns: in grid mode the visible columns (pinned first); in pivot mode the row heading column, then the pivot's result columns (one per column member, total and value).

Returns `Object[]`.

##### `GridModel.cellValue(r, c)`

A cell's raw value (a group's figure; a pivot cell's figure).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` | display row |
| `c` | `number` | shown column |

Returns `*`.

##### `GridModel.cellText(r, c)`

A cell's text as shown (formatted; a group's first cell its member and count; a pending figure "…").

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `string`.

##### `GridModel.setSortModel(model)`

Sorts by a sort model.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Array&lt;{colId: string, sort: string}&gt;` |  |

Returns `void`.

##### `GridModel.allowed(what, list, idOf)`

What a restricted column is refused: the entries of a sort, filter or group request that name one are dropped, and one `refused` event says so in words ({what, columns, words}); a call that names nothing restricted passes unchanged.

| Parameter | Type | Meaning |
|---|---|---|
| `what` | `('sort'\|'filter'\|'group')` |  |
| `list` | `Array` | the request's entries |
| `idOf` | `function(*): string` | the entry's column id |

Returns `Array`: the entries left.

##### `GridModel.refuse(what, cols)`

A restricted column asked to sort, filter or group: refused, in words, on the `refused` event (the view says it).

| Parameter | Type | Meaning |
|---|---|---|
| `what` | `('sort'\|'filter'\|'group')` |  |
| `cols` | `Object\|Object[]` | the normalized column or columns |

Returns `void`.

##### `GridModel.toggleSort(colId, multi)`

A header click: none, ascending, descending (Shift: adds to the sort).

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `[multi]` | `boolean` |  |

Returns `Array&lt;{colId: string, sort: string}&gt;`: the new model.

##### `GridModel.setFilterModel(model)`

Filters by a filter model.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object&lt;string, Object&gt;` |  |

Returns `void`.

##### `GridModel.setQuickFilter(q)`

Filters by words across the shown columns.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

##### `GridModel.followFilters(bus, o)`

Follows a filter bar (drishti-inputs) or any page part that emits the filter model on a bus under the topic 'ui.filter.&lt;channel&gt;': each payload's filters on this grid's columns (by id or field) become its filter model, and its quick filter the grid's; filters on fields this grid has not are left out.

| Parameter | Type | Meaning |
|---|---|---|
| `bus` | `EventBus` | drishti-core's bus (the page's shared bus, or the filter bar's) |
| `[o]` | `{channel: string, source: string}` | channel default 'default' (the filter channel's name, not the topic); source: follow only the bar of this id |

Returns `function(): void`: stops following.

##### `GridModel.setRowGroups(colIds)`

Groups rows (grid mode).

| Parameter | Type | Meaning |
|---|---|---|
| `colIds` | `string[]` |  |

Returns `void`.

##### `GridModel.toggleRow(r, open)`

Opens or closes the group at a display row (a row group or a pivot row).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `[open]` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

##### `GridModel.idAt(r)`

The id of a display row: a leaf's id, a pivot row's (pivot:&lt;kind&gt;:&lt;key&gt;, so the rows of a pivot may be selected too); null for a group, a pivot's heading line or a placeholder.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |

Returns `?string`.

##### `GridModel.detailEnabled()`

Whether the grid has master-detail rows (GridOptions.detail).

Returns `boolean`.

##### `GridModel.key(e)`

A key press on the grid: moves the focus, changes the selection and runs the action the layout needs no part in layout does (copy text to the clipboard, start an edit, show an Explain).

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `KeyboardEvent` |  |

Returns `{handled: boolean, action: ?string, focus: ?Object, copy: ?string}`.

##### `GridModel.selectAll()`

Selects every row that passes the filters (client-side), or clears.

Returns `void`.

##### `GridModel.copy(o)`

The selected cells as TSV (the ranges, else the focused cell): numbers raw, so Excel reads them as numbers.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{headers: boolean}` |  |

Returns `string`.

##### `GridModel.rangeStats()`

The figures of the selected range for the status line (count, sum, average, min, max; a non-additive column warns instead of summing).

Returns `Object`.

##### `GridModel.cellContext(r, c)`

A cell's context for Explain: the row (or a pivot cell's coordinates), the column or measure, the value, and whether the figure is additive.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `?Object`.

##### `GridModel.explain(r, c)`

Explains a cell through the grid's Explain hook (rejects when the grid has none).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `Promise&lt;*&gt;`.

##### `GridModel.on(name, fn)`

Listens to a typed event (GRID_EVENTS) or to changed.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object, string): void` |  |

Returns `function(): void`: stops listening.

##### `GridModel.setEventTarget(el)`

The element the grid's events are dispatched on as DOM CustomEvents (drishti:cell-clicked ...): the web component's host.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `?EventTarget` |  |

Returns `void`.

##### `GridModel.cellClicked(r, c, mods)`

A click on a cell (a layout calls it): focus, the range, the row's selection, and cellClicked.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `[mods]` | `{ctrl: boolean, shift: boolean}` |  |

Returns `void`.

##### `GridModel.cellDoubleClicked(r, c)`

A double click on a cell: cellDoubleClicked (a layout starts an edit or opens a group).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `void`.

##### `GridModel.setCellValue(r, c, value)`

An edit: a leaf's value of an editable column set, validated, as an edit transaction (rows updated by id, cellValueChanged and editTransaction told, kept for undo); the write-back hook, when there is one, hears it.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `value` | `*` |  |

Returns `boolean`: whether the value was set (false: the cell may not be edited, or the value is not valid).

##### `GridModel.applyTransaction(tx)`

Adds, updates and removes rows by id now (rows in the page); rowDataUpdated tells what changed.

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{add: Object[], update: Object[], remove: string[]}` |  |

Returns `{added: number, updated: number, removed: number, changes: Array}`.

##### `GridModel.applyTransactionAsync(tx)`

Queues a transaction with the others of the next few milliseconds (a live feed's thousands of updates a second, one refresh).

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{add: Object[], update: Object[], remove: string[]}` |  |

Returns `Promise&lt;Object&gt;`: the batch's result.

##### `GridModel.flushTransactions()`

Applies the queued transactions now.

Returns `?Object`.

##### `GridModel.flashOf(rowId, colId)`

A cell's flash after a live change: up, down or null.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `colId` | `string` |  |

Returns `?string`.

##### `GridModel.connectLive(feed)`

Connects a live feed (drishti_live.js: Server-Sent Events, a WebSocket, or drishti-data's live sources).

| Parameter | Type | Meaning |
|---|---|---|
| `feed` | `{subscribe: function(function(Object): void): function(): void}` |  |

Returns `function(): void`: disconnects.

#### `createGridModel(o)`

A new grid model.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `GridOptions` |  |

Returns `GridModel`.

```js
const g = createGridModel({columns: [{field: 'DESK'}, {field: 'PNL', type: 'number', format: 'amount0'}], rows: data});
```

### drishti_grid-model-base.js

#### `LAYOUTS`

The layouts a grid is drawn in (the visual shell; the model is the same).

#### `DENSITIES`

The densities, with their row heights in px.

#### `placeGrandRow(answer, where)`

Puts a pivot answer's grand total row where a view asks (its pivotOptions' grandTotalRow): 'top', 'bottom', or 'none' (left out); anything else keeps the answer's own place (with the subtotals: below them at the bottom, above them at the top).

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `?Object` | a pivot answer (its rows changed in place) |
| `[where]` | `('top'\|'bottom'\|'none')` |  |

Returns `void`.

#### class `GridModelBase`

The pivot, the export and the kept state of a grid model; GridModel adds the rest (rows, columns, selection, keys, editing).

##### `GridModelBase.setPivotMode(on)`

Turns pivot mode on or off; on, the wells' view is computed (or asked).

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

##### `GridModelBase.setPivotOptions(extra)`

Sets the view's other parts (sort per level, top N, subtotals above or below, value filters, source, provider options).

| Parameter | Type | Meaning |
|---|---|---|
| `extra` | `Object` |  |

Returns `Promise&lt;void&gt;`.

##### `GridModelBase.pivotView()`

The pivot view now: the wells, the grid's member filters, the open state and the options.

Returns `Object`.

##### `GridModelBase.runPivot()`

Computes the pivot: in the browser for client-side rows (the non-additive measures then asked of the server, when serverPivot is given), else asked of the server. A value filter is applied either way.

Returns `Promise&lt;void&gt;`.

##### `GridModelBase.showAnswer(answer, o)`

Shows a pivot answer the host fetched itself (a progressive answer's first, approximate one; a live patch; an answer a page holds), in the server's PivotAnswer shape. A request in flight is left alone when `o.keepAsking` (a progressive answer's exact one follows). With `o.patched` only figures moved: they flash, the open state and the columns stay.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `Object` |  |
| `[o]` | `{patched: boolean, keepAsking: boolean}` |  |

Returns `void`.

##### `GridModelBase.setOpenState(view)`

Sets the pivot's open state from a view (its expanded nodes and expandTo), without computing: a saved view given back.

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `{expanded: Array, expandTo: Object}` |  |

Returns `void`.

##### `GridModelBase.togglePivotNode(axis, path, open)`

Opens or closes a pivot row or column group, and computes again.

| Parameter | Type | Meaning |
|---|---|---|
| `axis` | `('rows'\|'columns')` |  |
| `path` | `Array&lt;Array&lt;string&gt;&gt;` | the node's (dimension, value) pairs |
| `[open]` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

##### `GridModelBase.expandPivotTo(axis, level)`

Opens every pivot node of an axis to a level.

| Parameter | Type | Meaning |
|---|---|---|
| `axis` | `('rows'\|'columns')` |  |
| `level` | `number` |  |

Returns `Promise&lt;void&gt;`.

##### `GridModelBase.dataChanged(notice)`

A server's "data changed" notice: server-side rows are asked again (all, a level, blocks, or the blocks holding some rows); a server pivot is computed again.

| Parameter | Type | Meaning |
|---|---|---|
| `notice` | `{purge: boolean, keys: string[], blocks: number[], rows: string[]}` |  |

Returns `string`: what was done.

##### `GridModelBase.applyPivotUpdates(pairs)`

Changes the local pivot's figures for changed rows by difference (false: compute it again).

| Parameter | Type | Meaning |
|---|---|---|
| `pairs` | `Array&lt;{old: Object, value: Object}&gt;` |  |

Returns `boolean`.

##### `GridModelBase.refreshServerMeasures()`

Asks the server again for the pivot's non-additive measures (every cell), and puts the figures in.

Returns `Promise&lt;number&gt;`: how many figures came in.

##### `GridModelBase.toTable()`

The grid as shown, as a table to export: shown columns; in grid mode every filtered row (or the groups and their rows), in pivot mode the pivot's rows, with outline levels.

Returns `import('./drishti_export.js').ExportTable`.

##### `GridModelBase.exportCsv(o)`

CSV text of the grid as shown.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{formatted: boolean}` |  |

Returns `string`.

##### `GridModelBase.exportXlsx(o)`

An Excel workbook of the grid as shown.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{sheetName: string}` |  |

Returns `Uint8Array`.

##### `GridModelBase.setDensity(d)`

Sets the density (the row height follows).

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `('comfortable'\|'compact'\|'terminal')` |  |

Returns `void`.

##### `GridModelBase.setLayout(l)`

Sets the layout's name (the shell draws it; nothing in the model changes).

| Parameter | Type | Meaning |
|---|---|---|
| `l` | `('wells'\|'panel'\|'terminal')` |  |

Returns `void`.

##### `GridModelBase.getState()`

Everything a person set, to keep with a view or a link: columns, sort, filters, wells, pivot mode and open state, layout, density.

Returns `Object`.

##### `GridModelBase.setState(s)`

Gives back a kept state.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `Object` |  |

Returns `Promise&lt;void&gt;`.

##### `GridModelBase.headWidth()`

The pivot's row-header column wide enough for its labels (indented by depth), 220 px at least and 460 at most: full row labels (POS-BOOK-RATES-3~CORP-BOND-ALLY-4.25-2031), a longer one ends with … and its full path in its tooltip.

Returns `number`: px.

### drishti_grid-live.js

#### `GRID_EVENTS`

Every event a grid emits, by name.

#### `domEventName(name)`

The DOM name of a grid event: "drishti:" and the name in kebab case (cellClicked: drishti:cell-clicked).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

#### class `GridLive`

The live side of a grid model: its events, transactions, batching, flashes, the feed and the server's totals.

##### `new GridLive(grid, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` | the GridModel |
| `[o]` | `{asyncWaitMs: number, flashMs: number, serverDebounceMs: number, now: function(): number}` | asyncWaitMs default 50; flashMs default 1000 (how long a change is a flash); serverDebounceMs default 250 (updates gathered before the server is asked again) |

##### `GridLive.emit(name, detail)`

Emits a typed event on the bus and, when there is one, on the grid's element.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of GRID_EVENTS |
| `[detail]` | `Object` |  |

Returns `void`.

##### `GridLive.apply(tx)`

Applies a transaction now and tells everyone (rowDataUpdated, with every changed cell).

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{add: Object[], update: Object[], remove: string[]}` |  |

Returns `{added: number, updated: number, removed: number, changes: RowChange[]}`.

##### `GridLive.applyAsync(tx)`

Queues a transaction to apply with the others that arrive within asyncWaitMs (one refresh for many updates; a row's last update wins; adds and removes keep their order).

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{add: Object[], update: Object[], remove: string[]}` |  |

Returns `Promise&lt;Object&gt;`: the batch's result, when applied.

##### `GridLive.flush()`

Applies the queued transactions now as one.

Returns `?Object`: the batch's result (null when nothing was queued).

##### `GridLive.flashOf(rowId, colId)`

A cell's flash: up or down while the change is younger than flashMs, else null.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `colId` | `string` |  |

Returns `?string`.

##### `GridLive.askServer()`

Asks the server now for the non-additive figures that went stale (group totals through serverGroupTotals; a pivot's through serverPivot).

Returns `Promise&lt;void&gt;`.

##### `GridLive.connect(feed)`

Connects a live feed (drishti_live.js): transactions are batched into the rows in the page, dataChanged notices refresh server-side rows, a rows message replaces every row.

| Parameter | Type | Meaning |
|---|---|---|
| `feed` | `{subscribe: function(function(Object): void): function(): void}` |  |

Returns `function(): void`: disconnects.

### drishti_grid-edit.js

#### `EDITORS`

The editors a column may name; a column without one gets its type's. 'code' is a formula: drishti-inputs' one-line CodeEditor (the column's codeMode, default Rachana, and its complete hook) when that library is on the page, else text.

#### `editorOf(col)`

A column's editor: its editor, else checkbox for a boolean, date for a date, number for a number, select when it has options, text.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` | a normalized column |

Returns `string`.

#### `parseCellText(col, text, o)`

Text read as a column's value: {value} or {error} in words.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` |  |
| `text` | `string` |  |
| `[o]` | `{locale: string}` |  |

Returns `{value: *, error: ?string}`.

#### `validateCell(col, v, row)`

A value's problem in words for a column, or null: required, min, max, maxLength, options, and the column's validate(value, row) (which answers a message, true or null for fine, false for "is not valid").

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` |  |
| `v` | `*` |  |
| `row` | `Object` | the row as it would be |

Returns `?string`.

#### `parseTsv(text)`

Tab-separated text (what Excel and the grid copy) as rows of cells: quoted cells may hold tabs, new lines and doubled quotes; a final line break is not an empty row.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string[][]`.

#### class `GridEditing`

The editing of a grid model: what may change, transactions, undo and redo, paste, write-back and four eyes.

##### `new GridEditing(grid, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` | the GridModel |
| `[o]` | `{writeBack: function(EditTransaction): Promise&lt;{status: string, proposalId: string, message: string}&gt;, fourEyes: boolean, locale: string, undoLimit: number}` | writeBack: the server hears each transaction (applied, refused, or proposed); fourEyes: every transaction is a proposal until resolveProposal; undoLimit default 100 |

##### `GridEditing.setMark(rowId, colId, mark, note)`

A cell's mark and its words (a live edit's states); a cell with a pending mark is not edited again until it is cleared.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `colId` | `string` |  |
| `mark` | `?string` | sending, queued, held, applied, staged, invalid (null clears) |
| `[note]` | `string` |  |

Returns `void`.

##### `GridEditing.noteOf(rowId, colId)`

A cell's words for its mark, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `colId` | `string` |  |

Returns `?string`.

##### `GridEditing.canEdit(r, c)`

Whether a shown cell may be edited.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `boolean`.

##### `GridEditing.markOf(rowId, colId)`

A cell's mark: edited (changed here), proposed (waiting for a second person), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `colId` | `string` |  |

Returns `?string`.

##### `GridEditing.plan(cells)`

The edits of shown cells as a transaction's cells, validated: {edits, problems}.

| Parameter | Type | Meaning |
|---|---|---|
| `cells` | `Array&lt;{r: number, c: number, value: *}&gt;` |  |

Returns `{edits: CellEdit[], problems: Array&lt;{r: number, c: number, message: string}&gt;}`.

##### `GridEditing.commit(cells, source)`

Applies cell edits as one transaction (validated first: any problem refuses them all), tells the write-back hook.

| Parameter | Type | Meaning |
|---|---|---|
| `cells` | `Array&lt;{r: number, c: number, value: *}&gt;` |  |
| `[source='edit']` | `string` |  |

Returns `Promise&lt;EditTransaction&gt;`: rejects with .problems when a cell is not valid, or the server's refusal.

##### `GridEditing.apply(edits, source)`

Applies prepared edits (by row and column id) as one transaction.

| Parameter | Type | Meaning |
|---|---|---|
| `edits` | `CellEdit[]` |  |
| `source` | `string` |  |

Returns `Promise&lt;EditTransaction&gt;`.

##### `GridEditing.undo()`

Takes the last transaction back (a new transaction, source undo).

Returns `Promise&lt;?EditTransaction&gt;`.

##### `GridEditing.redo()`

Does the last undone transaction again.

Returns `Promise&lt;?EditTransaction&gt;`.

##### `GridEditing.history()`

Whether there is something to undo and to redo.

Returns `{undo: number, redo: number}`.

##### `GridEditing.resolveProposal(proposalId, decision)`

A four-eyes proposal decided: approved keeps the values (marked edited), rejected puts the old ones back.

| Parameter | Type | Meaning |
|---|---|---|
| `proposalId` | `string` |  |
| `decision` | `('approved'\|'rejected')` |  |

Returns `boolean`: whether there was such a proposal.

##### `GridEditing.paste(text, at)`

Pasted text (tab-separated) from a cell down and right; one value over a larger range fills it. Cells that cannot be edited are skipped; values that do not read or are not valid are left out and listed. One transaction.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `at` | `{r: number, c: number, r2: number, c2: number}` | the focus or the range (r2, c2: its far corner) |

Returns `Promise&lt;{transaction: ?EditTransaction, pasted: number, skipped: number, problems: Array&lt;{r: number, c: number, message: string}&gt;}&gt;`.

##### `GridEditing.clear(range)`

Empties the editable cells of a range (Delete); a required cell is left as it is and listed.

| Parameter | Type | Meaning |
|---|---|---|
| `range` | `{r1: number, c1: number, r2: number, c2: number}` |  |

Returns `Promise&lt;{transaction: ?EditTransaction, problems: Array}&gt;`.

### drishti_grid-editors.js

#### class `CellEditor`

The floating cell editor of a drawn grid.

##### `new CellEditor(view)`

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the Grid (drishti_grid-view.js) |

##### `CellEditor.isActive()`

Whether a cell is being edited.

Returns `boolean`.

##### `CellEditor.start(r, c, o)`

Starts editing a cell (when it may be edited); a checkbox turns at once.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `[o]` | `{initial: string}` | initial: a typed character that replaces the value |

Returns `boolean`: whether editing started (or the checkbox turned).

##### `CellEditor.place()`

Puts the editor over its cell again (after the rows were drawn or scrolled); hidden while the cell is out of view.

Returns `void`.

##### `CellEditor.commit(move, leaving)`

Saves the editor's value (validated; a problem keeps the editor open) and moves the focus.

| Parameter | Type | Meaning |
|---|---|---|
| `move` | `?{dr: number, dc: number}` | where the focus goes after (null: it stays) |
| `[leaving]` | `boolean` | the focus left: a value that is not valid is given up, not kept open |

Returns `Promise&lt;boolean&gt;`: whether it was saved.

##### `CellEditor.nextEditable(r, c, dc)`

The next cell after (r, c) that may be edited, going right (dc 1) or left (dc -1) and on to the next or the previous row; null when none.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `dc` | `number` |  |

Returns `?{r: number, c: number}`.

##### `CellEditor.cancel()`

Leaves the cell as it was.

Returns `void`.

### drishti_live.js

#### `manualFeed()`

A feed a page pushes by hand (tests, a page that already has its own connection): push(message) sends one.

Returns `LiveFeed & {push: function(LiveMessage): void}`.

### drishti_live-model.js

#### `ROW_KEY`

The grid row's key and version properties (the record's own fields keep their names).

#### `ROW_VERSION`

The grid row's version property.

#### `WINDOW_ROWS`

The most rows the page window names at once (the server's page is 5,000); a set larger than the grid holds is windowed.

#### `gridRow(r)`

A server row as the grid's row: the record's fields, its key and its version.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `{id: string, version: number, doc: Object}` |  |

Returns `Object`.

#### `gridColumns(spec)`

The declaration's columns as the grid's: the key pinned, a status drawn by its value, a list joined, the subtotal columns summed in groups.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | the declaration as GET /live describes it |

Returns `Object[]`.

#### class `LiveRows`

The rows a set holds, by key and version.

##### `new LiveRows()`

An empty set of rows.

##### `LiveRows.load(rows, total, seq)`

Holds exactly these rows (a snapshot or a resync).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` | server rows |
| `[total]` | `number` | the set's size |
| `[seq]` | `number` |  |

Returns `Object[]`: the grid rows.

##### `LiveRows.merge(ev, paged)`

Merges one rows event: an upsert replaces a row only when its version is newer (a row not held is added), a remove drops it.

| Parameter | Type | Meaning |
|---|---|---|
| `ev` | `{upserts: Object[], removes: string[], top: string[], total: number, seq: number}` |  |
| `[paged]` | `boolean` | the viewer holds only a window of the set: rows it does not hold are not added, unless the server lists them in {@code top} (new or changed in a newest-first order while the page starts at the first row: they go on top) |

Returns `{add: Object[], update: Object[], remove: string[], stale: number}`: the grid's transaction.

#### `windowIds(shown, first, last, paged)`

The ids a stream's window names: the rows in view and a margin, in the order shown; null (the viewer holds every row) when the set fits.

| Parameter | Type | Meaning |
|---|---|---|
| `shown` | `string[]` | the ids in display order |
| `first` | `number` | the first visible index |
| `last` | `number` | the last visible index |
| `paged` | `boolean` | whether the viewer holds less than the set |

Returns `?string[]`.

#### `editItems(record, values, fields)`

What a record panel's edit changes: the fields whose value differs from the record, as the edit API names them.

| Parameter | Type | Meaning |
|---|---|---|
| `record` | `Object` | the record's document |
| `values` | `Object` | the form's values, by declaration field id |
| `fields` | `Object[]` | the declaration's editable fields ({id, bind}) |

Returns `Array&lt;{field: string, from: *, to: *}&gt;`.

#### `editSchema(spec, record)`

A form schema (drishti-inputs) from the declaration's editable fields: a number, a book code with its pattern, an enum, a reason. A field the server did not send (read-only for this person: the server leaves "fields" out) is not drawn.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `record` | `Object` | the record's document |

Returns `{schema: Object, value: Object}`.

#### `pivotLayout(spec, o)`

The Pivot's view for the same set: its kind as the source, the filters as members, the groups as rows and the numeric columns summed.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `[o]` | `{groupBy?: string[], filters?: Object&lt;string, string[]&gt;, values?: string[]}` |  |

Returns `{source: string, view: Object}`.

#### `pivotHref(layout, live)`

The address of the Pivot for a layout: the kind, the layout and live refresh when the kind is live. The empty string when the host has configured no pivot page (configure({ endpoints: { pivotPage } })).

| Parameter | Type | Meaning |
|---|---|---|
| `layout` | `{source: string, view: Object}` |  |
| `live` | `boolean` |  |

Returns `string`.

#### `linkFor(link, row)`

A link of the declaration for a row: {FIELD} replaced by the row's value, encoded.

| Parameter | Type | Meaning |
|---|---|---|
| `link` | `{label: string, href: string}` |  |
| `row` | `Object` |  |

Returns `{label: string, href: string}`.

#### `maskedPaths(doc, base)`

The paths of a record whose value is the mask (shown as masked, never copied).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `*` |  |
| `[base]` | `string` |  |

Returns `string[]`.

#### `changedFields(then, now)`

What differs between the record as the panel opened it and now: the fields whose value changed.

| Parameter | Type | Meaning |
|---|---|---|
| `then` | `Object` |  |
| `now` | `Object` |  |

Returns `string[]`.

#### `httpLiveApi(o)`

The one way a page reaches a live set on the server (the console's /api/live): methods answer promises of JSON and reject with an Error that carries the server's code, status and words.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{base?: string, changesUrl?: string, id: string, fetch?: Function}` | base: the live-set API (default: the configured endpoint `live`); changesUrl: the change history (default: the endpoint `changes`). With none the calls reject and say which is missing. |

Returns `{rows: Function, row: Function, edit: Function, window: Function, history: Function, mine: Function}`.

#### `inferType(rows, field)`

A column's type from the values it holds: number when every value present is a number, date for ISO dates, else text.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `field` | `string` |  |

Returns `string`.

#### `digValue(row, field)`

The value at a dotted field of a row: the row's own property of that name first (a flat record), else the nested one.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` |  |
| `field` | `string` |  |

Returns `*`.

#### `staticSpec(o)`

The declaration of a static set (a result without a record key): its columns as given or from the first rows' fields (a field starting with an underscore is not a column), never editable, no kind (so no Pivot), no history.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{rows: Object[], columns?: Array&lt;string\|{field: string, label?: string, type?: string}&gt;, title?: string, id?: string, links?: Array&lt;{label: string, href: string}&gt;}` |  |

Returns `Object`.

#### `staticApi(rows, keyField)`

The api of a static set: its rows as given (kept in their order), the row's JSON for the panel, no edits, no history.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `[keyField]` | `string` | the field that names a row (else its place, from 1): a page that feeds changes to the grid names the rows it changes by it |

Returns `{rows: Function, row: Function, edit: Function, window: Function, history: Function, mine: Function}`.

### drishti_live-panel.js

#### `stateWords(state, needed)`

The words of a change's state, as a reader would say them.

| Parameter | Type | Meaning |
|---|---|---|
| `state` | `string` | awaiting, queued, applying, applied, refused ... |
| `[needed]` | `number` | the approvals asked for |

Returns `string`.

#### `isPending(change)`

Whether a change is still open (the tray lists these).

| Parameter | Type | Meaning |
|---|---|---|
| `change` | `{state: string}` |  |

Returns `boolean`.

#### `itemsText(change)`

One change's items in a line: "PRICE 2.11 → 2.125".

| Parameter | Type | Meaning |
|---|---|---|
| `change` | `{items: Array&lt;{path: string, from: *, to: *}&gt;}` |  |

Returns `string`.

#### class `RecordPanel`

The record panel.

##### `new RecordPanel(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `{spec: Object, api: Object, row: Object, onSaved: function(Object): void, onClose: function(): void, hrefOf: function({kind: string, id: string}): ?string, copy: function(string): Promise&lt;void&gt;}` |  |

##### `RecordPanel.draw()`

Draws the panel's frame and the tab shown.

Returns `void`.

##### `RecordPanel.submit(values)`

Sends the edit on the version the panel opened; the server's answer (applied, queued, waiting for approval) or its refusal (a newer version, no rights) is said in words.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Object` | the form's values, by field id |

Returns `Promise&lt;?Object&gt;`: the server's answer (null when nothing changed).

##### `RecordPanel.copyRaw()`

Copies the record as JSON; a masked field stays the mask (the value was never sent).

Returns `Promise&lt;void&gt;`.

##### `RecordPanel.update(row)`

The grid's row for the record changed (a tick or an edit applied elsewhere).

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` |  |

Returns `void`.

##### `RecordPanel.noteChange()`

Says when the record moved since the panel opened it (its version is not the one the panel read), with Reload.

Returns `void`.

##### `RecordPanel.reload()`

Opens the record again as it is now (an edit made on the older version would be refused).

Returns `void`.

##### `RecordPanel.destroy()`

Takes the panel away.

Returns `void`.

### drishti_live-set.js

#### `LIVE_STATES`

The states the status chip shows.

#### class `LiveSetGrid`

A live result set in a grid.

##### `new LiveSetGrid(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `LiveSetOptions` |  |

##### `LiveSetGrid.start()`

Loads the snapshot, draws the grid and follows the stream.

Returns `Promise&lt;LiveSetGrid&gt;`.

##### `LiveSetGrid.resync()`

Starts again from a fresh snapshot (the server could not keep up, the connection came back, or a person resumed).

Returns `Promise&lt;void&gt;`.

##### `LiveSetGrid.patch(changes)`

Changes fields of rows the page holds (a static set that a page feeds itself: a monitor's ticks): the grid's rows are updated in place and the open record follows.

| Parameter | Type | Meaning |
|---|---|---|
| `changes` | `Array&lt;{id: string, fields: Object}&gt;` | the row's key and the fields that changed |

Returns `number`: how many rows changed.

##### `LiveSetGrid.pause(on)`

Pauses the grid (rows that arrive are not applied) or resumes it from a fresh snapshot.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

##### `LiveSetGrid.sendWindow()`

Tells the server the page this viewer shows: the ids in view and a margin, or all when the viewer holds the whole set.

Returns `Promise&lt;void&gt;`.

##### `LiveSetGrid.group(field)`

Groups the rows by a field (none: ungrouped); the subtotal columns follow the ticks.

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `string` |  |

Returns `void`.

##### `LiveSetGrid.open(row)`

Opens a row's record panel.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` | the grid's row |

Returns `void`.

##### `LiveSetGrid.close()`

Closes the record panel.

Returns `void`.

##### `LiveSetGrid.loadTray()`

The person's changes still open (waiting for an approver, on their way to the source), in the tray.

Returns `Promise&lt;Object[]&gt;`.

##### `LiveSetGrid.filterMembers()`

The filters on the grid as members of the fields they filter (a set filter), for the Pivot.

Returns `Object&lt;string, string[]&gt;`.

##### `LiveSetGrid.pivotAddress()`

The address of the Pivot for the same kind, filters, grouping and numbers; live when the kind is.

Returns `string`.

##### `LiveSetGrid.toPivot()`

Hands over to the Pivot (the navigate option, else the page's address is set).

Returns `void`.

##### `LiveSetGrid.destroy()`

Stops following and takes the grid and the panel away.

Returns `void`.

### drishti_live-edit-model.js

#### `ulid(now, rnd)`

A ULID: 26 characters, a time (48 bits) then randomness (80 bits), sortable by creation.

| Parameter | Type | Meaning |
|---|---|---|
| `[now]` | `number` | milliseconds (default: now) |
| `[rnd]` | `function(): number` | a random number in [0, 1) (default: crypto, else Math.random) |

Returns `string`.

#### `writeSpec(schema)`

What the reader may change, from the table's schema: null when the schema has no `write` (a read-only table: no edit control at all).

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `?Object` | the table's schema document |

Returns `?WriteSpec`.

#### `editorFor(rule)`

The editor a column's rule asks for: number, select, date, checkbox, else text.

| Parameter | Type | Meaning |
|---|---|---|
| `rule` | `{type: string, options: ?Array}` |  |

Returns `string`.

#### `checkRule(name, rule, v)`

One value against one column's rules, in the host's words: null when fine.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | the column |
| `rule` | `{type: string, required: boolean, min: ?number, max: ?number, pattern: ?string, options: ?Array}` |  |
| `v` | `*` |  |

Returns `?string`.

#### `reasonMode(spec, set)`

The reason a change needs: required by the table, or for a rejection in the tray (a decision to reject always says why).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `WriteSpec` |  |
| `set` | `Object` |  |

Returns `('none'\|'optional'\|'required')`.

#### `checkChange(spec, set, reason)`

Every problem of a change before it is sent, by column: the rules of the columns set, and the reason. Nothing is sent when any.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `WriteSpec` |  |
| `set` | `Object` | the columns and their new values |
| `reason` | `?string` |  |

Returns `Object&lt;string, string&gt;`: column to message ('reason' for the reason).

#### `buildChange(spec, row, set, reason, id)`

The change to send for one row: an update by key, on the version the row shows (the tray: "held").

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `WriteSpec` |  |
| `row` | `Object` |  |
| `set` | `Object` |  |
| `reason` | `?string` |  |
| `id` | `string` | the change's ULID (the same for a retry) |

Returns `{id: string, op: string, key: Array, basedOn: *, set: Object, reason?: string}`.

#### `mayEdit(spec, row, column, lockedWhy)`

Which columns of a row the reader may edit now: the write columns, none when the row is read only, never a masked cell.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `WriteSpec` |  |
| `row` | `Object` |  |
| `column` | `string` |  |
| `lockedWhy` | `?string` | the row's lock (403, 405), or null |

Returns `boolean`.

#### `outcome(answer, error)`

What a host's answer or refusal means for the screen.

| Parameter | Type | Meaning |
|---|---|---|
| `answer` | `*` | the write's answer ({change, state, message, version?}) or null |
| `error` | `*` | the DataError (status, error {code, message, fields, current}) or any error |

Returns `{kind: string, message: string, fields: Array&lt;{column: ?string, message: string}&gt;, current: ?{version: *, by: *, at: *}, retry: boolean}`: kind: queued, held, applied (the answer's states), refused, conflict (409), invalid (422), forbidden (403), unsupported (405), gone (404), failed; retry: the same change id may be sent again (the network failed, no answer was seen).

#### `changedWords(current)`

Who changed a row and when, in a sentence: the words of a 409.

| Parameter | Type | Meaning |
|---|---|---|
| `current` | `?{version: *, by: *, at: *}` |  |

Returns `string`.

#### class `PendingChanges`

The state of the changes a reader sent that wait for the table's patch: by row, until a patch names the row (or the row goes).

##### `new PendingChanges()`

Starts with nothing pending.

##### `PendingChanges.idFor(key, basedOn, set, reason)`

The id to send a change with: the one a failed try used when the same change is sent again, else a new one.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `Array` |  |
| `basedOn` | `*` |  |
| `set` | `Object` |  |
| `reason` | `?string` |  |

Returns `string`.

##### `PendingChanges.settled(key, basedOn, set, reason)`

A definitive answer was seen (not a network failure): the signature's id is not reused.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `Array` |  |
| `basedOn` | `*` |  |
| `set` | `Object` |  |
| `reason` | `?string` |  |

Returns `void`.

##### `PendingChanges.mark(rowId, p)`

Marks a row pending.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `p` | `{id: string, state: string, message: string, columns: string[]}` |  |

Returns `void`.

##### `PendingChanges.get(rowId)`

The row's pending change, if any.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |

Returns `?{id: string, state: string, message: string, columns: string[]}`.

##### `PendingChanges.arrived(rowId)`

The row's patch arrived (or the row left): the mark goes.

| Parameter | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |

Returns `boolean`: whether there was a mark.

### drishti_live-edit.js

#### class `LiveEdit`

The live edit of one grid.

##### `new LiveEdit(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | where the status, the reason and the record panel go |
| `o` | `Object` |  |
| `o.spec` | `Object` | the WriteSpec (writeSpec(schema)): required |
| `o.mode` | `('cells'\|'beside')` |  |
| `o.table` | `{write: function(Object): Promise&lt;Object&gt;}` | the live table (write answers {change, state, message}; a refusal rejects with status and error) |
| `o.idOf` | `function(Object): string` | the grid's row id of a row |
| `o.rowOf` | `function(string): ?Object` | the row held for an id |
| `o.drop` | `function(string): void` | takes a row away (it is gone: 404) |
| `[o.label]` | `function(string): string` | a column's label |
| `[o.grid]` | `function(): Object` | the grid (the cells mode's editors; the record panel's selection) |

##### `LiveEdit.column(col)`

Makes a column editable by its write rule (cells mode); other columns are returned as they are.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` | a grid column ({field, header, type, ...}) |

Returns `Object`.

##### `LiveEdit.gridOptions()`

The grid options of the edit: the propose hook and Tab to the next editable cell.

Returns `Object`.

##### `LiveEdit.may(row, column)`

Whether a cell of a row may be edited now: a write column, not masked, the row not read only and no change of its own waiting.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` |  |
| `column` | `string` |  |

Returns `boolean`.

##### `LiveEdit.propose(tx)`

The editing model's hook: a transaction's cells as one change per row, checked, then sent (or staged until the reason is given).

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{edits: Array&lt;{rowId: string, colId: string, field: string, value: *}&gt;}` |  |

Returns `Promise&lt;void&gt;`: rejects when a value breaks a rule.

##### `LiveEdit.send(j, reason)`

Sends one row's change and shows the answer.

| Parameter | Type | Meaning |
|---|---|---|
| `j` | `{rowId: string, set: Object, cols: Object}` |  |
| `reason` | `string` |  |

Returns `Promise&lt;Object&gt;`: the outcome (see outcome()).

##### `LiveEdit.patched(rowIds)`

A patch named rows (changed or gone): their pending marks go, and the panel notices a newer version.

| Parameter | Type | Meaning |
|---|---|---|
| `rowIds` | `string[]` |  |

Returns `void`.

##### `LiveEdit.reset()`

The rows were read again (a gap, a resync): nothing waits for a patch any more.

Returns `void`.

##### `LiveEdit.select(ids)`

The grid's selection changed: beside mode opens the record of the one row selected.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

##### `LiveEdit.destroy()`

Takes the edit down.

Returns `void`.

#### class `LiveNotices`

The live panel's notices: the paused and stale banners from the table's schema, and "N new" when rows arrive while the page is scrolled down.

##### `new LiveNotices(host, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `o` | `Object` |  |
| `o.scroller` | `function(): ?Object` | the element the rows scroll in |

##### `LiveNotices.state(schema)`

Shows the table's state: paused (with the reason) or stale; nothing when it is up.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `?Object` | the table's schema document |

Returns `void`.

##### `LiveNotices.arrived(n, scrolled)`

Rows arrived above the page: counted while the page is scrolled down.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |
| `[scrolled]` | `number` | how far the page was scrolled before the rows arrived (default: now) |

Returns `void`.

##### `LiveNotices.destroy()`

Takes the notices away.

Returns `void`.

### drishti_plain-render.js

#### `renderWindow(grid)`

The window the viewport draws: its rows and columns and every cell's text.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `import('./drishti_grid.js').GridModel` |  |

Returns `{first: number, last: number, columns: Object[], cells: string[][], offset: number}`.

#### `renderText(grid)`

The window as text, a line per row, cells by " \| ", headings first.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `import('./drishti_grid.js').GridModel` |  |

Returns `string`.

#### `renderHtml(grid)`

The window as plain table markup (escaped), with the grid roles a screen reader needs.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `import('./drishti_grid.js').GridModel` |  |

Returns `string`.

### drishti_doc-table.js

#### `docTable(doc, d, hooks)`

A table panel's table (the macro table): plain, or a tree when the data says expand (rows with children, open to that depth).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `d` | `Object` | the panel's data: columns, numeric, rows ({cells, highlight, path, pick, ev, children}), total, more, expand, search |
| `[hooks]` | `DocTableHooks` |  |

Returns `HTMLElement`: div.tbl-wrap holding the table.

#### `docPivotable(doc, panel, hooks)`

A table that offers Pivot (the macro pivotable): the table, and under it the link to the pivot screen on the panel's rows when the data names a pivot source.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `panel` | `{id: string, title: string, data: Object}` |  |
| `[hooks]` | `DocTableHooks` |  |

Returns `(HTMLElement\|HTMLElement[])`: the table, or the table and the Pivot link.

#### `docDrill(doc, panel, hooks)`

A table whose data has levels (the macro drill): one level shows at a time, the breadcrumb above it, a row opens the rows under it. The behaviour is enhanceDocTables'.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `panel` | `{id: string, title: string, data: Object}` | data: columns, numeric, rows (with children and crumb), levels ({title, columns, numeric} per level under the first), total, more, root, search |
| `[hooks]` | `DocTableHooks` |  |

Returns `HTMLElement`: div.drill.

#### `heatBucket(v, lo, hi)`

The heat bucket 0..9 of a figure between the smallest and the largest (5 when the scale is flat), rounded half up as the server rounds.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |
| `lo` | `number` |  |
| `hi` | `number` |  |

Returns `number`.

#### `docPivot(doc, d, hooks)`

The pivot kind's table (the macros pivot and pivot_table): rows by one field, or nested by several (the plain table, which a host's pivot grid may redraw from data-pv-tree), with heat buckets, row totals and the totals row.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `d` | `Object` | the panel's data: by, columns, rows ({label, path, group, cells, values, total}), heat, min, max, totals, more, levels |
| `[hooks]` | `DocTableHooks` |  |

Returns `HTMLElement`.

#### `docPlainTable(doc, headRow, rows, o)`

The plain Data table a chart keeps (nothing is only in the picture): in a details element whose summary is "Data", a table that is never sorted (data-plain). A heading is a string (numeric after the first) or {text, num}; a row's first cell is its row heading (o.rowHeader draws it, e.g. an entity link), every other cell a figure (td.mono.num) or {content, cls} for a cell of another class (cls null: none). A row heading that is a Node is drawn as it is.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `headRow` | `Array&lt;(string\|{text: string, num: boolean})&gt;` |  |
| `rows` | `Array&lt;Array&lt;*&gt;&gt;` |  |
| `[o]` | `{summary: string, details: boolean, rowHeader: function(*, number): (Node\|string\|Array)}` | details false: the div.tbl-wrap alone, without the details and its summary |

Returns `HTMLElement`: details.xchart-data (or div.tbl-wrap).

### drishti_doc-behave.js

#### `pageInfo(total, page, size)`

A pager's state and words: the page kept inside the pages, the rows it shows, "1–25 of 60" or "No rows match".

| Parameter | Type | Meaning |
|---|---|---|
| `total` | `number` | the rows that pass the filter |
| `page` | `number` | the page asked for (0 first) |
| `size` | `number` | rows a page |

Returns `{page: number, pages: number, first: number, last: number, text: string}`: first and last are row indexes (last exclusive).

#### `enhanceDocTables(scope, o)`

Enhances the document tables under a scope (a whole view, or one panel drawn again): tree tables, drills and, with tables on, sorting, filtering and paging on every plain table (not a tree, a drill's table, a pivot or a Data table). Each element once.

| Parameter | Type | Meaning |
|---|---|---|
| `scope` | `(Element\|DocumentFragment\|ShadowRoot)` |  |
| `[o]` | `{tables: boolean, sort: boolean, pageSize: number}` | tables default true (false: no sorting, filter boxes or pages at all); sort default true (false: plain tables are left as drawn, no heading buttons, filter box or pager, for a host whose own table tools take them; trees keep their filter box and drills work); pageSize default 25 |

Returns `void`.

### drishti_doc-console.js

#### `consoleTables(root, options)`

The console's table behaviours on every table.tbl under a root (the document or a ShadowRoot), now and as panels are swapped in.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `(Document\|ShadowRoot)` |  |
| `[options]` | `{scope: string, chart: boolean, openChart: function(HTMLTableElement, {visible: function(): HTMLTableRowElement[], filtered: boolean}, HTMLElement): void, columnFilters: Object, storageKey: string}` | scope: the page for remembered state (default the path); chart: offer Chart any table inside a shadow root too; openChart: opens a table as a chart (none: no chart button); columnFilters: the funnels ({attach, say, close}); storageKey: where the rows per page are remembered |

Returns `{scan: function(Node): void, dispose: function(): void}`.

### drishti_doc-select.js

#### `rowSelection(t, o)`

The selection of a console table, made once per table.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `HTMLTableElement` | a table with data-select |
| `o` | `{rows: function(): HTMLTableRowElement[]}` | rows: the table's body rows (a row filtered out has __out) |

Returns `?{ids: function(): string[], rows: function(): HTMLTableRowElement[], set: function(Iterable&lt;string&gt;): void, clear: function(): void}`.

### drishti_grid-ui.js

#### `VIEW_EVENTS`

The view's own events (the engine's are GRID_EVENTS): dispatched on the element as drishti:&lt;kebab-name&gt; and on the grid's bus.

#### `PHONE_WIDTH`

Below this width (px) the grid is drawn for a phone.

#### `FUNCTION_KEYS`

The terminal layout's function keys, each an action of the view.

#### `CF_TYPES`

The conditional formats a column may take.

#### `headerSpans(labels)`

The heading rows of columns given their labels by level: consecutive columns with the same labels down to a level share one span at that level (a member over its children, the value's name at the foot).

| Parameter | Type | Meaning |
|---|---|---|
| `labels` | `Array&lt;string[]&gt;` | per column, its label at each level (all the same length) |

Returns `Array&lt;HeaderSpan[]&gt;`: per level, the spans in order.

#### `pivotColumnLabels(col, entry, levels)`

A pivot result column's labels by level: its members from the top (a collapsed group "Total" below its name, an open group's total "Total" under the group), "Grand total" at the top for the grand total, the value's name at the foot.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `{kind: string, colKey: string, measure: string}` | a shown pivot column |
| `entry` | `?Object` | its column entry of the answer (path, kind, depth) |
| `levels` | `number` | how many column dimensions the pivot has |

Returns `string[]`: levels + 1 labels.

#### `markGroups(spans, entries)`

Marks the spans that open and close a pivot column group: the span at a level whose members name a group that has children.

| Parameter | Type | Meaning |
|---|---|---|
| `spans` | `Array&lt;HeaderSpan[]&gt;` | headerSpans of the pivot columns |
| `entries` | `Array&lt;?Object&gt;` | per column, its column entry |

Returns `Array&lt;HeaderSpan[]&gt;`: the same spans, with group set where collapsible.

#### `isTotalCell(rowKind, colKind, expandable)`

Whether a figure is a total: a pivot row that is a grand total, a subtotal or a group's own line, a total column, a row group.

| Parameter | Type | Meaning |
|---|---|---|
| `rowKind` | `string` | the row's kind (leaf, group, pivot) or the pivot entry's |
| `colKind` | `?string` | the pivot column's kind (node, total, grand, others) or null |
| `[expandable]` | `boolean` | a pivot row with children |

Returns `boolean`.

#### `nonAdditiveNote(header, text)`

The hover note of a non-additive total: the figure is the server's own for the whole group, never the sum of its parts.

| Parameter | Type | Meaning |
|---|---|---|
| `header` | `string` | the measure's name |
| `text` | `string` | the figure as shown |

Returns `string`.

#### `colourScaleAlpha(v, min, max)`

How strong a colour-scale cell is: 0.08 at the least figure, 0.58 at the most (a line of one figure: the middle).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |
| `min` | `number` |  |
| `max` | `number` |  |

Returns `number`: the share of the colour, 0 to 1.

#### `dataBarWidth(v, maxAbs)`

A data bar's length: the figure's share of the largest magnitude, as a percentage of the cell (at most 92, so the figure stays readable).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |
| `maxAbs` | `number` |  |

Returns `number`: 0 to 92.

#### `cfBackground(rule, v, range)`

The background of a conditionally formatted cell (a CSS background-image; the colours are the theme's tokens), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `rule` | `ConditionalFormat` |  |
| `v` | `*` | the figure |
| `range` | `{min: number, max: number, maxAbs: number}` | the column's figures |

Returns `?string`.

#### `thresholdHit(rule, v)`

Whether a figure meets a threshold rule (op gt, ge, lt, le, eq, between).

| Parameter | Type | Meaning |
|---|---|---|
| `rule` | `ConditionalFormat` |  |
| `v` | `number` |  |

Returns `boolean`.

#### `figureRange(values)`

The least, most and largest magnitude of figures (non-numbers left out); null when there are none.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Array&lt;*&gt;` |  |

Returns `?{min: number, max: number, maxAbs: number}`.

#### `ruleFor(rules, col)`

The rule that formats a column, if any.

| Parameter | Type | Meaning |
|---|---|---|
| `rules` | `ConditionalFormat[]` |  |
| `col` | `{id: string, measure: string, source: string}` | a shown column (a pivot column: its value's label and source column) |

Returns `?ConditionalFormat`.

#### `phoneColumns(display, pivot, measure)`

The columns a phone shows: a grid keeps every column with the first one pinned (it scrolls across); a pivot collapses to its row headings and one value column, the grand total of the measure picked in the switcher.

| Parameter | Type | Meaning |
|---|---|---|
| `display` | `Array&lt;{col: Object, i: number, pin: ?string}&gt;` | the shown columns with their pinning |
| `pivot` | `boolean` |  |
| `[measure]` | `string` | the measure picked (default: the first) |

Returns `Array&lt;{col: Object, i: number, pin: ?string}&gt;`.

#### `pivotMeasures(cols)`

The measures of pivot columns, in order, once each.

| Parameter | Type | Meaning |
|---|---|---|
| `cols` | `Object[]` | shown pivot columns |

Returns `string[]`.

#### `columnMenuItems(c)`

The column menu's items: sort, filter (members, top N, a value filter), aggregation, hide, autosize, pin, Explain.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `Object` | what the menu is for |
| `c.header` | `string` | the column's heading |
| `c.pivot` | `boolean` | a pivot column |
| `c.sort` | `?string` | its sort now: asc, desc or null |
| `c.numeric` | `boolean` |  |
| `c.additive` | `boolean` |  |
| `[c.aggs]` | `Array&lt;{name: string, label: string}&gt;` | the aggregations it may take |
| `[c.aggFunc]` | `string` | its aggregation now |
| `[c.pinned]` | `?string` | left, right or null |
| `[c.pinTotals]` | `boolean` | the pivot's totals are pinned |
| `[c.explain]` | `boolean` | the grid has an Explain hook |
| `[c.rowHeader]` | `boolean` | the pivot's row heading column |
| `[c.list]` | `boolean` | a list column: it is filtered by contains, any of and all of |

Returns `MenuItem[]`.

#### `cellMenuItems(c)`

The context menu's items for a cell: Explain, copy, export, chart the range, the rows behind it, pin, group.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `Object` | what the menu is for |
| `c.explain` | `boolean` | the grid has an Explain hook |
| `c.pivot` | `boolean` |  |
| `c.cells` | `number` | cells in the range |
| `c.drill` | `boolean` | there are rows behind the cell to show |
| `c.groupBy` | `?string` | the field rows would be grouped by (null: none) |
| `c.pinned` | `?string` | the column's pinning (grid mode) |
| `c.pinTotals` | `boolean` | the pivot's totals are pinned |

Returns `MenuItem[]`.

#### `commandText(wells)`

The terminal's command line for wells: PIVOT ROWS a b BY c VALUES d:avg FILTER e.

| Parameter | Type | Meaning |
|---|---|---|
| `wells` | `{rows: string[], columns: string[], values: Array&lt;{colId: string, aggFunc: string}&gt;, filters: Array&lt;{colId: string}&gt;}` |  |

Returns `string`.

#### `parseCommand(text, fields)`

Reads a command line back into wells: words name fields by id or heading (case ignored; "quoted words" for a heading with spaces); ROWS (or no keyword), BY (columns), VALUES (field:aggregation), FILTER; PIVOT and GO are skipped.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `fields` | `Array&lt;{id: string, header: string}&gt;` |  |

Returns `{wells: ?Object, error: ?string}`.

#### `parseCondition(text)`

Reads a value filter's condition as a person types it: "&gt; 400k", "&gt;= 1.5m", "&lt; 0", "= 12"; null when it is not one.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `?{op: string, value: number}`.

#### `conditionText(f, fmt)`

A value filter as words: "risk measure &gt; 400,000".

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `{by: string, op: string, value: *, valueTo: *}` |  |
| `[fmt]` | `function(*): string` | the figure's format |

Returns `string`.

#### `statusItems(s, fmt)`

The status bar's figures of a range, as words: count, sum, average, min and max (each formatted), or one cell's figure; a warning when a non-additive figure is in it (a sum of risk measure is not a risk measure).

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `{cells: number, count: number, sum: ?number, avg: ?number, min: ?number, max: ?number, warning: ?string, nonAdditive: string[]}` |  |
| `fmt` | `function(number): string` |  |

Returns `Array&lt;{label: string, value: string, warn: boolean}&gt;`.

#### `cellLook(col, value, row)`

A row cell's own classes and style from its column's cellClass and cellStyle (ColumnDef): class names of letters, digits, - and _ only, and only the safe style properties (colour, background, font weight and style, alignment, decoration; no url(), no expression).

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` | a normalized column |
| `value` | `*` |  |
| `row` | `Object` |  |

Returns `{cls: string, style: Object&lt;string, string&gt;}`.

#### class `FlashTracker`

Remembers the figures drawn and tells which changed after live data came in: up or down, while the change is younger than flashMs.

##### `new FlashTracker(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{flashMs: number, now: function(): number}` | flashMs default 1000 |

##### `FlashTracker.arm()`

Live data came in: the next figures drawn that differ from the last ones flash.

Returns `void`.

##### `FlashTracker.seen(key, value)`

A figure drawn at a key (a row's identity and a column): returns its flash ({dir, age} or null).

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |
| `value` | `*` |  |

Returns `?{dir: string, age: number}`.

##### `FlashTracker.settle()`

The drawing is over: changes are no longer expected until arm() again.

Returns `void`.

##### `FlashTracker.active()`

Whether some flash is still running (the view draws again when it ends).

Returns `boolean`.

##### `FlashTracker.reset()`

Forgets every figure (a new pivot, new columns).

Returns `void`.

### drishti_grid-dom.js

#### class `Menu`

A menu: items (drishti_grid-ui.js MenuItem) as role menu, opened at a point or under an element; the arrows move, Enter or Space runs, Escape and a click outside close; focus goes back to where it was.

##### `new Menu(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `[o]` | `{className: string, onClose: function(): void}` | className: the classes of the menu (default dg-menu) |

##### `Menu.isOpen()`

Whether the menu is open.

Returns `boolean`.

##### `Menu.open(items, at)`

Opens the menu.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Array&lt;Object&gt;\|function(): Array&lt;Object&gt;` | the items, or a function giving them (asked again after a kept item runs) |
| `at` | `{x: number, y: number, anchor: Element, label: string, run: function(string, *): void, theme: Element}` | where (a point, or under an anchor), its name for a reader, and what runs an item (its id and the field's value) |

Returns `HTMLElement`: the menu.

##### `Menu.close(refocus)`

Closes the menu (focus back where it was when asked).

| Parameter | Type | Meaning |
|---|---|---|
| `[refocus]` | `boolean` |  |

Returns `void`.

#### class `Notes`

The hover note (a tooltip: role tooltip, described by the cell) and the short message at the grid's foot (role status).

##### `new Notes(host, uid)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the grid's element (the message goes in it) |
| `uid` | `string` | the grid's id prefix |

##### `Notes.showTip(text, el)`

Shows the note under an element.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `el` | `Element` |  |

Returns `void`.

##### `Notes.hideTip()`

Hides the note.

Returns `void`.

##### `Notes.say(text)`

Says something briefly at the grid's foot.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

##### `Notes.destroy()`

Takes the note away from the page.

Returns `void`.

### drishti_grid-explain.js

#### `sparkline(doc, values, limit)`

A small line of figures over time, as SVG (the colours are the style sheet's: .dg-spark).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `values` | `number[]` |  |
| `[limit]` | `number` | a dashed line at the limit |

Returns `SVGElement`.

#### `renderExplain(el, st, mode, o)`

Draws an Explain state into its place: 'drawer' and 'card' one column, 'split' three panes (the explanation, the worst scenarios, the trend).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the place |
| `st` | `?ExplainState` | nothing yet: the hint of how to ask |
| `mode` | `('drawer'\|'card'\|'split')` |  |
| `[o]` | `{onClose: function(): void, explainable: boolean}` | onClose: a close button |

Returns `void`.

### drishti_cells.js

#### `sparklineCell(o)`

A cell renderer drawing the cell's series (an array of numbers: the value, or the row's field) as a sparkline.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `CellDrawOptions & {values: (string\|function(Object): number[]), limit: (number\|string\|function(Object): number)}` | values: the row's field or a function (default: the cell's own value) |

Returns `function({value: *, text: string, row: Object, doc: Document}): ?Node`.

#### `bulletCell(o)`

A cell renderer drawing the cell's figure as a bullet against a limit and bands (drishti-chart's bullet).

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `CellDrawOptions & {limit: (number\|string\|function(Object): number), bands: Array&lt;{to: number, tone: string}&gt;, min: number, max: number, orientation: string}` | limit: a number, the row's field or a function |

Returns `function({value: *, text: string, row: Object, doc: Document}): ?Node`.

#### `barCell(o)`

A cell renderer drawing the cell's figure as a bar from the scale's start to its end (the bullet without a limit).

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `CellDrawOptions & {min: number, max: (number\|string\|function(Object): number)}` | max: a number, the row's field or a function (default: the figure's own scale) |

Returns `function({value: *, text: string, row: Object, doc: Document}): ?Node`.

### drishti_grid-rules.js

#### `ruleText(r)`

The words of a rule ("MTM is more than 1,000,000: bad").

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `import('./drishti_grid-ui.js').ConditionalFormat` |  |

Returns `string`.

#### `ruleProblems(r)`

The problems of a rule, in words (none: an empty list).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `import('./drishti_grid-ui.js').ConditionalFormat` |  |

Returns `string[]`.

#### `ruleFormSchema(columns)`

The schema of the rule form (drishti-inputs' Form) for the columns of a grid.

| Parameter | Type | Meaning |
|---|---|---|
| `columns` | `Array&lt;{id: string, header: string}&gt;` |  |

Returns `Object`.

#### `openRuleBuilder(grid, o)`

Opens the rule builder over a grid: the form in a dialog; Save adds the rule to the grid's conditional formats.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` | a Grid (drishti-grid): its model's columns and setConditionalFormats |
| `[o]` | `{onAdded: function(Object): void}` |  |

Returns `{dialog: HTMLDialogElement, form: Form, close: function(): void}`.

#### `encodeView(state)`

A grid's state as text safe in an address (base64url of its JSON, versioned).

| Parameter | Type | Meaning |
|---|---|---|
| `state` | `Object` | a Grid's getState() |

Returns `string`.

#### `decodeView(text)`

The state an address's text carries; throws in words when it is not one of ours.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `Object`.

#### `shareLink(href, state, key)`

The link that opens a page with a view laid out: the address with the view in its fragment (#grid-view=...), so a server never sees it.

| Parameter | Type | Meaning |
|---|---|---|
| `href` | `string` | the page's address |
| `state` | `Object` | a Grid's getState() |
| `[key='grid-view']` | `string` | the fragment's name (one per grid on a page) |

Returns `string`.

#### `readSharedView(href, key)`

The view an address carries, or null when it has none.

| Parameter | Type | Meaning |
|---|---|---|
| `href` | `string` |  |
| `[key='grid-view']` | `string` |  |

Returns `?Object`.

#### `heatPivotPreset(measures, o)`

The heat-cell pivot: every value column coloured by its figure on a scale, with the marginal totals (the grand column and the column group totals) and the grand row. Spread into the grid's options: new Grid(el, Object.assign({columns, rows}, heatPivotPreset(['mtm', 'var'])))

| Parameter | Type | Meaning |
|---|---|---|
| `measures` | `string[]` | the value columns (ids or pivot value labels) |
| `[o]` | `{colour: string, pinTotals: boolean}` | colour: a theme token (default --d-accent) |

Returns `Object`: grid options.

### drishti_grid-actions.js

#### `localDrill(v, ctx)`

The rows in the page behind a cell's context (a pivot cell's members, a group's path).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `Object` | the Grid |
| `ctx` | `Object` | GridModel.cellContext |

Returns `Object[]`.

### drishti_grid-base.js

#### class `GridBase`

What a layout asks of its grid: the columns as drawn and the changes a person makes in the chrome.

##### `GridBase.displayColumns()`

The columns as drawn: each shown column (its index in the model's shown columns, its width, its pane), split into the pinned left, the middle (with each one's left edge) and the pinned right; a phone's subset.

Returns `{all: Object[], left: Object[], center: Object[], right: Object[], offs: Float64Array, leftW: number, centerW: number, rightW: number, byIndex: Object, leftOffset: Object, rightOffset: Object}`.

##### `GridBase.emptyText()`

Why nothing is drawn, in words (null when there are rows).

Returns `?string`.

##### `GridBase.grouped()`

Whether rows are grouped (grid mode): the first column then holds the tree.

Returns `boolean`.

##### `GridBase.checkboxes()`

Whether the rows carry checkboxes.

Returns `boolean`.

##### `GridBase.sortOf(d)`

A shown column's sort as drawn: asc, desc or null (a pivot column: its measure's order of the rows).

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `{col: Object}` |  |

Returns `?string`.

##### `GridBase.sourceOf(col)`

A pivot column's source field (the value's column id), for its conditional format.

| Parameter | Type | Meaning |
|---|---|---|
| `col` | `Object` |  |

Returns `?string`.

##### `GridBase.headerOf(id)`

A column's heading by id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `string`.

##### `GridBase.fmtMeasure(label, v)`

A figure of a measure (a pivot value's label) as its column shows it.

| Parameter | Type | Meaning |
|---|---|---|
| `label` | `string` |  |
| `v` | `*` |  |

Returns `string`.

##### `GridBase.levelFigures(dim, by)`

The middle and the top quarter of a measure's figures at one level of the pivot's rows (for a value filter's presets).

| Parameter | Type | Meaning |
|---|---|---|
| `dim` | `string` | the row field |
| `by` | `string` | the measure's label |

Returns `?{median: number, p75: number}`.

##### `GridBase.membersOf(colId)`

A field's members for its filter: the host's (members option) or the rows in the page.

| Parameter | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |

Returns `Array&lt;{text: string, count: number}&gt;`.

##### `GridBase.activeWells()`

The wells being edited: the live ones, or the draft while updates are deferred (panel layout).

Returns `WellsModel`.

##### `GridBase.wellsChanged(what)`

The wells changed: the pivot is on when there is a value; the chrome is drawn again; the change is said.

| Parameter | Type | Meaning |
|---|---|---|
| `what` | `?string` | the change in words |

Returns `void`.

##### `GridBase.applyDraft()`

Applies the deferred wells (the panel's Update).

Returns `void`.

##### `GridBase.panelSwitch(id, on)`

A switch of the panel layout: pivot mode, the grand total column, subtotals above, deferred update.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` | pivot, grand, above or defer |
| `on` | `boolean` |  |

Returns `void`.

##### `GridBase.setPivotOptions(extra, what)`

Sets more of the pivot's view (sort, top N, subtotals, value filters) and computes it again.

| Parameter | Type | Meaning |
|---|---|---|
| `extra` | `Object` |  |
| `[what]` | `string` | the change in words |

Returns `Promise&lt;void&gt;`.

##### `GridBase.setValueFilters(list)`

Replaces the pivot's value filters.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;{dim: string, by: string, op: string, value: number}&gt;` |  |

Returns `Promise&lt;void&gt;`.

##### `GridBase.sortColumn(c, multi)`

Sorts by a shown column (a heading's click): grid mode none, ascending, descending (Shift adds); a pivot orders its rows by the measure (largest first, then smallest, then by name).

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `number` | the shown column |
| `[multi]` | `boolean` |  |

Returns `void`.

##### `GridBase.setColumnWidth(d, w)`

Sets a shown column's width (grid mode: the model's column; a pivot column: kept by the view).

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `{col: Object, i: number}` |  |
| `w` | `number` | px |

Returns `void`.

##### `GridBase.autosize(c)`

Sizes a column to its widest text among the heading and the first rows (all columns when c is -1).

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `number` | the shown column, or -1 |

Returns `void`.

##### `GridBase.switchMeasure(label)`

The phone's measure switcher: the one value column shows this measure.

| Parameter | Type | Meaning |
|---|---|---|
| `label` | `string` |  |

Returns `void`.

##### `GridBase.measures()`

The measures a phone may switch between.

Returns `string[]`.

##### `GridBase.toggleCustomize()`

Customize › (and \): the Fields and Build panes (layout panel, A) from the compact line (B, C), and back to the layout it came from.

Returns `void`.

##### `GridBase.openPicker(well)`

Opens a well's field picker (the keys R, C, V and F).

| Parameter | Type | Meaning |
|---|---|---|
| `well` | `('rows'\|'columns'\|'values'\|'filters')` |  |

Returns `void`.

##### `GridBase.openViews()`

Opens the View picker (Shift+V) when the grid has a views hook.

Returns `boolean`.

##### `GridBase.stepHierarchy(dir, id)`

A hierarchy in Rows (or Columns) a level up (−1) or down (+1): Alt+↑ and Alt+↓, the stepper's ▲ and ▼.

| Parameter | Type | Meaning |
|---|---|---|
| `dir` | `number` |  |
| `[id]` | `string` | the hierarchy (default: the first one in Rows) |

Returns `void`.

##### `GridBase.setHierarchies(list)`

The source's hierarchies (the server's catalogue), each one item of the pickers.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;Object&gt;` |  |

Returns `void`.

### drishti_grid-view.js

#### class `Grid`

The grid, drawn: a layout around the engine's model, with the plain JavaScript API every host uses (the web component wraps it).

##### `new Grid(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the grid fills |
| `options` | `GridViewOptions` |  |

##### `Grid.refresh()`

Draws everything again now (the chrome and the rows in view).

Returns `void`.

##### `Grid.renderChrome()`

Draws the chrome again: toolbar, wells, command line, function keys, status bar and the Explain area.

Returns `void`.

##### `Grid.afterFocus(scroll)`

The focus moved (a click or a key): the rows drawn again, the status bar, and Explain following the selection where it is open.

| Parameter | Type | Meaning |
|---|---|---|
| `scroll` | `boolean` | scroll the focus into view |

Returns `void`.

##### `Grid.afterRange()`

A drag across cells ended.

Returns `void`.

##### `Grid.announceRow(r)`

Says a row's new open state to a screen reader.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |

Returns `void`.

##### `Grid.explain(r, c)`

Explains a cell through the Explain hook, in the layout's place for it (drawer, card or split pane).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `Promise&lt;*&gt;`.

##### `Grid.explainFocused()`

Explains the focused cell.

Returns `Promise&lt;*&gt;`.

##### `Grid.closeExplain()`

Closes Explain.

Returns `void`.

##### `Grid.say(text)`

Says something at the grid's foot (a live region).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

##### `Grid.openColumnMenu(c, anchor)`

Opens the column menu of a shown column.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `number` |  |
| `anchor` | `Element` |  |

Returns `void`.

##### `Grid.openCellMenu(r, c, at)`

Opens the context menu of a cell.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `at` | `{x: number, y: number}` |  |

Returns `void`.

##### `Grid.runAction(id, arg)`

Runs one of the view's actions by id (a toolbar button, a function key, a menu item): explain, copy, copy-headers, export-csv, export-xlsx, chart, drill, group, pin-totals, expand-all, collapse-all, toggle-pivot, save-view, ...

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[arg]` | `Object` |  |

Returns `*`.

##### `Grid.startEditing(r, c, o)`

Starts editing a cell (Enter, F2, a double click or typing do it); a checkbox turns at once.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |
| `[o]` | `{initial: string}` | a typed character that replaces the value |

Returns `boolean`: whether editing started.

##### `Grid.stopEditing(cancel)`

Stops editing: saves the value (cancel false) or leaves the cell as it was.

| Parameter | Type | Meaning |
|---|---|---|
| `[cancel]` | `boolean` |  |

Returns `Promise&lt;boolean&gt;`: whether a value was saved.

##### `Grid.undo()`

Takes the last edit transaction back.

Returns `Promise&lt;?Object&gt;`.

##### `Grid.redo()`

Does the last undone edit transaction again.

Returns `Promise&lt;?Object&gt;`.

##### `Grid.pasteText(text)`

Pastes tab-separated text (from Excel) at the focus, or fills the selected range with one value; one transaction.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `Promise&lt;Object&gt;} {transaction, pasted, skipped, problems`.

##### `Grid.resolveProposal(proposalId, decision)`

A four-eyes proposal of an edit was decided: approved keeps the values, rejected puts them back.

| Parameter | Type | Meaning |
|---|---|---|
| `proposalId` | `string` |  |
| `decision` | `('approved'\|'rejected')` |  |

Returns `boolean`.

##### `Grid.followFilters(bus, o)`

Follows a filter bar's filter model on a bus (GridModel.followFilters).

| Parameter | Type | Meaning |
|---|---|---|
| `bus` | `Object` | drishti-core's EventBus |
| `[o]` | `{channel: string, source: string}` |  |

Returns `function(): void`: stops following.

##### `Grid.setLayout(layout)`

Changes the layout: 'wells', 'panel' or 'terminal'.

| Parameter | Type | Meaning |
|---|---|---|
| `layout` | `('wells'\|'panel'\|'terminal')` |  |

Returns `void`.

##### `Grid.setDensity(density)`

Changes the density: 'comfortable', 'compact' or 'terminal'.

| Parameter | Type | Meaning |
|---|---|---|
| `density` | `('comfortable'\|'compact'\|'terminal')` |  |

Returns `void`.

##### `Grid.setPivotMode(on)`

Turns the pivot on or off.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

##### `Grid.setPivot(wells)`

Sets the wells and turns the pivot on.

| Parameter | Type | Meaning |
|---|---|---|
| `wells` | `{rows: string[], columns: string[], values: Array&lt;{colId: string, aggFunc: string}&gt;, filters: Array}` |  |

Returns `Promise&lt;void&gt;`.

##### `Grid.setConditionalFormats(rules)`

Replaces the conditional formats.

| Parameter | Type | Meaning |
|---|---|---|
| `rules` | `import('./drishti_grid-ui.js').ConditionalFormat[]` |  |

Returns `void`.

##### `Grid.setRows(rows)`

Replaces the rows (client-side).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `void`.

##### `Grid.applyTransaction(tx)`

Adds, updates and removes rows by id now; changed figures flash.

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{add: Object[], update: Object[], remove: string[]}` |  |

Returns `Object`.

##### `Grid.applyTransactionAsync(tx)`

Queues a transaction with the others of the next few milliseconds (a live feed).

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{add: Object[], update: Object[], remove: string[]}` |  |

Returns `Promise&lt;Object&gt;`.

##### `Grid.connectLive(feed)`

Connects a live feed (drishti_live.js).

| Parameter | Type | Meaning |
|---|---|---|
| `feed` | `{subscribe: function(function(Object): void): function(): void}` |  |

Returns `function(): void`: disconnects.

##### `Grid.cellEl(r, c)`

A cell's element by its place (the grid may sit in a shadow root, where the document does not look).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `?HTMLElement`.

##### `Grid.focusCell(r, c)`

Puts the focus on a cell (and the range there) and scrolls it into view.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |
| `c` | `number` |  |

Returns `void`.

##### `Grid.getState()`

Everything a person set, to keep and give back: the model's state and the view's (pinned totals, hidden columns, widths, formats).

Returns `Object`.

##### `Grid.setState(s)`

Gives back a kept state.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `Object` |  |

Returns `Promise&lt;void&gt;`.

##### `Grid.on(name, fn)`

Listens to a grid event (GRID_EVENTS) or a view event (VIEW_EVENTS).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object, string): void` |  |

Returns `function(): void`: stops listening.

##### `Grid.emitView(name, detail)`

Emits a view event on the grid's bus and as a DOM event on the element (drishti:&lt;kebab-name&gt;).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of VIEW_EVENTS |
| `[detail]` | `Object` |  |

Returns `void`.

##### `Grid.destroy()`

Takes the grid out of its element: listeners, menus, notes.

Returns `void`.

### drishti_grid-element.js

#### `ELEMENT_NAME`

The element's tag name.

#### `defineGridElement(registry, win)`

Defines &lt;drishti-grid&gt; in a registry (once; the bundle does it when it loads in a page).

| Parameter | Type | Meaning |
|---|---|---|
| `[registry]` | `CustomElementRegistry` | default: the window's |
| `[win]` | `Window` | the window whose HTMLElement the element extends (default: the page's) |

Returns `boolean`: whether it was defined now (false: no registry, or defined already).

### drishti_grid-ag-map.js

#### `AG_MAPPING`

The adapter's mapping, one row per group of AG Grid Enterprise options (public API shapes): its state (mapped, partial, unsupported) and its drishti-grid form.

#### `AG_NOT_COVERED`

What version 1 leaves out, in words.

#### `AG_GRID_OPTIONS`

Grid options the adapter takes (translated or carried): any other name is reported.

#### `AG_COLUMN_KEYS`

Column definition keys the adapter takes.

#### `AG_UNSUPPORTED`

Options the adapter does not cover, each with its drishti-grid way (a warning names both).

#### `AG_NO_OP`

Options that need nothing in drishti-grid (said once, as information).

#### `AG_EVENTS`

The AG Grid events the adapter raises (onXxx options and addEventListener), each from drishti-grid's typed events.

#### `agFilterToDrishti(f, colType, warn)`

One column's AG Grid-shaped filter as drishti-grid's ColumnFilter (text, number, date, set; blank). A filter with two conditions keeps the first; what cannot be kept is said through warn.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Object` | the AG-shaped filter ({filterType, type, filter, filterTo, dateFrom, dateTo, values, operator, conditions}) |
| `[colType]` | `string` | the column's type, when the filter does not say its kind |
| `[warn]` | `function(string): void` |  |

Returns `?Object`: the drishti filter, or null when there is none.

#### `drishtiFilterToAg(f)`

One drishti ColumnFilter in AG Grid's shape (what getFilterModel and a server-side request carry).

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Object` |  |

Returns `?Object`.

#### `translateFilterModel(model, toDrishti, typeOf, warn)`

A whole filter model translated: AG Grid's shape to drishti-grid's (toDrishti true) or back.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object&lt;string, Object&gt;` | column id to a filter |
| `toDrishti` | `boolean` |  |
| `[typeOf]` | `function(string): ?string` | a column's type by id |
| `[warn]` | `function(string): void` |  |

Returns `Object&lt;string, Object&gt;`.

### drishti_grid-ag.js

#### `AG_GROUP_COLUMN`

The adapter's group column (added when rows may be grouped or make a tree): its id.

#### class `AgReport`

The adapter's report: each option said once in the console (a warning, or information for one that needs nothing) and kept.

##### `new AgReport(out)`

| Parameter | Type | Meaning |
|---|---|---|
| `[out]` | `{warn: function(string): void, info: function(string): void}` | default: the console |

##### `AgReport.add(option, state, words)`

Says and keeps one item (once per option and state).

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `string` |  |
| `state` | `('partial'\|'unsupported'\|'no-op'\|'unknown')` |  |
| `words` | `string` |  |

Returns `void`.

#### `agAggFunc(agg, id, ctx)`

An aggregation as the AG option names it, as drishti-grid's: a built-in name, a function or an aggFuncs name (registered), a non-additive server measure ('drishti:server', 'drishti:server:var(99, 1d)'), or another name (the server's measure).

| Parameter | Type | Meaning |
|---|---|---|
| `agg` | `*` | the colDef's aggFunc |
| `id` | `string` | the column's id |
| `ctx` | `Object` | the translation's context (aggFuncs, registered names, the report) |

Returns `{aggFunc: ?string, additive: (boolean\|undefined), measure: (string\|undefined), agName: (string\|undefined)}`.

#### `translateAgOptions(go, o)`

The translation: AG Grid-shaped grid options as drishti-grid's options, the pivot's wells, the start state and the report.

| Parameter | Type | Meaning |
|---|---|---|
| `go` | `Object` | the AG Grid-shaped grid options |
| `[o]` | `{report: AgReport, api: Object}` | report: where options not covered are said; api: the handle (params.api) |

Returns `{options: Object, wells: Object, rowGroups: string[], sort: Array, flex: Object&lt;string, number&gt;, expand: {rows: number, columns: number}, autoHeight: boolean, events: Object&lt;string, function&gt;, aggNames: Object&lt;string, string&gt;, registered: string[], report: AgReport}`.

### drishti_grid-ag-server.js

#### `callGetRows(ds, request, ctx, signal, parentNode)`

Calls an AG-style getRows once and answers a promise: success({rowData, rowCount, pivotResultFields}) or the older successCallback(rows, lastRow) resolve it; fail() or failCallback() reject it. An abort rejects it at once.

| Parameter | Type | Meaning |
|---|---|---|
| `ds` | `{getRows: function(Object): void}` |  |
| `request` | `Object` | the AG-shaped request |
| `ctx` | `AgServerContext` |  |
| `[signal]` | `AbortSignal` |  |
| `[parentNode]` | `Object` |  |

Returns `Promise&lt;{rows: Object[], rowCount: ?number, pivotResultFields: ?string[]}&gt;`.

#### `agRequest(req, ctx)`

The AG-shaped request of a drishti block request (columns as objects, the filter model in AG's shape).

| Parameter | Type | Meaning |
|---|---|---|
| `req` | `import('./drishti_server-rows.js').BlockRequest` |  |
| `ctx` | `AgServerContext` |  |

Returns `Object`.

#### `agDatasource(ds, ctx)`

drishti-grid's Datasource over an application's serverSideDatasource (or an infinite model's datasource).

| Parameter | Type | Meaning |
|---|---|---|
| `ds` | `{getRows: function(Object): void}` |  |
| `ctx` | `AgServerContext` |  |

Returns `import('./drishti_server-rows.js').Datasource & {calls: Object[]}`.

#### `parseResultField(field, valueIds, sep, depth)`

A pivot result field's keys: the field less its value column (and the separator before it), split by the separator.

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `string` | e.g. "EMEA_EUR_MTM" |
| `valueIds` | `string[]` | the value columns' ids |
| `sep` | `string` |  |
| `depth` | `number` | how many pivot columns |

Returns `?{keys: string[], valueId: string}`.

#### `agServerPivot(ds, ctx)`

drishti-grid's serverPivot over an application's serverSideDatasource: the view's top level, each open row node's level and, when asked, the grand total row and the rows' totals, each one getRows call in pivot mode; the answer in the pivot answer's shape.

| Parameter | Type | Meaning |
|---|---|---|
| `ds` | `{getRows: function(Object): void}` |  |
| `ctx` | `AgServerContext` |  |

Returns `function({view: Object}, AbortSignal): Promise&lt;Object&gt;`.

### drishti_grid-ag-events.js

#### class `AgEvents`

The events, nodes, columns and widths of an AgGridApi.

##### `new AgEvents(api)`

| Parameter | Type | Meaning |
|---|---|---|
| `api` | `Object` | the AgGridApi |

##### `AgEvents.start()`

Starts raising events: drishti-grid's own, the wells', pivot mode; then gridReady and, when the first rows are in, firstDataRendered.

Returns `void`.

##### `AgEvents.stop()`

Stops raising events.

Returns `void`.

##### `AgEvents.setHandler(name, fn)`

Sets an onXxx handler (setGridOption).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | the event's name |
| `fn` | `?function(Object): void` |  |

Returns `void`.

##### `AgEvents.add(type, fn)`

Adds a listener of an AG-named event.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `void`.

##### `AgEvents.remove(type, fn)`

Removes a listener.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `void`.

##### `AgEvents.fire(type, params)`

Raises an AG-named event: its handler (onXxx) and its listeners, given {type, api, context} and the event's own parameters.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `params` | `Object` |  |

Returns `void`.

##### `AgEvents.nodeOf(data, id, x, rowIndex)`

A row node as an application reads it: id, data, group, key, level, expanded, rowIndex, setSelected and isSelected.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `?Object` |  |
| `id` | `?string` |  |
| `[x]` | `Object` | the display row (a group's key and level) |
| `[rowIndex]` | `number` |  |

Returns `Object`.

##### `AgEvents.nodeAt(i)`

The row node at a display index (a leaf, a group, a pivot row).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `?Object`.

##### `AgEvents.leaves(filtered)`

The leaf nodes: every row of the data, or (filtered) those that pass the filters in display order.

| Parameter | Type | Meaning |
|---|---|---|
| `filtered` | `boolean` |  |

Returns `Object[]`.

##### `AgEvents.columnOf(c)`

A column as an application reads it: {colId, colDef, getColId, isVisible, getActualWidth, pinned}.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `?Object` | a drishti column |

Returns `?Object`.

##### `AgEvents.columnState()`

Each column's state.

Returns `Array&lt;Object&gt;`.

##### `AgEvents.applyColumnState(p)`

Gives back column states (see AgGridApi.applyColumnState).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{state: Array&lt;Object&gt;, applyOrder: boolean, defaultState: Object}` |  |

Returns `boolean`: whether every state named a column.

##### `AgEvents.sizeToFit()`

Shares the element's width among the shown columns: by flex where given (a flex column takes its share of what the others leave), else every column in proportion to its width.

Returns `void`.

##### `AgEvents.fitHeight()`

domLayout autoHeight: the element's height follows the rows shown (heading and status bar included), now and as rows change.

Returns `void`.

##### `AgEvents.download(name, data, type)`

Hands the person a file: the host's drishti.download hook, else a link clicked (with an element).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `data` | `(string\|Uint8Array)` |  |
| `type` | `string` |  |

Returns `void`.

### drishti_grid-ag-columns.js

#### class `AgColumnsApi`

The filter, column, grouping and pivot calls of the adapter's handle (it holds go, t, report, model, grid and events).

##### `AgColumnsApi.setFilterModel(model)`

Filters by an AG-shaped filter model (null clears).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `?Object` |  |

Returns `void`.

##### `AgColumnsApi.getFilterModel()`

The filter model in AG's shape.

Returns `Object`.

##### `AgColumnsApi.isAnyFilterPresent()`

Whether any column is filtered (or the quick filter).

Returns `boolean`.

##### `AgColumnsApi.getColumnState()`

Each column's state: width, hidden, pinned, sort, row group, pivot and aggregation.

Returns `Array&lt;Object&gt;`.

##### `AgColumnsApi.applyColumnState(p)`

Gives back column states (by colId): width, hide, pinned, sort and sortIndex, rowGroup and rowGroupIndex, pivot and pivotIndex, aggFunc; applyOrder moves the columns to the state's order; defaultState applies to the columns not named.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{state: Array&lt;Object&gt;, applyOrder: boolean, defaultState: Object}` |  |

Returns `boolean`.

##### `AgColumnsApi.resetColumnState()`

The column state the grid was made with.

Returns `void`.

##### `AgColumnsApi.sizeColumnsToFit()`

Shares the element's width among the shown columns (by flex where given, else by width).

Returns `void`.

##### `AgColumnsApi.autoSizeAllColumns()`

Sizes every shown column to its content.

Returns `void`.

##### `AgColumnsApi.autoSizeColumns(keys)`

Sizes some columns to their content.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` | column ids |

Returns `void`.

##### `AgColumnsApi.setColumnsVisible(keys, visible)`

Shows or hides columns.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` |  |
| `visible` | `boolean` |  |

Returns `void`.

##### `AgColumnsApi.setColumnsPinned(keys, pinned)`

Pins columns left or right, or unpins them.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` |  |
| `pinned` | `?string` |  |

Returns `void`.

##### `AgColumnsApi.setColumnWidths(list)`

Sets columns' widths.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;{key: string, newWidth: number}&gt;` |  |

Returns `void`.

##### `AgColumnsApi.moveColumns(keys, toIndex)`

Moves columns to a place in the order.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` |  |
| `toIndex` | `number` |  |

Returns `void`.

##### `AgColumnsApi.getColumnDefs()`

The column definitions as the application gave them.

Returns `Object[]`.

##### `AgColumnsApi.getColumns()`

The columns (not the adapter's group column) as {colId, colDef, visible, pinned}.

Returns `Object[]`.

##### `AgColumnsApi.setPivotMode(on)`

Turns pivot mode on or off.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

##### `AgColumnsApi.isPivotMode()`

Whether the grid is a pivot.

Returns `boolean`.

##### `AgColumnsApi.setRowGroupColumns(keys)`

Sets the row group columns, in order.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` |  |

Returns `void`.

##### `AgColumnsApi.addRowGroupColumns(keys)`

Adds row group columns at the end.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` |  |

Returns `void`.

##### `AgColumnsApi.removeRowGroupColumns(keys)`

Takes columns out of the row groups.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` |  |

Returns `void`.

##### `AgColumnsApi.getRowGroupColumns()`

The row group columns.

Returns `Object[]`.

##### `AgColumnsApi.setPivotColumns(keys)`

Sets the pivot columns, in order.

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `string[]` |  |

Returns `void`.

##### `AgColumnsApi.getPivotColumns()`

The pivot columns.

Returns `Object[]`.

##### `AgColumnsApi.setValueColumns(keys)`

Sets the value columns (ids take their column's aggFunc; {colId, aggFunc} sets it).

| Parameter | Type | Meaning |
|---|---|---|
| `keys` | `Array&lt;(string\|{colId: string, aggFunc: string})&gt;` |  |

Returns `void`.

##### `AgColumnsApi.getValueColumns()`

The value columns.

Returns `Object[]`.

##### `AgColumnsApi.getPivotResultColumns()`

The pivot's result columns: {colId, colDef: {headerName, pivotKeys, pivotValueColumn}}.

Returns `?Object[]`.

##### `AgColumnsApi.expandAll()`

Opens every group (and every pivot column group).

Returns `Promise&lt;void&gt;`.

##### `AgColumnsApi.collapseAll()`

Closes every group.

Returns `Promise&lt;void&gt;`.

##### `AgColumnsApi.refreshServerSide(p)`

Asks the server again: every level (or the route's level and those under it); purge forgets the row counts too. A server pivot is computed again.

| Parameter | Type | Meaning |
|---|---|---|
| `[p]` | `{route: string[], purge: boolean}` |  |

Returns `void`.

##### `AgColumnsApi.purgeServerSideCache()`

Forgets every server-side block and asks again (the older name of refreshServerSide({purge: true})).

Returns `void`.

### drishti_grid-ag-api.js

#### class `AgGridApi`

The handle an application calls as it called AG Grid's api: the common calls, the events, and reportUnsupported().

##### `new AgGridApi(el, gridOptions, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `?HTMLElement` | the element to draw in (null: the model alone) |
| `gridOptions` | `Object` | the AG Grid-shaped options |
| `[o]` | `{out: {warn: function(string): void, info: function(string): void}}` | out: where options not covered are said (default: the console) |

##### `AgGridApi.getGridOption(key)`

An option as the application last set it.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |

Returns `*`.

##### `AgGridApi.setGridOption(key, value)`

Changes one option at run time (rowData, pivotMode, quickFilterText, columnDefs, groupDefaultExpanded, the totals, sideBar, serverSideDatasource, domLayout, context and the onXxx events); any other is reported.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |
| `value` | `*` |  |

Returns `void`.

##### `AgGridApi.updateGridOptions(options)`

Changes several options at once.

| Parameter | Type | Meaning |
|---|---|---|
| `options` | `Object` |  |

Returns `void`.

##### `AgGridApi.setRowData(rows)`

The older name of setGridOption('rowData', rows).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `void`.

##### `AgGridApi.applyTransaction(t)`

Adds, updates and removes rows by id (client-side rows).

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `{add: Object[], update: Object[], remove: Object[]}` |  |

Returns `{add: Object[], update: Object[], remove: Object[]}`: the row nodes.

##### `AgGridApi.applyTransactionAsync(t, callback)`

Queues a transaction with the others of the next few milliseconds (one refresh for a live feed); the callback hears its nodes.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `{add: Object[], update: Object[], remove: Object[]}` |  |
| `[callback]` | `function(Object): void` |  |

Returns `Promise&lt;Object&gt;`.

##### `AgGridApi.flushAsyncTransactions()`

Applies the queued transactions now.

Returns `void`.

##### `AgGridApi.getSelectedRows()`

The selected rows' data.

Returns `Object[]`.

##### `AgGridApi.getSelectedNodes()`

The selected row nodes.

Returns `Object[]`.

##### `AgGridApi.selectAll()`

Selects every row that passes the filters.

Returns `void`.

##### `AgGridApi.deselectAll()`

Clears the row selection.

Returns `void`.

##### `AgGridApi.forEachNode(fn)`

Calls back with every row node of the data (client-side rows; the loaded rows on the server side).

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object, number): void` |  |

Returns `void`.

##### `AgGridApi.forEachNodeAfterFilter(fn)`

Every row node that passes the filters, in the data's order.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object, number): void` |  |

Returns `void`.

##### `AgGridApi.forEachNodeAfterFilterAndSort(fn)`

Every row node that passes the filters, in the sort's order.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object, number): void` |  |

Returns `void`.

##### `AgGridApi.forEachLeafNode(fn)`

Every leaf row node (no groups).

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object, number): void` |  |

Returns `void`.

##### `AgGridApi.getDisplayedRowCount()`

How many rows are shown (groups and pivot rows included).

Returns `number`.

##### `AgGridApi.getDisplayedRowAtIndex(i)`

The row node at a display index.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `?Object`.

##### `AgGridApi.getRowNode(id)`

A row node by its id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`.

##### `AgGridApi.getDataAsCsv(p)`

The grid as shown as CSV text.

| Parameter | Type | Meaning |
|---|---|---|
| `[p]` | `{columnSeparator: string}` |  |

Returns `string`.

##### `AgGridApi.getDataAsExcel(p)`

The grid as shown as an Excel workbook's bytes.

| Parameter | Type | Meaning |
|---|---|---|
| `[p]` | `{sheetName: string}` |  |

Returns `Uint8Array`.

##### `AgGridApi.exportDataAsCsv(p)`

Hands the person a CSV file of the grid as shown (drishti.download, else a link clicked).

| Parameter | Type | Meaning |
|---|---|---|
| `[p]` | `{fileName: string, columnSeparator: string}` |  |

Returns `void`.

##### `AgGridApi.exportDataAsExcel(p)`

Hands the person an Excel workbook of the grid as shown (values and outline).

| Parameter | Type | Meaning |
|---|---|---|
| `[p]` | `{fileName: string, sheetName: string}` |  |

Returns `void`.

##### `AgGridApi.refreshCells()`

Draws the cells again.

Returns `void`.

##### `AgGridApi.redrawRows()`

Draws the rows again.

Returns `void`.

##### `AgGridApi.ensureIndexVisible(i)`

Scrolls a display row into view.

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `void`.

##### `AgGridApi.setFocusedCell(rowIndex, colKey)`

Focuses a cell.

| Parameter | Type | Meaning |
|---|---|---|
| `rowIndex` | `number` |  |
| `colKey` | `string` |  |

Returns `void`.

##### `AgGridApi.getFocusedCell()`

The focused cell, or null.

Returns `?{rowIndex: number, column: Object}`.

##### `AgGridApi.getCellRanges()`

The cell ranges selected.

Returns `Array&lt;Object&gt;`.

##### `AgGridApi.clearCellSelection()`

Clears the cell ranges.

Returns `void`.

##### `AgGridApi.startEditingCell(p)`

Starts editing a cell (with an element).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{rowIndex: number, colKey: string}` |  |

Returns `void`.

##### `AgGridApi.stopEditing(cancel)`

Stops editing (cancel: the value is not kept).

| Parameter | Type | Meaning |
|---|---|---|
| `[cancel]` | `boolean` |  |

Returns `void`.

##### `AgGridApi.undoCellEditing()`

Undoes the last edit.

Returns `void`.

##### `AgGridApi.redoCellEditing()`

Redoes the last edit undone.

Returns `void`.

##### `AgGridApi.addEventListener(type, fn)`

Listens to an AG-named event (AG_EVENTS).

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `void`.

##### `AgGridApi.removeEventListener(type, fn)`

Stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `void`.

##### `AgGridApi.reportUnsupported()`

Every option the adapter did not take in full: its name, its state (partial, unsupported, no-op, unknown) and drishti-grid's way.

Returns `import('./drishti_grid-ag.js').AgReportItem[]`.

##### `AgGridApi.destroy()`

Takes the grid away (its element emptied, its aggregations forgotten).

Returns `void`.

##### `AgGridApi.isDestroyed()`

Whether destroy() was called.

Returns `boolean`.

#### `createGridFromAgOptions(el, gridOptions, o)`

A drishti-grid from AG Grid Enterprise-shaped grid options: draws it in the element (or, without one, holds the model alone) and answers the handle an application calls as it called AG Grid's api.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `?HTMLElement` |  |
| `gridOptions` | `Object` |  |
| `[o]` | `{out: {warn: function(string): void, info: function(string): void}}` |  |

Returns `AgGridApi`.

```js
const api = createGridFromAgOptions(document.getElementById('grid'), { columnDefs, rowData, pivotMode: true, sideBar: true });
```

### drishti_index.js

#### `install(root)`

Starts drishti-grid in a page (the bundle calls it when it loads; nothing happens without a document): defines &lt;drishti-grid&gt;.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

### Types of drishti-grid

#### `CellDrawOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[showValue=false]` | `boolean` | the formatted figure beside the drawing |

#### `DisplayRow` : `Object`

A row as the grid sees it at a display index.

| Name | Type | Meaning |
|---|---|---|
| `kind` | `('leaf'\|'group')` |  |
| `id` | `string` | the row's id (a group's: "group:" and its path) |
| `depth` | `number` | 0 for a row without groups; a group's level from 0; a leaf under groups: the number of groups |
| `row` | `?Object` | the data (leaves) |
| `[index]` | `number` | the row's number in the data |
| `[field]` | `string` | a group's column |
| `[value]` | `*` | a group's member |
| `[path]` | `string[]` | a group's members from the top |
| `[count]` | `number` | a group's rows |
| `[expanded]` | `boolean` |  |
| `[aggregates]` | `Object&lt;string, *&gt;` | a group's figures by column id |
| `[pendingServer]` | `string[]` | a group's non-additive columns, left for the server |

#### `ColumnDef` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[id]` | `string` | the column's id (default: field) |
| `[field]` | `string` | the row's property |
| `[header]` | `string` | the heading (default: the field) |
| `[type='text']` | `('text'\|'number'\|'date'\|'boolean')` |  |
| `[format]` | `(string\|Object\|function(*, Object): string)` | a named format (amount0, pct2, compact, dmy), number options, or a function |
| `[valueGetter]` | `function(Object): *` | the value from the row (default: row[field]) |
| `[comparator]` | `function(*, *): number` | the order of two values |
| `[width=120]` | `number` |  |
| `[minWidth=40]` | `number` |  |
| `[maxWidth]` | `number` |  |
| `[pinned]` | `('left'\|'right'\|null)` |  |
| `[hidden=false]` | `boolean` |  |
| `[sortable=true]` | `boolean` |  |
| `[filterable=true]` | `boolean` |  |
| `[resizable=true]` | `boolean` |  |
| `[editable=false]` | `boolean` | a person may change its values (setCellValue) |
| `[editor]` | `('text'\|'number'\|'date'\|'select'\|'checkbox'\|'code')` | the cell editor (default: by type); 'code' is a one-line formula |
| `[codeMode='rachana']` | `string` | the code editor's mode (rachana, yaml, python, text) for editor 'code' |
| `[complete]` | `function(Object): (Array\|Promise&lt;Array&gt;)` | the code editor's completion hook for editor 'code' (drishti-inputs' CodeEditor) |
| `[aggFunc]` | `string` | the aggregation of a value column (sum, count, min, max, avg, first, last, distinct, or a server measure) |
| `[additive]` | `boolean` | whether its figures may be summed: false for risk measure, ES, ratios (a total is asked of the server); default: true for numbers |
| `[aggregate]` | `string` | 'server': the same as additive false |
| `[measure]` | `string` | the server's measure text when it is not func(field) (var(99, 1d)) |
| `[enableRowGroup]` | `boolean` | may be a row group (default: text and date columns) |
| `[enablePivot]` | `boolean` | may be a column pivot (default: text and date columns) |
| `[enableValue]` | `boolean` | may be a value (default: numbers) |
| `[group]` | `string` | a heading above several columns |
| `[description]` | `string` | words for the field list |
| `[role]` | `('field'\|'measure')` | the field pickers' group: a field to group or filter by, or a measure (default: a column with a server measure that cannot group rows is a measure) |
| `[folder]` | `string` | its display folder in the pickers and the Fields pane (risk measure, Contribution, Limits) |
| `[listHidden=false]` | `boolean` | listed under "More fields" (a hierarchy's level column, the long tail), still usable |
| `[funcs]` | `string[]` | the functions valid for a value of it (the server's catalogue: sum, count, count_distinct, avg, wavg, min, max, median, percentile, var_samp, stddev_samp, a custom function's name); default: the grid's by its type |
| `[perCell]` | `boolean` | its figure is computed per cell by the server (risk measure, ES): it takes no function |
| `[unit]` | `string` | money, rate, pct, count: a rate or a percentage is never summed |
| `[cellClass]` | `(string\|function(*, Object): (string\|string[]))` | classes on a row's cell (letters, digits, - and _ only; others are dropped): a name, or a function of the value and the row |
| `[cellStyle]` | `(Object\|function(*, Object): Object)` | a row's cell's style, limited to colour, background, font weight and style, text alignment and decoration (anything else is dropped): an object, or a function of the value and the row |
| `[link]` | `(string\|function(Object): string)` | a leaf's text as a link: an address with {FIELD} replaced by the row's value (encoded), or a function of the row (only http, https, mailto and relative addresses are drawn as links; others stay text); opens in the same page |
| `[chips]` | `Object&lt;string, string&gt;` | a leaf's text as a chip, its tone by value ({OPEN: 'good', LATE: 'bad'}: good, warn, bad or info) |
| `[flex]` | `number` | a share of the width the other columns leave (a column with flex 2 takes twice what flex 1 takes), within its minWidth and maxWidth; the grid's own width follows its element. A person who drags its edge gives it a width of its own. |
| `[wrap=false]` | `boolean` | its text wraps and the row grows to fit it (measured as rows are drawn; a long table stays virtual) |
| `[restricted=false]` | `(boolean\|string)` | the reader may not see this column (true, or the reason word the host registered): it is never sorted, filtered, grouped, pivoted or summed, and a try is refused in words (restrictedWords); its cells are the restricted chip |
| `[system=false]` | `boolean` | a column the grid adds (the AG Grid-style adapter's group column): never in the field list |
| `[cellRenderer]` | `function({value: *, text: string, row: Object, doc: Document}): (Node\|string\|null)` | a leaf's cell content drawn by the host (a link, a button); null keeps the formatted text. Copy, export and sort still use the value and its text. |

#### `DocTableHooks` : `Object`

What the host draws in a document table: a cell's content, its tone class, a row's extra attributes.

| Name | Type | Meaning |
|---|---|---|
| `[content]` | `function(Object): (Node\|string\|Array)` | a cell's drawn value (default: its text) |
| `[tone]` | `function(Object): string` | a cell's tone class, with its leading space (default: ' t-&lt;tone&gt;' or '') |
| `[rowAttrs]` | `function(Object, number): Object` | extra attributes on a plain table's row (null and false are left out) |

#### `ExportTable` : `import('../../drishti-core/src/drishti_files.js').ExportTable`

#### `AgServerContext` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `column` | `function(string): ?Object` | a drishti column by id |
| `aggOf` | `function(string): ?string` | the AG aggFunc name of a value column (what the application gave) |
| `[api]` | `Object` | the adapter's handle (params.api) |
| `[context]` | `*` | the application's context (params.context) |
| `[separator='_']` | `string` | serverSidePivotResultFieldSeparator |
| `[levelLimit=100000]` | `number` | rows asked of one pivot level |
| `[grandRow=false]` | `boolean` | ask the grand total row |
| `[rowTotals=false]` | `boolean` | ask each row's total across the pivot columns |
| `[infinite=false]` | `boolean` | the infinite row model's datasource: getRows({startRow, endRow, sortModel, filterModel, successCallback, failCallback}) |

#### `AgReportItem` : `Object`

What the adapter did with one option: mapped in part, not supported, nothing to do, or a name it does not know.

| Name | Type | Meaning |
|---|---|---|
| `option` | `string` | the option's name (a column's as columnDefs[ID].name) |
| `state` | `('partial'\|'unsupported'\|'no-op'\|'unknown')` |  |
| `words` | `string` | what happens instead (drishti-grid's way) |

#### `CellEdit` : `Object`

One cell's change.

| Name | Type | Meaning |
|---|---|---|
| `rowId` | `string` |  |
| `colId` | `string` |  |
| `field` | `string` |  |
| `old` | `*` |  |
| `value` | `*` |  |

#### `EditTransaction` : `Object`

An edit transaction.

| Name | Type | Meaning |
|---|---|---|
| `id` | `number` |  |
| `source` | `('edit'\|'paste'\|'clear'\|'undo'\|'redo'\|'api')` |  |
| `edits` | `CellEdit[]` |  |
| `status` | `('applied'\|'proposed'\|'refused'\|'pending')` |  |
| `proposalId` | `?string` | the four-eyes proposal, when one was made |

#### `ExplainState` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `row` | `number` |  |
| `col` | `number` |  |
| `loading` | `boolean` |  |
| `result` | `?(Object\|string\|Node)` | an ExplainResult (drishti-core), words or an element |
| `error` | `?Error` |  |

#### `RowChange` : `Object`

A row's update as the grid tells it: the row's id and each changed cell's old and new value and direction.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `cells` | `Object&lt;string, {old: *, value: *, dir: ?string}&gt;` |  |

#### `HeaderSpan` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `start` | `number` | the first column (an index into the list given) |
| `end` | `number` | the last column (inclusive) |
| `label` | `string` |  |
| `group` | `?Object` | the pivot column entry it opens and closes (null: not collapsible) |

#### `ConditionalFormat` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[column]` | `string` | the column's id (or a pivot value's source column) |
| `[measure]` | `string` | a pivot value's label |
| `type` | `('colourScale'\|'dataBar'\|'threshold'\|'top')` | threshold: a figure compared with value (op gt, ge, lt, le, eq, between with value2); top: the figures in the top percent of the column's range |
| `[colour]` | `string` | a theme token for the scale or the bar (default --d-accent for scales, --d-pos and --d-neg for bars) |
| `[op]` | `string` | threshold: gt, ge, lt, le, eq or between |
| `[value]` | `number` | threshold: the figure compared with |
| `[value2]` | `number` | threshold between: the upper figure |
| `[percent]` | `number` | top: the share of the range, 1 to 100 |
| `[tone]` | `('good'\|'warn'\|'bad')` | threshold and top: the tone drawn (default bad) |

#### `MenuItem` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[id]` | `string` | the action (absent on headings and separators) |
| `[label]` | `string` |  |
| `[key]` | `string` | the shortcut, as words |
| `[icon]` | `string` |  |
| `[checked]` | `boolean` | a check or radio item that is on |
| `[disabled]` | `boolean` |  |
| `[why]` | `string` | why it is disabled, in words |
| `[heading]` | `string` | a heading line instead of an item |
| `[sep]` | `boolean` | a separator |
| `[keep]` | `boolean` | the menu stays open after it runs (a member's check) |
| `[input]` | `{placeholder: string, value: string}` | an item with a field and an Apply button |

#### `GridViewOptions` : `Object`

Everything GridModel takes (columns, rows or datasource, serverPivot, explain, clientAggregation, live ...), and:

| Name | Type | Meaning |
|---|---|---|
| `[layout='wells']` | `('wells'\|'panel'\|'terminal')` | the arrangement (risk measure screens: terminal) |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` |  |
| `[title]` | `string` | the toolbar's title |
| `[subtitle]` | `string` | words after it (the source, the date) |
| `[label]` | `string` | the grid's name for a screen reader (default: the title) |
| `[pivot]` | `{rows: string[], columns: string[], values: Array&lt;{colId: string, aggFunc: string}&gt;, filters: Array}` | start as a pivot of these wells |
| `[pivotOptions]` | `Object` | the view's other parts at the start (sort, top, valueFilters, subtotals) |
| `[pinTotals=true]` | `boolean` | the pivot's grand total columns pinned on the right |
| `[grandColumn=true]` | `boolean` | the pivot's grand total column (the total of each row across the column members) |
| `[columnGroupTotals=true]` | `boolean` | the total column of each open pivot column group |
| `[conditionalFormats]` | `import('./drishti_grid-ui.js').ConditionalFormat[]` | colour scales and data bars |
| `[checkboxes=true]` | `boolean` | row checkboxes (when rows may be selected) |
| `[drillThrough]` | `function(Object): (Promise&lt;Object[]&gt;\|Object[])` | the rows behind a cell (default: the rows in the page that match the cell's members) |
| `[members]` | `function(string): (Promise&lt;Array&lt;{text: string, count: number}&gt;&gt;\|Array)` | a field's members for its filter (default: the rows in the page) |
| `[phoneWidth=640]` | `number` | below this width the grid is drawn for a phone |
| `[autoHeight]` | `(boolean\|number)` | the host as tall as its rows (a number: up to that many, default 40, then it scrolls), wrapped rows counted at their own height: a short table on a page needs no hand-set height |
| `[fitRows]` | `number` | the host as tall as its rows, up to this many (then it scrolls): a screen's small table |
| `[pinnedTopRows]` | `Object[]` | rows kept under the headings as the others scroll (a spreadsheet's header rows): drawn by the columns' formats, classes and renderers, not sorted, filtered or counted; a click is pinnedCellClicked |
| `[getRowClass]` | `function(Object): ?string` | more classes for a leaf's row from its data |
| `[getRowData]` | `function(Object): ?Object&lt;string, *&gt;` | data-* attributes for a leaf's row ({key: 'A-1'}: data-key) |
| `[chrome=true]` | `boolean` | false: the grid without its layout's chrome (no command line, toolbar, wells or function keys; the status bar and Explain stay), for a small table inside a screen that has its own command line and keys |
| `[hierarchies]` | `Array&lt;{id: string, title: string, levels: Array&lt;{field: string, label: string}&gt;}&gt;` | the source's hierarchies (the server's catalogue): one item of the pickers each, its levels side by side in Rows or Columns with a level stepper |
| `[showAs]` | `Array&lt;{id: string, label: string, needs: ?string}&gt;` | the show-as forms the server computes (none: no Show value as) |
| `[views]` | `import('./drishti_grid-views.js').ViewsHook` | the View picker in front of the compact line (C): ready-made, my and shared views, Save view as… |
| `[customize=true]` | `boolean` | Customize › (and \) between the compact line and the panes |
| `[ribbon=true]` | `boolean` | false: the wells ribbon (Rows, Columns, Filters, Values) is not shown until Customize › (a list of records) |
| `[pivotToggle=true]` | `boolean` | false: no Pivot toggle in the toolbar (the host has its own way to the Pivot) |
| `[toolbarItems]` | `HTMLElement[]` | the host's own controls, drawn in the toolbar after the title (one toolbar, not two) |
| `[quietStatus=false]` | `boolean` | true: the status bar keeps the selection's figures and drops the row count the host shows itself |
| `[valueOptions]` | `function(Object, Object): {items: Array&lt;Object&gt;, run: function(string): void}` | a per-cell measure's options in its value menu (the risk measure lens: horizon, confidence, scenario set) |
| `[customFunctions]` | `Array&lt;{name: string, label: string}&gt;` | the custom functions the server has enabled, offered as ƒ in the value menus |
| `[formulaEditor]` | `function({formula: string, field: Object, value: Object, done: function(string, string): void}): void` | the host's formula editor for Custom ƒ… (default: a text field; the server checks the formula when it answers) |
| `[model]` | `GridModel` | draw this model rather than make one |
| `[chrome=true]` | `boolean` | false: the grid alone, without toolbar, wells, status bar or Explain drawer (a panel inside a page that has its own; the keys, menus and Explain hook still work) |

#### `ViewsHook` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `list` | `function(): Promise&lt;{ready: Array&lt;ViewEntry&gt;, mine: Array&lt;ViewEntry&gt;, shared: Array&lt;ViewEntry&gt;}&gt;` |  |
| `open` | `function(ViewEntry): void` | the host lays the view out (and says so) |
| `save` | `function(string, ('personal'\|'shared'), string): Promise&lt;ViewEntry&gt;` | name, scope, shared with (people or role:x) |
| `current` | `function(): ?{name: string, dirty: boolean}` | the view open now, and whether the layout changed since |
| `[revert]` | `function(): void` | back to the view as it was opened |
| `[title]` | `string` | the picker's words ("the layouts for this cube") |

#### `ViewEntry` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `name` | `string` |  |
| `[detail]` | `string` | what it shows (MGMT Desk › Book · risk measure, ES) |
| `[badge]` | `string` | personal, shared · desk head |

#### `GridOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `columns` | `import('./drishti_columns.js').ColumnDef[]` |  |
| `[rows]` | `Object[]` | client-side rows |
| `[datasource]` | `import('./drishti_server-rows.js').Datasource` | server-side rows (instead of rows) |
| `[getRowId]` | `function(Object, number): string` |  |
| `[layout='wells']` | `('wells'\|'panel'\|'terminal')` |  |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` |  |
| `[serverPivot]` | `function({view: Object}, AbortSignal, Object[]): Promise&lt;Object&gt;` | asks a server pivot (the body of the host's pivot query; the third argument: the rows in the page, for an inline pivot); needed for a pivot of server-side rows, for the non-additive totals of a local pivot, and for every pivot when clientAggregation is false |
| `[clientAggregation=true]` | `boolean` | false: the browser computes no figure (a server's policy): group figures and every pivot are the server's |
| `[explain]` | `function(Object): Promise&lt;*&gt;` | the Explain hook: given a cell's context, the explanation (a layout shows it) |
| `[rowSelection='multiple']` | `('single'\|'multiple'\|'none')` |  |
| `[blockSize]` | `number` | server-side rows per request |
| `[serverGroupTotals]` | `function({groupBy: string[], groups: Array&lt;{path: string[], columns: string[]}&gt;}): Promise&lt;Array&lt;{path: string[], values: Object}&gt;&gt;` | the server's figures of row groups for their non-additive columns (risk measure, ES), asked when grouping and again after updates (debounced) |
| `[live]` | `{asyncWaitMs: number, flashMs: number, serverDebounceMs: number}` | the live data's timings (drishti_grid-live.js) |
| `[editing]` | `{writeBack: function(Object): Promise&lt;Object&gt;, fourEyes: boolean, undoLimit: number}` | cell editing (drishti_grid-edit.js): the server's write-back hook (each edit transaction; it answers applied, refused or proposed), four eyes |
| `[locale]` | `string` | how typed and pasted numbers are read (de-DE: 1.250,5) |
| `[serverFuncs]` | `Array&lt;(string\|{name: string, label: string})&gt;` | aggregations only the server computes (median, var_samp, stddev_samp), offered in the wells and menus beside the browser's; a value with one is always asked of the server |
| `[valueFuncs]` | `string[]` | the browser's aggregations offered in the wells and menus (default: every one of VALUE_FUNCS; a server pivot offers those its server knows) |
| `[pivotFormat]` | `function(Object): ?(string\|Object\|function(*, Object): string)` | a pivot measure's format, given the answer's measure ({label, id, kind, unit, showAs}); default: its value column's |
| `[detail]` | `{render: function(Object, Document): (Node\|string), height: number, isMaster: function(Object): boolean}` | master-detail rows: a leaf row opens a detail panel under it (render: the row and the document to the panel's content; height in pixels, default 160; isMaster: which rows have one, default all); the twisty in the first cell, Alt+Down opens and Alt+Up closes the focused row's; a sort, a filter or a new answer closes them |
| `[decorateCell]` | `function(Object): ?{cls: string, title: string, style: Object&lt;string, string&gt;, before: Node, content: Node, after: (string\|Node)}` | a host's marks on a cell, given its context (cellContext with value and text): classes (a comment, a change since a date), a hover note, colours (color, background-color, font-weight, font-style: a conditional format), a node before the figure (an icon), a node in its place (a link holding the same text), and a node or words after it (a sparkline, a delta); it shows, it never changes a figure |
| `[treeData=false]` | `boolean` | the rows make a tree by their paths (getDataPath): nodes open and close, a node no row names carries its figures as a group (the server's when clientAggregation is false); the first shown column holds the node's key. With a datasource, the server answers the tree a level at a time (isServerSideGroup, getServerSideGroupKey) |
| `[getDataPath]` | `function(Object): string[]` | a row's path from the top (tree data) |
| `[isServerSideGroup]` | `function(Object): boolean` | tree data on server-side rows (treeData with a datasource): whether a row the server sent is a node that opens; opening it asks the server for its level with groupKeys = the node's path |
| `[getServerSideGroupKey]` | `function(Object): string` | tree data on server-side rows: a row's key at its level (the tree column shows it; a node's path is its ancestors' keys and this one) |
| `[groupDefaultExpanded=0]` | `number` | groups and tree nodes open down to this level (-1: all) |

#### `KeyResult` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `focus` | `?{row: number, col: number}` | the new focus (null: unchanged) |
| `action` | `?string` | what the layout does: select-row, toggle-row, select-all, extend-range, copy, edit, open, expand, collapse, expand-all, collapse-all, explain, clear, null |
| `handled` | `boolean` | whether the key was the grid's (the layout then prevents the browser's default) |

#### `WriteSpec` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `columns` | `Object&lt;string, {type: string, required: boolean, min: ?number, max: ?number, pattern: ?string, options: ?Array&lt;{value: *, label: string}&gt;}&gt;` |  |
| `reason` | `('none'\|'optional'\|'required')` |  |
| `key` | `string[]` | the key columns |
| `version` | `?string` | the row version column (null: the held changes' tray, `basedOn` is "held") |
| `decides` | `boolean` | the tray: the column `state` takes released or rejected |

#### `LiveSetOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `spec` | `Object` | the declaration as GET /live describes it (id, title, kind, columns, groupBy, subtotals, sort, links, editable, readOnly, fields, approval, reason, tray) |
| `api` | `Object` | httpLiveApi's shape |
| `channel` | `{subscribe: function(Object): function(): void}` | handlers hello, rows, resync, gone, error |
| `[layout='wells']` | `('wells'\|'panel'\|'terminal')` |  |
| `[navigate]` | `function(string): void` | where Pivot › goes (default: the page's address is set) |
| `[hrefOf]` | `function({kind: string, id: string}): ?string` | the host's link hook: where a record of the declaration's kind opens (none: the record panel has no Open link) |
| `[copy]` | `function(string): Promise&lt;void&gt;` | the clipboard (default: navigator.clipboard) |
| `[snapshotRows=5000]` | `number` | the most rows held; a larger set is windowed |
| `[onChart]` | `function({title: string, columns: Object[], rows: Object[]}): void` | when given, a Chart button hands the rows held (as the columns draw them) to it |
| `[keyField]` | `string` | STATIC MODE: the field that names a row (default: its place) |
| `[rowActions]` | `Array&lt;{label: string, run: function(Object): void}&gt;` | buttons beside the open record's links (the page decides what they do; given the grid's row) |
| `[offset=0]` | `number` | the first row read (a page of a larger set: the page's rows tick, the rest of the set is not held) |
| `[rows]` | `Object[]` | STATIC MODE: plain rows (no api, no channel needed): a result without a record key (an SQL answer, a preview). The rows are not merged and not edited; the panel shows the row's JSON. The spec may be omitted (the columns come from the rows) or given as {title, columns}. |

#### `LiveMessage` : `Object`

A feed message.

| Name | Type | Meaning |
|---|---|---|
| `type` | `('transaction'\|'dataChanged'\|'rows')` |  |
| `[add]` | `Object[]` |  |
| `[update]` | `Object[]` |  |
| `[remove]` | `Array&lt;string&gt;` |  |
| `[rows]` | `Object[]` |  |
| `[purge]` | `boolean` |  |
| `[keys]` | `string[]` |  |
| `[blocks]` | `number[]` |  |

#### `LiveFeed` : `Object`

A feed: subscribe(onMessage) gives every message and returns the function that stops it.

| Name | Type | Meaning |
|---|---|---|
| `subscribe` | `function(function(LiveMessage): void): function(): void` |  |

#### `PivotValue` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `measure` | `string` | the function's text: sum(NOTIONAL), count(), var(99, 1d) |
| `[as]` | `string` | its label (default: the text) |

#### `PivotView` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[source]` | `string` | the server's source (a local pivot does not need it) |
| `rows` | `string[]` | row dimensions, outermost first |
| `columns` | `string[]` | column dimensions |
| `values` | `PivotValue[]` |  |
| `[filters]` | `Object&lt;string, {in: string[], notIn: string[]}&gt;` | member filters |
| `[expanded]` | `Array&lt;{axis: string, path: Array&lt;Array&lt;string&gt;&gt;, by: ?string}&gt;` | the open nodes |
| `[expandTo]` | `{rows: number, columns: number}` | every node open down to this level (1: level one only) |
| `[sort]` | `Object&lt;string, {by: string, desc: boolean}&gt;` | per dimension: by "label" or a measure's label |
| `[top]` | `Object&lt;string, {n: number, by: string}&gt;` | per dimension: its top n, the rest in Others |
| `[subtotals='below']` | `('below'\|'above')` |  |
| `[valueFilters]` | `Array&lt;{dim: string, by: string, op: string, value: *, valueTo: *}&gt;` | keep a level's members whose figure passes |
| `[options]` | `Object&lt;string, string&gt;` | the server provider's options |

#### `CellRange` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `r1` | `number` | first display row (inclusive) |
| `r2` | `number` | last display row (inclusive) |
| `c1` | `number` | first shown column |
| `c2` | `number` | last shown column |

#### `BlockRequest` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `startRow` | `number` | the first row, inclusive |
| `endRow` | `number` | the last, exclusive |
| `sortModel` | `Array&lt;{colId: string, sort: string}&gt;` |  |
| `filterModel` | `Object&lt;string, Object&gt;` |  |
| `quickFilter` | `string` |  |
| `rowGroupCols` | `string[]` | the row group columns, outermost first |
| `groupKeys` | `string[]` | the members of the level asked for (its parents' values); [] for the top |
| `valueCols` | `Array&lt;{colId: string, aggFunc: string}&gt;` |  |
| `pivotCols` | `string[]` |  |
| `pivotMode` | `boolean` |  |
| `[treeData]` | `boolean` | tree data: groupKeys is the path of the node whose children are asked ([] for the top) |
| `[signal]` | `AbortSignal` |  |

#### `BlockAnswer` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` | the rows of the block (a group level's rows are its members: {[groupCol]: value, childCount, ...figures}) |
| `[rowCount]` | `number` | how many rows the level has, when known (else the model grows as blocks come back short) |

#### `Datasource` : `Object`

A data source: the one function the model calls.

| Name | Type | Meaning |
|---|---|---|
| `getRows` | `function(BlockRequest): Promise&lt;BlockAnswer&gt;` |  |

#### `TreeNode` : `Object`

A tree node.

| Name | Type | Meaning |
|---|---|---|
| `id` | `number` |  |
| `path` | `string[]` | the keys from the top |
| `depth` | `number` | path length less one |
| `row` | `number` | the row number it carries, or -1 for a node no row names |
| `children` | `TreeNode[]` |  |
| `aggregates` | `Object&lt;string, *&gt;` | a node without a row: its figures by column id |
| `serverCols` | `string[]` | the columns whose figures are the server's |
| `pendingServer` | `string[]` | those still waiting |

#### `WellValue` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `colId` | `string` |  |
| `aggFunc` | `string` | its function (custom: a formula) |
| `[args]` | `Array&lt;(string\|number)&gt;` | the function's arguments after the field (wavg: the weight field's id; percentile: q) |
| `[formula]` | `string` | a custom formula (Rachana, or a custom function's call), the measure's text as written |
| `[as]` | `string` | its label |
| `[showAs]` | `string` | how the server shows it (pct-grand, rank, diff:1:MONTH) |

#### `Hierarchy` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | MGMT |
| `title` | `string` | Management |
| `levels` | `Array&lt;{id: string, label: string}&gt;` | its level fields, top first (MGMT.DIVISION, MGMT.DESK, MGMT.BOOK) |

## drishti-tree

Bundle `elements/drishti-tree/drishti_tree.js`, global `Drishti.elements.tree`; requires drishti-core, drishti-inputs, drishti-grid.

### drishti_tree-model.js

#### `PATH_SEP`

The separator of a path's keys inside the library.

#### class `HierarchyModel`

The hierarchy: nodes, open state, search, measures (additive roll-ups; non-additive figures from the host) and the edit draft.

##### `new HierarchyModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `HierarchySource` |  |

##### `HierarchyModel.load(src)`

Reads the hierarchy again (the open state is kept for the ids still there).

| Parameter | Type | Meaning |
|---|---|---|
| `src` | `HierarchySource` | rows, root, or getPath (the field names of the first reading are kept) |

Returns `void`.

##### `HierarchyModel.addChildren(id, rows)`

The children the host gave for a node read as lazy (lazyField): rows with their ids, each under the node or under another of these rows named by its parent field; a row may be lazy in turn. The open state is kept.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `rows` | `Object[]` |  |

Returns `number`: how many nodes were added.

##### `HierarchyModel.childrenFailed(id, why)`

The host could not give a lazy node's children: the words shown in their place (not asked again until the data is read again).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `why` | `string` |  |

Returns `void`.

##### `HierarchyModel.hasChildren(id)`

Whether a node has children, or children to come (lazy).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

##### `HierarchyModel.node(id)`

A node by its id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?TreeNode`.

##### `HierarchyModel.all()`

Every node, depth first.

Returns `TreeNode[]`.

##### `HierarchyModel.size()`

The number of nodes.

Returns `number`.

##### `HierarchyModel.pathOf(id)`

The nodes from the root down to this one.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `TreeNode[]`.

##### `HierarchyModel.breadcrumbs(id)`

The breadcrumbs of a node: the labels from the root.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `string[]`.

##### `HierarchyModel.isUnder(id, ancestor)`

Whether a node is under another (or is it).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `ancestor` | `string` |  |

Returns `boolean`.

##### `HierarchyModel.measure(field)`

A measure by its field.

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `string` |  |

Returns `?TreeMeasure`.

##### `HierarchyModel.value(id, field)`

A node's figure of a measure: its own, the host's, or (additive) its children's sum; null while a non-additive figure waits.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `field` | `string` |  |

Returns `*`.

##### `HierarchyModel.isPending(id, field)`

Whether a node's non-additive figure is still waiting for the host.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `field` | `string` |  |

Returns `boolean`.

##### `HierarchyModel.childSum(id, field)`

The children's figures of a non-additive measure added up (null unless every child has one): shown beside the node's own figure, never as it.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `field` | `string` |  |

Returns `?number`.

##### `HierarchyModel.requests(ids)`

What the host must give: every node without a figure of a non-additive measure, with its path of ids.

| Parameter | Type | Meaning |
|---|---|---|
| `[ids]` | `string[]` | only these nodes (default: all) |

Returns `Array&lt;{id: string, path: string[], fields: string[]}&gt;`.

##### `HierarchyModel.invalidate(ids)`

Forgets the non-additive figures of some nodes (they changed: a move, a live update) so they are asked again.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

##### `HierarchyModel.setValues(answers)`

Puts the host's answers in (the figures of non-additive measures; any other field too).

| Parameter | Type | Meaning |
|---|---|---|
| `answers` | `Array&lt;{id: string, values: Object&lt;string, *&gt;}&gt;` |  |

Returns `number`: how many nodes took figures.

##### `HierarchyModel.isOpen(id)`

Whether a node is open.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

##### `HierarchyModel.toggle(id, open)`

Opens or closes a node (default: the other state).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` |  |

Returns `boolean`: whether it is open now.

##### `HierarchyModel.expandAll(o)`

Opens every node (under one, or everywhere), or down to a depth.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{under: string, depth: number}` |  |

Returns `void`.

##### `HierarchyModel.collapseAll()`

Closes every node but the roots.

Returns `void`.

##### `HierarchyModel.reveal(id)`

Opens the nodes above one so it shows.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

##### `HierarchyModel.visible()`

The nodes shown (each node whose ancestors are all open), depth first.

Returns `TreeNode[]`.

##### `HierarchyModel.search(q, o)`

Finds the nodes whose label, id or kind holds the words (each word, any case), and opens their branches.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |
| `[o]` | `{open: boolean, limit: number}` | open default true |

Returns `Array&lt;{id: string, label: string, breadcrumbs: string[]}&gt;`.

##### `HierarchyModel.moveProblem(id, to)`

Why a node cannot move under another, in words (null: it can).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `to` | `string` |  |

Returns `?string`.

##### `HierarchyModel.move(id, to)`

Moves a node under a new parent in the draft (shown at once, marked proposed; nothing is sent).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `to` | `string` |  |

Returns `{id: string, from: string, to: string}`: the move.

##### `HierarchyModel.undoMove()`

Undoes the draft's last move.

Returns `?{id: string, from: string, to: string}`: the move undone.

##### `HierarchyModel.proposal()`

The draft as one proposal for review: its moves with each node's label and breadcrumbs before and after.

Returns `{moves: Array&lt;{id: string, label: string, from: string, to: string, fromPath: string[], toPath: string[]}&gt;}`.

##### `HierarchyModel.discardMoves()`

Undoes every move of the draft.

Returns `number`: how many.

##### `HierarchyModel.commitMoves()`

The draft became the hierarchy (the host says it was approved): the marks go.

Returns `number`: how many moves.

##### `HierarchyModel.toJSON()`

The hierarchy nested, as JSON data (id, label, kind, the measures' figures, children).

Returns `Object[]`.

##### `HierarchyModel.toTable()`

One row per node (the path, id, kind and every measure), for drishti-core's toCsv.

Returns `import('../../drishti-core/src/drishti_files.js').ExportTable`.

### drishti_tree-layout.js

#### `orgLayout(model, o)`

The org chart's layout of the nodes shown.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_tree-model.js').HierarchyModel` |  |
| `[o]` | `OrgSizes` |  |

Returns `{boxes: Array&lt;{id: string, x: number, y: number, w: number, h: number, depth: number}&gt;, links: Array&lt;{from: string, to: string, shared: boolean, d: string}&gt;, width: number, height: number}`.

#### `partition(model, o)`

The partition of the sunburst and the icicle: each node's share of its parent by an additive measure, from a focus node down.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_tree-model.js').HierarchyModel` |  |
| `o` | `{sizeBy: string, focus: string, depth: number}` | sizeBy: the additive measure; focus: the centre (default the first root); depth: rings drawn below it (default 4) |

Returns `TreeSlice[]`.

#### `arcPath(cx, cy, r0, r1, a0, a1)`

The SVG path of a ring's slice.

| Parameter | Type | Meaning |
|---|---|---|
| `cx` | `number` |  |
| `cy` | `number` |  |
| `r0` | `number` | inner radius (0: a disc's slice) |
| `r1` | `number` | outer radius |
| `a0` | `number` | start, a share of the turn (0 at the top, clockwise) |
| `a1` | `number` | end |

Returns `string`.

#### `statusTone(n, bar)`

The tone of a node's bar: its status (the field `bar.status` of the node, a word the host's server gave, such as a limit's within, near or breach) in the bar's tones. The tree never makes a status of a figure: a node without one has no tone.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `?Object` | a TreeNode (its values first: a host's answer; else the row it was read from) |
| `bar` | `?{status: string, tones: Object&lt;string, string&gt;}` |  |

Returns `?string`: the tone's name, or null without a status (or one the tones do not name).

#### `nodeStatus(n, field, tones)`

The status word of a node (its own, the host's word: within, open, failed ...) and the tone the host's `tones` give it, for the chip drawn beside its label (the word is always shown: never the tone alone). The tree never makes a status; a node without one has no chip.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `?Object` | a TreeNode (its values first, else the row it was read from) |
| `[field='status']` | `string` | the node's field holding the word |
| `[tones]` | `Object&lt;string, string&gt;` | word to tone (good, warn, bad, info, muted ...); a word not named has no tone (muted) |

Returns `?{word: string, tone: ?string}`.

### drishti_tree-draw.js

#### `svg(doc, tag, attrs, kids)`

An SVG element.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `tag` | `string` |  |
| `[attrs]` | `Object&lt;string, *&gt;` |  |
| `[kids]` | `Array&lt;(Node\|string)&gt;` |  |

Returns `SVGElement`.

#### `nodeColour(c, n)`

A node's fill: the tone of its status on the colourBy measure's bar (none: the no-data colour), else its kind's colour of the palette.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `DrawContext` |  |
| `n` | `Object` | a TreeNode |

Returns `string`.

#### `drawOrg(doc, c)`

The org chart : an &lt;svg&gt; holding a group of boxes (role tree) and their links.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `c` | `DrawContext` |  |

Returns `{svg: SVGSVGElement, width: number, height: number, layer: SVGGElement}`.

#### `drawPartition(doc, c, shape, size)`

The sunburst or the icicle  of the partition by an additive measure.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `c` | `DrawContext` |  |
| `shape` | `('sunburst'\|'icicle')` |  |
| `size` | `{width: number, height: number}` |  |

Returns `{svg: SVGSVGElement, slices: Array&lt;Object&gt;, layer: SVGGElement}`.

#### `partitionTable(doc, c, slices)`

The text alternative of a partition: a table of each slice (its breadcrumbs, its size and share, and every measure).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `c` | `DrawContext` |  |
| `slices` | `Array&lt;Object&gt;` | TreeSlice[] |

Returns `HTMLTableElement`.

### drishti_tree-grid.js

#### `gridRows(model, o)`

The rows of the grid: one per node (its own row's fields, its path of keys (labels, made unique among siblings), its figures and its children's sums), and a waiting row under a lazy node (__wait: the node's id; its label the words given or why the children failed).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_tree-model.js').HierarchyModel` |  |
| `[o]` | `{lazyText: string}` | the waiting row's words (default "loading…") |

Returns `{rows: Object[], idByKeys: Map&lt;string, string&gt;, keysById: Map&lt;string, string[]&gt;}`.

#### class `TreeGrid`

The tree grid of a Tree: a drishti-grid Grid over the hierarchy.

##### `new TreeGrid(host, tree)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `tree` | `Object` | the Tree (its model, theme, text(), select(), explainNode(), proposeMove(), o) |

##### `TreeGrid.idOfRow(r)`

The node id of a display row.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `number` |  |

Returns `?string`.

##### `TreeGrid.syncOpen()`

The grid's open nodes as the model's.

Returns `void`.

##### `TreeGrid.refresh()`

The figures, the shape (a move) or the marks changed: the rows again.

Returns `void`.

##### `TreeGrid.repaint()`

Redraws the marks (a search, a selection).

Returns `void`.

##### `TreeGrid.select(id)`

Shows and selects a node's row.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

##### `TreeGrid.setDensity(d)`

The density.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `string` |  |

Returns `void`.

##### `TreeGrid.destroy()`

Takes the grid down.

Returns `void`.

### drishti_tree-hooks.js

#### `loadOpenChildren(tree)`

Asks the host for the children of every open lazy node not asked yet (TreeOptions.loadChildren); each answer joins the model, a failure is shown in the waiting row. A node read again (new data) while its answer is out is asked again.

| Parameter | Type | Meaning |
|---|---|---|
| `tree` | `Object` | the Tree (its model, o.loadChildren and the map of the answers out) |

Returns `number`: how many were asked now.

### drishti_tree-rdp.js

#### `rdpChildren(source, options)`

A `loadChildren` for a Tree, over an rdpSource (any object with getRows; the answer {rows, rowCount}). Called with no node (`fn.root()`) it reads the top level.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `{getRows: function(Object): Promise&lt;{rows: Object[], rowCount: ?number}&gt;}` |  |
| `options` | `RdpChildrenOptions` |  |

Returns `(function(import('./drishti_tree-hooks.js').TreeChildrenRequest): Promise&lt;Object[]&gt;)`: the hook; .root() reads the top level.

### drishti_tree-side.js

#### `sideContent(t)`

The side panel's content for a Tree.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `Object` | the Tree (model, selected, editing, mode, theme, text(), o) |

Returns `Node[]`.

#### `statusParts(t)`

The status line's parts for a Tree.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `Object` | the Tree |

Returns `Node[]`.

### drishti_tree-io.js

#### `TREE_EXPORTS`

The formats a tree exports.

#### `svgText(el, o)`

A drawing as SVG text.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `SVGSVGElement` |  |
| `[o]` | `{font: string, ground: string}` | the font family and the background drawn under it |

Returns `string`.

#### `pngOf(el, o)`

A drawing as a PNG data URL (2×).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `SVGSVGElement` |  |
| `[o]` | `{font: string, ground: string}` |  |

Returns `Promise&lt;string&gt;`.

#### `dataText(model, kind)`

The data of a hierarchy as text: CSV (a row per node) or JSON (nested).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_tree-model.js').HierarchyModel` |  |
| `kind` | `('csv'\|'json')` |  |

Returns `string`.

#### `keyMove(key, model, order, at, tree)`

Where a key moves in a drawn mode: the next node to focus, or an action.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` | the KeyboardEvent's key |
| `model` | `Object` | the HierarchyModel |
| `order` | `string[]` | the nodes in the order shown |
| `at` | `?string` | the node focused |
| `[tree=true]` | `boolean` | the org chart (→ and ← open, close and walk the tree); false: a partition (they move like ↓ and ↑) |

Returns `?{to: string, act: string}`: act: focus, open, close, expand-below, explain, select; null: not a key of the tree.

#### `exportTree(t, kind)`

Exports a Tree's drawing (png, svg: the org chart and the partitions) or its data (csv, json), through its download option (default drishti-core's download); the tree emits exported.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `Object` | the Tree |
| `kind` | `('png'\|'svg'\|'csv'\|'json')` |  |

Returns `Promise&lt;{name: string, content: string, type: string}&gt;`.

### drishti_tree-view.js

#### `TREE_MODES`

The modes of one tree: grid (the default), org (A), sunburst and icicle (C).

#### `TREE_EVENTS`

Every event a tree emits (on tree.events, and as drishti:&lt;kebab-name&gt; on its host).

#### class `Tree`

The tree: a hierarchy in one of four modes, with the plain JavaScript API every host uses (the web component wraps it).

##### `new Tree(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the tree fills |
| `options` | `TreeOptions` |  |

##### `Tree.text(field, v)`

A measure's figure as text, by its format.

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `string` |  |
| `v` | `*` |  |

Returns `string`.

##### `Tree.on(name, fn)`

Listens to an event of TREE_EVENTS.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`: stops listening.

##### `Tree.setNotices(list)`

Replaces the notices of the card chrome (facts about the whole tree).

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;{id: string, text: string, tone: string}&gt;` |  |

Returns `void`.

##### `Tree.askNow()`

Asks the host now for every non-additive figure the nodes lack.

Returns `Promise&lt;number&gt;`: how many nodes took figures.

##### `Tree.select(id, o)`

Selects a node (null: none), shows it and its breadcrumbs, shares it on the link's channel.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `?string` |  |
| `[o]` | `{silent: boolean, quiet: boolean, from: string}` | silent: not published on the bus; quiet: only marked (the host's own selection followed: nothing opened, no event, nothing announced) |

Returns `void`.

##### `Tree.find(q)`

Finds nodes by words: marks them, opens their branches, selects the first.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `Array&lt;{id: string, label: string, breadcrumbs: string[]}&gt;`.

##### `Tree.explainNode(id, field, fromGrid)`

Explains a node (its figure of a measure, or the node): the host's Explain hook, drawn in the side panel.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[field]` | `?string` | the measure |
| `[fromGrid]` | `boolean` | the grid asked (the grid shows nothing of its own) |

Returns `Promise&lt;*&gt;`.

##### `Tree.setMode(mode)`

Draws the tree in another mode (one engine: the open state, the selection and the draft stay).

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('grid'\|'org'\|'sunburst'\|'icicle')` |  |

Returns `void`.

##### `Tree.setDensity(d)`

Changes the density.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `('comfortable'\|'compact'\|'terminal')` |  |

Returns `void`.

##### `Tree.toggle(id, open)`

Opens or closes a node.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` |  |

Returns `void`.

##### `Tree.expandAll()`

Opens every node.

Returns `void`.

##### `Tree.collapseAll()`

Closes every node but the top.

Returns `void`.

##### `Tree.setData(data)`

New data (the open state and the selection kept where the ids remain); the host's figures asked again.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `import('./drishti_tree-model.js').HierarchySource` |  |

Returns `void`.

##### `Tree.setEditing(on)`

Turns the edit mode on or off (default: the other state).

| Parameter | Type | Meaning |
|---|---|---|
| `[on]` | `boolean` |  |

Returns `void`.

##### `Tree.proposeMove(id, to)`

Proposes a move (the edit mode): drawn at once as a draft; the proposal event carries every move so far.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `to` | `string` | the new parent |

Returns `boolean`: whether it was taken (a refused move says why: moveRefused).

##### `Tree.proposal()`

The draft's proposal (its moves).

Returns `{moves: Array&lt;Object&gt;}`.

##### `Tree.undoMove()`

Undoes the last proposed move.

Returns `void`.

##### `Tree.applyProposal()`

The host's approval came: the draft becomes the hierarchy.

Returns `void`.

##### `Tree.discardProposal()`

The draft is thrown away.

Returns `void`.

##### `Tree.exportAs(kind)`

Exports the drawing (png, svg: the org chart and the partitions) or the data (csv, json).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `('png'\|'svg'\|'csv'\|'json')` |  |

Returns `Promise&lt;{name: string, content: string, type: string}&gt;`.

##### `Tree.destroy()`

Takes the tree down.

Returns `void`.

### drishti_tree-panel.js

#### `PANEL_MODES`

The modes of a table tree: the tree grid (the default) and the org chart.

#### `readTableTree(table)`

Reads a server's tree table (table.tbl-tree: tr[data-depth] rows; the first cell's toggle, .tr-tog, says whether it is open).

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `HTMLTableElement` |  |

Returns `TableTree`.

#### `isChain(rows)`

Whether a tree is one chain: one top row and every row with at most one row under it (an org chart reads it better than a table).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `TableTreeRow[]` |  |

Returns `boolean`.

#### class `TreePanel`

A table tree: the tree grid or the org chart of a server's tree table, with the mode switch and the filter box.

##### `new TreePanel(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the panel fills |
| `options` | `{tree: TableTree, mode: string, label: string, search: boolean, density: string, fitRows: number, state: TreePanelState, onState: function(TreePanelState): void}` | mode: grid, org, or auto (the default: org for a chain); search default true |

##### `TreePanel.setMode(mode)`

Draws the rows in another mode (the open rows and the filter stay).

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('grid'\|'org')` |  |

Returns `void`.

##### `TreePanel.filter(q)`

Keeps the rows that match the words and their ancestors (empty: every row).

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

##### `TreePanel.toggle(id, open)`

Opens or closes a row.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` | default: the other state |

Returns `void`.

##### `TreePanel.getState()`

What the panel keeps for the next drawing of the same table.

Returns `TreePanelState`.

##### `TreePanel.destroy()`

Takes the panel down.

Returns `void`.

#### `treeTables(scope, options)`

Draws every server tree table under a scope (table.tbl-tree not yet drawn) as a table tree: the panel goes before the table's wrapper, which stays in the page hidden (print, no scripts). Panels whose table left the page are taken down on the next call.

| Parameter | Type | Meaning |
|---|---|---|
| `scope` | `ParentNode` | a view, a panel a live patch replaced, a shadow root |
| `[options]` | `{memory: Object&lt;string, TreePanelState&gt;, scope: string, density: string, live: TreePanel[], address: TreeAddress}` | memory: the state by table (kept by the host across calls, so a live patch keeps the mode, the open rows and the filter); scope: a prefix of the keys (the page's address); live: the panels drawn before (those whose table left the page are destroyed); address: the host's page address, which carries each panel's filter (a link or a reload shows the same rows) |

Returns `TreePanel[]`: the panels drawn now and still in the page.

### drishti_tree-nodes.js

#### `flattenTree(nodes, closed)`

Nested nodes as visible rows (depth first), with their level, parent and position.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |
| `[closed]` | `Set&lt;string&gt;` | the ids of closed branches |

Returns `Array&lt;{node: OutlineNode, level: number, parent: ?string, index: number, size: number}&gt;`.

#### `findNode(nodes, id)`

Where a nested node is: its parent's id (null at the top), its list and its index.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |
| `id` | `string` |  |

Returns `?{parent: ?string, list: OutlineNode[], index: number, node: OutlineNode}`.

#### `isWithin(nodes, id, of)`

Whether `id` is `of` or inside it.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |
| `id` | `string` |  |
| `of` | `string` |  |

Returns `boolean`.

#### `moveNode(nodes, id, target, where)`

A nested node moved before or after another, or inside it (as its last child): a new tree (the given one is not changed), or null when the move is impossible (onto itself, or into its own branch).

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |
| `id` | `string` |  |
| `target` | `string` |  |
| `where` | `('before'\|'after'\|'inside')` |  |

Returns `?OutlineNode[]`.

#### `nodesSource(nodes)`

Nested nodes as an outline's hierarchy: rows naming their parent, each keeping its node's own fields (its children left out).

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |

Returns `import('./drishti_tree-model.js').HierarchySource`.

### drishti_tree-outline.js

#### `OUTLINE_TONES`

The tones a mark may take.

#### `outlineFilter(model, q, textOf)`

The filter of an outline: the nodes whose words hold every word of the query (any case), and the nodes to keep (those and every node above them). An empty query keeps everything (keep null).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `HierarchyModel` |  |
| `q` | `string` |  |
| `[textOf]` | `function(import('./drishti_tree-model.js').TreeNode): string` | default: label, id and kind |

Returns `{hits: string[], keep: ?Set&lt;string&gt;}`.

#### `outlineKey(key, model, order, at)`

What a key does on an outline's focused node: keyMove's tree keys, with Enter and Space opening or closing a node with children and showing the detail of one without.

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string` |  |
| `model` | `HierarchyModel` |  |
| `order` | `string[]` | the ids of the rows shown, top to bottom |
| `at` | `string` | the focused node |

Returns `?{to: string, act: ('focus'\|'open'\|'close'\|'detail')}`.

#### class `TreeOutline`

The outline: a hierarchy as a compact tree grid (a Tree without its chrome), with marks, a hiding filter, a tree's keys and a detail; for a designer, a Selection followed both ways and moves by drag or Alt+arrows. Its rows carry data-node (the node's id) and the host's data-* attributes. Events (on): move {id, target, where, parent}, open {id} (Enter on a node without children, a double click), toggle {id, open}.

##### `new TreeOutline(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the outline fills |
| `options` | `OutlineOptions` |  |

##### `TreeOutline.on(name, fn)`

Listens to one of its events (move, open, toggle); answers the function that stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `TreeOutline.setNodes(nodes)`

New nested nodes (the design changed): the open state kept, the filter applied again, the selection shown.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |

Returns `void`.

##### `TreeOutline.setData(data)`

New data: the open state kept for the nodes still there (opened by openDepth when none is), the filter applied again.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `import('./drishti_tree-model.js').HierarchySource` |  |

Returns `void`.

##### `TreeOutline.filter(q)`

Keeps the nodes whose words hold the query and the nodes above them (an empty query: every node); their branches open.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `string[]`: the ids of the matching nodes.

##### `TreeOutline.expandAll()`

Opens every node.

Returns `void`.

##### `TreeOutline.collapseAll()`

Closes every node: the top level shows.

Returns `void`.

##### `TreeOutline.nodeAt(el)`

The node of an element inside the outline (a row's cell, its marks), for a host's drag or menu.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `?Element` |  |

Returns `?import('./drishti_tree-model.js').TreeNode`.

##### `TreeOutline.shownIds()`

The ids of the rows shown, top to bottom.

Returns `string[]`.

##### `TreeOutline.focusedId()`

The focused node's id (the grid's focus), or null.

Returns `?string`.

##### `TreeOutline.focusNode(id)`

Moves the grid's focus to a node's row.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

##### `TreeOutline.showDetail(id)`

Shows a node's detail under the tree (the detail option); nothing when the node has none.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`: whether a detail shows.

##### `TreeOutline.closeDetail()`

Closes the detail.

Returns `void`.

##### `TreeOutline.requestMove(id, target, where)`

Asks for a move: the host's canDrop decides, the "move" event asks the host to do it (the outline changes when the host gives it the new nodes).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `target` | `string` |  |
| `where` | `('before'\|'after'\|'inside')` |  |

Returns `boolean`: whether it was asked.

##### `TreeOutline.destroy()`

Takes the outline down.

Returns `void`.

### drishti_tree-element.js

#### `TREE_ELEMENT`

The element's tag name.

#### `defineTreeElement(registry, win)`

Defines &lt;drishti-tree&gt; in a registry (once; the bundle does it when it loads in a page).

| Parameter | Type | Meaning |
|---|---|---|
| `[registry]` | `CustomElementRegistry` | default: the window's |
| `[win]` | `Window` | the window whose HTMLElement the element extends |

Returns `boolean`: whether it was defined now.

### drishti_spans-model.js

#### `SPAN_MODES`

The modes of one spans component.

#### `SPAN_TONES`

The tones a span's status may be drawn in (a status word maps to one through options.tones).

#### class `SpansModel`

The spans' state: rows, open state, window (zoom and pan), the cut line, and the layout of a window as pure data.

##### `new SpansModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `SpansModelOptions` |  |

##### `SpansModel.all()`

Every span, in start order (the longer first on a tie).

Returns `Object[]`.

##### `SpansModel.span(id)`

One span by id, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`.

##### `SpansModel.endOf(s)`

The end of a span: its own, or now while it is open.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `Object` |  |

Returns `number`.

##### `SpansModel.duration(s)`

The span's duration in the host's unit.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `Object` |  |

Returns `number`.

##### `SpansModel.hasOpen()`

Whether any span is open (the view then asks again as time passes).

Returns `boolean`.

##### `SpansModel.onChange(fn)`

Listens to every change (a transaction, open, window, cut, mode).

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object): void` |  |

Returns `function(): void`: stops it.

##### `SpansModel.applyTransaction(t)`

Adds, updates and removes spans in one go (a live trace). An update merges the given fields; removing a span removes its children.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `{add: Span[], update: Span[], remove: string[]}` |  |

Returns `{added: number, updated: number, removed: number}`.

##### `SpansModel.setMode(mode)`

Changes the mode: the same rows drawn another way.

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('tree'\|'gantt'\|'timeline')` |  |

Returns `string`: the mode now.

##### `SpansModel.isOpen(id)`

Whether a span is open to show its children.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

##### `SpansModel.toggle(id, open)`

Opens or closes a span.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` | default: toggles |

Returns `boolean`: the new state.

##### `SpansModel.expandTo(depth)`

Opens every span down to a depth.

| Parameter | Type | Meaning |
|---|---|---|
| `depth` | `number` | 0: none, -1 or Infinity: all |

Returns `void`.

##### `SpansModel.reveal(id)`

Opens the ancestors of a span so it shows.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

##### `SpansModel.visible()`

The rows shown, top to bottom: each with its depth and whether it has children and is open.

Returns `Array&lt;{span: Object, depth: number, kids: number, open: boolean}&gt;`.

##### `SpansModel.extent()`

The time all spans cover (open ones to now).

Returns `[number, number]`.

##### `SpansModel.window()`

The window shown: the one set by zoom and pan, else all of it.

Returns `[number, number]`.

##### `SpansModel.zoom(factor, about)`

Zooms the window about a time.

| Parameter | Type | Meaning |
|---|---|---|
| `factor` | `number` | above 1 zooms in, below 1 out |
| `[about]` | `number` | a time (default: the middle) |

Returns `[number, number]`: the window.

##### `SpansModel.pan(dt)`

Moves the window by a time (positive: later), kept within the spans' extent.

| Parameter | Type | Meaning |
|---|---|---|
| `dt` | `number` |  |

Returns `[number, number]`.

##### `SpansModel.setWindow(t0, t1)`

Shows a given window (or all: no arguments).

| Parameter | Type | Meaning |
|---|---|---|
| `[t0]` | `number` |  |
| `[t1]` | `number` |  |

Returns `[number, number]`.

##### `SpansModel.setCut(t)`

Puts the cut line at a time (null: removes it).

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `?number` |  |

Returns `?number`.

##### `SpansModel.atCut()`

The spans running at the cut line (start at or before it, end after it).

Returns `Object[]`.

##### `SpansModel.figure(id, field)`

A figure of a span: its own, or (additive, none of its own) the sum of its children's; a non-additive one is never summed. A restricted value makes a sum restricted.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `field` | `string` |  |

Returns `{value: *, own: boolean, additive: boolean}`.

##### `SpansModel.layout(rows, width, first)`

The layout of the visible rows in a window, as pure data: a bar per row (x and width in pixels, clipped to the window), markers, and in mode gantt the links from the end of what a span waits for to its start.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Array&lt;{span: Object, depth: number}&gt;` | from visible(), or a slice of it |
| `width` | `number` | pixels the axis is wide |
| `[first=0]` | `number` | the index of rows[0] in the whole list (its y) |

Returns `{t0: number, t1: number, bars: Object[], links: Object[], cutX: ?number}`.

##### `SpansModel.timeAt(x, width)`

The time under a pixel of the axis.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `width` | `number` |  |

Returns `number`.

##### `SpansModel.table()`

Every span as a table, the text alternative of the drawing: path, kind, start and end as offsets from the first start, duration, status, one column per figure. A restricted value stays restricted (the caller writes it).

Returns `{head: string[], rows: Array&lt;Array&lt;*&gt;&gt;}`.

#### `spanTime(v)`

A time as a number: a number stays, a date text is read (milliseconds since the epoch), anything else is NaN.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `number`.

#### `axisTicks(t0, t1, count)`

The steps of a shared axis: round ticks (1, 2 or 5 times a power of ten) inside a window.

| Parameter | Type | Meaning |
|---|---|---|
| `t0` | `number` | window start |
| `t1` | `number` | window end |
| `[count=6]` | `number` | about how many ticks |

Returns `number[]`.

### drishti_spans-view.js

#### `SPANS_EVENTS`

Every event the spans component emits (on spans.events, and as drishti:spans-&lt;kebab-name&gt; on its host).

#### class `Spans`

The spans component: a trace, a Gantt chart or a timeline of rows on one shared time axis, with the plain JavaScript API every host uses (the web component wraps it).

##### `new Spans(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element it fills |
| `options` | `SpansOptions` |  |

##### `Spans.timeText(t)`

The text of a time on the axis: its offset from the first start.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `number` |  |

Returns `string`.

##### `Spans.toggle(id, open)`

Opens or closes a span.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[open]` | `boolean` |  |

Returns `void`.

##### `Spans.select(id, o)`

Selects a span (null: none) and says it.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `?string` |  |
| `[o]` | `{silent: boolean}` |  |

Returns `void`.

##### `Spans.setMode(mode)`

Changes the mode.

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('tree'\|'gantt'\|'timeline')` |  |

Returns `void`.

##### `Spans.zoom(factor, about)`

Zooms about the middle or a time.

| Parameter | Type | Meaning |
|---|---|---|
| `factor` | `number` |  |
| `[about]` | `number` |  |

Returns `void`.

##### `Spans.pan(fraction)`

Pans by a fraction of the window (negative: earlier).

| Parameter | Type | Meaning |
|---|---|---|
| `fraction` | `number` |  |

Returns `void`.

##### `Spans.reset()`

Shows all of the time again.

Returns `void`.

##### `Spans.setCut(t)`

Puts the cut line at a time (null: removes it) and says what was running there.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `?number` |  |

Returns `void`.

##### `Spans.applyTransaction(t)`

Adds, updates and removes spans (a live trace).

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `{add: Array, update: Array, remove: string[]}` |  |

Returns `Object`.

##### `Spans.destroy()`

Stops the clock and the watchers and empties the host.

Returns `void`.

### drishti_spans-element.js

#### `SPANS_ELEMENT`

The element's tag name.

#### `defineSpansElement(registry, win)`

Defines &lt;drishti-spans&gt; in a registry (once; the bundle does it when it loads in a page).

| Parameter | Type | Meaning |
|---|---|---|
| `[registry]` | `CustomElementRegistry` | default: the window's |
| `[win]` | `Window` | the window whose HTMLElement the element extends |

Returns `boolean`: whether it was defined now.

### drishti_decomposition.js

#### class `Decomposition`

The tree: the root's column, then one column per open split.

##### `new Decomposition(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `DecompositionOptions` |  |

##### `Decomposition.load(depth, split, path)`

Asks column depth anew (its split changed, or its parent was opened), drops those to its right.

| Parameter | Type | Meaning |
|---|---|---|
| `depth` | `number` |  |
| `split` | `?string` |  |
| `path` | `Array&lt;{field: string, value: string}&gt;` |  |

Returns `void`.

##### `Decomposition.open(depth, index)`

Opens a member (its children below, by the next unused split or the one already chosen).

| Parameter | Type | Meaning |
|---|---|---|
| `depth` | `number` |  |
| `index` | `number` |  |

Returns `void`.

##### `Decomposition.splitBy(depth, field)`

Splits column depth by a dimension.

| Parameter | Type | Meaning |
|---|---|---|
| `depth` | `number` |  |
| `field` | `?string` |  |

Returns `void`.

##### `Decomposition.draw()`

Draws the whole strip (columns, then the links over them).

Returns `void`.

##### `Decomposition.resize()`

Draws again at the size the host now has.

Returns `void`.

##### `Decomposition.dispose()`

Empties the host.

Returns `void`.

### drishti_index.js

#### `install(root)`

Starts drishti-tree in a page (the bundle calls it when it loads): defines &lt;drishti-tree&gt;.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

### drishti_sequence.js

#### `SEQUENCE_PART`

The part's name.

#### `SEQUENCE_EVENTS`

The events a Sequence emits.

#### `SEQUENCE_LINES`

Line styles of a status (line style and glyph, never colour alone).

#### `SEQUENCE_ENDS`

Arrow ends of a status.

#### `SEQUENCE_ELEMENT`

The custom element's tag.

#### `install(root)`

Defines &lt;drishti-sequence&gt; in a page (a part has no install hook: this runs when the part loads in a window).

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

### Types of drishti-tree

#### `DecompositionAnswer` : `Object`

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

#### `DecompositionOptions` : `Object`

The options of a decomposition tree.

| Name | Type | Meaning |
|---|---|---|
| `title` | `string` | the measure's name (the root box and the first heading) |
| `splits` | `Array&lt;{field: string, label: string}&gt;` | the dimensions the reader may split by |
| `load` | `function({split: ?string, path: Array&lt;{field: string, value: string}&gt;}): Promise&lt;DecompositionAnswer&gt;` | one node's answer, asked of the host |
| `[first]` | `string[]` | the dimensions the columns start with (default: none open, the reader picks) |
| `[format]` | `function(?number, string): string` | a figure in words, given the value and the unit (default: compact) |

#### `SequenceLifeline` : `Object`

One lifeline as laid out.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the participant's id, or "group:&lt;name&gt;" for a folded group |
| `x` | `number` | its centre in pixels |
| `label` | `string` |  |
| `folded` | `boolean` | a group drawn as one lifeline |
| `group` | `?string` | the group the participant is in |
| `badge` | `number` | events inside a folded group (between its own members) |

#### `SequenceRow` : `Object`

One event row as laid out.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `y` | `number` | top of its row in pixels |
| `fromX` | `number` |  |
| `toX` | `number` |  |
| `self` | `boolean` | an arrow on its own lifeline |
| `line` | `string` | 'solid', 'dashed' or 'dotted' |
| `end` | `string` | 'arrow', 'cross' or 'none' |
| `glyph` | `string` | the arrow head of the kind ('arrow', 'open', 'dot', 'square', 'none') |
| `tone` | `?string` |  |
| `label` | `*` | a text or a restricted value |
| `critical` | `boolean` |  |
| `selected` | `boolean` |  |
| `broken` | `boolean` | the time axis was pushed down here to keep two events apart |

#### `SequenceParticipant` : `Object`

One participant (a lifeline). Order given is left to right; absent, derived from the events in first-seen order.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `[group]` | `string` | participants with the same group fold into one lifeline when `groups: 'folded'` |

#### `SequenceEvent` : `Object`

One event (an arrow between two lifelines, or a self event when `to` is absent or equals `from`).

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `from` | `string` | participant id |
| `[to]` | `string` |  |
| `at` | `number` | time (epoch ms) or an ordinal; ties keep input order |
| `[kind]` | `string` | a host word, a key of `kinds` |
| `label` | `string` | may be a restricted value |
| `[status]` | `string` | a host word, a key of `statuses` |
| `[tone]` | `string` | a SPAN_TONES member |
| `[link]` | `string` |  |
| `[values]` | `Object&lt;string, *&gt;` |  |

#### `SequenceOptions` : `Object`

The options of `new Sequence(host, options)` (contract C2 of the wave-2 specs; lane T builds it, drishti-views' `sequence` kind calls it). Host words (kinds, statuses, tones) are data: the library holds no domain vocabulary.

| Name | Type | Meaning |
|---|---|---|
| `[participants]` | `SequenceParticipant[]` |  |
| `events` | `SequenceEvent[]` |  |
| `[axis]` | `'time'\|'ordinal'` | default 'ordinal' (equal steps in `at` order) |
| `[kinds]` | `Object&lt;string, {label: string, glyph?: 'arrow'\|'open'\|'dot'\|'square'\|'none'}&gt;` | default one kind, arrow |
| `[statuses]` | `Object&lt;string, {label: string, tone?: string, line?: 'solid'\|'dashed'\|'dotted', end?: 'arrow'\|'cross'\|'none'}&gt;` |  |
| `[critical]` | `string[]` | event ids drawn emphasised and listed first in the table alternative |
| `[groups]` | `'open'\|'folded'` |  |
| `[now]` | `function(): number` |  |
| `[unit]` | `string` |  |
| `[density]` | `string` |  |
| `[live]` | `{throttleMs: number}` | default 200 |
| `[height]` | `number` | the view's height in pixels (default 420) |
| `[label]` | `string` | the name of the list for a screen reader (default "Sequence diagram") |
| `[formatTime]` | `function(number): string` | a time as text (default: the unit, an ISO time for epoch milliseconds, else the number) |

#### `Span` : `Object`

One span.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[parent]` | `?string` | the id of the span it is under (mode tree and gantt) |
| `label` | `(string\|Object)` | its words (a restricted value draws the restricted chip) |
| `[kind]` | `string` | what it is (a call, a load, a task); the kind is the host's word |
| `start` | `(number\|string)` | a number in the host's unit or a date text |
| `[end]` | `?(number\|string)` | when it ended; none: the span is open and grows to now |
| `[status]` | `string` | a word the host maps to a tone (options.tones) |
| `[after]` | `string[]` | the ids this span waits for (a dependency; drawn in mode gantt) |
| `[markers]` | `Array&lt;{at: (number\|string), label: string, tone: string}&gt;` | points in time on the span (a log line, an error) |
| `[values]` | `Object&lt;string, *&gt;` | its figures by field name (a restricted value allowed) |

#### `SpanMeasure` : `Object`

A figure of a span.

| Name | Type | Meaning |
|---|---|---|
| `field` | `string` | the key in span.values |
| `[label]` | `string` |  |
| `[additive=true]` | `boolean` | false: never summed, marked with a lozenge, empty on a parent that has none of its own |
| `[format]` | `function(*): string` |  |

#### `SpansModelOptions` : `Object`

The options of the spans model.

| Name | Type | Meaning |
|---|---|---|
| `rows` | `Span[]` |  |
| `[mode='tree']` | `('tree'\|'gantt'\|'timeline')` |  |
| `[measures]` | `SpanMeasure[]` |  |
| `[now]` | `function(): number` | the clock open spans grow to (default: Date.now; a number in the host's unit) |
| `[tones]` | `Object&lt;string, string&gt;` | status word to tone, added to the defaults |
| `[openDepth=1]` | `number` | spans open down to this depth at the start (-1: all) |

#### `SpansOptions` : `Object`

The options of the spans component.

| Name | Type | Meaning |
|---|---|---|
| `rows` | `import('./drishti_spans-model.js').Span[]` | the spans |
| `[mode='tree']` | `('tree'\|'gantt'\|'timeline')` | trace (parents above children), gantt (plus dependencies), timeline (parents ignored) |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` |  |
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

#### `DrawContext` : `Object`

What a drawing needs: the model, the theme, the formatter of each measure, the view's state.

| Name | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_tree-model.js').HierarchyModel` |  |
| `theme` | `import('../../drishti-core/src/drishti_visual.js').VisualTheme` |  |
| `text` | `function(string, *): string` | a measure's figure as text (field, value) |
| `selected` | `?string` |  |
| `hits` | `Set&lt;string&gt;` | the search's matches |
| `colourBy` | `?string` | the measure whose bar's status colours a node (else its kind) |
| `shown` | `string[]` | the measures a box shows |
| `sizeBy` | `?string` | the additive measure of the partition |
| `focus` | `?string` | the partition's centre |
| `editing` | `boolean` |  |
| `[status]` | `{field: string, tones: Object&lt;string, string&gt;}` | where a node's status word is and its tones (the chip beside the label) |
| `[sizes]` | `Object` | OrgSizes |

#### `TreeGridHooks` : `Object`

The tree grid's hooks for a host (TreeOptions.grid).

| Name | Type | Meaning |
|---|---|---|
| `[labelColumn]` | `Object` | drishti-grid ColumnDef properties for the node's column (header, width, pinned, cellRenderer given {value, text, row, doc}: the row carries the node's own row's fields) |
| `[columns]` | `Object[]` | more drishti-grid ColumnDefs after the measures', reading the node's own row's fields (valueGetter, format (value, row), cellClass, cellRenderer); left empty on a waiting row |
| `[rowClass]` | `function(Object): ?string` | more classes for a node's row, from the node's own row (and __id, the node's id) |
| `[rowData]` | `function(Object): ?Object&lt;string, *&gt;` | data-* attributes for a node's row ({key: 'A-1'}: data-key) |
| `[widths]` | `Object&lt;string, number&gt;` | column widths by column id (the node's column is __label, a measure's its field) |
| `[onResize]` | `function(Object&lt;string, number&gt;): void` | a column was resized: every column's width by id (for the host to keep) |
| `[fitRows]` | `number` | the grid as tall as its rows, up to this many (then it scrolls) |
| `[phoneWidth]` | `number` | below this width the grid is drawn for a phone (drishti-grid's; 1: never, a narrow panel is not a phone) |

#### `TreeChildrenRequest` : `Object`

What the host's loadChildren hook is given.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the node's id |
| `label` | `string` |  |
| `kind` | `string` |  |
| `path` | `string[]` | the ids from the top |
| `data` | `Object` | the node's own row |

#### `OrgSizes` : `Object`

The org chart's sizes.

| Name | Type | Meaning |
|---|---|---|
| `[boxW=176]` | `number` | a box's width |
| `[boxH=74]` | `number` | a box's height |
| `[gapX=18]` | `number` | between boxes side by side |
| `[gapY=46]` | `number` | between levels |

#### `TreeSlice` : `Object`

A slice of the partition: a node's share of the whole, from a0 up to (not including) a1, (0 to 1) and its ring (depth below the focus).

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `a0` | `number` |  |
| `a1` | `number` |  |
| `depth` | `number` |  |
| `value` | `number` | the node's size (its leaves' figures added up) |

#### `TreeMeasure` : `Object`

A measure of the nodes.

| Name | Type | Meaning |
|---|---|---|
| `field` | `string` | the node's property |
| `[label]` | `string` | its heading (default: the field) |
| `[format]` | `(string\|Object\|function(*): string)` | a drishti-core named format (compact, amount0, pct1 ...), money, percent ... |
| `[additive=true]` | `boolean` | false: never summed here (◆); a node's figure is the host's (TreeOptions.measures hook) |
| `[rollup=true]` | `boolean` | an additive measure: a node with no figure of its own shows its children's sum |
| `[childSum=false]` | `boolean` | a non-additive measure: show the children's figures added up beside it (Σ children, not a figure of the measure: the gap is the diversification) |
| `[bar]` | `{status: string, tones: Object&lt;string, string&gt;, max: number}` | draw the figure as a bar (a ratio such as a limit's use): its tone the node's status (the field `status` names, the host's word such as within, near or breach) in `tones` (status to tone: good, warn, bad ...), none without a status; words (status to the legend's words); max the full bar (default 1) |
| `[column]` | `Object` | drishti-grid ColumnDef properties for its column in the tree grid (header, width, format (value, row), cellClass, cellRenderer: drawn where the tree draws nothing of its own, the waiting mark and the bar) |

#### `TreeNode` : `Object`

A node of the hierarchy.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `kind` | `string` | its type (a level's name: division, desk, book ...) |
| `parent` | `?TreeNode` |  |
| `children` | `TreeNode[]` |  |
| `also` | `string[]` | further parents' ids (a DAG), shown, never walked |
| `depth` | `number` | 0 at the root |
| `values` | `Object&lt;string, *&gt;` | the measures' figures by field (the data's, the host's answers and the roll-ups) |
| `data` | `Object` | the row it was read from |
| `moved` | `boolean` | part of the draft proposal |
| `lazy` | `boolean` | its children come later, from the host (TreeOptions.loadChildren), the first time it opens |
| `lazyError` | `?string` | why its children did not come (shown in their place) |

#### `HierarchySource` : `Object`

How a hierarchy is read.

| Name | Type | Meaning |
|---|---|---|
| `[rows]` | `Object[]` | rows naming their parent (parentField), or each with a path (pathField or getPath) |
| `[root]` | `Object` | nested: a node with its children (childrenField) |
| `[idField='id']` | `string` |  |
| `[parentField='parent']` | `string` |  |
| `[labelField='label']` | `string` |  |
| `[kindField='kind']` | `string` |  |
| `[childrenField='children']` | `string` |  |
| `[alsoField='also']` | `string` | further parents' ids (a DAG) |
| `[getPath]` | `function(Object): string[]` | a row's path of ids or names from the top (instead of parentField) |
| `[lazyField='lazy']` | `string` | a row's field that is true when the node has children the host gives later (addChildren) |
| `[measures]` | `TreeMeasure[]` |  |

#### `OutlineNode` : `Object`

A nested node of an outline (OutlineOptions.nodes).

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `[detail]` | `string` | a short note after the label (its kind, "opens on a click"): a muted mark |
| `[icon]` | `string` | the classes of an icon before the label |
| `[children]` | `OutlineNode[]` |  |
| `[fixed]` | `boolean` | cannot be dragged (a heading, a "drop here" row: still a place to drop on) |
| `[cls]` | `string` | more classes on its row (the host's look: a drop row, a heading) |
| `[attrs]` | `Object&lt;string, string&gt;` | the host's own data-* attributes on its row (its selectors: data-panel="trades"); other names are left out, the row's role and state stay the outline's |

#### `OutlineMark` : `Object`

A mark after a node's label.

| Name | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[tone='muted']` | `('muted'\|'accent'\|'link'\|'good'\|'warn'\|'bad')` |  |
| `[badge=false]` | `boolean` | drawn as a pill (a role, a state) rather than plain words |
| `[title]` | `string` | the words on hover (the reason, the whole text of a clipped mark) |
| `[mono=false]` | `boolean` | in the monospace face (a type, an example value) |
| `[clip=false]` | `boolean` | long text cut with an ellipsis |
| `[href]` | `string` | a link (Move to the model): drawn after the line, outside its button |
| `[attrs]` | `Object&lt;string, string&gt;` | the host's data-* attributes on the mark (its selectors) |

#### `OutlineAction` : `Object`

A small button after a node's line.

| Name | Type | Meaning |
|---|---|---|
| `label` | `string` | its words (a screen reader's name; the text when no icon) |
| `[text]` | `string` | what it shows (default: the label) |
| `[title]` | `string` |  |
| `[disabled]` | `boolean` |  |
| `[attrs]` | `Object&lt;string, string&gt;` | the host's data-* attributes |
| `run` | `function(import('./drishti_tree-model.js').TreeNode): void` |  |

#### `OutlineOptions` : `Object`

The options of an outline.

| Name | Type | Meaning |
|---|---|---|
| `[data]` | `import('./drishti_tree-model.js').HierarchySource` | the hierarchy (rows with parents, a nested root, or paths) |
| `[nodes]` | `OutlineNode[]` | or the hierarchy as nested nodes (a designer's structure); neither: an empty outline (setNodes later) |
| `[title='Node']` | `string` | the grid's heading |
| `[label]` | `string` | its name for a screen reader (default: the title) |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` |  |
| `[labelWidth=480]` | `number` | the width of the node's column (its marks included); a narrower panel scrolls across |
| `[openDepth=-1]` | `number` | nodes open down to this depth at the start (-1: all) |
| `[fitRows=24]` | `number` | the tree as tall as its rows, up to this many (then it scrolls) |
| `[marks]` | `function(import('./drishti_tree-model.js').TreeNode): OutlineMark[]` | the marks after a node's label |
| `[rowClass]` | `function(import('./drishti_tree-model.js').TreeNode): ?string` | more classes on a node's row |
| `[text]` | `function(import('./drishti_tree-model.js').TreeNode): string` | the words a filter looks in (default: label, id, kind) |
| `[detail]` | `function(import('./drishti_tree-model.js').TreeNode, HTMLElement): (string[]\|void)` | a node's detail: lines of text to show, or nothing after filling the box itself; no lines and an empty box: the node has no detail |
| `[onKey]` | `function(import('./drishti_tree-model.js').TreeNode, KeyboardEvent): boolean` | the host's keys on the focused node, before the outline's (true: handled) |
| `[button]` | `function(import('./drishti_tree-model.js').TreeNode): ?{label: string, title: string, attrs: Object&lt;string, string&gt;}` | the node's line as a button (its name for a screen reader, its title, the host's data-* attributes), or null: plain text |
| `[activate]` | `function(import('./drishti_tree-model.js').TreeNode, Event): void` | a click on a node's button |
| `[wire]` | `function(import('./drishti_tree-model.js').TreeNode, HTMLElement): void` | the host's own behaviour on a node's line (a drag from a field list), each time it is drawn |
| `[attrs]` | `function(import('./drishti_tree-model.js').TreeNode): ?Object&lt;string, string&gt;` | the host's data-* attributes on a node's line (a table, a folder) when it is not a button |
| `[actions]` | `function(import('./drishti_tree-model.js').TreeNode): OutlineAction[]` | small buttons after a node's line |
| `[startOpen]` | `function(import('./drishti_tree-model.js').TreeNode): boolean` | false: the branch starts closed (a date's parts) |
| `[fill=false]` | `boolean` | the node's column as wide as the panel (it follows the panel's width) |
| `[mono]` | `boolean` | the node's name in the monospace face (default: true with data, false with nodes) |
| `[selection]` | `Object` | a Selection to follow both ways (drishti-designer's: pick, set, list, has, primary, on('change')) |
| `[canDrop]` | `function(string, string, string): (boolean\|string)` | canDrop(id, target, where): true, false, or why not in words; without it a node may go anywhere but inside itself |
| `[movable]` | `boolean` | rows may be dragged and moved with Alt+arrows (default: true when canDrop or selection is given) |
| `[readOnly=false]` | `boolean` | no moves (a design that cannot change) |

#### `TableTreeRow` : `Object`

One row of a server's tree table.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | its place in the table's order (r0, r1 ...) |
| `parent` | `?string` | the id of the row it is nested under (null at the top) |
| `depth` | `number` | 0 at the top |
| `label` | `string` | the first cell's text |
| `texts` | `string[]` | each cell's text |
| `tones` | `Array&lt;?string&gt;` | each cell's tone class (t-...), or null |
| `cells` | `Array&lt;?Element&gt;` | the server's cells: their content (links, badges) is shown as it is |
| `kids` | `boolean` | whether rows are nested under it |
| `open` | `boolean` | whether the server showed it open (its expand) |
| `highlight` | `boolean` | the row the server marked (hl) |

#### `TableTree` : `Object`

A server's tree table, read.

| Name | Type | Meaning |
|---|---|---|
| `headers` | `string[]` | the column headings |
| `numeric` | `boolean[]` | which columns hold figures (right aligned, ordered as numbers) |
| `rows` | `TableTreeRow[]` | in the table's order, each after the row it is nested under |
| `foot` | `string[]` | the footer's rows as text (a total, "n more") |

#### `TreePanelState` : `Object`

What a table tree keeps between two drawings of the same table (a live patch).

| Name | Type | Meaning |
|---|---|---|
| `[mode]` | `string` | 'grid' or 'org' |
| `[q]` | `string` | the filter's words |
| `[open]` | `string[]` | the ids of the open rows |

#### `TreeAddress` : `Object`

A host's page address for its table trees' filters (treeTables' options.address).

| Name | Type | Meaning |
|---|---|---|
| `read` | `function(string): ?string` | the filter's words in the address for a panel id (null: none) |
| `write` | `function(string, string): void` | the panel's filter's words into the address ('' takes them out) |

#### `RdpChildrenOptions` : `Object`

How the tree asks a table for children.

| Name | Type | Meaning |
|---|---|---|
| `parent` | `string` | the column holding the parent's id |
| `[key]` | `string` | the node's field its children name in `parent` (default: the node's id; a node's own row has it as data[key]) |
| `[pageRows=500]` | `number` | rows asked at a time (every page is read, up to maxPages) |
| `[maxPages=100]` | `number` | the most pages read for one node (a node with more children than that is cut, and says so) |

#### `TreeOptions` : `Object`

The options of a tree.

| Name | Type | Meaning |
|---|---|---|
| `data` | `import('./drishti_tree-model.js').HierarchySource` | the hierarchy (rows with parents, a nested root, or paths) and its measures |
| `[mode='grid']` | `('grid'\|'org'\|'sunburst'\|'icicle')` |  |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` |  |
| `[title]` | `string` | the tree's name (the grid's first heading, the status line) |
| `[label]` | `string` | its name for a screen reader (default: the title) |
| `[modes]` | `string[]` | the modes the toolbar offers (default all four; one: no switch) |
| `[serverMeasures]` | `function(Array&lt;{id: string, path: string[], fields: string[]}&gt;): Promise&lt;Array&lt;{id: string, values: Object}&gt;&gt;` | the non-additive figures of the nodes that lack them, asked of the host (debounced), never computed here |
| `[serverDebounceMs=60]` | `number` |  |
| `[explain]` | `function(Object): Promise&lt;*&gt;` | the Explain hook: given a node's context ({id, label, kind, path, field, measure, value, text, additive, values, childSum}), the explanation (drishti-core's ExplainResult, words or a node) |
| `[link]` | `{channel: string, bus: Object}` | share the selection on drishti-core's bus (a grid, a chart, a graph on the channel) |
| `[editable=false]` | `boolean` | offer the edit mode (✎ Edit (propose)): moves become one proposal for four eyes |
| `[proposalNote]` | `string` | words under the proposal (who approves, the impact) |
| `[sizeBy]` | `string` | the additive measure that sizes a partition (default: the first additive one) |
| `[colourBy]` | `string` | the measure whose bar's status colours the nodes (default: the first bar with a status) |
| `[shown]` | `string[]` | the measures an org chart box shows (default: the first two) |
| `[openDepth=1]` | `number` | nodes open down to this depth at the start (-1: all) |
| `[status]` | `string[]` | more words for the status line (the business date) |
| `[statusField='status']` | `string` | the node's field holding its status word, drawn as a chip beside the label in the grid, the org chart and the outline (the word is always shown) |
| `[statusTones]` | `Object&lt;string, string&gt;` | the host's status words to tones (good, warn, bad, info, muted): a word not named is drawn muted |
| `[notices]` | `Array&lt;{id: string, text: string, tone: string}&gt;` | facts about the whole tree ("partial data", "as of 10:04"), one status line in the card chrome, announced once (setNotices changes them) |
| `[emptyText]` | `string` | the side panel's words when nothing is selected |
| `[download]` | `function(string, (string\|Blob), string): void` | saves an export (default: drishti-core's download) |
| `[chrome=true]` | `boolean` | false: the view alone (no toolbar, breadcrumbs, side panel or status line), for a screen with its own |
| `[grid]` | `import('./drishti_tree-hooks.js').TreeGridHooks` | the host's look in the tree grid (its columns, a row's class, widths) |
| `[loadChildren]` | `function(import('./drishti_tree-hooks.js').TreeChildrenRequest): Promise&lt;Object[]&gt;` | a lazy node's children (rows, read as the data's), asked the first time it is open |
| `[lazyText='loading…']` | `string` | the waiting row's words while a lazy node's children are asked |

## drishti-designer

Bundle `elements/drishti-designer/drishti_designer.js`, global `Drishti.elements.designer`; requires drishti-core, drishti-inputs, drishti-tree.

### drishti_commands.js

#### class `CommandStack`

The command stack. Events: change {canUndo, canRedo, undoLabel, redoLabel, size}, done {command, how: 'run'\|'undo'\|'redo'}.

##### `new CommandStack(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{limit: number, mergeMs: number, now: function(): number}` | limit: the steps kept (default 200); mergeMs: how close two steps with one mergeKey must be to merge (default 800 ms); now: the clock (tests) |

##### `CommandStack.on(name, fn)`

Listens to the stack's events.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `CommandStack.run(cmd)`

Does a command and keeps it (inside group(): as part of the group's step).

| Parameter | Type | Meaning |
|---|---|---|
| `cmd` | `Command` |  |

Returns `Command`.

##### `CommandStack.push(cmd)`

Keeps a command that was already done.

| Parameter | Type | Meaning |
|---|---|---|
| `cmd` | `Command` |  |

Returns `Command`.

##### `CommandStack.group(label, fn)`

Runs fn with every command it makes kept as one step (nested groups join the outer one). A group with no command keeps nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `label` | `string` |  |
| `fn` | `function(): *` |  |

Returns `*`: what fn returned.

##### `CommandStack.canUndo()`

Whether there is a step to take back.

Returns `boolean`.

##### `CommandStack.canRedo()`

Whether there is a step to do again.

Returns `boolean`.

##### `CommandStack.undo()`

Takes back the last step.

Returns `?Command`: the step, or null when there is none.

##### `CommandStack.redo()`

Does again the last step undo took back.

Returns `?Command`.

##### `CommandStack.clear()`

Forgets every step (a new document).

Returns `void`.

##### `CommandStack.markSaved()`

Marks the present step as the saved one (dirty() is false until the next step).

Returns `void`.

##### `CommandStack.dirty()`

Whether there are steps since the last markSaved().

Returns `boolean`.

##### `CommandStack.state()`

What the undo and redo buttons show.

Returns `{canUndo: boolean, canRedo: boolean, undoLabel: string, redoLabel: string, size: number}`.

#### class `SnapshotHistory`

Undo and redo by snapshots of one JSON document: change(label, fn) copies the document before fn edits it in place, and a step that changed nothing is not kept. The host reads the document from get() and is told after each step (onChange).

##### `new SnapshotHistory(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{get: function(): Object, set: function(Object, string): void, limit: number, mergeMs: number, now: function(): number}` | get: the document now; set(doc, how): the document becomes doc (after undo or redo; how is 'undo' or 'redo') |

##### `SnapshotHistory.on(name, fn)`

Listens to the stack's events (change, done).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `SnapshotHistory.change(label, fn, o)`

One step: fn edits the document (the one get() returns) in place. Refused (false) when fn returns false or throws, or changed nothing: the document is put back as it was.

| Parameter | Type | Meaning |
|---|---|---|
| `label` | `string` |  |
| `fn` | `function(Object): (boolean\|void)` |  |
| `[o]` | `{mergeKey: string}` |  |

Returns `boolean`: whether a step was kept.

##### `SnapshotHistory.record(label, before, after, o)`

Keeps a step whose before and after are already known (the document as text, JSON).

| Parameter | Type | Meaning |
|---|---|---|
| `label` | `string` |  |
| `before` | `string` |  |
| `after` | `string` |  |
| `[o]` | `{mergeKey: string}` |  |

Returns `void`.

##### `SnapshotHistory.undo()`

Takes back the last step.

Returns `?Command`.

##### `SnapshotHistory.redo()`

Does again the last step undo took back.

Returns `?Command`.

##### `SnapshotHistory.canUndo()`

Whether there is a step to take back.

Returns `boolean`.

##### `SnapshotHistory.canRedo()`

Whether there is a step to do again.

Returns `boolean`.

##### `SnapshotHistory.clear()`

Forgets every step.

Returns `void`.

### drishti_selection.js

#### class `Selection`

The selected ids. Events: change {ids, primary, source}.

##### `new Selection()`

An empty selection.

##### `Selection.on(name, fn)`

Listens to one of its events; answers the function that stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `Selection.primary()`

The primary id (the last picked), or null.

Returns `?string`.

##### `Selection.has(id)`

Whether an id is selected.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

##### `Selection.size()`

How many are selected.

Returns `number`.

##### `Selection.list()`

The selected ids, in picking order.

Returns `string[]`: a copy, in picking order.

##### `Selection.set(ids, source)`

Selects exactly these ids (an id or null for one or none).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `(string\|string[]\|null)` |  |
| `[source]` | `string` | who selected (canvas, outline, yaml ...): a listener may ignore its own echo |

Returns `void`.

##### `Selection.pick(id, additive, source)`

A pick as a pointer or the keys make it: plain replaces, additive (Shift, Ctrl, Cmd) toggles the id in or out.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `additive` | `boolean` |  |
| `[source]` | `string` |  |

Returns `void`.

##### `Selection.prune(exists)`

Keeps only the ids that still exist (after a delete, an undo, a reload).

| Parameter | Type | Meaning |
|---|---|---|
| `exists` | `function(string): boolean` |  |

Returns `void`.

##### `Selection.clear()`

Selects nothing.

Returns `void`.

### drishti_layout-rules.js

#### `GRID`

The columns of a screen.

#### `MAX_H`

The tallest a panel is, in rows.

#### `DEFAULT_MIN_SPAN`

A panel narrower than this is unreadable.

#### `clampSpan(n, min, grid)`

A width in columns, between the minimum and the whole grid.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |
| `[min=3]` | `number` |  |
| `[grid=12]` | `number` |  |

Returns `number`.

#### `clampHeight(n, max)`

A height in rows; 0 is "as tall as its content".

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |
| `[max=24]` | `number` |  |

Returns `number`.

#### `hideRefused(hiddenFlags, index)`

Whether hiding the panel at index is refused: it would leave nothing visible.

| Parameter | Type | Meaning |
|---|---|---|
| `hiddenFlags` | `boolean[]` |  |
| `index` | `number` |  |

Returns `boolean`.

#### `sizeText(title, span, height, grid)`

What a screen reader hears for a panel's size.

| Parameter | Type | Meaning |
|---|---|---|
| `title` | `string` |  |
| `span` | `number` |  |
| `height` | `number` | rows, 0 for the content's height |
| `[grid=12]` | `number` |  |

Returns `string`.

#### `rowsFromPixels(px, rowPx, max)`

The rows a panel measured on screen fills (never short of what is shown).

| Parameter | Type | Meaning |
|---|---|---|
| `px` | `number` |  |
| `rowPx` | `number` |  |
| `[max=24]` | `number` |  |

Returns `number`.

#### `snap(px, stepPx)`

A pixel offset as whole grid steps.

| Parameter | Type | Meaning |
|---|---|---|
| `px` | `number` |  |
| `stepPx` | `number` | the size of one step (a column and its gap, a row and its gap) |

Returns `number`.

#### `clampRect(r, g)`

A rectangle inside the grid: at least minW by minH, at most cols wide and maxH high, never left of 0 or above 0, never past the last column.

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `Rect` |  |
| `g` | `{cols: number, maxH: number, minW: number, minH: number}` |  |

Returns `Rect`.

#### `overlaps(a, b)`

Whether two rectangles share a cell.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `Rect` |  |
| `b` | `Rect` |  |

Returns `boolean`.

#### `settle(items, moved)`

Settles a layout after `moved` changed: whatever it overlaps goes down below it, and so on (the top one stays where it was put). Changes the rectangles in place.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Array&lt;{id: string, x: number, y: number, w: number, h: number}&gt;` |  |
| `moved` | `{id: string}` |  |

Returns `string[]`: the ids that went down.

#### `bounds(rects)`

The box around rectangles.

| Parameter | Type | Meaning |
|---|---|---|
| `rects` | `Rect[]` |  |

Returns `?Rect`.

#### `ALIGN_EDGES`

The edges align() takes.

#### `alignRects(rects, edge)`

Rectangles lined up on one edge of their box (center: the same middle column; middle: the same middle row).

| Parameter | Type | Meaning |
|---|---|---|
| `rects` | `Rect[]` |  |
| `edge` | `('left'\|'right'\|'top'\|'bottom'\|'center'\|'middle')` |  |

Returns `Rect[]`: new rectangles, in the same order.

#### `distributeRects(rects, axis)`

Rectangles spread evenly along an axis between the first and the last (three or more): equal gaps, whole grid units.

| Parameter | Type | Meaning |
|---|---|---|
| `rects` | `Rect[]` |  |
| `axis` | `('x'\|'y')` |  |

Returns `Rect[]`: new rectangles, in the same order.

### drishti_layout-model.js

#### class `LayoutModel`

The layout model. Events: change {label, ids} after every step, undo and redo; commit {label, before, after, ids} for a host that keeps its own undo.

##### `new LayoutModel(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `LayoutOptions` |  |

##### `LayoutModel.on(name, fn)`

Listens to one of its events; answers the function that stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `LayoutModel.load(items, breakpoints)`

Loads items (and breakpoints) without an undo step: a document opened, a host's model redrawn.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `LayoutItem[]` |  |
| `[breakpoints]` | `Object&lt;string, {order: string[], hidden: string[], heights: Object&lt;string, number&gt;, wide: string[]}&gt;` |  |

Returns `void`.

##### `LayoutModel.list()`

The items, in reading order (grid: top to bottom, left to right; flow: area by area, in order).

Returns `LayoutItem[]`.

##### `LayoutModel.get(id)`

An item by its id, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?LayoutItem`.

##### `LayoutModel.ids()`

The ids in reading order.

Returns `string[]`.

##### `LayoutModel.expand(ids)`

The ids with every member of their groups.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `string[]`.

##### `LayoutModel.commit(label, fn, o)`

One step: fn changes this.state.items in place; kept on the stack (or handed to the host as "commit").

| Parameter | Type | Meaning |
|---|---|---|
| `label` | `string` |  |
| `fn` | `function(LayoutItem[]): (string[]\|void)` | answers the ids it changed |
| `[o]` | `{mergeKey: string}` |  |

Returns `boolean`: whether anything changed.

##### `LayoutModel.add(items, o)`

Adds items (grid: placed inside the grid and settled; flow: at the end of their area or before an id).

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `(LayoutItem\|LayoutItem[])` |  |
| `[o]` | `{label: string, before: string}` |  |

Returns `string[]`: the ids added.

##### `LayoutModel.remove(ids, label)`

Removes items (with their groups).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |
| `[label]` | `string` |  |

Returns `boolean`.

##### `LayoutModel.bottom()`

The first free row under every item (grid).

Returns `number`: the first free row under everything (grid).

##### `LayoutModel.moveBy(ids, dx, dy, o)`

Moves items (and their groups) by whole grid steps, as one block that stays inside the grid.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |
| `dx` | `number` | columns |
| `dy` | `number` | rows |
| `[o]` | `{mergeKey: string, label: string}` |  |

Returns `boolean`.

##### `LayoutModel.resizeBy(ids, dw, dh, o)`

Resizes items by whole grid steps (each inside the grid).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |
| `dw` | `number` |  |
| `dh` | `number` |  |
| `[o]` | `{mergeKey: string, label: string}` |  |

Returns `boolean`.

##### `LayoutModel.setRect(id, rect, label)`

Puts one item at a rectangle (a pointer's drop, a typed size).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `rect` | `import('./drishti_layout-rules.js').Rect` |  |
| `[label]` | `string` |  |

Returns `boolean`.

##### `LayoutModel.align(ids, edge)`

Lines items up on an edge of their box.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |
| `edge` | `('left'\|'right'\|'top'\|'bottom'\|'center'\|'middle')` |  |

Returns `boolean`.

##### `LayoutModel.distribute(ids, axis)`

Spreads three or more items evenly across ('x') or down ('y').

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |
| `axis` | `('x'\|'y')` |  |

Returns `boolean`.

##### `LayoutModel.zOrder(ids, how)`

Changes the stacking order: 'front', 'back', 'forward' (one up) or 'backward'.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |
| `how` | `('front'\|'back'\|'forward'\|'backward')` |  |

Returns `boolean`.

##### `LayoutModel.group(ids)`

Makes the items one group (they move, copy and delete together).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` | two or more |

Returns `?string`: the group's id.

##### `LayoutModel.ungroup(ids)`

Breaks the groups of these items.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `boolean`.

##### `LayoutModel.copy(ids)`

Copies items (with their groups) to the model's clipboard; answers the copy as text (JSON) for the system clipboard.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `string`.

##### `LayoutModel.paste(clip, at)`

Pastes copied items with new ids (and new groups): grid, one row lower than the copies (or at a point); flow, after the last one.

| Parameter | Type | Meaning |
|---|---|---|
| `[clip]` | `(string\|LayoutItem[])` | the copy (text or items; default: the model's clipboard) |
| `[at]` | `{x: number, y: number}` |  |

Returns `string[]`: the new ids.

##### `LayoutModel.duplicate(ids)`

Copies and pastes in one step (Ctrl+D).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `string[]`: the new ids.

##### `LayoutModel.inArea(area)`

The items of one area, in order (flow).

| Parameter | Type | Meaning |
|---|---|---|
| `area` | `string` |  |

Returns `LayoutItem[]`.

##### `LayoutModel.moveTo(id, to)`

Moves an item to an area, before another item (or to the area's end).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `to` | `{area: string, before: (string\|null), after: (string\|null)}` |  |

Returns `boolean`.

##### `LayoutModel.step(id, step)`

One place earlier (-1) or later (+1) in its area; false when it is already first or last.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `step` | `number` |  |

Returns `boolean`.

##### `LayoutModel.setSize(id, size)`

Sets an item's span (flow) in columns, or its height in rows (0: the content's).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `size` | `{span: number, height: number}` |  |

Returns `boolean`.

##### `LayoutModel.order(bp, o)`

The order a breakpoint shows (its own, else the reading order), without the hidden ones unless asked.

| Parameter | Type | Meaning |
|---|---|---|
| `bp` | `string` | 'phone', 'tablet' ... |
| `[o]` | `{withHidden: boolean}` |  |

Returns `string[]`.

##### `LayoutModel.breakpoint(bp)`

A breakpoint's own arrangement, as kept (order, hidden, heights and, when any, wide), or null when it follows the full layout.

| Parameter | Type | Meaning |
|---|---|---|
| `bp` | `string` |  |

Returns `?{order: string[], hidden: string[], heights: Object&lt;string, number&gt;, wide: (string[]\|undefined)}`.

##### `LayoutModel.arrange(bp, change, label)`

Changes a breakpoint: an item moved by `step` places, hidden or shown, its height, or made wide (the whole width: a tablet's two columns); arranging it back to the full layout's order with nothing hidden, no heights and nothing wide removes the breakpoint's entry.

| Parameter | Type | Meaning |
|---|---|---|
| `bp` | `string` |  |
| `change` | `{move: [string, number], hide: [string, boolean], height: [string, number], wide: [string, boolean], order: string[]}` |  |
| `[label]` | `string` | the step's name (default "Arrange &lt;bp&gt;") |

Returns `boolean`.

##### `LayoutModel.toJSON()`

The model as data (items and breakpoints), for a host to save.

Returns `{items: LayoutItem[], breakpoints: Object}`.

### drishti_keymap.js

#### `KEY_SCHEMES`

The schemes of the arrows.

#### `designerBindings(scheme, extra)`

The bindings of a scheme with the host's own on top (a binding set to null is removed).

| Parameter | Type | Meaning |
|---|---|---|
| `[scheme='move']` | `('move'\|'select')` |  |
| `[extra]` | `Object&lt;string, ?DesignerAction&gt;` |  |

Returns `Object&lt;string, DesignerAction&gt;`.

#### `designerKeys(scheme, extra, o)`

The function that reads a key press as a designer action (undefined: not a designer key).

| Parameter | Type | Meaning |
|---|---|---|
| `[scheme='move']` | `('move'\|'select')` |  |
| `[extra]` | `Object&lt;string, ?DesignerAction&gt;` |  |
| `[o]` | `{mac: boolean}` |  |

Returns `function(KeyboardEvent): (DesignerAction\|undefined)`.

#### `keyHelp(scheme)`

The keys as a list for a help card: [{keys, does}].

| Parameter | Type | Meaning |
|---|---|---|
| `[scheme='move']` | `('move'\|'select')` |  |

Returns `Array&lt;{keys: string, does: string}&gt;`.

### drishti_pointer.js

#### class `DragHub`

The drags of one page: sources made draggable with draggable(), targets registered with target(). Each page (each designer) makes its own hub.

##### `new DragHub()`

A hub with no targets yet.

##### `DragHub.target(t)`

Registers a drop target.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `DropTarget` |  |

Returns `function(): void`: removes it.

##### `DragHub.hit(x, y, payload, doc)`

The target under a point that takes the payload (the innermost when targets nest).

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `y` | `number` |  |
| `payload` | `Object` |  |
| `doc` | `Document` |  |

Returns `?DropTarget`.

##### `DragHub.draggable(el, o)`

Makes an element a drag source.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `Element` |  |
| `o` | `{payload: function(PointerEvent): ?Object, label: function(Object): string, handle: string}` | payload: what is dragged (null: not this press); label: the ghost's text; handle: a selector the press must start in |

Returns `function(): void`: stops it.

##### `DragHub.start(e, payload, label)`

Starts dragging a payload from a press (a ghost follows the pointer; the target under it is told).

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `PointerEvent` |  |
| `payload` | `Object` |  |
| `[label]` | `string` |  |

Returns `void`.

#### `sortableList(list, o)`

A list whose rows a person re-orders by dragging (a card list, a device's order): one pointer drag per press on a row (not on its buttons and fields); the row under the pointer is marked; letting go calls onMove(from, to) with the rows' indexes. The keys that do the same (Alt+arrows, buttons) are the host's.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Element` |  |
| `o` | `{row: string, canDrag: function(Element): boolean, canDrop: function(Element): boolean, onMove: function(number, number): void, dragClass: string, overClass: string}` | row: the rows' selector; dragClass and overClass: the moving row's and the target's classes |

Returns `function(): void`: stops it.

### drishti_layout-flow.js

#### `flowHit(canvas, x, y)`

The flow target under a point, or null outside every area.

| Parameter | Type | Meaning |
|---|---|---|
| `canvas` | `import('./drishti_layout-canvas.js').LayoutCanvas` |  |
| `x` | `number` |  |
| `y` | `number` |  |

Returns `?FlowTarget`.

#### `showFlowDrop(canvas, t, payload)`

Shows where a drop lands: a line between items, a box over an empty area, or the item marked when the payload would go onto it.

| Parameter | Type | Meaning |
|---|---|---|
| `canvas` | `import('./drishti_layout-canvas.js').LayoutCanvas` |  |
| `t` | `?FlowTarget` |  |
| `payload` | `Object` | ({item} when an item of the canvas moves) |

Returns `void`.

#### `clearFlowDrop(canvas)`

Takes the drop's mark away.

| Parameter | Type | Meaning |
|---|---|---|
| `canvas` | `import('./drishti_layout-canvas.js').LayoutCanvas` |  |

Returns `void`.

### drishti_layout-canvas.js

#### class `LayoutCanvas`

The canvas. Events: select {ids}, open {id}, drop {payload, cell, target}, contextmenu {id, x, y}, action {type, ...}, moved {ids}, rendered.

##### `new LayoutCanvas(el, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the canvas element |
| `o` | `LayoutCanvasOptions` |  |

##### `LayoutCanvas.on(name, fn)`

Listens to one of its events; answers the function that stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `LayoutCanvas.adopt(map, areas)`

Flow: the host's elements of the items (after it drew its areas); the canvas decorates them.

| Parameter | Type | Meaning |
|---|---|---|
| `map` | `Object&lt;string, HTMLElement&gt;` | id -&gt; element |
| `[areas]` | `Object&lt;string, HTMLElement&gt;` | the area elements |

Returns `void`.

##### `LayoutCanvas.itemEl(id)`

The element of an item.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?HTMLElement`.

##### `LayoutCanvas.render()`

Draws the model: grid items created, placed and refreshed; every item decorated and marked.

Returns `void`.

##### `LayoutCanvas.forget(id)`

Grid: lets go of an item's element (it is made again by the next render: the host's look of it changed).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

##### `LayoutCanvas.focus()`

Focuses the primary selected item (or the first).

Returns `void`.

##### `LayoutCanvas.cellAt(x, y)`

The grid cell under a point (grid).

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` | clientX |
| `y` | `number` | clientY |

Returns `{x: number, y: number}`.

##### `LayoutCanvas.selectDir(dir)`

Selects another item: 'next', 'prev', 'first', 'last', or (flow) 'main' and 'side', the area's item nearest the one selected.

| Parameter | Type | Meaning |
|---|---|---|
| `dir` | `string` |  |

Returns `void`.

##### `LayoutCanvas.destroy()`

Stops listening (the page leaves the designer).

Returns `void`.

### drishti_util.js

#### `clamp(v, lo, hi)`

A number held between two bounds.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |
| `lo` | `number` |  |
| `hi` | `number` |  |

Returns `number`.

### drishti_palette.js

#### `searchPalette(entries, query)`

Entries matching a search: every word of the query in the label, the detail, the category or the keywords.

| Parameter | Type | Meaning |
|---|---|---|
| `entries` | `PaletteEntry[]` |  |
| `query` | `string` |  |

Returns `PaletteEntry[]`.

#### `paletteGroups(entries)`

The entries in their categories, in the order the categories first appear.

| Parameter | Type | Meaning |
|---|---|---|
| `entries` | `PaletteEntry[]` |  |

Returns `Array&lt;{category: string, entries: PaletteEntry[]}&gt;`.

#### `entryAttrs(attrs)`

The host's data attributes of an entry: data-* names only, values as text (anything else is left out).

| Parameter | Type | Meaning |
|---|---|---|
| `attrs` | `Object&lt;string, *&gt;` |  |

Returns `Object&lt;string, string&gt;`.

#### class `Palette`

The palette. Events: add {entry, payload}, search {query, count}.

##### `new Palette(el, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `o` | `{entries: PaletteEntry[], hub: import('./drishti_pointer.js').DragHub, dragType: string, label: string, placeholder: string, search: boolean, searchAttrs: Object}` | hub: drags go through it; dragType: also an HTML5 drag of this type (JSON payload); search: a search field (default true); searchAttrs: the host's data attributes on the search field |

##### `Palette.on(name, fn)`

Listens to one of its events; answers the function that stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `Palette.setEntries(entries)`

New entries (the host's catalogue changed).

| Parameter | Type | Meaning |
|---|---|---|
| `entries` | `PaletteEntry[]` |  |

Returns `void`.

##### `Palette.shown()`

The entries the search shows.

Returns `PaletteEntry[]`: the entries the search shows.

##### `Palette.filter(q)`

Searches.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `void`.

##### `Palette.add(en)`

Adds an entry (as a click or Enter does): the "add" event; a disabled one says why.

| Parameter | Type | Meaning |
|---|---|---|
| `en` | `PaletteEntry` |  |

Returns `void`.

### drishti_inspector.js

#### `commonValues(objs)`

The values several objects share: a key with one value in all of them keeps it; a key whose values differ is left out and named.

| Parameter | Type | Meaning |
|---|---|---|
| `objs` | `Object[]` |  |

Returns `{values: Object, mixed: string[]}`.

#### `sharedSchema(schemas)`

The fields of a schema that every schema in a list has, with the same type (the schema of a mixed selection).

| Parameter | Type | Meaning |
|---|---|---|
| `schemas` | `Object[]` | object schemas |

Returns `?Object`: an object schema, or null when nothing is shared.

#### class `Inspector`

The inspector. Events: change {ids, path, value, values}.

##### `new Inspector(el, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `o` | `InspectorOptions` |  |

##### `Inspector.on(name, fn)`

Listens to one of its events; answers the function that stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `Inspector.follow(selection)`

Follows a selection (the inspector redraws when it changes).

| Parameter | Type | Meaning |
|---|---|---|
| `selection` | `import('./drishti_selection.js').Selection` |  |

Returns `function(): void`: stops following.

##### `Inspector.show(ids)`

Shows the properties of these ids.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

##### `Inspector.refresh()`

Draws the same selection again with fresh values (an undo, a YAML edit), keeping the focus on its field.

Returns `void`.

##### `Inspector.problems()`

The problems of the fields shown, in words, by path.

Returns `Object&lt;string, string&gt;`.

### drishti_tree-nodes.js

#### `flattenTree(nodes, closed)`

Nested nodes as visible rows (depth first), with their level, parent and position.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |
| `[closed]` | `Set&lt;string&gt;` | the ids of closed branches |

Returns `Array&lt;{node: OutlineNode, level: number, parent: ?string, index: number, size: number}&gt;`.

#### `findNode(nodes, id)`

Where a nested node is: its parent's id (null at the top), its list and its index.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |
| `id` | `string` |  |

Returns `?{parent: ?string, list: OutlineNode[], index: number, node: OutlineNode}`.

#### `isWithin(nodes, id, of)`

Whether `id` is `of` or inside it.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |
| `id` | `string` |  |
| `of` | `string` |  |

Returns `boolean`.

#### `moveNode(nodes, id, target, where)`

A nested node moved before or after another, or inside it (as its last child): a new tree (the given one is not changed), or null when the move is impossible (onto itself, or into its own branch).

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |
| `id` | `string` |  |
| `target` | `string` |  |
| `where` | `('before'\|'after'\|'inside')` |  |

Returns `?OutlineNode[]`.

### drishti_tree-outline.js

#### class `Outline`

The outline: a hierarchy as a compact tree grid (a Tree without its chrome), with marks, a hiding filter, a tree's keys and a detail; for a designer, a Selection followed both ways and moves by drag or Alt+arrows. Its rows carry data-node (the node's id) and the host's data-* attributes. Events (on): move {id, target, where, parent}, open {id} (Enter on a node without children, a double click), toggle {id, open}.

##### `new Outline(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the outline fills |
| `options` | `OutlineOptions` |  |

##### `Outline.on(name, fn)`

Listens to one of its events (move, open, toggle); answers the function that stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `Outline.setNodes(nodes)`

New nested nodes (the design changed): the open state kept, the filter applied again, the selection shown.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `OutlineNode[]` |  |

Returns `void`.

##### `Outline.setData(data)`

New data: the open state kept for the nodes still there (opened by openDepth when none is), the filter applied again.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `import('./drishti_tree-model.js').HierarchySource` |  |

Returns `void`.

##### `Outline.filter(q)`

Keeps the nodes whose words hold the query and the nodes above them (an empty query: every node); their branches open.

| Parameter | Type | Meaning |
|---|---|---|
| `q` | `string` |  |

Returns `string[]`: the ids of the matching nodes.

##### `Outline.expandAll()`

Opens every node.

Returns `void`.

##### `Outline.collapseAll()`

Closes every node: the top level shows.

Returns `void`.

##### `Outline.nodeAt(el)`

The node of an element inside the outline (a row's cell, its marks), for a host's drag or menu.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `?Element` |  |

Returns `?import('./drishti_tree-model.js').TreeNode`.

##### `Outline.shownIds()`

The ids of the rows shown, top to bottom.

Returns `string[]`.

##### `Outline.focusedId()`

The focused node's id (the grid's focus), or null.

Returns `?string`.

##### `Outline.focusNode(id)`

Moves the grid's focus to a node's row.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

##### `Outline.showDetail(id)`

Shows a node's detail under the tree (the detail option); nothing when the node has none.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`: whether a detail shows.

##### `Outline.closeDetail()`

Closes the detail.

Returns `void`.

##### `Outline.requestMove(id, target, where)`

Asks for a move: the host's canDrop decides, the "move" event asks the host to do it (the outline changes when the host gives it the new nodes).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `target` | `string` |  |
| `where` | `('before'\|'after'\|'inside')` |  |

Returns `boolean`: whether it was asked.

##### `Outline.destroy()`

Takes the outline down.

Returns `void`.

### drishti_yaml-read.js

#### `yamlUnquote(s)`

A scalar without its quotes.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `string` |  |

Returns `string`.

#### `parseYamlTree(text)`

The tree of a YAML text (never throws).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `Object`: the root map node; root.tabs: the lines indented with tabs.

#### `yamlGet(m, key)`

A map node's value node by key.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |
| `key` | `string` |  |

Returns `(Object\|null\|undefined)`.

#### `yamlPlain(n)`

Plain JavaScript values of a node.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `Object` |  |

Returns `*`.

#### `yamlChain(root, path, line)`

The nodes along a path ('[]' picks the list item at or before the line), outermost first.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Object` |  |
| `path` | `string[]` |  |
| `line` | `number` |  |

Returns `Object[]`.

#### `yamlContext(lines, line, ch)`

Where the cursor is.

| Parameter | Type | Meaning |
|---|---|---|
| `lines` | `string[]` |  |
| `line` | `number` | 0-based |
| `ch` | `number` |  |

Returns `Object} {path, mode, key, prefix, from, flow, quoted, comment, scalar`.

### drishti_yaml-write.js

#### `yamlScalar(v)`

A scalar as YAML.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `dumpYaml(value, o)`

Plain values as block YAML.

| Parameter | Type | Meaning |
|---|---|---|
| `value` | `*` | an object, a list or a scalar |
| `[o]` | `{indent: number}` | spaces per level (default 2) |

Returns `string`: the text, ending with a new line.

#### `yamlRanges(text)`

The lines (0-based, first and last) each path of a YAML text spans, from its tree: every key of a map and every item of a list.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `Map&lt;string, [number, number]&gt;`: path -&gt; [first line, last line].

#### `pathAtLine(ranges, line, only)`

The deepest path whose lines hold a line (the item a click in the YAML belongs to), or ''.

| Parameter | Type | Meaning |
|---|---|---|
| `ranges` | `Map&lt;string, [number, number]&gt;` | from yamlRanges |
| `line` | `number` | 0-based |
| `[only]` | `function(string): boolean` | only paths this accepts (a designer's items: "pages[0].visuals[2]") |

Returns `string`.

### drishti_yaml-assist.js

#### `RACHANA_FUNCTION_ARGS`

The argument names of Rachana's expression functions (their signatures in completion).

#### `RACHANA_FUNCTION_HELP`

What each of Rachana's expression functions gives, in words.

#### class `YamlSchema`

A JSON Schema read for the completion helper: $refs resolved, the kinds of a kind-switched object ($defs.panel's allOf if/then) and the grammar's functions (x-rachana-functions).

##### `new YamlSchema(raw, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `raw` | `Object` | the JSON Schema |
| `[o]` | `{switched: string, help: Object&lt;string, string&gt;, args: Object&lt;string, string[]&gt;}` | switched: the $defs entry whose options follow its kind (default 'panel'); help and args: words and argument names of the functions |

##### `YamlSchema.resolve(n)`

A node with its $refs followed.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `Object` |  |

Returns `?Object`.

##### `YamlSchema.at(path)`

The schema at a key path ('[]' for a list's items).

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string[]` |  |

Returns `?Object`.

##### `YamlSchema.isSwitched(n)`

Whether a schema is the kind-switched object.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `Object` |  |

Returns `boolean`: whether it is the kind-switched object.

##### `YamlSchema.keys(n, kind)`

The keys an object may hold (a kind-switched one: the common keys and its kind's options).

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `Object` |  |
| `[kind]` | `string` |  |

Returns `string[]`.

##### `YamlSchema.child(n, key)`

A key's schema inside an object's.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `Object` |  |
| `key` | `string` |  |

Returns `?Object`.

##### `YamlSchema.isExpr(n)`

Whether a value is an expression of the grammar.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `Object` |  |

Returns `boolean`: whether its value is an expression of the grammar.

##### `YamlSchema.signature(name)`

A function's signature, optional arguments marked with ?.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

##### `YamlSchema.describe(n, key, kind, inSwitched)`

A key's meaning in words.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `Object` |  |
| `key` | `string` |  |
| `[kind]` | `string` |  |
| `[inSwitched]` | `boolean` |  |

Returns `string`.

#### `yamlPlace(schema, text, line, ch)`

Where the cursor is, with its schema: the YAML context, the parsed tree, the chain of nodes, the map it is in and its kind.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `YamlSchema` |  |
| `text` | `string` |  |
| `line` | `number` | 0-based |
| `ch` | `number` |  |

Returns `Object`.

#### `yamlCompletions(schema, text, line, ch, o)`

What completes the cursor's place, as drishti-inputs' completion entries (each with from and to: the columns it replaces).

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `YamlSchema` |  |
| `text` | `string` |  |
| `line` | `number` |  |
| `ch` | `number` |  |
| `[o]` | `{doc: *, explicit: boolean}` | doc: the sample document "$." and "@." walk |

Returns `Array&lt;Object&gt;`.

#### `yamlCheck(schema, text, validKinds)`

The light check: a document's problems against the schema, as lint problems (1-based line; from and to columns).

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `YamlSchema` |  |
| `text` | `string` |  |
| `[validKinds]` | `string[]` | kinds a match may name besides the schema's |

Returns `Array&lt;{line: number, from: number, to: number, severity: string, message: string}&gt;`.

#### `yamlHelp(schema, text, line, ch)`

The help of the key (or function) under the cursor: {title, text}, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `YamlSchema` |  |
| `text` | `string` |  |
| `line` | `number` |  |
| `ch` | `number` |  |

Returns `?{title: string, text: string}`.

### drishti_yaml-pane.js

#### `readYaml(text)`

Reads YAML text into plain values; a line a reader cannot take (a key without its colon, a tab) is an error with its line.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `{value: *, problems: Array&lt;{line: number, message: string}&gt;}`.

#### class `YamlPane`

The YAML pane. Events: model {model, text} (an edit of the YAML read), problem {problems} (it did not read), text {text} (the text as written for the model), cursor {line, ch}.

##### `new YamlPane(el, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `[o]` | `YamlPaneOptions` |  |

##### `YamlPane.on(name, fn)`

Listens to one of its events; answers the function that stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `YamlPane.setModel(model, o)`

The model changed on the visual side (or was loaded): the YAML is written again. An edit being typed is not overwritten by its own echo (o.fromYaml: the change came from this pane).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `*` |  |
| `[o]` | `{fromYaml: boolean}` |  |

Returns `Promise&lt;string&gt;`: the text.

##### `YamlPane.setText(text)`

Puts text in the editor without reading it back (the server wrote it).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

##### `YamlPane.getText()`

The text as it stands.

Returns `string`: the text.

##### `YamlPane.read()`

Reads the YAML now (a pause after typing does it on its own): the "model" event, or its problem shown.

Returns `Promise&lt;boolean&gt;`: whether it read.

##### `YamlPane.highlight(id, scroll)`

Highlights an item's lines (and scrolls to them).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `?string` |  |
| `[scroll=true]` | `boolean` |  |

Returns `void`.

##### `YamlPane.refresh()`

Lays the editor out again (it was hidden).

Returns `void`.

##### `YamlPane.destroy()`

Takes the pane out (the editor, the listeners).

Returns `void`.

### drishti_shell.js

#### `SHELL_ACTIONS`

The header's actions, in order, with their words.

#### `SHELL_MODES`

The modes of the middle pane.

#### `SHELL_LAYOUTS`

The layouts of the shell (A the docked studio, B side by side, C the terminal).

#### `SHELL_FKEYS`

The terminal layout's function keys.

#### `statusWords(s)`

What the status pill says: a draft, proposed, approved or shipped, its versions, unsaved.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `{status: string, version: number, origin: string, dirty: boolean, text: string, versions: string}` | text (and versions): the host's own words in place of the made ones |

Returns `{word: string, versions: string, tone: string}`.

#### class `DesignerShell`

The shell. Events: action {id} (a toggle's {id, pressed}, a choice's {id, value}), mode {mode}, new {id}, open {group, item}, search {query}, tab {id}, command {text}, layout {layout, user}, close {id} (an open document), dock {id}, rail {open}.

##### `new DesignerShell(el, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `[o]` | `ShellOptions` |  |

##### `DesignerShell.on(name, fn)`

Listens to one of its events; answers the function that stops listening.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `DesignerShell.rail(id)`

The element of a left-rail tab (objects, palette, outline).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?HTMLElement`.

##### `DesignerShell.showTab(id)`

Shows a left-rail tab.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

##### `DesignerShell.setLayout(layout, user)`

The layout (user: the person picked it, so the "layout" event lets the host remember it).

| Parameter | Type | Meaning |
|---|---|---|
| `layout` | `string` | 'studio' (the default), 'side-by-side' (B), 'terminal' (C) |
| `[user]` | `boolean` |  |

Returns `void`.

##### `DesignerShell.placeInspector(anchor)`

Side by side: the inspector is a card by the selection (null: back to its place).

| Parameter | Type | Meaning |
|---|---|---|
| `anchor` | `?Element` | the selected item's element |

Returns `void`.

##### `DesignerShell.togglePreview(on)`

Shows or hides the preview pane (the Preview action's other half; side by side keeps it on).

| Parameter | Type | Meaning |
|---|---|---|
| `[on]` | `boolean` |  |

Returns `void`.

##### `DesignerShell.setStatusBar(text)`

The status bar's words (what is selected, where, the problems).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

##### `DesignerShell.command(text)`

A command typed on the terminal's command line: the header's actions by name ("validate", "propose", "yaml", "visual", "both", "layout studio"), else the "command" event for the host (add, select, align ...).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

##### `DesignerShell.setCrumbs(crumbs)`

Where you are: ['Build', 'Tables & models', 'Tables'] (the last is the group, kept in data-crumb-group).

| Parameter | Type | Meaning |
|---|---|---|
| `crumbs` | `Array&lt;(string\|{label: string, href: string})&gt;` |  |

Returns `void`.

##### `DesignerShell.setTitle(t)`

The name in the header.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `string` |  |

Returns `void`.

##### `DesignerShell.setStatus(s)`

The status pill and the versions (null hides them).

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `?{status: string, version: number, origin: string, dirty: boolean}` |  |

Returns `void`.

##### `DesignerShell.setActions(states)`

Turns actions on or off; an action that is off says why on hover.

| Parameter | Type | Meaning |
|---|---|---|
| `states` | `Object&lt;string, (boolean\|string)&gt;` | id -&gt; true (on) or why it is off |

Returns `void`.

##### `DesignerShell.setLabel(id, label)`

An action's words (Publish or Propose, as the place requires).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |

Returns `void`.

##### `DesignerShell.showAction(id, on)`

Shows or hides an action (one that does not apply here).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `on` | `boolean` |  |

Returns `void`.

##### `DesignerShell.setDocs(list)`

The open documents above the editor (docs).

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;{id: string, label: string, href: string, current: boolean}&gt;` |  |

Returns `void`.

##### `DesignerShell.dockPane(id)`

A dock pane's element, for the host to fill (dock).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?HTMLElement`.

##### `DesignerShell.showDock(id)`

Opens a dock pane (null folds the dock).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `?string` |  |

Returns `void`.

##### `DesignerShell.setDockCount(id, n, bad)`

The count on a dock tab (bad: an error among them).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `n` | `?number` |  |
| `[bad]` | `boolean` |  |

Returns `void`.

##### `DesignerShell.setRail(open)`

Shows or folds the left rail (collapsible).

| Parameter | Type | Meaning |
|---|---|---|
| `open` | `boolean` |  |

Returns `void`.

##### `DesignerShell.setMode(mode, user)`

The Visual / YAML / Both mode (user: the person picked it, so the "mode" event lets the host remember it).

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `string` |  |
| `[user]` | `boolean` |  |

Returns `void`.

##### `DesignerShell.toggleYaml(open)`

Shows or hides the YAML under the editor (Both mode).

| Parameter | Type | Meaning |
|---|---|---|
| `[open]` | `boolean` |  |

Returns `void`.

##### `DesignerShell.setOpen(on)`

Whether there is an object open (the YAML pane shows only then).

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

##### `DesignerShell.setYamlState(text, tone)`

The YAML pane's state line: live and valid, with problems, not valid yet, read-only.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `tone` | `('good'\|'warn'\|'bad'\|'')` |  |

Returns `void`.

##### `DesignerShell.setObjects(groups)`

The objects on the left, in groups.

| Parameter | Type | Meaning |
|---|---|---|
| `groups` | `Array&lt;{id: string, label: string, items: Array&lt;{id: string, label: string, detail: string, current: boolean, search: string, data: Object, href: string, badge: string, title: string}&gt;}&gt;` | an item with an href is a link to the object's own address (a studio of pages), else a button that emits "open"; a badge is a word after its name (draft) |

Returns `void`.

##### `DesignerShell.say(text, bad)`

A message under the header (bad: a problem).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[bad]` | `boolean` |  |

Returns `void`.

##### `DesignerShell.setReadOnly(ro)`

The read-only bar (null hides it): words and an optional button.

| Parameter | Type | Meaning |
|---|---|---|
| `ro` | `?{text: string, button: {label: string, run: function(): void}}` |  |

Returns `void`.

##### `DesignerShell.setImpactCount(n)`

The Impact button's count.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `?number` |  |

Returns `void`.

##### `DesignerShell.dialog(title, body)`

A modal dialog with a title and a body (its first field focused; focus goes back on close).

| Parameter | Type | Meaning |
|---|---|---|
| `title` | `string` |  |
| `body` | `Node` |  |

Returns `HTMLDialogElement`.

##### `DesignerShell.closeDialog()`

Closes the dialog (the focus goes back where it was).

Returns `void`.

##### `DesignerShell.propose(name, submit)`

Propose for review (four eyes): a note for the reviewer, then submit(note) files it (the Approvals queue's API); its answer's words are shown. The dialog closes when it was filed.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | what is proposed |
| `submit` | `function(string): Promise&lt;*&gt;` |  |

Returns `void`.

### drishti_designer-element.js

#### `DESIGNER_ELEMENTS`

Every element of drishti-designer and the class it draws.

#### `defineDesignerElements(registry, win)`

Defines the elements (once each) on a registry.

| Parameter | Type | Meaning |
|---|---|---|
| `registry` | `CustomElementRegistry` |  |
| `win` | `Window` |  |

Returns `void`.

### drishti_index.js

#### `install(root)`

Starts drishti-designer in a page (the bundle calls it when it loads): defines its elements, and keeps the console's name of the YAML reader (window.Drishti.yaml) pointing here.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

### Types of drishti-designer

#### `Command` : `Object`

A step of a designer.

| Name | Type | Meaning |
|---|---|---|
| `label` | `string` | in words, for the menus and the announcement ("Move 2 items") |
| `redo` | `function(): void` | does the step (also the first time, through run()) |
| `undo` | `function(): void` | takes it back |
| `[mergeKey]` | `string` | steps with the same key in a row (within mergeMs) become one step |

#### `InspectorOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `schemaFor` | `function(string[]): ?Object` | the object schema of the selected ids (null: nothing to inspect) |
| `valuesFor` | `function(string[]): Object` | the values of the selected ids |
| `[empty='Select an item to see its properties.']` | `string` | what an empty selection says |
| `[readOnly=false]` | `boolean` |  |
| `[locale]` | `string` |  |
| `[form]` | `Object` | more options for the Form (widgets, layout, pathAttr: drishti-inputs' FormOptions) |
| `[head]` | `function(string[], Object): (?Node\|Node[])` | the host's header for the selection (what it is, its actions), drawn in place of the schema's title |

#### `DesignerAction` : `Object`

An action of a canvas key.

| Name | Type | Meaning |
|---|---|---|
| `type` | `string` | move \| size \| select \| undo \| redo \| copy \| cut \| paste \| duplicate \| delete \| selectAll \| group \| ungroup \| zorder \| open \| escape \| natural \| column |
| `[dx]` | `number` |  |
| `[dy]` | `number` |  |
| `[dir]` | `string` | select: prev, next, first, last, main, side |
| `[how]` | `string` | zorder: front, back, forward, backward |
| `[area]` | `string` | column: main or right |

#### `LayoutCanvasOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_layout-model.js').LayoutModel` |  |
| `selection` | `import('./drishti_selection.js').Selection` |  |
| `[createItem]` | `function(Object): HTMLElement` | grid: the element of a new item (default: a frame with a heading) |
| `[updateItem]` | `function(Object, HTMLElement): void` | grid: refreshes an item's element after a change |
| `[removeItem]` | `function(string, HTMLElement): void` | grid: an item's element leaves the canvas (the host lets go of what it drew) |
| `[label]` | `function(Object): string` | what an item is called (default: item.label or its id) |
| `[handle]` | `string` | a selector inside an item that moves it (default: the whole item) |
| `[rowPx=56]` | `number` | grid: a row's height |
| `[gap=10]` | `number` | grid: the gap between columns and rows |
| `[keys='move']` | `('move'\|'select')` | the arrows' scheme (keymap) |
| `[extraKeys]` | `Object` | the host's bindings on top of the scheme |
| `[readOnly=false]` | `boolean` |  |
| `[resize=true]` | `boolean` | edges to resize by (grid: the corner; flow: the right and bottom edges) |
| `[hub]` | `import('./drishti_pointer.js').DragHub` | the palette's drags land here |
| `[dropType]` | `string` | a type of HTML5 drag the canvas takes (its data is JSON) |
| `[areas]` | `Object&lt;string, HTMLElement&gt;` | flow: the area elements by name |
| `[onAction]` | `function(string, Object): (boolean\|void)` | a key's action before the canvas does it; true: the host did it, false: the key is the page's (not taken), nothing: the canvas does it |

#### `FlowTarget` : `Object`

Where a drop at a point lands in a flow canvas.

| Name | Type | Meaning |
|---|---|---|
| `area` | `string` |  |
| `id` | `?string` | the item it lands next to (null: the area's end) |
| `[rel]` | `('before'\|'after')` |  |
| `[side]` | `boolean` | items share a row there (the line is upright) |
| `[edge]` | `boolean` | the point is on the item's rim (between items) |
| `[gap]` | `boolean` | the point is past the area's last item |
| `rect` | `DOMRect` | the item's (or the area's) box |

#### `LayoutItem` : `Object`

An item of a layout.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[x]` | `number` | grid: first column |
| `[y]` | `number` | grid: first row |
| `[w]` | `number` | grid: columns |
| `[h]` | `number` | grid: rows (flow: the height in rows, 0 for the content's) |
| `[z]` | `number` | stacking order (higher is in front) |
| `[group]` | `string` | items of one group move, copy and delete together |
| `[area]` | `string` | flow: the area it sits in |
| `[span]` | `number` | flow: its width in columns |
| `[label]` | `string` | what a screen reader and the outline call it |
| `[data]` | `Object` | the host's own (a visual, a panel): copied with the item, never read here |

#### `LayoutOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[mode='grid']` | `('grid'\|'flow')` |  |
| `[cols=12]` | `number` |  |
| `[maxH=40]` | `number` | grid: the tallest item, in rows (flow: 24) |
| `[minW=1]` | `number` |  |
| `[minH=1]` | `number` |  |
| `[minSpan=3]` | `number` | flow: the narrowest item |
| `[settle=true]` | `boolean` | grid: what a move overlaps goes down |
| `[areas=['main']` | `string[]` | ] flow: the areas, in order |
| `[stack]` | `(CommandStack\|null)` | the undo stack (default: its own; null: the host keeps undo and hears "commit") |
| `[newId]` | `function(string): string` | an id for a pasted item (default: the id with -2, -3 ...) |

#### `Rect` : `Object`

A rectangle in grid units.

| Name | Type | Meaning |
|---|---|---|
| `x` | `number` | first column (0-based) |
| `y` | `number` | first row (0-based) |
| `w` | `number` | columns |
| `h` | `number` | rows |

#### `PaletteEntry` : `Object`

An entry of the palette.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `[category]` | `string` | the heading it sits under |
| `[detail]` | `string` | one line under the label |
| `[icon]` | `string` | a class for an &lt;i&gt; (the console's icon font) |
| `[keywords]` | `string[]` | more words the search finds it by |
| `[disabled]` | `boolean` |  |
| `[why]` | `string` | why it is disabled, in words |
| `[payload]` | `Object` | what a drag or an add carries (default: {palette: id}) |
| `[attrs]` | `Object&lt;string, string&gt;` | the host's own data attributes on the entry's row (data-* only; tutorials and tests find it by them) |

#### `DropTarget` : `Object`

A drop target.

| Name | Type | Meaning |
|---|---|---|
| `el` | `Element` | where drops land |
| `[accepts]` | `function(Object): boolean` | whether it takes this payload (default: every one) |
| `[over]` | `function(number, number, Object): void` | the pointer is over it (clientX, clientY, payload) |
| `[leave]` | `function(): void` |  |
| `drop` | `function(number, number, Object): void` |  |

#### `ShellAction` : `Object`

One of the header's actions.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `label` | `string` |  |
| `[title]` | `string` | the words on hover |
| `[primary]` | `boolean` |  |
| `[attrs]` | `Object&lt;string, string&gt;` | the host's data-* attributes (its selectors: data-save) |
| `[href]` | `string` | a link (View, the item's page): an anchor, never disabled |
| `[toggle]` | `boolean` | pressed or not (aria-pressed); the "action" event says {id, pressed} |
| `[pressed]` | `boolean` | a toggle's start |
| `[choices]` | `Array&lt;{value: string, label: string, disabled: boolean}&gt;` | a choice (a select); the "action" event says {id, value} |
| `[enabled]` | `boolean` | on from the start (default: off until setActions turns it on) |
| `[hidden]` | `boolean` |  |

#### `ShellOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[crumbs]` | `string[]` | where you are (the last one is the group) |
| `[title]` | `string` |  |
| `[actions]` | `import('./drishti_shell-parts.js').ShellAction[]` | default SHELL_ACTIONS (a button each; links, toggles and choices too, with the host's data-* attributes) |
| `[newItems]` | `Array&lt;{id: string, label: string}&gt;` | + New's menu (none: no + New) |
| `[modes=true]` | `boolean` | the Visual / YAML / Both toggle |
| `[mode='both']` | `string` |  |
| `[search]` | `string` | the objects' search placeholder (none: no objects pane) |
| `[preview=true]` | `boolean` | the right pane |
| `[label='Designer']` | `string` |  |
| `[rail]` | `Array&lt;{id: string, label: string}&gt;` | the left rail's tabs besides the objects (palette, outline); shell.rail(id) is each tab's element |
| `[inspector=false]` | `boolean` | an inspector pane (shell.inspector) |
| `[layout='studio']` | `('studio'\|'side-by-side'\|'terminal')` | the options A, B and C |
| `[canMode]` | `function(string): (true\|string)` | whether a mode may be picked now, else why not in words |
| `[docs=false]` | `boolean` | the open documents above the editor (setDocs; "close" {id}) |
| `[dock]` | `Array&lt;{id: string, label: string}&gt;` | the dock's tabs under the editor (dockPane(id), showDock, setDockCount; "dock" {id}) |
| `[collapsible=false]` | `boolean` | the left rail folds away (a button in the header; setRail; "rail" {open}) |

#### `YamlPaneOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[toYaml]` | `function(*): (string\|Promise&lt;string&gt;)` | the model as YAML (default: dumpYaml) |
| `[fromYaml]` | `function(string): (*\|Promise&lt;*&gt;)` | the YAML as the model; throws or rejects with {message, line} (default: readYaml) |
| `[lint]` | `function(string, *): (Array\|Promise&lt;Array&gt;)` | the validator: problems of the text (lint problems, 1-based lines) |
| `[complete]` | `function(Object): (Array\|Promise&lt;Array&gt;)` | completion (drishti-inputs' hook: {word, line, ch, lineNo, text}) |
| `[completeAfter]` | `function(string): boolean` |  |
| `[selection]` | `import('./drishti_selection.js').Selection` |  |
| `[pathOf]` | `function(string): ?string` | an item id's path in the YAML ("pages[0].visuals[2]") |
| `[idAt]` | `function(string): ?string` | the item id a path names (the deepest path of a clicked line is tried, then its parents) |
| `[delay=500]` | `number` | ms after typing stops before the YAML is read |
| `[height=320]` | `number` |  |
| `[readOnly]` | `boolean` |  |
| `[label='YAML']` | `string` |  |
| `[keys]` | `Object` | the editor's own keys |
| `[CodeMirror]` | `Object` |  |

## drishti-data

Bundle `elements/drishti-data/drishti_data.js`, global `Drishti.elements.data`; requires drishti-core.

### drishti_arrow.js

#### `ARROW_MEDIA`

The media type of an Arrow IPC stream.

#### `ARROW_VENDOR`

The vendored Arrow JS, relative to the static root.

#### `arrowLib(given)`

Arrow JS: the one given, the page's, or the vendored one loaded now.

| Parameter | Type | Meaning |
|---|---|---|
| `[given]` | `Object` |  |

Returns `Promise&lt;Object&gt;`.

#### `readColumn(vec, field, A)`

One Arrow vector as a column: data (the Arrow buffer where it can be: a Float64Array with no nulls), get(i) (the JSON value), and its type for a grid (number, text, date, boolean).

| Parameter | Type | Meaning |
|---|---|---|
| `vec` | `Object` | an Arrow Vector |
| `field` | `Object` | its Field |
| `A` | `Object` | Arrow JS |

Returns `{data: (Array\|Float64Array), get: function(number): *, type: string, copied: boolean}`.

#### class `DataFrame`

A table, column by column, from Arrow or from JSON: the same API either way.

##### `new DataFrame(p)`

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{format: string, names: string[], length: number, columns: Object&lt;string, {data: *, get: function(number): *, type: string}&gt;, meta: Object, bytes: number}` |  |

##### `DataFrame.column(name)`

A column's data (a typed array for numbers where it can be).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `*`.

##### `DataFrame.value(name, i)`

One cell, as JSON would have it.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `i` | `number` |  |

Returns `*`.

##### `DataFrame.fields()`

The columns' types for a grid.

Returns `Array&lt;{name: string, type: string}&gt;`.

##### `DataFrame.rows()`

The rows as views: each holds its row number and reads the columns when a property is asked (row.MTM); toObject() makes a plain copy.

Returns `Object[]`.

##### `DataFrame.objects()`

The rows as plain objects (a copy).

Returns `Object[]`.

##### `DataFrame.toGrid(o)`

What a drishti-grid needs: column definitions from the types and the row views.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{id: string, formats: Object&lt;string, string&gt;, headers: Object&lt;string, string&gt;}` | id: the column that identifies a row |

Returns `{columns: Object[], rows: Object[], getRowId: ?function(Object): string}`.

#### `fromArrow(buf, A)`

A frame from Arrow IPC bytes (the metadata drishti.answer, when the server wrote one, is its meta).

| Parameter | Type | Meaning |
|---|---|---|
| `buf` | `(ArrayBuffer\|Uint8Array)` |  |
| `A` | `Object` | Arrow JS |

Returns `DataFrame`.

#### `fromArrowTable(tb, A, bytes)`

A frame from an Arrow Table.

| Parameter | Type | Meaning |
|---|---|---|
| `tb` | `Object` |  |
| `A` | `Object` |  |
| `[bytes]` | `number` |  |

Returns `DataFrame`.

#### `fromJson(json, bytes)`

A frame from JSON rows: records ([{a: 1}]) or a {columns, rows} answer.

| Parameter | Type | Meaning |
|---|---|---|
| `json` | `(Object[]\|{columns: Array, rows: Array})` |  |
| `[bytes]` | `number` |  |

Returns `DataFrame`.

#### `readResponse(r, o)`

Reads a fetch Response as a frame: Arrow when it is Arrow (batch by batch to onBatch when asked), JSON otherwise; a problem (status 400 and up) rejects with the server's words (.status, .code, .detail).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `Response` |  |
| `[o]` | `{Arrow: Object, onBatch: function(number, number): void}` | onBatch(rowsSoFar, batches) |

Returns `Promise&lt;DataFrame&gt;`.

#### `fetchFrame(url, o)`

Fetches a table: Arrow over HTTP where the server can, JSON where it cannot.

| Parameter | Type | Meaning |
|---|---|---|
| `url` | `string` |  |
| `[o]` | `{method: string, body: Object, headers: Object, fetch: Function, Arrow: Object, signal: AbortSignal, onBatch: function(number, number): void}` |  |

Returns `Promise&lt;DataFrame&gt;`.

#### class `ArrowClient`

A server's data, read the best way it offers: Flight over HTTP (a ticket POSTed to its do-get address) when its capabilities say so, Arrow over HTTP otherwise.

##### `new ArrowClient(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{capabilitiesUrl: string (default: the configured endpoint `capabilities`; none: Arrow over HTTP only), flight: (boolean\|{doGet: string}), fetch: Function, Arrow: Object, headers: Object}` | capabilitiesUrl: where the server says what it offers ({flightHttp: {doGet: url}}); flight: false never asks, an object names it |

##### `ArrowClient.capabilities()`

What the server offers: {flightHttp: ?{doGet: string}} (asked once; a server that does not answer offers Arrow over HTTP only).

Returns `Promise&lt;{flightHttp: ?{doGet: string}}&gt;`.

##### `ArrowClient.read(req)`

Reads a request: {ticket} through Flight over HTTP when offered, else {url} (and body) as Arrow over HTTP.

| Parameter | Type | Meaning |
|---|---|---|
| `req` | `{ticket: Object, url: string, method: string, body: Object, onBatch: function(number, number): void, signal: AbortSignal}` |  |

Returns `Promise&lt;DataFrame & {via: string}&gt;`.

### drishti_data-compute.js

#### `binCounts(values, o)`

Counts numbers into equal-width bins over their range (or the extent given); NaN and values outside the extent are left out.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `(Float64Array\|number[])` |  |
| `[o]` | `{bins: number, extent: number[]}` | bins default 20 |

Returns `{x0: number, width: number, counts: Uint32Array, n: number}`.

### drishti_data-worker-client.js

#### `DATA_WORKER`

The worker's file, relative to the static root.

#### `frameFromWorker(p)`

A DataFrame from what the worker decoded.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{names: string[], length: number, columns: Array&lt;{name: string, type: string, data: *}&gt;, meta: Object, bytes: number}` |  |

Returns `DataFrame`.

#### class `DataWorker`

Decoding and binning off the page's thread.

##### `new DataWorker(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{url: string, Worker: function, arrow: Object, worker: boolean}` | url: the worker's address (default: the static one); worker: false forces the page's thread (a test, a page whose policy forbids workers) |

##### `DataWorker.usesWorker()`

Whether a worker is doing the work.

Returns `boolean`.

##### `DataWorker.decode(buffer)`

Arrow IPC bytes as a DataFrame (the bytes are transferred to the worker: do not use them after).

| Parameter | Type | Meaning |
|---|---|---|
| `buffer` | `ArrayBuffer` |  |

Returns `Promise&lt;DataFrame&gt;`.

##### `DataWorker.bin(values, options)`

Counts numbers into equal-width bins (a Float64Array is transferred to the worker: do not use it after).

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Float64Array` |  |
| `[options]` | `{bins: number, extent: number[]}` |  |

Returns `Promise&lt;{x0: number, width: number, counts: Uint32Array, n: number}&gt;`.

##### `DataWorker.destroy()`

Ends the worker.

Returns `void`.

### drishti_sources.js

#### `rowRequest(r)`

A request with every default filled in.

| Parameter | Type | Meaning |
|---|---|---|
| `[r]` | `Object` |  |

Returns `RowRequest`.

#### `memorySource(rows, o)`

Rows in the page as a source: filtered, sorted, grouped (a level's members with their counts and sums) and windowed here.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `[o]` | `{delay: number, columns: Array&lt;{id: string, field: string, comparator: Function}&gt;}` | delay: ms before answering (a fixture that behaves like a server); columns: what the quick filter searches (default every property of the first row) |

Returns `DataSource & {calls: RowRequest[], setRows: function(Object[]): void}`.

#### `restSource(url, o)`

A REST service as a source, a page at a time.

| Parameter | Type | Meaning |
|---|---|---|
| `url` | `string` |  |
| `[o]` | `{method: ('POST'\|'GET'), fetch: Function, headers: Object, map: function(Object, RowRequest): {rows: Object[], rowCount: number}}` | POST (default): the request as JSON; GET: offset, limit, sort (colId:asc,colId:desc) and filter (JSON) as query parameters; map: the answer to {rows, rowCount} (default: {rows, rowCount} or {items, total}) |

Returns `DataSource`.

#### `serverSideSource(url, o)`

Drishti's server-side rows as a source: the grid's request POSTed as it is, {rows, rowCount} back (groups and pivots on the server).

| Parameter | Type | Meaning |
|---|---|---|
| `url` | `string` |  |
| `[o]` | `{fetch: Function, headers: Object}` |  |

Returns `DataSource`.

#### `arrowSource(src, o)`

An Arrow table as a source: fetched once (or given as a DataFrame) and served from memory as row views; with paged, each window is its own request (offset and limit parameters) answered as Arrow.

| Parameter | Type | Meaning |
|---|---|---|
| `src` | `(string\|Object)` | a url or a DataFrame |
| `[o]` | `{paged: boolean, fetch: Function, Arrow: Object, rowCount: function(Object): number}` | rowCount: from a page's frame (default its meta.rowCount) |

Returns `DataSource & {frame: function(): Promise&lt;Object&gt;}`.

#### `liveSource(source, feed)`

A source with a live feed: getRows from the source, subscribe from the feed (a drishti-events subscription, or any {subscribe}), so a grid connects both.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `DataSource` |  |
| `feed` | `{subscribe: function(function(Object): void): function(): void}` |  |

Returns `DataSource`.

#### `readAll(source, req, o)`

Every row a request matches, a page at a time up to a limit (what a chart reads from a source).

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `DataSource` |  |
| `[req]` | `Object` | the sort, filter and groups (startRow and endRow are set here) |
| `[o]` | `{pageSize: number, limit: number}` | pageSize default 5,000; limit default 100,000 rows |

Returns `Promise&lt;{rows: Object[], rowCount: number, truncated: boolean}&gt;`.

### drishti_rdp.js

#### `rdpRows(page)`

The rows of a page as objects, from either JSON form (columnar-by-row or objects).

| Parameter | Type | Meaning |
|---|---|---|
| `page` | `Object` | the host's page |

Returns `Object[]`.

#### `toRdpFilter(model, o)`

The grid's filter model (and quick filter) as the protocol's filter tree, or null when nothing filters.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object&lt;string, Object&gt;` | column id to its filter (drishti-core's ColumnFilter) |
| `[o]` | `{quickFilter: string, quickColumns: string[], kinds: Object&lt;string, string&gt;}` | quickFilter: words, each of which must be in one of quickColumns (text columns); kinds: a column's type when its filter does not name one (text, number, decimal, date, list; a decimal column's values travel as exact text) |

Returns `?Object`.

#### `toRdpSort(sortModel)`

The sort model as the query's sort list.

| Parameter | Type | Meaning |
|---|---|---|
| `sortModel` | `Array&lt;{colId: string, sort: string}&gt;` |  |

Returns `Array&lt;{col: string, dir: string}&gt;`.

#### `rdpKeyId(key, row)`

A row's key as text: the key values in key order (the id a grid and a remove patch agree on).

| Parameter | Type | Meaning |
|---|---|---|
| `key` | `string[]` | the schema's key columns |
| `row` | `Object` |  |

Returns `string`.

#### `rdpSource(o)`

A table of a Data Protocol host as a data source.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` |  |
| `o.base` | `string` | the host's base address |
| `o.table` | `string` | the table's name |
| `[o.query]` | `Object` | a fixed part of every query (columns, filter, sort, params): the grid's own is added to it |
| `[o.asOf]` | `string\|{epoch: string, seq: number}` | read as of a date, a timestamp or a host position (text: needs `asof`, the answer is historical), or the snapshot of a version again (needs `snapshot`: consistent paging, not historical) |
| `[o.origin]` | `string` | the page's origin (default location.origin; outside a page the base's origin must be given here or in allow) |
| `[o.allow]` | `string[]` | other origins the base may be on (PROTOCOL 9: default none, the page's own origin only) |
| `[o.welcomeMs]` | `number` | (bridge) how long baseDocument() waits for the host's welcome (default 2000) |
| `[o.live]` | `boolean` | follow the table's changes in subscribe (needs `changes`) |
| `[o.fetch]` | `Function` | the host's fetch |
| `[o.headers]` | `Object` | extra request headers (a token) |
| `[o.onNotices]` | `function(Object[]): void` | each answer's notices |
| `[o.onRefused]` | `function(string): void` | a refusal in words (a restricted column asked to sort, filter or group) |
| `[o.csrf]` | `string\|function(): string` | sent as X-Rachana-CSRF with a write |
| `[o.form]` | `string` | the row form asked: 'json' (default), 'arrow' (a table whose can has arrow; JSON otherwise) or 'ndjson' |
| `[o.arrow]` | `Object` | the Arrow JS module (default: the page's, else the vendored one, loaded on the first Arrow page) |
| `[o.bridge]` | `{post: function(Object), listen: function(function): function}` | the in-process bridge (PROTOCOL 12) instead of fetch |
| `[o.filter]` | `Object` | (live) a filter tree for the change stream: only the matching rows (needs changes.filter) |
| `[o.everyMs]` | `number` | (live) conflate the change stream to at most one message per everyMs (PROTOCOL 8.4) |
| `[o.window]` | `{keys: Array, top: boolean}` | (live) a windowed stream: only the patches of the keys the page shows (needs changes.window) |
| `[o.events]` | `{subscribe: function(string, function, Object): *, on: function(string, function): *}` | a drishti-events hub (duck-typed, nothing imported): the changes follow on the topic rdp.&lt;table&gt; with the hub's resume; wins over `subscribe`, the bridge and the minimal SSE |
| `[o.subscribe]` | `function` | a host's own change stream: (table, after, onFrame, onError, {filter, everyMs, window}) =&gt; stop |

Returns `Object`: a DataSource with schema(), baseDocument(), notices(), historical(), restrictedColumns(), setAsOf(v), write(change), subscribe(fn) and the capabilities the table declares.

#### `isRdpSource(s)`

Whether a source is a Data Protocol source (it answers schema and notices).

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `*` |  |

Returns `boolean`.

#### `ulid(now)`

A ULID, the id of a change (time, then 80 random bits): sending a change again with its id answers the first answer.

| Parameter | Type | Meaning |
|---|---|---|
| `[now]` | `number` | the time in ms (default: now) |

Returns `string`.

### drishti_rdp-graph.js

#### `rdpGraph(o)`

A graph of a Data Protocol host.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | the options of rdpSource (base, fetch, headers, ...) without table, and name: the graph's name |

Returns `{load: function(Object): Promise&lt;Object&gt;, expand: function(Object): Promise&lt;Object&gt;, schema: function(): Promise&lt;Object&gt;, nodes: Object, edgeSource: Object}} load({top, by, keep, filter}) and expand({id, hops, dir, top, by}) answer {nodes, edges, hidden, dropped`: (dropped: edges left out for want of a node the reader may not see).

### drishti_rdp-wire.js

#### class `RdpError`

A Data Protocol error: the code (rdp.*), the HTTP status and the host's error object.

##### `new RdpError(status, error)`

| Parameter | Type | Meaning |
|---|---|---|
| `status` | `number` | the HTTP status (0: raised here) |
| `[error]` | `Object` | the host's error object (code, message, ...) |

#### class `RdpBridge`

The view's end of the in-process bridge (PROTOCOL 12; a desktop host's web view channel): `hello` first, the host's `welcome` kept (its maskReasons, can and limits: the bridge's base document); requests as bridge messages, each answered once by `res` (or `res.arrow`); subscriptions as `sub` / `unsub`, the host's `msg` frames routed by their `sub` id; `ping` answered by `pong`. Only messages from the given channel are read; a message type not known here is ignored (PROTOCOL 14).

##### `new RdpBridge(ch)`

| Parameter | Type | Meaning |
|---|---|---|
| `ch` | `{post: function(Object), listen: function(function): function}` |  |

##### `RdpBridge.welcome(ms)`

The host's `welcome` (PROTOCOL 12: {v, can?, limits?, maskReasons?}), or null when none came within ms.

| Parameter | Type | Meaning |
|---|---|---|
| `[ms]` | `number` | how long to wait for it (default 2000) |

Returns `Promise&lt;?Object&gt;`.

##### `RdpBridge.request(method, path, body, accept)`

An HTTP-shaped request as its bridge message (tables, a table's schema, its query).

| Parameter | Type | Meaning |
|---|---|---|
| `method` | `string` | the HTTP method it stands for |
| `path` | `string` | /tables, /tables/{name} or /tables/{name}/query |
| `[body]` | `Object` | the query document |
| `[accept]` | `string` | 'arrow' for an Arrow answer |

Returns `Promise&lt;*&gt;`: the body of the answer (Arrow: its bytes).

##### `RdpBridge.subscribe(table, after, filter, everyMs, onFrame, onError, window)`

Follows a table: frames as the HTTP stream gives them (msg, gap; a `subd` first when windowed).

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `string` | the table |
| `after` | `{epoch: string, seq: number}` | the position to follow from |
| `filter` | `?Object` | a filter tree or null |
| `everyMs` | `number` | conflation (0: none) |
| `onFrame` | `function(Object): void` | each frame |
| `onError` | `function(Error): void` | a failure |
| `[window]` | `{keys: Array, top: boolean}` | a windowed stream |

Returns `function(): void`: stops.

##### `RdpBridge.write(table, change)`

A write (PROTOCOL 12 `write`, 16): answered by res whose body is {change, state, message, version?}.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `string` | the table |
| `change` | `Object` | the change |

Returns `Promise&lt;Object&gt;`: the answer.

##### `RdpBridge.window(sub, keys, top)`

A windowed subscription's window changed (PROTOCOL 16 `win`).

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `string` | the subscription (its subd frame) |
| `keys` | `Array` | the keys the page shows |
| `top` | `boolean` | whether it starts at the table's top |

Returns `Promise&lt;void&gt;`.

#### `rdpHubSubscribe(hub)`

A drishti-events hub (anything with subscribe(topic, fn, options) and on(topic, fn); nothing is imported) as the `subscribe` hook of rdpFollow: the table on the topic rdp.&lt;table&gt; (PROTOCOL 8.2), each message a frame of the one handler of rdpSource, a resync of the hub for the topic a gap, a change of fidelity a fidelity frame; the hub's own resume is asked for.

| Parameter | Type | Meaning |
|---|---|---|
| `hub` | `{subscribe: function(string, function, Object): *, on: ?function(string, function): *}` |  |

Returns `function(string, Object, function, function, Object): function(): void`: the hook.

#### `rdpArrowPage(A, bytes)`

An Arrow IPC stream (PROTOCOL 5.2) as the columnar-by-row JSON page the host would have answered (PROTOCOL 5.1), every protocol fact of the schema metadata kept (page.json `arrowSchemaMetadata`): version {epoch, seq, at?}, historical, total, next, notices. A masked cell is {$masked: true}, with its reason when the host gave one (PROTOCOL 3.2: the `&lt;name&gt;$masked` and `&lt;name&gt;$reason` columns are read, never returned as data columns).

| Parameter | Type | Meaning |
|---|---|---|
| `A` | `Object` | the Apache Arrow JS module (vendored; drishti-data's arrowLib) |
| `bytes` | `Uint8Array` |  |

Returns `Object`.

#### `rdpNdjsonPage(text)`

NDJSON text (PROTOCOL 5.3: a header object, then one array of cells per line) as the columnar-by-row JSON page.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `Object`.

#### `rdpFollow(o)`

The change stream of a table after a position, the frames (`msg`, `gap`, and `subd` of a windowed stream) parsed, in the minimal SSE form (PROTOCOL 8.2) read with fetch, through a host's own subscription, or over the bridge. The plain stream is `GET {base}/changes?table=&after=&lt;epoch&gt;:&lt;seq&gt;` (the form every host with `changes` offers); a filtered (only the matching rows), conflated (at most one message per everyMs, 8.4) or windowed ({keys, top}: only the patches of the keys the page shows, 16) stream is `POST {base}/changes` with those in the body. Which of them the table declares is the caller's check (rdpSource).

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` | {fetch, base, headers, table, after: {epoch, seq}, filter, everyMs, window, bridge, subscribe, onFrame, onError, onEnd} |

Returns `function(): void`: stops.

#### `sseFrames(onFrame)`

The frames of an SSE body as they arrive: events end at a blank line, lines end at CR LF, LF or CR (the SSE grammar), `data:` lines joined; each event's data parsed as JSON. A CR LF split between two chunks is one line end.

| Parameter | Type | Meaning |
|---|---|---|
| `onFrame` | `function(Object): void` | each parsed frame |

Returns `{push: function(string): void}`.

### drishti_rdp-live.js

#### `rdpSpec(schema, o)`

The declaration LiveSetGrid draws, from a table's schema.

| Parameter | Type | Meaning |
|---|---|---|
| `schema` | `Object` | the table's schema document |
| `[o]` | `{title: string}` |  |

Returns `Object`.

#### `rdpLiveSet(source, o)`

A Data Protocol source as the three things LiveSetGrid takes.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `Object` | an rdpSource (live: true to follow its changes) |
| `[o]` | `{title: string, snapshotRows: number}` |  |

Returns `Promise&lt;{spec: Object, api: Object, channel: Object, source: Object}&gt;`.

### Types of drishti-data

#### `RowRequest` : `Object`

A request for rows (the grid's BlockRequest).

| Name | Type | Meaning |
|---|---|---|
| `startRow` | `number` |  |
| `endRow` | `number` | exclusive |
| `[sortModel]` | `Array&lt;{colId: string, sort: string}&gt;` |  |
| `[filterModel]` | `Object&lt;string, Object&gt;` |  |
| `[quickFilter]` | `string` |  |
| `[rowGroupCols]` | `string[]` |  |
| `[groupKeys]` | `string[]` |  |
| `[valueCols]` | `Array&lt;{colId: string, aggFunc: string}&gt;` |  |
| `[signal]` | `AbortSignal` |  |

#### `DataSource` : `Object`

A data source.

| Name | Type | Meaning |
|---|---|---|
| `getRows` | `function(RowRequest): Promise&lt;{rows: Object[], rowCount: number}&gt;` |  |
| `capabilities` | `{sort: boolean, filter: boolean, group: boolean, pivot: boolean, live: boolean}` |  |
| `[subscribe]` | `function(function(Object): void): function(): void` | live messages (a liveSource) |

## drishti-chart

Bundle `elements/drishti-chart/drishti_chart.js`, global `Drishti.elements.chart`; requires drishti-core, drishti-inputs.

### drishti_chart-spec.js

#### `registerKind(name, def, o)`

Registers a kind (a domain library's too). A name already taken is refused unless replace is said.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `def` | `KindDef` |  |
| `[o]` | `{replace: boolean}` |  |

Returns `void`.

#### `kindOf(name)`

A registered kind, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?KindDef`.

#### `kindList()`

The registered kinds in the order they were registered: name, label and family.

Returns `Array&lt;{name: string, label: string, family: string, cartesian: boolean}&gt;`.

#### `checkSpec(spec)`

A spec's problems, each with its path: an unknown kind, a missing field, a condition that does not read, a value of the wrong kind.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |

Returns `Array&lt;{path: string, message: string}&gt;`.

#### `normalizeSpec(spec)`

A spec ready to draw: x, y and value as objects, the defaults filled in (legend at the bottom, click to Explain, every export, the data table on). The spec given is not changed.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |

Returns `Object`.

#### `specText(spec, o)`

The spec as people read it: two-space JSON with the keys in a stable order (kind, title, data first); inline rows shortened to their count so the spec stays readable beside the chart.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `[o]` | `{rows: boolean}` | rows: keep inline rows whole (copy spec does) |

Returns `string`.

### drishti_chart-data.js

#### `rowsOf(data)`

The rows of a spec's data as objects.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `*` | an array of objects, {rows: [...]} (objects, or arrays with columns), {values: [...]} or a server answer {columns: [names or {name}], rows: [[...]]} |

Returns `Object[]`.

#### `fieldOf(enc)`

The name of the field an encoding names: "DESK", {field: "DESK"}, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `enc` | `*` |  |

Returns `?string`.

#### `num(v)`

A number, or null when the value is not one.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `?number`.

#### `members(rows, field, order)`

The members of a field in the order they first appear (or the order given; members not in it follow).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `field` | `string` |  |
| `[order]` | `string[]` |  |

Returns `string[]`.

#### `sumBy(rows, key, field)`

The sum of a field over rows grouped by keys (a wide table from long rows): {key: sum}.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `key` | `function(Object): string` |  |
| `field` | `string` |  |

Returns `Map&lt;string, number&gt;`.

#### `bin(values, o)`

The bins of a histogram: equal widths over the values' range (or the extent given), each with its count.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `number[]` |  |
| `[o]` | `{bins: number, extent: number[]}` | bins default 20 (Sturges' rule when "auto") |

Returns `Array&lt;{x0: number, x1: number, count: number}&gt;`.

#### `quantile(sorted, p)`

A quantile of sorted numbers (linear between the two nearest, as R's type 7).

| Parameter | Type | Meaning |
|---|---|---|
| `sorted` | `number[]` | ascending |
| `p` | `number` | 0 to 1 |

Returns `?number`.

#### `boxStats(values)`

The five figures of a box (whiskers at the furthest values within 1.5 IQR) and the values beyond them.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `number[]` |  |

Returns `?{box: number[], outliers: number[], n: number}`: box: [low whisker, Q1, median, Q3, high whisker].

#### `quantileBreaks(values, classes)`

The class breaks of a quantile scale: classes - 1 breaks, each the value at its quantile of the values with a figure.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Array&lt;?number&gt;` | null: no data |
| `[classes=5]` | `number` |  |

Returns `{breaks: number[], min: ?number, max: ?number}`.

#### `classOf(v, breaks)`

The class of a value under quantile breaks: 0 to breaks.length, or -1 for no data.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `breaks` | `number[]` |  |

Returns `number`.

#### `compileCondition(text)`

Reads a condition into a function of a row: comparisons (&lt; &lt;= &gt; &gt;= == != === !==) of numbers, strings and fields (a bare name, or datum.name and datum['name'] as Vega-Lite writes them), arithmetic (+ - * /, unary minus), !, && and \|\|, and brackets. Nothing else (no calls, no assignments): an unreadable condition is an error with its place.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | for example "hypothetical &lt; -var99" or "datum.MTM &lt; 0" |

Returns `function(Object): *`.

#### `conditionFields(text)`

The fields a condition reads (for the data table and the spec's checks).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string[]`.

### drishti_chart-theme.js

#### `CHART_DENSITIES`

The densities: font size, the chart's inner padding, the symbol size and the line width.

#### `chartTheme(o)`

The chart's theme: drishti-core's visualTheme (tokens, palette, tones, ramps) and the chart's sizes at the density.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{element: Element, theme: string, density: string, tokens: Object&lt;string, string&gt;}` | as visualTheme's |

Returns `ChartTheme`.

#### `textStyle(th, colour)`

The text style of the chart's words at the density.

| Parameter | Type | Meaning |
|---|---|---|
| `th` | `ChartTheme` |  |
| `[colour]` | `string` | default: faint |

Returns `Object`.

#### `axisOf(th, base, fmt)`

An axis of the theme: its line, ticks, split lines and labels with their formatter.

| Parameter | Type | Meaning |
|---|---|---|
| `th` | `ChartTheme` |  |
| `base` | `Object` | the ECharts axis (type, data, name ...) |
| `[fmt]` | `function(*): string` | the labels' formatter (value axes) |

Returns `Object`.

### drishti_visual.js

#### `blend(a, b, f)`

A colour between two (each a hex or rgb() colour), as rgb().

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `string` |  |
| `b` | `string` |  |
| `f` | `number` | 0 is a, 1 is b |

Returns `string`.

#### `alpha(c, a)`

A colour with an alpha, as rgba().

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `string` |  |
| `a` | `number` | 0 to 1 |

Returns `string`.

#### `toneColour(th, tone, i)`

A tone a spec names (good, bad, warn, accent, muted ...) as its colour, or the colour itself, or the palette's nth.

| Parameter | Type | Meaning |
|---|---|---|
| `th` | `VisualTheme` |  |
| `tone` | `*` | a name, a colour, or a number (the palette's index) |
| `[i]` | `number` | the palette's index when tone is empty |

Returns `string`.

#### `rampColour(ramp, v, lo, hi)`

The colour of a value on a ramp (five colours) between lo and hi.

| Parameter | Type | Meaning |
|---|---|---|
| `ramp` | `string[]` |  |
| `v` | `number` |  |
| `lo` | `number` |  |
| `hi` | `number` |  |

Returns `string`.

#### `formatterFor(f)`

A formatter for a spec's format: a drishti-core named format (amount0, pct2, compact ...), money (compact, two decimals), number, integer, percent, bp, date, {currency: 'USD'}, or a function. Nothing given: a compact figure for large values, else up to two decimals.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `*` |  |

Returns `function(*): string`.

### drishti_chart-interval.js

#### `INTERVAL_CAP`

The cap's length in pixels.

#### `boundsOf(rows, e, iv)`

The bounds of one point, from its one row (none when the point folded several rows).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `e` | `?{r: number[]}` | the point's entry |
| `iv` | `ChartInterval` |  |

Returns `{low: ?number, high: ?number}`.

#### `boundsText(value, b, fmt, label)`

A point's value in words with its bounds: "0.8% (≤ 2.1%)", "(≥ 0.1%)" or "(0.1% to 2.1%)", the label first inside the brackets.

| Parameter | Type | Meaning |
|---|---|---|
| `value` | `string` | the value, formatted |
| `b` | `{low: ?number, high: ?number}` |  |
| `fmt` | `function(*): string` |  |
| `[label]` | `string` |  |

Returns `string`.

#### `intervalSeries(p)`

The helper series that draws a series' bounds, over its points.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{name: string, colour: string, horizontal: boolean, xs: Array&lt;*&gt;, bounds: Array&lt;{low: ?number, high: ?number}&gt;, values: Array&lt;?number&gt;, given: string[]}` | xs: each point's place on the category or time axis (an index for categories), values: its value, given: which bounds the data has ('low', 'high') |

Returns `Object`: an ECharts custom series.

### drishti_chart-kinds.js

#### `rowId(spec, row, i)`

The id of a row (the spec's id field, else its index).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `row` | `Object` |  |
| `i` | `number` |  |

Returns `string`.

#### `seriesDefs(spec, rows)`

The series a spec draws over x: a list of fields (wide rows), one series per member of a field ({by}: long rows, y.field the value), or y's field alone.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `rows` | `Object[]` |  |

Returns `Array&lt;{name: string, field: string, test: ?function(Object): boolean, def: Object}&gt;`.

#### `annotationMarks(spec, rows, th, o)`

The annotations of a spec as ECharts mark lines, mark areas and mark points of a series (the first one drawn).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `rows` | `Object[]` |  |
| `th` | `Object` | the chart theme |
| `o` | `{horizontal: boolean, fmt: function(*): string, xfmt: function(*): string}` |  |

Returns `Object} {markLine, markArea, markPoint`: for the series.

#### `buildSeriesChart(spec, rows, env)`

Line, area and bar: categories (or time, or values) on one axis, one series per field or member, with stacks, percent stacks, negated series, dashed styles, a right-hand axis, conditional marks and annotations.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `rows` | `Object[]` |  |
| `env` | `{theme: Object, fmt: function(*): string, xfmt: function(*): string}` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildScatter(spec, rows, env)`

Scatter and bubble: two value axes, a series per colour member, a size field scaled by area for bubbles.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildHistogram(spec, rows, env)`

Histogram: the values of a field in equal bins (a value axis, so lines at a value, risk measure's for one, sit where they belong), with the tail beyond a value in its own tone.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | bins (a count or "auto"), binned (the server's bins {edges, counts}: drawn as they are, no rows needed), tail {below\|above: a number or a field of the first row, tone} |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildWaterfall(spec, rows, env)`

Waterfall: each step's change from the one before, as floating bars, with totals (the first, the last, or rows marked by a field) drawn from zero; increases and decreases in their tones.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | category, value, totals (['first', 'last'] or {field}), up and down (tones; default good and bad) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildBoxplot(spec, rows, env)`

Box plot: the five figures of a field's values per category (whiskers at 1.5 IQR) and the values beyond them as points. Or the server's figures as they are (spec.boxes names the fields of low, q1, median, q3, high and n in one row per category).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | category, value, boxes ({low, q1, median, q3, high, n}: field names) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildHeatmap(spec, rows, env)`

Heatmap: a value at each (x, y) pair of categories, coloured on a sequential or diverging scale (diverging is centred on mid, 0 by default), with the legend's scale under it; or coloured by a category (value.type 'category': a tone each, the legend's keys); with annotation tracks on either axis (drishti_chart-tracks.js).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x, y ({field, order, domain: every member in order (an empty one too), labels: false hides the axis's words}), value ({field, type, tones, order}), scale {type: 'sequential'\|'diverging', mid}, labels, tracks, trackSize |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `overviewStrip(option, spec, xs, th)`

A heatmap's overview strip: a window over its columns (the heatmap and every x track move together) with a slider under it, for a wide matrix on a narrow screen. spec.zoom: true, or {window: [first, last]} (column indexes).

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | changed in place |
| `spec` | `Object` |  |
| `xs` | `string[]` | the columns |
| `th` | `Object` |  |

Returns `void`.

#### `buildCandlestick(spec, rows, env)`

Candlestick: open, close, low and high of each date, up in the good tone and down in the bad one.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x (the date), open, close, low, high (fields) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildLayers(spec, rows, env, kindOf, rowsOfSpec)`

Layers: several cartesian specs over the same axes (a strip of dots with a tick at each median; bars with a line), the data and the encodings a layer leaves out taken from the spec around it, categories the union of every layer's.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | layers: [specs] |
| `rows` | `Object[]` | the spec's rows (a layer with no data of its own uses them) |
| `env` | `Object` |  |
| `kindOf` | `function(string): ?Object` | the kind registry's lookup |
| `rowsOfSpec` | `function(Object): Object[]` | a layer's rows |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `registerAxisKinds()`

Registers the kinds of this module (the library's entry calls it once).

Returns `void`.

### drishti_chart-kinds2.js

#### `buildPie(spec, rows, env)`

Pie and donut: a value per category (summed), the largest first unless the spec keeps its order; small slices beyond top folded into "Other".

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | category, value, top (default 12), sort (false: as given) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildGauge(spec, rows, env)`

Gauge: one figure against its range, with bands in tones (a limit's green, amber and red).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | value ({field} of the first row, or {value}), min, max, bands [{to, tone}], format |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildTreemap(spec, rows, env)`

Treemap: a value nested by levels of fields (desk, then book), each top-level member in its palette colour.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | levels (fields, outermost first) or category, value |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildSankey(spec, rows, env)`

Sankey: flows from a source to a target with a value (the links summed), nodes in palette colours.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | source, target, value (fields) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `registerOtherKinds()`

Registers the kinds of this module (the library's entry calls it once).

Returns `void`.

### drishti_chart-kinds4.js

#### `buildLollipop(spec, rows, env)`

Lollipop: a stem and a head at each position; the head's colour a category or a number.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x (position), y (height), colour ({field, tones} or {field, scale, mid, legend: [{name, value}]: the keys of a number}), length (the axis's end), bands [{name, from, to}] |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildTrace3d(spec, rows, env)`

A 3D trace: points joined in order, coloured by a figure; flat (x against y) where three dimensions cannot be drawn.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x, y, z, order (the field the points are joined by), colour, id, turn, fallback ('flat', the default: x against y; 'table': the data table shown where three dimensions cannot be drawn), selected (ids drawn larger; the card's selection does it too), gl (true or false forces the drawing; default canDraw3d) |
| `rows` | `Object[]` |  |
| `env` | `Object` | {theme, fmt, still: reduced motion} |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildSegmented(spec, rows, env)`

Segmented scatter: one long axis of named segments, threshold lines, the points past the first threshold in its tone, top labels.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x, y, segments ([{name, from, to}] or {values, tones}), thresholds ([{value, label, tone}]: the first colours the points at or above it), labelTop ({field, n}) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildMatrix(spec, rows, env)`

Matrix: category cells in the given order of rows and columns, every column kept, tracks, the overview strip past 150 columns.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x ({field, domain, labels}), y ({field, domain}), value ({field, tones, order, title}), tracks, zoom |
| `rows` | `Object[]` | the non-empty cells |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `canDraw3d(root)`

Whether three dimensions can be drawn here: ECharts GL loaded and WebGL on.

| Parameter | Type | Meaning |
|---|---|---|
| `[root]` | `Object` | the window |

Returns `boolean`.

#### `ensure3d()`

Loads the vendored ECharts GL once (vendor/echarts-gl/); resolves either way (a trace3d is drawn flat without it).

Returns `Promise&lt;boolean&gt;`: whether three dimensions can be drawn.

#### `registerSequenceKinds()`

Registers lollipop, trace3d, segmented and matrix.

Returns `void`.

### drishti_chart-tracks.js

#### `trackValues(t, rows, keyField, keys)`

The values of a track by member: its values, or its field read from the first row of each member.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `HeatTrack` |  |
| `rows` | `Object[]` | the heatmap's rows |
| `keyField` | `string` | the field of the track's axis (x or y) |
| `keys` | `string[]` | the axis's members, in order |

Returns `Array&lt;*&gt;`: one value per member (null where none).

#### `trackColour(t, vals, th)`

How a track's (or category cells') values are coloured: a function of a value to its colour, and the legend's keys for a category.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `HeatTrack` |  |
| `vals` | `Array&lt;*&gt;` |  |
| `th` | `Object` | the chart theme |

Returns `{colour: function(*): ?string, category: boolean, keys: Array&lt;{name: string, colour: string, style: string}&gt;}`.

#### `categoryCells(spec, rows, th)`

Category cells: the heatmap's cells coloured by a category (spec.value.type 'category') rather than a scale.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | the heatmap's spec (value: {field, type: 'category', tones, order}) |
| `rows` | `Object[]` |  |
| `th` | `Object` |  |

Returns `{colour: function(*): ?string, keys: Array&lt;{name: string, colour: string, style: string}&gt;, codes: string[]}`: codes: the categories in order (a cell's number is its index).

#### `addTracks(option, spec, rows, axes, env, table)`

Adds a heatmap's tracks to its option: the heatmap's grid keeps index 0 (its axes too, so a selection's outline lands on it), and each track is a grid of its own on the same members, sharing the heatmap's left and right edges (x) or top and bottom (y). The heatmap's grid is laid out with room for them; the data table gains a column (x: a row) per track. Changes option and table in place.

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | the heatmap's option (one grid, one x and one y axis) |
| `spec` | `Object` | its spec (tracks, trackSize: a strip's thickness in pixels, default 10) |
| `rows` | `Object[]` |  |
| `axes` | `{xs: string[], ys: string[], xf: string, yf: string}` | the heatmap's members and fields |
| `env` | `Object` | {theme, fmt} |
| `table` | `{columns: Array, rows: Array}` | the data table (rows by y member) |

Returns `Array&lt;{name: string, colour: string, style: string}&gt;`: the legend's keys of the category tracks.

### drishti_chart-overlays.js

#### `segmentOf(segs, v)`

The segment a value falls in (by from and to, the segments in order), or -1.

| Parameter | Type | Meaning |
|---|---|---|
| `segs` | `Array&lt;{from: number, to: number}&gt;` |  |
| `v` | `number` |  |

Returns `number`.

#### `scatterOverlays(option, spec, rows, env)`

Adds a scatter's segments, top labels and surface to its option (in place); the first series carries the bands.

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | the scatter's option |
| `spec` | `Object` | segments, labelTop, surface (above) |
| `rows` | `Object[]` |  |
| `env` | `Object` | {theme, fmt} |

Returns `Array&lt;{name: string, colour: string, style: string}&gt;`: legend keys it adds (none today).

### drishti_chart-frames.js

#### `frameValues(rows, frames)`

The frames of a field: the values given, or the field's distinct values (numbers ascending, else text order).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `frames` | `ChartFrames` |  |

Returns `Array&lt;*&gt;`.

#### `frameRows(rows, frames, values, index)`

The rows drawn at a frame: the frame's own (mode only) or every frame's up to it (mode upto).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `frames` | `ChartFrames` |  |
| `values` | `Array&lt;*&gt;` | the frames in order |
| `index` | `number` | the frame's index |

Returns `Object[]`.

#### `reducedMotion(win)`

Whether the person asked for reduced motion (Play is then not offered).

| Parameter | Type | Meaning |
|---|---|---|
| `[win]` | `Window` |  |

Returns `boolean`.

#### class `FrameBar`

The frames' bar in a chart's card: Play (or Pause), the slider and the frame's words. It tells its owner the index chosen.

##### `new FrameBar(doc, onFrame)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `onFrame` | `function(number, {playing: boolean}): void` | called with the index chosen (by the slider, a key or Play) |

##### `FrameBar.set(frames, values)`

Sets the frames (a new spec or new rows); keeps the frame shown when it is still there.

| Parameter | Type | Meaning |
|---|---|---|
| `frames` | `ChartFrames` |  |
| `values` | `Array&lt;*&gt;` |  |

Returns `number`: the index shown.

##### `FrameBar.go(i)`

Shows a frame by its index (clamped).

| Parameter | Type | Meaning |
|---|---|---|
| `i` | `number` |  |

Returns `void`.

##### `FrameBar.play()`

Plays the frames from the one shown (from the first when the last is shown), one each interval, and stops at the last.

Returns `boolean`: false when Play is not offered (reduced motion, or no frames).

##### `FrameBar.stop()`

Stops playing.

Returns `void`.

### drishti_chart-geo.js

#### `equalEarth(lon, lat)`

The Equal Earth projection (Šavrič, Patterson and Jenny, 2018): equal area, the world's shapes kept pleasant.

| Parameter | Type | Meaning |
|---|---|---|
| `lon` | `number` | degrees |
| `lat` | `number` | degrees |

Returns `number[]`: [x, y] (y down).

#### `albers(o)`

An Albers equal-area conic projection with two standard parallels.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{p1: number, p2: number, p0: number, l0: number}` | standard parallels, the origin's latitude and the central meridian |

Returns `function(number, number): number[]`: (lon, lat) to [x, y] (y down).

#### `plateCarree(midLat, l0)`

A plate carrée scaled at a latitude (for a country where a conic does not fit).

| Parameter | Type | Meaning |
|---|---|---|
| `midLat` | `number` |  |
| `l0` | `number` | the central meridian |

Returns `function(number, number): number[]`.

#### `projectGeometry(g, fn)`

A projected copy of a GeoJSON geometry (Polygon, MultiPolygon, Point).

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `Object` |  |
| `fn` | `function(number, number): number[]` |  |

Returns `Object`.

#### `coreExtent(features)`

The extent a country's map is fitted to (lon/lat): its rings near the area-weighted centre, so far-away parts (France's overseas regions) do not shrink the mainland; they stay on the map, reachable by panning.

| Parameter | Type | Meaning |
|---|---|---|
| `features` | `Object[]` | GeoJSON features (polygons; points ignored) |

Returns `{lon0: number, lat0: number, lat1: number, lonMin: number, lonMax: number}`.

#### `countryProjection(iso3, features)`

The projection of a country's regions: Albers for the United States and Canada (Statistics Canada's parallels), a conic fitted to the country's core extent otherwise, a scaled plate carrée where a conic cannot fit (the parallels on both sides of the equator).

| Parameter | Type | Meaning |
|---|---|---|
| `iso3` | `string` |  |
| `features` | `Object[]` |  |

Returns `{name: string, project: function(number, number): number[], extent: Object}`.

#### `US_INSETS`

The insets of the United States: Alaska and Hawaii, each in its own Albers, scaled and set under the lower 48's south-west; area is the lon/lat box ([west, south, east, north]) whose points are drawn in the inset (a point given by its longitude and latitude).

#### `prepareRegions(geo)`

A country's regions projected: polygons named by their ISO 3166-2 code (so the engine's map matches data by code), the small ones as points, the extent to fit, and for the United States Alaska and Hawaii moved into insets with their frames.

| Parameter | Type | Meaning |
|---|---|---|
| `geo` | `Object` | regions/&lt;ISO3&gt;.json |

Returns `RegionGeo`.

#### `prepareWorld(geo, pts)`

The world projected (Equal Earth): countries named by ISO alpha-3, the small ones (world-points.json) as points.

| Parameter | Type | Meaning |
|---|---|---|
| `geo` | `Object` | world-countries.json |
| `[pts]` | `Array&lt;{iso3: string, iso2: string, name: string, lon: number, lat: number}&gt;` | world-points.json |

Returns `RegionGeo`.

#### `findPlace(geo, code)`

The place a code or name means on a level: an ISO alpha-3 or alpha-2 country, an ISO 3166-2 region ("US-CA"), a region's code without its country ("CA" on the United States' map) or an English name; null when the map has no such place.

| Parameter | Type | Meaning |
|---|---|---|
| `geo` | `RegionGeo` |  |
| `code` | `*` |  |

Returns `?{code: string, name: string}`.

#### `locate(geo, lon, lat)`

A longitude and latitude on a level's map ([x, y] projected): the level's projection, or for the United States a point in Alaska or Hawaii placed in its inset, as the state's shape is.

| Parameter | Type | Meaning |
|---|---|---|
| `geo` | `RegionGeo` |  |
| `lon` | `number` |  |
| `lat` | `number` |  |

Returns `number[]`.

#### `createGeoLoader(o)`

A loader of the shapes: the world once, each country's regions the first time they are asked, cached for the session (a failed load is forgotten, so it can be asked again).

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{base: string, fetchJson: function(string): Promise&lt;Object&gt;}` | base: the maps folder, required ("/vendor/echarts/maps/"); fetchJson: how to read a file (default: fetch, same origin) |

Returns `{world: function(): Promise&lt;RegionGeo&gt;, regions: function(string): Promise&lt;RegionGeo&gt;, regionLevel: function(string): Promise&lt;RegionGeo&gt;, hasRegions: function(string): boolean, loads: string[]}`.

#### `holdAntimeridian(g)`

A copy of a geometry whose rings cross the antimeridian (a ring spanning more than 180 degrees of longitude, as Fiji's and Russia's do at 1:110m) held on the side most of the ring is on, so no ring draws a line across the whole map.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `Object` |  |

Returns `Object`.

#### `fitView(geo, width, height)`

The view that shows a level's fit box in a drawing of a size: the centre and zoom of the map, whose unzoomed view is the box of everything drawn fitted to the drawing (the aspect kept).

| Parameter | Type | Meaning |
|---|---|---|
| `geo` | `RegionGeo` |  |
| `[width=1]` | `number` | the drawing's width |
| `[height=1]` | `number` | the drawing's height |

Returns `{center: number[], zoom: number}`.

### drishti_world-regions.js

#### `WORLD_REGIONS` : `{continents: Object&lt;string, string&gt;, subregions: Object&lt;string, {name: string, continent: string, countries: string[]}&gt;, byCountry: Object&lt;string, string&gt;}`

The one grouping of countries (ISO alpha-3) into sub-regions and continents, from Natural Earth (public domain): codes CT-&lt;ABC&gt; and SR-&lt;NAME&gt;.

### drishti_chart-regions.js

#### `REGION_START_LEVELS`

The level names the map starts at: the world's countries, or its continents.

#### `isRegionLevel(level)`

Whether a level string is one of the region levels (continents, a continent's code CT-…, a sub-region's code SR-…).

| Parameter | Type | Meaning |
|---|---|---|
| `level` | `string` |  |

Returns `boolean`.

#### `regionOf(iso3)`

A country's region: its sub-region and continent (code and name), or null when the table does not list it.

| Parameter | Type | Meaning |
|---|---|---|
| `iso3` | `string` |  |

Returns `?{subregion: {code: string, name: string}, continent: {code: string, name: string}}`.

#### `regionName(code)`

The name of a region by its code (a continent's or a sub-region's), else the code.

| Parameter | Type | Meaning |
|---|---|---|
| `code` | `string` |  |

Returns `string`.

#### `prepareRegionLevel(world, level)`

The geography of a region level from the projected world: 'continents' (every continent as one place), 'CT-…' (that continent's sub-regions as places), 'SR-…' (that sub-region's countries, drawn as the world draws them).

| Parameter | Type | Meaning |
|---|---|---|
| `world` | `import('./drishti_chart-geo.js').RegionGeo` | prepareWorld's answer |
| `level` | `string` |  |

Returns `import('./drishti_chart-geo.js').RegionGeo`: with regionKind ('continents'\|'subregions'\|'countries'), title and trail (the levels above, to go back to).

#### `bounds(pts)`

The box of points [[x, y], ...]: [minX, minY, maxX, maxY].

| Parameter | Type | Meaning |
|---|---|---|
| `pts` | `number[][]` |  |

Returns `number[]`.

### drishti_chart-map.js

#### `mapMetrics(spec)`

The metrics a map offers (its picker): the spec's metrics, or its value alone.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |

Returns `Array&lt;{field: string, title: string, format: *}&gt;`.

#### `placeValues(spec, rows, geo, metric)`

Each place's value on a level: the rows matched to places (by the place field: an ISO code or a name) and summed per place; places without a figure keep null (no data); rows that match no place are counted.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `rows` | `Object[]` |  |
| `geo` | `import('./drishti_chart-geo.js').RegionGeo` |  |
| `metric` | `{field: string}` |  |

Returns `{places: Array&lt;{code: string, name: string, point: boolean, v: ?number, r: number[], ids: string[]}&gt;, unmatched: number}`.

#### `mapScale(places, th, scale)`

The choropleth's scale: quantile classes (each with its range, colour and count of places, and the no-data count) or a continuous ramp; colourOf gives a value's colour, classOf its class.

| Parameter | Type | Meaning |
|---|---|---|
| `places` | `Array&lt;{v: ?number}&gt;` |  |
| `th` | `Object` | the chart theme |
| `[scale]` | `{type: ('quantile'\|'continuous'), classes: number}` |  |

Returns `{type: string, classes: Array&lt;{from: number, to: number, colour: string, count: number}&gt;, nodata: number, min: ?number, max: ?number, colourOf: function(?number): ?string, classOf: function(?number): number}`.

#### `ranking(places, n)`

The top places by value (largest first), with their share of the level's total.

| Parameter | Type | Meaning |
|---|---|---|
| `places` | `Array&lt;{code: string, name: string, v: ?number}&gt;` |  |
| `[n=10]` | `number` |  |

Returns `Array&lt;{code: string, name: string, v: number, share: number, rank: number}&gt;`.

#### `buildMap(spec, rows, geo, env)`

The map as the engine draws it, with what the view shows around it.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | normalised |
| `rows` | `Object[]` |  |
| `geo` | `import('./drishti_chart-geo.js').RegionGeo` | projected shapes of the level |
| `env` | `{theme: Object, mapName: string, metric: Object, highlight: ?number, selected: string[], hatch: *, width: number, height: number}` | mapName: the name the shapes are registered under; highlight: a legend class to keep bright; selected: place codes outlined; hatch: the no-data fill (a pattern; default the theme's no-data colour); width and height: the drawing's size in pixels (the view fits the level to it) |

Returns `Object} {option, places, scale, ranking, table, summary, unmatched, legend`.

#### `registerMapKind()`

Registers the map kind: its build needs the shapes, so the view draws it (drishti_map-view.js); the registry lists it for the studio and the spec's checks.

Returns `void`.

### drishti_chart-vega.js

#### `colourTone(c)`

A colour as the tone people meant: red is bad, green good, orange or amber accent, grey muted, anything else link.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `string` | a CSS colour (hex or a name) |

Returns `string`.

#### `d3Format(f)`

A d3 number format as drishti-core's named format (or a format object): ",.0f" amount0, ",.2f" amount2, ".0%" pct0, ".2%" pct2, "~s" and ".2s" compact, "$,.0f" amount0; null when there is no near match.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `string` |  |

Returns `*`.

#### `fromVegaLite(vl, o)`

A Vega-Lite specification as a drishti-chart spec, with every part that did not translate.

| Parameter | Type | Meaning |
|---|---|---|
| `vl` | `Object` | the Vega-Lite specification (data inline; a url is refused) |
| `[o]` | `{rows: Object[], title: string}` | rows: the data when the specification has none (a BI visual's own rows) |

Returns `{spec: ?Object, unsupported: string[], refused: ?string}`: refused: why nothing is drawn (a url, nothing to draw, or the features that do not translate, each with what to use instead); a spec is only given when the whole specification translated.

#### `vegaLiteAlternative(path)`

What to use instead of an unsupported Vega-Lite feature, from its path in the specification.

| Parameter | Type | Meaning |
|---|---|---|
| `path` | `string` | a path fromVegaLite listed ("$.facet", "$.layer[1].encoding.text", "$.transform[0]", "$.mark (text)") |

Returns `string`: the alternative, in words.

#### `vegaLiteRefusal(unsupported)`

The sentence a refused specification shows: each unsupported feature with what to use instead.

| Parameter | Type | Meaning |
|---|---|---|
| `unsupported` | `string[]` | the paths fromVegaLite listed |

Returns `string`.

#### `vegaLiteIn(host, vl, o)`

A Vega-Lite specification drawn in a host by drishti-chart, or refused there in words (each unsupported feature with what to use instead): never drawn wrong. The refusal is a status paragraph (class dc-refused, data-refused holding the unsupported paths).

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `vl` | `Object` | the Vega-Lite specification |
| `[o]` | `Object` | rows (the data when the specification has none), title, and chartIn's options |

Returns `{chart: ?Object, refused: ?string, unsupported: string[], spec: ?Object}`.

### drishti_chart-parts.js

#### `valueText(p, fmt)`

A mark's figure in words, by its series type (a bar's value, a box's five figures, a bin's range and count, a flow's value).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` | an engine event's params (seriesType, value, data, percent) |
| `fmt` | `function(*): string` | the value format |

Returns `string`.

#### `tooltipElement(doc, params, o)`

The tooltip: a heading (the axis value or the mark's name) and one line per series with its swatch; an element, built with the DOM.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `params` | `(Object\|Object[])` | the engine's params (an array for an axis tooltip) |
| `o` | `{fmt: function(*): string, xfmt: function(*): string, names: function(Object): string}` |  |

Returns `HTMLElement`.

#### `dataTable(doc, table, caption, o)`

The data table: a caption (the chart's description), the columns' headings and every row formatted as on the chart; the first column is the row's heading.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `table` | `{columns: Array&lt;{header: string, format: *}&gt;, rows: Array&lt;Array&lt;*&gt;&gt;}` |  |
| `caption` | `string` |  |
| `[o]` | `{limit: number}` | limit: the most rows drawn (default 2,000; the CSV has every row) |

Returns `HTMLElement`.

#### `legendElement(doc, entries, o)`

The legend's entries: buttons that hide and show their series (aria-pressed), or plain keys where the entries are not series.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `entries` | `Array&lt;{name: string, colour: string, style: string}&gt;` |  |
| `o` | `{toggles: boolean, hidden: Set&lt;string&gt;, onToggle: function(string): void}` |  |

Returns `HTMLElement`.

#### `markSelection(option, ids, th)`

Marks the selected rows' marks: an outline over each (a cartesian chart), or the slices selected (a pie). Rows are matched by id.

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | the engine's option (changed in place) |
| `ids` | `Set&lt;string&gt;` | the selected row ids |
| `th` | `Object` | the chart theme |

Returns `number`: how many marks are marked.

#### `addZoom(option, spec, built, th)`

The overview window of a cartesian chart: an 'inside' zoom on the wheel and a slider with the series' shape under the chart (the card adds drag-to-zoom: dragBrush). A window of indexes ([150, 250]) or values.

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | changed in place |
| `spec` | `Object` |  |
| `built` | `Object` | the kind's answer (its table gives an index's value) |
| `th` | `Object` |  |

Returns `boolean`: whether the chart zooms.

#### `dragBrush(engine, active, colour)`

Drag-to-zoom on a chart's plot: a drag across draws a band and zooms the x axis to it when the mouse is let go (a click, with no drag, stays a click on a mark).

| Parameter | Type | Meaning |
|---|---|---|
| `engine` | `Object` | the chart's engine instance |
| `active` | `function(): boolean` | whether the chart zooms now |
| `colour` | `string` | the band's fill |

Returns `void`.

#### `rangeBrush(engine, active, colour, onBrush, axis)`

A drag on the grid that picks a range of the axis (linked brushing): a band while it moves, onBrush(from, to) with the axis's own values at the end; the band stays until the returned function clears it.

| Parameter | Type | Meaning |
|---|---|---|
| `engine` | `Object` | the chart's engine instance |
| `active` | `function(): boolean` | whether the chart brushes now |
| `colour` | `string` | the band's fill |
| `onBrush` | `function(*, *): void` | given the axis values at the two ends, lower first |
| `[axis='x']` | `('x'\|'y')` |  |

Returns `function(): void`: clears the band.

#### `rectBrush(engine, active, look, onBrush)`

The rectangle brush: a drag on a plot draws a rectangle and, when the mouse is let go, gives the values of both axes at its corners, lower first (a click, with no drag, stays a click on a mark). The rectangle stays until the next drag or the clear function.

| Parameter | Type | Meaning |
|---|---|---|
| `engine` | `Object` | the chart's engine instance |
| `active` | `function(): boolean` | whether the chart brushes now |
| `look` | `{fill: string, stroke: string}` | the rectangle's fill and edge |
| `onBrush` | `function({x: Array&lt;number&gt;, y: Array&lt;number&gt;}): void` | given {x: [low, high], y: [low, high]} in the axes' values |

Returns `function(): void`: clears the rectangle.

#### `idsInBox(option, box)`

The marks of an option inside a rectangle of axis values: the row ids of every point of the first grid whose x and y fall in it.

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | the engine's option (its series' items carry ids) |
| `box` | `{x: Array&lt;number&gt;, y: Array&lt;number&gt;}` |  |

Returns `string[]`.

#### `svgOf(E, option, width, height)`

The chart as SVG text, drawn off screen by the engine's server-side renderer at the card's size (the export's SVG).

| Parameter | Type | Meaning |
|---|---|---|
| `E` | `Object` | the engine (echarts) |
| `option` | `Object` |  |
| `width` | `number` |  |
| `height` | `number` |  |

Returns `string`.

### drishti_map-view.js

#### `MAP_MODES`

A map's modes: ranking (the default) and table .

#### `geoLoader(base, fetchJson)`

The shared loader of a maps folder (one per folder in a page: every map of the page shares its cache).

| Parameter | Type | Meaning |
|---|---|---|
| `base` | `string` |  |
| `[fetchJson]` | `function(string): Promise&lt;Object&gt;` |  |

Returns `Object`.

#### class `MapView`

The map's view inside a Chart: the level, its shapes and rows, the legend, ranking, table, breadcrumb and drill.

##### `new MapView(chart)`

| Parameter | Type | Meaning |
|---|---|---|
| `chart` | `Object` | the Chart it draws in |

##### `MapView.remount()`

Attaches to the card again (after the chart's mode changed): the breadcrumb, the metric picker, the side column or the table, events.

Returns `MapView`.

##### `MapView.metric()`

The metric shown (the picker's).

Returns `Object`.

##### `MapView.load()`

Loads the spec's level (the world, or a country's regions) and draws it.

Returns `Promise&lt;void&gt;`.

##### `MapView.drill(iso3)`

Opens a country's first-level regions (loaded once, then from the cache).

| Parameter | Type | Meaning |
|---|---|---|
| `iso3` | `string` |  |

Returns `Promise&lt;void&gt;`.

##### `MapView.say(text)`

A short message at the card's foot (a drill's regions loaded, a country without a regions file).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

##### `MapView.back()`

Back to the world.

Returns `Promise&lt;void&gt;`.

##### `MapView.activate(code)`

Opens a place one level down: a continent its sub-regions, a sub-region its countries, a country its first-level regions.

| Parameter | Type | Meaning |
|---|---|---|
| `code` | `string` | the place's code |

Returns `?Promise&lt;void&gt;`.

##### `MapView.draw()`

Draws the level: the map, the legend, the ranking or the table, the breadcrumb and the status line.

Returns `void`.

##### `MapView.pick(code, o)`

Selects a place: its figure in the side column or card, its rows to a linked grid.

| Parameter | Type | Meaning |
|---|---|---|
| `code` | `string` |  |
| `[o]` | `{explain: boolean}` |  |

Returns `void`.

##### `MapView.setMode(mode)`

Switches the mode: ranking  or table .

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('ranking'\|'table')` |  |

Returns `void`.

##### `MapView.table()`

The table of places (the CSV export).

Returns `{columns: Object[], rows: Array&lt;Array&lt;*&gt;&gt;}`.

##### `MapView.svgOption()`

What the SVG export changes: the hatching (a canvas pattern) drawn as the plain no-data colour.

Returns `Object`.

### drishti_chart-studio.js

#### class `Studio`

The studio mode's frame around a Chart: the kind rail, the table under the chart, the spec and its options.

##### `new Studio(chart)`

| Parameter | Type | Meaning |
|---|---|---|
| `chart` | `Object` | the Chart (its card goes in the middle) |

##### `Studio.update(built)`

Draws the rail, the options and the spec for what the chart shows now.

| Parameter | Type | Meaning |
|---|---|---|
| `built` | `Object` | the kind's answer (its table goes under the chart) |

Returns `void`.

##### `Studio.destroy()`

Leaves the studio (the chart goes back to a card).

Returns `void`.

### drishti_chart-table.js

#### `TABLE_CHART_KINDS`

The kinds a table is offered as.

#### `TABLE_CHART_SERIES`

The most series drawn by default.

#### `tableChartData(table)`

A table's fields and rows as values: each column's type from its cells, numbers read from their text.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `{columns: string[], rows: Array&lt;Array&lt;*&gt;&gt;}` | the headings and each row's cells (text as shown, or numbers) |

Returns `{fields: Array&lt;{name: string, type: ('number'\|'date'\|'text')}&gt;, rows: Object[]}`.

#### `tableChartSpec(table, choice)`

The chart spec of a table and the reader's choice: what goes across (x), the series, the kind. Left out: the smart default.

| Parameter | Type | Meaning |
|---|---|---|
| `table` | `{columns: string[], rows: Array&lt;Array&lt;*&gt;&gt;, title: string}` |  |
| `[choice]` | `{kind: string, x: string, series: string[]}` |  |

Returns `{spec: Object, fields: Object[], choice: {kind: string, x: string, series: string[]}}`.

#### class `TableChart`

A table opened as a chart: the dialog, its settings and drishti-chart's card. new TableChart(root, table, options).open().

##### `new TableChart(root, table, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `(Element\|ShadowRoot)` | where the dialog goes (the view's root, so its sheets style it) |
| `table` | `{columns: string[], rows: Array&lt;Array&lt;*&gt;&gt;, title: string}` |  |
| `[o]` | `{opener: HTMLElement, chart: Object, choice: Object, onClose: function(): void}` | opener: gets the focus back; chart: the chart's own options (ChartOptions); choice: the kind, x and series to start with |

##### `TableChart.open()`

Shows the dialog with the chart drawn.

Returns `Promise&lt;TableChart&gt;`: once the chart is drawn.

##### `TableChart.choose(choice)`

Draws another choice (kind, x, series).

| Parameter | Type | Meaning |
|---|---|---|
| `choice` | `{kind: string, x: string, series: string[]}` |  |

Returns `Promise&lt;void&gt;`.

##### `TableChart.shut()`

Closes the dialog (the focus goes back to the opener).

Returns `void`.

#### `openTableChart(root, table, o)`

Opens a table as a chart in a dialog inside root.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `(Element\|ShadowRoot)` |  |
| `table` | `{columns: string[], rows: Array&lt;Array&lt;*&gt;&gt;, title: string}` |  |
| `[o]` | `Object` | TableChart's options |

Returns `TableChart`.

```js
openTableChart(view.shadowRoot, { title: 'Flows', columns: ['Date', 'Amount'], rows: [['2026-01-02', '1.5m']] }, { opener: btn })
```

### drishti_chart-view.js

#### `CHART_EVENTS`

Every event a chart emits (on chart.events and as DOM events drishti:&lt;kebab-name&gt; on its element).

#### `CHART_MODES`

The modes of a chart: card (the default) and studio .

#### class `Chart`

A chart: the spec drawn in its card (or studio), with its tools, Explain, selection, export and live data.

##### `new Chart(el, spec, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | where the chart lives |
| `spec` | `Object` | the chart's spec (drishti_chart-spec.js) |
| `[o]` | `ChartOptions` |  |

##### `Chart.setSpec(spec, o)`

Replaces the spec (the studio's kind rail does; a page may too) and draws it.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `[o]` | `{draw: boolean}` | draw default true |

Returns `Promise&lt;void&gt;`.

##### `Chart.draw()`

Draws the chart again from its rows (after a theme, density, data or selection change; live updates come here throttled).

Returns `Promise&lt;void&gt;\|void`: a promise when the kind first loads an engine of its own (trace3d: ECharts GL).

##### `Chart.setNotices(list)`

Sets the notices under the title: [{id, text, tone}] (tone ok is good). The slot is a polite live region: a notice is read once, when its id first appears or its words change, and a list set again unchanged touches nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;{id: string, text: string, tone: ?string}&gt;` |  |

Returns `void`.

##### `Chart.emit(name, detail)`

Emits an event on chart.events and as a DOM event drishti:&lt;kebab-name&gt; on the element.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of CHART_EVENTS |
| `[detail]` | `Object` |  |

Returns `void`.

##### `Chart.clearBrush()`

Clears the rectangle brush's rectangle and the selection it made.

Returns `void`.

##### `Chart.setFrame(v)`

Shows a frame: by its value (a round, a date) or, given a number that is no frame's value, by its index.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`: whether there is such a frame.

##### `Chart.frame()`

The frame shown: its value and index (null when the spec has no frames).

Returns `?{value: *, index: number, of: number}`.

##### `Chart.play()`

Plays the frames (Play's own action): false when the spec has none or the person asked for reduced motion.

Returns `boolean`.

##### `Chart.pause()`

Stops playing the frames.

Returns `void`.

##### `Chart.markContext(p)`

The context of a mark, as the Explain hook gets it.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` | the engine's event params (seriesIndex, dataIndex, data, name, value) |

Returns `Object} {kind, title, series, field, value, text, category, rows, ids`.

##### `Chart.setSelection(ids, o)`

Selects rows by id: their marks are outlined; tells the linked grid (unless silent).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |
| `[o]` | `{silent: boolean}` | silent: a selection that came from the link (not sent back) |

Returns `void`.

##### `Chart.selection()`

The ids selected.

Returns `string[]`.

##### `Chart.explain(ctx)`

Explains a mark through the hook, in the side sheet (the grid's drawing of an ExplainResult).

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | a mark's context (markContext) |

Returns `Promise&lt;*&gt;`.

##### `Chart.toggleTable(open)`

Shows or hides the data table (the accessible alternative) in place of the drawing.

| Parameter | Type | Meaning |
|---|---|---|
| `[open]` | `boolean` | default: the other state |

Returns `void`.

##### `Chart.toggleSeries(name)`

Hides or shows a series (a legend entry).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `void`.

##### `Chart.setMode(mode)`

Switches the mode: card  or studio .

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('card'\|'studio')` |  |

Returns `void`.

##### `Chart.setMapMode(mode)`

Switches a map's mode: ranking  or table ; nothing for other kinds.

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `('ranking'\|'table')` |  |

Returns `void`.

##### `Chart.setDensity(d)`

Switches the density: comfortable, compact or terminal (the grid's three).

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `('comfortable'\|'compact'\|'terminal')` |  |

Returns `void`.

##### `Chart.destroy()`

Stops the chart: the engine, the observers, the link.

Returns `void`.

### drishti_chart-io.js

#### class `ChartIO`

A chart's export and live data; every member works on Chart's own fields.

##### `ChartIO.snapshot(what)`

The chart as a picture, not downloaded: a PNG at twice the pixels (a data URL) or an SVG drawn off screen (its text), with what a reader needs beside it (the title, the one-line summary, the data's date). Export uses it; so does Explain's snapshot attachment.

| Parameter | Type | Meaning |
|---|---|---|
| `[what='png']` | `('png'\|'svg')` |  |

Returns `{what: string, data: string, file: string, type: string, title: string, summary: string, asOf: ?string}`.

##### `ChartIO.export(what)`

Exports the chart: a PNG at twice the pixels, an SVG drawn off screen, the data as CSV, or the spec (copied, and handed back).

| Parameter | Type | Meaning |
|---|---|---|
| `what` | `('png'\|'svg'\|'csv'\|'spec')` |  |

Returns `string`: the content (a data URL for PNG).

##### `ChartIO.apply(tx)`

Applies a transaction by row id (the spec's id field): rows added, updated (merged) and removed; drawn again, throttled.

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `{add: Object[], update: Object[], remove: Array&lt;(string\|Object)&gt;}` |  |

Returns `{added: number, updated: number, removed: number}`.

##### `ChartIO.append(rows)`

Appends rows (a feed's new points), drawn again throttled; the spec's live.keep caps how many stay.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `void`.

##### `ChartIO.replace(rows)`

Replaces every row.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `void`.

##### `ChartIO.pointAt(index)`

Shows the crosshair and the tooltip at a row (a page's selected row followed by the chart); it comes back there after a resize.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` | the row's index in the chart's rows (the category's, for one series by category) |

Returns `void`.

### drishti_chart-calendar.js

#### `buildCalendar(spec, rows, env)`

Calendar: a value per date.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x (the date field), value (the measure field), scale ({type: 'diverging', mid}), title |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

### drishti_bullet.js

#### `bullet(doc, o)`

A bullet bar as SVG.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `BulletOptions` |  |

Returns `SVGElement`.

```js
bullet(document, {value: 82, limit: 100, bands: [{to: 70, tone: 'ok'}, {to: 90, tone: 'warn'}, {to: 120, tone: 'bad'}]})
```

#### `bulletScale(o)`

The scale a bullet is drawn on: its start, its end, and a function from a figure to a place 0..100 along the bar.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `BulletOptions` |  |

Returns `{min: number, max: number, at: function(number): number}`.

#### `bulletSummary(o)`

The words of a bullet for a screen reader and the title ("risk measure 99% 1d: 82 of a limit of 100, 82% used").

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `BulletOptions` |  |

Returns `string`.

### drishti_chart-kinds3.js

#### `kernelDensity(values, o)`

A Gaussian kernel density estimate of numbers on a grid of points (Silverman's rule of thumb for the bandwidth unless given).

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `number[]` |  |
| `[o]` | `{points: number, bandwidth: number, extent: number[]}` | points default 48 |

Returns `Array&lt;{x: number, d: number}&gt;`: the density at each point (d at most 1 after scaling by the peak).

#### `tenorDays(label)`

Days a tenor label stands for (ON, 1W, 3M, 10Y, a bare number of days) so a curve's points sit in order; unknown labels go last.

| Parameter | Type | Meaning |
|---|---|---|
| `label` | `string` |  |

Returns `number`.

#### `buildRadar(spec, rows, env)`

Radar: one polygon per series over the members of an axes field (the profile of a desk over risk classes).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | axes (the field naming each spoke), value, series ({by}), max |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildViolin(spec, rows, env)`

Violin: the density of a value per category, mirrored about the category's centre.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | category, value, points (default 48), order |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildRidgeline(spec, rows, env)`

Ridgeline: the densities of a value per category stacked, one row each, overlapping slightly.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | category, value, points (default 48), overlap (default 1.6 rows), order |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildCurve(spec, rows, env)`

Curve (term structure): points ordered by tenor (ON, 1W, 3M, 2Y ...), one line per curve (a date, a scenario) to compare.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x (the tenor field), y (the rate), series ({by}: curves to compare) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `buildDensity(spec, rows, env)`

Density: counts in bins as squares or hexagons on two value axes, in a sequential scale. The bins are the server's (x, y the bin centres, value the count); this draws them and never bins the points.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | x, y (bin centres), value (the count), shape ('square' or 'hex'), cell ({x, y}: the bin size, default the least step) |
| `rows` | `Object[]` |  |
| `env` | `Object` |  |

Returns `import('./drishti_chart-spec.js').BuiltChart`.

#### `registerDistributionKinds()`

Registers the kinds of this module (the library's entry calls it once).

Returns `void`.

### drishti_chart-scale.js

#### `colourScale(o)`

A colour scale: colour(v) for a figure, the domain it covers and a legend element.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `ScaleOptions` |  |

Returns `{type: string, lo: number, hi: number, mid: ?number, colour: function(number): string, legend: function(Document): SVGElement}`.

### drishti_chart-multiples.js

#### `linkCrosshair(charts, E)`

Links the crosshair (and tooltip) of charts: pointing at a place on one shows it in all.

| Parameter | Type | Meaning |
|---|---|---|
| `charts` | `Chart[]` | charts that are drawn (their engines exist) |
| `[E]` | `Object` | the engine (default: the first chart's) |

Returns `function(): void`: takes the link off.

#### `facets(host, spec, by, o)`

One chart per member of a field (small multiples): the spec's rows split by the field, each panel titled with the member, the same y scale in all (so they compare), the crosshair linked. The panels sit in a grid of columns that wraps on a phone.

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `spec` | `Object` | a spec with its rows in data.rows |
| `by` | `string` | the field to split by |
| `[o]` | `FacetOptions` |  |

Returns `{charts: Chart[], members: string[], ready: Promise&lt;void&gt;, destroy: function(): void}`.

### drishti_topics.js

#### `selectionTopic(channel)`

The topic of a linked selection channel: 'ui.selection.&lt;channel&gt;'. Its payload is {channel, ids, source}.

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |

Returns `string`.

#### `filterTopic(channel)`

The topic of a filter channel: 'ui.filter.&lt;channel&gt;' (default channel 'default'). Its payload is {source, model, quickFilter}.

| Parameter | Type | Meaning |
|---|---|---|
| `[channel]` | `string` |  |

Returns `string`.

### drishti_link.js

#### `linkGrid(grid, o)`

Links a drishti-grid (the Grid, the element's grid, or its GridModel) to a selection channel: its row selection is published, and a selection published by a chart selects the grid's rows.

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` |  |
| `o` | `{channel: string, bus: Object}` | the channel the charts share; bus default drishti-core's |

Returns `function(): void`: unlinks.

#### `publishSelection(channel, ids, o)`

Publishes a selection on a channel (a page's own control, a test).

| Parameter | Type | Meaning |
|---|---|---|
| `channel` | `string` |  |
| `ids` | `string[]` |  |
| `[o]` | `{bus: Object, source: *}` |  |

Returns `void`.

### drishti_chart-panels.js

#### `PANEL_KINDS`

The panel kinds drawn with the engine.

#### `elementTooltips(option)`

Makes every tooltip of a chart option an element built with the DOM: the engine writes a markup string with style attributes, which a strict content security policy (no 'unsafe-inline' for styles) blocks. A formatter's markup string is parsed inertly with its style attributes dropped; with no formatter, a heading and one line per series with its swatch (set through the DOM's style object).

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` | the engine's option (changed and returned) |

Returns `Object`.

#### `escapeTip(s)`

Text made safe for a tooltip (the engine writes tooltips as markup).

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `*` |  |

Returns `string`.

#### `panelCompact(v)`

An axis tick as the console's charts write it: 1.75m, 250k, −1.2bn (at most two decimals for bn, none past 100m, one for k, two below 10,000; never grouped, as the console never groups a tick; trailing zeros dropped).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |

Returns `string`.

#### `panelLineCompact(v)`

The line and area charts' own ticks (the console's view.js): fixed decimals (2.0bn, 1.5m, 250k, 12.5k), a plain minus, and at most two decimals below 10,000.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `number` |  |

Returns `string`.

#### `panelTokens(el)`

The theme's colours as the console names them (--d-ink, --d-link, ...) and its mono font, read from an element of the view.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `Element` |  |

Returns `Object&lt;string, string&gt;`: ink, muted, faint, border, link, accent, neg, pos, ok, warn, bad, surface, bg-2, mono.

#### `labelFit(steps, size)`

Where a waterfall's step labels go: flat above the bars, turned up, or none, from the step count and the chart's size.

| Parameter | Type | Meaning |
|---|---|---|
| `steps` | `Array&lt;{text: string}&gt;` |  |
| `[size]` | `{width: number, height: number}` |  |

Returns `{mode: ('flat'\|'up'\|'none'), top: number}`.

#### `panelOption(kind, data, tokens, size, view)`

A panel's chart option: the console's, from the panel's data and the theme's tokens (panelTokens).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` | one of PANEL_KINDS but map and graph (line, area, waterfall, histogram, scatter, candlestick, donut, surface; a graph panel is drishti-graph's: PanelCharts hands it over) |
| `data` | `Object` | the panel's data |
| `tokens` | `Object&lt;string, string&gt;` | panelTokens of the view |
| `[size]` | `{width: number, height: number}` | the drawing's size (the waterfall's labels use it) |
| `[view]` | `('heatmap'\|'3d')` | the surface's view (default heatmap) |

Returns `Object`: the engine's option.

### drishti_chart-panel-draw.js

#### `drawMap(E, G, el, d, t, onLink, chartsOut)`

Draws a map panel with a map helper; resolves with its clickable places and its note.

| Parameter | Type | Meaning |
|---|---|---|
| `E` | `Object` | the engine (echarts) |
| `G` | `Object` | the map helper (world, region, find, option, codeOf): drishti-chart's geo part (createGeoHelper) or a host's own |
| `el` | `HTMLElement` | the chart's container |
| `d` | `Object` | the map panel's data (mode, region, highlight, shade, link, unit; contract 1.1: points, drawn as the helper's bubbles) |
| `t` | `Object&lt;string, string&gt;` | panelTokens of the view |
| `onLink` | `function(Object): void` | a clicked place that names an entity ({kind, id}) |
| `chartsOut` | `Object[]` | the engine instances drawn (the map's is added) |

Returns `Promise&lt;?{places: Array&lt;{name: string, link: Object, text: string}&gt;, note: string}&gt;`: null when a later draw replaced this one.

#### class `PanelCharts`

The panel charts of one rendered view (a shadow root or an element): draw, redraw after a theme change, dispose.

##### `static PanelCharts.state(el)`

Whether a chart container is drawn, still animating, or not drawn yet (a page's settled signal asks; the engine is the page's).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |

Returns `('drawn'\|'animating'\|'none')`.

##### `new PanelCharts(root, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `(ShadowRoot\|Element)` | where the view is drawn |
| `o` | `PanelChartsOptions` |  |

##### `PanelCharts.draw(scope)`

Draws every chart container in a scope (the whole view by default, or one panel a live frame replaced).

| Parameter | Type | Meaning |
|---|---|---|
| `[scope]` | `(ShadowRoot\|Element)` |  |

Returns `Promise&lt;void&gt;`.

##### `PanelCharts.redraw()`

Draws every chart again (a theme change: the colours are read anew).

Returns `Promise&lt;void&gt;`.

##### `PanelCharts.update(el)`

Moves a drawn chart to its container's new data without drawing it anew (a live panel's next point): the option is merged.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | a chart container of this view |

Returns `Promise&lt;void&gt;`.

##### `PanelCharts.instances()`

The engine instances drawn now (tests read their options).

Returns `Object[]`.

##### `PanelCharts.dispose()`

Stops listening and disposes of every chart.

Returns `void`.

#### `pointOf(kind, d, p)`

The mark a click on a panel chart chose, when it carries its row (contract 1.2 ev): a line's or an area's point (the series' ev beside x, else the chart's), a surface's cell (its ev), else the record the option item holds (a point, a step, a candle, an event).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `d` | `Object` | the panel's data |
| `p` | `Object` | the engine's click (seriesIndex, dataIndex, data) |

Returns `?{ev: string, series: (string\|undefined), set: (Object\|undefined)}`.

### drishti_chart-element.js

#### `CHART_ELEMENT`

The element's tag name.

#### `defineChartElement(registry, win)`

Defines &lt;drishti-chart&gt; in a registry (once; the bundle does it when it loads in a page).

| Parameter | Type | Meaning |
|---|---|---|
| `[registry]` | `CustomElementRegistry` | default: the window's |
| `[win]` | `Window` | the window whose HTMLElement the element extends |

Returns `boolean`: whether it was defined now.

#### `chartIn(host, spec, o)`

A chart in a host element: a &lt;drishti-chart&gt; made there once (the host's content replaced), its spec set, and set again on the next call. What a page that draws a spec it was given (a report visual, a Python answer) calls instead of building a chart itself.

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `spec` | `Object` | a drishti-chart spec |
| `[o]` | `Object` | density (default compact), height (px; default: the host's height less the card's chrome, at least 140), and any Chart option |

Returns `Object`: the Chart (el.chart), its ready promise as chart.ready.

### drishti_index.js

#### `install(root)`

Starts drishti-chart in a page (the bundle calls it when it loads; nothing happens without a document): defines &lt;drishti-chart&gt;.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

### drishti_geohelper.js

#### `geoHelper(o)`

The map helper of a maps folder: one per folder in a page (every map of the page shares its files and cache), unless fetchJson is given (a test's reader: a helper of its own).

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `GeoHelperOptions` |  |

Returns `GeoHelper`.

#### `createGeoHelper(o)`

A map helper of its own (geoHelper shares one per folder).

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `GeoHelperOptions` |  |

Returns `GeoHelper`.

#### `buildGeoOption(cfg, register)`

The ECharts option of a world or region map over the projected shapes (an identity projection: the helper projected them).

| Parameter | Type | Meaning |
|---|---|---|
| `cfg` | `GeoMapConfig` |  |
| `register` | `function(Object): void` | registers the level's shapes with the engine |

Returns `Object`.

### drishti_chart-report-kinds.js

#### `REPORT_CHART_KINDS`

The report visuals drawn as charts by reportOption (the map is reportMap's).

#### `REPORT_NO_DATA`

The note of a visual with no rows.

#### `reportTable(res)`

An answer read into helpers: the index of a column by name, the rows, whether a column is masked.

| Parameter | Type | Meaning |
|---|---|---|
| `res` | `{columns: Array&lt;{name: string}&gt;, rows: Array&lt;Array&lt;*&gt;&gt;, meta: Object}` |  |

Returns `{names: string[], rows: Array&lt;Array&lt;*&gt;&gt;, masked: Set&lt;string&gt;, at: function(string): number, isMasked: function(string): boolean, restricted: function(string): string}`.

#### `reportSeries(spec, res, other)`

The categories, series and values of a category chart: one series per measure, or one per value of the legend field (the first measure).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `res` | `Object` |  |
| `[other]` | `string[]` | more measures (a combo's second axis) |

Returns `{tb: Object, axis: string, cats: Array, labels: string[], series: Array&lt;{name: string, measure: string, values: Array}&gt;, seen: Map&lt;string, number&gt;}`.

#### `reportMarks(field, s, env)`

The marks of a chart in the order of its first axis (a click, a hover and the keyboard reach them): {value, label, text}.

| Parameter | Type | Meaning |
|---|---|---|
| `field` | `string` |  |
| `s` | `Object` | reportSeries' answer |
| `env` | `ReportEnv` |  |

Returns `{field: string, items: Array&lt;{value: *, label: string, text: string}&gt;, byName: function(string): Object}`.

#### `reportOption(spec, res, env)`

What a report visual draws from its answer: the option, its marks (and words for the chart, a multiples summary), or the note of a visual with nothing to draw.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | the visual: {id, type, title, alt, wells, format} |
| `res` | `Object` | the server's answer |
| `env` | `ReportEnv` |  |

Returns `{option: Object, marks: Object, alt: string, multiples: Object}\|{empty: string}\|null`: null for a type that is not a chart.

#### `reportBase(spec, env, o)`

The option every report chart starts from: palette, text, tooltip, legend and grid in the theme's tokens.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` | the visual |
| `env` | `ReportEnv` |  |
| `o` | `{legend: boolean, horizontal: boolean, extra: Object}` |  |

Returns `Object`.

#### `reportAxis(t)`

An axis in the theme's tokens.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `Object&lt;string, string&gt;` |  |

Returns `Object`.

#### `reportBrush(spec, option, marks, env)`

What a drag selects on a chart that can be brushed (line, area, histogram, scatter, bubble): a function of the axis values at the band's ends to the selection, or null when the chart cannot be brushed.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |
| `option` | `Object` | the drawn option |
| `marks` | `Object` |  |
| `env` | `ReportEnv` |  |

Returns `(function(*, *): (Object\|null))\|null`.

#### `sparklineOption(categories, values, colour)`

The line under a card's figure: the measure over the axis, no axes, an area under it.

| Parameter | Type | Meaning |
|---|---|---|
| `categories` | `Array` |  |
| `values` | `Array&lt;number&gt;` |  |
| `colour` | `string` |  |

Returns `Object`.

#### `valueAxisFormat(axis, f)`

The value axis as a format says: minimum, maximum, logarithmic, gridlines, shown or not.

| Parameter | Type | Meaning |
|---|---|---|
| `axis` | `Object` |  |
| `f` | `Object` | the visual's format |

Returns `Object`.

#### `categoryAxisFormat(axis, f)`

The category axis as a format says: label rotation, shown or not.

| Parameter | Type | Meaning |
|---|---|---|
| `axis` | `Object` |  |
| `f` | `Object` |  |

Returns `Object`.

#### `labelEvery(f, count)`

How many points a label goes on: every point at 100%, else every n-th so that the share labelled is about the density.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Object` |  |
| `count` | `number` |  |

Returns `number`.

#### `labelPosition(f, horizontal)`

Where a point's label goes.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Object` |  |
| `horizontal` | `boolean` |  |

Returns `string`.

#### `percentOf(series, count)`

100% stacking: each category's series as shares of the category's total.

| Parameter | Type | Meaning |
|---|---|---|
| `series` | `Array&lt;{values: Array&lt;number&gt;}&gt;` |  |
| `count` | `number` |  |

Returns `Array&lt;Object&gt;`.

#### `seriesColour(f, name, measure)`

A series' colour from the format (seriesColours by series name or measure), else null.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Object` |  |
| `name` | `string` |  |
| `measure` | `string` |  |

Returns `string\|null`.

### drishti_chart-report.js

#### `reportNote(host, text, env)`

A visual's note in its body (nothing to draw, a mask, the engine missing).

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `text` | `string` |  |
| `[env]` | `Object` |  |

Returns `{dispose: function(): void, resize: function(): void}`.

#### class `OptionChart`

One engine instance on an element (the engine is the vendored ECharts): what a host that draws its own options keeps.

##### `new OptionChart(el, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `[o]` | `{renderer: ('canvas'\|'svg'), width: number, height: number, echarts: Object}` |  |

##### `OptionChart.draw(option, merge)`

Draws an option (replacing what was drawn unless merge is said).

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` |  |
| `[merge]` | `boolean` |  |

Returns `OptionChart`.

##### `OptionChart.resize()`

Fits the drawing to its element again.

Returns `void`.

##### `OptionChart.dispose()`

Ends the instance.

Returns `void`.

##### `OptionChart.on(name, fn)`

Listens to the engine's events (click, mouseover, mouseout, globalout).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `void`.

##### `OptionChart.tip(seriesIndex, dataIndex)`

Shows the tip of a mark (the keyboard's cursor).

| Parameter | Type | Meaning |
|---|---|---|
| `seriesIndex` | `number` |  |
| `dataIndex` | `number` |  |

Returns `void`.

##### `OptionChart.highlight(dataIndex, on)`

Highlights a mark, or takes the highlight off.

| Parameter | Type | Meaning |
|---|---|---|
| `dataIndex` | `number` |  |
| `on` | `boolean` |  |

Returns `void`.

##### `OptionChart.svg(background)`

The drawing as SVG text on a background (an SVG renderer's instance).

| Parameter | Type | Meaning |
|---|---|---|
| `background` | `string` |  |

Returns `string`.

##### `static OptionChart.png(doc, option, o)`

An option drawn off screen as a PNG data URL (twice the pixels).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `option` | `Object` |  |
| `o` | `{width: number, height: number, background: string, echarts: Object}` |  |

Returns `string`.

#### `drawOption(host, option, o)`

Draws an option in a new box in the host: the box's class, words and attributes; data-ready once drawn.

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `option` | `Object` |  |
| `[o]` | `{cls: string, label: string, attrs: Object&lt;string, string&gt;, echarts: Object}` |  |

Returns `{dispose: function(): void, resize: function(): void}`.

#### `mountReport(host, built, spec, env)`

Mounts a built report chart in the host and wires click, hover, the keyboard and the brush. A live redraw (env.update) of the same visual replaces the option in place.

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `built` | `{option: Object, marks: Object, alt: string}` |  |
| `spec` | `Object` | the visual |
| `env` | `Object` | the host's adapter (ReportEnv, with interactive, onMark, onHover, onHoverEnd, onBrush, classes) |

Returns `{dispose: function(): void, resize: function(): void}`.

#### `drawReport(host, spec, res, env)`

Draws a report visual's chart (any of REPORT_CHART_KINDS but the map), or its note; null when the type is not a chart.

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `spec` | `Object` |  |
| `res` | `Object` |  |
| `env` | `Object` |  |

Returns `{dispose: function(): void, resize: function(): void}\|null`.

#### `sparkline(el, categories, values, colour, o)`

The line under a card's figure.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `categories` | `Array` |  |
| `values` | `Array&lt;number&gt;` |  |
| `colour` | `string` |  |
| `[o]` | `Object` | {echarts} |

Returns `{dispose: function(): void, resize: function(): void}`.

#### `reportMap(host, spec, res, env)`

The map visual: a measure by location (countries, or ISO 3166-2 regions; a click on a country opens its regions) or by latitude and longitude (bubbles). env.geo is the map helper of the geo part (geoHelper()).

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `spec` | `Object` |  |
| `res` | `Object` |  |
| `env` | `Object` |  |

Returns `{dispose: function(): void, resize: function(): void}`.

#### `pythonOption(option, t)`

An option a program gave (a Python visual's), made safe and readable: the keys that could carry markup or code dropped (formatter, extraCssText, appendToBody, valueFormatter), what it left unsaid given the theme's colours (text, axes, grid lines), no animation.

| Parameter | Type | Meaning |
|---|---|---|
| `option` | `Object` |  |
| `t` | `Object&lt;string, string&gt;` | the theme tokens |

Returns `Object`.

#### `measureBarsOption(res, title, t, colour)`

A measure's rows as bars: one bar per group (the groups joined by " / "), in the palette's first colour.

| Parameter | Type | Meaning |
|---|---|---|
| `res` | `{by: string[], rows: Array&lt;Array&lt;*&gt;&gt;, measure: string}` |  |
| `title` | `string` |  |
| `t` | `Object&lt;string, string&gt;` |  |
| `colour` | `string` |  |

Returns `Object`.

#### `tableChartPalette(t)`

The colours of a table chart: the tokens' palette, else the tones.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `Object&lt;string, *&gt;` |  |

Returns `string[]`.

#### `tableChartOption(model, settings, t, o)`

The option of a drawn table-chart model (the host's engine aggregates; this draws): every colour from the theme tokens t (never a literal), no animation; colour is never the only difference past the palette's length (dashes on lines, decals on bars).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `Object` | {x, xLabel, xField, axis ('category'\|'time'\|'value'), horizontal, series: [{name, label, data, type, axis, fmt, others, sized}], others} |
| `settings` | `Object` | {type, bars, percent, donut, labels, split, x: {gaps}} |
| `t` | `Object&lt;string, *&gt;` | the tokens (link, accent, ok, neg, warn, bad, muted, ink, faint, border, surface, mono; palette) |
| `o` | `{fmt: function(number, string): string, description: string}` | the value's words by its format, the chart's summary |

Returns `Object`.

### Types of drishti-chart

#### `BulletOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `value` | `number` | the figure |
| `[limit]` | `number` | the limit, drawn as a marker; a figure above it is drawn over-limit |
| `[min=0]` | `number` | the scale's start |
| `[max]` | `number` | the scale's end (default: the largest of the figure, the limit and the last band, with room) |
| `[bands]` | `Array&lt;{to: number, tone: string}&gt;` | ranges behind the bar, by their upper end, in order (tone: ok, warn, bad, or none) |
| `[orientation='horizontal']` | `('horizontal'\|'vertical')` |  |
| `[label]` | `string` | what it measures ("risk measure 99% 1d"), for the reader |
| `[format]` | `function(number): string` | how a figure is written in the label (default: String) |
| `[prefix='dc-bullet']` | `string` | the class prefix, to give a host its own look |

#### `ChartFrames` : `Object`

A chart's frames.

| Name | Type | Meaning |
|---|---|---|
| `field` | `string` | the field each row's frame is read from |
| `[values]` | `Array&lt;*&gt;` | the frames in order (default: the field's values, numbers ascending, else text order) |
| `[at]` | `*` | the frame shown first (default: the first) |
| `[play=true]` | `boolean` | offer Play |
| `[interval=900]` | `number` | milliseconds between frames while playing |
| `[mode='only']` | `('only'\|'upto')` | only: the rows of the frame; upto: the rows of every frame up to it |
| `[label]` | `string` | the word before the frame's value ("Round") |
| `[playText='Play']` | `string` | the Play button's words ("Play the rounds") |

#### `RegionGeo` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `level` | `string` | 'world' or the country's ISO alpha-3 |
| `projection` | `string` | equal-earth, albers-usa, albers-canada, albers-fitted or plate-carree |
| `project` | `function(number, number): number[]` | (lon, lat) to the map's projected [x, y] |
| `shapes` | `Object[]` | projected GeoJSON features named by place code |
| `points` | `Array&lt;{code: string, name: string, xy: number[]}&gt;` | the places drawn as points |
| `by` | `{code: Object, name: Object, short: Object}` | lookups (a country's iso3 and iso2 for the world) |
| `list` | `Array&lt;{code: string, name: string, point: boolean}&gt;` | every place |
| `fit` | `number[]` | [minX, minY, maxX, maxY] the view fits |
| `all` | `number[]` | [minX, minY, maxX, maxY] of everything drawn |
| `frames` | `Array&lt;{code: string, box: number[], k: number, dx: number, dy: number}&gt;` | inset frames (Alaska, Hawaii): the box drawn and the scale and offset that place the inset's own projection in it |

#### `ChartInterval` : `Object`

A series' interval: the fields holding its bounds.

| Name | Type | Meaning |
|---|---|---|
| `[low]` | `string` | the field of the lower bound |
| `[high]` | `string` | the field of the upper bound |
| `[label]` | `string` | words for the bounds in the tooltip ("95%"): shown inside the brackets before the bound |

#### `FacetOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[columns]` | `number` | panels per row (default: as many as fit 240 px, at most 4) |
| `[shareY=true]` | `boolean` | one y scale for every panel |
| `[linkCrosshair=true]` | `boolean` | a crosshair followed across the panels |
| `[height=160]` | `number` | each panel's drawing height |
| `[chart]` | `ChartOptionsLike` | options for each Chart (explain, link, echarts ...) |

#### `ChartOptionsLike` : `Object&lt;string, *&gt;`

#### `PanelChartsOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `engine` | `function(): Promise&lt;Object&gt;` | loads the engine (ECharts) and resolves with it (the host's loader: its own policy for scripts) |
| `[gl]` | `function(): Promise&lt;void&gt;` | loads ECharts GL (the surface in 3D); without it a 3D surface is drawn as its heatmap |
| `[geo]` | `function(): Promise&lt;Object&gt;` | resolves with the map helper (loadPart('drishti-chart', 'geo').then((P) =&gt; P.geoHelper()), or a host's own of the same shape); without it a map says it did not load |
| `[graph]` | `function(): Promise&lt;Object&gt;` | loads drishti-graph and resolves with its API (drawGraphPanel draws a graph panel); without it a graph panel says it did not load |
| `[onLink]` | `function(Object, HTMLElement): void` | a point, a node or a place that names an entity was clicked ({kind, id}, the container) |
| `[onPoint]` | `function(Object, HTMLElement): void` | a mark that carries its row was clicked ({ev, series?, set?}, the container; contract 1.2) |
| `[onPlaces]` | `function(HTMLElement, Array&lt;{name: string, link: Object, text: string}&gt;, string): void` | a map's clickable places and its note, for the host to list |
| `[selector='[data-r-chart]` | `string` | '] the chart containers |
| `[specOf]` | `function(HTMLElement): ?{kind: string, data: Object}` | a container's kind and data (default el.__drishti) |
| `[tokensFrom]` | `function(): Element` | the element the colour tokens are read from (default the root's .view, its host, or the page) |
| `[attr='data-r-chart']` | `string` | the attribute that marks a container still to draw (taken off one that cannot be drawn) |
| `[relayout=false]` | `boolean` | a change of size draws again (the waterfall's labels are fitted to the width), not only resizes |

#### `ReportEnv` : `Object`

The host's adapter: how the report's page reads, formats and colours what a chart draws.

| Name | Type | Meaning |
|---|---|---|
| `t` | `Object&lt;string, string&gt;` | the theme tokens (ink, muted, border, surface, surface-2, link, pos, neg, mono, accent-soft) |
| `palette` | `string[]` | the series colours |
| `fmt` | `function(*, string, boolean): string` | a value in a named format (null: the mask when masked, else a dash) |
| `compact` | `function(number): string` | a value for an axis or a tight place |
| `numFmt` | `function(string): string` | the format name of a measure in this visual |
| `[styler]` | `function(Object): ({point: function(string, *, Array): (string\|null)}\|null)` | the conditional colours over a table (reportTable) |
| `[label]` | `function(string): string` | a field's words |
| `[selected]` | `{visual: string, values: Array}` | the report's selection |
| `[interactive]` | `boolean` |  |
| `[update]` | `boolean` | a live redraw (the chart is replaced in place) |
| `[rolling]` | `Object&lt;string, Object&gt;` | where a live visual keeps its points |
| `[rollingKey]` | `string` |  |

#### `ScaleOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[type='sequential']` | `('sequential'\|'diverging')` |  |
| `domain` | `number[]` | the lowest and the highest figure |
| `[midpoint=0]` | `number` | diverging: the figure drawn in the middle colour; the scale is symmetric about it |
| `ramp` | `string[]` | the colours, low to high (diverging: negative, middle, positive); the theme's ramp (ChartTheme.sequential, .diverging) |
| `[format]` | `function(number): string` | how a figure is written in the legend |

#### `KindDef` : `Object`

A kind: how a spec of that kind is drawn.

| Name | Type | Meaning |
|---|---|---|
| `build` | `function(Object, Object[], Object): BuiltChart` | the spec (normalised), its rows and the environment ({theme, fmt}) to what the engine draws |
| `[label]` | `string` | the kind's name in the studio's rail |
| `[family='general']` | `('general'\|'risk'\|'map'\|string)` | the rail's group (a domain library's name for its kinds) |
| `[cartesian]` | `boolean` | x and y axes (zoom and the crosshair apply) |
| `[sample]` | `function(): Object` | a small spec with data, for the studio and the gallery |
| `[studio]` | `string[]` | the studio's own options the kind offers beyond the general ones: 'log' (a log x axis), 'zoom' |

#### `BuiltChart` : `Object`

What a kind builds.

| Name | Type | Meaning |
|---|---|---|
| `option` | `Object` | the drawing engine's option (ECharts) |
| `table` | `{columns: Array&lt;{header: string, format: *}&gt;, rows: Array&lt;Array&lt;*&gt;&gt;}` | the data table and the CSV |
| `legend` | `Array&lt;{name: string, colour: string, style: string}&gt;` | the entries (style: line, dash, box, dot) |
| `summary` | `string` | one line a screen reader reads ("Line chart, 3 series, 250 points, from 2025-11-11 to 2026-11-06") |
| `[badge]` | `Object` | a status the card shows beside its title ({tone, text}: the backtest's zone) |
| `[notes]` | `string[]` | words about what the kind did not draw, and why (a bound on a stacked series) |

#### `ChartTheme` : `Object`

The chart's theme: a VisualTheme (drishti-core) with the chart's sizes.

| Name | Type | Meaning |
|---|---|---|
| `dark` | `boolean` |  |
| `tokens` | `Object&lt;string, string&gt;` | the token values by name without --d- (ink, muted, link ...) |
| `palette` | `string[]` | the categorical colours, in order |
| `density` | `string` |  |
| `size` | `{font: number, pad: number, symbol: number, line: number, title: number}` |  |
| `tones` | `Object&lt;string, string&gt;` | good, bad, warn, accent, link, pos, neg, muted, faint, ink |
| `sequential` | `string[]` | five colours from faint to strong |
| `diverging` | `string[]` | five colours, negative to positive through the ground |
| `nodata` | `string` |  |

#### `HeatTrack` : `Object`

A track of a heatmap: a strip of cells on one axis's members.

| Name | Type | Meaning |
|---|---|---|
| `[axis='x']` | `('x'\|'y')` | x: a strip above the heatmap per column; y: a strip at its right per row |
| `title` | `string` | the track's name (its label and its column in the data table) |
| `[values]` | `Object&lt;string, *&gt;` | the value of each member (the member as text) |
| `[field]` | `string` | else the value of a member is this field of the first row of that member |
| `[type]` | `('category'\|'value')` | default: value when every value is a number |
| `[tones]` | `Object&lt;string, string&gt;` | a category's tone (good, bad, warn, accent, link, muted ...) or colour |
| `[scale='sequential']` | `('sequential'\|'diverging')` | a number's ramp |
| `[mid=0]` | `number` | the middle of a diverging ramp |
| `[min]` | `number` | the ramp's low end (default: the smallest value) |
| `[max]` | `number` | the ramp's high end (default: the largest value) |

#### `ChartOptions` : `Object`

The options of a chart (the spec says what to draw; these say how it lives in its page).

| Name | Type | Meaning |
|---|---|---|
| `[mode='card']` | `('card'\|'studio')` |  |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` |  |
| `[explain]` | `function(Object): Promise&lt;*&gt;` | the Explain hook (the grid's): a mark's context ({kind, title, series, field, value, category, rows, ids}) to an ExplainResult, words or an element |
| `[link]` | `{channel: string, bus: Object}` | linked selection: the bus (default drishti-core's) and the channel a grid shares |
| `[fetch]` | `function(string): Promise&lt;Object&gt;` | reads a spec's data.source (default: fetch, same origin, JSON) |
| `[echarts]` | `Object` | the engine (default window.echarts) |
| `[mapsBase]` | `string` | the folder of the map shapes (default: vendor/echarts/maps/ beside the elements folder the core bundle was loaded from; else required) |
| `[placeData]` | `function(string): Promise&lt;Object[]&gt;` | a map's rows of a level (a country's ISO alpha-3) when it is drilled |
| `[samples]` | `Object&lt;string, Object&gt;` | the studio's spec of each kind |
| `[mapMode='ranking']` | `('ranking'\|'table')` | a map's mode (A or B) |
| `[download]` | `function(string, (string\|Blob), string): void` | where exports go (default: a download) |
| `[height]` | `number` | the drawing's height in pixels (default 300; a map 440) |
| `[asOf]` | `string` | the data's date, for the status line |
| `[notices]` | `Array&lt;{id: string, text: string, tone: ?string}&gt;` | facts about the whole chart ("partial data"), one status line under the title; each is announced once (tone ok is good); setNotices changes them |

#### `GeoHelperOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[base]` | `string` | the maps folder (default: drishti-core's static root + "vendor/echarts/maps/") |
| `[fetchJson]` | `function(string): Promise&lt;Object&gt;` | how to read a file (default: fetch, same origin) |
| `[engine]` | `(Object\|function(): Object)` | ECharts, or a function that gives it (default: the page's window.echarts when a map is drawn); the shapes are registered with it under drishti-geo-world and drishti-geo-&lt;ISO3&gt; |

#### `GeoHelper` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `world` | `function(): Promise&lt;Object&gt;` | the world (a RegionGeo with by.iso3 and by.iso2 too) |
| `region` | `function(string): Promise&lt;Object&gt;` | one country's regions by ISO alpha-3 (a RegionGeo) |
| `find` | `function(Object, *): ?{iso3: string, iso2: ?string, name: string}` | a country of the world by code or name |
| `place` | `function(Object, *): ?{code: string, name: string}` | a place of a level by code, short code or name |
| `project` | `function(Object, number, number): number[]` | a longitude and latitude on the level's map |
| `bounds` | `function(Object): {fit: number[], all: number[]}` | the box the map fits and the box of everything drawn |
| `option` | `function(Object): Object` | the ECharts option of a map (see GeoMapConfig) |
| `codeOf` | `function(Object): ?string` | the place code of an ECharts click or hover on a map built by option() |
| `loads` | `string[]` | the files read so far (for a test) |
| `base` | `string` | the maps folder |

#### `GeoMapConfig` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `level` | `('world'\|'region')` | the world's countries, or one country's regions |
| `geo` | `Object` | world() or region(iso3) |
| `[t]` | `Object&lt;string, string&gt;` | the theme's colours (panelTokens: ink, muted, border, surface, link, accent, pos, mono) |
| `[items]` | `Array&lt;{code: string, value: ?number, text: ?string}&gt;` | the figures that shade the places (a code, short code or name) |
| `[highlight]` | `string[]` | places drawn in the accent colour, with their names |
| `[clickable]` | `?string[]` | null: every place; else the places a click opens (the others say so on hover) |
| `[linked]` | `boolean` | whether clicking opens anything at all |
| `[selected]` | `string[]` | the places a cross-filter keeps (the others dimmed) |
| `[bubbles]` | `Array&lt;{code: string, lon: number, lat: number, value: number, name: string, text: string}&gt;` | a layer of circles sized by value, each at a place (code) or a longitude and latitude |
| `[legend]` | `string` | the title of the colour scale; unit: appended to a figure |
| `[unit]` | `string` |  |
| `[numText]` | `function(number): string` | a figure as text (default panelCompact) |
| `[openText]` | `string` | the hover text of a place a click opens; closedText: of one it does not |
| `[closedText]` | `string` |  |
| `[width]` | `number` | the drawing's width and height in pixels (fit the map to it; default 800 by 400) |
| `[height]` | `number` |  |

## drishti-graph

Bundle `elements/drishti-graph/drishti_graph.js`, global `Drishti.elements.graph`; requires drishti-core, drishti-inputs, drishti-grid.

### drishti_graph-model.js

#### class `GraphModel`

The graph's nodes and edges with their adjacency.

##### `new GraphModel(data, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[data]` | `GraphData` |  |
| `[o]` | `{bus: EventBus}` | the bus its events go on (default its own) |

##### `GraphModel.setData(data)`

Replaces every node and edge.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `GraphData` |  |

Returns `void`.

##### `GraphModel.applyTransaction(tx)`

Applies a change by id: nodes added, updated (merged) and removed with their edges; edges added, updated and removed.

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `GraphTransaction` |  |

Returns `{addedNodes: string[], removedNodes: string[], addedEdges: string[], removedEdges: string[], updated: number}`.

##### `GraphModel.node(id)`

A node by id.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`.

##### `GraphModel.nodeList()`

Every node, in the order given.

Returns `Object[]`.

##### `GraphModel.edgeList()`

Every edge, in the order given.

Returns `Object[]`.

##### `GraphModel.edgesOf(id, dir)`

The edges at a node: out, in or both.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[dir='both']` | `('out'\|'in'\|'both')` |  |

Returns `Object[]`.

##### `GraphModel.neighbours(id, dir)`

A node's neighbours (each once), by direction.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[dir='both']` | `('out'\|'in'\|'both')` |  |

Returns `string[]`.

##### `GraphModel.degree(id)`

How many edges meet a node.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `number`.

##### `GraphModel.types()`

The node types with their counts, in the order first met.

Returns `Array&lt;{type: string, count: number}&gt;`.

##### `GraphModel.fields()`

The attributes (text fields) and measures (number fields) the nodes carry, for the group, size and colour pickers.

Returns `{attributes: string[], measures: string[]}`.

##### `GraphModel.find(words, limit)`

Finds nodes by words in their id or label (case ignored), best first: an exact id, a label that starts with them, then any.

| Parameter | Type | Meaning |
|---|---|---|
| `words` | `string` |  |
| `[limit=20]` | `number` |  |

Returns `Object[]`.

##### `GraphModel.toData()`

The data as given back (for export and a host's save): nodes and edges as plain objects.

Returns `GraphData`.

### drishti_graph-algo.js

#### `adjacency(g)`

The adjacency of a node list: for each id its edges out and in.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |

Returns `Map&lt;string, {out: Object[], in: Object[]}&gt;`.

#### `shortestPath(g, from, to, o)`

The shortest path between two nodes: the fewest hops (breadth first), or the least cost when cost is given (Dijkstra; a cost is never negative). Directed graphs follow the arrows unless directed is false.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `from` | `string` |  |
| `to` | `string` |  |
| `[o]` | `{directed: boolean, cost: function(Object): number}` | cost: an edge's cost (e.g. (e) =&gt; 1 / e.weight); default one hop |

Returns `?{nodes: string[], edges: string[], cost: number}`: null when there is none.

#### `rings(g, root, depth)`

The rings around a node: each node's hops from it (either direction), to a depth.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `root` | `string` |  |
| `[depth=Infinity]` | `number` |  |

Returns `Map&lt;string, number&gt;`.

#### `components(g)`

The connected components (arrows ignored), largest first.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |

Returns `string[][]`.

#### `layers(g, o)`

The layers of a directed graph: its cycles broken (the edges back to a node still on the walk, found depth first from the nodes nothing points to, are read reversed), then each node on the longest path from a source, then pulled down next to what it feeds. A rank given (rank(node) =&gt; number: the lineage's stages) wins over the computed one.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `{rank: function(Object): ?number}` |  |

Returns `{layer: Map&lt;string, number&gt;, reversed: Set&lt;string&gt;, count: number}`.

#### `topBy(nodes, measure, n)`

The nodes largest by a measure (missing values last).

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `Object[]` |  |
| `measure` | `string` |  |
| `n` | `number` |  |

Returns `Object[]`.

### drishti_graph-force.js

#### `seededRandom(seed)`

A seeded random generator (mulberry32): the same seed, the same numbers.

| Parameter | Type | Meaning |
|---|---|---|
| `seed` | `number` |  |

Returns `function(): number`: numbers in [0, 1).

#### `forceLayout(g, o)`

The force layout's positions.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `{seed: number, iterations: number, start: Map&lt;string, {x: number, y: number}&gt;, fixed: Map&lt;string, {x: number, y: number}&gt;, spacing: number, theta: number}` | theta: Barnes-Hut's accuracy (0.9; lower is slower and closer) |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

#### `forceSteps(g, o)`

The force layout step by step (a generator), for a view that lays out a large graph a few steps a frame (the page stays responsive, and the picture settles in front of the user unless motion is reduced): each yield is {step, steps, positions()}; the return value is the final positions, as forceLayout's.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `Object` | as forceLayout's |

Returns `Generator&lt;{step: number, steps: number, positions: function(): Map&lt;string, {x: number, y: number}&gt;}, Map&lt;string, {x: number, y: number}&gt;&gt;`.

### drishti_graph-layout-solve.js

#### `packLayoutRequest(name, g, lo)`

Reduces the page's graph and options to a request's plain data. The rank function is evaluated here, on each node, into a number; the order of the nodes and edges is kept (the layout depends on it).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[lo]` | `Object` | the layout's options |

Returns `{name: string, nodes: Object[], edges: Object[], options: Object}`.

#### `wireRequest(req, id)`

A request in its wire form: the nodes and edges as typed arrays over one table of distinct values, so the request crosses to the worker as a handful of transferred buffers (no structured clone of 15,000 objects on the page's thread). A value is a table index (-1: absent); numbers that may be absent are NaN.

| Parameter | Type | Meaning |
|---|---|---|
| `req` | `{name: string, nodes: Object[], edges: Object[], options: Object}` | what packLayoutRequest answers |
| `id` | `number` |  |

Returns `{message: Object, transfer: ArrayBuffer[]}`: the message to post and what to transfer with it.

#### `unwireRequest(m)`

The plain request a wire message stands for (what solveLayout reads), made in the worker.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `{id: number, name: string, options: Object, wire: Object}` |  |

Returns `LayoutRequest`.

#### `solveLayout(m)`

Runs a request: the layout of its graph. Positions come back as [id, x, y] lists (a Map of objects does not cross a worker's boundary as itself).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `LayoutRequest` |  |

Returns `{id: number, ok: boolean, positions: Array&lt;Array&lt;*&gt;&gt;, frames: Object[]}`: the positions as [id, x, y] lists; for a wire request (wireRequest) `ids` and `xy` (a Float64Array of x, y pairs) in place of `positions`.

#### `positionsFromList(list)`

Positions from a worker's answer.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;Array&lt;*&gt;&gt;` | [id, x, y] lists |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

#### `positionsFromWire(ids, xy)`

Positions from a worker's wire answer.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `Array&lt;*&gt;` |  |
| `xy` | `Float64Array` | x, y pairs in the order of ids |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

### drishti_graph-layout-client.js

#### `GRAPH_LAYOUT_WORKER`

The worker's file, relative to the static root.

#### `LAYOUT_WORKER_THRESHOLD`

The size (nodes plus edges) from which a layout goes to the worker, unless the option says otherwise.

#### class `LayoutClient`

Lays graphs out off the page's thread.

##### `new LayoutClient(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{url: string, Worker: function}` | url: the worker's address (default: the static one); Worker: the class to start (default the page's) |

##### `LayoutClient.usable()`

Whether a worker can take a request (one exists and has not failed).

Returns `boolean`.

##### `LayoutClient.run(name, g, lo)`

Lays a graph out in the worker. Resolves with the positions (a Map) and frames, with null when a newer request superseded this one, and rejects when the worker failed (the caller then lays out on the page).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[lo]` | `Object` | the layout's options |

Returns `Promise&lt;?{positions: Map&lt;string, {x: number, y: number}&gt;, frames: Object[]}&gt;`.

##### `LayoutClient.destroy()`

Ends the worker.

Returns `void`.

### drishti_graph-layout.js

#### `LAYOUTS`

The layouts by name, in the order the picker lists them.

#### `layout(name, g, o)`

The positions of a layout by name.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of LAYOUTS |
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `LayoutOptions` |  |

Returns `{positions: Map&lt;string, {x: number, y: number}&gt;, frames: Array&lt;{id: string, label: string, x: number, y: number, w: number, h: number}&gt;}`: frames: the grouped layout's group frames (empty for the others).

#### `layeredLayout(g, o)`

The layered layout: layers of a directed graph (cycles broken), each ordered by its neighbours' barycentres (sweeps down and up).

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `LayoutOptions` |  |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

#### `radialLayout(g, o)`

The radial layout: the root at the centre, each ring of hops on a circle, a ring ordered by its parent's angle; nodes the root cannot reach on an outer ring.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `LayoutOptions` |  |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

#### `circularLayout(g, o)`

The circular layout: every node on one circle, by type then label.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `LayoutOptions` |  |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

#### `groupedLayout(g, o)`

The grouped layout: a frame per group packed on shelves, the most connected group first, its nodes in a grid of one to three columns inside (the most connected first).

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |
| `[o]` | `LayoutOptions` |  |

Returns `{positions: Map&lt;string, {x: number, y: number}&gt;, frames: Array&lt;{id: string, label: string, x: number, y: number, w: number, h: number}&gt;}`.

#### `presetLayout(g)`

The preset layout: the positions the nodes carry (x, y); a node without one is put on a row under the others.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{nodes: Object[], edges: Object[]}` |  |

Returns `Map&lt;string, {x: number, y: number}&gt;`.

#### `bounds(points)`

The box around positions.

| Parameter | Type | Meaning |
|---|---|---|
| `points` | `Iterable&lt;{x: number, y: number}&gt;` |  |

Returns `{x: number, y: number, w: number, h: number}`.

### drishti_graph-scene.js

#### `SHAPES`

The node shapes, in the order types take them.

#### `EDGE_LINES`

The line styles of an edge.

#### `EDGE_ENDS`

The ends an edge can have at its target.

#### `groupId(attr, value)`

The id of a group's node.

| Parameter | Type | Meaning |
|---|---|---|
| `attr` | `string` | the attribute grouped by |
| `value` | `string` | its value |

Returns `string`.

#### `visibleGraph(model, st, measures)`

The visible graph: filtered, collapsed and grouped (no encodings yet).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_graph-model.js').GraphModel` |  |
| `st` | `SceneState` |  |
| `measures` | `Object&lt;string, GraphMeasure&gt;` |  |

Returns `{nodes: Object[], edges: Object[], groups: Map&lt;string, string[]&gt;, memberOf: Map&lt;string, string&gt;}`.

#### `encode(vis, st, o)`

The encodings of a visible graph: each node's radius, colour and shape, each edge's width, and the legend.

| Parameter | Type | Meaning |
|---|---|---|
| `vis` | `{nodes: Object[], edges: Object[]}` | from visibleGraph |
| `st` | `SceneState` |  |
| `o` | `{theme: import('../../drishti-core/src/drishti_visual.js').VisualTheme, types: Object&lt;string, GraphType&gt;, typeOrder: string[], radius: number[], measures: Object&lt;string, GraphMeasure&gt;, format: function(string, *): string, edgeTypes: Object&lt;string, GraphEdgeType&gt;}` | radius: [smallest, largest] in pixels at zoom 1 |

Returns `{nodes: Map&lt;string, {r: number, colour: string, shape: string}&gt;, edges: Map&lt;string, {width: number, colour: ?string, line: string, end: string, flow: boolean, word: ?string}&gt;, legend: GraphLegend}`.

### drishti_graph-canvas.js

#### `pointInPolygon(x, y, poly)`

Whether a point is inside a polygon (even-odd rule).

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `y` | `number` |  |
| `poly` | `Array&lt;{x: number, y: number}&gt;` |  |

Returns `boolean`.

#### class `HitIndex`

The buckets of node positions, to find a node under a point without looking at every node.

##### `new HitIndex(items, cell)`

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Array&lt;{id: string, x: number, y: number, r: number}&gt;` |  |
| `[cell=40]` | `number` | the bucket's side in layout units |

##### `HitIndex.at(x, y, slack)`

The nearest item whose circle (grown by slack) holds the point.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` | layout units |
| `y` | `number` |  |
| `[slack=0]` | `number` |  |

Returns `?{id: string, x: number, y: number, r: number}`.

#### `shapePath(ctx, shape, x, y, r)`

A node's outline as a path on a 2D context (the caller fills or strokes it).

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `CanvasRenderingContext2D` |  |
| `shape` | `string` | one of SHAPES |
| `x` | `number` |  |
| `y` | `number` |  |
| `r` | `number` |  |

Returns `void`.

#### class `CanvasRenderer`

Draws frames of the graph on a canvas.

##### `new CanvasRenderer(canvas)`

| Parameter | Type | Meaning |
|---|---|---|
| `canvas` | `HTMLCanvasElement` |  |

##### `CanvasRenderer.resize(w, h, ratio)`

Sizes the canvas to its box (and the screen's pixel ratio).

| Parameter | Type | Meaning |
|---|---|---|
| `w` | `number` | css pixels |
| `h` | `number` |  |
| `[ratio]` | `number` |  |

Returns `void`.

##### `CanvasRenderer.draw(f, t)`

Draws one frame.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Frame` |  |
| `t` | `Transform` |  |

Returns `void`.

##### `CanvasRenderer.drawMinimap(f, box, view, viewSize)`

Draws the minimap: every node as a dot, and the view's window.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Frame` |  |
| `box` | `{x: number, y: number, w: number, h: number}` | the layout's bounds |
| `view` | `Transform` | the main view's transform |
| `viewSize` | `{w: number, h: number}` | the main view's size in css pixels |

Returns `Transform`: the minimap's own transform (its clicks are read with it).

### drishti_graph-export.js

#### `toSvg(f, box, o)`

The graph as drawn, as an SVG document: every visible node and edge at the layout's positions, the labels, arrows on a directed graph, the path and the selection in the accent.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `import('./drishti_graph-canvas.js').Frame` |  |
| `box` | `{x: number, y: number, w: number, h: number}` | the layout's bounds |
| `[o]` | `{title: string}` |  |

Returns `string`.

#### `nodesTable(nodes, columns)`

The nodes as a table (the fields given, each with its header), for CSV, Excel or a grid.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `Object[]` |  |
| `columns` | `Array&lt;{field: string, header: string, type: string, format: *}&gt;` |  |

Returns `import('../../drishti-core/src/drishti_files.js').ExportTable`.

#### `edgesTable(edges, labelOf, wordsOf)`

The edges as a table: source, target, label, type, weight.

| Parameter | Type | Meaning |
|---|---|---|
| `edges` | `Object[]` |  |
| `[labelOf]` | `function(string): string` | a node's label by id |
| `[wordsOf]` | `function(Object): string` | an edge's type words (the host's labels of its status and type; default its type) |

Returns `import('../../drishti-core/src/drishti_files.js').ExportTable`.

#### `graphCsv(nodes, edges, columns, wordsOf)`

The nodes and edges as CSV (two sections in one file: the nodes, a blank line, the edges).

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `Object[]` |  |
| `edges` | `Object[]` |  |
| `columns` | `Array&lt;{field: string, header: string, type: string, format: *}&gt;` | the node columns |
| `[wordsOf]` | `function(Object): string` | an edge's type words |

Returns `string`.

#### `adjacencyRows(nodes, edges, directed, wordsOf)`

The adjacency table, the graph's text alternative: one row per node with its type, what it points to and what points to it (each by label, with the edge's label), its degree. Sorted by label.

| Parameter | Type | Meaning |
|---|---|---|
| `nodes` | `Object[]` |  |
| `edges` | `Object[]` |  |
| `directed` | `boolean` | false: one list of neighbours |
| `[wordsOf]` | `function(Object): string` | an edge's type words, added after its label |

Returns `Array&lt;{id: string, label: string, type: string, out: string[], in: string[], degree: number}&gt;`.

### drishti_graph-terminal.js

#### `COMMANDS`

The commands, in the order help lists them.

#### `FUNCTION_KEYS`

The function keys of the terminal mode and the command each runs.

#### `words(line)`

Splits a command line into words (double quotes keep spaces: find "ACME Bank").

| Parameter | Type | Meaning |
|---|---|---|
| `line` | `string` |  |

Returns `string[]`.

#### `runCommand(G, line)`

Runs one command line on a Graph; resolves with the lines of its answer (an error is a line, never a throw).

| Parameter | Type | Meaning |
|---|---|---|
| `G` | `Object` | the Graph (model, selection, select, findPath, expand, collapse, setLayout, setGroupBy, setSizeBy, setColourBy, setTypes, pin, unpin, hide, explain, export, fit, clearSelection, clearPath, centerOn, fields, layouts, state) |
| `line` | `string` |  |

Returns `Promise&lt;TerminalLine[]&gt;`.

#### `complete(G, line)`

Completes the last word of a line (Tab): the command words first, then what the command takes.

| Parameter | Type | Meaning |
|---|---|---|
| `G` | `Object` | the Graph |
| `line` | `string` |  |

Returns `string[]`: the candidates for the last word, best first (at most 12).

### drishti_graph-diff.js

#### `DIFF_MARKS`

The marks of a diff, and the tone and glyph each draws with.

#### `addedEdgeId(e)`

The id an added edge will have: its own, else source then an arrow then target.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `Object` |  |

Returns `string`.

#### `diffMarks(model, d)`

The marks of a diff against the model: a Map of node ids and a Map of edge ids to 'added', 'removed' or 'changed', the rows of the change table (what, id, label, change, fields) and the ids named that the model does not have (left out of the marks, reported).

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_graph-model.js').GraphModel` |  |
| `d` | `GraphDiff` |  |

Returns `{nodes: Map&lt;string, string&gt;, edges: Map&lt;string, string&gt;, rows: Array&lt;{what: string, id: string, label: string, change: string, fields: string}&gt;, unknown: string[]}`.

#### `diffCounts(marks)`

How many of each mark a diff has (nodes and edges together).

| Parameter | Type | Meaning |
|---|---|---|
| `marks` | `{nodes: Map&lt;string, string&gt;, edges: Map&lt;string, string&gt;}` |  |

Returns `{added: number, removed: number, changed: number}`.

#### `quietNodes(model, marks)`

The nodes a "changes only" view leaves out: those that carry no mark and touch no marked edge.

| Parameter | Type | Meaning |
|---|---|---|
| `model` | `import('./drishti_graph-model.js').GraphModel` |  |
| `marks` | `{nodes: Map&lt;string, string&gt;, edges: Map&lt;string, string&gt;}` |  |

Returns `string[]`.

### drishti_graph-chrome.js

#### `GRAPH_MODES`

The modes of the graph: inspector (the default), table (B) and terminal (C).

### drishti_graph-base.js

#### `GRAPH_EVENTS`

The events of the graph, on its bus and as drishti:&lt;kebab-name&gt; DOM events on its host.

#### class `GraphBase`

The graph's engine room: options, state, the pipeline and the drawing.

##### `new GraphBase(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` | the element the graph fills |
| `options` | `GraphOptions` |  |

##### `GraphBase.recompute(relayout)`

What is visible, its encodings and (when the topology changed) its layout; then a frame.

| Parameter | Type | Meaning |
|---|---|---|
| `relayout` | `boolean` |  |

Returns `Promise&lt;void&gt;`.

##### `GraphBase.draw()`

Draws on the next frame (several changes in one frame draw once).

Returns `void`.

##### `GraphBase.drawNow()`

Draws now: the canvas, the minimap, the status line and the canvas's words for a screen reader.

Returns `void`.

##### `GraphBase.stats()`

What the last frame drew and how long it took, and the layout's time.

Returns `{nodes: number, edges: number, labels: number, frameMs: number, layoutMs: ?number, path: number, hidden: number}`.

##### `GraphBase.toScreen(id)`

A node's place on the screen (css pixels in the canvas), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?{x: number, y: number}`.

##### `GraphBase.toLayout(x, y)`

A screen point in layout units.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `y` | `number` |  |

Returns `{x: number, y: number}`.

##### `GraphBase.fit(ids)`

Fits the whole graph (or the selection's nodes) in the view.

| Parameter | Type | Meaning |
|---|---|---|
| `[ids]` | `string[]` |  |

Returns `void`.

##### `GraphBase.zoomAt(x, y, f)`

Zooms by a factor around a screen point.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `y` | `number` |  |
| `f` | `number` |  |

Returns `void`.

##### `GraphBase.zoomBy(f)`

Zooms by a factor around the middle of the view.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `number` |  |

Returns `void`.

##### `GraphBase.panTo(tx, ty)`

Moves the view.

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `number` |  |
| `ty` | `number` |  |

Returns `void`.

##### `GraphBase.centerOn(id)`

Centres the view on a node.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

##### `GraphBase.nodeAt(x, y)`

The node under a screen point.

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `number` |  |
| `y` | `number` |  |

Returns `?{id: string}`.

##### `GraphBase.state()`

The view's state: mode, density, layout, group, size, colour.

Returns `Object`.

##### `GraphBase.visibleNodes()`

The visible nodes (groups as one node).

Returns `Object[]`.

##### `GraphBase.visibleEdges()`

The visible edges.

Returns `Object[]`.

##### `GraphBase.nodeOrGroup(id)`

A visible node or group by id, else the model's node.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?Object`.

##### `GraphBase.lookOf(id)`

A node's drawn look.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?{r: number, colour: string, shape: string}`.

##### `GraphBase.positionOf(id)`

A node's layout position.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?{x: number, y: number}`.

##### `GraphBase.measureList()`

The measures: those given, then the other numbers the nodes carry.

Returns `import('./drishti_graph-scene.js').GraphMeasure[]`.

##### `GraphBase.measureLabel(f)`

A measure's words.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `string` |  |

Returns `string`.

##### `GraphBase.formatMeasure(f, v)`

A measure's value as text by its format.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `string` |  |
| `v` | `*` |  |

Returns `string`.

##### `GraphBase.typeLabel(t)`

A type's words.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `string` |  |

Returns `string`.

##### `GraphBase.fields()`

The attributes and measures of the nodes.

Returns `{attributes: string[], measures: string[]}`.

##### `GraphBase.legend()`

The legend with the types (counts, drawn or not).

Returns `import('./drishti_graph-scene.js').GraphLegend`.

##### `GraphBase.neighbourList(id)`

A visible node's neighbours with the edge and its direction.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Array&lt;{node: Object, edge: Object, dir: string}&gt;`.

##### `GraphBase.groupCount()`

The groups drawn.

Returns `number`.

##### `GraphBase.edgeWords(e)`

An edge's type words for the tables and the exports: the host's label of its status or type word, else the words themselves (status first).

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `Object` |  |

Returns `string`.

##### `GraphBase.edgeLabel(id)`

An edge's label.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `string`.

##### `GraphBase.on(name, fn)`

Listens to one of GRAPH_EVENTS.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object, string): void` |  |

Returns `function(): void`: stops listening.

### drishti_graph-pointer.js

#### `neighbourInDirection(from, candidates, dir)`

The neighbour of a node that lies best in a direction: the smallest angle off the direction, then the nearest.

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `{x: number, y: number}` |  |
| `candidates` | `Array&lt;{id: string, x: number, y: number}&gt;` |  |
| `dir` | `('left'\|'right'\|'up'\|'down')` |  |

Returns `?string`.

### drishti_graph-view.js

#### class `Graph`

The graph, drawn: the plain JavaScript API every host uses.

##### `new Graph(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `options` | `import('./drishti_graph-base.js').GraphOptions` |  |

##### `Graph.selection()`

The selected node ids.

Returns `string[]`.

##### `Graph.select(ids, o)`

Selects nodes (add: to the selection; silent: not published on the bus).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |
| `[o]` | `{add: boolean, silent: boolean, from: string}` |  |

Returns `void`.

##### `Graph.clearSelection()`

Clears the selection.

Returns `void`.

##### `Graph.setFocus(id, o)`

The keyboard's node (announced, outlined).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `?string` |  |
| `[o]` | `{quiet: boolean}` |  |

Returns `void`.

##### `Graph.highlight(ids, o)`

Marks nodes: each is drawn with a ring and the others are dimmed unless dim is false (null or empty: none marked). The selection is kept.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `?string[]` |  |
| `[o]` | `{label?: string, dim?: boolean}` | label: the words for the mark (shown in the status line, announced); dim false: ring only, nothing dimmed |

Returns `void`.

##### `Graph.findPath(from, to)`

The shortest path between two visible nodes, highlighted (the fewest hops, or the least cost by 1 / weight with weightedPath).

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `string` |  |
| `to` | `string` |  |

Returns `?{nodes: string[], edges: string[], cost: number}`.

##### `Graph.showPath(p)`

Shows a path a host knows (a lineage, a chain of ownership): its nodes and edges drawn as the found path is, the view fitted to it. The edges are optional (the edges between consecutive nodes are used); nodes not drawn are left out.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{nodes: string[], edges?: string[], label?: string}` |  |

Returns `?{nodes: string[], edges: string[], cost: null, label: string}`: null when no node of it is drawn.

##### `Graph.pathNow()`

The path drawn, or null.

Returns `?{nodes: string[], edges: string[], cost: number}`.

##### `Graph.clearPath()`

Clears the path.

Returns `void`.

##### `Graph.expand(id)`

Shows a node's neighbours: the host's lazy hook (expand option) adds them; without one, what was collapsed below or hidden next to it comes back.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Promise&lt;{added: number}&gt;`.

##### `Graph.expandAround(id)`

Expands around a node by the host's `expand` option (the call gets {id, node, ...the node}); what comes back is added by one transaction, and an answer that carries `hidden` (the host's count of edges it did not send) sets the caption. Announced once. Without the option nothing is asked (the quiet `expand` brings back what was hidden).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Promise&lt;{added: number, hidden: ?number}&gt;`.

##### `Graph.setCaption(c, o)`

Sets the caption under the canvas: the host's own text, or its count of edges it did not send ("12 of 40 edges shown; 28 hidden"). The number is the host's: the library never counts what it was not sent. null clears it. The words are announced when they change.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `?{hidden: ?number, text: ?string}` |  |
| `[o]` | `{silent: boolean}` | silent: not announced |

Returns `void`.

##### `Graph.captionText()`

The caption's words now, or an empty text.

Returns `string`.

##### `Graph.setNotices(list)`

Sets the notices under the canvas: [{id, text, tone}] (tone ok is good). The slot is a polite live region: a notice is read once, when its id first appears or its words change, and a list set again unchanged touches nothing.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Array&lt;{id: string, text: string, tone: ?string}&gt;` |  |

Returns `void`.

##### `Graph.diff(d, o)`

Shows what changed between two states (the host computed it): added nodes and edges join the picture (one transaction the diff owns), removed ones stay drawn ghosted, changed ones are marked, each with a glyph (+ - ~) and a tone; the legend counts them and a Changes table lists them. An earlier diff is cleared first. Ids the model does not have are left out and reported by diffNow().unknown.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `import('./drishti_graph-diff.js').GraphDiff` |  |
| `[o]` | `{label: string}` | words for the status line |

Returns `{added: number, removed: number, changed: number, unknown: string[]}`.

##### `Graph.diffNow()`

The diff now: its counts, the rows of the change table and the ids it named that the graph does not have.

Returns `{active: boolean, label: string, added: number, removed: number, changed: number, rows: Object[], unknown: string[], changesOnly: boolean}`.

##### `Graph.clearDiff(quiet)`

Takes the diff off: what it added leaves (exactly that), the ghosts and marks go, "changes only" is undone. The data is as it was before.

| Parameter | Type | Meaning |
|---|---|---|
| `[quiet]` | `boolean` | no event (a new diff follows) |

Returns `void`.

##### `Graph.setChangesOnly(on)`

Draws only what changed: the unmarked nodes that touch no marked edge are left out (through the hidden set; undone with false).

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |

Returns `void`.

##### `Graph.collapse(id)`

Hides what is below a node (reached only through it).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Promise&lt;void&gt;`.

##### `Graph.setGroupBy(attr)`

Folds the nodes into groups by an attribute (null: none).

| Parameter | Type | Meaning |
|---|---|---|
| `attr` | `?string` |  |

Returns `Promise&lt;void&gt;`.

##### `Graph.openGroup(gid)`

Opens a group: its members drawn.

| Parameter | Type | Meaning |
|---|---|---|
| `gid` | `string` |  |

Returns `Promise&lt;void&gt;`.

##### `Graph.setGroupCounts(counts)`

Sets the size of each group when its members are not all loaded (see GraphOptions.groupCounts); null goes back to counting the members loaded.

| Parameter | Type | Meaning |
|---|---|---|
| `counts` | `?(Object&lt;string, number&gt;\|function(string, string): ?number)` |  |

Returns `Promise&lt;void&gt;`.

##### `Graph.pin(ids)`

Pins nodes where they are (every layout keeps them).

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

##### `Graph.unpin(ids)`

Unpins nodes.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `void`.

##### `Graph.hide(ids)`

Leaves nodes out of the picture.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `Promise&lt;void&gt;`.

##### `Graph.showAll()`

Draws every node again (hidden and collapsed ones).

Returns `Promise&lt;void&gt;`.

##### `Graph.toggleType(type)`

Draws a type or leaves it out.

| Parameter | Type | Meaning |
|---|---|---|
| `type` | `string` |  |

Returns `Promise&lt;void&gt;`.

##### `Graph.setTypes(types)`

Draws only these types.

| Parameter | Type | Meaning |
|---|---|---|
| `types` | `string[]` |  |

Returns `Promise&lt;void&gt;`.

##### `Graph.setSizeBy(m)`

Node size by a measure (null: one size).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `?string` |  |

Returns `void`.

##### `Graph.setColourBy(f)`

Node colour by an attribute or a measure.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `string` |  |

Returns `void`.

##### `Graph.setLayout(name)`

Switches the layout (pinned nodes stay; the move is animated unless motion is reduced).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of LAYOUTS |

Returns `Promise&lt;void&gt;`.

##### `Graph.setMode(mode)`

Switches the mode (A, B or C; the same graph, selection and layout).

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `string` |  |

Returns `void`.

##### `Graph.setDensity(d)`

Switches the density.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `string` |  |

Returns `void`.

##### `Graph.explain(id)`

Explains a node through the host's hook, drawn in the inspector (A), the card (B) or the answers (C).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Promise&lt;*&gt;`.

##### `Graph.export(kind)`

Exports what is drawn: png (2×), svg, csv (nodes then edges) or json (the data); saved through the download option or the browser.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `('png'\|'svg'\|'csv'\|'json')` |  |

Returns `{name: string, content: (string\|Blob), type: string}`.

##### `Graph.toggleAdjacency(on)`

Shows or hides the adjacency table (the text alternative).

| Parameter | Type | Meaning |
|---|---|---|
| `[on]` | `boolean` |  |

Returns `boolean`: shown.

##### `Graph.toggleLasso()`

The lasso tool on or off (Alt-drag is the lasso without it).

Returns `boolean`.

##### `Graph.setData(data)`

Replaces the data (the view's state stays; a new layout).

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `import('./drishti_graph-model.js').GraphData` |  |

Returns `Promise&lt;void&gt;`.

##### `Graph.applyTransaction(tx)`

A live change by id (nodes and edges added, updated, removed): drawn at most once a throttle window, the picture moving little (the force layout starts from where the nodes are).

| Parameter | Type | Meaning |
|---|---|---|
| `tx` | `import('./drishti_graph-model.js').GraphTransaction` |  |

Returns `Promise&lt;void&gt;`: resolves when it is drawn.

##### `Graph.command(line)`

Runs a terminal command (any mode may call it; the terminal mode prints the answer).

| Parameter | Type | Meaning |
|---|---|---|
| `line` | `string` |  |

Returns `Promise&lt;Array&lt;{text: string, tone: string, node: string}&gt;&gt;`.

##### `Graph.getState()`

The view's state for a host to keep (mode, density, layout, encodings, filters, selection, pins).

Returns `Object`.

##### `Graph.setState(s)`

Puts a kept state back.

| Parameter | Type | Meaning |
|---|---|---|
| `s` | `Object` |  |

Returns `Promise&lt;void&gt;`.

##### `Graph.destroy()`

Removes the graph from its element.

Returns `void`.

### drishti_graph-lineage.js

#### `LINEAGE_STAGES`

The stages of a lineage by default, in their order.

#### `lineageOptions(spec, more)`

The graph's options for a lineage: the layered layout left to right with each stage a column, the stages as types (shape, colour, words), directed edges, colour by stage.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `LineageSpec` |  |
| `[more]` | `Object` | options to add (mode, explain, onLink, height ...) |

Returns `import('./drishti_graph-base.js').GraphOptions`.

#### `lineageHealth(spec)`

A lineage's health: how many nodes of each status, and the nodes downstream of a bad one (what its failure reaches).

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `LineageSpec` |  |

Returns `{counts: Object&lt;string, number&gt;, affected: string[]}`.

### drishti_graph-panel.js

#### `panelGraphOptions(data, o)`

The graph's options for a view's graph panel.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `{nodes: Object[], edges: Object[], layout: string, title: string}` | the panel's data |
| `[o]` | `{onLink: function(Object): void, density: string, height: number}` |  |

Returns `import('./drishti_graph-base.js').GraphOptions`.

#### `drawGraphPanel(el, data, o)`

Draws a view's graph panel into its container (again, after a theme change or new data: the graph is replaced).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the panel's chart container |
| `data` | `Object` | the panel's data |
| `[o]` | `{onLink: function(Object): void, density: string}` |  |

Returns `Graph`.

### drishti_graph-element.js

#### `GRAPH_ELEMENT`

The element's tag name.

#### `defineGraphElement(registry, win)`

Defines &lt;drishti-graph&gt; in a registry (once; the bundle does it when it loads in a page).

| Parameter | Type | Meaning |
|---|---|---|
| `[registry]` | `CustomElementRegistry` | default: the window's |
| `[win]` | `Window` | the window whose HTMLElement the element extends |

Returns `boolean`: whether it was defined now.

### drishti_index.js

#### `install(root)`

Starts drishti-graph in a page: defines &lt;drishti-graph&gt; (the bundle calls it when it loads; nothing happens without a document).

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

### Types of drishti-graph

#### `GraphOptions` : `Object`

The graph's options.

| Name | Type | Meaning |
|---|---|---|
| `data` | `import('./drishti_graph-model.js').GraphData` | the nodes and edges |
| `[mode='inspector']` | `('inspector'\|'table'\|'terminal')` | A (the default), B or C |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` |  |
| `[layout='force']` | `('force'\|'layered'\|'radial'\|'circular'\|'grouped'\|'preset')` |  |
| `[layoutOptions]` | `import('./drishti_graph-layout.js').LayoutOptions` | seed, direction, root, rank, groupBy, spacing |
| `[title]` | `string` |  |
| `[types]` | `Object&lt;string, import('./drishti_graph-scene.js').GraphType&gt;` | each type's label, shape and colour |
| `[measures]` | `import('./drishti_graph-scene.js').GraphMeasure[]` | the measures the nodes carry (their words, format, additivity) |
| `[groupBy]` | `?string` | fold the nodes into groups by this attribute |
| `[groupCounts]` | `?(Object&lt;string, number&gt;\|function(string, string): ?number)` | the size of each group when its members are not all loaded: a map by group value (or group id), or a function (value, id) to a count; a group without one shows the members loaded |
| `[toolbar='top']` | `('top'\|'overlay'\|'none')` | the toolbar above the canvas, floating over it, or left out (a host draws its own and calls the API) |
| `[sizeBy]` | `?string` | node size by this measure |
| `[colourBy='type']` | `?string` | node colour by an attribute or a measure |
| `[typesOff]` | `string[]` | types not drawn at first |
| `[link]` | `{channel: string}` | linked selection on drishti-core's bus (a drishti-grid joins with linkGrid, a chart with its link) |
| `[explain]` | `function(Object): Promise&lt;*&gt;` | the Explain hook: a node's context ({kind: 'node', id, label, type, node, members}) to an explanation (drishti-core's ExplainResult); a host's hook |
| `[expand]` | `function(Object): Promise&lt;{nodes: Object[], edges: Object[]}&gt;` | the neighbours of a node, asked on demand (lazy) |
| `[onLink]` | `function(Object, Object): void` | a node that names an entity ({kind, id}) was opened |
| `[edgeTypes]` | `Object&lt;string, import('./drishti_graph-scene.js').GraphEdgeType&gt;` | the look of an edge by its status word, else by its type word: label, tone, line (solid, dashed, dotted), end (arrow, cross, none), flow |
| `[layoutWorker]` | `(boolean\|{threshold: number, url: string, Worker: function})` | lay a graph of threshold (default 3,000) nodes plus edges out in a module worker (needs worker-src 'self'); false: always on the page |
| `[caption]` | `{hidden: ?number, text: ?string}` | the status line under the canvas: the host's own text, or its count of edges not sent (the library never counts what it was not sent) |
| `[notices]` | `Array&lt;{id: string, text: string, tone: ?string}&gt;` | lines the host wants shown on the card, each announced once |
| `[live]` | `{throttleMs: number}` | changes by applyTransaction are drawn at most once a window (default 200 ms) |
| `[minimap=true]` | `boolean` |  |
| `[animate=true]` | `boolean` | false (or the page's reduced motion): no animated layout |
| `[tables=true]` | `boolean` | the tables under the canvas (the selection, or the table mode's tabs) |
| `[card=true]` | `boolean` | the table mode's card at the selected node (false: the host shows the selection itself) |
| `[height]` | `number` | the canvas's height in pixels (default by mode) |
| `[openOnClick=false]` | `boolean` | a click on a node that names an entity (link) opens it (the view's graph panel) |
| `[weightedPath=false]` | `boolean` | the shortest path by cost (1 / weight) rather than by hops |
| `[download]` | `function(string): void` | who saves an exported file (name, content, type); default the browser's download |
| `[bus]` | `EventBus` | the bus linked selection goes on (default drishti-core's shared bus) |

#### `Transform` : `Object`

The view's transform: screen = layout × k + (tx, ty).

| Name | Type | Meaning |
|---|---|---|
| `k` | `number` |  |
| `tx` | `number` |  |
| `ty` | `number` |  |

#### `Frame` : `Object`

What one frame draws.

| Name | Type | Meaning |
|---|---|---|
| `nodes` | `Object[]` | the visible nodes (id, label, status, pinned, _group) |
| `edges` | `Object[]` | the visible edges (id, source, target, label) |
| `pos` | `Map&lt;string, {x: number, y: number}&gt;` |  |
| `look` | `Map&lt;string, {r: number, colour: string, shape: string}&gt;` |  |
| `edgeLook` | `Map&lt;string, {width: number, colour: ?string, line: string, end: string, flow: boolean}&gt;` |  |
| `frames` | `Array&lt;{id: string, label: string, x: number, y: number, w: number, h: number}&gt;` | group frames |
| `selected` | `Set&lt;string&gt;` |  |
| `path` | `?{nodes: Set&lt;string&gt;, edges: Set&lt;string&gt;}` |  |
| `hover` | `?string` |  |
| `focus` | `?string` | the keyboard's node |
| `directed` | `boolean` |  |
| `theme` | `Object` | drishti-core's VisualTheme |
| `labelSize` | `number` |  |
| `lasso` | `?Array&lt;{x: number, y: number}&gt;` | screen points |
| `[highlight]` | `?Set&lt;string&gt;` | nodes a search or a host marked: each drawn with a ring, the others dimmed unless dim is false |
| `[dim=true]` | `boolean` | false: the highlight rings its nodes and dims nothing |
| `[marks]` | `?{nodes: Map&lt;string, string&gt;, edges: Map&lt;string, string&gt;}` | a diff's marks (added, removed, changed) |
| `[phase=0]` | `number` | the dash offset of the edges that flow |

#### `GraphDiff` : `Object`

The diff a host computed: what is new, what is gone, what changed (by id, with the names of the fields that changed).

| Name | Type | Meaning |
|---|---|---|
| `[added]` | `{nodes: ?import('./drishti_graph-model.js').GraphNodeInput[], edges: ?import('./drishti_graph-model.js').GraphEdgeInput[]}` |  |
| `[removed]` | `{nodes: ?string[], edges: ?string[]}` |  |
| `[changed]` | `{nodes: ?Array&lt;{id: string, fields: ?string[]}&gt;, edges: ?Array&lt;{id: string, fields: ?string[]}&gt;}` |  |

#### `LayoutRequest` : `Object`

What a layout request carries.

| Name | Type | Meaning |
|---|---|---|
| `id` | `number` |  |
| `name` | `string` | the layout |
| `nodes` | `Object[]` | {id, label, type, group, pinned, x, y, rank, &lt;the grouped attribute&gt;} |
| `edges` | `Object[]` | {source, target, weight} |
| `options` | `Object` | the layout's options with fixed and start as [id, {x, y}] lists and rank as hasRank |

#### `LayoutOptions` : `Object`

A layout's input and result.

| Name | Type | Meaning |
|---|---|---|
| `[seed=7]` | `number` | the force layout's seed (the same seed, the same picture) |
| `[direction='TB']` | `('TB'\|'LR')` | the layered layout's flow: top to bottom or left to right (the lineage) |
| `[root]` | `string` | the radial layout's centre (default the node with most edges) |
| `[rank]` | `function(Object): ?number` | the layered layout's layer of a node (the lineage's stages) |
| `[groupBy]` | `string` | the grouped layout's attribute (default group, else type) |
| `[fixed]` | `Map&lt;string, {x: number, y: number}&gt;` | positions kept (pinned nodes) |
| `[start]` | `Map&lt;string, {x: number, y: number}&gt;` | positions to start from (force: the last picture, so a change moves little) |
| `[iterations]` | `number` | force: the steps (default by size) |
| `[spacing=1]` | `number` | a factor on every gap |

#### `LineageSpec` : `Object`

A lineage: nodes with their stage and status, edges from what feeds to what is fed.

| Name | Type | Meaning |
|---|---|---|
| `nodes` | `Array&lt;{id: string, label: string, stage: string, status: string}&gt;` | stage: one of stages (the column); status: a badge |
| `edges` | `Array&lt;{source: string, target: string, label: string}&gt;` |  |
| `[stages]` | `string[]` | the columns, in order (default LINEAGE_STAGES) |
| `[stageLabels]` | `Object&lt;string, string&gt;` | each stage's words (default the stage, capitalised and plural) |
| `[title]` | `string` |  |

#### `GraphNodeInput` : `Object`

A node as given: any object with an id; label, type and group are read by name (or by the field names in GraphDataOptions), every other field is an attribute (a text) or a measure (a number) the encodings and the tables can use.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `[label]` | `string` | default the id |
| `[type]` | `string` | what kind of node it is (a filter and a shape) |
| `[group]` | `string` | a parent group (a frame in the grouped layout) |
| `[link]` | `{kind: string, id: string}` | an entity a click opens (the view's graph panel) |
| `[status]` | `string` | a badge: ok, warn, bad, stale, running (the lineage preset) |
| `[x]` | `number` | a position given (the preset layout) |
| `[y]` | `number` |  |
| `[pinned]` | `boolean` | keeps its place through every layout |

#### `GraphEdgeInput` : `Object`

An edge as given: source and target (or from and to) are node ids.

| Name | Type | Meaning |
|---|---|---|
| `[id]` | `string` | default source→target (and a counter for a second edge between the same nodes) |
| `[source]` | `string` |  |
| `[target]` | `string` |  |
| `[from]` | `string` | the same as source (the view's graph panel) |
| `[to]` | `string` | the same as target |
| `[weight]` | `number` | the edge's width and the path's cost (when the path asks for weights) |
| `[label]` | `string` |  |
| `[type]` | `string` |  |
| `[directed]` | `boolean` | default the graph's directed option |

#### `GraphData` : `Object`

A graph's data.

| Name | Type | Meaning |
|---|---|---|
| `nodes` | `GraphNodeInput[]` |  |
| `[edges]` | `GraphEdgeInput[]` |  |
| `[directed=true]` | `boolean` | arrows drawn and paths follow the direction |

#### `GraphTransaction` : `Object`

A change to the graph's data, by id.

| Name | Type | Meaning |
|---|---|---|
| `[addNodes]` | `GraphNodeInput[]` |  |
| `[updateNodes]` | `GraphNodeInput[]` | merged into the node of the same id |
| `[removeNodes]` | `string[]` | their edges go too |
| `[addEdges]` | `GraphEdgeInput[]` |  |
| `[updateEdges]` | `GraphEdgeInput[]` |  |
| `[removeEdges]` | `string[]` |  |

#### `GraphMeasure` : `Object`

A measure the nodes carry: its words, format and whether it adds up.

| Name | Type | Meaning |
|---|---|---|
| `field` | `string` |  |
| `[label]` | `string` | default the field |
| `[format]` | `*` | a drishti-core format name (money, compact, pct2 ...) |
| `[additive=true]` | `boolean` | false: a group's or a selection's figure is never a sum (the host's hook gives it, or none is shown) |

#### `GraphEdgeType` : `Object`

An edge type's (or status word's) look: the host's words, never the library's.

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` |  |
| `[tone]` | `string` | a tone (accent, good, bad ...); none: the muted colour |
| `[line='solid']` | `('solid'\|'dashed'\|'dotted')` |  |
| `[end='arrow']` | `('arrow'\|'cross'\|'none')` | the end at the target |
| `[flow=false]` | `boolean` | a moving dash while the view animates |

#### `GraphType` : `Object`

A node type's look and words.

| Name | Type | Meaning |
|---|---|---|
| `[label]` | `string` |  |
| `[shape]` | `('circle'\|'square'\|'diamond'\|'triangle'\|'hexagon')` |  |
| `[colour]` | `string` | a tone (accent, good, bad ...) or a colour |

#### `SceneState` : `Object`

The view's state the scene is made from.

| Name | Type | Meaning |
|---|---|---|
| `[typesOff]` | `Set&lt;string&gt;` | types not drawn |
| `[hidden]` | `Set&lt;string&gt;` | nodes not drawn |
| `[collapsed]` | `Set&lt;string&gt;` | nodes whose descendants (reached only through them) are not drawn |
| `[groupBy]` | `?string` | an attribute whose members fold into one node each |
| `[openGroups]` | `Set&lt;string&gt;` | groups drawn as their members |
| `[sizeBy]` | `?string` | a measure (null: every node the same) |
| `[colourBy]` | `?string` | an attribute or a measure (default type) |

#### `GraphLegend` : `Object`

The legend of a scene.

| Name | Type | Meaning |
|---|---|---|
| `colour` | `?{kind: string, field: string, label: string, items: Array&lt;{value: string, label: string, colour: string, shape: string}&gt;, lo: number, hi: number, loText: string, hiText: string, colours: string[]}` |  |
| `size` | `?{field: string, label: string, samples: Array&lt;{value: number, text: string, r: number}&gt;}` |  |
| `types` | `Array&lt;{type: string, label: string, count: number, shown: number, off: boolean, shape: string, colour: string}&gt;` |  |
| `[changes]` | `?{label: string, added: number, removed: number, changed: number}` | the diff's counts, while one is shown |
| `edges` | `Array&lt;{key: string, label: string, colour: ?string, line: string, end: string, count: number}&gt;` | the edge words in use, each with its line and end |

#### `TerminalLine` : `Object`

One line of a command's answer.

| Name | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[tone]` | `('ok'\|'error'\|'dim'\|'echo'\|'')` |  |
| `[node]` | `string` | a node the line names (the line is a link that selects it) |

## drishti-events

Bundle `elements/drishti-events/drishti_events.js`, global `Drishti.elements.events`; requires drishti-core.

### drishti_events-hub.js

#### `SCOPES`

The scopes a message travels in.

#### `OWN_TOPICS`

The library's own topics.

#### `DEFAULT_LIMITS`

The ceilings of every store, and their defaults (section 3.8 of the design); `limits` changes any of them.

#### class `Events`

Events in the page, across tabs and with a server: publish and subscribe, request and reply, streams.

##### `new Events(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `EventsOptions` |  |

##### `Events.routeOf(topic)`

The scopes a topic is published to (the most specific route that matches it).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |

Returns `string[]`.

##### `Events.scopesOf(pattern)`

The scopes a pattern is heard from: every scope a route that some topic of the pattern can take names.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |

Returns `string[]`.

##### `Events.share(pattern, o)`

Routes a pattern to a scope as well ('ui.selection.&gt;' to 'tabs': selections reach the other tabs and still the page).

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `o` | `{to: (string\|string[])}` |  |

Returns `function(): void`: takes the route away.

##### `Events.on(pattern, fn, options)`

Hears every message matching the pattern (as EventBus.on).

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` | 'prices.*.USDCAD', 'prices.&gt;', '$events.state' |
| `fn` | `function(Message&lt;*&gt;): void` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `function(): void`: stops it.

##### `Events.subscribe(pattern, fn, options)`

The same as on, as an object with state, statistics and helpers (a feed for a grid, an async iterator, latest values).

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `[fn]` | `function(Message&lt;*&gt;): void` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `Subscription`.

##### `Events.once(pattern, options)`

The next message matching the pattern.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `[options]` | `{timeoutMs: number, signal: AbortSignal, where: function(Message&lt;*&gt;): boolean, scope: string}` |  |

Returns `Promise&lt;Message&lt;*&gt;&gt;`.

##### `Events.off(pattern, fn)`

Stops one listener, every listener of a pattern, or (with nothing) every listener.

| Parameter | Type | Meaning |
|---|---|---|
| `[pattern]` | `string` |  |
| `[fn]` | `function(Message&lt;*&gt;): void` |  |

Returns `void`.

##### `Events.stream(pattern, options)`

Messages as an async iterator: for await (const m of events.stream('prices.&gt;', { signal })).

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `AsyncIterable&lt;Message&lt;*&gt;&gt;`.

##### `Events.publish(topic, data, options)`

Publishes; resolves when delivered (the page: at once; a server: when it acknowledges).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `data` | `*` | any JSON value |
| `[options]` | `PublishOptions` |  |

Returns `Promise&lt;Receipt&gt;`.

##### `Events.request(topic, data, options)`

Sends and waits for the one answer; rejects with a TimeoutError after timeoutMs (default 10 s).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `data` | `*` |  |
| `[options]` | `RequestOptions` |  |

Returns `Promise&lt;Message&lt;*&gt;&gt;`.

##### `Events.reply(topic, fn)`

Answers requests on a topic or pattern in the page and the tabs (what the function answers is the reply; what it throws is the requester's rejection).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `fn` | `function(Message&lt;*&gt;): (*\|Promise&lt;*&gt;)` |  |

Returns `function(): void`: stops answering.

##### `Events.topic(name, o)`

A typed handle on a topic or pattern: ticks.on(fn), ticks.publish(data), ticks.request(data).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[o]` | `{kind: string, validate: function(*, Message&lt;*&gt;): (boolean\|string), scope: string}` |  |

Returns `Topic`.

##### `Events.define(kind, validate)`

Registers the check of a kind: a message of that kind whose data fails it is dropped on the way in (recorded as invalid) and refused on the way out.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `validate` | `function(*, Message&lt;*&gt;): (boolean\|string)` | true, or words |

Returns `void`.

##### `Events.reconnect()`

Opens the connection again now (a person pressed Reconnect).

Returns `void`.

##### `Events.close()`

Closes the connection and stops trying (subscriptions stay, and are sent again by reconnect()).

Returns `void`.

##### `Events.flush()`

Sends what the queue holds now (it is sent on its own when the connection opens).

Returns `Promise&lt;number&gt;`: how many were sent.

##### `Events.clearOutbox()`

Empties the queue: what waits is not sent.

Returns `Promise&lt;number&gt;`: how many were dropped.

##### `Events.signOut()`

The person signs out: the queue is emptied, the positions in streams are forgotten and the other tabs are told to do the same.

Returns `Promise&lt;void&gt;`.

##### `Events.metrics()`

The figures so far (one plain object).

Returns `Object`.

##### `Events.inspect(el, o)`

Opens the events inspector (its own file, loaded now with drishti-grid): into an element (a dock's panel, a page's place), or a drawer at the page's side. A page of ES modules imports src/drishti_inspector.js and calls openInspector(events, el) itself.

| Parameter | Type | Meaning |
|---|---|---|
| `[el]` | `HTMLElement` |  |
| `[o]` | `{refreshMs: number}` |  |

Returns `Promise&lt;Object&gt;`: the Inspector.

##### `Events.explain(query)`

Why a message did or did not reach this page's listeners, in words: the steps (a listener matched, the route, the subscription, the connection, arrival, validity, kept, the listener ran), the first that failed marked. Draw it with drishti-core's renderExplain.

| Parameter | Type | Meaning |
|---|---|---|
| `query` | `{topic: string, key: string, id: string, since: number}` |  |

Returns `Object`: an ExplainResult (title, value, steps with ok, failed).

##### `Events.destroy()`

Closes the connection, ends every subscription and request, stops answering: the Events is done.

Returns `void`.

#### class `ScopedEvents`

The same calls pinned to one scope, whatever the routes say (events.page, events.tabs, events.server).

##### `new ScopedEvents(events, scope)`

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Events` |  |
| `scope` | `string` |  |

##### `ScopedEvents.on(pattern, fn, options)`

As Events.on, in this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `fn` | `function(Message&lt;*&gt;): void` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `function(): void`.

##### `ScopedEvents.subscribe(pattern, fn, options)`

As Events.subscribe, in this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `[fn]` | `function(Message&lt;*&gt;): void` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `Subscription`.

##### `ScopedEvents.once(pattern, options)`

As Events.once, in this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `[options]` | `Object` |  |

Returns `Promise&lt;Message&lt;*&gt;&gt;`.

##### `ScopedEvents.off(pattern, fn)`

As Events.off.

| Parameter | Type | Meaning |
|---|---|---|
| `[pattern]` | `string` |  |
| `[fn]` | `Function` |  |

Returns `void`.

##### `ScopedEvents.publish(topic, data, options)`

As Events.publish, to this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `data` | `*` |  |
| `[options]` | `PublishOptions` |  |

Returns `Promise&lt;Receipt&gt;`.

##### `ScopedEvents.request(topic, data, options)`

As Events.request, in this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `data` | `*` |  |
| `[options]` | `RequestOptions` |  |

Returns `Promise&lt;Message&lt;*&gt;&gt;`.

##### `ScopedEvents.reply(topic, fn)`

As Events.reply.

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `fn` | `function(Message&lt;*&gt;): *` |  |

Returns `function(): void`.

##### `ScopedEvents.stream(pattern, options)`

As Events.stream, in this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `AsyncIterable&lt;Message&lt;*&gt;&gt;`.

##### `ScopedEvents.topic(name, o)`

As Events.topic, in this scope.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[o]` | `Object` |  |

Returns `Topic`.

#### class `Topic`

A typed handle on a topic (or a pattern: publishing then names the topic in options.topic).

##### `new Topic(events, name, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Events` |  |
| `name` | `string` |  |
| `o` | `{kind: string, validate: Function, scope: string}` |  |

##### `Topic.on(fn, options)`

Hears this topic's messages.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Message&lt;T&gt;): void` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `function(): void`.

##### `Topic.subscribe(fn, options)`

A subscription to this topic.

| Parameter | Type | Meaning |
|---|---|---|
| `[fn]` | `function(Message&lt;T&gt;): void` |  |
| `[options]` | `SubscribeOptions` |  |

Returns `Subscription`.

##### `Topic.once(options)`

The next message.

| Parameter | Type | Meaning |
|---|---|---|
| `[options]` | `Object` |  |

Returns `Promise&lt;Message&lt;T&gt;&gt;`.

##### `Topic.publish(data, options)`

Publishes data of this topic's kind (options.topic names the topic when the handle is a pattern).

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `T` |  |
| `[options]` | `PublishOptions` |  |

Returns `Promise&lt;Receipt&gt;`.

##### `Topic.request(data, options)`

Asks on this topic.

| Parameter | Type | Meaning |
|---|---|---|
| `data` | `T` |  |
| `[options]` | `RequestOptions` |  |

Returns `Promise&lt;Message&lt;*&gt;&gt;`.

##### `Topic.stream(options)`

This topic's messages as an async iterator.

| Parameter | Type | Meaning |
|---|---|---|
| `[options]` | `SubscribeOptions` |  |

Returns `AsyncIterable&lt;Message&lt;T&gt;&gt;`.

#### `createEvents(options)`

A new Events with no server: the page and (when given) the tabs.

| Parameter | Type | Meaning |
|---|---|---|
| `[options]` | `EventsOptions` |  |

Returns `Events`.

#### `covers(general, specific)`

Says whether every topic of the specific pattern is a topic of the general one.

| Parameter | Type | Meaning |
|---|---|---|
| `general` | `string` |  |
| `specific` | `string` |  |

Returns `boolean`.

### drishti_subscription.js

#### `SUBSCRIPTION_STATES`

A subscription's states. `coalesced`: live, but the server sends the latest value per key, not every change (a slow client).

#### class `Subscription`

A subscription to a pattern.

##### `new Subscription(events, pattern, fn, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` | the Events it belongs to |
| `pattern` | `string` |  |
| `fn` | `?function(Object): void` |  |
| `o` | `Object` | its options (SubscribeOptions) |

##### `Subscription.latest(key)`

The latest message (of a key, when given; a message's key is what a later one replaces).

| Parameter | Type | Meaning |
|---|---|---|
| `[key]` | `string` |  |

Returns `?Object`.

##### `Subscription.latestAll()`

Every latest message by key, oldest first.

Returns `Object[]`.

##### `Subscription.subscribe(fn)`

A feed: fn hears each message's data (and the message), so drishti-grid's connectLive and drishti-data's liveSource take a subscription as they take any feed.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(*, Object): void` |  |

Returns `function(): void`: stops it.

##### `Subscription.byKind(handlers)`

Handlers by the message's kind ({ rows: fn, resync: fn, ... }; '*' hears the kinds no handler names): each hears the data and the message. With it a subscription is a live-set channel: { subscribe: (h) =&gt; subscription.byKind(h) }.

| Parameter | Type | Meaning |
|---|---|---|
| `handlers` | `Object&lt;string, function(*, Object): void&gt;` |  |

Returns `function(): void`: stops them.

##### `Subscription.toGrid(grid, o)`

Feeds a grid with backpressure: the flow ends in the grid's applyTransactionAsync with at most one batch in flight, everything that arrives meanwhile folded by row id (each message's data: a transaction, every row, or a data-changed notice).

| Parameter | Type | Meaning |
|---|---|---|
| `grid` | `Object` | a drishti-grid Grid or GridModel (anything with applyTransactionAsync) |
| `[o]` | `import('./drishti_flow.js').GridSinkOptions` | getRowId, maxInFlight, highWater, onStats |

Returns `{sink: GridSink, stop: function(): void}`: stop: the grid hears no more.

##### `Subscription.off()`

Ends it: the listeners are stopped, a server is told, iterators end.

Returns `void`.

### drishti_envelope.js

#### class `EventError`

A failure of drishti-events, in words: a code and the detail.

##### `new EventError(code, detail, extra)`

| Parameter | Type | Meaning |
|---|---|---|
| `code` | `string` | 'topic.invalid', 'timeout', 'no.responder', 'forbidden', ... (a server may send codes of its own) |
| `detail` | `string` | what happened, in words |
| `[extra]` | `Object` | more fields kept on the error (retry, status) |

#### class `TimeoutError`

A wait that ran out of time.

##### `new TimeoutError(detail)`

| Parameter | Type | Meaning |
|---|---|---|
| `detail` | `string` |  |

#### class `AbortError`

A wait that was given up (its AbortSignal fired, or the Events was closed).

##### `new AbortError(detail)`

| Parameter | Type | Meaning |
|---|---|---|
| `[detail]` | `string` |  |

#### `MAX_ID_LENGTH`

The longest id the protocol allows.

#### `isMessage(x)`

Says whether a value is a message made by drishti-events (and not a plain payload some other code put on the page's bus).

| Parameter | Type | Meaning |
|---|---|---|
| `x` | `*` |  |

Returns `boolean`.

#### `checkTopic(topic, own)`

Throws when a topic is not one a message may be published on (or, with own, a library's own '$' topic).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `*` |  |
| `[own]` | `boolean` | '$' topics allowed |

Returns `string`: the topic.

#### `checkPattern(pattern)`

Throws when a pattern is not one a listener may name ('$events.*' allowed: the library's own topics).

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `*` |  |

Returns `string`: the pattern.

#### `matches(pattern, topic)`

Says whether a topic matches a pattern (drishti-core's matcher; a library's own '$' topics too).

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `topic` | `string` |  |

Returns `boolean`.

#### `patternsOverlap(a, b)`

Says whether some topic matches both patterns.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `string` |  |
| `b` | `string` |  |

Returns `boolean`.

#### `shape(spec)`

A small shape checker: shape({ symbol: 'string', bid: 'number', note: 'string?', legs: [{ side: 'string' }], at: { x: 'number' } }). Types: string, number, boolean, object, array, any, null; a final "?" makes a field optional; an array of one shape is a list of that shape; an object is a nested shape. Fields not named are allowed.

| Parameter | Type | Meaning |
|---|---|---|
| `spec` | `Object` |  |

Returns `Validator`.

### drishti_timing.js

#### `systemClock(o)`

The page's own clock (or Node's): Date.now, setTimeout, requestAnimationFrame, Math.random and the document's visibility.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{document: Object}` | the document whose visibility counts (default the page's) |

Returns `Clock`.

#### `testClock(o)`

A clock for tests: time moves only when the test says.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{seed: number, start: number}` | seed default 1; start: the clock's first time (default 1,794,000,000,000) |

Returns `TestClock`.

#### `seededRandom(seed)`

A seeded random function (mulberry32): the same seed, the same numbers.

| Parameter | Type | Meaning |
|---|---|---|
| `seed` | `number` |  |

Returns `function(): number`.

#### class `Backoff`

Exponential back-off with full jitter: attempt n waits a random time up to min(max, base * factor^n), never under half the base, and never under a floor a server advised (bye's afterMs, SSE's retry:).

##### `new Backoff(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{baseMs: number, maxMs: number, factor: number, jitter: boolean, random: function(): number}` | baseMs default 500; maxMs default 30,000; factor default 2; jitter default true; random: the clock's |

##### `Backoff.next(floorMs)`

The wait before the next attempt (and the attempt counted).

| Parameter | Type | Meaning |
|---|---|---|
| `[floorMs]` | `number` | a server's advice: wait at least this |

Returns `number`: ms.

##### `Backoff.reset()`

A connection held: the next wait starts small again.

Returns `void`.

#### class `Heartbeat`

A watchdog on the clock: beat() on every sign of life; when none comes for timeoutMs, onTimeout runs (once until the next beat).

##### `new Heartbeat(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{timeoutMs: number, onTimeout: function(): void, clock: Clock}` | timeoutMs 0: no watch |

##### `Heartbeat.beat()`

A sign of life: the watch starts again.

Returns `void`.

##### `Heartbeat.setTimeoutMs(ms)`

Watches with a new timeout (a server's figure from its welcome).

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `number` |  |

Returns `void`.

##### `Heartbeat.stop()`

Stops watching.

Returns `void`.

### drishti_connection.js

#### `CONNECTION_STATES`

The connection's states.

#### `SECRET_PARAMS`

Query parameters an address may not carry: a secret travels in auth or headers, never in an address.

#### class `Connection`

The connection to a server: the 'server' scope of an Events.

##### `new Connection(events, address, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` | the Events it serves |
| `address` | `(string\|function(): string\|Object)` | the server's address, a function asked at every connect, or a provider with transport(context) (the mock server) |
| `[o]` | `ConnectOptions` |  |

##### `Connection.subscribe(sub)`

Holds a subscription at the server ('sub' now when open, and after every reconnect).

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `Object` | a Subscription |

Returns `boolean`: true: it waits for the server's answer.

##### `Connection.unsubscribe(sub)`

Gives a subscription back.

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `Object` |  |

Returns `void`.

##### `Connection.pending(sub)`

Whether a subscription still waits for the server.

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `Object` |  |

Returns `boolean`.

##### `Connection.publish(m, o)`

Publishes a message to the server: sent now, or held (in order) until the connection opens; resolves when acknowledged.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` | the message |
| `o` | `Object` | the publish's options |

Returns `Promise&lt;{acked: boolean}&gt;`.

##### `Connection.request(m, o)`

Sends a request and waits for its answer (res); the Events times it out. Aborting tells the server (cancel).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` | the message |
| `o` | `{timeoutMs: number, signal: AbortSignal}` |  |

Returns `Promise&lt;Object&gt;`: the answer, a message.

##### `Connection.flush()`

Sends what waits now (it is sent on its own when the connection opens).

Returns `Promise&lt;number&gt;`: how many were sent.

##### `Connection.clearOutbox()`

Empties the queue: what waits is not sent (each publish rejects).

Returns `Promise&lt;number&gt;`: how many were dropped.

##### `Connection.signOut()`

The person signs out: the queue emptied, the stream positions forgotten.

Returns `Promise&lt;void&gt;`.

##### `Connection.reconnect()`

Opens again now (a person pressed Reconnect; also after close or refused).

Returns `void`.

##### `Connection.close()`

Closes and stops trying (a WebSocket says bye first).

Returns `void`.

##### `Connection.destroy()`

Closes, rejects what waits and forgets the page's listeners.

Returns `void`.

##### `Connection.metrics()`

The connection's figures.

Returns `Object`.

#### `checkAddress(url)`

Throws when an address names a secret in its query (a token, a key, a password...), and says how to send it instead.

| Parameter | Type | Meaning |
|---|---|---|
| `url` | `string` |  |

Returns `string`: the address.

#### `base64url(text)`

A token as base64url (a WebSocket sub-protocol's characters).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string`.

### drishti_protocol.js

#### `PROTOCOL_VERSION`

The protocol's version.

#### `SUBPROTOCOL`

The WebSocket sub-protocol of version 1 (a host that needs its own name gives the option subprotocol).

#### `CLIENT_FRAMES`

The frames a client sends.

#### `SERVER_FRAMES`

The frames a server sends.

#### `ERROR_CODES`

The protocol's own error codes (a server may send any other code of its own).

#### `CLOSE_CODES`

WebSocket close codes: 4400 a bad frame, 4401 not authenticated, 4403 forbidden, 4408 no hello in time, 4429 too fast, 4500 the server's fault.

#### `encodeFrames(frames)`

One frame or a batch, as the text a transport sends.

| Parameter | Type | Meaning |
|---|---|---|
| `frames` | `Object[]` |  |

Returns `string`.

#### `decodeFrames(text, o)`

Reads a transport message: its frames, or why it was dropped (too-large, not-json, not-a-frame). A frame of an unknown type is kept with unknown: true (to be counted and ignored).

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[o]` | `{maxBytes: number}` | maxBytes default 1 MB |

Returns `{frames: Object[], bytes: number, error: ?string}`.

#### `checkFrame(f)`

Checks a server's frame before use: true, or what is wrong in words.

| Parameter | Type | Meaning |
|---|---|---|
| `f` | `Object` |  |

Returns `(true\|string)`.

#### `hlcWall(hlc)`

The wall-clock part of a server's hybrid logical clock value, in ms since 1970, or null when it cannot be read. Read: a number (ms), a string of digits with an optional counter and node after it ('1794000000123', '1794000000123-0004', '1794000000123:4:node-a'), or an ISO 8601 date-time ('2026-11-28T10:15:00.123Z', with an optional counter after a '#').

| Parameter | Type | Meaning |
|---|---|---|
| `hlc` | `(string\|number\|undefined\|null)` |  |

Returns `?number`.

#### `hlcCounter(hlc)`

The logical counter of an hlc (the decimal digits after the wall clock), or 0 when there is none.

| Parameter | Type | Meaning |
|---|---|---|
| `hlc` | `(string\|number\|undefined\|null)` |  |

Returns `number`.

#### `compareHlc(a, b)`

Orders two hlc values: negative when a is earlier, 0 when equal, positive when later (wall clock first, then counter). A value that cannot be read orders before one that can.

| Parameter | Type | Meaning |
|---|---|---|
| `a` | `(string\|number)` |  |
| `b` | `(string\|number)` |  |

Returns `number`.

#### `latencyFrom(msg, offset)`

How long a message took from the server's clock to this page's: receivedAt minus the wall part of its hlc (its time when it has no hlc), in ms, never negative. With `offset` (the heartbeat's estimate of the server's clock minus this page's, metrics().server.offset) the page's clock is corrected first. Null when the message carries neither.

| Parameter | Type | Meaning |
|---|---|---|
| `msg` | `Object` | a Message |
| `[offset]` | `number` | ms the server's clock is ahead of this page's (default 0) |

Returns `?number`.

### drishti_sequence.js

#### `SEQUENCE_LIMITS`

The bounds of section 3.8.

#### class `Sequencer`

Orders, deduplicates and repairs the messages of numbered streams.

##### `new Sequencer(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `SequencerOptions` |  |

##### `Sequencer.accept(m)`

Takes one message from the server and says what may be delivered now, in order. A message held for a gap is delivered later through onRelease. A message with no seq is delivered unless its id was seen lately.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` | the message (id, stream, seq ...) |

Returns `Object[]`: the messages to deliver now (possibly none).

##### `Sequencer.serverGap(g)`

A `gap` frame of the server: it did not send this range (a slow client, a trimmed log). A recoverable one is asked for again; one that is not is declared lost, and what follows is delivered.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `{stream: string, from: number, to: number, recoverable: boolean}` |  |

Returns `Object[]`: messages to deliver now.

##### `Sequencer.positions()`

Where each stream was: the `after` of a `sub` after a reconnect.

Returns `Object&lt;string, {epoch: ?string, seq: number, token: (string\|undefined)}&gt;`: token: the server's resume token for the position, when it gave one and nothing newer has been heard since.

##### `Sequencer.resumed(streams, recovered)`

The server's answer to a `sub` (`subd`): the streams as they stand now, and whether everything after `after` will follow. A new epoch, or recovered false, starts the stream again from the server's position and asks for a resync.

| Parameter | Type | Meaning |
|---|---|---|
| `streams` | `Object&lt;string, {epoch: string, seq: number}&gt;` |  |
| `recovered` | `boolean` |  |

Returns `string[]`: the streams that must resync.

##### `Sequencer.seed(positions)`

Takes positions heard elsewhere (the tabs of a shared hub that took over): a stream not yet known here resumes after them.

| Parameter | Type | Meaning |
|---|---|---|
| `positions` | `Object&lt;string, {epoch: ?string, seq: number}&gt;` |  |

Returns `number`: how many streams were taken.

##### `Sequencer.forgetStream(name)`

Forgets one stream (the server no longer knows it: a restart that lost the log); its next message starts it again.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `void`.

##### `Sequencer.reset()`

Forgets the numbering (a new session with no resume): positions are empty, held messages are dropped.

Returns `void`.

##### `Sequencer.watch(stream, staleMs)`

Says (onStale, once) when a stream is quiet for longer than it should be, and (onFresh) when it speaks again.

| Parameter | Type | Meaning |
|---|---|---|
| `stream` | `string` |  |
| `staleMs` | `number` | 0 or less: not watched |

Returns `function(): void`: stops watching.

##### `Sequencer.isStale(stream)`

Whether a watched stream is stale now.

| Parameter | Type | Meaning |
|---|---|---|
| `stream` | `string` |  |

Returns `boolean`.

##### `Sequencer.held()`

How many messages wait for a gap, over every stream.

Returns `number`.

### drishti_transport-sse.js

#### `parseSse(text)`

Reads Server-Sent Events from text: the whole events and what is left for the next chunk.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `{events: SseEvent[], rest: string}`.

#### `readSse(response, o)`

The events of a fetch answer that streams Server-Sent Events, as an async iterator (ends with the answer, or when the signal fires).

| Parameter | Type | Meaning |
|---|---|---|
| `response` | `Response` |  |
| `[o]` | `{signal: AbortSignal}` |  |

Returns `AsyncIterable&lt;SseEvent&gt;`.

### drishti_flow.js

#### `OVERFLOW_RULES`

The overflow rules of a buffer.

#### `HIDDEN_DELIVERY_MS`

How long a hidden page waits between deliveries (it has no animation frames).

#### class `Conflater`

The latest value by key: push messages, take what is held in arrival order (a later message with a held key takes the earlier one's place, or is merged into it). Bounded: past max the overflow rule applies.

##### `new Conflater(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{key: (string\|function(Object): ?string), merge: function(Object, Object): Object, max: number, overflow: string, onDrop: function(Object, string): void}` | key: a field of the message ('key', 'topic'), else of its data, or a function (null: not conflated); default the message's key. max default 10,000; overflow default 'conflate' (a message whose key is held replaces it, else the oldest goes); onDrop hears each dropped message and its reason (conflated, overflow) |

##### `Conflater.push(m)`

Adds a message (it may replace a held one with its key, or be dropped by the overflow rule).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |

Returns `boolean`: false: the message was refused (overflow 'error' or 'drop-newest').

##### `Conflater.take()`

Takes everything held, in arrival order.

Returns `Object[]`.

##### `Conflater.clear()`

Forgets everything held.

Returns `void`.

#### class `GridSink`

A grid fed with backpressure: at most maxInFlight batches in the grid, everything arriving meanwhile folded by row id. A message's data is {type: 'transaction', add, update, remove}, {type: 'rows', rows} or {type: 'dataChanged', ...}.

##### `new GridSink(target, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `target` | `{applyTransactionAsync: function(Object): Promise, setRows: function(Object[]): void, dataChanged: function(Object): void}` | a drishti-grid Grid or GridModel (or anything with those methods) |
| `[o]` | `GridSinkOptions` |  |

##### `GridSink.push(msg)`

One message's data: a transaction, every row, or a data-changed notice.

| Parameter | Type | Meaning |
|---|---|---|
| `msg` | `Object` |  |

Returns `void`.

##### `GridSink.drained()`

Resolves when everything received has reached the grid.

Returns `Promise&lt;void&gt;`.

### drishti_outbox.js

#### `OUTBOX_DEFAULTS`

The queue's bounds by default.

#### class `Outbox`

The publishes not yet acknowledged, in the order they were made.

##### `new Outbox(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{clock: Object, options: OutboxOptions, namespace: string, env: Object, onDrop: function(Object, string, string): void}` |  |

##### `Outbox.has(id)`

Whether a message waits.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `boolean`.

##### `Outbox.add(frame, o)`

Holds a publish (refused in words past a bound, unless the oldest may go).

| Parameter | Type | Meaning |
|---|---|---|
| `frame` | `Object` | the pub frame |
| `o` | `{persist: boolean, ttlMs: number, ack: boolean, resolve: Function, reject: Function}` |  |

Returns `Object`: the entry.

##### `Outbox.takeUnsent()`

What waits to be sent, in order (expired messages dropped first); each is marked sent.

Returns `Object[]`: the entries.

##### `Outbox.resend()`

After a reconnect every message not acknowledged is to be sent again.

Returns `number`: how many were sent before.

##### `Outbox.done(id, acked)`

A message was sent and wants no acknowledgement, or it was acknowledged: it leaves the queue (and the disk).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `acked` | `boolean` |  |

Returns `boolean`: whether it was waiting.

##### `Outbox.remove(id, err, reason)`

A message is given up (refused, dropped, aborted, expired): it leaves the queue and its publish is rejected.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `err` | `Error` |  |
| `[reason]` | `string` | counted as a drop with this reason |

Returns `boolean`.

##### `Outbox.sweep()`

Drops what is older than its age or ttl.

Returns `number`: how many.

##### `Outbox.wantsRestore()`

Whether the connection's first opening takes back what an earlier page left (once).

Returns `boolean`.

##### `Outbox.restore(send, holdMs)`

What an earlier page left on disk, taken back (under a Web Lock, so one tab at a time): those messages are sent with the rest. The lock is held until they are acknowledged (or for at most holdMs).

| Parameter | Type | Meaning |
|---|---|---|
| `send` | `function(): void` | called when the restored messages are in the queue |
| `[holdMs=10000]` | `number` |  |

Returns `Promise&lt;number&gt;`: how many were restored.

##### `Outbox.clear()`

Empties the queue (and the disk): every waiting publish is rejected.

Returns `Promise&lt;number&gt;`: how many were dropped.

##### `Outbox.metrics()`

The queue's figures.

Returns `{count: number, bytes: number, unsent: number, persisted: boolean, oldestMs: ?number}`.

##### `Outbox.destroy(err)`

Stops the expiry timer and rejects what waits (the connection is destroyed); the disk keeps persisted messages for the next page.

| Parameter | Type | Meaning |
|---|---|---|
| `err` | `Error` |  |

Returns `void`.

#### `memoryStore()`

A store in memory, with the calls of the IndexedDB one (tests; a page that wants none on disk). Kept across connections it stands for a reload.

Returns `OutboxStore`.

#### `indexedDbStore(o)`

The IndexedDB store of an application (and a signed-in person: the namespace), or null where there is no IndexedDB.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{namespace: string, indexedDB: Object}` | namespace: part of the database's name; indexedDB: a stand-in |

Returns `?OutboxStore`.

### drishti_tabs.js

#### `TABS_VERSION`

The version of the tab frames.

#### class `TabsScope`

The 'tabs' scope of an Events: an adapter over one BroadcastChannel, opened when first used.

##### `new TabsScope(events, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` | the Events it serves |
| `[o]` | `{namespace: string, env: Object}` |  |

##### `TabsScope.publish(m)`

Sends a message to the other tabs.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |

Returns `Promise&lt;{acked: boolean}&gt;`.

##### `TabsScope.request(m, o)`

Asks the other tabs; the first answer wins (the Events times it out). Aborting tells the tab that works on it.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |
| `o` | `{signal: AbortSignal}` |  |

Returns `Promise&lt;Object&gt;`.

##### `TabsScope.subscribe()`

Listening needs the channel open; nothing is asked of anyone.

Returns `boolean`: false: active at once.

##### `TabsScope.unsubscribe()`

Nothing to give back.

Returns `void`.

##### `TabsScope.reply(pattern, fn)`

Answers requests from the other tabs.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `fn` | `function(Object): *` |  |

Returns `function(): void`.

##### `TabsScope.signOut()`

Tells the other tabs the person signed out (each empties its queue and forgets its stream positions).

Returns `Promise&lt;void&gt;`.

##### `TabsScope.metrics()`

The scope's figures.

Returns `Object`.

##### `TabsScope.destroy()`

Closes the channel.

Returns `void`.

#### class `Leader`

The leader among the tabs of one namespace: the tab holding a Web Lock. When it closes, the next tab waiting takes over.

##### `new Leader(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{name: string, env: Object, onLead: function(): void}` |  |

##### `Leader.start()`

Waits for the lock; onLead runs when this tab leads (held until stop()).

Returns `void`.

##### `Leader.stop()`

Gives the lock back (the next tab leads).

Returns `void`.

### drishti_shared-hub.js

#### `HUB_TIMING`

How often a tab tells the hub it is alive, and how long the hub waits before it forgets a silent tab.

#### class `HubHost`

The hub: one Connection serving many tabs (in a SharedWorker or the leader tab).

##### `new HubHost(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `{address: *, options: Object, clock: Object, env: Object, id: string, post: function(string, Object): void, auth: function(Object): Promise&lt;Object&gt;}` | post(clientId, frame) sends to a tab; auth (optional) answers auth in place |

##### `HubHost.frame(cid, f)`

A frame from a tab.

| Parameter | Type | Meaning |
|---|---|---|
| `cid` | `string` | the tab |
| `f` | `Object` |  |

Returns `void`.

##### `HubHost.destroy()`

Closes the connection; the tabs are told.

Returns `void`.

#### class `HubClient`

A tab's side of the shared hub: the 'server' scope of its Events.

##### `new HubClient(events, link, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` | the tab's Events |
| `link` | `{post: function(Object): void, listen: function(function(Object): void): void, close: function(): void}` |  |
| `o` | `{mode: string, auth: Function, headers: *, clock: Object}` |  |

##### `HubClient.subscribe(sub)`

Holds a subscription at the hub.

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `Object` |  |

Returns `boolean`: true: it waits for the hub's answer.

##### `HubClient.unsubscribe(sub)`

Gives a subscription back.

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `Object` |  |

Returns `void`.

##### `HubClient.pending(sub)`

Whether a subscription still waits for the hub.

| Parameter | Type | Meaning |
|---|---|---|
| `sub` | `Object` |  |

Returns `boolean`.

##### `HubClient.publish(m, o)`

Publishes through the hub; resolves when the server acknowledges. Kept until then, and sent again (same id) if the hub changes.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |
| `o` | `Object` |  |

Returns `Promise&lt;{acked: boolean}&gt;`.

##### `HubClient.request(m, o)`

Asks the server through the hub. Aborting tells the hub (which tells the server).

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |
| `o` | `{timeoutMs: number, signal: AbortSignal}` |  |

Returns `Promise&lt;Object&gt;`.

##### `HubClient.flush()`

Sends what waits at the hub now.

Returns `Promise&lt;number&gt;`.

##### `HubClient.clearOutbox()`

Empties the hub's queue.

Returns `Promise&lt;number&gt;`.

##### `HubClient.signOut()`

The person signs out: the hub's queue and positions are forgotten, and so are this tab's.

Returns `Promise&lt;void&gt;`.

##### `HubClient.reconnect()`

Opens the shared connection again now.

Returns `void`.

##### `HubClient.close()`

Closes the shared connection (for every tab).

Returns `void`.

##### `HubClient.metrics()`

The figures: the hub's (as last heard) and this tab's.

Returns `Object`.

##### `HubClient.destroy()`

Leaves the hub.

Returns `void`.

#### `serveSharedWorker(scope, o)`

Serves the shared hub inside a SharedWorker: every tab's port joins the one HubHost of this worker (the worker's name carries the namespace and the address).

| Parameter | Type | Meaning |
|---|---|---|
| `scope` | `Object` | the worker's global (self) |
| `[o]` | `{clock: Object, env: Object}` |  |

Returns `{host: function(): ?HubHost}`.

#### `workerAddress(o)`

The address of the hub's worker file: the option, else beside the loaded bundle.

| Parameter | Type | Meaning |
|---|---|---|
| `o` | `Object` |  |

Returns `?string`.

### drishti_metrics.js

#### `BUCKETS`

The upper bounds of the histogram's buckets, in milliseconds: 0.01 ms doubling to about 84 s, then one for the rest.

#### class `Histogram`

A histogram of durations in fixed log-scale buckets.

##### `new Histogram()`

An empty histogram.

##### `Histogram.add(ms)`

Counts one duration.

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `number` |  |

Returns `void`.

##### `Histogram.quantile(p)`

The duration under which this share of the counts falls (a bucket's upper bound; the largest seen for the last bucket).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `number` | 0.5, 0.99 |

Returns `?number`: null when nothing was counted.

##### `Histogram.summary()`

The figures a metrics object shows.

Returns `{count: number, p50: ?number, p99: ?number, max: ?number}`.

#### class `Rate`

Counts per second over the last one and ten seconds (ten one-second slots).

##### `new Rate(clock)`

| Parameter | Type | Meaning |
|---|---|---|
| `clock` | `{now: function(): number}` |  |

##### `Rate.add(n)`

Counts n now.

| Parameter | Type | Meaning |
|---|---|---|
| `[n=1]` | `number` |  |

Returns `void`.

##### `Rate.summary()`

Per second over the last second (the one before this one) and the last ten.

Returns `{total: number, perSecond1s: number, perSecond10s: number}`.

### drishti_trace.js

#### class `Recorder`

A ring of message headers and what became of each, with the connection's and the subscriptions' changes beside them.

##### `new Recorder(clock, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `clock` | `{now: function(): number}` |  |
| `[o]` | `RecorderOptions` |  |

##### `Recorder.record(m, dir, scope)`

Records a message coming in or going out.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |
| `dir` | `('in'\|'out')` |  |
| `[scope]` | `string` |  |

Returns `?Object`: the entry.

##### `Recorder.delivered(m, pattern, listeners)`

A message was delivered to a subscription's listeners.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `Object` |  |
| `pattern` | `string` |  |
| `listeners` | `number` |  |

Returns `void`.

##### `Recorder.dropped(m, reason, words, pattern)`

A message stopped: the reason in a word and in words.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `?Object` |  |
| `reason` | `string` |  |
| `words` | `string` |  |
| `pattern` | `?string` |  |

Returns `void`.

##### `Recorder.state(d)`

The connection changed state.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `Object` | $events.state's data |

Returns `void`.

##### `Recorder.note(n)`

Something beside the messages: a subscription's change, a gap, a listener's error.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `Object` | with type |

Returns `void`.

##### `Recorder.find(q)`

The entries matching a filter, newest last.

| Parameter | Type | Meaning |
|---|---|---|
| `[q]` | `{topic: string, key: string, id: string, since: number, dir: string}` | topic may be a pattern |

Returns `Object[]`.

##### `Recorder.clear()`

Forgets everything recorded.

Returns `void`.

##### `Recorder.metrics()`

The recorder's figures.

Returns `{headers: number, max: number, payloads: boolean}`.

#### `explainWhy(events, q)`

Why a message did or did not reach the page's listeners: the steps in words, the first that failed marked.

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` | the Events |
| `q` | `{topic: string, key: string, id: string, since: number}` |  |

Returns `import('../../drishti-core/src/drishti_explain.js').ExplainResult`: with failed: the first step that failed (or null) and steps' ok.

### drishti_status.js

#### `ANNOUNCE_EVERY_MS`

How often the badge may speak, in milliseconds.

#### `NOTE_SHOWN_MS`

How long the badge keeps "Gap healed at ..." and "Caught up at ..." on show, in milliseconds.

#### `timeWords(at)`

A server position (an hlc, or a time in ms) as the time of day in UTC: '10:15:00 UTC'. Null when it cannot be read.

| Parameter | Type | Meaning |
|---|---|---|
| `at` | `(string\|number\|undefined\|null)` |  |

Returns `?string`.

#### `healedWords(at, fmt)`

The words for a healed gap: 'Gap healed at 10:15:00 UTC' (no time: 'Gap healed').

| Parameter | Type | Meaning |
|---|---|---|
| `at` | `(string\|number\|undefined\|null)` |  |
| `[fmt]` | `function((string\|number)): ?string` | how a position is written (default timeWords) |

Returns `string`.

#### `caughtUpWords(at, fmt)`

The words for a stream read again from the server's position: 'Caught up at 10:15:00 UTC' (no time: 'Caught up').

| Parameter | Type | Meaning |
|---|---|---|
| `at` | `(string\|number\|undefined\|null)` |  |
| `[fmt]` | `function((string\|number)): ?string` |  |

Returns `string`.

#### `fidelityNotice(reduced, fmt)`

The notice (the shape of drishti-core's notices: {id, text, tone}) for subscriptions that receive reduced detail, or null when none does.

| Parameter | Type | Meaning |
|---|---|---|
| `reduced` | `{count: number, since: ?number}` | how many subscriptions are reduced, and the earliest start the server gave |
| `[fmt]` | `function((string\|number)): ?string` |  |

Returns `?{id: string, text: string, tone: string}`.

#### `badgeView(st, f)`

What the badge shows for a connection and its feeds: the state kit's kind, the words, and the button (pure: the tests read it).

| Parameter | Type | Meaning |
|---|---|---|
| `st` | `{state: string, waitMs: ?number, at: number, reason: ?string, suspended: boolean}` | the last $events.state (at: when) |
| `f` | `{missed: number, waiting: number, now: number, server: boolean, reduced: ({count: number, since: ?number}\|undefined), note: ({text: string}\|undefined)}` | missed: updates lost since the last Refresh; waiting: unsent publishes; reduced: subscriptions on reduced detail; note: words shown for a moment |

Returns `{kind: string, text: string, detail: ?string, fix: ?string, tone: string}`: fix: 'reconnect', 'refresh' or null.

#### `statusBadge(el, events, o)`

Draws the connection's and the feeds' state into an element, and keeps it current.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `events` | `Object` | an Events |
| `[o]` | `{refresh: function(): void, tickMs: number, noteMs: number, onNotice: function(?Object): void}` | refresh: what Refresh does after missed updates (default: forget the count); noteMs: how long 'Gap healed at ...' stays (default NOTE_SHOWN_MS); onNotice: told the fidelityNotice (or null) whenever it changes |

Returns `function(): void`: stops it.

### drishti_index.js

#### `registerMock(address, server, only)`

Registers (or, with null, forgets) the mock server answering an address such as 'mock:' (the mock part calls this).

| Parameter | Type | Meaning |
|---|---|---|
| `address` | `string` |  |
| `server` | `?Object` | a MockServer, or null |
| `[only]` | `Object` | with null: forget the address only while it still names this server |

Returns `void`.

#### `segment(text)`

Encodes any text as one topic segment (drishti-core's segment): 'Bank of Canada' becomes one segment a topic can carry.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `string`.

#### `connect(url, options)`

An Events connected to a server (WebSocket for ws: and wss: addresses, Server-Sent Events otherwise), or, with no address and no configured events endpoint, the page and its tabs only. With share: true (and a namespace) the application's tabs share one connection: a SharedWorker holds it, else the leader tab, else each tab connects for itself. Nothing has to be awaited: subscriptions are sent when the connection opens, publishes wait for it, and every reconnect restores both.

| Parameter | Type | Meaning |
|---|---|---|
| `[url]` | `(string\|function(): string\|Object)` | the server's address, a function asked at every connect, or a provider with transport(context) (the mock server); default the endpoint configure({ endpoints: { events } }) names |
| `[options]` | `(import('./drishti_events-hub.js').EventsOptions\|import('./drishti_connection.js').ConnectOptions)` |  |

Returns `import('./drishti_events-hub.js').Events`.

### drishti_events-worker.js

#### `IN_SHARED_WORKER`

Whether this script runs as a SharedWorker (it has onconnect and no document).

### drishti_mock.js

#### class `MockTabs`

Tabs in one page.

##### `new MockTabs(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{clock: Object, worker: boolean}` | clock: delivery on its timers; worker: false leaves the SharedWorker out (the leader tab is then the hub) |

##### `MockTabs.tab(extra)`

The environment of one more tab: give it to createEvents or connect as env.

| Parameter | Type | Meaning |
|---|---|---|
| `[extra]` | `Object` | more of the environment (a WebSocket stand-in, ...) |

Returns `Object`: env, with close() to close the tab.

##### `MockTabs.workerHost(name)`

The hub a mock SharedWorker holds (tests look inside), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `[name]` | `string` | default the first worker |

Returns `?Object`.

##### `MockTabs.close(env)`

Closes a tab: its channels and ports close, its locks are released (the next tab waiting takes them).

| Parameter | Type | Meaning |
|---|---|---|
| `env` | `Object` | a tab's environment |

Returns `void`.

#### `MOCK_CAN`

What a MockServer offers in its welcome.

#### class `MockServer`

An in-page server that speaks the events protocol, version 1, for tests and demos.

##### `new MockServer(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `MockServerOptions` |  |

##### `MockServer.transport(ctx)`

The transport the client's connection uses (connect(server) calls it for every attempt).

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the connection's transport context (onOpen, onText, onClose) |

Returns `{kind: string, send: function(Object[]): Promise&lt;void&gt;, close: function(number): void, bufferedAmount: function(): number}`.

##### `MockServer.publish(topic, data, o)`

Publishes a message to every connection subscribed to a matching pattern (numbered in its stream, retained, logged).

| Parameter | Type | Meaning |
|---|---|---|
| `topic` | `string` |  |
| `data` | `*` |  |
| `[o]` | `{key: string, kind: string, stream: string, meta: Object, id: string, source: string, retain: boolean}` |  |

Returns `Object`: the msg frame.

##### `MockServer.reply(pattern, fn)`

Answers requests on a topic or pattern.

| Parameter | Type | Meaning |
|---|---|---|
| `pattern` | `string` |  |
| `fn` | `function({topic: string, data: *, id: string, signal: AbortSignal}): *` | what it returns is the answer; what it throws, the error |

Returns `function(): void`: stops answering.

##### `MockServer.every(ms, fn)`

Runs fn every ms on the server's clock (a ticker).

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `number` |  |
| `fn` | `function(): void` |  |

Returns `function(): void`: stops it.

##### `MockServer.drop()`

Drops every connection (as a network would: close 1006).

Returns `void`.

##### `MockServer.partition(ms)`

Drops every connection and refuses new ones for ms.

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `number` |  |

Returns `void`.

##### `MockServer.lose(n)`

The next n messages published are not sent (their numbers are used: the clients see a gap).

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `void`.

##### `MockServer.duplicate(n)`

The next n messages are sent twice.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `void`.

##### `MockServer.delay(ms)`

Every frame, both ways, takes ms (0 to stop).

| Parameter | Type | Meaning |
|---|---|---|
| `ms` | `number` |  |

Returns `void`.

##### `MockServer.reorder(n)`

The next n messages are held and sent in reverse order.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |

Returns `void`.

##### `MockServer.refuse(what, pattern)`

Refuses connections: 'auth' (close 4401: the client asks auth once more), 'forbidden' (4403: it stops), or null to accept again; a pattern for 'subscribe' refuses subscriptions it covers; 'publish' makes the server read only.

| Parameter | Type | Meaning |
|---|---|---|
| `what` | `(?string)` | 'auth', 'forbidden', 'publish', null |
| `[pattern]` | `string` | with 'subscribe': which patterns |

Returns `void`.

##### `MockServer.restart()`

Restarts: a new epoch (the numbering starts again), the log, the retained values and the sessions forgotten, every connection dropped.

Returns `void`.

##### `MockServer.slow(n)`

The next n messages are dropped for every client as a slow client's would be; then a gap frame says so.

| Parameter | Type | Meaning |
|---|---|---|
| `[n=5]` | `number` |  |

Returns `void`.

##### `MockServer.fidelity(mode, pattern)`

Says every subscription that hears `pattern` (default: all) how much detail it now gets: 'full', or 'coalesced' (what a slow client gets). The frame is the protocol's `fidelity`; the mock does not itself reduce what it sends.

| Parameter | Type | Meaning |
|---|---|---|
| `mode` | `string` |  |
| `[pattern]` | `string` |  |

Returns `void`.

##### `MockServer.close()`

Stops every timer and connection; the address is free again.

Returns `void`.

### drishti_inspector.js

#### `INSPECTOR_TABS`

The inspector's tabs.

#### `outcomeOf(e)`

What became of a recorded message, in words.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `Object` | a recorder entry |

Returns `string`.

#### `messageRows(events, f)`

The Messages tab's rows: the recorder's entries, newest first, filtered by a topic pattern ('prices.&gt;') or words in the topic, kind or outcome; and by direction and outcome.

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` |  |
| `[f]` | `{text: string, dir: string, outcome: string, max: number}` | outcome: 'delivered', 'dropped' or 'none' |

Returns `Object[]`.

#### `subscriptionRows(events)`

The Subscriptions tab's rows.

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` |  |

Returns `Object[]`.

#### `queueRows(events)`

The Queue tab's rows: what waits for a server, oldest first.

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` |  |

Returns `Object[]`.

#### `connectionView(events)`

The Connection tab: the states, newest last, and the figures in words.

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` |  |

Returns `{states: Array&lt;{time: string, state: string, reason: string}&gt;, figures: Array&lt;{label: string, value: string}&gt;}`.

#### class `Inspector`

The inspector drawn into an element.

##### `new Inspector(el, events, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | where it is drawn |
| `events` | `Object` | the Events inspected |
| `[o]` | `{refreshMs: number, onClose: function(): void, gridLib: Object}` | gridLib: drishti-grid's API (default: loaded) |

##### `Inspector.show(t)`

Shows a tab.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `string` | one of INSPECTOR_TABS |

Returns `void`.

##### `Inspector.refresh()`

Draws the shown tab from the events' state now.

Returns `void`.

##### `Inspector.open(row)`

Opens one message: its header and, when the recorder keeps payloads, its data (as text).

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `(Object\|number)` | a Messages row, or its index |

Returns `void`.

##### `Inspector.close()`

Closes the inspector (its element is emptied).

Returns `void`.

#### `openInspector(events, el, o)`

Opens the inspector: into an element (a dock's panel, a page's own place), or else a drawer at the page's side. drishti-grid is loaded first.

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` |  |
| `[el]` | `HTMLElement` | where to draw it |
| `[o]` | `{refreshMs: number}` |  |

Returns `Promise&lt;Inspector&gt;`.

#### `inspectorCommand(events)`

A command for drishti-core's command palette: "Open the events inspector".

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` |  |

Returns `{id: string, title: string, run: function(): Promise&lt;Inspector&gt;}`.

### Types of drishti-events

#### `ConnectOptions` : `Object`

The options of connect (with those of an Events: routes, clock, limits, signal, ...).

| Name | Type | Meaning |
|---|---|---|
| `[transport]` | `('websocket'\|'sse'\|'fetch'\|function(Object): Object)` | default by the address: ws: and wss: a WebSocket, else fetch when auth or headers are given, else sse (EventSource); or a function making a transport (a stand-in, the mock server) |
| `[protocol=1]` | `(1\|'raw')` | raw: a server that only sends its own JSON (each value a message by topicOf, seqOf, idOf, keyOf, kindOf) |
| `[auth]` | `function({reason: string, status: number}): Promise&lt;{token: string, expiresAt: number}&gt;` | asked before every connect ('connect'), a minute before the token runs out ('expiring') and once after a refusal ('refused') |
| `[wsAuth='hello']` | `('hello'\|'subprotocol'\|'cookie')` | how a WebSocket carries the token: in the first frame, as a second sub-protocol (bearer.&lt;token, base64url&gt;), or not at all (the site's cookie) |
| `[headers]` | `(Object&lt;string, string&gt;\|function(): Object&lt;string, string&gt;)` | fetch: more headers |
| `[credentials='same-origin']` | `string` | fetch and EventSource ('include': cross-site cookies) |
| `[heartbeatMs]` | `number` | silence allowed before the connection is taken as dead (1.5 times this); default the server's figure from welcome, else 45,000; EventSource cannot see comment lines, so its watch is on only when this is given |
| `[backoff]` | `{baseMs: number, maxMs: number, factor: number, jitter: boolean}` |  |
| `[subprotocol='events.v1']` | `string` | the WebSocket sub-protocol's name |
| `[outbox]` | `import('./drishti_outbox.js').OutboxOptions` | the offline queue (persist, bounds, overflow, store) |
| `[namespace]` | `string` | differs per application and signed-in person: the queue's database and the tabs' channel carry it |
| `[share=false]` | `boolean` | the application's tabs share one connection (a SharedWorker, else the leader tab); needs a namespace |
| `[worker]` | `(string\|boolean)` | the shared hub's worker file (default drishti_events-worker.js beside the bundle; false: no worker) |
| `[idleCloseMs]` | `number` | a page hidden for longer than this gives its connection back and takes it again when shown (off by default); a page put away (pagehide, freeze) always closes cleanly and opens again when shown (pageshow, resume) |
| `[events]` | `string[]` | raw SSE: the event names that carry values (default every name for fetch, message for EventSource) |
| `[topicOf]` | `function(*, Object): string` | raw: the topic of a value (default 'feed') |
| `[seqOf]` | `function(*, Object): number` | raw |
| `[idOf]` | `function(*, Object): string` | raw |
| `[keyOf]` | `function(*, Object): string` | raw |
| `[kindOf]` | `function(*, Object): string` | raw (default the SSE event's name) |
| `[env]` | `{WebSocket: Function, EventSource: Function, fetch: Function, window: Object}` | the browser's classes and window (stand-ins in tests; default the page's) |

#### `Message` : `Object`

A message.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | unique per publisher; made by the publisher |
| `topic` | `string` | 'prices.fx.USDCAD' |
| `data` | `T` | any JSON value |
| `time` | `number` | the publisher's clock, ms since 1970 |
| `source` | `string` | who published: a server's name, 'page', or 'tab:&lt;id&gt;' |
| `[seq]` | `number` | the position in its stream (a server's messages) |
| `[stream]` | `string` | the stream the seq counts in (default: the topic) |
| `[hlc]` | `(string\|number)` | the server's hybrid logical clock value when it published (read it with hlcWall, order with compareHlc) |
| `[key]` | `string` | what a later message replaces (conflation) |
| `[kind]` | `string` | the name of the data's shape ('tick', 'rows') |
| `[re]` | `string` | the id of the request this answers |
| `[meta]` | `Object&lt;string, string&gt;` | headers (a trace id) |
| `scope` | `('page'\|'tabs'\|'server')` | where it came from (added on receipt) |
| `receivedAt` | `number` | this page's clock (added on receipt) |
| `[retained]` | `boolean` | a last value sent on subscribing |
| `[replayed]` | `boolean` | a message sent again after a gap |
| `[invalid]` | `boolean` | it failed its kind's check and was delivered anyway (onInvalid: 'deliver') |

#### `Validator`

A check of a message's data: true, or what is wrong in words.

| Name | Type | Meaning |
|---|---|---|
| `data` | `*` |  |
| `[message]` | `Message&lt;*&gt;` |  |

#### `Receipt` : `Object`

What a publish answers once it is delivered.

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the message's id |
| `topic` | `string` |  |
| `time` | `number` | when it was published |
| `to` | `string[]` | the scopes it went to |
| `acked` | `boolean` | a server acknowledged it (always true for the page and the tabs once sent) |
| `[unrouted]` | `string[]` | scopes routed to that this Events does not have (counted as dropped: unrouted) |

#### `SubscribeOptions` : `Object`

The options of a subscription (section 2.3 of the design).

| Name | Type | Meaning |
|---|---|---|
| `[scope]` | `('page'\|'tabs'\|'server')` | hear only this scope (default: every scope the routes give) |
| `[signal]` | `AbortSignal` | ends it |
| `[where]` | `function(Message&lt;*&gt;): boolean` | false drops the message (recorded as filtered) |
| `[validate]` | `function(*, Message&lt;*&gt;): (boolean\|string)` | one more check of the data (true, or words) |
| `[onInvalid='drop']` | `('drop'\|'deliver')` | a message that fails its check: dropped, or delivered marked invalid |
| `[conflate]` | `({key: (string\|function(Message&lt;*&gt;): string), merge: function(Message&lt;*&gt;, Message&lt;*&gt;): Message&lt;*&gt;}\|boolean)` | keep only the latest message per key until delivery (key: a field of the message, or of its data, or a function; default the message's key); merge combines an older and a newer one |
| `[deliver='now']` | `('now'\|'frame'\|{everyMs: number})` | when to deliver: at once, once per animation frame, at most this often |
| `[batch=false]` | `boolean` | the listener receives an array per delivery |
| `[buffer]` | `{max: number, overflow: ('conflate'\|'drop-oldest'\|'drop-newest'\|'error')}` | the most messages held undelivered (default 10,000, overflow conflate) |
| `[retained=false]` | `boolean` | ask the server for the last value of each matching topic first |
| `[from='resume']` | `('now'\|'resume')` | after a reconnect: nothing missed, or what was missed |
| `[onGap='replay']` | `('replay'\|'resync'\|'ignore')` | what a gap in a stream does |
| `[staleMs]` | `number` | how long silence is normal |

#### `PublishOptions` : `Object`

The options of a publish.

| Name | Type | Meaning |
|---|---|---|
| `[to]` | `(string\|string[])` | the scope or scopes (default: the routes) |
| `[key]` | `string` | what a later message replaces |
| `[kind]` | `string` | the name of the data's shape |
| `[meta]` | `Object&lt;string, string&gt;` | headers |
| `[ack]` | `boolean` | wait for a server's acknowledgement (default true to a server) |
| `[queue='memory']` | `('memory'\|'persist'\|boolean)` | while not connected: held in memory, kept on disk, or false: fail at once |
| `[ttlMs]` | `number` | dropped from the queue when older |
| `[signal]` | `AbortSignal` |  |

#### `RequestOptions` : `Object`

The options of a request.

| Name | Type | Meaning |
|---|---|---|
| `[timeoutMs=10000]` | `number` |  |
| `[signal]` | `AbortSignal` | aborting tells the server (cancel) |
| `[to]` | `(string\|string[])` | the scope (default: the routes) |
| `[kind]` | `string` |  |
| `[meta]` | `Object&lt;string, string&gt;` |  |

#### `EventsOptions` : `Object`

The options of an Events.

| Name | Type | Meaning |
|---|---|---|
| `[routes]` | `Object&lt;string, (string\|string[])&gt;` | pattern to scope or scopes ('ui.&gt;': 'page', '&gt;': 'server'); the most specific pattern wins; a topic no route matches takes the default (with a server: 'ui.&gt;' the page, everything else the server; without one: the page) |
| `[clock]` | `Clock` | every timer, time and random number (testClock() in tests) |
| `[bus]` | `EventBus` | the page's bus (default drishti-core's shared bus) |
| `[source='page']` | `string` | the source named on this page's messages |
| `[limits]` | `Object&lt;string, number&gt;` | the ceilings (DEFAULT_LIMITS) |
| `[signal]` | `AbortSignal` | ends the whole Events (a component's life) |
| `[namespace]` | `string` | differs per application and signed-in person: the tabs' channel, the shared hub and the queue's database carry it, so a second person on the same origin shares nothing |
| `[tabs=true]` | `boolean` | false: no 'tabs' scope (it is there wherever the browser has a BroadcastChannel) |
| `[env]` | `Object` | stand-ins for the browser's classes (BroadcastChannel, SharedWorker, locks, WebSocket, ...) in tests |
| `[onError]` | `function(Error, Object): void` | also told of every error published on $events.error |
| `[recorder]` | `(import('./drishti_trace.js').RecorderOptions\|boolean)` | the recorder behind explain and the inspector (false: off) |
| `[onMetrics]` | `function(Object): void` | given events.metrics() once a second (a host's own telemetry) |

#### `GridSinkOptions` : `Object`

The options of a grid sink.

| Name | Type | Meaning |
|---|---|---|
| `[getRowId]` | `function(Object): string` | default row.id |
| `[maxInFlight=1]` | `number` | batches in the grid's applyTransactionAsync at once |
| `[highWater=10000]` | `number` | pending rows past which the sink says it is behind |
| `[onStats]` | `function(Object): void` | the counts after each batch (received, applied, coalesced, batches, maxQueue, behind, pending) |

#### `MockServerOptions` : `Object`

The options of a MockServer.

| Name | Type | Meaning |
|---|---|---|
| `[clock]` | `Object` | its timers (testClock in tests; default the system's) |
| `[address='mock:']` | `string` | connect(address) finds it; null: not registered |
| `[heartbeatMs=15000]` | `number` | said in welcome |
| `[logSize=10000]` | `number` | the messages kept per stream for replay |
| `[dedupeMs=120000]` | `number` | how long a publish's id is remembered |
| `[auth]` | `function(?string): (boolean\|string)` | checks hello's token: true, or why not (closed with 4401) |
| `[can]` | `string[]` | what welcome offers (default MOCK_CAN) |
| `[name='mock']` | `string` | the source named on its messages |

#### `OutboxStore` : `Object`

Where persisted publishes rest: IndexedDB, or a stand-in with the same calls.

| Name | Type | Meaning |
|---|---|---|
| `kind` | `string` | 'indexeddb' or 'memory' |
| `put` | `function(Object): Promise&lt;void&gt;` |  |
| `delete` | `function(string): Promise&lt;void&gt;` |  |
| `all` | `function(): Promise&lt;Object[]&gt;` |  |
| `clear` | `function(): Promise&lt;void&gt;` |  |

#### `OutboxOptions` : `Object`

The options of the queue (connect's outbox option).

| Name | Type | Meaning |
|---|---|---|
| `[persist=false]` | `boolean` | every publish kept in IndexedDB until acknowledged |
| `[max=1000]` | `number` | messages |
| `[maxBytes=1048576]` | `number` | bytes |
| `[maxAgeMs=86400000]` | `number` | a message older than this is dropped (expired) |
| `[overflow='reject']` | `('reject'\|'drop-oldest')` | past a bound: the publish is refused, or the oldest message goes |
| `[store]` | `OutboxStore` | where persisted messages rest (default IndexedDB; memoryStore() in tests) |
| `[restore]` | `boolean` | take back, when the connection first opens, what an earlier page left on disk (before this page's own publishes); default true when persist is on or a store is given (a page that never persists opens no database) |

#### `RawMapping` : `Object`

How raw mode turns a server's own JSON into messages.

| Name | Type | Meaning |
|---|---|---|
| `[topicOf]` | `function(*, {event: string, id: ?string}): string` | default: one topic, 'feed' |
| `[seqOf]` | `function(*, {event: string, id: ?string}): (number\|undefined)` | default: the value's seq, when a number |
| `[idOf]` | `function(*, {event: string, id: ?string}): (string\|undefined)` | default: the SSE event id, else the value's id |
| `[keyOf]` | `function(*, {event: string, id: ?string}): (string\|undefined)` | default: none |
| `[kindOf]` | `function(*, {event: string, id: ?string}): (string\|undefined)` | default: the SSE event name (other than message) |

#### `SequencerOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `clock` | `import('./drishti_timing.js').Clock` | the one clock (timers and the time of the last message) |
| `[gapWaitMs=2000]` | `number` | how long held messages wait for a replay |
| `[maxHeld=5000]` | `number` | held messages per stream |
| `[maxStreams=5000]` | `number` | streams remembered |
| `[idWindow=2048]` | `number` | ids remembered for messages with no seq |
| `[canReplay=true]` | `boolean` | whether the server offers replay (welcome.can); without it a gap resyncs at once |
| `[onReplay]` | `function({stream: string, epoch: ?string, from: number, to: number}): void` | asks the server to send a range again |
| `[onGap]` | `function({stream: string, from: number, to: number, recoverable: boolean}): void` | a range that will not arrive |
| `[onResync]` | `function({stream: string, reason: string, at: (string\|number\|undefined)}): void` | the stream's state must be asked for again (at: the server's position in its own clock, when its subd gave one) |
| `[onHealed]` | `function({stream: string, from: number, to: number, at: (string\|number\|undefined)}): void` | a range that was missing has arrived and the stream is whole again (at: the hlc, else the time, of the last message that closed it) |
| `[onRelease]` | `function(Object[]): void` | messages released later than the call that held them (a replay arrived, or the wait ended) |
| `[onStale]` | `function({stream: string, quietMs: number}): void` | a watched stream was quiet for too long |
| `[onFresh]` | `function(): void` | a stale stream spoke again |

#### `Clock` : `Object`

The clock every part of the library reads.

| Name | Type | Meaning |
|---|---|---|
| `now` | `function(): number` | ms since 1970 |
| `setTimeout` | `function(Function, number): *` |  |
| `clearTimeout` | `function(*): void` |  |
| `requestFrame` | `function(Function): *` | the next animation frame (a timer of 16 ms where the page has none) |
| `cancelFrame` | `function(*): void` |  |
| `random` | `function(): number` | a number in [0, 1) |
| `hidden` | `function(): boolean` | whether the page is hidden (no animation frames come then) |

#### `TestClock` : `Object`

A clock a test moves by hand.

| Name | Type | Meaning |
|---|---|---|
| `now` | `function(): number` |  |
| `setTimeout` | `function(Function, number): number` |  |
| `clearTimeout` | `function(*): void` |  |
| `requestFrame` | `function(Function): number` |  |
| `cancelFrame` | `function(*): void` |  |
| `random` | `function(): number` | seeded |
| `hidden` | `function(): boolean` |  |
| `tick` | `function(number): number` | moves time on by ms, running every timer that falls due (in time order, timers set on the way included); answers how many ran |
| `frame` | `function(): number` | runs the animation frames asked for so far (time does not move); answers how many ran |
| `runAll` | `function(number): number` | runs timers until none is left (at most `limit`, default 100,000, so a timer that sets itself again cannot hang a test); answers how many ran |
| `setHidden` | `function(boolean): void` | hides or shows the page (a hidden page gets no frames) |
| `pending` | `function(): number` | how many timers wait |

#### `RecorderOptions` : `Object`

The options of the recorder.

| Name | Type | Meaning |
|---|---|---|
| `[max=5000]` | `number` | the headers kept |
| `[payloads=false]` | `boolean` | keep each message's data too (for the inspector; a developer's choice) |

#### `SseEvent` : `Object`

An SSE event.

| Name | Type | Meaning |
|---|---|---|
| `event` | `string` | its name (default message) |
| `data` | `string` | its data lines joined by new lines |
| `id` | `?string` | its id (the cursor) |
| `comment` | `boolean` | a comment line alone (a sign of life) |
| `retry` | `(number\|undefined)` | the server's advice on how long to wait before reconnecting, ms |

#### `TransportContext` : `Object`

What a transport is given (the connection makes it for each attempt).

| Name | Type | Meaning |
|---|---|---|
| `url` | `string` | the address (for SSE in protocol 1, the events address: /stream and /send are under it) |
| `protocol` | `(1\|'raw')` |  |
| `env` | `{WebSocket: Function, EventSource: Function, fetch: Function}` | the browser's classes (stand-ins in tests) |
| `headers` | `Object&lt;string, string&gt;` | fetch: the request's headers (the token's included) |
| `credentials` | `string` | fetch: 'same-origin' by default |
| `protocols` | `string[]` | WebSocket: the sub-protocols |
| `lastEventId` | `?string` | SSE: the last cursor heard |
| `hello` | `Object` | SSE (protocol 1): the hello frame |
| `subs` | `Object[]` | SSE (protocol 1): the sub frames of the subscriptions held |
| `events` | `string[]` | raw SSE: the event names that carry messages |
| `session` | `function(): ?string` | the session the server named (for /send) |
| `onOpen` | `function(): void` |  |
| `onText` | `function(string, {event: string, id: ?string}): void` | a transport message |
| `onComment` | `function(): void` | an SSE comment line (a heartbeat) |
| `onRetry` | `function(number): void` | SSE's retry: field |
| `onBinary` | `function(): void` | a binary frame (dropped) |
| `onClose` | `function({code: number, status: number, reason: string}): void` | the transport ended (once) |

#### `Transport` : `Object`

A transport: sends frames, closes.

| Name | Type | Meaning |
|---|---|---|
| `kind` | `string` | 'websocket', 'sse' or 'fetch' |
| `send` | `function(Object[]): Promise&lt;void&gt;` |  |
| `close` | `function(number): void` |  |
| `bufferedAmount` | `function(): number` | bytes the transport has not sent yet |

## drishti-views

Bundle `elements/drishti-views/drishti_views.js`, global `Drishti.elements.views`; requires drishti-core.

### drishti_views-schema.js

#### `CONTRACT` : `string`

The contract the schema describes, major.minor.

#### `SCHEMA_SHA256` : `string`

SHA-256 of the copy this form was made from (the pin).

### drishti_views-validate.js

#### `LIMITS`

The bounds a view is held to whatever its schema says: panels, strip cells, nesting of tabs inside tabs.

#### `FORBIDDEN_KEYS`

Keys no object of a view or a frame may carry: they would reach an object's prototype.

#### `validate(value, o)`

Validates a ViewModel (or, with as: 'frame', a frame of its live stream) against the specification: {ok, issues}. ok is false when any issue is an error. Fast enough to run on every load of a view; never run per patch.

| Parameter | Type | Meaning |
|---|---|---|
| `value` | `*` | the parsed JSON |
| `[o]` | `ValidateOptions` |  |

Returns `{ok: boolean, issues: ViewIssue[]}`.

```js
validate(vm).issues.forEach((i) => console.warn(formatIssue(i)))
```

#### `formatIssue(issue)`

One issue as a line: its path, what is wrong and what to write instead.

| Parameter | Type | Meaning |
|---|---|---|
| `issue` | `ViewIssue` |  |

Returns `string`.

### drishti_views-cells.js

#### `MESSAGES`

The painter's own words; a host's options.messages replaces any of them ({name} is filled in as text).

#### `TONES`

The tones of the specification; a word outside it is drawn untoned.

#### `toneClass(tone)`

The class of a tone, or '' for a word the specification does not name.

| Parameter | Type | Meaning |
|---|---|---|
| `tone` | `*` |  |

Returns `string`.

#### `say(messages, key, vars)`

The words for a message name, with {name} filled in from vars.

| Parameter | Type | Meaning |
|---|---|---|
| `messages` | `Object&lt;string, string&gt;` | the host's messages over MESSAGES |
| `key` | `string` |  |
| `[vars]` | `Object&lt;string, *&gt;` |  |

Returns `string`.

#### `drawCell(ctx, cell, tag)`

Draws a Cell: its text as the producer wrote it (a dash when it has none), its tone, emphasis and link; a masked Cell (contract 1.3) is the mask chip, whose label says why when the view's maskReasons name its reason. The label is not drawn here: a strip or a list of fields places it.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context |
| `cell` | `Object` | the specification's Cell |
| `[tag='span']` | `string` |  |

Returns `HTMLElement`.

#### `cellMask(cell)`

The mask of a Cell (contract 1.3 Cell.masked: {"$masked": true, "reason"?}), or null for a Cell the reader may see.

| Parameter | Type | Meaning |
|---|---|---|
| `cell` | `*` |  |

Returns `?Object`.

#### `linkTo(ctx, link, content, label)`

Draws a Link around a node: an address when the host's links.href answers one (a click still raises the cancelable link event), otherwise a button that asks the host (handle.open). A link is never followed by the painter on its own.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context (doc, open) |
| `link` | `Object` | the specification's Link ({kind, id, mnemonic}) |
| `content` | `(Node\|string)` |  |
| `[label]` | `string` | the accessible name when the content is not words |

Returns `HTMLElement`.

#### `iconInto(ctx, el, name)`

An icon (contract 1.5: an icon name on a panel, action, tab or alert) put in an element, aria-hidden: the text beside it names the thing. The set is the icons part's (the one icon library), loaded the first time a view has an icon; a name it does not have draws none.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context |
| `el` | `HTMLElement` |  |
| `name` | `*` |  |

Returns `void`.

#### `safeHref(u)`

An address made safe for an href, or null (javascript:, data: and the like are refused).

| Parameter | Type | Meaning |
|---|---|---|
| `u` | `*` |  |

Returns `?string`.

#### `LAZY_MESSAGES`

The words of the painters that load later (the makers part adds them when it loads); a host's own messages still win.

### drishti_views-panels.js

#### `PANEL_STATES`

The states a panel's frame is drawn in (data-state on the frame).

### drishti_views-layout.js

#### `WIDTHS`

The container widths (px) at which the arrangement changes: at most NARROW is a phone, at most MEDIUM a tablet, from LARGE on the large picture (layout.large) when the view has one.

#### `arrange(vm)`

The arrangement a view's layout asks for, as data: the mode (flow, columns, areas, sections), each area's panels in order, the tabbed and sticky areas, the split, the folds, and each panel's rank in the phone order. Pure: no DOM.

| Parameter | Type | Meaning |
|---|---|---|
| `vm` | `Object` | the ViewModel |

Returns `Object`.

#### `fitMode(width, large)`

The arrangement for a container width: narrow, medium, wide, or large (at least WIDTHS.large, and only with a large picture).

| Parameter | Type | Meaning |
|---|---|---|
| `width` | `number` | the container's width in px |
| `[large]` | `boolean` | whether the view has a large picture |

Returns `string`.

### drishti_views-drawn.js

#### `PRESENTS`

The presentations of a table panel.

#### `drawnCell(ctx, cell, how, where)`

Draws a Cell the way a draw hint asks; a text that does not read is drawn as the plain cell.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context |
| `cell` | `Object` | the specification's Cell |
| `how` | `string` | one of DRAWS |
| `[where='table']` | `string` | table, tile or line (a chip in a line is a dot and its words) |

Returns `HTMLElement`.

#### `DRAWS`

The ways a cell can be drawn.

#### `DRAW_TONES`

The tone words a drawn cell's text may end with.

#### `parseSpark(text)`

A spark cell's numbers (two or more, every word a number), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | "1.2 1.4 1.3" |

Returns `?number[]`.

#### `parseBullet(text)`

A bullet cell's ratio of its limit and its tone, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | "0.94 warn" |

Returns `?{ratio: number, tone: ?string}`.

#### `parseStrip(text)`

A strip cell's marks (each ok, warn, bad, muted or none; 0 reads muted, 1 reads bad), or null.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | "0 0 1 0" or "ok ok warn none" |

Returns `?string[]`.

#### `parseChip(text)`

A chip's (or a toned text's) words and its trailing tone; a text of one tone word is its own words.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | "Breach bad" |

Returns `?{text: string, tone: ?string}`.

#### `stripWords(marks)`

The words a strip says to a screen reader ("3 of 250 bad, 2 warn").

| Parameter | Type | Meaning |
|---|---|---|
| `marks` | `string[]` |  |

Returns `string`.

#### `drawsOf(place, columns)`

A panel's draw hints as column places: {index: how} from {header label: how}.

| Parameter | Type | Meaning |
|---|---|---|
| `place` | `?Object` | the panel's layout.place entry |
| `columns` | `string[]` | the table's header labels |

Returns `Object&lt;number, string&gt;`.

### drishti_views-patch.js

#### `OPS`

The patch ops of contract 1 (rows since 1.1).

#### `conflate(patches)`

The patches of frames, conflated: for each identity (a strip index, a panel id, the provenance) only the newest, placed where it last arrived; deleted and restored are kept and nothing is conflated across them. Patches with no identity are kept as they are.

| Parameter | Type | Meaning |
|---|---|---|
| `patches` | `Object[]` | in arrival order |

Returns `{patches: Object[], conflated: number}`.

### drishti_views-paint.js

#### `SPECS`

The contract majors this painter draws.

#### class `ViewHandle`

A painted view: what paint() answers.

##### `new ViewHandle(el, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the container |
| `[options]` | `PaintOptions` |  |

##### `ViewHandle.load(source)`

Reads and paints a source: a ViewModel, an address, a Response or a promise of one.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `*` |  |

Returns `ViewHandle`.

##### `ViewHandle.update(source)`

A new ViewModel (or address) for the same container.

| Parameter | Type | Meaning |
|---|---|---|
| `source` | `*` |  |

Returns `Promise&lt;ViewHandle&gt;`.

##### `ViewHandle.patch(frame)`

Applies a frame of the live stream ({seq, patches}) or a list of patches, in the next animation frame.

| Parameter | Type | Meaning |
|---|---|---|
| `frame` | `(Object\|Object[])` |  |

Returns `boolean`: false when the frame was dropped (not newer than the last applied).

##### `ViewHandle.panel(id)`

One panel: its frame element, the panel as drawn, and its body.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?{element: HTMLElement, body: HTMLElement, panel: Object, state: string}`.

##### `ViewHandle.on(name, fn)`

Listens to the view's events: ready, error, issues, link*, key*, patch, navigate, pick (a row with a pick: {panel, pick, ev}), dispose (* cancelable). Each is also a DOM event elements-view:&lt;name&gt; on the container.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` | receives {type, detail, preventDefault} |

Returns `function(): void`: stops listening.

##### `ViewHandle.open(link)`

Opens a Link the way a click on it does: the cancelable link event, then the host's resolveView, painted in place.

| Parameter | Type | Meaning |
|---|---|---|
| `link` | `Object` |  |

Returns `boolean`: false when a listener cancelled it.

##### `ViewHandle.back()`

Goes back to the view before the last one opened in place.

Returns `boolean`: whether there was one.

##### `ViewHandle.fire(panel, trigger, mark, values, checked)`

Fires a trigger on a mark of a panel as a click does (a row, a bar, a point, a step, an event, a candle, a figure): the mark's effect list runs in order (set, toggle, clear on the state; notify and host go to the host's hooks), the state goes back to the host's bind, and the panels the changed states' reads name are drawn again from the ViewModel it answers. Triggers run one after the other.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `string` | the panel's id |
| `trigger` | `string` | row-click, bar-click, point-click, submit or cancel (a form panel), or action (a panel's button) |
| `[mark=0]` | `number` | the mark's place, in the order the specification counts them (an action's place in the panel's list) |
| `[values]` | `Object` | a form's submitted values (event.&lt;field&gt; in its effects) |
| `[checked=false]` | `boolean` | the values were checked already (the form drawn by the painter checks them as the reader submits) |

Returns `Promise&lt;{effects: Object[], problems: Object[], state: Object&lt;string, *&gt;}&gt;`: effects as run; problems: RCH-5001 for a panel, trigger or mark the screen does not have (nothing runs).

##### `ViewHandle.change(control, value)`

A control's change (contract 1.2): the control takes the value and its change effects run in order with that value as the event, the state and the control go back to the host's bind, and the panels that read them are drawn again. A control the screen lacks is refused (RCH-5001; nothing runs). The painter's own controls call it when the reader picks a value; a host that draws its own (controls: false) calls it.

| Parameter | Type | Meaning |
|---|---|---|
| `control` | `string` | the control's id |
| `value` | `*` | the new value (a list for a multi-select) |

Returns `Promise&lt;{effects: Object[], problems: Object[], state: Object&lt;string, *&gt;}&gt;`.

##### `ViewHandle.setSelection(id, keys, extra)`

A panel's selected row keys (the painter's `selection` of the panel, in the order shown), reported by its kind; the bulk bar follows.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` | the panel's id |
| `keys` | `Array` |  |
| `[extra]` | `Object` | more words for the select event (the dataset) |

Returns `void`.

##### `ViewHandle.answer(panel, ans, where)`

The answer to a form the host posted (contract 1.5, FormAnswer {outcome, problems?, effects?, notice?, go?}): the problems shown at their fields (or at the form), a refused answer runs nothing; a sent or cancelled one runs its effects (state writes go into the next bind; notify, host, open and close are handed on), shows its notice and follows go through the route hook (the cancelable route event). A host that posts by itself calls this with what the server answered.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `string` | the form panel's id |
| `ans` | `Object` | the FormAnswer |
| `[where]` | `Object` | {panel, trigger, mark} |

Returns `Promise&lt;{effects: Object[], problems: Object[], state: Object&lt;string, *&gt;, outcome: string}&gt;`.

##### `ViewHandle.openOverlay(id)`

Opens an overlay (contract 1.5; the effect {do: open, overlay}): a dialog or a drawer over the view, its panels bound by the host's `options.overlay(id, {state, params})` (panels, or an object with them) or, without it, as the ViewModel holds them. At most two are open: a third closes the top one.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `Promise&lt;boolean&gt;`: whether it is open.

##### `ViewHandle.closeOverlay(id)`

Closes an overlay (the effect {do: close, overlay?}); with none named, the one on top.

| Parameter | Type | Meaning |
|---|---|---|
| `[id]` | `string` |  |

Returns `Promise&lt;boolean&gt;`: whether one was closed.

##### `ViewHandle.controlQuery()`

The control values the reader set as query text (ctl.legs=2&ctl.when=2026-01-01..), for the host's address or its own request.

Returns `string`.

##### `ViewHandle.metrics()`

Paint times and counts: firstPaintMs, readyMs, paints, patches applied, ignored and dropped, lastApplyMs.

Returns `Object&lt;string, number&gt;`.

##### `ViewHandle.dataset(name)`

A dataset of the painted view (contract 1.1): its fields, its rows (held, with rows patches applied) or its source.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?import('./drishti_views-data.js').Dataset`.

##### `ViewHandle.dispose()`

Stops everything, disposes every panel's drawing and empties the container.

Returns `void`.

#### `paint(el, source, options)`

Paints a view into an element (replacing what paint drew there before) and answers its handle.

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the container |
| `source` | `*` | a ViewModel, its address, a Response, or a promise of one |
| `[options]` | `PaintOptions` |  |

Returns `ViewHandle`.

```js
const view = paint(document.getElementById('orders'), '/views/orders.json'); view.ready.then(() => view.patch(frame));
```

### drishti_views-kinds.js

#### `kinds()`

The kinds that have a painter, in the order they were registered.

Returns `string[]`.

### drishti_views-state.js

#### class `StateStore`

The screen's state values as the ViewModel's state[] gave them and as the effects changed them.

##### `new StateStore()`

An empty store (load fills it from the ViewModel's state[]).

##### `StateStore.load(states)`

Takes the ViewModel's state[] (replacing every value: the host's bind is the truth).

| Parameter | Type | Meaning |
|---|---|---|
| `states` | `Object[]` |  |

Returns `void`.

##### `StateStore.get(id)`

A state's value.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `*`: its value (null when empty or unknown).

##### `StateStore.values()`

Every state's value.

Returns `Object&lt;string, *&gt;`: id to value, the empty ones left out.

##### `StateStore.request()`

The state.&lt;id&gt; parameters of the next bind.

Returns `Object&lt;string, ?string&gt;`: without the prefix (an empty value is not carried).

##### `StateStore.readers(ids)`

The panels (and strip or title) that read any of the states, each once.

| Parameter | Type | Meaning |
|---|---|---|
| `ids` | `string[]` |  |

Returns `?string[]`: null when one of them does not say.

##### `StateStore.run(effects, event)`

Runs an effect list on the values, in order. set, toggle and clear change them (a state the ViewModel does not hold is made); notify and host change nothing and are handed back for the host. Answers the effects as run: {do, state, value} for the three, the effect itself for the two. With an event (a submitted form's values, a control's new value), a set that names `event` takes that part of it and a host effect's `withEvent` arguments are filled from it; nothing is evaluated.

| Parameter | Type | Meaning |
|---|---|---|
| `effects` | `Object[]` |  |
| `[event]` | `*` |  |

Returns `{ran: Object[], changed: string[]}`.

#### `clickable(ctx, el, panel, trigger, ix, mark)`

Makes an element fire a mark's trigger when clicked (or Enter or Space on it), when the mark carries effects: the pointer cursor, a place in the tab order, and data-mark (the mark's place). Answers whether the mark carries effects.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context (its fire) |
| `el` | `HTMLElement` |  |
| `panel` | `Object` |  |
| `trigger` | `string` |  |
| `ix` | `number` | the mark's place |
| `mark` | `Object` |  |

Returns `boolean`.

#### `marksOf(panel)`

The marks of a panel in the order the specification counts them: a table's rows (depth first through children), an hbar's bars, a chart's points, steps, events or candles, a line or area chart's x positions, the one mark of a metric, gauge or fields panel. Each mark is {set, on, ev} (the ViewModel's own objects, or the pieces beside x of a line or area chart).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `Object[]`.

#### `effectsOf(mark, trigger)`

The effect list a mark carries for a trigger: its `on` list when it has one, else its `set` map written as set effects.

| Parameter | Type | Meaning |
|---|---|---|
| `mark` | `Object` |  |
| `trigger` | `string` |  |

Returns `Object[]`.

#### `hasEffects(mark)`

Whether a mark carries any effect (set or on) at all, for the cursor and the keyboard.

| Parameter | Type | Meaning |
|---|---|---|
| `mark` | `Object` |  |

Returns `boolean`.

#### `triggerFor(kind)`

The trigger a kind's marks fire.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |

Returns `?string`: null when it fires none.

#### `requestText(v)`

A value as a bind request carries it: text, a list's items joined by commas.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `?string`: null when there is none.

#### `resolveFire(panel, id, trigger, mark)`

Checks a trigger against the screen as the specification's fire cases do. Answers the marks and the effects, or the refusal (RCH-5001: a panel, trigger or mark the screen does not have; nothing runs).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `?Object` | the panel as drawn, or null when the screen has none of that id |
| `id` | `string` | the panel's id as asked |
| `trigger` | `string` |  |
| `[mark=0]` | `number` |  |

Returns `{problems: Object[], effects?: Object[]}`.

#### `resolveWire(panel, id, trigger, o)`

Checks a form trigger (submit or cancel), an action button's press or a control's change against the screen as the specification's fire cases do. Answers the effects and the values they read as event, or the refusal (RCH-5001; nothing runs). The form's own rules are not evaluated here: the host's check hook answers them (paint.js).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `?Object` | the panel as drawn (null for a control's change) |
| `id` | `string` | the panel's id (or the control's) as asked |
| `trigger` | `string` | submit, cancel, action or change |
| `[o]` | `{mark: (number\|undefined), values: ?Object, control: ?Object}` | mark: the action's place; values: the submitted values; control: the ControlView |

Returns `{problems: Object[], effects?: Object[], event?: *}`.

#### `pickEvent(event, path)`

The part of an event a path names: '' the whole event, else the dotted fields of it (null when it has none).

| Parameter | Type | Meaning |
|---|---|---|
| `event` | `*` |  |
| `path` | `string` |  |

Returns `*`.

#### `formFields(panel)`

The fields of a form panel as the ViewModel gives them.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `Object[]`.

### drishti_views-forms.js

#### `formSchema(panel)`

The object schema drishti-inputs' Form draws for a form panel's fields.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` | a form panel |

Returns `Object`.

#### `formValues(panel)`

The values a form starts with (the ViewModel's, the empty ones left out).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `Object`.

#### `problemsByField(panel, problems)`

Where each problem the host answered belongs in the form: a rule's message at the rule's first field, a message that begins with a field's label at that field, any other at the first field. The form shows them in its summary and at those fields.

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |
| `problems` | `Object[]` |  |

Returns `Object&lt;string, string&gt;`: field id to message.

#### `disabledWords(ctx, b, why)`

A disabled action shows why in words (contract 1.5, ActionView.disabled): the host's words are the button's title and a visible line beside it (the button's description); nothing runs. Without words the button alone is answered back.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context |
| `b` | `HTMLElement` | the button |
| `why` | `(string\|boolean)` | the words |

Returns `HTMLElement`: what to put in the bar: the button, or a wrapper with the button and the words.

#### `drawActions(ctx, panel, into)`

The buttons of a panel's header, in order (an empty list: none). Each fires its place (trigger action, mark = its place), after asking when it has a confirm; a button whose requires the host does not allow is disabled.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context |
| `panel` | `Object` |  |
| `into` | `HTMLElement` | the element that holds them (emptied first) |

Returns `void`.

### drishti_views-historical.js

#### class `Historical`

One view's historical state.

##### `new Historical(view)`

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the ViewHandle |

##### `Historical.set(on, o)`

Sets the state.

| Parameter | Type | Meaning |
|---|---|---|
| `on` | `boolean` |  |
| `[o]` | `{value?: *, actionsDisabled?: boolean}` | actionsDisabled default true |

Returns `boolean`: whether it changed.

##### `Historical.apply()`

Paints the state on the view (after each build, and when it changes).

Returns `void`.

##### `Historical.blocks(panel, trigger)`

Whether a trigger is refused now (and says so as an event).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `?string` |  |
| `trigger` | `string` |  |

Returns `boolean`.

##### `Historical.stop()`

Stops listening.

Returns `void`.

#### `WRITING_TRIGGERS`

The triggers that write (refused in a read-only past view).

### drishti_views-words.js

#### `inlineNodes(doc, text, o)`

The inline parts of a line: code, strong, emphasis and links (an address an href may carry: http, https, mailto or relative; anything else is drawn as text).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `text` | `string` |  |
| `[o]` | `{inert?: boolean}` | inert: nothing can act (see drishti_views-inert.js): a link is words and its target as text, an image a placeholder, a hidden character a token |

Returns `Node[]`.

#### `markupNodes(doc, text, o)`

Text in the basic markup as nodes: # headings (drawn one level under the panel's title), paragraphs, - and 1. lists, ``` code blocks, and the inline parts. No HTML is read: a tag in the text is text.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `text` | `string` |  |
| `[o]` | `{inert?: boolean}` | inert: as inlineNodes |

Returns `DocumentFragment`.

#### `LINK_STATUS`

The words of the link statuses (a status outside them is drawn as its own word).

### drishti_views-inert-text.js

#### `hiddenToken(ch)`

The code point of an invisible character as the words of its token: "U+202E RLO".

| Parameter | Type | Meaning |
|---|---|---|
| `ch` | `string` |  |

Returns `string`.

#### `inertText(doc, text)`

Text as nodes with each invisible character shown as a token (a span of the class dv-inert-mark, its words the token).

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `text` | `string` |  |

Returns `Node[]`.

#### `inertLink(doc, src, image)`

A markup link or image as inert nodes: a link is "words (target)" with the target in its own span; an image is "[image: words]" and its target. Both are spans of text, nothing to follow or load.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `src` | `string` | a markup link or image: brackets, then the address in parentheses (an image has a bang before them) |
| `image` | `boolean` |  |

Returns `HTMLElement`.

### drishti_views-inert.js

#### `INERT_ELEMENT`

The element's tag.

#### `INERT_MAX`

The default length cap, in characters.

#### `inertContent(doc, text, o)`

Untrusted text as inert nodes, capped.

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `text` | `string` |  |
| `[o]` | `InertOptions` |  |

Returns `{nodes: DocumentFragment, truncated: boolean, length: number, shown: number}`.

#### `defineInert(o)`

Registers &lt;drishti-inert&gt; (or another tag); nothing when the window has none or the tag is taken.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{tag?: string, window?: Object}` |  |

Returns `boolean`: whether it was registered now.

### drishti_views-tables.js

#### `PAGE_ROWS`

Rows drawn at first, and added by each "Show more".

#### `tableView(body, panel, ctx, o)`

A table drawn into a body (the drill table draws one per level): sort, filter box, paging; `onDrill(place)` is called for a row that carries `drill`.

| Parameter | Type | Meaning |
|---|---|---|
| `body` | `HTMLElement` |  |
| `panel` | `Object` | a PanelView of kind table |
| `ctx` | `Object` | the painter's context |
| `[o]` | `{ladder?: boolean, onDrill?: function(number): void}` |  |

Returns `{update(panel): void, dispose(): void}`.

#### `numberOfText(t)`

The number a formatted text shows ("1,234.5", "-4.2%", "(1,200)", "12.3m"), or NaN: the order of a numeric column.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `string` |  |

Returns `number`.

#### `parseCondition(t)`

A number column's condition as drishti-core's filter model ("&gt; 1m", "&lt;= 250k", "= 0", "1.5m"), or null when it is not one.

| Parameter | Type | Meaning |
|---|---|---|
| `t` | `string` |  |

Returns `?{type: string, op: string, value: number}`.

#### `presentOf(ctx, panel)`

The presentation layout.place asks of a table panel (tiles, line, chips), or null: drawn as a table.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the paint's context (its place) |
| `panel` | `Object` | the specification's PanelView |

Returns `?string`.

#### `cellText`

The text of a cell for sort, search, condition and chart: a masked cell (contract 1.3) reads as '' whatever text the producer sent.

#### `cellLabel`

What a cell is called where a person reads it (a funnel value, a row's aria-label): the mask's words for a masked cell, else its text.

#### `cellPasses(text, numeric, f, shown)`

Whether a cell passes a column's filter (tableTools.filters): the values kept (a set of texts, BLANK for an empty cell), a number condition, or both.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` | the cell's text for a condition (a masked cell: '') |
| `numeric` | `boolean` | whether the column is a number column |
| `f` | `?{keep?: Set&lt;string&gt;, cond?: Object}` | the column's filter |
| `[shown]` | `string` | what the cell is called in the funnel (a masked cell: the mask's words); the text when omitted |

Returns `boolean`.

### drishti_views-tabs.js

#### `MAX_NESTING`

How deep tabs may nest panels.

### drishti_views-pagekinds.js

#### `PAGE_KINDS`

The kinds the pages part draws.

### drishti_views-charts.js

#### `CHART_KINDS`

The kinds drawn by drishti-chart's panel charts (hbar only in its donut shape).

#### `chartTable(kind, d, messages)`

The rows of a chart's data table: its column heads and rows of text (at most 500 rows).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `d` | `Object` | the panel's data |
| `[messages]` | `Object&lt;string, string&gt;` | the view's words over the painter's |

Returns `{columns: string[], rows: string[][]}`.

### drishti_views-data.js

#### `AGGS`

The aggregations a measure may name.

#### `engineAgg(name)`

The engine's name for an aggregation a view names (the ViewModel says `distinct`; the engine and the server say `count_distinct`).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

#### `aggregate(values, name)`

Aggregates values by a view's aggregation name.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Array&lt;*&gt;` |  |
| `name` | `string` |  |

Returns `*`.

#### `DATASET_FORMS`

The forms a dataset's rows come in.

#### `READ_LIMIT`

How many rows a chart or a tree reads from a source by address at most.

#### `valueText(v, fmt, type)`

A raw value as text, by a format name (drishti-core's named formats) and the field's type; the mask as the mask, nothing as ''.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `fmt` | `?string` |  |
| `[type]` | `string` |  |

Returns `string`.

#### `rowKey(row, key, index)`

A row's key: its key fields' values as text, joined by U+001F (docs/CONTRACTS.md, datasets); the row's place when the dataset has no key.

| Parameter | Type | Meaning |
|---|---|---|
| `row` | `Object` |  |
| `key` | `string[]` |  |
| `[index]` | `number` |  |

Returns `string`.

#### `inferFields(rows)`

The fields of rows given without any: every own key of the first 50 rows, in order, typed from their values.

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |

Returns `Array&lt;{name: string, type: string}&gt;`.

#### `derive(rows, q)`

A derived read (docs/VIEWS.md, datasets): the rows grouped by x (and by), each measure combined by its aggregation; without any aggregation the rows as they are. limit keeps the categories with the largest first figure (the others are left out).

| Parameter | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` |  |
| `q` | `{x: ?string, by: ?string, y: Array&lt;{field: string, agg: ?string}&gt;, limit: number}` |  |

Returns `Object[]`.

#### `allowedAddress(url, where)`

Whether an address may be read: http(s) (or the page's own scheme) at the page's origin, the view's origin or an origin the host allowed (options.data.allow: origins, or 'any-https').

| Parameter | Type | Meaning |
|---|---|---|
| `url` | `string` |  |
| `where` | `{page: string, view: ?string, allow: string[]}` |  |

Returns `?string`: the address resolved, or null when it is refused.

#### class `Dataset`

One dataset of a view: its fields, its rows (inline) or its source (by address or handed by the page), and the panels that read it.

##### `new Dataset(name, def, env)`

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `def` | `Object` | the specification's Dataset |
| `env` | `Object` | {library(name), data: options.data, where: {page, view, allow}, fetch} |

##### `Dataset.field(name)`

A field by name.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?Object`.

##### `Dataset.rows()`

Every row held or read (a source by address is read up to READ_LIMIT rows, a page at a time).

Returns `Promise&lt;Object[]&gt;`.

##### `Dataset.source()`

The rows as a source: an array (rows held) or a drishti-data DataSource (by address, or one the page handed).

Returns `Promise&lt;(Object[]\|Object)&gt;`.

##### `Dataset.on(fn)`

Listens to the dataset's changes: fn({reset, add, update, remove}) with whole rows (update) and keys (remove).

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object): void` |  |

Returns `function(): void`.

##### `Dataset.apply(p)`

A rows patch (contract 1.1): reset first, then remove, update (merged by key; an unknown key added), add (appended; an existing key updated). Only rows the dataset holds can change: a windowed source is told by its own server.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `{reset: Object[], remove: string[], update: Object[], add: Object[]}` |  |

Returns `boolean`: whether the dataset holds rows that a patch can change.

#### `datasetsOf(vm, env)`

The datasets of a view, by name (made when the view is drawn; nothing is read until a panel asks).

| Parameter | Type | Meaning |
|---|---|---|
| `vm` | `Object` | the ViewModel |
| `env` | `Object` | see Dataset |

Returns `Map&lt;string, Dataset&gt;`.

### drishti_aggregate.js

#### `isMasked(v)`

Whether a value is the Data Protocol's mask ({"$masked": true}): a value the reader may not see.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

### drishti_views-datakinds.js

#### `DATASET_KINDS`

The kinds drawn from a dataset (contract 1.1; live 1.2).

#### `FLOW_KINDS`

The kinds of contract 1.4 that read a dataset and draw a flow: spans, sequence, thread, board (their painters are in the makers part).

#### `FLOW_REQUIRED`

The fields each flow kind must name (a field of the dataset).

#### `gridColumns(d, ds)`

drishti-grid's columns of a grid panel: its columns, or every field of its dataset; each formats its raw values with the field's fmt.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `Object` | the panel's data (Grid) |
| `ds` | `Object` | the dataset |

Returns `Object[]`.

#### `chartSpec(d, ds, rows)`

drishti-chart's spec of a chart panel over rows already derived (grouped and combined).

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `Object` | the panel's data (DataChart) |
| `ds` | `Object` | the dataset |
| `rows` | `Object[]` |  |

Returns `Object`.

#### `gridChart(ctx, panel, cols)`

Chart any table on a grid (the host's tableTools.chart): the grid's "Chart the range" (its context menu) opens the range as a chart in a dialog beside the grid, the row's first column across. Without the tool the grid only raises chartRequested.

| Parameter | Type | Meaning |
|---|---|---|
| `ctx` | `Object` | the painter's context |
| `panel` | `Object` |  |
| `cols` | `Object[]` | the grid's columns |

Returns `?function(Object): void`: drishti-grid's chart option.

### drishti_views-live.js

#### `LIVE_KINDS`

The message kinds a view's stream carries.

#### class `LiveLink`

One view's subscription to its stream.

##### `new LiveLink(handle, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `handle` | `Object` | the view's handle (ViewHandle) |
| `o` | `LiveOptions` |  |

##### `LiveLink.resync()`

Reads the view again and paints it (a gap the stream could not fill, or a new epoch).

Returns `void`.

##### `LiveLink.stop()`

Stops the subscription (and the connection it made).

Returns `void`.

### drishti_views-controls.js

#### `CONTROL_KINDS`

The control kinds drawn (contract 1: ControlView.kind); another kind is drawn as a search field.

#### `TYPING_PAUSE_MS`

Milliseconds of rest before a typed value (search, a number) counts.

#### class `Controls`

The controls of one painted ViewModel, drawn into the view's header, side bar and panels' headers.

##### `new Controls(view, list, panels)`

| Parameter | Type | Meaning |
|---|---|---|
| `view` | `Object` | the view's handle (ViewHandle): its ctx, frames, library loading, change() and the reader's values (view.ctl) |
| `list` | `Object[]` | the ViewModel's controls |
| `panels` | `{drawn: string[], all: boolean}` | the panels drawn (all: no panels option) |

##### `Controls.keep(id, text)`

Keeps a control's value when the control says remember (the view calls it for every pick and change()).

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |
| `text` | `string` |  |

Returns `void`.

##### `Controls.value(id)`

The reader's value of a control now.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `string`: its text (empty when none).

##### `Controls.mount(screen, frames, focus)`

Draws every control's holder in its place (the frames exist), then fills them with drishti-inputs' components.

| Parameter | Type | Meaning |
|---|---|---|
| `screen` | `Object` | the view's Screen (its header element) |
| `frames` | `Map&lt;string, Object&gt;` | the panels' frames |
| `[focus]` | `string` | the control that had the focus before a full paint: it gets it back |

Returns `?HTMLElement`: the side bar, when a control is placed there (the caller lays it out beside the panels).

##### `Controls.show(id)`

A value taken by the view (a pick, or the host's change()): the widget shows it.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

##### `Controls.reconcile(list)`

The controls a bind answered: new options draw the control again (not while the reader is in it), a corrected value is shown.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `Object[]` |  |

Returns `void`.

##### `Controls.say(text)`

Says in the status region (read by a screen reader) what the last change did.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `void`.

##### `Controls.focused()`

The control that holds the focus.

Returns `?string`: its id, or null.

##### `Controls.focus(id)`

Puts the focus on a control's component.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `void`.

##### `Controls.dispose()`

Stops the pending picks and takes every component out (an open list closes).

Returns `void`.

#### `controlValues(given)`

The control values a host gives: a query text ("legs=2&ctl.when=2026-01-01..") or an object, keyed by the control's id (ctl. dropped).

| Parameter | Type | Meaning |
|---|---|---|
| `given` | `(string\|Object&lt;string, *&gt;)` |  |

Returns `Object&lt;string, string&gt;`.

#### `controlQuery(values, ids)`

The query text of control values (ctl.&lt;id&gt;=&lt;value&gt;&...), commas and colons kept readable.

| Parameter | Type | Meaning |
|---|---|---|
| `values` | `Object&lt;string, string&gt;` |  |
| `[ids]` | `string[]` | these, in this order (default every value) |

Returns `string`.

#### `controlText(c)`

A ControlView's value as text: a multi-select's values joined with commas, a range from..to, empty when none.

| Parameter | Type | Meaning |
|---|---|---|
| `c` | `Object` |  |

Returns `string`.

### drishti_views-element.js

#### `VIEW_ELEMENT`

The element's tag.

#### `VIEW_ATTRIBUTES`

The attributes the element reads (each as the option of the same name; live is the events address).

#### `define(o)`

Registers &lt;elements-view&gt; (or another tag) in a window's custom elements; nothing when the window has none or the tag is taken.

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{tag: string, window: Object}` | tag: another name for a host's own; window: default the page's |

Returns `boolean`: whether it was registered now.

### drishti_views-build.js

#### `KIND_DATA`

The record each kind's data is (contract 1).

#### `stampOf(vm)`

The stamp of a ViewModel: 1.1 when it has datasets, a grid, tree or chart panel (in tabs too) or a map with points; else 1.0.

| Parameter | Type | Meaning |
|---|---|---|
| `vm` | `Object` |  |

Returns `string`.

#### class `ViewError`

A ViewModel or frame the builders refused: the problems, each with its path and what to write.

##### `new ViewError(message, issues)`

| Parameter | Type | Meaning |
|---|---|---|
| `message` | `string` |  |
| `issues` | `Object[]` | the validator's issues |

#### `complete(value, def)`

The value with every field contract 1 requires and the producer left out filled in: null where the schema allows it, otherwise the type's empty value (false, 0, '', [], {}); nested records alike; a ViewModel without a contract speaks this painter's (CONTRACT). Nothing is removed or changed.

| Parameter | Type | Meaning |
|---|---|---|
| `value` | `*` |  |
| `def` | `string` | a record of the schema ("ViewModel", "PanelView", "Frame", "Metric", ...) |

Returns `*`.

#### class `ViewBuilder`

The ViewModel builder: view(title) answers one.

##### `new ViewBuilder(title)`

| Parameter | Type | Meaning |
|---|---|---|
| `[title]` | `string` | the title line's words (title.id); a pill is title(pill, id) |

##### `ViewBuilder.ref(kind, id)`

The subject of the view ({kind, id}): links and the live topic name it.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `id` | `string` |  |

Returns `ViewBuilder`.

##### `ViewBuilder.title(pill, id, withCell)`

The title line: its pill, words and the cell beside them.

| Parameter | Type | Meaning |
|---|---|---|
| `pill` | `string` |  |
| `[id]` | `string` |  |
| `[withCell]` | `Object` |  |

Returns `ViewBuilder`.

##### `ViewBuilder.mnemonic(m)`

The mnemonic the view answers to.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `string` |  |

Returns `ViewBuilder`.

##### `ViewBuilder.strip(cells)`

The strip of figures ({label, text, tone?, emphasis?, link?}).

| Parameter | Type | Meaning |
|---|---|---|
| `cells` | `Object[]` |  |

Returns `ViewBuilder`.

##### `ViewBuilder.key(k)`

A function key ({key, label, action, panel?, link?}).

| Parameter | Type | Meaning |
|---|---|---|
| `k` | `Object` |  |

Returns `ViewBuilder`.

##### `ViewBuilder.provenance(p)`

The view's provenance (source, updatedAt, businessDate, live, stale, ...).

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` |  |

Returns `ViewBuilder`.

##### `ViewBuilder.layout(l)`

The layout (areas, tabs, sections, the split).

| Parameter | Type | Meaning |
|---|---|---|
| `l` | `Object` |  |

Returns `ViewBuilder`.

##### `ViewBuilder.dataset(name, rows, o)`

A dataset (contract 1.1): rows (objects) written as values in the order of their fields; the fields guessed from the first rows (name and type) unless given. o: {key, fields: [{name, type, label, fmt}], formats: {field: fmt}, labels: {field: label}}; or o.name, o.arrow, o.pages, o.server (rows null) for a dataset read from elsewhere.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `rows` | `?Object[]` |  |
| `[o]` | `Object` |  |

Returns `ViewBuilder`.

##### `ViewBuilder.panel(p)`

A panel of any kind, checked now: {id?, kind, title?, data, span?, height?, ...}. The id is guessed from the title when missing.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` |  |

Returns `ViewBuilder`.

##### `ViewBuilder.toJSON()`

The ViewModel, checked whole (a ViewError when it is not valid).

Returns `Object`.

#### `view(title)`

A new ViewModel builder.

| Parameter | Type | Meaning |
|---|---|---|
| `[title]` | `string` |  |

Returns `ViewBuilder`.

```js
view('EMEA').title('Region · Orders').ref('region', 'EMEA').kv('Summary', { fields: [{ label: 'Owner', text: 'Ann' }] }).toJSON()
```

#### class `FrameBuilder`

The frame builder: frame(seq) answers one.

##### `new FrameBuilder(seq)`

A frame at its place in the stream.

| Parameter | Type | Meaning |
|---|---|---|
| `[seq]` | `number` |  |

##### `FrameBuilder.generation(g)`

The view's generation the frame belongs to.

| Parameter | Type | Meaning |
|---|---|---|
| `g` | `number` |  |

Returns `FrameBuilder`.

##### `FrameBuilder.strip(index, cell)`

A strip cell at its index.

| Parameter | Type | Meaning |
|---|---|---|
| `index` | `number` |  |
| `cell` | `Object` |  |

Returns `FrameBuilder`.

##### `FrameBuilder.panel(panel)`

A whole panel again (by its id).

| Parameter | Type | Meaning |
|---|---|---|
| `panel` | `Object` |  |

Returns `FrameBuilder`.

##### `FrameBuilder.provenance(p)`

The view's provenance.

| Parameter | Type | Meaning |
|---|---|---|
| `p` | `Object` |  |

Returns `FrameBuilder`.

##### `FrameBuilder.deleted(at)`

The view's subject is gone.

| Parameter | Type | Meaning |
|---|---|---|
| `[at]` | `string` | when (ISO time) |

Returns `FrameBuilder`.

##### `FrameBuilder.restored()`

The view's subject is back.

Returns `FrameBuilder`.

##### `FrameBuilder.rows(dataset, o)`

A dataset's row changes by key (contract 1.1): o = {reset, remove, update, add}.

| Parameter | Type | Meaning |
|---|---|---|
| `dataset` | `string` |  |
| `o` | `{reset: Object[], remove: string[], update: Object[], add: Object[]}` |  |

Returns `FrameBuilder`.

##### `FrameBuilder.toJSON()`

The frame, checked (a ViewError when it is not valid).

Returns `Object`.

#### `frame(seq)`

A new frame builder.

| Parameter | Type | Meaning |
|---|---|---|
| `[seq]` | `number` |  |

Returns `FrameBuilder`.

```js
frame(4113).strip(0, { label: 'Booked', text: '18,432,850' }).toJSON()
```

#### `sse(write, o)`

Writes a view's live stream as Server-Sent Events through write(text) (a Node response's write, for one): the read-only form of the events protocol (welcome, subd, then msg frames with a rising seq, ids for resume), or with raw the plain form (events named view and frame). The caller sends the headers (Content-Type: text/event-stream, Cache-Control: no-store).

| Parameter | Type | Meaning |
|---|---|---|
| `write` | `function(string): *` |  |
| `[o]` | `{topic: string, raw: boolean, epoch: string, session: string, heartbeatMs: number, now: function(): number}` | topic: default "views.view" |

Returns `{view: function(Object): void, frame: function(Object): void, piece: function(Object): void, beat: function(): void}`.

### drishti_index.js

#### `registerKind(name, def)`

Registers a panel kind's painter: a host's own kind, drawn in the frame, with the states, the layout and the patches of every kind.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | a lower-case word ("seat-map") |
| `def` | `import('./drishti_views-kinds.js').KindPainter` | paint(body, panel, ctx) answers {update(panel), dispose()} or nothing |

Returns `void`.

```js
registerKind('note', { paint(body, panel, ctx) { body.textContent = panel.data.text; } });
```

#### `install(root)`

Registers &lt;elements-view&gt; in a page (the bundle calls it when it loads); nothing under Node.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Object` | the page's window |

Returns `void`.

### drishti_threads.js

#### `THREADS_PART`

The part's name.

#### `install(root)`

Registers &lt;drishti-threads&gt; in a page (the part calls it when it loads); nothing under Node.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Object` | the page's window |

Returns `void`.

### drishti_board.js

#### `BOARD_PART`

The part's name.

#### `install(root)`

Registers &lt;drishti-board&gt; in a page (the part calls it when it loads); nothing under Node.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Object` | the page's window |

Returns `void`.

### drishti_makers.js

#### `MAKERS_PART`

The part's name.

#### `MAKERS`

Every kind the part draws, with its library and its function.

#### `make(kind, box, panel, ds, ctx)`

Draws one panel of a dataset or flow kind: loads the kind's library and its sheets (the host's own libraries first), then its maker.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `box` | `HTMLElement` | the dataset's host element |
| `panel` | `Object` |  |
| `ds` | `Object` | the dataset |
| `ctx` | `Object` | the painter's context |

Returns `Promise&lt;Object&gt;} {component, change(c), destroy()`.

### drishti_dense.js

#### `DENSE_PART`

The part's name.

#### `present(body, panel, ctx)`

Draws a table panel as tiles, a line or chips.

| Parameter | Type | Meaning |
|---|---|---|
| `body` | `HTMLElement` | the frame's body |
| `panel` | `Object` |  |
| `ctx` | `Object` | the painter's context (its place names the presentation) |

Returns `PresentView`: update(panel), dispose().

### drishti_pages.js

#### `PAGES_PART`

The part's name.

#### `PAGE_KINDS`

The kinds the part draws.

#### `paint(kind, body, panel, ctx)`

Draws one panel of a page kind into its body.

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` |  |
| `body` | `HTMLElement` |  |
| `panel` | `Object` |  |
| `ctx` | `Object` | the painter's context |

Returns `{dispose(): void}`.

### drishti_icons.js

#### `ICONS_PART`

The part's name.

#### `ICON_NAMES`

Rachana's icon names (the closed set of language level 1.4 and its additions), sorted.

#### `ICON_IDS`

Every Bootstrap Icons id the part draws, sorted.

#### `ICON_TABLE`

Rachana icon name to Bootstrap Icons id: the one table.

#### `iconId(name)`

The Bootstrap Icons id a name draws as: a Rachana name's id, else the name itself when it is an id the part has; '' for neither.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `string`.

#### `hasIcon(name)`

Whether the part draws a name.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | a Rachana icon name or a Bootstrap Icons id |

Returns `boolean`.

#### `iconEl(name, doc)`

An icon: an aria-hidden SVG one em square in the colour of the text beside it (fill: currentColor); null for a name the part does not have. The one API of every caller: the painter, the Shell and a host page.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | a Rachana icon name (limit, breach, counterparty, gene) or a Bootstrap Icons id (gear-wide-connected) |
| `[doc]` | `Document` | the document that will own it; default the global one |

Returns `?SVGElement`.

```js
const ic = Drishti.elements.views_icons.iconEl('limit'); button.prepend(ic);
```

#### `icon(slot, name)`

Draws an icon into an (aria-hidden) slot; a name the part does not have removes the slot, so the words beside it stand alone.

| Parameter | Type | Meaning |
|---|---|---|
| `slot` | `HTMLElement` |  |
| `name` | `string` |  |

Returns `boolean`: whether the name is drawn.

### drishti_overlays.js

#### `OVERLAYS_PART`

The part's name.

#### `overlays(handle)`

The overlay manager of a view handle.

| Parameter | Type | Meaning |
|---|---|---|
| `handle` | `Object` | the ViewHandle |

Returns `OverlayManager`.

### drishti_shell-words.js

#### `SHELL_WORDS`

The words registered.

### drishti_shell-view.js

#### class `Shell`

The page chrome from a shell model.

##### `new Shell(el, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` | the element the chrome fills; what it holds becomes the main region's content |
| `o` | `PageShellOptions` |  |

##### `Shell.theme(name)`

Puts a theme in force (remembered in this browser) and marks it in the menu; the theme event tells the host (which may keep it for the person).

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` | one of the model's themes |

Returns `boolean`: whether it was put in force.

##### `Shell.draw()`

Draws (again) the whole chrome around the main region.

Returns `void`.

##### `Shell.update(next)`

A new model, page or mode (the next request's, a page that changed what it asks); the main region's content stays.

| Parameter | Type | Meaning |
|---|---|---|
| `next` | `{model: Object, page: Object, mode: string}` | any of them |

Returns `void`.

##### `Shell.part(name)`

An element of the chrome a host's own script drives: command (the command line's input), suggestions (its list), date, known, clock.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |

Returns `?HTMLElement`.

##### `Shell.setCount(tool, n)`

The count beside a tool (approvals, bell); 0 hides it.

| Parameter | Type | Meaning |
|---|---|---|
| `tool` | `string` |  |
| `n` | `number` |  |

Returns `void`.

##### `Shell.on(name, fn)`

Listens to an event of the Shell (SHELL_EVENTS); the listener receives {type, detail, preventDefault()}.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `fn` | `function(Object): void` |  |

Returns `function(): void`: stops listening.

##### `Shell.dispose()`

Removes the chrome; the main region's content goes back into the element.

Returns `void`.

#### `SHELL_MODES`

The chrome modes, as the Sutra language names them.

#### `SHELL_EVENTS`

The events of a Shell (detail in brackets); the cancelable ones stop the Shell's own default (a route of options.routes).

### drishti_shell-element.js

#### `SHELL_ELEMENT`

The element's tag name.

#### `defineShell(win)`

Defines &lt;elements-shell&gt; in a window's registry (once).

| Parameter | Type | Meaning |
|---|---|---|
| `win` | `Window` |  |

Returns `boolean`: whether it was defined now.

### drishti_shell-icons.js

#### `NEAR`

Near names: an icon-font name to a name of the set.

#### `nearIcon(name, names)`

The name of the set an icon-font name draws as, or '' for none.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `names` | `string[]` | the set's names |

Returns `string`.

### drishti_shell-parts.js

#### `currentOf(items, section, path)`

Which entry of a strip is current: the page's section (a dotted name whose last word, or whose words joined by "-", is the entry's id or tab), else the entry whose address is the path or whose match starts it; -1 for none.

| Parameter | Type | Meaning |
|---|---|---|
| `items` | `Object[]` | section tabs or rail entries ({id, tab, href, match}) |
| `section` | `string` | the page's section ('' for none) |
| `path` | `string` | the page's address |

Returns `number`.

### drishti_shell.js

#### `SHELL_PART`

The part's name.

#### `install(root)`

Registers &lt;elements-shell&gt; in a page (the part does it when it loads); nothing under Node.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Object` | the page's window |

Returns `void`.

#### `shell(el, options)`

Draws a page's chrome around an element's content: new Shell(el, options).

| Parameter | Type | Meaning |
|---|---|---|
| `el` | `HTMLElement` |  |
| `options` | `import('./drishti_shell-view.js').PageShellOptions` |  |

Returns `Shell`.

### Types of drishti-views

#### `BoardColumns` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `field` | `string` | the row's field that names its column |
| `order` | `string[]` | the column values, left to right |
| `[labels]` | `Object&lt;string, string&gt;` | the words of a column value |
| `[other='show']` | `('show'\|'hide')` | rows whose value is not in `order`: an "Other" column, or left out and counted |

#### `BoardOptions` : `Object`

The options of the board component.

| Name | Type | Meaning |
|---|---|---|
| `rows` | `Object[]` | the cards' rows |
| `[key='id']` | `string` | the field that identifies a row |
| `columns` | `import('./drishti_board-model.js').BoardColumns` |  |
| `[lanes]` | `{field: string, order?: string[], labels?: Object&lt;string, string&gt;}` | horizontal bands |
| `card` | `{title: string, chips?: Array&lt;(string\|{field: string, tone?: string})&gt;, measure?: {field: string, format?: function(*): string}, link?: string}` | which fields draw a card |
| `[counts]` | `(Object&lt;string, (number\|Object&lt;string, number&gt;)&gt;\|function(string, ?string): ?number)` | the host's counts per column (or per lane then column) |
| `[paged=false]` | `boolean` | the rows arrive in pages: a count the host did not give is said to be "loaded" |
| `[move=false]` | `boolean` | the keyboard and a drag raise `move` |
| `[density='compact']` | `('comfortable'\|'compact'\|'terminal')` |  |
| `[height=360]` | `number` | the height of a column's scroll window in pixels |
| `[words]` | `Object&lt;string, string&gt;` | the board's words over BOARD_WORDS |
| `[label]` | `string` | the name for a screen reader (default "Board") |
| `[now]` | `function(): number` | the clock (the announcements' pace) |

#### `BoardData` : `Object`

The `panel.data` of a `board` panel (ViewModel contract 1.4); `columns` and `counts` are literal, the rest are field names.

| Name | Type | Meaning |
|---|---|---|
| `dataset` | `string` |  |
| `id` | `string` |  |
| `column` | `string` |  |
| `title` | `string` |  |
| `columns` | `Array&lt;{value: string, label: string}&gt;` | literal, in order |
| `[lane]` | `string` |  |
| `[chips]` | `string[]` |  |
| `[measure]` | `string` |  |
| `[fmt]` | `string` |  |
| `[counts]` | `{dataset: string, column: string, count: string, lane?: string}` | the host's column counts when not every card is sent |

#### `SpansKindData` : `Object`

The `panel.data` of a `spans` panel (carried kind; registered with the three new ones in one views module, one loader helper).

| Name | Type | Meaning |
|---|---|---|
| `dataset` | `string` |  |
| `id` | `string` |  |
| `start` | `string` |  |
| `[end]` | `string` |  |
| `[parent]` | `string` |  |
| `label` | `string` |  |
| `[status]` | `string` |  |
| `[kind]` | `string` |  |
| `[after]` | `string` |  |
| `[mode]` | `'tree'\|'gantt'\|'timeline'` |  |
| `[measures]` | `Array&lt;{field: string, label?: string, fmt?: string, additive?: boolean}&gt;` |  |
| `[tones]` | `Object&lt;string, string&gt;` |  |

#### `SequenceKindData` : `Object`

The `panel.data` of a `sequence` panel (`critical` is a boolean field).

| Name | Type | Meaning |
|---|---|---|
| `dataset` | `string` |  |
| `id` | `string` |  |
| `from` | `string` |  |
| `[to]` | `string` |  |
| `at` | `string` |  |
| `label` | `string` |  |
| `[kind]` | `string` |  |
| `[status]` | `string` |  |
| `[critical]` | `string` |  |
| `[axis]` | `'time'\|'ordinal'` |  |
| `[participants]` | `{dataset: string, id: string, label: string, group?: string}` |  |
| `[statuses]` | `Object&lt;string, {label: string, tone?: string, line?: string, end?: string}&gt;` |  |

#### `PageShellOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `model` | `Object` | the shell model the host's server built for this request: mode, path, brand, user, menus, section_tabs, rail, section_label (the name of the tabs or the rail, as the host's own pages name them: "Administration"; default: Sections, Section), footer, public_nav, servers, packs, business_date, notices, themes and phone (the same JSON the host's own templates draw) |
| `[page]` | `Object` | what the page asks of its chrome: ViewModel.page ({title, breadcrumb, section, notices, tools, chrome}) |
| `[mode]` | `string` | the mode the request decided (full, bare, embed, print); wins over the page's ask and the model's |
| `[routes]` | `Object&lt;string, string&gt;` | the host's addresses of the chrome's own tools, each a template of {name} words filled and encoded: home, command ({q}), asof ({date}, {known}, {path}), live and pause ({current}, {path}), approvals, bell, server ({id}), servers, signIn, signInHelp, enter; a tool with none is a button that raises its event |
| `[fromParam]` | `string` | the query word that carries the page's address on the home link of someone signed in (none: no address) |
| `[icon]` | `(string\|function(Document, string): ?Node)` | the model's icon names: a class prefix of the host's icon font ('bi bi-', kept as a fallback), or a function; default: the icons part (Bootstrap Icons drawn as SVG), by the name or the nearest name |
| `[mark]` | `function(Document): Node` | the host's brand mark, drawn before the name when the model has no logo |
| `[links]` | `{route: function(Object): ?string}` | a breadcrumb's RouteRef as an address (as the painter's links.route) |
| `[allowed]` | `function(string): boolean` | answers a head tool's requires |
| `[confirm]` | `function(string): (boolean\|Promise&lt;boolean&gt;)` | asks a head tool's confirm question (default: the Shell's own dialog) |
| `[messages]` | `Object&lt;string, string&gt;` | the host's words for any of the Shell's |
| `[command]` | `string` | the command line's text |
| `[commandHint]` | `string` | the command line's placeholder |
| `[footer='auto']` | `string` | auto (none beside a rail), on, off |
| `[rememberTheme=true]` | `boolean` | put the theme this browser kept (or the person's, data-user-theme) in force when the Shell is made |
| `[title=true]` | `boolean` | write page.title (and the product) into the document's title |
| `[mainId]` | `string` | the main region's id, the skip link's target (default: one of this shell's own; a host whose scripts name it passes theirs) |

#### `ThreadMessage` : `Object`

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

#### `ThreadsOptions` : `Object`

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

#### `ThreadData` : `Object`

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

#### `InertOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[markup='basic']` | `('basic'\|'plain')` | basic: headings, paragraphs, lists, code, emphasis; plain: the words as they are, lines kept |
| `[max=20000]` | `number` | the length cap in characters |

#### `KindPainter` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `paint` | `function(HTMLElement, Object, Object): ?{update: function(Object): void, dispose: function(): void}` | draws panel.data into the body (the element, the panel, the paint's context); answers what updates and disposes it, or nothing |
| `[chart]` | `boolean` | true for a kind whose drawing is a picture (it keeps a data table as its text alternative) |

#### `LiveOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[events]` | `Object` | the page's Events (drishti-events) to subscribe through |
| `[url]` | `string` | the server's events address, connected for this view when no events is given |
| `[topic]` | `string` | the view's topic (default "views.&lt;ref.id&gt;") |
| `[raw=false]` | `boolean` | the address is a plain stream: SSE events named "view" and "frame", no protocol, nothing replayed |
| `[resync]` | `function(): *` | the ViewModel again (a ViewModel, an address or a promise of either), after a gap that could not be filled; default the address the view was painted from |
| `[connect]` | `Object` | more options for drishti-events' connect (auth, headers, namespace, share) |

#### `PaintOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[shadow=true]` | `boolean` | draw inside a shadow root (false: into the element itself, styled by the page's sheets) |
| `[sheets]` | `CSSStyleSheet[]` | the host styles the view: these constructable sheets (Elements' tokens and the painter's and libraries' rules, as the host builds them) are adopted by the view's shadow root, or without one by the root the element is in (a host's shadow root or the document), and the painter links no stylesheet of its own or of a library: a host page whose style-src refuses links works |
| `[engine]` | `function(): Promise&lt;Object&gt;` | loads the chart engine (ECharts) the host's way (its Trusted Types policy); default: the painter loads the vendored engine the first time a view has a chart (drishti-core's loadScript of drishti-chart's scripts) |
| `[tableTools]` | `{filters: boolean, chart: boolean, tree: boolean, menus: boolean}` | tree: a table whose rows have children is drawn as drishti-tree's table tree (the tree grid with the grid's column menus, or the org chart; a switch, a filter box that keeps the matching rows and their ancestors); menus: a menu on each column heading of a table (sort, hide, pin); filters: a funnel on each column heading of a table (its values with counts, Select all, a search, a condition on a number column such as "&gt; 1m"), filters that combine across columns; chart: Chart any table (a table's rows as shown, or a grid's range, opened as a chart in a dialog beside it: drishti-chart's openTableChart) |
| `[density]` | `('comfortable'\|'compact'\|'terminal')` | the density of the view (default: the page's) |
| `[messages]` | `Object&lt;string, string&gt;` | the painter's own words, over the bundled English ones |
| `[header='full']` | `('full'\|'strip'\|'none')` | how much of the header is drawn |
| `[panels]` | `string[]` | draw only these panel ids |
| `[validate='warn']` | `('off'\|'warn'\|'refuse')` | warn: paint and report the issues; refuse: do not paint an invalid view |
| `[complete=false]` | `boolean` | fill the fields contract 1 requires and the producer left out (ref, provenance, timings, a title's pill ...) with null or the type's empty value before checking, on a copy: a view made by hand, or by a producer that sends the minimum, then draws without the console warning "has no ref" (the contract still requires them of a producer that claims to follow it) |
| `[keys=false]` | `boolean` | the view's function keys answer the keyboard (inside the view) |
| `[links]` | `{href: function(Object): ?string, resolveView: function(Object): *, pivot: ?function(string): ?string, help: ?function(Object): ?string, sutra: ?function(string, string, ?Object): ?string}` | href: an address for a Link (else a link is a button that raises the link event); resolveView: a ViewModel, an address or a promise of either for a Link, painted in place with a back step Host hooks in the same object: pivot(source) answers an address, and a table that names its pivot source ({data.pivot.source}) draws a Pivot button to it; sutra(name, version, ref) answers an address, and a provenance "Layout" field "Sutra &lt;name&gt; v&lt;N&gt;" draws the Sutra as a link to it; connector(name, ref) answers an address, and a provenance "Source" field "&lt;connector&gt;[, gen N]" draws the connector's name as a link to it |
| `[fetch]` | `function(string, Object): Promise&lt;Response&gt;` | the host's fetch, for a view given by its address |
| `[headingLevel=2]` | `number` | the level of the view's title (1 to 5); panels are one below it, sections and groups one more, never past 6 |
| `[panelLevel]` | `number` | the level of every panel's title (2 to 6), for a host page whose own outline puts panels below its sections (a title h1, panels h3): a group's title (and a section's heading) then sits one level above its panels and the panels inside an untitled group or a section stay at this level, a titled group nests as ever (default: panels one below the title, a group nests one deeper) |
| `[label]` | `string` | the region's accessible name (default: the title) |
| `[locale]` | `string` | how times are printed (default: the page's) |
| `[libraries]` | `Object&lt;string, Object&gt;` | the libraries a kind draws with, given by the host (drishti-chart, drishti-graph); else the ones on the page, else loaded by drishti-core's loader the first time a view has such a panel |
| `[geo]` | `(function(): Promise&lt;Object&gt;\|boolean)` | the map helper of map panels (world, region, find, option, codeOf): by default drishti-chart's geo part (loaded the first time a view has a map, with the vendored Natural Earth shapes); a host's own function overrides it; false: no maps (a map panel says so in words) |
| `[mapsBase]` | `string` | the folder of the map shapes for the default helper (default: the static root's vendor/echarts/maps/) |
| `[gl]` | `function(): Promise&lt;void&gt;` | loads the 3D engine for a surface's 3D view |
| `[host]` | `{notify: ?function(Object, Object): void, run: ?function(Object, Object): void, bind: ?function(Object): *}` | the host's hooks for the screen's state and effects (contract 1.2). notify(effect, where) shows a notify effect {do, text, tone}; run(effect, where) runs a host effect {do, action, with} (Elements never runs one); bind({state, params}) is the next bind after a click wrote state: state is every value as text (null: cleared, its default stands), params the same as state.&lt;id&gt; request parameters; it answers the new ViewModel (or a promise of one), of which only the panels the changed states' reads name are drawn again (req.panels names them, null for the whole view: a host may ask its server for only those). Without bind the values are kept and nothing is drawn again (a control's change re-reads a view given by its address). where is {panel, trigger, mark}. |
| `[overlay]` | `function(string, {state: Object, params: Object}): (Array\|Object\|Promise)` | contract 1.5: binds an overlay when it opens: the host asks its server for the overlay's panels (a bind request that names `overlay=&lt;id&gt;` with the state) and answers them (an array of PanelViews, or an object with `panels`); without it the overlay is drawn from the panels the ViewModel holds. host.post({panel, trigger, values}) posts a form (the host sends it with its own sign-in) and answers the FormAnswer; host.file(file, {accept, field, panel}) keeps a file a `file` field was given and answers its handle (text); the painter never uploads one |
| `[rdp]` | `function({table: string, query?: Object, base?: string}, {asOf: *}): Object` | the page's source of a Data Protocol table for a dataset `{rdp: {table, query?, base?}}`: makes the drishti-data rdpSource (the view's as-of value is given while it reads the past); drishti-views imports nothing of drishti-data. Without it such a dataset's panels say so |
| `[asOf]` | `(boolean\|Object)` | the view follows an as-of control: true (the page's shared bus) or a bus (or {bus}) that carries asof.changed; a past value marks the view historical (dv-historical, a banner line, the historical event) and, when it says actionsDisabled, refuses what writes (the blocked event); handle.past is the state (set(on, {value, actionsDisabled}) by hand). A ViewModel with historical: true starts so |
| `[live]` | `import('./drishti_views-live.js').LiveOptions` | the view's live stream over drishti-events (subscribed after the first paint) |
| `[controls]` | `(string\|Object&lt;string, *&gt;\|boolean)` | the view's controls (ViewModel.controls) are drawn by the painter with drishti-inputs' components (in the bar under the title line, a side bar or a panel's header); a query text ("legs=2&ctl.when=2026-01-01..") or an object gives the values the reader had set (sent with every bind and added to a view's address); false: none drawn (the host draws its own and calls change()). A pick runs the control's change effects, then the host's bind with every value the reader set (ctl.&lt;id&gt;); without bind, a view given by its address is read again with them. The control-change event {control, value, values, query} tells the host first. |

#### `ViewIssue` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `level` | `('error'\|'warning'\|'note')` | an error makes the view invalid; a warning and a note are drawn past |
| `code` | `string` | what kind of problem: type, required, enum, const, unknown-field, any-of, one-of, pattern, minimum, maximum, max-items, max-length, format, view.version, key.forbidden, limit |
| `path` | `string` | where, as a path into the view ("panels[2].data.rows[0]"; "" is the view itself) |
| `message` | `string` | what is wrong, in words |
| `[fix]` | `string` | what to write instead |

#### `ValidateOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[strict=false]` | `boolean` | unknown fields and unknown words of a closed list are errors (a producer's own tests) |
| `[as='view']` | `('view'\|'frame')` | what the value is: a ViewModel or a frame of its live stream |
| `[limits]` | `{panels: number, strip: number, depth: number}` | bounds other than LIMITS |

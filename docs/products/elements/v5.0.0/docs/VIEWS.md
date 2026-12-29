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
# Whole screens: the views libraries

Whole screens from a **ViewModel** (contract 1, its schema in [CONTRACTS.md](CONTRACTS.md#the-viewmodel-the-views-libraries)): a title line, a
strip of figures, panels of twenty-nine kinds (the twenty-two of contract 1: label and value pairs, status chips, a metric, markdown, links, a timeline, tables, a
ladder, a pivot, tabs, lines and areas, bars, a gauge, a surface, a waterfall, a histogram, a scatter, candlesticks, a graph, a map; then `grid`, `tree` and `chart`, which read datasets, and `live`, `treemap`, `bullet` and `form`) and a
layout. In those panels the painter computes and formats nothing: every figure is the producer's text. Contract 1.1 adds **datasets**:
rows by name, with raw values the painter formats by each field's format, read by `grid`, `tree` and `chart` panels (4 below).

**1. Paint a view**

```js
const [views] = await Drishti.elements.load(['drishti-views-core', 'drishti-views-kinds']);   // the painter and the standard kinds
const handle = views.paint(document.getElementById('orders'), '/views/orders.json');   // or a ViewModel object
handle.on('link', (e) => console.log(e.detail.link));          // a link the page resolves (options.links.href makes it an address)
handle.on('pick', (e) => console.log(e.detail.pick));          // a table row with a pick
```

The view draws inside a shadow root (`shadow: false` draws into the element). A chart, a graph or a map loads the chart (and
the graph) library the first time a view has one; a page of words and tables never loads a chart engine. A map draws out of the box (see
[Maps](#maps)).

A host that styles the view itself passes `sheets` (constructable `CSSStyleSheet`s): they are adopted by the view's shadow root, or by
the root the element is in, and the painter links no stylesheet at all, so a host page whose `style-src` refuses links still draws. The
chart engine is loaded the first time a view has a chart: the vendored copy by default, or the host's way with `engine: () => promise`
(a Trusted Types policy, say).

`tableTools: { filters: true, chart: true }` gives every table the reader's tools: a funnel on each column heading (the column's values
with their counts, a search, Select all, and on a number column a condition such as `> 1m` or `<= 250k`; the filters combine across
columns and with the filter box, survive a patch, and are cleared from the table's bar), and Chart any table: the rows as shown
(filtered, sorted) open as a chart in a dialog beside the table, never a new window, with the kind (bar, line, area, pie, scatter), what
goes across and the series to choose, and the chart card's data table and export (`drishti-chart-core`'s `openTableChart`, which a page can call
on any rows). A grid's "Chart the range" (its context menu) opens the same dialog. The view raises `filter` and `chart-table` events.

`tableTools: { tree: true, menus: true }` gives tables the parts of Drishti's console. **tree**: a table whose rows have `children` (and no row pick,
event, drill place or row action, and no `select: multi`) is drawn by the table tree of `drishti-tree-grid`, loaded when the table is drawn (by `drishti-views-tabletools`): the
tree grid (the grid's tree data, with the grid's own column menus: sort among siblings, hide, pin) or the org chart of the same rows, a switch between
them (`Tree grid`, `Org chart`, `aria-pressed`), a filter box that keeps the rows that match and their ancestors, and the footer (the producer's `total` and
`more`). A chain (one top row, one child each) opens as the org chart, any other as the grid, unless `data.mode` is `grid` or `org`. Every cell is the
producer's own (text, tone, link, mask); nothing is summed, and the filter only shows and hides rows. The mode, the open rows and the filter survive a patch.
**menus**: a menu button on each column heading of a flat table (sort ascending or descending, clear the sort, hide the column, pin the columns up to this one so
they stay in view, show every column), a menu of the ARIA pattern (Up, Down, Home, End, Enter, Escape). The pivot button of a table that names its source
(`data.pivot.source`, the host's `links.pivot`) stays beside either drawing. Both tools are off unless the host asks; the view raises `columnmenu` events.

A view's `controls` (filters, inputs, toggles) are drawn by the painter with `drishti-inputs-core`'s components, in the bar under the title line,
a side bar or a panel's header. A pick tells the page first (`control-change`: `{control, value, values, query}`), runs the control's
effects, then asks `host.bind` with every value the reader set (`ctl.<id>`) and draws again only the panels the control reads; a view
loaded from an address and given no `bind` is read again with the values. `controls: 'legs=2'` gives the values the reader had set
(`<elements-view controls="legs=2">`); `controls: false` leaves the drawing to the page, which calls `handle.change(id, value)`.

`ViewModel.selects` makes a panel pick a control: a table row that carries a `pick`, or a bar, in a panel a `selects` entry names sets that
entry's `by` control when clicked (Enter or Space from the keyboard); the same value again clears it. The click goes through the control's
change as a pick of the control itself would, and the rows or bars holding the control's value are marked `aria-selected`. A control with
`remember` keeps its value through `options.remember` (`get(key)`, `set(key, value)`; without it, the browser's local storage), and a
remembered value the reader has not overridden is applied once, together with the others, in one request.

```js
const handle = paint(el, vm, { controls: 'legs=2', host: { bind: (req) => fetch('/views/trade/MX-1?' + new URLSearchParams(req.params)).then((r) => r.json()) } });
handle.on('control-change', (e) => history.replaceState(null, '', '?' + e.detail.query));     // the page keeps its own address
```

**2. The element**

```html
<elements-view src="/views/orders.json" density="compact" panels="summary,orders"></elements-view>
```

Or set `.viewModel` (an object) and `.options`; an inline `<script type="application/json">` child is a view in a one-file page.

**3. Live**

```js
const events = Drishti.elements.events_link.connect('/events', { namespace: 'my-app.' + userId });
paint(el, '/views/orders.json', { live: { events: events } });            // topic views.<the view's id>
paint(el, '/views/orders.json', { live: { url: '/views/orders/stream', raw: true } });   // a plain SSE stream: events view and frame
handle.patch({ seq: 4113, generation: 0, patches: [{ op: 'strip', index: 0, cell: { label: 'Booked', text: '18,432,850' } }] });  // by hand
```

Frames that arrive faster than the page paints are conflated; a hidden page catches up in one paint when shown.

**4. Datasets: grids, trees and charts (contract 1.1)**

```js
paint(el, {
  contract: '1.1', /* ref, title, strip, keys, provenance, timings as usual */
  datasets: { trades: { key: ['id'], fields: [{ name: 'id', type: 'string' }, { name: 'desk', type: 'string', label: 'Desk' },
                                               { name: 'notional', type: 'number', fmt: 'amount0' }],
                        values: [['T-1', 'Rates', 2500000], ['T-2', 'FX', 700000]] },
              positions: { pages: { url: '/api/positions', size: 500 } },          // or server: { url }, arrow: { url }, name: 'positions'
              org: { name: 'org' } },
  panels: [{ id: 'trades', kind: 'grid', title: 'Trades', data: { dataset: 'trades', group: ['desk'], sort: [{ field: 'notional', desc: true }] } },
           { id: 'by-desk', kind: 'chart', title: 'By desk', data: { dataset: 'trades', type: 'bar', x: 'desk', y: [{ field: 'notional', agg: 'sum' }] } },
           { id: 'tree', kind: 'tree', title: 'Books', data: { dataset: 'org', node: 'id', parent: 'parent', label: 'name', mode: 'grid' } }]
}, { data: { org: rows, allow: ['https://data.example'] } });       // rows the page hands by name; origins a dataset may be read from
handle.patch({ seq: 9, patches: [{ op: 'rows', dataset: 'trades', update: [{ id: 'T-1', notional: 2600000 }], remove: ['T-2'] }] });
```

A grid draws only the rows in view (a pages or server dataset is read a window at a time), groups, sorts and pivots in the browser
(`pivot: {rows, columns, values: [{field, agg}]}`); a tree draws in its four modes (`grid`, `org`, `sunburst`, `icicle`); a chart (`bar`,
`line`, `area`, `scatter`, `pie`, `donut`, `heatmap`, `histogram`, and from contract 1.7 `combo`, `funnel`, `box`, `calendar`) combines the rows per `x`, `by` and `split` when a measure has an `agg`
(`sum`, `count`, `min`, `max`, `avg`, `first`, `last`, `distinct`), keeping the `limit` largest categories. Panels naming one dataset share
it, and a `rows` patch reaches all of them. Each library is loaded, and its sheets adopted into the view's shadow root, the first time a
view has such a panel. `handle.dataset(name)` answers a dataset (its fields and the rows it holds). A map panel's `points`
(`{label, lat, lon, value, text, link}`) are drawn as bubbles. The builders write datasets too: `view('Desk').dataset('trades', rows,
{ key: 'id', formats: { notional: 'amount0' } }).grid('Trades', { dataset: 'trades' })`, `frame(9).rows('trades', { update })`; a view
is stamped `1.1` only when it uses what 1.1 adds.

**Chart types and keys of contract 1.7.** One option builder draws a chart panel and a report visual: drishti-chart's report part (`panelVisual` arranges the panel's type, fields and
the rows of its dataset into the visual and the answer `reportOption` draws). `type` takes `combo` (`y` as bars, `secondary` as lines on a second axis), `funnel` (`x` the stage, one `y`, in the order of the
rows), `box` (`y` is five fields: min, q1, median, q3, max, the server's) and `calendar` (`x` a date, one `y` shades each day). The keys each name a field of the rows (the server wrote the
figure): `split` (a small chart per value), `highlight` (a number: the part of the first `y` that belongs to the linked selection, drawn over the whole, which fades), `toneBy` (a text: the tone word of the mark,
drawn in the theme's colour of the word; an unknown word keeps the series' colour) and `selected` (true on the marks that stay; the others fade). A `histogram` and a `scatter` keep drishti-chart's own kinds.
A chart draws in an element of class `dv-report-chart`; a click or the keyboard's Enter on a mark raises `point` with the field and the value.

**A figure with its own format (Rachana 1.8, no new contract).** A chart's figure may carry its own `fmt` (`Measure.fmt`, written `{ field, fmt }` in the Sutra): each value axis' ticks speak the format of THAT axis' first figure (a combo's second axis has its own), a mark's label and the tooltip the series' own; a figure that names none keeps the dataset field's format, and with no format at all the ticks and labels stay compact.

**A box's outliers and count (contract 1.8).** A box chart's data may carry `outliers` (a field holding, per box, a list of numbers beyond the whiskers) and `count` (a field holding the number of values the box stands for). The server worked both out: the outliers are drawn as points beside the box and the count is in the tooltip and the text alternative only. The rows of a report answer (columns 6 and 7) still draw the same way.

**The live redraw rule for patches: `liveMinMs`.** A painted view applies the frames pushed to it (`handle.patch(frame)`, a live view's frames and the streaming ops) in one animation frame, the newest strip cell, panel and provenance winning, and several `panel-replace` patches of one panel (without `datasets`) draw it once. That is up to 60 paints a second. A page that follows a fast stream gives `paint(el, vm, { liveMinMs: 250 })`: the handle then paints through `Drishti.pace`, at most once per that many milliseconds, always with the newest values, and a hidden page paints once when it is shown. Without the option nothing changes. The three rates of live data (the server's push, a client's re-asks, a client's draws) are described in the platform's architecture document, "Live data: three rate layers".

**A map that drills: `drill` (contract 1.8).** A map panel whose data carries `drill: true` zooms to a shaded country when it is clicked (its regions, loaded as a region map is) and draws a crumb, "World > Australia", whose World button leads back. The zoom is the reader's state, never a key; the painter asks nothing and computes nothing (the shading and the links belong to the world and are left behind while zoomed; the places list still opens a country's link). A map without `drill` opens the link on a click, as before. A click on a shaded place raises `point` with `{ panel, field, value, label }` (the place's code and name; `field` is the first `by` of the panel's `interact`) when the panel's `interact` names `by`, and it still drills when `drill` is on. A drilled map shades the `shade.items` whose ISO 3166-2 code is a region of the zoomed country; the world draws country codes only. The zoom crumb lives in the lazy library `drishti-chart-map-zoom`, loaded by the first map that says `drill` or has an `interact`.

**The looks of a chart (contract 1.8).** A chart panel's data may carry `labelDensity` (the percent of points labelled, 1 to 100), `labelPosition` (`outside`, `inside`, `centre`), `labelStyle` (`percent`, `value`, `name`, `name-percent`; pie, donut, funnel), `valueAxis` (`{ min, max, log, gridlines, show }`; a horizontal bar's is the horizontal axis), `categoryAxis` (`{ rotate, show }`), `legend` (`bottom`, `top`, `right`, `none`), `tones` (`{ <figure or value of by>: <tone word> }`; the theme owns the colour through `env.toneColour`, and `toneBy` wins for the mark it names; on a heatmap or a calendar a figure's tone sets the hue of the scale) and `multiples` (`{ columns, max, sharedAxis }`, with `split` the field). They are copied to the report part's format unchanged, so a chart panel and a report visual of the same keys draw the same; a chart that carries none draws exactly as before. The live chart carries none (the server refuses them with `RCH-2023`).

**The width of a live chart's buckets: `bucketMs` (contract 1.8).** A chart panel that follows a live table and carries `bucketMs` asks the table for rows already combined into buckets of that width (`query.bucket = { x, ms }`; the server combines them with the chart's `agg` on every re-ask) and says the width in a chip over the chart ("5s buckets"). The painter adds nothing up.

**A chart that follows a live table: `last` (contract 1.7).** A chart panel whose dataset carries `live` and whose data carries `last: { choicesMs, defaultMs }` is drawn from the newest rows of the table (the dataset's `live.window`, at most 5,000) and followed with drishti-linked-live's `LiveChart`. Over the chart: the window chips the panel wrote (the default pressed; the window is counted back from the newest x held, never from the page's clock), **Pause** (the chart keeps the rows it shows and says how many came since; Resume draws them: the reader's state, never a key) and a status chip, Live, Paused or Stale. When the table's schema says `stale` (or `paused`) the chip and a banner say so, the line is drawn grey and is not extended: nothing is invented. The entry's `every` is the throttle. The host gives the page `options.tables(ref)` as it does for a live panel.

**An explorer: `pivot` on a live or grid panel (contract 1.7).** A live panel whose data carries `pivot` (and a grid whose pivot carries `fields`, `chart` or `heat`) shows a field bar over the grid's pivot: the Rows and Columns chips (click or Left moves a chip toward the front, Right back, Delete or the × removes it, `+ field` adds one of `pivot.fields`, at most four levels each), a **Grid / Chart / Both** switch (the reader's state) and the line "pivots the followed window (the newest rows the panel holds, at most 5,000), never the whole table". The pivot is the grid's own, computed in the page over the rows the panel holds (the server computes the figures of the rows themselves; the page only regroups them). A pivot that writes no value sums the first figure of the dataset. The chart is drawn from the pivot's answer as written (`chart`: `bar`, `line` or `heatmap`; `heat: true` without `chart` opens the heatmap); on a phone the bar folds into one Fields sheet with the same chips.

**Field parameters (page controls that choose a field).** A control whose choice is a field or a measure (`segmented`, `dropdown` or `toggle`, options the fields) is a field parameter: the bar under the title line is its place (the controls row; on a phone it wraps), and a pick asks the host's `bind` with the values the reader set (`ctl.measure=VaR`). The host answers the view built for the choice, with the chosen field written into the chart's and the table's data (`x`, `y`, `columns`, the order), so one pick redraws every panel the control `reads` and no other; the status line says what was set and which panels were drawn again. Elements adds up nothing: the swap is the server's. The gallery's `field-parameters` demo and `tests/test_views_field_params_browser.py` are the worked case.

**5. Build a view (browser or Node)**

```js
import { view, frame, sse } from '/elements/drishti-views-spec/src/drishti_index.js';   // under Node: require('elements/drishti-views-spec/drishti_views_spec.js')
const vm = view('EMEA').title('Region · Orders', 'EMEA').ref('region', 'EMEA')
  .strip([{ label: 'Booked', text: '18,420,350', emphasis: true }])
  .kv('Summary', { fields: [{ label: 'Owner', text: 'Northwind Sales' }] })
  .hbar('By country', { bars: [{ label: 'DEU', value: 40, text: '40' }] }, { span: 4 })
  .toJSON();                                                     // checked; a ViewError names the path and the fix
const stream = sse((text) => res.write(text), { topic: 'views.EMEA' });   // Content-Type: text/event-stream
stream.view(vm); stream.frame(frame(1).strip(0, { label: 'Booked', text: '18,432,850' }).toJSON());
```

`validate(view, { strict })` checks any ViewModel; `registerKind(name, { paint })` adds a host's own kind.

## Streaming a screen

A screen can be written while it is drawn. The patch ops `skeleton`, `panel-add`, `panel-replace`, `done` and `error` (besides `strip`, `panel`, `provenance`, `deleted`, `restored` and `rows`) carry it; they are the contract's (`STREAM_OPS`, `STREAM_LIMITS`, `streamProblems` in `drishti-views-spec`) and the painter draws them (`drishti-views-core`).

| Op | What it does |
|---|---|
| `{op: 'skeleton', panels: [{id, title?, height?}]}` | reserves the places of the panels that are coming, in order, each with the height it will have (a box with its title, marked `aria-hidden`); a place already reserved or drawn is left as it is |
| `{op: 'panel-add', panel, datasets?}` | draws the panel in its reserved place (the height is held until `done`, so nothing below it moves), or at the end of the stream; a panel with that id already drawn is drawn again in its element. `datasets: {name: Dataset}` (the contract's Dataset) are added to the view before the panel is drawn, so a streamed `grid`, `chart`, `tree` or `live` panel finds its data; a name the view has keeps its rows |
| `{op: 'panel-replace', panel, datasets?}` | the same (datasets included): a panel drawn again keeps its element, its focus and its place; one not drawn yet is drawn |
| `{op: 'error', message, place?}` | says the words as text (`role="alert"`) in the place of the panel whose id `place` names (text), or at the end |
| `{op: 'done'}` | ends the stream: the busy mark (`aria-busy` on `.dv-stream`) goes, places nobody filled are taken away, the held heights are released, and the view emits `stream` `{done, panels, unfilled}`; later streaming ops are ignored |

Streamed panels are the painter's own frames, so a streamed panel's links, keys and states are those of a painted one. Streaming ops are applied in the order they arrive (they are not conflated). The limits: 200 panels per stream, 200 places per skeleton, 500 ops per frame, a place's height up to 4,000 pixels, an error message up to 500 characters, 20 datasets per op and 50,000 inline rows per dataset; an op that passes one is refused in words (the `error` event, code `view.stream`, with `problems`) and draws nothing. Reduced motion stops the shimmer of a reserved place.

A dataset name the view already has keeps its rows: a panel sent again with other columns under the same dataset name is drawn over the first rows,
and the stream's end says `matched: false`. A host that sees that in the end paints the whole view again (`paint(el, vm)`); a later release may let
`panel-replace` replace the panel's own dataset.

**Contract 1.6 in the painter.** `Grid.rowModel` is drawn: a grid panel names the row model it is held by (`rowModel`, one of the words the grid knows;
another word is left to the grid's default, and a server source is its own model). `everyMs`, `tail` and `flash` are drawn (the live chart's
throttle, the tail and the flash of changed rows). `Dataset.feed` (a `FeedState`) is drawn as one chip in the head of a `grid`, `chart` or `live` panel that
reads the dataset: **Feed waiting**, **Feed stale** or **Feed off**, the reason as its title, in the chip style of the live chart (`dv-chip`, tone `warn` for
waiting and stale, `muted` for off); a feed that is `live` shows no chip. The words are the view's (`feedWaiting`, `feedStale`, `feedOff`); the state is
the host's, as the view was built, and nothing in it names a source, a tool or a cursor.

## Flow kinds, Data Protocol datasets and lazy panels (contract 1.4)

Four kinds read a dataset the way `grid` does, every value of `panel.data` being a **field name** of the dataset; a row click fires the panel's row
event (`select`: `{panel, dataset, keys}`); a rows patch reaches the component by transaction (no new mount, focus kept); a restricted value is the
one chip; a panel that names a field its dataset lacks says which one. Each loads its library and adopts its sheet into the shadow root.

```js
{ id: 'trace', kind: 'spans',    data: { dataset: 'sp',    id: 'id', start: 's', end: 'e', parent: 'p', label: 'label', status: 'st', mode: 'gantt', after: 'deps' } }
{ id: 'seq',   kind: 'sequence', data: { dataset: 'ev',    id: 'id', from: 'a', to: 'b', at: 'at', label: 'label', status: 'st', critical: 'crit',
                                        participants: { dataset: 'who', id: 'id', label: 'name', group: 'team' }, statuses: { denied: { label: 'Denied', line: 'dashed', end: 'cross' } } } }
{ id: 'talk',  kind: 'thread',   data: { dataset: 'msgs',  id: 'id', author: 'who', at: 'at', body: 'body', thread: 'topic', state: 'st', states: { open: { label: 'Open', tone: 'accent' } } } }
{ id: 'kan',   kind: 'board',    data: { dataset: 'cards', id: 'id', column: 'col', title: 'title', lane: 'team', chips: ['prio'],
                                        columns: [{ value: 'todo', label: 'To do' }, { value: 'done', label: 'Done' }], counts: { dataset: 'n', column: 'col', count: 'n' } } }
```

`board.counts` names a second dataset of the host's own column counts (shown as the header number instead of the cards held). A sequence's critical
list is read when it is drawn.

**A table of the Data Protocol as a dataset.** `datasets: { trades: { fields, rdp: { table: 'trades', base?: '/data' } } }`: the page makes the source,
`paint(el, vm, { rdp: (ref, { asOf }) => rdpSource({ base: ref.base || '/data', table: ref.table, asOf: asOf || undefined }) })`. A grid pages it through
its server row model; a chart, a tree and the flow kinds read up to 100,000 rows and say "First 100,000 of N rows." when the table has more. `base` passes
the data allow-list; without `options.rdp` the panel says so.

**Lazy panels.** A panel with `load: "visible"` and no data draws its frame with "Loading" and is bound (`host.bind({panels: [ids], ...})`, or the view's
address read again) the first time it is within 200 px of the viewport; panels near together go in one call, each id once; `options.eager`, a print and
a browser without IntersectionObserver bind them all at once. The event `lazy` ({panels}) follows each bind.

**Select several rows and bulk actions.** `select: "multi"` on a `table`, `grid` or `live` panel draws a checkbox column (a table: a first column with a
"select all loaded" box in the header, the rows the filter lets through; a grid or live table: the grid's own selection) and a bulk bar above the
panel with the count selected and the panel's actions marked `bulk: true` (those are not in the header). A bulk action is disabled in the bar while nothing is
selected (a host that fires it by code with nothing selected runs it with empty `keys`, as the reference runtime's `fire` does); running it asks its `confirm` once, then runs its effects once with the selected keys (a table row's key is its `path`, else its place; a
grid's is its row id): the host's `run` hook receives them as `where.keys` and the effects see `event.keys`. `requires` is checked as for any action.
The painter reports the selection as the `select` event (`{panel, keys}`, keys in the order shown). A rebind that drops rows drops their selection.
A past view (read only) shows no checkboxes and no bar. The selection is kept by the painter, never written to the view's state.

## Untrusted words, notices and a past view

**Inert content.** Words from a source nobody here trusts (an assistant's answer, a comment, a news body, streamed output) are drawn by the
inert renderer, so that nothing in them can act. `<drishti-inert label="From the assistant" max="20000">` (property `text`) draws them in a
framed block with a label and a length cap; `inertContent(doc, text, { markup: 'basic' | 'plain', max })` answers the nodes for a host's own
frame; a `markdown` panel with `data.inert: true` draws the same way. Only nodes are built, never HTML. A link is its words and its target
as text (`the report (https://x.example/r)`, nothing to follow), an image a placeholder naming it (`[image: chart] (https://...)`), a tag or
a `javascript:` address plain text, and a bidi control, a zero-width mark or a control code a visible token with its code point
(`‹U+202E RLO›`). Past the cap the words stop and a line says how many were left out (the event `drishti:inert-truncated {length, shown}`).
No script, handler, anchor or image is ever made, so a strict content security policy is untouched.

**Notices.** A panel's `notices: [{id, text, tone?}]` are drawn by the notice slot of `drishti-values`, one polite status line under the panel's
header, each notice announced once; the live table's paused and stale words use the same slot.

**A restricted value** (contract 1.3). A view's `maskReasons` (`{word: words}`, the host's reason words) are registered when it is painted;
a Cell with `masked: {"$masked": true, "reason"?}` is `drishti-values`' mask chip, whose label is "Restricted: <words>" for a listed reason and
"Restricted" otherwise. A notice's tone `ok` is drawn good and `muted` as info. A Cell without `masked` (every 1.2 view) is drawn as before.

**A past view.** `paint(el, view, { asOf: true })` makes the view follow an as-of control: `asOf` is the page's shared bus, or a bus (or
`{bus}`) that carries `asof.changed {value, historical, actionsDisabled}` (`drishti-app`'s `AsOf`). A past value marks the view
(`dv-historical`, `data-historical`, a line in the banner naming the moment) and the event `historical {historical, value, actionsDisabled}`
fires. When the value is read only (`actionsDisabled`), the panels' action buttons and form submits are disabled and a trigger that would
write (`action`, `submit`) is refused with the event `blocked {panel, trigger, why: 'historical'}`; reading, marks and controls go on. A
ViewModel with `historical: true` starts so. The view asks nothing of the past: the host reads it (the view's address, its bind) and paints.
`handle.past.set(on, {value, actionsDisabled})` sets the state by hand.

## The handle, the options and the events

`paint(el, source, options)` answers a handle. `source` is a ViewModel, an address, or a `Response`. Painting into an element again disposes the
handle that was there.

| Member | What it does |
|---|---|
| `handle.ready` | a promise, resolved when the first paint is done (every panel drawn or in a state) |
| `handle.viewModel` | the ViewModel as it stands, patches applied |
| `handle.update(source)` | a new ViewModel (or address) for the same container; answers the new `ready`. A ViewModel of the shape already painted (the same panels of the same kinds in the same order; the same title, controls, layout and datasets) is drawn into the panels in place: the chart, the table and the controls keep their elements, the strip, the provenance and each panel's content change. Any other is built from nothing |
| `handle.patch(frameOrPatches)` | applies a frame `{seq, generation, patches}` or a list of patches in the next animation frame; `false` when the frame was dropped (not newer than the last applied) |
| `handle.panel(id)` | `{element, body, panel, state}` of one panel, or null |
| `handle.dataset(name)` | a dataset (its fields and the rows it holds), or null |
| `handle.on(name, fn)` | listens to an event; answers a function that stops listening |
| `handle.back()` | steps back to the view before the last one a link opened in place; `false` when there is none |
| `handle.fire(panel, trigger, mark, values)` | fires a trigger as a click does (`row-click`, `bar-click`, `point-click`, `submit`, `cancel`, `action`); answers `{effects, problems, state}`; a panel, trigger or mark the screen does not have runs nothing and answers `RCH-5001` |
| `handle.change(control, value)` | a control's change, as the painter's own controls call it; for a host that draws its own (`controls: false`) |
| `handle.stateValues`, `handle.controlValues`, `handle.controlQuery()` | the screen's state values by id; the control values the reader set, by id and as query text (`ctl.legs=2&...`) |
| `handle.metrics()` | paints, patches applied, ignored and dropped, and the time to ready |
| `handle.dispose()` | stops the stream, disposes every component and empties the container |

Also exported: `validate(viewModel, { strict })` answering `{ok, issues}` (an issue names its level, code, path, message and fix), `registerKind(name, def)`,
`view()`, `frame()`, `sse()` and `define({ tag })`, which registers `<elements-view>` under another name.

**Options.** Every one has a default.

| Option | Meaning |
|---|---|
| `shadow` (true) | draw inside a shadow root; `false` draws into the element, styled by the page's sheets |
| `sheets` | constructable `CSSStyleSheet`s the host builds; adopted by the view's root, and no stylesheet is linked |
| `density` | `comfortable`, `compact` or `terminal`; default the page's |
| `locale`, `messages` | how times are printed; the painter's own words over the bundled English |
| `header` (`full`) | `full`, `strip` or `none`: how much of the title line and strip is drawn |
| `panels` | draw only these panel ids |
| `validate` (`warn`) | `off`, `warn` (paint, list the issues in the console and the `issues` event) or `refuse` (do not paint an invalid view) |
| `complete` (false) | fill the fields contract 1 requires and the producer left out, on a copy, before checking |
| `keys` (false) | the view's function keys answer the keyboard (inside the view) |
| `links` | `{ href(link), resolveView(link) }`: an address for a link (else a button that raises `link`), and the ViewModel, address or promise a link to another view opens in place |
| `fetch` | the host's fetch, for a view given by its address |
| `data` | `{ allow: [origins or 'any-https'], <name>: rows, Arrow bytes or a data source of `drishti-data-core` }` for datasets |
| `live` | `{ events, url, topic, raw, resync, connect }`: the view's stream (3 above) |
| `controls` | query text or an object of the values the reader had set; `false` draws none |
| `host` | `{ notify, run, bind, check, confirm, allowed }`: the host's hooks for effects, the next bind, a form's check, a confirmation and a button's right |
| `libraries`, `engine`, `gl` | the libraries a kind draws with, the chart engine's loader and the 3D engine's loader, when the host loads them its own way |
| `geo`, `mapsBase` | the map helper and the folder of the map shapes ([Maps](#maps)) |
| `tableTools` | `{ filters, chart, tree, menus }`: column funnels, Chart any table, the tree grid and org chart of tables with children, column menus |
| `label` | the region's accessible name (default: the title) |

**Events** (on the handle, and as DOM events `elements-view:<name>` on the container; `link` and `key` are cancelable): `ready`, `error`, `issues`,
`link`, `key`, `patch`, `navigate`, `pick`, `select`, `point`, `filter`, `chart-table`, `control-change`, `state-change`, `notify`, `host`, `refused`,
`bound`, `drawn`, `dispose`.

**The element.** `<elements-view>` reads the attributes `src`, `density`, `header`, `panels`, `locale`, `validate`, `label`, `live`, `complete` and
`controls`; `.viewModel` and `.options` are its properties, `.handle` the handle once painted, and it raises `elements-view:painted`.

## The card of a mark and the star of bookmarks (Rachana 1.6 keys, E5-3)

A host that reads a Sutra with the analytic profile carries three things the ViewModel does not: a panel's `tooltip` page, its `drill-to` page and the document's `bookmarks`. The painter draws them for the host (the overlays part, loaded the first time):

- `handle.markCard({ id, title, mark: {field, value, label}, anchor, ask(mark) | panels, drill: {page, field}, onFilter })` opens one card. Phone: a bottom sheet with a scrim. Wide screen: a card beside the mark. It is opened by the host on a tap or Enter on a mark. The panels are the tooltip page's ViewModel panels as the server answered them. Buttons: Drill through (the host effect `analytic.goto-page` with `{page, field, value}`), Filter page (only with `onFilter`) and Close; Escape closes and gives the focus back.
- `options.bookmarks = { list: [{name}], current, save }` draws one star button in the page header. Choosing a saved view runs the host effect `analytic.apply-bookmark` with `{name}`; Save current view emits `bookmark` with the view state.

Hosts run both effects through `options.host.run` (and the `host` event); Elements applies nothing itself.

## State and effects (contract 1.2)

The painter keeps the ViewModel's `state[]` and, on a click, runs what the clicked mark carries, never evaluating an expression: a mark's `set`
(or its `on` list: `set`, `toggle`, `clear`, `notify`, `host`, each already evaluated for that mark) comes in the ViewModel. A row, bar, event, figure
or chart point that carries effects is clickable (the pointer, the keyboard: Enter or Space). A trigger fired on a panel, trigger or mark the screen
does not have runs nothing and answers `RCH-5001`.

`set`, `toggle` and `clear` change the values; `notify` and `host` go to `options.host.notify` and `options.host.run` (and the `notify` and `host`
events) and are never run by Elements. Then `options.host.bind({state, params, changed, panels})` is called with every value as text (`params` as the
`state.<id>` request parameters; a cleared state is `null` in `state` and absent from `params`: its default stands) and answers the next ViewModel;
only the panels the changed states' `reads` name are drawn again (a `reads` that is missing draws the whole view), then `state[]` is taken from it and
`bound` is raised. Without `bind` the values are kept and nothing is drawn again. Triggers run one after the other.

A `form` panel is `drishti-inputs-forms`' Form drawn from its fields (starting values from the ViewModel's `initial` result) with Submit and Cancel. A submit
hands its values to `options.host.check({panel, form, values})`, which answers the problems the Rachana runtime found (the rules are never evaluated
in the browser): any problem refuses the submit, shown at its field, and nothing runs; otherwise the `submit` effects run with `event` the values
(`set` takes `event.<field>`, a `host` effect's `withEvent` arguments are filled from them). `cancel` runs without checks. A panel's `actions` are
buttons in its header: `confirm` asks in a dialog first (or `options.host.confirm(text)`), and a `requires` is enabled only when
`options.host.allowed(name)` answers `true`: with no hook, or any other answer, the button is disabled; a page that wants every button passes
`allowed: () => true`. A control's `on.change` runs through `handle.change(control, value)`.

## States and errors

A panel is drawn in a frame that keeps its place, so one panel's trouble never moves another. The frame's `data-state` is one of `ready`, `error`
(with the producer's words), `denied` (no access, in words), `waiting`, `computing` (the last result stays under a quiet progress line), `failed`,
`stale`, `empty` (calm, no alarm) and `unknown-kind` (drawn as a titled panel that says so). A panel whose painter throws is drawn in its `error`
state, the `error` event says `panel.paint` with the panel's id, and the others are drawn.

| What went wrong | What the reader sees | The `error` event's `code` |
|---|---|---|
| the ViewModel is not valid (with `validate: 'refuse'`) | a card naming what is wrong, the path and the fix | `view.invalid` |
| a major version the painter does not draw | the card says so | `view.version` |
| the address could not be read | the error's words | `view.fetch` |
| the live stream failed | the view keeps what it shows, marked stale | `view.live` |
| a form's `host.check` threw | the form is not submitted | `view.check` |
| the host's `bind` threw | the controls say so; the view stays as it was | `view.bind` |

## What a view may do

A ViewModel may come from a server the page does not control. It can make the painter draw text and shapes and offer links and actions. It cannot run
code, load code, style the page, or reach an address the host did not allow.

- Every string is written as text; the painter never assigns `innerHTML` and evaluates nothing. Markdown is parsed into DOM nodes by the library's
  own small parser; raw HTML in it is printed as text.
- A link's address is made safe first (`javascript:`, `data:` and the like are refused), and a click raises the cancelable `link` event: the host
  decides. An action raises an event and stops; a `confirm` is asked in a dialog; the host's `allowed(name)` enables a button that needs a right.
- Addresses the painter fetches (a dataset's `arrow`, `pages` or `server`) must be on the page's origin, the view's origin or an origin in
  `data.allow`; others are refused.
- Bounds: a view may hold 200 panels, 24 strip cells, tabs nested 4 deep and 50,000 inline rows per dataset; beyond them the validator reports a
  `limit` issue. The keys `__proto__`, `constructor` and `prototype` are refused anywhere in a view or a frame.
- The view draws inside a shadow root by default, so a ViewModel's names cannot collide with the page's, and it needs no inline script, no inline
  style and no `unsafe-eval` (the sheets are constructable and adopted).
- Who may see what is the producer's job: a value a reader may not see is absent or masked before it is sent; the painter has no way to unmask one.

**6. Dense screens: layout.density, layout.large and place hints**

A home screen as dense as a launchpad is written in the ViewModel's free `layout` object; nothing else in the contract changes, and a
view without these keys draws as before.

```js
layout: {
  density: 'compact',                                            // the dense look: 6 px gutters, slim panel headers, rows of about 21 px
  areas: ['kpi kpi', 'var exc', 'go go'], columns: [2, 1],         // the picture, as before
  large: { areas: ['kpi kpi kpi', 'var exc bt', 'go go go'], columns: [2, 1, 1] },   // the picture from 1,600 px of container width on
  place: {
    kpi: { area: 'kpi', present: 'tiles', draw: { Trend: 'spark', Change: 'toned', Use: 'bullet' } },
    var: { area: 'var', rows: 8, draw: { '30d': 'spark', Use: 'bullet', State: 'chip', Days: 'strip' } },
    bt:  { area: 'bt', draw: { '250 days': 'strip' } },
    go:  { area: 'go', present: 'chips' } } }
```

* `density: "compact"` puts `.dv-dense` on the view's root: narrow gutters and padding, a 22 px panel header (the title in small capitals,
  its tags on the same line), table rows of about 21 px in 11.5 px type, figures in the mono face; light and dark from the theme's tokens.
  An empty table is one line of its `emptyLabel` under the header. The paint option `density` stays what it was (`data-density`).
* `large: {areas, columns}` is a second picture, drawn when the container is at least `WIDTHS.large` (1,600 px) wide: the same rules as
  `areas` (rows of names, equal rows, columns as weights). An area only `large` names takes the panels placed in it; below 1,600 px those
  panels are drawn under the picture across its width. A `large` that leaves out an area with panels is not used.
* `place[<panel>].present` draws a `table` panel another way, in a bare frame (its title stays its accessible name): `tiles` (each row a
  tile, up to ten across: column 0 the label, 1 the value, 2 the change, a `spark` or `bullet` column under them, the other columns one
  caption joined by " · "), `line` (each row an inline "label value" in one slim line that wraps; a `chip` column is a tone dot and its
  words) or `chips` (the panel's title, then each row's first column as a chip: a launch bar). A row with a `row-click` effect or a `pick`
  is clickable (Enter and Space too) exactly as a table row is.
* `place[<panel>].wrap` lists the header labels of free-text columns (`wrap: ['Why']`): their cells wrap (at least 12 em wide) instead of
  being cut. Every other cell carries its full text as a `title`, so a cell the width cuts reads in full on hover; a table wider than its
  box shows a soft edge on the side that has more to scroll to (the box is keyboard focusable: Down on it goes to the first row that can be picked, Up and Down move between those rows, Home and End go to the first and last; Enter or Space picks the focused row, and Space ticks the row of a table that selects many).
* `place[<panel>].draw` maps a column's header label to how its cells are drawn; the text is the server's, and a text that does not read
  is printed as it is:

  | draw | the cell's text | drawn as |
  |---|---|---|
  | `spark` | numbers, oldest first: `"40 41 39 42"` | a sparkline (`drishti-visual`'s), read "from 40 to 42" |
  | `bullet` | a ratio of a limit and an optional tone: `"0.94 warn"` | a 56 px bar filled to the ratio (a mark when over 1) and `94%` |
  | `strip` | tone words (`ok warn bad muted none`) or `0`/`1` | a row of ticks (`1` a tall bad one), ten-pixel squares when 31 or fewer; read "3 of 250 bad" |
  | `chip` | words and an optional trailing tone: `"Breach bad"` | a chip in that tone (else the cell's tone) |
  | `toned` | the same: `"+6.2m pos"` | the words as plain text in that tone |

  The tones are `ok warn bad accent muted pos neg`.
* `place[<panel>].rows: n` shows at most n rows in the table's box, which then scrolls inside (the heading row stays).


## Maps

Maps come with Elements: the world's countries (Natural Earth 1:110m, the small ones as points) and every country's first-level regions
(Natural Earth admin-1, simplified: the United States' states with Alaska and Hawaii as insets, Canada's provinces and territories, India's
states, and so on), vendored under `vendor/echarts/maps/` (public domain, [VENDOR.md](../vendor/VENDOR.md)). Nothing comes from a tile
server or a CDN; each file is read from your own server the first time a map needs it, and cached for the page.

**A map panel in a view** draws with no setup: the painter loads **`drishti-maps`** (the map helper, about 14 KB)
and only the shapes that map needs, the first time a view has a map.

```js
paint(el, { contract: '1.0', ref: { kind: 'book', id: 'B-1' }, title: { id: 'B-1' }, panels: [
  { id: 'world', kind: 'map', data: { mode: 'world', highlight: 'GB', shade: { label: 'Exposure', items: [{ code: 'USA', value: 420 }, { code: 'DEU', value: 130 }] },
    link: { kind: 'country', template: 'country/{iso3}', codes: ['USA', 'DEU'] } } },          // a click raises the link event
  { id: 'us', kind: 'map', data: { mode: 'region', region: 'USA', shade: { label: 'Orders', items: [{ code: 'US-CA', value: 90 }, { code: 'TX', value: 70 }] } } },
  { id: 'ca', kind: 'map', data: { mode: 'region', region: 'Canada', shade: { label: 'Orders', items: [{ code: 'ON', value: 50 }] } } }] });
```

A country is named by its ISO alpha-3 or alpha-2 code or its English name; a region by its ISO 3166-2 code (`US-CA`), the code without its
country (`CA` on the United States' map) or its name. The options: `mapsBase` (the shapes are elsewhere; default the static root's
`vendor/echarts/maps/`), `geo` (a function that resolves with your own map helper of the same shape: it overrides the library) and
`geo: false` (no maps: a map panel says so in words). A page that gives its libraries itself (`libraries`) gives the helper too, under the key `'drishti-maps'`
(and a page library under its registry key, `'views.part/<name>'`: `'views.part/shell'`, `'views.part/pages'` ...).

**The map helper itself**, for a page that draws its own maps (a choropleth and a layer of bubbles at places or at a longitude and
latitude):

```js
const P = await Drishti.elements.load('drishti-maps');
const G = P.geoHelper(), us = await G.region('USA');               // G.world(), G.region(iso3), G.find(world, 'DE'), G.place(us, 'CA')
echarts.init(el, null, { renderer: 'svg' }).setOption(G.option({ level: 'region', geo: us,
  items: [{ code: 'NY', value: 650 }], bubbles: [{ lon: -149.9, lat: 61.2, value: 40, name: 'Anchorage' }] }));   // Anchorage in the inset
```

`G.project(geo, lon, lat)` places a point on a level's map and `G.bounds(geo)` gives its boxes. The projections: Equal Earth for the world,
Albers for the United States and for Canada, a conic fitted to any other country. The chart's own `map` kind (`new Chart(el, { kind:
'map', ... })`, with its ranking, table and drill from the world to a country's regions) reads the same shapes. A packed page
(`cli.py pack --libs chart-maps --maps world,USA`) carries the shapes you name and the helper.


## The page chrome: the Shell

A page's chrome is the host's, never a view's: the top bar, the menus, the account, the section tabs, the footer. The **Shell** (`drishti-views-shell`,
loaded only by a page that asks for it) draws that chrome from the **shell model** a host's
server builds once per request, and reads what a view's `page` asks of it (contract 1.5: its title, breadcrumb, current section, notices, head
tools and chrome mode). An embedded view, a streamed fragment and a generated answer ignore `page` and lose nothing of the body.

```js
const S = await Drishti.elements.load('drishti-views-shell');
const shell = new S.Shell(document.body, { model: shellModel, page: viewModel.page, mainId: 'main',
  routes: { home: '/', command: '/go?q={q}', approvals: '/approvals', bell: '/inbox', asof: '/asof?d={date}&k={known}&next={path}' } });
shell.on('theme', (e) => keepForThePerson(e.detail.theme));      // the theme is already in force and kept in this browser
shell.on('action', (e) => run(e.detail.effects));               // a head tool of page.tools
```

**One icon library.** Every icon of Elements (a panel's, an action's, a tab's or an alert's `icon`, the Shell's, and a host page's own) is drawn by **`drishti-icons`**
(loaded the first time something draws an icon): Bootstrap Icons (MIT) as aria-hidden SVG in the colour of the text beside it. A name is
one of Rachana's icon names (`limit`, `breach`, `counterparty`, `gene`: `spec/1/icons.yaml` in drishti-rachana is the one table of name to Bootstrap Icons id, copied
into `tools/icons/rachana-icons.yaml`) or a Bootstrap Icons id the library has (`gear-wide-connected`); a name it does not have draws nothing and the words stay.
A host page draws one with `const I = await Drishti.elements.load('drishti-icons'); button.prepend(I.iconEl('limit'));`
(`I.icon(slot, name)` fills a slot, `I.hasIcon(name)` asks). The Shell's `icon` option is only for a host that still loads an icon font (`'bi bi-'`): it then draws the font.

* **The model** (the same JSON the host's own templates draw): `mode`, `path`, `brand` (the product's words and logo: the Shell writes no
  name of its own), `user` (signed in, display, roles, clock, links), `menus` (each item decided and marked current by the server), `section_tabs`,
  `rail`, `footer`, `public_nav`, `servers`, `packs`, `business_date`, `notices`, `themes` and `phone` (the tools a phone keeps).
* **Regions**: a skip link; the banner (the brand, the command line in a search form, the business date with time travel and Live, the
  menus as mega panels, the tools and the person's menu; signed out, the public links); the notices; the section tabs or the rail, each drawn
  only on a page it holds (`page.section`, else the address); the page's head (breadcrumb, head tools); the main region; the footer (none beside
  a rail).
* **Modes**: `full`; `bare` (the page and its notices); `embed` (the content alone, no landmark of its own: the embedding page owns them);
  `print` (a paper header and the fine print, no control). The host's `mode` wins, then a request's embed, then `page.chrome`, then the model.
* **No address of its own**: a link is the model's; a tool's address is the host's `routes` (a template of `{words}`), else a button that
  raises its event; every action is an event (`SHELL_EVENTS`; `link`, `command`, `asof`, `live`, `theme`, `fill` and `route` are cancelable).
* **Keys**: Down or Up on a menu button opens it on its first or last entry; Down, Up, Home and End move in it; Esc closes it and gives the
  focus back; Left and Right move along the row of menus.
* `<elements-shell>`: `el.model`, `el.page`, `el.options`, the `mode` attribute; events `drishti:shell-<name>`.

## Where a view sits in your page: `headingLevel` and `panelLevel`

A view draws its own headings, and a page that holds it has an outline of its own. Two options make the two agree, so a screen reader walking the
headings of the page finds one outline.

| Option | Meaning |
|---|---|
| `headingLevel` (2) | the level of the view's title, 1 to 5. Panels are one level below it, sections and groups one more, never past 6 |
| `panelLevel` | the level of **every** panel's title, 2 to 6, for a page that puts panels below its own sections (a page title at `h1`, its sections at `h2`, panels at `h3`) |

With `panelLevel` a group's title (and a section's heading) sits one level above its panels, and the panels inside an untitled group or a section stay at
this level; a titled group nests one deeper, as ever. Without it the view nests as before: panels one below the title, each group one deeper.

```js
views.paint(el, viewModel, { headingLevel: 1 });           // a view that is the whole page: title h1, panels h2
views.paint(el, viewModel, { panelLevel: 3 });             // a view inside a page section: panels h3
```

## Table tools: the tree, the menus, the funnels and Chart any table

`tableTools` is an object of four switches, each off until the host asks. They change how a `table` panel is drawn and nothing about what it holds: every
cell is the producer's own text, tone, link and mask, and nothing is computed or summed in the browser.

```js
views.paint(el, viewModel, { tableTools: { tree: true, menus: true, filters: true, chart: true } });
```

| Switch | What a table gets |
|---|---|
| `tree` | a table whose rows have children is drawn as the **table tree** of `drishti-tree-grid`: the tree grid (the grid's tree data and column menus) or the **org chart** of the same rows, a switch between the two, and a filter box that keeps the rows that match **and their ancestors**. A subtotal row stays the last child of its parent; the mode, the open rows and the filter are kept when the view is bound again. A table without children is drawn as before |
| `menus` | a menu button on each column heading: sort ascending, sort descending or clear the sort, hide the column, pin the columns up to this one (they stay in view when the table scrolls sideways) and show every column again. It follows the menu pattern of the ARIA authoring practices: Up and Down move, Home and End jump, Enter and Space choose, Escape and a click outside close and give the focus back to the button |
| `filters` | a funnel on each column heading: the column's values with their counts, Select all, a search, and for a number column a condition such as `> 1m`; filters on several columns combine |
| `chart` | Chart any table: the table's rows as shown, or a range of a grid, opened as a chart in a dialog beside it |

The tree and the menus are a library (`drishti-views-tabletools`) loaded the first time a table uses one, so a page that never asks pays
nothing for them. A table's own `search` stays beside every tool.

## Links: where a record opens

A view holds a record as a **link value** (`{kind, id, mnemonic?}`) and never an address. The page that paints the view says where a record opens, and the
painter turns the answer into an anchor.

| Hook | What it answers | Where it is read |
|---|---|---|
| `links.href(link)` | an address for a link value, or nothing | every linked cell (a table, ladder, record or strip cell, a metric), the title's links and the `links` panel; with no address the link is a button that raises the `link` event |
| `links.resolveView(link)` | a ViewModel, an address or a promise of either, painted in place with a back step | a link the page wants to open inside the same view |
| `links.route(routeRef)` | an address for a route link (`Cell.route`, a breadcrumb entry, an `alert` link, a prose `route:` address) | route links of level 1.4; the painter never builds one, and with no address the link is a button that raises `route` |
| `links.pivot(source)`, `links.sutra(name, version, ref)`, `links.connector(name, ref)`, `links.help(ref)` | an address for a table's Pivot button, a provenance Sutra, a provenance connector and a help link | the matching control; each is drawn only when the hook answers |
| `hrefOf({kind, id})` | where a record of a kind opens | the live set's record panel: its Open link (the grid; no hook, no Open link) |

A host that publishes a link map builds `links.href` from it: the map says where each kind opens for this reader, so the page writes the address in one
place, and a kind the map does not name is text (the Drishti console's `entityHref` is such a function over the map of the Data Protocol, section 4.1 of its
specification). The painter hands every address through `safeHref`: a scheme other than `http`, `https`, `mailto`, a relative path or a fragment is dropped
and the words stay.

**Another origin.** A link whose address is on another origin than the page (a record on a second Drishti, a document on another site) opens in a **new
tab** with `rel="noopener noreferrer"`: the other site gets no handle to the page. An address of the page's own origin, or a relative one, stays in the same
tab. A route link whose `RouteRef` says `target: new` opens in a new tab the same way. A link written by a person in a `prose` panel (`http:` or `https:`)
carries `nofollow` as well.

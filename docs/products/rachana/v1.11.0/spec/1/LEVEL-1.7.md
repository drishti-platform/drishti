<!-- Copyright (c) 2026 Ashutosh Sinha. Specification licence: ../../LICENSE-SPEC.md. -->
# The Rachana specification, `rachana: 1`: language level 1.7, linked brushing, the page clock and the chart words

**Normative.** This file is part of [the Rachana specification](SPEC.md): section 2.15 of its document model, kept in a file of its own so that
each file stays readable. Every convention, section number and code of SPEC.md holds here. It ships in Rachana 1.8.0 (release 1.7.0 carried level 1.6).

### 2.15 Level 1.7: linked brushing, the page clock and the chart words [since 1.7]

Level 1.7 adds the words a Sutra uses to say **which panels of a page are linked** (a brush on one filters or highlights the others) and **which
clock a table follows**. It adds names only; it never changes what a name of an earlier level means.

- **A Sutra below 1.7 that writes one of these names** is `RCH-2008`, with the usual words (2.1 rule 4).
- **Nothing here changes a Sutra of level 1.0 to 1.6**: the same text gives the same compile result, byte for byte. A Sutra of level 1.7 that writes
  none of the names gives the same view as at 1.6, byte for byte (the contract stays what it was); in the analytic profile the query slots follow the opt-in rule of 2.15.5.
- **One way** (decision GL1): at 1.7 and above the key `interact` is the only way to say which panels are linked and how. The 1.6 names `interacts` (a panel)
  and `interactions` (a page of the analytic profile) are refused (2.15.5); `selection` stays and says only how brushes combine (2.15.5).
- A Sutra names no brush state, no event, no tool and no address: it says only the words below. The painter owns the selection, the history and
  the re-asking of every figure (a brush never leaves the browser to add up rows it holds).

#### 2.15.1 `interact` at the top of a Sutra and on a page [since 1.7]

```yaml
interact: filter          # filter | highlight | none   (absent: none, as before level 1.7)
```

One word; absent is `none` (**linking is opt-in per page**). `filter`: a brush on a panel narrows what the other panels show. `highlight`: it marks what it selects in the others and narrows nothing.
`none`: no linking. With `filter` or `highlight` every panel of the page joins the one link group unless it says
`interact: none`; the panels that hold or describe other panels (`group`, `prose`, `image`, `alert`, `host`, `form`, `tabs`, `links`, `provenance`) do
not join by default. A mapping here is `RCH-2012` (the mapping is for a panel); a word that is not one of the three is `RCH-2012`.

In a Sutra of the analytic profile with `pages:` each page may carry its own `interact:` (the same three words); a page without one takes the
document's. A page word below 1.7 is `RCH-2008`; a bad word is `RCH-2301`.

#### 2.15.2 `interact` on a panel [since 1.7]

```yaml
- { id: by-desk, kind: chart, type: bar, rows: $.trades, x: desk, y: qty, interact: { brush: pick, by: [desk], group: risk, as: highlight } }
- { id: total, kind: metric, value: "count($.trades)", interact: none }
```

`none` leaves the panel out of the linking. Otherwise a mapping, every key optional:

| Key | Words | Meaning |
|---|---|---|
| `brush` | `pick`, `x` | what the panel publishes: a mark or a row (`pick`), or a range along the x axis (`x`); absent: the painter's default for the kind |
| `by` | a field, or a list of 1 to 8 fields | the fields of the panel's rows the brush is by |
| `group` | a name: lower case letters, digits and `-`, starting with a letter | the link group; absent: the page's one group |
| `as` | `filter`, `highlight` | what the others do with this panel's brush; absent: the page's word, else `filter` |

`to` is the per-pair form of the mapping: `to: { <panel id>: filter | highlight | none }` says what a brush on this panel does to that panel (`none`: it
leaves it alone); a panel it does not name takes `as`. An id that is no panel of the Sutra is `RCH-2304`; a word that is not one of the three `RCH-2012`.

**A mapping needs a linked page.** A panel mapping (a `{...}` written on a panel) on a page that does not say `interact: filter` or `highlight` (the page
says nothing, or `none`) is `RCH-2012`, in words: write `interact: filter` at the top of the page. `interact: none` on a panel of such a page is allowed and
writes nothing to the view. Other refusals, each in words: `RCH-2012` a value that is not one of the words (`brush: lasso`, `as: dim`, `as: none` (write
`interact: none`), a bad group name, an empty `by`, a panel word other than `none` such as `interact: filter`, a panel inside a tab, which takes its tabs
panel's); `RCH-2011` a key that is not `brush`, `by`, `group`, `as` or `to`; `RCH-2029` a `by` that names a field the panel's rows lack.

**What the compiler knows of a panel's rows** (for `RCH-2029`, only what is certain): the declared `fields` of the data entry named by `rows: $.<entry>`, else
the keys of the rows written in that entry, else, for a panel with `wells`, the names in its field wells. The panel's own `columns` say what it shows, not
what its rows have, so they are never read. The rows of a host table (`{ table: ... }` without `fields`) are the host's: `by` is then not checked here
but where the rows are read.

**The view.** Every panel that joins or opts out carries `interact`, the one resolved mapping `{ as, brush?, by?, group?, to?, combine? }` (`{ as: "none" }` for a panel
left out of a linked page); `combine` is `"single"` only when the Sutra says `selection: single`. A panel the Sutra says nothing about has none (ViewModel contract 1.7).

#### 2.15.3 `as-of` on a data entry: the page clock [since 1.7]

```yaml
data:
  trades: { table: trades, key: [id], as-of: follow }   # follow | fixed | 2026-12-01
```

`follow`: the entry is read again at each step of the page's clock. `fixed`: it stays where it was read. A date `YYYY-MM-DD` (a real day): it is pinned to
that date. Another word, or a date that is not a day, is `RCH-2012`; below 1.7, `RCH-2008`. The data plan of a table entry carries it as `asOf`; each panel
that reads `$.<entry>` carries it in the view as `asOf`. `as-of` is written on a data entry only (the page clock itself is the analytic profile's document key `as-of`). **An entry without `as-of` follows
the page clock** when the page has one, as `follow` does (the frame's default; the view is unchanged, so no golden changes); `fixed` and a date pin the entry.
A panel with `wells` always follows (its `time` is already in its lowered query). The host decides how a table that cannot answer as-of shows ("live only").

#### 2.15.4 Contract 1.7

Appended to 1.6 by the same rules (optional, after the fields of its record, left out when unused). `PanelView.interact` (after `landmark`) and
`PanelView.asOf` (after `interact`) and `PanelView.entry` (after `asOf`) and, on a control, `ControlView.page` (after `on`; the page the control belongs to,
2.14.5; written only on a control with a `page`; `contract` is `"1.7"` for it too): the name of the `data:` entry the panel's rows come from (`rows: $.<entry>`; for
a panel with `wells`, its own lowered entry, the panel's id), written only on a panel that carries `interact` or `asOf`. `contract` is `"1.7"` only when a
panel carries one of them (or a chart uses a word of 2.15.8). A build for a painter that speaks 1.6
(`Request.forPainter("1.6")`) **cuts** all four and refuses nothing: the panels are then drawn unlinked, on today's rows, and every control on every page, as before.

#### 2.15.5 One way: `interacts`, `interactions` and `selection` [since 1.7]

At level 1.7 and above `interact` absorbs the two keys of the analytic profile (level 1.6) that said the same thing: a panel's `interacts: false` is
`interact: none` (`RCH-2312` for `interacts`, in words), and a page's `interactions: { source: { target: mode } }` is `interact: { to: { target: mode } }`
on the source panel (`RCH-2311`, in words). Below 1.7 both compile exactly as before. **One resolver** gives, for a page, what a brush on each panel does to
each other (source, target, mode): at 1.7 it reads `interact`, at 1.6 and below the old keys; the lowering's `select.<panel>` slots and the view both read it.
Linking is opt-in at 1.7, so an analytic page without `interact` gets no `select.<panel>` slots (a Sutra raised from 1.6 writes `interact: filter` at the
top of the page, or of each page, to keep its linking).

`selection: single | crossfilter` (a document key of the analytic profile) stays and says how brushes combine: absent, every brush combines (crossfilter);
`single`, one brush at a time, and then each joined panel's resolved mapping carries `combine: "single"`.

#### 2.15.6 A host kind's panel in a linked page [since 1.7]

A host kind's panel (2.14.6) is a panel of the page like any other, and the compiler cannot know the marks a host kind draws. So, on a page that links (2.15.1):
it **takes** a brush by default (its query reads the `select.<panel>` slots of the others), and it **gives** one only when its own `interact` writes `by`
(the fields its marks carry); the resolved mapping is written for it as for every panel. `interact: none` leaves it out of both. The refusals of 2.15.5 hold for
a host kind's panel too (`RCH-2312` for `interacts`).

#### 2.15.8 Chart types and chart keys [since 1.7]

A `chart` panel (level 1.1) gains four types and five keys (the key is `toneBy`, not `tone`: on a chart it names a field, while `tone` on every other panel is a tone word, and a `tone` written on a chart stays unknown). **Every key names a field of the chart's rows**: the host or the data entry wrote the figure, the
marks, the tones and the selection; a painter draws them and adds nothing up. A Sutra below 1.7 that writes one is `RCH-2008`; a 1.7 chart that writes none of
them is the 1.1 chart, byte for byte. The analytic profile's chart types `combo`, `funnel`, `box` and `calendar` (2.14.4) are these types; with `wells` the wells say the fields
(`secondary` and `split` are wells there) and the checks below do not apply.

| Type | Reads | Draws |
|---|---|---|
| `combo` | `x`, `y` (one or more fields), `secondary` (required: a field or a list of at most 6) | `y` as bars on the first axis, `secondary` as lines on the second (right) axis; both axes carry their own scale and format |
| `funnel` | `x` (the stage), `y` (exactly one field) | one bar per stage in the order of the rows, each as wide as its figure, the step to the next stage written beside it |
| `box` | `x` (the group), `y` (exactly five fields, in the order min, q1, median, q3, max) | one box per group from the five figures the server wrote; `agg` and `by` are refused (nothing is combined in the browser) |
| `calendar` | `x` (a date field), `y` (exactly one field) | one cell per day, shaded by the figure |

| Key | Names | Meaning |
|---|---|---|
| `secondary` | a field or a list of fields | `combo` only (`RCH-2023` on another type, `RCH-2022` when a combo lacks it, `RCH-2029` over 6) |
| `split` | a field | small multiples: one small chart per value of the field, in the order the values first appear in the rows; on `bar`, `line`, `area` |
| `highlight` | a number field | per row, the part of the first `y` that belongs to the linked selection; drawn in full colour over the whole, which fades; on `bar`, `line`, `area`, `combo` |
| `toneBy` | a text field | per row, the tone word of the mark (the ViewModel tones: `pos`, `neg`, `ok`, `warn`, `bad`, `muted`, ...), the server's conditional colour; on `bar`, `combo`, `pie`, `donut`, `funnel`, `box` |
| `selected` | a boolean field | per row, whether the mark is selected; the others fade; on `bar`, `combo`, `pie`, `donut`, `funnel`, `box` |
| `labels` | `true` or `false` (default) | each mark shows its figure; the painter owns where it sits (`DataChart.labels`); any chart type; not a boolean is `RCH-2029` |
| `smooth` | `true` or `false` (default) | the line series are curved (`DataChart.smooth`); on `line`, `area` and `combo`, else `RCH-2023` |

A key that does not name a field (a number, a list, an expression) is `RCH-2029`; a key the type does not take is `RCH-2023`. `funnel` and `calendar` refuse `by`, `stack` and
`horizontal`; `combo` refuses `stack` and `horizontal`.

**Contract 1.7** (2.15.4) carries them on `DataChart`: `type` gains the four words, and `secondary` (a list of measures, like `y`), `split`, `highlight`, `tone` and `selected`
(fields) follow `limit`, each left out when unused. `contract` is `"1.7"` when a chart uses any of them. A build for a painter that speaks 1.6 cuts them and refuses nothing:
the chart is drawn as bars of its first figure (a `funnel` horizontal, a `box` its median), without the keys, on the same rows.

**Limits of 1.7, each lifted later by adding, never by changing a word.**
- `bar` and `combo` may write both `highlight` and `selected`: `selected` fades the marks that are not selected (this panel's own selection), and `highlight` draws
  over the whole of each mark the part of it that a brush from another panel selects; both show together.
- `highlight` is read for the first `y` only (a later release may take a list aligned with `y`; the single word stays valid).
- `box` draws the five figures and nothing else at level 1.7: no count and no outliers (level 1.8 adds `outliers`, a list field, and `count`: SPEC 2.16.3).
- `calendar` draws one continuous range of days, from the first to the last date of the rows; it has no breaks, no several years side by side and no week-start word.
- `funnel` keeps the order of the rows (the server ranks); nothing is re-sorted in the browser.
- When rows are combined under `agg` into one mark, `highlight` is combined as its `y` is (the same function), and `toneBy` and `selected` take the value of the
  first row of the group, in the order of the rows.

#### 2.15.8a The key `last` of a chart and the key `pivot` of a live or grid panel [since 1.7]

**`last`: the time windows of a chart that follows a live table.** `chart` panels only (`line` and `area` are lowered to points at bind and take none: `RCH-2011`, "write kind: chart, type: line").
`last: { choices: [30s, 1m, 5m], default: 1m }` is a mapping, never a short form: `choices` is one to six durations written as `live.every` writes them, strictly ascending; `default`
is one of them (the first when left out). Needs `rows: $.<a live data entry>` (`RCH-2023` otherwise) and `x` a date or time field of the entry's declared fields (`RCH-2029`); a bad duration, an order
that does not rise, none, more than six or a default that is none of the choices is `RCH-2012`; an unknown key of the mapping is `RCH-2011`; below 1.7 the key is `RCH-2008`. The word is `last`, never `window`:
`window` counts rows (a live panel's `window`, the plan's `window`). The throttle and the stale line stay the entry's (`live.every`, `live.stale-after`); pausing is the reader's, never a key.
With `last` written, the chart's dataset follows the entry as a live panel's does (`datasets.<id>.live`: `table`, `filter`, `everyMs`, `flash`, and `window`, the entry's `tail` capped at 5,000, default
5,000; no rows) and the plan reads the table a window at a time. `DataChart.last = { choicesMs: [...], defaultMs }` (contract 1.7, left out when not written). A chart without `last` is, byte for byte, the chart of today; a painter of contract 1.6 gets neither `last` nor a live dataset.

**`pivot`: the arrangement a reader may regroup.** Kinds `live` and `grid`. `pivot: true`, or `{ fields, rows, columns, values, chart, heat }` read by the one `PivotSpec` of the `table` panel; `filters`, `mode` and `totals`
belong to the pivot screen of a table and are `RCH-2031` here, as are a field that is not a field of the panel's rows (a pivot field is a field, never an expression, and a value is shown as itself), more than four
row or column levels and more than six values. Below 1.7 the key is `RCH-2008`. It lowers to `Grid.pivot` = `{ rows, columns, values }` and, when written, `fields` (the fields the reader may regroup by; every field when left out),
`chart` (`bar`, `line` or `heatmap`: the chart the explorer opens with) and `heat` (shade the figures by size), each `since 1.7`. **A live panel pivots the window it follows (at most 5,000 rows), never the whole table**;
a whole-table pivot needs a host group query and is not part of 1.7. The server computes every number the pivot shows. Contract 1.7 is stamped only when `fields`, `chart` or `heat` is used; a painter of contract 1.6
gets `{ rows, columns, values }` only.

#### 2.15.9 The report words: what a painter draws of a figure, written by the server [since 1.7]

Seven words of a report, each naming **one field or one word**; **the server writes the figure and the tone**, a painter draws them and adds up, colours and scales nothing.
A Sutra below 1.7 that writes one is `RCH-2008`; a 1.7 Sutra that writes none of them is the 1.6 view, byte for byte.

| Panel | Key | Words | Meaning |
|---|---|---|---|
| `metric` | `goodWhen` | `higher` (the default) or `lower` | which direction of `delta` is good: the server writes the delta's tone, `ok` or `bad` (none for no change); needs `delta`; with `deltaTone` it is `RCH-2023` (one way to tone a delta) |
| `metric` | `valueIcon` | an expression giving a name of `icons.yaml` | the icon beside the figure: `Cell.icon` of `value`; none or an unknown name draws none; `icon` stays the panel's header icon, as on every kind since 1.4 |
| `metric` | `spark` | an expression giving a list of numbers | the figure's series, in order, at most the panel limit of points; fewer than two numbers draw no line (`Metric.spark`) |
| `table`, `ladder` column | `bar` | `true` | a data bar in the cell: `Cell.bar`, 0 to 1, the figure's absolute size over the largest absolute figure of the column, over the rows sent |
| `table`, `ladder` column | `heat` | `true` | a colour scale: `Cell.level`, 0 to 1, where the figure lies between the column's smallest and largest over the rows sent (0.5 when they are equal) |
| `table`, `ladder` column | `icon` | an expression giving an icon name | `Cell.icon`, the name of an icon of `icons.yaml` read per row (a name the table lacks writes none) |
| `table` | `totalFrom` | an expression giving one row | the total row is that row (the engine's own), each column marked `total: true` showing its figure of it in its own format; no row, no total row; without the key the sum of the rows, as before. Needs a `total: true` column (`RCH-2022`) and a flat table (`RCH-2023`) |
| `gauge` | `min`, `show`, `tone` | an expression; `value` or `share` (the default); a tone word or a template of one | the dial runs from `min` (default 0) to `max`; `show: share` prints `(value - min) / (max - min)` in `fmt` (default `pct0`), `show: value` prints the figure in `fmt`; `tone` is the dial's tone as the server resolved it: with it the painter adds no 80 and 100 per cent threshold of its own (`Gauge.min`, `Gauge.tone`) |
| `histogram` | `from`, `to`, `count` | three field names of the rows | each row is one bin the server computed (`Histogram.bins`); all three together (`RCH-2022`); with `value` or `bins` it is `RCH-2023`; a row whose edges or count are not numbers is dropped and counted in `dropped` |

`bar`, `heat` and `icon` belong to the columns of a flat `table` or `ladder` (`RCH-2023` on another kind, or on a table with `children` or `levels`); `bar` and `heat` are `true` or `false`
(`RCH-2012`); `goodWhen` and `show` take their words only (`RCH-2029`). A column may write `bar` and `heat` together.

**Formats of the same level** (`formats.yaml`): `amount` (a plain number: up to 2 decimals, none when whole), `share` (× 100) and `pct` (× 100 up to a size of 1, else the figure is already a percent), each up to 2 decimals and `%`. They use two fields a format
may carry since 1.7: `maxDecimals` (`decimals` is then the fewest) and `scaleUpTo` (the scale applies only to a figure of at most that size). They are defined from the report builder's own formatter and pinned by `conformance/1/format/report-formats`.

**A sort by a field parameter** (analytic profile): a sort's `by` may be `{ param: <control id> }`, the form a well takes (`sort: { by: { param: m }, desc: true }`, or a list of them with plain ones). The control must be a `field-parameter` control (`RCH-2308` when it is another, `RCH-2304` when the Sutra has no such control); below 1.7 `RCH-2008`. The lowered query's `sort` entry carries `{ "by": { "param": "<id>" } }` and the panel gains the `field-parameter` slot for the control, exactly as for a well (one resolver, the host's: it replaces `by` with the field or measure the choice names before the order rules apply). A host kind's panel (2.14.6) takes `{ param }` in its wells and in its sort alike. A bare string `by` stays a field name; a 1.6 plan is byte for byte as before. `by` is one field, measure or `{ param }` (a list of sorts is the list of `{ by, desc }` items), not a list of names.

**The tone of a colour** (a report's hex colour becomes a tone word, never a colour in a view): `ToneWords.nearest(hex)` answers `{tone, distance}`, the tone of the default theme of Drishti Elements' token sheet nearest by CIE ΔE*ab on Lab; the palette is generated into Rachana (`tools/tones/gen_tones.py`), the function is the same on the JVM, in the bundles (`toneWord`) and in Python; the vectors are `spec/1/vectors/tone-words.yaml`.

**Contract 1.7** (2.15.4) carries them: `Cell.bar`, `Cell.level` (numbers) and `Cell.icon` after `route`; `Metric.spark` (numbers) and `Gauge.min`, `Gauge.tone` after `on`; each left out when unused, `contract` is `"1.7"` when a panel uses one, and a build for a painter that speaks 1.6
cuts them and refuses nothing (the same figures without the bar, the colour scale, the icon, the line, the dial's start and tone). `goodWhen` and `totalFrom` and the binned histogram add no field: they change a tone, a row and the bins of the existing fields.

#### 2.15.10 The matrix words: the pivot panel's layout, written by the server [since 1.7]

The `pivot` panel names its rows (`by`), its columns (`across`) and its figures (`value`, `agg`); level 1.7 adds the words of a **matrix**: nested rows with subtotals, several figures in a cell, a layout, and the case where the
server already worked out every figure. **The server writes every cell, subtotal and total; a painter arranges them and adds nothing up.** Names are those of the analytic-format spec (`stepped`, `valuesOn`,
`rowSubtotals`, `columnSubtotals`, `expand`) and of the pivot (`by`, `across`, `value`, `heat`, `totals`). A Sutra below 1.7 that writes one (or `across` as a list, or `agg: none`) is `RCH-2008`; a 1.7 pivot that writes none is the 1.6 pivot, byte for byte.

| Key | Words | Meaning |
|---|---|---|
| `by` | a field, or a list of 1 to 6 | the rows, outermost first; a list nests them (a group row, `group: true`, before the rows in it) |
| `across` | a field, or a list of 0 to 2 | the columns, outermost first; `[]` (written, as the key stays required) none: the figures sit in one column; two fields give `Pivot.columnPaths` |
| `values` | a list of 1 to 8 of `{ field, label, fmt, tone, icon, bar, heat }` | the figures of a cell, each a field (or an engine aggregate written in Rachana) of the rows, in its own format; in place of `value` (`RCH-2023` with both). The cells of a row are column by column, one for each figure (`Pivot.measures`); `heat` with several is `RCH-2023`. The item words are the figure's own: `tone` (a tone word, or with `agg: none` a template over the cell's own row, whose words are one; a row with no word gets the panel's) writes `Cell.tone`, `icon` (with `agg: none`: an expression over the cell's own row giving a name of `icons.yaml`; none or an unknown name draws none) writes `Cell.icon`, `bar: true` writes `Cell.bar` (the share of the largest absolute figure; an all-zero figure has none) and `heat: true` writes `Cell.level` (0 to 1, the figure between its smallest and largest, 0.5 when flat), both over the leaf cells of that figure only (a group or total cell carries none; each figure its own scale). A non-boolean `bar` or `heat`, or an unknown item key, is `RCH-2029`; `icon` and a templated `tone` without `agg: none` are `RCH-2023` |
| `agg` | adds `none` | each row is one cell the server already worked out, one row for a place (two rows for one cell is a panel error, `RCH-2029`); a row whose figures are all null is still a cell: it names its group and its column, so the columns come in the order of the first group's cells. The engine is not asked; a figure is a field or an expression of the row, never an aggregate call (`RCH-2023`). With `none` the binder adds nothing up: every subtotal and total is a row of `totalsFrom` |
| `totalsFrom` | an expression giving rows | the totals rows of `agg: none`: a row holds the `by` (and `across`) fields of the group it totals, leaving out the rest (a field the row lacks is left out; a field the row holds as null is the null group, never left out), and the figures; no `by` field: the grand total, no `across` field: the row's total. With `agg: none` and totals on it is required (`RCH-2022`); with another `agg` it is `RCH-2023` |
| `stepped` | `true` (default) or `false` | nested rows as one indented column, or a column for each level (`Pivot.stepped`) |
| `valuesOn` | `columns` (default) or `rows` | the figures of several values side by side under each column, or one line for each under each row (`Pivot.valuesOn`) |
| `rowSubtotals` | `true` (default) or `false` | a group row shows its subtotals; `false`: its figures are empty and it carries no total |
| `subtotalsAt` | `top` (default) or `bottom` | where a group's figures sit: before its rows, or (the tabular layout, `stepped: false`) on a line under them; the rows stay in tree order (`Pivot.subtotalsAt`); another word is `RCH-2029`, with `rowSubtotals: false` `RCH-2023` |
| `columnSubtotals` | `true` (default) or `false` | the Total column (each row's total across the columns, and the grand total under it); never with no `across` |
| `totals` | `true` (default) or `false` | as before: `false` writes no totals row and no Total column |
| `expand` | a number of levels or `all` | as before: the levels of nested rows shown open |

**Contract 1.7** carries them: `Pivot.subtotalsAt`, the cell words of a figure (`Cell.tone`, `.icon`, `.bar`, `.level`), `Pivot.stepped`, `Pivot.valuesOn`, `Pivot.measures`, `Pivot.columnPaths` and `PivotRow.rowTotals` (the row's total of each figure, when `values` is written; a pivot without it keeps `total`), each left out when unused. With `measures` the
footer `Pivot.totals` is one figure for each column and measure, column by column, then the grand total of each measure. A build for a painter that speaks 1.6 cuts them: the first figure of each column, the Total column as `total`.

**A tree's tone** (`tree.toneBy`, SPEC 2.15.10a): the field of the node rows that holds each node's tone word, the server's conditional colour; allowed where the tree draws marks (`mode: sunburst` or `icicle`), else `RCH-2023`. A word outside the tone list is treated as on a chart's `toneBy`; a row without a word gets no tone. Below 1.7 it is `RCH-2008`; `Tree.toneBy` (contract 1.7) names the field, and a build for a painter that speaks 1.6 leaves it out.

#### 2.15.11 The layout words of a grid or live panel: where the columns sit, what the furniture shows [since 1.7]

A `grid` or `live` panel draws in the Elements grid; level 1.7 names the grid's plain layout words, with the grid's own spelling (one word from Sutra to ViewModel to painter). **None of them computes, applies a rule or writes:**
the grid's own model draws them, the server adds up no figure for them, and the objects of code (a host's pane, a status panel's `text`, a menu item) have no key. A Sutra below 1.7 that writes one is `RCH-2008`; a 1.7 panel that
writes none is the 1.6 panel, byte for byte. On any other panel kind a column word is `RCH-2023`.

| Column key | Words | Meaning (`GridColumn` field) |
|---|---|---|
| `group` | plain text | the heading the column sits under: columns of one text, side by side, share one spanning heading |
| `columnGroupShow` | `open` or `closed` | shown only while its group is open (or closed); needs `group` (`RCH-2022`) |
| `movable` | `false` | the heading cannot be dragged |
| `lockPosition` | `true` | the column stays where it is: not moved, not pinned, no heading dropped across it |
| `lockPinned` | `true` | the column keeps its pin |
| `tooltipField` | a field of the panel's columns | that field's value is the cell's tooltip (`RCH-2029` when it is no field of the panel) |
| `headerTooltip` | plain text, at most 200 characters, no `${` | the heading's tooltip |

| Panel key | Words | Meaning (`Grid` field) |
|---|---|---|
| `rowNumbers` | `true` | a narrow pinned column of row numbers |
| `floatingFilters` | `true` | a row of filter inputs under the headings |
| `pinRows` | `true` | the reader may pin a row to the top or the bottom (the pinned rows are the reader's, never the Sutra's) |
| `statusPanels` | a list of `rows`, `selected`, `filtered` | the built-in panels of the line under the grid |
| `sideBar` | `true`, or a list of `columns`, `filters` | the built-in panes of the bar at the right edge; the view always carries the list (`true` is both) |
| `groupFooters` | `true` | a footer row closes each open group, with the group's own figures; needs `group` (`RCH-2022`) |
| `grandTotalRow` | `top` or `bottom` | the grand row, of the figures the grid's groups and the columns marked `total` carry; needs `group` or a `total` column (`RCH-2022`); the grid sums none of it |
| `dir` | `ltr`, `rtl`, `auto` | the reading direction (default auto: the page's) |
| `pivot.columnTotals` | `before` or `after` | where a column group's total sits against its members; needs `columns` in the pivot (`RCH-2031`) |

**Contract 1.7** carries them as the fields of the table above (`Grid`, `GridColumn`, `GridPivot`), each left out when unused; a build for a painter that speaks 1.6 cuts them and refuses nothing.

#### 2.15.12 The items of `tests`: the expected values a host runs [since 1.7]

`tests` is a key of the analytic profile since 1.6 (2.14.1) whose items were any mapping. At 1.7 each item is typed, in **the words the report's own tests already have** (a report's `visual` is written `panel`; the report migrator rewrites it). **Rachana only checks; the host runs the tests**
(it asks the panel's or the measure's question as the person or the role the test names, and compares the figure). A Sutra below 1.7 keeps any mapping (nothing is `RCH-2008`: the key is the profile's own).

| Key | Shape | Meaning |
|---|---|---|
| `name` | text, 1 to 120 characters | what a result is called (default: the panel id or the measure) |
| `panel` | a panel id of this Sutra | the figure the panel shows; exactly one of `panel` and `measure` (none: `RCH-2022`; both: `RCH-2023`); an id the Sutra lacks is `RCH-2304` |
| `measure` | a measure of the model | asked with `by`, `filters` and `date` |
| `by` | a field, or a list of at most 12 | the grouping a measure test asks |
| `filters` | a list of at most 20 of `{ field, op, values }` or `{ field, op, value }` | the conditions of the question; `op` one of the filter operators except `top` (`eq` when left out); `is-null` and `not-null` take no value |
| `date` | `yyyy-mm-dd` | the day the answer is asked for |
| `row` | `{ field: value }` | picks one row of the answer |
| `column` | text | the column holding the figure (default: the first measure) |
| `expect` | a number, `[low, high]` or `{ min, max }` (one of them may be left out) | required (`RCH-2022`); `min` above `max` is `RCH-2029` |
| `tolerance` | a number of 0 or more, or a percentage text (`'0.5%'`) | how far the figure may be from `expect` |
| `role` | text | the role the test runs as |

Any other key is `RCH-2029` (an old report's `visual` says so in its words), and so is a value of the wrong shape. The schema (`analytic.schema.json`) types the items; the cases are `conformance/1/problem/level-1-7-tests`.


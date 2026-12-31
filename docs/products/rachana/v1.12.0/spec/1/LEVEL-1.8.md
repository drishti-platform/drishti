<!-- Copyright (c) 2026 Ashutosh Sinha. Specification licence: ../../LICENSE-SPEC.md. -->
# The Rachana specification, `rachana: 1`: language level 1.8, a chart figure with its own format, a map that drills, a box with outliers, a live chart in buckets

**Normative.** This file is part of [the Rachana specification](SPEC.md): section 2.16 of its document model, kept in a file of its own so that
each file stays readable. Every convention, section number and code of SPEC.md holds here. It ships in Rachana 1.9.0 (Rachana 1.8.0 carried level 1.7).

### 2.16 Level 1.8: a chart figure with its own format, a map that drills, a box with outliers, a live chart in buckets [since 1.8]

Level 1.8 adds one form (a figure of a chart's `y`, and of a combo's `secondary` (2.16.1a), written as a mapping `{ field, fmt }`, 2.16.1) and five keys (a map's `drill`, 2.16.2; a box's `outliers` and
`count`, 2.16.3; a live chart's `bucket`, 2.16.4; the looks of a chart, 2.16.7; a table entry's `steps`, 2.16.6). It adds names only; it never changes what a name of an earlier level means. The rule of 1.7 holds for each key:
it names one field or one word, the server writes the figure, and a painter arranges and draws and never adds up.

- **A Sutra below 1.8 that writes the form or a key of 1.8** is `RCH-2008`, with the usual words (2.1 rule 4).
- **Nothing here changes a Sutra of level 1.0 to 1.7**: the same text gives the same compile result, byte for byte. A Sutra of level 1.8 whose chart
  writes its figures as names alone gives the same view as at 1.7, byte for byte.

#### 2.16.1 The figure item of a chart's `y` [since 1.8]

```yaml
- { id: c, kind: chart, rows: $.months, x: month, y: [ { field: revenue, fmt: amount0 }, { field: margin, fmt: pct2 }, volume ], agg: sum, type: combo }
```

`y` is a field name, or a list of 1 to 12 items, each a field name (as before) or a mapping:

| Key | Words | Meaning |
|---|---|---|
| `field` | a field of the rows (required) | the figure |
| `fmt` | a format name | the figure's own format: it wins over the panel's `fmt` for this figure, and a painter uses it for the series' axis, labels and tooltip |

A figure written as a name, or as a mapping without `fmt`, takes the panel's `fmt`, as before. The format names are those of 2.9 and the host's packs; an
unknown name is `RCH-2020` at 1.4 and above, with the nearest known name as a hint (the check of every `fmt:` of a Sutra).

**Refusals, each in words.** `RCH-2008` below 1.8; `RCH-2029` a mapping with a key other than `field` and `fmt`, without a `field`, with a field that is not a name of
the rows, or with a `fmt` that is not text; `RCH-2029` a list of more than twelve figures. The rules of 2.15.8 on the number of figures of a chart type (a box
holds five, a funnel and a calendar one) count an item as one figure.

**The view.** The format of a figure is `Measure.fmt` of its `DataChart.y` (a figure's format has been in the contract since 1.1), so the form needs no new contract.
A painter that reads an older view draws every figure with the panel's format, as it did.

#### 2.16.1a The same item in a combo's `secondary` [since 1.8]

`secondary` (2.15.8: the figures drawn as lines on the second axis of a `combo`) takes the same item, with the same keys, the same rules and the same
refusals as `y` (2.16.1): a field name, or a list of 1 to 6 items, each a field name or `{ field, fmt }`; the item's `fmt` wins over the panel's `fmt`
for that figure and reaches the view as `Measure.fmt` of `DataChart.secondary`; a name takes the panel's `fmt`, as before.

```yaml
- { id: c, kind: chart, rows: $.months, x: month, y: [ { field: revenue, fmt: amount0 } ], secondary: [ { field: margin, fmt: pct2 } ], agg: sum, type: combo }
```

`RCH-2008` below 1.8; `RCH-2029` for a wrong item or more than six figures (the bound of 2.15.8); an item in `secondary` of a chart that is not a combo is
`RCH-2023` as a name is. Names alone read as before at every level.

#### 2.16.2 `drill` of a map [since 1.8]

```yaml
- { id: world, kind: map, shade: { kind: economy, field: $.gdpUsdBn, by: $.iso3 }, drill: true }
```

`drill` is `true` or `false` (anything else `RCH-2029`; below 1.8 `RCH-2008`). With `true`, a click on a shaded country zooms the map to it and draws a crumb back to the
world; the painter asks nothing and computes nothing. The word is `drill`, never `zoom`. Where the host also wants finer rows for the country, that is the
existing `on:` state the map's `region` reads (2.11), not a second key. A map with `region` already shows one country's regions and has nothing to zoom to:
`drill` on it is `RCH-2023`. The view carries `GeoMap.drill: true` (contract 1.8, written only when true).

With `drill`, an item of the map's `shade` may carry an ISO 3166-2 code (`AU-NSW`) beside the country codes: it is drawn when the map is zoomed to its country (the country its code starts with), and at the world level only country codes are drawn. The painter filters by code and adds nothing up; the figures of a region are the host's (the server's) to sum. The view needs no new field (`ShadeItem.code` is a string). A painter of contract 1.7 gets the map without `drill` and without those items.

#### 2.16.3 `outliers` and `count` of a box chart [since 1.8]

```yaml
- { id: b, kind: chart, type: box, rows: $.groups, x: group, y: [ min, q1, median, q3, max ], outliers: beyond, count: n }
```

`outliers` names a field of the rows that holds, per box, a list of numbers: the values beyond the whiskers. `count` names a number field: how many values the box
stands for. Both are field words (not a field name of the rows: `RCH-2029`), both belong to `type: box` only (another type `RCH-2023`), below 1.8 `RCH-2008`. The server
works both out (the 1.5 IQR rule is the server's, never the painter's); the format of the outliers is the median's; the count is drawn in the tooltip only. The view carries
`DataChart.outliers` and `DataChart.count`, the two field names (contract 1.8).

#### 2.16.4 `bucket` of a live chart [since 1.8]

```yaml
- { id: l, kind: chart, type: line, rows: $.ticks, x: at, y: px, agg: last, last: { choices: [1m, 5m, 15m], default: 5m }, bucket: 10s }
```

`bucket` is a duration as `live.every` writes it (a whole number and `ms`, `s`, `m` or `h`). It belongs to a chart that follows a live table, so `last` (2.15.8a) is
required: without it `RCH-2023`. It is no wider than the narrowest choice of `last`, else `RCH-2012` (the window would hold less than one bucket); a duration that is
not one is `RCH-2012`, a value that is not text `RCH-2029`, below 1.8 `RCH-2008`. The server buckets the time `x` and combines the rows of each bucket with the chart's `agg` on
every re-ask; the painter never adds up. The word is `bucket`: not `every` (the paint throttle of the entry), not `period` (calendar words), not `window` (rows).
The view carries `DataChart.bucketMs` in milliseconds (contract 1.8).

#### 2.16.6 `steps` of a table entry: table steps [since 1.8]

```yaml
data:
  risky:
    table: trades
    where: "@.desk != 'XVA'"
    limit: 20
    steps:
      - { limit: 100000 }
      - { add: { ratio: "@.pnl / @.notional" } }
      - { group: { by: [desk], values: [ { name: pnl, agg: sum, field: pnl }, { name: p99, agg: percentile, field: pnl, p: 0.99 } ] } }
      - { sort: [ "pnl desc" ] }
```

`steps` is a list of 1 to 32 steps in order; each is a mapping with exactly one key. The host runs them over the entry's rows and the answer is the entry's rows: a panel
reads `$.risky` as any other entry. Rachana does no maths: it writes the steps as a plan of the frame contract of Drishti Math (plan format v1, canonical JSON) and sends it in the
query document (PROTOCOL 6.7); the host reads each source table as the caller and runs the plan.

| Step | Form | Meaning |
|---|---|---|
| `where` | `"<condition over @>"` | keeps the rows the condition holds for |
| `add` | `{ name: "<expression over @>" }` or `{ name: <window> }` | new columns, in order |
| `columns` | `[field, ...]` | keeps these columns in this order |
| `group` | `{ by: [field, ...], values: [ { name, agg, field?, p? } ] }` | one row per distinct `by`; `agg` is `sum`, `count`, `min`, `max`, `avg`, `distinct`, `median` or `percentile` (with `p` above 0 and below 1, rule R7); only `count` goes without `field` |
| `join` | `{ table, on: [field, ...], how: inner \| left }` | joins the host table `table` on equal values |
| `latest` | `{ table, on: field, by: [field, ...]?, tolerance: n? }` | to each row, the last row of `table` at or before `on` (within `tolerance`), for the same `by` |
| `sort` | `[ "field", "field desc", ... ]` | the grid's text form; nulls last |
| `limit` | `n` | the first `n` rows |
| `append` | `[table, ...]` | rows of the host tables below the rows, by column name |
| `pivot` | `{ rows: [field, ...], columns: field, values: field, agg }` | one column per value of `columns` |
| `unpivot` | `{ keep: [field, ...], columns: [field, ...], name, value }` | one row per column of `columns` |

A window value of `add` is `{ moving: sum \| avg \| min \| max \| stddev, field, window: n }` (the `n` rows up to this one), `{ running: sum, field }` or `{ lag: n, field }` (the value `n`
rows before). `join`, `latest` and `append` name **host tables**: a name the host lacks is `RCH-2070`, a column a table or an earlier step lacks `RCH-2071`.

The entry's `where` is the first filter, before the steps, and the entry's `limit` applies to the steps' answer. So a `where` as the first step and a `limit` as the last step are
`RCH-2023` ("write it as the entry's where" or "limit"). A panel's `where` over the entry is never pushed to the host: it is read by the client, because the rows are made by steps.

The expressions of `where` and `add` are the subset of Rachana-EL that has a plan form: `@.field`, literals, `+ - * /`, unary minus, comparisons, `and or not`, `abs sqrt ln exp`,
`== null` and `!= null`, and controls and `let` values (read when the plan is made). Anything else is `RCH-2074` ("outside the table-steps subset: ...").

Refusals: below 1.8 `RCH-2008`; `steps` on a `url`, `rows` or `record` entry, on a live entry or with `mode: client` `RCH-2023`; a wrong shape (not a list, a step without exactly one
key, an unknown step key (with the nearest known name), more than 32 steps, a percentile without `p`, a window below 1, a sort item that is not `field` or `field desc`) `RCH-2029`.
A Sutra of level 1.8 without `steps` gives the same plan as at 1.7, byte for byte. The reference cases are `conformance/1/steps/`.

#### 2.16.5 ViewModel contract 1.8 [since 1.8]

The keys of 2.16.2 to 2.16.4 and 2.16.7 add fields to the view, so ViewModel contract 1.8 exists: `GeoMap.drill`, `DataChart.outliers`, `DataChart.count`, `DataChart.bucketMs`,
`DataChart.labelDensity`, `labelPosition`, `labelStyle`, `legend`, `valueAxis`, `categoryAxis`, `tones` and `multiples`. The
stamp is 1.8 only when a document uses one of them, else what it was. A painter that asks for contract 1.7 or below gets the view with them cut (a map that does not zoom,
a box of its five figures, a chart of the rows it was given, a chart without its looks), never refused. A Sutra of level 1.8 that writes none of these words gives the same view as at 1.7, byte for byte.

#### 2.16.7 The looks of a chart: labels, axes, legend, tones and small multiples [since 1.8]

```yaml
- { id: c, kind: chart, type: bar, rows: $.sales, x: region, y: [revenue, cost], labelPosition: outside, labelDensity: 50,
    valueAxis: { min: 0, gridlines: false }, categoryAxis: { rotate: 45 }, legend: top, tones: { revenue: accent, cost: muted },
    split: { field: year, columns: 3, max: 6, sharedAxis: true } }
- { id: p, kind: chart, type: donut, rows: $.mix, x: asset, y: weight, labelStyle: name-percent, legend: right, tones: { Equity: accent, Cash: muted } }
```

A look arranges what the server wrote; it never changes a figure, and it never names a colour: **the theme owns colour**, so `tones` maps to tone words, not to hex.

| Key | Value | Types |
|---|---|---|
| `labelDensity` | a whole number 1 to 100: the percent of the points that carry a label (100 labels every point) | bar, line, area, combo |
| `labelPosition` | `outside`, `inside` or `centre` | bar, line, area, combo |
| `labelStyle` | `percent`, `value`, `name` or `name-percent` | pie, donut, funnel |
| `valueAxis` | `{ min, max, log, gridlines, show }` (numbers and true or false); a horizontal bar's value axis is the horizontal one | bar, line, area, combo |
| `categoryAxis` | `{ rotate, show }` (`rotate` a whole number of degrees from -90 to 90) | bar, line, area, combo |
| `legend` | `bottom`, `top`, `right` or `none` | bar, line, area, combo, pie, donut, heatmap |
| `tones` | `{ <figure or value of by>: <tone word> }`, the tone words as the flow kinds write them (`pos neg link accent ok warn bad muted inactive`); on a heatmap or a calendar a figure's tone sets the hue of the scale | bar, line, area, combo, pie, donut, funnel, heatmap, calendar |
| `split` | a field (2.15.8), or `{ field, columns (1 to 6), max (2 to 24), sharedAxis }` | as 2.15.8 |

`toneBy` (2.15.8) wins over `tones` for a mark it names. There is no `colors` key (a waterfall's `colors` is its own scheme word) and no `period` key (a date axis is
bucketed by the query). Refusals: below 1.8 `RCH-2008` (for `split`, only its mapping form); a value of the wrong shape (a number out of range, a word outside the list,
a tone that is not a tone word, a mapping that is not one) `RCH-2029`; an unknown key inside a mapping `RCH-2011`; `split` as a mapping without `field` `RCH-2022`;
a look on a type that does not draw it `RCH-2023`; and **any look on a chart that follows a live table over a window (`last`, 2.15.8a) `RCH-2023`**: the live chart carries none.
The view carries the keys as written (`DataChart.labelDensity` and the others); `split` stays the field, and a mapping form adds `DataChart.multiples { columns, max, sharedAxis }`
(contract 1.8, 2.16.5), so a painter of contract 1.7 still draws the small multiples. A Sutra of level 1.8 that writes none of these keys gives the same view as at 1.7, byte for byte.

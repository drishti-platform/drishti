<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  This file is the confidential and proprietary property of Ashutosh Sinha.
  Unauthorised copying, use, modification, distribution or disclosure of this
  file, via any medium, is strictly prohibited except with the express prior
  written permission of the copyright holder.

  See the LICENSE file in the root of this repository for the full terms.
-->
# Pivot


> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

<!-- nav:begin -->
Business intelligence: [Index](README.md) · **Pivot** · [Pivot at scale and the risk cubes](PIVOT_SCALE_AND_CUBES.md) · [Tables and models](TABLES_AND_MODELS.md) · [Reports and the designer](REPORTS.md) · [The report file, formatting and statements](REPORT_FILE_FORMAT_STATEMENTS.md) · [Models and datasets for reports](TABLES_AND_MODELS.md#models-and-datasets-for-reports) · [Live reports, boards and background runs](LIVE_REPORTS_AND_BOARDS.md) · [Distribution, subscriptions and alerts](DISTRIBUTION_AND_ALERTS.md) · [Governing BI and AI in BI](GOVERNANCE_AND_AI.md) · [The Notebook and Python](NOTEBOOK_AND_PYTHON.md) · [Calc: Python in your own browser](CALC.md) · [Groupings and analytics](GROUPINGS_AND_ANALYTICS.md)
<!-- nav:end -->

The one grid for slicing and totalling any table: the View picker, nested rows, top N with a correct Others, totals made from their own members, provenance, custom functions, why did it move and what-if; with the tutorial.

## Contents

- [Guide](#guide)
  - [1. Open it](#1-open-it)
  - [2. The screen](#2-the-screen)
  - [3. Sources and fields](#3-sources-and-fields)
  - [4. Measures and how each total is made](#4-measures-and-how-each-total-is-made)
  - [5. Nested rows, opened lazily](#5-nested-rows-opened-lazily)
  - [6. Top N, Others and sorting](#6-top-n-others-and-sorting)
  - [7. Provenance, rows and cell references](#7-provenance-rows-and-cell-references)
  - [8. The scan estimate, budgets and busy protection](#8-the-scan-estimate-budgets-and-busy-protection)
  - [9. Charts of a selection](#9-charts-of-a-selection)
  - [10. Export](#10-export)
  - [11. Saved and shared views, compare](#11-saved-and-shared-views-compare)
  - [12. Who sees what](#12-who-sees-what)
  - [13. The view as JSON](#13-the-view-as-json)
  - [14. The API](#14-the-api)
  - [15. The command line](#15-the-command-line)
  - [16. Settings](#16-settings)
  - [17. Refusals and their codes](#17-refusals-and-their-codes)
  - [18. How it is built](#18-how-it-is-built)
  - [19. Custom functions](#19-custom-functions)
  - [20. Why did it move: explain the difference](#20-why-did-it-move-explain-the-difference)
  - [21. What-if](#21-what-if)
  - [22. BI on the pivot engine](#22-bi-on-the-pivot-engine)
- [Tutorial: Pivot, functions and explain](#tutorial-pivot-functions-and-explain)
  - [Part A · The pivot engine: bonds by rating, coupons by year, price history](#part-a--the-pivot-engine-bonds-by-rating-coupons-by-year-price-history)
  - [Part B · Custom functions, why did it move and what-if](#part-b--custom-functions-why-did-it-move-and-what-if)

## Guide

The pivot engine turns any table of any pack into a pivot: these measures, broken down by these fields on
rows and columns, under these filters, on this business date. Every figure is computed by the server; every total is made from its own
members, never from the figures on the screen. The hands-on walk-through is [the pivot tutorial, Part A](#part-a--the-pivot-engine-bonds-by-rating-coupons-by-year-price-history);
custom functions, explain and what-if are walked through in [the pivot tutorial, Part B](#part-b--custom-functions-why-did-it-move-and-what-if); a module may add presets
([Pivot at scale, section 6](PIVOT_SCALE_AND_CUBES.md#6-presets)).

### 1. Open it

| From | How |
|---|---|
| The command line | `PIVOT <GO>` (choose a source), `PIVOT bond <GO>` (a table), `PIVOT bond 2026-10-30 <GO>` (a table on a date), `PIVOT @asha/bond-ratings <GO>` (a saved view) |
| The menu | **Views → Pivot** |
| A table | **Pivot** in Export data's facts of the table (`EXPORT bond <GO>`, then Pivot) |
| A page's table | **Pivot** under a table or ladder whose Sutra says `pivot:` (the source `panel/<kind>/<panel>/<id>`: the panel's own rows, the Sutra's arrangement as the opening view) |
| Search results | **Pivot** above the results of a kind whose pack says `pivot:` (the kind, the pack's arrangement as the opening view) |

The engine is a compute engine with its own file, `config/engines/pivot.yaml` ([ADMIN_GUIDE.md](../ADMIN_GUIDE.md#21-compute-engines-on-or-off)):
switch it with `drishti.engines.pivot.enabled` (on as shipped; `DRISHTI_PIVOT_ENGINE_ENABLED`), from Admin → Engines or
`drishti.py admin engines`, live. Off, `/api/v1/pivot` answers `404 DRS-1020` in words, and `PIVOT`, Views → Pivot, its Help pages and
`drishti.py pivot` disappear. A module's presets need it.

### 2. The screen

The screen is Excel's PivotTable as people know it, with what Excel lacks in the places Excel's equivalents would be. It gives the grid
most of the screen: the fields live behind pickers, not in a list beside it. One component draws every pivot (drishti-grid's wells,
[ELEMENTS_API.md](https://github.com/drishti-platform/drishti-elements/blob/main/docs/API.md)): Views → Pivot, a module's presets, the Pivot under a page's table and above search results all open this screen.

**Three ways to hold the fields, one model.** The screen opens in the first; **Customize ›** (or `\`) moves between the line and the panes.

| Mode | What you see | For |
|---|---|---|
| **Views** (C + B, the default) | the **View** picker first (ready-made layouts, *My views*, *Shared with me*, **Save view as…**), then the compact line | everyone: the first click answers the question |
| **Compact** (B) | one line above the grid: `Rows [Rating ▾] + · Columns [Currency ▾] + · Filters [Seniority ▾] + · Values Average yield ▾ Bonds ▾ … ⋯ · Customize ›`; no field list on screen | anyone who reads the pivot |
| **Panes** (A, behind Customize ›) | the grid on the left; **Build** (Rows, Columns, Values, Filters as lists, the switches) and **Fields** (search, Hierarchies, the fields by folder, the measures by folder, More fields) on the right, both closing to a 28 px rail (`»`) | building a new view, BI-tool and spreadsheet habits; the BI designer opens here |

A preset (`mode:` in `config/pivot-presets.yaml`), a page's Sutra (`pivot: { mode: … }`) or the address (`/pivot?source=bond&mode=panes`)
chooses how a pivot opens; your choice of the panes is kept in this browser under your name. Old addresses and saved views open as they
did, in the default mode.

| Part | What it does |
|---|---|
| Header line | the short title (`bond · RATING BB- · 2026-11-06`), the **i** (what the view reads and how the answer was computed: the scan estimate, the cells, the cache, the figures' unit), help |
| Toolbar | Source, Date, Compare (another date, cell by cell), Subtotals (below or above), Chart (`G`), Export (`X`), Save view, Share, Why, What-if, Functions |
| Scan estimate | behind the **i**: what the view reads before it runs ("This pivot reads ≈2,000 rows (≈94 KB, 3 of 8 columns), ≈under a second."); a large one shows at once and asks first, with **Run** |
| View picker (Views mode) | **VIEW By currency ▾**: ready-made layouts (keys `1`–`9`), *My views*, *Shared with me*, **Save view as…** (Personal or Shared, `Ctrl+S`); a layout changed since its view was opened shows a dot and offers **Revert** ([section 11](#11-saved-and-shared-views-compare)) |
| Rows, Columns, Filters | chips on the line (or lists in Build). A **hierarchy is one chip** (`⋔ Region ▾ Region › Country`) with a level stepper: ▲ up a level, ▼ the next level (`Alt+↑`, `Alt+↓`). Any number of fields in each, nested in the order given. The well's name or **+** opens its picker |
| Field picker | search, then **Hierarchies** (each one item; open it for its levels, each with a check), the fields by display folder, **More fields** (collapsed: the columns a hierarchy's levels are built from, the long tail). `↑↓` move, `→` levels, `Space` on or off, `Enter` use, `Esc` close; **Customize ›** in its foot |
| Values | on the line, the lit toggles **are** the values, in order; the unlit measures are a click away and **⋯** opens the Values picker. Each value's **▾** sets its function, its show-as and more ([section 4](#4-measures-and-how-each-total-is-made)). The same field may be a value twice (Sum of PV and Count of PV side by side) |
| The grid | rows in display order: a member with **+** (closed) or a header with **−** (open), its children indented, then its total (subtotals below; above puts the total on the member's own line); Others; the grand total. Each row label is shown in full (the row-header column is as wide as its labels, up to 460 px; its tooltip is the row's whole path). An empty member is **(Blank)**, muted, with a **?** that says the rows with no value are kept so every total is complete. Columns × measures; a holistic measure's header carries **H**, an approximate figure **≈** |
| Figures | one number format per measure: every figure of a column in the unit its largest reaches (`74.63 m` beside `0.84 m`, never `938,400.00`); the unit is said once (the **i**); an empty cell is blank, never 0.00 |
| Diversification | a non-additive measure's (a median, a percentile) total is its own figure; where an open node's parts add up to more, its row says **diversification** (total − Σ parts, the engine's figure). Nothing is said where there is no gap |
| Slicers | a strip above the grid: each slicer field's members as buttons (read from the engine, as you may see them); a button keeps or drops its member (a filter of the view), **All** clears it |
| Conditional formats | on a value's chip: **colour scale** or **data bars**, drawn from the figures shown over the members' cells (never changing a figure), kept with the view |
| Provenance popover | click a cell: its figure, exact or ≈, the function and how its totals are made, the members counted, the condition that selects them, the data version, the filters, what was computed and what came from the cache, its reference; **Rows** lists the members |
| Chart | a chart of the selected cells (or the top level), linked to the grid: a click on a bar opens that member |
| Export | what (the pivot, the rows of the selected cell, the definition) and how (Excel, CSV, JSON Lines, Arrow) |

**Keyboard** (the line under the grid shows them; `?` lists every key of the screen):

| Keys | What they do |
|---|---|
| `R` `C` `V` `F` | open the Rows, Columns, Values or Filters picker |
| `Shift+V` | open the View picker; `1`–`9` in it pick a ready-made view, `Ctrl+S` saves |
| `Alt+↑` `Alt+↓` | the first hierarchy in Rows a level up or down (the stepper's ▲ ▼) |
| `\` | Customize: the panes, and back to the line |
| `→` `←` | open or close a row (on its first cell); `Shift+→` opens every level below; `1`–`9` open the row axis to that level |
| `E` | explain a figure (its provenance); `Shift+E` expands the selected row by another field |
| `Enter` | a cell's rows |
| `G` `X` `L` `M` | chart, export, live, a comment (in a figure's Explain) |
| a chip: `Enter`, `Delete`, `Ctrl+←` `Ctrl+→` | its menu, remove it, move it in its well |

![The View picker, the compact line, the grid with most of the screen](../img/pivot/pivot-fields-views.png)

![The Rows picker: the hierarchies with their levels, the fields, More fields](../img/pivot/pivot-fields-rows-picker.png)

![The panes (Customize ›): Build and Fields](../img/pivot/pivot-fields-panes.png)

### 3. Sources and fields

| Source | What it is | Its fields | Its measures |
|---|---|---|---|
| A table (`bond`, `equity`, any stored kind) | Export data's table, read for you through its connector on the date | its columns, typed from the data contract (`string`, `date`, `number`) | the built-in functions over any field |
| `panel/<kind>/<panel>/<id>` | a table's or ladder's rows on its page: the same document, Sutra and business date | the fields of its Sutra's `pivot:` (masked ones left out) | the built-in functions |
| `table:<domain>.<name>` | a virtual table ([Tables and models](TABLES_AND_MODELS.md)) read for you on the date: its source as you may see it, then the table's rules, masks and hidden columns | its columns, typed by the table (`integer` and `decimal` as `number`, `date` and `timestamp` as `date`); a column masked for you is left out | the built-in functions |

A virtual table is read through the layer and staged in the engine's in-memory DuckDB like a panel's rows, at most
`drishti.tables.read-max-rows` rows (more is refused, never cut short); its date picker offers its source's dates. What was staged is
kept while nothing it was read from changed (the table's definition, the date, the source kind's data version, and who reads: user, roles,
attributes, raw): a view opened again then reads nothing. A source that keeps no data version is read on every open.

**Rows held in memory.** Two components pivot rows they already hold, and both ask the engine rather than add up a figure: a Sutra's
`pivot` panel (its document's rows, grouped by `by` and `across` with the panel's `agg`; ChartBinder hands them to the engine's in-memory
provider) and *Chart any table* on the shown rows (the page sends only the chart's fields to `POST /api/v1/pivot/inline`, at most 100,000
rows). The in-memory provider makes every state with the same built-in functions as the tabular provider, so the figures are equal.

A date field groups as `MATURITY:day`, `:week`, `:month`, `:quarter` or `:year`; a number as `PRICE:width=10` (buckets of a
width, labelled by their lower edge). A missing value is the member `(blank)`.

How a table is read, chosen per table:

| Route | When | How |
|---|---|---|
| **Direct lake** | the kind's one source is a Delta or Iceberg table on a local disk, a snapshot table (one partition holds the date), without deletion vectors or delete files, and every field you may use is a column it keeps | DuckDB reads the date's Parquet files itself: only the columns a statement uses (column pruning), the filters repeated on the raw columns so row groups and files are skipped by their statistics; masked columns are never named, so never read; no staging cap |
| **Staged** | any other table (a document store, an object store, masks that also change values inside other fields, memory-only data) | read once per date, data version and mask signature through Export data's own read and kept in the engine's in-memory DuckDB (`drishti.pivot.stage-keep` tables); over `drishti.pivot.stage-max-rows` rows refused in words, never cut short |

Memory-only data is never written: the executor has no spill folder unless `drishti.pivot.duckdb.temp-directory` names one. The estimate
of a lake table comes from its metadata (the files' bytes, the manifests' or add-actions' row counts); nothing is read.

#### Currencies and units

A field has a **unit**: an `amount` of the data contract is **money** in the currency of the row's currency field (`CURRENCY`, `CCY`,
`*_CCY`); a `rate` or a name ending `_PCT` is never summed (a sum of it is refused, with `avg` or `wavg` offered). A money total over
several currencies is **never added raw**: such a cell shows no figure and says *mixed currencies (EUR to USD)*; a cell in one currency
shows its figure and its currency. To add them, convert in the view:

```json
"currency": {"report": "USD", "rates": {"EUR": 1.08, "GBP": 1.27, "JPY": 0.0066}, "source": "ECB close 2026-10-30"}
```

Every money figure is then in USD (each row converted at its currency's rate before any aggregation; a row in a currency without a rate is
left out), the measures' unit says USD, and the provenance names the rates and their source. Counts stay counts.

#### Documents: paths, lists and grains

An entity of the lake is a **document**: a bond keeps its whole source record (JSON) beside a few promoted columns, and that record holds
nested parts. A bond of the market_data pack has `TERMS` (an object: `CURRENCY`, `COUPON_FREQUENCY`, `AMOUNT_ISSUED`, `SENIORITY`, ...),
`COUPONS` (a list: each coupon has `DATE` and `AMOUNT`) and `HISTORY` (a list: each point has `DATE` and `PRICE`). Every part of it can
be pivoted.

**A field is a Rachana path**, written as a Sutra binds it and as a BI dataset column's `path:` names it:

| Path | Means | One row per |
|---|---|---|
| `$.RATING` | a field of the bond | bond |
| `$.TERMS.CURRENCY` | a field of the `TERMS` object | bond |
| `$.COUPONS[0].AMOUNT` | the first coupon's amount | bond |
| `$.COUPONS[?@.AMOUNT > 3][0].DATE` | the date of the first coupon above 3, wherever it sits | bond |
| `size($.COUPONS)` | how many coupons the bond has | bond |
| `$.COUPONS[*].AMOUNT` | every coupon's amount | **coupon** (the `[*]` makes the grain) |
| `$.COUPONS[?@.AMOUNT > 3][*].AMOUNT` | the coupons above 3 | coupon |
| `$.HISTORY[*].PRICE` | every price point | **price point** |

The field list shows them grouped by what they count: the bond's own fields first, then *Each coupon (one row per coupon)*, *Each price point*,
each field under its readable name (*Coupons › Amount*, *Terms › Currency*). Type a path into the field search box and it is
offered as *Your path*, to drag to a zone like any field. The same paths work in a saved view, on the command line and in the API; the
answer names each field by its id (`COUPONS.AMOUNT`).

**A list field** (a promoted list of simple values, `TAGS: ["fx", "rates"]`) as a row or column field **counts each value**: a row
tagged fx and rates is in both cells, so totals across the field may count a row more than once, and the answer's note says so (the
grand total still counts each row once). `TAGS:join` shows the list as one label ("fx, rates") instead. One list field is exploded at a
time; give another `:join`. A filter on a list field keeps the rows holding any chosen value. The note is shown in the strip above the grid whenever a list field is exploded, so a total is never read as a count of rows without it.

A list column in a grid or table is filtered from its column menu by *Contains*, *Any of* or *All of*; an expanded list makes its row taller.

**The rules, so a figure is never counted twice:**

1. **One grain per view: the finest list its rows, columns and values use.** Rows *Rating* and values *Sum of Coupons › Amount* aggregate one
   row per coupon.
2. **A coarser figure in a finer view counts each parent once.** *Sum of Terms › Amount issued* (a bond field) in a coupon view adds each bond's amount
   once in each cell, never once per coupon: a bond with five coupons adds its amount once.
3. **Two separate lists are never crossed.** Coupons and price points of the same bond are independent lists; a view that would put a coupon field and
   a price-point field on the same rows is refused with the reason (five coupons and thirty price points would make a hundred and fifty rows). Look at them side by side
   as two views.
4. **A filter on a list keeps the parents with any element matching.** *Coupons › Amount above 3* on a bond view keeps the bonds with a coupon above 3;
   on a coupon view it keeps those coupons. Add `~all` to the filter's field (`$.COUPONS[*].AMOUNT~all`) to keep the bonds whose coupons
   **all** match.
5. **Masks apply per path:** a field hidden for you is not offered at any depth, and the record you read is the one your masks leave.

**How a path is read**, chosen per view, fastest first (the cell's provenance names the route):

| Route | When | What is read |
|---|---|---|
| **Promoted column** | the path names a field the connector promotes (`layout.<kind>.columns`) | that typed column |
| **BI dataset** | every list field the view uses is a column of a published BI dataset table over that list (`source: {kind: bond, each: COUPONS}`), and nothing is masked for you | that table's cached layer (Parquet, one row per element) |
| **Ad hoc** | anything else | each document of the date, by DuckDB's JSON functions; the scan estimate says the cost first, and a kind past `drishti.pivot.stage-max-rows` documents is refused with the cheaper route named |

An administrator sees, under the field list, the paths people typed most on that source, with **Promote** (the connector's page: add the
field to its `layout.<kind>.columns`) and **Add to dataset** (the BI dataset editor: a `path:` column). Both make the path a column read.
`GET /api/v1/pivot/paths?source=bond` lists them.

##### Worked examples on the market_data pack

Each view below runs on the `bond` kind of the market_data pack. Each can be saved as a view, so it opens with `PIVOT @<you>/<name> <GO>`.

**1. Coupon amounts by rating and year: one row per coupon.** Rows `$.RATING`, columns `$.COUPONS[*].DATE` by year, values the sum of
`$.COUPONS[*].AMOUNT`. The view reads every coupon of every bond, and a bond with no rating is the member *(blank)*.

Run these from the Drishti folder (the repository root, or the install folder of a release).

```
drishti.py pivot run --source bond --rows '$.RATING' --cols '$.COUPONS[*].DATE:year' --values 'sum($.COUPONS[*].AMOUNT)'
```

```yaml
source: bond
rows: [$.RATING]
columns: [$.COUPONS[*].DATE:year]
values:
  - {measure: sum($.COUPONS[*].AMOUNT), as: Coupon amount}
```

**2. Bonds by currency and seniority: an object path.** Rows `$.TERMS.CURRENCY`, columns `$.TERMS.SENIORITY`, value `count()`. One row per bond.

```
drishti.py pivot run --source bond --rows '$.TERMS.CURRENCY' --cols '$.TERMS.SENIORITY' --values 'count()'
```

```yaml
source: bond
rows: [$.TERMS.CURRENCY]
columns: [$.TERMS.SENIORITY]
values:
  - {measure: count(), as: Bonds}
```

**3. Amount issued per rating without double counting: a bond figure in a coupon view.** Rows `$.RATING`, values the sum of
`$.TERMS.AMOUNT_ISSUED` and the count of `$.COUPONS[*].DATE`. The coupons make the grain, and each bond's amount issued is added once.

```
drishti.py pivot run --source bond --rows '$.RATING' --values 'sum($.TERMS.AMOUNT_ISSUED)' --values 'count($.COUPONS[*].DATE)'
```

```yaml
source: bond
rows: [$.RATING]
values:
  - {measure: sum($.TERMS.AMOUNT_ISSUED), as: Amount issued}
  - {measure: count($.COUPONS[*].DATE), as: Coupons}
```

**4. Price points by year: one row per price point.** Rows `$.HISTORY[*].DATE` by year, value `count()`.

```
drishti.py pivot run --source bond --rows '$.HISTORY[*].DATE:year' --values 'count()'
```

```yaml
source: bond
rows: [$.HISTORY[*].DATE:year]
values:
  - {measure: count(), as: Price points}
```

Two views that would cross lists are refused rather than answered: rows `$.COUPONS[*].AMOUNT` and columns `$.HISTORY[*].PRICE` answers
*Coupons and History are separate lists of each bond: a view that crossed them would count every pair … Pick one, or compare them side by side
as two views.*

### 4. Measures and how each total is made

**A cell or a total is made from its members, never from other cells' figures.** What differs by kind is how:

| Function | Kind | A total is | In Excel |
|---|---|---|---|
| `sum(x)` | mergeable | the sum of its own rows (compensated) | `SUM` of its parts |
| `count()`, `count(x)` | mergeable | the rows (or values) of its own rows | `SUM` of its parts |
| `avg(x)` | mergeable | Σx / n of its own rows, never an average of averages | value |
| `min(x)`, `max(x)` | mergeable | the extreme of its own rows | value |
| `wavg(x, w)` | mergeable | Σwx / Σw of its own rows | value |
| `var_samp(x)`, `var_pop(x)`, `stddev_samp(x)`, `stddev_pop(x)` | mergeable | Welford's state of its own rows | value |
| `median(x)`, `percentile(x, q)` | holistic, exact; ≈ by its sketch (KLL, ±1.65% of rank) when asked or large | exact: the quantile of its own values (linear interpolation, as DuckDB's `quantile_cont`); ≈: the merge of its cells' KLL summaries | value |
| `distinct(x) (also written `count_distinct(x)`) | holistic, exact; ≈ by its sketch (HyperLogLog, ±1.6%) when asked or large | exact: the distinct values of its own rows; ≈: the merge of its cells' registers | value |

A holistic function's total is its own figure, never a sum of its members' figures, so the members of a node can add up to more than the node: the gap
(Σ children − total) is shown beside every open node's total as **Σ−total**, the diversification. A function has one name ([FUNCTION_CATALOGUE.md](../../architecture/FUNCTION_CATALOGUE.md));
its sketch is how it is computed when ≈ is accepted, with a stated error, never a second name
([Pivot at scale, section 1](PIVOT_SCALE_AND_CUBES.md#1-scale-sketches-rollups-progressive-answers-and-the-cluster)); custom functions are in [section 19](#19-custom-functions).

Show values as: a value may carry `showAs` (`pct-grand`, `pct-row`, `pct-column`, `pct-parent-row`, `rank`, `ntile:<n>`,
`diff:<n>:<dimension>`, `pct-change:<n>:<dimension>`); it is computed from the finished figures, so a total is never broken. The same
is written as a function around the aggregate, which is how the catalogue names it: `pct_of_total(count())`,
`pct_of_row(...)`, `pct_of_column(...)`, `pct_of_parent(...)` (the level above on the rows), `ntile(avg(YIELD), 4)` (the bucket
among the siblings), `diff(avg(PRICE), 1, MATURITY:year)` and `pct_change(avg(PRICE), 1, MATURITY:year)` (along a dimension on the
rows or the columns). The column header is the text as written; the raw figure stays in the answer beside the shown one. The statistics
(`skewness`, `kurtosis`, `corr`, `slope`, `iqr`, `trimmean`, `mode`, `string_agg` …) are ordinary values:
[FUNCTIONS.md](../FUNCTIONS.md).

#### Choosing a function in the screen

A value's **▾** (on the line, or on its chip in Build) offers, in plain words, **only the functions valid for its field**, as the source's
catalogue says them (`GET /api/v1/pivot/catalogue`: each field's `functions`):

| Field | Offered | Shown off, with the reason |
|---|---|---|
| a number (money, a count) | Sum, Count, Distinct count, Average, Weighted average…, Min, Max, Median, Percentile…, Variance, Std dev | none |
| a rate or a percentage (`unit: rate`, `pct`) | the same without Sum | **Sum**: "a rate is never summed (an average or a weighted average is)" |
| a text, a date, a hierarchy level | Count, Distinct count | **Sum**: "not a number: count it, or count its distinct values" |

**Weighted average…** asks for its weight (another number field: `wavg(YIELD, PRICE)`); **Percentile…** for its quantile (p50, p90, p95,
p99 or one typed: `percentile(YIELD, 0.99)`). **Custom ƒ…** opens the Rachana formula editor (a formula, `avg(YIELD) - avg(COUPON)`, or a
custom function, `wret(RET, W)`); the server checks it before it is used and says why when it cannot. The custom functions you may use
([section 19](#19-custom-functions)) are listed as **ƒ name**. **Add another value of YIELD** puts the same field in Values again with
another function, so Average of YIELD and Count of YIELD stand side by side.

![A value's menu: the functions valid for a number field, Custom ƒ…, Show value as](../img/pivot/pivot-fields-value-menu.png)

**Show value as** offers the forms the engine computes (the catalogue's `showAs`), and only those: % of grand total, % of row total, % of
column total, % of parent row, Rank among siblings, Quartile among siblings, and, for each field on the rows or columns, *Difference from
previous* and *% change vs previous* (`diff:1:<field>`, `pct-change:1:<field>`). A share of a measure that does not add up is shown off,
with the reason. Running totals are not a form of the engine and are not offered. The figure is computed by the server from the finished
figures; the raw figure stays in the answer.

### 5. Nested rows, opened lazily

Rows are levels. Only level one is computed at first; opening a member computes **its children only**: one statement for that node's
children and their columns, every other cell read from the partial-state cache. A ten-level hierarchy over a big table opens as fast as one
level. The answer says what it did: "18 cells · 6 sets (4 from the cache) · 1 queries".

- **+** opens a member by the next row field; a member on the last row level is a leaf and has no **+**.
- **Expand by…** (`E`): open any member by a field other than the next row field, per member: BB by currency, A by seniority, in one grid,
  a leaf included. The totals stay right: each node is its own cell key.
- **Open to level N** (`1`–`9`): every member down to level N.
- The open nodes are part of the view (its `expanded` list), so a saved view and a link reopen them.

**Names on the rows.** A source can name its members: it shows an entity's name where the row field is an id, and the row's tooltip
keeps the id. Keys, paths, filters and figures use the id. A member with no name shows its id. In the answer, a named row has a `name` next to its `value`.

**The Rows view.** The **Rows view** chip shows the source's rows instead of the pivot, grouped by the Rows well, on the grid's server row
model: a level is asked of the server (`POST /api/pivot/blocks`, the server's `/api/v1/pivot/blocks`) a block at a time, opening a group asks
for that group's level only, a sort or filter is asked of the server for the open levels, and a level of at most 2,000 rows is read whole
and sorted on the page. A block comes as Arrow where the server can write it and as JSON where it cannot (a group level that carries
members). A column's menu has **Is in a list…** and **Is not in a list…**: type values separated by commas, or paste a column from Excel (new lines and tabs separate values; a value in double quotes keeps its commas); the server keeps (or drops) the rows whose value is in the list, before it adds anything up. Tick rows by clicking them; **Select all rows** is kept as "all except these rows", so rows not yet on the page count
(`all except 2 (58 rows)`); **Hide ticked rows** takes ticked rows off the screen only. Values are the pivot's `sum`, `avg`, `min`, `max`,
`count`, `count_distinct`, `median`, `first` and `last` figures; `first` and `last` take an order column (`"by"`, below). The pivot's own column axis,
totals, compare and Explain stay in the pivot.

**First and last by an order column.** A group has no order of its own, so `first` and `last` always name one: `first(MTM by TRADE_DATE)`
is the `MTM` of the group's earliest row, `last(MTM by TRADE_DATE)` of its latest. In a pivot view write it as the measure
`first(MTM by TRADE_DATE)`; in the Rows view's value column write `{"colId": "MTM", "agg": "first", "by": "TRADE_DATE"}` (the earlier key `aggFunc` is deprecated: read through Elements 5.x, removed at 6.0). The server computes
it (a `min`/`max` of the order and `arg_min`/`arg_max` over the order and the value on the lake's tables, the same answer from the rows on any
other route). Order values are numbers or text (a date or a timestamp as ISO text orders right; number-like text counts as a number). Two rows
with the **same order value give the smaller value** (for `first` and for `last`), so the answer never depends on row order or on how a cluster
split the rows. A row with a null order or a null value is ignored; a group with none has no figure. Without `by` the request is refused:
`first needs an order, a group has none of its own: write it with by, first(MTM by TRADE_DATE)`. A model measure cannot use them yet.

### 6. Top N, Others and sorting

A level may show its top N members by a measure and one **Others** member: "Others (3 of 5)". Others' figures are computed from **its own
members** (the rows of the members not shown), for every measure: a median of Others is the median of those rows, never total minus the
top N. Others is not opened further (its rows can be exported).

**Top N when you ask ≈.** With the screen's **≈** switch on (or `"exact": false`), a level whose top N is ranked by a count of rows
(`count()`, or `count(x)` of the level's own field) and whose field is plain text is chosen **before** the level is read: one Space-Saving
summary of the field (10·n counters) is made for the parent's cell, the members it ranks first are the level, and only their cells are
read. The figures shown are exact, each from its own rows; only the choice of members is ≈, within a stated bound: every count the summary
keeps is over by at most its floor, and a member holding more than 1/(10·n) of the rows is always listed. Others then reads "Others (≈: the
rest after a top N chosen by a summary)" and its figures are still its own members' exactly. A top N ranked by anything else (a sum, an
average), a grouped date or number bins, and every view not asking ≈ rank every member exactly; the answer's notes say which.
Use it for a level with very many members (issuers, instruments) where reading every member's cell would be the cost.

Each level sorts on its own: by label in the field's type order (numbers by value, dates by time, text alphabetically, `(blank)` last),
or by a measure, ascending or descending. A sort never moves a child out of its parent.

### 7. Provenance, rows and cell references

Every answer has a provenance id (`pv:<date>:<hash>`); every cell's provenance (members, condition or scope, the measures' kinds, the data
version, filters, statements run, cache hits, time) is kept for the last `drishti.pivot.provenance-kept` answers.

**Rows** lists a cell's member rows, paged, as you may see them.

A **cell reference** names a cell of a saved view by its coordinates, not its position: `pivot://asha/bond-ratings@4/Average yield[RATING=BB-,
CCY=USD]`. It survives re-sorting, new columns and a new date; a coordinate that is gone says "not in the view", never 0. Copy it from the
popover; resolve it with `GET /api/v1/pivot/cells?ref=...`. In a Sutra, Rachana reads the same cell: `cell('asha/bond-ratings', 'RATING',
'BB-', 'CCY', 'USD')`, and a compute engine's measure for one scope: `measure('<engine>', '<scope>')`, both answered by this
engine for the person viewing ([RACHANA_REFERENCE.md](../RACHANA_REFERENCE.md#functions)).

### 8. The scan estimate, budgets and busy protection

Before a view runs, the screen shows what it will read. Over `drishti.pivot.estimate.confirm-above-seconds` (60) or `confirm-above-rows`
(500 million), it asks first. A table not yet read for you has an unknown size until its first pivot.

- **Cell budget**: a view of more visible cells than `drishti.pivot.max-cells` (20,000, totals included; `max-holistic-cells`, 5,000,
  with a holistic measure) is refused with the count and how to narrow it (`422 DRS-5702`), never cut short.
- **Busy protection**: a view of more than `drishti.pivot.busy-cells` cells asks the admission gate before it opens deeper levels; a
  refusal is `503 DRS-9507` with `Retry-After`.

### 9. Charts of a selection

Select cells (click, Shift+click or Shift+arrows) and press `G`. With nothing selected the chart shows the top level. A measure that adds up
(sum, count) is drawn as bars that sum to the total. **A measure that does not add up is never stacked**: a median by rating is drawn as the ratings'
bars beside the grand total's, with the diversification as its own bar, and the chart says so in words. The diversification is the engine's
own gap of the charted column (each open row's `diversificationByColumn` in the answer, Σ parts − total; drawn as total − Σ parts): the
browser adds up nothing. The gap is given only when the row's total and every one of its parts have the figure; when one has none
(a hidden cell, say) it is `null` and no bar is drawn: never a sum of some of the parts. A bar's click opens that member in the
grid. ECharts is vendored; nothing comes from a CDN.

### 10. Export

**Export** (`X`) asks what and how:

| What | Contents |
|---|---|
| The pivot as shown | Excel: one sheet with the rows as shown, numbers as numbers, Excel's own row **outline levels** (grouping with + and −, summaries below or above as on screen); a **`SUM` formula only where a measure's total is the plain sum of its parts** (sum, count), every other figure the engine's value; a **Provenance** sheet (who, when, the provenance id, the data, the filters, every measure's function, kind, exactness and how its totals are made). CSV: one row per cell and measure (`ROW, COLUMN, <dimensions>, MEASURE, VALUE, EXACT, MEMBERS, KIND`) or the grid as shown. Arrow: the cells as a columnar stream |
| The underlying rows | the selected cell's member rows as CSV, as you may see them (up to `drishti.pivot.export.rows-max`) |
| The definition | the view as YAML, no figures |

**JSON Lines** (the data standard) writes one object a cell and measure (`row`, `column`, `coords` by dimension, `measure`, `value` as a number, `exact`, `members`, `kind`), and the rows of a cell one object a row. An xlsx of more rows than `drishti.pivot.export.xlsx-max-rows` is refused with CSV or Arrow offered. Every export is audited (who, the view,
what, the format, the size), never its values.

### 11. Saved and shared views, compare

**Save view** keeps the definition (never the numbers) under your name, each save a new version; **Share** adds people or roles
(`role:analyst`). A reader opens a shared view with their own entitlements and masks. `PIVOT @owner/name <GO>` opens one.

**The View picker** (`Shift+V`, the **VIEW** chip in front of the line) lists three kinds of view, with no store of its own:

| Group | What | From |
|---|---|---|
| Ready-made (keys `1`–`9`) | the preset's layouts; a source without a preset offers its *Default layout* | `views:` of the preset in `drishti-console/config/pivot-presets.yaml`; a view naming a field the source does not have (a hierarchy not configured) is left out |
| My views | your saved views of this source | the saved views above |
| Shared with me | the views others shared with you or your roles | the same |

**Save view as…** names the layout (letters, digits and dashes are kept: *Rating review* is saved as `rating-review`) and saves it
**Personal** or **Shared** (with people, or `role:analyst`), `Ctrl+S`. A ready-made view is laid over the landing: the scope, the date and the
lens's options you chose stay. When the layout changes after a view was opened, its chip shows a dot and the picker offers **Revert**.

![The View picker: ready-made, my and shared views, Save view as…](../img/pivot/pivot-fields-view-picker.png)

A preset names the ready-made views and, with `view:`, the one it opens with:

```yaml
presets:
  bonds:
    mode: views                      # views (the default), compact or panes
    view: by-rating                  # optional: the ready-made view it opens with (default: the source's landing)
    views:
      - id: by-currency
        name: By currency
        detail: Currency › Rating · count, average yield
        rows: [$.TERMS.CURRENCY, RATING]
        values: [{measure: "count()", as: Bonds}, {measure: "avg(YIELD)", as: Average yield}]
        expandTo: {rows: 2, columns: 1}
```

On a page's table, an author may **promote** the view to the Sutra (`POST /api/v1/pivot/promote` `{"sutra", "view", "note", "preview"}`):
the Sutra's next version with the panel's `pivot:` arrangement, through review when review is on; a view the arrangement cannot say (a
grouped date, a median, a filter that leaves values out) is refused in words and stays a saved view
([RACHANA_REFERENCE.md](../RACHANA_REFERENCE.md#pivot-pivot-on-a-table-or-ladder)).

**Compare** picks another date: each cell shows its change (▲/▼) and new or gone cells are marked; the API answers both sides and the
differences.

**Versions.** Every save of a view is kept: `GET /api/v1/pivot/views/{owner}/{name}/versions` lists them, `/diff?from=1&to=2` says what
changed in the definition (rows, columns, values, filters, open nodes, sorts, top N, date) and `POST /api/v1/pivot/views/{name}/restore`
with `{"version": 1}` saves an old one again as the next version (the versions between stay). A view keeps its definition, never numbers.
Comments on its cells are kept beside its versions ([Pivot at scale, section 4](PIVOT_SCALE_AND_CUBES.md#4-cell-comments)).

### 12. Who sees what

- A table is read through Export data's own read for you: a table you may not open is not offered; a **masked column is not read at
  all**, so it cannot be a dimension, a measure's input or a filter (`403 DRS-5705`).
- `drishti.pivot.aggregate-only.min-members-per-cell` (1 as shipped) hides the figures of a cell with fewer members.
- Every view run, rows read and export is audited without values.

### 13. The view as JSON

```json
{ "source": "bond", "date": "2026-10-30",
  "rows": ["RATING", "ISSUER_NAME"], "columns": ["MATURITY:year"],
  "values": [{"measure": "avg(YIELD)", "as": "Average yield"}, {"measure": "median(Z_SPREAD)", "as": "Median spread"}],
  "filters": {"RATING": {"in": ["BB", "BB-"]}, "TERMS.SENIORITY": {"notIn": ["Subordinated"]}},
  "expanded": [{"axis": "rows", "path": [["RATING", "BB"]], "by": "ISSUER_NAME"}],
  "expandTo": {"rows": 1}, "sort": {"ISSUER_NAME": {"by": "Average yield", "desc": true}},
  "top": {"ISSUER_NAME": {"n": 10, "by": "Average yield"}}, "subtotals": "below" }
```

The answer has `rows` and `columns` in display order (each with `key`, `kind` node, header, total, others or grand, `depth`, `label`,
`path`, `expandable`, `expanded`, `by`, and `diversification` on a holistic total), `cells` keyed `rowKey|colKey` (each with `values`,
`members`, `coords`, `notes` where a figure is missing), `measures` (id, label, kind, plainSum, exact),
`computed` (sets, fromCache, queries, ms), `provenance` and `provenanceShared`.

### 14. The API

| Call | Does |
|---|---|
| `GET /api/v1/pivot/sources` | the sources you may pivot |
| `GET /api/v1/pivot/catalogue?source=&date=` | a source's fields, measures, functions, dates, masked count; for the pickers each field's `group` (hierarchy, field, measure), `folder`, `hidden` (More fields), `hierarchy` and `functions` (those valid for it), each measure's `folder` and `perCell`, the source's `hierarchies` (`{id, title, levels: [{field, label}], columns}`) and `showAs` (the forms the engine computes) |
| `POST /api/v1/pivot/query` | a view (or `{"view": "owner/name"}`) → its answer |
| `POST /api/v1/pivot/blocks` | the grid's server-side block request `{source, date, startRow, endRow, sortModel, filterModel, rowGroupCols, groupKeys, valueCols}` (at most 5,000 rows a block): a group level's members with their figures, or the rows under a path; JSON, or Arrow with `Accept: application/vnd.apache.arrow.stream`; filter types `text`, `number`, `date`, `set`, `list`, `blank` |
| `POST /api/v1/pivot/estimate` | the scan estimate; nothing read |
| `POST /api/v1/pivot/expand` | `{view, axis, path, by}`: the view with that node open; only its children computed |
| `POST /api/v1/pivot/compare` | `{view, otherDate}`: both answers and the differences per cell |
| `POST /api/v1/pivot/rows` | `{view, coords, offset, limit}`: a cell's member rows |
| `POST /api/v1/pivot/inline` | `{fields: [{name, type}], rows: [[…]], view}`: rows the caller already holds (at most 100,000; field names of letters, digits and `_`; type `string`, `number` or `date`), aggregated by the engine; the view's `source` is ignored |
| `GET /api/v1/pivot/cells?ref=` | a cell by reference |
| `GET /api/v1/pivot/provenance/{id}?cell=rowKey|colKey` | an answer's or a cell's provenance |
| `GET, POST /api/v1/pivot/views`, `GET /views/{owner}/{name}`, `DELETE /views/{name}` | saved views |
| `POST /api/v1/pivot/promote` | a page table's view as its Sutra's `pivot:` arrangement (an author; `preview: true` shows the next version) |
| `POST /api/v1/pivot/export` | `{view, what: pivot|rows|definition, format: xlsx|csv|jsonl|arrow, shape: cells|grid, delimiter, bom, coords}`, streamed |
| `GET /api/v1/pivot/functions`, `GET /functions/{owner}/{name}?version=` | custom functions you may use ([section 19](#19-custom-functions)) |
| `POST /api/v1/pivot/functions/test` | a definition and sample rows: the harness and the playground; nothing saved |
| `POST /api/v1/pivot/functions` | save a new version after its harness passes |
| `POST /api/v1/pivot/functions/{owner}/{name}@{v}/submit`, `/approve`, `/revoke` | sharing: approval by someone who is not the author, withdrawal |
| `POST /api/v1/explain` `{kind: pivot, measure: cell, view, from, to, fromDate, toDate, by, order, price, quantity}` | the one Explain of a cell: the difference in steps that add up ([section 20](#20-why-did-it-move-explain-the-difference)) |
| `POST /api/v1/pivot/whatif` | `{view, whatIf: {exclude, changes, add}}`: the view with the overlay beside the original ([section 21](#21-what-if)) |
| `GET /api/v1/pivot/views/{owner}/{name}/versions`, `/versions/{n}`, `/diff?from=&to=`; `POST /views/{name}/restore` `{version}` | a saved view's versions (every save kept), one version, what changed between two, an old one restored as the next version |
| `POST /api/v1/pivot/query` with `"exact": true` or `false` | exact on request, or ≈ by the sketches at any size ([Pivot at scale, section 1.1](PIVOT_SCALE_AND_CUBES.md#11-sketches-with-a-stated-error-and-exact-on-request)) |
| `POST /api/v1/pivot/query?progressive=true` | server-sent events: `approximate` (from a sample, with intervals) then `exact` |
| `GET, POST /api/v1/pivot/rollups`, `DELETE /rollups/{id}`, `POST /rollups/{id}/refresh` | rollups: list with advice; define, remove, refresh (administrators) |
| `POST /api/v1/pivot/query` with `"rollups": false`, `"progressive": false` | the screen's switches as options: no rollup answers, no ≈ first answer; every answer's `computedAs` says what was asked and what answered ([Pivot at scale, section 2](PIVOT_SCALE_AND_CUBES.md#2-the-screens-switches-exact-or--progressive-rollups)) |
| `POST /api/v1/pivot/live`, `GET /live`, `GET /live/{id}/events`, `DELETE /live/{id}` | a live pivot: started (its first answer, id and node), listed, streamed (`answer`, `patch`, `reshape`, `status`), ended ([Pivot at scale, section 3](PIVOT_SCALE_AND_CUBES.md#3-live-pivots)) |
| `GET, POST /api/v1/pivot/views/{owner}/{name}/comments`, `POST /comments/{id}/resolve`, `/reopen`, `DELETE /comments/{id}` | a saved view's cell comments ([Pivot at scale, section 4](PIVOT_SCALE_AND_CUBES.md#4-cell-comments)) |

Details and the error codes: [API_REFERENCE.md, Pivot engine](../API_REFERENCE.md#23-pivot-engine-apiv1pivot).

### 15. The command line

```
drishti.py pivot sources
drishti.py pivot fields bond
drishti.py pivot run --source bond --rows RATING,ISSUER_NAME --values "count()" --values "avg(YIELD)" --open RATING=BB
drishti.py pivot run --source bond --rows RATING --cols MATURITY:year --values "avg(YIELD)" --values "median(Z_SPREAD)"
drishti.py pivot run --source bond --rows RATING --top RATING=5 --csv out.csv
drishti.py pivot estimate --view asha/bond-ratings
drishti.py pivot export --view asha/bond-ratings --format xlsx -o bond-ratings.xlsx
drishti.py pivot save bond-ratings --source bond --rows RATING --values "avg(YIELD)" --share role:analyst
drishti.py pivot views
drishti.py pivot functions test wret.yaml --sample rows.csv --group RATING
drishti.py pivot functions save wret.yaml --sample rows.csv
drishti.py approvals approve function asha:wret@1 --comment "reviewed" --param scope=group:credit
drishti.py pivot explain --view asha/bond-ratings --cell RATING=BB --from 2026-09-30 --to 2026-10-30 --by ISSUER_NAME
drishti.py pivot whatif --view asha/bond-ratings --scale PRICE=1.1@RATING=BB --exclude ISSUER_NAME="Verdant Agri Holdings"
```

More in [CLI_REFERENCE.md](../CLI_REFERENCE.md#pivot-the-pivot-engine).

### 16. Settings

All under `drishti.pivot` in `config/engines/pivot.yaml` (the switch `drishti.engines.pivot.enabled` there too), listed in [CONFIGURATION.md](../../admin/CONFIGURATION.md): `enabled`, `max-cells`,
`max-holistic-cells`, `busy-cells`, `cache-mb` (the partial-state cache `pivot.states`, in the one memory budget), `provenance-kept`,
`local-shards`, `stage-max-rows`, `stage-keep`, `duckdb.connections`, `duckdb.threads`, `duckdb.memory-limit-mb`, `duckdb.temp-directory`,
`estimate.confirm-above-seconds`, `estimate.confirm-above-rows`, `aggregate-only.min-members-per-cell`, `export.xlsx-max-rows`,
`export.rows-max`; custom functions under `functions` (`formula`, `sql-macros`, `require-approval`, `approver-role`,
`holistic-max-rows`, `holistic-max-mb`, `harness.tolerance`, `harness.seeds`, `harness.max-ns-per-row`, `python.enabled`,
`python.interpreter`, `python.workers`, `python.timeout-seconds`, `python.memory-mb`, `python.batch-rows`, `java.enabled`, `java.dir`);
the scale keys of [Pivot at scale, section 1.6](PIVOT_SCALE_AND_CUBES.md#16-settings); and `drishti.admission.retry-after.pivot-view`.

### 17. Refusals and their codes

| Code | Status | When |
|---|---|---|
| DRS-5701 | 400 | a view it cannot answer: an unknown field or function, a field twice, a bad grouping, sort or show-as |
| DRS-5702 | 422 | over the cell budget (with the count), a table over `stage-max-rows`, an xlsx over `xlsx-max-rows` |
| DRS-1020 | 404 | the engine is switched off here (DRS-5703 when an edition has no PIVOT) |
| DRS-5704 | 404 | a saved view, provenance id or source that is not there (or not shared with you) |
| DRS-5705 | 403 | a masked field asked as a dimension, input or filter |
| DRS-5720 | 504 | a view computed across the cluster where a node's share had no answer by the deadline (no other node could answer it) |
| DRS-9507 | 503 | busy protection: a large view did not start; `Retry-After` |
| DRS-5710 | 400 | a custom function refused as written (its code, inputs, kind or name) |
| DRS-5711 | 422 | a custom function whose harness did not pass: not saved, with the first failure |
| DRS-5712 | 403 | approval: the author approving, someone who is not an approver, a function not approved for you, a plug-in jar changed since approval |
| DRS-5713 | 404 | a custom function's language is off here (Python and Java plug-ins as shipped) |
| DRS-5714 | 422 | a custom function past a limit: a state over its bound, a call over its time, every worker busy |
| DRS-5715 | 403 | a custom function in an official run, or an official measure's name |
| DRS-5716 | 400 | an explanation or a what-if it cannot make as asked |
| DRS-5721 | 422 | a live pivot refused or ended: live pivots off, your or the server's live views at their most, over the live cell budget, an exact live view over `drishti.pivot.live.max-rows`, a view pinned to a past version |
| DRS-5722 | 400 | a cell comment refused: empty or over 2,000 characters, a cell or measure not of the view, an Others cell, not the author's or the owner's to change |

### 18. How it is built

The engine is `engine-analytics` of drishti-platform-engines (plain Java, no Spring; the host calls it in process): the pivot model (views, cell keys, nested axes), the provider
SPI (`PivotProvider`: catalogue, estimate, evaluate a plan of declarative cell sets into partial states, drill), the function SPI
(`AggFunction`: start, add a columnar batch, merge, finish; mergeable, sketch or holistic; each with its SQL state form), the built-ins,
the `GROUP BY GROUPING SETS` compiler and the DuckDB tabular provider, the in-memory provider (`RowsProvider`: rows held in memory, the
same states by the functions' own `add`), partial states merged in a fixed order (`OrderedMerge`), the
partial-state cache, the split-and-merge harness and the exports. The server wires it: Export data's tables as sources,
REST, busy protection, saved views and audit. The console only draws: `drishti_pivot-engine.js` asks the engine and lays its answer out,
`drishti-grid` (Drishti Elements) is the one grid (the Pivot screen and the nested `pivot` panel), and nothing in the browser adds up a figure.

The engine is also Rachana's only source of aggregates ([ONE_GRAMMAR.md](../../architecture/ARCHITECTURE.md#23-one-grammar-one-engine)): it registers every built-in
into Rachana's function table (`sum`, `count`, `avg`, `min`, `max`, `median`, `percentile`, `distinct`, `wavg`, `variance`, `stddev`,
the `_once` forms: a parent with two different values is a data error, an empty cell with a note), the grouping behind `group(...)`, and `measure(...)` and `cell(...)`, so a sum in a Sutra and a sum in a pivot cell
are the same `AggFunction`. A Sutra's `pivot` panel writes its groupings as Rachana paths and its value as one of these
(`by: "@.RATING"`, `across: "@.TERMS.CURRENCY"`, `value: avg(@.YIELD)`). Every function, once, is listed in [FUNCTIONS.md](../FUNCTIONS.md).

### 19. Custom functions

When the built-ins are not enough, write your own aggregation function. Every function, built-in or yours, is the same four steps:
`start` (an empty state), `add` (a columnar batch of a cell's rows: only the inputs you declare, already ruled and masked for the reader),
`merge` (two partial states of the same cell as one) and `finish` (the figure). A function's **kind** says how its totals are made:
**mergeable** (a small state, an exact merge: totals are merged states, never figures added up), **sketch** (a bounded state with a stated
error) or **holistic** (no merge: every cell gets all of its rows in one call, up to `holistic-max-rows`).

| Language | Write | Runs | Kind | On as shipped |
|---|---|---|---|---|
| **Formula** (Rachana) | `sum(r * w) / sum(w)`, `calc(sum(CHG), where = CHG < 0) / sum(abs(CHG))`, `percentile(x, 0.99) - percentile(x, 0.01)`, `calc(count(), where = CHG < 0) / count()` | in the same `GROUPING SETS` statement as the built-ins | the kind of its parts (a ratio of sums is mergeable; a formula with a median is holistic) | yes |
| **SQL macro** (DuckDB) | `CREATE MACRO wret(r, w) AS sum(r * w) / sum(w)`; `CREATE MACRO slope(y, x) AS regr_slope(y, x)` | a macro that is a formula of the built-ins is rewritten into their states (mergeable, exact); any other runs in DuckDB per grouping set (holistic) | as found | yes |
| **Python** | a class with `start`, `add`, `merge`, `finish`, decorated `@function(name=..., kind=Mergeable, inputs={...})` | the node's sandboxed `pivot-fn` worker pool, fed Arrow batches over a pipe (never a file) | as declared, proven by the harness | no (`functions.python.enabled`) |
| **Java plug-in** | a class implementing `AggFunction` in a jar in `functions.java.dir` | in the server; the jar pinned by its SHA-256 when an administrator approves it | any | no (`functions.java.enabled`) |

A view uses a function as `fn:owner/name@version(FIELD, FIELD)`: the fields are bound in order to the function's declared inputs. Without
`@version` the latest version you may use is taken, and the column header says which (`fn:asha/wret@2 by asha`). A formula can also be
written straight into a view's values, unnamed: `sum(CHG) / sum(abs(CHG))`.

A formula is a Rachana expression ([RACHANA_REFERENCE.md](../RACHANA_REFERENCE.md#rachana-el-expressions)) over the cell's rows: the
aggregates of [FUNCTIONS.md](../FUNCTIONS.md) with an optional `where = <condition>`, `count()` for the rows, `&&`, `||`, `!`, `null`,
`c ? a : b` and `power(x, n)`. A formula saved in a view, a view's version or a formula function in Python's style (`and`, `None`,
`x if c else y`, `**`) is rewritten into Rachana once when the server starts, in place and audited (`pivot-formula-migrate`); its figures do
not change.

**The harness.** A function is saved, shared or used only after its harness passes on sample rows: one pass; batches of 1, 7, 1,000 and
65,536 rows; the rows split into 2, 3 and 16 random parts merged left-deep and balanced under five seeds, every state serialised and read
back as the cluster does; an empty cell, a part of nulls, a single row, 100 equal rows, infinities and NaN; a state read back finishes to
the same figure; the same rows give the same bits twice; the cost a row (judged on 1,000 rows or more, the fastest of up to five warm
runs, so a busy machine does not refuse a function within its limit); the state within its declared bytes. A mergeable function whose
split-and-merge answer differs from one pass by more than its tolerance (1e-12 relative) fails, with the run that differed and by how much.

**The playground.** On the pivot screen, **Functions** (`U`): write the function, paste sample rows (CSV with a header), **Check**. You
see the harness's checks, the state after each part and after each merge beside the one-pass figure, the cost (nanoseconds a row, the
state's bytes, and the projection on a real table) and the function tried in a little pivot of the sample (by a column you pick), its
total made from the groups' states. **Save version** keeps it private to you.

**Versions, approval, audit, labels.** Every save is a new version; a saved view names the version it uses, so a new version never changes
its figures. A function is private to its author until an approver (an administrator, or a member of `functions.approver-role`,
`pivot-approver` as shipped) **who is not its author** approves it for everyone or a group (`group:credit`), with a reason; a Java plug-in
is approved by an administrator. Withdrawing a version makes every cell of its column say "function withdrawn by … on …: reason", with no
figure. Saves, tests, submissions, approvals, withdrawals and every use in a view are audited (who, which version). Custom functions never
run in an official run, report or sign-off, and never take a built-in or engine measure's name:
the engines' own measures stay the Java engines.

**Python's sandbox.** Each worker is `python -I` in an empty environment and serves one function version only (a function's rows never meet another function's code): no network, no processes, no writes at all, no reads outside the
Python installation and the SDK, imports from an allow-list (numpy, pyarrow, scipy, pandas, polars and safe standard modules), `open`,
`exec`, `eval` and `compile` not given to your code, memory limited per worker and each call's time limited (the worker is stopped past
it). `batch["r"]` is a pyarrow array (or numpy, or a list when those are not installed); `batch.numpy("r")` and `batch.list("r")` give the
others. Vectorise over the batch: a loop row by row shows in the playground's cost line.

```python
from drishti_pivot import function, Mergeable
import pyarrow.compute as pc

@function(name="wavg_return", kind=Mergeable, inputs={"r": "float64", "w": "float64"})
class WeightedReturn:
    def start(self, params):          return {"swr": 0.0, "sw": 0.0}
    def add(self, s, batch):
        swr = pc.sum(pc.multiply(batch["r"], batch["w"])).as_py() or 0.0
        sw = pc.sum(batch["w"]).as_py() or 0.0
        return {"swr": s["swr"] + swr, "sw": s["sw"] + sw}
    def merge(self, a, b):            return {"swr": a["swr"] + b["swr"], "sw": a["sw"] + b["sw"]}
    def finish(self, s):              return None if s["sw"] == 0 else s["swr"] / s["sw"]
```

Functions without an SQL form (Python, Java plug-ins) are fed by the tabular provider: the rows the view reads are scanned once, each row
dealt to the cells of every level it belongs to, each cell's inputs fed in batches of `functions.python.batch-rows`.

### 20. Why did it move: explain the difference

Pick a cell (or two) and press **Why** (`W`): the difference between two cells, or one cell on two dates, split by the members of a
dimension you choose, in steps that **add up** to the difference. **Explain ›** on the card opens the one Explain (USER_GUIDE.md,
"Explain: one for every number") at *Why it moved*: the words ("Coupon amount moved from 1.2bn to 1.5bn (+300m); the largest steps: BB
+210m, A +95m (new)"), the waterfall of the steps and each member's step in a table, with the formula and inputs on the other tabs.

| The measure | Each step |
|---|---|
| a sum or a count | the member's own change (new, gone or changed), whatever the order |
| a ratio, an average, a variance, a formula (mergeable) | the change in the total when that member's rows move from the first cell to the second, the others as the steps before left them; the steps telescope, so they add up exactly; a different order (by member, or largest first) splits the same difference differently, and the order is shown |
| a median, a percentile (holistic: figures computed by DuckDB, never merged) | each member's own change, then one step for what they do not explain (the diversification) |
| price × quantity (`--price PRICE --quantity QUANTITY`) | the price effect Σ(p₁−p₀)·q₀, the quantity effect Σp₀·(q₁−q₀), the cross term, new members, members gone, in that order |

What remains after the steps is shown as the residual and named (rounding, or rows whose member is blank); it is zero to the last digits
for a mergeable measure.

### 21. What-if

**What-if** (`I`) shows the view with an overlay beside the view as it is, cell by cell, the differences being what-if minus original:
leave members out (`ISSUER_NAME=Acme`), scale or set a number field where a condition holds (`PRICE*1.1 where RATING=BB`,
`COUPON=0 where ISIN=BND-X1`), add hypothetical rows. The overlay is joined into the source's relation after your row rules, its values
bound as parameters; the original's states come from the cache and only the overlay's cells are new. Nothing is written to the lake.

### 22. BI on the pivot engine

BI's totals and subtotals are the pivot engine's. Every total row and column of a **matrix**, the total row of a **table** with
`format.totals`, and a model query's `totals` (grand, subtotals or explicit levels) are made in **one** `GROUP BY GROUPING SETS` statement
of the engine's function states over the model's rows as the reader may see them: BI's compiler writes those rows (row rules, masks,
joins, layers, dates) as the statement's FROM item and the statement runs in BI's engine, where the model's layers are, so no row leaves
it. Each level is computed from its own rows: an average, a ratio, a distinct count and a percentile are right at every level, and a
sum's total is the engine's too (the console adds nothing up). Measures of two facts get one statement per fact.

A model's measure is a pivot function when its DEL is an expression of aggregates of one fact's rows: `sum`, `avg`, `min`, `max`, `count`,
`distinct`, `percentile`, `ratio`, conditions (`calc(sum(x), where = c)`), arithmetic, row functions and other measures by `measure('Name')`. Whether a
measure adds up is the engine's answer (its `plainSum`), not a guess from its text. Measures that read beyond the rows of their group
(time intelligence, running and analytic functions, filter contexts, balances, Python measures) are the model's own query's: they get no
total, and the answer says why ("no total for YTD: ytd(...) is not an aggregate of its group's rows"). A dataset read directly from its
source (`mode: direct`) gets no engine totals either (they would read every row back).

## Tutorial: Pivot, functions and explain

The pivot engine end to end. Part A pivots bonds, their coupons and their price history, with totals that are never a sum of what is shown. Part B writes a custom function, proves and approves it, explains why a figure moved and runs a what-if. Every step shows the UI, the command line and the view's JSON or YAML.

### Time to complete

- Part A · The pivot engine: bonds by rating, coupons by year, price history: About 30 minutes.
- Part B · Custom functions, why did it move and what-if: About 25 minutes.

### Before you start

- The server and console running with the market_data module on ([tutorial 1, Part A](../../tutorials/01-first-15-minutes.md#part-a--install-start-and-look-around)); `EXPORT bond <GO>` lists
  the bonds.
- A token for the command line in `DRISHTI_TOKEN` or a `--token-file` ([CLI_REFERENCE.md](../../guides/CLI_REFERENCE.md)).

**Part B · Custom functions, why did it move and what-if.**

- [Part A](#part-a--the-pivot-engine-bonds-by-rating-coupons-by-year-price-history) done: `PIVOT bond <GO>` answers with the bonds.
- Two users: you (an analyst) and a second user who may approve: an administrator, or a member of the role named by
  `drishti.pivot.functions.approver-role` (`pivot-approver`, one of the built-in roles as shipped: give it to the second user in
  Admin → Users). See [ADMIN_GUIDE.md](../../guides/ADMIN_GUIDE.md#3-roles).

### What you will learn

**Part A · The pivot engine: bonds by rating, coupons by year, price history**

- how a view is built from the View picker and the compact line (Rows, Columns, Filters, Values, a picker behind each) or the panes
  behind Customize, how a value's function is chosen from those valid for its field, and what the server computes;
- why only open rows are computed, and how "expand by" breaks one member down by another field;
- why Others and every total are made from their own members;
- where a cell's figures come from (provenance, rows, a reference);
- how a document's lists (a bond's coupons) are pivoted with Rachana paths, and why a bond's figure is counted once per bond;
- why a non-additive total (a median) is never a sum, and how the chart and the Excel export respect it;
- how the switches Exact / Auto / ≈, Progressive and Use rollups change how a figure is computed (never what it means), and how Live
  keeps a view current;
- how a comment stays on its cell through re-arrangements and new versions of a saved view.

**Part B · Custom functions, why did it move and what-if**

- how a formula of built-ins is one function whose totals are made from states, never from the figures shown;
- what the harness checks before a function is saved, shared or used;
- why sharing needs an approver who is not the author, and what a withdrawn function looks like;
- how a difference is split into steps that add up, for sums, ratios and holistic measures;
- how a what-if overlay changes only the cells it touches, each change listed against the original.

#### Part A · The pivot engine: bonds by rating, coupons by year, price history

A pivot is "these measures, broken down by these fields, under these filters, on this date". In this part you pivot the bonds,
open a row lazily and another by a different field, check a top N's Others by hand, read a cell's provenance and rows, pivot the bonds'
coupons with a document path, pivot a median by rating and see that the grand total's median is not the sum of the ratings', chart a selection, and save, share
and export a view to Excel. Each step shows the UI, the command line and the view's JSON or YAML. The guide is
the pivot's own page, above.

### Step 1 · A first pivot of the bonds

**UI.** Type `PIVOT bond <GO>`. The screen opens as the **View** picker (*Default layout*) in front of one line, Rows · Columns ·
Filters · Values, with the first text field on Rows and `count()` in Values; there is no field list on screen. Press `R`: the Rows picker
opens with its search; type `rating`, press `Enter` on *Rating*, then uncheck the first field. Press `V` and check *Issuer name*: a
text field arrives as a count; on its chip's **▾** choose **Distinct count** (a text offers only Count and Distinct count; *Sum* is shown
off, "not a number"). The **i** beside the title says what the view reads; the grid shows one row per rating and the grand total.

![The View picker, the compact line and the grid](../../guides/img/pivot/pivot-fields-views.png)

You should see one row per rating, the number of bonds and of distinct issuers in each, and the grand total.

**CLI.**

```
drishti.py pivot fields bond
drishti.py pivot run --source bond --rows RATING --values "count()" --values "count_distinct(ISSUER_NAME)"
```

**JSON** (what the screen sent to `POST /api/v1/pivot/query`):

```json
{"source": "bond", "rows": ["RATING"], "values": [{"measure": "count()", "as": "Bonds"}, {"measure": "count_distinct(ISSUER_NAME)", "as": "Issuers"}]}
```

Check: the grand total's `count()` equals Export data's row count (`EXPORT bond`, "Rows").

### Step 2 · Open a row, then expand another by a different field

**UI.** Add `ISSUER_NAME` to Rows (`R`, type `issuer`, `Enter`: it goes after `RATING`; any number of fields may be nested). Nothing below level one is computed yet: the grid shows ratings with **+**.
Press **+** on a rating (or select its first cell and press `→`): it becomes a header with its issuers and a total below them. The meta
line says how many sets were computed and how many came from the cache: only that rating's children were asked. Now select another
rating's row, press `E` and type `MATURITY`: that rating opens by maturity while the first stays by issuer.

You should see each opened rating's top 5 issuers, an *Others* row and the rating's total; the grand total is unchanged.

**CLI.**

```
drishti.py pivot run --source bond --rows RATING,ISSUER_NAME --values "count()" --level 2 --top ISSUER_NAME=5
```

**JSON.**

```json
{"source": "bond", "rows": ["RATING", "ISSUER_NAME"], "values": [{"measure": "count()", "as": "Bonds"}],
 "expandTo": {"rows": 2}, "top": {"ISSUER_NAME": {"n": 5}}}
```

### Step 3 · The top N and its Others

**UI.** Keep the top 2 ratings by count (the CLI below, or `"top"` in the view). The grid shows the two and "Others (k of n)". Click
Others' count cell: its provenance counts its members. Check by hand: Others' count is the grand total less the two shown (for a count that
adds up); for a `median(...)`, Others is the median of Others' own rows, which no subtraction gives.

You should see two ratings and Others, whose count is the grand total less the two shown.

**CLI.**

```
drishti.py pivot run --source bond --rows RATING --values "count()" --values "median(PRICE)" --top RATING=2
```

**JSON.** `"top": {"RATING": {"n": 2, "by": "Bonds"}}`

### Step 4 · A cell's provenance and its rows

**UI.** Click a rating's total cell. The popover shows the figure, exact, the function and how its totals are made ("each cell and total
from its own rows' state"), the members counted, the condition (`RATING = '…'`), the data version and what was computed. Press
**Rows**: that rating's bonds, as you may see them. Press `Enter` on any cell for the same.

You should see the cell's count equal to the number of rows listed.

**CLI.** `drishti.py pivot export --source bond --rows RATING --values "count()" --what rows --cell RATING=BB --format csv -o bb.csv`

**JSON** (`POST /api/v1/pivot/rows`): `{"view": {...}, "coords": {"RATING": "BB"}, "limit": 50}`

### Step 5 · The coupons of the bonds: a document path

**UI.** A bond's record holds its coupons. In the Rows picker (`R`; or the Fields pane behind **Customize ›**), under **Each coupon (one row
per coupon)**, are the coupons' fields (*Coupons › Amount*, *Coupons › Date*); type `$.COUPONS[0].AMOUNT` into the **Path** box under the grid
and it joins Rows as *Your path*.

Put `RATING` on Rows, and drop *Coupons › Date* and `TERMS.AMOUNT_ISSUED` on Values (a count of coupons and a sum
of the amount issued). The coupons make the view's grain, one row per coupon, and each bond's amount issued is added **once**, not once per coupon.

You should see the sum of the amount issued equal to the sum over the bonds at the bond grain (put `count()` alone in Values to see the number of bonds). Now put
*History › Date* on Columns: the view is refused, because coupons and price points are separate lists that would multiply each other.

**CLI.**

```
drishti.py pivot run --source bond --rows '$.RATING' --values 'sum($.TERMS.AMOUNT_ISSUED)' --values 'count($.COUPONS[*].DATE)'
```

**YAML** (the saved view):

```yaml
source: bond
rows: [$.RATING]
values:
  - {measure: sum($.TERMS.AMOUNT_ISSUED), as: Amount issued}
  - {measure: count($.COUPONS[*].DATE), as: Coupons}
```

More worked examples: [section 3, Documents](#documents-paths-lists-and-grains).

### Step 6 · A median by rating: the total is not a sum

**UI.** Put `RATING` on Rows and `median(Z_SPREAD)` on Values (the value's **▾**, *Median*). Each cell's
popover shows its **condition** (`RATING = 'BB'`). The grand total is the median of **all** the bonds' rows, not a sum or an average of the ratings'
medians; the grand total row shows the gap between the members and the total as **diversification** (total − Σ ratings).

You should see a grand total that is not the sum of the rating rows above it.

**CLI.**

```
drishti.py pivot run --source bond --rows RATING --values "median(Z_SPREAD)"
```

**JSON.** `{"source": "bond", "rows": ["RATING"], "values": [{"measure": "median(Z_SPREAD)", "as": "Median spread"}]}`

### Step 7 · Chart the selection

**UI.** With nothing selected, press `G`: the ratings' median spreads as bars **beside** the grand total's, with the diversification as its own bar, and a line
saying why it is not stacked. Go back to the bonds pivot of step 1 and press `G`: a count adds up, so its bars sum to the total. Click a
bar to open that member in the grid.

You should see the median bars side by side, never stacked, and the bonds' bars adding up to the grand total.

**CLI.** A chart is drawn on the screen; `drishti.py pivot export --format csv` writes the figures it draws.

### Step 8 · Save, share and export to Excel

**UI.** Press **Share**, name the view `bond-ratings` and share it with `role:analyst`. The title becomes `you/bond-ratings @1`; a cell's popover now
shows its reference (`pivot://you/bond-ratings@1/Median spread[RATING=BB]`). Press `X`, keep "The pivot as shown" and press **Excel**. Open the file:
the rows are grouped with Excel's own + and −; in a bonds pivot, a `count()` or `sum()` total is a `SUM` formula of its parts, while a median
is a value; the Provenance sheet lists who exported, the data and how every measure's totals are made.

You should see `you/bond-ratings` in `drishti.py pivot views` and, in the workbook, median totals as values, not formulas.

**CLI.**

```
drishti.py pivot save bond-ratings --source bond --rows RATING --values "median(Z_SPREAD)" --share role:analyst
drishti.py pivot export --view you/bond-ratings --format xlsx -o bond-ratings.xlsx
drishti.py pivot views
```

**JSON** (`POST /api/v1/pivot/views`): `{"name": "bond-ratings", "view": {...}, "sharedWith": ["role:analyst"]}`

### Step 9 · Exact or ≈, rollups, and Live

**UI.** Back on the bonds pivot, put `ISSUER_NAME` on Rows and add `distinct(ISSUER_NAME)` to Values. Under the toolbar, the line
beside the switches reads `exact`. Press **≈**: the distinct count now reads `≈ …`, the line says `≈ from a sketch (distinct(ISSUER_NAME))`
and its tooltip the error (±1.6%). Keep the top 5 issuers by `count()` (step 3): with ≈ on, the line adds
`top N ≈ by a summary, figures exact`: five issuers were chosen by a Space-Saving summary before the level was read, and each
count shown is still exact; Others says "≈". Press **Exact** to rank every member again. Untick **Use rollups**: if an administrator
defined a rollup covering the view, the line no longer says `from rollup …` and the figures are the same. Press `L` (or tick **Live**):
the line ends `live`; when a load of the bonds lands for this date (an administrator's `drishti.py data load` or Admin → Data loads),
the cells that moved flash with their new figures and nothing else is redrawn.

**CLI.**

```
drishti.py pivot run --source bond --rows ISSUER_NAME --values "count()" --values "distinct(ISSUER_NAME)" --top ISSUER_NAME=5 --approximate
drishti.py pivot run --source bond --rows RATING --values "count()" --no-rollups
drishti.py pivot live start --source bond --rows RATING --values "count()"
drishti.py pivot live list
drishti.py pivot live stop lp-…
```

**JSON** (`POST /api/v1/pivot/query`, then `POST /api/v1/pivot/live`):
`{"view": {...}, "exact": false, "rollups": false}`; every answer's `computedAs.words` says how it was computed.

**You should see** the same counts under Exact and ≈ (only the distinct count and the choice of the top 5 change, each marked), the
line beside the switches change with every press, and with Live on a load's moved cells flash while the rest stay as they were.

### Step 10 · A comment on a cell

**UI.** Open the view you saved in step 8 (`PIVOT @you/bond-ratings <GO>`), click a rating's median cell and, in the popover, write "checked with
the sector lead" (`M` puts the cursor in the box) and press **Comment**. The cell gets a marker in its corner. Move CURRENCY to Columns and back,
or save the view again: the comment stays on its cell, named by its coordinates (`RATING=BB`); after the new save it says "on an older
version". Press **Resolve**: the marker dims.

**CLI.**

```
drishti.py pivot comments you/bond-ratings --cell RATING=BB --add "checked with the sector lead" --measure "Median spread"
drishti.py pivot comments you/bond-ratings --open
drishti.py pivot comments you/bond-ratings --resolve c-…
```

**JSON** (`POST /api/v1/pivot/views/you/bond-ratings/comments`): `{"coords": {"RATING": "BB"}, "measure": "Median spread", "text": "checked with the sector lead"}`

**You should see** the marker on the commented cell wherever the cell moves, the comment in its popover with your name and the time,
"on an older version" after the view is saved again, and a dimmed marker once it is resolved.

##### What you learned

Every figure in a pivot is the server's, made from its cell's own members: a mergeable total from its own rows' state, a holistic one
(a median) from its own members, Others from its own rows. A document's lists are pivoted at their own grain with Rachana paths, a
coarser figure is counted once per parent, and two lists are never crossed. Open rows are computed on demand and the rest come from the
cache. A chart and an Excel file never add up what does not add up. The switches change how a figure is computed and say so, never what
it means; a live view sends only what moved; a comment belongs to a cell's coordinates, not its place on the screen.

#### Part B · Custom functions, why did it move and what-if

The built-in measures cover most questions; the rest you write yourself. In this part you put a formula straight into a pivot, write a
weighted-return function in the playground and watch the harness prove that its split-and-merge answer equals one pass, save it, have
someone else approve it and use it in a view, withdraw it, then explain why one rating's figure differs from another's in steps that
add up, and try a what-if. Each step shows the UI, the command line and the JSON or YAML. The guide is
[Custom functions](#19-custom-functions).

### Step 11 · A formula in a view

**UI.** `PIVOT bond <GO>`, `RATING` on Rows. In Values, edit a value's text to `calc(count(), where=YIELD > 0.06) / count()`
(the share of bonds yielding over 6%). Every row and the grand total show the ratio; the grand total is the ratio over all the bonds, not
an average of the rows' ratios.

**CLI.**

```
drishti.py pivot run --source bond --rows RATING --values "calc(count(), where=YIELD > 0.06) / count()"
```

**JSON.**

```json
{"source": "bond", "rows": ["RATING"], "values": [{"measure": "calc(count(), where=YIELD > 0.06) / count()", "as": "High-yield share"}]}
```

**You should see** one ratio per rating and a grand total that equals the number of bonds yielding over 6% divided by the number of all bonds (`EXPORT bond`, filter and count).

### Step 12 · The playground: a function and its harness

**UI.** Press `U` (or **Functions**). Name `wret`, language **formula (Rachana)**, inputs `r, w`, code `sum(r * w) / sum(w)`; leave the sample
rows and the group column `g`. Press **Check**. You see *Passes the harness*, the checks (one pass; batches of 1, 7, 1,000 and 65,536;
2, 3 and 16 random parts merged left-deep and balanced under five seeds; an empty cell; a part of nulls; one row; equal rows; infinities;
the state read back; the same bits twice; the cost; the state's size), the state after each part and after each merge (two sums, `[Σrw, Σw]`
as the engine keeps them) with the final figure beside the one-pass figure, and the little pivot of the sample by `g` whose total is made
from the groups' states.

**CLI.** Write `wret.yaml` and `rows.csv`:

```yaml
name: wret
language: formula
code: sum(r * w) / sum(w)
inputs: [r, w]
description: the weighted mean of returns
```

```
r,w,g
0.012,3,A
-0.004,1,B
0.020,2,A
0.001,5,B
```

```
drishti.py pivot functions test wret.yaml --sample rows.csv --group g
```

```text
PASSED: fn:ravi/wret@0 (mergeable), one pass 0.007, 4 rows, 2245.0 ns a row, state 56 bytes
  ok  one pass             the figure is 0.007
  ok  batches and splits   36 runs within 1.0E-12 of the one pass
  ok  empty                an empty cell finishes to nothing (no values in the cell, or a division by zero)
  ok  nulls                a part of nulls merged equals one pass over the rows and the nulls
  ok  single row           one row finishes to 0.012000000000000002
  ok  all equal            100 equal rows finish to 0.012000000000000002, split or not
  ok  state round trip     the state read back finishes to the same figure
  ok  deterministic        the same rows in the same order gave the same bits
  ok  cost                 2245 ns a row (limit 2000); under 1,000 sample rows the cost is shown, not judged
  ok  state bound          the largest state was 56 bytes
  part 1 (rows 1 to 2)               0.008  (56 bytes)
  part 2 (rows 3 to 4)               0.0064285714285714285  (56 bytes)
  merged parts 1 to 2                0.007  (56 bytes)
```

(The author here is `ravi`: a function is named after the person who writes it, `fn:<you>/<name>@<version>`; `@0` is the unsaved draft.)

**JSON** (`POST /api/v1/pivot/functions/test`): the YAML's keys, plus `"sample": [{"r": 0.012, "w": 3, "g": "A"}, ...]` and `"group": "g"`.

![The playground with "Passes the harness", the states part by part and the sample's pivot](../../tutorials/img/t37/02-playground.jpg)

**You should see** *Passes the harness*; the final figure is (0.012·3 − 0.004·1 + 0.020·2 + 0.001·5) / 11 = 0.077 / 11 = 0.007.

### Step 13 · An SQL macro: rewritten into states, or holistic

**UI.** Language **SQL macro**, code `CREATE MACRO wret2(r, w) AS sum(r * w) / sum(w)`, **Check**: the kind is *mergeable* (the engine
rewrote the macro into the states of its sums). Now `CREATE MACRO slope(r, w) AS regr_slope(r, w)`: the kind is *holistic* (no merge;
each cell's figure is computed by DuckDB from its own rows) and the harness runs only the checks that apply.

**CLI.** The same with `language: sql` and `code: "CREATE MACRO slope(r, w) AS regr_slope(r, w)"`.

**You should see** *mergeable* for `wret2` and *holistic* for `slope`; a macro that names a table or a file (`read_csv(...)`) is refused in words (DRS-5710): a macro is SQL over its inputs only.

### Step 14 · Save, approve, use

**UI.** Back to `wret` (formula), **Save version**: `fn:you/wret@1`, private. As yourself, **submit** it for sharing; as the second user, open
**Views → Approvals**, choose `fn:you/wret@1` (or *In Approvals* beside it in **Functions**) and press **Approve**, with the comment
"reviewed: a weighted mean". As yourself, in Values add
`fn:you/wret@1(YIELD, PRICE)` (the bonds' yield and price): the column header is the call itself, `fn:ravi/wret@1(YIELD, PRICE)`
for the author `ravi`.

**CLI.**

```
drishti.py pivot functions save wret.yaml --sample rows.csv
drishti.py approvals approve function you:wret@1 --comment "reviewed: a weighted mean"      # as the approver
drishti.py pivot run --source bond --rows RATING --values "fn:you/wret@1(YIELD, PRICE)"
```

```text
saved fn:ravi/wret@1 (mergeable): private until an approver who is not you approves it
drishti: the server said 403 DRS-5712: an author never approves their own function (fn:ravi/wret@1): another approver must ...
fn:ravi/wret@1: approved
```

The refusal is the author's own `approve`; the approval is the second user's (`vera`, with her own token).

**JSON.** `POST /api/v1/approvals/function/you:wret@1/approve` with `{"comment": "reviewed: a weighted mean", "params": {"scope": "everyone"}}`; the view's
value is `{"measure": "fn:you/wret@1(YIELD, PRICE)"}`.

**You should see** the new column in every row and the total; approving your own function is refused (DRS-5712: "an author never approves their own function"); Admin → Audit shows
`pivot.function.save`, `pivot.function.approve` and `pivot.function.use`, with the version.

### Step 15 · Withdraw

**UI.** As the approver, **Withdraw** `fn:you/wret@1` with a reason. Run your view again: every cell of that column says "function withdrawn
by … on …: reason", with no figure; the other values answer as before.

**CLI.** `drishti.py pivot functions revoke you/wret@1 --reason "superseded"`.

**You should see** "function withdrawn by …" in each cell of the column and no figure; the function's list marks it *withdrawn*.

### Step 16 · Why did it move?

**UI.** In the `RATING` pivot with `count()`, put `ISSUER_NAME` on Columns (**Split by** offers the view's own rows and
columns), select two rating rows (click one, Shift-click the other) or type them as **First cell** and **Second cell**, and press `W`.
**Split by** `ISSUER_NAME`, **Explain**. The words say how much the second differs from the first and the largest steps; below them one
step per issuer (its cause: new, gone or changed) and the steps add up to the difference. Change the value to `avg(YIELD)` and explain again: each
step is now that issuer's effect on the average given the steps before it, the order is shown (switch **Order** to "largest first"
and the same difference splits differently), and they still add up.

**CLI.**

```
drishti.py pivot explain --source bond --rows RATING --values "count()" --cell RATING=BB --other-cell RATING=BBB --by ISSUER_NAME
```

**JSON** (the one Explain, `POST /api/v1/explain`, kind `pivot`; the engine's steps are under `why.answer`):

```json
{"kind": "pivot", "measure": "cell", "part": "why",
 "view": {"source": "bond", "rows": ["RATING"], "values": ["count()"]},
 "from": {"RATING": "BB"}, "to": {"RATING": "BBB"}, "by": "ISSUER_NAME"}
```

**You should see** the words and the steps; the sum of the steps plus the residual equals `difference`; the residual is named ("rounding"). For a cell on two dates, give
`fromDate` and `toDate` (`--from`, `--to`) instead of a second cell.

### Step 17 · What-if

**UI.** Press `I`. **Leave out** `RATING=BBB`, **Change** `PRICE*1.1 where ISSUER_NAME=Verdant Agri Holdings`, **Run the what-if**. The list
shows each cell that changes and by how much (what-if minus original); nothing was written anywhere.

**CLI.**

```
drishti.py pivot whatif --source bond --rows RATING --values "avg(PRICE)" --exclude RATING=BBB --scale PRICE=1.1@ISSUER_NAME="Verdant Agri Holdings"
```

**JSON** (`POST /api/v1/pivot/whatif`):

```json
{"view": {"source": "bond", "rows": ["RATING"], "values": ["avg(PRICE)"]},
 "whatIf": {"exclude": {"RATING": ["BBB"]}, "changes": [{"field": "PRICE", "scale": 1.1, "where": {"ISSUER_NAME": ["Verdant Agri Holdings"]}}]}}
```

**You should see** *N cell(s) change; differences are what-if minus original* and each changed cell with its change: the excluded rating's
cell is gone from the what-if, and the issuer's rating moved by its price change.

### Step 18 · Python (an administrator turns it on)

Python functions are off as shipped. With `drishti.pivot.functions.python.enabled: true` in `config/engines/pivot.yaml` (and a restart),
language **Python** takes a class decorated with `@function` ([Custom functions](#19-custom-functions));
it runs in the node's sandboxed `pivot-fn` workers (no network, no files, no processes), started and watched by the node's one worker
supervisor under the one interpreter (`drishti.python` or `DRISHTI_PYTHON`), fed Arrow batches over the supervisor's channel, and passes the same
harness. With no Python the supervisor can run, a call says why in words (DRS-5713). Python functions never read memory-only data.

**You should see** **Python** offered in the language list once it is on (and, while it is off, refused in words: DRS-5713).

### Step 19 · BI's totals are the engine's

Open a BI report with a matrix (the shipped *World economics* report). Every total and subtotal row comes from the pivot engine's
one statement over the model's rows: the average's total is the average over all the rows, a sum's total is the engine's sum. A
year-to-date measure shows a dash in the total row; the answer's warnings say why ([True totals](REPORT_FILE_FORMAT_STATEMENTS.md#17-true-totals)).

**You should see** the matrix's totals and subtotals as before (the figures are the same: `BiParityTest`) and a dash, with its reason,
where a measure has no total.

### Next steps

- [The screen](#2-the-screen) (the View picker, the compact line, the panes and every key) and, for the switches, live pivots and cell
  comments in full, [Pivot at scale](PIVOT_SCALE_AND_CUBES.md).

- The worked examples over documents, each with its figures, picture, command and saved view:
  [Documents: paths, lists and grains](#documents-paths-lists-and-grains).
- Every setting, the API and the refusals: sections [The API](#14-the-api) to [Refusals and their codes](#17-refusals-and-their-codes).
- Make a path a column read for everyone: promote it in the connector's `layout.<kind>.columns`
  ([../guides/DATA_GUIDE.md section 8](../../guides/DATA_GUIDE.md#8-connectors)) or add it to a BI dataset as a `path:` column ([Tables and models](TABLES_AND_MODELS.md)).
- [Custom functions](#19-custom-functions) to [BI on the pivot engine](#22-bi-on-the-pivot-engine): the languages, the harness, approval, explain, what-if, BI's totals.
- [ARCHITECTURE.md section 26](../../architecture/ARCHITECTURE.md#26-the-pivot-engine) sections 8, 10 and 12: the design.
- The pivot at scale, live pivots, comments and presets: [Pivot at scale](PIVOT_SCALE_AND_CUBES.md).

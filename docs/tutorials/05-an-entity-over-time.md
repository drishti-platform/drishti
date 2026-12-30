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
<!-- help
kind: tutorial
track: start
minutes: 25
level: beginner
-->
# Tutorial 5 · An entity over time

Add a range after an id and the screen becomes that entity over time: `FX FX-EURUSD 30 <GO>` shows the pair's last 30 business days with data, one row per day. What moved is tinted, and you can open any day as it was. `EQ EQ-CSCA 3M <GO>` adds a price chart and the headline numbers. This tutorial walks through a currency pair and an equity, changes only and DIFF, opening a day, exporting, the `history:` block that shapes a kind's screen, and the limits. The references are [USER_GUIDE › History](../guides/USER_GUIDE.md#history-an-entity-over-time), [CLI_REFERENCE › history](../guides/CLI_REFERENCE.md#history-an-entity-over-time) and the design, [DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#2-history-queries-an-entity-over-time).

## Time to complete

About 30 minutes.

## Before you start

- [Tutorial 2](02-look-up-anything.md) done: a running server and console with the `market_data` pack and its demo lake (`drishti.py lake demo`), signed in. It also shows how a view, the business date and Compare work.
- The token of [Step 9 of tutorial 1](01-first-15-minutes.md#step-9--make-a-token-for-the-command-line) in `DRISHTI_TOKEN`, and `DRISHTI_SERVER=http://localhost:18480`.
- Your dates and values are your data's: the market data holds sixty business days ending on the date `lake demo` printed. The equity answer of Step 5 is the history contract's reference answer for `EQ-CSCA` over 3 months (`testing/drishti-testkit/src/main/resources/history/equity-EQ-CSCA-3M.json`, [DATA_ARCHITECTURE.md › History queries, section 8](../architecture/DATA_ARCHITECTURE.md#8-the-json-contract)).

## What you will learn

- how to type a range after an id, and what each range means;
- how to read the history table: changed cells, restated days, masks and the days with no data;
- how changes only and DIFF find what moved, and how to open a day as it was;
- how a market kind's chart and headline numbers work;
- how to export the history and send a link that shows the same rows later;
- what a pack's `history:` block controls, and the limits and errors.

## Step 1 · A range after the id

**In the UI.** Press `/` to reach the command line and type `FX FX-EURUSD` followed by a space. Once the id names one entity, the
suggestions offer ranges (`30`, `3M`, `YTD` and `30 DIFF`). Choose `30`, or type `FX FX-EURUSD 30` and press Enter. The address becomes `/v/fx-spot/FX-EURUSD/history?days=30`.

![FX FX-EURUSD followed by a space: the ranges the command line offers](img/t21/01-range-suggestions.jpg)

![The history of FX-EURUSD over 30 business days](img/t21/02-fx-history.jpg)

| You type | You get |
|---|---|
| `FX FX-EURUSD 30` | the last 30 business days on which the pair has data |
| `FX FX-EURUSD 30D`, `2W`, `3M`, `1Y` | every business day with data in the last 30 calendar days, 2 weeks, 3 months, 1 year |
| `FX FX-EURUSD YTD`, `MTD`, `QTD` | since 1 January, the first of the month, the start of the quarter |
| `FX FX-EURUSD FROM 2026-09-01 TO 2026-09-30` | between two dates (leave out `TO` to run to the date box) |
| `FX FX-EURUSD 30 DIFF` | the same days, as a change log (step 3) |

The range always comes last. `FX 30` still opens the pair with id `30`, and an alias keeps its range. The short link `/v/fx-spot/FX-EURUSD?days=30` opens the same page.

**From the command line:**

```bash
python3 tools/drishti.py history fx-spot FX-EURUSD --days 30
```

`--range 3M`, `--from 2026-09-01 --to 2026-09-30` and `--json` are the other forms.

**You should see:** the page titled *FX FX-EURUSD ▸ HISTORY* with *30 business days* at the right, the first and last dates,
and one row per day with the columns of the pack's `history:` block (`MID`, `BID`, `ASK`, `CHANGE_1D`, Step 6); the command line keeps the command as typed, so `↑` recalls it.

**Programs** read `GET /api/v1/history/fx-spot/FX-EURUSD?days=30`, or `Drishti.history("fx-spot", "FX-EURUSD", days=30)` in the Python client
([clients](../guides/INTEGRATION_GUIDE.md#33-clients-scripts-notebooks-and-excel)).

**The YAML.** The range is never written in a file; what it reads when you type none is the server setting `drishti.history.default-days` (30) and its ceiling
`drishti.history.max-days` (366), both in [CONFIGURATION.md](../admin/CONFIGURATION.md) under `drishti.history`.

## Step 2 · Reading the table

You should see the table of Step 1 read like this:

- **The header** gives the range (*30 business days*), the first and last dates, how many days have data, how many changed, how many were restated and
  on how many days there was no data (hover it for the dates). *known: latest* means each day is shown as it is known now.
- **One row per business day, newest first.** The columns are the kind's fields named in its `history:` block, or, without one, its top-level fields. A list field is shown as
  its count with `▸`.
- **What moved stands out.** A cell that differs from the day before is tinted and bold, with `▲`/`▼` for a number. Hover it for the old
  value (*changed from ...*). Values that stayed the same are dimmed. The oldest row is shown in full, because it is the starting point.
- **`⟲2`** beside a date means the store kept two versions of that day (a restatement). The row is the latest.
- **`•••`** is a field masked for you. It reads the same on every row, never shows as changed, and the column header
  carries the masked icon.

Move with `↑` `↓` (or `j` `k`). `←` `→` pick a column, and the cell is read out with its header. `?` lists every key.

**From the command line,** the table of Step 1 is the same table as text; a changed cell carries `*`, a restated day `⟲`, a masked field `•••` and a day with no data is counted in the header line:

```bash
python3 tools/drishti.py history fx-spot FX-EURUSD --days 30
```

You should see the header line (the range, the days with data and how many changed), then one row per day, newest first.

**The YAML.** The columns, the fields that never show (`exclude`) and the lists shown as counts (`parts`) are the kind's `history:` block, Step 6; masks come from `drishti.security.redact` in the server's settings ([CONFIGURATION.md](../admin/CONFIGURATION.md)). This step only reads.

## Step 3 · Changes only, and DIFF

**Changes only.** Press `C`. The days on which nothing moved are hidden, and the header reads *n of 30 days*. The address gains
`&only=1`, so a link keeps it.

![Changes only: the days on which nothing moved are hidden](img/t21/03-changes-only.jpg)

![DIFF: one block for each changed day, before and after](img/t21/04-diff.jpg)

**DIFF.** Press `D`, or end the command with `DIFF` (`FX FX-EURUSD 30 DIFF`). Each changed day becomes a block listing its changes, before
and after. *Compare* opens the full comparison of that day and the one before, and *Open the day* opens the view as it was.

**From the command line:**

```bash
python3 tools/drishti.py history fx-spot FX-EURUSD --days 30 --changes-only
```

`--diff` adds each day's changes after the table.

**You should see:** the header with *n of 30 days* when `C` is on, and with `D` one block per changed day, newest first; on the command line,
`n of 30 days changed` under the table.

**The YAML.** A field that changes on every load but means nothing (a load timestamp) would make every day a change. The kind's
`history:` block in `pack.yaml` lists it under `ignore-changes`: it is still shown, but it is never counted as a change (step 6).

## Step 4 · Open a day

Select a row and press `Enter` (or double-click it). The entity's normal view opens as of that day, at
`/v/fx-spot/FX-EURUSD?asOf=<date>&via=history`. Its banner says *You are seeing <date>, as it was, from its history* or, when the
data has moved on since, *changed since the history read that day*, with **Back to the history** (the same range); the back link above the
view leads there too. `Esc` on the history page goes back to today's view.

**From the command line,** the same day's view:

```bash
python3 tools/drishti.py view get fx-spot/FX-EURUSD --date <the day>
```

**You should see:** the pair's usual view with the date box on that day and the pinned banner, the rate as it was that day.

**The YAML.** None; this step only reads.

## Step 5 · An equity: the chart and the headline numbers

**In the UI.** Type `EQ EQ-CSCA 3M` and press Enter.

![Equity EQ-CSCA over 3 months: the headline numbers, the price chart and the table](img/t21/05-equity-history.jpg)

- **The headline numbers** come from the chart's field (*Price*): *Last* 21.84, *Chg* +2.46 (+12.69%) over the range, *High* 21.84 on
  2026-12-04, *Low* 17.81 on 2026-10-06, *Range* 4.03 and *Avg* 19.66.
- **The chart** is drawn in the theme's own colours: its *up* colour when the range ended higher, its *down* colour when lower. A dotted line marks where the
  range began. The crosshair follows the row you select, and hovering the chart shows the day and its value.
- **The range buttons** `1M` `3M` `6M` `YTD` `1Y` (keys `1` `3` `6` `T` `Y`) ask for a new range, and the address follows, so *Back* works.
  `R` lets you type any range in place: `90`, `2W`, `FROM 2026-08-01`.

**From the command line:**

```
$ drishti.py history equity EQ-CSCA --range 3M
```

```text
EQ EQ-CSCA  HISTORY  2026-09-05 -> 2026-12-04  60 days with data, 60 changed
Cascadia Airlines Inc. · TSX · CAD
PRICE: last 21.84  chg +2.46 (+12.69%)  high 21.84 (2026-12-04)  low 17.81 (2026-10-06)  range 4.03  avg 19.66
Date        Price   Chg 1D   Market cap
----------  ------  -------  ---------------
2026-10-19  19.54*  -1.36%*  30,709,733,636*
2026-10-16  19.81*  +2.59%*  31,134,074,889*
2026-10-15  19.31*  +0.47%*  30,348,257,754*
…
```

**You should see:** eight headline boxes, a line chart of 60 days and the table under it; `1` reloads the page as one month
(`?range=1M`).

**The YAML** that makes a kind a market kind: `chart:` names the fields to draw (and `headline:` the one the numbers are taken from, the first chart field when left out).

```yaml
history:
  equity:
    chart: [{ path: PRICE, format: price2 }]     # a chart makes the market shape
    columns: [PRICE, { path: CHANGE_1D, format: pct2 }, MARKET_CAP, NAME, EXCHANGE, CURRENCY]
    series: { path: HISTORY, date: DATE, value: CLOSE }
```

## Step 6 · Your own pack's `history:` block

Every kind has history without any YAML. Its columns are then its key columns followed by every other top-level field, and its lists show
as counts. The `history:` block in `pack.yaml` changes that per kind, beside `ingest:`, `form:` and `mnemonics:`. The market_data pack's block for the currency pair is:

```yaml
history:
  fx-spot:
    chart: [{ path: MID, format: rate5 }]    # a chart makes the market shape
    columns: [MID, BID, ASK, { path: CHANGE_1D, format: pct2 }]
    series: { path: HISTORY, date: DATE, value: MID }
```

and the keys a block can use:

```yaml
history:
  <kind>:
    columns: [FIELD, ...]                # default: key columns, then the rest
    exclude: [_meta]                     # never shown
    ignore-changes: [SOURCE_UPDATE_TIME] # shown, but a change here is not "a change"
    parts: [LEGS, EVENTS]                # the lists shown as counts
    default-days: 30
    max-days: 250                        # at most drishti.history.max-days
  <other-kind>:
    enabled: false                       # no history for this kind
```

The full schema is in [DATA_ARCHITECTURE.md › History queries: an entity over time, section 6](../architecture/DATA_ARCHITECTURE.md#6-the-history-block-in-packyaml). Check it the way
you check any pack (an unknown key is a warning, a bad value the error `DRS-2061`):

```bash
python3 tools/drishti.py sutra lint modules/market_data/packs/market_data
```

In the UI, a pack with a bad block shows its problem on Admin → Packs (and Health marks the pack DEGRADED) as soon as it is loaded: at the
server's start and after a reload.

**You should see:** the line `ok .../pack.yaml (history:)` for a correct block (the pack's Sutras also print `DRS-2047` warnings for shown fields that have no glossary entry; `--strict` turns every warning into a failure, so add it only to a pack whose Sutras are free of them); a misspelt key (`colums:`) as a warning naming it, and `headline: PRICE2`
(not one of `chart`) as `DRS-2061`.

## Step 7 · Export, and a link that shows the same rows

**In the UI.** Press `E` for the export menu: CSV, Excel, or the server's JSON as served. With *changes only* on, only the changed days are
exported, in all three. The JSON keeps the server's order (oldest first); CSV and Excel are newest first, and Excel's dates are dates. Every export reads through the server with your token, so your masks travel with it.

![The export menu: CSV, Excel and JSON](img/t21/06-export.jpg)

`Alt+S` (*Link*) copies a link that pins the last date: `…/v/fx-spot/FX-EURUSD/history?days=30&to=<date>`. A colleague opening it next week
sees the same 30 rows. With *changes only* on, the link keeps `&only=1`. A link without `to` moves with the business date. You should see the
link in a field under the toolbar and *Copied: the link is on the clipboard.* beside it, on a LAN address too.

**From the command line:**

```bash
python3 tools/drishti.py history fx-spot FX-EURUSD --days 30 --csv > fx-eurusd.csv
```

Numbers stay numbers, the file opens in Excel with its accents (UTF-8 with a BOM), and text that a spreadsheet would run as a formula is
kept as text.

**You should see:** the header and 30 days, newest first, a column for each field of the `history:` block and a *Changed* column naming the paths
that moved each day.

**The YAML.** None; an export is a download of what the page shows. The pack's `history:` block decides the columns (Step 6).

## Step 8 · Limits and errors

A history reads one entity on many days, so the server bounds it. The settings (`drishti.history.*`, in
[CONFIGURATION.md](../admin/CONFIGURATION.md)) are: at most `max-days` business days (366 by default; a pack's `max-days` can only lower
it), `max-rows` rows and `timeout` for the whole request.

| You see | Why | What to do |
|---|---|---|
| `DRS-4021` *366 business days at most (asked 500)* | the range is larger than allowed | narrow it with `FROM … TO`, or follow the page's *The last 30 days* link |
| `DRS-4022` *FROM 2026-10-15 is after TO 2026-10-01* | the dates are the wrong way round (a `FROM` after the business date is *FROM … is in the future*) | put the earlier date first (the page's range field says so too, and never swaps them) |
| `DRS-4022` *'-5' is not a range: use a number of days (30), a span …* | a range typed after the id that cannot be read (`0`, `-5`, `1.5M`, `3X`, `30.`, `1e3`, `FROM yesterday`, `FROM 2026-10-01 TO`, `TO 2026-10-01`, `DIFF DIFF`, `DIFF 30`, `30 30`, a bare `DIFF`; also after a bare id, `1000015 -5`) | type it as the message says; the command line shows the message, never today's view |
| `DRS-1013` *no data from … to …* | the entity has no data in the range | the message says from when to when it has data (*its days with data run from … to …*); with `knownAt` (the CLI's `--known-at`), it says nothing in that window was known then, and that the days it has now may have been loaded later: leave it out or ask with a later instant; the page links to it (*From its first day with data*) |
| `DRS-1012` *keeps no daily history here* | the kind's connector holds today's data only, or the pack turned history off | today's view is one link away |
| *Some days could not be read* | a source did not answer for some days in time (`DRS-1014`) | the rows that were read are shown, and the banner lists the missing days |

In the console every error keeps the page's header and gives a link to today's view. On the command line, `drishti.py history` exits
1 with the code and message:

```bash
python3 tools/drishti.py history fx-spot FX-EURUSD --days 500
```

**The YAML.** The limits are server settings (a pack's `max-days` can only lower them):

```yaml
drishti:
  history:
    max-days: 366
    max-rows: 1000
    timeout: 10s
```

**You should see:** for `FX FX-EURUSD 500`, the page with `DRS-4021`, its fix, and the links *Today's view of FX-EURUSD* and *The last 30
days*.

## Next steps

- [Tutorial 2 · Look up anything](02-look-up-anything.md): Compare two days, the date box and the Live toggle.
- [USER_GUIDE › History](../guides/USER_GUIDE.md#history-an-entity-over-time) and [CLI_REFERENCE › history](../guides/CLI_REFERENCE.md#history-an-entity-over-time) are the references.

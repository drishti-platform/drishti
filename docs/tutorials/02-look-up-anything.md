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
minutes: 20
level: beginner
-->
# Tutorial 2 · Look up anything

Open any entity in seconds: type a mnemonic and an id, let the type-ahead finish it, follow links from one entity to the next, look at an earlier business day instead of the latest, and compare two days. The examples use the demo lakes' economies (a pack of real public data), foreign-exchange rates (sixty days of market data) and one country's politics.

## Time to complete

About 20 minutes.

## Before you start

- [Tutorial 1](01-first-15-minutes.md), Steps 1 to 4, done: the demo lakes built (`lake demo`), server and console running with sign-in on, and you signed in as `drishti-dev-admin`.
- The sixty business days of the market data are what the past-date steps read. `lake demo` printed your own dates: the last one is "the latest date" below and the one before it "the day before". The public-data packs hold one snapshot, so they have no earlier day to compare.
- For the command-line steps: `DRISHTI_SERVER` and `DRISHTI_TOKEN` set, as in [Tutorial 1, Step 9](01-first-15-minutes.md#step-9--make-a-token-for-the-command-line).

## What you will learn

- the command line's grammar: mnemonics, ids, bare ids and names, pick lists;
- what the type-ahead offers and how to use the keys;
- how links take you from an economy to its labour market, its fiscal position and its country group;
- the **Live** toggle against a past business date, and what the amber date box means;
- **Compare**: every field that changed between two days, and one number over time.

## Step 1 · Mnemonics: type a letter or two

Press `/` and type `EC`.

![The command line after typing EC: the mnemonics ECON and ECG with their short names](img/t02/01-mnemonics.jpg)

You should see the mnemonics that start with `EC` (`ECON` economy, `ECG` country group), each with its short name, then entities you opened
lately. A mnemonic is the first word of a command; every pack that is switched on brings its own. `ECON` is an economy, `FX` a currency pair's spot rate, `CBANK` a central bank, `WDI` a country's development profile, `NEWS` a news feed. [BUILD_GUIDE.md](../guides/BUILD_GUIDE.md#31-the-packs-that-ship-turning-them-on-who-sees-which) lists them all.

**From the command line**, the same suggestions come from one call:

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" 'http://localhost:18480/api/v1/command/suggest?q=EC&limit=12'
```

You should see entries of type `mnemonic` for `ECON` and `ECG`, each with its title.

**The YAML.** Each mnemonic is declared by a pack in its `pack.yaml`, under `mnemonics:`; switching the pack off removes its mnemonics from the list:

```yaml
mnemonics:
  ECON:
    kind: economy
    label: Economy
  ECG:
    kind: country-group
    label: Country group
```

## Step 2 · Type-ahead for an entity

Clear the box and type `ECON ECON-C`.

![ECON ECON-C: the economies whose id starts that way](img/t02/02-entities.jpg)

![ECON united: the economies with that word in their name](img/t02/03-find-by-name.jpg)

You should see the economies whose id starts with `ECON-C` (`ECON-CAN` Canada among them), each with where it comes from. The type-ahead matches the start of an id **or** a
word in its title. Keys: `↓` and `↑` move, `Tab` copies the highlighted line into the box (the first, when none is highlighted), `Enter` opens it, `Esc` closes the list. Clear
the box and type `ECON united`: you typed part of a word, not an id, and you should see the economies with that word in their name.

**From the command line**, the call behind the dropdown:

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" 'http://localhost:18480/api/v1/command/suggest?q=ECON%20ECON-C&limit=5'
```

You should see a JSON list; each entity entry has `type`, `mnemonic`, `kind`, `id`, `title`, `subtitle` and `complete` (the text the line puts in the box, `ECON ECON-CAN`).

**The YAML.** None; this step only reads. The ids the type-ahead offers come from the connector that holds the kind, and how many business days of ids it keeps is a connector setting (below).

### Type-ahead for a past date

Pick a past business date (Step 5 shows how) and type `FX ` again: the dropdown now offers the ids that existed **on that
date**, not today's. A connector that keeps several days (an administrator's `index.days: 5`) answers this from memory
at once; one that keeps only the newest day offers today's ids and opening one that was not held then says so. The
subtitle `last seen <date>` marks an id offered only because it existed on an earlier day (`index.any-recent-day`). Both are settings in the connector's `settings:` block
(the keys, defaults and the other `index.*` settings are in [CONFIGURATION.md](../admin/CONFIGURATION.md#drishtiindex--the-multi-day-type-ahead-index)):

```yaml
settings:
  index.days: 5
  index.any-recent-day: true
```

## Step 3 · Open one entity, or pick from many

Type `ECON ECON-CAN` and press Enter: it names exactly one, and Canada opens straight away. Now type `ECON ECON-A` (the start of an id) and press Enter.

![ECON ECON-CAN opened Canada at once](img/t02/04-bare-id.jpg)

![ECON ECON-A: a pick list of the economies that match](img/t02/05-pick-list.jpg)

You should see a **pick list** headed *Pick an economy*, with the count of economies that match and a table. The command names more than one, so Drishti asks. The rule: **one match opens; several
give a pick list**. Click an id to open it. A bare id also works when its shape tells Drishti the kind: type
`ECON-CAN` alone and it opens the same economy as `ECON ECON-CAN`. Case never matters (`econ-can` works too).

**From the command line**, the command is resolved by one call; the answer says whether it opens an entity (`ref`) or lists (`matched`):

```bash
curl -s -X POST -H "Authorization: Bearer $DRISHTI_TOKEN" -H 'Content-Type: application/json' -d '{"text":"ECON ECON-A"}' http://localhost:18480/api/v1/command
curl -s -X POST -H "Authorization: Bearer $DRISHTI_TOKEN" -H 'Content-Type: application/json' -d '{"text":"econ-can"}' http://localhost:18480/api/v1/command
```

You should see, for the first, `"ref": null` with a `list` and a `matched` count; for the second, `"ref": {"kind": "economy", "id": "ECON-CAN"}` and `"mnemonic": "ECON"`.

**The YAML.** None; the rule (one match opens, several give a list) is built in. A bare id such as `ECON-CAN` is recognised by the pack's `graph: id-patterns:` list in `pack.yaml` (`pattern: ^ECON-` with `kind: economy`).

## Step 4 · Follow the links

Open `ECON ECON-CAN` and look at the title, the strip and the panels.

![Canada's page: the blue names are links to related entities](img/t02/06-links.jpg)

![The income group High income, which the economy links to](img/t02/07-grouping.jpg)

You should see blue names: the record carries the ids of related entities, and the pack declares each as a link. The labour market is `LABR-CAN`, the fiscal position `FISC-CAN`, the outlook `FCST-CAN-WEO`, the region group `ECG-NAC` and the income group `ECG-HIC`. Click one and that entity opens. **Alt+←** takes you back. Links and search all follow the date in the top
bar, which is the next step.

**From the command line:**

```bash
python3 tools/drishti.py view get economy/ECON-CAN
```

You should see the title, the key figures and the panels as text; the linked entities are named by id.

**The YAML.** The links are the `links:` list of the kind's contract (`modules/external_data/packs/world-economy/contracts/economy.contract.yaml`): the field that holds the id, and the kind it opens:

```yaml
links:
- field: LABOUR
  kind: labour-market
- field: FISCAL
  kind: fiscal-position
- field: INCOME_GROUP
  kind: country-group
```

## Step 5 · A past date, and the Live toggle

The **business date** box in the top bar says which day you are looking at. Empty means **live**: the latest business date. The demo lakes are daily
snapshots: they change only when a day is loaded, so nothing ticks on these pages. (With `DRISHTI_DEMO_ENABLED=true` the demo source ticks about twice a second and a live view
moves as a whole: [the reports tutorial, Part F](../guides/rupaka/LIVE_REPORTS_AND_BOARDS.md#part-f--live-bi-and-boards).) Open `FX FX-EURUSD` (the euro against the dollar, from the market_data pack), click the date box and type
the day before the latest date, then press Enter.

![FX-EURUSD on the day before the latest date: the amber date box and the paused Live button](img/t02/08-past-date.jpg)

![Back to live: the latest date and the green Live button](img/t02/09-live-toggle.jpg)

You should see the same layout with that day's figures (`MID`, `BID`, `ASK`, `CHANGE_1D`). The date box is amber, the round **Live** button beside it turns red with two pause bars
(it is paused: this is a still snapshot), and a **Compare** link appears in the title line. Click the red button.

You should see the date go back to live and the figures of the latest date; the button turns green with a filled dot. The Live button is a toggle: green pauses live updates (a
snapshot of the current business date), red resumes. You can pick another date while paused. The choice follows you from page to page. If you pick a Saturday the box shows
the earlier business day it falls back to (`↩ <date>`) and the data is that day's.

The date is one call to the server too:

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/business-date
```

You should see `current`, `selected`, `live`, `knownAt`, `previous`, `earliest`, `calendar` and `zone`.

**The YAML.** None; the date is a choice you make in the top bar, and it follows you from page to page. Which days exist is what the lakes hold.

And the command line reads the past just as well; this is the same pair on a past date:

```bash
python3 tools/drishti.py view get fx-spot/FX-EURUSD --date <the day before the latest date>
```

You should see the same text tables as before, with that day's `MID`, `BID`, `ASK` and `CHANGE_1D`.

## Step 6 · Compare two days

Pick the latest date, open `FX FX-EURUSD` and click **Compare**.

![What changed in FX-EURUSD between two days](img/t02/10-compare.jpg)

![The Mid rate on each business day](img/t02/11-over-time.jpg)

You should see *What changed in FX-EURUSD*, comparing the latest date with the business day before, and a table: one row per field that differs, with its label and path, the value on
each date and the change, typically the rate (`MID`, `BID`, `ASK`), `CHANGE_1D` and the `SPOT_DATE`. Lists are matched by their keys, so a row inside a list reads by the item's id rather than a position. Choose any two dates at the top to compare further apart; filter to *changed*, *added* or *removed*; **CSV** downloads the table. Programs ask the server for the same thing:

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" 'http://localhost:18480/api/v1/history/fx-spot/FX-EURUSD/diff?from=<day before>&to=<latest date>'
```

You should see `from`, `to`, the counts `changed`, `added` and `removed`, and a `changes` list; each change has `path`, `label`, `kind`, `before`, `after` and `delta`. (The answer's `from` and `to` also carry each date's provenance: the source and its generation.) Back on the view, click a number, for example the
**Mid**.

You should see a window with the value on each business day, newest first, each with *Data for* and its source. The first line says where the number comes from (the path in the document, the connector, the business date and the source's
generation). Choose 10, 30, 90 or 250 days at the top. The call behind it:

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" 'http://localhost:18480/api/v1/history/fx-spot/FX-EURUSD/series?path=$.MID&days=10'
```

You should see `ref`, `path`, `label` and a `points` list with `date`, `value`, `dataDate`, `source` and `generation` for each day.

The command line prints the same history as a table, newest first, with the cells that changed marked `*`; `--diff` shows each day's changes against the day before:

```bash
python3 tools/drishti.py history fx-spot FX-EURUSD --days 10 --fields MID,BID,ASK
python3 tools/drishti.py history fx-spot FX-EURUSD --days 2 --diff
```

You should see one row for each business day, and with `--diff` the fields that changed between the two days.

**The YAML.** None; this step only reads.

## Step 7 · Politics and society: a country's jurisdiction

The `world-economy` pack holds published data about countries (World Bank, UNDP and the CIA World Factbook, public sources;
[../guides/WORLD_DATA_GUIDE.md (world-economy)](../guides/WORLD_DATA_GUIDE.md#the-world-economy-data-in-detail) lists them and their licences). Type `JUR JUR-USA`.

![The jurisdiction view of the United States: government, legislature and indicators](img/t02/12-public-data.jpg)

You should see the United States as a jurisdiction: its government type, capital, a world map with the country highlighted, the legislature and social indicators, each linked to
related entities (office holders, elections, parties, the region). The command line prints the same view:

**The YAML.** The mnemonic `JUR` and the view's panels belong to the pack (`mnemonics:` in `pack.yaml`, the Sutras under `sutras/politics-and-society`); the step changes none of them.

```text
$ python3 tools/drishti.py view get jurisdiction/JUR-USA
Politics and society · Jurisdiction  JUR-USA   [JUR]

Key figures
  figure          value
  --------------  -------------------------------
  Country         United States
  Capital         Washington, D.C.
  Government      constitutional federal republic
  Population (m)  341.79
  Area (km2)      9,833,517
  Currency

Where it is  (map, geography)
  {"mode": "world", "highlight": "USA", "link": {"kind": "jurisdiction", "template": "JUR-{iso3}", ...

Seats by party, lower chamber  (table, legislature, F2)
  Party             Seats
  ----------------  -----
  Republican Party    220
  Democratic Party    215

Society and governance (latest)  (table, indicators, F3)
  Indicator                                    Value  Year  Unit
  -------------------------------------------  -----  ----  -----------------
...
```

## Next steps

- [Tutorial 3 · Query by form](03-query-by-form.md): find entities by filling in boxes, and keep the search.
- [Tutorial 5 · An entity over time](05-an-entity-over-time.md): a range after an id.
- [USER_GUIDE.md](../guides/USER_GUIDE.md): every feature of the terminal.

## If something goes wrong

| You see | Do this |
|---|---|
| `DRS-4001 cannot read command` | the first word is not a mnemonic of a pack that is switched on: type its first letter and pick from the list |
| *Pick an economy ... 0 match* | nothing starts with what you typed: type less of the id |
| *No data held for <date>* | the lakes do not hold that day: pick one of the dates `lake demo` printed, or run it again |
| the date box refuses a date | dates run from five years back to today |

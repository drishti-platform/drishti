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
# Role Home Sutras: how a Home is built, chosen, arranged and kept current

A Home is the page a person lands on: the panels of their role, drawn from figures the server already holds for them. One machinery builds all twelve Homes
from a template, so a new domain or role adds files, not code.

## 1. One Home per role, and how a role's Home is chosen

| Piece | Where | What |
|---|---|---|
| The Home | `config/homes/<module>/<home>.home.yaml` | `home`, `title`, `description`, `modules` it needs, `template: home@1`, `arrange`, `measures`, `layout`, `layouts` (`columns`, `areas`, `large`, `panels`) |
| What it follows | `<home>.measures.yaml` | `kpis` (`label`, `engine`, `measure`, `of`, `limit`, `fmt`, `open`), `follow` and `events`: the figures, the measures the change detection compares, the thresholds and the exception rules |
| Its panels | `*.panels.yaml` beside the Homes | the panel library (section 7): the kernel's and each module's |
| Role to Home | the setting `drishti.homes.roles` (role name to Home), preset by the distribution, edited in Admin → Roles | many roles may name one Home |
| The person's start Home | their setting `home` | one role: no picker; several: the picker; an administrator: all |

**Visibility.** Three rules: (1) a Home is offered only while the modules it names are on; (2) a panel's `requires` is answered by the function switches
(`HomeController`), so a panel disappears when its mnemonic is not active for the site or the role; (3) the tables a panel reads are the person's: rows and
columns follow row rules and masks, so an empty table shows the panel's own empty words. A Home hides nothing else.

## 2. The data a Home reads

A Home never computes. Each `data:` entry is a **home table**, a read-only table the server serves for the person, built from stored
results of the engines and the change detection (4). Contract names are `home/<name>@1`; each lives in `docs/contracts/` when built.

| Table | Columns | From |
|---|---|---|
| `home_meta` | BUSINESS_DATE, SINCE | the business date; the reference cut-off in words ("yesterday 17:00") |
| `home_kpis` | LABEL, VALUE, DELTA, CAPTION | the Home's `kpis:` (measures file), each answered by its engine as the person now, DELTA against the same figure of the previous business day, also as the person |
| `home_kpi_history` | LABEL, DATE, VALUE | the same figures for each of the last N days, each asked of the engine as the person (never a stored firm figure) |
| `home_exceptions` | SEVERITY, MESSAGE, SUBJECT, COMMAND | the `exceptions:` rules over the figures, load results and feed status |
| `home_changes` | SUBJECT, MEASURE, KIND, THEN, NOW, CHANGE, WHY, COMMAND | the followed measures now against the cut-off (4.3) |
| `home_desk_limits`, `home_exposure` | name, value, LIMIT, CHANGE, USE, TONE | the VaR and exposure engines against the limits store; USE (value / limit) and TONE (`bad` from 95 %, `warn` from 80 %, else `ok`; none without a limit) are the server's, the console only draws them |
| `home_stress` | SCENARIO, PNL, LIMIT | the stress results (computed, never stored: computed-risk-measures rule) |
| `home_positions`, `home_pnl_days`, `home_market_tiles` | as the fragments' columns | the position and P&L results; market data |
| `home_needs`, `home_pinned` | SEVERITY, MESSAGE, SUBJECT, COMMAND, KIND / KIND, ID | the person's own: the alerts raised for them and the approvals they may decide (worst first, at most eight); the entities they pinned (setting `pinned`). Read as the person, so no one sees another's |
| `home_mnemonics`, `home_calendar`, `home_news` | MNEMONIC, ABOUT / DATE, TIME, TITLE, KIND, COMMAND / AT, HEADLINE, SOURCE, LINK | the person's most used mnemonics (settings), the calendar, the headline feeds |

The measure codes in the measures files (`VAR`, `ES`, `PNL_DAY`, `LIM_USE`, ...) are the engines' own outputs; a figure whose engine is off or whose module is
off is absent, never estimated.

## 3. "Arrange my Home": per-person arrangement

**Arrange my Home** (in the page head, where the Home's `arrange` is `allow`) puts buttons in each panel's header: pin, up, down, hide and, on a panel that needs
attention, snooze for 4 hours. What a person pins, hides, moves or snoozes, the layout they picked and their start Home are kept per person on the server
(`HomeState`, section 6), so they follow the person to every browser and nobody else sees them. `arrange: locked` takes the buttons away for everyone.
A panel the person's role may not see is not in their arrangement; a stored arrangement that names a panel no longer in the Home is ignored panel by panel, and new panels appear in the Home's own place.

## 4. What changed since yesterday: the change detection

### 4.1 What it compares

The same measures, by subject, at two moments: the **reference cut-off** (the previous business day at the Home's cut-off, by default 17:00 in
the site's time zone) and **now**. Subjects: desk, book, trade, counterparty, risk factor (any subject kind a followed measure has). It reports:

| Kind | Rule |
|---|---|
| move | both values exist and the absolute move is at least the measure's `min-abs` and the relative move at least `min-rel` |
| new, removed | the subject has a value only now, or only then |
| event | not a value move: a new or amended trade, a load, a limit state change, since the cut-off (read from the stored events) |

Thresholds are per measure, in the Home's measures file (Admin may edit it like any config); parameters of the engine are the defaults.

### 4.2 What is stored, and what is computed

Three things are stored, all subject-keyed so the row rules apply when they are read, and none is a figure computed twice:

1. **`measure_snapshot`**: at each cut-off, a **snapshot job** (a scheduled service with a side effect: it is not an engine) asks the followed
   engines for each followed measure and writes SUBJECT_KIND, SUBJECT, MEASURE, VALUE, CUTOFF, BUSINESS_DATE to the lake. It is the reference of the drivers run (4.3)
   only: every earlier figure a person sees (KPI delta and history, limit change, `home_changes` THEN, the digest) is asked of the engine
   as that person for that day, so a restricted person never gets a firm figure. Kept N days (config).
2. **`change_event`**: the load, trade-amendment and limit-state events as they happen (existing audit and load logs), one row per event.
3. **`change_driver`**: the attribution rows (4.3), written after each load or recompute.

The comparison itself, `now` against `then`, is **not stored**: it is computed when a Home is opened or refreshed (4.3), over the
person's rows. It is cheap (two tables of followed measures) and pure.

### 4.3 How a change is read and explained

When the Home is opened or refreshed, the host compares the followed measures by subject now against the reference cut-off, as the person, keeps those past the measure's thresholds,
and orders them by the largest relative move (`HomeChanges`). The WHY column names the largest moves of the subjects one level beneath (a desk's books: `MeasureSource.beneath`, the
engine's own node figures): a list of the children's own moves. Where the measure's engine offers attribution rows, the host writes them after each load or recompute (`AttributionRunner`)
and the WHY names up to three drivers with their shares; without them the move is said to be unexplained rather than guessed. The command `WHY <key>` opens the full explanation.
A follow names its command (`open: "VAR DESK {subject}"`) and format. Attribution runs for the followed measures above their thresholds only, once for the firm, never per person.
All of it runs on the server in Java; the browser only draws the rows.

## 5. What a Home is made of

The Home catalogue and loader (`HomeCatalogue`, `HomeConfiguration`: role to Home through `drishti.homes.roles`, the modules a Home needs, mnemonics, `arrange: allow | locked`), the home tables
(`HomeTables`; a module adds `HomeTable` beans), the measure snapshot job and the event writer, the Homes API (`/api/v1/homes`) and the console page `/home` are the whole of it; a module's
`MeasureSource` and `HomeTable` beans reach the Homes through the registration bridge while the module is on, and a table names its Homes (`homes()`), so it is served to them only.

## 6. Your Home: the one Home page

`/home` (drishti-console `routes/role_home_routes.py`) is where everyone lands after signing in, and it is the only Home page: the person's Home drawn by the Drishti Elements painter.
Everything on it is a panel over a home table (`GET /api/v1/homes/<home>/tables/<table>`, for the person).

| Piece | What |
|---|---|
| The document | `GET /api/v1/homes/view`: the Home's Sutra made from its template, with its `data:` block read as the person (each alias is a home table's rows), bound by the Rachana binder as a ViewModel, then the person's state applied; the console passes it on and draws nothing |
| Per person | `HomeState` (the preference namespace `home`, key `state`): `pins`, `hidden`, `order`, `snooze`, `lastVisit`, `prevVisit`, `viewAs`, `layouts` (the layout picked, by Home); the start Home is the key `start`. `POST /api/v1/homes/state` takes one action (`pin`, `unpin`, `hide`, `show`, `up`, `down`, `snooze`, `reset`, `visited`, `viewas`, `layout` with `panel` the variant and `keys` the Home) and answers with the new state |
| View as | an administrator's only (`FORBIDDEN` for anyone else), and only a Home that is offered; a stored choice of a person who is no longer an administrator is ignored; the rows are always read as the viewer, so a Home never shows data the viewer may not see |
| Since you were here | `home_digest` with `?since=` the visit before this one (`prevVisit`) while this visit is the one just recorded (one visit counts per half hour), else `lastVisit`; none: the Home's cut-off |

The module Homes are built the same way: genomics (`config/homes/genomics/`), market data (`config/homes/market-data/`, role `market-data-reader`) and the economist (`config/homes/external-data/`).

## 7. The Home template: one machinery, dense, any domain

The role Homes are the ONE Home machinery. Signed in, `/` opens `/home`; the product's page with the hero is what a signed-out visitor sees (or a person offered no Home, `/?home=none`).

**A templated Home** names `template: home@1` instead of a Sutra file. The server makes its Sutra when the Home is opened, for the person:

| Row | What | From |
|---|---|---|
| Status line | business date, the cut-off, sources up, loads late and failed, engines and modules up; each toned | panel `status` over `home_status` |
| KPI strip | 6 to 10 tiles: the value, its change against the cut-off, a 30-day sparkline, the limit and the share used (or the count it is part of, or what the change is against), toned | panel `kpis` over `home_kpis` (the measures file) |
| The layout's areas | the variant the person picked (`layouts:`; the first by default), each area a column of panels, top to bottom | the Home file |
| Launch bar | the Home's mnemonics as chips, one click each | panel `launch` over `home_mnemonics` |

```yaml
home: risk-manager
template: home@1
measures: risk-manager.measures.yaml
layout: cockpit                    # the variant shown first; the person may pick another (POST /api/v1/homes/state {action: layout})
layouts:
  cockpit:
    columns: [4, 5, 3]             # 12 grid columns
    areas: ["attention changed rail", "desks counterparties side", "visit visit visit"]
    large:                          # the picture from 1600 px up: the same areas, 16 columns, never bigger charts
      columns: [4, 5, 3, 4]
      areas: ["attention changed rail visit", "desks counterparties side visit"]
    panels: { attention: [exceptions], changed: [changes], rail: [needs, watchlist], desks: [desk-limits], ... }
```

**The panel library** is the `*.panels.yaml` files beside the Homes: the kernel's in `config/homes/core/core.panels.yaml` (status, kpis, exceptions,
needs, changes, watchlist, health, table-days, load-log, components, checks, nodes, calendar, news, activity, launch: they name no domain) and each module's own
(`modules/banking/homes/banking.panels.yaml`: desk-limits, book-limits, exposure, backtest, stress, margin-calls, model-runs; the trading module's `config/homes/trading/`: positions,
book-pnl, movers, blotter, traders; market data's: market-moves, market-groups, market-curve, market-freshness; genomics': gwas-top, clinvar, cohorts, genomics-loads, genomics-needs; the economist's: indicators).
A panel name is unique across the libraries, and a library names only its own domain (a test refuses a domain word in the kernel's). A panel is a Sutra panel (a `table`, its rows clicking
through to their command: `place.open`, such as `VAR DESK {DESK}`, filled by the server from the row and set as the row's host effect `open`), the home tables it reads, an optional mnemonic it `requires`, and how the painter shows it
(`place`: `present: tiles | line | chips`, `draw: {column: spark | bullet | strip | chip | toned}`, `rows`: the most rows before it scrolls). Every
figure, change, tone, series and share is a column the server computed (`HomeFigures`): `VALUE_TEXT`, `DELTA_TEXT`/`DELTA_TONE`, `HIST`
("v1 v2 ...", oldest first), `USE_BAR` ("0.94 bad"), `CHANGE_CELL` ("+5.4m pos"), `SEV_CHIP` ("HIGH bad"), `STRIP` (a backtest's 0 and 1, a kind's
ok, warn, bad and none by day); the panel only says which column goes where, and Drishti Elements (3.5.1, on the 3.4 line: `layout.density`, `layout.large`,
`layout.place`) draws them. Drishti never prices: a figure without its inputs is absent, never estimated.

**Absent, empty, re-flowed.** A table that no engine or module serves the person (`HomeTables.rows` answers empty: the engine off, the module off, a
table not built yet such as stress, calendar or news) leaves its panel out, and an area with no panel left gives its cells to its neighbour (in both
pictures). A table that is served but has no rows keeps its panel, drawn as one line with its words ("No exceptions: every rule of this Home was
checked"). A panel whose mnemonic is not active is left out.

**The platform's own tables** (`PlatformHome`, no module needed, read as the person): `home_status`, `home_health` (each connector: state, kinds,
last update), `home_table_days` (each dated kind over its last 14 days: held, a gap, not yet, from the connector's own held dates and the load
expectations), `home_load_log` (today's loads), `home_components` (engines and modules of the health board), `home_checks` (the sign-off checklist: sources reachable, feeds on time, loads complete, tables current, engines and
modules, the person's alerts, the approvals they may decide; each step a chip, a detail and the command that opens it: the server's own counts in the order the data travels, not a workflow) and
`home_nodes` (the cluster's members: state, role, version, how long up; none without a cluster); and the engine `platform` of the
measures files: `SOURCES`, `SOURCES_UP`, `SOURCES_STALE`, `SOURCES_DOWN`, `KINDS`, `KINDS_BEHIND`, `LOADS_TODAY`, `LOADS_FAILED`, `LOADS_LATE`,
`ENGINES`, `ENGINES_UP`, `MODULES`, `MODULES_UP`, `ALERTS`, `APPROVALS` (the approvals the person may decide), `NODES`, `NODES_UP`. Exception rules beside the measure rules: `source-down`, `source-stale`, `kind-gap`,
`kind-behind`.

**What changed, and why.** `home_changes` is the followed measures by subject now against the previous
business day as the person sees them, kept past the measure's thresholds, largest relative move first; WHY names the largest moves of the subjects
one level beneath (a desk's books: `MeasureSource.beneath`, the VaR engine's own node figures). That is a list of the children's own moves, not an
attribution. A follow names its command (`open: "VAR DESK {subject}"`) and format.

**The watchlist carries figures.** A pin whose kind a followed measure has (a desk, a counterparty, a book, a cohort: `follow:` of the Home's measures file) carries the measure's figure as the
person sees it now and its change since the previous business day (`MEASURE`, `VALUE_TEXT`, `CHANGE_CELL`); a pin nothing follows is its kind and id.

**Per row history.** A use table (`MeasureSource.limitTables`) carries `HIST`, the subject's measure over the held days of the last 30, and the
table's `extras` (the desk's ES beside its VaR); `home_book_limits` is VaR by book. `home_backtest_summary` (banking) is the engine's own backtest of
the firm's history: days, exceptions, light, Kupiec p and the tick strip.

**The density guard** (`drishti-console/tests/test_home_template_browser.py`, the lane's shared server): each templated Home at 1366×768 and
1920×1080 has at least its minimum of panels and figures above the fold, no panel taller than the fold with fewer than ten figures, every KPI tile a
change or a note, nothing scrolling sideways, and its pictures recorded.

### The twelve Homes

Every Home is a `.home.yaml` + `.measures.yaml` of the template; the first layout is the one shown first, the other the variant a person may pick. Panels of a table nobody serves are named in their layouts and left out until it is served (marked "not served yet").

| Home (folder, modules) | Layouts | KPIs (6 to 10) | Panels |
|---|---|---|---|
| risk-manager (banking) | cockpit, wall | VaR, ES, P&L, limit use, PFE, breaches, sources, late loads | exceptions, changes, needs, watchlist, desk-limits, exposure, backtest, health, table-days, activity |
| trader (banking) | cockpit, books | P&L, VaR, ES, limit use, breaches, DV01, live trades, new today, late loads, alerts | book-limits, book-pnl, positions, blotter, movers, exceptions, needs, changes, backtest, health, watchlist, activity |
| operations (core) | wall, cockpit | sources, stale, late, failed, loads, tables behind, engines, modules, alerts | table-days, load-log, exceptions, needs, health, components, activity |
| risk-officer, the CRO (banking) | onescreen, structure | VaR, ES, limit use, PFE, breaches, day P&L, desks near limit, counterparties near limit, sources, late loads | exceptions, changes, needs, watchlist, desk-limits, book-limits, exposure, backtest, stress (not served yet), health, table-days, activity |
| credit-officer (banking) | cockpit, wall | PFE, counterparties, near limit, at limit, no limit set, alerts, sources, late loads | exceptions, changes, needs, watchlist, exposure, margin-calls (not served yet), health, news (not served yet), table-days, activity |
| desk-head, (banking) | cockpit, wall | desk VaR, ES, limit use, day P&L, breaches, live trades, new, amended, late loads | traders, book-limits, book-pnl, movers, blotter, exceptions, changes, needs, watchlist, backtest, health, activity |
| risk-controller (core) | checklist, wall | sources, late loads, loads, failed, tables behind, engines, modules, alerts | checks, exceptions, health, load-log, needs, table-days, components, activity, watchlist |
| quant (banking) | cockpit, wall | VaR, ES, breaches, day P&L, limit use, desks near limit, sources, tables behind | model-runs (not served yet), backtest, exceptions, desk-limits, book-limits, changes, table-days, needs, health, activity |
| market-data (market-data) | wall, quality | USD OIS 10Y, 2s10s, EUR/USD vol, CDS median (each with its day change), checks clean, critical, warnings, moves past 3 sigma, sources | market-moves, market-groups, market-curve, market-freshness, exceptions, needs, health, table-days, watchlist, activity |
| economist (external-data) | cockpit, wall | sources, stale, tables tracked and behind, loads, failed, late, alerts | calendar, indicators, news (none served yet: the economy module has no server part), exceptions, needs, table-days, health, watchlist, load-log, activity |
| administrator (core) | cockpit, wall | nodes, engines, modules, sources, failed loads, late loads, alerts, approvals waiting | nodes, components, exceptions, needs, watchlist, health, load-log, table-days, checks, activity |
| genomicist (genomics) | cockpit, wall | samples, variants, genome-wide hits, cohorts, genes followed, traits tested, ClinVar updates, tables loaded | gwas-top, clinvar, cohorts, genomics-loads, genomics-needs, exceptions, changes, needs, watchlist, health, activity |

The role to Home map is `drishti.homes.roles` (the new Homes: `desk-head`, `risk-controller` and `middle-office`, `platform-admin`); an administrator is offered every Home whose modules are on.

**The trading module's tables** (`TradingHome`, served to the trader and the desk head only, read as the person, scope = their books, or the desk for the desk head): `home_positions` (the largest positions by VaR
contribution), `home_book_pnl` (valuation and P&L by book), `home_movers` (overnight valuation moves), `home_blotter` (today's new, amended and cancelled trades), `home_traders` (the desk by trader), and the
engine `trading` (`DAY_PNL`, `MTM`, `DV01`, `TRADES`, `BOOKS`, `NEW_TODAY`, `AMENDED_TODAY`, `CANCELLED_TODAY`, the business date only). P&L, MtM and DV01 are the supplied valuations (Drishti never prices); a person
the module cannot place on books or a desk reads empty tables.

**The banking module's counts**: `DESKS`, `DESKS_NEAR` (limit use 80% or more), `DESKS_AT` (95%), `BOOKS...` on the engine `var`; `CPTY`, `CPTY_NEAR`, `CPTY_AT`, `CPTY_NOLIMIT` on `exposure`. **Market data** (`marketdata`):
the desk's four tiles with their day change (`TILE1`..`TILE4`), the data checks (`CHECKED`, `CLEAN`, `CRITICAL`, `WARNINGS`) and the moves (`MOVES`, `MOVES_3S`); tables `market_groups` (moves by asset class), `market_curve`
with its slope, `market_moves` with the move and its sigma as drawn cells. **Genomics** adds `genomics_cohorts` and the measures `COHORTS`, `GENES`, `TRAITS`, `CLINVAR_NEW`, `FEEDS`, `FEEDS_ALL`.

The panels of tables that no module serves yet (stress, margin calls, model runs, calendar, news, indicators) are named in the layouts and appear when their table is served; the economy module has no server part yet.

**The twelve Homes and their roles** (from `application.yaml`, `drishti.homes.roles`; this is the one copy of the table):

| Home (`config/homes/...`) | Roles |
|---|---|
| `banking/risk-manager` | risk-manager, risk-trading |
| `banking/trader` | trader, risk-trading |
| `core/operations` | operations |
| `banking/risk-officer` | risk-officer, cro |
| `banking/credit-officer` | credit-officer |
| `banking/desk-head` | desk-head |
| `core/risk-controller` | risk-controller, middle-office |
| `banking/quant` | quant, analyst |
| `market-data/market-data` | market-data-reader |
| `external-data/economist` | economist |
| `core/administrator` | platform-admin |
| `genomics/genomicist` | genomicist, geneticist, genomics-reader |

**What is counted and what is left out.** A panel whose table nobody serves is left out; a KPI counted against nothing is left out (`HomeTables`); `requires` is answered by the function switches (`HomeController`).
The fold budget a test holds each Home to is 6 to 10 KPIs, 6 to 16 panels a layout and at most four panels an area (`HomeTemplateTest`). A row's command is `place.open` (`HomeComposer`). On a phone
the panels stack in the order the layout lists them (`HomeTemplate`).

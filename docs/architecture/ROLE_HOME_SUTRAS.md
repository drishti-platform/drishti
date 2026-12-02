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

**Status: built (milestone H1); the generic Home template (section 7) built 2026-12-01: phase 1 the risk manager, the trader and operations, phase 2 the other nine, so all twelve Homes are on it. Written 2026-11-22 (the owner chose the hybrid: "Exceptions first" and "Since yesterday 17:00" on top of the
KPI strip and mnemonic bar; "arrange my Home" is an option).**
The mock-ups are role-homes/H-risk-manager.html and H-trader.html (branch wip/i7b-products, lenses mock-ups). The model of a Home (a named file
that roles point to) is the i7b plan (branch wip/i7b-products) 3.2; this document fills in the screens and the new server feature.

## 1. One Home Sutra per role, and how a role's Home is chosen

| Piece | Where | What |
|---|---|---|
| The Home | `config/homes/<module>/<home>.home.yaml` | name, title, description, `modules:` it needs, `sutra:`, `arrange: allow \| locked`, `measures:` |
| Its screen | `<home>.sutra.yaml` beside it | a Sutra of `use:` entries only, from the libraries `core` and `finance` of drishti-rachana (no panel is written in it); fragments in `drishti-rachana` branch `i8/role-home-fragments` |
| What it follows | `<home>.measures.yaml` | the KPI figures, the measures the change detection compares, thresholds, the exception rules (4.4) |
| Role to Home | the role definition's `home` field (I7B decision 10), preset by the distribution (`homes.roles`), edited in Admin, Roles | many roles may name one Home |
| The person's start Home | their settings key `home` | one role: no picker; several: the picker; an administrator: all (I7B 3.2) |

Written now: all twelve Homes, each a `.home.yaml` of the template (section 7; the table of the twelve is there). The list below is the first plan, kept for the fragments it names; the Homes are the template's panels, not Sutra files:

| Role | Working area (fragments) | Needs first |
|---|---|---|
| Risk officer / CRO | firm VaR and limit use, backtest light, stress tiles, large exposures, breaches list | `finance/backtest-traffic-light`, `finance/var-tiles`, `core/use-bar-table` |
| Credit officer | exposure by counterparty (use bars), margin calls, agreements in force | `finance/margin-call-ladder`, `finance/netting-summary`, `core/use-bar-table` |
| Operations and administrator | loads and feeds health, held changes, data quality, jobs | `core/held-changes`, `core/freshness-badge`, `core/status-badges` (an `ops` library later) |
| Quant and analyst | model runs, backtests, playground entries, data freshness | `finance/var-histogram`, `core/entry-form` |
| Economist (public sector) | indicators with sparklines, release calendar, headlines | `core/kpi-strip`, `core/calendar-list`, `core/headline-rail`, `economy/*` when built |

**Visibility.** Three rules, all existing, none new: (1) a Home is offered only while the modules it names are on; (2) a panel's
`requires:` (a permission name answered by the host, LIBRARIES 19) drops the panel when the person's role lacks it: the Sutras write
`requires: mnemonic.VAR` so a panel disappears when its mnemonic is not active for the site or the role (mnemonic switches); (3) the
tables a panel reads are the person's: rows and columns follow row rules and masks, so an empty table shows the fragment's own empty
words. A Home hides nothing else.

## 2. The data a Home reads

A Home never computes. Each `data:` entry is a **home table**, a read-only table the server serves for the person, built from stored
results of the engines and the change detection (4). Contract names are `home/<name>@1`; each lives in `docs/contracts/` when built.

| Table | Columns | From |
|---|---|---|
| `home_meta` | BUSINESS_DATE, SINCE | the business date; the reference cut-off in words ("yesterday 17:00") |
| `home_kpis` | LABEL, VALUE, DELTA, CAPTION | the Home's `kpis:` (measures file), each answered by its engine as the person now, DELTA against the same figure of the previous business day, also as the person |
| `home_kpi_history` | LABEL, DATE, VALUE | the same figures for each of the last N days, each asked of the engine as the person (never a stored firm figure) |
| `home_exceptions` | SEVERITY, MESSAGE, SUBJECT, COMMAND | the `exceptions:` rules over the figures, load results and feed status |
| `home_changes` | SUBJECT, MEASURE, KIND, THEN, NOW, CHANGE, WHY, COMMAND | the `changes` engine (4.3) |
| `home_desk_limits`, `home_exposure` | name, value, LIMIT, CHANGE, USE, TONE | the VaR and exposure engines against the limits store; USE (value / limit) and TONE (`bad` from 95 %, `warn` from 80 %, else `ok`; none without a limit) are the server's, the console only draws them |
| `home_stress` | SCENARIO, PNL, LIMIT | the stress results (computed, never stored: computed-risk-measures rule) |
| `home_positions`, `home_pnl_days`, `home_market_tiles` | as the fragments' columns | the position and P&L results; market data |
| `home_needs`, `home_pinned` | SEVERITY, MESSAGE, SUBJECT, COMMAND, KIND / KIND, ID | the person's own: the alerts raised for them and the approvals they may decide (worst first, at most eight); the entities they pinned (setting `pinned`). Read as the person, so no one sees another's |
| `home_mnemonics`, `home_calendar`, `home_news` | MNEMONIC, ABOUT / DATE, TIME, TITLE, KIND, COMMAND / AT, HEADLINE, SOURCE, LINK | the person's most used mnemonics (settings), the calendar, the headline feeds |

Table names and columns are the proposal to confirm when the contracts are written; the measure codes in the measures files (`PNL_DAY`,
`LIM_USE`, ...) are placeholders to match against the engines' outputs.

## 3. "Arrange my Home": per-person layout, no new JavaScript

Rachana already has it: `layout: { user-can-arrange: true }` lets a reader drag a panel to another place or area and resize it; the
reader's arrangement is `PUT` whole to `/me/arrange/<sutra>` (`GET`, `DELETE` = "Reset layout"), kept per person and per Sutra, never
changing the shared Sutra (`drishti_screen-grid.js`, `core/screen_grid.py`, `routes/terminal_routes.py`; API_REFERENCE). Both Home Sutras
set it. So:

- **Storage:** the existing per-person arrangement store, keyed by the Home Sutra's name (`home-risk-manager`); no new table, no new JS.
- **The option, not the default:** the role's layout (the `areas` picture) is what a person sees first; "arrange my Home" turns on the drag handles
  (the mock-up's pin and drag marks) and "Reset layout" returns to the role's.
- **Pinning** is the arrangement: a panel moved to the top of its area, folded (`collapsed`) or resized is the person's pin. A panel the
  person's role may not see is not in the arrangement.
- **Administrator lock (decision 2 of the mock-up README):** the Home's `arrange: locked` makes the server compile the Home Sutra with
  `user-can-arrange: false` and ignore a stored arrangement. This is the one small server change here (read the flag where the Home's
  Sutra is served); allow is the default.
- **When the role's layout changes** (a new Home version): a stored arrangement that names a panel id no longer there is ignored panel by panel
  (existing behaviour of the grid), new panels appear in the role's place.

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
   engines for each followed measure and writes SUBJECT_KIND, SUBJECT, MEASURE, VALUE, CUTOFF, BUSINESS_DATE to the lake. It is the reference of the drivers run (4.4)
   only: every earlier figure a person sees (KPI delta and history, limit change, `home_changes` THEN, the digest) is asked of the engine
   as that person for that day, so a restricted person never gets a firm figure. Kept N days (config).
2. **`change_event`**: the load, trade-amendment and limit-state events as they happen (existing audit and load logs), one row per event.
3. **`change_driver`**: the attribution rows (4.4), written after each load or recompute.

The comparison itself, `now` against `then`, is **not stored**: it is the `changes` engine, run when a Home is opened or refreshed, over the
person's rows. It is cheap (two tables of followed measures) and pure.

### 4.3 It is an engine (EN-45), and what is not

EN-45: every figure a person reads is computed by an engine. "Now minus then, kept above a threshold, with each driver's share of the move" is a
figure, so it is the engine **`changes`**, written against `engine-api` in the style of the drishti-engine samples: descriptor
`engines/changes/src/main/resources/META-INF/drishti-engine/changes.engine.yaml`, `ChangesEngine`, `ChangesSession` (Java 21, JDK-only,
`provided` engine-api), kit cases in `engines/changes/tck/cases/changes/changes.yaml`. The folder is outside the Drishti reactor (guard A7) and
moves to the `drishti-engines` repository at M2 (EN-52); it is a standalone Maven project (parent `engine-parent`) meanwhile.

| Piece | Kind | Why |
|---|---|---|
| `changes` (then, now, thresholds, events, drivers in; `changes` out) | **engine**, explain capable | pure, deterministic, an explained function of contract tables; `explain` of CHANGE returns the move and each driver's share as steps |
| the snapshot job, the event writer, the attribution runner | host services | they store or run other engines: side effects and orchestration are not engines (EN-45) |
| the home tables | host views | rows as they are, under the person's rules |

Inputs `then`, `now`, `events` and `drivers` are `mode: request` (read as the caller): a person never gets a change of a subject they may not see. A
missing `then` or `now` is NOT_FOUND naming the table (a Home then says "no cut-off snapshot yet" in words); `thresholds`, `events` and `drivers` are
optional, and without drivers the WHY column says the move is unexplained rather than guessing. Switch: `config/engines/changes.yaml` and Admin,
Engines, like every engine (engine-switches rule); off, the Home's "Since" panel is simply absent.

### 4.4 How a change is explained

The engine only does arithmetic on **attribution rows** the host supplies; the host produces them by running the measure's own engine, which is where
the numbers come from (no second implementation of VaR). For a followed measure whose engine offers explain and what-if overlays (the VaR engine takes
`what-if` tables that overlay its inputs):

1. The host walks a **fixed order of input groups**: rolled window, market data, amended trades, new trades.
2. It runs the measure at the reference inputs, then swaps one group to its current state at a time, cumulatively, and records each step's change as one
   DRIVER row (`new trades`, `market data`, ...) with DELTA; the last run equals "now". Cumulative steps make the deltas add up to the move by
   construction; the order is fixed and shown, because attribution of a non-linear measure depends on the order.
3. The engine turns rows into WHY: up to three drivers by size with their shares ("RF-USD-10Y 71%"), plus "unexplained n%" if the rows do not add up (a
   measure whose engine cannot take a group has only the groups it can).
4. Finer drivers (a risk factor, a trade) come from the measure engine's own explain on the cell; the command `WHY <key>` opens that explanation
   (the why-it-moved view of the desk), so the Home carries a sentence and one click reaches the full steps.

Cost control: attribution runs after each load or recompute for the **followed measures above their thresholds only**, once for the firm (stored
subject-keyed in `change_driver`), never per person.

### 4.5 When and where it runs

Snapshot job at the cut-off; events as they happen; attribution runs after each load or recompute completes (the load-complete event of the loader);
the `changes` engine at request time. All on the server, in Java; the browser only draws the rows (server-computes-risk rule).

## 5. What is written and what is left

Written, unbuilt and unrun (2026-11-22): the Home loader and catalogue (`kernel/drishti-server/.../server/home`: role to Home through `drishti.homes.roles`,
modules, mnemonics, `arrange: allow|locked`), the home tables (`HomeTables`, a module adds `HomeTable` beans), the snapshot job, the event writer,
the attribution runner, the Homes API (`/api/v1/homes`), the VaR and exposure measure sources (banking module), Homes for the seven roles, the
console page `/home`, a test per role and a browser walk of both Homes, and the `open0..open7` click events of `core/kpi-strip`.

| Left | Why |
|---|---|
| Host the `changes` engine (`ChangeEngineHost`) | R2: no engine-api host exists in the server; "Since" says so in words until then |
| Draw a Home: the server's view model of a Sutra over the home tables | the Rachana bind of `use:` fragments over the table host is not wired; the page carries the Sutra and tables as data |
| Attribution by input group (`MeasureSource.drivers`), `PNL_MTD`, `DV01`, `POSITION`, stress, margin calls, indicators, calendar, news, model runs, held changes | R2 (hosted engines) or the owning module's `HomeTable` |
| The role definition's `home` field | `RoleDefinition` has no such field; `drishti.homes.roles` carries the mapping until the role store changes |
| Contracts `docs/contracts/HOME.md` for the `home/*` tables | to write with the first run |
| Build, run the tests, regenerate the fragment goldens and hashes | owner: builds later |

## 6. Your Home: the one Home page

`/home` (drishti-console `routes/role_home_routes.py`) is where everyone lands after signing in, and it is the only Home page: the person's role Home,
the Sutra of sections 1 to 3 drawn by the Drishti Elements painter. There is no second page of cards: what the cards were are panels (library
fragments) of the role Home's Sutra, over the same home tables (`GET /api/v1/homes/<home>/tables/<table>`, for the person).

| Piece | What |
|---|---|
| The document | `GET /api/v1/homes/view`: the Home's Sutra with its `data:` block read as the person (each alias is a home table's rows), bound by the Rachana binder as a ViewModel (contract 1.2), then the person's state applied; the console passes it on and draws nothing |
| Panels | the Sutra's fragments: `core/kpi-strip`, `core/exceptions-list`, `core/change-feed`, `core/data-table`, `core/scatter-plot`, `core/tile-grid`, `core/event-timeline` ("Since you were here"), and the finance fragments |
| Layout | the Sutra's (`areas`, `columns`, `phone`); twelve columns are drawn as the cockpit, anything else calm; the person's grid arrangement is `/me/arrange/home-<home>` |
| Per person | `HomeState` (the preference namespace `home`, key `state`): `pins`, `hidden`, `order`, `snooze`, `lastVisit`, `prevVisit`, `viewAs`, `layouts` (the layout picked, by Home); the start Home is the key `start`. `POST /api/v1/homes/state` takes one action (`pin`, `unpin`, `hide`, `show`, `up`, `down`, `snooze`, `reset`, `visited`, `viewas`, `layout` with `panel` the variant and `keys` [the Home]) and answers the Home as it now is; every name is checked, a hidden or sleeping panel is removed from the panels, the phone order, the places and the layout picture, and each panel gets its buttons |
| View as | an administrator's only (`FORBIDDEN` for anyone else), and only a Home that is offered; a stored choice of a person who is no longer an administrator is ignored; the rows are always read as the viewer, so a Home never shows data the viewer may not see |
| Since you were here | `home_digest` with `?since=` the visit before this one (`prevVisit`) while this visit is the one just recorded (one visit counts per half hour), else `lastVisit`; none: the Home's cut-off |
| A module's Homes | a module's `MeasureSource` and `HomeTable` beans reach the Homes through the registration bridge (`Extensions`, while the module is on); a table names its Homes (`homes()`), so it is served to them only |

The genomics module's Home (`genomicist`, `config/homes/genomics/`) and the market-data module's Home (`market-data`, `config/homes/market-data/`, for the role
`market-data-reader`) are module Homes built this way; the economist Home is the external-data module's (`config/homes/external-data/`).

## 7. The Home template: one machinery, dense, any domain

Decided by the owner on 2026-12-01 (the design and mock-ups: `drishti-bench-scratch/plans/home-redesign-ideas.md`): the role Homes are the ONE Home
machinery. The lens landings of Risk and Trading are retired (their pages, scripts, styles and the trading landing's routes); signed in, `/` opens
`/home`, and the product's page with the hero is for a visitor who is signed out (or a person offered no Home, `/?home=none`). The Market and World
landings follow when their Homes are rebuilt on the template.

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
(`config/homes/banking/banking.panels.yaml`: desk-limits, book-limits, exposure, backtest, stress, margin-calls, model-runs; the trading module's `config/homes/trading/`: positions,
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

**What changed, and why.** Until the `changes` engine is hosted (R2), `home_changes` is the followed measures by subject now against the previous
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

### The twelve Homes (phase 2, 2026-12-01)

Every Home is a `.home.yaml` + `.measures.yaml` of the template; the first layout is the one the design (`home-redesign-ideas.md` section 5) recommends, the other the second variant
a person may pick. Panels of a table nobody serves are named in their layouts and left out until it is served (marked "not served yet").

| Home (folder, modules) | Layouts | KPIs (6 to 10) | Panels |
|---|---|---|---|
| risk-manager (banking) | cockpit, wall | VaR, ES, P&L, limit use, PFE, breaches, sources, late loads | exceptions, changes, needs, watchlist, desk-limits, exposure, backtest, health, table-days, activity (phase 1) |
| trader (banking) | cockpit, books | P&L, VaR, ES, limit use, breaches, DV01, live trades, new today, late loads, alerts | book-limits, book-pnl, positions, blotter, movers, exceptions, needs, changes, backtest, health, watchlist, activity |
| operations (core) | wall, cockpit | sources, stale, late, failed, loads, tables behind, engines, modules, alerts | table-days, load-log, exceptions, needs, health, components, activity (phase 1) |
| risk-officer, the CRO (banking) | onescreen, structure | VaR, ES, limit use, PFE, breaches, day P&L, desks near limit, counterparties near limit, sources, late loads | exceptions, changes, needs, watchlist, desk-limits, book-limits, exposure, backtest, stress (not served yet), health, table-days, activity |
| credit-officer (banking) | cockpit, wall | PFE, counterparties, near limit, at limit, no limit set, alerts, sources, late loads | exceptions, changes, needs, watchlist, exposure, margin-calls (not served yet), health, news (not served yet), table-days, activity |
| desk-head, new (banking) | cockpit, wall | desk VaR, ES, limit use, day P&L, breaches, live trades, new, amended, late loads | traders, book-limits, book-pnl, movers, blotter, exceptions, changes, needs, watchlist, backtest, health, activity |
| risk-controller, new (core) | checklist, wall | sources, late loads, loads, failed, tables behind, engines, modules, alerts | checks, exceptions, health, load-log, needs, table-days, components, activity, watchlist |
| quant (banking) | cockpit, wall | VaR, ES, breaches, day P&L, limit use, desks near limit, sources, tables behind | model-runs (not served yet), backtest, exceptions, desk-limits, book-limits, changes, table-days, needs, health, activity |
| market-data (market-data) | wall, quality | USD OIS 10Y, 2s10s, EUR/USD vol, CDS median (each with its day change), checks clean, critical, warnings, moves past 3 sigma, sources | market-moves, market-groups, market-curve, market-freshness, exceptions, needs, health, table-days, watchlist, activity |
| economist (external-data) | cockpit, wall | sources, stale, tables tracked and behind, loads, failed, late, alerts | calendar, indicators, news (none served yet: the economy module has no server part), exceptions, needs, table-days, health, watchlist, load-log, activity |
| administrator, new (core) | cockpit, wall | nodes, engines, modules, sources, failed loads, late loads, alerts, approvals waiting | nodes, components, exceptions, needs, watchlist, health, load-log, table-days, checks, activity |
| genomicist (genomics) | cockpit, wall | samples, variants, genome-wide hits, cohorts, genes followed, traits tested, ClinVar updates, tables loaded | gwas-top, clinvar, cohorts, genomics-loads, genomics-needs, exceptions, changes, needs, watchlist, health, activity |

The role to Home map is `drishti.homes.roles` (the new Homes: `desk-head`, `risk-controller` and `middle-office`, `platform-admin`); an administrator is offered every Home whose modules are on.

**The trading module's tables** (`TradingHome`, served to the trader and the desk head only, read as the person, scope = their books, or the desk for the desk head): `home_positions` (the largest positions by VaR
contribution), `home_book_pnl` (valuation and P&L by book), `home_movers` (overnight valuation moves), `home_blotter` (today's new, amended and cancelled trades), `home_traders` (the desk by trader), and the
engine `trading` (`DAY_PNL`, `MTM`, `DV01`, `TRADES`, `BOOKS`, `NEW_TODAY`, `AMENDED_TODAY`, `CANCELLED_TODAY`, the business date only). P&L, MtM and DV01 are the supplied valuations (Drishti never prices); a person
the module cannot place on books or a desk reads empty tables.

**The banking module's counts**: `DESKS`, `DESKS_NEAR` (limit use 80% or more), `DESKS_AT` (95%), `BOOKS...` on the engine `var`; `CPTY`, `CPTY_NEAR`, `CPTY_AT`, `CPTY_NOLIMIT` on `exposure`. **Market data** (`marketdata`):
the desk's four tiles with their day change (`TILE1`..`TILE4`), the data checks (`CHECKED`, `CLEAN`, `CRITICAL`, `WARNINGS`) and the moves (`MOVES`, `MOVES_3S`); tables `market_groups` (moves by asset class), `market_curve`
with its slope, `market_moves` with the move and its sigma as drawn cells. **Genomics** adds `genomics_cohorts` and the measures `COHORTS`, `GENES`, `TRAITS`, `CLINVAR_NEW`, `FEEDS`, `FEEDS_ALL`.

| Built (phase 1, 2026-12-01) | Built (phase 2, 2026-12-01) | Left |
|---|---|---|
| the template, the panel library, the platform tables and KPIs, per-row history and extras, the changes fallback, the backtest summary, the layout variant per person; risk manager, trader, operations | the other nine Homes on the template (above), `home_checks`, `home_nodes`, watchlist values, the trading module's positions, book P&L, movers, blotter and traders, banking and market-data counts, genomics cohorts; the Market and World landings retired | the tables no module serves yet: stress, margin calls, model runs, calendar, news, indicators (their panels are in the layouts and appear when served); failed sign-ins, signed-in people and disk for the administrator; P&L against VaR and the correlation movers; the economy module's server part |

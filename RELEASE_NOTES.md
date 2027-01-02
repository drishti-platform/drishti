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
# Drishti 2027.1.0, limited availability: release notes

Release date: unreleased. Build: 2.9.11.i17. Tags: `v2.9.11.i_17` and `v2027.1.0`.

Drishti 2027.1 is the s16 release hardened, under one public name. It closes access gaps, fixes what s16 carried over, and comes with
five short documents: [overview](docs/OVERVIEW.md), [install](docs/INSTALL.md), [upgrade from s16](docs/UPGRADE.md), these notes and the
[known limitations](docs/KNOWN_LIMITATIONS.md). It is for internal and partner sites.

| Product | Version | Tag |
|---|---|---|
TODO at the cut: one row per repository

## What changes for users

- **One name.** The release is Drishti 2027.1; About shows "Drishti 2027.1 (build 2.9.11.i17)".
- **Product and sample modules** are labelled: see the [overview](docs/OVERVIEW.md#product-modules-and-sample-modules).
- **Access is applied everywhere a screen is built.** In Studio, in generated screens and fragments, a person's own Sutra, expressions and
  previews are read with only the modules that person is entitled to; refusals list only names they may use. A module's pivot sources,
  including VaR, are offered only to people entitled to them.
- **Module menus name records as of the business day,** so an entry no longer opens a record dated in the future or hidden by a row rule.
- **Help:** a term link on a Knowledge page opens at its term.
- **IT operations and Retail sales** start and their Homes open.
- **Sample data** of AML and private markets is dated on business days.
- **Banking works without the three Python risk samples.** The described what-if and pre-deal need the SA-CCR sample and say how to add it;
  the pre-deal answer no longer shows an SA-CCR incremental EAD line.
<!-- rachana-riders: remove these lines if the language additions are not in this release -->
- **Rachana:** compile problems can carry the one repair that fixes them; nine fragments for operations and AI work; a prompt kit generated
  from the language; GenUI kit tools to describe a table and update a published board.

## What changes for operators

- **Production profile:** a token or session secret published in Drishti's repositories is refused. Use your own.
- **Module engine stores** now default to the module's own lake folder under the data folder, so an install that sets no `lake.root` can
  store engine results. A `[lake.<name>] root` of your own still moves them.
- **Upgrade and back-out:** [upgrade from s16](docs/UPGRADE.md).

## Known limitations

See [known limitations](docs/KNOWN_LIMITATIONS.md).

----

# Drishti 2.9.11.i16: release notes

Release date: 2027-01-02. Tag: `v2.9.11.i_16`.

*The complete applications and scheduled jobs release.* i16 gives the server one scheduler with a page to watch it, lets a generated application run long jobs, take files and send notices, opens the Banking trade, VaR, exposure and limit tables to every desk, and moves Rachana to language level 1.13.

| Product | Version | Tag |
|---|---|---|
| Drishti (this framework) | 2.9.11.i16 | `v2.9.11.i_16` |
| Drishti API | 1.4.0 | `v1.4.0` |
| Drishti AI (optional add-on) | 0.10.4 | `v0.10.4` |
| Drishti Platform Engines | 0.7.2 | `v0.7.2` |
| Drishti Math | 0.4.0 | `v0.4.0` |
| Rachana (language levels 1.10 to 1.13) | 1.13.0 | `v1.13.0` |
| Drishti Elements | 5.3.0 | `v5.3.0` |
| Drishti Lake | 0.11.4 | `v0.11.4` |
| Drishti Tools | 1.3.1 | `v1.3.1` |
| Drishti Risk | 0.7.2 | `v0.7.2` |
| Drishti Events | 0.1.0 | `v0.1.0` |
| Drishti Rūpaka | 0.16.0 | `v0.16.0` |
| Drishti Banking | 1.9.0 | `v1.9.0` |
| Drishti Genomics | 0.2.4 | `v0.2.4` |
| GenUI sample | 1.8.0 | `v1.8.0` |

## What changes for users

- **Banking: the tables are open to every desk.** The trade, cash-flow, counterparty, netting-set, VaR, exposure and limit tables declare `rows: open`. A person whose row rule limits them on one of these kinds (also the shipped `trader-<system>` roles) now sees every row, as every other reader does. Column masks still apply, and so do the VaR node limits (`drishti.var.access`, closed by default). The five `banking.trading_risk_*` tables keep their rules by desk.
- **Banking: a new module's lens appears by itself.** The risk and banking distributions list their lenses as `risk, trading, default`.
- **The official results stores are healthy on a fresh install.** They read "empty: nothing loaded yet" until the first official capture, and the capture is read at once.
- **The Knowledge home lists your modules' terms** under the framework's glossary, each linking to its page, and links your modules' pages.
- **The type-ahead says when its list is partial:** a source that could not list a kind in full is named under the list with why.
- **Admin, Jobs.** One page of everything the server does on a clock: schedule, next run, last runs, health, and Run now, Pause, Resume and Skip next. It needs GenUI on.
- **Complete applications (Rachana 1.13).** A generated application can run long jobs with progress, take file uploads, receive server notices, save many rows at once, edit line items, drag and reorder rows (also by keyboard) and link to another application. A value such as a new access token is shown once and never kept.
- **Drishti Elements 5.3:** job progress, a bulk save bar, an upload list, a rows field for line items, dragging in tables, grids, ladders and trees, and Hindi labels for all of them (preview).
- **A Home offers only what you may run,** and links to a module you do not have are closed in more places.
- **A connector that is switched off no longer marks its module degraded.**
- **Every module menu entry opens.** An entry that opens the first or the newest record picks one the record page can read, and an entry whose data is not there yet opens the module's first-use page, which says why. A record whose id holds a slash (a time zone such as `Africa/Abidjan`) opens its page.
- **A pack that does not load says why, and only it:** Admin, Installed items still opens, and the module's doors are closed with the reason.
- **Fixed:** a fixed time on the day clocks change runs once; scheduled reports and subscriptions are sent once in a cluster on one database; the write-back sheet keeps saying who it waits for; a submit that sends a password from its own form is accepted; search on a weekend or holiday date answers faster.
- **Live lookup of one quote or one name's headlines** is available but off as shipped, and for internal use only.

## What changes for operators

- **One scheduler.** Everything timed is a job you can list (`GET /api/v1/admin/jobs`), run, pause and resume; each action is audited and a pause survives a restart. Data feeds and the lake build keep their outside scheduler. Lake maintenance times missed while the server was down run once at the next start.
- **New settings** (all in `docs/admin/CONFIGURATION.md`): `drishti.jobs.*`, `drishti.uploads.*`, `drishti.notices.max-per-hour`, `drishti.lookup.*` and `drishti.genui.kernel-apps.dir`.
- **Administration as published actions.** Data loads, tokens, modules, packs, caches, members, sessions and user administration can be used by applications (GenUI on). The Admin pages work as before: an administrator changes roles, resets passwords and disables accounts directly.
- **Two new token scopes:** `jobs:admin` and `lookup:use`.
- **A worker input that is copied instead of read in place** is now said in one log line.

## What changes for developers

- The kernel API (preview) adds service actions and published reads, jobs, upload and notice contracts, `once:` on an action contract and `ScheduleTexts` (the server's one schedule parser).
- A site's own audit store must implement `AuditLog.recordAllOrThrow`.
- A module declares its own doors: no playground is inferred from a route, and two entries sharing a label are reported.
- An application folder may name pages `<name>.v<N>.sutra.yaml` and carry `brief.yaml`, `plan.yaml` and `README.md`.
- Rūpaka board triggers are checked through the kernel API.

## Known limitations

- Code panels (the GenUI code layer) are a preview and are off as shipped. The browser containment suite for generated code ships with Elements in this release, but it has not yet been run against the product in Chromium, Chrome and Firefox. Do not turn the code layer on for production sites until a release states that the suite has passed.
- The setting `drishti.genui.sandbox.harness` is for the containment suite's own test runs only: keep it off on every site.
- The packaged Rachana single-page application bundles are not attached to Rachana 1.13.0; build them from the repository if you need them.
- A GenUI check message can name an installed module that the caller is not entitled to. This is fixed in the next release.
- A signed-in person can see the names of kinds, fragments, layouts and designs of modules they are not entitled to, and read the text of those modules' Rachana fragments. No data rows are shown. Do not keep confidential text in fragments of a restricted module until the fix in the next release.
- In the climate and emissions, public finance, supply chain and workforce modules, a term link on the Knowledge page may open the page at the top instead of at the term.
- Tutorials 30, 31, 32 and 34 have fewer pictures than the other tutorials; the pictures follow in the first patch.
- The PostgreSQL and Aerospike Lake stores were not re-proven in this release.
- A whole lake on plain files cannot be configured; a lake is Delta, Iceberg, PostgreSQL or Aerospike.
- The sample modules it_operations and retail_sales do not work in this release (it_operations stops the server from starting; retail_sales opens no pages); leave them uninstalled until the next release.
- Three checks timed out under heavy load in this release's proof and passed when run alone.
- The opt-in Arrow benchmark is skipped in the second application's proof; it runs only when asked for.

## Upgrade steps from i15

1. Upgrade the framework, Rachana, Elements, Lake, Banking, Rūpaka and your modules together.
2. **Check your row rules.** People limited on Banking's trade, counterparty, netting-set, VaR, exposure or limit kinds now see every row of them. To keep a limit, give the table its rules in your own copy, in place of `rows: open`.
3. **`public_finance`:** its kind `jurisdiction` is now `pf-jurisdiction` (the lake table keeps its name). Change role entries, saved links, workspaces and bookmarks that name the old kind.
4. **Labels:** some fields shared between modules are now named the same everywhere, so headings change: "Country" and "Country Iso2" read "Country iso2", "Region" (retail sales) reads "Admin1 iso", "City Id" reads "City". Where two domains use a field for their own kinds, it now links within its own pack only.
5. Module release `it_operations` and `retail_sales` 0.1.2 read their own packaged test data.
6. Restart. The database gains two columns for notices by itself.

# Drishti 2.9.11.i15: release notes

Release date: 2027-01-01. Tag: `v2.9.11.i_15`.

*The module doors and applications release.* i15 reads every door of a module from one table, lets generated applications be kept, reviewed and shipped in a module, reads news and quotes only from the lake, and closes rule-less tables to people a row rule limits.

| Product | Version | Tag |
|---|---|---|
| Drishti (this framework) | 2.9.11.i15 | `v2.9.11.i_15` |
| Drishti API | 1.3.0 | `v1.3.0` |
| Drishti AI (optional add-on) | 0.10.3 | `v0.10.3` |
| Drishti Platform Engines | 0.7.1 | `v0.7.1` |
| Drishti Math | 0.4.0 | `v0.4.0` |
| Rachana (language levels 1.10 to 1.12) | 1.12.0 | `v1.12.0` |
| Drishti Elements | 5.1.0 | `v5.1.0` |
| Drishti Lake | 0.11.3 | `v0.11.3` |
| Drishti Tools | 1.3.1 | `v1.3.1` |
| Drishti Risk | 0.7.1 | `v0.7.1` |
| Drishti Events (first release) | 0.1.0 | `v0.1.0` |
| Drishti Rūpaka | 0.15.0 | `v0.15.0` |
| Drishti Banking | 1.8.0 | `v1.8.0` |
| Drishti Genomics | 0.2.3 | `v0.2.3` |
| Drishti GenUI sample | 1.7.0 | `v1.7.0` |

## What changes for users

- **Module Homes are offered to everyone entitled to the module.** Every door of a module (Home, View as, menu, command words, playgrounds) is read from one table, and a link to a page you may not open is drawn disabled with the reason.
- **`PLAY <MEASURE>` opens any module's playground.** The older `<MEASURE>PLAY` words stay as aliases.
- **A new Help centre front,** with Help search, `HELP <WORD>` and the product documents.
- **Generated applications.** An approved application is kept as a reviewed, versioned folder, can ship in a module, and runs its code panels in a separate sandbox that acts only as the person.
- **Search is steadier.** A search by name or ticker finds the same records on a weekend or holiday, and a source whose names cannot be read is said, not silently left out.
- **A form's rules are checked when a change is submitted,** not only when it is applied.
- **A name or a ticker outside the feed's list is "not held"** until it is added to the feed's scope.
- **Python in the browser for previews** is available and off as shipped.

## What changes for operators

- **Check your tables (a deliberate change).** A person a row rule limits now sees no rows of a table over that kind that has no rules of its own. Give the table rules, or `rows: open` if it is public reference data. Banking's tables without rules stay open to everyone else, as before.
- **The server no longer fetches news or quotes.** The `news`, `yfinance` and `us-equities-prices` connectors are gone, and `DRISHTI_NEWS_ENABLED` and `DRISHTI_YFINANCE_ENABLED` with them. Load headlines and quotes with `feed run`. `news-feed-store` is on by default and reads the lake only.
- **New reserved command words:** `HEALTH`, `LOADS`, `FEEDS`, `ALERTS`, `APPROVALS` and `MODULES`. A site pack that uses one as its own mnemonic stops loading: rename it first.
- **Readiness** waits for connectors that are starting, and a connector that stays down no longer makes the server unready. `doctor --acceptance --wait` waits for a ready server.
- **`drishti.py doors`** opens every door of every installed module.
- **Archive limits** apply to every loader input (total size, entries, size and ratio per entry, line length).
- VaR is closed by default (since Banking 1.6.0; unchanged in 1.8.0): a role with no `drishti.var.access` entry sees no node. Set `drishti.module.banking.var.access-default: all` to let such roles see every node.

## What changes for developers

- `module.yaml` may declare `acceptance:` proofs, and the conformance check "Doors open" covers every door of a module.
- Two unrelated packs may use one field name.
- Arrow answers are streamed in batches, and a cut answer is never a shorter table.
- Rachana language levels 1.10 to 1.12 (applications, element panels and code panels) and Elements 5.1.0, which has breaking changes: read its change log before you upgrade your own pages.

## Upgrade steps from i14

Check tables over row-ruled kinds, rename pack mnemonics that are now reserved words, delete your own `news.yaml`, `yfinance.yaml` and `us-equities-prices.yaml` connector files, and load news and quotes with `feed run`. VaR stays closed by default: give each role that reads it its nodes in `drishti.var.access`, or set `drishti.module.banking.var.access-default: all`.

# Drishti 2.9.11.i14: release notes

Release date: 2026-12-30. Tag: `v2.9.11.i_14`.

*The data quality and node limits release.* i14 checks data after every load, applies a person's VaR node limits inside the market-risk engine, lets Python engines read hot data in place, and moves to Drishti Elements 5.0.0.

| Product | Version | Tag |
|---|---|---|
| Drishti (this framework) | 2.9.11.i14 | `v2.9.11.i_14` |
| Drishti API | 1.2.0 | `v1.2.0` |
| Drishti AI (optional add-on) | 0.10.2 | `v0.10.2` |
| Drishti Platform Engines | 0.7.0 | `v0.7.0` |
| Drishti Math | 0.3.1 | `v0.3.1` |
| Rachana (language level 1.9) | 1.11.0 | `v1.11.0` |
| Drishti Elements | 5.0.0 | `v5.0.0` |
| Drishti Lake | 0.11.2 | `v0.11.2` |
| Drishti Tools | 1.3.1 | `v1.3.1` |
| Drishti Risk | 0.7.0 | `v0.7.0` |
| Drishti Rūpaka | 0.14.0 | `v0.14.0` |
| Drishti Banking | 1.7.0 | `v1.7.0` |
| Drishti Genomics | 0.2.2 | `v0.2.2` |
| Drishti GenUI sample | 1.6.0 | `v1.6.0` |

## What changes for users

- **Data quality.** The rules of a data contract run after each load. A failed hold rule stops official publishes of that date until a person releases it, and each failure opens an issue that closes itself when the rule passes. New Data quality and Issues pages.
- **A module's menu entry opens the module's own Home.**
- **A search of an earlier day lists that day's records.**
- **Elements 5.0.0,** with maths libraries in preview and its documents in Help.

## What changes for operators

- **Node limits are applied more strictly.** A role listed under the node grants never sees more than its entries: an entry that names no usable node now means no node.
- **`doctor --acceptance`** asks each kind as the server stores it, skips connectors that are off in the settings, and checks the platform's own state.
- **Leasing several dates** to an engine is a setting, off as shipped (`drishti.engine-lib.lease-several-dates`).
- **New permissions and settings** for data quality: `quality:run`, `quality:hold`, `quality:release`, `issues:manage` and `drishti.quality.*`. Its tables are created at start.

## What changes for developers

- The server reads Drishti API 1.2.0: an engine may name where node grants live, and is told which nodes each caller may see.
- Python engines read their inputs through one SDK reader, several dates in place, and report data quality findings.
- Sutras that use a Rachana library are written at language level 1.9.

## Upgrade steps from i13

Give each role with node grants an entry that names a usable node, then rebuild your modules and engines against Drishti API 1.2.0.

# Drishti 2.9.11.i13: release notes

Release date: 2026-12-29. Tag: `v2.9.11.i_13`.

*The Python modules and live data release.* i13 lets a module be written entirely in Python and installed as a `.dmod`, puts every followed visual of a person on one live stream, builds the dates of the VaR window before people ask (each once, also on a cluster), answers the first VaR question of a large date sooner, and closes VaR by default in Banking until a site gives each role its nodes.

| Product | Version | Tag |
|---|---|---|
| Drishti (this framework) | 2.9.11.i13 | `v2.9.11.i_13` |
| Drishti API (kernel API level 1.1) | 1.1.0 | `v1.1.0` |
| Drishti AI (optional add-on) | 0.10.1 | `v0.10.1` |
| Drishti Platform Engines | 0.6.0 | `v0.6.0` |
| Drishti Math | 0.3.0 | `v0.3.0` |
| Rachana (language level 1.8) | 1.10.1 | `v1.10.1` |
| Drishti Elements | 4.2.1 | `v4.2.1` |
| Drishti Lake | 0.11.1 | `v0.11.1` |
| Drishti Tools | 1.3.0 | `v1.3.0` |
| Drishti Risk | 0.6.0 | `v0.6.0` |
| Drishti Rūpaka | 0.13.0 | `v0.13.0` |
| Drishti Banking | 1.6.0 | `v1.6.0` |
| Drishti Genomics | 0.2.1 | `v0.2.1` |
| Drishti GenUI sample | 1.5.1 | `v1.5.1` |

## What changes for users

- **One live stream per person.** Every followed visual of every page and tab a person has open rides one stream from the server, however many visuals there are. A page of forty live visuals needs one connection; two visuals that ask the same question share one subscription; a slow browser is sent the newest answer, never a backlog. The page limit of 12 followed visuals (16 on a board) is gone. Signing out ends the person's standing queries at once.
- **VaR dates are ready before people ask.** The window of VaR dates is built each day and as soon as a date's data has loaded, each date once, whoever asks and on both VaR routes. A person who asks for a date still being built sees **Preparing** with how long it has been built, and the page asks again by itself. On a cluster each date is built by one member. Administrators see the window, date by date, in Admin, Caches, Hot memory.
- **The first VaR question of a large date is answered sooner.** On a date of one million positions the market-risk engine's own work fell from about 18 to about 8 seconds, and the scenario P&L is read on several cores (about 11 seconds with 8 decoders where one took about 24). Every figure is the same, bit for bit.
- **A VaR record that cannot be used no longer stops a date.** Both VaR routes leave out the same rows, count them and name the first with the reason; a date none of whose rows can be used is refused as before. The figures of the shipped sample are unchanged.
- **Masked names are masked everywhere.** A chart category the reader may not see reads "Restricted (...)", as tables and exports do; the FRTB-SA parts and sums and a replayed FRTB recipe no longer show a masked value or the maker's figures; *Preview as a role* in the model designer is refused for a person who may not read masked values.
- **Fixed:** a chart in date order drills from year to quarter; a slow live answer is no longer cancelled by the next live tick; a bar thinner than a pixel can be clicked.
- **Rūpaka:** a report page follows every live visual it has, and inserting a fragment of a higher language level raises the report's level in the same step.

## What changes for operators

- **What to check after upgrading: VaR is closed by default (Banking 1.6.0).** A role that opens VaR and has no entry in `drishti.var.access` now sees no node, on every page, route, file, live view, Ask and official record, and is told why in words. The server logs one warning naming each such role at start and Admin, Health lists them. Before upgrading give each role its nodes (`drishti.var.access.<role>[MGMT~BANK]=positions` for a role that sees the whole bank), or, for a demo or a site that wants the earlier behaviour, set `drishti.module.banking.var.access-default: all` (`DRISHTI_VAR_UNLISTED_ROLES=all`).
- **What to check: exposure what-if and the pre-deal check need the `sa_ccr_py` module.** Banking no longer holds the SA-CCR table: with the module on, the add-on what-if and the pre-deal proxy give the same figures as before, to the bit; without it they answer 503 in words that name the module. Install it with `module install` and leave it on for the roles that use exposure.
- **Python modules are installed as `.dmod`.** A module with Python engines and no Java runs from its `.dmod` with no JDK tools on the machine; a module folder runs Python engines on a single developer node only, and on a cluster they are blocked in words. The module needs this server (kernel API level 1.1); the server before it refuses the package by name. Modules packed earlier with an engine JAR load as before, and both kinds can be on together.
- **One engine id shipped by two modules is blocked, naming both** (`ENG-1006`): check Admin, Engines after upgrading if two of your modules ship an engine with the same id.
- **`drishti.py production profile --site <folder>`** pins every installed engine (JARs and Python engines) with version and SHA-384, copies each kit certificate where the server looks, checks the result as the server does and lists each engine that would be blocked (exit 1); at start the server logs one error line for each blocked engine.
- **A cluster builds each VaR date once.** The warm-up waits until the node has joined Drishti\*net and its list of members has stayed the same for `drishti.hot.warmup.cluster-settle` (10s); `drishti.hot.warmup.threads` limits parallel warm-up builds, and a date whose build failed is tried again after `drishti.hot.warmup.retry-after` (1h). On a laptop the window is no longer built ahead unless `drishti.module.banking.var.build-ahead` is `on`.
- **New settings:** `drishti.engine-lib.read-decoders`, `drishti.hot.warmup.cluster-settle`, `drishti.hot.warmup.threads`, `drishti.hot.warmup.retry-after`, `drishti.module.banking.var.access-default`, `drishti.module.banking.var.build-ahead`, `drishti.module.banking.var.build-wait-seconds`; `drishti.model.mq.max-subscriptions-per-user` now defaults to 100. Every one is in `docs/admin/CONFIGURATION.md`.

## What changes for developers

- **Drishti API 1.1.0 (kernel API level 1.1):** a module names each Python engine in `module.yaml` (`engines: {python: [{id, entry}]}`) with its descriptor and settings; no pom, no Maven step, no JAR. `module kit <folder or .dmod>` runs the engine kit on it and writes a certificate per engine. The module's parent pom of an application is the API 1.1.0 one: rebuild Genomics and your own applications against it.
- The published HTTP surface lists `POST /api/v1/bi/mq/stream/{stream}` and `GET /api/v1/admin/hot/window` (preview).
- A builder of hot files hears when the node's warm-up starts, so work done once per cluster at start runs on one member.

## Known issues

- The first answer of a one-million-position VaR date can take more than 15 seconds on a loaded machine; the figure is the same.

## Upgrade steps from i12

Rebuild and reinstall every module (the kernel API level is 1.1). Give each role that reads VaR its nodes or set the access default (see above), install `sa_ccr_py` if you use exposure what-if or the pre-deal check, run `drishti.py production profile` again on a production site so each engine of the new modules is pinned, and start the cluster.

# Drishti 2.9.11.i11.3: release notes

Release date: 2026-12-17. Tag: `v2.9.11.i_11.3`. A patch of i11.2: **ISDA SIMM is removed from the platform** (owner decision). The framework keeps no SIMM trace: the demo lake loses `collateral.simm` and `collateral.simm-parameters` and the risk factor's two SIMM promoted columns, the Iceberg example loses its `simm` table, and the customer decks no longer mention SIMM. No figure changes (VaR 167,372,692, ES 210,131,972 on the demo lake). The error code DRS-5333 is retired (never raised; no Drishti API release in this patch). Banking 1.4.0 requires this framework or later; Drishti Risk 0.4.0 goes with it.

| Product | Version | Tag |
|---|---|---|
| Drishti (this framework) | 2.9.11.i11.3 | `v2.9.11.i_11.3` |
| Drishti Risk | 0.4.0 | `v0.4.0` |
| Drishti Banking | 1.4.0 | `v1.4.0` |
| Drishti Elements | 5.0.0 | `v5.0.0` |
| Drishti Rūpaka | 0.11.0 | `v0.11.0` |

Elements 4.1.1 (four comment and fixture texts) is tagged but not re-vendored here; the framework keeps vendoring 4.1.0.

# Drishti 2.9.11.i11: release notes

Release date: 2026-12-15. Tag: `v2.9.11.i_11`.

*The compute and frames release.* i11 gives Python a place in packs, gives every table a way to be shaped before it is read, follows live data from SAJHA's streaming tools, and makes the engines' large builds queue, stream and keep their results on disk. Drishti Math becomes the one home of the platform's number crunching, and Rūpaka's authored folders get their final names.

| Product | Version | Tag |
|---|---|---|
| Drishti (this framework) | 2.9.11.i11 | `v2.9.11.i_11` |
| Drishti API | 0.11.0 | `v0.11.0` |
| Drishti AI (optional add-on) | 0.9.1 | `v0.9.1` |
| Drishti Platform Engines | 0.4.0 | `v0.4.0` |
| Drishti Math | 0.2.0 | `v0.2.0` |
| Rachana (language level 1.8) | 1.9.0 | `v1.9.0` |
| Drishti Elements | 5.0.0 | `v5.0.0` |
| Drishti Lake | 0.10.0 | `v0.10.0` |
| Drishti Tools | 1.2.0 | `v1.2.0` |
| Drishti Risk | 0.3.0 | `v0.3.0` |
| Drishti Rūpaka | 0.11.0 | `v0.11.0` |
| Drishti Banking | 1.3.0 | `v1.3.0` |

## What changes for users

- **Python functions in a pack.** A pack declares functions under `python:`; they run in sandboxed workers and join one catalogue with the engines' own functions, callable from a Sutra as `call('<pack>/<name>@<version>', {...})`. Admin, Compute, Functions lists each with its state, calls, failures and p95; a function that fails three times in a row is switched off with its reason until an administrator switches it on again. A function's own `memory:` limit is enforced. Tutorial 29.
- **Frames and table steps.** A frame is a table you shape (filter, group, join, sort, roll) before anything reads it. Every table accepts a frame plan in a query and answers as the caller: masks and row rules apply. The frame engine runs on the Java engine or on Polars, with equal answers; Sutras of language level 1.8 write the plan as `steps:`. Tutorial 30.
- **Live tables from MCP streaming tools.** A live table declared with `snapshot: mcp:<feed>` and `stream: mcp:<feed>` is followed from a SAJHA streaming tool; Admin, Health shows each feed's state. Tutorial 32.
- **Kept builds and the build queue.** All engines' builds of kept images wait in one queue per host (`ENG-5025` while a page waits for a slot), stream their rows to a scratch file instead of holding them on the heap, and share one disk-honest cap. Admin, Health shows the `engine-images` figure. Tutorial 31.
- **Drishti Math access.** Eighteen statistics functions (`t_test`, `f_test`, `z_test` and others) are available to Sutras, each one call into Drishti Math.
- **The top bar never cuts the brand.** The tool icons give way first (a More menu shows each moved tool's name), then the brand shows its short name.
- **Table references.** Pickers and the notebook write `table:<name>`; stored reports, notebooks and alerts that say `dataset:<name>` are still read.

## What changes for operators

- **Breaking: one Python worker package, `drishti_engine_python`.** The framework's `drishti_compute` package is gone; the framework and the engine host start the same package from Platform Engines 0.4.0 (`engines-python`, its `worker` classifier jar). A pool entry in `compute.yaml` or a module manifest that names `drishti_compute.X:Y` is switched off, in words naming the replacement `drishti_engine_python.X:Y`; the server still starts. Site engines change one import line: `from drishti_engine_python import ComputeError, Engine, Result, register_cache`. **pyarrow is required** in the worker's interpreter (a bare Windows interpreter needs it installed; without it the server starts and the pool says why); `Inputs.table()` returns a `pyarrow.Table` and result tables must be `pyarrow` tables. Answers, refusals and limits are as in i10b. The compute memory limit now counts resident private memory of a request, so a limit is looser than before.
- **Breaking: one BLAS seam.** The framework's own linear-algebra classes are deleted; Drishti Math serves them (exact pin `drishti.math.version`). Settings keep their names; `drishti.native.blas.canary-interval` is read in whole hours. Figures do not change.
- **Rūpaka's settings are `drishti.rupaka.*`.** `drishti.bi.ai.*` and `drishti.bi.report.*` become `drishti.rupaka.ai.*` and `drishti.rupaka.report.*`; an old name is refused at start with the new one in the message, and `drishti.py settings rename` moves a settings file. The console test stacks' variables are `DRISHTI_RUPAKA_*`.
- **Folder names.** No file or folder is called `bi`: a module's authored items are in `rupaka/` and its tables in `tables/`; the finance example pack's rate-index mnemonic `IDX` is `RIX` (`IDX` remains the index-membership command of the us-equities pack).
- **Stores.** Aerospike and PostgreSQL are Drishti Lake stores (`plugin: aerospike`, `plugin: postgres`) loaded by the one Lake loader; the old record-per-entity layout and its loader are retired.
- **New settings.** `drishti.engine-lib.builds.*` (the build queue), `compute.frames.*` (the frame engine), the `streams:` mapping of an MCP server file, `drishti.packs.extra-dirs` for example packs. Every one is in `docs/admin/CONFIGURATION.md`.
- A function decision without a reason is refused as `409 DRS-9202`, like the approval decisions.

## What changes for developers

- **Engine API 0.11.0 (Drishti API):** `context.frames()` runs a frame plan over a table or an Arrow mapped input and answers a result read in place; engines build kept images with scratch rows under the host's disk guard; Drishti Math is the engines' fourth family library.
- Pack functions read host files in place and answer through a mapped result.
- `drishti.py gate static` runs the drill's static gate in a lane; `tools/gates.yaml` lists the repository's gates.
- Applications may name Drishti Quant (Risk's `risk-quant`) for finance formulas; the kernel names none.

## Known issues

- **`sum_once` / `avg_once` over a field that is not constant within its parent.** The answers are unreliable: the paths differ, and the in-memory result depends on the row order. Data where the field is constant within its parent gives correct answers. Fixed in the next release.

## Upgrade steps from i10b

Rebuild and reinstall every module (a module built on i10b does not load on i11). Run `drishti.py settings rename` on your settings files for the `drishti.rupaka.*` names, change any `drishti_compute.X:Y` engine in a site `compute.yaml` or manifest to `drishti_engine_python.X:Y`, install pyarrow in the worker's interpreter, and reload any Aerospike example data through the Lake loader. The release gate proves the upgrade on a copy of an i10b install.

# Drishti 2.9.11.i10b: release notes

Release date: 2026-12-12. Tag: `v2.9.11.i_10b`.

*The function release.* i10a moved things; i10b adds what people use. the Studio canvas draws through Rachana's one painter (the Sutra painter; a report page keeps the 0.9.0 painter unless a setting asks for the Sutra painter, a preview), Rachana 1.8.0 (language level 1.7) and Elements 4.0.1 (the fine libraries; the nine old library names are gone) ship together,
users bring their own data (declared tables over files under a source root, personal and shared tables, the Add data drawer, Bring your data guides for every kind), the Simple themes join the console, and Drishti Risk 0.2.6 adds the smoothed tail rule of VaR.
The figures are held: Drishti Banking on this release answers VaR 99% 167,372,692 and expected shortfall 97.5% 210,131,972 on the stack's data. API 1.0.0 follows the i11a breaking release; Drishti API 0.10.0 is pre-1.0.

| Product | Version | Tag |
|---|---|---|
| Drishti (this framework) | 2.9.11.i10b | `v2.9.11.i_10b` |
| Drishti API (module API, engine API and kit, HTTP spec, Python SDK; engine API contract 0.1.3) | 0.10.0 | `v0.10.0` |
| Drishti AI (optional add-on) | 0.9.0 | `v0.9.0` |
| Drishti Platform Engines | 0.3.0 | `v0.3.0` |
| Rachana (language level 1.7) | 1.8.0 | `v1.8.0` |
| Drishti Elements | 5.0.0 | `v5.0.0` |
| Drishti Lake | 0.9.6 | `v0.9.6` |
| Drishti Tools | 1.2.0 | `v1.2.0` |
| GenUI sample | 1.3.0 | `v1.3.0` |
| Drishti Rūpaka (the `rupaka` module) | 0.10.0 | `v0.10.0` |
| Drishti Banking (requires Drishti Risk 0.2.6 and Rūpaka 0.9 or later) | 1.2.0 | `v1.2.0` |
| Drishti Risk | 0.2.6 | `v0.2.6` |
| Drishti Genomics | 0.1.3 | `v0.1.3` |

The index repository's `COMPATIBILITY.md` row `i10b` lists the same tags.

## What changes for users

- **Reports and the Studio canvas.** The report page draws as in 0.9.0 (`drishti.bi.report.painter` is `old`, the default): data labels and smooth lines, field parameters, the card of a mark, the star menu and the sheet on a phone. The Studio canvas and `/sutra/ask` draw through the Sutra painter, which adds the matrix cell words and the TEXT view as a markdown panel; a histogram there is selected by click and shift-click (it has no drag brush). The Sutra painter on a report page is a preview behind `drishti.bi.report.painter: sutra`; the conditions for making it the page's painter are listed next to the key in [CONFIGURATION.md](docs/admin/CONFIGURATION.md).
- **Your own data.** Files under a source root (an unmanaged lake, `managed: false`) can be declared as tables, shared or personal (`personal:<name>`); the Add data drawer and My data say what a person owns; a role may hold `sources:declare:<root>`; uploading needs `sources:upload`. The Bring your data guides, one for each kind of each pack, have a landing page per pack and an index.
- **The Simple and Simple dark themes** (twelve themes in all); Elements owns the theme menu; the phone top bar is one slim row.
- **The live grid shows the server's stale mark** itself; the Rows view offers "Is in a list" and "Is not in a list".
- **A load without a lake goes to the lake its kind's connector reads** when the kind has one enabled connector (a behaviour change; Lake 0.9.6).
- **A model query with `top` and `having`** ranks the top N among the groups that pass `having` (before, `top` picked first and `having` filtered after).
- **First and last by an order column** (`first(x by o)`, `last(x by o)`) in the Analytics engine (Drishti Platform Engines 0.3.0).

## What changes for operators

- **A fresh install answers for the newest date the data holds.** With no business date configured (`DRISHTI_BUSINESS_TODAY`, `drishti.business-date.today`), the default business date is the newest date any source holds, never later than the clock's today. Set the variable to pin another date; it always wins. A date with no VaR data names the dates the lake holds.
- **Old cluster file key.** A lake entry that says `systems:` is refused with a message naming `kinds:`.
- **A console distribution given as a file path** stops the console at start with a message; give the file to the server.
- **One launch order for every launcher setting: command line, then environment, then settings file, then default.** It holds for the ports (`DRISHTI_PORT`, `DRISHTI_CONSOLE_PORT`), the console host, the data, modules and home roots (`DRISHTI_DATA_DIR`, `DRISHTI_MODULES_HOME`, `DRISHTI_HOME`) and a cluster's host and ports (`--host`, `--port NODE=PORT`, `--console-port [NAME=]PORT`, then `DRISHTI_STACK_HOST`, `DRISHTI_STACK_PORT_<NODE>`, `DRISHTI_STACK_CONSOLE_PORT[_<NAME>]`, then the cluster file). An exported variable now beats the settings file (before, the file won), so check `env | grep '^DRISHTI_'` before the first start. A node's net files hold placeholders resolved at every start; a literal port that differs from the one in force is refused in words. A cluster's nodes read the modules folder the launcher copies for them (`<data>/stack/modules`).
- **The console and a JVM started by hand still read the roots file-first.** The console's own settings let the settings file beat the root variables (`DRISHTI_HOME`, `DRISHTI_DATA_DIR`, etc.), and so does a server started without the launcher; the launcher and the command-line tools take the variable first. Keep one folder in the file and none exported.

## What changes for developers

- **Drishti API 0.10.0** (pre-1.0; API 1.0.0 follows i11a): `TableScope` and `Freshness.staleSince` in the kernel API; the SQL form of an aggregate function moves to the preview interface `SqlAggFunction` (a plug-in jar built on 0.9.0 with a SQL form must be rebuilt).
- **Elements 4.0.1**: the nine old library names are removed; a page names the fine libraries (`tools/elements/migrate.py`). **Rachana 1.8.0**: language level 1.7.
- **An application is a module** on an exact framework revision (`-Drevision=2.9.11.i10b` in its `.mvn/maven.config`); the framework names no application.
- `tools/api_docs.py check-java` tells a Javadoc outside the repository by its whole path (it no longer crashes), whether or not the Javadoc was built first; the console boundary guard skips the generated root `sdk/` folder.

## Known issues

- **Load-sensitive tools tests.** A handful of the Python tools tests that start a JVM fail on a loaded machine and pass alone; run them one at a time.
- **The Rūpaka standalone host is not in i10b.** Rūpaka 0.10.0 is the `rupaka` module on a framework (and Banking requires it).
- **Twelve framework mechanisms are covered only through Banking** (the list is in the Banking repository's `tests/DECISIONS.tsv`).
- **The Analytics engine is off by default until it is measured** at scale.
- **`python3 tools/testdata/make_testdata.py --check` fails on a framework-only checkout** (it reads a file of Banking).
- **Polars tests.** The tests that need Polars are skipped when the test interpreter has none.
- **Drishti Risk 0.2.6:** when two requests for different currencies need a book at the same moment and the 256 MB market-risk budget is full, the second is refused with HTTP 503 (`DRS-1022`); retry.

## Upgrade steps from i10a

1. Back up the data folder, stop the server, put the new release beside the old, start it on the same data folder. No migration step is run.
2. Build or install the products in this order: Tools, Rachana, Lake, Drishti API, Drishti AI, Drishti Platform Engines, then this framework (the index repository's `build_all.py` and `clone_all.py --release i10b` do it from the tags).
3. Rebuild and install the modules (Rūpaka 0.10.0, Banking 1.2.0, Genomics 0.1.3) with `tools/app.py`: a package of i10a does not load on i10b (the revision is stamped).
4. Before the first start, run `env | grep '^DRISHTI_'` in the shell that starts the server: an exported root, port or host variable now beats the settings file, and an old `export` or `setx` takes effect. Unset any you do not mean. On a cluster, remove the previous release's module packages from every folder in `drishti.modules.home` (two versions of one module are not told apart).
5. Plug-ins built on Drishti API 0.9.0 with an aggregate function's SQL form: implement `SqlAggFunction` and rebuild against 0.10.0.

# Drishti 2.9.11.i10a: release notes

Release date: 2026-12-11. Tag: `v2.9.11.i_10a`.

*The structure release.* i10a changes where things live, not what the answers are. The extension API, Drishti AI, the platform engines and Rūpaka (BI and GenBI) are products
with their own repositories and versions; the server is carved into capability jars; every product's Maven coordinates are `com.ash.drishtiplatform.<product>`. The figures are
held: Drishti Banking on this release answers VaR 99% 167,372,692 and expected shortfall 97.5% 210,131,972 on the stack's data, on one node and on three, as on i9f.
i10a is a pre-1.0 line for the new products (Drishti API, Drishti AI and Rūpaka 0.9.0); API 1.0.0 is the final i10 release.

| Product | Version | Tag |
|---|---|---|
| Drishti (this framework) | 2.9.11.i10a | `v2.9.11.i_10a` |
| Drishti API (module API, engine API and kit, HTTP spec, Python SDK; engine API contract 0.1.3) | 0.9.0 | `v0.9.0` |
| Drishti AI (optional add-on) | 0.9.0 | `v0.9.0` |
| Drishti Platform Engines | 0.2.0 | `v0.2.0` |
| Rachana (language level 1.6) | 1.7.0 | `v1.7.0` |
| Drishti Elements | 5.0.0 | `v5.0.0` |
| Drishti Lake | 0.9.5 (only the coordinates change: the group id rename of wave 0) | `v0.9.5` |
| Drishti Tools | 1.2.0 | `v1.2.0` |
| GenUI sample | 1.2.2 | `v1.2.2` |
| Drishti Rūpaka (the `rupaka` module) | 0.9.0 | `v0.9.0` |
| Drishti Banking (requires Drishti Risk 0.2.5 and Rūpaka 0.9) | 1.1.0 | `v1.1.0` |
| Drishti Risk | 0.2.5 | `v0.2.5` |
| Drishti Genomics | 0.1.2 | `v0.1.2` |

The index repository's `COMPATIBILITY.md` row `i10a` lists the same tags.

## What changes for users

- **A click on an entity id opens its full page at once.** In a records grid the id is a real link (a click, Ctrl/Cmd-click and middle click); the record panel is the quick card of the same link
  (hover, keyboard focus or a long press on a phone). Drishti Elements 3.8.1.
- **The command line's type-ahead is never empty while a source is warming** (`drishti.commands.suggest-grace`, 400 ms), and the drop-down is never narrower than its ids.
- **A module that is off answers in words** (`404 DRS-1025`, "the <id> module is off on this site: ask an administrator to turn it on") instead of a bare 404.
- **Without Rūpaka the console shows no report page** (catalogue, workspace, runs, designer, environments) and meets no 404; the platform's pages (Models, Datasets, Tables, Notebook, Data prep, Pivot) stay.
  BI and GenBI are the `rupaka` module (Rūpaka 0.9.0); Banking requires it.

## What changes for operators

- **The server is carved.** `kernel/drishti-server` keeps the doors and wiring; its capabilities are jars under `capabilities/drishti-cap-<name>` (entitlements, cluster, collab, links, lake-access, module-host,
  rachana-host, model, live-tables, analytics-items, pivot, genui and others), assembled by the thin `packaging/drishti-app`. Package names and settings are unchanged. `drishti-cap-bi` is `drishti-cap-analytics-items`.
- **Drishti AI is an optional jar** (`drishti-ai` 0.9.0): the server's executable jar carries it unless built with `-Ddrishti.ai.skip=true`; without it AI answers `DRS-4019` ("AI is not configured") and nothing else changes.
- **Engines.** `lib/engines` holds three engine JARs (capacity, indicators, python); the pivot engine is the Analytics engine (`engine-analytics`, id `analytics`) of Drishti Platform Engines 0.2.0, read from the server's class path.
  The retired `query` engine is gone and `drishti-bicompute` is deleted. The platform engines repository is `drishti-platform-engines` (it was `drishti-engines`); a mirror folder keeps its old name until you re-clone.
- **A cluster node's `lake: demo`** is the data folder's own demo lake, shared by every node that names it. An application's cluster file (Banking's `deploy/stack/banking-stack.yaml`) uses it.
- **A module install merges into the site's distribution** (`tools/distmerge.py`), never replacing the base set; Banking's and Rūpaka's `tools/app.py install` call it.
- **New settings**: `drishti.commands.suggest-grace`. Coordinates, not settings, changed: every product's Maven group id now starts with `com.ash.drishtiplatform` (for example `com.ash.drishtiplatform.lake`) (a build that names the old ones stops with the artefact it cannot find).
- **Windows**: `docs/WINDOWS_DEPLOYMENT.md` (and PDF) is the numbered, PowerShell-only walkthrough with no `.exe`; each application has its own (Banking 1.1.0, Rūpaka 0.9.0, Genomics 0.1.2, GenUI sample 1.2.2). The files it unpacks are
  the release assets of the platform release (the index repository's `make_bundle.py` makes them): `drishti-platform-i10a-source.zip` (the framework), `drishti-banking-1.1.0-source.zip`, `drishti-rupaka-0.9.0-source.zip`,
  `drishti-genomics-0.1.2-source.zip`, and `drishti-platform-i10a-wheels-windows-x64-py313.zip` (the offline wheel pack for Python 3.13 on Windows x64), with `SHA256SUMS.txt`.

## What changes for developers

- **The extension API is `drishti-api`** (one repository: kernel API, plugin API and kit, analytics API, engine API and TCK, Module SDK parent and archetype, HTTP spec, Python SDK); artefacts `drishti-plugin-api`, `drishti-kernel-api`, `drishti-analytics-api`, `drishti-plugin-kit`, `drishti-api-bom`. 0.9.0 is pre-1.0:
  names may still move before 1.0.0.
- **The plugin API is the contract only**; its helpers are in `kernel/drishti-common`, and the helpers a plugin author may use are in `drishti-plugin-kit` (outside the 1.0 promise).
- **`drishti-analytics-api`** holds the pivot and model-query types the kernel API used to carry (`api.analytics`).
- **An application is a module** on an exact framework revision (`-Drevision=2.9.11.i10a` in its `.mvn/maven.config`); the framework names no application.

## Known issues

- **Load-sensitive tools tests.** A handful of the Python tools tests that start a JVM (the one-command tests, pack make, the Iceberg load) fail on a loaded machine and pass alone; run them one at a time.
- **The Rūpaka standalone host is not in i10a.** Rūpaka 0.9.0 is the `rupaka` module on a framework (and Banking requires it); the application that hosts Rūpaka by itself on files, JDBC and REST comes later.
- **Twelve framework mechanisms are covered only through Banking.** Their tests need form-bearing, trading data and run against Banking's packaged server (`tests/framework-bound` copies are in the Banking repository's `tests/DECISIONS.tsv`); a framework-only checkout does not run them until a neutral form-bearing pack exists.
- **The Analytics engine is off by default until it is measured** at scale. The pivot path already uses it in process (its answers are proven equal to i9f's on the goldens and ~2,100 renders); only the engine door (`Engine.run`, `config/engines/analytics.yaml`) is off.
- **The cluster Net tests are parked for Drill B** (the release drill of the final i10): the cluster leg of Drill A (three nodes, forwarding, scatter) passed; the automated Net suite is not run for i10a.
- **`python3 tools/testdata/make_testdata.py --check` fails on a framework-only checkout** (it reads a file of Banking); `Delta`'s `DeltaSourcePlugin.start` logs a non-fatal NPE (`SourceContext.settings()` null, retried) that predates i10.
- **The Rūpaka-off admin snapshot goldens are skipped.** The admin snapshot goldens include the BI settings item, so with the `rupaka` module off they have nothing to compare; recording an off-set is open. The Rūpaka-off answers themselves (`DRS-1025`, pivots, model queries) were proven on the release build.
- **The extension API's Javadoc check does not pass yet.** `python3 tools/api_docs.py check-java` needs the Javadoc of `drishti-api` (`DRISHTI_API_HOME`), and the `drishti-api` repository has no `api-docs` profile of its own (the profile is the framework's). Built with that profile, Javadoc stops on four `{@link}` references to types that now live in the framework (`ColumnScans`, `BrokerWaiting`, `HealthCalls`; in `SourcePlugin`, `HistoryReads`, `Lifecycle`), and the check then names two packages without a description (`com.ash.drishtiplatform.api.extension`, `...api.text`). No public member is otherwise uncommented. The fix is open for the next API release; without `DRISHTI_API_HOME` the check stops with an error instead of a message.
- **Drishti Risk 0.2.5:** when two requests for different currencies need a book at the same moment and the 256 MB market-risk budget is full, the second is refused with HTTP 503 (`DRS-1022`); retry.

## Upgrade steps from i9f

1. Back up the data folder, stop the server, put the new release beside the old, start it on the same data folder. No migration step is run.
2. Read the [Deployment and QA guide](docs/DEPLOYMENT_AND_QA_GUIDE.md) section 4.1 (starting from a clean state) and, on Windows, [WINDOWS_DEPLOYMENT.md](docs/WINDOWS_DEPLOYMENT.md).
3. Build or install the products in this order: Tools, Rachana, Lake, Drishti API, Drishti AI, Drishti Platform Engines, then this framework (the index repository's `build_all.py` and `clone_all.py --release i10a` do it from the tags; `clone_all.py --mirror` updates the whole folder).
4. **Engines.** Re-clone `drishti-platform-engines` (the repository was renamed; GitHub redirects the old address). Put `DRISHTI_API_HOME`, `DRISHTI_AI_HOME` and `DRISHTI_ENGINES_HOME` where the guide's variable table says.
5. **Rūpaka.** If your site used the BI pages, install the `rupaka` module (`python3 tools/app.py install` of the Drishti Rūpaka repository, or Banking's, which installs it): without it the report pages are not offered.
6. **Applications.** Rebuild Banking 1.1.0 or Genomics 0.1.2 on this revision (the revision is the line `-Drevision=` of their `.mvn/maven.config`); an application built on i9f does not load on i10a.
7. Check Admin -> Modules (every node booted the same modules, nothing refused) and `python3 tools/drishti.py doctor`.

# Drishti 2.9.11.i9f: release notes

<!-- Release lead: the COMPATIBILITY row (below) goes into the index repository's platform.yaml, with the real tags.
  COMPATIBILITY row, draft (platform.yaml `releases:`; COMPATIBILITY.md is generated from it by make_compatibility.py):
    i9f:
      status: pending            # released + date at the tag
      note: "Drishti i9f: the module model (add and remove on a running server, entitlement, per-person activation, underscore ids); Rachana 1.6.1, Elements 3.8.0; Lake 0.9.4, Drishti Engine 0.1.3 unchanged"
      tools: v1.1.0-ide3
      rachana: v1.6.1
      lake: v0.9.4
      elements: v3.8.0         
      engine: v0.1.3
      drishti: v2.9.11.i_9f
      genui: v1.2.1
-->

Release date: 2026-12-09. Tag: `v2.9.11.i_9f`.

*The module model.* A module is added to and removed from a running single server with one command or one click, a role is granted or denied it in one place, and each person decides
which of the modules they may use are in their own Drishti. Module ids are now underscore ids (`market_data`), and an installation that ran the hyphen ids keeps its data.

Pins of this release: Rachana 1.6.1 (language level 1.4), Drishti Elements 3.8.0, Lake 0.9.4,
Drishti Engine 0.1.3 (engine API 0.1.3), Drishti Engines 0.1.0, Tools 1.1.0, GenUI sample 1.2.1. Applications built on this release: Drishti Genomics and Drishti Banking 1.0.0.

## What changes for users

- **My modules.** Every module your roles are entitled to is a card under its family. The module switcher in the top bar and `MODULE <id> ON|OFF` put a module in or out of your own
  Drishti: menus, type-ahead, search, Home and Help's index list what is in. Nothing you switch off breaks a saved dashboard, a typed word or a shared link of a module you may open.
  A module the application requires is always on. [USER_GUIDE.md](docs/guides/USER_GUIDE.md).
- **A module that is not yours** says *<id> is not available to you: ask your administrator* and nothing about whether it exists; one that is yours but not active opens My modules with an Activate bar.
- **Admin → Modules** has four tabs (Installed, Available, Access, Activity). Available lists the packages the module folders hold beyond the installed set, each with Add; the Installed
  tab has Remove; Access grants and denies roles. `/admin/modules/setup` is the first-run page of an installation with no module.
- **The BI catalogue** has a Module filter (hidden while one module contributes), and lists nothing of a module you may not open.
- **The pivot workbench has a Rows view** on the server row model: the source's rows grouped by the Rows well, paged from the server ([CHANGELOG.md](CHANGELOG.md), PIVOT.md).
- **A distribution's lens** shows the distribution's Domains menu name, and a module's Help pages that need an engine are greyed for an administrator and left out for others while the engine runs nowhere.
- **Drishti Finance** shows none of the words an application plugin of a console would add (`commands: plugin-words: off`), without naming them.
- **Embedded views** go live: any library or part of the Elements tree is served under `/embed/v2/elements/`.

## What changes for operators

- **Add and remove a module on a single server, with no restart**: `python3 tools/drishti.py module add <id|/abs/path/<id>-<version>.dmod> --reason "…" [--entitle admins|everyone|role,role]`,
  `module remove <id> --reason "…"`, `module status`, `module list --available`, or Admin → Modules. The permission `modules:install` (every administrator holds it unless you narrow it) and a reason
  are required; on a production installation (`drishti.profile: production`, or `drishti.modules.four-eyes: on`) a second administrator approves in the Approvals inbox (kind `module`).
  A module added to a running server is for administrators only until you grant roles. [ADMIN_GUIDE.md section 22.4](docs/guides/ADMIN_GUIDE.md#224-adding-and-removing-a-module).
- **A cluster does not take a run-time add or remove.** The server answers `409 DRS-1033` and changes nothing; put the same file in every node's modules folder and restart the nodes one at a
  time ([CLUSTER_GUIDE.md section 1.10](docs/guides/CLUSTER_GUIDE.md#110-installing-a-module-on-a-cluster)). `start cluster --app <name>` is refused in words.
- **Who may use a module**: grant and deny roles in Admin → Modules → Access or with `POST /api/v1/admin/modules`; a module with no role row follows `drishti.modules.entitlement.default`
  (`open`, or `closed` for administrators only). Activation: `drishti.modules.<id>.activation` (`always|on|off`), `drishti.modules.activation.default` and `drishti.modules.user-activation`.
  [ADMIN_GUIDE.md sections 22.2 and 22.3](docs/guides/ADMIN_GUIDE.md#222-who-may-use-a-module-grant-deny-the-default).
- **New settings**: `drishti.modules.added`, `drishti.modules.notify-seconds`, `drishti.modules.unload.grace-seconds`, `drishti.modules.unload.cancel-seconds`, `drishti.modules.four-eyes`,
  `drishti.modules.entitlement.default`, `drishti.modules.activation.default`, `drishti.modules.user-activation`, `drishti.links.kinds.<kind>`; `drishti.modules.home` and `drishti.engine-lib.path`
  take lists of folders. The list is [CONFIGURATION.md](docs/admin/CONFIGURATION.md).
- **A module that needs libraries the node's Python must have** (`python.host-requires`) is refused on a node that lacks them, with the exact `pip install` command printed and never run;
  `python3 tools/drishti.py doctor` shows the same row. Nothing is installed for you.
- **A scheduled refresh of a module's computed kinds** (`feeds.refresh` in the module's manifest) shows in Admin → Data feeds beside the pulled feeds; on a cluster one node runs each fire.
- **`--app <name>`** layers the settings: `base.ini`, `<app>.ini` and `secrets.ini` from the folder `DRISHTI_ENVS` names; an application writes only its own file.
- **Test and drill tooling** (for the people who run them): free ports for the cluster tests, hard time limits per Python and Java test, a drill pre-flight that refuses foreign JVMs and held slots.

## What changes for developers

- **Manifest**: `feeds.refresh` (`schedule {at, days}`, `kinds`, `enabled`), `landing`, `family`, `standalone`, `language`, `python.host-requires`, `python.pool.threads`, and the file form of `functions`;
  `required` is the application's key, never the module's (V1 refuses it in `module.yaml`). Conformance is C1 to C18 (new: C16 *Leaves nothing behind*, C17 *Landing resolves*, C18 *Feed refresh resolves*).
  [KERNEL_AND_MODULES.md section 3.3](docs/architecture/KERNEL_AND_MODULES.md#33-the-manifest-moduleyaml), [DEVELOPER_GUIDE.md section 1.6f](docs/guides/DEVELOPER_GUIDE.md#16f-authoring-a-module-ids-manifest-keys-who-may-use-it).
- **Module ids** are `[a-z0-9][a-z0-9_]{0,63}` with at least one letter; the SDK archetype refuses an `artifactId` that is not an id, so name a hyphenated project with underscores.
- **Format 2 console plugins** declare aliases, query parameters and hooks; a module registers unbuilt work with `under-construction:` and carries its own `knowledge:` and `contextual:` help maps.
- **Elements** is vendored at `vendor/drishti-elements/<version>/` (it moved out of the console's folder).
- **Module layout**: `examples/` is part of a module's packed content; a module's Help page may carry `engine:`; `GET /api/v1/admin/modules` carries `hostLibraries` per node; the pack designer reads kinds' contracts through the settings resolver, so an application's modules offer theirs; a var test server seeds the system baskets.
- **Arrow delta frame and server rows**: `GET|POST /api/v1/rdp/changes` answers Arrow frames on `Accept: application/vnd.apache.arrow.stream`, `POST /api/v1/pivot/blocks` answers the grid's block requests and `POST /api/v1/rdp/tables/{name}/detail` a chart's level of detail ([API_REFERENCE.md](docs/guides/API_REFERENCE.md)).
- **The kernel's capability packages no longer reach upward** (the guard's baseline is empty): a new cross-package call goes through a port.

## Fixes

- **A failed add takes back every access row it wrote** (and the rows its grant wrote for the modules it requires), each to the value it had.
- **A hot remove that cannot drain or whose readers do not follow is taken back**; the module keeps serving and the answer names what held it.
- **The module readers' guard**: an unchanged-set unload reads the snapshot's boot result once more, so a reader never sees the homes of one moment with the boot result of another.

## Known issues

- **Adding or removing a module on a cluster is not available** (`409 DRS-1033`); a cluster installs by file and restart, node by node. Placement, drift and routing are as before.
- **The feed refresh recomputes on the data-version event** of the module's computed kinds; a per-kind Python recompute is not separate yet. A required module's ignored `activation` setting is logged, not yet shown on Health.
- **`--go-without NODE`** of `module add` is accepted and has no effect.
- **`python3 tools/testdata/make_testdata.py --check` fails on a framework-only checkout** with `FileNotFoundError`: it reads `modules/banking/packs/counterparty-risk/config/maturity-buckets.yaml`, a file of the Banking application. The Banking test-data generators move to the Banking repository in i10; until then run the check only in a checkout that has Banking installed.
- **Drishti Risk 0.2.4 market-risk sessions:** when two requests for different currencies need a book at the same moment and the 256 MB market-risk budget is full, the second is refused with HTTP 503 (`DRS-1022`, "held by running calls"). Retry it; it succeeds once the first finishes.
- **The first VaR backtest of a large scope can take over 20 s** on a busy server.

## Upgrade steps from i9e

1. Back up the data folder, stop the server, put the new release beside the old, start it on the same data folder. No migration step is run.
2. **Module ids lost their hyphens.** The server maps the old ids itself, once: the switch ledger and its log, the module-set documents and the override store, `proposals.json` and each person's
   activation preference are read with the new ids and written back in the new form, and a module's data folders `<data>/modules/<old id>` and `<data>/compute/modules/<old id>` move to the new
   id. The mapped ids are the 32 of `module-id-renames.properties` in the `drishti-api` jar, among them `market-data`, `external-data`, `reference-data`, `news-and-events` and `trading-systems`.
3. **What you rename yourself** (text the server never rewrites):
   - settings keys `drishti.modules.<id>.enabled`, `.activation` and `.entitlement` and the files `config/modules/<id>.yaml` in your own settings files: use the new id; a key with a hyphen id names no module;
   - a distribution or application file of your own that lists a hyphen id in `modules:`: rename it, or the start stops naming the id;
   - lake domain folders and feed state named after the module (`<data>/lake/market-data`, `feeds/market-data`): `mv` them, or reload;
   - `.dmod` files staged under an old name (`<id>-<version>.dmod`): a stale one is ignored as a package of an unknown id; build and place the package for the new id.
4. A module you wrote with a hyphen id is renamed by its owner (its `module.yaml` `id`, its folder, its `api.prefix`); the archetype's refusal says which characters are allowed.
5. Check Admin → Modules (every node booted the same modules, nothing refused) and `python3 tools/drishti.py doctor`.

# Drishti 2.9.11.i9e: release notes

Release date: 2026-12-06.

*A domain-free framework.* Drishti is now the framework alone: the kernel, the four stock modules (`external-data`, `market-data`, `news-and-events` and
`reference-data`), the console, Rachana and the platform engines. Banking and Genomics are separate applications, each in its own repository, installed
into a framework folder. The framework's code names neither of them; a few documents, examples and generator files still carry banking text (see Known issues).

Pins of this release: Rachana 1.5.0 (language level 1.4), Drishti Elements 3.6.0, Lake 0.9.4, Drishti Engine 0.1.3 (engine API 0.1.3), Drishti Engines 0.1.0,
Tools 1.1.0 (as before). Applications built on this release: **Drishti Genomics 0.1.0**. Drishti Banking 1.0.0 follows in its own release; until then a site that runs banking stays on `v2.9.11.i_9d`.

## What changes for users

- **Drishti Banking is an application.** Market risk (VaR, expected shortfall, FRTB SA, SIMM), counterparty exposure, the trading-system modules (Endur,
  Calypso, Murex, WSS, SwapOne, ICI), the Risk, Trading and Market lenses and the Drishti Risk engines moved to `drishti-banking`. On an install that has
  Banking, every page, command and figure is as before: VaR 99% 167,372,692 and expected shortfall 97.5% 210,131,972 on the stack's data.
- **Drishti Genomics is an application.** Variants, genes, samples and cohorts, the cohort showcase and the protein workbench, with their Help, live in
  `drishti-genomics`. A Genomics install and a Banking install are separate: one install runs one application.
- **A framework install with no application** starts with the stock modules only and shows no banking or genomics page, command, lens, Help page or
  menu entry. The Home, the lenses and the Help list what the installed modules bring.
- **A same-version module reinstall refreshes the console.** The console keys a module's hosted part by its content hash as well as its version, so a `.dmod` replaced at the same version (and the server restarted) is fetched again, its API proxy and pages answer, and the old copy is removed.
- **The Drishti logo** is the `{ eye }` mark (an eye inside braces) in the console header, the login page, the public bar, About, the favicons and
  the installed-app icons (patch 2.9.11.i_9e.1 restored it after the release briefly carried an orbit mark). A site's `ui.logo` and `ui.favicon`
  settings still override the defaults. Screenshot comparisons mask the header logo, so a brand change needs no re-recorded images.

## What changes for operators

- **Moving a running install.** An install that held the banking module in the one Drishti folder moves to the framework plus the Banking application with
  the steps of `UPGRADE_FROM_SINGLE_INSTALL.md` (in the Banking repository): back up, stop, upgrade the framework, install the application, name the
  application's console plugin folder, start, verify, and the way back. The data folder, the lakes and the identity database are not touched.
- **`modules/` holds the stock modules; the application adds its own `.dmod` files** (`banking`, `trading-systems`), packed against the exec jar of the
  install they run on. A file packed against another jar is refused at the start with the reason.
- **The Drishti Risk engine JARs** in `lib/engines` come from the application's pin; the platform engines of Drishti Engines 0.1.0 stay with the framework.
- **The console reads the application's plugin folder** named by `plugins.dirs` (`DRISHTI_CONSOLE__PLUGINS__DIRS`); the application's install prints the line.
- **Site files you edited in place** are compared with the module files at every start. Where a module's file differs, the start writes
  `module resources, upgrade: ...` to the log, and Admin -> Health lists it with the override path to move it to (`drishti.overrides.dir`); an
  identical copy is reported as safe to delete. A name held by two layers is reported once as `DRS-1044`.
- **Retired settings (none are new in this release).** The module settings of the Banking module were retired in earlier releases and the manifest still refuses them;
  this release only moves the manifest into the Banking application. The list is the `retired:` entries of `modules/banking/module.yaml` of Drishti Banking 1.0.0 (20
  keys; 17 since i7b, 2026-11-22, and the three route keys since i8). A site that sets one stops the start, and the refusal names the key to use:

  | Retired key (environment name) | Key now (environment name) | Retired in |
  |---|---|---|
  | `drishti.var.scenario-window` (`DRISHTI_VAR_SCENARIO_WINDOW`) | `drishti.module.banking.var.window` (`DRISHTI_MODULE_BANKING_VAR_WINDOW`) | i7b |
  | `drishti.var.confidence` (`DRISHTI_VAR_CONFIDENCE`) | `drishti.module.banking.var.confidence` (`DRISHTI_MODULE_BANKING_VAR_CONFIDENCE`) | i7b |
  | `drishti.var.es-confidence` (`DRISHTI_VAR_ES_CONFIDENCE`) | `drishti.module.banking.var.es-confidence` (`DRISHTI_MODULE_BANKING_VAR_ES_CONFIDENCE`) | i7b |
  | `drishti.var.ten-day-method` (`DRISHTI_VAR_TEN_DAY_METHOD`) | `drishti.module.banking.var.ten-day-method` (`DRISHTI_MODULE_BANKING_VAR_TEN_DAY_METHOD`) | i7b |
  | `drishti.var.rank-rule` (`DRISHTI_VAR_RANK_RULE`) | `drishti.module.banking.var.rank-rule` (`DRISHTI_MODULE_BANKING_VAR_RANK_RULE`) | i7b |
  | `drishti.module.banking.var.path` (`DRISHTI_MODULE_BANKING_VAR_PATH`) | `drishti.module.banking.var.route` (`DRISHTI_MODULE_BANKING_VAR_ROUTE`) | i8 |
  | `drishti.module.banking.var.consumers.path` (`DRISHTI_MODULE_BANKING_VAR_CONSUMERS_PATH`) | `drishti.module.banking.var.consumers.route` (`DRISHTI_MODULE_BANKING_VAR_CONSUMERS_ROUTE`) | i8 |
  | `drishti.var.threads` (`DRISHTI_VAR_THREADS`) | `drishti.module.banking.var.threads` (`DRISHTI_MODULE_BANKING_VAR_THREADS`) | i7b |
  | `drishti.var.hot-dates` (`DRISHTI_VAR_HOT_DATES`) | `drishti.module.banking.var.hot-dates` (`DRISHTI_MODULE_BANKING_VAR_HOT_DATES`) | i7b |
  | `drishti.var.root-name` (`DRISHTI_VAR_ROOT_NAME`) | `drishti.module.banking.var.root-name` (`DRISHTI_MODULE_BANKING_VAR_ROOT_NAME`) | i7b |
  | `drishti.var.hierarchy.empty-label` (`DRISHTI_VAR_HIERARCHY_EMPTY_LABEL`) | `drishti.module.banking.var.hierarchy.empty-label` (`DRISHTI_MODULE_BANKING_VAR_HIERARCHY_EMPTY_LABEL`) | i7b |
  | `drishti.var.system-baskets.seed` (`DRISHTI_VAR_SYSTEM_BASKETS_SEED`) | `drishti.module.banking.var.system-baskets.seed` (`DRISHTI_MODULE_BANKING_VAR_SYSTEM_BASKETS_SEED`) | i7b |
  | `drishti.ccr.exposure.limit-confidence` (`DRISHTI_CCR_EXPOSURE_LIMIT_CONFIDENCE`) | `drishti.module.banking.exposure.limit-confidence` (`DRISHTI_MODULE_BANKING_EXPOSURE_LIMIT_CONFIDENCE`) | i7b |
  | `drishti.ccr.exposure.rank-rule` (`DRISHTI_CCR_EXPOSURE_RANK_RULE`) | `drishti.module.banking.exposure.rank-rule` (`DRISHTI_MODULE_BANKING_EXPOSURE_RANK_RULE`) | i7b |
  | `drishti.module.banking.exposure.path` (`DRISHTI_MODULE_BANKING_EXPOSURE_PATH`) | `drishti.module.banking.exposure.route` (`DRISHTI_MODULE_BANKING_EXPOSURE_ROUTE`) | i8 |
  | `drishti.frtb.parameters-dir` (`DRISHTI_FRTB_PARAMETERS_DIR`) | `drishti.module.banking.frtb.parameters-dir` (`DRISHTI_MODULE_BANKING_FRTB_PARAMETERS_DIR`) | i7b |
  | `drishti.simm.parameters-dir` (`DRISHTI_SIMM_PARAMETERS_DIR`) | `drishti.module.banking.simm.parameters-dir` (`DRISHTI_MODULE_BANKING_SIMM_PARAMETERS_DIR`) | i7b |
  | `drishti.simm.default-version` (`DRISHTI_SIMM_DEFAULT_VERSION`) | `drishti.module.banking.simm.default-version` (`DRISHTI_MODULE_BANKING_SIMM_DEFAULT_VERSION`) | i7b |
  | `drishti.sensitivities.cache-minutes` (`DRISHTI_SENSITIVITIES_CACHE_MINUTES`) | `drishti.module.banking.sensitivities.cache-minutes` (`DRISHTI_MODULE_BANKING_SENSITIVITIES_CACHE_MINUTES`) | i7b |
  | `drishti.cube.mr.sbm-max-cells` (`DRISHTI_CUBE_MR_SBM_MAX_CELLS`) | `drishti.module.banking.mr-cube.sbm-max-cells` (`DRISHTI_MODULE_BANKING_MR_CUBE_SBM_MAX_CELLS`) | i7b |

  Also refused, with no successor: `var.zero-copy`, `drishti.var.path`, `drishti.exposure.path`, `drishti.var.consumers.path`, `drishti.var.zero-copy` (the
  environment names `DRISHTI_VAR_PATH`, `DRISHTI_EXPOSURE_PATH`, `DRISHTI_VAR_CONSUMERS_PATH`, `DRISHTI_VAR_ZERO_COPY` bind to them).

  **Still read, not retired:** `DRISHTI_VAR_REPORTING_CURRENCY`, `DRISHTI_VAR_ROUTE` and `DRISHTI_VAR_CONSUMERS_ROUTE` are placeholders of the application's
  `engines/var.yaml` (lines 26-29) for `var.reporting-currency`, `var.route` and `var.consumers.route`, and the engine switches and tuning variables of that file
  (`DRISHTI_VAR_ENABLED` and the others it names) are read as before. The module key form (`DRISHTI_MODULE_BANKING_VAR_REPORTING_CURRENCY`, `..._VAR_ROUTE`,
  `..._VAR_CONSUMERS_ROUTE`) also works. A site's edited `engines/var.yaml` is kept. The check reads a module's `engines/*.yaml` inside its `.dmod` package as it
  reads a jar's.
- **Production profile.** No command and no console has a default server: the server's address is `DRISHTI_SERVER` (`DRISHTI_SERVERS` for a cluster).
  The start refuses an identity database whose schema differs from the release's schema file and names each difference with the statement to run
  (`drishti.identity.schema-verify-only`, on under production). A module's required engines (`compute.engines` with `id`, `required`, `version`) are
  held against the installed engines when the server is ready; under production a missing or out-of-range required engine stops the start.
- **Lake 0.9.4:** the lake files come from a list (`lake.lakes.files`, `LAKE_LAKES_FILES`: further lake files or folders read after the lake folder; a module's own
  lake file is named there; a lake defined in two files is refused naming both paths, and the data inbox and `lakes add-entry` leave a listed file alone);
  `lake check` finds a promoted nested column (`DATES.END` is the flat column `DATES__END`); and `lake.business.today` (`LAKE_BUSINESS_TODAY`, an ISO date) pins
  the loaders' business today, for tests and operations only, never in production (a process that starts with it says so once). The Lake Python wheel 0.9.4
  is in `lib/wheels` and **you install it yourself, offline** (step 4 of the upgrade); the tools check the pinned version at the start, step over an older
  installed one with the pinned wheel, and refuse in words when neither is there. Nothing is installed for you.

## What changes for developers

- **The module SDK** is built from the framework (`python tools/drishti.py build sdk --framework`): every reactor artefact with its test-jars goes into
  `sdk/repo`; seven artefacts are the promised surface, the rest is marked "lockstep: exact version only". An application is built against one exact
  framework revision (its `.mvn/maven.config`) and refuses another.
- **`tools/app.py`** of an application: `check`, `build`, `pack`, `install`, `install-console`, `test`, `drill`.
- **Tests:** the banking and genomics tests moved with their applications; the framework's drill has no in-tree pairs (the goldens and side-by-sides run in
  the Banking repository against this framework install).
- `DRISHTI_RISK_HOME` is read only by the application's tools and tests.

## Fixes

- Admin -> Health and the engines' lists no longer show the six in-tree engine files (var, exposure, sensitivities, frtb-sa, simm, mr-cube) as DOWN or
  "not installed" when the module that brings the engine is installed.
- The Home backtest tables carry the engine's refusal (DRS-1022 and any other coded one) to the caller instead of an empty table; "no history for the
  day" and "not allowed" stay empty.
- Home facts run at the same time: a cold first ask takes about 2.4 s (was 3.3 s), a new date 1.6-1.9 s (was 2.5-3.6 s), and an ask waits 8 s for the
  facts, not 90.
- Command-line commands (`sutra`, `module`, `resolve`, `tables`) remove their own temporary folder when they end, however they end.
- The Delta plugin: a cache purge ends the background warm-up first, so a purge can no longer bring the old files' data back.
- The Describe grammar names no domain: its stock examples are generic, and an application registers a vocabulary for more (the trade phrasings moved to the
  Banking application); the About cards, the landing sample and the Pivot path example are generic.
- `doctor --acceptance` reads the checks the installed modules declare (`--expect CHECK=VALUE` replaces `--expect-var` and `--expect-es`); the two demo accounts are
  `drishti-dev-analyst` (role `data-analyst`) and `drishti-dev-market` (role `market-data-reader`); `drishti.rachana.libraries.bundled-names` lists the Rachana libraries the install bundles.

## Known issues

Items carried to i9f, each with its reason, are in `docs/plans/I9F_CARRY_IN.md`. The ones a user can meet:

1. **Banking is not in this release.** Drishti Banking 1.0.0 (market risk, exposure, the trading-system modules, the Risk, Trading
   and Market lenses, Drishti Risk 0.2.3) is released later. A site that runs banking **stays on `v2.9.11.i_9d`**; upgrading it to
   `v2.9.11.i_9e` removes those functions. Genomics 0.1.0 is the application available on this release.
2. **`drishti.py data load` on a framework-only install** ends in a traceback (it runs a generator of the Banking repository). Fixed
   in i9f (C1). Load with the loaders and `lake` commands of the guides.
3. **Two market-data kinds answer nothing:** `correlation-result` and `equity-beta` (mnemonics CORRC and EQB, their contracts and one
   Sutra) are still listed by the stock market-data pack; the engines that computed them left with the applications. Removed in i9f (M8).
4. **Banking text in the framework repository:** the generator files of `tools/packgen` (copies of Banking's, M7), operator `--help`
   examples in `tools/` (T1), guide examples with DV01 and counterparty fields (G2), the four example packs (X1). No page, command,
   lens or Help page of a framework install shows them.
5. **Lake per-module tables and the sizing planner** (M2, F2): not in this release; the stock tables are as before. The planner sizes
   one domain's runs.
6. **Module command files** (F3): `drishti.py` runs the `cli/` files of every installed `.dmod` without the server's checks, and a
   command file that fails on import stops every command, `stop cluster` included. Install only packages you built.
7. **Home-folder defaults** (H1, H2): the settings and wheels folders default to the user's home; the root pom defaults
   `drishti.engines.home` to a sibling checkout. Set them explicitly.
8. **Two approved screenshots are parked red** (V1, V2): the report page at 1366 px light and the Data bindings page (live connector
   state). The pages work; the pictures are re-recorded in i9f.
9. **Tests:** the view-equivalence reference was recorded again for the domain-free framework (the i9d to i9e comparison of the stock
   views was read by hand); some floors were lowered (K1) and 13 console tests skip on a model file that left with Banking (K2); the
   engine-hiding functions are tested only by an application (E1).
10. **Lake 0.9.5 items** (L5) and the **SDK test-kit gaps** (S1): no behaviour a user meets; an application works around the SDK gaps.
11. **Genomics 0.1.0:** its own notes list its open items (`MIGRATION.md`); `engine-genomics-workbench` is still packed by the framework.

Not claimed: Windows was not run for this release.

## Upgrade steps from i9c or later

Both operating systems; the same order.

1. **Stop everything:** `python tools/drishti.py stop all` (Windows `py -3.13 tools\drishti.py stop all`); on a production layout, the units.
2. **Back up** the Drishti database, `data/`, `config/`, `deploy/stack/`, `lib/engines` and `modules/`, and write down the revision.
3. **Replace the release:** the server jar `lib/drishti-server-2.9.11.i9e-exec.jar` (remove the i9d jar: one server jar only); run `build sdk --framework`.
4. **Products:** the Lake wheel 0.9.4 is in `lib/wheels`; install it yourself, offline, into the console's Python environment (`<console-python>` is its interpreter,
   for example `drishti-console/.venv/bin/python`): `<console-python> -m pip install --no-index --no-deps --force-reinstall lib/wheels/drishti_lake-0.9.4-py3-none-any.whl`;
   then `python tools/lake/lakewheel.py` says `(ok)`. Rachana 1.5.0 and Elements 3.6.0 are in the release.
5. **Install the application you run:** `python3 tools/app.py --framework <install> --risk-home <risk-folder> --maven-repo <maven-repo> check`, `build`, `pack`, `install` from its repository at its tag
   (`drishti-genomics v0.1.0`). Banking 1.0.0 is not released yet: a site that runs banking stays on `v2.9.11.i_9d` until it is.
6. **Environment:** a service file that sets a retired name (the table above: the first column) is changed to the second column's name; `DRISHTI_VAR_REPORTING_CURRENCY`, `DRISHTI_VAR_ROUTE` and `DRISHTI_VAR_CONSUMERS_ROUTE` stay as they are.
7. **Console:** set `plugins.dirs` to the application's plugin folder.
8. **Start and read the report:** `module resources, upgrade: ...` lines (Admin -> Health) name each file to move to the override folder or delete.
9. **Verify:** `python tools/drishti.py doctor --acceptance` prints VaR 167,372,692 and expected shortfall 210,131,972 on the Banking stack's data;
   `/public/about` and Admin -> Modules show the four stock modules, `banking` and `trading-systems` on, Admin -> Engines the Risk engines on.

# Drishti 2.9.11.i9d: release notes

*Rachana level 1.4 pages.* Drishti is a level 1.4 host: one builder draws every view, generated boards and tables carry entity links from the published link map,
Rachana ships ten fragment libraries, and the embedded renderer draws what the console draws.

Pins of this release: Rachana 1.5.0 (language level 1.4), Drishti Elements 3.6.0, Drishti Risk 0.2.3, Drishti Engine 0.1.3 (engine API 0.1.3), Drishti Engines 0.1.0, Lake 0.9.3, Tools 1.1.0 (as before).

## What changes for users

- **Sutras and pages at Rachana level 1.4.** Pages take arguments (`args.<id>` of the address), a chrome (`full`, `bare`, `embed`, `print`), overlays and the installation's brand; a view of an earlier business day is a point read and offers no action, form or live. A page that needs arguments says so in words. A level 1.2 or 1.3 Sutra is read with the rules of its level.
- **GenUI (Ask and boards) writes level 1.4:** `group`, `prose`, `alert`, row `actions` and `args:` where no fragment fits. A generated Sutra may not write a page, overlays, a chrome mode, an open or close effect, a host kind or a link of its own; the check refuses each in words (`RGK-131` to `RGK-135`).
- **Entity links come from the published link map.** A trade id, a counterparty or any entity on a generated screen, a table, a chart, an alert, the workspace or an embedded view opens its page when the reader may open that kind, and is plain text when not. One setting names the address (`drishti.links.entity` over `drishti.links.base`); no address is written in a script or on a host page.
- **Embedded views** (`<drishti-view>`, `render()`) resolve an entity link by the host's `entityHref`, then the page's `Drishti.entityHref`, then the server's link map (`GET /embed/v2/links`, with `ETag` and `304`).
- **Ten fragment libraries** of Rachana 1.5.0 are available to Sutras and to GenUI.
- **Form panels** send to the server, which checks and runs them as you; the answer carries Drishti's words and the page a `host: route` effect names.
- **A permission a Sutra asks for** (`requires:`) is answered from your roles: held, nothing shown; held by another role, the panel is drawn disabled with the reason; held by none, left out.
- **Renderer parity.** The embedded renderer draws denied reasons, compute progress, failed-computation words and outside links as the console does; page chrome (brand, menus, section tabs, rail, footer) comes from one shell model.
- **Generated boards:** Ask's closing words are cut at 600 characters; GenUI's column fit uses the banking module's vocabulary; a `$.word` inside quoted prose is not read as a data reference.

## What changes for operators

- **Links:** `drishti.links.base` (the console's public address; `localhost`, `127.0.0.1` and `0.0.0.0` are refused at start and on a pack reload, empty means this machine's primary IPv4 address on `drishti.links.console-port`) and `drishti.links.entity` (a template of `{base}`, `{kind}`, `{id}`; default `{base}/v/{kind}/{id}`). `GET /api/v1/rdp/links` answers the reader's map with `ETag` and `Cache-Control: private, max-age=300`.
- **Table schemas carry `ref: {kind}`** on the columns `drishti.graph.fields` names, for kinds the reader may open.
- **Kernel tool surfaces are host kinds:** `bi.report`, `bi.designer` and `pivot.workbench` join the `drishti` profile with the server; a module may declare its own in `META-INF/drishti/host-kinds.yaml`.
- **A person arriving from another application** signs in on Drishti's own page and returns to the record; no token is ever in an address.
- **GenUI checks and boards:** check attempts are counted per person in a bounded store; a board whose audit event cannot be written is not kept, and the caller is told why.
- **Derived pages** (`cpty-mtm`, `nset-mtm`, `stress-scenario-pnl`) keep one column order on every run.
- **Integration runs** of packaged servers fail with the refusal's reason when an expected module of the install was refused.

## What changes for developers

- **Rachana 1.5.0** (language level 1.4 with level mixing, ViewModel contract 1.5, core 1.5.0, the domain libraries) and **Elements 3.6.0** (module ranges `>=3.6 <4`); `DrishtiRachana.LEVEL` is 1.4.
- **One way to build a view:** `ViewPipeline` keeps the host's concerns and Core's `ViewBuilder` compiles and binds; a view reaches the reader whole (datasets, state, mask reasons, the point read, page arguments, overlays).
- **Shell model:** `drishti-console/core/shell_model.py` builds everything the chrome draws; the console holds no entity address.
- **API surface:** `EntityReader.businessToday()` is recorded (additive).

## Upgrade steps from i9c

Both operating systems; the same order.

1. **Stop everything:** `python tools/drishti.py stop all` (Windows `py -3.13 tools\drishti.py stop all`); on a production layout, the units.
2. **Back up the Drishti database.**
3. **Replace the release:** the server jar `lib/drishti-server-2.9.11.i9d-exec.jar` (remove the i9c jar: one server jar only) and the modules.
4. **Products:** the Lake wheel 0.9.3 in `lib/wheels` (unchanged; `python tools/lake/lakewheel.py` says `(ok)`); Rachana 1.5.0 and Elements 3.6.0 are in the release.
5. **Engine JARs:** unchanged: the seven JARs in `lib/engines` (Drishti Risk 0.2.3 pair and the five platform engines of Drishti Engines 0.1.0).
6. **Links:** state `drishti.links.base` (the console's public address) where the console is reached by a name; otherwise the machine's primary address is used.
7. **Start:** `python tools/drishti.py start all`.
8. **Check:** Admin, Health reads `UP`, Admin, Engines lists the seven engines, and a trade id on a board opens its page.

## Known limits

- `/api/v1/homes/facts`, the fact of the day on the landing page, is slow on a full lake and can reach its 15 s limit; the page draws without it.
- A page state with a button is written as an `alert` panel with `actions:` until the `core/page-state` fragment takes them.
- Planned next: engine speed work, and a relook at the SIMM page.

---

# Drishti 2.9.11.i9c: release notes

*Generated views and platform engines.* Ask turns a question into a board you can keep and save as a Sutra, five platform engines ship beside Drishti Risk,
every Python process is the node's supervisor's, and a server starts holding no column set.

Pins of this release: Drishti Risk 0.2.3, Drishti Engine 0.1.3 (engine API 0.1.3), Drishti Engines 0.1.0, Rachana 1.4.2, Lake 0.9.3. Elements 3.5.1 is unchanged.

## What changes for users

- **Ask.** The command line takes `ask <question>`: the answer opens as a generated board in place of the page. A board can be kept, and **Save as Sutra** proposes it through the proposals flow (four eyes always, with the question, the check verdict, the tables and the fragments as evidence). Ask runs only when you press Enter or **Ask**; a link never spends a model call. It exists only where GenUI and an AI model are switched on.
- **Home facts are worked out on the server** with Rachana-EL, as you, and the page draws the rows.
- **Official VaR readers see a capture's commit at once.** A connector that was lost and whose health is back is started again when its kind is written, and Admin's **Retry now** does the same.
- **VaR on the engine path answers one date.** The host's parts of one date only; a date with vectors of an undeclared scenario set is refused in words (`DRS-5203`), and the engine path falls back to the previous date as the in-tree route does.
- **Sutras and fragments run at Rachana language level 1.3** (`spans`, `sequence`, `thread` and `board` panels); a level 1.2 Sutra that uses no fragment still reads. The Designer's Describe writes its Sutra at the host's level.
- **The records grid refits** when fonts and the page's height settle.

## What changes for operators

- **Seven engine JARs in `lib/engines`:** Drishti Risk's `market-risk` and `ccr` (0.2.3) and the five platform engines of Drishti Engines 0.1.0 (`engine-capacity`, `engine-genomics-workbench`, `engine-indicators`, `engine-query`, `engines-python`). Each engine has its own `config/engines/<engine>.yaml` and switch.
- **One cap on Python worker processes:** `drishti.python-workers-max` (64; 0 means none) covers every compute pool, every hosted engine and the pivot functions; a set that does not fit is cut down, and one with nothing left is off in words (`ENG-7001`).
- **The engine ask pool and watchdog:** an engine's ask runs on a thread of its own instance and the caller leaves at its deadline (`ENG-5011`); `limits.stuck-requests` (default 2) quarantines an engine with that many stuck requests (`ENG-5026`); a full ask pool is `ENG-5001`.
- **Start-up is lighter:** no column set is read and no demo document is parsed at start; the first search or scan of a kind loads it into the same budget.
- **GenUI settings:** `drishti.ai.policy.features."[genui]".per-user-per-minute` is 24 by default; one question in flight per user on a node; the limits and the cost cap are per node; `drishti.genui.ask.card` names a site's own prompt card; a daily cost cap refusal names the limit, who, what was spent and the setting to change. `config/ai/ask_model.yaml.example` is a commented provider file.
- **Every GenUI board route needs the `genui:use` scope for a token** (a read token gets `404`).
- **The SIMM engine's p50 ceiling in the speed check is 45 ms.**

## What changes for developers

- **Drishti Engine 0.1.3 (engine API 0.1.3)** and the platform engines of Drishti Engines 0.1.0; the compute pools are `Worker` sets of the node's supervisor and `WorkerProcess` is gone.
- **`FactSource`** is the kernel API's extension type through which an engine's module answers a fact's fetches as the person; `FactFunctions` (`pairs`, `common`, `overlap`) are Rachana-EL's.
- **Rachana 1.4.2** (the GenUI fragment ranker takes the kit's stem and stop words, the kit's path-segment validation `RGK-182` and the https rule `RGK-183`).
- **Tests anchor their paths** on `lake.repo.root` and `lake.module.root`.

## Upgrade steps from i9b

Both operating systems; the same order.

1. **Stop everything:** `python tools/drishti.py stop all` (Windows `py -3.13 tools\drishti.py stop all`); on a production layout, the units.
2. **Back up the Drishti database.**
3. **Replace the release:** the server jar `lib/drishti-server-2.9.11.i9c-exec.jar` (remove the i9b jar: one server jar only) and the modules.
4. **Products:** the Lake wheel 0.9.3 in `lib/wheels` (unchanged; `python tools/lake/lakewheel.py` says `(ok)`); Rachana 1.4.2 and Elements 3.5.1 are in the release.
5. **Engine JARs:** the seven JARs in `lib/engines`: the Drishti Risk 0.2.4 pair (`drishti-risk-market-0.2.4.jar`, `drishti-risk-ccr-0.2.4.jar`, replaced as a pair; two JARs for one engine block it, `ENG-1006`) and the five platform engines of Drishti Engines 0.1.0 (`engine-capacity-0.1.0.jar`, `engine-genomics-workbench-0.1.0.jar`, `engine-indicators-0.1.0.jar`, `engine-query-0.1.0.jar`, `engines-python-0.1.0.jar`).
6. **Start:** `python tools/drishti.py start all`.
7. **Check:** Admin → Health reads `UP`, and Admin → Engines lists the seven engines and their sources.

## Known limits

- `/api/v1/homes/facts`, the fact of the day on the landing page, is slow on a full lake and can reach its 15 s limit; the page draws without it.
- A lost connector that stays down is started again on every write of its kind, with no pause between.
- Planned next: engine speed work, and a relook at the SIMM page.

---

# Drishti 2.9.11.i9b: release notes

*The microkernel boundary.* Engines are contained at start and under faults, every switch is one entry of one ledger, the server never writes an operator's file, one Home machinery
serves twelve roles, and Help pages load on a phone.

## What changes for users

- **Your Home is at `/`.** Signed in, you land on the Home of your role: a status line, key figures with their change, panels, and a launch bar. Pick a layout, arrange, hide, pin or snooze a panel; on a phone the panels stack in order with 44 px buttons. Twelve roles have a Home, on one template.
- **The Risk, Trading, Market and World landings are retired.** The product's page with the hero is what a signed-out visitor sees.
- **An entity not yet known at the "Known at" time is said in words**, with a link to the day as it stands.
- **Help pages are smaller:** a long guide is several pages under one name, and an older `/help/<guide>#section` address finds its page.

## What changes for operators

- **A module's threads are the kernel's.** Each module's threads are named `drishti-m-<module>-<name>-N`, bounded, and stopped when the module stops; a third-party module that makes a thread of its own is refused by conformance check C15.
- **Switches are ledger entries.** A hand edit of an engine or module file under an entry is listed "not applied". **An engine switched off in Admin stays off after a restart.**
- **Admin connector edits live in the database.** Nothing is moved or imported; `<data>/connectors/history/` and `generated/` are no longer read and may be deleted; a `config/connectors/<name>.yaml` an earlier release wrote is the site file from now on. `drishti.py connector export NAME [--effective]` writes one.
- **Uninstall and delete of an operator's file mean "switched off and hidden: remove the file yourself".** Admin's bindings and placement copies are under the data folder.
- **Health words:** `UP`, not `OK` (a script that greps `OK` must change); a waiting broker is DEGRADED, "live updates paused".
- **Engines:** `limits.start-timeout` (60 s) bounds a start; `ENG-1017` is a start that did not return; a quarantined engine (`ENG-5027`) frees its sessions and budget and can be started again; an engine is switched off under load.
- **The engines share one memory pool.** `drishti.memory.cache-share` is 0.35 (was 0.5) and the new `drishti.memory.in-flight-share` is 0.25; the engines pool is what `squeeze-at` leaves (0.25 of the heap). Each engine has a floor (`limits.memory-share`) and borrows up to its ceiling (`limits.memory-mb`); market-risk is 0.10 with 256 MB. An engine file whose `memory-mb` alone does not fit the pool is off with `ENG-1016`: name `limits.memory-share` instead. Check Admin → Caches for the slices. [MEMORY_AND_STATE.md](docs/architecture/MEMORY_AND_STATE.md) section 3.1.
- **The temp folder is `drishti.tmp-dir` (`DRISHTI_TMP_DIR`).**
- **Retired settings:** `DRS-1023` and the engine files' `changed:` key are gone.

## What changes for developers

- **Drishti Engine 0.1.1 and the kit laws** (the host's memory slices are in the engine host, `Session.trim` is how an engine gives memory back): inputs are named by key; optional inputs are declared `optional`; notes travel with a result. To migrate an engine, add the `KEY_` names, declare what is optional and wrap with `withoutOptional`.
- **One Scope per context.** A context owns what it puts into the process (`Scope`: hold a change with its undo, start a thread, close); a closed context is collectable.
- **Flags are INTEGER 0 and 1.** The microkernel guards and the `drishti-api` surface pin hold the boundary ([MICROKERNEL.md](docs/architecture/MICROKERNEL.md)).

## Upgrade steps from i9a

Both operating systems; the same order.

1. **Stop everything:** `python tools/drishti.py stop all` (Windows `py -3.13 tools\drishti.py stop all`); on a production layout, the units.
2. **Back up the Drishti database:** it now holds the switches and the connector edits.
3. **Replace the release:** the server jar `lib/drishti-server-2.9.11.i9b-exec.jar` (remove the i9a jar: one server jar only) and the modules.
4. **Products:** the Lake wheel 0.9.3 in `lib/wheels` (`python tools/lake/lakewheel.py` says `(ok)`); Elements 3.5.1 and Rachana 1.3.0 are in the release.
5. **Engine JARs:** the Drishti Risk 0.2.1 pair (`drishti-risk-market-0.2.1.jar`, `drishti-risk-ccr-0.2.1.jar`) in `lib/engines`, replaced as a pair (two JARs for one engine block it, `ENG-1006`).
6. **Start:** `python tools/drishti.py start all`.
7. **Check:** Admin → Health reads `UP`, and Admin → Engines lists the engines and their sources. Optional: delete `<data>/connectors/history/` and `<data>/connectors/generated/`.

## Known limits

- An engine's ask stops only when the engine co-operates; a module's code loads and unloads at the next start; a module's call is never interrupted (a slow call is counted).
- An approved Admin → Configuration key is written to `application.local.yaml`, the one operator file the server writes.
- Repeated identical risk-speed asks are answered from the cache less often than designed; the figures are the same.
- Running every server test in one JVM needs more memory than the drill's layout; a production server is unaffected.
- Planned next: facts expressions in Rachana-EL, the server's lake maintenance API, and a relook at the SIMM page.

---

# Drishti 2.9.11.i9a: release notes

*Drishti Risk answers.* VaR, what reads VaR inside Drishti (the role Homes, the regulatory report runs), exposure and SIMM are answered by
Drishti Risk's engines (`market-risk` and `ccr`, version 0.2.0, in `lib/engines`) by default, with the same figures to the last bit and the same keys as before.

## What changes for operators

- **The four risk routes default to `engine`:** `drishti.module.banking.var.route`, `...var.consumers.route`, `...exposure.route` and `...simm.route`.
  Rollback is one variable per family and a restart, no JAR change: `DRISHTI_VAR_ROUTE=in-tree`, `DRISHTI_VAR_CONSUMERS_ROUTE=in-tree`,
  `DRISHTI_EXPOSURE_ROUTE=in-tree`, `DRISHTI_SIMM_ROUTE=in-tree`. One call can ask the other path with `?path=in-tree` or `?path=engine`.
  A few shapes whose data only the host's store holds (no official VaR record yet, a synthetic demo history, official records before contract 1.6,
  official records of a currency other than USD) are answered by the module's own code on either route. [OPERATIONS_GUIDE](docs/guides/OPERATIONS_GUIDE.md), Engine routes.
- **Exposure provenance on the engine path:** the engine reads the date's prepared inputs, not the loader's intake, so the intake keys of an
  exposure date are `null` (written "not read on the engine path"); the run (`RUN_ID`, `BATCH_ID`), the resolved and unknown parts of the scope and
  the input versions are filled. Ask the same call with `path=in-tree` for the intake.
- **Exposure access levels are row rules on the engine path:** a role's levels (`drishti.ccr.exposure.access`) are the person's row rules on `exposure-path`
  (the module hands them to the kernel with every engine ask, which ANDs them with the role's own); a viewer sees the figures of the rows they may see, equal to the in-tree
  answers, and a set at `aggregate` shows no netting-set row and no trade. Nothing is written on the role.
- **BI tables read the date asked:** a BI table built for a weekend or holiday date reads that date itself, no longer the previous business day
  (data filed on a holiday now shows; a weekend in a range no longer repeats Friday's rows). Live reads are unchanged.
- **OpenBLAS comes from the host:** one copy per JVM, the server's; the engine JARs no longer carry it. `linear-algebra: auto` binds it in the packaged
  server (`GET /api/v1/engines/platform` says `native`). Where it is absent, which is the usual case on Windows, the engines compute with Java; the figures are bit-identical and no DLL or `.exe` is needed.
- **SIMM:** the netting-set list was empty for every signed-in viewer whose scope holds positions; it and a set's run now follow one visibility rule (the set's trades, or its sensitivity records by position or trade).
- **Smaller:** official records publish USD only (the `CURRENCY` column left the contracts); the console knows the `var-official-synthetic` kind (`VOFS`);
  engine VaR contributions of a list whose later term has no trade no longer fail; unloading a module no longer leaves its class loader reachable;
  a production start refuses an unknown name in `DRISHTI_PACKS`; a pack switch from a peer reaches the switch listeners; the kernel names no banking engine file; Help renders a big guide once per version of its source.
  Details: `CHANGELOG.md`.

## Upgrade steps from i8

Both operating systems; the same order. Drishti installs no library itself, makes no virtual environment and needs no `.exe`.

1. **Stop everything:** `python tools/drishti.py stop all` (Linux, macOS) or `py -3.13 tools\drishti.py stop all` (Windows); on a production layout, the units.
2. **Replace the server jar and `lib/engines`:** put the release's `lib/drishti-server-2.9.11.i9a-exec.jar` in `lib/` (remove the i8 jar: one server jar only) and its two Drishti Risk 0.2.0 JARs
   (`drishti-risk-market-0.2.0.jar`, `drishti-risk-ccr-0.2.0.jar`) in `lib/engines/` as a pair, removing the 0.1.0 pair (two JARs for one engine block the engine, `ENG-1006`).
   Check the SHA-256 of each against the bundle's checksum list: Linux `sha256sum lib/drishti-server-*-exec.jar lib/engines/*.jar`; Windows `Get-FileHash -Algorithm SHA256 lib\engines\*.jar` (or Python's `hashlib`).
3. **Keep the Lake wheel in `lib/wheels`** (Drishti Lake 0.9.2, named by `lib/lake-wheel.pin`); `python tools/lake/lakewheel.py` says `(ok)`.
4. **Remove every `.dmod` in `modules/` that the release does not ship.** The release ships `banking`, `external-data`, `genomics`, `market-data`,
   `news-and-events`, `reference-data` and `trading-systems`, one `.dmod` each. A stale `.dmod` of an older release (for example one of i7n) is read beside the release's own and has
   answered a VaR route `404`. Move it aside; the rest of the clean-up is the table of the Deployment and QA guide, 4.1.
5. **Setup:** `python tools/drishti.py setup` (Windows `py -3.13 tools\drishti.py setup`). It only checks; if a library is missing it prints the pip command (offline wheel pack, `--no-index --find-links`) for you to run.
6. **Start:** `python tools/drishti.py start all` (add `--demo` on the demo stack; a cluster: `start cluster`).
7. **Prove it:** `python tools/drishti.py doctor --acceptance` (demo stack): `VAR BANK` 167,372,692 and ES 210,131,972. Then Admin, Engines: both engines running, the four routes `engine`.
   To go back for a family, set its `DRISHTI_*_ROUTE=in-tree`, restart; no JAR change.

Windows, end to end from the bundle: Deployment and QA guide, 4.2. On a production layout the side-by-side switch of the Operations guide, section 11, applies.

## Known limits

- Switching the trading-systems module back on (Admin → Modules) brings its source-system trades (Endur, Calypso, Murex, ICI, SwapOne, WSS) back at the next start, not at once. The next release brings them back at once.

Production is Linux; Windows is for demonstration and QA. The recorded speed bars for the engine path are in `docs/admin/BENCHMARK.md`.

---

# Drishti 2.9.11.i8: release notes

*The production release.* A layout every site shares, a profile that refuses an unsafe start, a Home for every role (opt-in; the lens landings stay the default), one table catalogue,
loaders with a page per load type, and VaR in-tree as shipped (the Drishti Risk market-risk and ccr engines are bundled and one switch away).

## What changes for users

- **Home:** your role's Home (opt-in: Account menu, Your Home (by role); signing in lands where it did before) (cards, Needs you, what changed since your last visit); pin, hide, move and snooze cards,
  switch Calm and Cockpit, **View as** another role.
- **Data loads:** Admin, Data loads, **Upload** takes a data file, builds its `.ready` from a form and checks both against the kind's contract;
  Help has a page for every load type.
- **Genomics** screens read the genomics lake tables.

## Upgrade notes

Read these before you stop the running release. The upgrade is a side-by-side switch (`OPERATIONS_GUIDE`, Production deployment, section 11).

1. **The site folder.** Production needs `drishti.site.dir` (`DRISHTI_SITE_DIR`, `/etc/drishti`): a folder outside every release that holds the
   site's files and every Admin change. The server and the console refuse to start without it. A write that would land in the release is
   refused (`DRS-1038`). Move the site's overrides (connectors, engines, modules, access, lakes, console) there before the switch.
2. **The production profile.** `drishti.profile=production` refuses to start and names the fix when: sign-in is off, the token secret is
   under 32 bytes, the built-in administrator or demo users are seeded, the demo source or a development switch is on, engines are not pinned
   or not licensed, a clustered node uses SQLite, TLS is not stated (`drishti.production.tls=proxy`), a clustered node advertises plain HTTP
   without `drishti.production.net-tls=mesh`, or the console's cookies are not secure. The rules and their checks:
   `docs/admin/PRODUCTION_STANDARD.md`. The `demo` profile keeps the open start.
3. **The layout.** Unpack each release into `/opt/drishti/releases/<version>` with its own Python in `/opt/drishti/python/<version>`
   (linked as `<release>/python`); `current` names the running release and `previous` the one a rollback returns to; `prod.ini`,
   `release.env` and the units name `/opt/drishti/current` and never change again. An install made in the old layout is made switchable once
   (guide, 11.1). The data folder stays where it was and is never inside a release.
4. **The upgrade check.** Run `tools/drishti.py --settings /etc/drishti/prod.ini upgrade check <new release folder>` with the running
   release's Python: it is read only and says whether the Python pins changed (then make a new Python in its own prefix and run the two pip
   commands it prints), that the site folder is set and outside both releases, and which settings keys the new release does not know.
5. **Retired names stop the start.** Retired settings keys (`drishti.edition`, `drishti.branding.*`) refuse the start and name the key to
   use instead; the VaR route switch is `drishti.module.banking.var.route` (a key ending in `.path` is a folder). Retired module ids
   (`economy`, `capital-markets`) refuse the start and name the module that replaces them.
6. **Demo users** on the demo profile are `drishti-dev-admin`, `drishti-dev-risk`, `drishti-dev-genomics` and `drishti-dev-market`
   (password = user id + `123`); production never creates them, and Admin warns while any still signs in with a published password.
7. **Install from the binary package** (`make_binary.py`): no Maven, no compiler, no network on the host; verify it with
   `verify_package.py` ("package verified"), then the two pip commands from its `wheels/` folder. Carry over your own jars in `lib/ext`.
8. **The console is its own deployable.** It needs a server whose `GET /api/v1/version` it accepts, and opens no lake folder: lake tables,
   details and run logs come from the server.
9. **Reporting currency.** A request in a currency other than the reporting one is answered by converting the book first; a few figures in
   another currency move by a unit or two against i7n. `drishti.module.banking.var.reporting-currency` (USD as shipped) is the installation's
   one currency setting.
10. **Drishti Risk ships in the release; VaR answers as in i7n.** `lib/engines` holds the two Drishti Risk JARs (`market-risk`, `ccr`):
    the release and the container images carry them. Every VaR route (`...var.route`) and what reads VaR inside Drishti (`...var.consumers.route`:
    the role Homes, the regulatory report runs), exposure and SIMM are `in-tree` as shipped, so every VaR page, Home and API call answers
    every shape it answered in i7n. `DRISHTI_VAR_ROUTE=engine`, `DRISHTI_VAR_CONSUMERS_ROUTE=engine` or `path=engine` asks the engine; it
    still refuses some shapes and answers fewer keys (i9a switches both once each route's engine answer has the in-tree shape). Carry the two
    JARs into `lib/engines` of a release you assemble yourself.
    The JARs are Drishti Risk 0.1.0 (branch `release/0.1.0`, commit 1623ffd plus the version); SHA-256: `drishti-risk-market-0.1.0.jar`
    `102233c34dc4a16a778ae002d105aaa0183bc4665bf6ee12b80d72119f981b70`, `drishti-risk-ccr-0.1.0.jar`
    `0839f3e3fd35d581ae66fbfcf0b89bc8a31210c0770790fb5b61b6b22b372746`. Two kit findings of the market JAR are known and fixed in the next
    release (`delivery / links closed`: javacpp `Slf4jLogger`; `scan / closed`: 72 hostcompat findings); the recorded bit-for-bit runs pass.
11. **Every pack is on by default.** The eight that were off in i7n (`us-equities`, `funds` and the six public-sector packs) are on, so their
    menus, words and data load at start; switch a pack off in Admin, Artifacts.
12a. **Pack lists: `includes` and `-name`.** `DRISHTI_PACKS` (`drishti.packs.enabled`) accepts `-name` to switch a pack off, also when another pack
    includes it (`default,-wss`); a pack whose manifest says `includes` brings those packs (`trading` brings `endur`, `calypso`, `murex`, `ici`,
    `swapone`, `wss`). An include that does not load is listed in Health `packsNotLoaded`; it never stops the start.
12. **More retired ids.** The module ids `trading` and the six `source-*` are retired too (use `trading-systems` and its source packs) and
    refuse the start with the name to use.
13. **The loader scripts moved.** `tools/mrloader/*.py` and `tools/feeds/*` are under `tools/loaders/`; nothing is left at the old paths
    (no shim), so change any job, unit or note that names `python3 tools/mrloader/...`.

## Known limits

Production is Linux; Windows is for demonstration and QA. Exposure and SIMM stay in-tree until i9.

---

# Drishti 2.9.11.i7n: release notes

*A documentation release on i7m: the guide merges.* No product behaviour changes.

- **Integration in one guide:** embedding Drishti, data out over Arrow Flight and the developer API are one guide, `INTEGRATION_GUIDE.md`.
- **Fewer, fuller guides:** AI set-up, approvals and live results live in the Administration and User guides; guide numbering is consistent and every link resolves.
- **One rules section for connectors;** settings tables link the configuration document; planned AI parts sit in `docs/plans`.

---

# Drishti 2.9.11.i7m: release notes

*A documentation release on i7l: structure first. The guide merges and tutorial rewrites are the next release (i7n).* No product behaviour
changes.

## What changes for readers

- **Offline Help for the products:** the pinned Rachana and Elements documents are in the install and Help links to them without a network.
- **Only what is built is in the contracts and the lens document:** the twelve computed-measure contracts that are not built are designs
  under `docs/plans/contracts/`, still reachable from the under-construction notes; `LENSES.md` describes what each lens answers today and
  the lens mechanism, and the proposals are in `docs/plans/LENSES_PROPOSALS.md`.
- **Section numbers are unique:** the later parts of the kernel and thin-console design documents continue the numbering (19 to 22 and 8
  and 9); every old link still opens the right place.
- **Less repeated text:** the static-asset naming rules and the data-section introduction of the measure guides have one home each.

## Known limits

The guides are still 39 files (17 planned); ten documents still number their appended parts from 1 again (listed in
`tools/test_docs_consolidation.py`); the connector READMEs still repeat their loading paragraphs.

# Drishti 2.9.11.i7l: release notes

*A documentation release on i7k, across the whole platform.* No product behaviour changes; the server, console, figures and settings
are as in i7k.

## What changes for readers

- **Fewer, truer documents in every product:** Drishti Rachana 71 to 14, Elements 14 to 10, Tools 13 to 4, Lake 19 to 15; each fact
  checked against the code, finished plans removed, and what is designed but not built kept in a short `ROADMAP.md` per product.
- **Rachana's language has its home in Rachana:** panel kinds, layout, controls, forms, recipes and the expression guide moved there;
  Drishti's Rachana reference keeps what is Drishti's own and links the rest. Every Help page and address is unchanged.
- **One home per procedure in Drishti:** repeated install, setup and service commands are links; release history is gone from the
  design texts; the 125-product catalogue is generated.
- **The platform's start pages** point at the production section of the Operations guide.

## Known limits

As in i7k.

# Drishti 2.9.11.i7k: release notes

*On i7j: the documentation consolidated (one home per fact, generated wherever it can be), the platform described first, and Drishti
fixed and tested on Windows.*

## What changes for readers

- **400 tracked Markdown files become 214:** 117 hand-written, 82 generated, 169 merged into their new homes or removed; nothing a
  reader needs was lost (every heading and code block of the 108 merged documents is in its new home). Architecture is 9 documents and
  one `DECISIONS.md`; each feature has one guide that took in its pack, module and tool pages (`PVF_LOADING` is now `BANK_DATA_GUIDE`).
- **Generated, never hand-edited:** pack, module and connector-template READMEs, the contract pages (one real example per kind),
  `CSV_FORMATS.md`, `CONFIGURATION.md`, the launcher tables. `python tools/drishti.py docs generate` writes them all; `--check`
  names each stale file.
- **Help and About follow:** every Help page resolves, old addresses redirect, the About drawer links the real guide pages, and About
  lists the installed modules. Ask reads a pack's kind section from its README.
- **Drishti is described as a platform for any domain**, banking risk its first module (README, How it fits, About, the decks); the
  embedding guide links Rachana's new guides for Flask/FastAPI apps and GenUI (Rachana `v1.0.1-ide3`).

## What changes for developers

- **GitHub checks work:** `fast` builds Tools, Rachana and Lake from their tags (nothing from a public registry), packages Drishti,
  runs `docs generate --check`, the licence headers, the docs, Help and About tests on every push and pull request; `windows` runs the
  lake, connector and server suites and the identity tests on Windows.

## Fixed (found by the Windows suite; most matter on every OS)

- Sutra paths are shown to clients in one portable form; Studio's design blocks no longer vanish when another context reloads its Sutras.
- Alerts: pausing, resuming or saving an alert takes the alert's lock, so a running evaluation cannot write the old rule back.
- BI: a stop waits for a running refresh (at most 10 s) so its result is saved.
- Cluster: a peer whose connection times out is unreachable (the next holder is asked, `DRS-5052`), not a slow answer.
- Windows: a file being read can be replaced (`FileReplace`, retried only on Windows); preferences, design store (owner-only),
  the pack registry signing, feeds and compute use one Python setting (macOS feeds now `python3`).

## Known limits

- On Windows, the `drishti-api` module's tests are not yet in the Windows check; two of them show a memory-mapped file cannot be
  replaced while mapped (next release). Disk-cache "lock" warnings on Windows are harmless.
- The `windows` check passes every Java test suite on Windows; its later step that loads a small lake with the Python loader
  (`make_data.py` + `load_rows.py`) writes no trade table there yet (next release). `drishti.py lake demo --engine java` works on Windows.
- The 125-product catalogue in `BANK_DATA_GUIDE` is still written by hand (a generator next release).

# Drishti 2.9.11.i7j: release notes

*A point release on i7i: the IDE launchers can be listed and run from the command line.*
Everything else is as in i7i.

## What changes for developers

- **`launchers --list` and `launchers --run "<name>"`.** `py -3.13 tools\drishti.py launchers --list` prints every launcher, its group and the exact
  command it runs (Maven, Python or JAR Application) with its working folder; `launchers --run "Drishti: run server (demo)"` (the whole name or a prefix
  that names one) runs exactly what the launcher file holds, in its folder and with its environment variables, and returns its exit code. Both read the
  committed `run-configs/*.run.xml` themselves, so the IDE and the command line never drift apart. An unknown or ambiguous name is one
  `[FAIL] launcher "<x>": <why>. Fix: <the --list command>`.
- **PRODUCTION_DEPLOYMENT.md** opens with a ten-step Quick path (dedicated Python 3.13, unzipped wheel pack, the two pip commands, setup, disk guard, units, verify), explains each setup `[FAIL]` with its fix, and ends with a Command line reference; `doctor --acceptance` is said to be demo-only. **IDE_GUIDE.md** gains a "which IDE opens what" table, the launchers' command lines and an IDE-setup and troubleshooting section.

## Known limits

Carried from i7g. On macOS the demo lake may report "locked by another run" and fall back to the Python loader. The server reads a settings
file saved as "UTF-8 with BOM" without its first line (save it as plain UTF-8, Notepad's default; the tools and the console read both).

# Drishti 2.9.11.i7i: release notes

## What changes in the IDEs

- **The launchers are back in `run-configs/` folders (no `.idea` in the source), grouped by IDE, component and purpose: IntelliJ-drishti-build/-run/-test, PyCharm-console-setup/-data/-run/-check;
  the platform's is IntelliJ-platform.** IntelliJ IDEA opens `drishti` and reads `run-configs/*.run.xml` (folders **IntelliJ-drishti-build**, **-run**, **-test**); PyCharm opens
  `drishti\drishti-console` and reads `drishti-console/run-configs/*.run.xml` (folders **PyCharm-console-setup**, **-data**, **-run**, **-check**). No step numbers; Nothing else changes: the same launchers,
  the project interpreter, no fixed SDK path. `.idea/` is git-ignored entirely (your own IDE files).

# Drishti 2.9.11.i7h: release notes

*A point release on i7g: a missing capacity template no longer stops the server, `start` before `setup` refuses, and three messages say the right command.*
Everything else is as in i7g.

## What changes for administrators

- **The capacity planner is read when first used.** A missing part of its template stops only Admin → Capacity (`DRS-1032`, "the capacity template is
  missing <part>"); the server starts. The template's root relationships part is kept in the source as `_rels/root.rels.xml` (no hidden file) and
  written into the downloaded workbook as `_rels/.rels`, as Excel requires: the workbook is unchanged.
- **`start server` with no settings file refuses.** With neither `--settings` nor `~/drishti-envs/dev.ini` of this checkout, and no `--data-dir`,
  it prints one `[FAIL] ... Fix: <the setup command>` instead of starting because a `data/run` folder happens to exist. `--data-dir` still works.
- **Messages.** The demo-lake "Next" text prints the command for your system (`py -3.13 tools\drishti.py ...` on Windows, the running Python
  elsewhere).
- **`doctor --acceptance`** checks the server named by `--server` (it used the default port), and works on a demo stack started in another window
  without `--profile demo`: a demo server says `"profile": "demo"` in `/public/about` (`config/profiles/demo.ini`).

## Known limits

Carried from i7g. On macOS the demo lake may report "locked by another run" and fall back to the Python loader. The server reads a settings
file saved as "UTF-8 with BOM" without its first line (save it as plain UTF-8, Notepad's default; the tools and the console read both).

# Drishti 2.9.11.i7g: release notes

*A point release on i7f: Drishti makes and names no virtual environment, `start` never installs anything, each IDE opens its own project.*
Everything else is as in i7f.

## What changes for administrators

- **One Python, yours, on every system.** Drishti never makes a virtual environment and names none: it runs with `DRISHTI_PYTHON`, else
  `drishti.python` of the settings file, else the Python running the tool. That Python may be the system's, a dedicated one (Linux:
  `/opt/python3.13`), or a virtual environment you made yourself and run Drishti with (or name in `drishti.python`).
- **Drishti never installs Python packages** (not `setup`, not `start`, not the server's compute environments). You install the libraries
  yourself, once: unzip the offline wheel pack into `%USERPROFILE%\drishti-wheels` (`~/drishti-wheels`), then Windows `cd "<drishti>\drishti-console"` and
  `py -3.13 -m pip install --no-index --find-links "C:\Users\<you>\drishti-wheels" -r requirements.txt`; Linux and macOS the same with `python3.13` and `/`
  (or your own Python). **`setup` only checks** the libraries of the Python running it: it prints that exact command when something is missing
  and "Drishti is ready." when all is in order, and writes the settings file, `drishti.python` and the JVM argument files either way. An operating
  system's own Python (PEP 668, *EXTERNALLY-MANAGED*) and a pack for another Python version are one `[FAIL]` line each, never `--break-system-packages`.
- **`setup` writes `drishti.python`** (the Python it ran with) into the settings file: `~/drishti-envs/dev.ini`, or the file `--settings`
  names (a production `/etc/drishti/prod.ini`; then no developer `dev.ini` and no IDE JVM options are made). A value naming a missing
  Python is replaced and said; another Python you named is kept.
- **`start` only starts.** `start console`, `start all`, `stop`, `status` and `run_drishti_web.py` never make an environment and never
  install: the Python is checked first and a missing library is refused at once with the list and the pip command, before anything is
  made (`start all` asks before the server starts). The owner's Windows case (the server started, then the console went to the company
  index and got a 401) cannot recur.
- **Setup's next steps never say `start` while a `[FAIL]` or `[todo]` remains**: the fixes come first, then `setup` again.
- **No `--settings` needed.** Every `tools/drishti.py` command but `setup` takes `~/drishti-envs/dev.ini` by itself when it names this
  folder as `drishti.home`; a command run with a Python that lacks the libraries runs again in the one `drishti.python` names.
- **The server's compute environments install nothing and make no virtual environment**: the workers run with `drishti.python` as it is; a
  library missing or differing from the lock is a clear error naming it and the pip command for the operator.
- **The console run bare** (`run_drishti_web.py` with no arguments, PyCharm's *Run current file*) is the launcher **Drishti: run
  console**: `~/drishti-envs/dev.ini` with the demo profile and the development secrets `drishti.py start all --demo` gives the server,
  each said in one line (*DEVELOPMENT secrets in use (NOT FOR PRODUCTION)*). The development secrets have one source,
  `tools/launch/devsecrets.py`. A console whose secret the server rejects logs one line (*the server rejects this console's secret:
  start both with the same settings ...*) and backs off (5 s, 15 s, 1 min, 5 min) instead of a 401 every second. A Python without the
  console's libraries (for example no `drishti_lake`) stops at once with the `setup` line.
- The feed schedules, the AWS wrappers, the data feeds and the ECS loader image use the one Python.
- **First run, fool-proof** (docs/plans/FIRST_RUN_ROBUSTNESS.md, section D): an old `DRISHTI_*` folder variable (`setx`) naming another
  folder is ignored by every command unless a settings file is named with `--settings`; `start` makes no data folder and stops before setup
  with the setup line; `start --demo` stops when the demo lake is not built; `start all` checks both ports and the console's Python before
  it starts anything and gives the console the server's loopback address; the bare console and the launchers never follow another
  checkout's settings file; every failure is one `[FAIL] ... Fix: <command>` line with a command you can paste (`py -3.13 tools\drishti.py`
  on Windows), an unexpected one a log file, never a traceback; Drishti's own calls never go through a proxy; pip from the pack runs
  `--isolated` (a company `pip.ini` plays no part); the wheel pack zip is found in `%USERPROFILE%\drishti-wheels`, the platform folder or
  Downloads; setup ends with `Drishti is ready.` and a second run changes nothing.
- **`drishti.py doctor --acceptance`** (the launcher **Drishti: check acceptance**): signs in to the console, asks `VAR BANK` through it and
  compares VaR 167,372,692 and ES 210,131,972 with the release's.

- **PRODUCTION_DEPLOYMENT.md** (Linux production): the source zip built with `build_all.py`, the py313 wheel pack, a dedicated Python
  3.13 prepared by the operator, `setup --settings /etc/drishti/prod.ini`, systemd, TLS, backups, upgrades.

## What changes in the IDEs

- **Each IDE opens its own project and sees only its own launchers**, in that project's `.idea/runConfigurations/` (of `.idea` only that
  folder is committed). IntelliJ IDEA opens `drishti`: **Drishti-java 1 Build**, **2 Run**, **3 Test**; PyCharm opens `drishti\drishti-console`:
  **Drishti-python 1 Setup**, **2 Data**, **3 Run**, **4 Check** (with the new **Drishti: check setup** and **Drishti: check acceptance**), which
  reach the install folder as `$PROJECT_DIR$/..` and run on the project interpreter you choose (*Settings → Project → Python Interpreter*:
  the Python setup prepared; Cancel PyCharm's offer to create a virtual environment). No launcher names an interpreter path. VS Code keeps
  one workspace with both.
- The PyCharm setup launcher is **Drishti: setup** (it checks the libraries and installs nothing); the two *system Python* ones and the *package index* one are gone.
- **Without an IDE**: every step on the command line, Windows and Linux, in QUICKSTART_DEVELOPERS.md section 3.1 and IDE_GUIDE.md section 11.

## What changes for developers

- `procs.tools_python` is the one Python resolver; no tool holds an environment's folder name except as an ignore pattern (a user's own
  environment in the tree is never packed or scanned), and `tools/test_no_venv.py` fails on any other. The drill and the Java tests take
  their Python from `DRISHTI_PYTHON` / `-Ddrishti.compute.test.python`, passed in from outside, else `python3` on the PATH.

## Known limits

No site-configuration overlay folder yet: what Admin saves goes into the release's `config/`; compare it on an upgrade
(PRODUCTION_DEPLOYMENT.md). Carried from i7d: where Program Files is not writable, pip falls back to the user's own folder; the server's
pivot Python workers start Python isolated (`-I`) and do not see it.

# Drishti 2.9.11.i7f: release notes

*A point release on i7e: `setup` can no longer write into another folder, and nothing is left for you to rename or delete by hand.*
Everything else is as in i7e.

## What changes for administrators

- **An old settings file is moved, never followed.** When `~/drishti-envs/dev.ini` (Windows `%USERPROFILE%\drishti-envs\dev.ini`) names
  another copy's `drishti.home` (or names none and a folder outside this checkout), `setup` moves it into a dated folder of the settings
  folder, `drishti-envs\replaced-YYYY-MM-DD-HHMM`, writes a fresh one for this checkout and says so in one line. The same for a JVM
  arguments file (`jvm-demo.args`, `jvm-qa.args`, `jvm-samples.args`) that differs from what setup writes now. Nothing is lost, nothing is
  overwritten, and identical files are left alone. A `dev.ini` that names this checkout is kept as it is, with your own lines and a data
  folder you chose elsewhere (setup says so and makes nothing there unless you pass `--data-dir` again; it adds only `drishti.python`,
  once). `setup --check` says what it would move and moves nothing; `--settings <old dev.ini> setup` works too. A file another program
  holds open is a `[FAIL]` line naming it, never written over. The i7e rename-it-yourself step is gone.
- **`launchers --machine` works the same way**: a JVM arguments file that differs is moved into a dated folder first, and an old
  `dev.ini` is named in a WARNING.
- **Setup makes no folder outside this checkout,** the settings folder and a `--data-dir` you pass (it is recorded in the new `dev.ini`).
  The JVM arguments files only name their folders; setup makes them under the data folder it resolved.
- **The settings file beats the environment** in the Python tools and the console, as it already did in the server: explicit option, then the settings
  file, then the environment, then this checkout, for every folder. A `DRISHTI_HOME`, `DRISHTI_DATA_DIR`, `DRISHTI_MODULES_HOME`,
  `DRISHTI_LIB_PATH` or `DRISHTI_TMP_DIR` left by an old `setx` that names another folder is shown by setup as a WARNING (*ignored: your
  settings file wins; you may delete it in Environment Variables*) and never used.
- **Warn, never refuse, at run time.** The server, the console and the tools WARN when a settings file names another folder's
  `drishti.home` (the warning says to run setup) and still run: the server and the console on that folder, the tools on their own
  folder (they never drive another install; `--home` naming one is still refused). The same for a `DRISHTI_HOME` naming another
  folder. A `DRISHTI_TMP_DIR` outside the checkout that does not exist is a WARNING and the default temp folder is used.
- The deployment guide no longer tells you to `setx DRISHTI_HOME` or `DRISHTI_DATA_DIR`: the folders live in the settings file.

## What changes for developers

- The Module SDK parent pom takes `drishti.home` only from `-Ddrishti.home=` (no `${env.DRISHTI_HOME}` default); a guard test fails when
  any `pom.xml` reads `${env.DRISHTI_*}` or `${user.home}`.
- `javacmd.launch_roots` is the one Python resolver, in the Java order; `settingsfile.apply_roots` lets the file win;
  `launchers.machine_files` renders the JVM arguments files without writing or making anything.

## Known limits

Carried from i7d (below): where Program Files is not writable, pip falls back to the user's own folder; setup, PyCharm and the
console see it, but the server's pivot Python workers start Python isolated (`-I`) and do not. Use a Python the user can write to, or have
IT run step 4 as administrator.

# Drishti 2.9.11.i7e: release notes

*A point release on i7d: the IDE launchers are grouped by language, the loader asks for its file, and setup checks an old settings file.*
Everything else is as in i7d.

## What changes for administrators

- **`setup` checks an existing `dev.ini`.** When its `drishti.home` names another folder than this checkout, `setup --check` shows
  `[FAIL] settings file` and `setup` a `[WARN]`, both saying: your settings file `…\dev.ini` points at `<other folder>`, not this one: rename
  it (`ren …\dev.ini dev-old.ini`) and run setup again. The file is never overwritten.
- **The server, the console and every tool print a WARNING** at start when the settings file names a `drishti.home` other than the
  folder they are installed in (an old `dev.ini` from an earlier copy); they still start, using that folder, and the warning says how to
  replace the file.
- **pytest is no longer a runtime requirement** of the console (it stays in `requirements-test.txt`): setup and the offline wheel packs
  install one library less.

## What changes for developers

- **Launchers are grouped by folder.** One `run-configs/` folder is read by both IDEs: every Maven and JAR Application launcher is in the
  folder **Drishti-java** (IntelliJ), every Python one in **Drishti-python** (PyCharm). Each IDE shows the other's folder as not runnable
  (a red cross): that is expected. `tools/launch/launchers.py` and `launchers.yaml` generate this; their tests and docstrings are current.
- **Drishti: run loader (file into the lake)** asks for the file when it runs (`$Prompt$`); it no longer names a file of one person.
- **VS Code workspace**: `${userHome}` for the home folder, `py -3.13` on Windows (per-OS commands), no Linux-only interpreter or JDK path
  (the JDK is `JAVA_HOME`); the loader task asks for the file.
- The guides' examples carry no personal or old-layout paths (the platform layout, `IdeaProjects/drishti-platform/drishti`).
- IDE_GUIDE, CLI_REFERENCE, DEVELOPER_GUIDE and OPERATIONS_GUIDE describe the one `run-configs/` folder.

## Known limits

Carried from i7d (below): where Program Files is not writable, pip falls back to the user's own folder; setup, PyCharm and the
console see it, but the server's pivot Python workers start Python isolated (`-I`) and do not. Use a Python the user can write to, or have
IT run step 4 as administrator.

# Drishti 2.9.11.i7d: release notes

*A point release on i7c: setup no longer needs the package index.* Everything else is as in i7c.

## What changes for administrators

- **Setup installs only what is missing** and never runs pip when every library is already installed (the Lake wheel included, at its pin).
- **When pip fails, setup says why in one sentence** (the index rejected the login, 401/403, naming its host; the index could not be reached
  or its certificate is not trusted; the index lacks `name==ver`), then prints the missing libraries as one copy-ready `py -m pip install ...`
  line. pip's own output is always shown.
- **Setup installs and `--check` verifies both** `drishti-console/requirements.txt` and `config/compute/locks/python.lock` (the compute pool's environment: numpy, pandas, pyarrow, scipy, ...), the Lake wheel first; a missing pin names its file, and two files that disagree on a pin stop setup in words naming both.
- **`--wheels <folder or wheel-pack .zip>`** for `setup`, `setup venv`, `setup libs` and `setup --system` (and `DRISHTI_WHEELS`): installs only
  from that folder (`pip --no-index --find-links`), the Lake wheel first; a wheel the folder lacks is named and nothing is installed.

## What changes for developers

- PyCharm launcher **Drishti: setup (system Python, offline wheels)** (`--wheels $USER_HOME$/drishti-wheels`); VS Code workspace regenerated.
- Spotless uses `lineEndings` UNIX: `spotless:check` accepts the repository's LF files on Windows without git.

## Known limits

Carried from i7c (below), and one more: where Program Files is not writable, pip falls back to the user's own folder; setup, PyCharm and the
console see it, but the server's pivot Python workers start Python isolated (`-I`) and do not. Use a Python the user can write to, or have
IT run step 4 as administrator.

# Drishti 2.9.11.i7c: release notes

*A point release on i7b: the Python set-up is split, and the server's Python work finds the interpreter from one setting.* Everything else is
as in i7b.

## What changes for administrators

- **`tools/drishti.py setup` is split in parts**: `setup drishti` (settings folder, `dev.ini`, data folder, JVM files, Java, jar and module
  checks), `setup venv` (`drishti-console/.venv`: the pinned Lake wheel first, then `requirements.txt`), `setup libs` (the same libraries
  into the current Python, no venv) and `setup --system` (drishti plus libs, for machines that forbid a `.venv`). `setup` alone is drishti
  then venv; `--skip-venv` is `setup drishti`.
- **`--check` verifies the libraries** name by name (version specs and the Lake wheel's pin) and exits 1 naming what is missing.
- **`drishti.python` is written once** into `dev.ini` by setup (never over an existing value). The server uses it for the feeds' Run now, the
  compute pool and the pivot Python functions when their own setting is blank. Precedence (`PythonSetting`): `DRISHTI_PYTHON`, then the work's
  own setting, then `drishti.python`.
  `drishti.py start console` (and `start all`) runs the console on it too, so a machine with no `.venv` starts the console with no
  environment variable to set (`--python` or `--reinstall` still ask for the `.venv`).
- **pip on Windows uses the Windows certificate store** (`--use-feature=truststore` before pip 24.2), so machines behind a TLS-inspecting proxy install.

## What changes for developers

- Two PyCharm launchers, **Drishti: setup** and **Drishti: setup (system Python)**.
- IDE_GUIDE 2.3 (no `.venv` allowed: `setup --system`, the libraries into the system Python, System Interpreter) and 9.5 (from the release
  zip: the platform's IDE_GUIDE.md and the clean-install launcher, then this guide's launchers).

## Known limits

Carried from i7b unchanged (below).

# Drishti 2.9.11.i7b: release notes

**Drishti is one of five.** The language, the lake, the screens' libraries and the shared utilities are products of their own, in their own
repositories under github.com/drishti-platform; Drishti uses them as jars and bundles. The versions that go together are in the index
repository's COMPATIBILITY.md.

## What changes for administrators

- **Loading, reading and upkeep go through Drishti Lake**: one loader (Java and Python) with the guards `future-days`, `zone`,
  `max-drop-share` and `force-drop`, one archive rule, `lake maintain` for retention, compaction, checkpoints and vacuum (no delta-rs), the read
  API; vectors are stored as numbers in columns with a `{"$vector": NAME}` reference; the lake files' roots are under `${lake.data.dir}`.
- **Get and build the code**: the platform's source bundle, or `clone_all.py` and `build_all.py` of the index repository; the products install
  into `~/.m2` from their tags in the order tools, Rachana, Lake, Drishti.
- **Operator commands are Python only** (`tools/drishti.py`); no shell script and no `.exe` on Windows.
- **IDE launchers** follow one standard across the platform (`Drishti: build all`, `Drishti: run server (demo)`, one `run-configs/` folder); VS Code has
  a guide and a workspace file.

## What changes for developers

- Rachana (one language level, `rachana: 1`), Drishti Elements, Drishti Lake and Drishti Tools are consumed from tags; Drishti no longer carries its own
  copies of the Sutra compiler, the live-table engine, the renderer, the Delta and Iceberg protocol code, the aggregate kernel or the `.xlsx` writers.
- The developer quickstart, the deployment and QA guide, and the IDE guide (now with VS Code) are rewritten for this layout.

## Known limits

- **BI wizard:** a model the wizard saves is not yet offered in the report designer's dataset picker right after it is saved. Reports draw as before.
- **Workbench:** a table's `limit` is edited in a text box (it takes a number or a control reference), and a refused edit in the YAML tab does not yet show its problem line.
- **Admin pages:** the Connectors and Bindings pages differ slightly from their approved pictures; nothing they show is wrong.
- **Iceberg lakes:** building an Iceberg lake with the Python tools failed once on a heavily loaded machine; Delta lakes are not affected.
- **Elements:** a row click that sets a control and remembered control values are not drawn yet in embedded screens.

# Drishti 2.9.11.i7a — release notes

*Released 2026-11-17.* **Modules end to end: a module is a file.** Each module ships as a verified `.dmod` package in
`<home>/modules`, beside one server jar; installing, upgrading or removing a module is copying a file and restarting. The version
shown everywhere is `2.9.11.i7a`; the release tag is `v2.9.11.i_7a`.

## What changes for administrators

- **Build:** `python tools/drishti.py build all` builds the server jar and every module package; `build jar` alone says which modules
  are missing or stale. A server or cluster refuses to start on a package older than its module's source, naming the module and the
  command that fixes it.
- **The old deployment system is gone**: the module store, plans and four-eyes approvals, staging, hot swap, tombstones and the
  Admin deploy screen. **Admin → Modules** now shows every module and, in a cluster, a nodes × modules matrix of the content each node
  booted, with a warning when nodes disagree and the commands to install or upgrade.
- **`python tools/drishti.py module verify`** is the one verifier (in the server jar); `module pack` is the Python packer.
- **Kernel libraries always win**: a module's own copy of a library the kernel ships is ignored and named in a warning (verify, log,
  Health).
- **Cluster stack:** nodes switch off connectors whose tables their lake does not hold, and build their lakes to the business today.
- **An SDK folder** (`python tools/drishti.py build sdk`) lets a partner build, test, pack and verify a module without Drishti's source.

## What changes for readers

- **The genomics showcase works on an installed server** (the module's server code now ships), and its screens say what failed
  instead of waiting forever. Stacks can offer the **Research** lens (*Open Drishti Research*).
- **World economy reads work on an installed server.** IMF-derived figures stay internal: they are never in the shipped package.
- **FORM rules are checked by the server as people type**; the browser holds no rule code.
- Fixes: ids containing `/` in the command line tools; a first save of a BI board under load; a rare stale read right after a
  write-back correction was applied.

## Known limits

- One Spring context for kernel and modules was dropped by design: each module keeps its own child context.

## Upgrading an install of i6

1. `git pull` (or unpack the release); then `python tools/drishti.py build all` (not `build jar`).
2. Restart the servers, then the consoles. A cluster rebuilds each node's synthetic lake on its first start (about 13 minutes per lake).
3. Leftover folders of the old module store under `<data>/modules` are reported at start and can be deleted.


## The previous release: 2.9.11.i6

*Released 2026-11-17.* **The console draws what the server decides (the thin console), Drishti Elements 2.4.0 with one version for
every library, and the genomics showcase: a linked cohort board and a protein-engineering workbench over two seeded data packs.** The
version shown everywhere (About, the console footer, the image tags, the jar's name) is `2.9.11.i6`, read from `.mvn/maven.config`;
the release tag is `v2.9.11.i_6`.

### What changes for administrators

- **The console reads no pack, module, lens or distribution file.** It asks the server (`GET /api/v1/console/bootstrap`,
  `GET /api/v1/me/console`). **Upgrade the servers before the consoles**; `tools/rolling.py` does so. Console settings removed:
  `packs.enabled`, `distributions_dir`, `module_manifests_dir`, `lens.dir`, `builder.max_*`, `under_construction.file`, `ai.*`, `mcp.*`,
  `retry.*` (each now the server's). `trading.people` moves to the server as `drishti.trading.people`.
- **AI is hidden and off** in this release (`drishti.ai.enabled`, off as shipped; Admin → Health says *AI: off*).
- **The tools read the Java resolver's answer** (`resolve --json` in the server jar): every Python tool and generator needs a built jar
  (`python tools/drishti.py build jar`). Site overrides of module files (`drishti.overrides.dir`) now reach these tools too.
- **A fixed business "today"** for a server whose data ends on a known date (`drishti.business-date.today`, environment
  `DRISHTI_BUSINESS_TODAY`; blank as shipped, so the clock's today).
- **Admin → Lakes on a console away from the server's machine** says so and lists the server's read-only lakes instead of offering
  lake scripts.
- **The demo lake has 103 tables** (89 in i5); the two showcase packs are opt-in.
- **`start cluster <name>`** refuses a name that is no node or console, listing the names there are.

### What changes for readers

- **The genomics showcase** (`GWAS RESPONSE`, `PROTEIN HLXK7`, `DESIGNS HLXK7` in Drishti Genomics or Drishti All): the association plot,
  the cohort matrix, the map of samples and the variant lollipop linked by one selection; the mutational scan, the structure in 3D and
  the design campaign. Load its data with `python tools/drishti.py lake demo --only genomics-showcase,protein-engineering`. The record
  words of the two packs are `ASSOC`, `PROT`, `DESIGN`, `SGENE`, `SSAMPLE`, `SVARIANT`, `VCALL`, `CNV`, `PATHWAY`, `RESIDUE`, `DMS`,
  `CONTACT`, `DMUT`, `DROUND`.
- **Drishti Elements 2.4.0**: new chart kinds (radar, violin, ridgeline, curve, density, segmented scatter, matrix, lollipop, 3D trace),
  the dock layout, the command palette, master-detail grid rows, what-if inputs and the query builder.

### Known limits

- A FORM's rules are still evaluated twice, in the browser (`drishti_form-expr.js`, as people type) and on the server (`FormExpr`); one
  home is planned for i7.

### Upgrading an install of i5

1. `git pull` (or unpack the release), then `git clean -fdX modules/` as for i5.
2. `python tools/drishti.py build jar`, then restart the servers, then the consoles.
3. Remove the console settings listed above from your console settings file; set the server's `drishti.trading.people` if you used
   `trading.people`.


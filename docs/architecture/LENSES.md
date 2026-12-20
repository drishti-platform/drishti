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
# Lenses: the product view of every lens

Status: product description

This is the internal product document of Drishti's lenses, for the people who plan and build them. A **lens** offers one person a focused
Drishti on a full instance (`drishti.lenses`, shown in Views and Home); run as `drishti.edition`, the same lens turns a whole
instance into a focused product. How an administrator sets lenses up, switches, customises and white-labels them is
[ADMIN_GUIDE.md section 12 onwards](../guides/ADMIN_GUIDE.md#12-what-a-lens-is) and is not repeated here. This document holds, per lens, what it answers today (linking the guide that describes it), then the design of the lens mechanism itself
([section 3](#3-the-lens-mechanism-the-design)). Who uses the Market and World lenses, their gaps and the panels not built yet are in
[docs/plans/LENSES_PROPOSALS.md](../plans/LENSES_PROPOSALS.md); the Risk, Trading and cube lenses belong to a domain application and are documented there. A module that brings its own lenses documents them in that application's own documentation.

## Contents

- [1. Market lens](#1-market-lens)
- [2. World lens](#2-world-lens)
- [3. The lens mechanism: the design](#3-the-lens-mechanism-the-design)

| Lens | For | Status | Section |
|---|---|---|---|
| **Drishti Market** | the market-data team: curves, surfaces and fixings, and their quality | built | [1](#1-market-lens) |
| **Drishti World** | macro, research and context users: economies, markets, companies and funds from public data | built | [2](#2-world-lens) |

The lenses of the modules that are on are offered by default (`drishti.lenses: default`). Shared material is written once and referenced (the lens menus
are in [LENSES_PROPOSALS.md](../plans/LENSES_PROPOSALS.md)).

## 1. Market lens

**Built.** "Market data in one product: curves, fixings, FX, volatility surfaces and cubes, credit curves, equities,
inflation, commodities, bonds and correlations"
([`modules/market_data/lenses/market.yaml`](../../modules/market_data/lenses/market.yaml)). The lens opens the market-data analyst's Home; set-up and running: ADMIN_GUIDE.md section 16.3; every kind and field: the
[market_data pack README](../../modules/market_data/packs/market_data/README.md). 

### 1.2 What it answers today

| Need | Status | Where |
|---|---|---|
| Rates (`CRV`, `REPO`, `IRV`, `CPV`, `FIX`, `INF`, `INFC`); FX (`FX`, `FXF`, `FXV`); credit and bonds (`CDS`, `BND`); equities and commodities (`EQ`, `EQX`, `DIV`, `EQV`, `CMD`, `CMDC`, `CMDV`); correlation sets (`CORR`) | **Built** | `market.yaml` `commands.allow`; [market_data README](../../modules/market_data/packs/market_data/README.md) |
| Holiday calendars and issuers (`CAL`, `ISS`) | **Loaded, hidden** (the checks use calendars). **Decided:** show them in Market | ADMIN_GUIDE.md section 16.3 |
| An item's history; query by form | **Built** (the pack's `history:` block) | [DATA_ARCHITECTURE.md](DATA_ARCHITECTURE.md#2-history-queries-an-entity-over-time) |
| Biggest moves in σ of each item's own history; a curve against a week ago | **Built** (per pillar and decomposed: not built) | section 1.2.1 |
| Quality checks: stale, gaps, discount factors and forwards, vol surfaces | **Built** (jumps, two sources, grids, completeness: not built) | section 1.2.2 |
| Late loads by expectation | **Built** for loads (not per id) | [DATA_GUIDE.md section 8](../guides/DATA_GUIDE.md#8-expectations-and-late-data) |
| Monitors and alerts on numbers | **Built** (`market.yaml` `features`) | [USER_GUIDE.md](../guides/USER_GUIDE.md#alerts-on-numbers) |

#### 1.2.1 The Home

The lens opens the market-data analyst's Home (`/home`, [ROLE_HOME_SUTRAS.md](ROLE_HOME_SUTRAS.md)): the four tiles, the biggest moves, the USD curve and the data checks, each the pack's own answer through the home tables.

#### 1.2.2 The quality checks

| Check | Rule | Status |
|---|---|---|
| Stale | `AS_OF` older than the business date by more than `quality.stale-days` (2 business days); other kinds by their latest load | **Built** |
| Gaps | a curve missing a tenor every other curve of its type has (types of three or more) | **Built** |
| Discount factors and forwards | a DF not falling with maturity or outside (0, 1]: critical; a negative forward: warning | **Built** |
| Vol surfaces | a vol at or below zero; ATM total variance falling with expiry (FX, equity) | **Built** |
| Jumps over n σ | — | **Not built** |
| Two sources disagreeing | — | **Not built** |
| Calendar and smile checks on commodity, cap and swaption grids | — | **Not built** |
| Completeness against an expected list | — | **Not built** |

On the committed demo every check is clean; the checks are proved on crafted bad data.

## 2. World lens

**Built.** "The public-data packs in one product: economies and regions, news and quotes, US companies and filings, legal entities
(GLEIF), funds and ETFs" ([`config/lenses/external_data/world.yaml`](../../config/lenses/external_data/world.yaml)). It is **context**: none of its packs links into a site's own data. The lens opens the economist's Home; set-up:
ADMIN_GUIDE.md section 16.4. **Licensing first:** the IMF figures, Yahoo prices and Google News headlines
are **internal only**, shown inside the organisation; any showing outside needs a decision first
([WORLD_DATA_GUIDE.md section 19.9](../guides/WORLD_DATA_GUIDE.md#199-licences-and-internal-only-data)). 

### 2.2 What it answers today

| Need | Status | Where |
|---|---|---|
| About 200 economies (output, growth, prices, jobs, debt, external balance); governments, parties, office holders, elections; social and governance indicators (`ECON`, `MACRO`, `FCST`, `LABR`, `FISC`, `SOCI`, `JUR`, `PARTY`, `OFFC`, `ELEC`) | **Built** (World Bank, IMF, CIA World Factbook, UNDP, WGI); elections' next date is free text | [world-economy README](../../modules/external_data/packs/world-economy/README.md) |
| IMF forecasts with their vintage (`FCST`, `VINTAGE`) | **Built**, internal only | same |
| Country groups (World Bank regions, income groups, the World), GDP-weighted (`ECG`, `macro-groupings`) | **Built**; G7 and G20 are member lists in the Home's script | same |
| Regional economies (`REGE`) | **Built**, illustrative ("not for reporting") | same |
| Fifteen news topics and twenty companies with headlines; live quotes (offline: a captured snapshot) | **Built**, Google News and Yahoo, internal only, quotes off until enabled; index levels and FX not in the snapshot | [news-and-markets README](../../modules/news_and_events/packs/news-and-markets/README.md) |
| S&P 500, Nasdaq-100, Dow 30 and the US, Canadian and UK banks filing with the SEC: filings, ten years of XBRL financials, LEI, SIC, index membership (`USEQ`, `FACT`, `FILING`, `EDGAR`) | **Built**; index weights, levels and GICS not shipped; prices live only (`PXH`, off by default, internal only) | [us-equities README](../../modules/external_data/packs/us-equities/README.md) |
| LEI records, groups (ultimate parent and up to 50 consolidated entities), relationships, mappings, late renewals (`LEI`, `LEIG`, `LEIR`, `LEIC`, `LEIM`); company and LEI linked both ways | **Built**, CC0 | [gleif README](../../modules/reference_data/packs/gleif/README.md) |
| The 200 largest US funds and ETFs: holdings, derivatives and counterparties, flows, returns, N-CEN facts; who holds a company, what tracks an index (`FUND`, `HELD`, `TRACK`) | **Built**, public domain; newest N-PORT only; no NAV history | [funds README](../../modules/external_data/packs/funds/README.md) |
| BI: `world-economics-economies`, `region-economics-regions` and their reports | **Partly built** (companies, funds, entities: not built) | `world.yaml` `bi` |
| One standalone refresh script per pack (`status`, `refresh --dry-run`, `refresh`) | **Built** | [WORLD_DATA_GUIDE.md section 19.2](../guides/WORLD_DATA_GUIDE.md#192-the-feeds) |
| A lens beside the others on a full instance (`drishti.lenses: default`) | **Built** | [ADMIN_GUIDE.md section 14](../guides/ADMIN_GUIDE.md#14-offer-lenses-to-people) |
| A change feed ("since yesterday"); news relevance; a coverage list; hiding internal-only sources | **Not built** | the plan's World proposals |

#### 2.2.1 The Home

The lens opens the economist's Home (`/home`, [ROLE_HOME_SUTRAS.md](ROLE_HOME_SUTRAS.md)): the freshness of the public sources and, where the economy tables are served, the indicators, the calendar and the headlines.

#### 2.2.2 Sources and licensing

| Source | Pack | Licence | Internal only | Used for | Cadence |
|---|---|---|---|---|---|
| World Bank WDI and WGI | world-economy | CC BY 4.0 | no | economies, indicators, labour, regions, governance | monthly to yearly |
| **IMF World Economic Outlook** | world-economy | reuse with attribution; commercial use needs the IMF's permission | **yes** | forecasts; fiscal debt and net lending | April, October |
| CIA World Factbook | world-economy | public domain | no | governments, office holders, elections, parties | irregular |
| UNDP HDI | world-economy | CC BY 3.0 IGO | no | social indicators | yearly |
| **Google News RSS** | news-and-markets | headlines belong to their publishers; no redistribution | **yes** | news | continuous |
| **Yahoo Finance** | news-and-markets, us-equities | unofficial endpoint; terms forbid redistribution | **yes** | quotes, the snapshot, price history | live; the snapshot by capture |
| SEC EDGAR, N-PORT, N-CEN, prospectus data | us-equities, funds | public domain; EDGAR fair access (the scripts honour its rate limits) | no | filings, XBRL facts, funds | daily; quarterly |
| Wikidata, Nasdaq Trader | us-equities, funds | CC0; public directory | no | company facts, tickers | on refresh |
| GLEIF | gleif, us-equities, funds | CC0 | no | LEIs, relationships, mappings | daily |
| Index levels | the Yahoo snapshot | the index owner's terms | **yes** | index levels | by capture |
| G7, G20 membership | world-economy | public fact | no | groups | on change |

Every source at a glance: [WORLD_DATA_GUIDE.md section 19.11](../guides/WORLD_DATA_GUIDE.md#1911-every-external-source-at-a-glance). The committed
IMF forecasts and the Yahoo and Google snapshot are for internal demos; before any external or client use, rebuild without them or get
permission. Nothing World shows from Yahoo may be redistributed, screenshots in external decks included. World needs no site data of its own.

## 3. The lens mechanism: the design

Drishti stays one product with one code base; a lens is a named bundle of settings. The site's configuration wins over the lens file key by
key, so a site adjusts one item without forking. Switching is a configuration change (and, for the instance's lens, a restart), never a
code change. The administrator's view of the same mechanism (the two uses, the settings, the shipped lenses) is
[ADMIN_GUIDE.md section 12](../guides/ADMIN_GUIDE.md#12-what-a-lens-is).

### 3.1 What a lens changes

| Area | How |
|---|---|
| **Packs** | no list: `drishti.packs.enabled` defaults to the word `default`: the distribution's packs, else the kernel's (`kernel.yaml` `kernel.packs`) and every module's that is on: every shipped pack is on by default (the word may stand in a list: `default,my-pack`); `allow-only` refuses other packs at start, in Admin → Packs, Deploy archive, the registry and the folder watcher (`403 DRS-1017`) |
| **Commands** | a command allow-list, separate from kind access (`EditionCommands`): hidden from the command line, `FUNC`, the type-ahead, the packs' examples, the entity page and search (`404 DRS-4023`); the engines still read every kind. The reserved and console words switch on and off, with their pages |
| **Menus** | `drishti-console/config/sitemap.yaml`: every menu item and footer link with an id and `requires:` (`admin`, `bi`, `designer`, `edition`, `feature:<name>`, `word:<WORD>`, `admin-page:<id>`, `pack:<name>`, `cmd:<WORD>`, `route:<path>`, `module:<id>`, `engine:<id>`); the lens lists what it shows per menu; with more than six menus the labels fold to icons on narrow screens |
| **Features** | `config/distributions/kernel.yaml `features:`` maps each feature a lens names to the flags of each side (console `features.build`, `forms`, `datamap`, `workspaces`, `monitors`, `alerts`, `lakes`, `reports`, `collaboration`, ...; the engine switches `drishti.engines.<id>.enabled`) |
| **Home** | `home.sections` switches the product's sections off; the Home the lens opens; the registry's cards and chips, each shown while its function is on |
| **Help and Knowledge** | sections and Knowledge pages follow the lens (Knowledge pages tagged by pack in `help.yaml`), pack guides follow its packs, unlisted slugs refused (`help.unlisted-slugs: refuse`) |
| **Admin** | tabs, menu items and routes follow `admin.pages`; a hidden one answers 404 |
| **BI** | reduced to the lens's datasets and models (`EditionBi`, applied in `ItemService`): a report or board follows its dataset or model, in the catalogue and by id |
| **Branding** | the console takes the server's product and tagline from its about answer (the console's own `ui.product` still wins); `ui.logo`, `ui.favicon`, `ui.apple_touch_icon`; a generated `/manifest.webmanifest`; `{product}` in Help titles and summaries |
| **Static files** | a module's scripts and styles are served to a person in a lens only when that lens uses the module (the World lens gets no file of a module it does not use) |

### 3.2 How each side reads it

- **Server.** `EditionEnvironmentPostProcessor` (`drishti-packs`, right after the configuration files are read, before the packs'
  post-processor) loads the file as one property source placed **just above the product's own `application.yaml` and below everything the
  site sets** (application.local.yaml, the packs overlay, environment variables, arguments). It holds the file's keys under
  `drishti.edition-spec.*` and the settings the lens presets: `drishti.packs.enabled`, `drishti.branding.product`/`tagline`, each feature's
  flags (through `features.yaml`), the raw `server:` block. A preset of a setting the product writes as `${VARIABLE:default}` keeps the
  variable, so `DRISHTI_PACKS` set still wins. `Editions.of(env)` gives the `Edition` record every server class asks; blank gives
  `Edition.NONE`, which answers "allowed" to every question. `Editions.file` finds `<lens>.yaml` in the folder or one of its module folders;
  a missing file or a name that is not a plain word stops the start with what to do. `Editions.lenses` reads each name of `drishti.lenses`
  from its file alone; `EditionContext` applies a person's lens per request (`X-Drishti-Lens`).
- **Registry.** `drishti-registry` reads every jar's `META-INF/drishti/lenses.yaml` and the site's `config/access/lenses.yaml`; a lens is
  offered while its modules are on, and `GET /api/v1/modules` tells each person the lenses open to them with their modules, functions,
  cards and chips, and the functions off.
- **Console.** The console learns the instance's lens, the lenses offered, and the product name and tagline from `/public/about`, at start
  and on every check of `core/backend_watch.py`; it reads the same file and puts its presets as a settings layer between `application.yaml`
  and the site's own; the site's `edition:` block overrides the file key by key. `core/edition.py` answers every "is this shown?" question
  (with `core/modules.py` for modules and functions, and `core/engines.py` for compute engines); `core/edition_gate.py` answers 404 for a
  hidden page; `routes/edition_routes.py` opens, switches and leaves a person's lens.
- **Who sees a lens.** `lens.roles` in the console's configuration is read and is the hook for role-based access; grants and denials of
  lenses per role belong to the access model ([the access model](KERNEL_AND_MODULES.md#19-the-access-model-licence-module-lens-function-permission), the domain modules part section 8).

### 3.3 Decisions (product owner)

1. Lenses are lenses of modules: a lens is offered only while its modules are on, and a card or chip only while its function is.
2. Branding: Drishti's name and eye kept; the product name is the lens's title; white-labelling through site configuration.
3. BI is reduced to the lens's datasets and models.
4. Commands are hidden, never renamed.
5. Fully clustered: one value on the servers; the console learns it from the about answer.
6. Each shipped lens opens a Home, drawn from the engines' and packs' own answers; a figure the data cannot give is left out or
   labelled, never invented.
7. With no instance lens Drishti is the full product of the modules that are on.
8. A person's lens hides and does not secure; who may open a lens is the access model's.
9. The default lenses offered are those of the modules that are on (`drishti.lenses: default`); a lens file may say `offered-by-default: false`.
10. The IMF and Yahoo data in World are shown inside the organisation; outside it needs a decision.

### 3.4 Tests

| Test | What it proves |
|---|---|
| `EditionsTest` (drishti-packs) | the default list is the one file; the layer's place; presets; a site variable still wins; a missing file stops the start; lenses; packs by module |
| `SettingsTest` | several lenses offered, set and read back through `/api/v1/me/settings`, switching, others unaffected |
| `test_edition.py` (console) | the full product unchanged; every surface under each lens; the Home each lens opens and the remembered choice; the role hooks; "my" scoping; the lens for one person and not another; no lens with an instance lens; logo, favicon, manifest |
| `test_lens_menus_browser.py`, `test_public_sector_browser.py` | the menus in a browser, at phone and desktop widths, in every theme |


---

*Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
Proprietary and confidential. Unauthorised copying, use or distribution is prohibited.*

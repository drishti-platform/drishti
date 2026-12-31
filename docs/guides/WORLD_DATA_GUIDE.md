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
# World and public data: funds, external feeds, public sector

The public data of the world packs: companies, economies, funds and ETFs, entities and news, and the government data and free news of the public
sector. Each part says what the data is, where it comes from, how to refresh it and what it may be used for. The last two parts are
the worked example, on the committed data.

**The daily routine, on one page, for Windows and Linux:** [tools/loaders/external/README.md](../../tools/loaders/external/README.md) (reference, statistics and market feeds) and [tools/loaders/news/README.md](../../tools/loaders/news/README.md) (news and events); the engine behind them is [tools/loaders/common/README.md](../../tools/loaders/common/README.md). This guide is the depth behind them.

## Contents

- [Funds and ETFs](#funds-and-etfs)
- [External data feeds](#19-external-data-feeds)
- [Public sector: government data and free news](#20-public-sector-government-data-and-free-news)
- [Worked example: from a feed to a screen](#21-worked-example-from-a-feed-to-a-screen)

## Funds and ETFs

The `funds` pack puts the **200 largest US mutual funds and ETFs** by net assets on the terminal, with their holdings, from
SEC public data: what each fund holds and how much (Form N-PORT), who runs, holds and audits it (Form N-CEN), what it costs and how
it did (the prospectus risk/return summary). The funds link to the rest of Drishti: a holding opens its company (`USEQ`), a company
lists the funds that hold it (`HELD`), an index lists the funds that track it (`TRACK`), an LEI opens its GLEIF record (`LEI`).

This guide has three parts. **Part I** is how to use it: the FUND page and its tabs, the funds holding a company, the funds tracking an
index, the commands, the command line and the API, worked through on the committed data. **Part II** is the data contract of every
kind: every column with its type, key, source in the SEC's tables and an example. **Part III** is where the data comes from: each
source and its licence, how the 200 are chosen, the refresh script on Linux and Windows, the gzipped snapshot and offline use. The
hands-on companion is [the worked example](#21-worked-example-from-a-feed-to-a-screen); the words (NAV, share class, look-through, active share, overlap)
are explained in [Knowledge: Companies, funds and ETFs](../knowledge/world.md#1-companies-funds-and-etfs).

All figures below are from the committed snapshot: N-PORT reports dated 2026-05-31 to 2026-07-31 (the SEC's 2026 Q3 data set), retrieved
on 2026-10-26.

### Contents

Part I · Using it

1. [Turning the pack on](#1-turning-the-pack-on)
2. [The FUND page: the fact sheet](#2-the-fund-page-the-fact-sheet)
3. [The Look-through holdings tab](#3-the-look-through-holdings-tab)
4. [The fund against its index](#4-the-fund-against-its-index)
5. [Held by funds: HELD and the company page](#5-held-by-funds-held-and-the-company-page)
6. [Funds tracking an index: TRACK and the index page](#6-funds-tracking-an-index-track-and-the-index-page)
7. [Commands, search, command line and API](#7-commands-search-command-line-and-api)

Part II · The data contracts

8. [fund](#8-fund)
9. [fund-holder](#9-fund-holder)
10. [index-funds](#10-index-funds)
11. [Validation and conventions](#11-validation-and-conventions)

Part III · Where the data comes from

12. [The sources and their licences](#12-the-sources-and-their-licences)
13. [How the 200 are chosen](#13-how-the-200-are-chosen)
14. [How the documents are built](#14-how-the-documents-are-built)
15. [The refresh script](#15-the-refresh-script)
16. [The gzipped snapshot and offline use](#16-the-gzipped-snapshot-and-offline-use)
17. [What is not included](#17-what-is-not-included)
18. [Funds data: every dataset the pages read](#18-funds-data-every-dataset-the-pages-read)

## Part I · Using it

### 1. Turning the pack on

The pack is **on by default**, like every shipped pack (an administrator switches one off in Admin → Artifacts), and needs `us-equities` (its holdings
link to the companies there; with `gleif` on, the LEIs open their records too). Build its tables into the lake:

Run these from the Drishti folder (the repository root, or the install folder of a release).

```bash
python3 tools/drishti.py lake demo                    # every table; or: python3 tools/drishti.py lake demo-all --only funds
```

On Windows, `py -3.13 tools\drishti.py start server --demo` loads the public-data packs including `funds`, and
`py -3.13 tools\drishti.py lake demo-all --only funds` builds its three tables. The demo cluster (`deploy/stack/stack.yaml`) loads it on
every node. Type `FUNDS` and press Enter: the pack's overview lists its three commands with their counts (what the pack holds is in
[the funds pack README](../../modules/external_data/packs/funds/README.md)).

The pack's data is served by its Delta connector `funds-store` from the lake, never by the demo connector: a server with
`DRISHTI_DEMO_ENABLED=false` opens every page.

### 2. The FUND page: the fact sheet

`FUND QQQ` opens Invesco QQQ. The page is the **fact sheet** (the main view), with two tabs under it: **Look-through holdings** and
**vs Nasdaq-100** (section 3 and 4).

![FUND QQQ: the fact sheet, its tiles, the ten largest holdings and the fund's facts](../tutorials/img/t28/02-fund-fact-sheet.jpg)

From top to bottom:

- **The strip**: ticker, type, the index it tracks, the date of its N-PORT report, its SEC series and CIK.
- **The tiles**: net assets (490.1bn USD on 2026-06-30), the expense ratio (0.18%, from the prospectus of 2025-12-19), holdings (105,
  equities 99.93%), the top 10's weight (45.00%), the last calendar-year return (+25.58% in 2024) and turnover (7.98%). A tile with no
  filed value (a unit investment trust files no prospectus summary) is left out, not shown empty.
- **Top 10 holdings** (F2): each holding links to its us-equities company (`USEQ NVDA`), or to another fund of the pack (a fund of
  funds); the line under it points to the other 95 in the Look-through tab.
- **The fund**: type, index (opens `IDX NDX`), adviser and fund LEI (open `LEI` when the gleif pack is on), registrant, every share
  class ticker, the exchange, the ETF's creation unit and authorised participants, its rank by net assets.
- **Holdings by SIC division** (F3): the us-equities companies held, by SIC division, in percent of net assets.
- **Calendar-year returns** (F4), **Flows and returns, three months** (sales, redemptions, net flow and the class's monthly return;
  totals) and **Service providers** (custodian, auditor, administrator, transfer agent, sub-advisers, the census period).

The types: **ETF**; **Mutual fund**; **Mutual fund with an ETF share class** (Vanguard's funds: `FUND VOO` is the Vanguard 500 Index
Fund, whose share classes are VOO, VFINX, VFIAX and VFFSX); **ETF (unit investment trust)** (SPY, DIA). The fund's ticker is its ETF
class where it has one, else its oldest class; `FUND VFIAX` opens VOO (section 7).

`FUND VOO` is the second-largest fund: 1,671.2bn of net assets, 520 holdings, expense ratio 0.03%, +17.84% in 2025, flows of +28.5bn,
+15.8bn and −8.5bn in April to June 2026, custodian State Street Bank and Trust Company, auditor PricewaterhouseCoopers.

### 3. The Look-through holdings tab

The first tab is the look-through: what the fund holds, all of it, and who it is exposed to.

![QQQ's Look-through tab: concentration, asset and issuer types, the derivative with its counterparty, every holding](../tutorials/img/t28/03-look-through.jpg)

- **Concentration**: top 10 and top 50 weights, the Herfindahl index (the sum of squared weights: 0.029 for QQQ), the largest holding,
  how many holdings carry an issuer LEI (101 of 105), the us-equities companies held and their weight, and how many holdings are shown.
- **By asset type** and **By issuer type**: N-PORT's asset categories (common equity, debt, repo, derivatives ...) and issuer types
  (corporate, US Treasury, municipal, registered fund ...).
- **Derivatives and counterparties**: the largest 50 positions by notional, each with its counterparty (an LEI opens GLEIF) and
  expiry. QQQ holds one: a NASDAQ-100 future, 327.3m notional, cleared at the Chicago Mercantile Exchange. A bond fund (`FUND PONAX`,
  the PIMCO Income Fund) shows the largest of its 1,730 swaps and forwards, with 38 counterparties.
- **Counterparties of derivatives and repos**: per counterparty, positions, notional and value.
- **Holdings**: every holding kept (a fund keeps its 600 largest by value, every S&P 500 fund whole; the line above says how many
  others there are and their weight), paged and filterable: issuer (a link to its company, fund or LEI), weight, value, asset category,
  ticker, ISIN, CUSIP, country, and **Also in**: how many other funds of the pack hold the same company (opens `HELD`).
- **Who else holds** the fund's largest us-equities company: the ten other funds holding it the most (QQQ: NVIDIA).

### 4. The fund against its index

The second tab compares the fund with the index it tracks; an equity fund that tracks none of the pack's indexes is compared with the
S&P 500 for reference (`FUND AGTHX`, the Growth Fund of America: active share 44%), and the tab's title says so.

![QQQ against the Nasdaq-100: coverage, active share, weights side by side, the tilt by SIC division](../tutorials/img/t28/04-versus-index.jpg)

- **Coverage**: the index, members held of those listed, the weight in the listed members and elsewhere, the **active share** (half
  the sum of the weight differences), the largest difference, how the index weights are made and which members are not weighted.
- **Weights** of the 25 largest companies in the fund and in the index, and the difference.
- **Tilt by SIC division**: fund, index and the difference in percentage points.

**Index weights are proprietary** to the index providers and not in public data. The tab computes them from SEC data: each member's
market capitalisation is its shares outstanding on its latest 10-K cover (us-equities `SHARES_OUTSTANDING`) times the price the funds'
N-PORT filings imply (value over shares, the median across the funds). A member whose filed share count the holdings cannot support
(none filed, a scale error, one class of several: the funds would own under 0.2% or over 80% of it) is left out and named, and both
sides are compared over the members weighted; with fewer than 70% weighted, equal weights are used and the tab says so. The
Nasdaq-100 caps its largest members (its published method: a member over 24% is cut to 20%, and members over 4.5% that weigh more than
48% together are cut to 40%), and the tab applies the same caps; the Dow Jones Industrial Average weighs its members by share price,
and so does the tab (`FUND DIA`: active share 1.8%). The members are the us-equities pack's: what the index's tracking ETF (SPY, QQQ,
DIA) reported holding in its newest N-PORT. An S&P 500 fund still shows an active share of about 5.3% rather than 0 (`FUND VOO`
holds 493 of the 495 members) because 41 members have no share count the filings support (Alphabet, Meta, Berkshire Hathaway among
them) and are left out of the weights; `FUND QQQ` shows 11.2% for the same reason (15 of its 99 members). Wikidata's member lists are
from Wikidata, whose lists were out of date (QQQ then showed 26.75%).

### 5. Held by funds: HELD and the company page

`HELD AAPL` lists every fund of the pack that holds Apple, by value, counting every holding (not only the 600 a fund page keeps):

![HELD AAPL: 85 funds hold Apple, 831.0bn together, 19.02% of its shares](../tutorials/img/t28/06-held-by-funds.jpg)

The strip: 85 funds (26 ETFs) hold 831.0bn of Apple, **19.02% of its shares outstanding**, at an average weight of 5.425% and at most
14.57% (a technology sector fund). The table: fund (opens it), type, Apple's weight in it, value, shares and the report date; on the
right, the ten largest weights. The share of shares outstanding is left empty for a company whose filed share count cannot be compared.

With the funds pack on, the company page `USEQ AAPL` has two tabs under its financials and filings: **Held by funds** (the same table)
and **Fund ownership** (the strip's figures, with a link to `HELD AAPL`). They read the funds pack's `fund-holder` record as their
source; with the pack off they say so.

![USEQ AAPL: the Held by funds tab under the company's financials](../tutorials/img/t28/07-useq-tab.jpg)

### 6. Funds tracking an index: TRACK and the index page

`TRACK SP500` lists the funds that track the S&P 500 by net assets: seven, four of them ETFs, 4,821.3bn together, with each one's
expense ratio, members held and active share against the computed index weights.

![TRACK SP500: the seven S&P 500 funds of the pack](../tutorials/img/t28/08-track-index.jpg)

A fund tracks an index when its name names it (`S&P 500`, `500 Index`, `Nasdaq-100`, `QQQ`, `Dow Jones Industrial`), without a style
or a screen (Growth, Value, Equal Weight, ESG ...); N-CEN says whether a fund is an index fund, but not which index. `TRACK NDX` has
QQQ, QQQM and TQQQ (leveraged, but tracking the Nasdaq-100); `TRACK DJIA` has DIA. The index page `IDX SP500` shows the same list on
the right, **ETFs and funds tracking it** (F4); the bank lists (`IDX BANKS-US` ...) have none.

### 7. Commands, search, command line and API

| Type | Opens | Examples |
|---|---|---|
| `FUNDS` | the pack's overview | `FUNDS` |
| `FUND <ticker>` | a fund: the fact sheet and its tabs; any share class ticker opens its fund | `FUND QQQ`, `FUND VTI`, `FUND VTSAX` (opens VTI), `FUND SPY`, `FUND AGG` |
| `FUND <field>=<value>` | a pick list of funds | `FUND INDEX_ID=SP500`, `FUND TYPE=ETF`, `FUND EXPENSE_RATIO<0.05`, `FUND NET_ASSETS>500bn` |
| `HELD <ticker>` | the funds holding a us-equities company | `HELD AAPL`, `HELD NVDA` |
| `TRACK <index>` | the funds tracking a us-equities index | `TRACK SP500`, `TRACK NDX`, `TRACK DJIA` |
| `FORM funds` | the pack's search form (ticker, name, share class tickers, type, adviser, index, net assets, expense ratio, holdings) | |

Typing `FUND vang` offers the Vanguard funds; `FUND VTSAX` offers VTI (the type-ahead matches every share class ticker, `TICKERS`), and
pressing Enter on it opens VTI. The function keys of the FUND page: F2 top holdings, F3 sectors, F4 returns, F5 the tabs, F6 the funds
holding the largest company, F7 the funds tracking the index, F9 the raw document.

![FUND INDEX_ID=SP500: eight funds whose name names the S&P 500](../tutorials/img/t28/05-search.jpg)

**Command line** (`DRISHTI_SERVER` and `DRISHTI_TOKEN` set, or `--user` with sign-in off):

```bash
python3 tools/drishti.py view get fund/QQQ              # the page as text: tiles, tables, tabs
python3 tools/drishti.py view get fund-holder/AAPL
python3 tools/drishti.py view get index-funds/SP500
python3 tools/contracts.py show FUND                    # the kind's contract
```

```text
$ drishti.py view get index-funds/SP500
Funds · Funds tracking an index  SP500  with S&P 500   [TRACK]

Key figures
  figure               value
  -------------------  ---------
  Index                S&P 500
  Funds                7
  of which ETFs        4
  Net assets together  4,821.3bn
  Largest              VOO

Funds tracking the S&P 500, by net assets (a fund opens its page)  (table, trackers, F2)
  Fund                                     Ticker  Type                                 Net assets  Expense ratio  Members held  Active share*
  Vanguard 500 Index Fund                  VOO     Mutual fund with an ETF share class   1,671.2bn         0.03 %           493         5.29 %
  iShares Core S&P 500 ETF                 IVV     ETF                                     888.1bn         0.03 %           493         5.29 %
  Fidelity 500 Index Fund                  FXAIX   Mutual fund                             832.2bn         0.01 %           487         5.41 %
  ...
```

**API**: `GET /api/v1/views/fund/QQQ` (the page), `GET /api/v1/entities/fund/QQQ/raw` (the document), `GET
/api/v1/search?q=FUND%20INDEX_ID%3DSP500` (a search), `GET /api/v1/command/suggest?q=FUND%20VTSAX` (the type-ahead), as the
[API guide](API_REFERENCE.md) describes; every call takes the caller's token and the business date.

## Part II · The data contracts

The contracts are `modules/external_data/packs/funds/contracts/<kind>.contract.yaml` (checked by `python3 tools/contracts.py check`, published as
[docs/contracts/packs/funds.md](../contracts/packs/funds.md)); each column's meaning is the pack's glossary,
`modules/external_data/packs/funds/config/about.yaml`, written by `tools/packgen/funds/make.py` from `tools/packgen/funds/fundsglossary.py`. Every column's
type, key, meaning (with its unit) and source is the contract; a real record of the snapshot with every field explained is the kind's
example on [docs/contracts/packs/funds.md](../contracts/packs/funds.md). The sources are the SEC data sets' tables and columns:
**N-PORT** `FUND_REPORTED_INFO`, `FUND_REPORTED_HOLDING`, `IDENTIFIERS`, `MONTHLY_TOTAL_RETURN`, the derivative tables of part C.11;
**N-CEN** `FUND_REPORTED_INFO`, `ETF`, `ADVISER`, `CUSTODIAN`, `AUTHORIZED_PARTICIPANT` ...; the **risk/return summary**'s XBRL tags
in `num.tsv`.

### 8. fund

One document per fund, keyed by `TICKER` (command `FUND`); the count is in [the funds pack README](../../modules/external_data/packs/funds/README.md); stored as the Delta table `<root>/funds/fund/` with the
promoted columns `TICKER, NAME, TYPE, TICKERS, ADVISER, INDEX_ID, NET_ASSETS, EXPENSE_RATIO, HOLDING_COUNT, REPORT_DATE, RANK` (the
search form and the type-ahead read them; the type-ahead also `NAME` and `TICKERS`). Links: a holding's `COMPANY` to `USEQ`
(us-company), `FUND` to another `FUND`, `LEI`, `ADVISER_LEI`, `CUSTODIAN_LEI` and a counterparty's `CPTY_LEI` to `LEI` (gleif's
lei-entity), `INDEX_ID` to `IDX` (index-membership).

**Fields and example.** Every field (its type, whether it is required, its unit, its meaning and the checks on it) is the kind's data contract, [`fund.contract.yaml`](../../modules/external_data/packs/funds/contracts/fund.contract.yaml), published as [FUND: `fund`](../contracts/packs/funds.md#fund-fund-or-etf-fund); a real record of the test data with every field explained is its [example](../contracts/packs/funds.md#example-funds-fund).

### 9. fund-holder

One document per us-equities company held by at least one fund, keyed by the company's `TICKER` (command `HELD`); the count is in [the funds pack README](../../modules/external_data/packs/funds/README.md). Built
from every holding of every fund (not only those a fund page keeps): a holding is the company when its ticker is the company's, else
(an equity) when its CUSIP is one some fund filed with the company's ticker, its issuer LEI is the company's, or its issuer name is the
company's (legal suffixes and punctuation aside).

**Fields and example.** Every field (its type, whether it is required, its unit, its meaning and the checks on it) is the kind's data contract, [`fund-holder.contract.yaml`](../../modules/external_data/packs/funds/contracts/fund-holder.contract.yaml), published as [HELD: `fund-holder`](../contracts/packs/funds.md#held-funds-holding-a-company-fund-holder); a real record of the test data with every field explained is its [example](../contracts/packs/funds.md#example-funds-fund-holder).

### 10. index-funds

One document per us-equities index that at least one fund tracks, keyed by `INDEX` (command `TRACK`): SP500, NDX, DJIA.

**Fields and example.** Every field (its type, whether it is required, its unit, its meaning and the checks on it) is the kind's data contract, [`index-funds.contract.yaml`](../../modules/external_data/packs/funds/contracts/index-funds.contract.yaml), published as [TRACK: `index-funds`](../contracts/packs/funds.md#track-funds-tracking-an-index-index-funds); a real record of the test data with every field explained is its [example](../contracts/packs/funds.md#example-funds-index-funds).

### 11. Validation and conventions

- **Units.** Amounts are US dollars as N-PORT reports them (`CURRENCY_VALUE`, net assets, flows); weights, ratios and returns are in
  percent as filed (a weight of 7.1 is 7.1% of net assets; an expense ratio of 0.03 is 0.03%). A holding's `BALANCE` is in its `UNIT`
  and a derivative's `NOTIONAL` in the currency filed; neither is converted.
- **Dates.** `REPORT_DATE` is the date the N-PORT report is as of; funds' dates differ (their fiscal quarters end in different
  months), so a comparison across funds compares reports a month or two apart. The snapshot is the same on every business day of the
  lake (`dated-by: snapshot`).
- **Checks.** `tools/contracts.py check` fails when a contract and its pack or data disagree; `tools/packgen/funds/make.py --check`
  fails when the committed snapshot, samples, README, glossary or pack guide differ from what the generator writes.
- **Empty values.** An optional column is left out where the fund did not file it: N-CEN facts for a fund whose census is not among
  the four quarters read (7 of 200, among them QQQ, newly reorganised), fees and calendar-year returns for a fund without a
  risk/return summary (the unit investment trusts SPY and DIA), a tile with no value is not shown.

## Part III · Where the data comes from

### 12. The sources and their licences

| Source (`SOURCE` of the refresh script) | What it gives | Where | Licence |
|---|---|---|---|
| `nport` · SEC Form N-PORT data sets | holdings with CUSIP, ISIN, LEI, asset and issuer type, value and weight; derivatives with notional, expiry and counterparties; repos; flows; monthly returns per share class | `https://www.sec.gov/data-research/sec-markets-data/form-n-port-data-sets`, quarterly ZIP (about 450 MB; 32 tab-delimited tables documented in the data set's `nport_readme.htm` and the SEC's N-PORT readme PDF) | public domain (U.S. Government work) |
| `ncen` · SEC Form N-CEN data sets | ETF flag and facts (creation unit, exchange), index-fund flag, adviser, sub-advisers, custodian, administrator, transfer agent, auditor, authorised participants, share classes | `https://www.sec.gov/data-research/sec-markets-data/form-n-cen-data-sets`, quarterly ZIP (6 to 16 MB) | public domain |
| `rr` · SEC mutual fund prospectus risk/return summary data sets | net and gross expense ratio, management fee, portfolio turnover, calendar-year returns (`NetExpensesOverAssets`, `ExpensesOverAssets`, `ManagementFeesOverAssets`, `PortfolioTurnoverRate`, `AnnualReturnPercent` / `AnnlRtrPct`) | `https://www.sec.gov/data-research/sec-markets-data/mutual-fund-prospectus-riskreturn-summary-data-sets`, quarterly ZIP (25 to 80 MB) | public domain |
| `tickers` · SEC ticker files | share class tickers with their series and class ids (`company_tickers_mf.json`); a unit investment trust's ticker (`company_tickers_exchange.json`) | `https://www.sec.gov/files/` | public domain |
| `nasdaq` · Nasdaq Trader symbol directory | which tickers are ETFs, and where they list | `https://www.nasdaqtrader.com/dynamic/SymDir/` | public directory files |
| `gleif` · GLEIF golden copy, level 2 | a fund's relationships: managed by, sub-fund of (its umbrella), feeder to | `https://goldencopy.gleif.org` (reused from the gleif pack's cache when present) | CC0 1.0 |

The prospectus risk/return summary data sets were checked: they are published quarterly and carry the expense ratio, turnover and
the bar chart's calendar-year returns as XBRL facts per share class, so the pack uses them (1,032 share classes and series of the 200 funds have a
summary in the four quarters read; a few fund families file the bar chart under a custom tag and show no returns). The pack also reads
the committed us-equities snapshot (companies, their SIC divisions, LEIs and shares outstanding; index members). SEC asks for a
descriptive User-Agent with a contact and at most 10 requests a second: the refresh script uses exactly the us-equities pack's setting
(`DRISHTI_FEEDS_USER_AGENT`, else the default in `tools/packgen/us_equities/fetch.py`) and one request at a time. The External data page,
[WORLD_DATA_GUIDE.md](#funds), lists every source of every pack.

### 13. How the 200 are chosen

From the newest N-PORT data set: every fund's newest report in the quarter (an amendment wins over the report it amends; a notice of
late filing is skipped), ranked by **net assets** (`FUND_REPORTED_INFO.NET_ASSETS`). A fund needs a ticker: a share class in
`company_tickers_mf.json` (the fund's series id), or, for a unit investment trust without a series id (SPY, DIA), the listed ticker of
its registrant in `company_tickers_exchange.json`. The 200 largest with a ticker are kept: 117 mutual funds, 50 ETFs, 31 mutual funds
with an ETF share class and 2 unit investment trusts, from the Vanguard Total Stock Market Index Fund (2,297.8bn) to the Fidelity
Advisor Growth Opportunities Fund (35.3bn). Money market funds file Form N-MFP, not N-PORT, so none is among them; interval and
private-credit funds without a ticker are skipped. `--scope FUNDS:<n>` takes more or fewer.

### 14. How the documents are built

`tools/packgen/funds/make.py` builds every document offline from the downloads (`fundsread.py` streams the tables, `fundsbuild.py` builds):

1. The N-PORT tables are read once, in order: `SUBMISSION`, `REGISTRANT` and `FUND_REPORTED_INFO` choose the 200; then only their rows
   of `FUND_REPORTED_HOLDING` (411,796 of 5.6 million), `IDENTIFIERS` (ticker, ISIN), the derivative tables and `MONTHLY_TOTAL_RETURN`.
2. N-CEN (the newest four quarters, the newest report of each fund) and the risk/return summaries (the newest four quarters, the
   newest filing of each share class) add the census and the fees; GLEIF's relationship file adds the fund's manager and umbrella.
3. A holding is linked to its us-equities company (by ticker, else CUSIP, LEI or name), to another fund of the pack (by ticker), and
   to its LEI. The holdings are sorted by value; a fund keeps its 600 largest (`--scope HOLDINGS:<n>`), with the count, weight and
   value of the rest.
4. The groupings (asset type, issuer type, country, SIC division), concentration, flows and counterparties are worked out; then the
   reverse look-through (`fund-holder`) from every holding of every fund; then the index weights and each fund's comparison (section
   4); then the funds tracking each index.
5. `tools/testdata/publicsnap.py` writes each kind as gzipped JSON Lines, the fund kind in parts of about 1.2 MB, and lists them in
   `data/testdata/testdata.yaml`; the generator also writes `samples/` (QQQ, AAPL and NDX as reference documents), the README, the
   glossary and the pack guide.

### 15. The refresh script

`python3 tools/drishti.py feed run funds` (on Windows `py -3.13 tools\drishti.py feed run funds`) takes the options of every feed
(section 19.3): `--dry-run`, `--snapshot`, `--offline`, `--since YYYY-MM-DD`, `--load`, `--lake`, `--set`, `--internal-ok`. The options
of the funds source itself go after `--`: source names (`tickers`, `nasdaq`, `nport`, `ncen`, `rr`, `gleif`), `--since YEAR`,
`--years N`, `--scope FUNDS:<n>,HOLDINGS:<n>`, `--cache DIR`, `--max-age HOURS` (a week by default), `--pause`, `--no-check`,
`--into-pack`. `feed status funds` prints the last runs of the feed from its ledger (last success, rows, failures).

```bash
python3 tools/drishti.py feed status funds                                   # its last runs: last success, rows, failures
python3 tools/drishti.py feed run funds --dry-run                            # the quarters and files a refresh would fetch; changes nothing
python3 tools/drishti.py feed run funds --snapshot                           # download (about 700 MB the first time), build, check
python3 tools/drishti.py feed run funds --snapshot --offline                 # rebuild from the downloads only
python3 tools/drishti.py feed run funds --snapshot -- ncen rr --since 2025   # every census and summary quarter since 2025
python3 tools/drishti.py feed run funds --snapshot -- --scope FUNDS:300,HOLDINGS:1000   # a wider build in <data>/datafeeds/sources/funds
python3 tools/drishti.py lake demo                                           # then rebuild the lake
```

The dry run names every request and writes nothing:

```text
$ python3 tools/drishti.py feed run funds --dry-run
dry run: feed funds (US funds and ETFs from SEC Form N-PORT and N-CEN), business date ..., window ..., datasets fund, fund-holder, index-funds -> lake capitalmarket by java
dry run: funds, sources tickers, nasdaq, nport, ncen, rr, gleif
  tickers (Public domain (U.S. Government work); SEC fair access policy; committable): 2 request(s), cache <data>/datafeeds/sources/cache/funds
    https://www.sec.gov/files/company_tickers_mf.json
    https://www.sec.gov/files/company_tickers_exchange.json
  nport (Public domain (U.S. Government work); SEC fair access policy; committable): 3 request(s), cache <data>/datafeeds/sources/cache/funds
    https://www.sec.gov/files/dera/data/form-n-port-data-sets/2026q3_nport.zip
    https://www.sec.gov/files/dera/data/form-n-port-data-sets/2026q2_nport.zip
    https://www.sec.gov/files/dera/data/form-n-port-data-sets/2026q1_nport.zip
  ...
  then: tools/packgen/funds/make.py -> modules/external_data/packs/funds and data/testdata; then make.py --check
```

A quarterly source tries the newest quarters first and takes the published ones (N-PORT one, N-CEN and the summaries four); a quarter
not yet published answers 404 and is passed over. The downloads go to `<data>/datafeeds/sources/cache/funds` (`DRISHTI_DATA_DIR`, else the
repository's git-ignored `data/`), each recorded in `cache-index.json` with its URL, time, size and checksum; the run is recorded in
`<data>/datafeeds/sources/funds/manifest.json`. A widened build goes to `<data>/datafeeds/sources/funds` (`packs/funds`, `testdata/funds`); only
`--into-pack` writes it over the committed pack.

### 16. The gzipped snapshot and offline use

The committed data is small and gzipped, so a clone (and a Windows checkout) stays light: `data/testdata/funds/fund/fund.tar` holds five
parts of about 1 MB (`fund/<date>/snapshot.part-01.jsonl.gz` to `part-05`: a tar of date folders, the load rules' form for a date in
several files), `fund-holder/fund-holder.tar` the same for the holders, and `index-funds/` one file, **about 6.6 MB in all**. The downloads
(about 700 MB) never enter git.

Offline, nothing is fetched: `python3 tools/drishti.py lake demo` builds the three tables from the committed snapshot (120 tables in the whole demo lake), and the server reads them with offline mode on. `feed run funds --snapshot --offline` rebuilds the pack from the downloads already in
the cache; without them, `python3 tools/packgen/funds/make.py --check` checks the committed snapshot against what it derives (the
samples, README, glossary and guide).

### 17. What is not included

- **Prices and NAV history.** There is no free official source; the pack needs none (the index weights use the prices the filings
  imply). Yahoo Finance prices exist only through the us-equities pack's internal-only, off-by-default connector.
- **Index weights** (proprietary): computed from SEC data, as section 4 says.
- **Non-US funds, money market funds** (Form N-MFP), and funds without a ticker.
- **More than 600 holdings a fund** in the fund documents (the reverse look-through counts them all); `--scope HOLDINGS:<n>` keeps
  more in a widened build.

### 18. Funds data: every dataset the pages read

Every dataset the funds pages reads.

<!-- The block below is generated by tools/docs/guide_data.py from tools/docs/guide_data.yaml: edit the spec, not the block. -->
<!-- guide-data:begin funds -->
Each dataset: what it is for, whether it is required and where its sample lives, linked to its data contract and its example ([how to read these tables](../contracts/README.md#17-the-data-tables-of-the-guides)). How files are named, dated and loaded: [DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo).

### 18.1 At a glance

| Dataset (kind) | What it is for | Required? | Sample files (`data/testdata/…`) | Guide |
|---|---|---|---|---|
| [`fund`](#182-fund-the-funds-fact-sheet-and-holdings) | the FUND page, its holdings and look-through | **yes** | `funds/fund/fund.tar` | [8](#8-fund) |
| [`fund-holder`](#183-fund-holder-who-holds-a-company) | the funds holding each issuer | for HELD and the company page | `funds/fund-holder/fund-holder.tar` | [9](#9-fund-holder) |
| [`index-funds`](#184-index-funds-funds-tracking-an-index) | the funds tracking each index | for TRACK and the index page | `funds/index-funds/index-funds.*.jsonl.gz` | [10](#10-index-funds) |

### 18.2 `fund`: the fund's fact sheet and holdings

One document per fund: its identity, share classes, fees, returns and its holdings, the FUND page and the Look-through holdings tab.

- **Data contract:** [`fund`](../contracts/packs/funds.md#fund-fund-or-etf-fund) (FUND), key `TICKER`; 88 fields, 60 required; the file [`fund.contract.yaml`](../../modules/external_data/packs/funds/contracts/fund.contract.yaml).
- **Example:** [a real record of the test data](../contracts/packs/funds.md#example-funds-fund) (files `data/testdata/funds/fund/fund.tar`).

### 18.3 `fund-holder`: who holds a company

One row per held company: the funds that hold it and how much, read by HELD and the company page's Held by funds panel.

- **Data contract:** [`fund-holder`](../contracts/packs/funds.md#held-funds-holding-a-company-fund-holder) (HELD), key `TICKER`; 16 fields, 14 required; the file [`fund-holder.contract.yaml`](../../modules/external_data/packs/funds/contracts/fund-holder.contract.yaml).
- **Example:** [a real record of the test data](../contracts/packs/funds.md#example-funds-fund-holder) (files `data/testdata/funds/fund-holder/fund-holder.tar`).

### 18.4 `index-funds`: funds tracking an index

One row per index: the funds that track it, read by TRACK and the index page.

- **Data contract:** [`index-funds`](../contracts/packs/funds.md#track-funds-tracking-an-index-index-funds) (TRACK), key `INDEX`; 8 fields, 8 required; the file [`index-funds.contract.yaml`](../../modules/external_data/packs/funds/contracts/index-funds.contract.yaml).
- **Example:** [a real record of the test data](../contracts/packs/funds.md#example-funds-index-funds) (files `data/testdata/funds/index-funds/index-funds.*.jsonl.gz`).
<!-- guide-data:end -->

## 19. External data feeds

How Drishti pulls external data (GLEIF, the SEC, the IMF, the World Bank, central banks, news) and loads it into its lakes, every day,
from the command line or a scheduler. One module does it all, **drishti-feeds**: a feed pulls its source in Python, writes what it
pulled as JSON Lines, one gzipped file per dataset and business date, and hands the files to the loaders Drishti already has.

Sections 1 to 10 run, schedule, watch and write the feeds; sections 11 to 16 are the sources themselves: each external source of
every pack, its licence, whether it may leave the organisation, what its feed writes and how to check it. The lakes, the `.ready`
file and the data inbox are the [data lake guide](DATA_LAKE_GUIDE.md).

The third-party sample data in the repository (IMF, Yahoo Finance, Google News), with its sources, snapshot dates and how to refresh or remove it, is listed in [THIRD-PARTY-NOTICES.md](../../THIRD-PARTY-NOTICES.md#sample-and-test-data-from-public-sources).

!!! warning "Internal use only: IMF data and Yahoo prices"
    Two kinds of external data are for **internal demonstrations only**: the **IMF World Economic Outlook** figures in the
    world-economy pack (the IMF's terms need its permission for commercial reuse) and anything from **Yahoo Finance** (quotes and
    price history: Yahoo's terms forbid redistribution), together with the **Google News** headlines (they belong to their publishers).
    Their feeds (`world-economy`, `news-and-markets`, `yahoo-prices`) are marked internal only: they load your own lakes, and
    `--snapshot` never writes them into a committed folder unless you pass `--internal-ok`. Raise it before any client
    or external use, or pull without them (`drishti.py feed run world-economy -- --no-imf`; leave `yahoo-prices` off).

### Contents

1. [The module](#191-the-module)
2. [The feeds](#192-the-feeds)
3. [Run a feed](#193-run-a-feed)
4. [Loading: three routes](#194-loading-three-routes)
5. [Run it every day](#195-run-it-every-day)
6. [Monitor: status, the ledger, Admin → Feeds, alerts](#196-monitor-status-the-ledger-admin--feeds-alerts)
7. [The feed file, every key](#197-the-feed-file-every-key)
8. [Writing a feed](#198-writing-a-feed)
9. [Licences and internal-only data](#199-licences-and-internal-only-data)
10. [Tests](#1910-tests)
11. [Every external source at a glance](#1911-every-external-source-at-a-glance)
12. [A source's own options](#1912-a-sources-own-options)
13. [Worked examples](#1913-worked-examples)
14. [How external data reaches the server](#1914-how-external-data-reaches-the-server)
15. [The sources, pack by pack](#1915-the-sources-pack-by-pack)
16. [Not covered](#1916-not-covered)

### 19.1 The module

drishti-feeds is the Python package `tools/loaders/common/` beside the other command-line tools, with one feed file per feed in
`config/feeds/`. It is a package of the tools rather than a Maven module because the pull is Python (every source is an HTTP API or a
bulk file that Python reads with its standard library) and the load is not new code at all: the module calls `drishti.py lake build`,
which runs the parallel loader in the server's jar, or drops files into the data inbox. Nothing in it writes a lake.

| Part | File | Does |
|---|---|---|
| the Feed base class, the feed file, one run's files | `tools/loaders/common/feedbase.py` | section 8; checks `config/feeds/<feed>.yaml` (section 7) |
| one run end to end, the run ledger | `tools/loaders/common/feedrunner.py` | lock → pull → files → check → load → state → ledger → one log line |
| the three load routes | `tools/loaders/common/feedload.py` | section 4 |
| the schedule entries | `tools/loaders/common/feedschedule.py` | section 5 |
| the command line | `tools/loaders/common/cli.py` | `drishti.py feed list|run|status|schedule` |
| the polite HTTP client and download cache | `tools/loaders/common/pullkit.py` | User-Agent, pause, retries with back-off, `Retry-After`, the cache |
| each source's pull | `tools/loaders/(external|news)/<module>.py` | one module per source (a feed file's `class:`) |
| the command | `python3 tools/drishti.py feed run` (Linux, macOS), `py -3.13 tools\drishti.py feed run` (Windows) | what cron, systemd and Task Scheduler run |

Every external source of the packs is pulled this way: each pack's source module in `tools/loaders/(external|news)/` (gleif, us-equities, funds,
world-economy, news-and-markets, market_data) is a feed's pull, and the same module refreshes its pack's committed demo snapshot with
`feed run <feed> --snapshot` (section 3.4). There is one way to pull external data.

**Where things are written**, all under the data folder (`DRISHTI_DATA_DIR`, else `./data`; never committed):

```text
data/datafeeds/
├── ledger.jsonl                                    one line per run, every feed (section 6)
└── gleif/
    ├── state.json                                  what the feed has pulled (section 3.2)
    ├── cache/                                      the downloads as served, with cache-index.json (a broken run resumes from it)
    ├── 2026-11-07/
    │   ├── manifest.json                           the files with their rows and SHA-256, the licence, the run
    │   ├── lei-entity.2026-11-07.jsonl.gz          <table>.<YYYY-MM-DD>.jsonl.gz: the load rules' name (table and date)
    │   ├── lei-relationship.2026-11-07.jsonl.gz
    │   └── lei-mapping.2026-11-07.jsonl.gz
    └── loads/<run>/                                the loader's summaries of each run
```

### 19.2 The feeds

Thirteen feeds. Each has a generated page with its source, licence, lake, schedule, run commands and the data contract of every dataset it writes (`drishti.py feed list` prints the same from the feed files); the data and the order below are theirs.

- [`gleif`](../../config/feeds/gleif.md): GLEIF legal entities, ownership and identifier mappings
- [`funds`](../../config/feeds/funds.md): US funds and ETFs: SEC N-PORT, N-CEN, risk/return summaries
- [`world-economy`](../../config/feeds/world-economy.md): economies, forecasts and country profiles (World Bank, IMF, UNDP, CIA Factbook); internal only because of the IMF forecasts
- [`world-development`](../../config/feeds/world-development.md): the World Bank development indicators, the one fetcher of WDI
- [`us-equities`](../../config/feeds/us-equities.md): US companies, index membership, filings and financial facts
- [`news-and-markets`](../../config/feeds/news-and-markets.md): Yahoo Finance quotes and Google News headlines; internal only
- [`market_data`](../../config/feeds/market_data.md): ECB, US Treasury, SOFR and euro short-term rate
- [`yahoo-prices`](../../config/feeds/yahoo-prices.md): Yahoo Finance daily prices of the us-equities companies; internal only, off as shipped
- [`central-banks`](../../config/feeds/central-banks.md): FRED and the Bank of Canada
- [`national-statistics`](../../config/feeds/national-statistics.md): Statistics Canada
- [`oecd`](../../config/feeds/oecd.md): the OECD Data Explorer
- [`official-news`](../../config/feeds/official-news.md): central banks, regulators and governments: press releases
- [`gdelt-events`](../../config/feeds/gdelt-events.md): GDELT daily world events

Each source has one fetcher: the World Bank's development indicators (WDI) are pulled only by the public sector's world-development
feed, which takes every `kind: wdi` code of `tools/realdata/sources.yaml` (and the World Bank's world, region and income-group
aggregates) into its development-series. world-economy, and its committed demo snapshot (`--snapshot`), read them from that feed's
latest output in `<data>/datafeeds/world-development/<date>/` and never call the WDI API; with no such output the run fails in words:
`run feed run world-development first`. Feeds run in the order of their schedule, so world-development (06:30) runs before
world-economy (06:45), as funds runs before us-equities: its N-PORT download cache gives us-equities its index members.

`drishti.py feed list` prints the same from the feed files. Each feed's source, data contract (with JSON examples) and licence are its
pack's README and the [External data](WORLD_DATA_GUIDE.md) page.

### 19.3 Run a feed

```bash
python3 tools/drishti.py feed run gleif
```

```text
fetch golden
...
  loaded lei-entity 2026-11-07: 1,204 rows into lake referencelake (java)
2026-11-07T06:30:41-05:00 feed ok exit=0 feed=gleif date=2026-11-07 files=3 rows=4,377 load=java loaded=4,377 seconds=41.2
```

The last line is the run's **one log line**: what a scheduler's mail or the journal shows. On Windows:
`py -3.13 tools\drishti.py feed run gleif`.

| Option | Means |
|---|---|
| `<feed>` or `--all` | one feed, or every enabled feed one after another |
| `--date YYYY-MM-DD` | the business date (default today) |
| `--since YYYY-MM-DD` | pull history from this date (default: the day after the state's last date; section 3.2) |
| `--load java\|python\|inbox\|none` | the load route (default: the feed file's `load:`, `java` as shipped; section 4) |
| `--lake NAME` | load into this lake instead of the feed file's |
| `--dry-run` | say what would be fetched and loaded; nothing changes, no ledger line |
| `--snapshot` | refresh the committed demo snapshot instead (section 3.4) |
| `--offline` | the download cache only; nothing is fetched |
| `--set NAME=VALUE` | override an option of the feed file (`--set indicators='["NY.GDP.MKTP.CD"]'`) |
| `-- ARGS` | arguments for the source itself (`feed run gleif -- --scope GROUP:784F5XWPLTWKTBV3E584`) |
| `--inbox DIR`, `--lake-root DIR`, `--jar`, `--java`, `--signal URL`, `--token-file` | for the load routes (section 4) |
| `--json` | the run's ledger entry as JSON |

#### 19.3.1 Exit codes

| Code | Means | A scheduler should |
|---|---|---|
| 0 | ok: pulled, written, loaded | nothing |
| 1 | failed: the pull (after its retries), the feed's check or the load; the error in words | alert (Drishti already did, section 6) |
| 2 | refused: a bad feed file, a key's variable not set, an unknown feed, internal-only data into a committed folder | fix the setting |
| 3 | another run of the feed holds its lock (`data/datafeeds/<feed>/run.lock`) | nothing; the next day's run |
| 4 | partial: some feeds of `--all` failed, or the load rejected rows | look at `feed status` |

A feed that reads a list of tickers or names (`news-and-markets`, `yahoo-prices`) skips one that cannot be fetched and loads the rest:
the run is ok (exit 0), and it says which were skipped and why (in the output and in the run ledger). It fails only when none could be
fetched.

#### 19.3.2 Incremental pulls, resume and re-runs

- **State.** `data/datafeeds/<feed>/state.json` records, per dataset, the last business date pulled. The next run asks the source only for
  what is newer (`run.window()`, section 8). The state is saved **only when the whole run succeeded**, so a failed run is pulled again
  from the same point. The first run of a feed pulls `history.first-run-days` (30) days; `--since` pulls any history.
- **Resume.** Every download goes through the cache `data/datafeeds/<feed>/cache/` (`cache-hours`, 12 by default); a run that broke half way
  reuses what it fetched and asks only for the rest.
- **Re-runs are idempotent.** A run writes each date's files to a work folder and then replaces the date's folder whole; every route
  loads with replace-by-date. Running the same date twice leaves the same files and the same rows in the lake.
- **Rate limits.** `source.pause` seconds between requests; `source.retries` retries after 2, 4, 8 … seconds on 429, 5xx and network
  errors, or after the server's `Retry-After`.

#### 19.3.3 The User-Agent and keys

Every request carries one User-Agent: `DRISHTI_FEEDS_USER_AGENT`, else the default `Drishti ajsinha@gmail.com` (Drishti and a contact,
as the SEC asks of everyone who reads EDGAR; GLEIF and the other sources get the same). Set it to your organisation's contact in
production:

```bash
export DRISHTI_FEEDS_USER_AGENT="Example Corp data team data@example.com"
```

A key (an API key, a token) is only ever an environment variable named in the feed file (`keys:`, section 7); a key written in a file
is refused, and a feed whose key's variable is not set exits 2 naming it.

#### 19.3.4 `--snapshot`: the committed demo snapshot

A feed whose pack ships a committed snapshot (the demo data in `data/testdata/<pack>/`) refreshes it with `--snapshot`: the pack's
generator writes its files where they live (the samples and guide, `data/testdata/<pack>/`), its check runs, nothing is loaded. Internal-only data
(section 9) is written into the repository only with `--internal-ok`.

```bash
python3 tools/drishti.py feed run gleif --snapshot          # modules/reference_data/packs/gleif (samples, guide) and data/testdata/gleif
python3 tools/drishti.py lake demo                          # then rebuild the demo lake from it
```

### 19.4 Loading: three routes

None of the routes writes a lake itself; each hands the run's files to what Drishti already has, and each replaces the business dates it
loads.

| Route | What runs | Needs | Use it when |
|---|---|---|---|
| `java` (default) | `drishti.py lake build --engine java`: the parallel loader `com.ash.drishtiplatform.framework.lakehost.DrishtiLakeCli` from the server's exec jar (`-Dloader.main`), under the lake's lock, one commit per business date | Java 25 and the jar (`<home>/lib`) | always, unless one of the others fits better |
| `python` | `drishti.py lake build` with its default writer | the console's Python and the jar | a machine where the parallel loader is not wanted |
| `inbox` | the files dropped into the data inbox with their `.ready` files; the server loads them at its next cycle | the server running with the inbox on | the server should load (one place for every load, its Admin → Data loads screen) |

**The java and python routes** load one dataset of one date at a time (`--mode overwrite-dates`), into the lake the feed file names;
a table the lake file does not describe yet gets its pack's recommended entry first. `--lake-root DIR` writes a scratch copy;
`--signal URL` tells a server the data landed.

**The inbox route** drops into `<data>/dataload/inbox/` (`DRISHTI_DATALOAD_DIR`, or `--inbox DIR`):

- one dataset of one date: the file and its `.ready`:

  ```yaml
  # lei-mapping.2026-11-07.jsonl.gz.ready
  lake: referencelake
  pack: gleif
  kind: lei-mapping
  table: lei-mapping
  business-date: '2026-11-07'
  mode: replace
  sha256: 9c1f...
  rows: 3
  ```

- anything more: **one tar** of `<table>/<YYYY-MM-DD>/` folders, which the inbox loads completely or not at all:

  ```text
  gleif-2026-11-07.tar
  ├── lei-entity/2026-11-07/lei-entity.2026-11-07.jsonl.gz
  ├── lei-mapping/2026-11-07/lei-mapping.2026-11-07.jsonl.gz
  └── lei-relationship/2026-11-07/lei-relationship.2026-11-07.jsonl.gz
  ```

  ```yaml
  # gleif-2026-11-07.tar.ready
  lake: referencelake
  folders: {lei-entity: gleif, lei-mapping: gleif, lei-relationship: gleif}
  mode: replace
  sha256: 41d2...
  rows: 4377
  ```

The data file is written under a `.part` name and renamed when complete; the `.ready` file comes last. The inbox checks the SHA-256 and
the rows before anything is written ([DATA_LAKE_GUIDE.md section 4](DATA_LAKE_GUIDE.md#4-the-ready-file-every-key)).

**A day with no load of its own.** The economy and civic tables (`macro-store`, `civic-store` of the world-economy pack) are read in
`effective` mode: when a date has no load, a record shows the newest load on or before it, with no look-back limit, and its About panel
(Where the data came from) names that business date. A record asked for a date before the first load is not found.

### 19.5 Run it every day

`drishti.py feed schedule` prints ready-to-use daily entries, one per enabled feed, at the time its feed file's `schedule:` gives
(local time). Every entry runs the wrapper of its system, so the Python is the console's.

**Linux and macOS, cron:**

```bash
python3 tools/drishti.py feed schedule --cron
```

```text
# Drishti data feeds: daily (crontab -e, then paste; the times are this machine's local time)
# mkdir -p <log folder>   (one log file per feed; each run appends its one log line and any messages)
SHELL=/bin/bash
30 5 * * * /opt/drishti/python tools/drishti.py feed run gleif --trigger schedule >> <log folder>/gleif.log 2>&1
```

**Linux, systemd** (a missed day runs at the next boot):

```bash
python3 tools/drishti.py feed schedule --systemd
```

```ini
# ---- drishti-feed-gleif.service
[Unit]
Description=Drishti data feed gleif: GLEIF legal entities, ownership and identifier mappings
Wants=network-online.target
After=network-online.target

[Service]
Type=oneshot
WorkingDirectory=/opt/drishti
ExecStart=/opt/drishti/python tools/drishti.py feed run gleif --trigger schedule
Nice=10

# ---- drishti-feed-gleif.timer
[Unit]
Description=Run the Drishti data feed gleif daily

[Timer]
OnCalendar=*-*-* 05:30:00
Persistent=true
RandomizedDelaySec=120

[Install]
WantedBy=timers.target
```

Save each block under `~/.config/systemd/user/`, then `systemctl --user daemon-reload && systemctl --user enable --now
drishti-feed-gleif.timer`; `journalctl --user -u drishti-feed-gleif` shows each run's log line.

**Windows, Task Scheduler** (run the printed commands in a command prompt as the user the feeds run as; `--root` names the Drishti
folder on that machine when you print them elsewhere):

```bash
python3 tools/drishti.py feed schedule --windows --root 'C:\drishti'
```

```text
schtasks /Create /F /TN "Drishti feed gleif" /SC DAILY /ST 05:30 /TR "\"C:\Program Files\Python313\python.exe\" \"C:\drishti\tools\drishti.py\" feed run gleif --trigger schedule"
```

Task Scheduler's *Last Run Result* is the exit code (section 3.1). One task for every feed instead: `drishti.py feed run --all` (the feeds run
one after another in the order of their schedule times). `--trigger schedule` only marks the run in the ledger as the schedule's.

### 19.6 Monitor: status, the ledger, Admin → Feeds, alerts

```bash
python3 tools/drishti.py feed status
```

```text
FEED   LAST RUN             STATUS  LAST SUCCESS         DATE        ROWS   SECONDS  FAILURES
gleif  2026-11-07T05:30:12  ok      2026-11-07T05:30:12  2026-11-07  4,377  41.2     0
ledger: data/datafeeds/ledger.jsonl
```

`--runs N` adds the last N runs; `--json` gives the same for scripts. It exits 1 when a feed's last run failed.

**The ledger**, `data/datafeeds/ledger.jsonl`, has one JSON line per run, kept for ever:

```json
{"at": "2026-11-07T05:30:12-05:00", "feed": "gleif", "run": "20261107T103012-drishti-main-41822", "trigger": "schedule",
 "businessDate": "2026-11-07", "since": null, "lake": "referencelake", "status": "ok", "exit": 0, "files": 3, "rows": 4377,
 "dates": ["2026-11-07"], "datasets": {"lei-entity": {"rows": 1204, "table": "lei-entity"}},
 "load": {"route": "java", "status": "ok", "rows": 4377, "rejected": 0, "count": 3}, "licence": "CC0 1.0 (attribution appreciated)",
 "internalOnly": false, "seconds": 41.2}
```

**Admin → Data loads → Feeds** (`/admin/loads/feeds`, administrators) shows the same from the server's side: every feed with its lake,
schedule, last run and status, last success with its business date and rows, the duration, the failures since the last success, the
last error in words and the licence (internal only marked), then the latest runs of the ledger. Both tables are console tables (sort,
filter, keyboard). **Run now** starts `tools/drishti.py feed run <feed> --trigger admin` on the server's machine in the background,
with the server's data folder (its output in `data/datafeeds/<feed>/admin-run.log`); while a run of the feed holds its lock it says so
instead. The same over REST: `GET /api/v1/admin/feeds`, `POST /api/v1/admin/feeds/{feed}/run` (audited `feed.run`). The server finds
the feed files, the tools and Python by `drishti.feeds.config` and `drishti.feeds.root` (the Python is the node's one, `drishti.python`; the old `drishti.feeds.python` is retired and stops the start)
([CONFIGURATION.md](../admin/CONFIGURATION.md)).

**Alerts.** A failed (or refused, or partial) last run sets the gauge `drishti.datafeed.failed{feed}` to 1, and the platform alert rule
`data-feed-failed` (`config/alerts/platform-alerts.yaml`) opens an alert in the one alert engine: the administrators are told in their
inbox, Admin → Health and Alerts list it, and it closes by itself at the feed's next successful run. The server reads the ledger every
`drishti.feeds.sample-seconds` (60), so a failure of a cron run is seen as surely as one of Run now. The same rule for a site's
Prometheus is `DrishtiDataFeedFailed` (`deploy/prometheus/drishti-alerts.yaml`).

### 19.7 The feed file, every key

`config/feeds/<feed>.yaml`, named after the feed. An unknown key is refused, naming the keys there are.

```yaml
feed: gleif                            # the name: lower case, digits, dashes; the file's name
title: GLEIF legal entities, ownership and identifier mappings
description: >-                        # optional: what it holds, in a sentence or two
  The Global LEI Foundation's golden copy ...
class: gleif.GleifFeed                 # <module>.<Class>: tools/loaders/(external|news)/<module>.py (or a module beside the feed file)
source:
  provider: GLEIF
  url: https://www.gleif.org
  pause: 1.0                           # seconds between requests (default 0.5): the rate limit
  retries: 3                           # retries after 2, 4, 8 s on 429, 5xx, network errors (default 3)
  timeout: 90                          # seconds a request may take
  cache-hours: 20                      # a download younger than this is reused (default 12)
lake: referencelake                    # the lake it loads (config/lakes/<lake>.yaml)
load: java                             # java | python | inbox | none (default java)
enabled: true                          # false: left out of --all and the schedule
schedule: {at: "05:30", days: daily}   # HH:MM local time; daily | weekdays
licence:
  name: CC0 1.0 (attribution appreciated)
  url: https://www.gleif.org/en/meta/lei-data-terms-of-use
  redistribution: allowed              # allowed | attribution | internal-only
  internal-only: false                 # true: never redistributed (section 9)
  attribution: "Contains LEI data from GLEIF, CC0 1.0"
keys:                                  # API keys: environment variables only, never values
  api_key: ${FRED_API_KEY}             # required: the run exits 2 when it is not set
  token: {env: "${SOME_TOKEN}", required: false}
history: {first-run-days: 30}          # the first run, without a state, pulls this many days
datasets:                              # each: the rows' pack and kind, and the table they load into
  lei-entity:       {pack: gleif, kind: lei-entity, key: LEI}
  lei-relationship: {pack: gleif, kind: lei-relationship, key: RELATIONSHIP_ID}
  lei-mapping:      {pack: gleif, kind: lei-mapping, key: IDENTIFIER, table: lei-mapping, dated: run}
options:                               # free settings the feed's class reads with run.option(name); --set NAME=VALUE overrides
  args: []
snapshot:                              # optional: what --snapshot does (args for the source; a note)
  note: refreshes modules/reference_data/packs/gleif and data/testdata/gleif
```

| Dataset key | Means |
|---|---|
| `pack`, `kind` | the pack and kind of the rows: their layout, id and contract (required) |
| `table` | the table (and the files' name); default the kind, as the demo lake names its tables |
| `key` | the rows' id field: given to the load (`--key`), so a lake entry without an id takes it; an entry with one must agree |
| `dated` | `run` (default): every row under the run's business date (a snapshot such as GLEIF's); `source`: the date the feed gives each emit (a time series) |
| `description` | a line for `feed list --json` and the docs |

### 19.8 Writing a feed

A feed is a feed file (section 7) and one class. The class pulls; the base class does everything else: the cache, the retries, the
dated files and their manifest, the state, the lock, the ledger, the load.

```python
# tools/loaders/(external|news)/worldbank.py
from feedbase import Feed, FeedError

BASE = "https://api.worldbank.org/v2"

class WorldBank(Feed):
    def plan(self, run):                                       # what --dry-run prints
        start, end = run.window("indicator")
        return [f"{BASE}/country/all/indicator/{c}?date={start.year}:{end.year}" for c in run.option("indicators", [])]

    def pull(self, run):
        start, end = run.window("indicator")                   # --since; else the day after the state's last date; else history
        for code in run.option("indicators", []):
            doc = run.get_json(f"{BASE}/country/all/indicator/{code}?date={start.year}:{end.year}&format=json&per_page=20000",
                               name=f"wdi-{code}-{start.year}-{end.year}.json")
            if doc is None:
                raise FeedError(f"{code}: no answer")          # a failed request also fails the run by itself
            rows = [{"INDICATOR": code, "COUNTRY": x["countryiso3code"], "YEAR": int(x["date"]), "VALUE": x["value"]}
                    for x in doc[1] or [] if x.get("value") is not None]
            run.emit("indicator", rows)                        # under the run's business date (dated: run)
        run.mark("indicator", end)                             # saved only when the whole run succeeds
```

```yaml
# config/feeds/worldbank.yaml
feed: worldbank
title: World Bank World Development Indicators
class: worldbank.WorldBank
source: {provider: World Bank, url: "https://data.worldbank.org", pause: 0.5}
lake: worldlake
schedule: {at: "06:00", days: daily}
licence: {name: CC BY 4.0, url: "https://www.worldbank.org/en/about/legal/terms-of-use-for-datasets", redistribution: attribution,
          attribution: "The World Bank: World Development Indicators"}
datasets:
  indicator: {pack: world-economy, kind: indicator, key: INDICATOR}
options:
  indicators: [NY.GDP.MKTP.CD, SP.POP.TOTL]
```

**The API** (stable; `tools/loaders/common/feedbase.py`):

| Call | Gives |
|---|---|
| `run.business_date` | the run's business date (`--date`, else today) |
| `run.since` | `--since`, else `None` |
| `run.window(dataset)` | `(first, last)` dates to pull: `--since`; else the day after the dataset's last date in the state; else `last - history.first-run-days` |
| `run.option(name, default)` | the feed file's `options:` value, overridden by `--set name=value` (JSON values) |
| `run.key(name)` | a key's value from its environment variable; exits the run with 2 when a required one is not set |
| `run.get_json(url, name=None, headers=None)` | the parsed JSON, through the cache (`name`: its file name in the cache; default a hash of the URL); `None` after the retries |
| `run.get_text(...)`, `run.get_bytes(...)` | the same as text or bytes (CSV, XML, RSS, zip) |
| `run.emit(dataset, rows, business_date=None)` | rows (dicts) of a dataset of the feed file, appended to that date's file; returns how many |
| `run.mark(dataset, last)` | records the last business date pulled (saved with the state when the run succeeds) |
| `run.state` | the feed's `state.json` as a dict, for anything more (a cursor, an ETag); saved only on success |
| `run.log(text)` | a line to the run's output |
| `run.dry_run`, `run.offline` | what the command line asked |

A class may also implement `check(run)` (problems with what it wrote, in words: the run fails with them) and `snapshot(run)` (for
`--snapshot`). Rules that keep feeds alike:

- **JSON Lines only**, contract fields only: the rows are what the pack's kind contract says, nothing Drishti-internal.
- **Keys only via `run.key()`**: never logged, never written; pass them in `headers=` (the cache never stores request headers).
- **Pull, do not load.** A feed never writes a lake or the inbox itself; the route is the operator's choice.
- **Recorded fixtures for tests** (section 10), never the network.

### 19.9 Licences and internal-only data

Every feed file records its source's licence: its name, its terms' URL, whether the data may be redistributed and whether it is for
internal use only. It is copied into every date's `manifest.json` and every ledger line, and `feed list` shows it. A feed marked
`internal-only: true` (Yahoo's prices, the IMF's forecasts, news headlines) loads into your own lakes like any other, which are
never committed or shipped; `--snapshot` writes it into the repository only with `--internal-ok`, for internal demos.

A source whose terms do not allow redistribution is never written into a committed folder of the repository unless you pass
`--internal-ok` (with `--snapshot`); without it the feed refuses (exit 2) and explains why in words:

```text
refused: .../modules/external_data/packs/world-economy is a committed folder of the repository, and these sources may not be redistributed:
  - IMF World Economic Outlook (DataMapper): the IMF's terms allow reuse with attribution, but commercial reuse needs the IMF's permission; ...
Write them to the data folder instead (leave out --out, or point it outside the repository), or pass --internal-ok
if the result stays inside your organisation (internal demos only).
```

The committed world-economy pack carries the IMF forecasts, and the committed news-and-markets snapshot carries Yahoo and Google
News data: both were the owner's choice for internal demos ([the world-economy data in detail](#the-world-economy-data-in-detail), `data/testdata/README.md`). The
us-equities pack ships **no** prices: its Yahoo price connector is off as shipped. Before any external or client use, rebuild without
them (`drishti.py feed run world-economy -- --no-imf`) or get permission.

### 19.10 Tests

`tools/loaders/common/tests/` runs every feed against **recorded responses** (`tools/loaders/common/tests/fixtures/`), never the network: the feed file's
checks, a pull with its dated files, manifest and state, the next run pulling only what is new, an idempotent re-run, retries with
back-off, the lock, the ledger and status, the inbox route's `.ready` and tar, the java and python routes into a temporary lake (with the
server's jar), the command line and the schedule output. One `--live` smoke per feed is for a person to run by hand:

```bash
python3 -m pytest tools/loaders/common/tests/test_live.py --live -k gleif        # the real source, into a scratch data folder
```
### 19.11 Every external source at a glance

| Pack | `SOURCE` | Where it comes from | Licence | Use |
|---|---|---|---|---|
| world-economy | `worldbank` | World Bank WGI and the country list, `https://api.worldbank.org/v2`; WDI from the world-development feed's output | CC BY 4.0 | committable, with attribution |
| world-economy | `imf` | IMF World Economic Outlook, DataMapper, `https://www.imf.org/external/datamapper/api/v1` | IMF terms: reuse with attribution, commercial reuse needs the IMF's permission | IMF data: **internal only** |
| world-economy | `undp` | UNDP Human Development Index, `https://hdr.undp.org/data-center/documentation-and-downloads` | CC BY 3.0 IGO | committable, with attribution |
| world-economy | `factbook` | CIA World Factbook, the factbook.json mirror at a pinned commit, `https://github.com/factbook/factbook.json` | public domain (mirror CC0 1.0) | committable |
| news-and-markets | `quote` | Yahoo Finance quotes and daily history (`quotes.py`), `https://finance.yahoo.com` | Yahoo terms: no redistribution | Yahoo prices: **internal only** |
| news-and-markets | `news` | Google News RSS headlines (`headlines.py`), `https://news.google.com/rss` | headlines belong to their publishers | Google News: **internal only** |
| market_data | `ecb-fx` | ECB euro reference FX rates, `https://www.ecb.europa.eu/stats/eurofxref/eurofxref-hist.zip` | ECB: free reuse with the source acknowledged | committable, with attribution |
| market_data | `us-treasury` | US Treasury daily par yield curve, `https://home.treasury.gov/resource-center/data-chart-center/interest-rates` | public domain (US Government work) | committable |
| market_data | `sofr` | SOFR, Federal Reserve Bank of New York, `https://markets.newyorkfed.org/api/rates/secured/sofr` | NY Fed terms of use: reuse with attribution | committable, with attribution |
| market_data | `estr` | Euro short-term rate, ECB, `https://data-api.ecb.europa.eu/service/data/EST` | ECB: free reuse with the source acknowledged | committable, with attribution |
| us-equities | `wikidata` | Wikidata: company facts (headquarters, founded, website, LEI) and the date a member joined its index, `https://query.wikidata.org/sparql` | CC0 1.0 | committable |
| us-equities | `trackers` | SEC Form N-PORT of SPY, QQQ, DIA and IWM: the S&P 500, Nasdaq-100, Dow and Russell 2000 members (read from the funds cache, no download) | public domain (US Government work) | committable |
| us-equities | `nasdaq` | Nasdaq Trader symbol directory, `https://www.nasdaqtrader.com/dynamic/SymDir/` | public symbol directory files | committable |
| us-equities | `sec` | SEC EDGAR: tickers, submissions, XBRL company facts, `https://data.sec.gov` | public domain (US Government work); EDGAR fair access policy | committable |
| us-equities | `gleif` | GLEIF LEI records, `https://api.gleif.org/api/v1` | CC0 1.0 | committable |
| us-equities | `prices` | Yahoo Finance daily prices (`quotes.py`, the yahoo-prices feed) | Yahoo terms: no redistribution | Yahoo prices: **internal only** |
| gleif | `golden` | GLEIF golden copy, level 2: relationship records and reporting exceptions, `https://goldencopy.gleif.org` | CC0 1.0 (attribution appreciated) | committable |
| gleif | `api` | GLEIF LEI API: LEI records, legal forms, countries, LEI issuers, `https://api.gleif.org/api/v1` | CC0 1.0 | committable |
| gleif | `mapping` | GLEIF mapping files: BIC, ISIN, MIC, OpenCorporates to LEI, `https://mapping.gleif.org` | CC0 1.0 | committable |
| gleif | `golden-lei` | GLEIF golden copy, level 1 bulk file, for full-country pulls (never by default) | CC0 1.0 | data folder only (its size, not its licence) |
| funds | `tickers` | SEC ticker files: fund share classes and listed trusts, `https://www.sec.gov/files/company_tickers_mf.json`, `company_tickers_exchange.json` | public domain (US Government work) | committable |
| funds | `nasdaq` | Nasdaq Trader symbol directory (which tickers are ETFs), `https://www.nasdaqtrader.com/dynamic/SymDir/` | public symbol directory files | committable |
| funds | `nport` | SEC Form N-PORT data sets (holdings, derivatives, counterparties, flows, monthly returns; about 450 MB a quarter), `https://www.sec.gov/data-research/sec-markets-data/form-n-port-data-sets` | public domain (US Government work); SEC fair access policy | committable (the downloads stay in the data folder) |
| funds | `ncen` | SEC Form N-CEN data sets (ETF facts, service providers, authorised participants), `https://www.sec.gov/data-research/sec-markets-data/form-n-cen-data-sets` | public domain (US Government work) | committable |
| funds | `rr` | SEC mutual fund prospectus risk/return summary data sets (expense ratio, turnover, calendar-year returns), `https://www.sec.gov/data-research/sec-markets-data/mutual-fund-prospectus-riskreturn-summary-data-sets` | public domain (US Government work) | committable |
| funds | `gleif` | GLEIF golden copy level 2: fund relationships (managed by, sub-fund of, feeder to), `https://goldencopy.gleif.org` | CC0 1.0 | committable |
| world-development | `wdi` | World Bank World Development Indicators, `https://api.worldbank.org/v2` (the world-development feed, the one fetcher of WDI) | CC BY 4.0 | redistributable, with attribution |
| central-banks | `fred` | FRED, Federal Reserve Bank of St. Louis, `https://api.stlouisfed.org/fred` (key: `DRISHTI_FRED_API_KEY`) | FRED API terms; the default series are US government works | redistributable (default series) |
| central-banks | `boc` | Bank of Canada Valet API, `https://www.bankofcanada.ca/valet` | Bank of Canada terms: free use with attribution | redistributable, with attribution |
| national-statistics | `statcan` | Statistics Canada Web Data Service, `https://www150.statcan.gc.ca/t1/wds/rest` | Statistics Canada Open Licence | redistributable, with attribution |
| oecd | `oecd` | OECD Data Explorer SDMX API, `https://sdmx.oecd.org/public/rest` | OECD terms (CC BY 4.0) | redistributable, with attribution |
| official-news | `FED`, `SEC`, `FEDREG` | the Federal Reserve Board's and the SEC's press releases (RSS), the US Federal Register's API | public domain (US government works) | redistributable |
| official-news | `ECB`, `BOC` | the ECB's and the Bank of Canada's press releases (RSS) | free use with the source acknowledged | redistributable, with attribution |
| official-news | `BOE`, `OSFI`, `GAZETTE1`, `GAZETTE2` | the Bank of England's and OSFI's news, the Canada Gazette Parts I and II (RSS) | non-commercial or internal use only without permission | **internal only** |
| gdelt-events | `gdelt` | GDELT 1.0 daily event files, `https://data.gdeltproject.org/events/` | GDELT terms: free for any use with a citation | redistributable, with attribution |

A new pack built on external data adds its rows here and a section of its own in section 19.15. The market_data pack's committed samples and test data are synthetic: its official sources are optional and
always go to the data folder. Every other pack (core, compute-demo) holds synthetic data only, and has no external source.

### 19.12 A source's own options

A source's own options go after `--` (`feed run gleif -- --scope NAME:allianz,CAP:200`):

| Option | Meaning |
|---|---|
| `SOURCE ...` | only these sources of the feed (default: all of them except those marked "never by default") |
| `--years N` / `--since YEAR` | how much history: the last N years, or from YEAR |
| `--scope A,B` | widen the source: more indicators, tickers, pairs, entities (each source's section below says what) |
| `--max-age HOURS` | reuse a cached download younger than this (default 24); older files are fetched again |
| `--no-check` | skip the pack's check after the build |

The download cache of a source is `<data>/datafeeds/sources/cache/<pack>/` (a run that breaks resumes from it; `feed run --offline` uses
it only). Every request carries the one User-Agent (section 3.3).

### 19.13 Worked examples

A dry run, a run of one source and the options after `--` are shown in [section 21](#21-worked-example-from-a-feed-to-a-screen); a dry run changes nothing and needs no network, so run it first (`python3 tools/drishti.py feed run market_data --dry-run --date 2026-11-06`).

### 19.14 How external data reaches the server

1. **The feed** pulls into its download cache, builds the pack's data in its run folder and writes each kind as dated JSON Lines,
   `<data>/datafeeds/<feed>/<YYYY-MM-DD>/<kind>.<YYYY-MM-DD>.jsonl.gz` with a `manifest.json` (rows, SHA-256, the licence).
2. **The lake.** The feed loads them into its lake (`referencelake`, `capitalmarket`, `worldlake`, `newslake`) by the parallel loader,
   `lake build` or the data inbox, replacing the dates it brings ([section 19.4](#194-loading-three-routes)).
   The demo lake is built from the committed snapshots instead: `--snapshot` refreshes them, then `python3 tools/drishti.py lake demo`.
3. **The server** reads each kind through the pack's connector, which reads the lake its connector file names (`demo` as shipped; point
   it at the feed's lake for live data: [DATA_LAKE_GUIDE.md section 6](DATA_LAKE_GUIDE.md#6-pointing-drishti-at-a-lake)).

**Checking.** Each feed runs its pack's own check on the build (`make.py --check` for us-equities, gleif and funds, the pack
generator's `--check` for world-economy, the snapshot read back for news-and-markets, the document checks for market_data); a failed
check fails the run. `python3 tools/drishti.py feed status` shows the last runs; `python3 tools/contracts.py check` compares every
kind's data contract with the data, and in the console `USEQ <GO>`, `LEI <GO>`, `ECON <GO>`, `QUOTE <GO>` or `FX <GO>` lists the kind.

**Offline.** Everything committed works without a network: the demo machine never fetches. A feed on a machine without internet
uses the download cache only (`--offline`; copy the cache folder from a machine that has one). The live connectors that reach the
internet (the public-data feed connectors) are off as shipped and never start on a machine
configured offline (`drishti.offline.plugins`). Quotes, headlines and prices are never fetched by the server: their feeds load them.

### 19.15 The sources, pack by pack

Each pack built on external data: its sources, what its feed writes and where, how to check it.

#### world-economy

**Sources:** `worldbank` (World Bank WGI and country list from the API; WDI read from the world-development feed's latest output, which must have run first; CC BY 4.0), `imf` (IMF WEO, **internal only**), `undp` (UNDP HDI, CC BY 3.0 IGO),
`factbook` (CIA World Factbook, public domain). The regional figures of [`region-economy`](../contracts/packs/world-economy.md#example-world-economy-region-economy) ([contract](../contracts/packs/world-economy.md#rege-region-economy-region-economy)) are typed into the generator by hand from US
Census Bureau and BEA figures (illustrative, rounded): there is no fetch for them.

`drishti.py feed run world-economy` wraps `tools/realdata/` (see [the world-economy data in detail](#the-world-economy-data-in-detail)): the fetcher's downloads go
through the shared client into the same cache layout, then the normaliser, the pack generator
(`tools/packgen/world/make.py`) and its `--check` run as `realdata.py all` would.

```bash
python3 tools/drishti.py feed status world-economy
python3 tools/drishti.py feed run world-economy --dry-run
python3 tools/drishti.py feed run world-economy --snapshot                    # a full build in <data>/datafeeds/sources/world-economy
python3 tools/drishti.py feed run world-economy --snapshot --internal-ok      # refresh the committed dataset, pack, glossary, tests and guide tables
python3 tools/drishti.py feed run world-economy --snapshot -- --no-imf           # no IMF data at all; always the data folder
python3 tools/drishti.py feed run world-economy --snapshot --internal-ok --offline -- --cache <user cache folder>/drishti-realdata   # rebuild from an older realdata cache
```

Where it writes:

- With `--internal-ok` (and no widening): the committed `tools/realdata/dataset/`, `modules/external_data/packs/world-economy/`,
  `tools/packgen/world/about.yaml` and the generated tables of this page's world-economy section (`tools/realdata/realdata.py docs`). Commit the result.
- Otherwise: `<data>/datafeeds/sources/world-economy/` with `sources.yaml` (what this build used), `dataset/`, `packs/world-economy/`
  and `about/`. Serve that pack with `DRISHTI_PACKS_DIR` or copy what you need.

**Widening.** `--since 2000` or `--years 25` fetches a longer window; `--scope` adds indicators:

```bash
python3 tools/drishti.py feed run world-economy --snapshot -- worldbank --since 2000 --scope GOV_WGI_RL.STD:governance
python3 tools/drishti.py feed run world-economy --snapshot -- imf --scope GGXWDG_NGDP:fiscal
```

A scope item is a World Bank governance (WGI) code or an IMF WEO code, optionally `:group` (economy, labour, fiscal, social,
governance; default economy). The name, unit and definition come from the source's own metadata. A development indicator (WDI)
is refused here: the world-development feed is its one fetcher. Add it to `tools/realdata/sources.yaml` (`kind: wdi`, one line with
its name, unit, scale and definition), run `feed run world-development` (it pulls every `kind: wdi` code of that file), then this
feed. `--since` reaches back only as far as the world-development output does for WDI (it pulls from `sources.yaml`'s `years.first`
or its own `years`, whichever is earlier; the log says when the window is shorter). A widened build always goes to the data folder.
To widen the committed pack, add the indicator to `tools/realdata/sources.yaml` and run `feed run world-economy --snapshot --internal-ok`.

**Check it:** the feed runs `tools/packgen/world/make.py --check`; `ECON IND <GO>` opens India's economy, `FCST <GO>` the IMF
forecasts. **Offline:** `feed run world-economy --offline` rebuilds from the cache.

##### The world-economy data in detail

The `world-economy` pack carries **published public data**, not samples: about 213 economies and 216 countries from the World Bank, the IMF, UNDP and
the CIA World Factbook. Every number is a published value (a percentage stays a percentage, as the source states it) and every text is as the source publishes it (HTML
removed). It is not marked `sample: true`.
(The kinds below are grouped as economics and politics.)

The data is fetched and normalised by a repeatable tool, `tools/realdata/`, and committed to git as a small normalised dataset (`tools/realdata/dataset/`, 2.4 MB) plus the
generated pack documents. The pack's data is its committed snapshot, `data/testdata/world-economy/<kind>/` (listed in `data/testdata/testdata.yaml`; `python3 tools/drishti.py feed run world-economy --snapshot --internal-ok` refreshes it from a live run), built into the lake by `drishti.py lake demo` and read by the pack's Delta connectors `macro-store` and `civic-store`; its `samples/` keep a few reference documents only. The raw downloads are cached outside the repository and are never committed.

> **Licence note: IMF data is for internal demonstration only.** The IMF World Economic Outlook data in this pack (the [`economic-forecast`](../contracts/packs/world-economy.md#example-world-economy-economic-forecast) ([contract](../contracts/packs/world-economy.md#fcst-economic-forecast-economic-forecast)) documents, and the
> `debt` and `net_lending` series that feed each economy's debt ratio and fiscal position) is kept for **internal demos only**. The IMF's terms allow reuse with
> attribution but require its **permission for commercial use** (copyright@imf.org). Before the pack is shown to a client, shipped, sold or used commercially,
> either obtain that permission or build without the IMF: `python3 tools/realdata/realdata.py write --no-imf` (see [Building without the IMF](#building-without-the-imf)).
> The World Bank (CC BY 4.0), UNDP (CC BY 3.0 IGO) and CIA Factbook (public domain) data needs only attribution.

![The economy of India](img/realdata/economy-india.jpg)

###### Sources, licences and attribution

<!-- realdata:begin sources -->
| Source | Dataset and vintage | Licence | Terms |
|---|---|---|---|
| World Bank, World Development Indicators | World Development Indicators (updated ) | CC BY 4.0 | https://datacatalog.worldbank.org/public-licenses#cc-by |
| World Bank, Worldwide Governance Indicators | Worldwide Governance Indicators (updated 2026-09-25) | CC BY 4.0 | https://datacatalog.worldbank.org/public-licenses#cc-by |
| International Monetary Fund, World Economic Outlook (DataMapper) | World Economic Outlook (October 2026 edition) | IMF Copyright and Terms of Use: reuse with attribution; commercial reuse needs the IMF's permission | https://www.imf.org/en/About/copyright-and-terms |
| UNDP, Human Development Report: composite indices time series | Human Development Index time series (2025 report) | CC BY 3.0 IGO | https://creativecommons.org/licenses/by/3.0/igo/ |
| CIA, The World Factbook (factbook.json mirror, CC0) | The World Factbook (mirror commit 144d6977b2) | Public domain (U.S. Government work); the factbook.json mirror is CC0 1.0 | https://github.com/factbook/factbook.json/blob/master/LICENSE.md |
<!-- realdata:end sources -->

Attribution text (also in [THIRD-PARTY-NOTICES.md](../../THIRD-PARTY-NOTICES.md), and in each document's *Data source and licence* panel):

- The World Bank: World Development Indicators (CC BY 4.0). The World Bank: Worldwide Governance Indicators (CC BY 4.0).
- Source: International Monetary Fund, World Economic Outlook database, https://www.imf.org/external/datamapper. The packs transform the data (units, rounding to six
  significant digits, joins with other sources); the IMF's terms ask that material changes be stated, which this guide and the panel do.
- UNDP, Human Development Report 2025 data (CC BY 3.0 IGO).
- Central Intelligence Agency, The World Factbook (public domain). The Factbook is read through the CC0 `factbook.json` mirror, pinned to a commit (recorded in each
  document's dataset line), because the CIA site offers no stable download of the whole book.

Caveats to read before reusing the data. **IMF:** the terms allow downloading, copying and derivative works with attribution, but ask for permission before *commercial*
reuse and prohibit bulk automated downloads without permission; the tool makes one request per series (eight in all) with a pause, and the data is shown here for a
demonstration. Ask copyright@imf.org before any commercial use. **UNDP:** the HDR data page states CC BY 3.0 IGO; check the page before redistribution. **World Bank:** each
indicator also has its own upstream source (for example SIPRI for military spending, the Inter-Parliamentary Union for women in parliament, ILO for labour data) that WDI
credits; the *About this series* panel shows the World Bank code to look it up.

###### What is in the pack

| Half of world-economy | Kind | Mnemonic | Documents | One document is |
|---|---|---|---|---|
| economics | `economy` | `ECON` | 213 | a country: GDP, growth, inflation, unemployment, debt, current account, sectors, links to its region, income group, labour market, fiscal position, IMF forecast and 16 indicators |
| economics | [`macro-indicator`](../contracts/packs/world-economy.md#example-world-economy-macro-indicator) ([contract](../contracts/packs/world-economy.md#macro-macro-indicator-macro-indicator)) | `MACRO` | 3,119 | one headline statistic of one country: history 2015 to the latest year, rank among countries, definition |
| economics | `economic-forecast` | `FCST` | 192 | the IMF WEO series 2015 to 2031 (growth, inflation, unemployment, current account, debt, net lending, GDP), outturn and projections |
| economics | [`labour-market`](../contracts/packs/world-economy.md#example-world-economy-labour-market) ([contract](../contracts/packs/world-economy.md#labr-labour-market-labour-market)) | `LABR` | 185 | unemployment, participation, youth and female labour, jobs and output by sector |
| economics | [`fiscal-position`](../contracts/packs/world-economy.md#example-world-economy-fiscal-position) ([contract](../contracts/packs/world-economy.md#fisc-fiscal-position-fiscal-position)) | `FISC` | 192 | IMF debt and net lending, World Bank revenue, expense, military spending |
| economics | `country-group` | `ECG` | 12 | a World Bank region, income group or the world, computed from its member economies when asked ([README.md](rupaka/README.md)): output, growth, inflation and its largest economies |
| economics | `region-economy` | `REGE` | 59 | a state or territory (ISO 3166-2, `AU-NSW`, `US-CA`) with population and GDP: an **illustrative sample, rounded from public figures, not for reporting** (`tools/realdata/dataset/regions.json`, not fetched), behind the BI sample report *Region economics* |
| politics | `jurisdiction` | `JUR` | 216 | a country: government type, capital, legislature seats by party, indicators, links to office holders, elections, parties and region |
| politics | [`office-holder`](../contracts/packs/world-economy.md#example-world-economy-office-holder) ([contract](../contracts/packs/world-economy.md#offc-office-holder-office-holder)) | `OFFC` | 430 | the chief of state and head of government as the Factbook publishes them |
| politics | `election` | `ELEC` | 378 | the most recent lower-chamber, upper-chamber and executive election: system, term, seats by party, next election |
| politics | `party` | `PARTY` | 282 | a party that won seats in the lower chamber at the most recent election, with the chamber's full result |
| politics | `region` | `REGN` | 7 | a World Bank region: countries, population, life expectancy, government types |
| politics | [`social-indicator`](../contracts/packs/world-economy.md#example-world-economy-social-indicator) ([contract](../contracts/packs/world-economy.md#soci-social-indicator-social-indicator)) | `SOCI` | 4,297 | one social or governance statistic of one country with a regional comparison |

Identifiers use the ISO 3166 alpha-3 code: `ECON-IND`, `MACRO-BRA-GDP-GROWTH`, `FCST-JPN-WEO`, `LABR-NGA`, `FISC-USA`, `ECG-SAS`, `JUR-USA`, `OFFC-JPN-HOG`,
`ELEC-BRA-LOW`, `PARTY-IND-01`, `REGN-SSF`, `SOCI-NGA-WGI-LAW`. The link graph is: country ↔ region ↔ income group ↔ indicators ↔ forecast, labour and fiscal documents, and
(politics) jurisdiction ↔ region, office holders, elections, parties, indicators.

![A jurisdiction: India](img/realdata/jurisdiction-india.jpg)

###### Provenance in every document

Each document has a `provenance` object (shown by the *Data source and licence* panel) and the same four facts in `_meta`:

<!-- realdata:begin provenance -->
```json
"provenance": {"source": "International Monetary Fund, World Economic Outlook (DataMapper)", "dataset": "World Economic Outlook (October 2026 edition)",
  "retrievedAt": "2026-11-27", "licence": "IMF Copyright and Terms of Use: reuse with attribution; commercial reuse needs the IMF's permission",
  "attribution": "Source: International Monetary Fund, World Economic Outlook database, https://www.imf.org/external/datamapper.",
  "url": "https://www.imf.org/external/datamapper"}
```
<!-- realdata:end provenance -->

![An IMF forecast with its provenance](img/realdata/forecast-japan.jpg)

###### Coverage

Years: World Bank and UNDP series 2015 to 2025 (a series shows the years the source has; the latest year differs by country and indicator), IMF series 2015 to 2031.
Countries are the 217 economies the World Bank lists as countries or territories (Channel Islands has no Factbook profile, so 216 jurisdictions and 213 economies with
output data). Examples of how many countries have data: GDP 213, real growth 212, inflation 190, unemployment 187, government debt (IMF) 190, Gini 151, HDI 193, rule of
law 207, CO2 per capita 203, reserves 177. A missing value is simply absent from the series: nothing is estimated or filled in. Rankings count only countries whose latest
value is from 2022 or later.

Size: the world-economy pack is about 19 MB (its economics half 6.9 MB, its politics half 12.1 MB) and the normalised dataset 2.4 MB (21.4 MB of text in all, under the 25 MB limit; git compresses it to
about a fifth). Sample documents are written without indentation (`compact_json` in the pack generator) to keep it small.

###### More countries and groups

The same Sutras serve every country: the United States and Nigeria below, Brazil's government, and the World Bank's South Asia group with its largest economies.

![The economy of the United States](img/realdata/economy-usa.jpg)
![The economy of Nigeria](img/realdata/economy-nigeria.jpg)
![A jurisdiction: Brazil](img/realdata/jurisdiction-brazil.jpg)
![A World Bank region as a country group](img/realdata/group-south-asia.jpg)

###### Indicators

###### Economy, labour and fiscal (world-economy pack, economics half)

<!-- realdata:begin indicators-economics -->
| Key | Indicator | Unit | Source and code | Countries with data |
|---|---|---|---|---|
| `gdp` | GDP, current prices | USD bn | World Bank WDI `NY.GDP.MKTP.CD` | 213 |
| `gdp_pc` | GDP per capita, current prices | USD | World Bank WDI `NY.GDP.PCAP.CD` | 213 |
| `gdp_growth` | Real GDP growth | % a year | World Bank WDI `NY.GDP.MKTP.KD.ZG` | 212 |
| `inflation` | Inflation, consumer prices | % a year | World Bank WDI `FP.CPI.TOTL.ZG` | 190 |
| `unemployment` | Unemployment rate | % of labour force | World Bank WDI `SL.UEM.TOTL.ZS` | 187 |
| `population` | Population | millions | World Bank WDI `SP.POP.TOTL` | 217 |
| `current_account` | Current account balance | % of GDP | World Bank WDI `BN.CAB.XOKA.GD.ZS` | 192 |
| `reserves` | Total reserves incl. gold | USD bn | World Bank WDI `FI.RES.TOTL.CD` | 177 |
| `trade` | Trade | % of GDP | World Bank WDI `NE.TRD.GNFS.ZS` | 188 |
| `exports` | Exports of goods and services | % of GDP | World Bank WDI `NE.EXP.GNFS.ZS` | 188 |
| `imports` | Imports of goods and services | % of GDP | World Bank WDI `NE.IMP.GNFS.ZS` | 188 |
| `fdi` | Foreign direct investment, net inflows | % of GDP | World Bank WDI `BX.KLT.DINV.WD.GD.ZS` | 200 |
| `co2` | CO2 emissions per capita | t CO2e | World Bank WDI `EN.GHG.CO2.PC.CE.AR5` | 203 |
| `real_interest` | Real interest rate | % a year | World Bank WDI `FR.INR.RINR` | 136 |
| `agriculture` | Agriculture, value added | % of GDP | World Bank WDI `NV.AGR.TOTL.ZS` | 202 |
| `industry` | Industry, value added | % of GDP | World Bank WDI `NV.IND.TOTL.ZS` | 205 |
| `services` | Services, value added | % of GDP | World Bank WDI `NV.SRV.TOTL.ZS` | 204 |
| `lfp` | Labour force participation rate | % of population 15+ | World Bank WDI `SL.TLF.CACT.ZS` | 187 |
| `youth_unemployment` | Youth unemployment rate | % of labour force 15-24 | World Bank WDI `SL.UEM.1524.ZS` | 187 |
| `employment_ratio` | Employment to population ratio | % of population 15+ | World Bank WDI `SL.EMP.TOTL.SP.ZS` | 187 |
| `female_lfp` | Female labour force participation rate | % of women 15+ | World Bank WDI `SL.TLF.CACT.FE.ZS` | 187 |
| `vulnerable` | Vulnerable employment | % of employment | World Bank WDI `SL.EMP.VULN.ZS` | 187 |
| `emp_agriculture` | Employment in agriculture | % of employment | World Bank WDI `SL.AGR.EMPL.ZS` | 187 |
| `emp_industry` | Employment in industry | % of employment | World Bank WDI `SL.IND.EMPL.ZS` | 187 |
| `emp_services` | Employment in services | % of employment | World Bank WDI `SL.SRV.EMPL.ZS` | 187 |
| `debt` | General government gross debt | % of GDP | IMF WEO `GGXWDG_NGDP` | 190 |
| `net_lending` | General government net lending/borrowing | % of GDP | IMF WEO `GGXCNL_NGDP` | 193 |
| `tax_revenue` | Tax revenue | % of GDP | World Bank WDI `GC.TAX.TOTL.GD.ZS` | 150 |
| `revenue` | Revenue, excluding grants | % of GDP | World Bank WDI `GC.REV.XGRT.GD.ZS` | 150 |
| `expense` | Expense | % of GDP | World Bank WDI `GC.XPN.TOTL.GD.ZS` | 150 |
| `military` | Military expenditure | % of GDP | World Bank WDI `MS.MIL.XPND.GD.ZS` | 159 |
<!-- realdata:end indicators-economics -->

###### Society and governance (world-economy pack, politics half)

<!-- realdata:begin indicators-society -->
| Key | Indicator | Unit | Source and code | Countries with data |
|---|---|---|---|---|
| `life_expectancy` | Life expectancy at birth | years | World Bank WDI `SP.DYN.LE00.IN` | 217 |
| `hdi` | Human Development Index | index 0-1 | UNDP HDR `hdi` | 193 |
| `fertility` | Fertility rate | births per woman | World Bank WDI `SP.DYN.TFRT.IN` | 217 |
| `infant_mortality` | Infant mortality rate | per 1,000 live births | World Bank WDI `SP.DYN.IMRT.IN` | 196 |
| `under5_mortality` | Under-5 mortality rate | per 1,000 live births | World Bank WDI `SH.DYN.MORT` | 196 |
| `urban` | Urban population | % of population | World Bank WDI `SP.URB.TOTL.IN.ZS` | 217 |
| `pop_growth` | Population growth | % a year | World Bank WDI `SP.POP.GROW` | 217 |
| `gini` | Gini index | index 0-100 | World Bank WDI `SI.POV.GINI` | 151 |
| `poverty` | Extreme poverty headcount | % of population | World Bank WDI `SI.POV.DDAY` | 151 |
| `literacy` | Adult literacy rate | % of people 15+ | World Bank WDI `SE.ADT.LITR.ZS` | 119 |
| `secondary_enrolment` | Secondary school enrolment | % gross | World Bank WDI `SE.SEC.ENRR` | 191 |
| `internet` | Individuals using the Internet | % of population | World Bank WDI `IT.NET.USER.ZS` | 208 |
| `electricity` | Access to electricity | % of population | World Bank WDI `EG.ELC.ACCS.ZS` | 215 |
| `health_spend` | Current health expenditure | % of GDP | World Bank WDI `SH.XPD.CHEX.GD.ZS` | 193 |
| `education_spend` | Government expenditure on education | % of GDP | World Bank WDI `SE.XPD.TOTL.GD.ZS` | 190 |
| `women_parliament` | Women in national parliament | % of seats | World Bank WDI `SG.GEN.PARL.ZS` | 193 |
| `wgi_voice` | Voice and accountability | index -2.5 to 2.5 | World Bank WGI `GOV_WGI_VA.EST` | 207 |
| `wgi_stability` | Political stability and absence of violence | index -2.5 to 2.5 | World Bank WGI `GOV_WGI_PV.EST` | 207 |
| `wgi_effectiveness` | Government effectiveness | index -2.5 to 2.5 | World Bank WGI `GOV_WGI_GE.EST` | 205 |
| `wgi_regulatory` | Regulatory quality | index -2.5 to 2.5 | World Bank WGI `GOV_WGI_RQ.EST` | 205 |
| `wgi_law` | Rule of law | index -2.5 to 2.5 | World Bank WGI `GOV_WGI_RL.EST` | 207 |
| `wgi_corruption` | Control of corruption | index -2.5 to 2.5 | World Bank WGI `GOV_WGI_CC.EST` | 207 |
<!-- realdata:end indicators-society -->

The definitions and units are in each pack's *About this page* glossary (`config/about.yaml`, from `tools/packgen/*/about.yaml`, which `tools/realdata/about.py` generates) and in each macro or social indicator's
*About this series* panel. World Governance Indicators are estimates from about -2.5 (weak) to 2.5 (strong).

![FORM world-economy economy: growth above 6% among economies over USD 100 bn](img/realdata/form-economics.jpg)

`FORM world-economy economy` searches the real data: the form above finds six economies larger than USD 100 bn growing above 6% (Ethiopia, India, Ireland, Kazakhstan,
Uzbekistan, Viet Nam in the April 2026 data).

###### The tool: `tools/realdata/`

```
python3 tools/realdata/realdata.py fetch     [--cache DIR] [--refresh] [--pause S]   download the raw data (network)
python3 tools/realdata/realdata.py normalise [--cache DIR]                           raw cache -> tools/realdata/dataset/*.jsonl (and meta.json)
python3 tools/realdata/realdata.py about                                              sources.yaml + about/*.kinds.yaml -> tools/packgen/*/about.yaml
python3 tools/realdata/realdata.py write                                              dataset -> the pack, its glossary and its Sutra tests
python3 tools/realdata/realdata.py tests                                              the pack's Sutra tests only (config/packs/*/tests)
python3 tools/realdata/realdata.py docs                                               the generated tables of this guide
python3 tools/realdata/realdata.py all       [--cache DIR] [--refresh]                fetch, normalise, about, write, docs: everything committed
python3 tools/realdata/realdata.py check     [--cache DIR]                           fail if anything committed differs from what `all` would write
```

`all` from the cached raw data regenerates **everything committed for the pack** byte for byte: the normalised dataset, the glossary source
(`tools/packgen/*/about.yaml`), the pack (`pack.yaml`, Sutras, samples, guides, help, `config/about.yaml`), the Sutra tests (`tests/`) and the tables of this guide
between its `<!-- realdata:begin ... -->` markers (sources, the two indicator tables with their country counts, the provenance example). Only `config/formats.yaml` is kept by hand.
`check` fails on any drift: it re-derives the dataset from the cache (skipped, with a note, when there is no cache), runs the generator (`tools/packgen/world/make.py`) with `--check` (pack, glossary and
tests) and compares the guide tables. A run on the committed state prints:

```
$ python3 tools/realdata/realdata.py check
dataset: no raw cache at <user cache folder>/drishti-realdata, not re-derived     (with a cache: nothing)
world-economy: <n> files up to date
```

###### Building without the IMF

```
python3 tools/realdata/realdata.py all --no-imf [--out DIR]     # fetch (never the IMF), normalise, write the pack
python3 tools/realdata/realdata.py write --no-imf               # from the committed dataset, filtered
python3 tools/realdata/realdata.py check --no-imf               # the --no-imf packs are what the tool would write
```

`--no-imf` builds a World Bank, UNDP and Factbook pack set: the IMF is not contacted, the `economic-forecast` kind and its 192 documents are gone, the IMF `debt` and
`net_lending` series are gone (so an economy has no `debtToGdp` and no `outlook` link), the `fiscal-position` kind keeps only the World Bank revenue, expense and military
shares (`debt`, `balance` and the two paths are removed), and the glossary, FORM, examples, guide and provenance never name the IMF as a source. The politics half
never used IMF data and is unchanged. The one remaining word is the World Bank's definition of *Total reserves* ("... reserve position in the IMF ..."), which describes the
reserves, not IMF data. The committed dataset, glossary, tests and this guide are never touched: the pack goes to `--out` (default `<user cache folder>/drishti-realdata/no-imf/packs`) and a
`--no-imf` dataset to `<user cache folder>/drishti-realdata/no-imf/dataset`; copy the `world-economy` directory into `config/packs/` of the build you ship.

| File | Role |
|---|---|
| `sources.yaml` | the sources (name, API, licence, attribution) and every indicator (code, unit, scale, definition); edit this to add an indicator |
| `fetch.py` | the downloader: one request per World Bank indicator, per IMF series and per Factbook file, a pause between requests, retries, files already cached are kept |
| `normalise.py` | pure parsing functions (World Bank, IMF, UNDP, Factbook) and the run that writes `dataset/*.jsonl` (one country, group, series or Factbook profile a line) and the `meta.json` manifest |
| `build_docs.py` | the document builders the pack generator calls (`economics()`, `politics()`, one per half); `Data(no_imf=True)` drops the IMF |
| `about.py`, `about/*.kinds.yaml` | the glossary source: the vocabulary comes from `sources.yaml`, the per-kind and per-field text from `about/<pack>.kinds.yaml` (edit there, not in `tools/packgen/*/about.yaml`) |
| `pack_tests.py`, `pack_tests.yaml` | the pack's Sutra tests: which documents ship as tests, what each expects, the help-coverage ratchet |
| `doc_snippets.py` | the generated tables of this guide |
| `packrun.py` | what the pack generator runs: glossary, pack and tests, written or (`--check`) compared |
| `tests/` | `test_normalise.py` against small recorded fixtures (`tests/fixtures/`), `test_build_docs.py` against the committed dataset, `test_pipeline.py` (reproducibility, drift, `--no-imf`); no network |

The cache defaults to `<user cache folder>/drishti-realdata` (outside the repository; use `--cache` to move it). A full fetch is about 50 World Bank calls, 8 IMF calls, one UNDP file and
about 260 Factbook files, and takes 10 to 20 minutes at the default pause; the World Bank API is sometimes slow. Run it rarely and with the default pause.

###### Refreshing

The everyday way is the pack's data feed, `drishti.py feed run world-economy` (section 19.15: dry run, `--snapshot`, the source options
after `--`, the internal-only rule for the IMF data). It runs the commands below for you.

```
python3 tools/realdata/realdata.py all --refresh      # download again, normalise, regenerate glossary, packs, tests and guide tables
python3 tools/realdata/realdata.py check              # clean when everything committed matches
python3 tools/packgen/world/make.py --check           # clean when the pack matches the dataset
python3 tools/packgen/politics/make.py --check
python3 tools/drishti.py pack check modules/external_data/packs/world-economy modules/external_data/packs/world-economy
python3 -m pytest tools/realdata/tests
```

Review the diff of `tools/realdata/dataset/` (that is the change in the world), and update the vintage notes if a source changed its format. The UNDP file name carries
the report year (the `csv:` address under `undp:` in `sources.yaml`): move it when a new HDR is published. The Factbook mirror is pinned to the commit that was current when fetched; a
refresh pins the newest.

How the Factbook is read: *Government type*, *Capital*, *Independence*, *Executive branch* (chief of state, head of government, how chosen, last and next election),
*Legislative branch* (the lower and upper chamber: seats, system, term, parties elected and seats per party), *Political parties*, *Area*, *Languages*, *Religions* and the
*Exchange rates* currency code. A Factbook profile is matched to a World Bank country by its Internet country code (the ISO 3166 alpha-2 code, with a few exceptions) and then by
name; unmatched profiles are listed in `meta.json` (`factbookUnmatched`: dependencies and uninhabited territories the World Bank does not list). Texts such as office holders
(`President Droupadi MURMU (since 25 July 2022)`) are shown as published: the tool splits off only the *since* date, it does not parse names.

###### Generated outputs stay consistent

`tools/packgen/world/make.py` (joining the halves `tools/packgen/economics/make.py` and `tools/packgen/politics/make.py`) writes `pack.yaml`, the Sutras, `samples/`, `guides/`, `config/help.yaml` and `config/about.yaml`;
`--check` fails if any differs. They also write `config/about.yaml`'s source and the pack `tests/` (see `about.py` and `pack_tests.py`). Only `config/formats.yaml` (the `pc1` and `pc2` formats that add a `%` sign to values already in percent) is kept by hand. The
pack tests are one to five real countries per kind (India, the United States, Brazil, Nigeria, Japan) with `expect.yaml` (`noErrors`, `nonEmpty`, help coverage 100%); which ones is in `tools/realdata/pack_tests.yaml`.

```
$ python3 tools/drishti.py pack check modules/external_data/packs/world-economy modules/external_data/packs/world-economy
== economics: sutra lint: exit 0
== economics: sutra test: exit 0
     economy: help coverage 8/8 (100%)
     ...
== world-economy: sutra lint: exit 0
== world-economy: sutra test: exit 0
```

![Brazil's lower-chamber election](img/realdata/election-brazil.jpg)
![A governance indicator: Nigeria, rule of law](img/realdata/indicator-nigeria-rule-of-law.jpg)

The pictures are made by `tools/docs/shots/realdata.py` (`python3 tools/docs/screenshots.py --guide realdata`) on a server started with
`DRISHTI_PACKS=world-economy`.

#### news-and-markets

**Sources:** `quote` and `news`, both **internal only** (section 19.11). The topics and listed companies are hand-written reference data (`modules/news_and_events/packs/news-and-markets/tools/make_samples.py`), committed as `data/testdata/news-and-markets/{news-topic,listed-company}` and built into the lake by `drishti.py lake demo`.

`drishti.py feed run news-and-markets` wraps `tools/testdata/capture_market.py` (also `drishti.py testdata capture-market`): the
documents are worked out by the pack's two Python sources (`modules/news_and_events/python/quotes.py` and `headlines.py`), so they have exactly
the shape the Sutras read; no server is started. Both sources are internal only.

```bash
python3 tools/drishti.py feed status news-and-markets                  # also shows the committed snapshot
python3 tools/drishti.py feed run news-and-markets --dry-run
python3 tools/drishti.py feed run news-and-markets --snapshot                 # a snapshot in <data>/datafeeds/sources/news-and-markets/testdata
python3 tools/drishti.py feed run news-and-markets --snapshot --internal-ok   # replace the committed snapshot in data/testdata
python3 tools/drishti.py lake demo                                   # then rebuild the demo lake from it
```

- `--years N` / `--since YEAR` choose the quote history: the smallest range the connector accepts that covers it (1y, 2y, 5y,
  10y, else max).
- `--scope TSLA,NVDA,NEWS-Tesla` adds tickers (quotes) and news ids to the pack's twenty companies and fifteen topics.
- `--delay` (at least 2 seconds), `--server`, `--jar`, `--port`, `--token-file` pass through to the capture.
- The check reads the snapshot back: ids unique and sorted, every document stamped as a snapshot.
- There is no download cache here (the server fetches); a failed call is retried after 5, 10, 20 and 40 seconds, and a rerun
  replaces the snapshot.

**Check it:** `QUOTE QUOTE-AAPL <GO>` shows the captured quote with its snapshot stamp. **Offline:** the committed snapshot is what the
demo serves; the server never fetches a quote or a headline. A name or ticker outside the feed's list is **not held** until you add it
to the feed's scope (`feed run news-and-markets -- --scope TSLA,NEWS-Bitcoin`). The pack's `news-feed-store` (on as shipped; it
reads the lake only) answers with what the feed loaded before the snapshot, and is empty until the feed has run.

##### Live lookup

The live lookup fetches **one** quote or **one** name's headlines that the feed does not hold, when a person asks for it. It is
off as shipped, and it is for internal use only.

> **Your typed name leaves the site.** A lookup sends the ticker or the name you type to Yahoo Finance (`query1.finance.yahoo.com`)
> or Google News (`news.google.com`). Yahoo's terms forbid redistribution, and headlines belong to their publishers. Do not type
> anything you would not send to those services.

**Turn it on** (all three are needed; offline mode, `DRISHTI_OFFLINE`, never starts it):

```bash
DRISHTI_NEWS_LOOKUP_ENABLED=true          # the news-lookup connector and its cache tables
DRISHTI_NEWS_LOOKUP_INTERNAL_OK=true      # the terms acknowledgement: without it the connector does not start, and says why
DRISHTI_COMPUTE_ENABLED=true              # the pack's Python function runs in a compute pool
```

**Who and how.** A lookup needs the permission `data:lookup` (administrators as shipped; grant it to a role in Admin → Roles). It is
asked explicitly, never by a read. You can ask in four ways:

- **Look up live** on a not-held page (`/v/quote/QUOTE-TSLA`);
- the command word `LOOKUP QUOTE-TSLA <GO>`;
- `POST /api/v1/lookup/quote/QUOTE-TSLA` (or `/news/NEWS-Bitcoin`);
- `python3 tools/drishti.py doctor --server <url> --lookup-probe QUOTE-TSLA`.

The console shows the button and the word's page only when the server offers a lookup to you (`GET /api/v1/lookup/offer?id=...`):
the connector runs, you hold `data:lookup`, the site is not offline, the function is on and the source is not paused. Otherwise it
shows the server's own words of why not.

Above the button is the notice of where the name goes. It names the source's hosts and its terms (`notice.<source>` of the
connector). Before your first lookup you tick a box to say you have read it. The console remembers this for you alone (a cookie
that carries a digest of your name). No assistant or AI tool triggers a lookup.

**What a read sees.** The `news-lookup` connector sits after `news-feed-store` and before the snapshot in the `news` and `quote`
chains. A read answers from what earlier lookups fetched: memory first, then the cache tables `news.lookup-news` and
`news.lookup-quote` in `newslake` (kept 7 days). A quote younger than 60 s (a headline list, 10 min) is served as is. An older one is
served marked `STALE` with its age, up to a day (headlines, 7 days). Each document's `PROVENANCE` carries `SOURCE`, `FETCHED_AT`
and `VIA: lookup`. A read never reaches the web and never fails because of the lookup. A name that is not held gets one line of why:
the lookup is off, the site is offline, the service does not know the name, or the lookup was refused or failed.

**Where an answer may go.** A looked-up answer follows the same rule as the feed's quotes and headlines. With the terms
acknowledgement (`DRISHTI_NEWS_LOOKUP_INTERNAL_OK=true`, server setting `drishti.lookup.internal-ok`), which a site gives before the
lookup can run at all, a looked-up answer can be read and exported inside the site like a feed row (a download, a pivot export, a
search as CSV or JSON Lines, an API copy, a GenUI read). Passing it on outside the site is the site's responsibility: Yahoo's terms
forbid redistribution, and headlines belong to their publishers. Each answer is marked internal only in its document
(`PROVENANCE.INTERNAL_ONLY: true`).

Nothing the lookup holds leaves with Drishti itself. The cache tables are never committed to test data, built by `lake demo` (which
refuses a dataset of the kinds `lookup-news` or `lookup-quote` in words) or carried in a bundle.

Without the acknowledgement (a node where it is not given, or rows left after a site withdraws it), the cache kinds `lookup-news` and
`lookup-quote` (`drishti.lookup.cache-kinds`) are refused whole at every exit, and a marked document that reaches one is refused in
words. The exits are:

- a download (the Data view, a Flight read, a chart's detail read);
- a pivot export, or a search as CSV or JSON Lines;
- an API copy (the raw record, `GET /api/v1/entities/<kind>/<id>/raw`, and the kernel's `Records.raw`);
- a GenUI read (a board's view).

Rows are never silently left out. The cache kinds are also on the Data view's internal-only list
(`drishti.data-view.internal-only`), so a site that refuses internal-only downloads refuses them too.

**Limits on each node:** quotes 30 a minute and 2000 a day, headlines 20 a minute and 1000 a day, one person 10 a minute. At most four
fetches run at once on a node (`max-inflight`); one more is refused in words rather than queued behind a slow service. The pack
function runs in its own compute pool, `lookup` (`config/compute/compute.yaml`: 2 workers, `DRISHTI_COMPUTE_LOOKUP_WORKERS`, 256 MB,
10 s), apart from other pack functions. A 429 or
403 pauses the source for its `Retry-After`, or else for 15 minutes, doubling up to 2 hours. Only the hosts of each source's
address are allowed (`hosts.<source>`), with at most two redirects inside that list. A quote answer is at most 256 KB and a
headline answer 1 MB, within 4 s. The web call is the host's catalogue function `host/web-get@1`. Only a pack's own Python code
may call it, never a person. Every GET writes one audit line (host and status, never the query). Every lookup writes one
audit line with the person's name (the action is written `data.lookup`; the permission is `data:lookup`). No person's name goes into a cache row, a key or a document.

**Check it.** `python3 tools/drishti.py doctor --server <url>` lists the lookup's checks without fetching anything: the
acknowledgement, the allow-list against each source's address, the function and compute, the cache tables, and a paused source.
`GET /api/v1/lookup` (administrators) gives the same checks with health and the cache counts. The settings are in
[CONFIGURATION](../admin/CONFIGURATION.md) (`lookup` plugin, `DRISHTI_NEWS_LOOKUP_*`). The Python is
`modules/news_and_events/python/news_lookup/entry.py`; it shares `quotes.py` and `headlines.py` with the feed.

#### market_data

**Sources:** `ecb-fx`, `us-treasury`, `sofr` and `estr` (section 19.11). The pack's committed samples and test data are synthetic (the application's own test-data generator); these
official sources are optional. FRED (the `fred-feed` connector) needs a personal API key and is left to the live connector.

`drishti.py feed run market_data` captures the official sources the pack's feed connectors read live
(`ecb-fx-feed`, `us-treasury-feed`, `nyfed-sofr-feed`, `ecb-estr-feed`; off by default), so the data works offline. The pack's
committed samples are synthetic and generated, and are never overwritten: the output always goes to the data folder or to a
folder outside the repository.

```bash
python3 tools/drishti.py feed run market_data                                  # a year of history, loaded into capitalmarket
python3 tools/drishti.py feed run market_data -- ecb-fx --years 5 --scope USDMXN,EURSEK
python3 tools/drishti.py feed run market_data -- us-treasury sofr --since 2020
```

It writes one file a kind and business date, named by the load rules ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md#5-routing-business-dates-modes-repeats-and-undo)):
the date is each document's `AS_OF`, the day of its newest observation, in the pack's own shapes (UPPER_SNAKE): `fx-spot.<date>.jsonl`
(`FX-EURUSD` and eleven more pairs, crosses through EUR, with daily `HISTORY`), `ir-curve.<date>.jsonl` (`CRV-USD-UST-PAR`: the latest
par curve and the 2Y, 10Y and 30Y history) and `rate-fixing.<date>.jsonl` (`FIX-SOFR`, `FIX-ESTR`, newest fixing first; two files when
the two fixings are of different days). Every document carries `PROVENANCE` (source, URL, licence, retrieval time). The feed loads
each under the date in its name into `capitalmarket` (`dated: source` in its feed file), so a run replaces exactly the dates it brings.
The daily run is **incremental by day**: it loads only the business dates after the last one in its state (`data/datafeeds/market_data/state.json`),
so a holiday is a run with nothing to load; it asks the sources for a year before that day (`options.history-days`, 365) so each
series document keeps its whole `HISTORY`. `--since YYYY-MM-DD` is the one-off backfill: everything from that day, every date loaded again.

**Check it:** the feed checks every document it wrote; after loading, `FIX FIX-SOFR <GO>` shows the fixing history. **Offline:**
`feed run market_data --offline` rebuilds the files from the cache.

#### us-equities

**Sources:** `trackers` (the index members: the stocks the tracking ETFs SPY, QQQ, DIA and IWM (Russell 2000) report in their newest
Form N-PORT, read from the funds feed's download cache, so the funds feed runs first; IWM joins when the data set has its report;
public domain), `wikidata` (headquarters, founded, website, LEI and
the date a member joined its index, CC0), `nasdaq` (the listing market), `sec` (companies, SIC codes, filings, financial facts; public
domain), `gleif` (each company's LEI, CC0), and `prices` (Yahoo Finance daily prices, **internal only**, never part of a default
refresh).

**Why the tracking ETFs.** Index providers' constituent lists are proprietary. A fund that tracks an index must report every holding
to the SEC, so its equity holdings are the index's members on its report date (each index page names the fund, the date and the
filing). Wikidata's member lists are out of date (its S&P 500 lacks Exxon Mobil, BlackRock and
about 80 others and still listed 44 former members. A company Wikidata still lists but no tracking ETF holds stays in the pack, in no
index; a holding the SEC no longer lists (taken private or merged since the report) is named in the index page's note.

`drishti.py feed run us-equities` wraps the pack's generator, `tools/packgen/us_equities/fetch.py` (the network) and `make.py`
(the build, offline): a refresh of the committed pack writes exactly what `make.py` writes, then runs `make.py --check`. The four
company sources are openly licensed, so a plain refresh rebuilds the committed data. SEC EDGAR gets the
User-Agent it asks for, the feeds' one User-Agent (`Drishti ajsinha@gmail.com`; `DRISHTI_FEEDS_USER_AGENT` overrides it), and fewer than 8 requests a
second (its limit is 10); GLEIF and Wikidata about one a second.

**Where the refresh writes.** The documents follow the standard data pattern: one gzipped JSON Lines snapshot per kind,
`data/testdata/us-equities/<kind>/<kind>.<date>.jsonl.gz` (the load rules' name), listed in `data/testdata/testdata.yaml`; the pack's `samples/` folder keeps
only a few reference documents and its guide and README are rebuilt. The server reads the data from the demo lake through the pack's
Delta connector `us-equities-store`, never through the demo connector, so after a refresh rebuild the lake:
`python3 tools/drishti.py lake demo` (or `python3 tools/drishti.py lake demo-all`).

```bash
python3 tools/drishti.py feed status us-equities                           # also the committed pack's companies and retrieval date
python3 tools/drishti.py feed run us-equities --dry-run
python3 tools/drishti.py feed run us-equities --snapshot                          # the committed pack (about 1,100 SEC and 500 GLEIF calls)
python3 tools/drishti.py feed run us-equities --snapshot --offline                # rebuild the committed pack from the cache only
python3 tools/drishti.py feed run us-equities --snapshot -- --scope TSLA,CIK:1326380,FILINGS:40,YEARS:15
                                                                         # a widened build in <data>/datafeeds/sources/us-equities
python3 tools/drishti.py feed run us-equities --snapshot -- prices --server http://localhost:18080 --scope AAPL,MSFT
                                                                         # internal only: a price snapshot in the data folder
```

- **The cache** (`<data>/datafeeds/sources/cache/us-equities`, or `--cache`) holds what `fetch.py` keeps: the Wikidata query results,
  the Nasdaq files, the SEC ticker file, each company's submissions (metadata of the recent filings) and its XBRL facts reduced
  to the annual values of the pack's concepts, and the GLEIF records. A file stays until it is removed, so a broken run resumes;
  `--max-age HOURS` fetches files older than that again (the old one is put back if the new fetch fails). Every file is in
  `cache-index.json` (URL, time, sha256, size).
- **`--scope`** widens the build (comma separated): a ticker (`TSLA`) or `CIK:<n>` adds a company (listed under a `SCOPE`
  membership, "Added with --scope (not an index)"); `INDEX:<CODE>=<Wikidata QID>[=<name>]` adds an index's current members
  (the QID of the index item in Wikidata); `FILINGS:<n>` keeps more recent filings a company (default 20);
  `YEARS:<n>` or `--years N` more fiscal years (default 10); `CONCEPT:<NAME>=<tag>[|<tag>...][@<unit>][@instant]` another
  annual XBRL concept (`CONCEPT:CASH=CashAndCashEquivalentsAtCarryingValue@USD@instant`).
- **A widened build goes to the data folder**: `<data>/datafeeds/sources/us-equities/packs/us-equities`, a whole pack (the hand-written
  manifest, Sutras and help copied, the reference samples and guide generated), with its snapshot beside it in
  `<data>/datafeeds/sources/us-equities/testdata/us-equities/<kind>/`, checked with `make.py --check --pack`. Its cache is
  `scoped/<hash>` inside the cache, seeded from the plain cache less what the scope changes (submissions for `FILINGS`, facts for
  `YEARS` and `CONCEPT`, the Wikidata members for `INDEX`). `--into-pack` writes a widened build over the committed pack, on
  purpose only; without it `--out modules/external_data/packs/us-equities` with a scope is refused.
- **Prices are internal only.** The pack ships no prices; the `prices` source works out `price-history/PX-<ticker>` itself
  (`modules/news_and_events/python/quotes.py`, with the settings in `config/feeds/yahoo-prices.yaml`, `options.quotes`; `--delay` at least 2 s,
  `--limit N`). It is the feed `yahoo-prices` (internal only, off as shipped), loads the `capitalmarket` lake, which the pack's
  `us-equities-price-store` reads once you turn it on (`DRISHTI_US_EQUITIES_PRICES_ENABLED=true`), and writes
  `<data>/datafeeds/sources/us-equities/prices/price-history/price-history.<date>.jsonl.gz`, each document stamped as a snapshot; into a
  committed folder only with `--internal-ok`. Each ticker is cached under `prices/` in the cache, so `--offline` rebuilds it.

**Check it:** `make.py --check` (run by the feed; without a cache it checks the committed snapshot); `USEQ AAPL <GO>` opens a
company. **Offline:** `feed run us-equities --offline`.

#### gleif

**Sources:** `golden`, `api`, `mapping` and `golden-lei` (section 19.11).

`drishti.py feed run gleif` wraps the pack's generator, `tools/packgen/gleif/fetch.py` (the network) and `make.py` (the build,
offline): a refresh of the committed pack writes exactly what `make.py` writes, then runs `make.py --check`, and an offline refresh
from an unchanged cache reproduces the committed data byte for byte. Everything GLEIF publishes is CC0 1.0 (attribution
appreciated). GLEIF gets the feeds' one User-Agent (`Drishti ajsinha@gmail.com`; `DRISHTI_FEEDS_USER_AGENT` overrides it) and at
most one API call a second (GLEIF allows 60 a minute).

**Where the refresh writes.** As for us-equities: one snapshot per kind, `data/testdata/gleif/<kind>/<kind>.<date>.jsonl.gz`,
listed in `data/testdata/testdata.yaml`, served from the demo lake by the pack's Delta connector `gleif-store` (never the demo
connector); `samples/` keeps a few reference documents. Rebuild the lake after a refresh: `python3 tools/drishti.py lake demo`.

```bash
python3 tools/drishti.py feed status gleif                           # also the committed pack's entities and golden-copy date
python3 tools/drishti.py feed run gleif --dry-run                # the universe today, the downloads; changes nothing
python3 tools/drishti.py feed run gleif --snapshot                          # the committed pack: ~90 MB of golden copy and mapping files, ~70 API calls
python3 tools/drishti.py feed run gleif --snapshot --offline                # rebuild the committed pack from the cache only
python3 tools/drishti.py feed run gleif --snapshot -- --scope GROUP:784F5XWPLTWKTBV3E584,CAP:600
                                                                   # Goldman Sachs' whole group, in <data>/datafeeds/sources/gleif
python3 tools/drishti.py feed run gleif --snapshot -- golden golden-lei api mapping --scope COUNTRY:LU --since 2025
                                                                   # every Luxembourg entity updated since 2025, from the bulk file
```

- **The sources.** `golden`: the golden copy's level 2 files, the relationship records (`rr`, about 24 MB zipped) and the
  reporting exceptions (`repex`, about 62 MB), downloaded whole and reduced into `reduced/` (the consolidation relationships;
  the exceptions of the pack's entities). `api`: the LEI record of every entity of the pack, 200 a request (`filter[lei]`), and
  the code lists (entity legal forms, countries, LEI issuers). `mapping`: the BIC, ISIN, MIC and OpenCorporates mapping files
  (the ISIN file is about 33 MB zipped), reduced to the pack's entities. `golden-lei`: the level 1 bulk file (about 480 MB
  zipped), only for `COUNTRY:` pulls into the data folder; never part of a default refresh, never into the committed pack.
- **The universe.** The seeds are the us-equities companies with an LEI (from that pack's committed snapshot,
  `data/testdata/us-equities/us-company/`) and the banks,
  insurers, asset managers and market infrastructures pinned in `fetch.py` (`SEEDS`, LEIs resolved once by legal name). Each
  seed brings its ownership group: its ultimate parent and every entity it consolidates, level by level, at most 50 a group
  (`GROUP_CAP`; a group page says when GLEIF has more).
- **The cache** (`<data>/datafeeds/sources/cache/gleif`, or `--cache`) keeps every download as served (`golden/`, `mapping/`,
  `api/records/` batches) and the reductions (`reduced/`); a file stays until removed, so a broken run resumes, and only LEIs
  not yet cached are asked for. `--max-age HOURS` fetches the golden copy, mapping files and code lists again when older (the old
  one is put back if the new fetch fails). Every download is in `cache-index.json`.
- **`--scope`** widens the build (comma separated): `LEI:<lei>` or `GROUP:<lei>` adds that entity's group; `COUNTRY:<XX>` the
  entities with a legal address in the country (the LEI API, at most `--max-pages` pages of 200, default 10; every one with
  `golden-lei`); `NAME:<text>` what GLEIF's full-text search finds (one page of 200); `TICKERS-FROM:us-equities` the us-equities
  companies of the widened us-equities build's snapshot in the data folder when there is one (or
  `TICKERS-FROM:<a us-company .jsonl or .jsonl.gz>`);
  `CAP:<n>` up to n entities a group. `--years N` / `--since YEAR` keep only the `COUNTRY:` and `NAME:` entities whose LEI record
  was updated in that period.
- **A widened build goes to the data folder**: `<data>/datafeeds/sources/gleif/packs/gleif`, a whole pack (the hand-written manifest,
  Sutras and help copied, reference samples and guide generated), with its snapshot in `<data>/datafeeds/sources/gleif/testdata/gleif/`,
  checked with `make.py --check --pack`. `--into-pack` writes it over the
  committed pack, on purpose only (never with `golden-lei`); without it `--out modules/reference_data/packs/gleif` with a scope is refused.

**Check it:** `make.py --check` (run by the feed); `LEI 8I5DZWZKVSZI1NUHU748 <GO>` opens an entity, `LEIG ALL <GO>` every group.
**Offline:** `feed run gleif --snapshot --offline` reproduces the committed data from the cache byte for byte.

#### funds

**Sources:** `tickers`, `nasdaq`, `nport` (the newest quarter), `ncen` and `rr` (the newest four quarters each) and `gleif` (level 2 relationship records, reused from the gleif pack's cache when it has them); section 19.11.

`drishti.py feed run funds` downloads the data sets into its cache and runs the pack's generator, `tools/packgen/funds/make.py` (the
build, offline: it streams the N-PORT tables once and keeps the 200 largest funds and ETFs by net assets that have a ticker), then
`make.py --check`. SEC requests carry the one feeds User-Agent (`DRISHTI_FEEDS_USER_AGENT`; the SEC asks for a contact in it) and go
one at a time.

**The downloads are large** (an N-PORT quarter is about 450 MB, four quarters of risk/return summaries about 200 MB, N-CEN 6 to 16 MB
a quarter) and stay in `<data>/datafeeds/sources/cache/funds`, never in git; a file younger than `--max-age` hours (a week by default) is
reused. **Where `--snapshot` writes:** the committed snapshot, gzipped JSON Lines under `data/testdata/funds/<kind>/` (the fund kind
in parts of about 1 MB, about 6.6 MB in all with the holders), listed in `data/testdata/testdata.yaml` and served from the demo lake by the pack's Delta
connector `funds-store`; `samples/`, the README, the guide and the glossary (`config/about.yaml`) of `modules/external_data/packs/funds`. Rebuild
the demo lake after it: `python3 tools/drishti.py lake demo`. A plain `feed run funds` loads the same kinds into `capitalmarket`.

```bash
python3 tools/drishti.py feed status funds                           # its last runs: last success, rows, failures
python3 tools/drishti.py feed run funds --dry-run                # the quarters and files a refresh would fetch; changes nothing
python3 tools/drishti.py feed run funds --snapshot                          # the committed pack: about 700 MB of downloads, then make.py and --check
python3 tools/drishti.py feed run funds --snapshot --offline                # rebuild the committed pack from the downloads only
python3 tools/drishti.py feed run funds --snapshot -- ncen rr --since 2025     # every quarter of the census and the summaries since 2025
python3 tools/drishti.py feed run funds --snapshot -- --scope FUNDS:300,HOLDINGS:1000
                                                                   # the 300 largest, 1,000 holdings a fund, in <data>/datafeeds/sources/funds
```

On Windows the same through `py -3.13 tools\drishti.py feed run funds --dry-run`; on Linux and macOS
`python tools/drishti.py feed run funds` takes the same arguments.

- **The 200.** Every fund's newest N-PORT report in the quarter (amendments win over the report they amend), ranked by net assets;
  a fund needs a ticker (a share class in `company_tickers_mf.json`, or, for a unit investment trust such as SPY or DIA, its
  listed ticker in `company_tickers_exchange.json`). Money market funds file Form N-MFP, not N-PORT, so they are not among them.
- **The holdings.** A fund keeps its 600 largest holdings by value (every S&P 500 fund whole) and the totals of the rest; the
  reverse look-through (`HELD`) counts every holding. The index tab's weights are computed from SEC data (shares outstanding times
  the price the filings imply) because index weights are proprietary.
- **`--scope`** widens the build: `FUNDS:<n>` the n largest funds, `HOLDINGS:<n>` the holdings kept a fund. A widened build goes to
  `<data>/datafeeds/sources/funds` (`packs/funds` and `testdata/funds`); `--into-pack` writes it over the committed pack, on purpose only.

**Check it:** `make.py --check` (run by the feed); `FUND QQQ <GO>` opens a fund, `HELD AAPL <GO>` the funds holding Apple.
**Offline:** `feed run funds --snapshot --offline` rebuilds the committed data from the downloads; without them `make.py --check` checks the committed
snapshot against what it derives. The guide is [WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md) (Part III: where the data comes from).

#### The public-sector packs

Six public-sector packs (four of the external_data module, two of news_and_events), each filled every day by its own feed into your own `worldlake` or `newslake`; nothing is
committed but a few sample documents (from the feeds' recorded fixtures). The guide is [WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md)
(the default selection of each source, the licences, changing what is pulled); the worked example is
[section 21](#21-worked-example-from-a-feed-to-a-screen).

The feeds and what they write (each page lists its sources, licence, schedule and the contract of every dataset):
[`world-development`](../../config/feeds/world-development.md), [`central-banks`](../../config/feeds/central-banks.md) (the FRED
series need `DRISHTI_FRED_API_KEY`; without it the Bank of Canada's still load), [`national-statistics`](../../config/feeds/national-statistics.md),
[`oecd`](../../config/feeds/oecd.md), [`official-news`](../../config/feeds/official-news.md) and [`gdelt-events`](../../config/feeds/gdelt-events.md).

```bash
python3 tools/drishti.py feed run world-development --dry-run    # what it would ask; nothing changes
python3 tools/drishti.py feed run world-development              # pull what is new, load into worldlake
python3 tools/drishti.py feed run official-news --load inbox     # through the data inbox
py -3.13 tools\drishti.py feed run oecd    # Windows
```

Each feed file (`config/feeds/<pack>.yaml`) records every source's licence and terms in `options.sources`; the Bank of England, OSFI and
the Canada Gazette allow no commercial reuse, so their releases carry `INTERNAL_ONLY: true` and Export data refuses them.

**Check it:** `drishti.py feed status <feed>`; `WDI WDI-CAN <GO>`, `PRESS PRESS-FED <GO>`. **Offline:** the feeds need their sources; a
run without the network fails in words and the lake keeps its latest date.

### 19.16 Not covered

- **Region maps** (Natural Earth, public domain) come with Drishti Elements (its own map tool keeps its own download), not a pack.
- **FRED** (the market_data pack's `fred-feed`) needs a personal API key and FRED's terms limit redistribution of some
  series; it is left to the live connector.

## 20. Public sector: government data and free news

The **public sector** is government and official data, and free news, from public sources: packs of the **external_data** and **news_and_events** modules,
offered together by the `drishti.public-sector` distribution. Six packs, each filled every day by its own feed, show a country's development, a central bank's rates, a national statistic, an OECD
member's cycle, the press releases of central banks, regulators and governments, and what the world's news said about a country yesterday.
Every source's licence is recorded; what may not be redistributed is marked internal only.

The hands-on companion is [the worked example](#21-worked-example-from-a-feed-to-a-screen). The feeds machinery (run, load, schedule, monitor, write a
feed) is the [External data guide](WORLD_DATA_GUIDE.md); every column of every kind is in the data contracts (section 4).

### Contents

1. [The modules and their functions](#201-the-modules-and-their-functions)
2. [Turn it on, or off](#202-turn-it-on-or-off)
3. [The screens](#203-the-screens)
4. [The packs and their data contracts](#204-the-packs-and-their-data-contracts)
5. [The feeds](#205-the-feeds)
6. [Licences and internal-only data](#206-licences-and-internal-only-data)
7. [Changing what is pulled](#207-changing-what-is-pulled)
8. [Tests](#208-tests)
9. [Troubleshooting](#209-troubleshooting)
10. [Later sources](#2010-later-sources)

### 20.1 The modules and their functions

| Part | What it is |
|---|---|
| Modules | `external_data` (`world-development`, `central-banks`, `national-statistics`, `oecd`) and `news_and_events` (`official-news`, `gdelt-events`): content only (packs, functions, lenses; no Java of its own), each declared by its own manifest (`modules/<id>/module.yaml`, the one source the access registry reads) and switched by `config/modules/<id>.yaml` ([KERNEL_AND_MODULES.md](../architecture/KERNEL_AND_MODULES.md)) |
| Distribution | `drishti.public-sector` (`config/distributions/drishti.public-sector.yaml`) ships exactly these two modules |
| Lakes | `worldlake` (development, central banks, statistics, OECD) and `newslake` (official news, GDELT): their lake files ship with exactly these packs' tables |
| Feeds | one a pack, `config/feeds/<pack>.yaml`, daily, on drishti-feeds (section 5) |

The functions (command words), each owned by its module and gated by the access registry:

| Word | Kind | Opens |
|---|---|---|
| `WDI` | [`development-profile`](../contracts/packs/world-development.md#example-world-development-development-profile) ([contract](../contracts/packs/world-development.md#wdi-development-profile-development-profile)) | a country's development profile (World Bank) |
| `WDIS` | [`development-series`](../contracts/packs/world-development.md#example-world-development-development-series) ([contract](../contracts/packs/world-development.md#wdis-development-indicator-series-development-series)) | one World Bank indicator of one country by year |
| `CBANK` | [`central-bank`](../contracts/packs/central-banks.md#example-central-banks-central-bank) ([contract](../contracts/packs/central-banks.md#cbank-central-bank-central-bank)) | a central bank: policy rate, last move, series |
| `CBSER` | [`rate-series`](../contracts/packs/central-banks.md#example-central-banks-rate-series) ([contract](../contracts/packs/central-banks.md#cbser-central-bank-series-rate-series)) | one central-bank or market series (FRED, Bank of Canada) |
| `NSTAT` | [`statistics-series`](../contracts/packs/national-statistics.md#example-national-statistics-statistics-series) ([contract](../contracts/packs/national-statistics.md#nstat-national-statistic-statistics-series)) | one Statistics Canada series by vector |
| `OECD` | [`oecd-country`](../contracts/packs/oecd.md#example-oecd-oecd-country) ([contract](../contracts/packs/oecd.md#oecd-oecd-country-oecd-country)) | an OECD member's latest measures, the members on a map |
| `OECDS` | [`oecd-series`](../contracts/packs/oecd.md#example-oecd-oecd-series) ([contract](../contracts/packs/oecd.md#oecds-oecd-series-oecd-series)) | one OECD measure of one member by period |
| `PRESS` | [`release-source`](../contracts/packs/official-news.md#example-official-news-release-source) ([contract](../contracts/packs/official-news.md#press-official-press-releases-release-source)) | a publisher's latest press releases, each a link |
| `PREL` | [`press-release`](../contracts/packs/official-news.md#example-official-news-press-release) ([contract](../contracts/packs/official-news.md#prel-press-release-press-release)) | one press release |
| `GDELT` | [`event-country`](../contracts/packs/gdelt-events.md#example-gdelt-events-event-country) ([contract](../contracts/packs/gdelt-events.md#gdelt-world-events-by-country-event-country)) | a country's day in the world's news |

The packs' own codes open their overviews: `WDEV`, `CBNK`, `STCAN`, `OECDP`, `ONEWS`, `GDLT`.

### 20.2 Turn it on, or off

The modules are **on** as shipped (`enabled: true` in `config/modules/external_data.yaml` and `config/modules/news_and_events.yaml`). The
public-sector packs are on by default, like every shipped pack (a site switches one off in Admin → Artifacts, or names its own list in
`DRISHTI_PACKS`):

```bash
java -jar lib/drishti-server-*-exec.jar
```

**Off** is a module off (`config/modules/<module>.yaml` `enabled: false`, `POST /api/v1/admin/modules`, or
`DRISHTI_MODULES_EXTERNAL_DATA_ENABLED=false` / `DRISHTI_MODULES_NEWS_AND_EVENTS_ENABLED=false`, then a restart): its packs and their connectors do not load, and its
functions are gone everywhere (command line, type-ahead, search, menus, the APIs behind them, `404 DRS-1026`). A single function is switched off by an administrator on
the Functions page.

### 20.3 The screens

Every screen is a Sutra built from the Drishti UI kit (`config/ui-kit/fragments`: `series-line`, `region-map`, `ranked-bars`,
`source-footer`) and the kit's panel kinds (tables, key-value lists), drawn by Drishti Elements (drishti-chart with its maps,
drishti-grid). No screen has code of its own. A web address in a cell is a link that opens the original in a new tab.

| Screen | Strip | Panels |
|---|---|---|
| `WDI WDI-CAN` | country, region, income group, capital, population, GDP per head | the indicators with their latest year (a row opens its series); the **world map shaded by GDP per head** (a country opens its profile); source and licence |
| `WDIS WDIS-IND-NY_GDP_MKTP_KD_ZG` | indicator, latest, unit, year, previous, change | the history by year (chart); the World Bank's definition; F7 the country |
| `CBANK CBANK-FED` | policy rate, as of, last move and its size in basis points, currency | the policy rate over two years (chart); the bank's series with latest value and change (a row opens it); press releases one link away |
| `CBSER CBSER-FRED-DGS10` | latest, unit, date, change on the day and the year, high, low | the history (chart); what the series is; F7 the bank |
| `NSTAT NSTAT-V41690973` | latest, unit, period, change, change %, on the year %, release time | the history (chart); table, vector, frequency, scale |
| `OECD OECD-CAN` | leading indicator, unemployment, inflation, GDP growth | the measures (a row opens its history); the **members on a map shaded by inflation** |
| `OECDS OECDS-USA-CLI` | measure, latest, unit, period, change | the history (chart); the dataflow; F7 the member |
| `PRESS PRESS-FED` | publisher, type, country, releases kept, latest, last pull, internal only | the **latest releases newest first** (a title opens the release, the address the original); releases by category; the terms of reuse |
| `PREL <id>` | publisher, published, category, country, internal only | the title, the feed's summary, the original's address, the publisher |
| `GDELT GDELT-USA` | day, events, mentions, average tone, tone against the window, Goldstein, conflict % | tone by day (chart); the day's events by CAMEO category; the **world map shaded by tone**; the most-mentioned stories, each a link |

### 20.4 The packs and their data contracts

Every kind has a data contract (`config/packs/<pack>/contracts/<kind>.contract.yaml`): its key, its grain, its storage (connector,
lake table), its cadence (daily, the feed's schedule) and every field with its type, presence, unit, an example and its meaning. The
contracts are the one place for the data; the pages below are generated from them (`tools/contracts.py docs`), and each kind's worked
example (a real record as JSON, every field explained) is under [docs/contracts/samples](../contracts/packs/README.md).

| Pack | Kinds (each: its example and its contract) | Contracts | Lake table |
|---|---|---|---|
| `world-development` | [`development-profile`](../contracts/packs/world-development.md#example-world-development-development-profile) ([contract](../contracts/packs/world-development.md#wdi-development-profile-development-profile)) (key `PROFILE_ID`, `WDI-<ISO3>`), [`development-series`](../contracts/packs/world-development.md#example-world-development-development-series) ([contract](../contracts/packs/world-development.md#wdis-development-indicator-series-development-series)) (`SERIES_ID`, `WDIS-<ISO3>-<code>`) | [world-development.md](../contracts/packs/world-development.md) | `worldlake/development/<kind>` |
| `central-banks` | [`central-bank`](../contracts/packs/central-banks.md#example-central-banks-central-bank) ([contract](../contracts/packs/central-banks.md#cbank-central-bank-central-bank)) (`BANK_ID`, `CBANK-<id>`), [`rate-series`](../contracts/packs/central-banks.md#example-central-banks-rate-series) ([contract](../contracts/packs/central-banks.md#cbser-central-bank-series-rate-series)) (`SERIES_ID`, `CBSER-<FRED or BOC>-<code>`) | [central-banks.md](../contracts/packs/central-banks.md) | `worldlake/centralbank/<kind>` |
| `national-statistics` | [`statistics-series`](../contracts/packs/national-statistics.md#example-national-statistics-statistics-series) ([contract](../contracts/packs/national-statistics.md#nstat-national-statistic-statistics-series)) (`SERIES_ID`, `NSTAT-V<vector>`) | [national-statistics.md](../contracts/packs/national-statistics.md) | `worldlake/statistics/<kind>` |
| `oecd` | [`oecd-country`](../contracts/packs/oecd.md#example-oecd-oecd-country) ([contract](../contracts/packs/oecd.md#oecd-oecd-country-oecd-country)) (`COUNTRY_ID`, `OECD-<ISO3>`), [`oecd-series`](../contracts/packs/oecd.md#example-oecd-oecd-series) ([contract](../contracts/packs/oecd.md#oecds-oecd-series-oecd-series)) (`SERIES_ID`, `OECDS-<ISO3>-<measure>`) | [oecd.md](../contracts/packs/oecd.md) | `worldlake/oecd/<kind>` |
| `official-news` | [`release-source`](../contracts/packs/official-news.md#example-official-news-release-source) ([contract](../contracts/packs/official-news.md#press-official-press-releases-release-source)) (`SOURCE_ID`, `PRESS-<publisher>`), [`press-release`](../contracts/packs/official-news.md#example-official-news-press-release) ([contract](../contracts/packs/official-news.md#prel-press-release-press-release)) (`RELEASE_ID`, `PREL-<publisher>-<hash>`) | [official-news.md](../contracts/packs/official-news.md) | `newslake/officialnews/<kind>` |
| `gdelt-events` | [`event-country`](../contracts/packs/gdelt-events.md#example-gdelt-events-event-country) ([contract](../contracts/packs/gdelt-events.md#gdelt-world-events-by-country-event-country)) (`EVENT_COUNTRY_ID`, `GDELT-<ISO3>`) | [gdelt-events.md](../contracts/packs/gdelt-events.md) | `newslake/gdelt/<kind>` |

Every document carries `PROVENANCE`: the source, the dataset and its vintage, the retrieval date, the licence, the attribution, the
address and `INTERNAL_ONLY`. Each pack's README (`config/packs/<pack>/README.md`) lists its kinds' data structures; its guide
(`config/packs/<pack>/guides/<pack>.md`, a Help page) ends with the generated *Data contracts* and *Data retrieval* sections.

**One record.** Each kind's example (a real record, every field explained) is its section on the data-sample pages, linked from the table above; the fields are its contract.

The data of the six packs is their committed snapshot, `data/testdata/<pack>/<kind>/<kind>.<date>.jsonl.gz`, written from a live run by
`python3 tools/drishti.py feed run <feed> --snapshot` (the latest data, small selection) and listed in `data/testdata/testdata.yaml` with the lake
it goes to: `drishti.py lake demo` loads it into `worldlake` or `newslake`, once, under the newest business date, and the packs' Delta connectors
read it (`mode.<kind>: effective`: the newest load on or before the day asked). Each pack's README says where its data comes from and how to refresh
it; `data/testdata/README.md` has the one table of every file. The packs' `samples/` keep a few reference documents for the README and the
renderer's tests; they are never served ([DATA_LAKE_GUIDE.md section 6](DATA_LAKE_GUIDE.md)). `central-banks` needs `DRISHTI_FRED_API_KEY`
for the Federal Reserve series; without it the snapshot holds the Bank of Canada's only.

### 20.5 The feeds

Each pack has one feed on drishti-feeds: a feed file `config/feeds/<pack>.yaml` (every key: [External data](WORLD_DATA_GUIDE.md))
and a Feed class in `tools/loaders/(external|news)/`. Each pulls only what is new, writes one JSON Lines file a kind and business date with its
manifest (rows, SHA-256), and is loaded into its lake, replacing that date (a re-run is idempotent).

| Feed | Source | Default selection (`options:`) | Incremental by | Daily at (local) |
|---|---|---|---|---|
| `world-development` | World Bank WDI API v2 (the one fetcher of WDI: world-economy reads its output) | every economy, 15 years, 10 headline indicators in the profile (population, GDP per head, growth, inflation, unemployment, life expectancy, poverty, electricity access, internet use, central government debt); as series also every `kind: wdi` code of `tools/realdata/sources.yaml` back to its `years.first` (`series-from`) and the world, its 7 regions and 4 income groups (`aggregates`, series only) | the WDI source's last-updated date: unchanged, nothing written | 06:30 |
| `central-banks` | FRED API, Bank of Canada Valet | the Fed: target range upper limit, effective rate, 2- and 10-year Treasuries, 10y–2y, CPI, unemployment, total assets; the Bank of Canada: target rate, CORRA, 2- and 10-year yields, USD/CAD; two years of history | each series from 10 days before its last observation | weekdays 18:15 |
| `national-statistics` | Statistics Canada WDS | seven vectors: CPI (raw and seasonally adjusted), unemployment, monthly GDP, population, housing starts, the overnight rate; 60 periods | each vector from a quarter before its last period; a newer release time | weekdays 09:00 |
| `oecd` | OECD Data Explorer SDMX | the 38 members; the composite leading indicator, unemployment, CPI inflation, quarterly GDP growth; from 2020 | from three periods before each measure's last | 07:00 |
| `official-news` | publishers' RSS, Atom, the Federal Register API | the Fed, the ECB, the Bank of Canada, the Bank of England, the SEC, OSFI, the Federal Register, the Canada Gazette (Parts I and II); 90 days, 100 a publisher | a release already seen is never added again | 19:00 |
| `gdelt-events` | GDELT 1.0 daily event files | events by country (the first actor's CAMEO country), 30 days of history, countries with 20 events or more, the top 5 stories | the days after the last one read (at most 7) | 04:30 |

Run them as any feed:

```bash
python3 tools/drishti.py feed list                               # every feed: lake, route, schedule, licence, datasets
python3 tools/drishti.py feed run world-development --dry-run    # what it would ask; nothing changes
python3 tools/drishti.py feed run world-development              # pull, write <data>/datafeeds/world-development/<date>/, load into worldlake
python3 tools/drishti.py feed run official-news --load inbox     # the same through the data inbox: the server loads it
python3 tools/drishti.py feed status gdelt-events                # its last runs from the ledger
python3 tools/drishti.py feed schedule --cron world-development central-banks national-statistics oecd official-news gdelt-events
```

The command is `python3 tools/drishti.py feed run <feed>` (Linux, macOS) and `py -3.13 tools\drishti.py feed run <feed>` (Windows); Admin → Data loads → Feeds shows each
run and offers Run now. Exit codes: 0 ok, 1 failed, 2 refused, 3 locked, 4 partial.

**Keys.** Only FRED needs one: a free key from https://fred.stlouisfed.org/docs/api/api_key.html in `DRISHTI_FRED_API_KEY` where the feed
runs (the feed file names the variable, never the value). Without it the central-banks feed leaves the FRED series out, says so in its
log, and loads the Bank of Canada's.

**What a feed carries on without.** One publisher whose feed is down (official-news) or a day GDELT did not publish: the run goes on with
the others and the publisher's page says *failed: kept releases shown*. Every other failed request fails the run, its state is not saved,
and the next run asks again from the same point.

### 20.6 Licences and internal-only data

Each feed file records every source's licence and terms in `options.sources` (`licence`, `terms`, `redistributable`, `internal-only`,
`why-internal`, `attribution`) and a summary in `licence:`; every document repeats its source's in `PROVENANCE`. The reading of each
site's terms is the owner's, confirmed on 2026-11-07.

| Source | Licence and terms | Redistributable | Internal only |
|---|---|---|---|
| World Bank WDI | CC BY 4.0 | yes, with attribution | no |
| FRED | FRED API terms; the default series are US government works (public domain); a series FRED marks as third-party copyright needs its own flag | yes (default series) | no |
| Bank of Canada (Valet, press releases) | free to use, copy and distribute with attribution; inside a paid service, tell buyers it is free on bankofcanada.ca | yes, with attribution | no |
| Statistics Canada | Statistics Canada Open Licence | yes, with attribution | no |
| OECD | OECD terms (CC BY 4.0) | yes, with attribution | no |
| Federal Reserve Board, SEC, US Federal Register | public domain (US government works) | yes, citing the source | no |
| European Central Bank | free use with the ECB cited; inside a paid product, buyers told it is free | yes, with attribution | no |
| Bank of England | personal or internal non-commercial use; other re-use needs its permission | no | **yes** |
| OSFI | non-commercial reproduction only; commercial redistribution needs its permission | no | **yes** |
| Canada Gazette (Parts I and II) | Government of Canada terms: non-commercial reproduction | no | **yes** |
| GDELT | free and open for any use, with a citation | yes, with attribution | no |

An internal-only release carries `INTERNAL_ONLY: true` (the publisher's page says why), stays in the organisation's own lake, and
Export data refuses it while `internal-only-data` is off. The links in GDELT's top stories point to third-party articles: Drishti keeps
the address, never the article.

### 20.7 Changing what is pulled

Every selection is the feed file's `options:`; a change takes effect at the next run (`--set name=value` overrides one for one run).

```yaml
# config/feeds/world-development.yaml: one more indicator (its World Bank code, the profile field it fills, its unit)
options:
  indicators:
    - { code: SH.XPD.CHEX.GD.ZS, field: HEALTH_SPENDING, unit: "% of GDP" }
```

| To | Edit |
|---|---|
| more World Bank indicators or fewer countries | `world-development`: `indicators` (profile fields), `countries` (`all`, or ISO3 codes), `years`, `aggregates`; a series-only indicator the world-economy pack uses too: a `kind: wdi` line in `tools/realdata/sources.yaml` (`series-from`) |
| another FRED or Valet series | `central-banks`: a `series` entry `{source, code, bank, title, unit}`; another bank: a `banks` entry |
| another Statistics Canada vector | `national-statistics`: a `vectors` entry `{vector, title, unit, topic, table-title, frequency}` |
| another OECD measure | `oecd`: a `measures` entry `{id, field, title, unit, frequency, dataflow, key}` (the Data Explorer's Developer API gives the dataflow and the key) |
| another publisher | `official-news`: an `options.sources` entry with its `feed` address, `format` (RSS or Atom; `federal-register` for that API), `type`, `country` and its terms and flags |
| a longer GDELT window | `gdelt-events`: `history-days`, `min-events`, `top-stories` |

A new profile field (`HEALTH_SPENDING`) also belongs in the pack's contract and `config/about.yaml`; `python3 tools/contracts.py check`
says what is missing.

### 20.8 Tests

All run without the network, on recorded responses (`tools/loaders/common/tests/fixtures/publicsector/`, recorded on 2026-11-07 for the business
date 2026-11-06 with a narrower selection, `selection.yaml`):

| Test | Checks |
|---|---|
| `tools/loaders/common/tests/test_publicsector.py` | each feed's documents against their contracts (fields, types, keys, patterns); the files, manifest and the inbox's `.ready`; the second run of the day finds nothing new; the runner and its ledger; no FRED key: the Bank of Canada still loads; one publisher down never fails the others; every source's licence; internal-only releases; the parsers (RSS 2.0, RSS 1.0, Atom, debug text before the XML, SDMX-JSON, GDELT's columns); the samples and READMEs current |
| `tools/test_empty_lakes.py` | `worldlake` and `newslake` hold exactly the tables their connectors read (these packs', and the quotes and headlines of news-and-markets), only they read them, `regulators` and `referencelake` ship empty |
| `drishti-console/tests/test_public_sector_browser.py` | the feeds' recorded output loaded into a scratch worldlake and newslake, a real server and console: each screen drawn with its map, chart, table and links |
| `tools/test_readmes.py`, `tools/test_pack_guides.py`, `tools/contracts.py check` | the READMEs, the pack guides and the contracts against the packs and their data |

### 20.9 Troubleshooting

| You see | Because | Do |
|---|---|---|
| `WDI WDI-CAN` says the entity is not found | the feed has not run, or loaded into another lake | `drishti.py feed status world-development`; run it; check `config/lakes/worldlake.yaml` is the lake the server reads |
| `CBANK CBANK-FED` has no policy rate | the FRED key is not set where the feed runs | set `DRISHTI_FRED_API_KEY`, run `feed run central-banks --since <date>` |
| a publisher shows *failed: kept releases shown* | its feed was unreachable or changed its address | open its `feed:` address; correct it in `config/feeds/official-news.yaml` |
| the GDELT map is empty for a country | fewer than `min-events` events that day | lower `min-events`; a country's events depend on the news |
| `WDI` is unknown on the command line | the module is off, or the packs are not in the server's pack list | `GET /api/v1/modules` (`off` and its reason); `config/modules/external_data.yaml`; `DRISHTI_PACKS` |
| `feed run` exits 2 | the feed file is wrong (an unknown key is named) | fix the key it names |

### 20.10 Later sources

Further public-sector sources are not built; they are listed in [UNDER_CONSTRUCTION.md](../admin/UNDER_CONSTRUCTION.md).

## 21. Worked example: from a feed to a screen

One walk through the whole guide, about 30 minutes: pull the public-sector data, read it on screen, read the economy, company, fund
and entity pages that the shipped data gives you, then change what a feed pulls. Each step shows the screen, the command line and the
YAML behind it. Every option, source and licence is in sections 19 and 20; the packs' own pages are in the pack sections below.

**You need:** a server and console running on the demo lake with the default packs (every shipped pack is on by default)
([OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#2-install-and-run-on-one-machine)); a network to the public sources for steps 1 and 7 (the
feeds' tests use recorded answers); for the command-line steps `DRISHTI_SERVER=http://localhost:18480` and `DRISHTI_TOKEN=...`
(My account → API tokens), or sign-in off. An optional [free FRED key](https://fred.stlouisfed.org/docs/api/api_key.html) in
`DRISHTI_FRED_API_KEY` adds the Federal Reserve's series; without it the Bank of Canada's still load. The IMF forecasts, the Yahoo
and Google News snapshot and three official-news publishers are **internal only** (section 19.9).

### 21.1 Look at the feeds and run them

```bash
python3 tools/drishti.py feed list
python3 tools/drishti.py feed run oecd --dry-run          # what it would fetch and load; nothing changes
for f in world-development central-banks national-statistics oecd official-news gdelt-events; do
  python3 tools/drishti.py feed run "$f" || echo "$f exited $?"
done
```

Each run ends with one line, `feed ok exit=0 feed=oecd date=... files=2 rows=... load=java`; run one again and it pulls and writes
nothing new. world-development runs first because it is the one fetcher of the World Bank's development indicators (section 19.2).
In the console, **Admin → Data loads → Feeds** shows one row a feed with its last run, rows, lake and licence, and **Run now** runs one.
The feed file is `config/feeds/oecd.yaml` (every key: section 19.7); its generated page is [oecd.md](../../config/feeds/oecd.md).

You should see six `feed ok` lines and six green rows in Admin → Data loads → Feeds.

### 21.2 A country, a central bank, a statistic

| Type | You see | Command line |
|---|---|---|
| `WDI WDI-CAN` | Canada's region, income group, population, GDP per head, every indicator with its latest year; a world map shaded by GDP per head (click Brazil to open `WDI-BRA`) | `curl -s "$DRISHTI_SERVER/api/v1/entities/development-profile/WDI-CAN/raw" -H "Authorization: Bearer $DRISHTI_TOKEN"` |
| `CBANK CBANK-BOC` | the target overnight rate, the date it last moved and by how many basis points, two years of the rate and every series of the bank | the same URL with `central-bank/CBANK-BOC` |
| `NSTAT NSTAT-V41690973` | Canada's consumer price index, the change on the month and the year, the release time | `python3 tools/drishti.py feed status national-statistics` |
| `OECD OECD-CAN` | the leading indicator, unemployment, inflation and GDP growth; the 38 members on a map shaded by inflation | `feed status oecd` |

![WDI WDI-CAN: Canada's development profile, its indicators and the world map by GDP per head](../tutorials/img/t46/03-wdi-canada.jpg)

The screens are Sutras of the packs (`modules/external_data/packs/world-development/sutras/development-profile.v1.sutra.yaml` and its
neighbours), built from the UI kit; what each pack's kinds hold is in its contract page, for example
[world-development.md](../contracts/packs/world-development.md). The screens are described in section 20.3.

### 21.3 Official news and world events

`PRESS PRESS-FED` lists the Federal Reserve Board's latest releases, newest first; a title opens the release in Drishti (`PREL ...`)
and the address opens the original in a new tab. `PRESS PRESS-BOE` says *Internal only: yes* and why. `GDELT GDELT-USA` gives
yesterday's events whose first actor is the United States, the average tone, the Goldstein scale, the tone by day and the most-mentioned
stories.

![PRESS PRESS-FED: the Federal Reserve Board's latest releases](../tutorials/img/t46/06-press-fed.jpg)

Each publisher's terms are one entry of `config/feeds/official-news.yaml`:

```yaml
options:
  sources:
    - { id: BOE, title: Bank of England, type: central bank, country: GBR, feed: "https://www.bankofengland.co.uk/rss/news",
        licence: "personal or internal non-commercial use", redistributable: false, internal-only: true,
        why-internal: "The Bank of England allows personal and internal non-commercial use only" }
```

Command line: `curl -s "$DRISHTI_SERVER/api/v1/entities/release-source/PRESS-BOE/raw" -H "Authorization: Bearer $DRISHTI_TOKEN"` prints the
record with `INTERNAL_ONLY` true and its reason (section 20.6).

### 21.4 From a counterparty to its economy

Type `CPTY CP-ALDERSHOT` (a UK pension fund, country of risk GB), click its **Economy** link or type `ECON ECON-GBR`: GDP, growth,
inflation, unemployment, debt and the country's groups, with the IMF outlook beside the outturns. These records are not dated by
business date: every date reads the same snapshot. The primer with the figures is
[the economies example](../knowledge/world.md#economies-a-worked-example-on-the-demo-data).

```bash
python3 tools/drishti.py view get counterparty/CP-ALDERSHOT
python3 tools/drishti.py view get economy/ECON-GBR
```

If `ECON` is an unknown mnemonic, the world-economy pack is not loaded (add it to `DRISHTI_PACKS` and restart); an empty forecast page
means the lake was built without the IMF data (`-- --no-imf`), which is expected outside the organisation.

### 21.5 A company, a fund, an entity

| Type | You see | Command line |
|---|---|---|
| `USEQ AAPL` | one company with five identifiers (ticker, CIK, SIC, LEI and its indexes); click its LEI to open the GLEIF record, its SIC to open the industry | `view get us-company/AAPL` |
| `FUND QQQ` | a fund's fact sheet: size, cost, concentration, returns, flows, service providers; `HELD AAPL` lists every fund that holds a company, `TRACK` the funds that track an index | `view get fund/QQQ` |
| `LEI 010PWNH4K3BLIC3I7R03` | an entity with its direct and ultimate parents; `LEIR LEIREL-010PWNH4K3BLIC3I7R03-DIRECT` the relationship, `LEIG 549300B2Q47IR0CR5B54` the ownership group, `LEIC GB` the country | `view get lei-entity/010PWNH4K3BLIC3I7R03` |
| `CO AAPL`, `NEWS Apple`, `QUOTE AAPL` | a listed company, its headlines and quote; on the committed snapshot the quote says *(snapshot captured <date>)* | `view get listed-company/CO-AAPL` |

![FUNDS: the pack's overview, its three commands and their counts](../tutorials/img/t28/01-pack-overview.jpg)

Every command is a `view get <kind>/<id>` for the command line (prefix `python3 tools/drishti.py`). The commands and id rules of a pack
are its `pack.yaml`; for the gleif pack:

```yaml
mnemonics:
  LEI:  { kind: lei-entity, label: LEI legal entity }
  LEIG: { kind: lei-group, label: LEI ownership group }
  LEIR: { kind: lei-relationship, label: LEI parent relationship }
  LEIC: { kind: lei-country, label: LEI country }
```

The same page on a phone (`FUND VTI`):

![FUND VTI on a phone](../tutorials/img/t28/09-phone.jpg)

A parent relationship is a record of its own; an ownership group and a country are computed when opened. The news and quote pages
answer from the committed snapshot until the news-and-markets feed has run; running it sends the names and tickers of its list to
Google and Yahoo, and the server itself never calls out. Each pack's section below has its kinds, its sources and how to refresh it.

### 21.6 Run the feeds every day

```bash
python3 tools/drishti.py feed schedule --cron world-development central-banks national-statistics oecd official-news gdelt-events
python3 tools/drishti.py feed schedule --systemd world-development       # a service and a timer
python3 tools/drishti.py feed schedule --windows world-development       # Task Scheduler
```

One cron line a feed, each at the time of its feed file's `schedule: {at: "HH:MM", days: daily | weekdays}` (local time). A failing feed
shows its badge in Admin → Data loads → Feeds and raises the platform alert `data-feed-failed` (section 19.6).

### 21.7 Change what a feed pulls

Add a World Bank indicator to every country profile in `config/feeds/world-development.yaml`, or a series to a central bank, or a vector
to national statistics:

```yaml
options:
  indicators:
    - { code: SH.XPD.CHEX.GD.ZS, field: HEALTH_SPENDING, unit: "% of GDP" }     # world-development
  series:
    - { source: boc, code: V39079, bank: BOC, title: "Bank of Canada target for the overnight rate", unit: "%" }   # central-banks
  vectors:
    - { vector: 41690973, title: "Consumer price index, all-items (Canada)", unit: "index 2002=100", topic: Prices }   # national-statistics
```

```bash
python3 tools/drishti.py feed run world-development           # a new indicator is pulled even when the World Bank has not changed
python3 tools/contracts.py check                              # names HEALTH_SPENDING until the contract and config/about.yaml describe it
```

`WDI WDI-CAN` then shows *Current health expenditure (% of GDP)* among Canada's indicators (section 20.7).

### 21.8 Refresh a pack's committed snapshot

The funds, us-equities, gleif and world-economy packs ship a committed snapshot; refreshing it is a feed run with `--snapshot`, then
the demo lake is rebuilt:

```bash
python3 tools/drishti.py feed run funds --dry-run          # names every file it would fetch; writes nothing
python3 tools/drishti.py feed run funds --snapshot         # about 700 MB of downloads the first time, then make.py --check
python3 tools/drishti.py lake demo                         # rebuild the lake the server reads
```

On Windows `py -3.13 tools\drishti.py feed run funds` takes the same arguments. Without the downloads,
`python3 tools/packgen/funds/make.py --check` checks the committed snapshot. The snapshot is listed in `data/testdata/testdata.yaml`
(`folder: funds/fund`, `pack: funds`, `kind: fund`, `connector: funds-store`, `snapshot: true`, its files); the per-pack options
(`--scope`, `--years`, `--no-imf`, `--internal-ok`) are in section 19.15.

## The gleif pack

Legal Entity Identifiers (LEI) and **who owns whom**, from GLEIF: 10,207 legal entities in 635 ownership groups across
133 countries, retrieved from GLEIF on 2026-11-27. The groups are those of the us-equities companies (their
ultimate parent with every entity it consolidates) and of large financial institutions: the FSB's global systemically
important banks, other large banks, insurers, asset managers and market infrastructures. Everything is published data under
**CC0**, not samples.

The pack is **on by default**, like every shipped pack (switch it off in Admin → Artifacts)
(it needs no other pack; with `us-equities` on, a company and its LEI record link both ways).

![The entity page: JPMorgan Chase & Co. with a child opened beside its children table](../../modules/reference_data/packs/gleif/guides/images/gleif-entity.jpg)

### What you can open

| Type | Opens | Examples |
|---|---|---|
| `LEI <code>` | an entity: key facts, addresses, registration and renewal (late renewal flagged), its parents chain (an org chart from the ultimate parent down to it), its children (a click opens the child's summary beside), BICs and ISINs, the us-equities company | `LEI 8I5DZWZKVSZI1NUHU748`, `LEI HWUPKR0MPOU8FGXBT394` |
| `LEIG <code>` | a group, computed from the entities when asked: the ultimate parent with its whole tree (a tree grid, or an org chart), counts by country and legal form, no member cap; a click on a member opens it beside | `LEIG 8I5DZWZKVSZI1NUHU748`; `LEIG ALL` lists every group and searches the entities |
| `LEIC <country>` | a country, computed from the entities when asked: every entity of the pack there, the groups present, legal forms and cities | `LEIC US`, `LEIC GB`; `LEIC ALL` lists every country |
| `LEIR <id>` | one relationship: child, parent, direct or ultimate, status, periods, accounting standard | `LEIR LEIREL-<child LEI>-DIRECT`, from an entity |
| `LEIM <identifier>` | an ISIN, BIC or MIC and the LEI it maps to | a BIC or ISIN from an entity page |

A bare LEI (twenty characters) opens its entity.

### The data

| Kind | Documents | What one holds |
|---|---|---|
| [`lei-entity`](../contracts/packs/gleif.md#example-gleif-lei-entity) ([contract](../contracts/packs/gleif.md#lei-lei-legal-entity-lei-entity)) | 10,207 | legal name and other names, legal form (ELF), category, jurisdiction, legal and headquarters addresses, entity and registration status, created, first registered, last updated, next renewal (late renewals flagged), the managing LOU, BICs, the ISIN count, OpenCorporates id, the direct and ultimate parent, the parents chain, the direct children, reporting exceptions |
| [`lei-relationship`](../contracts/packs/gleif.md#example-gleif-lei-relationship) ([contract](../contracts/packs/gleif.md#leir-lei-parent-relationship-lei-relationship)) | 9,572 | one consolidation relationship of an entity to its direct parent (or, when none is in the pack, its ultimate parent): status, relationship and accounting periods, accounting standard, the record's registration and renewal |
| `lei-group` | computed (635 and `ALL`) | an ultimate parent with its tree (a tree table), every member, counts by country and legal form; `ALL` lists the groups. Computed from the entities when asked by the derived connector `gleif-groupings`: nothing is stored |
| `lei-country` | computed (133 and `ALL`) | the entities of one legal-address country, the groups present, legal forms and cities; `ALL` lists the countries. Computed like the groups |
| [`lei-mapping`](../contracts/packs/gleif.md#example-gleif-lei-mapping) ([contract](../contracts/packs/gleif.md#leim-isin-or-bic-to-lei-lei-mapping)) | 3,514 | an identifier and its LEI: every BIC and MIC of the entities, and up to 5 ISINs of each seed entity |

**The cap.** The committed data keeps at most 50 entities a group, the nearest levels first (the size of the snapshot); a group that is
larger in GLEIF says so on its page (`MEMBERS_IN_GLEIF`, from the ultimate parent's `GLEIF_GROUP_SIZE`). The computation itself has no
cap: a group page counts and lists every entity of the group the lake holds. The formulas are in
[README.md](rupaka/README.md). A wider build of any group goes to the data folder (*Refreshing the data*). The groups are built from the
consolidation relationships only (`IS_DIRECTLY_CONSOLIDATED_BY`, `IS_ULTIMATELY_CONSOLIDATED_BY`); fund management, sub-fund, feeder
and branch relationships are not ownership and are left out. A member whose direct parent is not reported hangs under the ultimate
parent in the tree. An entity with no reported parent may carry a reporting exception (controlled by natural persons, not
consolidated, no known person) which its page shows.

**The ownership trees.** Both hierarchies are drawn by drishti-tree (Drishti Elements), from the server's rows, every name a link.
An entity's **parents chain** (`PAR`, F2) is one chain: the ultimate parent at the top, each parent over the one below it, the entity
itself at the foot (highlighted), so it opens as an **org chart**; **Tree grid** shows the same rows as a table with the relationship,
the level and the LEI. A group's **tree** (`TREE`, F2) branches, so it opens as the **tree grid** (two levels open, a filter that keeps
the ancestors of a match), with **Org chart** a click away. A relationship (`LEIR`) is one child and one parent, shown as the pair.

**Late renewal.** An LEI must be renewed every year. A registration whose next renewal date has passed, or which GLEIF lists as
`LAPSED`, is flagged *Late* on its page, in its group and in its country; 2,353 of the pack's entities are late.

**Where the data lives.** The documents are committed as Drishti's standard test data: one gzipped JSON Lines snapshot per
kind, `data/testdata/gleif/<kind>/<kind>.<date>.jsonl.gz`, listed in `data/testdata/testdata.yaml`. `python3 tools/drishti.py lake demo`
(or `python3 tools/drishti.py lake demo-all`) builds them into the demo lake, the same documents on every business day it holds, and the
pack's Delta connector `gleif-store` serves them. Nothing is served by the demo connector: a server with `DRISHTI_DEMO_ENABLED=false`
opens every page of the pack from the lake. The pack's `samples/` folder keeps only a few reference documents for this guide and the
README.

### Links

An entity links to its direct and ultimate parent, its group, its country, its parent relationship (F7) and its identifiers; a relationship to
its child, parent and group; a group to its ultimate parent's entity and its country; an identifier to its entity. With the
`us-equities` pack on, an entity whose LEI is a us-equities company's links to the company, and the company's page links
back to the LEI record (its LEI in the key facts, and F5). A `core` legal entity or counterparty whose LEI matches links too
(0 today: core's entities are fictitious).

### Data sources and licence

| Source | What | Licence |
|---|---|---|
| GLEIF LEI API (`api.gleif.org/api/v1`): `lei-records`, `entity-legal-forms`, `countries`, `lei-issuers` | each entity's level 1 record; legal form names; country names; LOU names | CC0 1.0 |
| GLEIF golden copy, level 2 (`goldencopy.gleif.org`): relationship records and reporting exceptions | who consolidates whom, direct and ultimate; why a parent is not reported | CC0 1.0 |
| GLEIF mapping files (`mapping.gleif.org`): BIC, ISIN, MIC, OpenCorporates to LEI | identifiers of the entities | CC0 1.0 (BIC mapping with SWIFT, ISIN with ANNA) |

GLEIF publishes the LEI data free of charge under CC0 1.0: anyone may use it without restriction. **Attribution is appreciated**:
"Source: GLEIF, the Global Legal Entity Identifier Foundation, LEI data, retrieved 2026-11-27"
([GLEIF's terms](https://www.gleif.org/en/meta/lei-data-terms-of-use)).

### Refreshing the data

The pack's data feed fetches, builds and checks in one step, and loads its lake every day (guide: `docs/guides/WORLD_DATA_GUIDE.md`, gleif):

```bash
python3 tools/drishti.py feed status gleif                       # its last runs: last success, rows, failures
python3 tools/drishti.py feed run gleif --dry-run            # what would be fetched; changes nothing
python3 tools/drishti.py feed run gleif --snapshot                      # the network (about 90 MB of golden copy, 45 MB of mapping files, 70 API calls), then make.py and --check
python3 tools/drishti.py feed run gleif --snapshot --offline            # rebuild the pack from the cache only
python3 tools/drishti.py feed run gleif --snapshot -- --scope GROUP:<LEI>,COUNTRY:LU,NAME:allianz   # a wider build in the data folder, not this pack
```

`python3 tools/drishti.py feed run gleif` (Linux, macOS) and `py -3.13 tools\drishti.py feed run gleif` (Windows) run the same command. Underneath it are the generator's two
steps, which can also be run by hand:

```bash
python3 tools/packgen/gleif/fetch.py --cache data/cache/gleif     # the network
python3 tools/packgen/gleif/make.py --cache data/cache/gleif      # writes data/testdata/gleif/, samples/ and this guide
python3 tools/packgen/gleif/make.py --check                       # no network: the pack matches its generator
```

After a refresh, rebuild the lake so the server reads the new snapshot: `python3 tools/drishti.py lake demo` (or
`python3 tools/drishti.py lake demo-all`), then restart the server or let it pick the tables up at its next refresh.

The picture above is made by `tools/packgen/gleif/shot.py` (its own scratch server and console on 18760 and 18761).

### Data retrieval

Every kind's data contract and example, where its data comes from (an external source and its feed, a generator, or a Drishti engine), how it reaches the lake and how to check it are generated into the pack's README: [*Data contracts*](../../modules/reference_data/packs/gleif/README.md#data-contracts) and [*Data retrieval*](../../modules/reference_data/packs/gleif/README.md#data-retrieval).

## The funds pack

The **200 largest US mutual funds and ETFs by net assets** with their holdings, from SEC public data: each fund's Form N-PORT
report (holdings with CUSIP, ISIN and LEI, derivatives and their counterparties, three months of flows and returns), its Form N-CEN
census (ETF facts, adviser, custodian, auditor, authorised participants) and its prospectus risk/return summary (expense ratio,
turnover, calendar-year returns). Everything is published data retrieved on 2026-11-27; the N-PORT reports are dated 2026-05-31 to 2026-07-31.
No prices or NAV history. The full guide, with the data contract of every kind and where the data comes from, is
`docs/guides/WORLD_DATA_GUIDE.md`; the worked example (section 21) walks through it.

The pack is **on by default**, like every shipped pack; it loads after `us-equities` (its holdings link to the companies there).

![The FUND page: Invesco QQQ's fact sheet, its look-through and its index tabs](../../modules/external_data/packs/funds/guides/images/funds-fund.jpg)

### What you can open

| Type | Opens | Examples |
|---|---|---|
| `FUND <ticker>` | a fund or ETF: the fact sheet; tabs **Look-through holdings** and **vs its index** | `FUND QQQ`, `FUND VTI` (also `FUND VTSAX`: any share class), `FUND SPY`, `FUND AGG` |
| `FUND <field>=<value>` | a search of the funds | `FUND TYPE=ETF`, `FUND EXPENSE_RATIO<0.05`, `FUND INDEX_ID=SP500` |
| `HELD <ticker>` | the funds holding a us-equities company, by value | `HELD AAPL`, `HELD NVDA` |
| `TRACK <index>` | the funds tracking a us-equities index | `TRACK SP500`, `TRACK NDX`, `TRACK DJIA` |

With `us-equities` on, a company page (`USEQ AAPL`) has the tabs **Held by funds** and **Fund ownership**, and an index page
(`IDX SP500`) lists the ETFs and funds tracking it.

### The data

| Kind | Documents | What one holds |
|---|---|---|
| `fund` | 200 | identity and share classes, census facts, fees and returns, flows, concentration, holdings by asset type, issuer type, country and SIC division, derivatives and counterparties, the 600 largest holdings (with the totals of the rest), the fund against its index |
| `fund-holder` | 2,454 | one us-equities company: every fund that holds it, its weight, value and shares in each |
| `index-funds` | 4 | one us-equities index: the funds that track it, with net assets, expense ratio and active share |

Holdings kept: 73,577 of 411,796 (a fund keeps its 600 largest; the reverse look-through counts every one). Funds by type: Mutual fund 117, ETF 50, Mutual fund with an ETF share class 31, ETF (unit investment trust) 2.

**Where the data lives.** The documents are committed as Drishti's standard test data, gzipped JSON Lines under
`data/testdata/funds/<kind>/` (the fund kind in parts of about 1 MB, about 6.6 MB in all with the holders), listed in `data/testdata/testdata.yaml`.
`python3 tools/drishti.py lake demo` (or `python3 tools/drishti.py lake demo-all`) builds them into the demo lake and the pack's Delta
connector `funds-store` serves them; nothing is served by the demo connector. `samples/` keeps a few reference documents.

### Data sources and licences

| Source | What | Licence |
|---|---|---|
| SEC Form N-PORT data sets (quarterly, about 450 MB) | holdings, derivatives, counterparties, flows, monthly returns | Public domain (U.S. Government work) |
| SEC Form N-CEN data sets (quarterly, about 6 to 16 MB) | ETF facts, service providers, authorised participants, share classes | Public domain |
| SEC mutual fund prospectus risk/return summary data sets (quarterly) | expense ratio, management fee, turnover, calendar-year returns | Public domain |
| SEC `company_tickers_mf.json` and `company_tickers_exchange.json` | share class tickers; a unit investment trust's ticker | Public domain |
| Nasdaq Trader symbol directory | which tickers are ETFs, and where they list | Public directory file |
| GLEIF golden copy, level 2 relationships | managed by, sub-fund of, feeder to | CC0 1.0 |

The SEC asks for a descriptive User-Agent with a contact and at most 10 requests a second; the funds feed uses the same setting
as the us-equities pack (`DRISHTI_FEEDS_USER_AGENT`). **Not included:** index weights (proprietary to the index providers; the index tab
computes market-cap weights from SEC data and says so), prices and NAV history, non-US funds and money market funds (they file Form
N-MFP, not N-PORT).

### Refreshing the data

```bash
python3 tools/drishti.py feed status funds                 # its last runs: last success, rows, failures
python3 tools/drishti.py feed run funds --dry-run      # what would be fetched; changes nothing
python3 tools/drishti.py feed run funds --snapshot                # the downloads (about 700 MB, kept in the data folder), then make.py and --check
python3 tools/packgen/funds/make.py --check              # no network: the pack matches its generator
```

`python3 tools/drishti.py feed run funds` (Linux, macOS) and `py -3.13 tools\drishti.py feed run funds` (Windows) run the same script. The downloads stay in the data folder
(`<data>/datafeeds/sources/cache/funds`), never in git. After a refresh, rebuild the lake: `python3 tools/drishti.py lake demo`.

### Data retrieval

Every kind's data contract and example, where its data comes from (an external source and its feed, a generator, or a Drishti engine), how it reaches the lake and how to check it are generated into the pack's README: [*Data contracts*](../../modules/external_data/packs/funds/README.md#data-contracts) and [*Data retrieval*](../../modules/external_data/packs/funds/README.md#data-retrieval).

## The us-equities pack

Public data on the companies of the **Dow Jones Industrial Average, the Nasdaq-100, the S&P 500 and the Russell 2000**: 2,508 companies with their
SEC filings, ten years of annual financials from their XBRL filings, their LEI, their SIC sector and the indexes they belong to.
Everything here is published data, not samples, retrieved on 2026-11-27; prices are not included (see *Prices: internal use only*).

The pack is **on by default**, like every shipped pack (switch it off in Admin → Artifacts)
(it needs no other pack; with `world-economy` and `news-and-markets` on, its companies link to them).

![The company page: Apple Inc., with its latest filing opened beside the filings](../../modules/external_data/packs/us-equities/guides/images/us-equities-company.jpg)

### What you can open

| Type | Opens | Examples |
|---|---|---|
| `USEQ <ticker>` | a company: key facts, financials table and chart, recent filings (a click opens one beside), index memberships | `USEQ AAPL`, `USEQ JPM`, `USEQ BRK-B` |
| `IDX <index>` | an index's members, filterable; a click opens the member's summary beside | `IDX SP500`, `IDX NDX`, `IDX DJIA`, `IDX BANKS-US`, `IDX BANKS-CA`, `IDX BANKS-UK` |
| `SIC <code>` | a sector (Standard Industrial Classification), computed from the companies when asked: its companies by revenue, totals of the USD reporters | `SIC 3674`, `SIC 6021`; `SIC ALL` lists every code |
| `EDGAR <form>` | the filings browser: the latest filings, all or of one form; a click opens the filing beside | `EDGAR ALL`, `EDGAR 10-K`, `EDGAR 8-K`, `EDGAR 4`, `EDGAR DEF-14A` |
| `FILING <accession>` | one filing: form, dates, 8-K items and its EDGAR links | from a company's filings |
| `FACT <ticker>-<concept>` | one financial concept of a company over ten fiscal years | `FACT AAPL-REVENUE`, `FACT MSFT-NET-INCOME` |
| `PXH PX-<ticker>` | the price history, **live only, off as shipped** | `PXH PX-AAPL` |

The concepts are `REVENUE`, `NET-INCOME`, `ASSETS`, `LIABILITIES`, `EQUITY`, `EPS-DILUTED` and `SHARES-OUTSTANDING`.

### The data

| Kind | Documents | What one holds |
|---|---|---|
| [`us-company`](../contracts/packs/us-equities.md#example-us-equities-us-company) ([contract](../contracts/packs/us-equities.md#useq-us-company-us-company)) | 2,508 | CIK, ticker, exchange and listing market, SIC with its description and division, state of incorporation, fiscal year end, LEI, headquarters, founded, website, index memberships, the latest year's figures, ten years of financials, the latest 20 filings |
| [`index-membership`](../contracts/packs/us-equities.md#example-us-equities-index-membership) ([contract](../contracts/packs/us-equities.md#idx-index-members-index-membership)) | 7 | the members of the S&P 500, Nasdaq-100, Dow and Russell 2000 as their tracking ETF (SPY, QQQ, DIA, IWM) reports holding them, and the bank lists, with their sector and latest revenue; members by sector |
| `sic-sector` | computed (342 codes and `ALL`) | the companies of one SIC code ranked by revenue; `ALL` lists every code. Computed from the companies when asked by the derived connector `us-equities-groupings`: nothing is stored |
| [`filing-feed`](../contracts/packs/us-equities.md#example-us-equities-filing-feed) ([contract](../contracts/packs/us-equities.md#edgar-edgar-filings-browser-filing-feed)) | 6 | the latest 300 filings of the companies, all forms or one |
| `filing` | 49,987 | one filing: form, filing and report dates, document, 8-K items, links to the document and its EDGAR index |
| [`financial-fact`](../contracts/packs/us-equities.md#example-us-equities-financial-fact) ([contract](../contracts/packs/us-equities.md#fact-financial-fact-financial-fact)) | 16,813 | one concept of one company: up to ten annual values with the change, the XBRL tag and the filing each came from |
| `price-history` | live only | the quote, a year of daily prices and the analytics computed from them when read (returns, volatility, drawdown, beta against the benchmark), from the price connector when a site switches it on; nothing is stored |

Members per index or list: Dow Jones Industrial Average 30, Nasdaq-100 99, S&P 500 495, Major US banks 39, Canadian banks 6, Major UK banks 4. The bank lists (BANKS-US, BANKS-CA, BANKS-UK) are kept by Drishti (`LISTS` in
`tools/packgen/us_equities/fetch.py`) and hold banks that file with the SEC. Annual values are those of the annual reports (10-K, or
a foreign filer's 20-F or 40-F, in the currency it reports in: `CURRENCY`; totals over many companies add USD reporters only): a flow (revenue, net income, EPS) for a period of a
year, a balance (assets, liabilities, equity) at the year end, the latest filing winning when a figure was restated. A fiscal year is the
calendar year its period ends in. Where a filer reports no total assets for a year, they are its total equity and liabilities; where it reports no
total liabilities line, it is derived as liabilities and equity less total
equity. Banks and insurers report revenue under several tags; where none of the standard ones is filed the revenue is left empty.

**Where the data lives.** The documents are committed as Drishti's standard test data: one gzipped JSON Lines snapshot per
kind, `data/testdata/us-equities/<kind>/<kind>.<date>.jsonl.gz`, listed in `data/testdata/testdata.yaml`. `python3 tools/drishti.py lake demo`
(or `python3 tools/drishti.py lake demo-all`) builds them into the demo lake, the same documents on every business day it holds, and the
pack's Delta connector `us-equities-store` serves them. Nothing is served by the demo connector: a server with `DRISHTI_DEMO_ENABLED=false`
opens every page of the pack from the lake. The pack's `samples/` folder keeps only a few reference documents for this guide and the
README.

### Links

A company links to its filings, its financial facts, its SIC sector, its indexes, the United States economy (`world-economy`, for a
company with a US business address), its market watch page (`news-and-markets`, for the twenty companies there) and to a `core`
legal entity whose LEI is the company's (0 match today: core's entities are fictitious). A filing and a fact link
back to their company; an index and a sector to their members. With the `gleif` pack on, the company's LEI (key facts, and F5)
opens its LEI record, and the record links back to the company.

### Data sources and licences

| Source | What | Licence |
|---|---|---|
| SEC EDGAR: `company_tickers_exchange.json`, `submissions/CIK##########.json`, `api/xbrl/companyfacts` | tickers, CIK, names, SIC, addresses, filings (metadata and links only), annual XBRL facts | Public domain (U.S. Government work). Fetched under the SEC's fair access policy: a descriptive User-Agent with a contact, under 10 requests a second |
| Nasdaq Trader symbol directory (`nasdaqlisted.txt`, `otherlisted.txt`) | the listing market | Public directory file |
| GLEIF LEI records | the LEI, legal name and registration status | CC0 1.0 |
| SEC Form N-PORT of SPY, QQQ, DIA and IWM (read from the funds pack's download cache) | index membership: the stocks each tracking ETF holds on its report date | Public domain (U.S. Government work) |
| Wikidata | headquarters, founded, website, LEI, the date a member joined its index | CC0 1.0 |

**Not included:** index weights and index levels (proprietary to S&P Dow Jones Indices and Nasdaq), GICS sectors (proprietary to MSCI and
S&P; the pack uses SIC, which the SEC publishes) and prices. Index membership is what the index's tracking ETF reported holding on
its N-PORT report date (each index page names the fund, the date and the filing), so it lags a change by up to a quarter; a company
since taken private or merged is listed in the index page's note, not as a member. Membership is not taken from Wikidata, whose
lists are out of date (the S&P 500 lacked Exxon Mobil, BlackRock and about 80 others); the companies Wikidata still lists but no
tracking ETF holds stay in the pack, in no index.

### Prices: internal use only

!!! warning "Internal use only"
    Free price feeds forbid redistribution. The pack ships **no price data**: `price-history` is loaded by the `yahoo-prices` feed (Yahoo Finance's public
    chart endpoint) and read by the `us-equities-price-store` connector, both **off as shipped**. Run the feed and switch the store on only
    for internal demonstrations (`DRISHTI_US_EQUITIES_PRICES_ENABLED=true`, or Admin, Connectors); the feed sends each company's ticker
    to Yahoo, and a ticker it has not loaded is not held. Raise
    it before any client or external use, as for the IMF data of the world-economy pack.

### Refreshing the data

The pack's data feed fetches, builds and checks in one step, and loads its lake every day (guide: `docs/guides/WORLD_DATA_GUIDE.md`, us-equities):

```bash
python3 tools/drishti.py feed status us-equities                 # its last runs: last success, rows, failures
python3 tools/drishti.py feed run us-equities --dry-run      # what would be fetched; changes nothing
python3 tools/drishti.py feed run us-equities --snapshot                # the network (about 1,100 SEC and 500 GLEIF calls), then make.py and --check
python3 tools/drishti.py feed run us-equities --snapshot -- --scope TSLA,FILINGS:40,YEARS:15   # a wider build in the data folder, not this pack
```

`python3 tools/drishti.py feed run us-equities` (Linux, macOS) and `py -3.13 tools\drishti.py feed run us-equities` (Windows) run the same command. Underneath it are the
generator's two steps, which can also be run by hand:

```bash
python3 tools/packgen/us_equities/fetch.py --cache data/cache/us-equities     # the network: about 1,100 SEC requests and 500 GLEIF lookups
python3 tools/packgen/us_equities/make.py --cache data/cache/us-equities      # writes data/testdata/us-equities/, samples/ and this guide
python3 tools/packgen/us_equities/make.py --check                              # no network: the pack matches its generator
```

`fetch.py` keeps what it downloaded (delete a file to fetch it again) and reduces each company's XBRL facts to the annual values of the
seven concepts, so the cache stays small. Prices are never part of a refresh into the pack: the script's `prices` source writes a
snapshot to the data folder only (internal use only). Set `DRISHTI_FEEDS_USER_AGENT` to your own name and contact before running it.

After a refresh, rebuild the lake so the server reads the new snapshot: `python3 tools/drishti.py lake demo` (or
`python3 tools/drishti.py lake demo-all`), then restart the server or let it pick the tables up at its next refresh.

The picture
above is made by `tools/packgen/us_equities/shot.py` (its own scratch server and console on 18742 and 18743).

### Data retrieval

Every kind's data contract and example, where its data comes from (an external source and its feed, a generator, or a Drishti engine), how it reaches the lake and how to check it are generated into the pack's README: [*Data contracts*](../../modules/external_data/packs/us-equities/README.md#data-contracts) and [*Data retrieval*](../../modules/external_data/packs/us-equities/README.md#data-retrieval).

## The central-banks pack

**Policy rates and the market series around them**, a public-sector pack of the **external_data** module: FRED (the Federal
Reserve Bank of St. Louis) for the Federal Reserve and US markets, the Bank of Canada's Valet API for Canada. The central-banks feed pulls
them daily into the `worldlake` lake.

| Type | Shows |
|---|---|
| `CBANK CBANK-FED <GO>` | the Federal Reserve: the target range's upper limit, the date and size of its last move, two years of the policy rate, every series of the bank with its latest value and change; its press releases one link away |
| `CBANK CBANK-BOC <GO>` | the Bank of Canada: the target for the overnight rate, CORRA, Canada's 2- and 10-year yields, USD/CAD |
| `CBSER CBSER-FRED-DGS10 <GO>` | one series: its history, the latest value, the change on the day and the year, the window's high and low |
| `CBNK <GO>` | the pack's overview |

**FRED needs a free API key**: register at https://fred.stlouisfed.org/docs/api/api_key.html and set `DRISHTI_FRED_API_KEY` where the feed
runs (never in a file). Without it the feed leaves the FRED series out, says so in its log, and loads the Bank of Canada's, which needs no key. The series are the feed's
selection (`config/feeds/central-banks.yaml`); a series of FRED with a third-party copyright needs its own internal-only flag there. The
feeds and their licences: the [Public sector guide](WORLD_DATA_GUIDE.md).

### Data retrieval

Every kind's data contract and example, where its data comes from (an external source and its feed, a generator, or a Drishti engine), how it reaches the lake and how to check it are generated into the pack's README: [*Data contracts*](../../modules/external_data/packs/central-banks/README.md#data-contracts) and [*Data retrieval*](../../modules/external_data/packs/central-banks/README.md#data-retrieval).

## The gdelt-events pack

**What the world's news reported about each country**, from the GDELT Project's daily event files, a public-sector pack of the **news_and_events** module. The gdelt-events feed reads each day's file once (about 7 MB zipped, streamed,
never kept), reduces it to per-country aggregates and loads them into the `newslake` lake.

| Type | Shows |
|---|---|
| `GDELT GDELT-USA <GO>` | the United States yesterday: events whose first actor is the US, mentions, average tone and its change on the 30-day window, Goldstein scale, the conflict share; tone by day; events by CAMEO category; the world map shaded by tone (a country opens its page); the most-mentioned stories, each a link |
| `GDLT <GO>` | the pack's overview |

**Reading it**: tone is GDELT's sentiment of the reporting articles (below zero, negative coverage), weighted by mentions; the Goldstein
scale rates the event types from -10 (conflict) to +10 (cooperation); a country is the CAMEO country code of the event's first actor. The
feed keeps 30 days of aggregates (`config/feeds/gdelt-events.yaml`). The feeds and their licences: the
[Public sector guide](WORLD_DATA_GUIDE.md).

### Data retrieval

Every kind's data contract and example, where its data comes from (an external source and its feed, a generator, or a Drishti engine), how it reaches the lake and how to check it are generated into the pack's README: [*Data contracts*](../../modules/news_and_events/packs/gdelt-events/README.md#data-contracts) and [*Data retrieval*](../../modules/news_and_events/packs/gdelt-events/README.md#data-retrieval).

## The national-statistics pack

**Statistics Canada's headline statistics** by vector from its Web Data Service, a public-sector pack of the **external_data** module. The national-statistics feed pulls them daily (after the 08:30 Eastern releases) into the `worldlake` lake.

| Type | Shows |
|---|---|
| `NSTAT NSTAT-V41690973 <GO>` | the consumer price index: the latest value and period, the change on the month and on the year in per cent, the release time, five years of history |
| `NSTAT NSTAT-V2062815 <GO>` | the unemployment rate, seasonally adjusted |
| `STCAN <GO>` | the pack's overview |

A vector is one series of one table; the vectors pulled are the feed's selection (`config/feeds/national-statistics.yaml`), one line each
with its title, unit and topic. The feeds and their licences: the [Public sector guide](WORLD_DATA_GUIDE.md).

### Data retrieval

Every kind's data contract and example, where its data comes from (an external source and its feed, a generator, or a Drishti engine), how it reaches the lake and how to check it are generated into the pack's README: [*Data contracts*](../../modules/external_data/packs/national-statistics/README.md#data-contracts) and [*Data retrieval*](../../modules/external_data/packs/national-statistics/README.md#data-retrieval).

## The news-and-markets pack (sample)

One sample pack in two parts: **news** (topics and their headlines) and **markets** (listed companies, quotes and price history).
A country topic or a company links to its country's economy when the `world-economy` pack is on (`economy` field), and a `core` counterparty
links to its own headlines (`newsId`), so `CPTY CP-NORTHBRIDGE` shows a *Headlines* link here.

### News

A sample pack: fifteen topics (central banks, countries, companies and themes), and for each the news about it, **loaded by the news-and-markets feed**
([how to run it](loads/load-news-and-markets.md)) from Google News. The topic list is static reference data in `data/testdata/news-and-markets/news-topic`
(written by `tools/make_samples.py`, built into the lake by `lake demo`); the headlines are the feed's, or the committed snapshot until it has run.

!!! warning "The server never calls out; names leave your network only when a person runs the feed"
    Running the feed (`python3 tools/drishti.py feed run news-and-markets`) sends the name of every topic and company of its list to
    `news.google.com`. A name outside the list is **not held** until you add it to the feed's scope (`-- --scope NEWS-Bitcoin`). What
    the feed loaded is read by `news-feed-store` (on as shipped; `DRISHTI_NEWS_FEED_ENABLED=false` turns it off); until the feed
    has run the committed snapshot answers.

#### Kinds

| Mnemonic | Opens | Identifiers |
|---|---|---|
| `TOPIC` | a topic: its page shows the headlines | `TOPIC-FED`, `TOPIC-ECB`, `TOPIC-BOE`, `TOPIC-BOJ`, `TOPIC-INFLATION`, `TOPIC-RATES`, `TOPIC-OIL`, `TOPIC-BITCOIN`, `TOPIC-AI`, `TOPIC-CLIMATE`, `TOPIC-INDIA`, `TOPIC-GERMANY`, `TOPIC-BRAZIL`, `TOPIC-DEUTSCHE-BANK`, `TOPIC-TOYOTA` |
| `NEWS` | the headlines for a name the feed holds (the topics, the companies and its scope) | `NEWS-<name with underscores>`, for example `NEWS-Bitcoin` |

#### Finding things

| Command | Does |
|---|---|
| `TOPIC TOPIC-FED <GO>` | Opens the Federal Reserve topic. |
| `TOPIC fed <GO>` | A pick list by name or alias: *Fed*, *FOMC* and *Powell* all find the Federal Reserve. |
| `TOPIC category=Country <GO>` | Lists the country topics. |
| `FORM news-and-markets <GO>` | The search form: id, name, other names, category, edition. |
| `NEWS NEWS-Bitcoin <GO>` | The headlines for a name the feed holds; underscores stand for spaces. |

#### What you will see

A topic page has the headlines newest first (published, source, headline, and the article's address as a link that opens in a new tab), a bar per
source, **how the headlines were chosen** (the relevance, duplicates and limit steps and how many each dropped), and **everything the feed returned**
for the name with no relevance filter, so the two can be compared. A topic with an edition (`TOPIC-DEUTSCHE-BANK`: `de-DE`, `TOPIC-TOYOTA`: `ja-JP`)
reads that country's Google News. Where a topic has other names, the relevance filter counts them (the feed file carries them as
`aliases.*` under `options.news`, written from the same list as the samples).

With no lake the headline panels are empty and say `waiting for NEWS-...`; the page's own note says where the headlines come from.

#### Changing it

- **Topics:** edit the list in `tools/make_samples.py` and run `python3 modules/news_and_events/packs/news-and-markets/tools/make_samples.py`; it rewrites `samples/` and the
  alias block of the feed file (`config/feeds/news-and-markets.yaml`, `options.news`).
- **Filters:** `relevance`, `allow-sources`, `deny-sources`, `max-items`, `cache-ttl-seconds` and the rest under `options.news` of the feed file; see [the news loaders](../loaders/news.md).
- **Another pack's entity:** give it a field holding `NEWS-<name>` and a panel with `source: "link($.newsId, 'news')"`; the companies here do so.

#### Who can see it

Role `news-analyst`: kinds [`news-topic`](../contracts/packs/news-and-markets.md#example-news-and-markets-news-topic) ([contract](../contracts/packs/news-and-markets.md#topic-news-topic-news-topic)) and `news`.

This is a sample pack: it is hidden from business users when `drishti.packs.samples` is `developers`, and it demonstrates a connector that
is code rather than a store. See [Domain packs](BUILD_GUIDE.md#31-the-packs-that-ship-turning-them-on-who-sees-which).

### Markets

A sample pack: twenty well-known listed companies, each with a **quote and a price chart** from Yahoo Finance and the **news about the company** from Google News, both
loaded by the news-and-markets feed ([how to run it](loads/load-news-and-markets.md)). The company list (ticker, name, other names,
exchange, sector, country) is static reference data in `samples/listed-company.jsonl`, written by `modules/news_and_events/packs/news-and-markets/tools/make_samples.py`.

!!! warning "Internal demonstrations only; the server never calls out"
    Yahoo's chart endpoint is **unofficial** and its terms restrict its use: do not use this pack in production or redistribute what it shows. The feed is
    off as shipped; running it sends each ticker of its list to Yahoo and each company name to Google. A ticker outside the list is **not held** until you
    add it to the feed's scope (`feed run news-and-markets -- --scope TSLA`).

#### Offline: the committed snapshot

With no internet (a demonstration laptop) the pack still works: the repository keeps a real snapshot of every company's quote (a year of
daily bars) and of the companies' and topics' headlines, captured by the feed's two sources (`drishti.py testdata capture-market`,
[data/testdata/README.md](../../data/testdata/README.md#the-market-snapshot-news-and-markets-offline)). `drishti.py lake demo`
builds it into `news/quote` and `news/news`, which `news-store` serves, in **offline mode** (`DRISHTI_OFFLINE=true`, set by the run
configuration **Drishti: run server (demo)**) and out of it: the server never fetches a quote or a headline. What the feed loaded
(`newslake`) is asked first (`news-feed-store`, on as shipped), and the snapshot answers what it does not
hold. A lake built before the snapshot was committed has no `news/news` or `news/quote`
table: the topic and company pages then have no headlines and a headline page says *news-store has no table for it yet*; build it again
with `drishti.py lake demo --only news-and-markets`. The pages are the same; the quote's *As of* and the headlines'
*Fetched* end in *(snapshot captured <date>)*, and the quote and headline pages show a **Snapshot** note. The data belongs to Yahoo
Finance, Google News and the publishers, and is shown for demonstration only.

#### Kinds

| Mnemonic | Opens | Identifiers |
|---|---|---|
| `CO` | a listed company | `CO-AAPL`, `CO-MSFT`, `CO-GOOGL`, `CO-AMZN`, `CO-NVDA`, `CO-TSLA`, `CO-META`, `CO-NFLX`, `CO-JPM`, `CO-BAC`, `CO-GS`, `CO-XOM`, `CO-CVX`, `CO-SHEL`, `CO-MRK`, `CO-WMT`, `CO-KO`, `CO-DIS`, `CO-BA` (twenty in all) |
| `QUOTE` | the quote and price history of a ticker the feed holds (the companies and its scope) | `QUOTE-<symbol>`, for example `QUOTE-AAPL` |
| `NEWS`, `TOPIC` | the news part | see [News](#news) above |

#### Finding things

| Command | Does |
|---|---|
| `CO CO-AAPL <GO>` | Opens Apple: quote, chart, headlines. |
| `CO google <GO>` | A pick list by name or alias: *Google* finds Alphabet. |
| `CO sector=Energy <GO>` | Lists the energy companies. |
| `FORM news-and-markets <GO>` | The search form: id, ticker, name, other names, exchange, sector, country. |
| `QUOTE QUOTE-MSFT <GO>` | The quote and the table of bars for a ticker the feed holds. |
| `NWMK <GO>` | The pack's overview: its kinds, their mnemonics and how many documents each holds. |

#### What you will see

A company page has a strip (ticker, exchange, sector, country, other names, a link to the quote), the **Quote** (price, currency, change in money and percent,
whether the market is open, the day and 52-week ranges, volume, market cap when Yahoo gives it, as-of time), a **closing-price line** for the last six months,
the **headlines** newest first with links that open the article in a new tab, and a bar per source. `F7` opens the quote, `F8` the full headline view with the
steps that chose them. The quote view adds the daily bars as a table.

With no lake, the panels are empty and say `waiting for QUOTE-AAPL` or `waiting for NEWS-Apple`; the page's own note says where the data comes from. A
ticker or a name the lake does not hold is **not held** (not found): add it to the feed's scope and run the feed. When Yahoo or Google cannot be reached
the feed's run says so (`health quote: down (…)`), and the pages keep showing what the lake holds.

#### Changing it

- **Companies:** edit the list in `modules/news_and_events/packs/news-and-markets/tools/make_samples.py` and run it (it also rewrites the aliases in the feed file, `options.news`).
- **History:** `range` and `interval` under `options.quotes` of `config/feeds/news-and-markets.yaml` (for example `1y` and `1wk`); retries in the same block; see [the news loaders](../loaders/news.md).
- **Percent format:** the pack defines `pc2` (a value already in percent, with a sign and ` %`).

#### Who can see it

Role `market-analyst`: kinds [`listed-company`](../contracts/packs/news-and-markets.md#example-news-and-markets-listed-company) ([contract](../contracts/packs/news-and-markets.md#co-listed-company-listed-company)), `quote`, `news-topic` and `news` .

This is a sample pack of the kind `drishti.packs.samples` can hide from business users. See [Domain packs](BUILD_GUIDE.md#31-the-packs-that-ship-turning-them-on-who-sees-which).

### Data retrieval

Every kind's data contract and example, where its data comes from (an external source and its feed, a generator, or a Drishti engine), how it reaches the lake and how to check it are generated into the pack's README: [*Data contracts*](../../modules/news_and_events/packs/news-and-markets/README.md#data-contracts) and [*Data retrieval*](../../modules/news_and_events/packs/news-and-markets/README.md#data-retrieval).

## The oecd pack

The **OECD members' business cycle, jobs, prices and growth** from the OECD Data Explorer's SDMX API, a public-sector pack of the **external_data**
module. The oecd feed pulls them daily into the `worldlake` lake.

| Type | Shows |
|---|---|
| `OECD OECD-CAN <GO>` | Canada: the composite leading indicator, unemployment, inflation and GDP growth with their periods, each measure a link to its history, the 38 members on a map shaded by inflation |
| `OECDS OECDS-USA-CLI <GO>` | the US composite leading indicator, month by month |
| `OECDP <GO>` | the pack's overview |

A measure is an SDMX dataflow and key in the feed's selection (`config/feeds/oecd.yaml`); add one with its dataflow, key, field, title and
unit (the Data Explorer's "Developer API" button gives both). The feeds and their licences: the
[Public sector guide](WORLD_DATA_GUIDE.md).

### Data retrieval

Every kind's data contract and example, where its data comes from (an external source and its feed, a generator, or a Drishti engine), how it reaches the lake and how to check it are generated into the pack's README: [*Data contracts*](../../modules/external_data/packs/oecd/README.md#data-contracts) and [*Data retrieval*](../../modules/external_data/packs/oecd/README.md#data-retrieval).

## The official-news pack

**Free official news**: the press releases and notices of central banks, regulators and governments from their own RSS, Atom and API
feeds, a public-sector pack of the **news_and_events** module. The official-news feed pulls them
daily into the `newslake` lake; each release is a link to the original.

| Type | Shows |
|---|---|
| `PRESS PRESS-FED <GO>` | the Federal Reserve Board's latest releases, newest first (a title opens the release, an address the original), the count by category, its terms |
| `PRESS PRESS-FEDREG <GO>` | the US Federal Register's newest documents, with their type and agencies |
| `PREL <id> <GO>` | one release: title, publisher, date, category, the feed's summary and the original's address |
| `ONEWS <GO>` | the pack's overview |

**Each publisher's terms are recorded** in the feed's YAML (`config/feeds/official-news.yaml`). The Federal Reserve, the SEC and the Federal
Register publish US government works (public domain); the ECB and the Bank of Canada allow reuse with the source acknowledged. The Bank of
England, OSFI and the Canada Gazette allow no commercial reuse without permission: their releases carry `INTERNAL_ONLY: true`, stay inside
the organisation, and Export data refuses them. The feeds and their licences: the
[Public sector guide](WORLD_DATA_GUIDE.md).

### Data retrieval

Every kind's data contract and example, where its data comes from (an external source and its feed, a generator, or a Drishti engine), how it reaches the lake and how to check it are generated into the pack's README: [*Data contracts*](../../modules/news_and_events/packs/official-news/README.md#data-contracts) and [*Data retrieval*](../../modules/news_and_events/packs/official-news/README.md#data-retrieval).

## The world-development pack

World Bank **World Development Indicators** by country and year, a public-sector pack of the **external_data** module. The
world-development feed pulls them daily from the World Bank's API into the `worldlake` lake; nothing is read live and nothing large is
committed.

| Type | Shows |
|---|---|
| `WDI WDI-CAN <GO>` | Canada's profile: region, income group, capital, population, GDP per head; every indicator's latest value (a row opens its history); the world map shaded by GDP per head (a country opens its profile) |
| `WDIS WDIS-IND-NY_GDP_MKTP_KD_ZG <GO>` | India's real GDP growth by year, with the World Bank's definition |
| `WDEV <GO>` | the pack's overview |

The indicators pulled are the feed's selection (`config/feeds/world-development.yaml`): population, GDP per head, GDP growth, inflation,
unemployment, life expectancy, poverty, access to electricity, internet use and central government debt, for every economy over fifteen
years. Add an indicator with one line there (its World Bank code, the profile field it fills and its unit). The feeds and their
licences: the [Public sector guide](WORLD_DATA_GUIDE.md).

### Data retrieval

Every kind's data contract and example, where its data comes from (an external source and its feed, a generator, or a Drishti engine), how it reaches the lake and how to check it are generated into the pack's README: [*Data contracts*](../../modules/external_data/packs/world-development/README.md#data-contracts) and [*Data retrieval*](../../modules/external_data/packs/world-development/README.md#data-retrieval).

## World economy pack

Real public economic data for about 200 economies: output, growth, prices, jobs, debt and external balance (World Bank, IMF, CIA World Factbook), IMF forecasts, and World Bank regions and income groups; and governments and societies: government type, office holders, elections, parties with seats, and social and governance indicators (CIA World Factbook, World Bank, UNDP).

The figures are published data, not samples: World Bank World Development Indicators (CC BY 4.0), the IMF World Economic Outlook (reuse with attribution), and the CIA World Factbook (public domain). Every document names its source, dataset, retrieval date and licence in its Data source panel. An economy links to its region and income group, labour market, fiscal position, IMF forecast and its headline indicators; the groups link back to their economies. Refresh with `tools/realdata/realdata.py` (see docs/guides/WORLD_DATA_GUIDE.md). The IMF figures (the forecasts, and the debt and net lending behind each fiscal position) are for **internal demonstrations only**: the IMF requires its permission for commercial use, so raise it before any client or external use (docs/guides/WORLD_DATA_GUIDE.md, licence note).

The data is published data, not samples: the CIA World Factbook (public domain) for governments, office holders, elections and parties, the World Bank World Development Indicators and Worldwide Governance Indicators (CC BY 4.0), and the UNDP Human Development Index (CC BY 3.0 IGO). Texts are shown as the sources publish them; every document names its source, dataset, retrieval date and licence in its Data source panel. Opinion polls and bills have no open global dataset, so this pack has no such kinds. A jurisdiction's page opens with a map: the country is highlighted on the world and a click on any other country opens that country's page (a country the pack holds no jurisdiction for is not clickable and says so on hover); the shapes ship with the console, nothing is fetched from the internet. Refresh with `tools/realdata/realdata.py` (see docs/guides/WORLD_DATA_GUIDE.md).

A counterparty of the core pack names its country of risk (`COUNTRY_OF_RISK`) and links to that country's economy (`ECONOMY`), so `CPTY CP-NORTHBRIDGE` opens the United States economy in one click.

**Extends:** nothing · **Kinds:** 13

Enable it with `DRISHTI_PACKS=world-economy` (the packs it extends come with it).

### Finding things

Every kind has a mnemonic (see *Kinds*). Type it with an identifier, the start of one, or a search, then `<GO>`. Shown here for economies; the same works for every mnemonic.

| Command | Does |
|---|---|
| `ECON <id> <GO>` | Opens that economy. A bare identifier works too: its prefix (`ECON-…`) tells Drishti the kind. |
| `ECON <start of an id> <GO>` | A pick list: one match opens, several give a table with the kind's key fields. `*` is a wildcard, and case never matters. |
| `ECON <field>=<value> <GO>` | Lists by field value. Compare with `<` and `>`, combine with `and`, sort with `order by <field> desc`. |
| `ECON <GO>` | Lists every economy. |
| `FORM world-economy <GO>` | The pack's search form: boxes for the key fields of each kind instead of a written search. |
| `WRLD <GO>` | The pack's overview: its kinds, their mnemonics and how many documents each holds. |

### Where the data comes from

| Connector | Folder | Kinds |
|---|---|---|
| `macro-store` | `data/delta/demo/macro/` | `economy`, `macro-indicator`, `economic-forecast`, `labour-market`, `fiscal-position`, `region-economy` |
| `civic-store` | `data/delta/demo/civic/` | `jurisdiction`, `party`, `office-holder`, `election`, `region`, `social-indicator` |
| `macro-groupings` | computed when asked (plugin `derived`) | `country-group` |

### Kinds

| Kind | Name | Mnemonic | Identifiers | What it is |
|---|---|---|---|---|
| `economy` | Economy | `ECON` | `ECON-…` | An economy: output, growth, prices, jobs, debt and external balance, and output by sector, from World Bank, IMF and CIA data. |
| `macro-indicator` | Macro indicator | `MACRO` | `MACRO-…` | One headline statistic of one economy: the series, the latest value, the change and the rank among economies. |
| `economic-forecast` | Economic forecast | `FCST` | `FCST-…` | The IMF World Economic Outlook: growth, inflation, unemployment, external balance and debt, outturn and projections to 2031. |
| `labour-market` | Labour market | `LABR` | `LABR-…` | Unemployment, participation, youth and female labour, and employment and output by sector. |
| `fiscal-position` | Fiscal position | `FISC` | `FISC-…` | Government debt and net lending (IMF) with revenue, expense and military spending (World Bank), as shares of GDP. |
| `country-group` | Country group | `ECG` | `ECG-…` | A World Bank region or income group (or the world), computed from its member economies when asked: output, population, growth, inflation and its largest economies. |
| `region-economy` | Region economy | `REGE` | `REGE-…` | A state or territory (ISO 3166-2): population, GDP and GDP per head. An illustrative sample, rounded from public figures, not for reporting. |
| `jurisdiction` | Jurisdiction | `JUR` | `JUR-…` | A country: government type, capital, legislature and seats by party, office holders, elections and governance indicators, from the CIA World Factbook, World Bank and UNDP. |
| `party` | Party | `PARTY` | `PARTY-…` | A political party that won seats in the lower chamber at the most recent election, with the chamber's full result. |
| `office-holder` | Office holder | `OFFC` | `OFFC-…` | The chief of state or head of government of a country as the CIA World Factbook publishes them, with how the office is filled. |
| `election` | Election | `ELEC` | `ELEC-…` | The most recent election to a chamber or to the executive, with the system, term, seats by party and the date of the next one. |
| `region` | World region | `REGN` | `REGN-…` | A World Bank region: its countries, population, life expectancy, women in parliament, Internet use and the government types found in it. |
| `social-indicator` | Social indicator | `SOCI` | `SOCI-…` | A social or governance statistic of one country over time, with the regional comparison: health, education, inequality, rights and rule of law. |

#### Economy (`economy`)

An economy: output, growth, prices, jobs, debt and external balance, and output by sector, from World Bank, IMF and CIA data.

**Fields its Sutra reads:** `NAME`, `REGION_NAME`, `GDP_USD_BN`, `GDP_PER_CAPITA`, `GROWTH`, `INFLATION`, `UNEMPLOYMENT`, `DEBT_TO_GDP`, `CURRENT_ACCOUNT`, `GROWTH_PATH`, `SECTORS`, `GDP_PATH`, `PROVENANCE`.

**Links:** `REGION_GROUP` → Region (`country-group`), `INCOME_GROUP` → Income group (`country-group`), `LABOUR` → Labour market (`labour-market`), `FISCAL` → Fiscal position (`fiscal-position`), `OUTLOOK` → IMF forecast (`economic-forecast`), `INDICATORS` → Indicators (`macro-indicator`).

#### Macro indicator (`macro-indicator`)

One headline statistic of one economy: the series, the latest value, the change and the rank among economies.

**Fields its Sutra reads:** `NAME`, `LATEST`, `UNIT`, `LATEST_YEAR`, `PREVIOUS`, `RANK`, `HISTORY`, `FACTS`, `PROVENANCE`.

**Links:** `ECONOMY` → Economy (`economy`).

#### Economic forecast (`economic-forecast`)

The IMF World Economic Outlook: growth, inflation, unemployment, external balance and debt, outturn and projections to 2031.

**Fields its Sutra reads:** `ECONOMY_NAME`, `VINTAGE`, `GROWTH_2027`, `INFLATION_2027`, `DEBT_2030`, `PROJECTIONS`, `PATH`, `PROVENANCE`.

**Links:** `ECONOMY` → Economy (`economy`).

#### Labour market (`labour-market`)

Unemployment, participation, youth and female labour, and employment and output by sector.

**Fields its Sutra reads:** `ECONOMY_NAME`, `UNEMPLOYMENT`, `PARTICIPATION`, `YOUTH_UNEMPLOYMENT`, `EMPLOYMENT_RATIO`, `FEMALE_PARTICIPATION`, `UNEMPLOYMENT_PATH`, `BY_SECTOR`, `PROVENANCE`.

**Links:** `ECONOMY` → Economy (`economy`).

#### Fiscal position (`fiscal-position`)

Government debt and net lending (IMF) with revenue, expense and military spending (World Bank), as shares of GDP.

**Fields its Sutra reads:** `ECONOMY_NAME`, `DEBT`, `BALANCE`, `REVENUE`, `SPENDING`, `MILITARY`, `RATIOS`, `DEBT_PATH`, `BALANCE_PATH`, `PROVENANCE`.

**Links:** `ECONOMY` → Economy (`economy`).

#### Country group (`country-group`)

A World Bank region or income group (or the world), computed from its member economies when asked: output, population, growth, inflation and its largest economies.

**Fields its Sutra reads:** `NAME`, `GROUP_TYPE`, `ECONOMIES`, `GDP_USD_BN`, `GDP_PER_CAPITA`, `POPULATION_M`, `GROWTH`, `INFLATION`, `TOP_ECONOMIES`, `GDP_PATH`, `PROVENANCE`.

**Links:** `MEMBER_ECONOMIES` → Economies (`economy`).

#### Region economy (`region-economy`)

A state or territory (ISO 3166-2): population, GDP and GDP per head. An illustrative sample, rounded from public figures, not for reporting.

**Fields its Sutra reads:** `NAME`, `REGION_CODE`, `COUNTRY_NAME`, `POPULATION_M`, `GDP_USD_BN`, `GDP_PER_CAPITA`, `FACTS`, `PROVENANCE`.

**Links:** `ECONOMY` → Economy (`economy`).

#### Jurisdiction (`jurisdiction`)

A country: government type, capital, legislature and seats by party, office holders, elections and governance indicators, from the CIA World Factbook, World Bank and UNDP.

**Fields its Sutra reads:** `NAME`, `CAPITAL`, `GOVERNMENT_TYPE`, `POPULATION_M`, `AREA_KM2`, `CURRENCY`, `LEGISLATURE`, `INDICATORS`, `PROFILE`, `PARTIES_LISTED`, `PROVENANCE`.

**Links:** `REGION` → World region (`region`), `CHIEF_OF_STATE` → Chief of state (`office-holder`), `HEAD_OF_GOVERNMENT` → Head of government (`office-holder`), `LAST_ELECTION` → Last election (`election`), `ELECTIONS` → Elections (`election`), `PARTIES` → Parties with seats (`party`), `SOCIAL_INDICATORS` → Indicators (`social-indicator`).

#### Party (`party`)

A political party that won seats in the lower chamber at the most recent election, with the chamber's full result.

**Fields its Sutra reads:** `NAME`, `COUNTRY_NAME`, `SEATS`, `SEAT_SHARE`, `CHAMBER`, `ELECTION_DATE`, `RESULTS`, `PROVENANCE`.

**Links:** `ELECTION` → Election (`election`), `JURISDICTION` → Country (`jurisdiction`).

#### Office holder (`office-holder`)

The chief of state or head of government of a country as the CIA World Factbook publishes them, with how the office is filled.

**Fields its Sutra reads:** `COUNTRY_NAME`, `ROLE`, `HOLDER`, `SINCE`, `GOVERNMENT_TYPE`, `MANDATE`, `PROVENANCE`.

**Links:** `JURISDICTION` → Country (`jurisdiction`).

#### Election (`election`)

The most recent election to a chamber or to the executive, with the system, term, seats by party and the date of the next one.

**Fields its Sutra reads:** `TITLE`, `DATE_TEXT`, `SYSTEM`, `WINNER`, `NEXT_ELECTION`, `RESULTS`, `SUMMARY`, `PROVENANCE`.

**Links:** `JURISDICTION` → Country (`jurisdiction`).

#### World region (`region`)

A World Bank region: its countries, population, life expectancy, women in parliament, Internet use and the government types found in it.

**Fields its Sutra reads:** `NAME`, `COUNTRIES`, `POPULATION_M`, `LIFE_EXPECTANCY`, `WOMEN_PARLIAMENT`, `INTERNET`, `GOVERNMENT_TYPES`, `LIFE_TREND`, `INTERNET_TREND`, `PROVENANCE`.

**Links:** `MEMBER_STATES` → Countries (`jurisdiction`).

#### Social indicator (`social-indicator`)

A social or governance statistic of one country over time, with the regional comparison: health, education, inequality, rights and rule of law.

**Fields its Sutra reads:** `NAME`, `LATEST`, `UNIT`, `LATEST_YEAR`, `CHANGE_5Y`, `SOURCE_NAME`, `SERIES`, `BY_REGION`, `MEANING`, `PROVENANCE`.

**Links:** `JURISDICTION` → Country (`jurisdiction`).

### Who can see it

Role `economist`: kinds `economy`, `macro-indicator`, `economic-forecast`, `labour-market`, `fiscal-position`, `country-group`, `region-economy`, raw JSON.
Role `analyst`: kinds `jurisdiction`, `party`, `office-holder`, `election`, `region`, `social-indicator`, raw JSON.

### Data retrieval

Every kind's data contract and example, where its data comes from (an external source and its feed, a generator, or a Drishti engine), how it reaches the lake and how to check it are generated into the pack's README: [*Data contracts*](../../modules/external_data/packs/world-economy/README.md#data-contracts) and [*Data retrieval*](../../modules/external_data/packs/world-economy/README.md#data-retrieval).

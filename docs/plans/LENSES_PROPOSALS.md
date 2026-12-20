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
# Lens proposals: designs, gaps, mock-ups and data lists

Status: proposed. It holds the designs of what the Market and World lenses and the module screens do not do yet: per lens, who uses it and the questions they ask, the gaps and proposals with the data each needs, and the mock-up panels still to build. A panel that is built is described in [LENSES.md](../architecture/LENSES.md) and is not listed here. The Risk, Trading, oversight and cube lenses belong to the Banking application and are designed in its own documentation. What each lens answers today, and the design of the lens mechanism, are in [LENSES.md](../architecture/LENSES.md).

## Mock-ups

The product owner's mock-ups live in the repository under [`docs/lenses/mockups/<lens>/`](../lenses/mockups/menus/A.html) (and a few shared
screens under `docs/architecture/mockups/`), each `<name>.html` self-contained (system fonts, everything
inline, nothing from a CDN) with a `<name>.png` screenshot beside it (headless Chrome, 1600 px wide, the whole page). Each lens section ends with **Mock-ups and build checklist**: the screenshot, a link to the HTML, the variant chosen and one row per panel still **not built** or **partly built** (its contents, the data or API it reads). A panel that is built leaves the list and is described in LENSES.md. A new mock-up is copied into `docs/lenses/mockups/<lens>/` with its screenshot (web fonts replaced by the system stack) and gets its checklist in the same change; a lens with no mock-up yet says so, and its next step is mock-ups first, before any build. The subject menus in the bar of the lenses are built.

## 3. Market lens (proposals, designs and data)

What the lens answers today is in LENSES.md.

### 3.1 Who uses it and their questions

| Persona | Accountable for | Needs from the lens |
|---|---|---|
| **Market data analyst** (the market-data team) | The end-of-day set the valuation and risk batches use: complete, on time, consistent, correct; curve and surface inputs; fixings; corrections and their audit | Every item's latest value and history; checks that catch stale, missing, inconsistent and jumping data before the batch; who uses each item |
| **Valuation control** (independent price verification, IPV) | Desk marks agreeing with independent sources within tolerance; the month-end IPV report and reserves | Two sources side by side, the differences against tolerance, the trades affected |
| **Market risk methodology / time series** | The historical moves that become risk measure's 509 scenario days: clean, complete, proxies documented | Long histories, jumps and gaps flagged, proxies listed, the impact of a bad day on risk measure |
| *Also served*: a quant or structurer | Pricing inputs | The pages, the forms, the history |

**The questions, through the day and the year.**

| When | The team's questions |
|---|---|
| Before the batch (17:00 to 20:00) | Did everything arrive? Is anything inconsistent (discount factors, forwards, surfaces)? Did anything jump? Do two sources disagree? If this is wrong, what does it cost? |
| The morning | What moved overnight, and is it real? A desk blames a curve: which trades use it? What did we correct, when and why? |
| Intraday | The live level (the bank's systems' job; Drishti shows what is loaded); watch this curve for me |
| Month-end | IPV against independent sources; the proxy review; data quality statistics; market data in BI |
| Year | Vendor review (coverage, cost, licences); the risk measure history review with methodology |

**Not theirs:** the trades, risk measure and limits (the Risk and Trading lenses); vendor contracts, though
licensing shapes what may be shown.

### 3.3 Gaps and proposals

The design rules: market data is fundamental; every check, move, impact and link is computed on demand;
an acknowledgement or correction note is a versioned Drishti-owned record.

| Id | Gap | Size | Depends on | Status |
|---|---|---|---|---|
| ML1 | Usage map, "Used by", risk measure and valuations at stake | M, then S | usage rules; risk measure contributions (built) | proposed |
| ML2 | σ-jump check | S | history (built) | proposed |
| ML3 | Two sources, tolerance and IPV | M | a second source per kind | proposed |
| ML4 | Grid calendar and smile checks | M | — | proposed |
| ML5 | Curve moves decomposed; moves per pillar | S | history (built) | proposed (unscheduled) |
| ML6 | A market-data BI dataset | S | ML7 for the quality dataset | proposed (unscheduled) |
| ML7 | Quality results kept, acknowledged and corrected | M | content store (built) | proposed |
| ML8 | Completeness against an expected list | S | load expectations (built) | proposed (unscheduled) |
| ML9 | The proxy list in Market | S | ML1 | proposed (unscheduled) |
| ML10 | A historical-day check for the risk measure window | M | ML1, ML2 | proposed (unscheduled) |
| ML11 | Since when each exception has stood | S | ML7 | proposed |

**Decided, across the proposals:** the component risk measure at stake leads the tile (adds up, cheap); Market shows ML1's at-stake figures
read-only while trades and risk measure stay hidden (the trades behind them open in Risk or Trading); usage from Drishti's configured rules now,
the bank's pricing configuration when available; jumps at 4σ warning and 6σ critical, configurable; an official end-of-day quality record
per date; a synthetic second source on the demo with small, labelled differences; each item's source and licence on its page, as the
public-data packs show `PROVENANCE`.

#### 3.3.1 ML1: who uses each item, and what is at stake

Drishti's risk measure does **not** read market data: an upstream batch revalues each trade under 509 historical scenarios and sends a P&L vector
or scenario PVs per trade (VAR_GUIDE section 1). So "risk measure at stake" is not a
recomputation with a corrected curve; it measures **how much of risk measure and MtM rides on the trades that use the flagged item**.

**Step 1, the usage map (M).** A computed kind `market-data-usage` (proposed), keyed by item and date, built from the trades by
**rules** (configuration), or from the bank's pricing configuration when supplied (preferred):

| Market data | Used by a trade when (illustrative rule) | Evidence |
|---|---|---|
| IR projection curve `CRV-*` | a leg's `INDEX.NAME` equals the curve's `INDEX` | `LEGS[].INDEX`; curves' `INDEX` |
| IR discount curve | a leg's `DISCOUNT_INDEX`, else the leg currency's OIS curve (site rule `CRV-<CCY>-OIS`) | `LEGS[].DISCOUNT_INDEX`, `LEGS[].CURRENCY` |
| Rate fixing `FIX-*` | a floating leg's index with a reset in the window | `LEGS[].CASH_FLOWS[].RESETS[]` |
| FX spot, forward curve, vol surface | the trade's currency pair | legs' currencies; `FX_SPOT`, `FX_FORWARD_CURVE`, `FX_VOL_SURFACE` |
| Equity, dividend curve, equity vol | the underlying equity or index | `DIVIDEND_CURVE`, `EQUITY_VOL_SURFACE` |
| Commodity curve and vol | the leg's index or commodity | `COMMODITY_CURVE`, `COMMODITY_VOL_SURFACE` |
| Credit curve | the reference entity or issuer | `ISSUER` |

Per item: the trades, books and desks that use it, their count and MtM, the pillars a trade is sensitive to (when sensitivities arrive).
A **Used by** panel on each market-data page and a column on the Quality list; unmapped trades counted as *unknown usage*, never dropped.

**Step 2, what is at stake (S).**

| Figure | How | Meaning |
|---|---|---|
| **MtM at stake** | Σ \|MtM\| of the users | valuations exposed to an error |
| **Component risk measure at stake** | Σ of the users' component risk measure in `BANK` (VAR_GUIDE section 18.3) | how much of today's risk measure rides on them |
| **Incremental risk measure** | `VAR BANK` − `VAR BANK - TRD:<those trades>` | an upper bound of the error's reach |
| **Sensitivity at stake** (with per-trade sensitivities) | Σ sensitivity to the flagged pillar × the suspected error | a first-order P&L of the error |

**A bad historical day** (ML10): if the flagged day is the risk measure scenario (rank k), risk measure at stake is risk measure − the next rank (exact); the same for
ES in the ES tail; assumes the upstream batch uses the history the lake holds, and says so. **Tests:** crafted trades on a crafted curve
appear under Used by; a curve every trade uses has component risk measure at stake equal to the bank's risk measure; an unmapped trade counted as unknown.

#### 3.3.2 ML2: the σ-jump check

For every item and **every pillar** (a curve's `POINTS[].ZERO_RATE`, a surface's grid), flag |move| ≥ `quality.jump.warn-sigma` σ
(4, warning) and `critical-sigma` (6), in the natural unit (bp for rates and spreads, log return for prices, vol points for vols); fewer
than ten moves: *not checked*, counted. Two jumps of opposite sign on consecutive days: a **suspected bad print**. **Tests:** 5σ warning,
7σ critical; a spike-and-revert named; nine moves "not checked".

#### 3.3.3 ML3: two sources, tolerance and IPV

**Data:** a second source as a second load of the same contract with a `SOURCE` field (for example `INTERNAL`, `VENDOR-A`), not a second
kind. **Check:** per field and pillar, |a − b| against a tolerance table by asset class and tenor (0.5 bp G10 OIS, 2 bp credit spreads,
0.25 vol points liquid FX vols, 0.1% equity closes …); above tolerance a warning, above a multiple critical; the source the batch used
marked. **IPV** at month-end: desk marks against the independent source, by desk with ML1's MtM at stake, a BI report signed off through
the report sign-off framework. **Tests:** pairs inside and outside tolerance; a missing second source is "single source", never "agreed".

#### 3.3.4 ML4: grid calendar and smile checks

| Grid | Calendar check | Smile check |
|---|---|---|
| FX, equity surfaces | total variance rising with expiry, extended to every delta or strike column | call prices convex and decreasing in strike (Black from each expiry's vols; FX converted from delta to strike) |
| Commodity vol surface | per contract row, total variance rising with expiry; never across rows | as FX and equity, per row |
| Cap vol surface | σ²(T₂)·T₂ ≥ σ²(T₁)·T₁ first; stripped caplet vols ≥ 0 in full | convexity in strike per maturity |
| Swaption cube | along a **co-terminal** line, total variance rising with expiry | convexity in strike per expiry and tenor |

Each finding names the cell and its neighbours. **Tests:** a crafted arbitrage per grid type; the clean demo stays clean.

#### 3.3.5 ML5: curve moves decomposed, and moves per pillar

For a curve and two dates: the move per pillar in bp; **shift** (mean move), **twist** (2s10s or a slope regression), **butterfly** (belly
against wings) with the share each explains; for a surface, the ATM level and skew moves. A card under Biggest moves and a tab on the
curve page; derived from two dated documents.

#### 3.3.6 ML6: a market-data BI dataset

Datasets `market-data-curves` (curve × pillar × date: zero rate, DF, forward), `market-data-surfaces` (surface × expiry × strike or delta ×
date), `market-data-quality` (item × check × date, from ML7) and a model `market_data`; the lens already keeps BI to these names.

#### 3.3.7 ML7: quality results kept, acknowledged and corrected

The official end-of-day run of the checks (after the load, beside the risk measure official run) writes **one immutable record per date** of every
exception and the counts per check; a versioned **acknowledgement** per exception (accepted with a reason, corrected with the new load's
batch id, proxied; four eyes optional); month statistics (per check and source, time to resolve) in BI. The record points at the batch id;
it never copies a corrected value as truth. **Tests:** an acknowledgement survives reopening; a corrected load clears and links the batch.

#### 3.3.8 ML8: completeness against an expected list

An expected list of ids per kind and date (configuration, or derived: ids loaded on most of the last N business days, or used by a live
trade through ML1). A missing id is a **critical** "missing" exception, distinct from stale: the load expectations one level down.

#### 3.3.9 ML9: the proxy list

With ML1's usage map, a read-only card of the **market data behind the proxies**: the items missing so that trades are proxied, the trades'
count, MtM and component risk measure. It reads the risk measure engine's status with the markets-pack pack's read access, not its commands. **Decided:** in
Market, as a read-only card.

#### 3.3.10 ML10: the historical-day check for the risk measure window

ML2 over the **whole 509-day window** of every item risk measure uses (by ML1); suspected bad days listed with their risk measure at stake (the scenario's
rank today and the risk measure without it). A monthly methodology task and BI report; the data evidence for the stress-window review.

#### 3.3.11 ML11: since when each exception has stood

The **Since** column of the mock-up: the first date of the unbroken run of daily quality records holding the same exception (after ML7).

#### 3.3.12 Risk measure at stake, jumps and two sources: the build design

ML1's at-stake step, ML2, ML3 and ML11 as one build on the Quality landing. Mock-ups: [section 3.4.3](#343-quality-with-risk-measure-at-stake-jumps-and-two-sources-market-checks).

**What it shows.** Tiles **Critical**, **Warnings**, **Clean**, **risk measure at stake** (in place of today's note) and **Two sources**; the
exceptions worst first with **Since**, **Used by**, **MtM at stake** and **Component risk measure at stake**; the opened exception's evidence (moves
against σ for a jump, both sources' pillars for a disagreement), its users by desk and what is at stake; a **Used by** panel on each
market-data page. Trade lists stay in Risk.

**Decided: one screen, three views** over the same records and API, kept in the address (`view=exceptions|impact|checks`) and the person's
settings; date and filters shared:

| View | Mock-up | What it draws |
|---|---|---|
| **Exceptions** (default) | A | tiles, exceptions with Since, Used by and at-stake figures, the opened exception |
| **Impact** | B | every flagged item's component risk measure at stake to scale, signed; the usage matrix by desk |
| **Checks** | C | a tab per check (jumps, two sources, stale, gaps, arbitrage), each with its list and chart |

**Built as Sutra panels.** The landing keeps its bar, meta line and switch; its body becomes a Sutra-drawn view of a page kind
`market-quality` whose id is the business date (`MDQ 2026-09-30` opens the same page), painted by the one renderer
([INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md)). Each view is one Sutra of that kind (`market-quality`,
`market-quality-impact`, `market-quality-checks`), selected as `?sutra=` selects a Sutra
([RACHANA_REFERENCE](../guides/RACHANA_REFERENCE.md#events-sources-and-children-sutra-next)); the opened exception is a Sutra Next child of
the exceptions table. **risk measure at stake** is a computed kind `market-data-at-stake` (id the item, `params: { incremental }`) served by the
reactive connector, whose engine is Drishti's Java engine calling the risk measure engine's decomposition of `BANK`; the panel reads it with
`source:` and shows *computing*, *ready* or *refused*. Acknowledgements are Sutra Next forms with write-back to the `owned` target
(`save: { kind: market-data-quality, target: owned, reason: required }`, [USER_GUIDE.md › Submitting a change](../guides/USER_GUIDE.md#submitting-a-change)).

| Part | Kind or fragment |
|---|---|
| Tiles (K2) | `metric` (`key-figure@1`) |
| Exceptions (K3) | `row-picker@1` |
| Jump evidence (K4) | `line` with ±4σ and ±6σ reference lines |
| Used by (K5) | `ranked-bars@1` by desk, `kv` for counts and *unknown usage*, `links` to Risk |
| At stake (K6) | `kv` and `metric` over `market-data-at-stake` |
| Two sources by pillar (K7) | `table`, toned |
| Record actions (K8) | `kv` with the forms |
| Impact view (K9) | `hbar` (signed) and `pivot` (item × desk, `heat`) |
| Checks view (K10) | `tabs`, each a `table` and an `hbar` of moves in σ |
| Used by on item pages (K12) | `ranked-bars@1` on the `CRV`, `FXV`, `CDS` … Sutras over `market-data-usage` |

No new panel kind; one addition: **reference lines on `line` and `area`** (`markers:`, as `histogram` has); until then the thresholds are
said under the chart. New pack fragment: `quality-exception@1`.

**How each figure is computed.**

| Figure | Rule |
|---|---|
| Move | m_t = x_t − x_{t−1} between consecutive business days that both hold real data, per item and pillar, in the natural unit |
| σ | population standard deviation of the previous moves in the window (21 business days, today excluded); fewer than ten: *not checked* |
| Jump | z = \|m_t\| / σ; warning at z ≥ 4, critical at z ≥ 6; the item takes its worst pillar |
| Suspected bad print | yesterday's pillar jumped and today's move reverses it (\|m_t + m_{t−1}\| ≤ 25% of \|m_{t−1}\|) |
| Two sources | d = a − b per pillar between the primary (`INTERNAL` by default) and the second (relative for prices); agree \|d\| ≤ τ, warning to 3τ, critical above; no second row: *single source*; an older second row: *second source stale* |
| Used by | the usage map's trades rolled to their positions; unmatched: *unknown usage* |
| MtM at stake | Σ \|MtM\| of the users (`trade-valuation`) |
| Component risk measure at stake | Σ of the users' positions' component risk measure in `BANK` from one decomposition by position (cached with the risk measure page); signed (negative: the users hedge the tail); also as a share of risk measure BANK |
| Risk measure at stake tile | the largest component risk measure at stake among **critical** items, the item named |
| Incremental risk measure | on request: risk measure BANK − risk measure of BANK without those positions |
| Since | first date of the unbroken run of daily records holding the exception |

A discount curve every trade uses carries a large component risk measure at stake whatever its error: the figure says how much risk measure rides on the
item, not the size of the error, and the tile's note says so.

**Data.** The market-data contracts as they are and their history; `trade`, `trade-valuation`, `position`, `result-vector`, `scenario-values`,
`official-results`, `calendar`. Three additions, created with the build:

- **`SOURCE`** on every market-data contract (optional; absent = primary), in the lake key so a second load sits beside the first.
- **`market-data-usage`** (proposed `MDU`, computed): `ITEM_KIND`, `ITEM_ID`, `BUSINESS_DATE`, `POSITION_ID`, `TRADE_IDS`, `DESK`, `BOOK`,
  `RULE` (or `BANK-MAP`), `PILLARS`, `MTM`; rules in the pack's proposed `usage-rules.yaml`, one per kind as in ML1.
- **`market-data-quality`** (proposed `MDQ`, Drishti-owned): `BUSINESS_DATE`, `CHECK`, `ITEM_KIND`, `ITEM_ID`, `PILLAR`, `VALUE`,
  `REFERENCE`, `MEASURE`, `THRESHOLD`, `SEVERITY`, `FIRST_SEEN`, `BATCH_ID`; acknowledgement `ACK` (`ACCEPTED`, `CORRECTED`, `PROXIED`),
  `REASON`, `CORRECTED_BY_BATCH`, `ACK_BY`, `ACK_AT`.

Their contract files are written (status *planned*) once the contract schema accepts that status. The demo's second source is a load
with `SOURCE: VENDOR-B`, small labelled differences, a few crafted beyond tolerance.

**Settings** (proposed, the lens's `quality:` block): `quality.jump.warn-sigma` 4, `critical-sigma` 6, `window-days` 21, `min-moves` 10,
`revert-share` 0.25; `quality.two-source.primary` `INTERNAL`, `critical-multiple` 3, `tolerances` (by asset class and tenor, valuation
control's policy); `quality.at-stake.scope` `BANK`.

**Command, CLI and API** (proposed; no existing word reused): `MDQ [date]`; `<command> <id> USED` (for example `CRV CRV-CAD-GOVT USED`);
`drishti.py quality run --pack market_data --date`, `drishti.py quality at-stake <kind> <id> [--incremental]`;
`/api/home/market/quality` gains `jumps`, `twoSource`, `atStake`, `since`; `GET /api/home/market/usage/{kind}/{id}` (counts, desks, MtM,
component risk measure; never trade lists); `POST /api/home/market/at-stake/{kind}/{id}/incremental`.

**Phone.** Tiles **must**; top five exceptions **glance**; evidence and Used by **more**; acknowledging **desk** (it needs a reason and a batch).

**Open questions.** Who sees risk measure at stake in Market: everyone in the lens (recommended: an aggregate) or only people whose role reads risk measure
results elsewhere. Pillars checked: every pillar (recommended) or headline fields until ML7's records are in.

#### 3.3.13 Data needed

| Data | Grain | Needed by | Source |
|---|---|---|---|
| End-of-day market data, every kind | item × business date | everything (built) | the bank's market data system and vendors; **vendor licences** decide who may see vendor data (display licences, per-user counts; derived data usually freer than raw quotes); the lens shows source and licence per item |
| History: 21 business days (10 for σ); the 509-day window | item × date | moves, ML2, ML10 | the same |
| A second source per kind | item × date | ML3 | a second vendor or the internal mark |
| Usage map (which curves, surfaces, fixings each product or trade uses) | trade or product rule | ML1, ML9, ML10 | the bank's pricing system; else Drishti's rules |
| Position sensitivities by pillar | trade × date | ML1 sensitivity at stake | the bank's risk engine; aggregation per RO4 |
| An expected list of ids | kind | ML8 | configuration or derived |
| Tolerances by asset class and tenor | configuration | ML3 | valuation control's policy |

### 3.4 Mock-ups and build checklist

The mock-ups follow [the mock-up rules](#mock-ups).

| Mock-up | Chosen |
|---|---|
| [Market landings](#341-the-market-landings-market-landinghtml) (A Market desk, B Explorer, C Quality) | all three: A the default, B and C behind the landing switch; C with the checks the data supports |
| [Quality with risk measure at stake, jumps and two sources](#343-quality-with-risk-measure-at-stake-jumps-and-two-sources-market-checks) | one screen: A the default view, B and C views on it |

#### 3.4.1 The Market landings (`market-landing.html`)

![The Market landing mock-ups: A Market desk, B Explorer, C Quality](../lenses/mockups/market/market-landing.png)

[Open the mock-up](../lenses/mockups/market/market-landing.html). **Chosen:** A the default, B and C behind links; C built with the checks the data
supports. **Code:** `market_landing.html`,
`drishti_market-landing.js`,
`drishti_market-landing.css`,
[`MarketLanding.java`](../../modules/market_data/java/market-data-service/src/main/java/com/ash/drishtiplatform/framework/marketdata/MarketLanding.java), [`market.yaml`](../../modules/market_data/lenses/market.yaml).
Curve names and shapes are the demo's; other figures illustrative.

**Interactions.** Every tile, item and exception opens its command; Data exceptions opens C; hovering a move shows its dates and the
number of changes behind σ. **States:** `…`; `Not available: <reason>`; a change only when both days hold real data; fewer than ten moves
ranks by the day's move (σ column reads *since*); no history: says so; a clean demo: "no exceptions". **Phone** (600 px and below): one
column; command line, tiles and first card in full, other tables at a glance, the rest under *More on this page*.

| # | Panel (option) | Contents on the mock-up | Data, API or contract | Gap row | Status |
|---|---|---|---|---|---|
| M7 | Tile: Data exceptions (A) | **5** *2 stale · 2 jumps · 1 gap* | `/api/home/market/quality` | ML2 | **Partly built**: jumps are not a check |
| M14 | Meta line: the checks (C) | stale, jumps (3σ), gaps, arbitrage, two sources | `quality.stale-days` | ML2, ML3 | **Partly built**: jumps and two sources not run, said |
| M18 | Tile: risk measure at stake (C) | **0.4m** *if the flagged points are wrong* | usage map, risk measure contributions | ML1 | **Not built**: a note stands in |
| M19 | Card: Exceptions (C) | item, check, **Since**, severity | `/api/home/market/quality` | ML11 | **Partly built**: item, check, detail, pill; no Since |
| M20 | Card: Impact (C) | flagged item, used by, risk measure at stake | usage map; component and incremental risk measure | ML1 | **Not built**: a Checks run card stands in |

**Gaps: on the mock-up, not in the product.** (1) Jumps as a check (M7, M14, M16; ML2). (2) Two sources (M14; ML3). (3) risk measure at stake and
the Impact card (M18, M20; ML1). (4) Since (M19; ML11 after ML7).

#### 3.4.3 Quality with risk measure at stake, jumps and two sources (`market-checks`)

[Open option A](../architecture/mockups/market-checks/A.html) (options: [B](../architecture/mockups/market-checks/B.html) impact first,
[C](../architecture/mockups/market-checks/C.html) a tab per check; the [phone](../architecture/mockups/market-checks/phone.html)).
Self-contained HTML, dark by default, light with `#light`; the screenshot is taken when built. The ids are the demo's and risk measure BANK is the
guides' figure; the exceptions are crafted (the demo is clean). **Decided:** one screen, A the default view, B and C views on it
(**Exceptions · Impact · Checks**). A completes the Quality landing already chosen and built, filling its two empty places and adding the
two checks to the same list: one place that answers *what needs me now and what does it cost*. Design:
[section 3.3.12](#3312-risk-measure-at-stake-jumps-and-two-sources-the-build-design).

| # | Panel | Contents on the mock-up | Data, API or contract | Status |
|---|---|---|---|---|
| K1 | Bar and header | `DRISHTI Market` with LX1 menus; *Market data · quality*, `MDQ 2026-09-30`; checks and thresholds; switch; filters; second source *synthetic, labelled* | the lens's `quality:` block | **Not built** |
| K1a | View switch | Exceptions · Impact · Checks | `view=`, a Sutra per view of `market-quality`; the person's settings | **Not built** |
| K2 | Tiles | Critical 3, Warnings 5, Clean 96.9%, **risk measure at stake 2.94m** (CMDC-WTI, 2.6% of bank risk measure), Two sources 211 / 214 | `/api/home/market/quality` (`atStake`, `twoSource`) | **Partly built**: Critical, Warnings, Clean |
| K3 | Exceptions | item, pillar, check, detail, **Since**, severity, **Used by**, desks, MtM and component risk measure at stake | the checks; `market-data-quality`; `market-data-usage` | **Partly built**: item, check, detail, severity |
| K4 | Jump evidence | 21 moves and today's against ±4σ and ±6σ; σ and z | history series | **Not built** |
| K5 | Used by | trades and MtM by desk, component risk measure; *unknown usage*; link to Risk | `GET /api/home/market/usage/{kind}/{id}` | **Not built** |
| K6 | At stake | MtM, component risk measure (leads), incremental risk measure (Compute), sensitivity at stake | the engines; `POST …/at-stake/{kind}/{id}/incremental` | **Not built** |
| K7 | Two sources by pillar | both sources, difference, tolerance, state | contracts with `SOURCE`; tolerance table | **Not built** |
| K8 | Record actions | Accept as correct…, Corrected: link the batch…, Proxied… | `market-data-quality` acknowledgements | **Not built** (ML7) |
| K9 | Impact view (B) | component risk measure at stake to scale, signed; usage by desk | the same | **Not built** |
| K10 | Checks view (C) | a tab per check; Jumps tab: every pillar in σ | the same | **Not built** |
| K11 | Phone | tiles (must), top five (glance), evidence and Used by (more), acknowledging (desk) | the same API, compact | **Not built** |
| K12 | Used by on item pages | on `CRV`, `FXV`, `CDS` …, `<command> <id> USED` | the usage API | **Not built** |

### 3.5 Next to the other lenses

| Lens | Shared with Market | Hidden in Market | When a Market user switches |
|---|---|---|---|
| Risk | the market_data pack (Risk loads it, its commands hidden there except `FX`) | trades, risk measure, exposure, limits | to see the risk measure a flagged curve touches, until ML1 brings the figure in |
| Trading | the market data a trader reads | fixings, cubes, correlations, Quality | when a desk asks "is my P&L a data problem?" |
| World | nothing: World's quotes are a public snapshot, not the bank's marks | — | for macro context of a move |

## 4. World lens (proposals, designs and data)

What the lens answers today is in LENSES.md.

### 4.1 Who uses it and their questions

| Persona | Accountable for | Needs from the lens |
|---|---|---|
| **Economist, macro strategist** | The house view on growth, inflation, rates and fiscal positions | Economies and groups side by side; forecasts and their vintages; what changed since the last release |
| **Country and sovereign risk analyst** | Country ratings and limits, the country-risk view | Debt, deficits, growth, governance and elections per country; groups (G7, G20, regions, income groups) |
| **Credit analyst, relationship manager, coverage banker** | A client's or counterparty's profile | Financials and filings (SEC), LEI group and parents (GLEIF), funds that hold it |
| **KYC, onboarding, reference data** | Legal entity identity, parents, renewals | GLEIF records, relationships, mappings (BIC, ISIN), late renewals |
| *Also served*: sales, traders, risk managers | Their own markets; World is a side window | News by topic, the market snapshot, an economy's page |

**The questions, through the day and the year.**

| When | Economist, country analyst | Credit analyst, RM, KYC |
|---|---|---|
| The morning | The news on my topics; how markets did; data released since yesterday | New filings from my companies; news on clients |
| Intraday | This economy; compare the G7, G20 or emerging markets; elections coming up | Who owns this company, its ultimate parent; which funds hold it; its financials and share price |
| Month-end | Monthly releases; the country dashboard for the risk committee | Periodic client reviews: what changed in the profile |
| Twice a year | The IMF World Economic Outlook vintages (April, October): what was revised | — |
| Year | Country rating reviews; the elections calendar | Annual reviews; 10-K and 20-F season |

**Not here:** the bank's trades, positions, risk measure or exposure (Risk, Trading); the bank's market data
(Market). World's quotes are a public snapshot, not the bank's marks.

### 4.3 Gaps and proposals

Each source arrives through **one standalone refresh script per pack** (with `.sh` and
`.ps1`) as JSON Lines, built into the lake; every document carries `PROVENANCE` (source, licence, retrieval date).

| Id | Gap | Size | Depends on | Status |
|---|---|---|---|---|
| WL1 | FX (official reference rates) and index levels | S | — | proposed (unscheduled) |
| WL2 | G7 and G20 (and EMDE) as country groups | S | — | proposed (unscheduled) |
| WL3 | Elections as date windows | S | — | proposed (unscheduled) |
| WL4 | A change feed from the lake's table versions | M | Delta or Iceberg versions (built) | proposed (unscheduled) |
| WL5 | "Since yesterday" on the tiles | S | WL4 | proposed (unscheduled) |
| WL6 | GLEIF new entities and parent changes, sector changes, IMF revisions | S | WL4 | proposed (unscheduled) |
| WL7 | Fund holdings over quarters | M | WL4; the funds refresh keeping quarters | proposed (unscheduled) |
| WL8 | BI datasets for companies, funds and entities | S | — | proposed (unscheduled) |
| WL9 | News relevance to companies, economies and LEIs | S to M | WL10 | proposed (unscheduled) |
| WL10 | A coverage list ("my companies, my countries") | S | — | proposed (unscheduled) |
| WL11 | Freshness card and a refresh schedule | S | — | proposed (unscheduled) |
| WL12 | An external-showing switch | S | the legal decision | proposed |

#### 4.3.1 WL1: FX and index levels

**FX.** `drishti.py feed run market_data` already captures the **ECB euro reference rates** (twelve pairs, `USDCAD` as a cross through
EUR, daily history; free reuse with the source acknowledged, [WORLD_DATA_GUIDE.md, market-data](../guides/WORLD_DATA_GUIDE.md#market_data)).
**Decided:** a small World kind (proposed `reference-rate`, in news-and-markets or world-economy) filled by the same parser into World's
own lake folder, so World stays independent of the bank's market data; the tile reads **USD/CAD 1.3712 (ECB reference, 2026-09-30)**.

**Index levels.** No openly licensed daily level exists for the S&P 500 or the S&P/TSX. **Decided:** add the index tickers (`^GSPC`,
`^GSPTSE`) to the Yahoo snapshot, labelled internal only, nothing outside the bank. **Tests:** the tile names its source and date; without
the ticker it falls back to breadth.

#### 4.3.2 WL2: G7 and G20 as country groups

Membership as reference data of the world-economy pack (a small JSONL: `GROUP_ID`, `NAME`, `MEMBERS[]` ISO3, `SOURCE`, `AS_OF`), served by
`macro-groupings` as `ECG-G7` and `ECG-G20` with the same GDP-weighted figures as the World Bank groups; the G20's EU and African Union
named as non-economy members, not summed. The landing's lists are removed. **Decided:** the World Bank income groups (CC BY) stay the
public stand-in for emerging markets (the IMF's EMDE list is internal only). **Tests:** `ECG ECG-G7` lists seven economies with the
landing's growth figure; the EU named, not counted.

#### 4.3.3 WL3: elections as date windows

The world-economy refresh parses `NEXT_ELECTION` ("by December 2028", "2027", "November 2026") into `NEXT_FROM`, `NEXT_TO` and
`NEXT_PRECISION` (`day`, `month`, `year`, `by-month`, `unknown`), keeps the text and records the parse in `PROVENANCE`. The tile
**Elections in the next 90 days** lists windows overlapping the next 90 days, sorted, each with the published text; `unknown` counted
apart, never placed in a window. **Tests:** a table of Factbook phrasings and their windows.

#### 4.3.4 WL4: a change feed from the lake's table versions

Every refresh writes a new table version (Delta and Iceberg both keep versions); a change feed needs no new storage. A computed answer
(proposed `GET /api/v1/changes?kind=&since=`, a command at build) diffs two versions by key: **added**, **removed**, **changed** (field,
old, new), with each version's commit time and `RETRIEVED_AT`; `since` is a date or `last-refresh`. Field rules per kind decide what counts
(a GLEIF `PARENT`, a `SIC`, a forecast figure; not a re-fetched timestamp). **Decided:** retention follows the lake's own version retention
(vacuum and snapshot expiry); the feed says how far back it can see. **Tests:** exact adds, removes, changes on two crafted versions; an
excluded field never appears; asking before the oldest version says so.

#### 4.3.5 WL5: "since yesterday" on the tiles

From WL4, a change line only where the source refreshes at that cadence (filings and GLEIF daily, news continuous, the snapshot per
capture); macro sources show "since the last release" with its date, never a fake daily change.

#### 4.3.6 WL6: GLEIF, sectors and IMF revisions

From WL4's diffs, as cards on **What changed**: GLEIF new entities and parent changes in covered groups; us-equities `SIC` changes and
index joins and leaves; the economies the IMF revised between the two latest vintages (growth, inflation, debt) with each revision's
size, internal only.

#### 4.3.7 WL7: fund holdings over quarters

**Decided:** keep each quarter's N-PORT holdings as a table version or a dated partition (`REPORT_DATE`), about 450 MB a quarter, in the
data folder ([WORLD_DATA_GUIDE.md, funds](../guides/WORLD_DATA_GUIDE.md#funds)). A computed answer per company: the funds that **bought**,
**sold**, **entered** or **exited** between two quarters, with shares and value; per fund, its largest changes.

#### 4.3.8 WL8: BI beyond economies

Datasets and models for US companies (financial facts by year), funds (holdings by fund and issuer) and GLEIF (entities by country and
parent), added to the lens's BI lists.

#### 4.3.9 WL9: news relevance

A topic per covered company or economy generated from the coverage list (WL10) and the us-equities and GLEIF names (search terms from the
legal name and ticker); a **News on my companies** card. Google News stays internal only.

#### 4.3.10 WL10: a coverage list

A person's list of companies, economies and LEI groups (a workspace-scoped setting), filtering the desk's filings, news and changes. It
never widens access.

#### 4.3.11 WL11: freshness and a refresh schedule

A **Freshness** card listing each source, its last refresh (the scripts' `status`), cadence and licence; the scripts run on a schedule on
the server, one job per pack (never one combined script), each run recorded. Schedules: [WORLD_DATA_GUIDE.md section 19.5](../guides/WORLD_DATA_GUIDE.md#195-run-it-every-day).

#### 4.3.12 WL12: an external-showing switch

A site setting (proposed `world.external: true`) that hides every document and field whose source is `internal-only: true` in the pack's
README front matter (IMF forecasts and fiscal paths, Yahoo quotes and prices, Google News), shows a banner, refuses the hidden commands
with their reason, and lets the tiles fall back to public figures. The documented way today is a rebuild without them
(`world_economy.py refresh --no-imf`). **Decided:** build the switch; the legal decision still comes first. **Tests:** with the switch no
IMF, Yahoo or Google field reaches any answer; the tiles still paint.

### 4.4 Mock-ups and build checklist

The mock-ups follow [the mock-up rules](#mock-ups).

| Mock-up | Chosen |
|---|---|
| [World landings](#441-the-world-landings-world-landinghtml) (A World desk, B Explorer, C World map) | all three: A the default, B and C behind the landing switch |

#### 4.4.1 The World landings (`world-landing.html`)

![The World landing mock-ups: A World desk, B Explorer, C World map](../lenses/mockups/world/world-landing.png)

[Open the mock-up](../lenses/mockups/world/world-landing.html). **Chosen:** all three, A the default. **Code:**
`world_landing.html`,
`drishti_world-landing.js`,
`drishti_world-landing.css`,
[`world.yaml`](../../config/lenses/external_data/world.yaml). Figures illustrative. The mock-up's warning (*IMF figures and Yahoo prices are for
internal demonstrations only*) is a decision, not a panel: shown inside the bank; an external showing needs a decision and WL12.

**Interactions.** Every tile opens its command (`ECG ECG-WLD`, `QUOTE` by change, `EDGAR 8-K`, `FUND` by net assets); every economy,
topic, fund and region tile is a link; Group by and Measure (C) redraw in place. **States:** `…`; `Not available: <reason>` per panel;
"Nothing yet: type a command above". **Phone** (600 px and below): one column; command line, tiles and first card in full, other tables
at a glance, the rest under *More on this page*.

| # | Panel (option) | Contents on the mock-up | Data, API or contract | Gap row | Status |
|---|---|---|---|---|---|
| W4 | Tile: S&P 500 (A) | **5,842** +0.6% | an index level | WL1 | **Not built**: *Quotes up · down* stands in |
| W5 | Tile: USD / CAD (A) | **1.3874** −0.2% | an FX rate | WL1 | **Not built**: *Biggest mover* stands in |
| W7 | Tile: Elections in the next 90 days (A) | **4** | a date window per economy | WL3 | **Not built**: *Funds and ETFs* stands in |
| W11 | Big command line and chips (B) | `ECON USA`, `ECG G7`, `REGE`, `USEQ`, `SIC`, `IDX`, `LEIG`, `FUND`, `TOPIC`, `DATAMAP` | `home.chips` | WL2 | **Partly built**: the demo's ids; no G7 group to chip |
| W14 | Group by and Measure (C) | region · G7 · G20 · emerging markets; growth · inflation · debt to GDP | `ECG`; `ECON` GDP-weighted | WL2 | **Partly built**: G7, G20 member lists in the script; income groups for emerging markets |
| W18 | Card: What changed (C) | revised forecasts, new filings, sector changes, new entities, parent changes | the sources' latest dates | WL4, WL6 | **Partly built**: each source's latest; the counts need the change feed |

**Gaps: on the mock-up, not in the product.** (1) The S&P 500 and USD/CAD tiles (W4, W5; WL1). (2) Elections in the next 90 days (W7;
WL3). (3) G7, G20 and emerging markets as groups, and the `ECG G7` chip (W11, W14; WL2). (4) What changed, counted (W18; WL4, WL6).

### 4.5 Next to the other lenses

| Lens | Shared with World | Hidden in World | When a World user switches |
|---|---|---|---|
| Trading | nothing | trades and books | World is a trader's side window |
| Market | nothing loaded; WL1 reuses the parser of the official FX and rates captured for market_data | the bank's market data | when a public rate differs from the bank's mark |

**Embedding.** An entity page (`ECON CAN`, `LEIG …`) can be shown on an intranet page by the client renderer, with the optional sign-in
window ([INTEGRATION_GUIDE.md section 1.4.2](../guides/INTEGRATION_GUIDE.md#142-a-page-without-a-backend-the-sign-in-window));
the World landings are not Sutras and cannot be embedded until a "home" Sutra kind exists. Internal-only data stays internal on any host.

## Mock-up index and build checklists

The mock-up pages stay under `docs/lenses/mockups/<name>/`; each entry below is that folder's note.

### Modules (the i9f module model): switcher, Admin → Modules, the Shell's first run

Mock-ups in [`mockups/modules/`](../lenses/mockups/modules/index.html); the owner's picks of 2026-12-06 are the three files copied there (the other variants stay in the
bench scratch). **Chosen:** set 1 A (dropdown by family, cards for My modules) with C's Ctrl+K type-to-filter; set 2 A (four tabs) with B's per-module drawer
and C's per-node strip; set 3 A (guided setup, with the grant step) with C's checklist on the empty Home; starter sets later. The parts are drawn by
Drishti Elements' `drishti-modules` library (the console holds a copy of its 3.7.0 bundle, `static/js/drishti_modules.js`, until the pin moves).

| Mock-up | Chosen |
|---|---|
| [1 Switcher and My modules](../lenses/mockups/modules/1-switcher/a-dropdown.html) | A + C's Ctrl+K |
| [2 Admin → Modules](../lenses/mockups/modules/2-admin-modules/a-tabs.html) | A + B's drawer + C's node strip |
| [3 The Shell's first run](../lenses/mockups/modules/3-shell-first-run/a-guided-setup.html) | A + C's checklist |

#### Modules 1: the switcher and My modules (`1-switcher/a-dropdown.html`)

| # | Panel | Reads | State |
|---|---|---|---|
| S7 | The old lens links in Views and on Home fold into the switcher | none | partly built: the switcher lists the same lenses; the links stay until the page walk is updated |
| M2 | The switch on a card | the activation policy (MM11) | not built: the switches are off with *Not available on this server yet (MM11)* |
| M4 | `MODULE`, `MODULE <id>`, `MODULE <id> COMMANDS` on the command line; the *Activate and open* mark | `POST /api/v1/modules/word` | built; `ON`/`OFF` say they are not available (MM11) and call nothing |

#### Modules 2: Admin → Modules (`2-admin-modules/a-tabs.html`)

| # | Panel | Reads | State |
|---|---|---|---|
| A6 | Available: add | the module folders (MM05, MM06) | not built: *Not available on this server yet*, the endpoint named; drawn from the documented shape when the server answers |
| A7 | Access: modules × roles, the policy column | entitlement and policy (MM10, MM11) | partly built: the same adapter and the documented shape; no server yet |
| A9 | The *staged / leaving / waiting* chips and the remove drain | cluster rollout (MM06, MM07) | partly built: states the digest has today; the drain waits for MM06 |
| A10 | The host-library check under Installed | MM09 | partly built: shown as problems the server reports; no separate panel |
| A11 | Add under an open tab, remove | MM06 | not built |

#### Modules 3: the Shell's first run (`3-shell-first-run/a-guided-setup.html`)

| # | Panel | Reads | State |
|---|---|---|---|
| F2 | The checklist on the empty Home (Place, Add, Grant, Check) | the same, and the adapter | built; the steps whose server side is not built are marked and are not links |
| F4 | Add and Grant as one table, the right panel previewing a role's view | MM05, MM06, MM10 | not built: said as not available, endpoints named |
| F6 | The user after a grant: My modules with Activate and open | MM10, MM11 | partly built: My modules shows what is entitled; Activate waits for MM11 |
| F7 | Starter sets | — | later (owner pick) |
| F8 | `drishti.shell` replacing `drishti.kernel`; capability `shell` renamed `host_app` | the distribution files | not built here (the distribution lane) |

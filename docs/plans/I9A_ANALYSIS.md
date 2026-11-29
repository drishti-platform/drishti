<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# i9a analysis: risk on the engines (the one up-front pass)

2026-11-29 10:3x. Read-only pass, no build, no test, no server. Sources read: Drishti `i8/develop` ef4a02f82a (worktree `i8-fix9`),
Drishti Risk `r2/speed-host` 1623ffd, drishti-engine `r2/speed-host` a7fc6db, `R2_CUT_PLAN.md`, `ENGINES_IN_DRISHTI.md`, `I9_SPLIT.md`.
Paths: `BS` = `modules/banking/java/banking-service/src/main/java/com/ash/drishti/banking`, `JS` = `drishti-console/plugins/banking/static/js`,
`IT` = `testing/drishti-modules-it/src/test/java/com/ash/drishti/it`, `RISK` = drishti-risk `java/`.

**How the facts were taken.** Routes, refusals and switch readers: read in the Java. Answer keys per path: a scan of the `put("key")`
literals in each method (so keys added by a helper or copied from another map can be missing from a list); the consumer inventory
(section 2) and the health inventory (section 5) were swept by two Sonnet readers and are quoted, not re-read line by line. Every key
list here is therefore the *starting* golden for the shape tests of section 6, which record the real answers of i7n; where the two
disagree, the recorded answer wins.

## 0. Findings that change the plan

1. **The refusal count is not 29 = 18 + 11.** At ef4a02f82a there are **29 VaR sites** that end "path=in-tree" (VarController 9,
   VarEnginePath 17, VarRegulatoryController 1, VarCaptures 2) and **10 exposure sites** (ExposureController 1, ExposureEnginePath 9);
   SIMM has none. They fall into 14 VaR causes and 6 exposure causes (section 3). Close by cause, count by site.
2. **Most VaR refusals have one root:** the engine's `scope-*` outputs (`scope-var`, `scope-path`, `scope-contributions`,
   `scope-backtest`, `scope-pcomponents`, `scope-pmatrix`, `what-if`) take no lens parameters; only `node-var-horizon` does. Adding the
   five lens parameters to the scope outputs closes 9 of the 29 sites.
3. **The key loss is in the host, not the engine.** `VarEnginePath.headline` builds a map of 18 keys; in-tree `VarViews.headline` builds
   about 45. Every missing key except `k`, `esCount`, `scenarios`, `backtest` is a *word* the host already knows (resolver, settings,
   limits, lake provenance). Internal readers already patch this one at a time (`VarFigures.engineHeadline` adds `canonical`,
   `businessDate`, `confidence`, `esConfidence`; `VarResultEngine` computes the in-tree head first and overlays figures: two
   computations). i9a needs **one shaper** that returns the i7n key set on the engine path, and the per-reader patches deleted.
4. **The explorer page throws on the engine headline as it is:** `drishti_var-explorer.js` `renderHeadline` reads
   `d.provenance.scenarioSet` and `d.provenance.vectors.split` unguarded, and `d.k`, `d.esCount`, `d.label`, `d.businessDate` unguarded.
   This is the i8 break. No page change is wanted: the answer must carry the keys.
5. **Synthetic demo history:** refused because the engine reads only the published official kind and the synthetic records are never
   published. Recommended: publish them to a *separate* kind bound to the engine's `var-history` input only when
   `drishti.regulatory.synthetic-history` is true (section 3.3). The owner must decide (D1).
6. **OpenBLAS:** the server already carries bytedeco OpenBLAS (`compute/drishti-compute`, root pom) and the engine JAR bundles its own;
   a JNI library loads once per JVM, so two copies in two class loaders cannot both bind. Recommended: the host provides `org.bytedeco.`
   as a platform package and the engine JAR stops bundling it (section 3.4). Needs a drishti-engine change (`Platform.PREFIXES`) and SPEC.
7. **Exposure access:** 4 of the 10 exposure sites refuse because a role's exposure access *levels* are applied in-tree only. This is
   the same question as owner decision 3 of the i8 gate (the engine limits by rows). It needs the owner's word before CCR flips (D2).

## 1. Route inventory

Switches: `drishti.module.banking.var.route` (`VarEnginePath.engine(path)`), `...var.consumers.route` (`VarEnginePath.consumers()`),
`...exposure.route`, `...simm.route`; all `in-tree` as shipped; `path=engine|in-tree` on a request overrides for that call.

### 1.1 VaR routes with an engine branch (`BS/var/VarController.java`, `VarRegulatoryController.java`; base `/api/v1/risk/var`)

| Route (method) | Parameters that change the answer | Engine outputs asked | Engine answers today | Keys in-tree only | Keys engine only |
|---|---|---|---|---|---|
| `GET /scope` (`headline`) | scope, ccy, window, confidence, es-confidence, horizon, method, esConfidence, set, asOf, parametric, matured, exact | `node-var`, `scope-var`, `scope-contributions`, `scope-index`, `node-var-horizon`, `node-pvar`, `scope-scenarios` | node or row-set scope on the offered lens, any window; lens or override **for a node only**; no matured | `intraday canonical kind label businessDate asOfNotice k esCount scenarios confidence esConfidence horizon method set lens stressAverage empty terms basket limitBasis limitComparable limitStatus limitNear limitNote backtest ancestors provenance` (+ `banner excludes matured` when present) | `asOf window path` |
| `GET /scopes/{scope}` (`headlinePath`) | scope, ccy, lens, asOf, parametric | none: **always in-tree, no engine branch** | no | n/a | n/a |
| `GET /scope/path` (`path`) | scope, page, size, ccy, lens, asOf, parametric, matured, exact | `scope-path`, `scope-scenarios`, `scope-var`, `node-pvar` | node or one trade, offered lens, no matured | `matured computeMs`; `rows[].windowFrom` (10-day) | `path` (`varExact esExact` on exact) |
| `GET /scope/history` (`history`) | scope, ccy, lens, asOf | `scope-backtest`, `official-history`, `official-backtest`, `scope-scenarios` | offered lens; official mode only USD | `stressAverage` | `path` |
| `GET /scope/contributions` (`contributions`) | scope, by, scenario, ccy, lens, asOf, parametric, matrix, exact, Accept (Arrow) | `scope-contributions`, `node-pvar-components`, `scope-pcomponents`, `scope-pmatrix` | `by` absent, `child` or `node`; no lens; no scenario; ad-hoc positions up to max-parts | `attribute masked lens scenario scenarioPnl scenarioRank computeMs`; `rows[].scenarioPnl`; page also reads `rows[].{direction quantity trades pnl partial}`, `note`, `mode` | `path` |
| `GET /tree` (`tree`) | hierarchy, ccy, lens, asOf, parametric, matured, within, exact | `node-var`, `node-var-horizon`, `node-pvar`, `scope-nodes`, `scope-limits` | every hierarchy, lens yes; no matured, no `within` | `within withinLabel withinKind maturedSwitch asOfNotice limitsNoPositions`; `nodes[].matured` | `path` |
| `POST /what-if` (`whatIf`) | body scope, items (copyOf, factor, pnl), ccy, asOf, exact | `what-if`, `scope-var` | USD only | `note` | `path` |
| `POST /captures`, `GET /compare` (`VarCaptures`) | scope, lens, a, b, path | figures through the engine path | offered lens only | (same record; to be recorded) | |
| `GET /backtesting` (`VarRegulatoryController.backtest`) | scope, format, asOf | `backtest`, `backtest-days` | published records only; refuses synthetic, a missing `BACKTEST_VAR`, a store/engine mismatch | none found (shared `VarBacktesting.answer`) | `path` |
| `GET /statistics` (`statistics`) | scope, period, measure | `official-statistics` | published records only; same refusals | to be recorded | |

### 1.2 VaR routes and readers with no engine branch (in-tree only today)

| Route or reader | Class | Reads | i9a |
|---|---|---|---|
| `GET /scope/matured`, `/scope/currencies`, `/currencies`, `/hints`, `/status`, `/official` (GET, POST), `/reload`, `/intraday/streams*`, `/baskets*`, `/admin/baskets`, `/captures*` (read) | `VarController` | `VarService`, `VarViews`, stores | `/scope/currencies` and `/official` POST need engine figures; the rest are words or stores and stay |
| `POST /official`, `/official/synthetic-history` | `VarOfficial`, `VarSyntheticHistory` | `svc.scoped`, `VarBook` (11 uses), headline `provenance`, `diversification` | **F2: official capture to the engine** |
| `GET /matrix` | `VarMatrixController`, `VarMatrix` | `svc.scoped` x3, `VarBook` | engine figures (already 4 engine reads); record first |
| `GET /stress-window*` | `VarStressWindowController` | official store | engine has `stress-window`; not wired |
| `GET /playground*`, `/basket/sheet*`, `/system-baskets*`, `/explain.xlsx`, `/shards*`, `/partial(s)` | their controllers | `VarBook`, `svc.scoped` | playground and explain: F2; shards: kept (cluster), outside step 10 |
| `POST /api/v1/risk/mr/{headline,detail,history,what-if}`, `GET /versions`, `/sensitivities` | `MrCubeController`, `MrCubeExtras` | `VarBook` | **F2: MR cube** |
| BI pivot | `VarPivotProvider`, `VarPivotLens`, `VarPivotCodes` | `svc.scoped`, `VarBook` (21 uses) | **F2: pivot** |
| Flight | `VarFlightForm` | `svc.scoped`, `views` | **F2: Flight** |
| Explain | `VarExplain` (18 `VarBook` uses), `VarNumberExplainer`, `VarWhyPanels`, `VarExplainController` | headline map keys `provenance businessDate canonical label set k kind` | **F2: explain** (engine capability `explain` exists) |
| Role Homes | `VarHomeMeasures`, `VarHomeBacktest` | headline `var es limitUse`; tree `nodes[].{level id var limit}`; history `rows[].{date pnl var exception}` | on `consumers.route`; green in `HomesSideBySideTest` |
| Entity pages, VRES | `VarFigures`, `VarResultEngine`, `VarEngineParts`, `VarReports` | patched headline (finding 3) | on `consumers.route`; patches to delete |

### 1.3 Exposure (`BS/exposure/ExposureController.java`, `ExposurePreDealController.java`; base `/api/v1/risk/exposure`)

| Route (method) | Parameters | Engine outputs | Engine answers today | Keys in-tree only (scan) |
|---|---|---|---|---|
| `GET /scope`, `/scopes/{scope}` (`scope`, `scopePath`) | scope, q, collateral, run, strict, asOf | `exposure-summary`, `exposure-profile`, `netting-set-collateral` | the date's run only | `canonical kind label runId paths calibration confidence alpha horizonYears mporDays collateralModel byNettingSet flags provenance` (engine adds `trades`, `<figure>Exact`, `path`) |
| `GET /scope/profile` (`profile`) | scope, q, collateral, run, dates, format | `exposure-profile` | primary dates, JSON only | `canonical runId confidence flags`; CSV and JSON Lines files; `dates=all` |
| `GET /scope/distribution` | scope, date, bins, q, collateral, bands | `exposure-distribution`, `exposure-histogram`, `exposure-fan` | yes | none found |
| `GET /scope/contributions` | scope, by, figure, date, q, collateral, alone, profile | `exposure-contributions` | by netting-set, legal-entity, asset, none; no `alone`, no `profile` | `rows[].{nettingSet counterparty partial epe peakEe peakPfe pfeContribution}` |
| `GET /tree` | q, asOf | `exposure-tree`, `exposure-tree-ee`, `counterparty-summary` | yes, for a viewer with no access levels | shape is the in-tree `TreeShape`; record |
| `POST /what-if` | body, asOf | `exposure-what-if`, `-profile` | methods paths and addon; no Arrow candidate paths | none (engine adds `items engine path`) |
| `POST /predeal` | body, asOf | `pre-deal`, `pre-deal-buckets`, or the in-tree check over the engine what-if | LIKE a template: engine; proxy or supplied MtM: host check over engine what-if | exact path lacks `reason method saCcr flags engine checkId scope label runId confidence audited`, `limit.{headroom* near breachText nearText}` |
| `POST /captures`, `GET /compare` | scope, path | overlay of engine figures | yes, no access levels | record |
| `GET /official`, `POST /official`, `/status`, `/retention`, `/reload`, `/captures*` reads | | none | in-tree (`ExposureOfficial`: engine has `exposure-official`, not wired to the route) | n/a |

### 1.4 SIMM (`BS/simm/SimmController.java`)

| Route | Parameters | Engine | Key diff (scan) |
|---|---|---|---|
| `GET /api/v1/risk/simm` | nettingSet, scope, version, concentration, hvr, override, asOf | `simm`, `simm-total`, `simm-product`, `simm-version` | same keys + `path`; `PROVENANCE` differs inside (`Choices Inputs Engine`) |
| `/simm/netting-sets`, `/explain`, `/against`, `/versions` | as coded | `simm-*`, `simm-versions` | record |
| `/simm/playground`, `/playground.xlsx`, `/playground/template`, `/playground/recipes*` | | **none: in-tree only** (`SimmPlaygroundBook`, 891 lines) | engine capability `workbook` exists; not wired |

Carry-in: on `simm.route=engine` with no engine JAR, the route refuses DRS-1002 (missing input) before naming the missing engine.

## 2. Consumer inventory (what reads the answers, and which keys)

The console routes (`drishti-console/plugins/banking/routes/*.py`) pass answers through unchanged (only `smat_routes.py` reshapes the
matrix for CSV and JSON Lines); templates read no keys. So the readers are the page scripts, the server-side readers, the tools and tests.

### 2.1 VaR headline (`/risk/var/scope`): key by reader

| Key | Readers | Guarded |
|---|---|---|
| `var`, `es` | `JS/drishti_var-explorer.js` tiles; `VarHomeMeasures`; `tools/varcli.py`; `tools/doctor.py`; `tools/sweep/command_sweep.py`; `tools/drillkit/container_smoke.py`; `tools/pvgen/check.py`; `tools/bench/var_bench.py`; facts `var-versus-peak-pfe`; `PackagedVarGoldenTest`; `test_mr_cube_browser.py`; `test_var_page_scope_browser.py`; `test_release_from_other_folder.py` | engine has them |
| `businessDate` | explorer date and CSV header; `drishti_var-basket.js`; `VarBasketController`; `VarNumberExplainer`; `VarCapacityFigures`; varcli; var_bench | **no** |
| `k`, `esCount` | explorer legends ("nth worst") and tiles; varcli; `VarNumberExplainer` | **no** |
| `label`, `canonical`, `kind` | explorer title, breadcrumb, scope tree, notices; basket `mirror`; `VarNumberExplainer`; varcli; `test_play.py` | **no** |
| `provenance.{scenarioSet vectors computeMs cache trades notices unknown positions hidden fx warnings}` | explorer (`scenarioSet`, `vectors.split` unguarded); varcli; `VarOfficial` (cast to a map, no null check); `VarNumberExplainer`; var_bench, net_soak | **no** |
| `lens.{method horizon set scenarios windows label confidence esConfidence stressSet}`, `set` | explorer method strip, lens picker, `data-lens`; `VarNumberExplainer` (`set`); varcli; `test_var_lens_browser.py`; `RiskSideBySideTest` | `d.lens \|\| {}` |
| `confidence`, `esConfidence`, `scenarios`, `currency` | explorer; varcli; basket; fact `var-versus-peak-pfe` (`confidence`) | no |
| `sumStandalone`, `diversification`, `children`, `childKind` | explorer tiles 2 and 3 (`=== null` only: an absent key shows NaN); varcli; `VarOfficial` (`diversification`) | engine has them for nodes only |
| `limit`, `limitUse`, `limitComparable`, `limitNote`, `limitStatus` | explorer tile 4; `VarHomeMeasures` (`limitUse`); varcli | partly |
| `backtest.{applicable days exceptions light kupiecPValue christoffersenPValue}` | explorer tile 5; varcli; `VarReportSignoff` | `d.backtest \|\| {}` |
| `ancestors`, `node`, `basket`, `empty`, `asOfNotice`, `banner`, `excludes`, `intraday`, `stressAverage`, `matured`, `override`, `parametric` | explorer; `drishti_var-parametric.js`; varcli; pvgen (`intraday.updates`) | mostly guarded |

### 2.2 Other VaR answers

| Answer | Reader | Keys read |
|---|---|---|
| `/scope/path` | explorer; varcli; Arrow tests | `series dates scenarioDates page pageSize total rows[].{rank date pnl from fromScope fromPnl windowFrom index} histogram.{edges counts} worst k esCount es lens parametric.{curve gap gapPct} matured` |
| `/scope/contributions` | explorer; varcli; facts `desk-that-lowers-var` (`by=desk`: refused on the engine today); `tools/docs/shots/var.py` (`by=trade`: refused); `test_var_parts_shown_browser.py` | `rows[].{key scope label kind direction quantity trades pnl partial standaloneVar componentVar incrementalVar componentEs pct parametric pComponentVar rho}`, `total shown truncated note by mode sumStandalone sumComponent scenarioRank scenarioPnl diversification parametric var` |
| `/scope/history` | explorer; varcli; `VarHomeMeasures`; `VarHomeBacktest` (`home_backtest`: `DATE PNL VAR`) | `rows[].{date var es pnl exception} backtest mode note currency` |
| `/tree` | explorer; facts `book-over-limit-desk-within`, `desk-that-lowers-var`; `VarHomeMeasures` (`home_desk_limits`); `test_home_facts.py`; `test_var_page_scope_browser.py` (**`?within=`: refused on the engine today**); `PackagedVarGoldenTest` | `nodes[].{id scope name level parent depth var es limit limitUse limitStatus limitComparable trades hidden expandable} hierarchies title withinLabel portfolios businessDate` |
| `/what-if` | `drishti_var-basket.js`; varcli | `items before after change confidence esConfidence note` |
| `/captures`, `/compare` | explorer | `id confidence capturedAt memberCount`; `businessDate label scenarioSet method lens horizon dataVersion components es basketNotice`; `a b varChange esChange membersAdded membersRemoved rows[]` |
| `/backtesting` | `drishti_var-backtesting.js`; `test_var_regulatory_browser.py` | `node name level asOf confidence counts days exceptions zone actualZone hypotheticalZone multiplier applicable note reason tests rows parts drivers configuration synthetic untested expected` |
| `/statistics`, `/reports*` | `drishti_var-reports.js` | `node measure period from to fiscalYearEnd synthetic previewNote missing`; `reports[].{report currentPeriod}` |
| `/matrix` | `drishti_scenario-matrix.js`; `smat_routes.py` (CSV, JSON Lines) | `scope id kind by labels currency dates[].{date source gap var es k esCount basePv tail total} rows scenarioSet dataVersion` |
| `/playground` | `drishti_var-playground.js`; `test_play.py` | `canonical label kind businessDate currency lens figures.{var es k} checks positions scenarios parametric.steps` |
| `/status`, `/currencies`, `/scope/currencies`, `/stress-window*`, `/basket/sheet`, `/system-baskets*`, `/hints` | explorer, basket, stress-window pages | words and stores; unchanged by the flip, recorded once |

### 2.3 Exposure and SIMM

| Answer | Reader | Keys read |
|---|---|---|
| exposure `/scope` | `JS/drishti_exposure-explorer.js`, `drishti_exposure-predeal.js`; `tools/expcli.py`; `ExposureHomeMeasures` (`peakPfe`); fact `collateral-raises-exposure` (`collateral.atPeak.{ee eeUncoll tenor} netMtm heldToday`); `tools/ccr/whatif_api_parity.py` (`byNettingSet`) | `canonical label kind businessDate peakPfe peakPfeTenor peakPfeDate peakPfe99 epe eepe peakEe ce eadImm confidence profile[].{tenor date ee ene eee pfe pfe99 eeUncoll} limit.{id limit use status measure} provenance runId paths collateral byNettingSet flags collateralModel horizonYears mporDays trades` |
| exposure `/tree` | explorer, pre-deal page; expcli; `ExposureHomeMeasures` (`home_exposure`: `CPTY EXPOSURE LIMIT CHANGE`); facts | `bankNode legalEntities groups[].children[].{id label scope peakPfe peakPfeTenor epe limit noPaths children}` |
| exposure `/scope/contributions`, `/distribution`, `/captures`, `/compare`, `/official`, `/scope/profile?format=` | explorer; expcli | rows `key label value pct incremental ee epe pfe pfeContribution peakPfeAlone nettingSet assetClass product desk notional maturity mtm`; `bands quantiles`; the profile files |
| `/predeal` | pre-deal page; expcli; `ExposurePreDealExplainer` (`businessDate runId limit.id`) | `decision reasons businessDate runId checkId method.{id name text exact} nettingSet.{id how} limit.{id measure limit before after buckets use} saCcr exposure.{alpha eepe ead} template formula` |
| SIMM | `JS/drishti_simm.js`; `tools/simmcli.py`; `test_simm.py` | the UPPER_SNAKE record keys of 1.4, `label notRegulatory`; list `rows[].{nettingSet counterparty imCollect imPost version status theirCall} sumCollect sumPost computed date defaultVersion notice`; against `rows[].{direction drishti theirs difference status byRiskClass} note` |

Harnesses that start servers or fake the routes (each new rule must update them in the same commit): `drishti-console/tests/var_stack.py`,
`engine_fakes.py`, `engine_standin.py`, `page_walk.py`, `test_api_sweep_browser.py`, `test_command_sweep_browser.py`,
`test_page_walk_browser.py`, `test_role_home*.py`, `test_snapshots_var_browser.py`, `test_snapshots_home_browser.py`,
`tools/drillkit/container_smoke.py` + `container_smoke.json`, `tools/doctor.py`, `tools/docs/shots/*.py`, `IT/PackagedServer.java`.

## 3. The refusals, and what closes each

"Engine" = a change in drishti-risk (descriptor + code); "API" = a change in drishti-engine; "Host" = Drishti banking module only.

### 3.1 VaR: 29 sites, 14 causes

| # | Cause | Sites | Closed by |
|---|---|---|---|
| V1 | A lens (horizon, 10-day method, stress set, offered confidence) on anything but a whole node | `VarEnginePath` 307; `VarController` 329, 381, 406; `VarCaptures` 85, 244 | **Engine:** params `stressed horizon ten-day-method lens-confidence lens-es-confidence` on `scope-var`, `scope-path`, `scope-contributions`, `scope-backtest`, `scope-pcomponents`, `scope-pmatrix`; `scope-path` returns `WINDOW_FROM` for 10-day sums. **Host:** pass them; `stressAverage` in the history |
| V2 | An override (confidence outside the lists, es-confidence) for a scope that is not a node | `VarEnginePath` 236 | Engine: same params on `scope-var` (V1) |
| V3 | Matured items (headline, path, tree) | `VarController` 175, 329, 576 | **Engine:** the rows the position rules leave out for maturity kept in the image with a flag; param `matured: true` on `node-var`, `scope-var`, `scope-path` (to confirm in the lane by reading `MarketRows`: whether those rows are dropped at load). Host: `maturedSwitch`, `matured` block |
| V4 | `within`: a basket's own tree | `VarController` 576 | **Engine:** `node-var` (and `-horizon`, `node-pvar`) with param `rows` (the nodes' members cut to a row set). Host resolves the basket. Read by `test_var_page_scope_browser.py` |
| V5 | Parts other than child nodes: `by=position`, `trade`, `desk`, `book`, an attribute; trade parts of a position | `VarController` 406; `VarEnginePath` 372, 1140 | **Host:** parts built from the engine's `scope-index` / `scope-positions` columns instead of `VarBook` (`VarViews.partsOf`); `VarEngineParts` already does by-trade and by-position for the entity pages: make it the one parts builder. **Engine:** `scope-positions` must carry the attribute columns the pages group by (to list in the lane) |
| V6 | A scenario on contributions (`scenario=`): each part's P&L on one scenario and its rank | `VarController` 406 | **Engine:** param `scenario` (index or date) on `scope-contributions`, columns `SCENARIO_PNL`; `SCENARIO_RANK` from `scope-path` `ORDER` |
| V7 | More positions than max-parts | `VarEnginePath` 1153 | Host already cuts to the largest (`largestPositions`); **Engine:** `scope-contributions` param `top` with a REST row, so the host does not send thousands of part row sets |
| V8 | Parametric figures of a scope that is not a node; the matrix of a leaf node's positions | `VarController` 315; `VarEnginePath` 1637 | **Engine:** new output `scope-pvar` (the fit of a row set, as `node-pvar`); `scope-pmatrix` over position parts (it takes `parts`: host wiring) |
| V9 | Parametric with `horizon-rule` other than `lens` | `VarController` 205, 583 | **Engine:** option `pvar-horizon-rule` (`lens`, `sqrt-time`), bound from `drishti.var.parametric.horizon-rule` in `market-risk.yaml` |
| V10 | What-if in a currency other than USD | `VarEnginePath` 1309 | **Engine:** `currency` on `what-if` (the scope outputs have it) |
| V11 | Official records in a currency other than USD | `VarEnginePath` 735 | **Host:** publish every currency of `drishti.var.official.currencies`; **Engine:** `var-history` contract 1.7 column `CURRENCY`, selected by the `currency` param |
| V12 | Synthetic demo history | `VarEnginePath` 848, 961 | section 3.3 |
| V13 | Engine and host disagree on what exists: fewer official records than the store, another VaR than the store's, regulatory options differ, no `BACKTEST_VAR` on old records, no official record yet, a position or parametric component the engine does not have | `VarEnginePath` 765, 840, 871, 878, 1008, 1018, 1162; `VarController` 475; `VarRegulatoryController` 112 | **Host, by removing the second source of truth:** the engine's records are the answer (no cross-check against `VarOfficialStore` once the capture itself is the engine's, F2); `average-days`, `stress-weeks`, `fiscal-year-end` bound in `market-risk.yaml` from the same settings the module reads (one guard test: the two read one key); no record yet: the in-tree sentence, same status; records before contract 1.6: tested at the confidences they carry, the rest listed `untested` as in-tree does. These 9 sites disappear with step 10 and F2, not one by one |
| V14 | Keys (not a refusal; finding 3) | all routes | **Host:** one shaper (section 7, lane B) |

### 3.2 Exposure: 10 sites, 6 causes

| # | Cause | Sites | Closed by |
|---|---|---|---|
| X1 | A named run, `strict` | `ExposureEnginePath` 101 | **Engine:** param `run` on the scope outputs (the session holds the date's runs; today only the latest), `strict` as a flag in `exposure-flags`. Heap: a second run is a second set of path matrices (section 4) |
| X2 | Profile files (CSV, JSON Lines) and `dates=all` | `ExposureController` 127 | **Host:** the files are written from the same rows. **Engine:** `exposure-profile` param `dates: all` (look-back grid points) |
| X3 | Pre-deal by proxy or with a supplied MtM | `ExposureEnginePath` 218 | Already answered: `ExposurePreDealController` sends those to the host check over the engine's what-if. The refusal is unreachable from the route: delete it, keep a test |
| X4 | Contributions `alone` and `profile` | `ExposureEnginePath` 307 | **Engine:** `exposure-contributions` columns `EPE PEAK_EE PEAK_PFE` standalone per part and a per-part profile output (`exposure-contributions-profile`) |
| X5 | A role's exposure access levels (contributions, tree, captures, what-if) | `ExposureEnginePath` 312, 415, 901, 1268 | **Decision D2.** Either the levels become row rules the host hands the engine as visibility (the engine's model; figures from the rows the viewer may see), or the host computes for the whole and hides nodes by level as in-tree. The i8 gate chose the first for VaR |
| X6 | Parts by counterparty or by trade; Arrow candidate paths | `ExposureEnginePath` 332, 1285 | **Host:** the names and trade columns joined from the reference (`ExposureLoader.reference`); the Arrow body decoded to the `mtm` list |

### 3.3 The synthetic demo history (why the Homes and reports stayed in-tree)

Today: `VarSyntheticHistory.seed` writes about 259 records into `VarOfficialStore` marked `synthetic: true`, "never published";
`VarBacktesting`, `VarPeriodStats` and `VarReports` read the store and count `synthetic`; the engine reads only the published kind.

| Option | Engine | Host | Risk |
|---|---|---|---|
| **A (recommended): a separate published kind** `var-official-synthetic`, same contract, bound as a second kind of the `var-history` input only when `drishti.regulatory.synthetic-history` is true (`kinds: [ var-official, var-official-synthetic ]`) | contract `risk/var-official` 1.7: optional `SYNTHETIC` (bool); passed through `official-history`, `backtest-days`, counted in `backtest`, `official-statistics` | `VarSyntheticHistory` publishes; the binding line is generated from the setting; the production profile refuses the kind | a bank's official kind never holds a synthetic row; needs "an input bound to two kinds" checked in `InputBinder` (the engine file takes a list) |
| B: publish into the official kind with `SYNTHETIC` | same | simpler | synthetic rows in the official table: against the reason they were never published |
| C: the host passes the records as a parameter | new list param | large request, hashed into every stamp | against the row-set design; rejected |

### 3.4 OpenBLAS in the packaged server

Fact: `auto` falls back to Java in the packaged server: `NoClassDefFoundError` in `org.bytedeco.javacpp.tools` (the engine JAR leaves out
`Slf4jLogger`, and SLF4J is not visible to an engine's loader). The server's own `compute.linalg.NativeBlas` loads the same native library.

| Option | Change | Note |
|---|---|---|
| **A (recommended): the host provides it** | drishti-engine `Platform.PREFIXES` + `org.bytedeco.` (SPEC: a provided native library, version stated on `/engines/platform`); drishti-risk engine JARs exclude `org.bytedeco:*` | one copy per JVM, the only arrangement in which the server's BLAS and the engine's can both bind; the JAR shrinks; the kit must still run stand-alone (test scope keeps bytedeco) |
| B: the JAR keeps its copy, add `org.slf4j.` to the provided prefixes | drishti-engine one line | two copies of one JNI library in two loaders: the second `System.load` fails with "already loaded in another classloader" unless unpacked to two folders. Fragile |

Proof wanted either way: `RiskSideBySideTest` and `PackagedVarGoldenTest` with `auto` bound (guard: the engine card says OpenBLAS in the
packaged JAR, test fails on a fallback), figures equal to Java's bits, as BENCHMARK already requires for `GuardedBlas`.

## 4. CCR on the engine

Routes, keys and refusals: 1.3, 1.4, 2.3, 3.2. State: `ExposureSideBySideTest` (12 cases), `ExposureHomesSideBySideTest`, `SimmSideBySideTest`
green on the mapped tier (RUN A, RUN 4); the heap tier and `blas=java` variants were dropped at the i8 gate and never rerun.

| Risk | Fact (R2_CUT_PLAN, lane S3) | Needed in i9a |
|---|---|---|
| Cold open | first exposure ask of a date 5.0 s on 523 trades / 7,540 path rows (in-tree 0.09 s); the session reads every path row through the host | `config/engines/ccr.yaml` has **no triggers and no asks**: add `on: start` and `on: data-version` prepare asks (the tree, the bank scope, `counterparty-summary`) as `market-risk.yaml` has; kept image for the set matrices (in-tree: `ExposureHotFile`, float32, mapped) |
| First SIMM ask | 5.0 s (every sensitivity element read at first need) | a prepare ask for `simm-total` of every netting set; SIMM inputs in the kept image or read by grouped scan |
| SIMM heap | every sensitivity element and every risk factor on the heap per session; `simm-members` for the bank's scope is every record, boxed and hashed into the stamp | row sets for `simm-members` and `scope-members` (design step 10); measure the session's bytes at 10K trades; `limits.memory-mb: 768` is a guess |
| A book per viewer | `CcrSession.book` keyed by visibility signature: `snapshot.viewers: 8` means up to 8 books of one date | shared isolation needs the kit certificate (i9b microkernel); in i9a: state the bound (8 x book) and test it |
| 10K speed | never measured: the 100K VaR lake has no exposure inputs; local runs are capped at 10,000 trades | `ExposureSpeedCheckTest -Dspeed.ccr-lake` on a generated 10K lake (one heavy job); bar to be set by the owner (D3): proposed warm netting set p99 100 ms, tree 500 ms, first ask after prepare 1 s |
| Warm asks slower than in-tree | netting set p50 24 ms vs 9 to 13; SIMM total 26 ms vs 9 to 12; SIMM page = 3 asks | `EngineAnswer.shaped` for the default version; accept 2x at this size or fix before the flip (D3) |
| Staleness | a server load reaches the engine host at its poll (up to 10 s); `LoadService` does not call `Engines.inputsChanged` | one call from the load signal + `PreparedDateTest` gated (it was green only without `-Dspeed.gate`) |
| Second run in a session (X1) | one run per date held | a run asked by name doubles the matrices: lease and release, never two hot |

## 5. Health contract

| Contract | Where | Shape | Implementations | Surface |
|---|---|---|---|---|
| Connector SPI | `kernel/drishti-api` `SourcePlugin.health()` | `String`, default "UP"; prefix read as UP, DEGRADED, WAITING, DOWN (`SourceHealth`) | 24 of 26 plugins override | `/api/v1/admin/health`, `/admin/connectors/{n}/health`, Admin → Health |
| Module SPI | `kernel/drishti-kernel-api` `DrishtiModule.health()` | `Map<String,Object>`, default empty; no status | Genomics, the archetype | not aggregated; `ModuleHealth` (LOADED, OFF, REFUSED, LEAVING, NOT_PLACED) is the real status |
| Kernel lifecycle | `kernel/drishti-api` `Lifecycle.health()` | **`ComponentHealth(status, reasons, checkedAt)`**; UP, DEGRADED, SUSPENDED, DOWN; `worst`, roll-up | connectors, packs, modules through adapters (`ConnectorLifecycle`, `PackLifecycles`, `ModuleLifecycles`) | `/api/v1/admin/{modules,packs,connectors}/{name}/health`, `/admin/lifecycle`, `/actuator/health` `lifecycle`, gauges `drishti.lifecycle.health` |
| Engine API | drishti-engine `Engine.health()` (abstract), `stats()` | `Health(state, reasons, checkedAt)`; UP, DEGRADED, DOWN, SUSPENDED; corrected by the host against the lifecycle; polled by `HealthBoard` | market-risk, ccr, samples, `ChangesEngine` | `/api/v1/engines/{id}/health`, `/actuator/health` `engines`, `engineHost` |
| Packs | no method on a pack; `PackLifecycles.health(pack)` | lifecycle state, file problems, roll-up of required packs, connectors and engines | computed | as lifecycle |

The one shape exists already in two copies: `ComponentHealth` and the engine's `Health` are the same record with different field and
enum order (and a second `LifecycleState`). What is not there: connectors answer a string, modules a map, engines are not a
`Lifecycle.Type`, and a pack's health knows nothing of its data.

**Proposed one shape:** `Health { status: UP | DEGRADED | SUSPENDED | DOWN; reasons: [text]; checkedAt; checks: [ { name, status, reason } ] }`
as the single interface method `Health health()` on `SourcePlugin`, `DrishtiModule`, `Engine` and a new `PackHealth` computed by the kernel;
the type lives in drishti-tools (the one library the engine API and the kernel both already use), the engine API's `Health` and the
kernel's `ComponentHealth` become that type; `Lifecycle.Type` gains `ENGINE`. Cheap, no I/O, 50 ms bound, answered from a board
(SPEC 7.4's rule, applied to all four). **A pack's computed health** = its lifecycle state, then one check per fact the kernel already
holds: each `DataNeeds` binding resolved (`BindingResolver`: table present), each bound kind conforms to its contract
(`test_data_contracts` rules at run time), rows for the newest business date (the connector's `DatedSource` freshness), each
`uses.engines` engine serving and its prepared date ready, each required connector up.

**Recommendation: i9b, with the microkernel.** A typed unification touches about 50 to 60 files across three repositories (24 connector
overrides, the API surface tests of two repositories, SPEC, the TCK `Observability`, Admin → Health); `I9_MICROKERNEL_HARDENING` F12
(per-engine poll bound) rewrites the board in the same release; and i9a is already the largest of the three. i9a takes only what the
flip needs and is additive: (1) the `ccr` and `market-risk` prepared-date state as a reason in the engines' existing `Health`
("preparing 2026-09-30"), (2) the risk packs DEGRADED with the engine named when it is not serving (exists; one test), (3) the BLAS
binding as a reason line. No SPI changes in i9a.

## 6. Tests to write first (Sonnet; red where behaviour must change, green where it must not)

One recorder, then the tests read its files. Golden: packaged server, committed sample lake, 2026-09-30, 509 days, USD:
BANK VaR 167,372,692, ES 210,131,972; DESK:RATES VaR 74,633,680, ES 79,246,576.

| # | File / class | What | Red today |
|---|---|---|---|
| T0 | `IT/RouteShapes.java` (helper) + `testing/drishti-modules-it/src/test/resources/shapes/i7n/<family>/<case>.json` | the recorder: for every case of T1 to T3 the in-tree answer's key tree (names, types, null or not) and its figures, written once from the i8 packaged server on `in-tree` (= i7n behaviour); never edited by a code lane | n/a |
| T1 | `IT/VarRouteShapeTest.java` | per route x shape of 1.1 (about 60 cases: headline x {BANK, DESK:RATES, NODE, PORT, POS, TRD, expression, list} x {offered, window=250, confidence=0.975, es-confidence, 10d sqrt, 10d sum, stressed, EUR, parametric=false, matured}; path; history {replay, official, lens}; contributions x by {child, position, trade, desk, attribute} x {scenario, lens, matrix, Arrow}; tree {MGMT, LE, within, lens, matured}; what-if {USD, EUR, pnl}; backtesting {published, synthetic}; statistics x 4 measures; captures, compare): on `path=engine` the key tree equals the recorded one (additions allowed, listed) and the status is 200; goldens by name | every refused shape and every headline |
| T2 | `IT/ExposureRouteShapeTest.java` | 1.3 x {scope kinds, q, collateral none/current, run, dates=all, csv, jsonl, by x 5, alone, profile, what-if paths/addon/Arrow, pre-deal exact/proxy/mtm, a level-limited viewer} | X1 to X6 |
| T3 | `IT/SimmRouteShapeTest.java` | 1.4 x {netting set, scope, EXAMPLE, version, concentration off, hvr off, override, post}; engine missing names the engine first | the carry-in |
| T4 | `IT/RefusalsClosedTest.java` | one case per site of 3.1 and 3.2 (39), named by file and cause; asserts 200 and no "path=in-tree" in any body; plus a source guard: no `"path=in-tree)"` literal left in `BS` except the rollback sentence | all 39 |
| T5 | `IT/SyntheticHistoryOnEngineTest.java` | seed 259 days; on `consumers.route=engine`: `home_backtest`, `/backtesting`, `/statistics`, a report run answer as in-tree, `synthetic` counted; the official kind holds no synthetic row | yes |
| T6 | `drishti-console/tests/test_risk_key_contracts.py` + `drishti-console/tests/contracts/risk_keys.yaml` | the key-contract: `risk_keys.yaml` lists, per answer, the keys each reader reads (section 2, by file); the test (a) checks every listed key is present in the recorded shapes (T0 files), (b) scans each `JS/drishti_*.js`, `tools/varcli.py`, `expcli.py`, `simmcli.py`, facts yaml for answer-key reads not in the list (a new read must be declared) | green on in-tree; the guard for later |
| T7 | `drishti-console/tests/test_var_explorer_engine_browser.py`, `test_exposure_explorer_engine_browser.py`, `test_simm_engine_browser.py` | the three pages on a stack started with the routes on `engine`: no console error, tiles show the golden figures, each tab opens (path, contributions by position, history, tree within a basket, lens picker) | yes |
| T8 | `drishti-console/tests/test_role_home_engine.py` | the six role Homes' measures and the three tables with `consumers.route=engine` and the synthetic history seeded | yes |
| T9 | `IT/F2ReadersOnEngineTest.java` | BI pivot (`VarPivotProvider`), MR cube headline/detail/history, `VarFlightForm`, explain (`/api/v1/explain` kind var, `explain.xlsx`), official capture `POST /official`: answers equal the recorded in-tree ones; plus `BS` guard `NoVarBookOutsideEngineTest` (step 10: the allowed classes listed, the list only shrinks) | guard red until step 10 |
| T10 | `IT/OpenBlasBoundTest.java` | packaged server, `linear-algebra: auto`: the engine card says OpenBLAS; golden figures bit-equal to `java` | yes |
| T11 | `IT/CcrPreparedDateTest.java`, `ExposureSpeedCheckTest` gate rows | the first exposure and SIMM ask after start is from a prepared date; a load is seen within the bar; 10K bars (D3) | yes |
| T12 | `IT/BehaviourDiffTest.java` (+ `tools/drillkit/behaviour_diff.py` for the drill) | rule 5 of "How i9 is built": every route of section 1 on the release default against the recorded i7n shapes: key additions only, goldens equal | green before the flip; must stay green after |
| T13 | harness cases: `drishti-console/tests/var_stack.py` (a `route="engine"` argument), `engine_fakes.py` (fakes return the recorded shapes), `tools/drillkit/container_smoke.py` (`path` key tolerated), `tools/doctor.py`, `IT/PackagedServer.java` (`routes(...)`, synthetic kind) | the harness changes land with T1 to T8, before any code lane | n/a |

## 7. Lane plan

Model: Sonnet unless stated. Each lane: one build + one test run (hard cap two), `tools/drill.sh --gate` green, its targeted tests green,
goldens unchanged, docs and PDFs regenerated, impact scan (section 2 harness list) before editing. Files are disjoint across lanes
running at the same time; `VarEnginePath.java` (1,862 lines) is split first so that they can be.

| Order | Lane | Model | Files (disjoint) | Build | Exit |
|---|---|---|---|---|---|
| 0 | **T: tests first** (T0 to T8, T12, T13) | Sonnet | `IT/*ShapeTest`, `RouteShapes`, `shapes/i7n/**`, console tests + `contracts/risk_keys.yaml`, harness files | one packaged build of ef4a02f82a to record T0; the console tests run on fakes | the recorded shapes committed; T1 to T5, T7, T8 red for the listed reasons only; T6, T12 green |
| 0 | **S: split** `VarEnginePath` into `VarEngineAsk` (ask, rows, params), `VarEngineHeadline`, `VarEngineParts` (existing), `VarEngineHistory`, `VarEngineParametric`, `VarEngineWhatIf`; no behaviour change | Sonnet | `BS/var/VarEngine*.java` only | none of its own (compiled in lane B's build) | side by sides unchanged |
| 1 | **E1: engine lens + scope outputs** (V1, V2, V6, V7, V8, V9, V10; V3 after its read) | **Opus** | drishti-risk `risk-engine-market/**`, `market-risk.engine.yaml`, `tck/**` | drishti-risk only, `MarketRecordedIT` + new kit cases | recorded bits unchanged; new params proven against in-tree figures by raw bits in the kit |
| 1 | **B: the one headline shaper** (V14, finding 3): `VarEngineHeadline` returns the i7n key set (words from `ScopeResolver`, settings, limits, provenance; `k esCount scenarios` from `scope-path`; `backtest` from `scope-backtest`); delete the patches in `VarFigures`, `VarResultEngine`; same for path, contributions, tree, history keys | Sonnet (Opus only if `backtest` or provenance figures differ) | `BS/var/VarEngineHeadline.java`, `VarFigures.java`, `VarResultEngine.java`, `VarHomeMeasures.java` | one | T1 headline, path, tree, history key cases green on the offered lens; T7 explorer green; goldens |
| 1 | **C1: CCR prepare + keys** (section 4 rows 1, 2, 6; exposure and SIMM key diffs; X2, X3, X6) | Sonnet | `config/engines/ccr.yaml`, `BS/exposure/ExposureEnginePath.java`, `ExposureController.java`, `BS/simm/SimmEnginePath.java`, `LoadService` call | one (shared with B if timed) | T2, T3 host cases, T11 prepared date |
| 2 | **H: host wiring of E1** (V1 to V10 host side, V4, V5; `VarController` branches lose their refusals) | Sonnet | `BS/var/VarController.java`, `VarEngineParts.java`, `VarEngineHistory.java`, `VarCaptures.java` | one, on E1's JAR | T1 all, T4 VaR sites except V11 to V13 |
| 2 | **E2: engine CCR** (X1, X4, row sets for `simm-members`, kept image for the set matrices, SIMM heap) | **Opus** | drishti-risk `risk-engine-ccr/**`, `ccr.engine.yaml` | drishti-risk, `CcrRecordedIT` | bits unchanged; heap measured |
| 2 | **O: OpenBLAS** (3.4 A) | Sonnet; Opus only for a bit difference | drishti-engine `Platform.java`, SPEC, api-surface; drishti-risk poms; Drishti `packaging/dist` | one per repository | T10 |
| 3 | **F: F2 readers + official capture + synthetic kind + step 10** (V11, V12, V13; T5, T9) | Opus for `VarOfficial`/capture equality and pivot figures, Sonnet for Flight, explain wiring, the guard | `BS/var/VarPivot*.java`, `MrCubeExtras.java`, `VarFlightForm.java`, `VarExplain*.java`, `VarNumberExplainer.java`, `VarWhyPanels.java`, `VarOfficial*.java`, `VarSyntheticHistory.java`, `VarBacktesting.java`, `VarPeriodStats.java`, `VarReports.java`, pack `contracts/var-official*.yaml` | one | T5, T9, T4 complete, `NoVarBookOutsideEngineTest` list at its floor |
| 3 | **C2: CCR access + flip** (X5 after D2; `exposure.route`, `simm.route` to `engine`) | Sonnet | `BS/exposure/ExposureAccess.java`, `ExposureEnginePath.java` (after C1), `config/engines/exposure.yaml`, `simm.yaml`, docs | one, with the 10K speed check as the one heavy job | T2, T3, T4 exposure, T11 |
| 4 | **Flip + docs**: `var.route`, `var.consumers.route` to `engine`; ENGINES_IN_DRISHTI, CONFIGURATION, guides, release notes, PDFs; remove the refusals' sentences from the docs | Sonnet | `config/engines/var.yaml`, docs | none beyond the mini-drill | T12 green on the new default; mini-drill (gate + the browser files of T7, T8 and the existing var/exposure/simm/home browser tests) |

**Can start now, without a heavy build:** lane S (pure move), the console half of lane T (T6 scan and `risk_keys.yaml` from section 2,
T7/T8/T13 written against fakes), the `ccr.yaml` prepare asks and the engine descriptor edits of E1 (params and columns declared, kit
cases written), the OpenBLAS read (confirm the class-loader fact in `EngineJarLoader`), the V3 read (`MarketRows`: are matured rows
dropped at load). **Needs the one packaged build first:** T0 (the recording). It should be taken from the i8 release build already made
by the running drill, not a new one.

## 8. Decisions for the owner

| # | Question | Recommendation |
|---|---|---|
| D1 | Synthetic demo history on the engine | 3.3 option A: a separate published kind, bound only on demo servers |
| D2 | Exposure access levels on the engine path | as for VaR at the i8 gate: figures from the rows the viewer may see (levels become row rules); state it in the release notes |
| D3 | CCR bars at 10K trades and whether 2x in-tree on warm asks is accepted | section 4, row "10K speed" |
| D4 | OpenBLAS provided by the host (an engine API prefix + SPEC change) | 3.4 option A |
| D5 | Health contract | i9b with the microkernel; i9a only the three additive reasons of section 5 |
| D6 | Routes with no engine branch that stay in-tree in i9a: `/shards*`, `/partial(s)` (cluster), SIMM and VaR playgrounds' workbooks, `/basket/sheet` | keep in-tree in i9a, listed openly; step 10's guard names them |

## 9. Top risks

1. **Step 10 is larger than a "dependency removal":** 39 production classes name `VarBook`; `VarExplain` (18 uses), the pivot trio (21),
   `VarOfficial` (11) and `VarShards` (12) are the bulk. The cluster shard classes cannot go in i9a (D6). Lane F is the long pole.
2. **Recorded shapes are the contract;** if T0 is recorded from anything but the i8 `in-tree` answers, every later lane proves the
   wrong thing. Record once, review the files (Fable, at the design gate), freeze.
3. **Engine lens on row sets (E1) is numeric work** touching the stored aggregates' fast path; the bit-equality bar applies to 10-day
   overlapping sums and the stress set for every scope kind, not only nodes. One Opus lane, kit-proven before the host uses it.
4. **CCR has never run at 10K trades or on the heap tier since the gate pruned them;** the 5 s opens and the per-viewer books are known.
5. **Two sources of truth for official records** (V13) are closed only when the capture is the engine's; until lane F, 9 sites stay.

## 10. Owner decisions (2026-11-29)
All six as recommended: D1 A (separate `var-official-synthetic` kind, demo only); D2 access levels become row rules, as VaR (release
notes say so); D3 bars warm netting set p99 ≤ 100 ms, tree ≤ 500 ms, first ask after prepare ≤ 1 s, ≤ 2× in-tree on warm asks accepted —
missed bars keep CCR in-tree in i9a; D4 host provides OpenBLAS (`org.bytedeco.` provided prefix + SPEC), engine JARs drop their copy;
D5 full health contract in i9b with the microkernel, i9a only the three additive reasons; D6 the listed routes stay in-tree, named by
step 10's guard.

# i9a gap list (test-only rerun, 2026-11-29 16:02 to 16:45)

The deliverable of the rerun: every failure and every expected-red case of i9a/integration `93239307af`, grouped by root cause
(V-/X- codes of `I9A_ANALYSIS.md`), with side, files, size. No product code was changed; nothing was rebuilt.

## 1. How it was run

- Worktree `~/IdeaProjects/drishti-lanes/i9a-int` (`93239307af`), existing `target/` classes, `mvn -o surefire:test` (no compile, no package).
  The modules-it tests are bound to `integration-test`, so `surefire:test` on the module takes the plugin-level configuration unchanged.
- The exec jar the tests look for (`kernel/drishti-server/target/drishti-server-2.9.11.i8-exec.jar`) was missing there; it exists as a hard
  link pair in `lib/` (built 14:51). It was hard-linked in for the run and removed afterwards (an untracked build artefact, no copy).
- `-Ddrishti.risk.jars=~/drishti-bench-scratch/i9a-jars-1428/` holds:
  - `drishti-risk-ccr-0.1.0-SNAPSHOT.jar`, 14:28, sha256 `affb0d7f921b6869ba0c05edfb79498be7505ae1846b79db10740a9746de8720`;
  - `drishti-risk-market-0.1.0-SNAPSHOT.jar`, **13:23** (not 14:00 or later: the market module has no source newer than its jar, and the
    risk-e1 commit after it, `f4febab` 14:36, touched only CCR), sha256 `cb39256c4d653d6c06ca3245d73dd9497e618da935ddc9acf0ac151ba05df6a9`.
- Added `-Dspeed.exposure=true -Dspeed.ccr-lake=~/drishti-bench-scratch/i9a-10k`. Logs: `~/drishti-bench-scratch/i9a-leak/r3-modules.log`;
  this run's red and green lines: `r3-red.txt`, `r3-green.txt` (the two target files are append-only and also hold the previous run's lines:
  only lines 122 on (red) and 51 on (green) are this run's).
- ShippedRoutesTest (testing/drishti-it) run apart: green.

## 2. Results per class

| Class | Tests | Result |
|---|---|---|
| ExposureSideBySideTest | 12 | green (0 differences; CE/EEPE equal in-tree, netting-set-trade jar works) |
| SimmSideBySideTest | 3 | green (76 netting sets, 230 answers, 156 override/example asks, 0 differences) |
| ExposureRouteShapeTest | 66 | 0 failures; 26 expected-red (section 3), CCR engine now runs (previous run: 503 "ccr not running") |
| SimmRouteShapeTest | 17 | **9 FAIL** (cause C19), previous run 14 |
| VarRouteShapeTest | 92 | 0 failures; 54 expected-red |
| RefusalsClosedTest | 39 | 0 failures; 6 expected-red, 33 now green (no "path=in-tree" sentence) |
| NoInTreeRefusalLiteralTest | 1 | expected-red: 28 refusal sentences still name path=in-tree (C20) |
| BehaviourDiffTest | 1 | **FAIL** (C17, goldens asserted on a different book) |
| F2ReadersOnEngineTest | 1 | green (8 answers, 0 differences) |
| ConsumersSideBySideTest | 1 | **FAIL** (C2: 43 of 58 var-result records, provenance only) |
| SyntheticHistoryOnEngineTest | 1 | **FAIL** (C16: 5 answers) |
| RiskSideBySideTest | 17 | **1 FAIL** (C18: 12 numbers of 5,825,800) |
| HomesSideBySideTest | 1 | green (12 tables, 1,055 rows) |
| PackagedVarGoldenTest | 2 | green |
| ExposureSpeedCheckTest | 1 | green, all bars met (section 5) |
| ShippedRoutesTest | 1 | green |
| root docs consolidation (pytest, run for the gap list) | 13 | 1 FAIL (C21) |

Red in this run: 87 lines (54 VaR, 26 exposure, 6 refusal sites, 1 guard). Now green in this run: 83 lines (the refusal sites of V1 to V13 and
X1, X2, X3, X6 answer 200 without the in-tree sentence; what remains red is mostly keys, not refusals).

## 3. The gap list, by cause

Side: E = engine (drishti-risk descriptor and code, drishti-engine), H = host (Drishti banking module, `BS` = banking-service), T = test or
harness only. Size: S under a day, M one lane of about a day or two, L several days or a cross-repository change.
Banking-service paths are under `modules/banking/java/banking-service/src/main/java/com/ash/drishti/banking/`; tests under
`testing/drishti-modules-it/src/test/java/com/ash/drishti/it/`.

### VaR keys (V14)

**C1 (V14, H, M): the headline shaper.** `VarEnginePath.headline` builds 18 keys, `VarViews.headline` about 45. Missing on every
headline shape: `provenance.intradayRejections`, `provenance.scenarioWindow`, `provenance.inputsBySystem`, `provenance.fx.crosses`,
`provenance.fx.rates`, `provenance.fx.scenarioFx`; on non-node scopes `terms` (expression, list, TRD) and `ancestors` (POS: an empty array
where an object is expected); on 10-day shapes `backtest.applicable`, `backtest.note`; `limitNote` (PORT); `parametric` (esconf);
what-if answers lack `note`. Cases (28 tagged V14, plus the headline cases tagged V1/V2/V3 that also lose these keys): var-headline BANK-offered,
window250, conf975, esconf, 10d-sqrt, 10d-sum, stressed, eur, parametric-off; DESK-RATES-offered, window250, eur; NODE-DESK-RATES-offered,
10d-sqrt, eur; PORT-offered, eur; expression-offered, eur; list-offered, eur; POS-offered; TRD-offered; var-path/POS-offered (400 DRS-5001
"the parts of POS:... are po[sitions]"); var-contributions/BANK-matrix; var-what-if BANK-usd, DESK-RATES-usd, BANK-priced.
Files: `VarEnginePath.java` (headline, path, what-if), `VarFigures.java` (`engineHeadline` patches `canonical`, `businessDate`, `confidence`,
`esConfidence` one at a time: delete once the shaper owns them), `VarViews.java` (the in-tree key set). One shaper, no per-reader patches.

**C2 (V14, H, M): the computed kind `var-result` (VRES) provenance.** ConsumersSideBySideTest: 860 differences, all `PROVENANCE.*`, in 43 of the
58 `var-result` records (BANK, 10 desks, 4 legal entities, 28 system baskets; the other 15 are refused in-tree on both paths). Figures are
equal. Per record the engine answer lacks `FAILED, REJECTED, REJECTIONS, SCENARIO_PV_TRADES, EXCLUDED, POSITION_RULES, COMPONENTS, ENGINE, VIEW,
TIER, INPUT, MATURED` (null) and words differ in `VECTORS` ("market-risk engine vectors · data version ..." against "pnl-vector and
scenario-pv (7993 trades from scenario PVs) · batch ... · data version ..."), `INPUTS` (null against the five-table map), `SCENARIO_SET`
("509 scenarios · 2024-09-17 .. 2026-09-29" against "HS-509 · ..."), repeated under `RESULTS[0].PROVENANCE`. Every other consumer
(reports, desk, legal-entity, system-basket and position pages: 57 pages, 22,868 items) is equal. Files: `VarResultEngine.java` (overlays engine
figures on the in-tree head: the second computation), the same shaper as C1. Closing C1 with a shared provenance builder closes this.

**C3 (V14/V5/V6/V1, H, S): `computeMs` on contributions and path.** Missing in 11 cases: var-contributions DESK-RATES-position, DESK-RATES-trade,
BANK-scenario, BANK-lens-10d, BANK-lens-stressed, BANK-matrix, POS-trade, PORT-position; var-path BANK-10d-sum, BANK-stressed. File:
`VarEnginePath.java` (the contributions and path builders): time the ask and add the key.

### Lens (V1, V2)

**C4 (V1 and V2, E+H, L): the lens on scope outputs.** 12 red cases: var-headline DESK-RATES-10d-sqrt, DESK-RATES-stressed, PORT-10d-sqrt,
expression-10d-sqrt, list-10d-sqrt, POS-10d, TRD-10d (V1) and DESK-RATES-conf975 (V2); var-path BANK-10d-sum and BANK-stressed (missing
`rows[].from`, `fromScope`, `fromPnl`, `lens.stressSet`); var-history BANK-lens-stressed (`lens.stressSet.id/description/synthetic`);
var-contributions BANK-lens-10d, BANK-lens-stressed (`lens.stressSet`). The refusals of VarController 329, 381, 406 and VarCaptures 85, 244 are
green now (200, no in-tree sentence); what is left is the answer's lens block and the 10-day sum's `WINDOW_FROM` columns. Engine: `scope-path`
returns `WINDOW_FROM` for the 10-day sum, `stressSet` echoed on `scope-var/-path/-contributions/-backtest`. Host: `lens.stressSet` object
and `backtest.applicable/note` words from the settings. Files: drishti-risk `risk-engine-market` descriptor and `MarketScopes.java`;
`VarEnginePath.java` (path, lens block), `VarController.java`, `VarCaptures.java`. L because it needs a drishti-risk release and the
descriptor SPEC.

### Matured (V3)

**C5 (V3, H, S): matured keys.** var-headline BANK-matured, DESK-RATES-matured: only the C1 keys are missing (the engine keeps the rows). var-tree
MGMT-matured: `maturedSwitch.note`. Files: `VarEnginePath.java`, `VarController.java` (tree).

### Parts (V5, V6)

**C6 (V5, E, S): `scope-row-values` takes no `currency`.** var-contributions BANK-desk, BANK-book answer 503 "DRS-1022 the outputs [scope-row-values]
do not take the parameter currency; they take [scenario-set, window, rows, columns]". Add `currency` to the descriptor (or stop sending it for
USD). Files: drishti-risk market engine descriptor; `VarEngineParts.java`.

**C7 (V5, E, M): attribute columns on the engine's VaR book.** var-contributions BANK-attribute-currency: 400 DRS-5001 "CURRENCY is not a column of
the engine's VaR book (DESK, TT_BOOK, a hierarchy's level column, any column of the book's trade...". `scope-positions` must carry the attribute
columns the pages group by (CURRENCY first). Files: drishti-risk `MarketScopes.java` and the `var-book` contract; `VarEngineParts.java`.

**C8 (V5, H, S): position rows of a list.** var-contributions list-position lacks `rows[].instrument, direction, quantity, marketValue, currency,
tradeCurrency`. File: `VarEngineParts.java` (the by-position builder; join the reference). The other parts cases (DESK-RATES-position/trade, POS-trade,
PORT-position) fail only on C3.

**C9 (V10, E+H, M): what-if in EUR.** var-what-if BANK-eur and refusal VarEnginePath:1309 answer 400 "DRS-5001 the engine path answers a what-if in USD
for now: ask EUR in-tree (path=in-tree)". Engine: `currency` on `what-if` (the scope outputs have it). Host: pass it. Files: drishti-risk market
descriptor and `MarketScopes.java`; `VarEnginePath.java` line about 1309.

### Synthetic history (V12)

**C16 (V12, E+H, M): the `synthetic` flag does not survive the engine.** SyntheticHistoryOnEngineTest, 5 differences: `backtesting BANK`
`.synthetic` 248 in-tree, 0 on the engine, and `rows[i].synthetic` true against null on every row; `statistics var/svar/es/ses` carry a key
`path: "engine"` the in-tree answer does not (null). The refusals (VarEnginePath 848, 961) are closed; the host publishes the separate kind
(D1) but the contract 1.7 `SYNTHETIC` column is not passed through `official-history`, `backtest-days` or counted in `backtest`, and the host
adds `path`. Files: drishti-risk `risk/var-official` contract 1.7 and the backtest output; `VarEnginePath.java` (statistics, backtesting),
`VarSyntheticHistory.java`. The `path` key: either the host drops it from engine statistics or the test treats it as an addition (S).

### Exposure (X)

**C10 (X-shape, H, M): the exposure scope shaper.** 17 cases (scope BANK, LE, CPTY, NSET each x default, collateral none, collateral current,
q99; path-segment-BANK) plus the two X1 cases (BANK-named-run, BANK-strict) lack `calibration`, `peakPfe99`, `horizonYears`, `mporDays`,
`profile[].t`, `profile[].pfe95`. The engine runs now and the figures are equal (SideBySide green); only the words are missing. Files:
`ExposureEnginePath.java` (scope and profile builders), `ExposureController.java`.

**C11 (X-shape, H, S): pre-deal keys.** exposure-predeal like-exact, like-reverse-100m lack `checkId, scope, label, runId, confidence, audited`.
Files: `ExposurePreDealController.java`, `ExposureEnginePath.java`.

**C12 (X2, E+H, M): `dates=all`.** exposure-profile BANK, LE, CPTY, NSET dates-all: 400 DRS-5440 "the engine path answers the profile at the primary dates
for now; dates=all is answered in-tree". Engine: `exposure-profile` param `dates: all`. Files: drishti-risk `risk-engine-ccr`;
`ExposureEnginePath.java`.

**C13 (X4, E, L): contributions `alone` and `profile`.** refusal ExposureEnginePath:307: 400 DRS-5440 ("by is child, netting-set, counterparty,
legal-entity, ..."). Engine: `exposure-contributions` columns `EPE PEAK_EE PEAK_PFE` standalone per part and a per-part profile output.
Files: drishti-risk `risk-engine-ccr` descriptor and code; `ExposureEnginePath.java`.

**C14 (X5, H, L): a role's exposure access levels as row rules (owner decision D2).** refusals ExposureEnginePath 312, 415, 901, 1268 (contributions,
tree, captures, what-if of a level-limited viewer): 400 DRS-5440. The levels become visibility row sets handed to the engine as VaR's already
are. Files: `ExposureEnginePath.java`, the access-level reader in `BS/exposure`, the identity rules; test: the level-limited case of
`ExposureRouteShapeTest`.

**C15 (X6, H, M): parts by trade.** exposure-contributions NSET-by-trade: 400 DRS-5440 "the engine path does not give parts by trade yet (the trade
columns: product, desk, book, asset class, notional...". Host joins the trade columns from `ExposureLoader.reference`. Files:
`ExposureEnginePath.java`, `ExposureLoader.java`.

### SIMM

**C19 (SIMM shape, H, S): SIMM answer words.** SimmRouteShapeTest, 9 failures (cases 1, 2, 3, 6, 7, 8, 11, 12, 13: the netting-set default,
concentration-off and hvr-off asks of the two sets, scope BANK, scope DESK:DESK-RATES, version-default-named): the engine answer lacks
`PROVENANCE."Left out by the method"` (9), `PROVENANCE.Notes` (6), `PROVENANCE.Scope` (3). Figures are equal (SimmSideBySide green). Files:
`BS/simm/SimmController.java` and its engine path (the provenance builder).

### Guard

**C20 (H, S, after C1 to C15): 28 refusal sentences still name `path=in-tree`.** NoInTreeRefusalLiteralTest (lanes H, F, C2). Mechanical: delete the
sentence at each site once its cause is closed (several are unreachable now: X3 sites at ExposureEnginePath 218).

### Test and harness reds

**C17 (T, S): BehaviourDiffTest goldens on the wrong book.** The goldens assertion fails: engine-default server answers BANK VaR 112,041,646 and ES
160,143,809 (golden 167,372,692 / 210,131,972), DESK:RATES VaR 74,633,680 equal, ES 75,377,415 (golden 79,246,576). The lake is built from
`ExposureSideBySideTest.ONLY + SimmSideBySideTest.ONLY.replace("trades/", "trades/murex,trades/endur")`; the comment says it is the goldens' book, but the
figures show another trade population (the exposure and SIMM tables bring trade rows into VaR's book). `PackagedVarGoldenTest` on its own lake is green with the
goldens. Because the goldens assertion comes first, the 150-answer shape comparison (`wrong`, `additions`) never ran: its result is unknown.
Fix: build the lake from `PackagedVarGoldenTest.ONLY` (and add the exposure inputs only if the exposure cases need them) or assert the goldens on a
second server. File: `BehaviourDiffTest.java` (start()).

**C18 (T or E, S): RiskSideBySide parametric, 12 numbers.** 5,825,800 numbers compared, 5,825,788 within relative 1e-12. The 12: one off-diagonal
pair `[24][51]` (and the mirror `[51][24]`), `correlation` and `covariance`, of the EUR matrix of BOOK-FI-2 on 2026-09-29, seen in three nodes
holding the same positions (NODE:MGMT~BOOK-FI-2, NODE:LEGAL~LE-NY/DESK-FI/BOOK-FI-2, NODE:LL~LL-0011/DESK-FI): correlation in-tree
-4.850225532523639E-5, engine -4.850225532518427E-5 (relative 1.0745e-12); covariance in-tree -2056413.4399593528, engine -2056413.4399571419
(relative 1.0752e-12). Every other element (including the diagonal) is within 1e-12, and all headline, tree, path, contribution and horizon blocks are.
Which side: the matrix block names the library that made it, "java" in-tree and "openblas" in the engine (`RiskSideBySideTest` line 568). The in-tree
`ParametricVar` covariance is `C = XᵀX` by one `dgemm` through the server's `GuardedBlas` on its mode (here `java`: fixed summation order); the engine's
copy of the same code calls OpenBLAS, whose blocked kernel sums in a different order. So the engine (OpenBLAS) side differs from the in-tree Java order.
The element is a near-cancelling small one (about 1e-5 in correlation, 2e6 against diagonals of order 1e9 to 1e12 for the covariance), so a 2e-6 absolute
difference reads as relative 1.07e-12; against the matrix scale it is about 1e-18. BENCHMARK says `auto` (OpenBLAS) is "within a relative 1e-12 of the
Java run" per figure. Options: (a) compare matrix elements with `abs <= 1e-12 * max(|a|, |b|, norm of the row)` (test, S, recommended); (b) run the
test with `drishti.native.blas.mode=java` on both (bit-exact, the BLAS guarantee); (c) leave the tolerance and force Java in the engine card for matrices
(E, loses the speed). Files: `RiskSideBySideTest.java` (the parametric comparison), `SideBySide.java` (shared helpers).

**C21 (docs, S): docs consolidation.** `tools/test_docs_consolidation.py::test_merge_audit_over_the_tree_finds_nothing_missing_with_both_merge_logs`:
127 merged sources audited, 1 not found: the fenced block `$ python3 tools/drishti.py doctor --server http://localhost:18480` of
`docs/tutorials/21-run-it-in-production.md` (read from git, deleted in `11d2b70711`; merge target `docs/DEPLOYMENT_AND_QA_GUIDE.md`, section 14, log
`tools/docs/merge_log_N_T.txt` line 27 and following). The guide has the command, but the block's text differs: the guide's section 14 shows
`doctor --server http://<host>:18480 --token-file ~/drishti-token` (line about 1228) and the localhost block at line about 2257 carries the later
output ("jar name ... newer than the run", the `repo packs/` row from cd79e78917's doctor change). Fix: restore the tutorial's block verbatim in section 14
(or record the changed block in the merge log with the reason). Files: `docs/DEPLOYMENT_AND_QA_GUIDE.md`, `tools/docs/merge_log_N_T.txt`.

**C22 (T, S): the SIMM speed bars were not exercised.** See section 5.

## 4. Counts

22 distinct causes: 11 S (C3, C5, C6, C8, C11, C17, C18, C19, C20, C21, C22), 8 M (C1, C2, C7, C9, C10, C12, C15, C16), 3 L (C4, C13, C14).
By side: engine only 3 (C6, C7, C13); engine and host 4 (C4, C9, C12, C16); host only 11 (C1, C2, C3, C5, C8, C10, C11, C14, C15, C19, C20); test or docs 4 (C17, C18, C21, C22).
Cheapest wins first: C3, C5, C6, C8, C11, C19 (all S, host or descriptor), then the two shapers C1/C2 (they close 28 + 43 consumer cases) and C10
(closes 19 exposure cases); C17, C18 and C21 are test or docs and close three red classes alone.

## 5. Speed bars (ExposureSpeedCheckTest, 10K lake, mapped tier)

All bars met (`bars_met: true`, `bars_missed: []`, `figures_differ: 0`):

| Ask | In-tree | Engine | Bar (D3) |
|---|---|---|---|
| open (first exposure ask after start) | 107 ms | 117 ms, 1 engine ask | 1 s |
| tree first / p50 | 172 / 66 ms | 65 / 17 ms | 500 ms |
| netting set p50 / p99 (76 sets) | 11 / 40 ms | 12 / 41 ms | p99 100 ms |
| SIMM first / p50 / p99 | 58 / 4 / 7 ms | 6 / 4 / 9 ms | n/a |

Engine memory 240 MB for the session (`limits.memory-mb: 768`), RSS 1692 to 1703 MB across the run, 78 answer-cache hits, 82 misses.
Caveat (C22): `simm_answered: 0` and `simm_engine_asks_per: 0.0`: the SIMM asks of the speed lake answered nothing on either path, so the SIMM bars are
vacuous (the SIMM figures are covered by SimmSideBySideTest on its own lake). The 10K lake needs the SIMM inputs and `DRISHTI_SIMM_PARAMETERS`
(as `SimmRouteShapeTest` sets it), or the check should say "not measured".

## 6. Goldens

PackagedVarGoldenTest green (BANK VaR 167,372,692 / ES 210,131,972, DESK:RATES 74,633,680 / 79,246,576 on its own lake). RiskSideBySide: 1,572 node
answers equal to the golden raw bits (headline, tree, contributions, scope kinds), 0 raw-bit differences in every VaR family; only the parametric matrix
elements of C18 differ. BehaviourDiffTest's goldens failed only because of its lake (C17).

## 7. Timings (for the next run)

RiskSideBySideTest 2,142 s (previous 2,884 s), F2ReadersOnEngineTest 486 s, ExposureSideBySideTest 851 s, ConsumersSideBySideTest 277 s,
SimmSideBySideTest 231 s; the whole class set about 43 minutes sequential.

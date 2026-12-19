<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# R2 cut plan: Drishti on the domain application

Status: proposed (not built), revised after Fable's review (section 6, GO WITH CHANGES): the eleven must-changes of 6.2 are in sections 1 to 5 (marked MC-n), and the owner's zero-copy requirement is MC-12 (section 3a). Steps 0 to 4 proceed; steps 5 and 6 stay NO-GO until the coverage table has no empty cell and steps 1 to 4a are green. Branch `i8/develop`. Design: DRISHTI_<APP>_DESIGN.md (sections 0a,
5, 7, 9, 10) and ENGINE_INTEGRATION_DESIGN.md (sections 0, 9, 12). Gate: A8, "Risk from one dropped JAR, through configuration, with the
goldens bit-identical".

## 1. The fixed figures (never edited)

| Proof | Where | Figures |
|---|---|---|
| Stack headline, asserted **by name** (MC-2) | packaged server over the committed sample lake, 2026-09-30, 509-day window, USD | BANK risk measure 167,372,692, ES 210,131,972; DESK:RATES risk measure 74,633,680, ES 79,246,576 |
| `PackagedVarGoldenTest` | `testing/drishti-modules-it` | 12 cases (3 dates x 2 windows x 2 currencies), > 1,500 scopes, members exact, risk-measure/ES, limit and use |
| `VarGoldenMatrixTest`, `SystemBasketGoldenTest`, `HierarchyGolden`, `HierarchyEquivalenceTest` | today `modules/<domain>/java/*/src/test`; their classes move to drishti-<app>, so at step 4 they are **rewritten in `drishti-modules-it` over the host, expected files copied unedited** (MC-11) | expected files unedited |
| Recorder (RK-18) | drishti-<app> `tck/recorded/**` and `tck/data/**`, written by `RiskRecorder` run against Drishti at the freeze commit `3813b8735` (step 1, MC-3) | every double as its raw bits; workbooks byte for byte |

No expected value, tolerance or golden file is changed by any step. **Equality is raw bits** (MC-2): a scope whose risk measure or ES differs in
any bit is named and stops the plan; there is no "within one" count. The counterparty exposure reference, recorded today within a float32 tolerance, is
re-recorded as raw bits by the recorder.

## 2. What moves, what Drishti keeps

Moves (copied with history into `drishti-platform/drishti-<app>` at R1; Drishti's copies are deleted only at step 6):

| Drishti today | Risk module |
|---|---|
| `compute.vector`, `compute.linalg` (drishti-compute), `server.playground`, `OpenBlasEngine` | `risk-kernel` (Drishti keeps `NativeLibraries` and `openblas.yaml` over `Engine.notes()`) |
| `domain-compute/var`, `/regulatory-capital`, `MethodChoices`; `domain-service/var` engine half | `risk-market` + `risk-engine-market` (`markets-pack`) |
| `domain-compute/analytics` (correlation, beta) | an output of `markets-pack`, or its own engine JAR (design section 12), before step 6 (MC-6) |
| `domain-compute/counterparty-exposure`, `/margin-model`; `domain-service/exposure`, `/margin-model` engine half | `risk-counterparty-exposure` + `risk-engine-counterparty-exposure` (`counterparty-exposure`) |

Drishti keeps the 68 `domain-service` classes of section 6.3; **each one** is rewired to engine API values, or deleted with its reason,
in the step-5 commit that makes it compile without the engine half (MC-5). Nothing that stays may keep `VarBook` or `VarService` alive
(MC-1).

## 3. Engine-host wiring

1. **One JAR and one product id per line** (the owner's isolation decision, MC-8): `drishti-<app>-market-<v>.jar` (product
   `drishti-<app>-market`, engine `markets-pack`) and `drishti-<app>-counterparty-exposure-<v>.jar` (product `drishti-<app>-counterparty-exposure`, engine `counterparty-exposure`). No merged JAR.
   The descriptors, the drishti-<app> README, `FileLicence`'s example and the drop-in licence file use these two spellings. The empty
   liquidity and climate modules produce no JAR and register nothing. A test loads both JARs together and states what
   `linear-algebra: native` does in each loader (a JVM binds a native library in one loader): either both native, or the second falls
   back to Java in words, and the speed step runs that way. **Decided (owner, 2026-11-22, EN-75):** OpenBLAS and javacpp are a shared platform library the server provides
   parent-first; the per-line JARs carry neither (provided, unshaded, the version in `platform:`, a mismatch refused in words), so both
   engines bind the one native copy. Built before step 4a, which measures load and memory with it.
2. Drishti has no Maven dependency on either JAR. Packaging copies them (versions and SHA-384 listed in the distribution) into
   `<home>/lib/engines`. A test copies them into a `@TempDir` lib folder; the domain test harness (`BankingTestHarness`,
   `BankingTestServer` and the fixtures, about 80 API tests) does the same and writes the engine files, expected values unedited.
3. `config/engines/markets-pack.yaml` and `counterparty-exposure.yaml` bind inputs to the packs' kinds and carry `options` (hierarchies and position rules
   from the markets-pack pack; today's `var.yaml`, `exposure.yaml`, `regulatory-capital-sa.yaml`, `margin-model.yaml`, `sensitivities.yaml`, `cube.yaml` keys
   as aliases; `linear-algebra` from `openblas.yaml`).
4. **Packs** (MC-6): the reactive blocks of `markets-pack/pack.yaml` (`var-engine`), `counterparties-pack/pack.yaml` (`exposure-engine`) and
   `modules/market_data/packs/market_data/pack.yaml` (`correlation-engine`: `correlation-result`, `equity-beta`) become `uses.engines`,
   generated by `tools/packgen/<domain>/make_packs.py`.
5. The domain module asks through `EngineHost` by output name, with the caller's `Visibility` from `VarAccess` and `ExposureAccess`.
   Routes are `/api/v1/risk/var/*` and `/api/v1/risk/exposure/*` (F8).

## 3a. Zero-copy P&L vectors across the engine boundary (owner requirement, MC-12: a must before the engine path is built)

Normative now: ENGINE_INTEGRATION_DESIGN section 17 (EN-56 to EN-65, accepted) and drishti-engine SPEC section 18. The view types are
`Lease`, `RowSet`, `Columns`, `FloatVectors`, `DoubleVectors`, `TableWriter` (they replace the array `Batch` and the `VectorSink`); the
working name `ScenarioVectors` below is `FloatVectors`/`DoubleVectors`.

The engine JAR runs in the server's JVM, so the vectors are never copied at the seam or in the engine's book.

1. **A read-only view, owned by the host.** The engine API gains a vector view (working name `ScenarioVectors`: `rows()`, `width()`,
   `value(row, j)`, `sum(rows, into)`, a `DoubleBuffer`/`ByteBuffer` slice per row, read-only) over Drishti's existing stores: the heap
   tier's `double[]` chunks and the mapped tier's hot file (`MappedByteBuffer` pieces through `FileMaps`). Java 21 only: no FFM preview.
   The host keeps the mapping's lifetime and the close guard (`MappedMatrix`'s reader count): a view used after its date is evicted
   answers "unloaded, ask again", never a crash. The engine reads in place; `MarketDay` and `MarketBooks` keep row indices into the view,
   never `double[]` copies (F3: today `Arrays.copyOf` per row, then `clone()` in the book).
2. **The file layout, checked first.** What the in-tree store writes today (read on `i8/develop`): the mapped tier's hot file
   (`VarHotFile`) holds the **position rows as float32**, row-major, little-endian (`FileMaps` orders every mapping `LITTLE_ENDIAN`), and
   the node aggregates as float64; the heap tier holds float64 `double[]` chunks; the load's spill (`RowSpill`) is float64 little-endian.
   A node's risk measure and ES come from its float64 aggregate, so they are the lake's bits; position-level sums read float32 rows into float64
   accumulators. Row-major fixed-width little-endian values are what an Arrow `FixedSizeList<float64>` (or `<float32>`) buffer is, minus
   the IPC framing. Decision recorded here, made at step 4a with figures: keep the hot file's bytes (bits unchanged) and add an Arrow IPC
   file header and footer written with the official Arrow Java library (`arrow-vector`, already a dependency) so an out-of-process engine
   (Python, remote, Flight) maps the same body zero-copy; no change of value width in R2, because float32 to float64 would change
   position-level bits and double the mapped bytes.
3. **Visibility is a selection, not a book.** A caller's visibility becomes a position index list (an `OrdinalSet`) applied over the
   one shared set of vectors and aggregates; no book is built per visibility signature. `access.isolation: shared` with the kit's
   filter-equivalence and interleaving laws (EN-47).
4. **Proof.** Step 3 compares raw bits with the view in place (heap and mapped tier). Step 4a proves the engine path at 200,000 and
   1,000,000 positions (`-Xmx6g`) no slower (p50 within 5 %, p99 within 10 %) and no bigger (peak memory within 5 %, bytes per ask within
   10 %) than in-tree, figures in BENCHMARK.md.
5. **Order.** The view is added to `engine-api` (0.x, additive) and implemented by the host's `Inputs` and the kit's file inputs before
   the markets-pack intake is rewritten on it; the side by side of step 3 runs on the rewritten intake.

## 4. Steps

Each step is small commits, each green on its targeted tests; tests and documents change **in the same commit** as the code they describe
(MC-10: the rows of 6.4 and 6.5 are listed per step).

| Step | What | Proven by | Tests and documents in the same commits | Rollback (MC-9) |
|---|---|---|---|---|
| 0 | i8/develop builds; `./mvnw clean verify` passes | full verify | | revert |
| 1 | drishti-<app> builds (no `wip: unbuilt` left); **`RiskRecorder` run first** against Drishti built at `3813b8735`; `tck/data` and the raw-bit cases for market risk and counterparty exposure committed (MC-3); unit tests, `MarketKitIT`, `CcrKitIT`, `LineOfBusinessIsolationTest` green; the two per-line JARs (MC-8) | `./mvnw clean verify` in drishti-<app>; recorder cases pass to the bit | drishti-<app> README (status, product ids), CHANGELOG | revert in drishti-<app>; Drishti untouched |
| 2 | `config/engines/markets-pack.yaml`, `counterparty-exposure.yaml`; the server starts with both JARs in `lib/engines` and both engines `running`; the two-loader native test | drop-in test with the Risk JARs; Admin -> Engines | ENGINES_IN_DRISHTI (Risk as the worked example), CONFIGURATION.md regenerated | delete the two files and the JARs |
| 3 | **Side by side** in one JVM (`RiskSideBySideTest`, `drishti-modules-it`): every golden scope asked in-tree and through the engine, raw bits; then the widened corpus (MC-2): scope expressions and ad-hoc sets of 1, 50, 50,000 positions; parametric equal and EWMA; stressed and 10-day (both methods); components; what-if; backtest; period statistics (112,041,646); reports; regulatory capital; margin model; exposure summary, profile, pre-trade; each under three visibilities (all, one desk, one legal entity); heap and mapped tier; 1, 4 and 24 threads; Java and OpenBLAS (OpenBLAS at the 1e-12 rule, recorded apart); workbooks byte for byte; the four stack figures by name. The three post-freeze classes (F6: `VarHomeMeasures`, `VarHomeBacktest`, `ExposureHomeMeasures`) are covered here | zero differing scopes | the test and its row in TEST_HARNESS | test-only: revert |
| 4 | The goldens over the host: `PackagedVarGoldenTest` asks the engine; `VarGoldenMatrixTest`, `SystemBasketGoldenTest`, `HierarchyGolden`, `HierarchyEquivalenceTest` rewritten in `drishti-modules-it`, expected files copied unedited (MC-11) | all pass | TEST_HARNESS; the goldens' new home named in VAR_GUIDE's proof section | test-only: revert |
| 4a | **Speed** (MC-4, EN-49): `engine tck bench` and `tools/bench/var_bench.py`, in-tree against engine, at 200,000 and 1,000,000 positions, one heavy job at a time: first open cold and warm; p50 within 5 %; p99 at 16 callers and bytes per ask within 10 %; peak memory within 5 %; 1,000,000 at `-Xmx6g`; `VarTierBenchmark`, `ExposureTierBenchmark`. Needs, in drishti-<app> first: vectors taken without a copy (the sink's array handed over once, or the engine's own mapped file as today's hot file) and one shared book with visibility as a selection (`access.isolation: shared`, kit laws filter-equivalence and interleaving) instead of a book per visibility (F3) | figures within the bounds | BENCHMARK.md (one section, the figures) | none needed (a measurement) |
| 4b | **Coverage** (MC-1), **on the computation contract** (ENGINE_INTEGRATION_DESIGN section 18, EN-66 to EN-74; SPEC section 19), never as bespoke outputs: the host resolves every scope to a `RowSet`; the engine offers `aggregate(view, rows, groups)` and `merge`, and measures as functions of an aggregate; path, tree, matrix, compare, what-if, sharding and intraday are uses of the two; captures and history are host sinks; the MR cube is the `query` engine; edge cases are declared functions (`@EngineFunction`, EN-66). Bits per EN-71: merge equals single pass when each unit is summed whole by one party; a split unit chains the open block's accumulator or is summed again from rows, never aggregate plus a delta; step 3 proves an ad-hoc set on a sharded date equals the single-server bits. every route of the 15 controllers and every kept class of 6.3 has an engine output or capability in drishti-<app>, or "dropped, owner agreed". Today's gaps (F4) are R2 work: scope-expression and ad-hoc/personal basket asks, P&L path, matured items, history, currencies, hints, tree, matrix, compare, captures, contributions by attribute, MR cube headline/detail/history, exposure distribution/contributions/tree/what-if, margin model `against`, playground estimate and recipes, correlation and beta, `Partitioned` (shards) and `Incremental` (intraday) | the coverage table (appendix A, filled as outputs land) has no empty cell; each new output has kit cases and is in step 3's corpus | the descriptors' docs; drishti-<app> CHANGELOG | revert in drishti-<app> |
| 5 | **Switch, every kept class** (MC-5): regulatory capital, margin model, MR cube, sensitivities, regulatory, stress window, system baskets, playgrounds; pivot provider and lens, Flight form, PV stream, ready rule, caches, capacity figures, role homes, explainers, why panels, trade links, approvals, shard classes. One switch per route family (`in-tree` or `engine`), so a family goes back without a revert | step 3's test compares the routes against the recorder; a route-shape test per route against the engine (the console's fakes keep their JSON); the console's risk measure browser tests | 6.4 "stay, rewired" and "engine lists and counts"; 6.5 guides, API and CLI references, help | flip the family's switch back |
| 5a | **Risk off** (MC-7): with `lib/engines` empty and domain on, the server starts; every risk route answers one sentence naming the missing engine (not 404, not 500); menus, mnemonics, role-home tiles, pivot and BI measures, Flight forms, alerts, ready rules, caches and capacity lines of risk are absent; no stored copy served as live. The same with one engine absent, and with a licence that does not grant the product (`ENG-1014`) | `test_engine_off_everywhere.py` extended; the drop-in lane | ADMIN_GUIDE (risk off) | revert |
| 6 | **Deletion** (only when 4b has no empty cell and 5, 5a are green): tag `pre-r2-cut` first; one commit per package group in dependency order, each green on its targeted tests: `domain-compute` engine packages, the engine half of `domain-service`, `compute.vector`, `compute.linalg`, `server.playground`, `OpenBlasEngine`, `VarResultEngine`, `ExposureResultEngine`, the old engine files (their keys refused at start through RetiredNames, no aliases), `module.yaml compute.engines`, the reactive blocks; the 85 moved tests | full verify; a guard over the **reactor modules** (F9: `engines/changes` is outside the reactor): no source imports `com.ash.drishtiplatform.risk`, no class implements `com.ash.drishtiplatform.api.engine.Engine`, no pom names an engine artifact | 6.4 "deleted at step 6" and the guards' allow-lists; 6.5 documents | the tag `pre-r2-cut` |
| 7 | Upgrade proof, **before the drill**: Risk 1.0.0 replaced by 1.0.1 in `lib/engines`, the server jar's hash unchanged, the goldens pass | the drop-in lane | DEPLOYMENT_AND_QA_GUIDE (upgrade) | put the old JAR back |

## 4c. Switching a route (the template; lanes D and E follow it)

The seam is owned by lane A and does not change under the other lanes (ask lane A through the lead): the kernel's
`com.ash.drishtiplatform.api.kernel.services.Engines` (`Kernel.engines()`, or the bean injected), `KernelEngines` in the server, `engine-api`'s
view types. The first route switched end to end is the risk measure headline (`GET /api/v1/risk/var/scope`, one node); copy it.

1. **One family switch.** A module setting per route family, `drishti.module.<module>.<family>.path`: `in-tree` (the default until the
   family is green) or `engine`, declared in the module's `module.yaml` `settings:` and in its engine file (`engines/var.yaml`:
   `<engine>.route`). A request may name its own path (`path=engine` or `path=in-tree`), so both answers come from one server.
2. **The engine path class.** One class per family beside the controller (`domain/var/VarEnginePath`): it asks
   `Engines.ask(principal, engine, outputs, params, snapshot)` by output name and reads plain values back (tables of rows by column). It
   names no Risk type (step 6's guard). It returns the route's own JSON shape: the same keys, the in-tree rounding (whole units by
   `VarViews.round`), plus the engine's exact figures (`varExact`, `esExact`) for the bit check. What the engine path does not answer yet
   is refused in one sentence naming `path=in-tree`, never answered half.
3. **The controller.** `if (enginePath.engine(path)) return enginePath.<route>(...)` at the top of the handler; the in-tree code below
   is untouched until step 6. In-process callers (`RiskOperations`) pass `null` for `path` (the family switch decides).
4. **The side by side.** In `testing/drishti-modules-it`: `SideBySide` (`both(server, what, route, fields...)` asks both paths and
   compares the named fields; `bits(what, reference, engine)` compares the engine's exact figure with a raw-bit reference: the golden's
   doubles, which `VarGoldenMatrixTest` holds exactly, or the recorder's). `RiskSideBySideTest` is the pattern: one packaged server
   with the Risk JARs dropped into `lib/engines` (`SideBySide.dropJars`, `-Ddrishti.risk.jars=<folder>`), its own lake, every golden
   scope of every case; differences and raw-bit differences must both be empty. Run:
   `DRISHTI_PYTHON=<python with drishti_lake> ./mvnw -o verify -pl testing/drishti-modules-it -Dtest=RiskSideBySideTest -Ddrishti.risk.jars=<folder>`.
5. **Switch.** When the family's side by side is green, its default becomes `engine` in the module's engine file, in the same
   commit as the guide's line, and the coverage row below is ticked with the commit.

### Appendix A: coverage (a row per route and kept class; filled as routes switch)

| Route or class | Engine output | Side by side | Switched |
|---|---|---|---|
| `GET /api/v1/risk/var/scope` (one node, offered lens) | `markets-pack` `node-var` | `RiskSideBySideTest.theVarHeadlineOfEveryGoldenNodeIsTheSameOnBothPaths`: 1,572 node answers (3 dates x 509/250 x USD/EUR), trades, risk measure, ES and limit equal, **every risk measure and ES equal to the in-tree raw bits (3,144 of 3,144)**; limit use equal on USD/509. Open: limit use in another currency or window (the in-tree route divides by another risk measure than the one asked; align in the engine or the route before the switch) | path available (`path=engine`); default stays `in-tree` until the whole headline (lens, diversification, backtest, provenance) is covered |
| Role Home measures `VarHomeMeasures` (VAR, ES, LIM_USE, PNL_DAY, BREACHES, desk risk measure and limit rows) and the Home backtest `VarHomeBacktest` (`home_backtest`) | `markets-pack` `node-var` (desk rows), the headline's and the scope history's outputs (`node-var`, `scope-backtest`, `official-history`, `official-backtest`) | engine path behind `var.consumers.route`: the KPIs from `VarEnginePath.headline`, PNL_DAY, BREACHES and the backtest panel from `VarEnginePath.history` on the offered lens (the routes proven equal); the cause of the empty engine-path tables was the firm word `BANK` looked up as a node id (the engine's ids are `MGMT~BANK`), now resolved by Drishti's scope resolver as in-tree. `HomesSideBySideTest` (two servers, one lake): **12 tables (risk manager, risk officer, quant, trader x KPIs, desk limits, backtest), 1,054 rows, every row equal** (JSON equality: every double to the bit) | path proven; default `in-tree` (owner) |
| Regulatory risk measure report runs (`POST /reports/{report}/runs`, `VarReports`: a var-table's period statistics of every row node and the prior period, its facts' backtest; a backtesting chart's backtest) | `markets-pack` `official-statistics`, `backtest`, `backtest-days` over `var-history` (through `VarEnginePath.statistics` and `.backtesting`, the routes proven equal) | engine path behind `var.consumers.route` (a run logs once that its figures are the engine's; the test asserts it). `ConsumersSideBySideTest` (two servers, one lake with the desk P&L, three dates captured and published): **`annual-report-var` and `var-backtesting-chart` runs equal, every field** but `frozenAt` and each server's folder in the texts; checks and sign-off are Drishti's on both | path proven; default `in-tree` |
| Figures on the desk and legal-entity pages (`VarFigures`, `VAR_ENGINE`: risk measure, ES, limit, limit use, confidence, and each of an entity's books' risk measure) | `markets-pack` `node-var` (`VarEnginePath.headline`; the canonical scope from Drishti's resolver, new `VarEnginePath.canonical`) | engine path behind `var.consumers.route`. `ConsumersSideBySideTest`: **10 desk and 4 legal-entity pages equal as the view answers them** (every field but `fetchedAt` and `timings`; 14 pages show the engine's figures; the figures' bits are the node headline's, above). The engine path reads slower here (legal entity LE-NY 408 ms against 30 ms: each book asks the engine and its index) | desk and legal entity proven; default `in-tree`. Open: the position and portfolio pages stay in-tree (they need a scope's parts by trade and by position, which the engine does not answer, and row-set figures to the bit on the mapped tier, MC-12) |
| `GET /api/v1/risk/var/scope/path` (P&L path: series, histogram, worst 25, ranked table with the part that lost most) | `markets-pack` `scope-path`, `scope-scenarios`; the parts `scope-var` per child node | `RiskSideBySideTest.thePnlPathOfEveryGoldenNodeIsTheSameOnBothPaths`: 246 node paths (3 dates x USD/EUR, 509 ranked rows each); **USD: every field equal**; risk measure and ES equal to the in-tree raw bits (492 of 492); EUR: 67 paths differ only in a part's P&L by a few units (the in-tree route takes a child part from the book converted trade by trade, the engine and the in-tree headline from the per-currency totals: the open EUR decision). Refused on the engine path in words: a leaf node (parts are positions; 540 asked), expressions and lists (parts are terms or positions), a lens, matured items, the parametric curve (`parametric=false` answers) | path available (`path=engine`); default `in-tree` |
| `POST /api/v1/risk/var/what-if` | `markets-pack` `what-if` (node aggregate; the items' vectors from `scope-var` or supplied) | `RiskSideBySideTest.theWhatIfOfEveryGoldenNodeIsTheSameOnBothPaths`: 393 node what-ifs (3 dates, USD; an unwind of a position, half a desk, a priced vector): before, after, change, every item and the limit block (use before and after as doubles) **all equal**. Refused on the engine path: a scope that is not a node, a currency other than USD | path available; default `in-tree` |
| Every scope kind on `GET /scope` (expressions, system baskets, ad-hoc trade and position lists, counterparty) | `markets-pack` `scope-index`, `scope-positions`, `scope-position-values` and `scope-limits` (both in the reporting currency), `scope-nodes`, `scope-var` | `RiskSideBySideTest.everyScopeKindIsTheSameOnBothPaths`: 300 answers. **Heap tier (`-Dsbs.tier=heap`): USD every field and raw bit equal.** **Default mapped tier (MC-12, engine option `vector-tier: mapped`): USD and EUR every field and raw bit equal (35 USD answers before), 678 risk-measure/ES raw bits** | path available; default `in-tree` |
| `GET /api/v1/risk/var/tree` (every node of a hierarchy, the explorer's left pane) | `markets-pack` `node-var`; the walk, names and system baskets Drishti's (`EngineScopeBook`) | `RiskSideBySideTest.theTreeOfEveryHierarchyIsTheSameOnBothPaths`: 18 trees (3 dates x USD/EUR x 3 hierarchies), 786 node rows: **USD every field equal** (order, name, level, parent, depth, risk measure, ES, limit, limit use and status, trades, expandable, the (Blank) note), **risk measure and ES of every golden node equal to the golden raw bits (1,572 of 1,572)**; EUR: every field equal on the heap tier (convert first, 6.6 (2)); **mapped tier too (MC-12): 786 rows, 1,572 raw bits; EUR against the in-tree exact figures, the golden file holding the float64 conversion**. Parametric cells from `node-pvar` (6.6 (4)). Refused on the engine path: a lens, matured items, `within` (a basket's own tree) | path available; default `in-tree` |
| `GET /api/v1/risk/var/scope/contributions` (a node's child nodes) and the headline's parts block (`children`, `childKind`, `sumStandalone`, `diversification`) | `markets-pack` `scope-contributions` (new: parts as row sets, each summed as `scope-var`, measured by the calculator's `contributions`) | `RiskSideBySideTest.theContributionsOfEveryGoldenNodeAreTheSameOnBothPaths`: 246 nodes with child nodes x (contributions + headline parts) = 492 answers: **USD every row and sum equal, risk measure and ES equal to the golden raw bits (252 of 252 USD)**; EUR: every row equal on the heap tier (convert first, 6.6 (2)); **mapped tier too (MC-12), USD and EUR**. Refused on the engine path: nodes whose parts are positions (540), `by` position/trade/desk/book/attribute, a scenario column, the matrix, the parametric columns | path available; default `in-tree` |
| `GET /scope` through a horizon or the stress set (`horizon=10d`, `method=sum`, `set=stressed`) | `markets-pack` `node-var-horizon` | `RiskSideBySideTest.theHorizonsAndTheStressSetAreTheSameOnBothPaths`: 1,441 node answers (10-day by the square root of 10 and by sums, stressed 1-day and 10-day, dates with a stress set): **every field equal** (risk measure, ES, scenarios, trades, limit, limit comparable, limit use), **USD risk measure and ES equal to the in-tree raw bits**; EUR 10-day equal on the heap tier (6.6 (2)); mapped tier too (MC-12). Refused: another confidence, a scope that is not a node | path available; default `in-tree` |
| `POST /api/v1/risk/var/what-if` on any scope (expressions, system baskets, ad-hoc lists, a counterparty) | `markets-pack` `what-if` with `rows` (new: the before is the row set summed as `scope-var` sums it) | `RiskSideBySideTest.theWhatIfOnEveryScopeKindIsTheSameOnBothPaths`: 39 what-ifs, 3 dates, USD: **heap tier every field equal** (before, after, change, items, a system basket's limit block); 6 refused on both paths (single trades of position-grain data); **mapped tier asserted too: 0 differences (MC-12)** | path available; default `in-tree` |
| The reporting currency setting `drishti.module.<domain>.var.reporting-currency` (USD as shipped) | (the host passes it as `currency`) | `RiskSideBySideCadTest` (one server at CAD): a request naming no currency is answered in CAD on both paths, **to the bit as `ccy=CAD` (1,572 of 1,572)**; trades and limits equal between the paths; CAD figures: heap tier every field and raw bit asserted equal (convert first, 6.6 (2)); **mapped tier too: 1,182 answers, 0 differences, 786 raw bits (MC-12)** | setting available; default USD |
| Every currency other than USD on every route: the book converted first (decision 6.6 (2)) | `markets-pack` `scope-var` and the row-set outputs on the converted book; `basket-var` limit converted | `RiskSideBySideTest` with `-Dsbs.tier=heap`: tree, contributions, path, horizons, scope kinds, what-ifs, headline **EUR 0 differences, 0 raw-bit differences**; `RiskSideBySideCadTest` heap: CAD every field asserted. Re-recorded: 9 EUR answers of `PackagedVarGoldenTest` (mapped tier), the EUR `basket-var` limits of `MarketRecordedIT` (336 cells); USD goldens unchanged | rule in both paths; default `in-tree`, USD |
| The parametric block of a node's headline and the tree's parametric cells (`parametric` absent or true) | `markets-pack` `node-pvar` (with `SKEW`, `EXCESS_KURTOSIS`, `Z_ES`, `ES_FACTOR`, `K`, `SCENARIO_SET`, `LAST_DAY`) | `RiskSideBySideTest.theParametricFiguresOfEveryGoldenNodeAreWithinRelative1e12OnBothPaths`: 2,358 blocks, **32,226 numbers within relative 1e-12 (all)**, words equal (decision 6.6 (4)). Refused on the engine path: `parametric=true` through a horizon or the stress set; path curve, contributions' columns and matrix stay `parametric=false` | path available; default `in-tree` |
| `GET /api/v1/risk/var/scope/history`, the replay (a scope without official records: today's members over the newest `history-days` scenario days against today's risk measure, its backtest) | `markets-pack` `scope-backtest` (new: the row set summed as `scope-var` sums it, `Backtest.of` with the scaled regulatory light, 6.6 (3)), `scope-scenarios` | `RiskSideBySideTest.theReplayedHistoryOfEveryGoldenNodeAndScopeKindIsTheSameOnBothPaths` (heap tier): 604 replay answers (3 dates x USD/EUR, every golden node without two official records, 8 scope kinds, the ad-hoc lists), every row, zone and word equal (the counts with the official mode below). Refused on the engine path: a lens | path available; default `in-tree` |
| `GET /api/v1/risk/var/scope/history`, the official mode (a node with two or more official records the caller sees whole: its records' risk measure, ES and hypothetical P&L, each day tested against the record before) | `markets-pack` `official-history` and `official-backtest` (new, over `var-history`: the published records, the latest result version of each date at the engine's confidence, the newest `days`, `Backtest.of` as in-tree); the host reads an input the engine declares `per: []` on every date its kind holds (`LakeInputs`, `KindData.dates`: the engine selects by date) | Same test, the side by side capturing 2026-09-28, -29 and -30 officially at start (`POST /var/official`, oldest first; `PackagedServer` points the published records' reader, `LAKE_VAR_OFFICIAL_ROOT`, at the publisher's root): **864 answers, 260 of them official (649 official rows: USD nodes on 09-29 and 09-30), 0 in-tree only; 462,723 numbers, all within relative 1e-12 (risk measure, ES, P&L whole units equal; only the likelihood ratios and p-values may differ in the last bits), every row, flag, zone and word equal**. Refused on the engine path in words: official records in a currency other than USD (only USD is published); the engine reading fewer records than the store holds (publish off, or a session opened before a capture: no `data-version` trigger on `markets-pack` yet) | path available; default `in-tree` |
| The headline's parametric block through a horizon or the stress set (`GET /scope` with `horizon=10d`, `method=sum`, `set=stressed`; a node) | `markets-pack` `node-pvar` with `stressed`, `horizon`, `ten-day-method` (new: each node's fit on the lens's own vectors), shaped by `VarParametric` as in-tree (decision 6.6 (4)) | `RiskSideBySideTest.theHorizonsAndTheStressSetAreTheSameOnBothPaths` (heap tier): 1,441 lens blocks (10-day by the square root of 10 in USD and EUR, by sums, stressed 1-day and 10-day), **25,938 numbers, all within relative 1e-12, every word equal**; the historical figures of the same answers still every raw bit. Refused on the engine path in words: `drishti.var.parametric.horizon-rule: square-root-of-time` (the engine fits the lens's own vector) | path available; default `in-tree` |
| `GET /api/v1/risk/var/statistics` (a node's period statistics of the official records: period end, average, high, low with each record's date, version and capture id, the weekdays without a record, the capital formula's risk measure and stressed risk measure averages) | `markets-pack` `official-statistics` (new, over `var-history` with `CAPTURE_ID`, and `desk-pnl` for holidays: the averages summed in the in-tree order, so the figures are its bits) on the newest official date; a scope word resolved by the engine's index | `RiskSideBySideTest.theStatisticsOfEveryGoldenNodeAreTheSameOnBothPaths`: 2,144 answers (131 golden nodes and BANK, DESK:RATES, LE:LE-NY x risk measure, ES, stressed risk measure and ES x the default fiscal year, FY2026Q4, a two-day range, FY2025), 1,340 with figures, **15,946 numbers: every field equal, every number to the bit (0 differences)**. Refused on the engine path in words: no official record yet; a period holding a synthetic demo history (never published); the engine reading other records than the store (publish off, a session opened before a capture); other fiscal-year, average-day or stress-week settings in the engine's options | path available; default `in-tree` |
| The P&L path's parametric block and normal curve (`GET /scope/path`, `parametric` absent or true, a node with child nodes) and the contributions' parametric columns of a node's children with the totals block and the matrix (`GET /scope/contributions`) | `markets-pack` `node-pvar`; `node-pvar-components` (now with each child's `SIGMA`, `MU`, `COV`); the block, the curve over the histogram's raw edges, each row's columns and the totals shaped by Drishti's `VarParametric` as in-tree (decision 6.6 (4)) | `RiskSideBySideTest.theParametricFiguresOfEveryGoldenNodeAreWithinRelative1e12OnBothPaths` (heap tier): 246 path blocks with their curves, 246 contributions' totals, 768 contributions' rows and 234 matrices (`matrix=true`: `scope-pmatrix`, new, the parts in the hierarchy's order, the first `matrix-max-parts`; the same linear algebra named) (3 dates x USD/EUR, every golden node with child nodes) beside the 2,358 headline and tree blocks: **123,706 numbers, all within relative 1e-12, every word equal**. Refused on the engine path: the parametric figures of a scope that is not a node (one trade: `parametric=false` or in-tree) | path available; default `in-tree` |
| `GET /api/v1/risk/var/backtesting` (the regulatory backtest of a node: exceptions at 0.99 and 0.975 by actual, hypothetical and risk-theoretical P&L, the zone, the multiplier, Kupiec and Christoffersen, the tested days, the desks' rows) | `markets-pack` `backtest`, `backtest-days` over `var-history` (contract 1.6: `BACKTEST_CONFIDENCE`, `BACKTEST_VAR`) and `desk-pnl`; shaped by `VarBacktesting` as in-tree; the days left out and the exceptions' driving desks are worded from the host's records and desk P&L delivery (decision 6.6 (5)) | `RiskSideBySideTest.theBacktestOfEveryGoldenNodeIsTheSameOnBothPaths` (heap tier; the side by side's lake now holds `desk-pnl`): 402 answers (134 scopes: every golden node and three words, to 09-29, 09-30 and the newest), **14,187 numbers, every field and bit equal**; 320 tested days at 0.99 and 320 at 0.975 (the node and its desks). The demo desk P&L has no exception on the two tested days (0 at each confidence): the counts are equal, the exception branch is not yet exercised by data. Refused in words on the engine path: records published before contract 1.6 (their dates named), a synthetic demo history, records that differ from the store | path available; default `in-tree` |
| Captures and compare (`POST /captures`, `GET /compare`, decision 6.6 (6)) | the figures from `node-var` (headline), `scope-contributions` with `node-pvar-components` (the child rows and their parametric columns), `scope-path` (worst 25, rounded vector, scenario dates, k); the capture's own fields Drishti's | `RiskSideBySideTest.theCapturesOfEveryGoldenNodeAreTheSameOnBothPaths` (heap tier): 246 pairs (3 dates x USD/EUR, every golden node with child nodes) **every field of the two captures equal** but the capture's id, time, owner and the run facts of its provenance (`computedAt`, `computeMs`, `cache`); the compare of each pair: no change at all; 82 compares with now equal on both paths. Refused on the engine path in words: 540 nodes whose parts are positions (captured in-tree), a lens other than the offered one | path available; default `in-tree` |
| `GET /scope/contributions`, the headline's parts block, the P&L path's part that lost most and the contributions' parametric columns of a **leaf node** (its parts are positions; lane G part 6) | `markets-pack` `scope-contributions` and `scope-var` with the positions as row sets; `scope-pcomponents` (new: each row-set part's parametric component against the set's own fit); the parts' key, label, size (market value, the marginal per 1m), attributes, order and masking the host's (`VarEnginePath.hostPositions`, `VarViews.position` without the vector) | `RiskSideBySideTest.theContributionsOfEveryGoldenNodeAreTheSameOnBothPaths` (heap tier): **1,572 answers, 0 refused (540 leaf-node answers refused before), every field equal USD and EUR**, risk measure and ES equal to the golden raw bits; `thePnlPathOfEveryGoldenNodeIsTheSameOnBothPaths`: **786 node paths, every field equal, 1,572 risk-measure/ES raw bits**; `theCapturesOfEveryGoldenNodeAreTheSameOnBothPaths`: **786 capture pairs, 0 refused, 0 differences, 262 compares with now equal**. **Mapped tier (MC-12): the engine reads each position as the hot file's float32 row, as in-tree: 0 position-part differences (542 before), asserted.** More positions than `max-parts` and parts of a scope that is not a node: refused in words |
| `GET /scope` at another offered confidence (`confidence`, `esConfidence` from the offered lists; also with a horizon) | `markets-pack` `node-var-horizon` and `node-pvar` with `lens-confidence`, `lens-es-confidence` (new; 0: the configured one) | `RiskSideBySideTest.theOtherConfidencesAreTheSameOnBothPaths` (heap tier): **1,572 node answers (0.975; 0.95/0.99; EUR 0.995/0.95; 0.975 10-day by sums), every field equal, 3,144 risk measure and ES equal to the in-tree raw bits; 1,572 parametric blocks, 28,296 numbers all within relative 1e-12**. A confidence outside the offered lists (the override, `es-confidence`) and matured items: refused in words |
| `GET /api/v1/risk/exposure/scope`, `/scopes/{scope}`, `/scope/profile` (bank, legal entities, counterparties, groupings; collateralised and `collateral=none`, `q`) | `counterparty-exposure` `exposure-summary`, `exposure-profile`, `grouping-collateral` | `ExposureSideBySideTest.theExposureOfEveryScopeIsTheSameOnBothPathsAndTheRecordedBits` and `.theUncollateralisedExposureOfEveryScopeIsTheSameOnBothPaths`: 204 + 408 answers, every figure, peak date, profile point, collateral term and trade count equal **on both tiers** (heap; mapped: the engine's `vector-tier: mapped`, float32 grouping matrices as the hot file, MC-12); heap: **560 engine figures equal to the recorder's raw bits** (the 8 recorded groupings; the recorder's BANK is its own 8-set bank, compared as answers only) | path available; default `in-tree` |
| Counterparty grain (`counterparty-summary`, for the Exposure Home and later the tree) | `counterparty-exposure` `counterparty-summary` (+ `LIMIT_ID`, `LIMIT`: the stored credit limit) | `ExposureSideBySideTest.theCounterpartyGrainIsTheSameAsEachCounterpartyScopeInTree`: 46 counterparty rows (two confidences) equal to each in-tree `CPTY:` scope, the same set of counterparties as the in-tree tree; both tiers | output available |
| `POST /api/v1/risk/exposure/pre-trade` (the exact method, LIKE a booked template) | `counterparty-exposure` `pre-trade`, `pre-trade-buckets` | `ExposureSideBySideTest.thePreDealCheckIsTheSameOnBothPaths`: 46 checks (each counterparty: a copy as it is, the opposite side at 100m into a named set): decision, set, limit, before, after, increment, use, status, every tenor bucket and the IMM EAD equal, both tiers. The route keeps the in-tree reading: buckets by tenor, use and EAD from whole-unit figures (the in-tree check reads the what-if's rounded figures). Refused in words: a proxy, a supplied MtM | path available; default `in-tree` |
| `GET /api/v1/risk/exposure/scope/contributions` by grouping, legal entity and asset; by the child of the bank or a counterparty | `counterparty-exposure` `exposure-contributions` (new), `scope-resolution` (new) with `exposure-summary`, `exposure-profile` | `ExposureSideBySideTest.theContributionsOfEveryScopeAreTheSameOnBothPaths`: 762 answers, 2,380 rows (every scope x exposure profile, EE, exposure profile, the EE at 1Y and 5Y, by asset reading each trade's paths, uncollateralised child): every field and row equal, both tiers. Refused in words: by counterparty (names are the host's), by trade (trade columns), `alone`, `profile`, a role with exposure access levels | path available; default `in-tree` |
| Role Home exposure panels (`ExposureHomeMeasures`: the exposure profile KPI, `home_exposure` with each counterparty's limit, the exposure exceptions) | `counterparty-exposure` `exposure-summary`, `counterparty-summary` | `ExposureHomesSideBySideTest` (two servers, `exposure.route` the only difference): the credit officer's 3 tables, 23 counterparty rows, every row equal, both tiers | path proven; behind `exposure.route`, default `in-tree` |
| `GET /api/v1/risk/exposure/tree` (groups, counterparties, groupings, the bank and legal-entity nodes: exposure profile, peak exposure profile and tenor, peak EE, EE line, flags, groupings, each counterparty's limit use) | `counterparty-exposure` `exposure-tree`, `exposure-tree-ee`, `exposure-run` (new); `counterparty-summary` at the limit's confidence when the tree's is another | `ExposureSideBySideTest.theTreeIsTheSameOnBothPaths`: the whole answer at the default and at 0.99, 5,448 values, every value equal, both tiers. The tree's shape, names, groups, reference groupings without paths, CSA labels, the viewer's rules and the data-quality flags (`PAST_MATURITY`, `MPOR_MISMATCH`: the host's reference) stay host-side. Refused in words: a role with exposure access levels | path available; default `in-tree` |
| Grouping and counterparty page figures (`ExposureFigures`, `EXPOSURE_ENGINE`: run, paths, figures, profile at the default and 99%, flags, `no-paths`) | `counterparty-exposure` `scope-resolution`, `exposure-run`, `exposure-summary`, `exposure-profile` (also at 0.99), `exposure-flags` (new) | `ExposureHomesSideBySideTest` (two servers): 100 pages as rendered (74 grouping pages with figures, the others `no-paths` or without the panel), every rendered field equal, both tiers | path proven; behind `exposure.route`, default `in-tree` |
| The audit line of the engine-path reads (`counterparty-exposure-view`: contributions, distribution) | `exposure-flags`, `exposure-run` beside the read | `ExposureSideBySideTest.theContributionsRouteWritesTheSameAuditLineOnBothPaths`: each path writes one line; date, run, view, q, collateral, exposure profile, peak exposure profile, sets, trades and what was read equal (the engine's adds `path=engine`, `version=engine`; no `hiddenSets`: the engine's book is the viewer's) | path available |
| `GET /api/v1/risk/exposure/scope/distribution` (histogram, quantiles, mean, share without exposure; `bands`: the path fan) | `counterparty-exposure` `exposure-distribution`, `exposure-histogram`, `exposure-fan` (new; param `bins`) | `ExposureSideBySideTest.theDistributionOfEveryScopeIsTheSameOnBothPaths`: 408 answers (every scope at the peak, at 1Y, 10 bins with the fan, uncollateralised at 99% at 5Y with the fan), 54,672 values, every value equal, both tiers | path available; default `in-tree` |
| `POST /api/v1/risk/exposure/what-if` (method `paths`: candidates copied from a booked trade or supplied paths, into a grouping or alone; method `addon`: the proxy) | `counterparty-exposure` `exposure-what-if`, `exposure-what-if-profile` (new; params `method`, `candidates`; the moved `ExposureWhatIfMath`, the addon's standardised exposure method factors as in-tree) | `ExposureSideBySideTest.theWhatIfIsTheSameOnBothPaths`: 163 what-ifs (the bank, every group and counterparty with the proxy at the default and 99%; each counterparty a copy into its set, half its opposite alone with a supplied MtM, both at once uncollateralised at 99%), 21,701 values, every field equal but the engine's name, both tiers. Refused in words: Arrow paths, a role with exposure access levels | path available; default `in-tree` |
| `GROUP:` scopes on every engine-path route (scope, profile, distribution, contributions, what-if) | `counterparty-exposure` param `groups` (new: GROUP, COUNTERPARTY rows from the host's group kind alone, `ExposureLoader.groups`); the engine resolves the scope by Drishti's scope words | `ExposureSideBySideTest.theGroupScopesAreTheSameOnBothPaths`: 23 groups, 230 answers (scope and profile collateralised, uncollateralised, at 99%; distribution with and without the fan; contributions by grouping and by asset), 5,428 distribution values, every field equal, both tiers | path available; default `in-tree` |
| `POST /api/v1/risk/exposure/pre-trade`: the proxy (asset class, notional, maturity) and the exact method with a supplied MtM | `counterparty-exposure` `exposure-what-if` (addon, paths with `MTM0`); the check's reference (the counterparty's sets seen, the limit and buckets, the run's flags) and decision rule stay Drishti's `ExposurePreDeal` | `ExposureSideBySideTest.thePreDealProxyIsTheSameOnBothPaths`: 69 checks (each counterparty: rates 250m 5Y, FX 40m 18M reversed with MtM 2m, a template with MtM 1m into its set), 14,660 values, every field equal but the check id and engine name, both tiers | path available; default `in-tree` |
| `POST /api/v1/risk/exposure/official` (the official record's figures) and `GET /official` (the record, `trades=true` with every trade's EE contribution) | `counterparty-exposure` `exposure-official`, `exposure-official-profile` (new; params `scopes`, `scope-members`: a hierarchy node's trades the host resolves), `exposure-trade-ee` (new); the record's structure, versions, store and published tables stay Drishti's | `ExposureHomesSideBySideTest` (two servers, `exposure.route` the only difference): **250 scopes (groupings, counterparties, groups, hierarchy nodes) and 8,022 trades' EE lines equal**, the engine server's record says `figuresFrom: engine`, both tiers | behind `exposure.route` (the capture follows the family switch); default `in-tree` |
| Captures and compare (`POST /captures`, `GET /compare?b=now`; decision 6.6 (6) as for risk measure) | `counterparty-exposure` `exposure-summary` and `exposure-profile` (at the asked confidence, 95% and 99%), `exposure-flags`, `exposure-by-grouping` (new), `scope-resolution`; the capture's own fields (kind, label, run, provenance, members, grid times) Drishti's | `ExposureSideBySideTest.theCapturesAndTheCompareAreTheSameOnBothPaths`: 148 captures (the bank, legal entities, groups, counterparties also uncollateralised at 99%, groupings) and 148 compares with now, 97,376 values, every field equal but the capture's id, time and run facts; `figuresFrom: engine` on each engine capture, both tiers | path available (`path=engine`); default `in-tree` |
| Kit cases of every `counterparty-exposure` output of exposure parts 2 and 3 | `tck/cases/counterparty-exposure/exposure-outputs-by-hand.yaml` (two paths, two groupings, a group; worked by hand) | `CcrKitIT`: the 8 new cases green (tree, tree EE, run, grouping and counterparty summaries, a group's resolution, summary, profile and flags, distribution, histogram, fan, contributions, both what-ifs, official figures and profiles, trade EE, by grouping); explain and workbook laws green for every counterparty exposure case | the gate's delivery, scan and margin-model/CSA coverage findings remain (Status, exposure part 3) |
| `GET /api/v1/risk/margin-model` (a grouping: both directions, by product and risk class, the version and its SHA-256, regimes, trades, missing trades, switches; an analytic scope) | `counterparty-exposure` `margin-model`, `margin-model-total`, `margin-model-product` (new), `margin-model-version` (new), param `margin-model-members` (new: the host's records of the scope, SCOPE, SENSITIVITY_ID); every input a lake table bound in `config/engines/counterparty-exposure.yaml`: `sensitivity-element` (the items of `position-input`'s SENSITIVITIES), `risk-factor`, `fx-spot`, `margin-model-parameters` (new kind of the counterparties-pack pack, lake table `collateral.margin-model-parameters`, one row a version, TEXT the file; test data the TOY file, `make_sensitivity_data.py`). The scope's records, the visibility and the CSA's terms stay Drishti's (`SimmData`); the answer is shaped as `SimmAnswer.result` (`SimmEnginePath`) | `SimmSideBySideTest` (one server, `margin-model.route` path per request): **76 groupings x (default, concentration off, concentration and HVR off) + BANK and DESK:DESK-RATES analytic = 230 answers, every field equal (every double to the bit), both tiers**; `BY_RISK_CLASS` compared row by row (the in-tree run lists the classes in its elements' first order, the engine path in margin model's order). Refused in words on the engine path: the hand-built examples, overrides, add-on terms or lines; `/groupings`, `/explain`, `/against`, `/versions`, the playground stay in-tree | path available (`margin-model.route`, `path=engine`); default `in-tree` |
| `GET /scope` override (a confidence outside the offered lists, `es-confidence`, `window`; VAR_GUIDE 18.5) | `markets-pack` `node-var-horizon` with `window`, `lens-confidence`, `lens-es-confidence`; `scope-scenarios` for the window's dates (`VarEnginePath.override`) | `RiskSideBySideTest.theOverridesAreTheSameOnBothPaths`: **1,572 node answers (0.98; ES 0.99; 0.97/0.985 on 100 days; EUR 0.96 on 250 days), every field and the override block equal, 3,144 risk-measure/ES raw bits, both tiers**. Refused in words: a scope that is not a node, with a horizon or the stress set; the parametric block of an override answer | path available; default `in-tree` |
| `GET /scope/contributions` of a leaf node over `max-parts` | `markets-pack` `scope-contributions` over every position (row sets); the largest `max-parts` by the host's gross size (`VarViews.largest` over `VarViews.Sizer`), the sums over all, a cut table's `sumComponent` the scope's risk measure as in-tree | `RiskMaxPartsSideBySideTest` (one server at `max-parts` 3): **786 answers, 540 cut, every field equal, both tiers** | path available; default `in-tree` |
| `GET /scope/contributions` of an ad-hoc scope or basket whose parts are positions (not a node) | `markets-pack` `scope-contributions` with the scope's positions as row sets; labels, sizes, order and masking the host's (`VarEnginePath.hostPositions` over any resolution) | `RiskSideBySideTest.theContributionsOfEveryScopeKindAreTheSameOnBothPaths`: **132 answers (3 dates x USD/EUR, the scope kinds and ad-hoc lists), every field equal, both tiers**; 18 refused in words (expressions of two or more terms: parts are terms; a single trade) | path available; default `in-tree` |
| Figures on the system-basket and position pages (`VarFigures`, `VAR_ENGINE`: the headline of the row set; a basket's positions and a position's trades with standalone, component and incremental risk measure and their share, the splits by product, currency and direction; a position's book risk measure and its component in its book; the P&L series) | `markets-pack` `scope-var` (headline of the row set), `scope-contributions` over the host's parts (new host class `VarEngineParts`: the in-tree parts, `max-parts` cut, attributes and masking, no vector read; each part a row set of the engine's index), `scope-path` (series) | `ConsumersSideBySideTest` (two servers, `var.consumers.route` the only difference): **28 system-basket and 15 position pages equal as the view answers them** (with the 10 desk and 4 legal-entity pages and the 2 report runs: 59 answers, 22,868 page items, 0 differences), mapped tier | path proven; behind `var.consumers.route`, default `in-tree` |
| Zero copy (3a): the host's float32 rows handed to the engine | host `VectorViews` (kernel API) asked by `LakeInputs` through `KindData.vectorView`; domain `VarVectorViews` serves the open date's hot-file matrices (`float32-rows`: positions, trades, ids, scenario dates, pieces) read through the mapping's reader count; engine `HostRows` swaps them in at `VarBook.withFloat32Rows(Vectors, Vectors, ids, ids)` when ids, width and dates are the book's own (else it builds them, as before) | drishti-<app> `VarHotFileTest.theHostsOwnRowsSwappedInAreTheBuiltRowsToTheBit`; `ConsumersSideBySideTest -Dsbs.zero-copy=on`; `RiskSpeedCheckTest -Dspeed.zero-copy=on` (figures of every node, the tree and 200 leaves equal between the paths at 100,000 positions) | behind `var.zero-copy` (engine option `zero-copy`), default `off` |
| the rest of 6.3 | | | |

## 5. Risks

- Inputs arrive through the engine API's `Inputs` (columns) instead of `DataNode` documents, through new intake code (F2): step 3 compares
  raw bits scope by scope before any route changes.
- Speed and memory (F3): a heap copy per visibility cannot meet step 4a; the engine changes come before the speed step, not after it.
- Two loaders and one native library (F7): proven at step 2, measured at step 4a.
- Scope: the outputs of step 4b are most of the R2 work; the deletion waits for them. No route stays in-tree past step 6 (MC-1).

## 6. Fable review (2026-11-22)

Read only: nothing was built or run. Read against `DRISHTI_<APP>_DESIGN.md` and `ENGINE_INTEGRATION_DESIGN.md` (on `wip/i7b-products`; they
are not on `i8/develop`), drishti-<app> `develop` `c7c623e`, drishti-engine `develop` `a3196c0`, Drishti `i8/develop` `d8a6b8e4d`.

**Verdict: GO WITH CHANGES.** Steps 0 to 4 are additive and may start. Steps 5 and 6 (the switch and the deletion) are NO-GO until the
must-change list is in the plan and green. The order (nothing deleted before the side by side) is right; the plan is too thin on what the
engine cannot answer yet, on speed, and on everything outside the two route families.

### 6.1 Facts the plan does not state

| # | Fact | Where |
|---|---|---|
| F1 | Every drishti-<app> commit is `wip: unbuilt`. `RiskRecorder.java` has never run: `tck/recorded` holds harvested goldens only (whole units, with Drishti's bits for node and basket risk measure and ES); there is no `tck/data`. The counterparty exposure reference is compared within a float32 tolerance, "never as bits". Parametric, stressed, 10-day, backtest, period statistics, what-if and reports have hand cases only | drishti-<app> `tck/`, the split recorder folder |
| F2 | The engines are a new assembly over the calc classes (`VarBook`, `VarMath`, `ParallelSums`). They do not use `VarService`, `VarLoader`, `VarIntake`, `VarTier`, `VarHotFile`, `VarSelection`, the shard classes or `VarIntraday`. The intake is new code, and K5 is not done (`DataNode` and about 30 other host types still parked in `hostcompat`) | `risk-engine-market/.../MarketDay.java`, `MarketBooks.java`; `java/SPLIT_EXEMPTIONS.md` |
| F3 | Vectors are copied at the seam and again in the book: `Arrays.copyOf(values, length)` per row into a heap map (`MarketDay` 213, `CcrDay` 120), then `new double[]`/`clone()` in `MarketBooks` (79, 109). One book is built per (set, window, currency, **visibility signature**). No mapped tier. BENCHMARK 4.8 runs 1,000,000 positions in a 6 GB heap; one heap copy of those vectors is about 4 GB | as F2 |
| F4 | Outputs are by hierarchy node and system basket. There is no output for a scope expression (`BANK - DESK:RATES`), a personal or ad-hoc basket (the 50,000-position basket of BENCHMARK 4.3), the P&L path, matured items, history, currencies, hints, tree, matrix, compare, captures, contributions by attribute, the MR cube headline/detail/history, exposure distribution/contributions/tree/what-if, margin model `against`, regulatory-capital/margin-model/risk-measure playground estimate and recipes, correlation and beta. Capabilities are `[explain, workbook]` only: no `Partitioned` (cluster shards, `VarShardController`), no `Incremental` (intraday) | `markets-pack.engine.yaml`, `counterparty-exposure.engine.yaml` |
| F5 | 68 of the 161 `domain-service` main classes stay, and about 60 of them compile against the half that is deleted (`VarService`, `VarBook`, `VarViews`, `VarDate`, `OrdinalSet`, `ExposureService`, ...). The plan has no step for them (design D4, lane E15) | list in 6.3 |
| F6 | Three classes were added after the freeze commit `3813b8735` and exist in neither the plan nor drishti-<app>: `VarHomeMeasures`, `VarHomeBacktest`, `ExposureHomeMeasures` (role homes) | `domain-service/.../var`, `/exposure` |
| F7 | drishti-<app> builds one JAR per line (`drishti-<app>-market-<v>.jar`, `drishti-<app>-counterparty-exposure-<v>.jar`, products `drishti-<app>-market`, `drishti-<app>-counterparty-exposure`; CHANGELOG "owner, 2026-11-22"). The plan's step 1 merges them again. README and `FileLicence`'s example say product `drishti-<app>`. With two JARs the kernel and its OpenBLAS binding (bytedeco) load in two class loaders; a JVM loads one native library in one loader only (not tested here) | drishti-<app> `java/risk-engine-*/pom.xml`, `README.md`; `kernel/drishti-engine-host/.../FileLicence.java` |
| F8 | The exposure routes are `/api/v1/risk/exposure/*`, not `/api/v1/counterparty-exposure/exposure/*` (step 5) | `ExposureController` |
| F9 | `engines/changes/.../ChangesEngine.java` implements `com.ash.drishtiplatform.api.engine.Engine` inside the Drishti repository (outside the reactor): step 6's guard must scan reactor modules, or it fails on it | `engines/changes` |

### 6.2 Must change (before step 5; shortest list)

1. **Coverage table, and no partial deletion.** Add to the plan one row per route of the 15 controllers and per kept class of 6.3: the
   engine output or capability that answers it, or "dropped, owner agreed". Replace the Risks line "any route not covered stays in-tree":
   a route that stays keeps `VarBook` and `VarService` alive, which is two engines in one release. Step 6 starts only when the table has
   no empty cell. Today's gaps are F4; each needs an output in drishti-<app> first (scope and ad-hoc basket asks, path, tree, matrix,
   compare, captures, cube, exposure tree/what-if, correlation, beta, `Partitioned`, `Incremental`).
2. **Bits, not "within one".** Step 3 is exact raw bits for every scope of every case, in one JVM; a scope that differs is named and
   stops the plan (delete "the within-one count"). Widen the corpus beyond the goldens: scope expressions and ad-hoc sets (1, 50, 50,000
   positions), parametric (equal and EWMA), stressed and 10-day (both methods), components, what-if, backtest, period statistics
   (112,041,646), reports, regulatory capital, margin model, exposure summary/profile/pre-trade; each under at least three visibilities (all, one desk, one
   legal entity), heap and mapped tier, 1, 4 and 24 threads, Java and OpenBLAS (OpenBLAS at today's 1e-12 rule, recorded apart).
   Workbooks byte for byte. BANK 167,372,692 / 210,131,972 and DESK:RATES 74,633,680 / 79,246,576 asserted by name.
3. **Run the recorder first.** Step 1 includes: build Drishti at the freeze commit, run `RiskRecorder`, commit `tck/data` and the
   raw-bit cases for market risk and counterparty exposure, and drop the word "unbuilt". The plan's section 1 row "every double as its raw bits" is true
   only after that. The three post-freeze classes (F6) are covered by step 3, not by the recorder.
4. **A speed step before deletion (EN-49).** New step between 4 and 5: `engine tck bench` and `var_bench.py` on the side-by-side
   branch, in-tree against engine, at 200,000 and 1,000,000 positions (one heavy job at a time): first open cold and warm, p50 within 5%,
   p99 at 16 callers and bytes per ask within 10%, peak memory within 5%, 1,000,000 at `-Xmx6g`; `VarTierBenchmark`,
   `ExposureTierBenchmark`; figures into `BENCHMARK.md`. It cannot pass with F3: the engine must take vectors without a copy (the sink's
   array handed over once, or its own mapped file as today's hot file) and must not build a book per visibility (one shared book with
   the visibility applied as a selection, `access.isolation: shared` with the kit's laws, EN-47).
5. **Step 5 covers every kept class, not two route families.** regulatory capital, margin model, MR cube, sensitivities, regulatory, stress window,
   system baskets, playgrounds; the pivot provider and lens, Flight form, PV stream, ready rule, caches, capacity figures, role homes,
   explainers, why panels, trade links, approvals, shard classes (6.3). Each is rewired, or deleted with the reason, in the commit that
   makes it compile without the engine half.
6. **Packs and the other module.** `markets-pack/pack.yaml` (`var-engine`), `counterparties-pack/pack.yaml` (`exposure-engine`) and
   **`modules/market_data/packs/market_data/pack.yaml` (`correlation-engine`: `correlation-result`, `equity-beta`)** are reactive
   blocks on the deleted classes; they become `uses.engines`, generated by `tools/packgen/<domain>/make_packs.py`. Correlation and beta
   need an output or their own JAR (design section 12) before step 6.
7. **Risk off is a step with a test.** With `lib/engines` empty and the domain module on: the server starts; every risk route answers
   one sentence naming the missing engine (not 404, not 500); menus, mnemonics, role-home tiles, pivot and BI measures, Flight forms,
   alerts, ready rules, caches and capacity lines of risk are absent; no figure is served from a stored copy as if live.
   Extend `test_engine_off_everywhere.py` and the drop-in lane; the same with one of the two engines absent, and with a licence that
   does not grant the product (ENG-1014).
8. **JAR and licence, decided once.** Follow the owner's line isolation: one JAR and one product id per line, as the repository builds
   today; remove "step 1 adds the merged-JAR module" (or record the owner's word for merging). Then: one product-id spelling in the
   descriptors, README, `FileLicence` and the drop-in licence file; a test that both JARs loaded together give `linear-algebra: native`
   in both (F7) or the plan says which falls back and the speed step is run that way; `LineOfBusinessIsolationTest` green; the empty
   liquidity and climate modules produce no JAR and register nothing.
9. **Rollback written per step.** Steps 0 to 4: revert the commit, nothing in production code changed. Step 5: one switch per route
   family (in-tree or engine) so a family is put back without a revert, removed in step 6. Step 6: one commit per package group in
   dependency order, each green on its targeted tests, tagged before the first (`pre-r2-cut`); after it the only way back is the tag.
   Step 7 before the drill, not after.
10. **Tests and documents in the same commit as the code they describe**: sections 6.4 and 6.5 become rows of the step table.
11. Small: F8 (route name); F9 (guard scope); the design documents merged to `i8/develop`; the goldens' new home named (their
    classes move to drishti-<app>, so `VarGoldenMatrixTest`, `SystemBasketGoldenTest`, `HierarchyGolden`, `HierarchyEquivalenceTest`
    in Drishti are rewritten in `drishti-modules-it` over the host with the expected files copied unedited).

### 6.3 Callers the plan does not name

Under `modules/<domain>/java/domain-service/src/main/java/com/ash/drishtiplatform/framework/domain/` unless a path is given.

| Group | Files |
|---|---|
| Role homes (post-freeze) | `var/VarHomeMeasures`, `var/VarHomeBacktest`, `exposure/ExposureHomeMeasures`; `kernel/drishti-server/.../server/home/` reads them |
| Figures on screens | `var/VarFigures`, `exposure/ExposureFigures` (moved, but registered as `ViewAugmenter`), `var/VarTradeLinks`, `exposure/ExposureTradeLinks`, `var/VarWhyPanels`, `var/VarNumberExplainer`, `exposure/ExposureNumberExplainer`, `exposure/ExposurePreDealExplainer` |
| Admin and sizing | `var/VarCaches`, `exposure/ExposureCaches` (`CacheGroup`), `var/VarCapacityFigures` (`CapacityFigures`), `kernel/.../capacity/planner.yaml`, `drishti.py admin capacity-workbook` |
| Cluster | `var/VarMeasure` (`ShardedMeasure`), `var/VarShards`, `var/VarShardRows`, `var/VarShardController`, `var/VarNodeParts` |
| Kinds | `var/VarPositionsProvider`, `var/VarSystemBasketsProvider` (`KindProvider`), `var/VarMatrixLake`, `var/VarMatrixController` |
| Jobs and rules | `var/VarReadyRule`, `var/VarPvStream`, `var/VarPvStreamPlugin`, `var/StressWindowApprovals`, `var/VarReportApprovals`, `var/VarReportSignoff`, `config/alerts/platform-alerts.yaml` |
| Pivot and BI | `var/VarPivotProvider`, `var/VarPivotLens`, `var/VarPivotCodes`, `var/MrCubeExtras`, `var/MrCubeController` |
| Saved content | `var/VarSaved`, `var/VarBasketEdit`, `var/VarBasketDelete`, `var/VarSystemBasketEdit`, `var/VarBasketController` |
| Wiring | `VarConfiguration`, `ExposureConfiguration`, `FrtbConfiguration`, `SimmConfiguration`, `MrCubeConfiguration`, `VarRegulatoryConfiguration`, `BankingAutoConfiguration`; `META-INF/drishti/engines.yaml`, `moved-classes.properties`, `resources/engines/*.yaml`; `modules/<domain>/module.yaml` (`compute.engines`, `java.jars`), `modules/<domain>/pom.xml`, `modules/<domain>/java/kernel-internals.txt` |
| Kernel | `kernel/drishti-server/.../nativelib/NativeLibraries.java` and `resources/engines/openblas.yaml` (stay, over `Engine.notes()`), `server/playground/{ExportSizing,PlaygroundTemplate,PlaygroundWorkbook,SeriesLayout}.java`, `application.yaml`, `kernel/drishti-api/.../resolution/ModuleLayout.java`, `config/engines/{var,exposure,regulatory-capital-sa,margin-model,sensitivities,cube,openblas}.yaml`, `modules/<domain>/lakes/official-results.yaml` |
| Other modules | `modules/market_data/packs/market_data/pack.yaml` and its `correlation-result`, `equity-beta` contracts; `modules/trading/.../TradingStandIn.java` (test) |
| Console | `drishti-console/plugins/<domain>/risk_api.py`, `routes/{var,var_regulatory,exposure,regulatory-capital,margin-model,cube,play,matrix}_routes.py`, `static/js/drishti_exposure-explorer.js`, `core/backend.py`, `core/facts.py`, `web/templates/admin/_native_banner.html`, `_health_body.html`, `modules/<domain>/console/plugin.yaml` |
| Tools | `tools/{varcli,expcli,frtbcli,simmcli,pivotcli}.py`, `tools/bench/{var_bench,users}.py`, `tools/counterparty-exposure/{whatif_api_parity,record_whatif_parity}.py`, `tools/lake/{demo,maintain}.py`, `tools/packgen/<domain>/*`, `tools/packgen/{var,counterparty-exposure}/*`, `tools/pvgen/*` (moves), `tools/drillkit/{container_smoke,explain_hammer,lake_cache}.py`, `tools/docs/shots/{_risk,t25,t29}.py`, `tools/module_layout.py`, `tools/domain_strings.py`, `tools/xlsx_before_after/capture_patch.py` |
| Benchmarks | `testing/drishti-benchmarks/.../ManyScopeBenchmark.java`; `VarTierBenchmark`, `VarScaleBenchmark`, `ExposureTierBenchmark`, `ColumnHierarchyBenchmark` (domain tests; BENCHMARK.md 2.5 runs them by name) |

### 6.4 Test impact

| Tests | Count | Fate | Breaks on |
|---|---|---|---|
| Domain tests whose class is in drishti-<app> (`domain-compute` all; `domain-service` unit tests of moved classes, the four goldens, `ExposureParityTest`, the benchmarks) | 85 of 166 | **deleted in Drishti at step 6** (they live in drishti-<app>); the four goldens and the two parity files rewritten over the host (must-change 11) | package `com.ash.drishtiplatform.framework.<domain>.*`; resources `var/golden-matrix.json.gz`, `var/hierarchy-golden-2026-09-30.json`, `var/system-baskets-golden-2026-09-30.json`, `var/whatif-parity.json`, `counterparty-exposure/reference.json`, `counterparty-exposure/whatif-parity.json`, `margin-model/margin-model-toy.yaml` |
| Domain API tests on the harness (`VarApiTest`, `VarHierarchyApiTest`, `VarCurrencyApiTest`, `VarIntradayApiTest`, `VarParametricApiTest`, `VarStressApiTest`, `VarStressWindowApiTest`, `VarRegulatoryApiTest`, `VarPlaygroundApiTest`, `VarExplainApiTest`, `VarBasketSheetApiTest`, `VarSystemBasketApiTest`, `VarMatrixApiTest`, `VarPivotApiTest`, `VarMrCube*Test`, `VarShard*Test`, `VarPvStream*Test`, `VarReadyRuleTest`, `VarOfficialBi*Test`, `Var*RiskEditionTest`, `Exposure*ApiTest`, `ExposureOfficial*Test`, `FrtbApiTest`, `SimmApiTest`, `VarWhyScenarioCardTest`, `VarResourcesSoakTest`, ...; fixtures `BankingTestHarness`, `BankingTestServer`, `VarLakeFixture`, `VarPvFixture`, `VarHierarchyFixture`, `ExposureLakeFixture`, `VarIntradayLake`) | about 80 | **stay, rewired**: the harness copies the Risk JAR(s) into a `@TempDir` lib folder and writes the engine files. Expected values unedited. The largest test item, with no row in the plan | no JAR on the class path; `VarSiteEngineFileTest`, `VarLensSettingsTest`, `VarShardingSettingsTest` (`var.yaml` keys); `VarComputeFirstGuardTest` (scans moved sources); `VarInstalledModuleRestartTest`, `EditionShardClusterTest` (module jar names: check `drishti-compute-<domain>.jar`) |
| Engine lists and counts | | **stay, expected lists change** | `BankingEngineCatalogueTest` (`containsExactly("var","exposure","sensitivities","regulatory-capital-sa","margin-model","cube")`); domain `server/engines/{EngineApiTest,EngineFilesTest,EngineRegistryTest}`, EngineClusterTest, `CacheAdminTest`, `HealthApiTest`, `capacity/CapacityControllerTest`, `PlatformMetricsApiTest`, `BankingModuleOffTest`/`OnTest`, `BankingBindingsTest`, `TokenScopeGuardTest` (`token-scopes.yaml` routes); kernel EngineCatalogueTest, `KernelWithoutModulesTest`, `modules/ModuleGateFilterTest`, `nativelib/NativeLibrariesTest`, `playground/LibreOfficeRecalc`; `kernel/drishti-api` `ModuleLayoutTest`, `ModuleOverridesTest`; `kernel/drishti-packs` `ModuleSettingsSiteSetsTest`; `kernel/drishti-registry` `AccessRegistryTest` |
| Architecture guards and allow-lists | | **stay, lists edited in the deleting commit** | `testing/drishti-it`: `ArchitectureRulesTest`, `OneGrammarRulesTest`, `ServerJarHoldsNoModuleTest`, `src/test/resources/flat-harness-tests.txt`, `count-only-caches.txt`; `testing/drishti-modules-it`: `ModuleArchitectureRulesTest`, `PackagedPackLifecycleTest`, `PackagedServer`, `PackagedVarGoldenTest`, `ModuleSettingsTest`, `ModuleEngineFilesTest`; `modules/<domain>/java/kernel-internals.txt`; the new guards of step 6 |
| Console pytest and browser | about 60 files | **stay**; route tests on `engine_fakes.py`/`engine_standin.py` are unchanged only if the aliases keep the JSON shapes (prove it: one shape test per route against the engine); live stacks (`var_stack.py`, `trade_grain_stack.py`, `conftest.py`) must put the JAR(s) in the stack's `lib/engines` | `test_var_*` (16), `test_pvar_*`, `test_exposure_*`, `test_pre-trade_browser`, `test_regulatory-capital*`, `test_margin-model`, `test_cube`, `test_matrix*`, `test_play*`, `test_stress_window_*`, `test_blas_switch_browser`, `test_native_banner`, `test_native_select_guard`, `test_capacity_*`, `test_engine_off_everywhere`, `test_engine_pages_*`, `test_engines_browser`, `test_engines_per_app`, `test_engine_help_pages`, `test_engine_figures`, `test_admin_engines_budget`, `test_arrow_bench_var_browser`, `test_role_home_browser`, `test_home_*`, `test_release_from_other_folder` (the release must carry the JARs), `test_settings_catalogue`, `test_no_relative_paths`; answers `tests/answers/bootstrap-{all,finance,risk}.json` (engine ids and routes); `elements/risk-screens.test.mjs` |
| Visual snapshots | 40 PNG | **stay**; pixel-equal, a changed snapshot is a changed number or message | `tests/snapshots/{var-bank,var-desk,var-basket,exposure,regulatory-capital,margin-model,home,home-risk,home-market,home-markets,home-trading}/` |
| Tools tests | | **stay, rewired**; `test_pvgen.py` moves | `tools/test_{varcli,expcli,frtbcli,simmcli,enginescli,dataloadcli,contracts,domain_strings,module_layout,exports_offer_jsonl,generators_write_jsonl}.py`, `tools/packgen/var/test_stress_data.py`, `tools/lake/test_maintain_{rows,admin}.py`, `tools/pvgen/test_pvgen.py` |
| Drill | | **edited before the drill, not during** | `tools/drillkit/affected-map.txt` lines 18 to 23 (paths `domain-compute`, `domain-service`), `test_affected.py`, `test_drill_lanes.py`, `container_smoke.json`/`.py` (the risk measure golden through the API), `dropin.json`/`dropin.py` (add the Risk JARs and the goldens, design 0.11), `tools/drill-budgets.txt`, `drill-known.txt`, `drill-java25.txt`; `GATE_CONSOLE` in `tools/drill.sh` keeps its files (they are the doc gates of 6.5) |
| Recorder | | drishti-<app>; must-change 3 | `record.py` names `modules/<domain>/java/domain-service`, `domain-compute`, `testing/drishti-testkit` at `3813b8735`: it runs against that commit, never against the cut tree |

### 6.5 Document impact (each updated in the commit that changes what it describes)

| Documents | Change |
|---|---|
| `modules/<domain>/guides/VAR_GUIDE.md`, `EXPOSURE_GUIDE.md`, the regulatory capital guide, the margin model guide, `REGULATORY_VAR_REPORTING.md` | method sections move to drishti-<app>; Drishti keeps screens, commands, configuration and a link (design 5.4, D7) |
| `docs/admin/CONFIGURATION.md` (generated), `tools/settings_schemas.yaml`, `tools/settings_catalogue.py`, `kernel/.../application.yaml` | the keys of `var.yaml`, `exposure.yaml`, `regulatory-capital-sa.yaml`, `margin-model.yaml`, `sensitivities.yaml`, `cube.yaml`, `openblas.yaml` become `markets-pack.yaml` and `counterparty-exposure.yaml` options, old keys listed as aliases; regenerate |
| `docs/guides/CLI_REFERENCE.md`, `API_REFERENCE.md`, `tools/api_docs.yaml` | the `var`, `exp`, `regulatory-capital`, `margin-model` commands; routes now aliases; `/api/v1/engines/{id}/...` |
| `docs/guides/ADMIN_GUIDE.md`, `OPERATIONS_GUIDE.md`, `CLUSTER_GUIDE.md`, `BUILD_GUIDE.md`, `DEVELOPER_GUIDE.md`, `IDE_GUIDE.md`, `DATA_GUIDE.md`, `DATA_LAKE_GUIDE.md`, `FLIGHT_GUIDE.md`, `PVF_LOADING.md`, `USER_GUIDE.md`, `bi/{PIVOT,PIVOT_SCALE_AND_CUBES,GROUPINGS_AND_ANALYTICS}.md`, `docs/DEPLOYMENT_AND_QA_GUIDE.md` (and its PDF) | engine files, `lib/engines`, the licence line, the install order with drishti-<app>, module paths |
| the architecture documents (ARCHITECTURE, DATA_ARCHITECTURE, KERNEL_AND_MODULES, LENSES, LIFECYCLE, TEST_HARNESS and the plans that name the engines), `kernel-and-modules/examples/domain/{module.yaml,console/plugin.yaml,project-mapping.txt}`, `capital-parameters/margin-model.yaml`, `HOW_IT_FITS.md`, `compute/drishti-compute/README.md`, `modules/<domain>/docs/README.md`, root `README.md` (counts from the file system) | class and module names, line counts, what the domain module holds |
| `docs/admin/BENCHMARK.md` | 2.4, 2.5 commands (`VarTierBenchmark`, `VarScaleBenchmark`, `ExposureTierBenchmark` leave Drishti); the speed step's figures; `tools/bench/results/*.jsonl` kept as the reference |
| Help | `drishti-console/plugins/<domain>/help.yaml`, `modules/<domain>/docs/help.yaml`, the help.yaml of the markets-pack, counterparties-pack and trading packs, `modules/market_data/packs/market_data/config/help.yaml`, `drishti-console/config/help.yaml`, `config/docs-features.yaml`, `tools/docs/guide_data.yaml`, `docs/knowledge/{risk,data}.md`, `glossary.yaml` |
| Packs and contracts | `modules/<domain>/packs/{markets-pack,counterparties-pack}/guides/*.md`, `README.md`, `contracts/{scenario-values,result-vector,fx-scenario,measure-limit,measure-result,profile-path,profile-result}.contract.yaml`; `modules/market_data/.../{correlation-result,equity-beta}.contract.yaml`, `guides/market_data.md`; `docs/contracts/**` (generated: `tools/contracts.py docs`), `tools/packgen/<domain>/{make_docs.py,kept/markets-pack.yaml,readme/*.intro.md}` |
| Tutorials and screenshots | `docs/tutorials/16-*.md`, `17-*.md` and the CLI lines of every risk measure and exposure tutorial; `tools/docs/shots/{_risk,t25,t29}.py`; screenshots retaken only where a message or menu changed |
| Other READMEs | `plugins/drishti-plugin-kafka/README.md`, `plugins/drishti-plugin-lake/ICEBERG_CONNECTOR.md` (name domain classes); drishti-<app> `README.md` (its status line still says K1, "the code moves at K3") and `CHANGELOG.md` |
| Gates that fail until the above is done | `drishti-console/tests/test_docs_{api_endpoints,error_codes,gates,help_map,pdfs,placeholders,plugins,ready_example,rot,settings}.py`, `test_help.py`, `test_help_links.py`, `test_help_configuration.py`, `test_help_developer.py`, `test_tools_guide.py`, `test_engine_help_pages.py`, `test_settings_catalogue.py`; `tools/settings_catalogue.py --check`, `tools/contracts.py check` and `docs --check`, `tools/testdata/sample_docs.py --check`, `tools/api_docs.py check-python` and `check-java`, every `make_*.py --check`, `tools/test_readmes.py`, `tools/docs/help_map.py`. Run `tools/drill.sh --gate` after steps 2, 5 and 6 |

### 6.6 Owner decisions (2026-11-27, through the lead)

1. **Reporting currency is a setting**: `drishti.module.<domain>.var.reporting-currency` (`DRISHTI_VAR_REPORTING_CURRENCY`; `module.yaml`
   settings, so Admin -> Modules -> domain -> Settings lists it), **USD as shipped**; an installation chooses its own (the owner's: CAD).
   A request naming no `ccy` is answered in it on both paths; stressed risk measure stays USD (the stress set's own currency). Built in lane G;
   goldens and acceptance figures unchanged (USD).
2. **Convert first, then compute** (limit use divides the converted-book risk measure; a system basket's limit is converted; sums are the
   converted book). **Built on both paths (owner OK 2026-11-27, lane G part 3)**: one rule, in `VarService.scoped` (the per-currency
   totals' `inCurrencyVector` is gone: every currency sums the date's book converted to it, trade by trade) and in the engine's
   `MarketScopes.summed` (`scope-var` and every row-set output read the converted book; `basket-var` converts the limit as `scope-limits`
   does). Re-recorded, exactly the cases it moves, USD untouched (167,372,692 / 210,131,972 and every USD case as recorded):
   - `PackagedVarGoldenTest` (the server on packages, mapped tier): 9 EUR answers, 250 window, two whole units each (golden before ->
     server after): 2026-09-28 `NODE:LEGAL~LE-NY` ES 187,143,625 -> 187,143,627; `NODE:LEGAL~LE-NY/DESK-CREDIT` ES 258,116,069 ->
     258,116,071; `NODE:LL~LL-0005` risk measure 166,163,956 -> 166,163,954; `NODE:MGMT~DESK-CREDIT` ES 258,116,069 -> 258,116,071;
     `PORT:PF-CREDIT-DESK` ES 258,116,069 -> 258,116,071; `PORT:PF-LE-NY` ES 187,143,625 -> 187,143,627; 2026-09-29 `NODE:LL~LL-0005` risk measure
     165,676,375 -> 165,676,373; 2026-09-30 `NODE:LEGAL~LE-NY` ES 185,400,215 -> 185,400,217; `PORT:PF-LE-NY` ES 185,400,215 ->
     185,400,217 (`RE_RECORDED` in the test). The golden file itself is unchanged: it is the flat test's converted book on heap rows
     (`VarGoldenMatrixTest` green), and the engine's figures are its bits; the server's mapped tier converts its float32 rows (MC-12).
   - The engine's `basket-var` (`tck/recorded/markets-pack`, `MarketRecordedIT` green): the six EUR cases (3 dates x 509/250), LIMIT and
     LIMIT_USE of the 28 baskets only (336 cells), e.g. 2026-09-28/509 `PF-ASHA-UNWIND` limit 1,800,000.00 (USD, 0x413b774000000000) ->
     1,552,969.19 (EUR, 0x4137b24930d95e42), use 0.7721 -> 0.8950; every other recorded bit unchanged.
   Side by side on the heap tier: every route in EUR and CAD equal to the bit (headline, tree, contributions, path, horizons, scope
   kinds, what-ifs). On the default mapped tier the in-tree book is converted from float32 rows, and so is the engine's (MC-12,
   `vector-tier: mapped`): every route in EUR and CAD equal to the bit there too, the EUR nodes against the in-tree exact figures. The intraday tests' incremental-against-full-reload comparison in another
   currency (`VarIntradayApiTest`, its Risk-edition subclass, `VarPvStreamTest`) now reads the converted book: its rows are a few
   millionths apart (5.7e-6 at most: float32 USD rows on a full reload, the batch's own figures incrementally) and the fixture's CAD
   figures sit on half units, so the API's whole units may tie either way: those tests compare the exact vectors to the cent (every
   node) and the API's whole units within one unit in EUR/CAD; USD stays exact.
3. **Backtest zone under 250 days = the scaled regulatory light** (`Backtest.light`: green to round(4 x days/250), amber to round(9 x
   days/250)), as the engine: built in-tree (`RegulatoryProperties.Backtesting.zone(exceptions, days)`, `VarBacktesting`); 250 days or
   more, the configured counts. `VarRegulatoryApiTest` (25 days) now expects the scaled light.
4. **Parametric risk measure within relative 1e-12** (owner OK 2026-11-27): the engine's `node-pvar` is accepted within relative 1e-12 of in-tree
   (the normal quantile's exp and log may differ in the last bit); historical risk measure and ES stay bit-exact. Built behind `<engine>.route`: the
   headline's parametric block of a node (offered lens) and the tree's parametric cells from `node-pvar` (which now also carries
   `SKEW`, `EXCESS_KURTOSIS`, `Z_ES`, `ES_FACTOR`, `K`, `SCENARIO_SET`, `LAST_DAY`), shaped by Drishti's `VarParametric` as in-tree.
   `RiskSideBySideTest.theParametricFiguresOfEveryGoldenNodeAreWithinRelative1e12OnBothPaths` (heap tier): 2,358 blocks (1,572 headline
   blocks + 786 tree cells), **32,226 numbers, all 32,226 within relative 1e-12**, every word equal. The P&L path's block and normal
   curve of a node followed, with the contributions' parametric columns and totals of its children (lane G part 4: 246 + 246 blocks, 768 rows;
   and their matrix (234; 123,706 numbers in all, all within), and the headline's block through a horizon or the stress set (1,441
   blocks, 25,938 numbers, all within). Still in-tree only: a block of a scope
   that is not a node.

5. **Backtesting publishes both confidences** (owner 2026-11-27): the official record (`risk-results/official-results`, contract 1.6;
   the pack contract `official-results` 1.3, additive) also carries `BACKTEST_CONFIDENCE` and `BACKTEST_VAR`: the first backtest confidence
   other than `CONFIDENCE` (0.975 as shipped) and the node's 1-day risk measure at it from the same vector (the in-tree record's `varAt`).
   `VarPublisher`, `VarOfficial.row`, VAR_GUIDE section 19 and the contract pages
   (`docs generate`) follow, and the BI table `domain.market_risk_var_official` lists them (lane G part 6: the lake `official-results` promotes the two columns; before, the table asked for columns the lake did not promote, so it fell back to reading documents one by one, which did not answer the first date: its bank risk measure read 0; that fallback is left to the BI owner). The engine's `var-history` reads the two columns; `backtest`/`backtest-days` test each node at the record's
   confidence and at `BACKTEST_CONFIDENCE`. `GET /backtesting` behind `<engine>.route` (`path=engine`): the engine's figures shaped by
   `VarBacktesting` as in-tree. Records published before contract 1.6 (no `BACKTEST_VAR`): **the engine path refuses in words, naming
   those dates** (the host cannot recompute a published record; in-tree answers them from its store).
6. **Compare and captures stay Drishti's** (owner 2026-11-27): a capture's own fields (provenance, data version, label, kind, members,
   the lens's words) are the host's; its figures come from the path `<engine>.route` selects (`POST /captures?path=engine`: the headline,
   the child contributions, the P&L path's worst scenarios, rounded vector, scenario dates and k from the engine; `figuresFrom: engine`
   on the capture). `GET /compare?b=now&path=engine` reads now from the engine. A lens other than the offered one and a scope whose
   parts are positions or terms are refused in words on the engine path (captured in-tree).

### Status, speed lane S2 (engine side; handed over 2026-11-28 11:4x; branch `r2/speed-engine` in drishti, drishti-<app> and drishti-engine, all pushed)

Steps 2, 5, 6, 7, 8 and 9 of `R2_ENGINE_SPEED_DESIGN.md` (lane S1 builds 0, 1, 3, 4, 10, 11). Every mechanism is a general engine-API or
host capability written into drishti-engine `spec/1/SPEC.md` (4.1, 5.1, 5.2 rules 8 and 9 as built, 7.2 rules 4 to 6, 9.1, 9.3 rules 4
and 5, 11.2 ENG-5025, 12.4 law `image`, 18 rule 8) and `docs/architecture/ENGINES_IN_DRISHTI.md`. Commits: drishti 31eef9f..`bc1501878`
(merges origin/r2/vres), drishti-<app> `31eef9f`, `132633b`, `8701996` (the last also adds `MarketDerived.java` and `MarketRows.java`, which
the step 2 and 5 commits used but missed: those two commits alone do not compile), drishti-engine `4151887`, `68a9f2b`.

**Done (code, unit tests):**
- Step 2: constant `descriptor()`; `Tables.Builder` one-pass check of ordered rows; `VarBook.anyWhole` looks only at the books a set
  touches; node and whole-position measures and each visibility's rows kept with the built book (`MarketDerived`, session state); parts
  read as in-tree's (node whole: aggregate; position whole: its row).
- Step 5: the date opens with its small inputs; vector inputs read in one pass straight into the builder (`MarketRows`); extras at first
  need; `LakeInputs`: stamps composed from data versions without a read and fixed once taken, a scan's rows released after it, outline kept.
- Step 7: `Kept`, `Image`, `ImageWriter`, `HeapImage` (engine-api); `KeptImages` (engine-host: plain-I/O write, part-by-part map through
  the host's `Mapper`, host key incl. the session's own input stamps and visibility, one builder per key, leases, superseded/over-limit
  release); Drishti `HostedEngine` wires it under `<data>/engines/<id>/kept` with the kernel's `FileMaps`; Admin, Caches `engines.kept`
  (`EngineKeptImages`); kit law `image`. `KeptImagesTest` green.
- Step 8: mapped-tier books on their image (`VarHotFile.write(Sink)`/`open(Parts)`, `MarketImage`); removed: `zero-copy` option,
  `HostRows`, `withFloat32Rows(Vectors...)`, `VarVectorViews`, kernel SPI `VectorViews`, `vectorView` in `KindData`/`LakeInputs`/
  `RouterKindData`, the `var.zero-copy` setting. `VarHotFileTest` (layout via parts to the bit) green; kit case `headline-mapped-by-hand`.
- Step 9: `on: start` + `data-version` prepare asks (`config/engines/markets-pack.yaml`), `Sessions` opens on a host thread with
  `ENG-5025` after `limits.open-wait-seconds`, stale-until-successor with a note, `preparing` tracked by the host (`awaitPrepared`),
  `ENG-5025` → 503 `DRS-1024` `EnginePreparing` (busy problem: the console's one busy message), card `sessionStates`/`preparing`;
  `inputsChanged` (r2/vres) now runs the data-version look (one staleness mechanism: each open session's fixed stamps vs the sources' now).
  `SessionsTest`, `EngineFileTest`, `EngineHostTest`, `HostPartsTest` green.

**Runs (100,000 positions, mapped; in-tree same run in brackets):**

| | before (design) | RUN 2 (steps 2+5) | RUN 3 (2+5+7+8+9) |
|---|---:|---:|---:|
| figures_differ | 0 | 0 | 0 |
| inner warm p50 / p99 ms | 141 / 284 | 60 / 118 (10 / 20) | 45 / 90 (8 / 15) |
| leaf first ask p50 / p99 ms | 405 / 670 | 68 / 120 (9 / 15) | 52 / 87 (8 / 13) |
| tree p50 ms | 4,677 | 1,512 (186) | 1,275 (181) |
| first engine ask of the date | 46 s | 19.5 s | 22.1 s (the start prepare failed, below) |
| RSS after the engine's open | +2.0 GB | +1.47 GB | +1.65 GB |

RUN 2: `RiskSideBySideTest` 0 differences in all 12 sections, one test red (below); `ConsumersSideBySideTest` 59 answers 0 differences,
red only on the measure-result count (fixed by r2/vres). RUN 3: `ConsumersSideBySideTest` **green**; `MarketRecordedIT` green; markets-pack kit:
the same pre-existing failure kinds only, every law held incl. `image` 18/18; `PreparedDateTest` **failed at 11:38**; `RiskSideBySideTest`
stopped unfinished at the hand-over.

**PreparedDateTest diagnosis.** The start trigger's prepare ask failed: `the parameter window is not a int: For input string: "all"`
(server log of `server-prepared-mapped`): the test servers set `DRISHTI_VAR_SCENARIO_WINDOW=all`, so the ask's
`window: ${drishti.module.<domain>.var.window:250}` resolved to `all`. Nothing was prepared; the first server became ready only by user
asks, and after the restart no ask was made, so `awaitReady` timed out (600 s). Fix: give the prepare ask the window the engine path
itself asks with (`VarEnginePath.dateWindow()` maps `all` to the whole set): a numeric property for the engine (0 = the whole set) or the
module resolving it; keep the params identical to the users' asks so the cache key matches.

**Remaining:**
- Step 6 is **blocked**: the kit writes a certificate only for a passing run and the markets-pack kit fails on pre-existing groups (delivery:
  7 openblas preset references; scan: 338 findings in the shaded hostcompat classes; `absence` law; explain; 3 case expectations: the same
  lines as on `r2/exposure-routes`). `filter-equivalence` and `interleaving` hold. Isolation stays `per-viewer`, `hot: 1`. Until it is
  certified, prepared dates and kept images serve the viewers whose signature equals `system`'s (no row rules); a restricted viewer still
  builds its own book in its first ask (no "preparing" for that wait).
- Step 9: the prepare window fix above; rerun `PreparedDateTest` (scripted ask at start, ready, first ask, reload while asking, restart
  with the image) and measure READY-after-commit; spill of the heap build to `workDir()` not done (the heap book is transient, then written
  to the image and released).
- Step 8: the engine heap held for the date (histogram) and reopen-from-image timings are not measured yet (they need the prepare fix).
- `RiskSideBySideTest.theContributionsOfEveryScopeKindAreTheSameOnBothPaths` (RUN 2) fails on `TRD:MX-20000081` (2026-09-28): a supplied
  position's trade id is its position id, so the engine resolves no trade, `hostPositions` returns no parts and `VarEnginePath.positionParts`
  still sends `parts` with `scope-var` alone, which the host refuses (`ENG-3003`, DRS-1022) instead of the expected "ask it in-tree".
  `VarEnginePath` is S1's file: send `parts` only when there are parts, or refuse that scope kind in words.

**Traps:** the risk commits 31eef9f and 132633b do not build alone (see above). A stale session answers with a note until its successor
is ready: a test that asks right after a publish may see the previous version once. The kit `SampleKitIT` health-time check flakes under
load. `MarketKitIT`/`MarketRecordedIT` need the module's own `verify` (combo's `-Dit.test` filter loses their properties).

### Status, speed lane S2b (engine side; 2026-11-28 13:xx; branch `r2/speed-engine` in drishti, drishti-<app> and drishti-engine)

Owner direction (13:0x): i8 in decent shape, pages within about 1.2 to 2 s; deeper speed work and step 6 move to i9.

**Prepared dates, finished.** The start trigger's prepare asks are the requests the risk measure pages make (an answer is kept under its
request's stamp): `config/engines/markets-pack.yaml` runs `ask: [ prepare-words, prepare-index, prepare-nodes, prepare-pnodes ]` (the
date's stamp look, the index's six outputs, `node-var`, `node-pvar`), each with `window` and `currency` read from the same settings as
the pages (`drishti.module.<domain>.var.window`, whose `all` the engine takes as a word for 0: parameter `words`, ENGINE_SPEC 3.2;
`.reporting-currency`). A trigger's `ask` may be a list; consecutive prepare asks of a date are one preparation (the date shows
"preparing" until the last is cached). A preparation of a stale date runs on its successor, held back from other callers, who keep the
stale session's noted answers until it ends (7.2 rule 4): before this, the preparation was answered by the stale session and the first
user ask after a load built the new book itself (16 to 21 s, seen in thread dumps). Data-version watching is every running engine's,
trigger or not (9.3 rule 5); an input's stamp names the version read: every read of one version, a read finding a newer version than
the session's stamp marks it stale and is answered "preparing", never served under the old stamp (5.2 rule 8; one stamp form, read or
not). Tests: `EngineHostTest` (a commit to a bound kind with no trigger: the next answers are the new data under a new key; a read of a
newer version refused), `HostPartsTest`, `SessionsTest` (a held successor), `ParamsTest`, `EngineFileTest`.

PreparedDateTest (100,000 positions, mapped; 13:07) **green**: an ask at start "preparing" (503, DRS-1024) in 2.1 s; ready 4.8 s
later; first ask after ready 1.47 s (the parts it asks are not prepared); a measure-limit load committed while asking: 254 asks, every one
200 (the stale version, noted), the longest 1.43 s; stale seen 76 s after the commit (the external loader: the host's poll), ready 90 s
after it; first ask after the load 63 ms; restart with the kept image: ready 46 ms, first ask 2.0 s; the engine's sessions hold 280 MB,
kept image 320 MB on disk. Same build (12:1x, before the held successor): RiskSpeedCheckTest 0 differences (inner p50 29 ms, leaf
33, tree 653; engine open 6.5 s), ConsumersSideBySideTest green (117 answers), RiskSideBySideTest 15 of 16 with 0 differences (the
red is `TRD:MX-20000081`, S1b's), MarketRecordedIT green.

**Step 6 (shared isolation): moved to i9, not done.** Isolation stays `per-viewer`, `hot: 1`. Kit work done in this lane (drishti-<app>
`2363d11`, drishti-engine `fe6ddf0`): workbooks in the functions the three spreadsheets share over whole ranges; node-pvar names at the
answer's first row; period high/low formulas `$.rows[*].VALUE`; `needs-any: [ result-vector, scenario-values ]` with the kit's absence law for
alternatives (every law now holds: 260 of 260); three hand cases in their outputs' key order; summation on the host's executor; Java
linear algebra in the engine (option `linear-algebra` removed: it changed nothing); regulatory capital parameters read with StrictYaml (no Jackson
in risk-kernel or risk-market main; unused Arrow, SLF4J and Jackson dependencies removed). Kit: 27 failed lines to 4; scan 338 to 58.
**i9: the remaining kit work** for a certificate (then `isolation: shared`, `hot: 2`, visibility as a RowSet selection, the
desk-limited second viewer's first ask under 0.5 s):
1. Delivery and scan (58 findings): the native-library holder (`Blas`, `NativeBlas`, `Canary`, `GuardedBlas` and the bytedeco
   dependencies in risk-kernel: the engine no longer uses them; remove them from what the engine JAR carries, SPLIT_EXEMPTIONS K6);
   `MappedMatrix`/`FileMaps` (reflection; an engine maps no file: VarBook.Hot and VarHotFile's file paths split from the image layout,
   K5/K6); `ShardedVectors`/`ShardGather` (threads; K8); `VarBook.positionCacheLimit`, `VarBook.Builder` nanoTime, `VarHotFile`
   currentTimeMillis and byte-array constants, `OrdinalSet.NO_RUNS`, `PlaygroundWorkbook.MARGINS`, `Branding.current`; `SumPool` (test
   support in main, as `FeedFiles`).
2. Explain: a defined name per measure of node-pvar (`OUT_NODE_MEASURE_HVAR` missing) and whatever the next run shows behind it.
3. Coverage (139 gaps): 23 outputs no case asks (node-var, node-components, basket-var, node-pvar-components, the official outputs,
   standardised-capital method, regulatory capital contributions, the fourteen scope-* outputs), the enum values of curvature-source, girr-correlation, measure, scenario,
   ten-day-method and of the options rank-rule, pvar-weighting, backtest-count; the declared columns no case reads (every scenario-values
   column: no case feeds scenario-values; most identity columns of result-vector; default-risk, residual-risk, fx-spot, ...: trim what the
   engine never reads or add the cases that read it); a NOT_FOUND case for fx-scenario; `markets-pack.codes.yaml` with a case per own
   code (RSK-3120 to RSK-3144). By hand, with sources, as the existing cases.

**Not in this lane**: `VarEnginePath.positionParts` (`TRD:MX-20000081`, RiskSideBySideTest's one red) is S1b's.
### Status, speed lane S3: the `counterparty-exposure` engine and the exposure and margin model paths (2026-11-28 10:2x, branch `r2/speed-counterparty-exposure`; drishti-<app> `r2/speed-counterparty-exposure`)

R2_ENGINE_SPEED_DESIGN applied to the other the domain application engine. The general capabilities (EngineAnswer and the one cache, kept images,
prepared dates, row sets, host fixed cost) are lanes S1 and S2's; this lane moves the counterparty exposure paths onto them as they land and removed the
Counterparty exposure-specific waste first. Every switch default unchanged (`in-tree`); nothing removed from in-tree; no tolerance loosened.

**(A) The markets-pack causes, found again in counterparty exposure by reading (no run).** Engine (drishti-<app> `risk-engine-counterparty-exposure`):

| Cause (design 1.x) | Where in counterparty exposure | State |
|---|---|---|
| descriptor re-parse (1.3) | `CcrEngine.descriptor()` was `Descriptors.of`: the YAML read and parsed for every table of every request, and once more for each `CcrSimm`, `CcrPreDeal`, `CcrWhatIf`, `CcrOfficial`, `CcrCollateral` made per output (a margin model page: about 16 parses for two asks) | fixed: read once per engine object |
| open copying every row (1.4) | `CcrDay.read`: each path row into a `HashMap` (numbers boxed), a second `HashMap` of every vector under a `trade\0grid` text with `Arrays.copyOf`, then `PathRow` records sorted; the run's grid parsed from text on every use | fixed: one pass each, columns by batch into one array a column, each vector one copy shared by its rows; the grid once |
| per-part planners, whole-table pass per ask (1.3) | `CcrSession.paths(ids)`: a pass over every path row (trades x grid points) and a grid parse for each cut grouping, each trade or asset contribution, each what-if or pre-trade candidate, and each of the 76 groupings of `exposure-trade-ee` (one official capture: 76 passes) | fixed: a trade index built once (O(the trades asked)) |
| inputs read whether needed (2.2) | `CcrExtras.read` at every session open: credit limits and buckets, every sensitivity element, the risk factors, every margin model parameter file and the FX mids, for an exposure-only session too | fixed: two groups (limits; margin model's inputs) read at the first output that needs them |
| re-derived per ask what the session could keep (2.5) | Margin model: the version's parameter file parsed on every ask (two a page: collect and post) and every file on every `margin-model-versions`; the factor map rebuilt from every risk-factor row per ask; a host-resolved scope matched by a loop of every element row times every member scope | fixed: session state (parsed parameters per version, factors by name, elements by sensitivity id); overrides still parsed per ask (a what-if) |
| `memoryBytes` (1.5) | walked every path row on each call | fixed: constant cost |
| one book per viewer signature (1.4, 2.2) | `CcrSession.book` keyed by the visibility signature: per-viewer isolation opens a book per viewer | general: shared isolation, visibility as a selection (S2 step 6) |
| engine-built image on the heap (2.3) | the exposure book's set matrices built from the paths at every session open; in-tree keeps them in `ExposureHotFile` (float32, mapped) | general: kept image with the hot file's sections (S2 steps 7, 8) |
| no prepared date (2.6) | the first exposure ask of a date opens the session | general: `prepare` asks in `config/engines/counterparty-exposure.yaml` (S2 step 9) |

Module (drishti `ExposureEnginePath`, `SimmEnginePath`, `ExposureLoader`):

| Cause (design 1.x) | Where | State |
|---|---|---|
| bean lookup per ask (1.1, 1.2) | `engines.getIfAvailable()` on every `call`/`running`, `svc.getObject()`/`getIfAvailable()` and `views.getObject()` per request (exposure); `engines` per ask (margin model) | fixed: resolved once at first use |
| reference re-read per request (1.2, `VarLoader.names`) | `ExposureLoader.reference(date)` read the run, groupings, CSAs, balances, valuations, counterparties, groups and limits documents on every engine-path tree and every grouping or counterparty page | fixed: kept once per date and data version of every kind it reads (`exposure.reference`, Admin, Caches; purged with `exposure.views`) |
| a loop per tree row (1.1) | the tree's `home(counterparty)`: a pass over every grouping per counterparty node | fixed: counted once a tree |
| cached answers re-boxed per use (1.2) | every ask boxed whole (`AnswerShapes.plain`), then `ExposureEnginePath.rows` builds a map a row, called again on the same answer (the audit line 4 times; margin model's `margin-model` table twice and its post rows searched per row) | EngineAnswer (S1 step 3) |
| row lists as parameters (1.2, 2.4) | Margin model `margin-model-members` (a map a record; the bank's analytic scope: every record) and the official capture's `scope-members` (a map a trade), boxed, hashed into the stamp and written into the audit line | row sets (step 10), audit by digest (step 4) |
| an extra ask per page | `SimmEnginePath.defaultVersion` asks `margin-model-versions` on each page when no default version is configured (a host cache hit, re-boxed) | a shaped value of the version answer with EngineAnswer |

**(B) The harness**: `ExposureSpeedCheckTest` (drishti-modules-it, `-Dspeed.exposure=true`): one packaged server, in-tree and engine in the
same run: the cold open (the bank's scope; in-tree's official captures at start off), the exposure tree (first ask and p50 of two warm
rounds), every grouping with paths (p50, p99), the margin model total of every grouping (first ask apart, p50, p99), engine asks and cache
misses per ask of each phase, the counterparty exposure engine's card, resident memory, the figures compared. The exposure inputs are not in the shared
100,000-position risk measure lake (`<bench scratch>/lake-100k`: P&L vectors, scenario set, FX, limits, reference) and a local run holds
at most 10,000 trades: the check reads the counterparties-pack sample day the margin model side by side builds (523 trades, 7,540 path rows of 200
paths, 76 groupings), or `-Dspeed.counterparty-exposure-lake`.

**RUN A (2026-11-28 10:46 to 11:22, mapped tier, `r2/speed-counterparty-exposure` 600c75835, drishti-<app> f03837e)**: `CcrRecordedIT` green (the recorder's
bits); `SimmSideBySideTest` 230 + 156 + the routes, 0 differences; `ExposureSideBySideTest` 12 cases (scope 204, distribution 408, tree,
captures 296, what-if 163, pre-trade 46 + 69, groups 230, contributions 762), 0 differences; `ExposureHomesSideBySideTest` 8,377 tables and
pages and 8,274 official scopes and trades, 0 differences. `ExposureSpeedCheckTest` twice on one build, the engine JAR before (lane A2's)
and after this lane's engine fixes, p50/p99 in ms, figures equal in both:

| Ask | In-tree | Engine before | Engine after |
|---|---:|---:|---:|
| Cold open (the bank's scope) | 81 to 94 | **55,611** | **5,027** |
| First margin model ask (margin model's inputs read) | 172 to 274 | 399 | 4,971 (read at first need, no longer at open) |
| Open and first margin model together | | 56,010 | 9,998 |
| Tree (123 nodes), first / warm p50 | 87 to 111 / 60 to 70 | 388 / 22 | 327 / 27 |
| Grouping p50 / p99 | 9 to 13 / 28 to 33 | 27 / 110 | 24 / 69 |
| Margin model total p50 / p99 | 9 to 12 / 47 to 59 | 52 / 148 | 26 / 88 |
| Engine asks per tree / grouping / margin model page | | 1 / 1 / 3 | 1 / 1 / 3 |

Still open (general capabilities): the cold open's 5 s and the first margin model read's 5 s (the session reads every path row and every
sensitivity element through the host; kept image and prepared date), `isolation: per-viewer` (a book per viewer), the warm asks' host cost
(EngineAnswer: merged on `r2/speed-counterparty-exposure` after RUN A, proved by RUN B), margin model's 3 asks a page (the default version's ask).

### Status, R2 lane A2: margin model and risk measure leftovers (2026-11-28 09:2x, paused by the owner; branch `r2/exposure-routes`; drishti-<app> `r2/exposure-routes` 3c508fe + the steps fix)

Every switch default unchanged (`in-tree`); nothing removed; no tolerance loosened. A fresh lane continues from here.

- **Regression, mapped tier, lane heads after a full reactor install (exec JAR and .dmod 08:00, after the last code change)**:
  `PackagedVarGoldenTest` 2/2 (BANK risk measure 167,372,692, ES 210,131,972), `RiskSideBySideTest` 14/14 cases unchanged (headline 1,572 answers,
  3,918 raw bits; tree 786 rows; contributions 1,572; path 786; horizons 1,441; other confidences 1,572; parametric 2,023,570 numbers
  within 1e-12; history 864; statistics 2,144; backtesting 402; captures 786 pairs; what-ifs 393 + 39; scope kinds 300, 678 raw bits),
  `HomesSideBySideTest` (12 tables, 1,054 rows), `ExposureSideBySideTest` and `ExposureHomesSideBySideTest` (all cases 0 differences),
  `RiskMaxPartsSideBySideTest` (786, 540 cut, 0 differences), drishti-<app> `CcrRecordedIT` and `MarketRecordedIT` green.
  `ConsumersSideBySideTest`: 2 differences on the report runs (`annual-report-var`: the engine server answers no report record), lane B's
  MEASURE/consumers work, not this lane's code; to recheck on lane B's branch. **Heap tier not run** (paused before it).
  drishti-<app> kit ITs (`MarketKitIT`, `CcrKitIT`): delivery/scan findings (bytedeco links, hostcompat static state), failing already on
  2026-11-27, not from this lane.
- **margin model, done and proved (mapped tier)**: `GET /margin-model` 230 answers equal (as before); **parameter overrides and the hand-built examples**
  (engine params `margin-model-overrides`, `margin-model-scope: EXAMPLE`): 156 asks (76 groupings x 2 override sets, the examples 3 ways, an analytic
  scope) every field equal, 2 refused overrides refused on both paths in the same words; **`/groupings`** (3 lists) and **`/against`**
  (76 groupings) every field equal; **`/versions`** (engine output `margin-model-versions`) version, installed, effective date, SHA-256, problem
  and the default equal (where the file lives differs by design: the lake table against the parameter folder).
- **margin model, built, not yet proved**: `/explain` (engine outputs `margin-model-charge`, `margin-model-bucket`, `margin-model-factor`, `margin-model-group`, `margin-model-addon`): the
  run refused it (the bucket's member list was given as int[] to a list column; fixed after the pause, unproved); the CSA's **add-ons**
  (params `margin-model-addon-fixed`, `-multipliers`, `-factors`, `-lines`): on the engine path, **no proof possible on the sample** (no CSA carries
  IM add-on terms and no `margin-model-addon` line is served); a proof needs a test CSA with IM_FIXED_ADDON / IM_PRODUCT_MULTIPLIERS /
  IM_ADDON_FACTORS and margin model addon lines.
- **margin model stays in the module**: the playground (workbook, recipes, compare) reads `margin-model.Result` internals; it moves only with the
  playground family (owner's list), so `compute/margin-model` stays until it does.
- **risk measure leftovers, done and proved (mapped tier)**: the **tree through a lens** (`node-var-horizon` for every node; 10-day both methods,
  USD and EUR, the stress set at 1 and 10 days, offered confidences): 51 trees, 2,227 node rows, 0 differences, 306 engine risk measure and ES
  equal to the in-tree headline's raw bits.
- **risk measure leftovers, built, 3 differences**: the **parts of an expression of terms** (`VarEnginePath.termParts`: each positive term's
  allocated rows by `scope-contributions`, the term alone by `scope-var`): 144 answers (12 more than before), 3 differ by one unit in
  EUR `diversification` (in-tree 9,482,775, engine 9,482,776): the in-tree sums the parts' standalone in another order; to align
  before it counts as proved.
- **risk measure leftovers, remaining (each needs engine work, said in words on the engine path)**: matured items (the engine's index holds no
  matured rows); `within` trees (each node's part of a basket: one `scope-var` per node, labels from the host's book); the P&L path,
  contributions, history and captures through a lens (`scope-path`, `scope-contributions`, `scope-backtest` take no lens params);
  the P&L path of an expression of terms.
- **For the gate brief's removal list** (lane B's section): add `domain-service/margin-model`: `SimmService.run`, `assemble`, `input`,
  `params`, `resolve`, `version`, the parameter-folder install (`versions`), `SimmAnswer.result`/`explain`/`against(Run)` in-tree halves,
  `SimmRecipes` replay (with the playground), and `compute/margin-model` once the playground moves; kept host-side: `SimmData`, `SimmEnginePath`,
  `SimmAnswer` shaping (`against(Side)`), the controller's switch parse. Risk measure: the in-tree tree walk through a lens (`VarViews.tree`
  with a lens) and `VarSelection.parts` (vectors) go; `VarSelection.terms`/`label` stay host-side (words).

### Status, R2 margin model and risk measure leftovers (2026-11-28 05:4x, branch `r2/exposure-routes`; drishti-<app> `r2/exposure-routes` c341cc3)

R2 split by the owner (2026-11-28): this lane owns margin model on the engine and the risk measure leftovers; the remaining consumers, the zero-copy
handover, the speed check and the R2 gate brief are lane B's (`r2/consumers-speed`).

- **margin model on the engine path** (`drishti.module.<domain>.margin-model.route`, `DRISHTI_<ENGINE>_ROUTE`, default `in-tree`; Appendix A row): every margin model
  input is a lake table known by its kind and bound in `config/engines/counterparty-exposure.yaml` (`sensitivity-element` = the items of
  `position-input`'s SENSITIVITIES, `risk-factor`, `fx-spot`, `margin-model-parameters`). The licensed parameter files are the new kind
  `margin-model-parameters` of the counterparties-pack pack (command SIMMP, contract checked, lake table `collateral.margin-model-parameters` declared in
  `config/lakes/demo.yaml` and the pack's lake block in today's form: the table catalogue of `i8/catalogue` (TableCatalogue, lake-file uri
  entries) is not in this branch yet, so the symbolic name resolves by today's lake files). Test data: the TOY file as one dated row
  (`data/testdata/counterparties-pack/margin-model-parameters/margin-model-parameters.2026-09-30.jsonl.gz`, written by `make_sensitivity_data.py`, listed in
  `testdata.yaml`). The in-tree path still reads its host folder (`parameters-dir`) until the default flips. drishti-<app>: param
  `margin-model-members` (the host's records of a scope) and outputs `margin-model-product`, `margin-model-version`; `CcrRecordedIT` green (tolerance unchanged);
  `CcrKitIT`'s coverage finding now also names the two new outputs (the margin model outputs had no kit case before either).
- **Proof**: `SimmSideBySideTest`: 76 groupings x 3 switch sets + 2 analytic scopes = **230 answers, every field equal, both tiers**.
- **risk measure leftovers done**: the override (`confidence` outside the offered lists, `es-confidence`, `window`): 1,572 answers, 3,144 raw bits
  (both tiers); a leaf over `max-parts` (the largest by the host's gross size, sums over all: `RiskMaxPartsSideBySideTest`, 786 answers,
  540 cut, every field equal, both tiers); contributions of an ad-hoc scope of positions (`theContributionsOfEveryScopeKindAreTheSameOnBothPaths`: 132
  answers equal, 18 refused in words, both tiers). **Not done**: matured items, `within` trees, captures through a lens, the parts of an expression of terms.
- **Regression at this stop**: targeted only (the new side-by-side cases above); the full `RiskSideBySideTest` (14 cases), the goldens,
  Homes, Consumers and the exposure side-by-sides were not rerun after these changes (they touch the engine path only: the override is a
  new branch, a leaf's contributions now measure every position and cut only above `max-parts` 5000, which no golden node reaches). Lane
  repository from 06:1x: `<bench scratch>/i8-m2-r2a` (the shared `i8-m2` had another lane's kernel SNAPSHOTs).
- Defaults unchanged; nothing removed from in-tree; no tolerance loosened.

### Status, R2 lane B (2026-11-28 07:1x, branch `r2/consumers-speed`; drishti-<app> `r2/consumers-speed`)

- **(3) Consumers, done**: the system-basket and position pages behind `var.consumers.route` (Appendix A row; new host class
  `VarEngineParts`). `ConsumersSideBySideTest`: 59 answers (2 report runs, 10 desks, 4 entities, 28 system baskets, 15 positions; 22,868
  page items), **0 differences on the mapped tier and on the heap tier** (and on the mapped tier with `-Dsbs.zero-copy=on` before the bridge fix, so with the engine's own rows: the zero-copy page proof is still to run). `VarResultEngine` (MEASURE) figures from the engine are built behind the same switch (`fd54365b0`) and read by the test on both servers with `-Dsbs.vres=true`: **red, 45 differences** (and the run then also differed on the report runs, not yet understood: under study, off by default in the test, which is green without it as before). MEASURE is not proven. The parts'
  labels, sizes and the `max-parts` cut are the host's (read from the in-tree book of the date, as lane G's `hostPositions`: no vector
  is read for them, but the date is loaded: at removal they come from the engine's index, `EngineScopeBook.positionValue`).
  **Not done (in-tree only, gate brief below)**: the pivot and MR cube readers, `VarFlightForm`, the explain readers; MEASURE proven by lane V (below).
- **(4) Zero copy, built behind `var.zero-copy` (off)**: Appendix A row. drishti-<app> `VarHotFileTest` 8/8 (the new case: the hot file's
  own matrices swapped in equal the built rows to the bit; another book's ids refused). **Not yet seen end to end**: the first server
  runs never reached the domain module's `VarVectorViews` (a module bean is not a kernel bean: fixed by the module bridge, `528217414`,
  with the kernel API surface regenerated); after the fix, `ConsumersSideBySideTest -Dsbs.zero-copy=on` still logged neither "served" nor "not served": the host's view is still
  not reached (next: log in `LakeInputs.vectorView` whether the row rule or where cut it, and the engine's `zero-copy` option as read). The engine takes the host's rows only when the
  host holds the date open before the engine's session reads it (the speed check opens it in-tree first); otherwise it builds them, as
  before, and the host logs why it did not serve them.
- **Speed check (100,000 positions, mapped tier, engine building its own rows)**: figures equal (bank, desk, book: exact doubles), but
  **the engine path is slower**: warm headline of the bank 1.5 to 2.1 s against 0.3 to 0.4 s in-tree, a desk 0.7 to 2.2 s against under
  0.03 s, a book (leaf) 1.2 to 1.6 s against about 0.01 s, the tree 4.3 to 5.2 s against 0.4 s; resident memory 5.9 GB with both paths
  open (heap in use 2.1 GB). Cause (thread dump): `node-var` computes every node's risk measure on each ask (no per-session table), and the leaf
  headline adds `scope-contributions` over its positions. The scripted run (p50/p99, zero copy on/off, heap tier) did not finish in the
  time box; BENCHMARK.md section 23 has the figures and what is still to measure. **Gate input**: the engine must cache the date's
  node table in its session before any default flips.
- **Regression at this stop**: `ConsumersSideBySideTest` green, mapped (twice) and heap (59 answers, 0 differences); drishti-<app>
  `VarHotFileTest` 8/8. Not rerun by this lane after its changes: `PackagedVarGoldenTest`, `RiskSideBySideTest`, `HomesSideBySideTest`,
  `ExposureSideBySideTest`, `ExposureHomesSideBySideTest`, `MarketRecordedIT` (this lane's changes leave their paths untouched with the
  defaults: `var.zero-copy` off, the engine option `zero-copy` off; `VarEnginePath` only widened to package visibility; the kernel's
  `vectorView` answers only the new view name). They must run before the gate. No tolerance loosened.
- **Infrastructure**: from 05:4x this lane builds into its own Maven repository (`<bench scratch>/i8-m2-r2b`, the lead's
  instruction after this lane's kernel SNAPSHOTs replaced lane A's in the shared `i8-m2`).

### R2 gate brief, i8 flip (speed lane S1c, 2026-11-28 17:2x; supersedes the lane B brief below where they differ)

**Branches:** drishti `r2/speed-host` (S1c plus `origin/r2/guards` merged), drishti-engine `r2/speed-host` a7fc6db, drishti-<app>
`r2/speed-host` 1623ffd (the engine JARs exactly as tested). **One build** (16:28 to 16:33), then the gate list (RUN 6, 16:33 to 17:16;
pruned by the owner: counterparty exposure heap and every `blas=java` variant dropped, see below) and the heap tier of the risk measure flip (RUN 7).

**Owner decisions (2026-11-28), taken into this brief:**

1. The F2 readers stay on the in-tree code through i8, said openly here and in the release notes: BI pivot and MR cube
   (`VarPivotProvider`, `VarPivotLens`, `VarPivotCodes`, `MrCubeExtras`), `VarFlightForm`, explain (`VarExplain`, `VarNumberExplainer`,
   `VarWhyPanels`) and the official risk measure capture (`VarOfficial`, `VarSyntheticHistory`, `VarPvStream`: the official record is computed
   in-tree and read back by the engine, bit-equal by the side by sides). All move to the engine in i9.
2. The 29 engine-path refusals that end "ask it in-tree (path=in-tree)" (18 risk measure, 11 exposure) are accepted for i8 in plain words and
   listed in the release notes; closed in i9.
3. A restricted viewer: the engine's behaviour is the correct one: figures from exactly the rows the viewer's access rule allows (in-tree
   limits a viewer by node level). The side by side compares the desk-limited viewer's engine bank with in-tree's desk node (the same
   rows); 0 differences. A restricted viewer's very first ask of a date builds its own book (per-viewer isolation, 3.8 s at 100,000
   positions); a shared book is i9.
4. Counterparty exposure flips in i9. In i8 only `<engine>.route` and `var.consumers.route` flip to `engine`; `exposure.route` and `margin-model.route` stay `in-tree`
   by default (the engine path stays behind the switch). The counterparty exposure side by sides are green on the mapped tier (below).
5. Linear algebra: in i8 the engine computes with Java. `auto` falls back to Java in the packaged server (the bundled OpenBLAS does not
   load from the engine JAR: `NoClassDefFoundError` in javacpp's tools package, logged once with the reason and on the engine card); every
   figure of the gate is Java's, equal to in-tree's to the bit. OpenBLAS in the server, and a guard that `auto` binds it in the packaged
   JAR, are i9. The `blas=java` reruns were dropped as identical runs.

**The i8 bar: met** (`RiskSpeedCheckTest -Dspeed.gate=true -Dspeed.pages=true`, 100,000 positions, mapped): `page_bar` **2s**, every
family within the owner's aspirational goals too (BENCHMARK.md section 23): bank p99 56 ms, desk 27, book 19, tree 37, a book's positions
52, position pages 165, role Homes 84; two viewers of one date in turn (20 asks, `hot: 1` as shipped) max 31 ms; warm repeat 0 misses;
figures 0 differences. `PreparedDateTest` green: the ask at start told "preparing" in 2.1 s; first ask after ready 246 ms; 403 asks during
an external reload all 200, slowest 734 ms; first ask after the reload 26 ms. Two dates in turn could not be measured: the 100,000-position
lake holds one date of P&L vectors (the mechanism is the same as for two viewers: answers served before any session; `EngineHostTest`).

**Proof (RUN 6 and RUN 7):**

| Proof | Mapped | Heap |
|---|---|---|
| `ConsumersSideBySideTest` (117 answers, 58 MEASURE records, 57 pages) | green, 0 differences | green, 0 differences |
| `HomesSideBySideTest` (12 tables, 1,054 rows) | green | green |
| `PackagedVarGoldenTest` (BANK risk measure 167,372,692, ES 210,131,972) | green | green |
| `RiskSideBySideTest` (17 cases: tree, contributions, scope kinds, lenses, what-ifs, history, statistics, backtesting, path, captures) | green, 0 differences | green, 0 differences (statistics 2,144 answers, history 462,723 numbers within 1e-12) |
| `RiskSideBySideCadTest`, `RiskMaxPartsSideBySideTest` | green | |
| `ExposureSideBySideTest` (12), `ExposureHomesSideBySideTest`, `SimmSideBySideTest` | Exposure and ExposureHomes green; margin model green in RUN 4 (not rerun: counterparty exposure flips in i9) | dropped (owner) |
| `RiskSpeedCheckTest` gate, `PreparedDateTest` | green (above) | |
| drishti-<app> `MarketRecordedIT` | green | |
| Guards: `KernelNamesNoEngineTest`, `ShapedAnswersGuardTest`, `CachesWeighedInBytesTest`, `ArchitectureRulesTest`, kernel-api `ApiSurfaceTest`, `ModuleSettingsSiteSetsTest`, `EngineHostTest` (18), `HostPartsTest`, `InputBinderTest`, `DeltaSourcePluginTest` (24); drishti-engine `SessionsTest`, `AnswerCacheTest`, `ApiSurfaceTest` | green | |
| `RiskOffTest` | green after two test fixes (a clean server folder; the risk measure status page answers its settings). Finding: margin model on the engine route refuses on its missing input (DRS-1002, no position sensitivities in this lake) before naming the missing engine: a refusal in words, counterparty exposure is i9 | |
| Known red, accepted: drishti-<app> `MarketKitIT` | the same four checks as on 2363d11 (delivery links closed, scan findings, explain workbook `OUT_NODE_MEASURE_HVAR`, gates coverage); kit work, i9 | |

**Fixes since the pre-read (R2_GATE_PREREAD section 5, I8_REDS_ROOT_CAUSES items 1 and 2), each with its test:**

1. *No unknown version in a kept stamp*: a source that names no version is never part of a kept stamp; such an answer is neither kept nor
   served from the cache (`EngineHostTest.anAnswerOverASourceWithNoVersionIsNeverKept`).
2. *The official records* (the third recurrence, root cause I8_REDS 1): the publisher tells the kind's connectors first
   (`SourceRegistry.written`: a failing connector retried, a working one drops its cached layout, as the data-load signal does), then
   `Engines.inputsChanged`, which is the data-version look only (S1b's forced stale and S1c's write count removed: one staleness
   mechanism). A read refused because its input moved surfaces as `ENG-5025` ("preparing") and that session is discarded, never answered
   as an absent input nor served stale. Tests: `DeltaSourcePluginTest.aCommitByAnotherWriterIsSeenAtOnceAfterRefreshVersionsAndNotBefore`,
   `EngineHostTest.aWriteSeenThroughTheConnectorThenTheLookMakesTheNextAnswersTheWrittenData` (a fixture whose rows and stamp lag
   together until refreshed), `...aReadRefusedBecauseItsInputMovedIsPreparingNeverAbsentAndTheNextAskReadsTheNewVersion`; end to end
   `ConsumersSideBySideTest` and `RiskSideBySideTest` statistics and backtesting green.
3. *Whole-history stamp*: an input read across every date is stamped by its table's own version (any date's commit, a corrected older
   date included, is a new stamp); the count and newest date only when the source names no table version.
4. *The reload ask* (2.8 s in RUN 4): answers are looked up by the stamp the question has over the data as it is now, before any session
   is opened; the prepared version's index is served as soon as the preparation keeps it. RUN 6: slowest ask during a reload 734 ms.
   No share was raised and the index was not slimmed (not needed for the bar; the 118 MB index answer remains an i9 memory item).
5. *The 6.5 s book headline*: explained: `hot: 1` counted session keys, so the second viewer's alternation closed the administrator's
   session and the next computation reopened it (the alternation itself took 4 to 12 s an ask). Now `hot` counts business dates (every
   viewer's session of a hot date stays, `snapshot.viewers` per date, 8) and kept answers outlive their session: alternation max 31 ms,
   book max 20 ms. A preparation also prepares each viewer with a session open, so a restricted viewer reading before a load finds the new
   version ready.
6. *Guards*: `KernelNamesNoEngineTest` (one listed exception: the kernel `application.yaml` imports three domain engine files by name,
   i9), `RiskOffTest` (no engine JAR, the routes on `engine`: the server starts and every risk figure route answers one sentence naming
   the engine; the risk measure status page answers its settings), retired R2 keys refused at start through `RetiredNames` (removal item 6: no
   aliases).
7. *Zero-copy leftovers and this brief*: removed (guards lane).

Also: single flight re-reads the cache as the owner and hands a failed computation to its waiters (no herd; an owner stopped on its own
deadline hands nothing, the next waiter owns it); `ExposureLoader` references weighed in bytes (128 MB, no count-only cache); the kept
images bounded by default (`disk-gb` 20 for `markets-pack` and `counterparty-exposure`); javacpp's process-wide system properties stated in `Blas.choose`
(a JNI library loads once per JVM; JavaCPP 1.5 reads its unpack folder and memory check only from system properties, set once when
absent; no `maxBytes`).

**Not met, stated (i9):** an external writer's commit (a loader outside the server) is seen at the connector's `refresh-seconds` plus the
host's poll (stale 10.6 s, ready 21 s after the commit in RUN 6; the pre-read's bar was 15 s); a load through the server's load signal
is seen at once by the connectors only: `LoadService` does not tell the engine host (the only callers of `inputsChanged` are the two
publishers, risk measure's official records and a capture's publish), so the host sees a server load at its next poll, up to 10 s (i9: call the
look from the load signal, with a test, or external readiness). The R2_ENGINE_SPEED_DESIGN section 6 targets not met (inner p99, leaf p50, second viewer's
first ask, resident memory, engine heap for the date): BENCHMARK.md section 23.

**Removal list at the i8 flip:** nothing of in-tree risk measure is deleted (pre-read section 2): `domain-compute`, `VarService`/`VarLoader`/
`VarBook` and the rest stay, because the engine path itself reads `VarService.scoped` and `VarBook` for positions' order, labels and the
largest parts (`VarEnginePath`, `VarEngineParts`; step 10, i9) and every F2 reader above is in-tree; the switches and `path=` stay as the
rollback; the side by sides stay while in-tree code exists. Exposure's compute half can go once exposure flips and soaks (i9). Removal
item 6: retired keys refused at start (done). Already removed on this branch: `var.zero-copy`, the engine option `zero-copy`,
`HostRows`, `VarVectorViews`, the kernel SPI `VectorViews`, the count `drishti.engine-lib.answers`, `VarEnginePath.indexes`.

### Status, speed lane S1b (2026-11-28 15:1x, branch `r2/speed-host` in drishti, drishti-engine and drishti-<app>; handed over on the owner's word)

**Merged:** `origin/r2/speed-engine` (S2, S2b) and `origin/r2/speed-counterparty-exposure` (S3) into `r2/speed-host` in all three repositories (drishti
6b36ea3c1, engine d4945b6, risk 0a63f2a); Fable review 3: GO on the merge (single flight with data versions, successor swap, per-viewer
safety, memory). `VarEnginePath.indexes` is gone (audit F2 c).

**Built and committed since S1 (unit tests green):** the answer cache's miss storm fixed at its cause (the 100K index answer was heavier
than the cache's even sixth of the `engine.answers` pool: every put flushed the cache; now a fair split of the pool, an answer heavier than
the cache is never kept nor flushes it, shared texts weighed once, `EngineScopeBook` reads position values in place through `EngineColumn`;
measured after: warm repeat 0 misses, cache 116 of 140 MB); single flight per stamp (`EngineHostTest` two callers compute once; a waiter
past its deadline is `ENG-5011`, never computing late); shaped values keyed by the output gate's masks; `positionParts` without `parts`
for a supplied position; the speed check fails fast on a cache miss, records the cache, the phases and page timings, and asserts the i8
gate; `PackagedServer` retries keep the bearer token. drishti-<app> ed7b6c6: **OpenBLAS restored** in `markets-pack` (owner): option
`linear-algebra: auto|java` (Drishti maps `drishti.native.blas.mode`; `exact-path` true is Java too), bound once per instance at start
from the engine's own JAR behind `GuardedBlas`, Java with the reason when the native library is missing or does not load (logged once, on
the engine card), gemm thresholds restored as options; `BlasResilienceTest` covers the fallback.

**RUN 4 (13:35 to 15:1x, stopped at the hand-over before its heap and `java` rounds), mapped tier, OpenBLAS `auto`:**

| Test | Result | Why |
|---|---|---|
| `HomesSideBySideTest`, `ExposureSideBySideTest`, `ExposureHomesSideBySideTest`, `SimmSideBySideTest`, `PackagedVarGoldenTest` | **green** | |
| drishti-<app> `VarHotFileTest`, `BlasResilienceTest`, `MultiSumsTest`, `ManyScopeVectorsTest`, `MarketRecordedIT` | **green** | |
| drishti-<app> `MarketKitIT` | red, **pre-existing** | the same four checks fail on S2b's head 2363d11 without S1b's change (checked): delivery "links closed" (javacpp `tools.Info` from the openblas presets), scan (58 findings, javacpp and `Blas` statics), explain workbook `OUT_NODE_MEASURE_HVAR`, gates coverage (S1b adds "no case runs linear-algebra = java") |
| `ConsumersSideBySideTest` | red: report `var-backtesting-chart` 0 days on the engine path | lane V's regression is back: `inputsChanged("official-results")` after a capture became S2b's data-version look, which sees no version change when the `var-results` connector has just come up (its stamp `?` before and after), so a session opened before the capture keeps its 0 official records. **Fix (uncommitted, below 1)** |
| `RiskSideBySideTest` | red: (a) statistics 404 "not found: risk/official-results@1" (same cause as above); (b) contributions of scope kinds, 3 diversification differences of 1 unit (EUR `DESK:RATES + DESK:FX`, a position list + `TRD:`) | (b): for a term of an expression the engine path summed the allocated rows' standalone, in-tree sums the term alone (rounded) (`VarViews.standalone`). **Fix (uncommitted, below 2)**. Every other section 0 differences (tree, contributions, scope kinds, lenses, what-ifs, history, path, captures) |
| `RiskSpeedCheckTest` (gate, pages) | red | (a) the second viewer's comparison was wrong in the harness: in-tree limits a viewer by node levels (`drishti.var.access`), never by a kind's row rule, so in-tree's bank for the desk viewer is all 100,000 trades; the engine's (1,000 rows) is the desk's: compare with in-tree's `MGMT~DESK-000` (harness fix 3); (b) position pages refused: the harness encoded `~` (harness fix 3); (c) one book headline 6,533 ms (`MGMT~BOOK-025-0`, cause not found yet: candidates a session restaled by a connector flapping between down and up, or a pause). Pages otherwise: bank p95 48 / p99 113, desk 24 / 27, book 31 / 42 (max 6,533), tree 52, book positions 56 / 99, Homes 87 ms. Cold engine open 6,070 ms (in-tree 56) |
| `PreparedDateTest` | red on one ask | an ask during a reload 2,823 ms (> 2.5 s; S2b measured 1.43 s): the first ask after the swap missed the cache. At `-Xmx6g` the host's cache (140 MB) holds one version of the 100K index answer (about 118 MB), so the prepared new version's index can be evicted by users touching the stale one. No ask waited on an open (all 200) |

**Uncommitted at the hand-over, now committed as wip (unproven: one build, then the targeted run):**

1. `HostedEngine.inputsChanged(kind)`: a write this server made (a capture's publish) stales every open session of an engine binding
   the kind through `Sessions.stale` (the one staleness path; prepared when a prepare trigger is due) and drops their kept answers (the
   successor may stamp the same versions), then runs the data-version look for the rest.
2. `VarEnginePath.positionParts`: a term's standalone is the term alone from the host's attrs (as in-tree), a position's the engine's.
3. `RiskSpeedCheckTest`: the second viewer compared with in-tree's desk node; position page URLs keep `~`.

**What remains:** (1) one build with all of the above; one targeted run: `ConsumersSideBySideTest`, `RiskSideBySideTest` (mapped),
drishti-<app> unit tests and `MarketRecordedIT`, `RiskSpeedCheckTest`, `PreparedDateTest`; (2) then the full gate list once on both tiers
with `-Dsbs.blas=auto` and the risk measure side by sides and goldens again with `-Dsbs.blas=java` (the harness: `<bench scratch>/speedA/run4b.specs`,
`combo.sh`; risk tests split into surefire and failsafe names); (3) the cache room for two index versions during a reload (above;
candidates: the index answer's long-form position values slimmed, or the engine cache's share) and the 6.5 s book outlier: decide
before the gate or move to i9 with the owner; (4) `MarketKitIT`'s pre-existing failures to the kit lane; (5) BENCHMARK.md section 23
and the gate brief (i8 flip gate: 0 differences both tiers; page families p99 and max within 2 s, else p99 within 3 s; no ask waits on
an open; aspirational p95 300 / p99 600 / max 1.5 s reported; section 6 as i9 targets; figures with OpenBLAS `auto` and `java`).
**Moved to i9 (owner):** step 10 (row sets: `rows`, `row-groups`, `RowSet.digest`, scope outputs' `group-by`, `hostPositions` from the
index). **Watch item for i9 (Fable review 3):** `sessionClosed` removes the shared key from `inputsByKey` (it drops a live successor's
entry); the fallback in `inputStamps` that reads it is unreachable while a lease is held: delete it in i9. **Audit F2 for the gate
brief (not yet written into it):** (a) the in-tree-only readers (pivot, MR cube, Flight, explain, risk measure leftovers) need an explicit owner
decision item: each gets its engine path before the risk measure flip, or the risk measure flip waits (no silent second mechanism); (b) removal item 6:
retired keys refused at start through `RetiredNames`, no aliases; (c) done.

### Status, speed lane S1 (2026-11-28 11:4x, branch `r2/speed-host`; drishti-engine `r2/speed-host`; handed over to a fresh lane)

Builds R2_ENGINE_SPEED_DESIGN steps 0, 1, 3, 4, 10, 11 (host, module, kernel API). The owner's rules held: layered (the kernel names no
engine), one cache (the host's), no section 4 hack, no tolerance, no default flipped, nothing in-tree removed.

**Done (committed, pushed; proof not yet green, see RUN 1):**

- **Step 0** (ae560aff6, harness 2 uncommitted then committed as wip, below): `RiskSpeedCheckTest` opens both paths cold (in-tree's
  start-up capture and preload off), counts the host's engine asks and cache misses per headline of each phase (`engines.answers`
  counters), records the engine card, a desk-limited second viewer with sign-in on (`-Dspeed.second-viewer`, default on: tokens minted
  in the test), `-Dspeed.gate=true` asserts section 6 (an unmeasured criterion fails the gate), `-Dspeed.lake=<folder>` reads one shared
  read-only lake (`<bench scratch>/lake-100k`: lake/ and vargen/, never rebuilt per run); `-Dspeed.pages=true` (wip) times the
  risk page families on the engine path (bank, desk and book headlines, the tree, a book's positions, position pages, the role Homes:
  p95, p99, max, pages over 1.5 s) for the owner's page goals (95 % within 300 ms, 99 % within 600 ms, none over 1.5 s; not a gate).
- **Step 1** (8502ec004): `VarEnginePath` resolves the engines, the risk measure service and the risk limits once (`SingletonSupplier`); the
  date's index once per request (a request attribute keyed by person, date, currency); the tree reads the hierarchies, the limits rule and
  the lens once; node names kept once per date, hierarchies and reference-data version (`VarLoader.names(date, hs)`, `KeptNames`
  weighed in bytes, Admin, Caches `var.names` in the small pool, purged with `var.views`).
- **Steps 3 and 4** (12b3199f8, 2cd9e2c79; drishti-engine f4730dc, 8a162e6): `Engines.ask` returns `EngineAnswer` (`EngineTable` read
  in place, `find`, `shaped`, `Sized`); the host's ONE answer cache (`EngineHost.answers`, drishti-engine `AnswerCache`): bytes
  (`drishti.engine-lib.answers-mb` 256, replacing the count `drishti.engine-lib.answers`; CONFIGURATION.md regenerated), joined to the
  memory budget's `engine.answers` pool, keyed by the stamp (the inputs' lake data versions and the caller's visibility), dropped by the
  data-version look (stale), when a snapshot's last session closes (`Sessions` closed callback), at an instance's start and shutdown, by
  Admin whole or per business date; shaped values live in the cache entry. `VarEnginePath.indexes` deleted (it was a second cache AND a
  session-isolation defect: it served the administrator's 100,000-row index to a desk-limited viewer of the same date and data, whose
  engine book has 1,000 rows; the step 0 harness found it: `DRS-1022 row 1000 is not a row of this date's book (0 to 999)`). The index
  is a shaped `EngineScopeBook`, node-var rows by `find`, parametric figures shaped once per answer. Exposure and margin model paths moved.
  Step 4: request hashed once and carried (`Request.hash`, `HostContext.stamp` reuses it), options hashed once, input stamps from data
  versions without a read (`LakeInputs.Table.stamp`, fixed per session), audit line names a list over 32 items by its count, log read
  from an index, session inputs released at close. Guards: `ShapedAnswersGuardTest` (no shape function reads the caller),
  `CachesWeighedInBytesTest`, `ArchitectureRulesTest` green; `EngineHostTest`, `AnswerCacheTest`, `SessionsTest`, `ApiSurfaceTest`
  (surface regenerated) green. Spec text (drishti-engine SPEC 3.2, 3.3, 5.2 rule 8, 13 rule 6), ENGINES_IN_DRISHTI.md, EN-76 and EN-77
  written. origin/r2/vres merged (72551491f; `inputsChanged` now drops the engine's entries of the one cache).
- **Not done in step 4, with the reason**: signature and visibility "per entitlements version": the kernel has no entitlements version
  (roles, packs and the user directory each change it); adding one is a kernel change outside the host, for under 1 % of a warm ask.

**RUN 1** (11:17; incremental reactor build, risk JARs rebuilt): `ConsumersSideBySideTest` **green** (117 answers, 0 differences, mapped).
`RiskSpeedCheckTest` 100K mapped **failed in the harness, not in a figure**: `404 ... the engine markets-pack has no node MGMT~DESK-047 on
2026-09-30` at the second viewer's alternation (it asked a node the desk-limited viewer cannot see; fixed in the wip harness: the
alternation asks MGMT~BANK). Every phase before it ran (cold opens, inner, leaf, tree: their differ list was empty, else the test would
have failed on them later); but the JSON is written only at the end, so RUN 1 has **no figures**. The test took 2,615 s, far longer than
lane B2's runs: not yet explained (the wip harness now writes a partial JSON with `inner_done_ms`, `leaf_done_ms`, `phases_done_ms`
before the second viewer, so the next run says which phase). `RiskSideBySideTest` was stopped by the hand-over (not run to the end).

**What remains:** (1) rerun the light proof (RiskSpeedCheckTest 100K mapped with `-Dspeed.lake`, RiskSideBySideTest mapped) on this
branch and read the phase times; if the 2,615 s is the engine path, profile (`PROF=1` in `<bench scratch>/speedA/combo.sh`).
(2) Step 10 (rows, row-groups, RowSet.digest; scope outputs `group-by`; `hostPositions` from the index) after S2's step 8 is merged.
(3) Step 11: the gate run, both tiers, `-Dspeed.gate=true -Dspeed.pages=true`, the full proof P, BENCHMARK.md section 23 rewritten
(before: lane B2's figures in section 23 today).

**Traps:** the harness `combo.sh` copies is `<bench scratch>/speedA/combo.sh` (Maven repo `i8-m2-speedA`; `--engine` installs
drishti-engine `r2/speed-host`, which Drishti and drishti-<app> compile against: `Request` gained a component, its 7-argument constructor
kept); the test log name is cut at 90 characters, so two runs of the speed check share one log file; `target/g14` of this worktree is a
link to `<bench scratch>/speedA/g14` (never `mvn clean` it without `-Dspeed.lake`); the settings catalogue needs
`DRISHTI_TOOLS_HOME=<lanes folder>/tools-111` (never the platform folder). EN numbers 76 and 77 are taken: S2 starts at 78.

### Status, R2 lane V (2026-11-28 10:2x, branch `r2/vres`; drishti-<app> `r2/vres`)

- **MEASURE side by side: green on both tiers, now part of the default run** (the `-Dsbs.vres` gate dropped). Built fresh (full reactor
  install: the exec jar and the `.dmod` newer than the last change; lane B's red run had read an older build). The 45 differences of
  lane B's run were: 43 `measure-result` records differing **only in run keys** (the request id, the stamp's `computedAt`, the cached
  result's `generation`, the provenance's `COMPUTED_AT`, `COMPUTE_MS`, `LOADED_MS`, `CACHE` hit or miss, and the stamp's `resultHash`,
  a digest of the record's rows, which carry those provenance clocks: two in-tree servers differ there too), and the 2 report runs
  (below). Every figure, part (`CHILDREN`), P&amp;L vector (`PNL`, raw doubles), `WORST`, `K`, `ES_COUNT` and word was already equal: no
  computation change was needed. `ConsumersSideBySideTest` now leaves out exactly those run keys (`RUN_KEYS`) and compares the rest,
  the provenance's words included (before, the whole provenance and the result's meta were left out). Proof after merging
  `r2/consumers-speed` (`22e9aea05`): 58 `measure-result` records each tier (43 answered, 15 refused in-tree and on the engine alike),
  **0 differences** on the mapped and on the heap tier; `PackagedVarGoldenTest` green (2/2, mapped).
- **The two other reds, fixed at their cause (10:2x)**: (1) the report runs on the engine path (`annual-report-var` refused "not found:
  risk/official-results@1 for date 2026-09-30", `var-backtesting-chart` 0 days tested against 2): the role Home's snapshot asks the engine at
  start, before the official captures are published, and the engine session it opened kept the 0 published records it read (the
  engine file declares no `data-version` trigger, so nothing made it stale). Now each capture's publish calls `Engines.inputsChanged("official-results")`
  (kernel API, a default method; `EngineHost`/`HostedEngine.inputsChanged`): every engine that binds the kind stales its open sessions
  and drops its kept answers, so the next ask reads the published records again. The table read is unchanged (kind `official-results`,
  connector `var-results`, the same one both paths read). (2) The position page's trade links `pending` against `resolved`: a page answers
  within its link budget and marks a link not yet fetched `pending` (the console fills it in); the test now asks a page again while a
  link is pending (bounded, 60 s), the figures untouched.
- **Proof (full reactor install, exec jar 10:15, `.dmod` 10:15)**: `ConsumersSideBySideTest` **117 answers, 0 differences on the mapped
  tier and on the heap tier** (2 report runs, 57 pages, 22,868 page items, 58 MEASURE records); `PackagedVarGoldenTest` 2/2 (risk measure
  167,372,692, ES 210,131,972); kernel-api `ApiSurfaceTest` 3/3 (surface regenerated with `Engines.inputsChanged`).
- Maven: `<bench scratch>/i8-m2-r2vres`, `i8-m2-r2vres2` (removed at the stop).

### Status, R2 lane B2: engine speed (2026-11-28 09:4x, branch `r2/consumers-speed`; drishti-<app> `r2/consumers-speed`)

- **Built**: the host's answer cache (engine specification 13 rule 6) in the kernel's engine host: a final answer kept by its stamp (the
  asking session's own input stamps, options, the request with its visibility signature); a start or an options change empties it; Admin,
  Caches `engines.answers`; `drishti.engine-lib.answers` (256, 0 off). The engine keeps no cache. An engine's own log lines reach the
  server log. Zero copy logs why a view is not served (host) and whether the rows were read in place (engine).
- **Zero copy reached end to end**: the host served the hot file's float32 rows of the date and the engine read them in place; figures the
  same bits as with it off. (The earlier runs never reached it because the test server ran the 06:13 exec jar and `.dmod`: a partial
  build does not repackage them.)
- **Speed (BENCHMARK.md section 23)**: every figure equal on both tiers; the engine path is still outside the bound: inner node p50 141 ms
  against 22 in-tree, a leaf's first ask 405 against 18, the tree 4,677 against 550 (mapped; heap: 150/23, 528/20, 1,479/144). The cache
  answered 2,295 of 2,605 asks.
- **Profile** (JFR, mapped, zero copy off; detail for the design in `<bench scratch>/r2b/PROFILE_SUMMARY.md`): engine headline
  samples: 47 % the date's first open in the engine (index tables 18 %, input reads 17 %, book 13 %), 27 % summing each part's rows (a
  leaf's positions), 7 % shaping cached answers; host side of warm asks: 38 % one bean lookup per tree row (`VarEnginePath.tree`,
  `limits.getIfAvailable()`), 26 % shaping whole cached tables to read one node (`AnswerShapes.plain`), 7 % the index per ask, 6 %
  row maps; the stamp and parameters under 1 %; GC 5.9 s in 229 s. The fixes are designed in `R2_ENGINE_SPEED_DESIGN.md` (Fable) and
  built by another lane; nothing of them is built here.
- **Regression**: `EngineHostTest` 9/9 (a new case: hits, viewers apart, purge); `RiskSpeedCheckTest` three runs, 0 differences. Not
  rerun after the cache: the side by sides and `PackagedVarGoldenTest` (the next lane's, with its changes). No default flipped, nothing
  removed, no tolerance loosened.

### R2 gate brief (lane B, 2026-11-28; for the Fable R2 gate)

Every switch below defaults to in-tree (or off); nothing is removed yet. "Proof" is the side by side that runs both paths over one lake
(two servers, or `path=` on one) and compares every field; figures are raw bits unless a tolerance is named. Tiers: mapped (default,
float32 position rows) and heap (`-Dsbs.tier=heap`, float64).

**Switches.**

| Switch (`drishti.module.<domain>.`...) | Env | Default | What it routes |
|---|---|---|---|
| `<engine>.route` | `DRISHTI_VAR_ROUTE` | `in-tree` | every `/api/v1/risk/var/*` route listed in Appendix A (a request may name `path=`) |
| `var.consumers.route` | `DRISHTI_VAR_CONSUMERS_ROUTE` | `in-tree` | what reads risk measure inside Drishti: role Homes, Home backtest, regulatory report runs, desk / legal-entity / system-basket / position pages |
| `exposure.route` | `DRISHTI_EXPOSURE_ROUTE` | `in-tree` | every `/api/v1/risk/exposure/*` route in Appendix A, the exposure Home panels and pages |
| `margin-model.route` | `DRISHTI_<ENGINE>_ROUTE` | `in-tree` | the margin model routes (lane A) |

**Routes and consumers, with proof and counts** (Appendix A has the detail of each row).

| Family | Proven on the engine path | Proof (counts) | Tiers |
|---|---|---|---|
| Risk measure headline, tree, contributions (nodes, leaf positions), P&L path, horizons and stress set, other confidences, overrides, every scope kind, what-if (nodes and any scope), history (replay and official), statistics, backtesting, captures and compare, parametric (within relative 1e-12, owner 6.6 (4)), reporting currency (CAD) | `RiskSideBySideTest` 14/14 + overrides, `RiskSideBySideCadTest`, `RiskMaxPartsSideBySideTest` (lane A) | headline 1,572 answers, 3,918/3,918 raw bits; tree 786 rows; contributions 1,572; path 786 (1,572 raw bits); scope kinds 300; what-ifs 393 + 39; history 864; statistics 2,144 (15,946 numbers); backtesting 402 (14,187 numbers); captures 786 pairs; parametric 2,023,570 numbers within 1e-12 | both |
| Risk measure goldens | `PackagedVarGoldenTest` | BANK risk measure 167,372,692, ES 210,131,972; 12 cases, > 1,500 scopes; 9 EUR answers re-recorded by owner decision 6.6 (2) | mapped |
| Risk measure consumers: role Homes, Home backtest | `HomesSideBySideTest` | 12 tables, 1,054 rows | mapped |
| Risk measure consumers: report runs, desk and legal-entity pages, **system-basket and position pages (lane B)** | `ConsumersSideBySideTest` | 59 answers, 0 differences (2 report runs, 10 desks, 4 entities, 28 system baskets, 15 positions; 22,868 page items) | both |
| Exposure: scope, profile, collateral, uncollateralised, counterparty grain, pre-trade (exact, proxy, supplied MtM), contributions, tree, page figures, audit line, distribution, what-if, GROUP: scopes, official record, captures and compare; exposure Home panels and pages | `ExposureSideBySideTest` 12/12, `ExposureHomesSideBySideTest`; drishti-<app> `CcrRecordedIT` | 204 + 408 answers (560 recorder raw bits on heap), 46 counterparty rows, 762 contribution answers (2,380 rows), tree 5,448 values, 100 pages, 408 distributions (54,672 values), 163 what-ifs, 230 group answers, 69 proxy checks | both |
| Margin model | `SimmSideBySideTest` (lane A) | 230 answers | mapped |

**What stays in-tree only** (a reader of risk measure figures with no engine path yet; each keeps working on in-tree):

| Reader | Why not yet | What the engine path needs |
|---|---|---|
| `VarResultEngine` (`measure-result`, MEASURE: FORM results, blotters, AI tools); **figures from the engine built (lane B, `fd54365b0`); side by side green on both tiers (lane V: 43 records, 0 differences; in the default run)** | the record carries the headline's words (kind, label, scenarios, horizon, method, set, provenance, backtest block) and the raw vector beside the figures; the engine headline answers the figures only | a host-only "words" function (no in-tree vector), the figures from `node-var`/`scope-var`, `scope-path` (k, ES count, worst, raw PNL), the children from `scope-contributions` (VarEngineParts for trades and positions), `scope-backtest`; a side by side over `/api/v1/entities/measure-result/<id>` |
| `VarPivotProvider`, `VarPivotLens`, `VarPivotCodes`, `MrCubeExtras` (BI pivot, MR cube) | a risk measure per pivot cell (any grouping of rows) at pivot scale: one `scope-var` per cell is one ask per cell | a batched row-set output (many row sets, one ask: `scope-var` over `parts` without the contributions), then the pivot side by side |
| `VarFlightForm` (`var.scenarios`, `var.parts`; live stream) | the engine gives no vectors out except a scope's P&L in `scope-path`; parts' vectors are one ask each; the stream follows the in-tree intraday stamp | `var.scenarios` from `scope-path` (PNL, risk measure, ES) is direct; `var.parts` needs a parts-vectors output (or the zero-copy views read out through Flight, 3a.2); a Java Flight client in `drishti-modules-it` for the side by side |
| `VarNumberExplainer`, `VarWhyPanels`, `VarExplain` ("?" and the explain routes) | they read the scope's internals (k, the tail scenarios, the parts) from the in-tree scoped answer | the same outputs as MEASURE (`scope-path`, `scope-contributions`) and the explain book over them; side by side of the explain answers |
| The headline's matured items, `within` trees, captures through a lens, terms parts, ad-hoc position scopes' parts | Risk measure leftovers (lane A) | see lane A's status |
| Producers: `VarOfficial`, `VarSyntheticHistory`, `VarPvStream` (intraday) | they write records and P&L, they do not read figures | R2 later: capture from the engine |

**Removal list** (to delete in the commit that flips a family's default, after the owner's word; each line is the in-tree half the
switch replaces; Drishti keeps the host halves named after it):

1. `modules/<domain>/java/domain-compute` **whole module** (moved to drishti-<app> `risk-market`/`risk-counterparty-exposure`/`risk-kernel`): `compute/var/*`
   (`VarBook`, `VarCalc`, `VarMath`, `VarHotFile`, `CurrencyBook`, `CurrencyTotals`, `ScenarioFx`, `ParametricVar`, `Backtest`,
   `StressWindows`, `VarWhatIfMath`, `VarIntraday`, `MappedAggregates`, `OverlayVectors`, `ShardAssembly`, `ShardSkeleton`, `IdIndex`,
   `Cells`, `Columns`, `HierarchySpec`, `PositionRule(s)`, `ScopeExpr`, `ScopeResolver`, `VarLens`), `compute/counterparty-exposure/*`, `compute/regulatory-capital/*`,
   `compute/margin-model/*`, `compute/analytics/*`, `MethodChoices`; except what the host keeps for itself (`ScopeExpr`, `ScopeResolver`,
   `VarLens`, `Cells.Names` move into domain-service or are read from the engine's index: decided at the cut).
2. domain-service `var/` in-tree compute half: `VarService` (scoped vectors, loads, caches), `VarLoader`, `VarIntake`, `VarInputs`,
   `VarIntradayRows`, `VarDate`, `VarTier`, `VarPartTotals`, `VarNodeParts`, `VarMatured*`, `VarShard*`, `VarSharding*`, `VarMeasure`,
   `VarCaches` (risk measure part), `VarCapacityFigures` (risk measure rows), `VarExplainBook`, `VarExplainMath`, `VarPlaygroundModel` (if the playground
   moves), and in `VarViews` every figure computation (headline, tree, contributions, path, history, statistics, backtesting, what-if:
   `VarViews` shrinks to the shaping of the engine's answers that `VarEnginePath` and `VarEngineParts` already do), `VarWhatIf`,
   `VarBacktesting` (in-tree engine half), `VarPeriodStats` (in-tree half), `VarVectorViews` (no in-tree hot file left to hand over: the
   engine's own mapped store replaces it).
3. domain-service `exposure/` in-tree compute half: `ExposureService` (figures), `ExposureLoader` (paths; the reference read stays),
   `ExposureIntake`, `ExposureDate`, `ExposureTier`, `ExposureWhatIf`, `ExposureWhatIfPaths`, the figure half of `ExposureViews`,
   `ExposureExplorer` (in-tree half).
4. The switches themselves and the `path=` parameter (`VarEnginePath.engine`, `consumers`, `ExposureEnginePath` equivalents), the
   in-tree branches in `VarController`, `ExposureController`, `VarFigures`, `VarHomeMeasures`, `VarHomeBacktest`, `VarReports`,
   `ExposureHomeMeasures`, `ExposureFigures`.
5. Tests: the domain unit tests of moved classes (6.4 row 1), the side-by-side tests (they compare against in-tree; the goldens and
   the recorder stay as the proof), `VarHotFileTest`'s Drishti copy; benchmarks `VarTierBenchmark`, `VarScaleBenchmark`,
   `ExposureTierBenchmark` (BENCHMARK.md 2.4, 2.5 rewritten over the engine).
6. Config: `config/engines/var.yaml` and `exposure.yaml` keys that only the in-tree engines read (`threads`, `hot-dates`, `tier.*`, the
   in-tree memory budgets), refused at start through `RetiredNames` (no aliases: owner), each with its `markets-pack.yaml`/`counterparty-exposure.yaml` option named where one exists (6.5 row 2).

Not to remove at the flip (host halves): `VarEnginePath`, `VarEngineParts`, `EngineScopeBook`, `ExposureEnginePath`, `SimmEnginePath`,
the saved and system baskets (`VarSaved`, `VarSystemBaskets*`, `VarBasket*`), captures (`VarCaptures`), the official store and publisher,
the regulatory report definitions and approvals, the access rules (`VarAccess`), the kinds (`VarPositionsProvider`,
`VarSystemBasketsProvider`), and the readers still in-tree above until each has its engine path.

### Status, exposure part 3 (2026-11-27 20:4x, branch `r2/exposure-routes`; drishti-<app> `r2/exposure-routes` 4f904f6)

- **New on the engine path (behind `exposure.route`, default `in-tree` unchanged; Appendix A rows)**: (1) the what-if, both methods
  (`exposure-what-if`, `-profile`); (2) `GROUP:` scopes on every route (param `groups` from the host's group kind alone); (3) the pre-trade
  proxy and the supplied-MtM check (Drishti's check over the engine's what-if); (4) the official record's figures (`exposure-official`,
  `-profile`, `exposure-trade-ee`; hierarchy nodes as the host's resolved members, `scope-members`), the capture following the family
  switch, `GET /official?trades=true`; (5) captures and compare with the engine's figures (`exposure-by-grouping` new), the capture's
  own fields Drishti's. All equal on the mapped tier (numbers in the rows); heap tier: see the regression line.
- **(7) Kit**: `tck/cases/counterparty-exposure/exposure-outputs-by-hand.yaml`, 8 hand cases covering every exposure output of parts 2 and 3. `CcrKitIT`'s
  pre-existing failures: **fixed cheaply** the explain law (an explanation now matches every key column) and the workbook law (a figures
  part names every answered measure; the pre-trade bucket peaks are `MAX` over their consecutive rows, which POI evaluates); **not cheap,
  left**: delivery "links closed" (7 bytedeco/OpenBLAS references, shared with `MarketKitIT`), scan (335 findings: mutable statics,
  reflection, threads in `risk-kernel`/hostcompat), coverage (margin model outputs and switches, the options `model`/`rule`/`im-model`/
  `vector-tier`, the CSA and collateral input columns, NOT_FOUND cases, the engine's codes file `counterparty-exposure.codes.yaml`).
- **(8) The engine-path tree and page flags read the reference alone** (no in-tree paths): `ExposureLoader.reference` (the run, its grid,
  every known grouping's CSA terms and data-quality flags, names, groups, limits; no exposure paths), `ExposureViews.TreeShape` (what
  the tree reads of a date beside its figures: in-tree from the book, on the engine path from the reference and the engine's rows), the
  groupings with paths and their order from `exposure-tree`'s new `ORDER` column, the home legal entity from the engine's trades per
  set; the page flags (`ExposureFigures`) from the reference and `exposure-by-grouping`'s order. Still reading the loaded date for
  their structure: the official capture (nodes over the trades' level columns), captures (the host's answer for its own fields) and the
  pre-trade proxy (the counterparty's sets seen). Same side-by-sides (tree 5,448 values, 100 pages) green.
- **Not done**: (6) margin model on the engine path: the engine's `margin-model` inputs are not bound in `config/engines/counterparty-exposure.yaml` (sensitivity elements,
  the factor dictionary, fx) and the licensed parameter files are host files, not a lake kind (`margin-model-parameters` needs a kind or a host
  supplier); no margin model data in the side-by-side lake; the margin model routes' answer (`SimmAnswer`: regimes, both directions, risk-class rows,
  provenance) needs more than `margin-model`/`margin-model-total` give.
- **Regression at this stop** (drishti 64e7cf999 and (8) on top, drishti-<app> d8851de): `ExposureSideBySideTest` 12/12 and `ExposureHomesSideBySideTest`
  green on both tiers (heap: 560 engine figures equal to the recorder's raw bits); in-tree `Exposure*Test` of domain 43/43; drishti-<app>
  `CcrRecordedIT` green (tolerance unchanged), `risk-counterparty-exposure` tests green; `CcrKitIT`: every case and law green but the pre-existing delivery,
  scan and coverage findings above. Risk measure (mapped tier, before (8)): `PackagedVarGoldenTest` green (167,372,692 / 210,131,972), `RiskSideBySideTest` 14/14 (headline 3,918 of 3,918 raw bits), `HomesSideBySideTest` green (1,054 rows); (8) touches no risk measure class. After (8): `ExposureSideBySideTest` 12/12 and `ExposureHomesSideBySideTest` green again on both tiers (heap: 560 raw bits), domain `Exposure*Test` 43/43. The Homes test now waits for the record the capture at start makes before it captures (under another lane's load the start capture held the lock past the request's 5 minutes). Defaults unchanged; nothing removed from in-tree.

### Status, exposure part 2 (2026-11-27 19:0x, branch `r2/exposure-routes`; drishti-<app> `r2/exposure-routes` 09fba3a)

- **New on the engine path (behind `exposure.route`, default `in-tree` unchanged; Appendix A rows)**: (1) the tree: every node's
  figures from new `counterparty-exposure` outputs `exposure-tree`, `exposure-tree-ee`, `exposure-run` (limit use at the limit's confidence from
  `counterparty-summary` when the tree's is another); the tree's shape, names, groups, reference sets, CSA labels, the viewer's rules
  and the data-quality flags `PAST_MATURITY`/`MPOR_MISMATCH` (the host's reference) stay host-side (`ExposureViews.TreeFigures`):
  5,448 values equal; (2) `ExposureFigures` (grouping and counterparty pages): run id and paths (`exposure-run`), the figures and
  profile at the default and at 99%, flags (`exposure-flags`), `no-paths` in the in-tree words: 100 rendered pages equal (two servers);
  (3) the audit line of the engine-path contributions and distribution reads (`counterparty-exposure-view`, same fields; adds `path=engine`,
  `version=engine`, no `hiddenSets`); (4) the distribution (`exposure-distribution`, `exposure-histogram`, `exposure-fan`): 408
  answers, 54,672 values equal. Every one on both tiers (mapped and heap).
- **Open, host-side reference on the engine path**: the tree and the page flags read the host's loaded date for reference (known
  sets, groups, names, CSA labels, data-quality flags); a reference-only read (without the in-tree book) is open. `CcrKitIT` was red
  before this work (pre-trade workbook names, coverage of outputs without kit cases, delivery/scan findings shared with `MarketKitIT`);
  the new outputs have no kit cases yet (coverage gate).
- **Still in-tree only**: what-if, GROUP: scopes (next: the engine resolves groups from an input, or the host rewrites them to
  counterparties), proxy pre-trade, official records, captures/compare, margin model routes, run/strict, contributions by counterparty or trade.
- **Regression at this stop**: on 9f62a2a0a, mapped tier: `PackagedVarGoldenTest` green (167,372,692 / 210,131,972), `RiskSideBySideTest` 14/14 (headline 3,918 of 3,918 raw bits), `HomesSideBySideTest` green; `ExposureSideBySideTest` 8/8 and `ExposureHomesSideBySideTest` green on both tiers (heap: 560 engine figures equal to the recorder's raw bits); drishti-<app> `CcrRecordedIT` green, tolerance unchanged. Defaults unchanged; nothing removed from in-tree.

### Status, exposure (2026-11-27 17:3x, branch `r2/exposure-routes` = `r2/var-routes` + `r2/exposure`; drishti-<app> `r2/exposure-routes`)

- **Re-proved after the merges, both tiers**: scope, profile, collateral (204 answers; 560 recorder raw bits on heap), uncollateralised
  (408), counterparty grain (46 rows). The mapped tier is now compared too: new `counterparty-exposure` option `vector-tier` (`mapped`: the grouping
  value, exposure and negative matrices float32, read into float64 sums in row order, as the hot file), set from `drishti.counterparty-exposure.exposure.tier`
  in `config/engines/counterparty-exposure.yaml`; drishti-<app> `ExposureParityTest.aHeapBookOfFloat32RowsEqualsTheHotFileToTheBit` (every set, the
  counterparty, the bank, a desk cut, a standalone trade, every collateral model, to the bit).
- **New on the engine path (behind `exposure.route`, default `in-tree` unchanged)**: pre-trade equal (was: bucket order, last-unit use and
  EAD); contributions (`exposure-contributions`, `scope-resolution`); the role Home exposure panels (`counterparty-summary` with the
  stored credit limit). Appendix A rows above.
- **Still in-tree only**: tree, distribution, what-if, captures/compare, official records, contributions by counterparty or trade, GROUP:
  scopes, run/strict, proxy pre-trade, margin model routes, `ExposureFigures` (grouping and counterparty pages: they need the run id, path count
  and the 99% profile beside the 95%), the explain routes; the engine path writes no audit line yet (the in-tree contributions route does).
- **Regression (mapped tier, 18:18)**: `PackagedVarGoldenTest` (167,372,692 / 210,131,972), `RiskSideBySideTest` 14/14 (headline 3,918 raw
  bits), `HomesSideBySideTest` (1,054 rows) green on this branch; `CcrRecordedIT` green with the new options and outputs; no tolerance
  widened.
- **Next**: the tree on `counterparty-summary`/`grouping-summary` with the host's names, groups and known sets; `ExposureFigures`;
  distribution and what-if outputs; then the family's default switch (EXPOSURE_GUIDE 18.1 line) with the owner.

### Status, MC-12 (2026-11-27 16:0x, branch `r2/var-routes` 234a03971; drishti-<app> `r2/var-routes` 673c097)

- **Done: the engine reads the rows as the host's tier keeps them, same element type and reduction order.** New engine option
  `vector-tier` (`heap` default: float64 as delivered; `mapped`): each book (USD, and each book converted from it) keeps every position as
  one float32 row (the float64 sum of its trades, converted once) and the trades of positions of several trades as float32 rows, in the
  hot file's layout and pieces (`MappedMatrix.held`, `VarBook.withFloat32Rows`), read through the same `GroupedVectors`, so every sum
  reads float32 into float64 in the mapped book's order; aggregates stay float64. Drishti's `config/engines/markets-pack.yaml` sets it
  from `drishti.var.tier.mode` (`DRISHTI_VAR_TIER`), so it follows the tier; route defaults unchanged. `VarHotFileTest`: a heap book with
  float32 rows equals a hot file's book to the bit (every position, trade, scope, 30 random sets, every node; 1 and 4 threads).
- **Mapped tier (default), all asserted, `[positions]` and EUR carve-outs removed**: `RiskSideBySideTest` 14/14 green (2,785 s): scope kinds
  300 answers 0 differences (35 before), 678 raw bits; contributions 1,572 answers, 0 position-part differences (542 before); captures
  786 pairs 0 (117 before); P&L path 786, 1,572 raw bits; what-if on scope kinds 39, 0; parametric 2,023,570 numbers all within 1e-12
  (16,020 USD outside before); headline 3,918/3,918 raw bits; tree, horizons, other confidences, history, statistics, backtest 0
  differences. `RiskSideBySideCadTest` every field and raw bit (786). `PackagedVarGoldenTest` (167,372,692 / 210,131,972),
  `HomesSideBySideTest`, `ConsumersSideBySideTest`, `MarketRecordedIT` green. A node in another currency on the mapped tier is checked
  against the in-tree route's exact figures (the golden file, unedited, holds the float64 conversion; the nine whole-unit answers of 6.6
  (2) are that difference).
- **Heap tier (`-Dsbs.tier=heap`)**: `RiskSideBySideTest` 14/14 green (2,527 s; parametric 2,023,570 numbers, history 864 answers, what-ifs 39, all 0 differences), `RiskSideBySideCadTest` green; the engine there stays float64 (`vector-tier: heap`).
- **Intraday tests not re-tightened**: `VarIntradayApiTest`, its Risk-edition subclass and `VarPvStreamTest` compare two in-tree paths
  (a full reload converts the hot file's float32 USD rows, the stream converts the batch's own float64 figures); no engine is involved,
  so MC-12 cannot remove that noise; it is not in the CAD fixture itself, which only makes it visible (half-unit figures tie either way
  at whole units). Closing it needs the in-tree stream to convert from the same float32 rows (in-tree change, not done).
- **Open (zero copy proper, 3a.1)**: the engine builds its float32 rows itself, from the trade rows it is delivered (half the bytes of
  the float64 rows they replace, released after the build); the host's own hot-file rows are not yet handed over as a read-only
  `FloatVectors` view (`InputTable.vectorView`; the engine API already has the type, the host's `LakeInputs` and the domain hot file do
  not serve it yet). The seam is `VarBook.withFloat32Rows`: the view replaces the rows built there, the bits are already proven equal.

### Status, consumers (2026-11-27 13:5x, lane E work in lane G's branch `r2/var-routes`; drishti-<app> unchanged)

- **Done (behind `drishti.module.<domain>.var.consumers.route`, default `in-tree` unchanged; Appendix A rows)**: (1) the role Home risk measure panels
  and the Home backtest on the engine path: the empty engine tables came from the firm word `BANK` being looked up as a node id in the
  engine's node list; the panels now read the headline and the scope history routes proven equal (`HomesSideBySideTest`: 12 tables, 1,054
  rows, every row equal); `VarEnginePath.node(p, date, id)` and `history(p, date, node)` (lane E's, now unused) removed; (2) the regulatory
  Risk measure report runs (`VarReports`: statistics, backtest facts, the backtesting chart); (3) the desk and legal-entity pages' risk measure figures
  (`VarFigures`). New `ConsumersSideBySideTest` (two servers over one lake, three dates captured and published; 16 answers, 0 differences).
  `RiskSideBySideTest`'s capture-and-wait shared as `captureThreeDates` (no change to what it asserts).
- **Every other reader of risk measure figures** (grep of the domain module and the console for the in-tree risk measure service calls):

| Reader | What it reads | State |
|---|---|---|
| Console (`plugins/<domain>/risk_api.py`, `routes/{var,var_regulatory,play,matrix}_routes.py`), tools (`varcli.py`, `bench/var_bench.py`, `drillkit/*`) | the risk measure routes over HTTP | follow each route's own switch `<engine>.route` (no own switch needed); `path=` not sent |
| `VarFigures` position and portfolio pages | headline, contributions by trade and by position, the P&L path series of POS/PORT scopes | in-tree: the engine answers no parts by trade or position; row-set scopes to the bit need MC-12 |
| `VarResultEngine` (`measure-result` compute kind: FORM results, blotters) | the full headline (kind, label, k, esCount, scenarios, horizon, method, set, backtest), child contributions, the path's worst, the raw vector, any lens | in-tree: the engine headline answers a subset of those fields; next after the headline carries them |
| `VarPivotProvider`, `VarPivotLens`, `VarPivotCodes`, `MrCubeExtras` (BI and the MR cube) | a risk measure per pivot cell (any grouping of rows) from `svc.scoped` vectors; the cube's stressed and official dates | in-tree: needs `scope-var` per cell row set at pivot scale (and MC-12 for the bits) |
| `VarFlightForm` (Arrow Flight out) | a scope's vector and parts | in-tree: the engine gives no vectors out yet (zero-copy views, 3a) |
| `VarNumberExplainer`, `VarWhyPanels`, `VarExplain` (the "?" and explain routes) | the headline and the scope's own internals (k, the scenarios at the tail) | in-tree: route family `<engine>.route`, not yet switched (6.3) |
| `VarOfficial`, `VarSyntheticHistory`, `VarPvStream` | produce the official records, the demo history and intraday P&L (producers, not readers) | in-tree (R2 later: capture from the engine) |
| `FrtbService`, `SimmService` | `ScopeMembers` (which rows a scope holds), no risk measure figure | nothing to switch |
| `VarTradeLinks`, `VarCapacityFigures`, `VarReadyRule`, `config/alerts/platform-alerts.yaml` | a loaded date, running state, sizes; no risk measure figure | nothing to switch |
| `ExposureHomeMeasures`, `ExposureFigures` | exposure figures | the exposure family (`exposure.route`, lane D) |

- **Regression at this stop** (default mapped tier unless said): `PackagedVarGoldenTest` green (167,372,692 / 210,131,972), headline
  1,572 answers with 3,918 of 3,918 raw bits, statistics 2,144 answers 0 differences, backtesting 402 answers 0 differences, what-if 393
  equal; domain `Var*`, `*Official*`, `*Backtest*`, `*Regulatory*`, `*Report*` tests 270 green; `MarketRecordedIT` not rerun (drishti-<app>
  unchanged by this work). Two `RiskSideBySideTest` cases red on the mapped tier, neither from the consumers work: (a) captures, 117
  asserted differences in the last unit (float32 position parts, MC-12; **heap tier green: 786 pairs, 0 differences**, as lane G stated);
  (b) the parametric test reached the matrix of a leaf node's positions (lane G part 6 made leaf contributions engine-answered) and the
  engine path refused it as "needs a scope with parts (0)": now refused in words (ask it in-tree) and counted in-tree by the test, as the
  path test does; **heap tier green: 2,023,570 numbers within relative 1e-12, 234 matrices, 0 differences**. No tolerance loosened. Open:
  the leaf node's positions' matrix on the engine (`scope-pmatrix` over position row sets); **the parametric test on the mapped tier is red**:
  519,471 of 2,023,570 numbers outside relative 1e-12, USD 16,020 (it was USD 0 before part 6): the leaf nodes' position parts now
  compared there carry the in-tree float32 position rows (MC-12), as contributions and captures do; the test does not yet tag them
  `[positions]` as the contributions test does. Lane G's to decide: tag and count them, or wait for MC-12.
- **Next**: the `VarResultEngine` headline fields on the engine path (the headline answer would carry kind, label, k, esCount, scenarios,
  lens words), then the position and portfolio pages once the engine answers parts by trade and by position; switch the consumers' default
  only on the owner's word.

### Status, lane G (2026-11-27 13:2x, branch `r2/var-routes`; drishti-<app> `r2/var-routes`)

- **Green at this stop** (default mapped tier unless said): as at the part 5 stop (`PackagedVarGoldenTest` USD 167,372,692 /
  210,131,972, headline 3,918 of 3,918 raw bits, `MarketRecordedIT`, `RiskSideBySideCadTest`), and the domain `Var*`, `*Official*`,
  `*Backtest*` tests (270, `VarOfficialBiTest` now with `BACKTEST_*`). Part 6 side by side on the heap tier, all green: contributions 1,572 answers, P&L path 786
  node paths (1,572 risk-measure/ES raw bits), captures 786 pairs (262 compares with now), other confidences 1,572 answers, every field equal,
  none refused (540 leaf-node cases refused before); mapped tier: `PackagedVarGoldenTest`, headline 3,918 of 3,918 raw bits, contributions
  green (542 position-part differences tagged and counted). Test tolerances: none loosened; the mapped tier's
  position-part figures are tagged `[positions]` and counted, not asserted (the in-tree hot file keeps whole positions as float32 rows,
  MC-12, as EUR/CAD); the heap tier asserts them to the bit. The heap tier's server gets `DRISHTI_VAR_OPEN_HEAP_MB=700` (the in-tree side
  now also keeps the leaf nodes' position vectors: DRS-9502 on the third date at the automatic net).
- **Added in part 6 (behind `<engine>.route` / `path=engine`, defaults unchanged; Appendix A rows)**: (1) the BI table
  `domain.market_risk_var_official` lists `BACKTEST_CONFIDENCE`/`BACKTEST_VAR`: the cause of the first date's bank risk measure reading 0 was the
  lake `official-results` not promoting the two columns (the table fell back to reading documents one by one); the lake (both copies), the
  pack layout and packgen promote them. (2) A leaf node's positions on the engine path: contributions, the headline's parts block, the P&L
  path's part that lost most, the contributions' parametric columns (new engine output `scope-pcomponents`) and so its captures; the
  host supplies labels, sizes, attributes, order and masking (`VarEnginePath.hostPositions`). (3) The headline at another offered
  confidence (`node-var-horizon`/`node-pvar` with the new `lens-confidence`, `lens-es-confidence`).
- **Part 6 open**: more positions than
  `max-parts` and the parts of a scope that is not a node (terms, ad-hoc positions) still refused in words; the headline of a leaf node
  asks `scope-contributions` for every position (incremental risk measure included: heavier than in-tree's cached standalone sums at scale);
  not started: matured items (the intake's matured trades are the host's: they need a vector supply to the engine), `within` trees,
  captures through a lens; the test dataset with backtesting exceptions.
- **Added in part 5 (behind `<engine>.route` / `path=engine`, defaults unchanged; Appendix A rows)**: (1) `GET /backtesting` from the
  engine's `backtest` and `backtest-days` (6.6 (5): the published record carries `BACKTEST_CONFIDENCE`/`BACKTEST_VAR`, contract 1.6):
  402 answers, 14,187 numbers, every field and bit equal; 320 days tested at 0.99 and 320 at 0.975; the side by side's lake now holds
  `desk-pnl`. The demo's two tested days have no exception, so the exception rows are equal but not yet exercised by data. (2) Captures
  and compare (6.6 (6)): 246 capture pairs every field equal, each pair compares with no change, 82 compares with now equal. (3) The
  side by side no longer sleeps 11 s: it polls the published records' reader until it serves the bank's record of every captured date
  (the id from each capture's answer: the start may have captured 09-30 already, so the newest date alone was not enough).
- **Added in part 4 (behind `<engine>.route` / `path=engine`, defaults unchanged; Appendix A rows)**: (1) `GET /scope/history` of a node with
  official records, from the new `official-history` and `official-backtest` over `var-history`: 260 official answers, 649 rows, every
  field equal; the host reads an input the engine declares `per: []` (not per date) on every date its kind holds (`LakeInputs`,
  `KindData.dates`; ENGINES_IN_DRISHTI.md), and `PackagedServer` points the published records' reader at the publisher's root
  (`LAKE_VAR_OFFICIAL_ROOT`). (2) `GET /statistics` from the new `official-statistics`: 2,144 answers, 15,946 numbers, every field and
  bit equal. (4) parametric, within relative 1e-12: the P&L path's block and normal curve of a node, the contributions' columns and totals
  of its children and their matrix (new `scope-pmatrix`): 246 + 246 blocks, 768 rows, 234 matrices (123,706 numbers with the headline
  and tree blocks); the headline's block through a horizon or the stress set (`node-pvar` through the lens): 1,441 blocks, 25,938 numbers.
- **Open**: (a) the default mapped tier: EUR/CAD a few units apart between the paths (MC-12's float32 view closes it); (b) `MarketKitIT`
  still fails on drishti-<app> for reasons outside lane G (the working JAR is copied by hand after `MarketRecordedIT` passes); (c) an
  engine session opened before an official capture keeps the records it read until it closes (`markets-pack` has no `data-version`
  trigger): the engine path refuses in words (records differ from the store; the backtest names the node, date and both figures);
  (d) closed in part 6 (the BI table lists `BACKTEST_*`).
- **Remaining risk measure routes** (in-tree only, refused on the engine path in words), next in order: expression and ad-hoc scopes' parts (terms, positions) and a leaf node over `max-parts` (the host's cut with the totals over all parts), and a parametric block of a scope that is not a node; matured items; `within` trees; captures through a lens; the Homes' engine tables (lane E).

### Stated at the flip (i8, 2026-11-28, Fable gate conditions 3 and 5)

- A server load is seen at once by the connectors only; the engine host sees it at its poll (up to 10 s). i9 item.
- `PreparedDateTest` was green WITHOUT `-Dspeed.gate=true`: green without its gate assertions. Its gated assertion (the new version ready
  within 20 s of the commit) would have failed at 20,951 ms. i9, with external readiness.
- `CcrRecordedIT` did not run in this round (the drishti-<app> reactor stopped at `MarketKitIT`; green in RUN 5); `RiskSideBySideCadTest`
  and `RiskMaxPartsSideBySideTest` ran on the mapped tier only.
- **i9 carry-in**: margin model on the engine route refuses DRS-1002 (its missing input, named) before saying the engine is missing; the kernel
  guard's KNOWN entries, each to move into its module (`KernelNamesNoEngineTest`): kernel `application.yaml` imports three domain engine files;
  the command line's offline defaults name the exposure engine's settings and `data/counterparty-exposure/hot` (`CliLauncher`); the demo risk account is granted
  `markets-pack` and `counterparties-pack` by name (`DemoAccounts`); the sizing planner and its workbook size the exposure engine (`capacity/`); two dates in turn at 100,000 positions never
  measured (one date in that lake).
- **i9 carry-in (final combine)**: Rachana's kv binder drops the field paths when a record panel has `rows:` (`core/record-card`,
  `core/field-list`), so the H2 record conversions are undone until a Rachana release keeps them (`corefrag.py` leaves `kv` inline);
  the H2 tests cannot draw the derived kinds lei-group, lei-country and country-group, nor price-history (their `UNDRAWN` reasons); the
  generators `tools/packgen/<domain>/make_packs.py`, `make_sutras.py`, `make_data.py` and `tools/packgen/world/make.py` still write the
  pre-i8 layout (domain `economy`, deal screens under the trading pack): their `--check` is red and must not be run with writing.
- **Rollback of the flip**: `DRISHTI_VAR_ROUTE=in-tree` and `DRISHTI_VAR_CONSUMERS_ROUTE=in-tree`. The build places the two the domain application
  JARs (`markets-pack`, `counterparty-exposure`) in `lib/engines` from the pinned drishti-<app> (`drishti.<app>.version`; the tag v0.1.0 at release).

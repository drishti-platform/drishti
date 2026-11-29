# i9a pre-build review (Fable gate, 2026-11-29 17:35)

Read-only review of the whole i9a code before its one build and one drill. Nothing was built, started or run: static reading and git.

- Drishti `i9a/c20` `ca00f5ab7c` against `i8/develop` `2503bc1761` (432 files, +31,034 / -2,611; 59 commits).
- drishti-risk `i9a/c20-engine` `7ea3c8c` against `release/0.1.0` `1ac4431` (51 files, +4,213 / -523).
- Compile state: the last compiled Drishti commit is `93239307af`. The 51 Java files changed after it (gap lanes, C14, CCR follow-ups, both
  C20 commits) have never been through javac. They were read for signatures, arity, package-private access and definite assignment; no error
  was found, but that is reading. drishti-risk main code was compiled by ad-hoc javac only; no Maven build of `7ea3c8c` exists.

Paths: `BS` = `modules/banking/java/banking-service/src/main/java/com/ash/drishti/banking`, `IT` =
`testing/drishti-modules-it/src/test/java/com/ash/drishti/it`, `RISK` = the drishti-risk worktree.

## Verdict

**NO-GO as the branches stand; GO once the three blockers and the fix list of section 2 are in.** Nothing found is architectural: the
blockers are one tracked file, the build inputs, and tests that cannot fail. The design decisions D1 to D6 are implemented as decided, with
one exception to raise with the owner (finding F4: non-USD official records now go into the published table).

## 1. Blockers

| # | What | Where | Why it blocks |
|---|---|---|---|
| B1 | `.jqwik-database` (4 bytes) is tracked at the repository root, added by `a71b5357af` | repo root; `tools/test_no_hidden_names.py:74-77`, `ALLOWED` line 30 | The guard fails on any tracked dot-name outside the list: the tools lane is red for certain. `git rm` it (no pom names jqwik). |
| B2 | The build's inputs do not exist yet | `pom.xml:118-119`, `packaging/dist/pom.xml:264-266`; drishti-engine `origin/i9a/openblas` `b29ceda` | (a) drishti-engine's `org.bytedeco.` provided prefix (`Platform.java:31`) is only on `i9a/openblas`, not merged to develop; of the scratch repositories only `i9a-risk-m2` holds an engine-host with it. The engine JARs no longer carry bytedeco, so a build that resolves the older SNAPSHOT binds Java silently and `OpenBlasBoundTest` goes red. (b) `drishti.risk.home` defaults to `<repo>/../drishti-risk`, which does not exist beside a lane worktree; the dist build stops without the two JARs. (c) `7ea3c8c` has never been built by Maven; its kit log reports "2 class references resolve nowhere (org.bytedeco.javacpp.Loader)", a scan problem and a coverage gate problem: confirm whether the Maven build treats these as failures before spending the one build. |
| B3 | The engine-path tests cannot fail, so the one drill would prove almost nothing about the engine path | `IT/RouteShapes.java:237-246`; `IT/VarRouteShapeTest.java:82-166`; `IT/ExposureRouteShapeTest.java:101-155`; `IT/RefusalsClosedTest.java:136-142`; `drishti-console/tests/test_*_engine_browser.py`, `test_role_home_engine.py:57`, `risk_engine_stack.py:38-55` | Any case with a cause aborts (skips) when it differs. About 80 of 95 VaR cases, most exposure cases, all 39 refusal sites and all ten console engine cases still carry one, although the gap lanes and C20 claim them closed. `tools/drill.sh:586-589` only prints the list. Remove the causes of every closed gap (or fail the lane when `target/i9a-expected-red.txt` is not empty). |

## 2. Fix before the build

Product code (needs the build, so it must go in now):

| # | Sev | What | Where |
|---|---|---|---|
| F1 | FIX | `ModuleWiring.siteFile` (new) is called for every `engines/*.yaml` the module loader's scan returns. By reading, the scan also returns the kernel's own files (pivot, flight, dataload, memory-lake, openblas) and var/exposure/sensitivities, which `application.yaml:42-47` still imports. It adds the site file under the name Spring Boot gives an import; `addBefore` removes an equal-named source first, so the site's file drops from above `application.yaml` to just above the module's shipped copy, below the jar's copy of a kernel engine file. A site's edit of a kernel engine file (Admin, Engines writes them) would then lose to the jar, and the names are removed from the kernel environment when banking stops. No value changes with unedited site files (checked: the copies are identical and no key collides with `application.yaml`). That the names match exactly is inferred. No test covers it. Fix: call it only for files the module itself ships and skip when the environment already holds the file. | `kernel/drishti-server/.../modules/host/ModuleWiring.java:135-183, 250-253` |
| F2 | FIX | Report runs on `var.consumers.route=engine` call `engine.statistics` and `engine.backtesting` without `VarEnginePath.orInTree`: the shapes answered in-tree by design (no record yet, synthetic history unbound, records before 1.6) reach a report as a 400. Only `VarRegulatoryController` routes them. | `BS/var/VarReports.java:74, 84`; `BS/var/VarEngineHistory.java:283, 292, 408, 464` |
| F3 | FIX | The shaper's provenance is state-dependent and partly invented. When the in-tree date is not held it writes fixed words as facts: `scenarioFx: "none needed (every trade in USD)"`, `rejected: 0`, `failed: 0`, `scenarioPvTrades: 0`, `inputsBySystem: {}`, `input: "P&L vectors (USD)"`. After the flip that is the normal case. The shape tests compare key names and types only, and `ConsumersSideBySideTest` now ignores `INTRADAY_REJECTIONS, SCENARIO_WINDOW, INPUTS_BY_SYSTEM, FX, ENGINE, TIER` (C2 was closed by the ignore list). Say "not read on the engine path" (or null) instead of a false fact. | `BS/var/VarEngineShape.java:286-296, 359-425`; `IT/ConsumersSideBySideTest.java` |
| F4 | FIX, owner | **Official records of every currency are now published to `var-official` with a new `CURRENCY` column, on every route (in-tree too).** With the shipped `official.currencies: [USD]` the rows are the same plus one column. With `[USD, EUR]` the table holds two rows per node, date and version, and: (a) the row id `NODE@date#vN` is the same for both currencies (`VarPublisher.java:168`); (b) `market_risk_var_latest` keeps one row per `NODE_ID` by latest `RESULT_VERSION`, so the BI report "Market risk: VaR" shows one currency or the other without saying which; (c) `CURRENCY` is not promoted and not a column of `market_risk_var_official`, so no reader can filter it; (d) the contract's key and grain still say `NODE_ID, RESULT_VERSION`. Contract rules (docs/contracts/README.md section 13): an additive column is a minor version with a change-table row. `var-official.contract.yaml` stays `1.3`, `VarPublisher.CONTRACT_VERSION` stays `1.6`. Stale words say USD is "the only one published": `config/engines/var.yaml:154` and the module copy, `VarProperties.java:331`, `docs/guides/VAR_GUIDE.md:2963, 4177`, `docs/admin/CONFIGURATION.md:1884, 4297`. Fix: bump both versions with the change row; add `CURRENCY` to the key, the id of non-USD rows, the promote lists (three places) and the two table models (`var_latest` keys `[NODE_ID, CURRENCY]`, or a USD filter); correct the words. Other readers checked: regulatory reports and the explorer history read the content store, not the table; the engine's `backtest`, `official-statistics`, `period-stats` and `regulatory-report` read USD only. An engine 0.1.0 JAR against a table with non-USD rows would mix currencies. | `BS/var/VarOfficial.java:306-340`, `BS/var/VarPublisher.java:41, 103`; `modules/banking/packs/market-risk/contracts/var-official.contract.yaml:21, 174`; `config/tables/banking/market_risk_var_latest.table.yaml`, `market_risk_var_official.table.yaml`; `config/lakes/banking/var-official.yaml:28` |
| F5 | FIX | Position keys through the stressed lens: `positionParts` and the `trade` case take the position index from the lens's book (the stress book); `TRADE` is mapped back, `POSITION` and `PART_KEYS` are not, and the host maps them against the normal-set positions. A stress set that lacks a trade shifts the indices: rows mislabelled or dropped. No kit case combines `stressed` with `part-by`. Latent on the sample lake if its stress set holds every trade (inferred). | `RISK/java/risk-engine-market/.../MarketScopes.java` (`positionParts`, `listed`); `BS/var/VarEngineParts.java:778-783` |
| F6 | FIX | `official-statistics` `SYNTHETIC` counts period dates where any visible node's record is synthetic; in-tree counts the asked node's finite points that are synthetic. The host takes the engine's number. | `RISK/.../MarketHistory.java` (`officialStatistics`); `BS/var/VarPeriodStats.java:142`; `BS/var/VarEngineHistory.java:341` |
| F7 | FIX | drishti-risk reuses a released version: every pom goes from `0.1.0` back to `0.1.0-SNAPSHOT`, the CHANGELOG retitles `0.1.0` "(unreleased)". i8 pins 0.1.0; the descriptor has grown many params and columns. Make it `0.2.0-SNAPSHOT` (or 0.1.1) and keep the 0.1.0 section, or `lib/engines` can hold two different JARs with one name. Drishti's `pom.xml:118` follows. | `RISK/java/pom.xml:21`, `RISK/CHANGELOG.md`; Drishti `pom.xml:118` |
| F8 | FIX | The synthetic kind was added to `pack.yaml` by hand; the pack's generator does not know it, so the next `make_packs` run drops it. `module.yaml` lists the kind but not `VOFS` under `functions`. | `tools/packgen/banking/var_kinds.py:68, 76, 113`; `modules/banking/module.yaml:370-429` |

Tests and kit (must be in the build because the one drill runs them):

| # | Sev | What | Where |
|---|---|---|---|
| T1 | FIX | `ExposureSideBySideTest` skips whole in the drill: `assumeTrue(-Ddrishti.risk.recorded)` in `@BeforeAll`, the pom default is empty and nothing in `tools/` passes it. | `IT/ExposureSideBySideTest.java:74`; `testing/drishti-modules-it/pom.xml:48` |
| T2 | FIX | `SyntheticHistoryOnEngineTest` removes `path` from the engine answers without asserting it was `engine`. Since C20 routes synthetic shapes in-tree when the kind is not bound, the test can compare in-tree with in-tree and D1 stays unproven. | `IT/SyntheticHistoryOnEngineTest.java:66` |
| T3 | FIX | Kit case `laws: []` turns off every law (seed, threads, isolation, explain), not only absence. Use `{ skip: [absence], why: ... }`. | `RISK/tck/cases/ccr/today-mtm-from-stored-members-by-hand.yaml:49` |
| T4 | FIX | `RefusalsClosedTest` X3 request names counterparty `CPTY-1`; the recorded shapes use `CP-ALDERSHOT` (so it probably never answers 200; inferred). | `IT/RefusalsClosedTest.java:83` |
| T5 | FIX | Drill arguments to set, or the checks do not run: `-Ddrishti.risk.home=<built i9a-c20-engine>`, `-Ddrishti.risk.recorded=...`, `-Dspeed.exposure=true -Dspeed.ccr-lake=...` (the D3 bars are opt-in), `DRISHTI_PYTHON` as an absolute path (`PackagedServer.java:95-99` fails every lake test on a bare `python3`). The gate marker (`gate_marker.py:44-58`) does not look at `lib/engines` or the engine build: use `--regate` after rebuilding the JARs, and check their sha (`requireRiskJars` accepts any `*.jar`). | `tools/drill.sh`, `tools/drillkit/gate_marker.py` |

## 3. Answers to the seven questions

**1. Shipped defaults (routes in-tree): does an existing answer change?**
- `VarController`, `VarRegulatoryController`, `VarBacktesting`, `VarFigures`, `VarCaptures`, the exposure and SIMM controllers: every change
  is inside the `engine(route)` branch. The in-tree answers are untouched. NOTE.
- Changes that do reach a default server: F4 (the `CURRENCY` column on every published row; more rows only when a second currency is
  configured), F1 (site engine files), and the items below.
- Synthetic kind (D1): the kind, the mnemonic `VOFS`, its form and its table are in the market-risk pack on every server, not only demo
  ones; only the engine binding and the publishing are demo-only. A bank's server shows `VOFS` in the command catalogue and the table
  catalogue with a table that never exists, and the `var-results` connector now names two tables. NOTE: check in the drill that the
  connector is healthy and `VOFS` answers empty, not an error, on a default server.
- Production refusal: `drishti.regulatory.synthetic-history` on refuses the start under the production profile
  (`ProductionProfile.java:137`), and a `DRISHTI_PACKS` name no layer has refuses it too (`PackEnvironmentPostProcessor`, only names whose
  failure is DRS-1041). Both as decided. NOTE.
- `config/engines/market-risk.yaml:34`: the kinds list is made by pasting `var-official", "var-official-synthetic` inside quotes. It works
  (the synthetic test bound both kinds in the gap run) but CONFIGURATION.md prints the fragment as a default. NOTE.
- `VarOfficial.node` still computes the in-tree scope and headline on the engine route and overlays the engine's figures: step 10 is not
  done there (double compute at capture). NOTE.

**2. Engine path correctness.**
- Headline figures stay bit-exact with OpenBLAS bound: the only BLAS call an engine output reaches is the parametric matrix
  (`MarketScopes.scopeMatrix`); node aggregates are Java sums; CCR uses no BLAS. The scale-aware tolerance is applied only under
  `matrix.covariance` and `matrix.correlation` (`IT/RiskSideBySideTest.java:570-585`); everything else keeps relative 1e-12 or raw bits.
  What the owner was told holds. NOTE: no kit case covers `scope-pmatrix`, and the descriptor's "within 1e-12" is not true for
  near-cancelling elements.
- `OpenBlasBoundTest` starts on the shipped routes and asks without `path=engine`: its "auto equals java" compares in-tree figures. The
  engine's bit-equality under OpenBLAS is proven only by `RiskSideBySideTest`. NOTE (make the test ask `path=engine`).
- Worst part per scenario, the `top` cut, the REST totals, the backtest's synthetic count and the 10-day window columns match the in-tree
  rules by reading. `top` measures every part before cutting: fine at 10K, a speed risk at large position counts. NOTE.
- C14 row rules: `NETTING_SET` is a column and scope column of `exposure-path` and `sensitivity-element`, the two inputs the engine
  filters; a rule column a row lacks hides the row (fails closed). The host puts the rule on the paths kind only
  (`ExposureAccess.java:186-192`), and only `ExposureEnginePath.java:1884` passes it; `SimmEnginePath.java:669` passes none, as in-tree.
  The other inputs (netting-set, csa, collateral, trade valuations, limits) are read whole and joined by the visible sets. NOTE: the rule
  text (one id per visible set) is parsed twice per ask; at thousands of sets that is a per-ask cost, and each distinct level set takes one
  of the eight ccr sessions.
- Matured: the engine now drops live rows whose maturity is before the date, as in-tree does; 0.1.0 kept them. The recorded kit bits are
  unchanged, so only one by-hand case proves the rule. NOTE.
- Shape comparison gaps (`RouteShapes.java:126-135, 218`): an engine null passes where a number was recorded, figures are compared at the
  top level only, and nothing asserts the engine was asked. NOTE; with B3 fixed these are the remaining holes.
- F5 and F6 are the two numeric defects found.

**3. Leaks and lifecycle.** No new module-side static mutable state, ThreadLocal, executor, thread, timer, listener or Spring cache in the
whole production diff, in either repository. The row rules reach the kernel as strings; `HostedEngine` keeps kernel classes only. The new
Caffeine cache (`ExposureAccess.java:176`) is an instance field of a module bean. bytedeco as host-provided removes a loader pin. NOTE:
`LeakCheck.java:94-129` clears Spring's `BridgeMethodResolver.cache` by reflection and fails safe, but nothing asserts the field still
exists: after a Spring upgrade the clear stops silently and only the GC guard test would show it. NOTE: `EngineHost.hostNotes` reaches only
the engines present when it is called.

**4. Compile and merge risks.** No conflict markers, duplicate classes, missing headers or unused imports in the changed Drishti Java
files; the largest file is `ExposureEnginePath.java` at 1,971 lines (cap 2,500). `Engines.ask` with row rules has one implementer
(`KernelEngines`), updated. The guard lists match the split (39 named classes, `MAX_LEFT` 0 with 0 hits). The config copies are identical.
The risk is B2 and the uncompiled 51 files. NOTE: two ways to find a path's worst part remain (`VarEngineHeadline.pathParts` and the
engine's FROM columns): the one-way rule.

**5. Test scripts.** B1, B3, T1, T2, T4, T5 above. Also NOTE: `tracked_unchanged` (`drill.sh:738-744`) runs only at the end, so a test
that rewrites a tracked file turns the drill red after hours (run `git status` once after the gate); browser workers are now sized by CPU
(4) and not by free memory, with modules-it at 4 forks of `-Xmx1536m` servers; `CcrPreparedDateTest` (T11) was never written;
`BehaviourDiffTest` (C17 fixed) is the only hard shape assertion and runs on the default routes; the recorded shapes hold no
machine-specific value; the environment scrub removes nothing `drill.sh` sets.

**6. The explain-law skips.** Not two cases: 33 kit cases skip the explain law (base had none): `c20-asks-by-hand` 14, `scope-lens-by-hand`
12, `matured-within-by-hand` 5, `synthetic-history-by-hand` 2 (`:158, :173`). The two synthetic skips are acceptable for the build, but the
reason written is wrong: `official-history` VAR and ES and six `official-statistics` columns are declared `measure: true`; the skip is
needed only because `MarketSession.explain` refuses those outputs (ENG-3005). The honest fix is cheap: drop `measure: true` from the
read-as-stored columns or return a one-step explanation ("the stored record of date, version, capture"). The other 31 skips are a real gap:
every scope output, every lensed output and the matured and within node outputs have no explanation, so an Explain on those cells on the
engine route answers ENG-3005. That belongs in the flip conditions.

**7. Before the routes flip to `engine`.**
1. B3 done and the drill's expected-red list empty for VaR, exposure, SIMM, the refusal sites and the console engine pages; T1 and T2 green.
2. F2, F3, F5, F6 in the build; F4 decided by the owner and done.
3. Explain on the engine route: the 31 skipped kit cases explained, or the host's explain (`VarNumberExplainer`, `VarExplain`) shown to
   answer every cell the pages offer on scope, lens and matured answers.
4. The engine released under its own version (F7) with drishti-engine's bytedeco prefix merged and tagged; Drishti pins both, no SNAPSHOT.
5. The D3 bars asserted in the drill on the 10K lake, SIMM measured (not vacuous); the first ask after start served from a prepared date
   (T11 written or shown by the speed check).
6. `BehaviourDiffTest` green on the new default: key additions only, goldens equal (BANK 167,372,692 / 210,131,972; DESK:RATES 74,633,680
   / 79,246,576).
7. The level-limited exposure viewer checked against the in-tree answer for what the unfiltered inputs show of hidden sets (MtM, limits,
   collateral), and the release notes say that access levels are row rules (D2).
8. `OpenBlasBoundTest` asking `path=engine`; the health card naming OpenBLAS in the packaged server.
9. The official table holds no rows the pinned engine version would misread (F4), and the docs no longer carry the refusal sentences.

## Re-check (Fable, 2026-11-29 18:30)

Read-only again: git and reading, nothing built, started or run. Drishti `i9a/c20` `40f7604643` (11 commits after `ca00f5ab7c`),
drishti-risk `i9a/c20-engine` `53aa3a4` (2 commits after `7ea3c8c`), drishti-engine `i9a/integration` `b29ceda` (develop `a7fc6db` plus the
bytedeco commit; local equals origin). All three worktrees clean and pushed. None of the fix commits has been through javac or Maven.

### Verdict

**GO for the one i9a build**, after the two small edits of "Before the build" (both change JAR content, so they cost a second build if
left). Every blocker is closed in the code; what is left of B2 is closed by the build order below, not by a commit.

### Items

| # | State | Where | Note |
|---|---|---|---|
| B1 | closed | `.gitignore:91-92`; `git ls-files` holds no `.jqwik-database` | |
| B2a | closed by procedure | drishti-engine `i9a/integration` `b29ceda` (`java/engine-host/.../Platform.java`) | Not on `develop`: the build must install engine-api and engine-host from this branch first. `.github/workflows/fast.yml:27` builds `ENGINE_REF: develop`: merge the branch to develop before any push that CI builds. |
| B2b | closed | `tools/drill-i9a.env:24-30` (`-Ddrishti.risk.home`), read by `tools/drill.sh:143-148`, reaching the gate build (`:422-423`) and the lanes (`:584, 590, 599`) | The plain build outside the drill must pass `-Ddrishti.risk.home` itself. |
| B2c | open until the risk build runs | `RISK/java/risk-engine-market/pom.xml:78-90` | `verify` runs `MarketKitIT` and `CcrKitIT` on the merged JAR. At 0.1.0 the kit's scan findings (links closed, scan closed) failed `MarketKitIT` and the release build went without it (`RISK/CHANGELOG.md`, 0.1.0 section). Rule for this build: unit tests, `*RecordedIT` and every kit case law must pass; the two scan findings known at 0.1.0 are the only failure accepted, and they are written down. |
| B3 | closed | `IT/RouteShapes.java:237-262` (`ALLOWED_RED` empty `:254`, `excuse` `:257`, NOW GREEN fails); `IT/VarRouteShapeTest.java:43` (`SHAPER = null`); `IT/RefusalsClosedTest.java:135-139`; `IT/NoInTreeRefusalLiteralTest.java:61-62`; `IT/SimmRouteShapeTest.java:121`; `drishti-console/tests/risk_engine_stack.py:52-60` (strict xfail, unlisted cause raises) | The engine path can now fail the drill. Expect real reds here: these cases have never run strict. |
| F1 | partly | `kernel/drishti-server/.../modules/host/ModuleWiring.java:171-178` | Closed on Linux by reading. `where` has forward slashes, Spring's name of a file resource has the platform's: on Windows the `contains` never matches and the old behaviour returns. Still no test. Edit 2 below. |
| F2 | closed | `BS/var/VarReports.java:74, 85` | |
| F3 | closed | `BS/var/VarEngineShape.java:360, 383-435`; `IT/ConsumersSideBySideTest.java:160, 271-293` | Keys compared on both routes again, values masked. Two fixed values left, NOTE: `inputs.batchIds: []` (`:414`), `excluded: 0` (`:420`). |
| F4 | closed (owner: USD only) | `BS/var/VarOfficial.java:309, 332-334, 351`; `BS/var/VarPublisher.java:103` (no CURRENCY); `BS/var/VarEngineHistory.java:89-92` (non-USD official history in-tree by design); contracts and table files hold no CURRENCY | The stale-words list is true again as written. The engine reads an absent CURRENCY as USD (`RISK/.../MarketExtras.java:137`, descriptor `:64`). |
| F5 | closed | `RISK/.../MarketScopes.java:200, 618, 707, 734`; kit case in `scope-lens-by-hand.yaml` | Host side (`BS/var/VarEngineParts.java:778-783`) unchanged and now right. |
| F6 | closed | `RISK/.../MarketHistory.java:383-385`; kit case in `synthetic-history-by-hand.yaml` | |
| F7 | closed for the artifact, open for the identity | `RISK/java/pom.xml:21` and every module pom `0.2.0-SNAPSHOT`; `RISK/CHANGELOG.md` keeps 0.1.0; Drishti `pom.xml:118` | See the answer below. Stale words: `pom.xml:116-117` still describe 0.1.0; `RISK/CHANGELOG.md:18` still says the two synthetic skips stay. |
| F8 | closed | `tools/packgen/banking/var_kinds.py:70, 79, 115, 121, 191`; `modules/banking/module.yaml:416` | Not regenerated here: `make_packs --check` in the tools lane proves it. |
| T1 | closed | `IT/ExposureSideBySideTest.java:74-77` (fails under `DRILL_REQUIRE_ENGINES`, `tools/drill.sh:570`) | |
| T2 | closed | `IT/SyntheticHistoryOnEngineTest.java:65-74` | |
| T3 | closed | `RISK/tck/cases/ccr/today-mtm-from-stored-members-by-hand.yaml:49` | |
| T4 | closed | `IT/RefusalsClosedTest.java:82` | |
| T5 | closed | `tools/drill-i9a.env`; `tools/drill.sh:143-148, 820-821` (an engine JAR newer than the marker forces the gate) | `-Dspeed.ccr-lake` is not set (optional). The JARs' sha is still checked by hand. `DRISHTI_PYTHON` defaults to `command -v python3`: it must be the interpreter with the test requirements. |
| Explain skips | closed | `RISK/.../MarketAnswered.java` (new, 407 lines), `MarketSession.java`; no `skip` left in `tck/cases/market-risk` (33 removed) | The only law skip left in the kit is T3's `absence`, reasoned. `MarketAnswered` is the largest unread-by-javac addition: the risk build is its first compile. |

### The open question: the engines' `version: 0.1.0`

**Move both descriptors to `0.2.0` in i9a, before the build.** `market-risk.engine.yaml:5` and `ccr.engine.yaml:5` are the identity the
host uses, and 0.1.0 is a released JAR with fewer params and columns. Keeping it means: a site's `engine.version: 0.1.0` pin accepts the
new JAR (`StartChecks.java:62`, only the sha would refuse it); every answer's stamp says 0.1.0 (`HostContext.java:142`); the health card,
the licence message (`Licence.java:48`) and the generated config template (`EngineTemplate.java:32, 37`) name the wrong engine. It is F7
at the identity level. Caches are safe either way (the stamp also carries the descriptor's hash). No test, recorded kit file or Drishti
file expects the literal (searched both repositories), so it is two lines. The identity is the release number without `-SNAPSHOT`.

### Lake

Drishti pins **Drishti Lake 0.9.2** (`pom.xml:111`, `drishti.lake.version`); tag `v0.9.2` exists. `OfficialSink.java:69` calls `uri()` of
that version, so the javac errors against an older Lake jar are the scratch repository's, not the code's: the build's repository must hold
0.9.2 (`i9a-risk-m2` holds both 0.9.1 and 0.9.2). NOTE: drishti-risk pins Lake 0.9.1 (`RISK/java/pom.xml:59`), used for `lake-tck` only:
no JAR content, align it at the release.

### Before the build (two edits, then no code change until the drill ends)

1. drishti-risk: `version: 0.2.0` in the two engine descriptors; correct `CHANGELOG.md:18`.
2. Drishti `ModuleWiring.java:174`: compare with both slashes normalised (`held.getName().replace('\\', '/').contains(where)`); correct
   the comment of `pom.xml:116-117`.

Owner's call, not a code blocker: `.mvn/maven.config` still says `-Drevision=2.9.11.i8`, so the build makes `drishti-server-2.9.11.i8`
artifacts unless the revision is set for i9a.

### The build's exact inputs

One scratch repository for all three, never `~/.m2`: `M2=$HOME/drishti-bench-scratch/i9a-m2` (holding Tools 1.1.0, Rachana 1.1.2, Lake
0.9.2, Elements 3.3.2 from their tags). Java 21. Each step through `~/.cache/drishti-lanes/heavy.sh`, `clean` every time.

1. **drishti-engine** `i9a/integration` `b29ceda`, version `0.1.0-SNAPSHOT`:
   `cd java && ./mvnw clean install -Dmaven.repo.local=$M2`
2. **drishti-risk** `i9a/c20-engine` (`53aa3a4` plus edit 1), version `0.2.0-SNAPSHOT`, in `~/IdeaProjects/drishti-lanes/i9a-c20-engine`:
   `cd java && ./mvnw clean verify -Dmaven.repo.local=$M2`. Result: `java/risk-engine-market/target/drishti-risk-market-0.2.0-SNAPSHOT.jar`
   and `java/risk-engine-ccr/target/drishti-risk-ccr-0.2.0-SNAPSHOT.jar`; record their sha256. B2c's rule applies.
3. **Drishti** `i9a/c20` (`40f7604643` plus edit 2), in `~/IdeaProjects/drishti-lanes/i9a-c20`:
   `./mvnw clean package -DskipTests -Dmaven.repo.local=$M2 -Ddrishti.risk.home=$HOME/IdeaProjects/drishti-lanes/i9a-c20-engine`.
   Check `lib/engines` holds exactly the two 0.2.0-SNAPSHOT JARs with the recorded sha, and that the packaged engine-host is the one of
   step 1 (`org.bytedeco.` in `Platform`).
4. Tests and drill: `tools/drill-i9a.env` as committed (`DRISHTI_RISK_HOME`, `-Ddrishti.risk.home`, `-Ddrishti.risk.recorded=
   $DRISHTI_RISK_HOME/tck/recorded/ccr/recorder-2026-09-30.yaml`, `-Dspeed.exposure=true`, `UV_CACHE_DIR`, `PLAYWRIGHT_BROWSERS_PATH`),
   with `DRISHTI_PYTHON` set to the absolute test interpreter and `DRILL_MVN_ARGS="-Dmaven.repo.local=$M2"` in the caller's environment
   (the file appends to it). Run `git status` once after the gate.

### The combined test list (targeted, before the drill's full run)

- drishti-risk (step 2): the unit tests, `MarketRecordedIT`, `CcrRecordedIT`, `MarketKitIT`, `CcrKitIT` (8 market-risk and 6 ccr case
  files, every law).
- Drishti, kernel and module unit tests touched by i9a: `EngineHostTest`, `ModuleChildContextGuardTest`, `UnknownPackProductionTest`,
  `ProductionProfileTest`, `PackLifecycleServerTest`, `PrincipalAccessModuleRowsTest`, `ExposureAccessRowRulesTest`,
  `NoVarBookOutsideEngineTest`, `VarApiTest`, `VarComputeFirstGuardTest`.
- Drishti, `testing/drishti-modules-it` with the engine JARs and `DRILL_REQUIRE_ENGINES=1`: `RiskSideBySideTest`, `RiskSideBySideCadTest`,
  `RiskMaxPartsSideBySideTest`, `ConsumersSideBySideTest`, `HomesSideBySideTest`, `ExposureSideBySideTest`,
  `ExposureHomesSideBySideTest`, `SimmSideBySideTest`, `F2ReadersOnEngineTest`, `VarRouteShapeTest`, `ExposureRouteShapeTest`,
  `SimmRouteShapeTest`, `RefusalsClosedTest`, `NoInTreeRefusalLiteralTest`, `SyntheticHistoryOnEngineTest`, `PreparedDateTest`,
  `OpenBlasBoundTest`, `BehaviourDiffTest`; timing, alone on the machine: `RiskSpeedCheckTest`, `ExposureSpeedCheckTest`.
- Console: `test_var_explorer_engine_browser.py`, `test_exposure_explorer_engine_browser.py`, `test_simm_engine_browser.py`,
  `test_role_home_engine.py`, `test_risk_key_contracts.py`, `test_var_explorer_browser.py`.
- Tools: `test_no_hidden_names.py`, `test_drill_lanes.py`, `test_drill_staging.py`, `test_drill_timings_xfail.py`,
  `test_kind_connector.py`, `test_table_catalogue.py`, `test_readmes.py`, and the pack generator's check (F8).

A red in the strict route-shape, refusal or console engine cases is a finding to fix in product code, never a cause to add back without a
written reason in `ALLOWED_RED`.

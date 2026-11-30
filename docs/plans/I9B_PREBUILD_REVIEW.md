<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# i9b pre-build review (Fable gate, 2026-11-30 03:49)

Read-only review of `I9B_ANALYSIS.md`, the lane rules, and the two lanes that already hold code. Nothing was built, started or run
(one 20-line Python port of an `erfc` was timed against `math.erfc`; no Maven, no server). Section 7's decisions are taken as final.

- Drishti base `i9a/c20` `6a2c7a0cea` (six commits after the analysis's `b23f3b95df`: the fix1 set and the route flip; version `2.9.11.i9a`).
- Lane F `i9b/browser-maths` `c28df62ff5` (local, base `b23f3b95df`, 21 files, +648 / -162). Lane G `i9b/javacmd` `7650b009c0` (pushed,
  has `i9a/c20` merged, 36 files, +187 / -155).
- drishti-engine `b29ceda` (nothing is ahead of it; it holds develop), drishti-engines `ea5771a`, drishti-lake `v0.9.2`.
- Not read: the python fold, MH steps 2 to 7 in code, the drishti-lake sources, the genomics and capacity engines' code.

Paths: `S` = `kernel/drishti-server/src/main/java/com/ash/drishti/server`, `C` = `drishti-console`, `IT` = `testing/drishti-modules-it/...`.

## Verdict

**Not a GO as planned. F, G, A, D may code after their fix lists; B, C and E are NOT YET: each has a design hole the plan does not see.**
Lane T should be dissolved. Three things are wrong across lanes: a guard that makes every endpoint change red until docs may be
edited (X1), "now" lanes that need a built i9a server or a new setting key (X2, X3), and stale-SNAPSHOT versions (X4).

## 1. Blockers

| # | Lane | What | Evidence | Why it blocks |
|---|---|---|---|---|
| B1 | F | `RiskStats.kupiec` is a third Kupiec in Java, and it disagrees with the two that exist | `banking-compute/.../var/Backtest.java:59-65` (`light`: limits scaled by `min(1, days/250)`), `:107-119` (`erfc`, 1.2e-7); the same class in drishti-risk `risk-market/.../calc/Backtest.java`; lane F `RiskStats.java` `kupiec` (light on `x*250/n`) | 8 exceptions in 500 days: Calc says green, the backtest page says amber. The analysis's own rule for VaR ("the engine's function, or the two will disagree", 8.1) applies. No snippet uses `kupiec_pof` (nor `sharpe`). Take `kupiec-pof` out of lane F; it waits with the three VaR functions and is served by the engine's `Backtest` |
| B2 | C | Offline readers decide module switches from the files S1 stops writing | `kernel/drishti-api/.../resolution/ModuleTemplates.java:200-216` ("when there is no server to ask (the command line, the loader process)"), `ConfigResolution.java:69`, `S/cli/ResolveCli.java:148`, `tools/resolved.py:248,339` | After S1 a module switched in Admin is on for the server and off for its loader child and every CLI resolve (or the reverse): packs and tables resolve differently in one install. 4.1's consumer list has none of these. Decide how they get the effective switch (ask the server, read the ledger table, or a server-written state file under the data folder) before any code |
| B3 | C | Nothing says how the ledger is read before the modules load | `SwitchLedger` is a Spring bean on the database (`kernel/drishti-identity/.../SwitchLedger.java:39-55`); module switches are decided from folders (`ModuleSwitches.decide`, `AccessRegistries.java:43`) | "Takes effect at restart" needs the ledger before the context exists (inferred: the start order was not traced). In a cluster a node that was down during the change starts on its stale ledger, then hears the gossip: nodes run different module sets until a second restart. S-T2 covers neither |
| B4 | B | H3 on a site without a broker: the whole server reads DEGRADED | `S/api/HealthController.java:189-190` counts only `DEGRADED`; `:219` WAITING sorted apart; `C/web/templates/admin/_health_body.html:22` tone `WAITING: ok`; `tools/doctor.py:168` warns unless `status == "OK"`; `SourceHealth.java:28` "Calm, never a fault" | H3 is final for the connector row. The plan does not say whether a connector whose only reason is "live updates paused" counts in the overall status, the pack roll-up and the alerts. If it does, an install with no Kafka is never green and doctor warns for ever (against the optional-externals rule). Needs one line from the lead: recommended, the row is DEGRADED, the overall status and alerts skip parts whose only reason is `livePaused` |
| B5 | E | Lane E starts Python from the server while P-T3 forbids it | analysis 3 (P-T3: "no `ProcessBuilder` for Python outside the supervisor"), 5 ("`maintain.py --once` as a supervised child"); the supervisor is MH step 7, after i9a's merge | E as "after L1" would write a fourth Python launcher to be deleted by the fold. E waits for step 7, or P-T3 names it as the one exception. The child is server → Python → Java (`tools/lake/maintain.py:110-144` runs `LakeMaintain` as a subprocess, 4 GB default heap): state its memory against the F3 budget |

## 2. Findings across lanes

| # | Sev | What | Where |
|---|---|---|---|
| X1 | T | `test_docs_api_endpoints.py` fails on any endpoint not in `API_REFERENCE.md` and on any row with no controller. Lanes may not edit docs. F (`POST /calc/stats/{fn}`), B (`.../engines/{name}/health`), C (`POST /api/v1/net/engines` deleted), E (nine endpoints) are red by rule until the rebase. Name it as the one allowed red in each hand-off; never add to `NOT_DOCUMENTED` | `C/tests/test_docs_api_endpoints.py:102-121` |
| X2 | F | "No new setting key before the i9a merge" contradicts lanes H, I, J, whose first file is `config/engines/<id>.yaml` with `drishti.engines.<id>.enabled`. Either the rule excepts keys in new files (CONFIGURATION regenerated at rebase, its check an allowed red) or H is not "now" | analysis 6, lane rules line 4 |
| X3 | F | Every recording (H-T6 "recorded i9a answer", G-T1, F-T1, L-T1 key sets, C-T1) needs a packaged i9a server: a heavy job, and i9a is still moving (the flip landed after the analysis; F-T1's facts call the flipped routes). Record once, in one server start, from the merged i9a commit. None of it is "now" | analysis 6 rows H, T |
| X4 | F | drishti-engine and drishti-engines are `0.1.0-SNAPSHOT` at the lane bases; 0.1.0 is released. Each lane has its own offline repository: lane B on "lane A's installed engine-api" compiles against whatever `0.1.0-SNAPSHOT` its repository holds (i9a review B2, F7 again). Lane A's first commit sets `0.2.0-SNAPSHOT`; B and K name the commit they installed. `drishti.engine.version` (`pom.xml:114`) sits beside i9a's `drishti.risk.version`: say who edits it | drishti-engine `java/pom.xml:21`; Drishti `pom.xml:114-118` |
| X5 | T | Lane T writes other lanes' tests "marked expected-red". No mechanism is named; i9a's B3 was exactly tests that cannot fail because of such marks. HTTP tests cannot be shown "red for the stated reason only" without a server (404 and a start failure look alike). Dissolve T: each lane writes its own tests; one recording job (X3). H-T5 is an extension of an existing file, and `AdminHealthShapeTest` falls under i9a's `*Shape*` rule: rename | analysis 6 row T |
| X6 | T | Guards specified as text scans cannot work: H-T2 "`health()` is called only from `HealthCalls`" (`SourceRegistry.health`, `PackLifecycles.health`, `ModuleLifecycles.health`, actuator `Health` all match), S-T3, P-T3, C-T2 "no arithmetic on planner inputs". ArchUnit is in the build (`pom.xml:126,273`): write them as call rules on the four interfaces; C-T2 as "the page's figures equal the server's answer", not a regex | analysis 2.6, 3, 4.1 |
| X7 | T | Exit rule 4 runs `PackagedVarGoldenTest` in every lane: a packaged-server run each, against the no-duplicate-testing rule. Only lanes that can reach the goldens run it (section 5); the rest state "not reachable" as lane F does | analysis 6 exit list |
| X8 | F | No lane owns the Drishti side of the table page (`LakeTableFigures.java`, `LakeTablesController`, `admin/lake_table.html`, `routes/lake_routes.py`), MH step 15 (M-T8) or 4.4. L-T5 has a test and no builder | analysis 5, 6 |

## 3. Lane F (browser maths): GO after fixes

| # | Sev | What | Where |
|---|---|---|---|
| F1 | B | B1: remove `kupiec-pof` (function, route case, tests, `stats()` words). Five functions stay | `RiskStats.java` `run`, `kupiec`, `ll`, `erfc`; `RiskStatsTest` |
| F2 | FIX | Memory: `matrix()` allocates n x n doubles also for a scalar correlation; `ws` of 20,000 numbers (a 100 KB body) asks for 3.2 GB in the kernel. No size cap exists: the request limits cover `/api/v1/builder/` only, and the console reads the body unbounded. Cap the vector length with one constant (no new key yet), never build the matrix for a scalar, pass `limit=` to `json_body` | `RiskStats.java` `matrix`; `application.yaml:1121-1122`; `C/routes/calc_routes.py:118` |
| F3 | FIX | Input validation is silent: `asDouble()` turns `null`, text and a nested list into 0; `asInt()` turns a missing `n` into 0; `sb` shorter than `kb` is an `ArrayIndexOutOfBounds` (500). Refuse each with BAD_REQUEST in words; `periods` > 0 | `RiskStats.java` `vec`, `matrix`, `run`, `frtbAcross` |
| F4 | FIX | A NaN in the series (a missing close) leaves Python as the token `NaN` (`json.dumps(args, default=str)`), the page's `JSON.parse` fails and is swallowed (`a = {}`), and the user reads "no statistic 'undefined'". The old numpy answer was NaN. Refuse non-finite input in `_plain` with words (`allow_nan=False`) | `C/web/static/calc/drishti.py:94,98`; `drishti_calc.js:178` |
| F5 | TEST | B-T3 does not prove its item. It is not a browser test (a stand-in bridge answers fixed numbers), it runs one snippet of four (the other three are string checks), and the JS branch is proven by `"/api/calc/stats/" in js`. Its name sends it to the browser lane (`drill_plan.py:151`). Rename it (no `_browser`), run all four snippets on the stand-in, and add one real case to `test_calc_browsers.py`: `stats("hhi")` through page, console and server | `C/tests/test_calc_snippets_browser.py`, `test_no_browser_risk_maths.py:31-35` |
| F6 | TEST | Parity rule. The plan says 1e-12 relative; the test asserts 1e-12 absolute; two or three hand-typed points per function; no empty, single, NaN, negative-total or large case. The ported `erfc` is 1.3e-11 relative at x = 2.48 (measured), its comment says 1e-15: gone with F1. For the five: one vector file (50 cases each, generated once from `drishti_quant.py` at `b23f3b95df`), 1e-12 relative, positions exact, NaN cases equal as NaN | `RiskStatsTest.java`; plan F section 5 |
| F7 | TEST | No test of the route itself: 403 without Calc, 400 unknown name, 400 bad element, 413 over the cap. Environment reds to name in the hand-off: X1, and `test_quant.py::test_var_and_es_reproduce_the_engine_on_the_sample` (needs the built jar; `javacmd` now also refuses a jar of another version than `2.9.11.i9a`) | plan F section 3 |
| F8 | NOTE | FRTB formulas now live in the kernel (`S/calc`); no guard sees it (`KernelNamesNoEngineTest` matches `frtb-sa` only). Record it as a carry: `frtb-*` belongs to the banking module once `modules/banking/java` is free. A user's saved snippet calling `q.hhi` fails with `AttributeError`: release note, or a module `__getattr__` that says "use drishti.stats" | `RiskStats.java`; `drishti_quant.py` |
| F9 | NOTE | Ownership is disjoint: no i9a commit after the base touches a lane F file; lanes G and F share none. Merge `6a2c7a0cea` before the one Maven run. One of the two extra folders scanned by `test_the_risk_functions_are_gone...` does not exist here (`rglob` passes silently) | checked by `git diff --name-only` |

Goldens: not reachable (no VaR code); agreed that `PackagedVarGoldenTest` is not run in the lane. Model: Sonnet.

## 4. Lane G (javacmd): GO after fixes

The four doubts, answered:

1. **`required=False` lets `HomeError` through: correct and unchanged** (the old `writers.find_jar` caught `JarError` only). Add one test.
   It also turns "two jars" and "jar of another version" into None; `javaload.looked_for` then says "no jar matches": print the
   `JarError` text there (`tools/lake/javaload.py:96-104`).
2. **`__all__` without the two names: safe.** `api_docs.py` reads `__all__` only; no file under `docs/` or the console names them.
   `run_java` and `run_module_cli` stay public and now raise `ResolveError`: say so in their docstrings.
3. **doctor's double text: real, and it existed before for the no-jar case.** `jar_check` prints `server jar: the server jar: ... Fix: X.`
   and then its own Fix (`tools/doctor.py:74-79, 208-212`). Give `ResolveError` the fields `what`, `why`, `fix` (the text built from
   them) and let doctor use the fields. No parsing.
4. **Library callers: exit code unchanged** (2 both ways: `CliError` default `drishti.py:65`, `:1282-1284`). One missed site:
   `tools/packgen/designer_job.py:205-211`: the jar failure used to be a `SystemExit` (words to the page); it now lands in the
   `Exception` branch and writes a traceback to the job log. Catch `ResolveError` there. `sdkbuild.py:283` need not be widened.

| # | Sev | What | Where |
|---|---|---|---|
| G1 | TEST | J-T1 depends on test order: `find_java(None, None, {"PATH": ...})` still reads `_SETTINGS_KEYS` (`javacmd.py:153`), filled by any earlier in-process `drishti.main` with a settings file; this machine's `~/drishti-envs/dev.ini` sets `drishti.java.home`. Then nothing is raised. Set `_SETTINGS_KEYS` empty in the test | `tools/test_javacmd.py:39-41` |
| G2 | TEST | The planned Windows test (set `os.name` to `nt`) cannot show backslash paths on a POSIX `Path` and breaks `pathlib` before 3.13. Test the name choice by giving `javacmd.java_binary` a stand-in `os`; put the real path case under `skipif(os.name != "nt")` so the owner's Windows run executes it. No binary is run either way | plan G section 4 |
| G3 | NOTE | Disjoint from i9a's only open branch (`i9a/ccr-access`: no `tools/` file) and from lane F. The ten touched test files are import lines only. Environment reds: the two jar tests named in the plan. Lane I needs an engine-JAR finder for E3: it goes into `javacmd.py` (J-T2 forbids another) | `git diff --name-only` |

Goldens: not reachable. Model: Sonnet.

## 5. The other lanes

| Lane | Verdict | Fixes and conditions before it codes |
|---|---|---|
| **A** engine-api | **GO after fixes** (Opus) | X4 version first. Do not remove `HealthBoard.pack()`, `PackHealth`, `Report.packs` yet: Drishti's `DH/EngineHost.java:349` reads them and is i9a's file; removal goes with lane B after the merge. Split M-T3: recursion, alloc and hang are lane A's; spin, wait and deadlock need steps 3 and 4 and would stay red for weeks. The kit law allows a reasoned non-UP verdict (`Observability.java:154-163`): checked, `healthReasons()` is compatible |
| **B** kernel health | **NOT YET** (Opus; Sonnet for the plugins) | B4 answered. Ownership: the row lacks `S/enginehost/EngineHostConfiguration.java`, `S/alerts/AlertService.java`, `ExplainService`, `ModuleLifecycles`, `ModuleNode`, the module and plugin class loaders, and every console reader (`core/cluster.py`, `backend_watch.py`, `server_facts.py`, `drishti_server-watch.js`); `DH/EngineHost.java` is i9a's. A second WAITING exists and the plan does not name it: the connector **status** `SourceRegistry.WAITING` (`SourceRegistry.java:282,330,719,756,828`; `SourceRegistryRetryTest:174,188,262`): say whether it stays. `_health_body.html:22` has no tone for SUSPENDED. The overall and pack words are `OK`, not `UP` (`HealthController.java:224-226`; template `:24,200`; `doctor.py:168`): state that they stay. The 50 ms bound is wall-clock: on a loaded machine "health check late" will flicker, and H-T3 ("within 50 ms") is an environment red; require two late answers in a row or keep the last good verdict with its age, one call in flight per part, and test with a latch. The SPI break needs the kernel API range raised (version text is i9a's) and `engine-api` in the SDK's kernel libraries. Checked and fine: both actuator contributors are always UP (`LifecycleConfiguration.java:81-87`, `EngineHostConfiguration.java:236`), harnesses wait on `/actuator/health/readiness` (`PackagedServer.java:295`, `bi_stack.py:86`), the engine gauge is already 0 to 3 by name (`:225-233`) |
| **C** switch ledger | **NOT YET** (Opus) | B2, B3. Also: the engine file watcher audits "edited in the file" and applies it (`S/engines/EngineRegistry.java:609-624`): with ledger over file it must say the ledger overrides. Admin must show "file says off, ledger says on". Per-node entries put the node in `grantee`, documented as "a role once grants per role exist" (`SwitchLedger.java:64`): name the node key and prove it is stable across a restart and an address change. After the flip, S-T2 adds: on the node where market-risk is off the VaR route refuses in words, never another number |
| **D** Lake table API | **GO** (Opus readers, Sonnet rest) | Branch from the `v0.9.2` tag as `0.9.3-SNAPSHOT`. L-T4's delta-rs comparison must fail, not skip, when `deltalake` is absent at the gate. X8: name the Drishti-side builder |
| **E** maintenance | **NOT YET** (Sonnet; Opus singleton) | B5. L-T2 is a unit test with two fake nodes: add one case on two real nodes sharing a lake (the lake's OS lock is the only guard today, and it is per file system). Windows: the child is `python` from `drishti.python`, no `.venv`; "off in words" tested with Python absent. `test_write_endpoints_admin.py:20` and `test_admin_lake_maintain.py:35` import `core.lake_maint`: in the row |
| **H** genomics | **GO after fixes** (Opus) | X2, X3; run the engine's kit once first (risk 8). G-T1's "except the listed medians" must assert the new value by rule (half-up of the old raw figure), or the list is a hole |
| **I** capacity | after G and H (Sonnet) | E3 on a machine with no install: the sizing tool now needs Java 21 and the engine JARs; say where they come from. Finder in `javacmd` (G3). X6 for C-T2 |
| **J** indicators, query | after H (Sonnet; query Haiku) | Q-T1 only: start and stop under the switch. Spend nothing else on query in i9b |
| **K** engines on the base | after A is installed (Sonnet) | X4. The five kits before and after, same bits |
| **T** | **dissolve** | X5 |

Goldens (BANK VaR 167,372,692 / ES 210,131,972). Since the flip the golden test runs on the engine path. Lanes that can reach it:
`EngineBase` in market-risk (after merge), FC-3, B (only if a pack's or engine's health gates an answer: assert it does not), C (an
engine switched off must refuse, see C). F, G, D, E, H, I, J cannot. No lane reviewed here changes arithmetic on that path.

## 6. Not worth doing in i9b

- P11-T1 (parity table on the 3.3.2 painter): i9c replaces the painter with 3.4; build the table there.
- `SessionBase`, widening the remaining `except JarError` sites, a `sharpe` route nobody calls (keep it only because it is written).
- A separate lane T; `PackagedVarGoldenTest` in lanes that cannot reach it; any query work beyond the off switch.

## 7. Conditions and order

Before any lane codes: the lead answers B4 and B2/B3's "how", fixes the rule texts (X1, X2, X7), and sets the versions (X4).

1. **Now:** G (fix list, then done), F (fix list; one Maven run after i9a's tests free a slot), A (after the version bump), D.
2. **After lane A's first install:** K. B's kernel part only once B4 and the ownership list are settled.
3. **After i9a's build is green:** one recording job (X3); then H, then J, then I (I also after G).
4. **After i9a merges:** B's parts in i9a files and the `HealthBoard` removal, C (after B2, B3), MH steps 2 to 4, 6, 7, then E and the
   python fold on the supervisor, steps 15 and 16, `EngineBase` in drishti-risk, Kupiec and the three VaR functions on the engine, 4.4,
   the table page, every doc and `API_REFERENCE` row, pins, one drill.

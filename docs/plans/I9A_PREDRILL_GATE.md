# I9A pre-drill gate (Fable)

2026-11-30 08:42. Read only (git, greps, logs; no Maven, no server, no pytest). Drishti `i9a/c20` `8869913645` (clean, equal to
origin), drishti-risk `i9a/c20-engine` `e06cd46` (clean, pushed). Last packaged build: `c5b78555f2` (07:32).

## Verdict: NO-GO as it stands. GO after B1, B2, B3 (about one hour, one package) and the pre-drill steps
Nothing found is a wrong number in product code; the blockers are what the drill would find hours in, or pass for the wrong reason.

## Blockers

**B1. The official-root fix (`a8bcd91dcb`) splits publisher and reader in the console harness, and the lake cache is polluted.**
- `OfficialSink.uris(lake, tables, root)` now returns nothing when the publisher's root differs from the lake file's root, so the
  publisher writes under its explicit root. The reader (`var-results`, `lake: var-official`) and the engine's `var-history`
  input read the lake file's root, which follows `lake.var.official.root` only (`config/lakes/banking/var-official.yaml:20`),
  never `drishti.var.official.root`.
- `drishti-console/tests/var_stack.py:123-125` (`own_folders`, every `var_server` file) sets `DRISHTI_VAR_OFFICIAL_ROOT` and
  `DRISHTI_CCR_EXPOSURE_OFFICIAL_ROOT` only. Until this commit the uri won, so every test server published INTO the shared
  "read-only" lake: `~/drishti-bench-scratch/lake-cache-i9a/*/…/delta/risk-results/var-official` holds 1 to 7 commits written
  by earlier test servers (04:26 to 08:03 today), `var-official-synthetic` and `exposure-official-cpty` too.
- On HEAD in the drill: the publisher writes to its temp root, the engine route (now the default) reads the cached lake: a
  stale record of an earlier build, and no synthetic history in the newest cache folder. `test_var_regulatory_browser.py`,
  `test_var_explorer_browser.py`, `test_role_home_engine.py`, `test_pvar_browser.py` read official records: red, or green on
  stale data. Never run since the commit (it is in no packaged build).
- `PackagedServer.java:396-398` sets `LAKE_VAR_OFFICIAL_ROOT` (VaR unchanged) but no `LAKE_CCR_OFFICIAL_ROOT`: the cpty table
  moves from the lake root to `work/ccr-official`, the `exposure-results` reader stays DOWN (script review 17).
- Fix, tests only: `own_folders` adds `LAKE_VAR_OFFICIAL_ROOT` and `LAKE_CCR_OFFICIAL_ROOT` with the same values (both
  branches); `PackagedServer` adds `LAKE_CCR_OFFICIAL_ROOT`. Lead: delete the three hash folders under `lake-cache-i9a`
  (the drill rebuilds the lake once).
- Owner's call, not needed for the drill: let the lake files' root default follow the publisher's root, so one setting moves
  both. Until then the docs must say two settings (D1).

**B2. No passing run of the speed checks exists at the 1536m heap.** Flip condition 5 is unproven.
- `build3/4-*SpeedCheck*.log`, `4-PreparedDateTest.log` (06:16): `Tests run: 0`, BUILD SUCCESS. The classes are tagged
  `timing` since `309d44de79`, and the default execution excludes that tag: a false green.
- The last real runs are `tests3/10-*` (04:46 to 04:52, before heap tier A): RiskSpeedCheck and PreparedDate passed,
  ExposureSpeedCheckTest FAILED (heap; the 500 from SQLite). build4 did not run them.
- The owner's rule (heap never raised) replaced script fix 3 (4g) with tier A: A0-A3, A5, A7-A9 are in, their effect on this
  test is not measured. In the drill the three run last (java21's timing step, after every lane): a red there is found after
  hours and is CORE (the D3 bars are a flip condition).
- Run them first, alone on the machine, on the B3 package: the drill's own form,
  `./mvnw -o test-compile surefire:test@timing-budget-tests -pl testing/drishti-modules-it` with `DRILL_REQUIRE_ENGINES=1`,
  `-Dspeed.exposure=true -Dspeed.positions=10000`, the risk home and the recorder file. Need: 3 classes run (not 0), the D3
  bars met, `simm_answered > 0`. If ExposureSpeedCheck fails at 1536m: stop, owner decision (A4 now, or a stated waiver).

**B3. The flipped default has only been proven on the six "engine" browser files** (`build3.sh:31`, `build4.sh:34`). Every
other `var_server` file runs with `route=None`, the engine since the flip, and none has run: this is rule 6 (mini-drill) and
the i8 loop cause named in I9_SPLIT ("a default flipped with Java-only proof"). `data/drill` does not exist in the worktree:
`tools/drill.sh --gate` has never run here either (rule 4). After B1's commit, one fresh package, then one console run of:
`test_var_regulatory_browser.py`, `test_var_explorer_browser.py`, `test_pvar_browser.py`, `test_role_home_engine.py`,
`test_api_sweep_browser.py`, `test_command_sweep_browser.py`, `test_page_walk_browser.py`, the six engine files (script
review 21: sweeps over SIMM with no parameter file must answer 422, never FAIL). A red here is fixed before the drill, not in it.

## 1. Flip conditions (I9A_PREBUILD_REVIEW, answer 7)

| # | Condition | State | Evidence |
|---|---|---|---|
| 1 | B3 done, expected-red lists empty, T1, T2 | met | `RouteShapes.java:284` `Map.of()`; `risk_engine_stack.py:52` `{}`; Var 92, Exposure 66, Simm 17, Refusals 39 (RESULT.md, build2) |
| 2 | F2, F3, F5, F6 in; F4 decided | met | re-check table; F4 owner: USD only |
| 3 | Explain on the engine route | met | no `skip` left in the market-risk kit; 114 + 54 explain laws held (build1 RESULT) |
| 4 | Engine released under its own version, tagged, no SNAPSHOT | NOT met | `pom.xml:114,117` `0.1.0-SNAPSHOT`, `0.2.0-SNAPSHOT`; drishti-risk has only tag `v0.1.0`; RELEASE_NOTES names `drishti-risk-*-0.2.0.jar`. See T1: owner waiver for the drill |
| 5 | D3 bars on the 10K lake, SIMM measured, first ask from a prepared date | NOT proven | B2 |
| 6 | BehaviourDiff green on the new default, goldens equal | met, with the owner's acceptance | `build4/7-behaviour.log` 1/1 at 08:17; `VALUE_MAPS currencies.builtAhead` and `OPTIONAL_KEYS loaded.[].currency/.fx` accepted (heap A2) |
| 7 | Level-limited viewer equal to in-tree; notes say row rules | met | ExposureSideBySide 12, ExposureAccessRowRulesTest; RELEASE_NOTES "Exposure access levels are row rules" |
| 8 | OpenBlasBound on the engine; health names OpenBLAS | met | shipped routes are engine (`config/engines/var.yaml:27`), test green; `GET /api/v1/engines/platform` |
| 9 | No misread official rows; no refusal sentences | met | F4 closed; NoInTreeRefusalLiteralTest green |

## 2. Script-review fixes (tools/drill.sh, drill-i9a.env, drillkit)

In and consistent: 1 (request-seconds placeholder, default 30; 300 in `PackagedServer:399`, `wb_live:288`; CONFIGURATION.md
rows), 2 (three `@Tag("timing")`, modules-it `timing.skip=false`), 4 (pre-check, `drill.sh:228-232`), 5 (wheel pre-check; the
wheel is there, sha equals the pin), 6 (imports, Chromium, `-rfEs`, skipped count), 7 (`java_done_classes`, 8
`SideBySide.need`, `-Dspeed.positions=10000`), 8 (`STAGES` three groups), 9 (modules-it forks 2), 10 (`warm` in the three
engine files), 11 (env file; engine JAR sha printed, `drill.sh:893`), 12 (orphan java), 13 (pins with and without
PYTHONPATH), 14 (scrub), 15 (`DRISHTI_ENGINE_REPO`, `engineRef` b29ceda, present in the local repository), 16 (`drill.sh:956`).
- Fix 3 (speed heap 4g) is not in, by the owner's rule; its replacement is unproven: B2.

## 3. Changed after the last packaged build (c5b78555f2..8869913645)

| Commit | Kind | The drill must prove | Targeted run first? |
|---|---|---|---|
| `a8bcd91dcb` OfficialSink | product | official records published where the reader and the engine read them | yes: B1 + B3. Unit: 437 run, 0 failures (`6-banking-unit-fix.log`), the one error fixed by `8869913645` and run alone green (surefire report 08:35) |
| `5fa6ae1ae9` RouteShapes | test | route shapes with the optional keys | no (BehaviourDiff ran at this commit) |
| `c76f5e84e8`, `809d269e83`, `aba6d3a44f`, `8869913645` | test | module install and pack lists after the i8 module moves | no |

For shipped lake files the product change is neutral where the roots are equal (each uri is `<root>/risk-results/<table>`,
the default layout). It changes behaviour only where `drishti.*.official.root` is set apart from the lake root.

## 4. Docs against behaviour

- Routes, rollback variables, `path=`, row rules, OpenBLAS, stale `.dmod` removal, Windows 4.2: match the code.
- **D1 (before the tag; put it in B1's commit):** RELEASE_NOTES and CHANGELOG say nothing of the official root. VAR_GUIDE
  4206-4215 and the lake files' headers say the reader follows `drishti.var.official.root`; `lake.var.official.root` and
  `lake.ccr.official.root` appear in no guide and not in CONFIGURATION.md. State: set both, or the publisher and the reader
  (BI, the engine's official history) part.
- **D2:** the i9a CHANGELOG section has no line for `DRISHTI_MARKET_RISK_REQUEST_SECONDS` (30 s; a longer engine ask answers
  503 DRS-1022) and none for the heap items A0-A3, A5, A7-A9. RELEASE_NOTES should name the 30 s deadline for operators.
- **D3:** RELEASE_NOTES step 2 names `drishti-risk-market-0.2.0.jar` and `-ccr-0.2.0.jar`; the build makes `0.2.0-SNAPSHOT`. T1.
- Elements 3.4 and Rachana 1.2: not in i9a. `pom.xml:104-105` keep 3.3.2 and 1.1.2; no mention in the notes. Consistent.

## 5. The drill command and its pre-checks

The command as written fails at the pre-checks. Checked now:

| Pre-check | Now | Lead |
|---|---|---|
| Lane repository holds the revision | FAILS: 51 folders `i9a-m2/com/ash/drishti/*/2.9.11.i9a` | P1: remove exactly those 51, last thing before the drill (the B2 and B3 runs install there again) |
| Python pins | FAILS with the bare command: `/usr/bin/python3` has numpy 2.3.5, no pandas, pyarrow, fastapi, playwright | P2: export `DRISHTI_PYTHON=<the owner console Python>` and `PYTHONPATH=~/drishti-bench-scratch/i8-drill-testlibs:~/drishti-bench-scratch/i8-final-pw`. Verified: pins equal with and without PYTHONPATH, Lake 0.9.2 both ways. Do not source the whole `test-env.sh` |
| Lake wheel | ok (`(ok)`, sha f107…25e6) | none |
| Chromium, recorder file, clean tree | ok | commit and push B1 first |
| Orphan java under the checkout | none now | check again after B2, B3 |
| Engine JARs | `lib/engines` equals the risk home's: ccr bd1a9d3e…, market 2f3f63b7… | compare with the sha the drill prints |
| heavy.sh | two slots usable | no other heavy job |

- **`DRILL_BROWSER_SKIPPED_MAX`: 40.** The i8 full browser lane skipped 23 (`logs/i8`, 1374 passed, 23 skipped). Rule: after
  the drill read the SKIPPED lines; a skip in an engine or `var_server` file, or one naming a missing library, JAR, wheel or
  lake, is a red whatever the count. Write the drill's own count into drill.sh after it.
- **`DRILL_CONTAINERS=smoke` is a waiver:** `container_smoke.py full-needed --base origin/main` says full (pom changes,
  `.mvn/maven.config`, `MemoryBudget.java` in a module with container tests). No Dockerfile, JDK or image change is in the
  diff, so smoke is reasonable; the owner says so once, and DRILL_RESULT records it. Otherwise leave it `auto`.

## 6. Carry-in and promised items

| Item | State | Park (non-core rule)? |
|---|---|---|
| Genomics contracts `<kind>.yaml` (tooling reads `.contract.yaml`); `test_sample_docs` x2 | not done: expect 2 reds in tools | yes |
| `deploy/docker/ecs/console.Dockerfile` without `COPY lib/wheels/` | not done | yes |
| `drishti.py stop --data-dir` | no commit found | yes |
| Maps, BI, pivot timeouts; the nine load flakes of i8 | no commit found; the staged drill lowers the load | yes, if they pass alone |
| External-loader readiness within 15 s (I9_SPLIT 7) | no commit found | yes |
| Matrix rows 04, 49, `test_matrix_console` | run only with a console-ready Python: P2 gives one | check they ran, not skipped |
| Step 10 (no in-tree VarBook dependency) | partial: the rollback keeps the in-tree code; `VarOfficial.node` computes on both | owner: say "kept for rollback" in the notes |
| Kit `scan/closed` (29, 164), `gates/coverage`; heap A4, A6; `test_net_soak` | report-only or deferred by the owner | carried to i9b |

**T1 (for the tag, not the drill):** flip condition 4. The drill proves SNAPSHOT JARs. Before the tag: drishti-risk 0.2.0 and
the engine version released and tagged (owner OK), `pom.xml` re-pinned, one rebuild, the class entries of both engine JARs
shown equal to the drilled ones (only the Maven metadata may differ), then `--resume` with the affected lanes. Owner to
confirm this order now, or release Risk 0.2.0 before the drill.

## Pre-drill steps, in order

1. B1: the three harness lines, D1 and D2 in the docs, one commit, push. Delete the hash folders of `lake-cache-i9a`.
2. One `clean package` of HEAD through heavy.sh (lane repository, risk home).
3. B2: the three speed classes through `timing-budget-tests`, alone. Record the bars in BENCHMARK.md if they changed.
4. B3: the console files listed, one run. Fix any red, repeat step 2 once at most (rule 4: hard cap two).
5. P1: remove `~/drishti-bench-scratch/i9a-m2/com/ash/drishti/*/2.9.11.i9a`. Check no java runs under the checkout.
6. P2 exports, `DRILL_BROWSER_SKIPPED_MAX=40`, the owner's word on `DRILL_CONTAINERS=smoke` and on T1, the weekly usage figure.
7. `cd ~/IdeaProjects/drishti-lanes/i9a-c20; DRILL_BROWSER_SKIPPED_MAX=40 DRILL_BROWSER_WORKERS=4 DRILL_OTHER_WORKERS=6
   DRILL_CONTAINERS=smoke ~/.cache/drishti-lanes/heavy.sh tools/drill.sh --staged --keep-going` (in the background). Run
   `git status` once after the gate.

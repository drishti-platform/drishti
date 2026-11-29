# Harness review for the i9a drill (2026-11-29)

Scope: every test or harness file new or changed on `i9a/integration` since `i8/develop` (lane T's RouteShapes, the `*ShapeTest`s, `RefusalsClosedTest`,
`NoInTreeRefusalLiteralTest`, `BehaviourDiffTest`, `risk_engine_stack.py`, the `*_engine_browser` files, `test_risk_key_contracts.py`; lane F's
`F2ReadersOnEngineTest`, `SyntheticHistoryOnEngineTest`, `NoVarBookOutsideEngineTest`; lane C's `ExposureAccessRowRulesTest`, `ExposureSpeedCheckTest`, the
10K generator; the drill tooling: gate marker, `--staged`, workers, tracked-file check; `EngineHostTest`, `ModuleChildContextGuardTest`) plus the open rows of
HARNESS_REVIEW.md. Worktree `i9a-harness`, branch `i9a/harness-2` (from `i9a/integration` 93239307af). Static reading and checks only: nothing was built or run.

## 1. Findings by class, and what was done

| Class | Finding | State |
|---|---|---|
| Env leakage | E6/E2: 19 console files hand-copied `dict(os.environ, ...)`; no conftest removed the caller's `DRISHTI_*` (the owner's stack) | FIXED: `tools/testenv.py` (`scrub` at the top of both conftests, `clean_env` in every stack, `install_env` for operator-style tests), guard `test_clean_env_guard.py` forbids a hand copy |
| | `PackagedServer` (every engine IT): the lake build inherited the caller's `DRISHTI_*` and the real HOME (`~/drishti-envs/dev.ini`); the server kept the real HOME and `LAKE_*` | FIXED: `PackagedServer.isolate` (HOME in the work folder, `PYTHONUSERBASE` kept) |
| | the two release-from-elsewhere tests each hand-filtered the env; HOME real | FIXED: `testenv.install_env(home)` |
| | `DRISHTI_DISK_*`/`ADMISSION` used `setdefault` (a caller's value won) | FIXED: assigned |
| | `dropin.clean_env` (drillkit, run as a script) still its own copy | LEFT: it runs outside pytest; same keep set as `install_env` |
| Servers without setup | none new: the new stacks go through `wb_live` / `var_server` | none |
| Hard-coded paths | P4: literal `modules/<m>/packs/<p>` in 10 tests | FIXED through `resolved.pack_dir` (gleif, us-equities, kind connector, readmes, table catalogue, sutragen, source-systems contract, quant, var explorer); `bi_live_stack` uses a glob (import-time, no jar); `genomics-0.1.0.dmod` literal in two tests now a glob |
| | remaining literals: `test_module_rationalisation`, `test_generators_write_jsonl`, `test_testdata` (`make_testdata.pack_dir` exists), `test_pvgen`, `test_guide_data` link text | LEFT: assertions about the layout itself or recorded text |
| Stale pack lists | every `DRISHTI_PACKS` value in the console tests names a pack that exists | none |
| Writes under the checkout | W1: pack-designer tests wrote `data/pdui-test/*` (the browser uploads the files: no server-side folder rule applies) | FIXED: `tmp_path` |
| | W2: connector designer `rmtree` of the shared `data/cdui-test` raced with other workers | FIXED: removes its own folder only; the folder stays under the checkout on purpose (the server reads it as a connector root: the trust rule was not provable statically) |
| | `tools/drill.sh` Java copy: `lib/engines` not copied | FIXED (see the next row) |
| Fixed sleeps / timeouts | the nine load-flaky tests: bi_live, bi_reports_cross x2, bi_studio x2, modules_beside_jar G5/G7, page_walk `/var MACRO`, render_sign_in | FIXED: explicit waits under 60 s raised to 60 s in bi_live, bi_studio, render_sign_in (37 values); page walk page timeout 120 s; modules-beside-jar already at 120 s; bi_reports_cross has no explicit waits (the 60 s default from harness-1 applies) |
| | `EngineHostTest` (3 loops of 1-2 s) and `ModuleChildContextGuardTest` (GC loop of 1.5 s) | FIXED: 30 s deadlines |
| | `test_edition_trading_browser` fixed 200 ms pause with no reason: the guard `test_browser_rules` was red on `i9a/integration` | FIXED (reason added) |
| Shipped default overridden | the route tests set `var.route` etc. = engine as the thing under test (not a default override); `DRISHTI_VAR_SCENARIO_WINDOW=all` in `PackagedServer` and `engine_stack` widens the 250-day default to the 509 test dates | LEFT: documented in the harness, goldens depend on it |
| Drill state | `--staged` resets with `git checkout -- .` only after the clean-tree check at start (line 128): safe | none |
| | guard `test_every_deletion_targets_a_drill_folder` was red (the stale-folder prune) | FIXED: the one named exception |
| Expected-red really reports | **Python**: `xfail` was only in the pytest counts; a server that did not start was also excused (xfail without `raises`) | FIXED: `drill_timings` prints "EXPECTED-RED n still red / m now passing" with each cause into every lane log; `expected_red` excuses only AssertionError, HTTPError and Playwright timeouts |
| | **Java**: `Assumptions.abort` skips + `target/i9a-expected-red.txt` that nothing read and the copy's removal deleted | FIXED: `copy_verify` prints both files into the lane log |
| Recorded shapes not machine-specific | the recorded files: no absolute path, host, port, timestamp or id found; figures are the goldens of the fixed `2026-09-30` book; `FIGURES` has no timing key | none |
| | `NoInTreeRefusalLiteralTest`: "the count only falls" is not enforced | LEFT (needs the current count, which needs a run) |
| Live-port guard | loopback only, this process only, no tools tests | FIXED: `tools/liveports.py` (loopback, host name, LAN address of the default route), installed in both conftests; Playwright contexts abort requests to the live ports (`select_helpers._live_url`); guard tests |
| | child processes (servers, `drishti.py` subprocesses) are not covered | LEFT: they get the scrubbed environment and their own ports; a `sitecustomize` guard was judged too risky unrun |
| Artefacts: fail not skip | **the 18 engine test classes (`*SideBySide*`, `*RouteShapeTest`, `RefusalsClosedTest`, `BehaviourDiffTest`, F2/Synthetic, ...) did `assumeTrue(jars present)`; the drill's Java copy has no `lib/engines`, so every one of them SKIPPED: lane T/F/C2 would have been green having run nothing** | FIXED: `SideBySide.requireRiskJars` (fails under `DRILL_REQUIRE_ENGINES`, skips for a developer), `copy_verify` copies `lib/engines` and exports it |
| | server jar / JDK / Chromium / Playwright / shared lake missing: ~75 `pytest.skip` | FIXED: `testenv.missing` (fails when `DRILL_COMMIT` is set, skips otherwise) |
| | opt-in checks (`-Dspeed.*`, `DRISHTI_EXAMPLES_JAVA_CP`, `needs node`) | LEFT: deliberate opt-ins |

## 2. The open rows of HARNESS_REVIEW.md

E6 done (above). P4 mostly done. W1/W2 done. Live-port guard done except children. Flaky waits done. E1/E4/E5/D1/D3/D9/T0/T1/T6 were already in `i9a/integration`.

## 3. Riskiest remaining items for the drill

1. **Engine JARs**: the engine tests now fail loud without `lib/engines/*.jar` in the checkout the drill runs from (git ignores `lib/`; nothing in the gate builds them). Check `ls lib/engines` before starting; the drill prints one line when it finds none.
2. **Expected-red volume**: the lane logs now list every excused case; read the lists before trusting a green lane. A "NOW PASSING" line is a marker to remove, not a failure.
3. **New hard dependency on the server jar at collection** in six tools test modules that now ask the resolver for a pack folder (gleif, us-equities, kind_connector, readmes, sutragen_quality; `Unbuilt` says what to build). They run after the gate, which builds the jar.
4. **Environment scrub**: a test that relied on a caller's `DRISHTI_*` now sees none (opt-in live checks: `DRISHTI_TOKEN`, `DRISHTI_SERVER`, `DRISHTI_HOME`). Harness variables are in `testenv.HARNESS_KEEP`; add a name there if a lane needs it.
5. Designer connector test still writes under `data/cdui-test` (removed at its end).
6. Child processes can still reach the live ports by name.

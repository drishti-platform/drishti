# Harness review: test scripts and drill scripts (i8, 2026-11-29)

Scope: `tools/drill.sh`, `tools/drillkit/*`, `drishti-console/tests` shared fixtures (`conftest.py`, `wb_live.py`, `var_stack.py`, `pack_views.py`,
the `*_stack.py` harnesses, the detached and drop-in harnesses), `tools/**/test_*.py` helpers and `testing/**` Java harnesses (`PackagedServer`).
Tree read: `i8/develop` at `ef4a02f82a` (worktree `i8-fix9`), read-only; nothing was built or run. Evidence from the logs of
`i8-drill/data/drill/runs/20261129-080212` (commit `06ba8572f0`, the run with the rerun logs), `runs/20261129-085225`, and `i8-drill/data/drill/*.log`.
Each finding is a static reading plus the log evidence named; a "verify" mark means the cause was not provable without running.

Later commits already in the tree (`c8322f088d`, `170df50509`, `2fc3dc8be2`, `ef4a02f82a`, all after the failing run) address: block sutras (source-system
pack sutras load with the packs they extend), genomics walk (genomics lake loaded), detached console (`/admin/lakes/table` goes to the lakes list),
the regulatory report (`var.consumers.route` in-tree, the test drops its override) and the drop-in lane. Those reds are marked "likely fixed, re-prove".

## 0. Counts and ranking

| Class | Findings | Highest risk |
|---|---|---|
| 1 Env leakage | 9 | high |
| 2 Servers without setup / bypassing trust | 4 | medium |
| 3 Hard-coded pack paths | 5 (one pattern in 14 files) | low to medium |
| 4 Stale pack lists | 3 | low (the `includes:` rule absorbs most) |
| 5 Writes under the checkout | 8 | medium |
| 6 Fixed sleeps, short timeouts, readiness | 7 | high |
| 7 Engine-route or default overrides | 3 | medium |
| 8 Drill and drillkit state | 11 | high |

Top 5 by likelihood of breaking a drill:

1. **No default Playwright timeout (class 6, T0).** Every `goto`, `wait_for_url`, `click`, `expect` without its own timeout runs at the 30 s default under a lane with
   up to 52 Chromium processes. Four of the i8 reds are exactly this (`/help/elements-api` page loads at 30 and 45 s, sign-in wait). One shim fixes all.
2. **The sign-in landing moved to `/home` and three tests still wait for `/t` (class 7/6, T1).** Reproduced twice per file (bi, bi_datasets, sign_links).
3. **Maven runs without `--fail-at-end` (class 8, D1).** The Java 21 lane stops at the first failing module, so each fix drill shows one module's failures and the next drill the
   next one's. `java21.log` ends `-rf :drishti-kernel-api` then `-rf :drishti-modules`: later modules have not run in either drill.
4. **`DRISHTI_DATA_DIR` read by the drill and the conftests (class 1, E1/E2).** A caller who exports it (the owner's shell for the stack) makes the drill write its logs, tmp
   and the "stale state moved aside" step into that data folder, and makes the conftests use it for every Java command. Wrong only when set, but the damage is the owner's stack state.
5. **In-process consoles poll `127.0.0.1:18480`, the owner's node 1 (class 1, E3).** 95 test files build `create_app(load_settings(...))` and only the shared `client` fixture silences
   the backend watch. The logs show `server http://127.0.0.1:18480 unreachable` in the sign-links and page-widths reruns; with the owner's stack up the watch reaches the real server.

## 1. Class 1: environment leakage

| # | Where | Finding | One-line fix |
|---|---|---|---|
| E1 | `tools/drill.sh:164` | `DATA="${DRISHTI_DATA_DIR:-data}"`: the caller's `DRISHTI_DATA_DIR` decides where logs, `tmp/drill`, the lane dirs live, and `stale_state_aside` (l.731) then moves `modules identity net compute fstore cache` out of that folder when no java has the repository as cwd. A stack started elsewhere is invisible to `servers_here`. | Use `$REPO/data` always (or a separate `DRISHTI_DRILL_DATA`); `unset DRISHTI_DATA_DIR` at the top of drill.sh. |
| E2 | `drishti-console/tests/conftest.py:80-81`, `tools/conftest.py:33` | `if not os.environ.get("DRISHTI_DATA_DIR") or owner != pid`: a `DRISHTI_DATA_DIR` set by the caller (no owner variable) is used as it is by every Java command the tests start (module boot unpacks into `<data>/cache/modules`). Same for `DRISHTI_CONSOLE_DATA_DIR` (l.55), `DRISHTI_CONSOLE_TMP_DIR`, `DRISHTI_RESOLVED_CACHE`. | At conftest top, delete every `DRISHTI_*` the harness does not set itself (a whitelist: `DRISHTI_LAKE_CACHE`, `DRISHTI_RESOLVED_CACHE` from the drill, `DRISHTI_SNAPSHOT_*`, `DRISHTI_PAGELOAD_LOG`, `DRISHTI_SWEEP_OUT`, `DRISHTI_TEST_SERVER_CDS`, `DRISHTI_LANE_*`, `DRISHTI_JAVA_HOME`, `DRISHTI_PYTHON`), then the existing blocks always make their own folders. |
| E3 | `conftest.py` (no setting); 95 files with `create_app(` and no `backend_watch` override, e.g. `test_sign_links_browser.py:30-44`, `lane_console.py:42` | Default `backend.url` is `${DRISHTI_BACKEND_URL:http://127.0.0.1:18480}` = owner's node 1. Only the `client` fixture (conftest l.1383) patches `backend_watch.probe`. Log evidence: `rerun-test_sign_links_browser.log:47`, `rerun-test_page_widths_browser.log:73`. | `os.environ["DRISHTI_BACKEND_URL"] = "http://127.0.0.1:1"` (assigned, not `setdefault`) in conftest; tests that need a backend pass their own. |
| E4 | `tools/drill.sh:136` | `PY="${DRISHTI_PYTHON:-python3}"` is not exported. `PackagedServer.java:94` and the Java IT lake tests throw "set DRISHTI_PYTHON" when it is unset, while the console lanes silently use `python3`. The gate (`:315-330`), journal, plan and drillkit calls use bare `python3`, the tests use `$PY`, the tools lanes use `uv run`'s Python: three interpreters in one drill. | `export DRISHTI_PYTHON="$PY"`, and call the drillkit as `"$PY"`. |
| E5 | `drishti-console/tests/wb_live.py:285` | Lane/shared test servers get `PATH`, `HOME=work`, `DRISHTI_PORT` and nothing else; the compute pool's Python is `${DRISHTI_PYTHON:}` -> `python3` on PATH, not the `$PY` whose pins `drill.sh:141-163` checked (DRS-9074 hours later, the comment at drill.sh:141 describes exactly this). | Pass `DRISHTI_PYTHON=sys.executable` in the `env` of `_launch_server`. |
| E6 | 19 console files (`bi_stack.py:182`, `bi_live_stack.py:130`, `bi_gov_stack.py:185`, `bi_data_stack.py:139`, `bi_report_stack.py:197`, `embed_stack.py:180`, `news_stack.py:134`, `net_stack.py:115`, `test_maps_browser.py:104`, `test_server_watch_browser.py:60`, `test_w1_model_designer_browser.py:171`, `test_public_sector_browser.py:89`, `test_funds_browser.py:57`, `test_render_sign_in_browser.py:249`, ...) and about 23 tools tests | `dict(os.environ, ...)` hands the caller's whole environment (`DRISHTI_*`, real `HOME`) to the server and console. `wb_live`, `PackagedServer.java:232` and `dropin.clean_env` scrub; these do not. | One helper `clean_env(**more)` in `tools/tmpguard.py`'s neighbour (the `dropin.clean_env` shape) and a guard test that forbids `dict(os.environ` in a stack file. |
| E7 | 17 tools tests that run `drishti.py` as a subprocess with no `HOME`/`USERPROFILE` (e.g. `test_build_modules.py`, `test_store_load.py`, `test_upgradecheck.py`, `test_cli_extras.py`, `lake/test_demo.py`, `test_no_hidden_names.py`) | `drishti.py:1198-1264` `default_settings()` reads `~/drishti-envs/dev.ini` (exists on this machine) when no `--settings` is passed; another clone's file is refused with a notice, but a drill in the owner's host folder would take it. `calcruntime.py:60` uses `~/.cache/drishti`. | `tools/conftest.py` autouse: `monkeypatch.setenv("HOME", tmp)` and `USERPROFILE`. |
| E8 | `test_modules_beside_jar_browser.py:57-60` | Scrubs all `DRISHTI_*` including `DRISHTI_PYTHON`, `DRISHTI_JAVA_HOME`, `DRISHTI_RESOLVED_CACHE` (then every `drishti.py` call reboots the modules into a fresh cache), keeps real `HOME`. Both G5 and G7 were flaky in 080212. | Keep the `dropin.clean_env` keep-set. |
| E9 | `tools/tmpguard.py:36-45` | Inside a lane worktree the session folder goes to `<parent of checkout>/drishti-test-tmp` = `~/IdeaProjects/drishti-lanes/drishti-test-tmp`, shared by every lane; a killed session leaves it (3 leftovers in `~/.cache/drishti-test-tmp` today), and `drill_cleanup` only cleans `$DRILL_TMP`. | Put it under `$DRISHTI_DRILL_TMP`'s sibling (`<data>/tmp/drill-sessions`) or name it per checkout; clean it in `drill_cleanup`. |

## 2. Class 2: servers started without setup or around the trust rules

| # | Where | Finding | Fix |
|---|---|---|---|
| S1 | ~70 files that launch `java -jar` through `java_cmd` (`wb_live.py:283-290`, every `*_stack.py`, `test_maps_browser.py:106`) | They never run the `drishti.py start server` path, so the start-before-setup rule (`serverstart.require_set_up`, `data/run`) and the "another copy's dev.ini / DRISHTI_* folder variable naming another folder is ignored" rules are not exercised. By design for scratch servers, but the three that do use `drishti.py` mimic setup with `mkdir data/run` (`dropin.py:171`, `test_release_from_other_folder.py:148`, `test_modules_beside_jar_browser.py:55`). | Provide one `make_setup_data(folder)` helper that makes the whole `DATA_LAYOUT` (`launch/envsetup.py:55`) and use it in those three, so a layout change in setup cannot break them silently. |
| S2 | `test_maps_browser.py:98-117` | Hand-rolled stack: `cwd=work` has no `modules/` or `lib/` links (`wb_live._prepare_work` makes them), waits on `/actuator/health` (up before the modules are installed; `wb_live.py:295-299` documents the race), no `data/run`, no scrubbed env. | Use `wb_live._start_stack` / `_prepare_work`, wait on readiness. |
| S3 | 14 stack files that wait on `/actuator/health` only (`bi_stack`, `bi_live_stack`, `bi_gov_stack`, `bi_data_stack`, `news_stack`, `embed_stack`, `net_stack`, `artifact_stack`, `test_server_watch_browser`, `test_w1_model_designer_browser`, `test_public_sector_browser`, `test_funds_browser`, `test_render_sign_in_browser`, `test_maps_browser`) | Pages of a module still loading answer before its console part exists. | Wait on `/actuator/health/readiness` (one helper). |
| S4 | `tools/drillkit/dropin.py:151-159`, `test_release_from_other_folder.py:60-62` | Keep `DRISHTI_PYTHON` and `DRISHTI_RESOLVED_CACHE` from the drill: correct, but the lane then depends on E4 (the drill must export them). | Covered by E4. |

## 3. Class 3: hard-coded pack, sample and module paths

`config/packs` no longer exists in the tree (`ls config/packs` fails); packs live in `modules/<module>/packs/<pack>`. `resolved.py:_for_root` treats `ROOT/config/packs`
as the sentinel for "the repository", which keeps the literal working.

| # | Where | Finding | Fix |
|---|---|---|---|
| P1 | `DRISHTI_PACKS_DIR=str(ROOT / "config" / "packs")` in 14 console harnesses (the list in E6, plus `bi_report_stack.py:197`) | Points the server at a folder that does not exist; harmless today (the resolver ignores it) but it is dead configuration that says the opposite of the pack-resolution rule. | Delete the variable; where a site folder is needed pass the scratch one. |
| P2 | `test_home_facts.py:29`, `test_client_examples.py:105`, `tools/command_catalog.py:35`, `tools/resolved.py:47` | `pack_dirs(ROOT/"config"/"packs")` / `manifests(PACKS)` rely on the sentinel. | Call `pack_dirs()` / `manifests()` with no argument. |
| P3 | `tools/doctor.py:100-102` `layout_check` | Reports `fail` "repo config/packs/" on every checkout of this layout (product code, found by the scan; not in the i8 reds). | Check `modules/*/packs` (or ask the resolver). |
| P4 | Literal `modules/<m>/packs/<p>/...` samples: `bi_live_stack.py:52`, `test_maps_browser.py:101`, `test_quant.py:318`, `test_var_explorer_browser.py:624`, `test_guide_data.py:64`, `test_source_systems_contract.py:31,43`, `tools/test_store_load.py:329`, `test_module_rationalisation.py:84,100`, `test_gleif_pack.py:28`, `test_table_catalogue.py:83`, `test_readmes.py:103` | Right today, wrong at the next module move (the source-system split moved `trading`, the 2cf3acc939 module split moved `world-economy`). | `pack_dir("market-risk") / "samples" / ...` (as `pack_views.with_source_packs` already does). |
| P5 | `tools/drillkit/lake_cache.py:46` `SOURCES` contains `config/packs` but not `modules` | See D5: the packs that moved are outside the cache key. | Add `modules/*/packs`, `modules/*/module.yaml`. |

## 4. Class 4: pack lists naming moved packs

| # | Where | Finding | Fix |
|---|---|---|---|
| L1 | `pack_views.py:120-129` `with_source_packs` | Written for the source-system split; since `236b779e78` `trading` carries `includes:` (endur, calypso, murex, ici, swapone, wss) and `PackLoader` switches them on. The helper is now a second way to do the same job. | Delete it and its 6 callers once a test proves `includes:` through `DRISHTI_PACKS=trading`. |
| L2 | `test_server_watch_browser.py:60` (`trading`), `test_deep_trade_browser.py:32`, `test_page_walk_browser.py:48` and `test_command_sweep_browser.py:41` / `test_api_sweep_browser.py` (`WALK_PACKS`), `test_render_sign_in_browser.py:249`, `tools/test_lake_tools_e2e.py:392`, `tools/lake/stores_equality.py:94`, `tools/bench/var_bench.py:61`, `tools/docs/shotlib.py:42` | Name `trading` without the helper: fine only while `includes:` works (verify: `PackLoader` + Health `packsNotLoaded`). | Same as L1. |
| L3 | `test_about_hints_browser.py:30-32` (**an i8 red**) | `DRISHTI_PACKS=market-risk,genomics` with the genomics module off; the example fixture pack was renamed `genomics-fixture` (`0da36e91a5`), so the pack `genomics` is nowhere and `/v/variant/VRNT-APOE-E4` has no record: `.vtitle .vid` never appears. | `DRISHTI_PACKS=market-risk,genomics-fixture`. |

## 5. Class 5: writes under the checkout

| # | Where | Finding | Fix |
|---|---|---|---|
| W1 | `test_pack_designer_browser.py:74,139,147`, `test_pack_designer_source_browser.py:46` | Generate under `ROOT/data/pdui-test/<tmp>` ("under the worktree's data/, never committed"); `data/pdui-test` is left behind (seen empty after the drill, 07:44) and files stay when a test is killed. | `tmp_path`. |
| W2 | `test_connector_designer_browser.py:68,145` | `ROOT/data/cdui-test`, and `shutil.rmtree` of the whole folder (races with parallel workers). | `tmp_path`. |
| W3 | `tools/test_sizing_planner.py:36` (`data/tmp/sizing-planner-test-<pid>`), `tools/test_sutragen_quality.py:64` (`data/tmp/sutragen-quality`, a fixed name shared by all runs), `drishti-console/tests/test_top_bar_domains.py:89` | Under the checkout's `data/tmp`, which the drill excludes from `data_unchanged`, so the check never sees it. | `tmp_path`. |
| W4 | `test_release_from_other_folder.py:71` | Falls back to `ROOT/data/tmp`. | Fall back to `DRISHTI_DRILL_TMP`/`tempfile`. |
| W5 | Leftovers found in `i8-drill` after drills: `data/qa/data` (04:09; dumps, logs, run, tmp), `data/delta/{newslake,worldlake}` + `data/bi-store/lake-rebuilt.json` (02:15), `data/pdui-test` (07:44), `data/build` (08:49, empty), `config/connectors/{market-store,reference-store}.yaml` (04:20, untracked) | Writers not proven (candidates: the launcher/profile tests of `qa.ini`, `lake/demo` and `build_demo_lakes` tests without `--lake`/`--data-dir`, `test_build_demo_lakes.py:227`). They stay for the next run: `DATA_BEFORE`/`CONFIG_BEFORE` snapshot them, so no later drill flags them, and the next tests read them. | See D6. |
| W6 | `drill.sh:715-722` `data_files` | Compares **files** only (`-type f`), so empty directories (`pdui-test`, `build`, `qa/data/...`) are never reported. | Add `-type d` to the listing. |
| W7 | `drill.sh:301` and `data_unchanged` | When any java has the repository as cwd the changes are a warning only. | Fail anyway under `--lanes`/full runs; the drill must not share a folder with a server. |
| W8 | `bi_report_stack.py:195`, `test_maps_browser.py:95` | Read from the checkout, write into scratch: correct (listed to say they were checked). | None. |

## 6. Class 6: fixed sleeps, short timeouts, missing readiness

| # | Where | Finding | Fix |
|---|---|---|---|
| T0 | whole browser suite: only 5 files call `set_default_timeout`; 377 explicit `timeout=` values are <= 45 s (top: `test_bi_runs_browser.py` 34, `test_bi_wizard_and_controls_browser.py` 24, `test_bi_studio_browser.py` 17, `test_bi_live_browser.py` 17, `test_genomics_walk_browser.py` 13) | Playwright's default 30 s applies to every unqualified `goto`/`wait_for_url`/`click`. | One shim beside `select_helpers.install_playwright_shim()` that sets `context.set_default_timeout(BROWSER_WAIT_MS)` and `set_default_navigation_timeout(2 * BROWSER_WAIT_MS)` on every new context. |
| T1 | `test_bi_browser.py:117,124`, `test_bi_datasets_browser.py:152`, `test_sign_links_browser.py:78` (**i8 reds**) | `page.wait_for_url("**/t")` after sign-in; `auth_routes._landing` (l.216-226) sends `/t` to `/home` since "Your Home" (`380f7ee15a`). The wait expires at 30 s. | `wait_for_url(lambda u: "/login" not in u)` (as `test_var_regulatory_browser.py:110` does), then assert `/home`; the `/t` page `goto` stays. |
| T2 | `test_page_widths_browser.py` (`[help-elements-api]`, 30 s), `test_phone_pages_browser.py:98` (45 s) (**i8 reds**) | `/help/elements-api` renders `docs/products/elements/v3.3.2-ide3/docs/API.md`, 720 KB, per request; it loads in under 30 s alone and not in a lane with 52 browsers. | Per-page timeout for named heavy pages (a `HEAVY_PAGES` set shared by the two files) or `wait_until="domcontentloaded"`; note for the owner: the server could cache the rendered page. |
| T3 | 179 `wait_for_timeout(` without `# wait-ok` (26 in `bi_report_shots.py`, 14 `bi_gov_shots.py`, 8 `test_maps_browser.py`, 5 `test_bi_browser.py`, 5 `test_topbar_menus_phone_browser.py`) and 97 `time.sleep(` (10 in `test_user_stamps_workers.py`) | Fixed pauses; the shots files are not tests but run in the docs flow. The maps tests use `wait_for_timeout(800)` after a 20 s selector wait. | Wait for the condition (`wait(page, "...")` exists); extend the browser-test rules guard from `sleep` to `wait_for_timeout`. |
| T4 | `test_block_sutras_browser.py` (45 s), `test_about_hints_browser.py:41` (30 s) | Unqualified waits for a record that is absent (the failure is a missing record, the timeout only slows the verdict). | Assert the record exists first (`api` probe) so a stale pack name fails in a second. |
| T5 | `test_modules_beside_jar_browser.py:84` `urlopen(..., timeout=30)` and `subprocess` limits | G5/G7 were flaky in 080212 (passed on rerun). | Raise to 120 s. |
| T6 | `wb_live.py:302` `pytest.skip("the server did not start ...")` | A server that exits at start skips every test of the file instead of failing. | `pytest.fail` (the 10 minute limit below it already fails). |
| T7 | `tools/sweep/api_sweep.py` BUDGET 10 s and `test_api_sweep_browser.py` (575 s file) | Page budget of 10 s on the 792-GET sweep under load. | Keep, but the re-run limit shows 1028 s; fine. |

## 7. Class 7: engine routes and shipped defaults

| # | Where | Finding | Fix |
|---|---|---|---|
| R1 | `test_release_from_other_folder.py:111-118` | Comment says "the default VaR route is the engine" (it is `in-tree` since i8: `config/engines/var.yaml:27,29`), and the test fails the whole anywhere lane when `lib/engines/*.jar` is absent. `lib/` is git-ignored: a fresh worktree has no engine JARs and the gate (`drill.sh:399-408`) builds none and checks none. | Make the copy conditional (the lane proves the in-tree default), keep a separate engine-on case; or have `gate_java` assert `lib/engines` and say how to place it. |
| R2 | `ef4a02f82a` removed the override in the regulatory browser test | Confirms the class: that red was a product default change hidden by a test override. No remaining `VAR_ROUTE`/`CONSUMERS_ROUTE` overrides in tests (grep clean). | None. |
| R3 | `conftest.py:40-44` | `DRISHTI_DISK_MINFREEGB/PERCENT=1` and `DRISHTI_ADMISSION_ENABLED=false` are set for every server of every test: shipped defaults overridden for the whole suite (documented, intentional). | Keep; list in TEST_HARNESS.md so a product change to them is noticed. |

## 8. Class 8: drill.sh and drillkit state

| # | Where | Finding | Fix |
|---|---|---|---|
| D1 | `drill.sh:558` (`copy_verify`: `./mvnw -q -o clean verify -Dsurefire.rerunFailingTestsCount=1`) and `:399` | No `--fail-at-end`. `java21.log`: stopped at `-rf :drishti-kernel-api` (`PackResolverFixtureTest`, ApiSurfaceTest, PackSutrasTest) then `-rf :drishti-modules`; modules after the failing one are untested, so every fix drill reveals the next layer. | Add `-fae` (and keep the per-class journal). |
| D2 | `drill.sh:164` | See E1. | See E1. |
| D3 | `drill.sh:731-745` `stale_state_aside` | Moves `modules identity net compute fstore cache` to `data/tmp/stale-<stamp>/` each run (683 MB in `i8-drill/data/tmp` today) and never deletes; the owner's "look, then delete it" is the only cleaner. | Prune stale-* older than 7 days in `drill_cleanup`. |
| D4 | `drill.sh:225` and `lake_cache.py:46` | `DRISHTI_LAKE_CACHE` default `<data>/tmp/lake-cache`, kept between drills, key = `SOURCES` + loader jars. | See D5. |
| D5 | `tools/drillkit/lake_cache.py:46-47` | `SOURCES` omits `modules/*/packs` (where every pack now lives), `modules/*/module.yaml`, `tools/loaders`, `tools/packlake.py`, `tools/ingest_jsonl.py`, `tools/dataloadcli.py`, `tools/storeload.py`, `tools/resolved.py`, `tools/entitypath.py`, `tools/lake/**` is in but its callers are not. A pack or loader change does not invalidate a cached lake (`config/packs` is still named, and is empty). Only `loader_key`'s jar CRCs cover the Java side. | Add those paths (or hash `git ls-files tools modules/*/packs config` wholesale: the lake is built once per hash, so over-hashing is cheap). |
| D6 | `drill.sh:696-708` `DATA_BEFORE`/`CONFIG_BEFORE` | Pre-existing leftovers (W5) are absorbed into the baseline: the first drill after a bad run starts from dirty state and never reports it. | At start, `git clean -ndx -- config data` listing as a warning, and refuse unless `--dirty-ok`. |
| D7 | `drill.sh:322` | `grep -l -- --check config/packs/*/*/tools/make_*.py` is an empty glob (`nullglob` hides it); the real packs are covered by the second glob. | Delete the stale glob. |
| D8 | `drill.sh:444,482,484` | `uv run --with deltalake ...` needs a package index at drill time (cold uv cache, offline: the lane fails with no test run) which contradicts the no-public-registries rule; the interpreter differs from `$PY`. | `uv run --offline`, or a prepared env path in `DRISHTI_TOOLS_PYTHON`. |
| D9 | `drill.sh:167` | Run folder is named from `durations.json`'s mtime; a drill that dies before rewriting it reuses the previous name and overwrites that folder's logs (`runs/20261129-085225` has no rerun logs although its `console-browser.log` says 17 files failed twice). | Name by start time. |
| D10 | `lanes-state.json` (`dropin`, `java21`, `tools-a`, `tools-b` empty; `browser.ran_at 06ba85`) with `--fix` | A fix drill reruns only failed files plus files `affected.py` reaches; the browser files that failed because of a harness-wide cause (E2, E3, T0) are reached only if the fix touches a path in `LANE_RULES` (`drishti-console/tests/` -> browser+other: fine). No defect found; noted as the place to look if a fix drill skips a lane. | None. |
| D11 | `drill.sh:301` (`pytest.skip` on server start, T6) + `drill-known.txt` (one accepted failure since 11-02) | Skips and accepted failures are the two ways a red is hidden; both lists are short. | Review the known entry at release prep. |

## 9. The i8 reds still open: verdicts

Run 080212 (`06ba8572f0`), re-run logs `runs/20261129-080212/rerun-*.log`. 17 files failed twice; 3 flaky. Verdict key: **T** test-script problem, **P** product problem.

| Red | Evidence | Verdict | Why |
|---|---|---|---|
| maps x4 (`test_maps_browser.py`) | `.xmap svg` not visible in 20 s in all four tests, also the report map (60 s); no console error captured | **T, verify** (medium-low confidence) | The stack is hand-rolled (S2): no `modules`/`lib` links, health not readiness, `DRISHTI_PACKS_DIR` dead, only `macro-store` overridden while `jurisdiction` is served by `civic-store` (delta, demo lake the scratch server never builds; `/v/jurisdiction/JUR-AUS` is the first test), so at least the jurisdiction page cannot have data. First action: run the file alone and read `server.log` and the HTTP status of `/v/economy/ECON-AUS`. |
| bi (`test_bi_browser.py:117`) | `wait_for_url("**/t")` 30 s, rerun 63 s | **T** | Sign-in now lands on `/home` (T1, `auth_routes.py:216-226`, commit `380f7ee15a`). |
| bi_datasets (`:152`) | same | **T** | Same cause. |
| sign_links (`:78`) | same, plus the 18480 warning | **T** | Same cause; also E3. |
| about_hints (`:30-32`, `:146`) | `.vtitle .vid` never visible; log: `genomics` module "gone" | **T** | Stale pack name (L3): the fixture pack is `genomics-fixture`. Other tests in the file pass. |
| phone_pages (`:98`, 45 s) | `Page.goto /help/elements-api` timeout | **T (+ product perf note)** | 720 KB markdown page rendered per request (T2); under a lane it exceeds 30/45 s. Cache the render if the owner wants the product fixed too. |
| page_widths (`[help-elements-api]`) | same at 30 s | **T** | Same (T2). |
| api_sweep (3 FAIL of 792) | `GET /api/v1/engines/ccr/outputs/no-such-id-0000/live` 503 ENG-5033; `GET /api/v1/admin/engines/memory-lake/{lifecycle,template}` 503 ENG-5030 "no JAR in .../lib/engines" | **Both** | `api_sweep.py:455` fails every status >= 500. The product answers a clean, coded 503 UNAVAILABLE for an engine that is not installed on the server (`memory-lake` has a `config/engines/memory-lake.yaml` but no JAR in the scratch `lib/engines`). Test side: classify `ENG-503x` as refused ("not served here"). Product side (small): the same fix9 treated pack/connector lifecycle routes as 404 for something not on the server; an engine id that is configured but not installed could do the same. |
| command_sweep (1 FAIL: ADMIN health) | `FAULT` regex (`command_sweep.py:57`, case-insensitive) matches "Server error" in the health page's alert title "15 server errors in 5 minutes"; identical FAIL in `sweep-20261129-020318.md` and `-072349.md` | **T**, with a signal | The health page reads fine; the sweep's text scan trips on the alert rule's name. The alert fires because the sweep's own calls cause 5xx (probably the ENG-503x answers above, which count as server errors). Fix: match `Server error` only as a whole answer / exclude the alerts block; then check what returns the 5xx. |
| snapshots (admin, home, pages, var) | `snapshots.jsonl`: admin 1.8-5.2 %, home-risk/-trading/-market/world 5.6-10.6 %, help 0.36 %, trades/curves/fund/useq/simm 0.22-1.64 % (tolerance 0.2 %) | **Mixed** | (a) The small, uniform 0.2-0.4 % across unrelated pages is the footer: the goldens contain the product version ("the footer reads 2.9.11.i7b" in `29908e8dbb`) and the tree is now `2.9.11.i8`; `snapshots.py:51` QUIET list masks times and `[data-vx-version]` but not the footer version. **T**: mask the footer version, or refresh the goldens at version bump as the history shows. (b) The large ones (home-*, world, admin-*) are real UI change (Your Home replaced the three lens landings and the world landing: `57c34ae602`, `380f7ee15a`): **owner re-approval** of the goldens, not a defect, and the page list should drop the deleted landings. |
| Likely fixed by fix9, re-prove | block_sutras (source-system sutras, `c8322f088d`), genomics_walk (lake loaded, `c8322f088d`), detached console (`/admin/lakes/table`, `c8322f088d`), var_regulatory (`ef4a02f82a`, `2fc3dc8be2`) | **P, fixed** | Product changes; the tests were right. |
| Flaky (passed on rerun) | `every_mnemonic`, `designer_grid`, `modules_beside_jar` G5/G7 | **T (timing)** | T0/T5. |

Java side seen in the same drill (outside the browser list): `PackResolverFixtureTest` ("a module that is off brings none of its packs", kernel/drishti-api), `ApiSurfaceTest.surfaceIsTheBaseline` and `PackSutrasTest` (calypso, endur, murex): the surface baseline and PackSutras were touched by fix9; `PackResolverFixtureTest` is not in the fix9 diff and, with D1, later modules have not run yet.

## 10. Suggested order of work (all in tests/drill scripts, none touches product)

1. conftest: scrub `DRISHTI_*`, set `DRISHTI_BACKEND_URL`, `HOME` for tools, Playwright default timeouts (E2, E3, E7, T0).
2. drill.sh: `unset DRISHTI_DATA_DIR`, export `DRISHTI_PYTHON`, `-fae`, `-type d` in `data_files`, stale-folder prune, `lib/engines` check (E1, E4, D1, W6, D3, R1).
3. lake_cache `SOURCES` (D5).
4. The test edits of section 9 (`/home` landing, `genomics-fixture`, heavy page timeouts, sweep classifiers, snapshot footer mask).
5. Replace the hand-rolled stacks (maps, 14 health-only) with `wb_live`'s (S2, S3) and delete `with_source_packs` (L1).

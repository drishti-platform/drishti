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

# i8 gate, part 2 (Fable), with the pre-drill review

Fable, 2026-11-28, 22:43 to 22:55. Read only: `git show` / `git diff` / `git grep` on drishti `origin/i8/develop` `b7e1c22e84` against the
tag `v2.9.11.i_7n`, the index repository's `origin/i8/risk-bundle` (`bb8f84b`), drishti-engine and drishti-risk remotes, and the logs in
`~/drishti-bench-scratch/i8-final-run-main`, `i8-final-rerun`, `i8-final2-run`, `-b`, `-c`. Nothing was built or run; no server was contacted.

**Verdict: GO with conditions. The drill starts after one small commit on `i8/develop` (conditions C1 to C3) and with the environment of C4.**
Started as the branch stands, the drill is red for certain in the containers lane (C1) and tests a jar still named i7n (C2).
No behaviour difference against i7n was found that must be reverted. Three are for the owner's word (section 2.3).
No tag, no main, no release: those wait for the owner whatever the drill says.

## 0. Conditions

| # | Condition | Exact place | Why |
|---|---|---|---|
| C1 | **The images build and answer VaR.** Remove `COPY config/packs/ ...`; add the engine JARs and the Homes to the server images | `deploy/docker/server.Dockerfile:10`, `deploy/docker/console.Dockerfile:23`, `deploy/docker/ecs/server.Dockerfile:28`, `deploy/docker/ecs/console.Dockerfile:35,48` (`DRISHTI_PACKS_DIR`), `deploy/docker/ecs/loader.Dockerfile:35`. Server images gain `COPY lib/engines/ lib/engines/` and `COPY config/homes/ config/homes/` (the ECS one in its `shipped/` form) | `config/packs/` has no file in i8 (80 in i7n; absent in the built worktree `i8-final`), so `docker build` stops at that line. The image has no `lib/engines`: with `var.route = engine` every VaR figure is `503 DRS-1022` (the same refusal the release-from-another-folder test showed at 21:31 before it copied the JARs), and `container_smoke.py:225` waits 300 s for `/api/v1/risk/var/scope?scope=BANK` to be 200. `drishti.homes.dir` is `<config>/homes`, which the image does not carry. Not a test matter only: the shipped image of i8 would refuse VaR. `.dockerignore` already lets `lib/` through |
| C2 | **The version is i8 before the drill.** `python tools/version.py` to `2.9.11.i8` | `.mvn/maven.config` (`-Drevision=2.9.11.i7n`), the capacity template's two sheets and `capacity/test-vectors.json` (the only four files that hold the number) | The drilled commit must be the release commit; a bump afterwards reaches every lane |
| C3 | **The release texts say the flip** (condition 2 of the R2 formal gate, not met). Text only | `RELEASE_NOTES.md:19` ("behind switches"), `:60-62` (the TODO and "with the shipped defaults nothing changes for a site"), `:66` (the R2 comment); `CHANGELOG.md:122-126` (the TODO, "today in-tree is the default"). Say: VaR is answered by the market-risk engine as shipped; `lib/engines` must hold the two Drishti Risk JARs (a server without them refuses VaR, `DRS-1022`); rollback `DRISHTI_VAR_ROUTE=in-tree`, `DRISHTI_VAR_CONSUMERS_ROUTE=in-tree`. Add three upgrade notes: every pack is on (the eight that were off in i7n too); the retired module ids are also `trading` and the six `source-*`; the loader scripts moved (`tools/mrloader/*.py` and `tools/feeds/*` are now under `tools/loaders/`, no script is left at the old path, and the i7n guides named `python3 tools/mrloader/...` 81 times) | An operator reading the notes as they stand is told nothing changes |
| C4 | **The drill's environment** (no file change) | see section 3.2 | The Java lanes build in copies where the default `../drishti-risk` does not exist; the drop-in lane otherwise clones GitHub and builds at an old pin |

Recommended in the same commit as C1 (small, not a blocker): `tools/launch/serverstart.py:265-266` warns `no config/packs/ in <home>: the server
starts without domain packs` on every `start server` of i8, which is false now (the packs are in the modules). Remove the check, or look at
the modules folder.

Before the tag, not before the drill:

- **T1. drishti-engine and drishti-risk `develop` are not the tested commits.** `fast.yml:27-28`, `windows.yml` and the index repository's
  `platform.yaml` (i8 row) build `develop` of both. `origin/develop` is `2065af5` (engine) and `264b8ff` (risk, "wip(paused)"); the tested
  commits `a7fc6db` and `1623ffd` are only on `origin/r2/speed-host` of each repository. Both are fast-forwards (14 and 49 commits). Push
  `r2/speed-host` to `develop` in both repositories (not main, no tag); until then the GitHub runs of `i8/develop` build the wrong engine.
  At the release the pins become the tags (`drishti.risk.version` 0.1.0, `ENGINE_REF`, `RISK_REF`, `platform.yaml`).
- **T2. The index repository.** `i8/risk-bundle` carries engine and risk in `platform.yaml`, `build_all.py`, the platform pom and
  `clone_all`. `make_binary.py` is on `origin/i8/binary`, which is not in `i8/risk-bundle`, and names no `lib/engines`: the binary package
  must ship the two JARs. Merge the i8 index branches and add the folder before the platform release.
- **T3. The branch comments** in `CHANGELOG.md` (6) and `RELEASE_NOTES.md` (4), and the two headings (`2.9.11.i8` and `Unreleased (i8)`) become one (part 1, S9).
- **T4. The owner's stack** at the upgrade: its `lib/engines` needs the two JARs, and its site files must name no retired key or module id (`upgrade check`).

## 1. Part 1 blockers and the five flip conditions

| Item | State on `b7e1c22e84` | Evidence |
|---|---|---|
| K1 kernel unit run | closed | `i8-final-rerun/results-java.txt`: `java-unit-full`, `java-unit` rc 0; `i8-final2-run`: `java-unit` rc 0 |
| K2 module integration run | closed | `i8-final-rerun` `modules-it` rc 0; `i8-final2-run/modules-it.log`: RiskOffTest, PackagedVarGoldenTest (2), ConsumersSideBySideTest green, BUILD SUCCESS |
| K3 docs generate | closed at `b2485fb6a` (`docs-check` rc 0, `static2` rc 0); **not re-run after the last commit** | the last commit touches 26 files (nine Home Sutras, `HomeController`, `HomeComposer`, `role_home.html`, `drishti_role-home.js`, `role_home_routes.py`, tests, tools); the gate's first minutes re-run it |
| K4 Rachana 1.1.2 links | closed | no `blob/v1.1.1` left in the guides, the README or `test_help_products.py`; pom `1.1.2`; tag `v1.1.2` on the remote |
| K5 quick checks | closed as far as read | `docs/plans/I8_CARRY_IN.md` and `H2_CONVERSION.md` are gone from the branch; `static2` rc 0 |
| S1 pack switch on peers | fixed (`PackAccess.reconcile` fires the listeners); the two-node test is an i9 carry-in | `PackAccess.java:281-297`; I8_CARRY_IN |
| S2 genomicist Home as the person | **open, carried to i9** by the owner's rule of 14:49 | I8_CARRY_IN; still `Principal p` unused. With every pack on, say it to the owner again: a person with the role sees the counts without the packs |
| Flip 1: the four lines and the shipped-defaults test | met | `config/engines/var.yaml:27,29` and the banking module's copy say `engine`; exposure and SIMM `in-tree`; `testing/drishti-it/.../ShippedRoutesTest.java` (it runs in the drill's gate) |
| Flip 2: the JARs where a default start looks | met in the build, the release test and CI; **not met in the images (C1), the release notes (C3) and the binary package (T2)** | `packaging/dist/pom.xml:250-275` (the build stops when a JAR is missing), `pom.xml:117-120`, `test_release_from_other_folder.py:111-117`, `PackagedServer.java:211-222`, `fast.yml:55-60` |
| Flip 3: the three sentences | met | `R2_CUT_PLAN.md:730-731` (the load signal reaches the connectors only), `BENCHMARK.md:2175-2178` (green without its gate assertions; `CcrRecordedIT` not run; CAD and max-parts mapped only) |
| Flip 4: the guard's bare ids | met | `KernelNamesNoEngineTest.java:42` holds `market-risk` and `ccr` |
| Flip 5: the i9 carry-in | met | `R2_CUT_PLAN.md:1155-1158` |

## 2. Behaviour against i7n

How it was compared: every console route, every server mapping, every settings row of `CONFIGURATION.md` with its default, the modules,
distributions, lenses, operator scripts, Sutras and the goldens, i7n against `b7e1c22e84`.

- **Server API: nothing removed.** 768 mappings in i7n, 801 now; the 33 are additions (homes, engines, lifecycle, lake tables, version).
- **Kinds, words, connectors, lake tables: unchanged** but for `simm-parameters` / `SIMMP` / `collateral.simm-parameters` (R2). `tools/test_module_rationalisation.py` proves it against the recorded i7n catalogue (green in `i8-final2-run`).
- **Settings: no default of an i7n setting changed.** 31 rows are gone, all of removed features (below); 120 are new.
- **Figures:** section 4.

### 2.1 Owner-approved differences

| Difference a user or operator sees | Approval |
|---|---|
| `/` opens the role Home; the lens landings are gone: `/home/landing/{name}`, `/home/trading/view-as`, `/api/home/{trading,market}/{part}`, `/api/home/search`, `/api/home/trading/check`, the three landing pages, the settings `home.*` (7), `trading.*` (7), `quality.stale-days` | owner 11-27 19:42, 19:43, 21:22 (Home), 11-28 11:33 (one Home, the old machinery deleted) |
| VaR and what reads VaR are answered by the market-risk engine; without the JARs VaR is refused (`DRS-1022`); Java linear algebra; an outside writer's commit ready after about 21 s | formal R2 gate and owner 11-28 16:42, 17:47, 17:48 |
| A request in a currency other than the reporting one converts the book first: nine EUR golden answers move by 2 units; USD unchanged | owner 11-27 05:42, 07:52 |
| Every pack on: the eight that were off in i7n (`us-equities`, `funds`, the six public-sector packs) are on, so their menus, words and data load at start | owner 11-28 18:25, 18:40 |
| A broken pack, module package, manifest or engine JAR is reported and left out; the start goes on | owner 11-28 18:45 |
| Retired names stop the start: `drishti.edition`, `drishti.branding.*`, the R2 keys, the module ids `economy`, `capital-markets`, `trading`, `source-*` (no alias) | owner 11-27 12:03 (D3) and the i8 plan |
| Modules: 12 in i7n, 7 now (`trading-systems`, `reference-data`, `external-data`, `news-and-events` new; `banking` titled Risk, id kept); the trade words and the Blotter menu belong to `trading-systems`; a new distribution `drishti.public-sector` | owner 11-27 10:55, 12:03 |
| The console keeps no lake: the upload wizard (`/api/lakes/upload`, `/uploads/{uid}/scan`, `/jobs`, `/targets`, the `lakes.*` settings) is replaced by Admin, Data loads, Upload; the table page no longer shows Delta commits, protocol and properties | owner 11-27 19:35 (console boundary), 11-28 08:50 (the table page details to i9) |
| The US equities universe is wider (the Russell 2000) | owner 11-27 19:22 |
| The loader scripts live under `tools/loaders/` | owner 11-27 15:23; the upgrade note is missing (C3) |
| Demo users `drishti-dev-risk`, `-genomics`, `-market` on the demo profile | owner 11-28 00:05, 04:12 |
| The retired pivot-grid loader script and the dead console pack settings (`packs.dir`, `packs.installed_dir`, `packs.extra_dirs`) are deleted | one-way audit F1, owner 11-28 11:45 |

### 2.2 Not approved, to fix (none needs a revert of a feature)

| Difference | Fix |
|---|---|
| The server and console images do not build, and the server image refuses VaR and has no Home | C1 |
| `start server` warns that the server starts without domain packs, on every start | `tools/launch/serverstart.py:265-266` |
| The release notes say nothing changes for a site | C3 |

### 2.3 For the owner's word (judgement; the drill does not wait for them)

1. **Five role-Home panels are one-panel fragments, not the designed ones** (`config/homes/banking/*.sutra.yaml`: `finance/margin-call-ladder`
   and `core/held-changes` became `core/data-table`, `finance/backtest-traffic-light` became `core/gauge-figure` twice, `finance/pnl-history`
   became `core/series-line`, `core/tile-grid` became `core/measure-table`, `finance/stress-tiles` became `finance/stress-table`), and
   several-panel fragments are drawn only in the top row. Rachana 1.1.2 refuses `area:` on a use that brings several panels. The Home is new
   in i8, so this is a difference from the chosen mock-ups, not from i7n. A Rachana 1.1.3 would restore the design; that is a product tag
   and a new pin, so it is the owner's call and, if wanted in i8, it comes before the tag with a fix drill of the Home lanes.
2. **`DRISHTI_PACKS` with a name no pack has is reported, not refused.** It follows the owner's sentence of 18:45 as the lane read it; a
   mistyped name is an operator's mistake in a site setting, the class the owner kept as refusals. Proposal: reported under development
   and demo, refused under the production profile.
3. **Record panels stay inline** (the H2 conversion of 27 screens undone because Rachana 1.1.2 drops their field paths). This keeps i7n's
   behaviour (field comments, field history); the conversion moves to i9. Nothing to decide unless the owner wants it in i8.

Also to tell the owner: S2 above (the genomicist Home), and that the first open of a restricted viewer on the engine is about 3.8 s (accepted in the R2 gate).

## 3. Drill readiness

### 3.1 What the drill will meet, lane by lane

| Lane | Prediction | Reason |
|---|---|---|
| gate | green once C2 is in; watch the docs and static jobs | generators 19 of 19 `--check` green at 22:27 to 22:38; licence headers, settings catalogue, help map green at 21:44; **not re-run on the last commit:** `docs generate --check`, the static tests, the whole console suite. `drishti_role-home.js` parses (`node --check`) |
| browser, other | probably green; the Home files are the risk | the full console run at 21:05 had 7 reds, all re-run green (`console2`, 58 passed); the Home and house browser files 13 green in run c after two JS fixes; nothing else of the console ran after them |
| tools-a, tools-b | probably green | the 6 reds of the full run were re-run green (`tools` rc 0, `tools2` then `i8-final2-run` `tools` rc 0) |
| java21, java25 | green only with C4 | the copies are `git archive HEAD` in `<repo>-drill-copies/`; there `drishti.risk.home` defaults to a folder that does not exist and `packaging/dist` stops the build. With the path given, the copy's own build fills its `lib/engines` before `drishti-modules-it` runs (reactor order: `packaging/dist`, then the tests). Java 25 with the Risk JARs has not been run before |
| containers | **red without C1** | section 0 |
| anywhere | green | re-run green at 21:43 with the JARs copied |
| dropin | **first run ever**; a red here is not core | the lane and its pins are "wip: unbuilt" (`21d7fe4b41`); `dropin.json` pins drishti-engine `0d708f4` (2026-11-22, 22 commits and 1,031 API lines behind the host's `a7fc6db`; API version 0.1 in both) and says some routes are assumed. Give it the sample JAR built at the tested commit (C4). If it is red for its own assumptions, park it in I8_CARRY_IN by the owner's rule of 11-22 and do not restart the drill for it; `tools/drillkit/dropin.json` is the one file to correct afterwards |

Pins: Tools `1.1.0`, Rachana `1.1.2`, Lake `0.9.2`, Elements `3.3.2` are tags that exist (checked on the remotes for Rachana and Lake);
drishti-engine `0.1.0-SNAPSHOT` = `a7fc6db` in the Maven copy, drishti-risk `0.1.0-SNAPSHOT` = `1623ffd` built in
`~/IdeaProjects/drishti-lanes/risk-speed-host` (JARs of 16:28, the tested ones; the worktree is clean). `drill.sh` differs from i7n only by
the dropin lane and a comment.

### 3.2 C4: the environment and the command

1. A **fresh worktree** of the commit that holds C1 to C3, beside the others in `~/IdeaProjects/drishti-lanes/` (never the owner's folder).
   Fresh matters: `tools/drillkit/lake_cache.py:46-47` hashes `config/packs` (gone) and not `modules/*/packs`, so a cache left by an older
   commit could be taken for current. Do not change the drill's tooling now; carry the `SOURCES` line to i9.
2. A **clean Maven copy of its own** (`cp -a` of `i8-m2-final` to a new folder; never `~/.m2`), named on every Maven line.
3. **heavy.sh at 2 slots** for the length of the drill, no other heavy lane, the i9 lane stopped.
4. `DRISHTI_PYTHON`: the Python the final runs used, with Playwright; `tools/drill.sh --gate --no-push` refuses in its first lines if the pins differ.

```
cd ~/IdeaProjects/drishti-lanes/<drill worktree>
R=$HOME/drishti-bench-scratch/<drill>-m2
RISK=$HOME/IdeaProjects/drishti-lanes/risk-speed-host
export MAVEN_OPTS="-Dmaven.repo.local=$R" DRISHTI_LOCAL_MAVEN_REPO=$R
export MAVEN_ARGS="-Dmaven.repo.local=$R -Ddrishti.risk.home=$RISK"
export DRILL_MVN_ARGS="-Dmaven.repo.local=$R -Ddrishti.risk.home=$RISK"
export DRISHTI_ENGINE_JAR=$HOME/IdeaProjects/drishti-lanes/engine-speed-host/java/engine-sample/target/engine-sample-0.1.0-SNAPSHOT.jar
export DRISHTI_PYTHON=<the Python of the final runs>  DRISHTI_TOOLS_HOME=$HOME/IdeaProjects/drishti-platform/drishti-tools
tools/drill.sh --full --no-push --keep-going        # run_in_background; watch the logs' mtime, never an unanchored pgrep
```

`--no-push` is required: without it a green drill pushes develop and merges main. `--keep-going` so the owner finds every failure of one
run; fixes are then proven by `--resume` and the affected lanes (owner rule of 11-22), not by a second full drill.

## 4. Accuracy

- **USD figures are i7n's.** `PackagedVarGoldenTest` green on the engine route at the last commit; the golden file is untouched; the container
  golden (`tools/drillkit/container_smoke.json`: BANK VaR 167,372,692, ES 210,131,972, the figures of the owner's stack) is untouched.
- **Nine EUR answers re-recorded by 2 units** (`PackagedVarGoldenTest.RE_RECORDED`, convert first, owner 11-27 07:52). Nothing else re-recorded.
- **Engine against in-tree:** `RiskSideBySideTest` 17 of 17 and the exposure side by side 12 of 12 with 0 differences at `b2485fb6a`;
  Consumers and Homes green. The last commit touches no VaR, engine or banking main code (Home composer and controller only).
- **Not proven, stated:** CAD and max-parts on the heap tier; `CcrRecordedIT` in the last round (exposure and SIMM stay in-tree, so no
  shipped figure depends on it); two dates in turn at 100,000 positions; Java 25 with the Risk JARs. None blocks the drill.
- **Linear algebra** is Java in the packaged server (deterministic, logged, on the engine card); OpenBLAS in the server is i9.

## 5. To start the drill

1. One commit on `i8/develop`: C1 (five Dockerfiles), the `serverstart.py` warning, C2 (`tools/version.py`), C3 (two text files). No build is
   needed to make it; the drill is its run. `docs generate --check` and the static tests are in the gate, which stops in minutes if a
   generated file moved with the version.
2. Optional now, required before the tag: T1 (two fast-forward pushes of `develop` in drishti-engine and drishti-risk).
3. Start the drill as in 3.2. Report to the owner: the result, section 2.3, T1 to T4.

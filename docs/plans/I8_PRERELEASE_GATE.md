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

# i8 pre-release gate (Fable)

Fable, 2026-11-29, 14:38 to 14:50. Read only: a detached worktree of drishti `origin/i8/develop` `6b3017eccb` against the tag
`v2.9.11.i_7n` (412 commits), `git show` / `git diff` / `git grep`, and the logs in `~/drishti-bench-scratch/logs/i8`,
`~/IdeaProjects/drishti-lanes/i8-drill/data/drill` and `~/drishti-bench-scratch/tmp/fix9out`. Nothing was built or run; no server was contacted.

**Verdict: NO-GO for a tag on `6b3017eccb` as it stands. GO for the follow-up commit once conditions 1 to 5 hold** (one small commit, one
resume run, one owner decision; no new drill). Condition 6 is paperwork in the same pass. No behaviour difference against i7n needs a revert.

## 0. Conditions

| # | Condition | Exact place | Why |
|---|---|---|---|
| 1 | **Remove the committed link `lib/engines`.** | `lib/engines` is in the tree since `c53e00288d` as a symbolic link (mode 120000) to `/home/ashutosh/IdeaProjects/drishti-lanes/i8-drill/lib/engines`. `git rm --cached lib/engines` in the goldens commit; `.gitignore` already ignores `/lib/engines/*`. | A machine path in the release. On any other checkout the link dangles: `packaging/dist` `install-risk-engines` (`mkdir`, copy) and both server Dockerfiles (`COPY lib/engines/`) fail; on Windows it checks out as a file. `lib/README.md` says the repository keeps the folder empty. It has already done harm: see 2. |
| 2 | **Bundle the engine JARs of the pin, and prove it.** Build drishti-risk at `1623ffd` (tagged `v0.1.0`), set `drishti.risk.version` to the tagged version (root `pom.xml:118` still says `0.1.0-SNAPSHOT`; its own comment says the pin is the tag at release), and record the two SHA-256 in the release log. | `lib/engines` of the release build | Every i8 worktree shares one `lib/engines` through the link of 1. The i9a build of 13:42 (`i9a-int-build6.log`, `-Ddrishti.risk.home=.../i9a-risk-e1`, commit `f4febab`) replaced both JARs there: what `lib/engines` holds now is **not** the pin (market `cb39256c…` = i9a; the `1623ffd` build in `risk-speed-host` is market `e6cb14bf…`, ccr `0d94a399…`). In-tree routes are the default, so no shipped answer moved; the bundle would still carry the wrong JARs. |
| 3 | **One resume run on the final commit** (failed + changed tests, the owner's drill rule), goldens in it. Java: `VarGoldenMatrixTest`, `PackagedVarGoldenTest`, `RiskSideBySideTest`, `TradingLandingRecordTest`, `BiFoundationParityTest`, `SiteWritersTest`, `ProductionProfileTest`, `ViewPipelineTest`, `SettingsTest`, the two `Edition*ServerTest`. Console: the files `c53e00288d` and `2a4d0d4245` changed (`test_edition*.py`, the four edition browser files, home/house, phone, module_parts, sign_links, `test_no_live_ports_guard.py`). Tools: `test_settingsfile.py`. | drill `--lanes` resume in `i8-drill` after it is moved to the final commit | The last lane run is on `ef4a02f82a` (java21 21 failed, browser 26, tools-a 1). Three commits came after it, one of them product code (the Homes default: console routes, lens files, `SettingsController`). Their proof is a targeted run on the uncommitted tree (`fix9out`, 12:52 to 13:30: the eight Java classes and both goldens green) and no kept log at all for the Homes commit's console tests. Without `--fail-at-end` the stage-1 java21 lane stopped at drishti-api, so the server and module suites have no full green lane on this line. |
| 4 | **Owner's word on commit `963a974c1c`** (2026-11-22, "wip: unbuilt. i8 C6: Rachana libraries…"): its message ends with `Co-Authored-By: Claude Sonnet 5.5` and a `Claude-Session:` line. | history of `i8/develop` (and 10+ pushed i8 branches); not on `main` | The no-attribution rule; a rewrite needs a force-push, which is also forbidden. Choices: accept the one commit on `main`, or bring i8 to `main` as a squash (main never receives the commit). All other 411 commits are `ajsinha` with no such line. |
| 5 | **Text that still says the engine answers VaR, and the missing words for `includes`.** (a) `RELEASE_NOTES.md:19` and `CHANGELOG.md:3-4` headline "VaR answered by the Drishti Risk market-risk engine"; (b) `CHANGELOG.md:84` "Every pack is on by default, as in i7n" (eight were off in i7n; the release notes' upgrade note 11 is right); (c) the trading pack's `includes:` and `-name` are only in `KERNEL_AND_MODULES.md:2716`: add a CHANGELOG line, an upgrade note and the `DRISHTI_PACKS` rows of ADMIN_GUIDE / CONFIGURATION; (d) `docs/DEPLOYMENT_AND_QA_GUIDE.md:1535` QA step 11b sets `DRISHTI_VAR_ROUTE=in-tree`, which is now the default: the step must set `engine` (regenerate the PDF); (e) comments: `pom.xml:116`, `packaging/dist/pom.xml:251`, `test_release_from_other_folder.py:111`. | as listed | Check 3. Everything else reads right: CONFIGURATION, `var.yaml`, `module.yaml`, ENGINES_IN_DRISHTI, OPERATIONS, QUICKSTART, IDE guide, `lib/README.md` say in-tree as shipped; USER_GUIDE and ADMIN_GUIDE say Homes opt-in; the three PDFs are not older than their sources. |
| 6 | **Carry-in list.** Add: `deploy/docker/ecs/console.Dockerfile` has no `COPY lib/wheels/` (same cause as row 1; as in i7n); the nine tests that fail under load and pass alone (`flakes.log`: bi_live, bi_reports_cross x2, bi_studio x2, modules_beside_jar G5 and G7 in two runs, page_walk `risk /var MACRO`, render_sign_in); the live-port guard's reach (section 4). Update: snapshots row (re-recorded in i8 on the owner's approval); rows now green in `fix9out` (about_hints, bi, bi_datasets, sign_links, both sweeps, maps except what the resume run shows). | `I8_CARRY_IN.md` | Check 6. |

## 1. Behaviour against i7n

Part 2 covered the range up to `b7e1c22e84`; the 19 commits since were read in full for product code.

| Change | Status |
|---|---|
| `var.route` and `var.consumers.route` default `in-tree` (`VarEnginePath`, `var.yaml`, `module.yaml`) | owner-approved; equals i7n |
| Lens landings the default again; role Homes at `/home` and in the person menu | owner-approved; the nine banking landing files, `trading_routes.py`, `edition_routes.py` and the world landing are byte-identical to i7n (the world template differs by the module's name only); one added menu item |
| Trading pack `includes` its six source packs; `-name` off (`PackLoader.expand`) | owner-approved; `packs: trading` means what it meant in i7n |
| Every pack on by default (eight were off) | owner-approved; upgrade note 11 |
| A broken pack, module or engine JAR never stops the start | owner-approved |
| Official VaR table: two backtest columns added (`cc70025dbc`) | addition; part 2 |
| Kernel API surface: Home types added, 0 lines removed against i7n | addition |
| Lifecycle routes answer 404 for an unknown pack or connector | routes are new in i8 |
| **Not on the list, small, no revert asked:** the bare lake-table address redirects to the lakes list (i7n: the 404 page); the console's health answer is 503 while the server's API is one it cannot speak to | for the owner's eye |

## 2. Goldens and fixtures

- VaR 167,372,692 / ES 210,131,972 are asserted in `VarGoldenMatrixTest:116-117` (unchanged since i7n) and in doctor, the container
  smoke and the guides. Last green: `fix9out/java.log` 12:55 (`VarGoldenMatrixTest` 1/1) and `fix9out/pkg.log` 13:05
  (`PackagedVarGoldenTest` 2/2), with the `1623ffd` JARs, on the tree that became `6b3017eccb`. Not yet on the commit itself: condition 3.
- `BiFoundationParity` sha (`model-market-risk-var.json`, 7 rows): justified. Only the row hash of `nodes` moved, the count (4) and the 22
  other fixture files did not; the cause is the two added columns of the official table. A hash proves no figure: the goldens and side-by-side do.
- `kernel-api-surface.txt`: justified, additions only. `pack-resolution/cases.yaml`: justified, two fixture paths, no rule changed.

## 3. Documents

Condition 5. No stale Home text found; no version other than `2.9.11.i8` where it matters (`.mvn/maven.config` is the one source).

## 4. Safety

- Live-port guard (`live_ports_guard.py`, installed by the console conftest; `DRISHTI_BACKEND_URL` assigned to a dead address; drill unsets
  `DRISHTI_DATA_DIR`): present and tested. No test or tool names a live port on loopback as a target (the hits are fixtures, FORBIDDEN lists and examples).
  Limits, for i9a: it refuses loopback names only (the owner's nodes advertise the LAN address), covers the pytest process only (not the
  browser it drives), and the tools tests have no such guard.
- Secrets: none in the diff (one test constant). Hidden folders: none added. Symbolic links in the tree: one (condition 1).
- Attribution: one commit (condition 4).
- Noted: `fix9out/runbrowser.sh` ran pytest with the interpreter of the owner's stack folder (`drishti-platform/drishti/drishti-console/.venv`); nothing was written there.

## 5. Packaging

- `lib/engines`: conditions 1 and 2. Server Dockerfiles copy `lib/engines`, `config/homes`; console Dockerfiles copy
  `config/profiles/profile-names.json`; `deploy/docker/console.Dockerfile` copies `lib/wheels`, the ECS one does not (condition 6).
- Version `2.9.11.i8`: `.mvn/maven.config`, the release notes, the capacity template. `drishti.engine.version` and
  `drishti.risk.version` are still `0.1.0-SNAPSHOT` (condition 2 for risk).

## 6. Carry-in

Reds left after `fix9out`: the four snapshot files (owner-approved, goldens commit), phone_pages, one maps test, and the carried
tools-b three (net_soak, sample_docs x2) and the console image. All non-core and listed, apart from the additions of condition 6.
The `risk /var MACRO` page walk is a core page that failed under load and passed alone: it must pass in the resume run of condition 3.

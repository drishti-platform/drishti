<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

# The browser and renderer test harness

How the console's browser tests are run so that their time grows with the machine, not with the number of pages: where the time
went, the design that replaced it, the numbers it must hold, how it was validated, and the rules every new browser test follows. The
testing architecture as a whole (the test pyramid, the drill's stages) is in [ARCHITECTURE.md, "Testing architecture"](ARCHITECTURE.md#22-testing-architecture);
the drill's every option is in [BUILD_GUIDE.md section 2.6](../guides/DEVELOPER_GUIDE.md#26-the-drill-toolsdrillsh).

## Contents

1. [The problem](#1-the-problem)
2. [Where the time went](#2-where-the-time-went)
3. [The design](#3-the-design)
4. [Numbers to hold](#4-numbers-to-hold)
5. [Validation](#5-validation)
6. [Rules for browser tests](#6-rules-for-browser-tests)
7. [Measuring a run](#7-measuring-a-run)
8. [Next candidates](#8-next-candidates)
9. [Manual QA](#9-manual-qa)

## 1. The problem

Every page a release adds is drawn by a browser test, often at two widths and in two render modes. When a file's pages are drawn one
after another inside one test, on one pytest worker, the file's time grows linearly with the pages, and the release drill waits for
its slowest file. More workers do not help a file that is one test. The harness therefore has to (a) cut what one page costs,
(b) hand the work to the workers in small pieces, and (c) size the workers to the machine without running it out of memory.

## 2. Where the time went

Measured on the release machine (Ryzen AI 9 HX 370, 12 cores / 24 threads, 61 GB), before the redesign.

**The lane.** The drill's browser lane ran 159 files on 3 pytest-xdist workers with `--dist loadfile` (a worker takes a whole file):
58 min 42 s of wall time for 10,535 s of work. Two files were 2,704 s of it, each a single test on a single worker:

| File | Seconds (sum of its tests) | What it is |
|---|---:|---|
| `test_render_console_browser.py` | 1,686 | about 824 pages: every pack Sutra, server and client render, 2 widths, in one test |
| `test_render_parity_browser.py` | 1,018 | about 800 pages: the same ViewModels, console macros against the client library |
| `test_mr_cube_browser.py` | 519 | 4 tests on one server over a VaR demo lake built for the file |
| `test_embed_elements_browser.py` | 514 | 35 tests on one host, console and server, once per browser engine |
| `test_page_widths_browser.py` | 324 | a sweep of every page at two widths |
| `test_bi_live_browser.py` | 262 | |
| `test_topbar_menus_phone_browser.py` | 238 | |
| `test_funds_browser.py` | 237 | |
| `test_var_currency_browser.py` | 216 | |
| `test_var_explorer_browser.py` | 210 | |

20 files took over 100 s; 129 files took 60 s or less (2,947 s together).

**One console page** (the console render suite's flow: a fresh browser context, the console page, its waits, the read), 56 pages,
seconds per page:

| Phase | Mean |
|---|---:|
| a fresh context and page | 0.049 |
| the page loaded (`load`) | **1.828** |
| the first panel attached | 0.117 |
| the three settle waits (charts, aria-busy, discussion badges) | 0.079 |
| the fixed `wait_for_timeout(400)` | **0.416** |
| two animation frames | 0.033 |
| the read (text, cells, links, tones, charts, accessible tree) | 0.112 |
| closing the context | 0.011 |
| **per page** | **2.645** |

Of the 1.8 s load, 0.9 to 1.7 s was the console building the HTML. Profiling that request showed 80 calls of `yaml.safe_load`: the
console parsed every enabled pack's `pack.yaml`, workspaces and help file on every page whose per-user pack cache was cold, and the
stand-in server (which has no pack list) never let the cache fill. With the parsed packs kept while their files are unchanged
(`core/packs.py`), the same page loads in 0.54 s and the page costs 1.14 s. This is a product fix: a real console paid the same
second of event loop for every user whose ten-second cache had expired.

**One parity page** (the render parity suite's flow: a fresh page, every request answered by a Python route handler, network idle,
two frames and a fixed 150 ms), 32 pages: 1.431 s per page, of which the network-idle wait 0.387 s and the frames with the pause
0.182 s. Network idle is by definition at least 500 ms after the last request.

**The rest of the lane.** A file that starts a real server pays the JVM's start (about 20 to 40 s on an idle machine, minutes on a
loaded one) once per file. Servers piled up during a run (17 server JVMs and 16 GB at once in one drill): every worker kept its
session server for its whole life, and the Java verify ran beside the lane.

## 3. The design

### 3.1 Distribution by test

The browser lane runs with `--dist loadgroup` (`drishti-console/tests/harness_plugin.py`, its hooks imported by `conftest.py`):

- a test marked **`spread`** is a work unit of its own: the workers take such tests one by one;
- every other test is grouped with the rest of its file (`xdist_group` = the file), so a file that starts its own server or keeps state
  between its tests runs on one worker, in order, as before; the plugin also writes the group into the test's node id (the `@group`
  suffix xdist's scheduler reads), where pytest 9.2 reads it (`test_harness_plugin.py`);
- the file groups are queued first (the drill's planner orders the files longest first), the spread tests after them: they are
  seconds each and fill the workers at the end.

Under any other `--dist` (the other lane, the gate, a single run) the marks change nothing.

The two render suites are spread: one test per pack Sutra (both widths, both modes or both renderers in it), per edge case, per
captured view and per theme. The page-width sweep is spread one test per page (`test_page_widths_browser.py`: the page's three widths opened side by
side on the worker's Chromium, against a stand-in console of the file, one per worker); its phone sweep on a real server is a file group
of its own (`test_phone_pages_browser.py`: one server, the pages four at a time in one touch context).

### 3.2 Per-worker fixtures

Each is session-scoped, so under pytest-xdist it is made once per worker, the first time a test asks, kept and closed when the worker
ends (`worker_fixtures.py`, imported by `conftest.py` so every file sees one definition):

| Fixture | What |
|---|---|
| `browsers` | one Chromium for the worker, driven through Playwright's async API on a thread of its own (`browser_harness.Browsers`) |
| `render_site` | the render harness's made-up origin `http://render.test`, served over HTTP on the worker's port (`render_harness.SiteServer`) |
| `render_console` | the render suite's stand-in console (an in-process uvicorn) |
| `pack_views` | every pack Sutra bound on its sample by a real server: once per run for all workers (below) |

**Pack views once per run.** Binding about 200 Sutras needs a real server. The first worker that asks starts one (through the server
pool), binds them, writes the answer to the run's shared folder (the parent of the workers' pytest temporary folders) under a file
lock, and stops the server; every other worker reads the file (`browser_harness.shared_once`).

### 3.3 Pages at once

Inside a test the pages it compares are drawn at the same time (`asyncio.gather` on the worker's browser): the console page and the
library page of a ViewModel, at both widths, are four pages at once. `browser_harness.PAGES_AT_ONCE` (default 4,
`DRISHTI_BROWSER_PAGES_AT_ONCE`) bounds the pages a worker has open. Measured on the 32 parity tests of the edge cases (128 pages,
one worker, a loaded machine): 181.9 s one page at a time, 59.0 s four at a time.

The sync API stays for the other files: the async browser lives on its own thread, so a file that opens `sync_playwright()` on the
main thread is unaffected.

### 3.4 The page-settled signal

`static/js/drishti_settled.js` (loaded by every console page; the per-worker browser also puts it on every page as an init script)
defines `Drishti.settled(options)`, a promise that resolves when the page is ready to be read:

- the document loaded and its fonts in;
- every panel chart and map drawn (an ECharts instance on every `.chart` and `.xchart` that is not `.pnl-empty`, in the page and in any
  open shadow root) and, unless `animations: false`, its animation finished (ECharts' renderer says so);
- nothing `aria-busy` in the view or a render host;
- the Discussion's badges placed when the Discussion is on;
- under automation (`navigator.webdriver`), no fetch of the page's own still unanswered;
- then no change to the page outside the charts for `quiet` ms (default 50), and two frames.

It rejects after `timeout` ms naming what is still pending ("2 chart(s) not drawn", "1 request(s) unanswered"), so a test that waits
says why. It is inert for people: nothing runs until something calls it, and the fetch count exists only under automation. A test that
reads a chart's option and the page's text, never its pixels, passes `animations: false` and does not wait for a chart to finish moving.

On a parity page the signal costs 0.14 s where network idle, two frames and the fixed pause cost 0.57 s.

### 3.5 Contexts reused, reset between tests

`Browsers.page(width)` lends a browser context of that width from a pool and resets it when the test hands it back (every page closed,
local and session storage cleared, cookies cleared, the phone display's *show everything* cookie set again): the next test starts as on
a fresh context, with the HTTP cache warm. A page whose requests Chromium cancelled because the machine's network changed
(`net::ERR_NETWORK_CHANGED`: Docker starting or stopping a container) is loaded once more with the device cookie cleared
(`browser_harness.open_settled`, through `wb_live.should_reload`); any other failure is the page's own.

### 3.6 The render origin over HTTP

The parity suite draws pages on a made-up origin. They were answered by a Python route handler, one round trip through Playwright per
request and no browser cache. `render_harness.SiteServer` serves the same answers over HTTP on the worker's scratch port; the
per-worker browser resolves `render.test` to it and every other name to nothing (`--host-resolver-rules`), so nothing leaves the
machine without an interceptor, static files are cached for the run, and the page records every request it made (one off the origin
fails the test).

### 3.7 The server pool

Every real server a browser test starts through `wb_live._stack` passes through the worker's `StackPool`: it times each start
(`DRISHTI_BROWSER_PROFILE`), keeps at most one idle server, and stops it before any other start, so servers do not pile up on a worker.
A file that asks with `shared=True` leaves its server idle when it ends, and the next file on that worker asking for the same settings
(environment, sign-in, heap) gets it without a start. The `*_stack` modules (BI, news, Drishti*net, artifacts) start their own fixed
stacks on the worker's ports, one file at a time.

### 3.32 Lane servers: one server per lane

A lane's workers share ONE real server and ONE console per set-up (`tools/lane_servers.py`, `wb_live.lane_stack`), instead of a server,
a console and a data folder per worker (4-6 GB each, which ran a 61 GB machine out of memory at 10 workers). Users share a server in
production too, so the lane also tests that one person's session never leaks into another's.

- **Who shares.** One common server per lane, started from the lane profile (`tools/lane_profile.py`, docs/plans/TEST_SERVERS_REPLAN.md):
  `wb_live.lane_stack(tmp, profile="auth")` (the browser lane's; `open`, `in-tree`, `var-all` beside it) takes a profile name and nothing else (settings, a heap or a folder of a file's own are
  refused). `live_console`, every `_stack(tmp, {})`, every `shared=True` stack whose settings are the profile's own (the VaR readers) and
  `bi_report_stack.ReportStack` (the BI report files, their own content added under their own names) land on it. A file whose console reads
  this process's environment (the designer's switch) asks `own_console=True`: a console of its own in front of the lane's server. A file
  that starts a server of its own is listed with its reason in `own-browser-servers.txt` (guard: `test_own_servers.py`, a ceiling that only
  goes down).
- **How.** The first process that asks starts the server and the console (a process of its own, `lane_console.py`), each in a session of
  its own, under a file lock in the lane's folder, seeds the cast (the BI people and one desk user a worker) and writes `state.json` (pids,
  URLs, folder); every other worker attaches (a file named after its pid under `attached/`). Heap: `DRILL_TEST_SERVER_HEAP` (default 8g).
- **Sign-in on, one desk user a worker.** The server runs with sign-in on; each worker signs in once as its own user `t-<lane>-<n>` (an administrator):
  every browser context starts with that session (`wb_live.worker_cookies`, added by conftest and `browser_harness`), and its urllib calls
  to the lane's console and server carry the session and a token. A page that opens the sign-in form drops the worker's session first.
  Each worker's designs count against its own user's limits; every item a test makes is named with `browser_harness.unique(request, name)`.
- **No orphans.** A watchdog per server (`lane_servers.py watch`) stops the server and the console once no attached process is alive and
  the lane's holder (`DRISHTI_LANE_HOLDER_PID`, the drill's lane shell) is gone; a worker killed outright is pruned by its pid. The last
  worker out stops them at once; the drill stops every lane server at the lane's end (`lane_servers.py stop <dir>`).
- **The shipped-config window (the pristine phase).** S1 shows what a customer sees only until a test saves something on it, so the window is ordering, not a second server and not a product hook: the gate warms S1 (nothing saved), `E-pristine` (`-m pristine`: the walk and the snapshots) runs first, and every other S1 client (E-console, E-java, P-console, P-java, X-console) is `after=("E-pristine",)` in `drill_parts.py` (a test guards it); the own-slot parts use servers of their own. A pristine test that differs only because of state a test saved is a part-order bug, never a golden to re-record.
- **Item 24, no server outlives its run.** The process that attaches lets go at exit, at pytest's session end (the harness plugin) and on SIGTERM, SIGINT or SIGHUP; the watchdog is given the server's pids and stops them when the registry folder is deleted (it had returned and left them running); the drill monitor (`drill_monitor.py guard`, every 30 s) stops, by process group, a `work-N` server whose folder is deleted and a watchdog whose registry is gone.
- **The serial group.** A test that changes server-wide state on the lane's server (module or mnemonic switches, admin settings, users and
  roles, lake data others read, the signed-out user's page customizations, edition, connectors) is marked `serial`. The drill runs the lane
  with `-m "not serial"` on its workers, then `-n 0 -m serial` on the same server (`DRISHTI_LANE_DIR` is the lane's folder for both runs);
  each restores what it changed. Today: `test_designer_browser.py`, `test_refresh_browser.py`.
- **Own servers, on purpose.** A set-up no other file shares keeps its own server through the worker's pool (section 3.7): another
  environment (packs, offline, a lake of its own, sign-in with the cast of users a file makes), a `work` folder of its own, the `*_stack`
  modules (BI, news, Drishti*net cluster, embed, artifacts), the release from another folder (3.29), the upgrade counts. These are the
  next to fold in: each one that can take the default set-up moves to the lane server.
- **The read-only guard** (3.23) needs a server no one else writes to: it runs only with `DRISHTI_LANE_SERVERS=0` (every caller its own
  server, as before).
- **The drill's registry** (TEST_SERVERS_REPLAN revision 3: lanes share servers and lakes, as in production). `DRISHTI_SERVERS_DIR`
  (exported once by drill.sh, holder its pid) is the one registry of every lane, pytest and Java alike; else `DRISHTI_LANE_DIR`, else the
  run's own folder. A profile's server is keyed by the profile, the exec jar's digest and the lake's hash (`lane_servers.profile_key`).
  A server a test must have to itself takes one of two slots first (`lane_servers.slot("own", 2)`; Java: `PackagedServer.ownSlot`),
  POSIX record locks on `<registry>/slots/own-<i>.lock` that Python's `lockf` and Java's `FileChannel.lock` both honour.
- **Java test JVMs share them too** (TEST_SERVERS_REPLAN (c)). `PackagedServer.shared(Profile)` in testing/drishti-modules-it asks
  `lane_servers.py ensure --key <profile> --attach-pid <jvm> --attach-pid <maven> --cmd-file <json>`: under the registry's lock it starts
  the server from the command file (the exec jar, the whole environment, what its work folder links and copies, its health paths)
  unless a live, healthy one runs, attaches the fork and the Maven run that forked it, and prints the state. Surefire keeps a JVM per
  class (`reuseForks=false`); the server outlives a fork, never the run, and the watchdog reaps it after a killed fork. Two Java
  profiles: `open` (sign-in off, the release default routes) and `in-tree` (all four routes in-tree). Every Java server, the profiles'
  and the own ones, reads the ONE shared lake (`var_stack.shared_cache_folder()`); official results go to the server's own folder, the
  lake is never written; only the speed checks copy a lake of the committed dates to load more into it. A handle over the shared lake
  speaks the committed data's dates (2026-09-28 to 2026-09-30; the lake holds them moved to end on 2026-11-06). A class with its own
  server is listed with a reason of a fixed vocabulary in `testing/drishti-it/src/test/resources/own-test-servers.txt`
  (`OwnTestServersTest`, a ceiling that only goes down).
- `-vv` on the drill's browser lane: a run killed half way still names every test it started.
- **The timing tests run alone.** A Java test that measures time or counts the JVM's threads is tagged `timing`: the parent pom leaves it
  out of the parallel forks and runs it in `timing-budget-tests` (one JVM, after the module's other tests) in the modules that set
  `drishti.timing.skip=false` (drishti-api, drishti-engine). The drill's Java lanes pass `-Ddrishti.timing.skip=true`, and the Java 21 lane
  runs `test-compile surefire:test@timing-budget-tests` once every other lane of the drill has finished: a budget on a loaded machine
  measures the load.

### 3.8 Ports

`scratch_ports.worker_port(base)` gives each worker a block of its own: the base plus 1,250 per worker. Every base lies in one window
(17750 to 18999), so no two workers' ports can meet whatever the bases; the last block ends below Linux's ephemeral ports (32768),
which allows 12 workers (`scratch_ports.MAX_WORKERS`). `tests/test_scratch_ports.py` checks every base is in the window, used by one
file, and written with the offset.

**A port block per part.** The drill runs several pytest sessions at once (its parts: the drill design of 2026-12-01 08:46), each with its own
`gw0`, `gw1`, ...: `DRILL_PORT_BLOCK` (set by the drill per part) is the session's first block, so a part of 4 workers from block 0 and one
of 3 from block 4 never meet. The parts running at once share the 12 blocks; a worker past the last is refused, never given a port in the
ephemeral range (`test_two_parts_at_once_take_disjoint_blocks`).

### 3.9 Worker sizing

`tools/drillkit/drill_plan.py workers`: the memory available (`MemAvailable`) less what runs beside the lane (in the drill: the Java
verify's 20 GB and 4 GB to spare; the other lane is not reserved, it ends in about five minutes, before the browser workers peak, and
the memory floor `DRILL_MIN_FREE_GB` holds a test back while memory is short), divided by one browser worker's budget (3 GB: its Chromium,
its stand-in console, its session server's JVM and the JVM of the file it runs; section 3.18), at most the CPU threads less two and at most 12 (the
ports), at least 1. `DRILL_BROWSER_WORKERS` overrides it.

### 3.10 The drill's browser parts

`tools/drill.sh` runs each browser part (E-pristine, E, P, V, O, X: section 3.36) with `--dist loadgroup --no-loadscope-reorder` on the
part's workers; one monitor samples the whole drill every 5 s into `<data>/drill/monitor-drill.csv` (memory, load1 and CPU per kind of
process; `tools/drillkit/drill_monitor.py guard`) and the drill prints its peaks; after each part every file over the per-file budget
(section 4) is flagged in `<data>/drill/budget-<part>.txt` and in the drill's summary (`drill_plan.py budget`). A file listed in
`tools/drill-budgets.txt` is reported with its reason; a spread file has no file budget. Failed tests run once more, file by file, two files at
a time (`DRILL_BROWSER_RERUNS`).

### 3.10a The drill's journal and `--resume`

Every test of the drill's parts leaves a trace as it finishes (its `lane` field is the part: section 3.36): one line of `<data>/drill/journal.jsonl`
`{lane, id, outcome, seconds, commit, key, module}` (`tools/drillkit/drill_journal.py`). Pytest tests (browser, other, tools-a, tools-b,
anywhere) are written by the `drill_timings` plugin at each test's teardown, by the one controller process, with one O_APPEND write per line;
a test killed half way leaves nothing. Java classes are written from Surefire's `TEST-*.xml` as each class finishes (a watcher in the lane's
copy, one last scan after Maven ends). `key` is a hash of the test's own files: for pytest its file and the `conftest.py` files above it; for
Java its source file and its module's `pom.xml`, so a changed test never counts as done. `tools/drill.sh --resume` reads the journal of the
same commit (other commits' lines are dropped at the start): a pytest test that passed with the same key is deselected (a list written before
the lane starts, so every xdist worker collects the same tests); a Java class whose every method passed is left out of Surefire
(`-Dsurefire.excludesFile`, or out of the lane's `-Dtest` list); a failed or missing test, and a class killed before its report, runs again. The
gate always runs. The summary prints per lane what passed, failed and was resumed.

### 3.11 Quick file checks

A check that only reads the repository's files (a guard, a lint, a registry or a generated document that must be current) needs no
server, console or browser, and takes seconds. It is marked **`static`** (`pytestmark = pytest.mark.static` for a whole file,
`@pytest.mark.static` for one test; the marker is registered in the root `pytest.ini`) and runs in the drill's **gate**, beside the
static scripts and the Java build, so a mistake it finds stops the drill in the first minutes instead of failing a lane an hour later.
A guard that sat in the browser lane because its text names Chromium (the Java launch guard) failed one drill that late.
The copy-paste ratchet (`tools/test_duplicates.py`, seconds) is one of these: duplicated lines per language may only fall below `tools/cpd/baseline.txt`.

- `tools/drillkit/drill_plan.py static` lists the console test files with a static test; `--kind tools` the tools test files marked
  static as a whole. Finding none fails the gate (a mark misspelt or a folder moved is never a silent pass).
- The gate's `gate-checks` job runs the console ones in one pytest session, `-m static`, on four workers (`console-checks.txt`),
  and each tools file in a process of its own (`checks-<file>.txt`).
- The console lanes run `-m "not static"`, and a console file whose tests are all static is in neither lane; the tools' lanes leave
  the static tools files out. A file with both kinds (the branding guard: its scans are static, its rebranded console is not) has its
  static tests in the gate and the rest in its lane.

What is marked today: in the console, `test_java_launch_guard.py`, `test_browser_rules.py`, `test_scratch_ports.py`,
`test_assets_policy.py`, `test_contrast.py`, `test_command_catalog.py`, `test_console_does_not_aggregate.py`,
`test_no_shared_user_state.py`, `test_engine_help_pages.py`, `test_settings_catalogue.py`, and the file scans of `test_asset_names.py`,
`test_branding_guard.py`, `test_under_construction.py` and `test_bi_no_browser_compute.py`; in the tools, `test_readmes.py`,
`test_pack_guides.py`, `test_run_configs.py`, `test_launchers.py` (the launchers are what their table generates, guards LG1 to LG11), `test_exports_offer_jsonl.py` and `test_knowledge_pages.py`. The docs checks
(`test_docs_*.py`, `test_help*.py`, `test_tools_guide.py`) were already in the gate's docs job, and the licence headers and the
generated documents in its static job.

### 3.12 The shared test lake

Every console and browser test reads **one** lake (owner 2026-11-15): the full demo lake of the saved test data, every dataset, ending
`var_stack.SHARED_AS_OF` (2026-11-06, fixed so the visual snapshots and the walk's pages are the same every day), with the committed
exposure run. It is the cached demo lake of section 3.15, built once per hash of the test data, generators and loaders by the parallel Java
loader and reused across runs and drills; a run looks it up once (`browser_harness.shared_once`) and every file asks it through
`var_stack.shared_lake(tmp_path_factory, needs=...)` (`needs`: a table it reads, checked) or `var_stack.shared_folder` (the lake and the
connector files the build wrote beside it). It is read only: no test builds a lake of its own, asks for a subset (`--only`), copies it or
names the Python writer. A server over it writes to its own folders (`var_stack.own_folders`: the VaR hot folder and the official VaR and
exposure roots). A server over it runs with its "today" at the lake's last date (`var_stack.SHARED_TODAY`: `DRISHTI_BUSINESS_TODAY`, the
setting `drishti.business-date.today`), so a live read is for a date the lake holds on any day the tests run: with the clock's today a
snapshot read looks back at most its connector's `lookback-days` (10) for the newest date, and from the eleventh day every live read found
nothing. `var_server` sets it; a file that starts its own server over the lake (`shared_connectors`) passes it too, and
`tests/test_lake_builds_cached.py` fails a file that does not. A server over it that names its heap asks for at least `var_stack.VAR_HEAP` (1536 MB, `var_server`'s default): the lake
holds every trade set, and at 768 MB a server ran out of heap at start and its pages never loaded. `tests/test_lake_builds_cached.py` (a
quick file check) fails on any test that does otherwise and is not parked.

**Tests that write to a lake.** A test that has to write to a lake (a build, an append, maintenance, a lake of its own, a trade-grain
variant) runs, and writes only under its own `tmp_path` / `mktemp` folder or the lake cache's own folder, never into the shared lake
(`trade_grain_stack.py` builds the trade-grain copy once per source hash in the cache). These files are listed in
`ALLOWED` of `tests/test_lake_builds_cached.py`, which fails on any other test that builds, copies or subsets a lake. Nothing is parked or skipped for it.

### 3.13 A component on a page of its own

A console component that needs no data (the resize handles, drishti-core's `static/elements/drishti-core/src/drishti_resize.js`) is tested on a page of its own markup, with
no server: `browsers.page(width, height, route=...)` answers `http://render.test/<page>.html` with the test's HTML and a strict
`Content-Security-Policy` header (`script-src 'self'; style-src 'self'`), and `/static/...` from the console's files. The test waits on
the component's own condition (`wait_for_function`) and `Drishti.settled()`, and checks `window.__csp` is empty: nothing inline. Each
behaviour is one `spread` test of a second or two (`tests/test_resize_browser.py`); the screens that use the component keep one test
each in their own files for the real markup.

### 3.14 The CSS visual check

A change to the console's CSS that must not change the look (tokens in place of literals, folded rules) is proved by pictures:
`tools/dev/css_visual_check.py run --before <base checkout> --after . --out data/tmp/cssvis/out` takes ten screens (landing, the VaR
explorer, Pivot, a BI report, Build home, Admin, Help, and landing, VaR and Help at phone width) in every theme of `drishti_tokens.css`
from both checkouts against one scratch server (so both read the same data: a VaR lake built once under `data/tmp/cssvis/`), and
compares them pixel by pixel (a per-channel difference of 2 on at most 0.05% of the pixels counts as anti-aliasing). It prints a
screen × theme table, writes a diff image for each picture that differs and exits 1 when one does. The theme is set as the app sets
it (`localStorage 'drishti.theme'`), the pictures wait on `Drishti.settled()`, and parts that change on their own (the clock, the
paint timings) are masked.

### 3.15 The cached demo lake

`tools/drillkit/lake_cache.py` builds a demo lake once per hash of what makes it: the committed test data, its generators, the lake code and the pack
definitions (the working tree's edits included). The lake is under `<cache>/<hash>/`, where `<cache>` is `DRISHTI_LAKE_CACHE`, else
`<data>/tmp/lake-cache` (a drill keeps the newest three hashes). Set `DRISHTI_LAKE_CACHE` to one absolute folder for every checkout, worktree
and drill on a machine, so the shared test lake (section 3.12) is built and kept once; a fresh clone without it uses its own `data/tmp/lake-cache`. Every test stack and check reuses it across runs; a build runs under a lock held across
processes, so workers wait for it rather than repeat it. The build is `lake demo`'s default writer, the parallel Java loader of the exec jar. The hash covers what
shapes the lake: the committed data and generators, the lake code, the loader host's source (`lake/drishti-lake-host/src/main`), the pinned Lake version and
wheel digest, and the build options in the lake's name (exposure set, last date); never the bytes of a built jar, so rebuilding one commit finds the same lake. A
build's own output, with the time of every table group, is kept as `BUILD.log` in the lake's folder, beside `delta/`.

The browser tests read one of these, the shared test lake (section 3.12).

**The gate's lake step.** `tools/drill.sh` builds or finds the ONE shared lake (`lake_cache.py shared`: every dataset, ending 2026-11-06, `--exposure
committed`; the lake of `var_stack.shared_cache_folder()`, which the page walk of `container_smoke.py` now reads too, not a subset of its own) alone, after the
gate's build and before any lane. The build's CPU budget is `DRISHTI_LAKE_BUILD_THREADS` (a drill sets it from `DRILL_LAKE_THREADS`, default every CPU; unset
outside a drill the build uses the machine's CPU count): `lake demo` runs `budget / 2` build processes (at most six), each with ONE loader JVM that loads every table it takes (`DrishtiLakeCli serve`: a job a line, a table a job; never a JVM a table), and `budget / jobs` writers each; the groups are taken largest first. Then the
drill sets `DRISHTI_LAKE_NO_BUILD=1`: a lane never builds a lake, `lake_cache.demo_lake` raises when its lake is not built, and a console lane
checks (`lake_cache.py check`) at its start and fails loudly when the shared lake is missing.

The Java resolver's answers that the tools read (`tools/resolved.py`) are cached by their inputs under `<data>/tmp/resolved`, or under
`DRISHTI_RESOLVED_CACHE` when it is set. The console tests' and the tools tests' `conftest.py` set it to the test run's own temporary folder
(removed at its end), and `tools/drill.sh` exports it as its own `<drill tmp>/resolved` for every tool, test and lane it starts (the
gate's `--check` generators too), so neither a test run nor a drill writes under the repository's `data/`, which the drill checks is
left unchanged.
`python3 tools/drillkit/lake_cache.py build --only market-risk --as-of 2026-09-30` builds or finds one and prints its path.

### 3.16 Affected tests

For a builder's iterations: `tools/drill.sh --affected [--base REF] [--dry-run]` (`tools/drillkit/affected.py`, default base `origin/develop`, working-tree
edits included) runs only what the diff can reach: Java from the poms' module graph (the changed module and every module that depends on it; a change only
under `src/test` stays in its module), the console and tools by `tools/drillkit/affected-map.txt` and the test files' own text. It is conservative: shared
infrastructure (the build, the harness, `drishti-common`, `drishti-api`) selects everything, and a file it cannot place selects more, never less. It waits
for 20 GB free before it starts. It does not replace the gate before a merge or the release's full drill.

### 3.17 The VaR proof

`VarGoldenMatrixTest` (`drishti-banking`, a few seconds) is the VaR proof of a patch: the three demo dates, the 509 and 250 windows, USD and EUR, every node of every
hierarchy and all 28 system baskets, against `var/golden-matrix.json.gz`. VaR, ES, component VaR and limit use agree to 1e-6; trees, members, limits and worst
scenarios exactly. A change that means to move the numbers records the file
again (the class's comment gives the command) and says why in the commit.

That test runs banking on the flat test class path (a test convenience, not a product mode: the product always loads a module into its own child context with its own class loader). **`PackagedVarGoldenTest`** (`testing/drishti-modules-it`, guard G14) asks the same golden
file of a **server on the module path**: the exec jar, the built `.dmod` packages beside it, a lake of the same committed test data built by the one loader. For every case of
the matrix (three dates, the 509 and 250 windows, USD and EUR) it reads, over HTTP, the headline of every node of the three hierarchies and of the 28 system baskets and compares
members, VaR, ES (the API rounds to whole currency units: the golden's figure rounded the same way, within one unit because the server sums in its own order), limit and limit use. It catches what the flat test cannot: loader order,
a second copy of a maths library, a missing `ServiceLoader` provider. Worst scenarios and component VaR stay with the flat test. The full API comparison over the release's
demo lake still runs for releases only (3.21).

### 3.30 The module tests (`testing/drishti-modules-it`)

**The child-context guards.** A module's Spring context is a child of the kernel's, one per module, and there is no other way to run one.
Three tests hold that: guard G11 (`ModuleControllerPathsGuardTest` in `testing/drishti-it`) fails a module controller whose path is outside
`/api/v1/<prefix>` (or the `api.paths` the module declares) or whose `@ModuleApi` names another prefix; guard G12 holds the context's
life: `ModuleBridgeTest` (`kernel/drishti-server`: a module's objects of a kernel extension type reach the kernel's lists only through the
bridge, once each, never the kernel's own beans) and `ModuleChildContextGuardTest` (`kernel/drishti-module-runtime`: two modules with the
same bean name stay apart, no module bean reaches the kernel's context, an unload closes the child context and frees it and its class
loader, checked with `LeakCheck`).

The kernel's projects test the kernel, on fixtures: their surefire runs set `drishti.modules.home=none`, and guard G2 (`KernelNamesNoModuleTest`) fails when a pom outside `modules/`,
`packaging/dist`, `docs/` and this project names a module's artefact, or a test under `kernel/` opens the repository's `modules/` folder. What needs the real modules lives in
`testing/drishti-modules-it` (about 50 test classes: the pack tests, the equivalence tests of the shipped Sutras, the module host and distribution tests, the console's recorded
answers, the source-system modules, G14). It runs on **packages**, never on module sources: `generate-test-resources` copies `packaging/dist/target/dmod` (all twelve
packages and their `first-party.yaml`) into `target/modules-home`; its tests' servers name that folder as `drishti.modules.home`. No test of it serves the repository's module sources: a test that needs them hides a product gap (a file the packer leaves out, a reader that finds only a source folder), which is fixed in the product; `OnPackagesOnlyTest` fails when a test source points a server at `modules/`, turns `drishti.modules.sources` or the development switch on, and `ModulePackTest` (and the packer itself) when a `content.yaml` leaves out what a pack serves (samples, Sutras, config, contracts, `pack.yaml`). The modules' classes are not on its class path: the architecture rules over them
(`ModuleArchitectureRulesTest`) read the jars `packaging/dist` leaves in `target/module-jars` as files. The project depends, for build order only, on `drishti-modules` and `drishti-app`
(the exec jar G14 starts), so it is built after them; the Java lanes (`clean verify` of the whole reactor) run it, and `tools/drill.sh --affected` selects it for any change under
`modules/` (a module's Java and its packs, console part or Python alike: the packages are packed again). Its tests helpers come from `drishti-server`'s test jar; the helpers' resources are
found under `lake.module.root`, which this project points at `drishti-server`.

Run it by hand: `./mvnw package -pl testing/drishti-modules-it -am -Dtest=... -Dsurefire.failIfNoSpecifiedTests=false` (the build packs the modules first).

### 3.31 Another browser engine: WebKit and Firefox

`DRISHTI_BROWSER=webkit` (or `firefox`) makes every console browser test drive that engine: `tests/browser_engine.py` (installed by
`conftest.py`) makes `Playwright.chromium`, sync and async, answer the chosen engine, so the eighty files that launch `p.chromium` and
the per-worker harness change nothing; Chromium's `--host-resolver-rules` is passed to Chromium only. A test that is Chromium's by nature
(DevTools protocol, the made-up `render.test` origin) fails on the other engines and is reported as such.

WebKit on a Linux host without its system libraries and without root: `tools/browser/webkit_env.py` downloads the missing packages
(`libavif16`, `libbacktrace0`, `libevent-2.1-7t64`, `libmanette-0.2-0` and what they need that the host lacks) with `apt-get download`,
unpacks them under `DRISHTI_WEBKIT_LIBS` (default `~/.cache/drishti-lanes/webkit-libs`), and gives the browser `LD_PRELOAD` of those files and
`PLAYWRIGHT_SKIP_VALIDATE_HOST_REQUIREMENTS=1`. `python tools/browser/webkit_env.py --check` says whether WebKit can start. The Playwright
version must match the installed browser build (`playwright install webkit`).

### 3.18 The memory budget and the Java 25 lane

The browser lane's workers are sized for 3 GB each; below the memory floor (`DRILL_MIN_FREE_GB`, default 6) a test waits to start, up to five minutes, so the workers
ease off at the Java lane's peak. The Java 25 lane compiles the whole tree and runs only the tests of the code a JDK version can change (`tools/drill-java25.txt`:
native maths and memory access, codecs, the store libraries); it starts once 20 GB are free. Java 21, what production runs, still runs every test.

### 3.19 The page walk

`drishti-console/tests/test_page_walk_browser.py` (helpers in `page_walk.py`) runs in every drill's browser lane, in the **pristine phase**
(marked `pristine`, with the visual snapshots: the drill runs `-m pristine` first, before any other test has saved anything on the server).
On the lane's common server S1 (`tools/lane_profile.py` `auth`: the ONE shared lake with its connectors and its own lakes, every pack of the
default distribution, the Markets lens beside the four default ones, the data inbox on), signed in as the worker's desk user (an
administrator), it opens:

- every page of `config/sitemap.yaml`: each menu item (an item with only a command opens `/go?q=<command> <GO>`), the in-context pages, Help's
  sections and a few pages with a demo id (`/var?scope=BANK`, a desk), in four shards (`SHARDS`, every fourth page each), one `spread` test
  each, so four workers walk side by side (one walk took 714 s on one worker);
- every link the top bar draws, in the full product and inside each lens, that the first walk did not open, and each lens's own home.

A page fails on a 4xx or 5xx answer, a server error page (an alert naming a `DRS-5xxx` code or a server error), a browser console error
(a Content Security Policy refusal names the script and line), an uncaught exception, a failed request (a file answering 4xx or 5xx, an
`/api/` call answering 5xx; an `/api/` 4xx is the page's own answer, such as no data for the date), an empty main area, or taking longer
than the budget to open and settle (`DRISHTI_PAGEWALK_BUDGET`, default 10 seconds, the tests' page-load budget; a page over it is opened once more and fails when slow
twice; pages slow only on their first open are printed). A page of an engine switched off on this server (404, "is not running on this
server") is gone by design and only counted. One failure lists every faulty page and every slow one, slowest first. `page_walk.py` keeps
two short lists, each entry with its reason: `KNOWN_FAULTS` (reported, not failed, until fixed) and `SLOW_ALLOWED`. The walk's stack runs
the data inbox, so Admin → Data loads → Inbox and Upload are opened too.

The layout checks open the key pages (Home, the VaR explorer, Why it moved, the market-risk cube, the Pivot, the BI designer, Forms, Admin →
Engines, Connectors, Data loads and Upload, Help) at 1366 and 1920 px, dark (`terminal`) and light, and measure them: no sideways scroll, no two
controls on top of each other, each `<label for>` beside its control, no fieldset taller than what it holds, the main content over 60% of
the width; a drishti-inputs Form on the page is measured as `form_layout.py` measures one (each label on its control, no box taller than it holds).

Run it alone:

Run these from the Drishti folder (the repository root, or the install folder of a release).

```bash
python3 -m pytest -q drishti-console/tests/test_page_walk_browser.py      # on the lane's common server (started by the first test that asks)
DRISHTI_PAGEWALK_BASE=http://<host>:<console port> python3 -m pytest -q drishti-console/tests/test_page_walk_browser.py   # a running console
```

### 3.20 The visual snapshots

`drishti-console/tests/snapshot_pages.py` lists the key pages (`KEY_SNAPSHOTS`: Home and each lens's Home, the World page, the VaR explorer
for the bank, a desk and a basket, Why it moved, the market-risk cube, the Pivot, a BI report, FRTB-SA, SIMM, exposure, Forms, Trades,
Curves, FUND, USEQ, Connectors, Data loads, Upload, Data bindings, Cluster → Modules, Modules, Deploy, White label, Help, the Elements
gallery and its Playground) in six groups (`GROUPS`: home, world, var, pages, data, admin; each file under 300 s), each captured by a file
of its own (`test_snapshots_<group>_browser.py`, marked `pristine`) at 1366 and 1920 px, dark and light, on the lane's common server, and
compared with its golden image in `drishti-console/tests/snapshots/<page>/<width>-<theme>.png` (helpers in `snapshots.py`). The six files
run side by side on the lane's workers; the one file they replace took 19 minutes on one worker. `test_snapshot_groups.py` (a quick
file check) holds the split honest: every key page in exactly one group, every group its own file, every golden a key page's.

- **Captured when drawn.** A page is captured once it says it has drawn: its settled signal (`Drishti.settled`: every chart drawn and its
  animation done, every grid drawn, no request of the page's own unanswered, the page quiet for 300 ms; section 3.4) and the page's own
  ready mark where it has one (the VaR page's `data-painted`, Why it moved's `data-state`); a second capture right after must agree. Only
  a page that never settles, or whose two captures differ, falls back to captures a second apart until two agree; each file prints how
  many pages went each way. drishti-grid marks its scroller `data-dg-drawing` from a change until the frame that draws it, so a grid
  half filled is never read.
- **Deterministic.** The walk's lake ends on a fixed business date (`SNAPSHOT_DATE`), so figures and dates never move; its server has opened
  nothing before (no recent pages, no workspaces); animations and transitions are off, the caret hidden, fonts (vendored) loaded, the scroll at
  the top; the business date is picked (`/asof`), pages that draw late are waited on (`wait`, their own drawn state; never network idle, which a page's open live channel never reaches), and the captures start once every connector of the server is past its start (none starting or retrying, the list unchanged on three asks: `test_page_walk_browser._connectors_settled`); the live clock, the date box, Home's fact of the day, the VaR timings and data versions (a hash of the lake build), a search's time taken, the inbox's facts and anything marked `data-snapshot-mask` are covered, timings replaced by a dot, the checkout's folder, the test's scratch folders and the real day's date and time (local or UTC) by fixed words (`snapshots.MASK`, `snapshots.QUIET`, and per page `mask` in `KEY_SNAPSHOTS`).
- **Small goldens.** Each golden is the viewport at half size in at most 128 colours (PNG): a quarter of the pixels and a palette keep the
  whole set (128 images: 32 pages; Admin → Engines is left out because its native-maths notice depends on a timed probe) at about 4 MB, while a moved panel, a lost border, a wrong theme colour or a missing chart still shows. A full-size capture
  would be about ten times that; a perceptual hash alone would not draw what changed. The capture is mapped onto the golden's own palette,
  so an unchanged page compares to zero changed pixels.
- **One platform.** The goldens are drawn by Chromium on Linux, the release machine; fonts render differently on Windows and macOS, so
  the test skips there.
- **Per-page tolerance.** A pixel changed when a channel is off by more than 40 of 255; a page changed when more than 0.2% of its pixels did
  (`tolerance` per page in `KEY_SNAPSHOTS`). On a change the capture and a diff image (golden | capture | changed pixels in red) are
  written to `DRISHTI_SNAPSHOT_DIFFS` (default the test's temporary folder; the drill: `<data>/drill/snapshot-diffs/`, the re-run's in
  `snapshot-diffs/rerun/`, and the next drill keeps both in `<data>/drill/runs/<when>/`, so a difference is never lost to the clean-up).
- **The VaR desk page** once differed by 0.21-0.23% in the drill only. The kept difference image showed the cause: the histogram's legend
  was written by two answers racing (the headline's words, "VaR 99% (3rd worst)", and the P&L path's figures, "VaR 74.63m"), so a busy
  machine changed which came last; the path's figures now always win (`drishti_var-explorer.js`), and the data versions are quieted.
  The page is back to the default tolerance.
- **The drill** lists every changed page from `<data>/drill/snapshots.jsonl` and the goldens refreshed in the commit under test. A changed
  page fails the drill unless its golden was refreshed in the same commit; the drill never refreshes them (`--update-snapshots` fails under it).

Refresh the goldens deliberately, look at them, and commit them with the change that meant them:

```bash
python3 -m pytest -q drishti-console/tests/test_snapshots_var_browser.py --update-snapshots   # one group
python3 -m pytest -q drishti-console/tests/test_snapshots_*_browser.py     # compare, every group
DRISHTI_SNAPSHOT_ONLY=why-it-moved,var-desk python3 -m pytest -q drishti-console/tests/test_snapshots_var_browser.py --update-snapshots   # some pages
```

### 3.21 The container smoke test

The drill's containers lane (`tools/drill.sh containers`, `tools/drillkit/container_smoke.py run`) proves the images as shipped: it builds the
server and console images from `deploy/docker/` (the gate's jar inside), boots the server over the page walk's cached lake (read-only
mount, capped at 3 GB so the image's `MaxRAMPercentage` applies) and the console in front of it, and checks the server's health (liveness
and readiness UP), **the VaR golden through the server's API** (`/api/v1/risk/var/scope`, BANK and DESK:DESK-RATES, VaR and ES to the cent
at the walk's fixed business date, against `tools/drillkit/container_smoke.json`), and four console pages through Chromium (Home, the VaR
page until it marks itself painted, Help, Admin → Engines: each answers 200, settles and raises no page error). Both build and run use the
host's network: no bridge and no virtual interface comes or goes, so the browser lane beside it never sees the network change (rule 8),
and the lane no longer waits for the browser lane. About a minute with the images' layers cached (the console's Pyodide layer is fetched
again only when its fetch script or the vendored libraries change).

**How it keeps coverage.** What only containers can show (an image that does not build, a server or console that cannot start in its
image, a wrong entry point, a missing file in the build context, a JRE module the code needs) fails the smoke test, which runs in every full
drill and in every fix drill that touches the console, Java, `deploy/docker/` or the shared folders. Its first run found three such faults the
old lane could not see: the console image still fetched the removed DuckDB-Wasm, the console could not write its data folder, and the
server's JRE has no `jdk.random` (its retry jitter now comes from `ThreadLocalRandom`). The full in-container suite (every Testcontainers
test: the JDBC, MongoDB, Redis, Cassandra, Aerospike, Kafka, RabbitMQ, ActiveMQ, Iceberg, S3 and identity stores against real brokers)
still runs, after the browser lane with its copy built while it runs, whenever the diff since the last release (`origin/main`) touches
what it proves: the Dockerfiles or the build context, a pom (the JDK version, a native library, an image version), the Maven wrapper,
the native maths (`compute/drishti-compute`'s `linalg`), `.java-version`, the image's entry point, or any module with container tests (`container_smoke.py full-needed` prints why;
`DRILL_CONTAINERS=full` forces it, `smoke` skips it). `tools/drillkit/test_drill_lanes.py` checks that choice.

```bash
python3 tools/drillkit/container_smoke.py run          # build, boot, check (about a minute when cached)
python3 tools/drillkit/container_smoke.py record       # the VaR golden again, after a change that moves the demo figures on purpose
python3 tools/drillkit/container_smoke.py full-needed --base origin/main          # would the full in-container suite run, and why
```

### 3.22 Fix drills

`tools/drill.sh --fix` is the drill after a failed one. Every part (section 3.36) that passes records the commit it passed at in
`<data>/drill/lanes-state.json`, keyed by part; a console part that fails records the files that failed (a part stopped by another's failure,
or refused at its start, records nothing). A part is reached through its from-lane (`drill_parts.py`: E-console's is `browser`, N-java's
`java-core`), so the lane rules below hold for parts unchanged. A fix drill runs the gate, then (`tools/drillkit/drill_lanes.py fix --parts`):

- every part that has not passed at an ancestor of HEAD (a pass on another branch does not count);
- every part whose from-lane a path changed since its last pass can reach (`LANE_RULES`): the drill itself, `config/`, the test data, the shared
  libraries and the console's own code reach every lane (Java and tools tests read the console's files); Java, poms and resources reach
  every lane that starts the jar; documents reach the lanes whose tests read them; the console's tests reach the console lanes;
  `deploy/docker/` reaches the containers; **a path no rule names reaches every lane**;
- for a console part that failed in some files: those files, plus every console test file the changes since can reach
  (`affected.py`, which selects the whole lane for any path it cannot place).

It never skips a lane the commits touch; it pushes like a full drill when everything it ran passed. The release drill is the full one.
`--lanes browser,java21` (or `--parts E-console,N-java`) runs the gate and the parts of those lanes, or those parts, to verify (no push). `tools/drillkit/test_drill_lanes.py` holds the rules to
this: an unknown path reaches every lane, a pass on another branch does not count, an unknown diff reruns the lane, every lane name is
the drill's.


### 3.22a Reused gate, staged lanes, worker sizing

- **Reused gate.** When the gate passes it writes `<data>/drill/gate-passed.json` (the commit). `tools/drill.sh --lanes a,b` skips the gate, with
  one line saying so, when the marker names HEAD, no tracked file is changed, and the server jar (`lib/`) and the modules the gate built are
  still there (`tools/drillkit/gate_marker.py`); `--regate` runs it anyway. A full, fix or docs drill always runs the gate.
- **Parts, not lanes.** After the gate the drill runs its parts through one admission loop (section 3.36): the old "every lane at once,
  niced" and `--staged` are gone. A part's priority on the machine follows its kind: the Java parts at nice 10 (their forks inherit it), the
  fillers at 5, the rest at 0.
- **Worker sizing.** Each part carries its workers (pytest workers or Java forks) and with them its threads and GB (`drill_parts.py`;
  `DRILL_PART_<NAME>_WORKERS` scales a part, `_THREADS` and `_GB` set one). The light drill keeps `DRILL_OTHER_WORKERS` and
  `DRILL_TOOLS_WORKERS` (by the machine: other `max(2, CPUs/4)`, tools `max(2, CPUs/6)`).
- **The tools' parts.** Each is one pytest session under pytest-xdist (`--dist loadfile`, the files longest first by the recorded durations,
  `drill_plan.py order`); every test writes to its own `tmp_path`, so a test that is not parallel-safe is fixed, never serialised.
- **Budgets.** Each part has a wall budget (`drill_parts.py`; the drill names every part over it at the end, a report, not a failure; the
  drill's total stays `drill_plan.py budgets`, 3000 s). The threads and GB are budgeted by window (`drill_plan.py windows`, section 3.36):
  over 22 threads or 40 GB the drill refuses to start, and `tools/drill.sh --plan` prints the parts and the windows and runs nothing.
- **The Java parts.** N-java, E-java, P-java, O-java and T-java each run their classes (`drill_parts.py java-runs`) in a copy of the committed
  tree made from the gate's build: the reactor's `target/` folders are copied (not the run folders), and Maven runs only
  `test-compile surefire:test` with `-Dmaven.compiler.useIncrementalCompilation=false`, so nothing is compiled again.
- **No tracked file written.** At its end the drill lists every tracked file it changed and fails.
  `tools/drillkit/test_drill_staging.py` holds the reused gate's rules, `tools/drillkit/test_drill_parts.py` the parts' and the admission's.

### 3.23 Shared read-only servers

A VaR file that only reads asks `var_server(..., shared=True)`: its hot folder and official results are then inside the server's own
scratch folder (relative paths), so the settings are the same for every such file, and the worker's pool (section 3.7) hands the server to
the next file on that worker asking for the same lake and settings, without a start or the engine's warm-up. The files that share today:
`test_var_family_figures_browser.py`, `test_var_currency_browser.py` (its first server), `test_explain_browser.py`, and, with every
scenario window, `test_var_page_scope_browser.py`. Files that change data (save a basket, upload, change a setting, enter a lens on the
server, keep a person's VaR lens in their settings as `test_var_lens_browser.py` does) keep a server of their own.

**The guard.** The pool fingerprints a shared server's scratch folder (every file's size and time, the server's log, temporary, cache and
VaR hot folders, and what a server writes while serving reads (the official capture and its sequence in the file store, the audit of
the reads, the derived trade pages, a person's first BI workspace) left out: `wb_live.DERIVED`) when a file gets the server and again when the file is done; a file that wrote anything there
fails in its teardown with the files it wrote, and the server is stopped instead of handed on, so no file ever sees another file's data.
A server's own start-up work is done before its folder is first fingerprinted (`_stack(ready=...)`: the VaR engine answers, and the
official exposure capture of the newest date the server makes at start is in: `var_stack._start_captures_done`), and a platform alert the
server raised while a file ran (an inbox notice of type `alert`, kind `platform`, such as the memory budget squeezed) is left out
(`wb_live.without_platform_alerts`); any other notice is still a write.
The browser-rules test (`test_browser_rules.py`, rule 4) is unchanged: every server still comes from the pool.

### 3.24 Faster server starts

The drill builds a class-data archive once, after the gate (`tools/drillkit/server_cds.py build`: the jar extracted by Spring Boot's tools
jar mode, one start until the server answers, its loaded classes written at exit; about 20 s), and every server a browser test starts
through the pool maps it (`DRISHTI_TEST_SERVER_CDS`; `wb_live.launch`): the same classes from the same jars, read from the archive.
Measured on an idle machine: 9.4 s from start to the first answer from the jar, 6.6 to 7.2 s from the archive (the nested jar with a
dynamic archive only reached 8.8 s). A mismatched or missing archive is ignored (`-Xshare:auto`), so a server always starts. Spring AOT was
not adopted: the module host registers beans at run time from each module's package, which an ahead-of-time bean graph cannot know.
A scratch server is stopped with 3 s to exit, then killed: its graceful shutdown waited for requests still open (a page's live channel)
and took the full 15 s the tests allowed on every VaR file.

### 3.25 The ten slowest browser files

From the last drills' recorded timings (`<data>/drill/timings-browser.json`, 3 workers beside the Java verify), and what each spent its
time on:

| File | Seconds | Why |
|---|---:|---|
| `test_mr_cube_browser.py` | 1,277 | built its own VaR demo lake (`lake demo`, about 3 minutes) instead of the cached one; six tests computing the cube per desk and risk class; its re-run built the lake again (566 s). Now on the cached lake. |
| `test_page_snapshots_browser.py` | 1,129 | 132 captures in turn on one worker, each after a 1 s recapture and up to 10 s of network idle. Now four files on the drawn signal. |
| `test_var_explorer_browser.py` | 1,043 | 15 tests on one VaR server over the trades' lake; the engine's first answers under a busy lane. |
| `test_embed_elements_browser.py` | 628 | 35 tests run once per browser engine on one host (listed in `tools/drill-budgets.txt`). |
| `test_stress_window_browser.py` | 509 | one test; its server and the stressed window over every scenario date. |
| `test_page_walk_browser.py` | 465 | every sitemap page and link, each lens and distribution, in turn (cannot be spread). |
| `test_var_regulatory_browser.py` | 397 | four tests over a year of official records the server captures at start. |
| `test_news_browser.py` | 342 | four server starts, one per test (the news stack's baseline in `test_browser_rules.py`). |
| `test_render_parity_browser.py` | 289 | the render suites' parity pages. |
| `test_funds_browser.py` | 262 | its own server and console over the funds pack's lake. |

Across the lane: every VaR server's stop waited 15 s, and every start about 9 s idle and 20 to 40 s under the drill's load; the lane ran on
3 workers because the sizing reserved the other lane's 8 GB beside the Java verify's 20 GB.

### 3.26 Why each speed-up keeps coverage

Every speed-up of the drill changes how a test runs, never what it proves. For each, why, and the test that holds it to that:

| Speed-up | Why coverage is unchanged | Held by |
|---|---|---|
| Distribution by test (3.1), per-worker fixtures (3.2) | every test still runs once; a file that keeps state stays one group on one worker | `test_browser_rules.py` (rules 1 to 4) |
| The cached demo lake (3.15) | the lake is keyed on the hash of every source that builds it (test data, generators, loaders, packs' config), working-tree edits included: a changed source builds a new lake | `tools/drillkit/test_affected.py` (the cache builds once per hash, again after a change) |
| Shared read-only servers (3.23) | only files that read share; a file that writes anything into a shared server's folder fails with what it wrote, and that server is stopped, not handed on | `test_shared_stack_guard.py` |
| The drawn signal (3.20) | a test or capture waits for the frame that draws the change, never less: `Drishti.settled` waits while a grid or chart says it is drawing; a page without the signal falls back to the old network-idle wait, and the snapshot report counts those fallbacks | `test_elements_grid_browser.py` (`test_the_grid_says_it_is_drawing_until_its_frame_has_drawn`) |
| The visual snapshots split (3.20) | the same key pages, each in exactly one group, the same goldens and tolerances | `test_snapshot_groups.py` |
| Faster server starts (3.24) | the same classes from the same jars; a missing or stale archive is ignored (`-Xshare:auto`) and the server starts from the jar | the browser lane itself: every server it starts answers or the test fails |
| The container smoke test (3.21) | the image build, start, health, the VaR golden through the API and four pages run in every drill; the full in-container suite runs whenever the diff since the last release touches what only it proves | `tools/drillkit/test_drill_lanes.py` (`container_smoke.py full-needed`) |
| Fix drills (3.22) | never skip a lane a commit can reach; an unknown path reaches every lane; a pass on another branch does not count; the release drill is the full one | `tools/drillkit/test_drill_lanes.py` |
| The Java 25 lane's test list (3.18) | the whole tree is compiled on Java 25; the tests run are those of the code a JDK version can change; every test runs on Java 21 | `tools/drill-java25.txt`, reviewed with each JDK-sensitive change |

**The drill deletes only its own folders.** Every deletion in `tools/drill.sh` targets its logs (`<data>/drill/`), its temporary folder
(`<data>/tmp/drill/`, which it exports as `TMPDIR`, so the tests' temporary folders land there too), or its own Java copies
(`<repository>-drill-copies/<lane>.<its pid>.*`, beside the repository, and that folder only when empty). A `DRISHTI_DRILL_TMP` whose name
does not hold `drill`, or a `DRISHTI_DRILL_COPY_DIR` whose name does not hold `drill-copies`, is refused. `tools/drillkit/test_drill_lanes.py`
(`OwnFoldersOnly`) checks every `rm` and `find … -exec rm` in the drill against that list. Each Java copy's `lib/` holds the server jar the gate built from the same commit (the tools its tests run, such as the
Python lake path of `PythonPathEqualityTest`, read where everything is from that jar: `tools/resolved.py`).

### 3.27 The command sweep

`tools/sweep/command_sweep.py` types every function a person can type and checks what comes back. The functions come from the FUNC directory
itself (every command of every module that is on, with its example), the top bar's module commands, the reserved words (FORM, WHAT, BI, FUNC,
DATAMAP, DATA, EXPORT, PIVOT, ADMIN `<page>`) and VaR's sub-commands. Each is typed bare (`WORD <GO>`), with its FUNC example and with real
ids of the saved test data (`data/testdata`, read streamed, never copied: the first id of a kind and a random one), signed in as the
administrator and, when asked, as a role user. A lake built `lake demo --as-of <date>` moves the dates in some ids (an exposure run's
`XR-<date>-01` and its path rows); `--as-of <date>` moves the saved ids the same way, so the sweep types ids the lake holds. Only HTTP is used; what the browser draws is checked through the API it reads (VaR's headline
number, the Explain page's `/api/explain`).

```
python3 tools/sweep/command_sweep.py --base http://host:port --admin USER --admin-password PW [--as-of YYYY-MM-DD] [--role USER --role-password PW --report-only USER]
```

A run fails on: no answer or a 5xx; a 4xx that is not a clean refusal; a DRS error, "not found" or a server error on the page; a list with
no rows where the demo has data; no VaR headline; an empty main area (a page drawn in the browser is checked through its API instead); more
than 10 seconds. A refusal told in words (not available to you, not part of the edition, not active, an engine that runs nowhere, no access to a
pack) is a pass marked "refused" unless it is slow. A connector's DRS-5034 on an Admin page is that connector's state, which the page lists; it
is not the page failing, and so is a lake connector's "no such folder" (an official results lake before its first capture), also when the page
cuts the message short (a retry's last error is clipped at a fixed length). The report is `data/sweep/sweep-<stamp>.md` and `.jsonl` (not
committed) when run by hand, written as the runs finish; the drill step writes it to `DRISHTI_SWEEP_OUT` (the drill's logs folder) or, unset,
to the test's own scratch folder, never under `data/`.

In the drill the browser lane runs it as `test_command_sweep_browser.py` on a server of its own with sign-in on over the full demo lake (every dataset of the saved test data through the lake builder, ending on the walk's date, built once per hash and cached like the walk's lake; never the walk's thin lake; its server has a 6 GB heap, as the full lake needs, and starts without the official exposure capture),
as the administrator: any FAIL fails the drill. Setting `DRISHTI_SWEEP_ROLE` also signs in as a role user the test creates; that user's FAILs
are in the report and never block. `DRISHTI_SWEEP_BASE` (with `_ADMIN`, `_ADMIN_PASSWORD`, `_ROLE`, `_ROLE_PASSWORD`) sweeps a console that
is already running (`DRISHTI_SWEEP_AS_OF` the date its lake was built to). The drill keeps its report in its logs folder (`<data>/drill/sweep/`).

**The Explain hammer** (`tools/drillkit/explain_hammer.py`) proves Explain never drops out: it asks `GET /api/v1/explain` (kind=var, part=all,
for `--scopes`) and the VaR headline without a pause from a server's first answer, with other VaR work beside it (`--beside`), while a pack
file is touched (`--touch`: the watcher reloads that pack) and a module is switched off and on (`--switch`: the resolution is rebuilt and
followed), and logs every answer that is not a 200 with its time, status, code and detail. Exit 1 on any such answer after the server first
answered (`--since-ready`: after each check's first 200).

### 3.28 The API sweep

`tools/sweep/api_sweep.py` is the other half: every endpoint of the server and of the console, called as the administrator.

- **The list comes from the source.** The server's `@GetMapping`, `@PostMapping`, `@PutMapping`, `@DeleteMapping` and `@PatchMapping` methods
  (the class's `@RequestMapping` prefix and the `@RequestParam`s) in the kernel and every module, and the console's FastAPI route decorators
  (read with `ast`: the router's prefix, the function's parameters). The actuator's `mappings` and the OpenAPI document are administrator
  endpoints that need the operational token, not a person's, so the source is read instead; it is the one place both halves are complete.
- **The guide is checked both ways.** Every endpoint in the code and not in `docs/guides/API_REFERENCE.md`, and every row of the guide with no
  endpoint behind it, are listed in the report (the matching rules are those of `drishti-console/tests/test_docs_api_endpoints.py`, loaded from
  it, which covers the kernel and banking only; the sweep covers every module). The console's `/api` routes the guide does not name are listed as
  information.
- **GET endpoints are called with real values.** Kinds, ids and the newest business date come from the saved test data
  (`data/testdata/**/*.jsonl.gz`, streamed, never copied); any other path variable takes the first id the parent list endpoint answers with
  (`GET /bi/datasets` for `/bi/datasets/{id}`; `ALT_LISTS` names the few collections listed elsewhere); a variable no list yields gets a
  deliberately missing id. An event stream is read for up to four seconds.
- **The server's bearer token** is `--token`, or (the documented flow) one personal API token of the administrator made through the console
  (`POST /api/tokens`, one day), revoked when the sweep ends. Without `--admin` the console is open and the server is asked without a token.
- **Results.** `pass`: 2xx with a body (JSON that parses), within 10 s. `missing-id ok`: a 4xx for the missing id. `refused`: a clean refusal that
  says why (a feature or engine that is off, a power the administrator does not hold, no history kept for the kind). `needs input`: a 4xx whose
  message names an input the sweep cannot know (a scope, a netting set, a cell reference) or whose id was guessed from a list; listed, never hidden.
  `not served`: a route the console does not mount (embedding) or a module that is not installed. `FAIL`: a 5xx, any other 4xx, an empty body,
  a timeout, an answer over 10 s (asked once more alone before it counts, because eight calls run at once). Exit 1 on any FAIL.
- **Writes are never called.** Every `POST`, `PUT`, `PATCH` and `DELETE` is listed with the test that exercises it (found by its path and method
  in the test sources: `covered by tests: <test> (<file>:<line>)`), and one with no test is marked `NO TEST`. The writes are never called on a
  shared stack; they are the tests' business.
- **The drill step** is `drishti-console/tests/test_api_sweep_browser.py` in the browser lane, on a server of its own over the command sweep's full demo lake (above),
  HTTP only and quick; any FAIL fails the drill. `DRISHTI_PAGEWALK_BASE` (the console) with the server URL in the test's own environment variable sweeps a stack already running.

```bash
python3 tools/sweep/api_sweep.py --console http://host:27480 --server http://host:28480 --admin USER --admin-password PW
```

The report is `data/sweep/api-sweep-<stamp>.md` and `.jsonl` (not committed) when run by hand; the drill step writes it to `DRISHTI_SWEEP_OUT`
(the drill's logs folder) or, unset, to the test's own scratch folder, never under `data/`.

### 3.29 The release from another folder (a release blocker)

Relative paths hurt more than once, so every full drill proves the release works from anywhere: the drill's **`anywhere`** lane
(`tools/drill.sh`, `release_anywhere`; `--lanes anywhere` runs it alone) runs `drishti-console/tests/test_release_from_other_folder.py`. It is a
release blocker: a failure fails the drill, and `--fix` runs it again whenever the commits touch `bin/`, the tools, the kernel or anything the
server reads. It is not in the gate (three server starts take minutes).

- **The install**: `git archive HEAD` unpacked into a scratch folder on the disk (`data/tmp/anywhere-*`, never `/tmp`, which is memory on a
  build machine) plus the gate's server jar, as the deployment guide makes the release ZIP.
- **The lake**: the ONE shared test lake (section 3.12), read only, its absolute path in the lake cache (`DRISHTI_LAKE_CACHE`) given to
  `--lake-root`; the install builds no lake. The server's state (its VaR hot folder, the official VaR and exposure roots) is in its own
  scratch data folder.
- **The server**: the install's `python tools/drishti.py start server --background`, its process folder and `--workdir` both a different scratch folder, the demo
  off, no `DRISHTI_*` setting inherited from the drill. VAR BANK has a non-zero headline, VAR EXPLAIN BANK answers 200 with no error code, POS and
  TRD have rows and FORMS answers; the server is then stopped and started twice more, and VAR BANK is the same figure every time.
- **The paths**: the `resolved paths:` block the server logs at start (`LaunchRoots`) is parsed on every start: each path absolute, each under the
  install, the data folder or the shared lake's folder, none under the working folder, and the working folder is left empty.
- **Negative cases**: a required root that is missing (`DRISHTI_MODULES_HOME` naming no folder) and a relative `DRISHTI_HOME` each stop the start
  within seconds with the message that names the setting and the folder.
- **Windows**: the same Python command starts the server there; the install folder comes from the folder `tools/drishti.py` lives in,
  `DRISHTI_HOME` and `DRISHTI_MODULES_HOME` are passed absolute, and the working folder anchors nothing but a relative path the person typed.

```bash
python3 -m pytest -q drishti-console/tests/test_release_from_other_folder.py   # needs the server jar (./mvnw -q clean package -DskipTests)
tools/drill.sh --lanes anywhere --no-push                                                              # the same, through the drill
```

### 3.33 The drop-in test (plug and play, proven every release)

Every full drill proves that a compute engine, a pack and a connector are added and removed by copying files, with the server jar as built
(acceptance tests A3 to A7 of the drishti-engine specification, `spec/1/SPEC.md` section 0). The drill's **`dropin`** lane
(`tools/drill.sh`, `release_dropin`; `--lanes dropin` runs it alone) runs `tools/drillkit/dropin.py`; its stdout is the job log
`data/drill/dropin.log`, which ends with the result table (step, check, pass or FAIL, detail). A failed check fails the drill.

- **The install and the jar**: the same unpacked release as the anywhere lane (3.29), over the shared test lake; the server jar's hash is taken
  first and compared last, so every step ran on one jar. The sample engine's JAR is built from `drishti-engine` at the ref pinned in
  `tools/drillkit/dropin.json` (`DRISHTI_ENGINE_REPO` names a local clone, `--engine-jar` a built JAR). The pin moves with the engine version
  the release provides.
- **1 copy**: the JAR into `<home>/lib/engines`, its engine file into `config/engines`, restart. The engine is `running`, `health()` says UP,
  the recorded request gets the recorded answer (the weighted means of the specification's sample), and `stats()` counted that one request.
- **2 suspend**: a suspended engine's health is SUSPENDED and a request is refused with the word "suspended" (`ENG-5023`) without reaching the
  engine (its counters do not move); after resume the answer is bit for bit the recorded one.
- **3 licence**: a licence that does not grant the engine's product blocks it at start with `ENG-1014` naming the product; the server's own
  engines and health are untouched.
- **4 version**: a JAR built for an engine API this server does not provide is blocked (`ENG-1002`) in one sentence that names both versions
  and what to do; the other engine of the JAR runs.
- **5 removal**: with the JAR and the engine file deleted and a restart, the engine has no registration, no thread and no file under the work
  folders, and the pack that used it says which dependency is missing.
- **6 pack and connector**: a pack and a connector dropped in the same way follow the kernel Lifecycle contract
  (`com.ash.drishti.api.lifecycle.Lifecycle`): health UP, a counted request, suspend answers `DRS-1037` in words, resume answers again, an
  illegal transition is `DRS-1036`; removed, nothing is left.

The routes the lane calls are one table, `api` in `tools/drillkit/dropin.json`; the lane has no other knowledge of the server.

```bash
tools/drill.sh --lanes dropin --no-push    # the lane alone, through the drill
```

### 3.34 Server audit of the browser tests (2026-12-01, for the replan)

The owner's rule: every query and view-only browser test runs on **one common server per lane**; a file keeps a server of its own only when it
changes server-wide state (module, engine or pack switches, admin settings, the sign-in mode, restarts, data the other files read). This is the
audit of all 187 `drishti-console/tests/*browser*.py` files as they stand on `i9a/fast-drill` (85beb9f731); nothing has been converted yet.

**How a file gets a server today.** `wb_live._stack` sends a file to the lane server (`lane_stack`, `tools/lane_servers.py`) only when its
settings are empty or it asks `shared=True`; then there is one lane server **per settings key** (`key_of(extra_env, auth, heap)`). Any other
`_stack` call (settings that differ, `auth=True` without `shared`, `work=`) starts a private server from the worker's pool. Eleven helper
modules start private stacks of their own with `subprocess.Popen` on fixed scratch ports (`bi_report_stack`, `bi_live_stack`, `bi_stack`,
`bi_data_stack`, `bi_gov_stack`, `dist_stack`, `alerts_stack`, `news_stack`, `embed_stack`, `artifact_stack`, `net_stack`), plus seven files
that launch a server inline. Result in one lane run: the default lane server (24 files), one lane server per VaR settings key (5 files), and
private servers for about 80 files.

**Verdicts.** *common*: reads, or saves only per-user / per-test items (with unique names per test it shares safely). *common (decide)*:
convertible, but a setting it needs conflicts with another group's (VaR scenario window 250 vs `all`; `LAKE_ENABLED=false`; a connector
override such as `trade-endur`; pixel snapshots that must show only shipped content; write-back changing lake rows): the replan picks one
value or rewrites the assertion. *own*: changes server-wide state as above. *none*: a stand-in backend in the test process or a static page.

| verdict | files |
|---|---|
| none (no Drishti server) | 76 |
| common | 62 (24 already on the default lane key) |
| common (decide) | 25 |
| own | 24 |

**The settings the private BI stacks need** (the union the common server must hold for them):

- **Base `bi_report_stack.ReportStack`** (15 files direct or by subclass, plus the 3 of `dist_stack`): server `DRISHTI_SECURITY_ENABLED=true`, `DRISHTI_TOKEN_SECRET`,
  `--drishti.security.registered-users-only=false`, `DRISHTI_COMPUTE_ENABLED=true` + `DRISHTI_PYTHON` + `DRISHTI_COMPUTE_FILE=config/compute/compute.yaml`
  (already in the base env: the `--DRISHTI_COMPUTE_ENABLED` arguments of `test_bi_notebook/python/multi_dataset_browser` repeat it),
  `DRISHTI_BI_DIR` = a scratch `config/bi` with the samples `trades-basic` (+ `trading-risk`, `trading-cashflows` with a Delta lake), the reports
  `trades-overview` (+ `counterparty-risk`, `cashflow-ladder`) and the shipped themes, `DRISHTI_DATA_DIR` scratch, `--drishti.bi.query.store-dir`
  scratch, `-Xmx768m`. Data: without a Delta lake `DRISHTI_PACKS=trading,market-risk` (+ source packs) and three file connectors `risk-store`,
  `trading-store`, `trade-endur` over a JSONL lake of 60 trades x 2 days; with one (`make_lake`, `test_bi_reports_cross`, `test_bi_multi_dataset`)
  `DRISHTI_PACKS=trading,counterparty-risk,market-risk` + `DRISHTI_DELTA_ROOT`. Seeded: roles `risk`, `bi-writer`, `analyst`, `desk-head`,
  `bi-none`; users wes, rita, hana (DESK-FX), ann, nobi (password `long-enough-pass-1`). Console: sign-in on, `DRISHTI_SESSION_SECRET`,
  `DRISHTI_SESSION_RECHECK_SECONDS=1`, `DRISHTI_SECURE_COOKIE=false`.
- **Per file on top of the base** (all config content, so it can live in the common server's `config/bi` / `config/tables/bi` under the file's
  own names): `test_bi_multi_dataset` samples `trading-risk`, `counterparty-exposure`, `desk-pnl-vs-exposure-py`, report + notebook
  `pnl-vs-exposure`, user rex · `test_bi_python` python items `config/bi/python/*/*.python.yaml`, reports `python-desk-risk`, `py-server`,
  `py-browser` · `test_bi_wave_c` python items, reports `python-desk-risk`, `python-wall` · `test_bi_wave_a` table `wa_demo_trade`, its model,
  report `wa-demo` · `test_bi_new_visuals` table `nv_demo_trade`, model, report `nv-demo`, **`--drishti.bi.refresh.tick=2s`** (server-wide;
  harmless as the common value) · `test_bi_wave_d` model `fp-desk` · `test_round3` role `bi-stew`, user stew · `test_data_prep` connector
  `prep-store` **and an override of `trade-endur`** (decide: a connector the others read) · `test_bi_reports`, `test_bi_studio`,
  `test_bi_wizard_and_controls`, `test_designer_multi_and_delete`, `test_bi_notebook`, `test_bi_reports_cross`: the base only (they create
  workspaces with fixed names: "Desk themes", "Wizard Lab", "Wizard Desk", "People Desk": to be suffixed with the test id).
- **`bi_live_stack.LiveStack`** (`test_bi_live`, `test_wave_b`, `test_embed_frameworks`): `DRISHTI_PACKS=trading,counterparty-risk,market-risk`,
  security on, `--drishti.sources.plugins.demo.settings.tick-ms=200` (the demo ticker: the common server would tick for every file), models
  `live-trading`, `live-exposure`, reports `live-trading-desk`, `live-exposure`, board `desk-wall` (this stack's copy warns on a positive MTM);
  users rita, ann, wes, nobi. `test_wave_b` also imports a bundle with `overwrite: true` (unique names needed) and adds admin ada;
  `test_embed_frameworks` adds `DRISHTI_EMBED_ENABLED`, `DRISHTI_PUBLIC_URL`, `DRISHTI_CONSOLE_URL`, an embed app and a host process.
- **`bi_stack.Stack`** (`test_bi_browser`): `DRISHTI_PACKS=trading`, security on, sample `trades-basic`; seeds roles with BI powers, users ann,
  bob, cat, sue, nobi and a shared workspace with published items. **`bi_data_stack.DataStack`** (`test_bi_datasets`): security on,
  `trading,market-risk`, the file lake behind `trading-store`, the same five users as ReportStack. **`bi_gov_stack.Stack`** (`test_bi_gov`):
  `trading,market-risk`, security on, a file lake (120 trades x 2 days) behind `trading-store`, workspace *Rates Desk* with a certified
  dataset and report, users ann, bob, cat, sue, nobi, root.
- **The w1 stack** (`test_w1_model_designer` and the four files that reuse it): `trading,core,market-risk`, **`DRISHTI_LAKE_ENABLED=false`** with
  file-connector overrides of the packs' Delta connectors: conflicts with a common server over the shared lake (decide).
- **`dist_stack` / `alerts_stack`** (`test_dist`, `test_wave_d`, `test_alerts`): row rules and a masked MTM written into the sample table,
  `spring.mail.host` to a fake SMTP, `drishti.collab.console-url`, alert ticks of 1 s, connector rescan of 1 s, trades appended to the lake:
  own (they change data and table security the others read).

**Console tests that start servers without a browser**: `test_every_mnemonic_opens_live` (`_stack(work=)`, heap 1.5 GB: the default
distribution's every mnemonic: common), `test_role_home_engine` (`engine_stack` + `DRISHTI_SYNTHETIC_HISTORY=true`: own, synthetic history
changes the VaR numbers), `test_upgrade_counts` (two starts, fresh and upgraded site: own), `test_expression_recipes` and
`test_python_runtime_answers` (ReportStack over a Delta lake: common), `test_client_examples` (runs a Java client, no server).

**The table** (file, how it gets a server today, why or what settings, verdict):

| file | server today | why / settings | verdict |
|---|---|---|---|
| `test_about_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_about_hints_browser.py` | private: _stack | PACKS=market-risk,genomics-fixture + PACKS_EXTRA_DIRS=examples/packs, MODULES_GENOMICS_ENABLED=false | **common** |
| `test_admin_artifacts_browser.py` | private: artifact_stack | disables/uninstalls packs, connectors, BI files | **own** |
| `test_admin_connectors_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_connectors_proxy_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_detail_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_embedding_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_feeds_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_forms_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_health_phone_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_index_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_lake_maintain_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_loads_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_modules_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_net_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_net_stack_browser.py` | private: NetStack (3 servers) | a Drishti*net cluster; drain/undrain | **own** |
| `test_admin_packs_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_ready_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_admin_samples_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_alerts_browser.py` | private: AlertsStack (DistStack) | as dist + alert tick 1s, connector rescan 1s, appends trades to the lake | **own** |
| `test_api_sweep_browser.py` | private: var_server (auth) | calls every API incl. admin writes | **own** |
| `test_approvals_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_arrow_bench_bi_browser.py` | private: ReportStack | opt-in 50k-row benchmark, json-max-rows=100000 | **own** |
| `test_arrow_bench_var_browser.py` | private: var_server (via test_var_explorer_browser) | benchmark, opt-in | **own** |
| `test_arrow_browser.py` | private: var_server | COMPUTE off; reads Arrow | **common** |
| `test_bi_browser.py` | private: bi_stack | trading pack, security; roles + 5 users + shared workspace with published items | **common** |
| `test_bi_catalogue_tabs_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_bi_datasets_browser.py` | private: bi_data_stack | security; file lake behind trading-store | **common** |
| `test_bi_gov_browser.py` | private: bi_gov_stack | security; workspace Rates Desk, certified dataset/report; publish/propose | **common** |
| `test_bi_languages_browser.py` | private: w1 Stack | as w1 + compute on | **common (decide)** |
| `test_bi_live_browser.py` | private: LiveStack | packs trading,counterparty-risk,market-risk; demo ticker tick-ms=200; live models/reports/board | **common** |
| `test_bi_multi_dataset_browser.py` | private: ReportStack (Delta lake) | + samples trading-risk, counterparty-exposure, desk-pnl-vs-exposure-py; report+notebook pnl-vs-exposure; user rex | **common** |
| `test_bi_new_visuals_browser.py` | private: ReportStack | + table nv_demo_trade, model, report nv-demo; bi.refresh.tick=2s | **common** |
| `test_bi_no_browser_compute.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_bi_notebook_browser.py` | private: ReportStack | + compute args (already in the base env) | **common** |
| `test_bi_python_browser.py` | private: ReportStack | + python items, reports python-desk-risk, py-server, py-browser; compute | **common** |
| `test_bi_reports_browser.py` | private: ReportStack | base ReportStack only; saves report items | **common** |
| `test_bi_reports_cross_browser.py` | private: ReportStack (Delta lake) | make_lake Delta: packs trading,counterparty-risk,market-risk; samples trading-risk, trading-cashflows | **common** |
| `test_bi_runs_again_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_bi_runs_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_bi_studio_browser.py` | private: ReportStack | base ReportStack; makes workspace 'Desk themes' | **common** |
| `test_bi_wave_a_browser.py` | private: ReportStack | + table wa_demo_trade, its model, report wa-demo | **common** |
| `test_bi_wave_b_browser.py` | private: w1 Stack | as w1; announces a trading load (POST /packs/trading/loads) | **common (decide)** |
| `test_bi_wave_c_browser.py` | private: ReportStack | + python items, reports python-desk-risk, python-wall | **common** |
| `test_bi_wave_d_browser.py` | private: ReportStack | + model fp-desk | **common** |
| `test_bi_wizard_and_controls_browser.py` | private: ReportStack | base ReportStack; workspaces 'Wizard Lab/Desk', 'People Desk' | **common** |
| `test_blas_switch_browser.py` | private: _stack | ENGINES_DIR own: switches OpenBLAS off/on live | **own** |
| `test_block_sutras_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_boot_demo_off_browser.py` | private: var_server (3 GB, 6 systems) | proves a cold boot with demo off and its log | **own** |
| `test_browser_rules.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_build_designs_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_build_home_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_busy_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_calc_browsers.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_capacity_browser.py` | private: _stack | OFFLINE=true; Admin -> Capacity: plan edited in the planner (staged, per test) | **common** |
| `test_colfilter_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_collab_polish_browser.py` | private: _stack (auth) | SECURITY on; comments/shares per user | **common** |
| `test_command_sweep_browser.py` | private: var_server (auth) | runs every command incl. admin ones | **own** |
| `test_compare_deep_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_connector_designer_browser.py` | private: _stack (work=, auth) | deploys connector files into the server's config | **own** |
| `test_controls_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_data_out_browser.py` | private: _stack | FLIGHT_ENABLED with a throw-away TLS PKI, FLIGHT_PORT=0; reads the Data out page | **common** |
| `test_data_prep_browser.py` | private: ReportStack | + connector prep-store AND overrides trade-endur with its own lake (a connector others read) | **common (decide)** |
| `test_data_view_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_dataload_inbox_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_datamap_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_deep_trade_browser.py` | private: _stack | PACKS=core,market-data,trading; reads | **common** |
| `test_designer_browser.py` | lane: default key + own console | console setting from its own env; Customize saves per page | **common** |
| `test_designer_grid_browser.py` | lane: default key + own console (via test_designer_browser) | designer grid; Customize saves per page | **common** |
| `test_designer_multi_and_delete_browser.py` | private: ReportStack | base ReportStack; items in a workspace | **common** |
| `test_detached_console_browser.py` | private: _stack | a console process detached from the server folder (process-level test) | **own** |
| `test_discussion_browser.py` | private: _stack (auth) | SECURITY on; discussion threads | **common** |
| `test_dist_browser.py` | private: DistStack (ReportStack) | row rules + masked MTM on the shared table; fake SMTP mail host | **own** |
| `test_edition_market_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_edition_world_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_editors_browser.py` | private: _stack (auth) | SECURITY on, TABLES_ROOT=own scratch, OFFLINE, COMPUTE on; edits table YAML under its root (unique names) | **common** |
| `test_embed_controls_browser.py` | private: embed_stack + host | EMBED_ENABLED, embed app registration, a host process | **own** |
| `test_embed_elements2_browser.py` | private: embed_stack + host | as above | **own** |
| `test_embed_frameworks_browser.py` | private: LiveStack + host | EMBED_ENABLED, PUBLIC_URL, CONSOLE_URL; registers an embed app; a host process | **common (decide)** |
| `test_engine_pages_browser.py` | private: var_server | reads engine pages | **common** |
| `test_engines_browser.py` | private: _stack | ENGINES_DIR own: switches engines on/off (Apply) | **own** |
| `test_explain_browser.py` | lane: own key (VaR, shared lake) | reads VaR explain | **common** |
| `test_exposure_explorer_browser.py` | lane: own key (VaR, shared lake) | reads exposure | **common** |
| `test_exposure_explorer_engine_browser.py` | private: engine_stack | all risk routes=engine (the shipped default), VAR_SCENARIO_WINDOW=all | **common (decide)** |
| `test_form_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_frtb_simm_select_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_functions_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_funds_browser.py` | private: own Popen | PACKS=us-equities,funds over the shared lake, OFFLINE; reads | **common** |
| `test_genomics_walk_browser.py` | private: _stack (work=) | another distribution (DRISHTI_DISTRIBUTION=genomics, own modules home) | **own** |
| `test_help_configuration_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_help_hub_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_history_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_home_house_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_keymap_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_lens_menus_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_live_grid_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_live_tabs_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_live_toggle_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_maps_browser.py` | private: own Popen (wb_live._launch_server) | world-economy pack over its own file connectors + bindings.yaml | **common (decide)** |
| `test_module_parts_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_modules_beside_jar_browser.py` | private: own install | a server started from an installed folder, modules beside the jar | **own** |
| `test_mr_cube_browser.py` | private: var_server | MR_CUBE_ENABLED=true, COMPUTE off; reads | **common** |
| `test_news_browser.py` | private: news_stack x4 | internet connectors on/off/offline: server start settings per case | **own** |
| `test_pack_designer_browser.py` | private: _stack (work=, auth) | deploys packs into the server | **own** |
| `test_pack_designer_source_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_page_walk_browser.py` | private: var_server | DATALOAD on, WALK_PACKS, LENSES; walks every page (reads) | **common (decide)** |
| `test_page_widths_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_panel_polish_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_phone_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_phone_pages_browser.py` | private: _stack | PACKS=one pack (sample trade); reads | **common** |
| `test_pivot_expand_browser.py` | lane: default key (shared=True) | pivot reads | **common** |
| `test_pivot_functions_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_pivot_screen_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_pivot_switches_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_play_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_predeal_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_provenance_links_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_public_sector_browser.py` | private: own Popen | recorded feeds loaded into its own data folder, LENSES=world,publicsector, BUSINESS_TODAY=feed day | **common (decide)** |
| `test_pvar_browser.py` | private: var_server (via test_var_lens_browser) | VAR_SCENARIO_WINDOW=all; reads | **common (decide)** |
| `test_raw_viewer_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_reactive_panels_browser.py` | private: _stack | PACKS=core,compute-demo, COMPUTE on, LAKE_ENABLED=false (lakes off conflicts with the common lake) | **common (decide)** |
| `test_record_forms_browser.py` | lane: default key | record forms; drafts per person | **common** |
| `test_records_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_refresh_browser.py` | lane: default key + own console | console views.refresh_min_seconds=2 (console-side only) | **common** |
| `test_render_behaviours_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_render_library_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_render_parity_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_render_sign_in_browser.py` | private: own Popen + fake IdP | OIDC sign-in mode | **own** |
| `test_resize_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_role_home_browser.py` | lane: default key (via test_designer_browser) | role homes, reads | **common** |
| `test_round3_browser.py` | private: ReportStack (via test_bi_notebook_browser) | + role bi-stew, user stew | **common** |
| `test_scope_delete_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_screen_grid_browser.py` | lane: default key + own console (via test_designer_browser) | screen grid; Customize saves per page | **common** |
| `test_server_watch_browser.py` | private: own Popen | stops/restarts the server to see the console notice | **own** |
| `test_share_browser.py` | private: _stack (auth) | SECURITY on; shares | **common** |
| `test_share_link_browser.py` | private: live_auth_console | SECURITY on; share links | **common** |
| `test_share_picture_browser.py` | private: _stack (auth) | SECURITY on + COLLAB_SNAPSHOTS_ENABLED=true | **common** |
| `test_share_view_state_browser.py` | private: _stack (auth) | SECURITY on; shared view state | **common** |
| `test_ship_browser.py` | private: live_ship_console (work=) | STUDIO_SAVE, BUILDER_FILE_BINDING, SUTRAS dir, BUILDER_DEV_DIR: writes Sutra files the server serves | **common (decide)** |
| `test_showcase_clean_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_sign_links_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_simm_engine_browser.py` | private: engine_stack | as above + SIMM_PARAMETERS=own file | **common (decide)** |
| `test_slider_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_smat_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_snapshots_admin_browser.py` | private: via test_page_walk_browser | pixel snapshots: lists must hold only shipped content | **common (decide)** |
| `test_snapshots_home_browser.py` | private: via test_page_walk_browser | as above | **common (decide)** |
| `test_snapshots_pages_browser.py` | private: via test_page_walk_browser | as above | **common (decide)** |
| `test_snapshots_var_browser.py` | private: via test_page_walk_browser | as above | **common (decide)** |
| `test_stress_window_browser.py` | private: var_server | reads stress window (needs risk/pnl-history) | **common** |
| `test_studio_folded_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_sutra_wire_browser.py` | lane: default key | trade page wiring, reads | **common** |
| `test_table_chart_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_token_scopes_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_topbar_menus_phone_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_topbar_widths_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_type_ahead_days_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_var_basket_sheet_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_var_currency_browser.py` | lane: own key + private: var_server (trade_stack) | reads; the second stack is a trade-grain copy of the lake | **common (decide)** |
| `test_var_explorer_browser.py` | private: var_server x2 | COMPUTE off, VAR_SCENARIO_WINDOW=all; trade-grain lake copy for the second | **common (decide)** |
| `test_var_explorer_engine_browser.py` | private: engine_stack | as above | **common (decide)** |
| `test_var_family_figures_browser.py` | lane: own key (VaR, shared lake) | reads VaR figures (default window) | **common** |
| `test_var_lens_browser.py` | private: var_server | VAR_SCENARIO_WINDOW=all; reads | **common (decide)** |
| `test_var_page_scope_browser.py` | lane: own key (VaR, VAR_SCENARIO_WINDOW=all) | figures written for the 509-scenario window | **common (decide)** |
| `test_var_parts_shown_browser.py` | private: var_server | VAR_MAXPARTS=3: a server-wide limit every VaR page would see | **own** |
| `test_var_regulatory_browser.py` | private: _stack (auth) | REGULATORY_SYNTHETICHISTORY=true seeds history: changes the VaR numbers others read | **own** |
| `test_w1_model_designer_browser.py` | private: own Stack (w1) | LAKE_ENABLED=false + pack connector overrides (conflicts with the common lake) | **common (decide)** |
| `test_w1_qa_console_browser.py` | private: w1 Stack (via test_w1_model_designer_browser) | as w1 | **common (decide)** |
| `test_wave_a_qa_console_browser.py` | private: w1 Stack (via test_w1_model_designer_browser) | as w1 | **common (decide)** |
| `test_wave_b_browser.py` | private: LiveStack (via test_bi_live_browser) | + bundle import overwrite=true, admin user ada | **common** |
| `test_wave_d_browser.py` | private: DistStack | as dist + webhook/SMS gateway fakes | **own** |
| `test_workbench_about_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_workbench_add_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_workbench_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_workbench_controls_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_workbench_form_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_workbench_forms_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_workbench_metric_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_workbench_options_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_workbench_remove_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_workbench_ux2_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_workbench_ux2b_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_workbench_ux2c_browser.py` | lane: default key | workbench Designs, per-test design names | **common** |
| `test_workspace_keys_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |
| `test_write_back_browser.py` | private: _stack | EDIT_ENABLED=true; submits+approves a change (per trade/book); the changed value is lake data others read | **common (decide)** |
| `test_zoom_browser.py` | none | stand-in backend in the test process (conftest / *_backend.py) or a static page: no Drishti server | **none** |

**Conversion, groups 3 and 4 and the pristine phase (i9b item 3a, the drill design of 2026-12-01 08:46 §D items 1, 2, 4, 7, 8).** Proven by
targeted runs at `-n 2` on the loaded release machine (load 45-96 beside the other lanes):

- **S1 holds what the readers need** (`tools/lane_profile.py`, profile `auth`; `open` retired: every client sends a token): the shared lake's
  own connector files (every pack's store: funds, companies, the world's, the news, the genomics') and its own lakes (worldlake, newslake,
  genomicslake linked where `config/lakes` reads them); the data inbox on; the Markets lens; Arrow Flight on a free port with a throw-away TLS
  PKI; collaboration pictures on. A worker's desk user has no pack list (the server's default packs: every page opens) and shows as "Ash".
- **Onto S1** (`lane_stack`, or `var_server(shared=True)`): engine_pages, stress_window, explain, arrow, mr_cube, capacity, data_out, funds,
  deep_trade, about_hints (but its variant test), phone_pages, every_mnemonic_opens_live (console-other), the five collaboration files
  (`collab_cast.py`: each file and worker its own people `ann-<tag>`, its own trade like the demo's 1000001, PIN the lake's day before its
  last), the page walk and the six snapshot files; on the `var-all` profile: var_lens, pvar and var_explorer's main stack.
- **Own, one server for a group** (`wb_live.own_group_stack`: the files carry `xdist_group("own-<name>")`, run on one worker one after
  another, the server kept from the group's first file to its last, inside `slot("own", 3)`): trade-grain (var_explorer, var_currency),
  livestack (bi_live, wave_b), embed (embed_controls, embed_elements2), mail (dist, wave_d: one fake SMTP, webhook and text gateway, emptied
  for each file). Every private start of `_stack` takes an own slot too.
- **Own, with reasons** (`own-browser-servers.txt`, ceiling 57 -> 39): api_sweep and command_sweep (every API and command, the
  administrators' writes among them, restoring nothing), var_parts_shown (`VAR_MAXPARTS` at start), var_regulatory (synthetic history at
  start), pack_designer (deploys packs), about_hints_variant (the genomics fixture pack, the module off); editors still to convert (its own
  tables root and counts of that root's objects).
- **No file over 300 s**: the walk's sitemap in four spread shards, exposure_explorer's five tests spread, phone_pages in four spread shards,
  the snapshots in six groups, pack_designer split in two (one xdist group with its source file, one server).
- **The pristine phase**: the walk and the six snapshot files are marked `pristine` (the drill runs `-m pristine` first). The walk passes on
  S1 (11 of 11); every snapshot group differs from its goldens, recorded on the walk's own server: S1 shows its connectors (the lake's and
  the fixtures'), the modules of every pack, the inbox count of an administrator, Help's pages of Flight and the data inbox. The goldens are
  re-recorded on S1 only after the owner's review.

### 3.35 Server audit of the tools tests (2026-12-01, TEST_SERVERS_REPLAN B4)

The tools lanes (tools-a, tools-b) are clients of the drill's ONE common server and the ONE shared lake (revision 3; Fable's drill design of
2026-12-01 08:46 drops `open`): a tools test reads the lake of `lake_cache` (built at the gate; `DRISHTI_LAKE_NO_BUILD`) and is a token client
of the common server S1, the profile `auth` of `tools/lane_profile.py` (sign-in on, registered-users-only off: a token signed with the
profile's `TOKEN_SECRET` as a cast user); it keeps a start of its own only when the start, or what it writes, is the test. The audit was made by
running both lanes at `-n 3` with every JVM sampled once a second and charged to the test that started it (`PYTEST_CURRENT_TEST` of its
environment), not only by reading the code: of the 185 tools test files (181 before this step's split and guard), 50 start a JVM, **one** starts a Drishti server, **none** starts a
cluster or the shared lake, and no tools test reads a server it could share. The worker bursts were short loader and command-line JVMs.

| What a file starts | Files | Verdict |
|---|---|---|
| a Drishti server: `test_lake_tools_e2e_server.py` (the data inbox; split from `test_lake_tools_e2e.py`) | 1 | **own**: its data folder and lake are the subject (the inbox loads into them, `lake delete` removes from them and signals); a shared server reads the ONE lake read only. Runs in `lane_servers.slot("own", 3)` |
| the launcher's start as the subject, refused before any JVM: `test_launch.py` (wrong options, exit 2), `test_matrix_start.py` (the preflight on an unprepared machine) | 2 | **own (no JVM)**: the start is the test; measured: no server JVM |
| the first-run end to end (`lake demo`, `start all --demo`): `test_doctor_acceptance.py` | 1 | **own, opt-in**: only with `DRISHTI_FIRSTRUN_E2E=1`, never in a lane |
| a lake builder on a tiny lake of its own under `tmp_path` (the build, append, delete, maintain, Iceberg or the loader IS the test): `test_lake_tools_e2e.py`, `_load`, `_demo` (`lake demo --only core`), `test_child_parity.py`, `test_build_demo_lakes.py`, `bench/test_bench_trades.py`, `lake/test_demo.py`, `test_names.py`, `test_maintain.py`, `test_maintain_admin.py`, `test_maintain_iceberg.py`, `test_delta_interop.py`, `test_data_dir.py`, `test_external_lake.py`, `test_lakeconfig.py`, `test_delete.py`, `test_build.py`, `test_stores.py`, `test_uri_parity.py`, `test_vectors.py`, `loaders/common/tests/test_feed_loads.py`, `samplegen/test_layout.py`, `test_generators_write_jsonl.py` | 23 | **own, tiny**: one CPU a build (`DRISHTI_LAKE_BUILD_THREADS=1`, set by `tools/conftest.py`: one loader JVM, one writer) |
| one-shot command JVMs (`sutra lint`, `module`, `resolve`, `tables check`, `java -version`): `test_pack_authoring`, `test_packmake`, `test_no_hidden_names`, `test_pack_new_children`, `test_pack_new_source`, `test_sutragen_quality`, `test_drishti_cli`, `test_schemapack`, `test_setup_collisions`, `test_setup_split`, `test_matrix_setup`, `test_content_modules`, `test_build_modules`, `test_contracts`, `test_first_run`, `test_ingest_jsonl`, `test_system_python_untouched`, `test_docs_generated`, `test_launcher_memory`, `lake/test_feedroute`, `test_kind_connector`, `loaders/mrloader/test_mr_day`, `test_sample_docs`, `testdata/test_capture_market` | 24 | **none**: a command, no server |
| everything else | 134 | **none** |

**Shared**: 0 files; nothing to convert. A new tools test that needs a running server is a token client of the common `auth` server; anything else
fails the guard.

**The guard.** `tools/test_own_tool_servers.py` (a quick file check, the console's `test_own_servers.py` for tools/): an AST scan finds a
`Popen` of a `-jar` command (a server JVM), the literal words `start server|all|node|cluster` in one call and `lake demo`; each such file is
in its `OWN` table with the reason (5 today, a ceiling that only goes down), and a file with a server JVM takes one of the three own slots. The scan's
words, not a run, so a mocked start (the launcher's parser, `procs.command`) is not one.

**The registry reaches every test.** `DRISHTI_SERVERS_DIR` (the drill's ONE registry) and `DRISHTI_LAKE_NO_BUILD` are harness variables
(`tools/testenv.py` HARNESS_KEEP): before, the conftests' scrub of the caller's `DRISHTI_*` removed them from every console and tools test
process, so a lane fell back to a registry of its own and could build a lake.

**Measured** (the lane's files as `tools/drill.sh` runs them, `-n 3`, `DRISHTI_LAKE_NO_BUILD=1`, beside the other lanes of the machine:
mean load 15 for tools-a, 32 for tools-b on 24 CPUs, so the seconds are a loaded machine's):

| | tools-a before | tools-a after | tools-b before | tools-b after |
|---|---|---|---|---|
| wall | 870 s | 847 s | 938 s | 1,081 s |
| work (sum of the files) | 2,304 s | 2,288 s | 2,636 s | 3,014 s |
| longest file | 760 s (`test_lake_tools_e2e.py`) | 288 s (`test_pack_authoring.py`) | 335 s (`test_schemapack.py`) | 510 s (`packgen/var/test_var_data.py`) |
| JVMs at once, peak | 7 | 4 | 7 | 4 |
| server JVMs, peak | 1 | 1 (own slot) | 0 | 0 |
| RSS of the lane, peak | 5.6 GB | 3.7 GB | 22.8 GB | 24.9 GB |

Server JVMs: at most 1 (tools-a's own slot), no common server needed: inside the drill's 1 + 3. JVMs at once: 7 -> 4. Both lanes are now
bound by their work, not a long file (tools-a's 760 s file is four files of at most 288 s), and the work is no server: at 3 workers on this
loaded machine tools-a needs about 760 s and tools-b about 1,000 s, above the 600 s budget. What is left: tools-a, the Sutra and module
commands (one JVM each: `test_pack_authoring`, `test_packmake`, `test_no_hidden_names`); tools-b, the generators' checks over the
committed test data in Python (`packgen/var/test_var_data.py`, `test_stress_data.py`, `pvgen`, `test_sample_docs.py`), and the lake
builders at one CPU (`lake/test_demo.py`: 84 s -> 240 s, 27 datasets one loader JVM after another). The lane's memory is one file:
`test_sample_docs.py` holds 18.4 GB (it reads the whole test data at once), the next largest 5.4 GB. The next levers: that file reading the
data a file at a time; one `sutra lint` of many packs per test; the generators' checks reading the data once a session; and in
`tools/lake/demo.py` the staging pool of a dated dataset, still sized from `os.cpu_count()` (`cpu_count // 2` processes), not from the
build's CPU budget.

### 3.36 Parts and admission (the i9b drill, Fable's design of 2026-12-01 08:46)

**Parts.** A part is the tests of one kind that need the same servers (`tools/drillkit/drill_parts.py`, data, not lists):

| Part | Servers | What is in it (derived) | Window |
|---|---|---|---|
| G (the gate) | - | tests marked `static`; the docs and help console files; `testing/drishti-it` and the rule classes the gate's build runs | G |
| E-pristine | S1 | marked `pristine`, or importing `snapshot_pages` / `snapshots` or the walk (`page_walk.sitemap_addresses`): shipped content only | W1 |
| P-console, P-java | S1 + S2 | `lane_stack(profile="in-tree")`; modules-it classes on `PackagedServer.shared(Profile.IN_TREE)` (through their helpers); after E-pristine | W1-W2 |
| O-console, O-java, O-tools, O-anywhere, O-dropin | own slots | `own-browser-servers.txt`; `own-test-servers.txt` (every reason but timing); `test_own_tool_servers.py` OWN; the release from another folder; the drop-in test | W1-W3 |
| N-java | - | every other Java class (the gate's, the timing tag and Testcontainers left out); modules-it classes with no server | W1 |
| E-console, E-java | S1 | every other browser file (`drill_plan.classify`); modules-it classes on `Profile.OPEN` only | W2 |
| N-console, N-tools, L-tools | - | every other console file; every other tools test (with the compute SDK and `deploy/aws`); `tools/drillkit/lake-writers.txt` | fillers |
| J25, C-containers | - | the Java 25 re-run (`tools/drill-java25.txt`); the images' smoke test and the Testcontainers classes | fillers |
| X-console | S1 | tests marked `serial` in the S1 parts' files: one at a time, after every S1 client | W3 |
| V-console | S2 (var-all) | `lane_stack(profile="var-all")`: S2 restarted as var-all after every in-tree pair | W3 |
| T-java | - (servers stopped) | the Java tag `timing` (class or method): alone, last | W4 |

A file whose tests split by mark counts once per segment (`static` to G, `serial` to X, `timing` to T, the rest to its part). **The guard**
(`tools/drillkit/test_drill_parts.py`, a quick file check): every tracked test source (`test_*.py`, `*Test.java` / `*Tests.java`) is in
exactly one unit and every unit's segments in a part; none or two fails, as does a stale `lake-writers.txt` entry. `drill_parts.py table`
prints the parts with their members' counts; `members`, `marks`, `java-runs` give what a part runs.

**Budget by window.** `drill_plan.py windows`: per window the threads and GB of its committed parts (fillers only fill room), plus the servers
held (S1 3 threads / 9 GB, S2 1.5 / 5, the three own slots 3 / 6: assumed until a W2-shaped run measures them) and the owner's stack, found by
its listening ports (18480, 18791, 18792, 17480), measured and budgeted at least 8 GB / 2 threads. Over 22 threads or 40 GB in any window the
drill refuses to start (`DRILL_MAX_THREADS`, `DRILL_MAX_GB`). A part with no members holds no room.

**The gate's refusals.** The shared lake is verified, never built (`lake_cache.py check`; `DRILL_BUILD_LAKE=1` builds it); HEAD, the server
jar's digest and the lake's hash are pinned (`drill_parts.py pins write`) and re-checked at every part's start (a change refuses that part);
S1 (`auth`) and, for a console in-tree part, S2 (`in-tree`) are warmed through `wb_live.lane_stack` (`tools/drillkit/drill_warm.py`), in the
drill's one registry (`DRISHTI_SERVERS_DIR`), held by the drill's pid; one that does not answer in 180 s refuses the drill; every console and
tools part is collected at its marks, and one that errors or collects nothing refuses the drill.

**Admission** (`tools/drillkit/admission.sh`, `drill_admit.py`). Every 5 s: ended parts are reaped (`<data>/drill/parts/<part>.rc`), a part
that wrote `<part>.abort` is stopped by its process group, and the next parts start: a part starts once the parts of its `after` have ended
and its threads and GB fit (22, 40) beside the servers still needed and the owner's stack, by priority; a lower part never takes room a
higher ready one waits for, and a filler never takes room any E/P/O/X/V part still to start needs; T starts alone. Each part runs in a process
group of its own (`set -m`), with its own log `<data>/drill/part-<part>.log`. Before V: S2 in-tree stopped (`lane_servers.py stop-one`) and
S2 var-all warmed; before T: every server stopped. `tools/drill.sh --dry-run` (or `bash tools/drillkit/admission.sh --dry`) runs the loop
with each part sleeping its budget / 60 s, the monitor for real.

**Stop rules** (`drill_monitor.py guard`, `<data>/drill/parts/monitor.json`). Load1 over 26 for 3 minutes or under 12 GB available: no part is
admitted (and no part starts that would leave under 12 GB). Over 32 for 5 minutes or under 8 GB: the lowest running part (never the only
one) is stopped by its process group and queued again; it resumes from the journal; stopped twice, it fails. **The JVM count**: more than
2 + 3 server JVMs of the drill (its working folder or command line under the repository, the copies or the drill's temporary folder; the
owner's stack never counts) fails the part that started the extra one (`DRILL_JVM_LIMIT`). **Set-up errors**: 3 in a row
(`DRILL_SETUP_ERRORS_MAX`) abort the part (the `drill_timings` plugin writes `<part>.abort`).

**Still assumed, to measure** (the design's proofs): the threads and GB of each part and server (one W2-shaped run with the monitor's load and
CPU columns); the Java parts on the gate's build (`surefire:test` after the copy); S1/S2 warm-up. Until the conversions land (browser groups
onto S1, the Java profiles onto the Python servers' keys), the O-console part still starts servers outside the slots and the Java
`shared(Profile)` servers are keyed apart from the Python ones, so the JVM rule needs `DRILL_JVM_LIMIT` raised for such a drill.

### 3.37 Memory per test file (owner 2026-12-01: "heap should never go to 18 GB")

Every file of the tools lanes and the other console lane runs under a memory ceiling: `tools/drillkit/drill_memory.py` (`-p drill_memory`)
samples, every 0.2 s, the resident memory of the pytest process and of every process it started, and charges the peak to the file it runs
(less what earlier files left in that worker). A file above **2 GB** fails at its last teardown; `tools/drillkit/memory-ceilings.txt` lists
the few files allowed more, each with its measured peak and its holder, a list that may only shrink (cap 4 GB, `test_drill_memory.py`). The
drill writes each lane's peaks to `memory-<lane>.jsonl`; the browser lane records only (its Chromium per worker not yet measured against 2 GB).

What held the memory, and what changed (measured on this machine, three workers a lane):

| Holder | Before | After | Change |
|---|---|---|---|
| `test_sample_docs.py`: four scan workers **forked** from a pytest worker already holding 2 to 4 GB, each counted with the parent's pages | 18.4 GB | 0.50 GB | the workers start fresh (`spawn`); each streams its files line by line (`tools/testdata/sample_docs.py`) |
| a tar member read whole into memory (`feedfiles.Part.open`) | the member's size, twice | 1 MB buffer | streamed through `tarfile` + `gzip` |
| `packgen/var/test_var_data.py`: the VaR generator's three date `Demo`s held at once (800 MB each) | 3.54 GB | 2.23 GB | `make_var_data.LazyDemos`: one earlier date at a time, rows kept as their JSON lines (also `make_testdata --check`, byte-identical) |
| the shared lake's loader JVMs at `-Xmx4g` each, staging pool from `os.cpu_count()` | 8.42 GB at 8 threads | 2.87 GB (6.31 GB at 24) | loader heap 1 GB (its writers stream within half of it), pool from the build's CPU budget (`tools/lake/demo.py`) |
| the tools-b lane (three workers) | 24.9 GB | 10.75 GB | the above |

Every JVM a test or a tool starts has an explicit heap and temp folder: the Maven test forks `-Xmx${drishti.test.heap}` (2g; before, a
quarter of the machine each, about 15 GB, four forks a module) with `-Djava.io.tmpdir=target/tmp`; `ChildJvm` adds `-Xmx256m` and the fork's
temp folder; `java_cmd` adds `-Xmx1536m` unless the caller names one (`DRISHTI_JVM_DEFAULT_HEAP`). `JvmStartsBoundedTest` (poms and test
sources) and `test_java_launch_guard.py` hold it. A Python test session's temp folder is never the machine's `/tmp` (`tools/tmpguard.py`), and
no code names `/tmp` (`test_tmpguard.py`, with its reasoned exceptions). The hand-run benchmarks (`VarScaleBenchmark`, `VarTierBenchmark`,
`ExposureTierBenchmark`) now need `-Ddrishti.test.heap=<their heap>` on the Maven line.

### 3.38 Tests written first, red on purpose (i9b tests-first lane)

The Fable review of the i9b microkernel (blockers B1 to B5) is worked tests first: a test that defines what a blocker's lane must make green is
written and committed before the fix, and it is RED. It is never weakened and never skipped silently:

- `@ExpectedRed(blocker = "B1", because = "...")` (drishti-testkit) names the review's id and what is missing. It carries the JUnit tag `i9b-red`.
- The parent pom's surefire leaves the tag out (`drishti.surefire.excluded` = `timing,i9b-red`), so the build stays green;
  `-Ddrishti.i9b.red=true` runs ONLY the red tests (profile `i9b-red-tests`): `./mvnw -pl <module> -Ddrishti.i9b.red=true test`.
- `ExpectedRedTest` (drishti-it) holds `testing/drishti-it/src/test/resources/expected-red.txt`: every annotated file with its blockers, a ceiling that
  only goes down. The lane that fixes a blocker removes the annotation and the line, lowers the ceiling, and runs the red test green.

The fault engines of the drill (`engine-fault` hangs in `init` or `start` when told and faults an ask as its `fault` parameter says;
`engine-fault-ok` is the healthy neighbour) are built by the test itself (`EngineFaultJar` in drishti-testkit compiles its sources into
`engine-fault-1.0.0.jar` in the test's own folder): a host test (`FaultHome`, drishti-engine-host) or an own packaged server
(`EngineFaultsTest`, drishti-modules-it, listed in `own-test-servers.txt` as boot) drops it into `lib/engines`.
The same server holds the fault modules (`fault`, `faultok`: `ModuleFaultDmod` in drishti-testkit packs them into `.dmod` files in the test's own
`modules` folder) for F10, a route that throws an `Error` (contained, counted, taken out for a 5 s cool-down and back).
`NoFaultEngineShippedTest` keeps the JAR and the modules out of everything the build ships.

## 4. Numbers to hold

| What | Number |
|---|---|
| the browser lane, in the drill, on the release machine | ≤ 20 min |
| the two render suites together (wall time in the lane) | ≤ 8 min |
| one browser file's tests together (unless spread or listed in `tools/drill-budgets.txt`) | ≤ 300 s |
| a fixed pause in a browser test without a reason | none over 100 ms |
| memory | the lane's peak ≤ its workers × 4 GB plus the shared Chromium processes; at most two server JVMs per worker |

## 5. Validation

The plan: the whole browser lane run three times on the redesign, each compared with develop's lane run on the same machine with the
same workers: the same tests pass and fail (each difference listed with its cause), no new flaky test, and the wall time, the
worker-time per file and the memory peaks recorded here and in [BENCHMARK.md section 18](../admin/BENCHMARK.md#18-the-browser-test-lane).

Measured so far, on the release machine while other jobs shared it (load average about 25 on 24 threads):

| Check | Before | After |
|---|---|---|
| the 32 parity tests of the edge cases and captured views (128 pages), one process | 168.7 s | 59.0 s (181.9 s one page at a time) |
| one parity page, one at a time | 1.43 s | 1.16 to 1.24 s |
| one console render page, one at a time (the pack parse fixed) | 2.65 s | 1.14 s, before the signal and the reused contexts |
| both render suites (485 tests), 4 workers, the pack views bound by one server | 2,704 s of work on one worker each | 353 s wall (469 passed, 16 skipped: Sutras the preview does not bind, a stand-in without layout mode) |
| the edge-case and behaviour tests of both render suites | | 56 passed, as on develop |

**The whole lane, three runs** (2026-11-05, the same machine, 163 browser files, 1,625 tests, 9 workers as `drill_plan.py workers`
chose from the memory available with 16 GB reserved; the owner's three-node stack running beside it, no Java verify):

| Run | Wall | Work (files' seconds together) | Slowest files (seconds of work) | Failed | Lowest memory available | Lane's peak |
|---|---:|---:|---|---:|---:|---:|
| 1 | 1,515 s | 13,444 s | render console 1,070, MR cube 738, embed elements 528, render parity 496, page widths 418 | 2 | 12.4 GB | 35.6 GB |
| 2 | 1,735 s | 15,420 s | render console 1,150, MR cube 884, embed elements 558, render parity 551, page widths 481 | 3 | 10.8 GB | 35.9 GB |
| 3 | 1,554 s | 13,848 s | render console 913, MR cube 834, embed elements 569, page widths 472, VaR currency 460 | 2 | 14.0 GB | 36.0 GB |

The last drill's browser lane on develop (by file, 3 workers, beside the Java verify): 3,654 to 3,768 s. Every failure passed when its
file ran alone: the write-back test (also failed in develop's drill), the Drishti\*net stack failover (a navigation under a loaded
machine) and the refresh test (fixed: it read the freshness label after a fixed pause; it now waits for it). The lane's peak at 9
workers was about 4 GB a worker (18 to 19 server JVMs, 81 Chromium processes, 18 pytest processes), so the sizing
budgets 4 GB a worker (`PER_WORKER_GB`). Each drill keeps the previous runs' logs and failure lists in `<data>/drill/runs/<when>/`
(the last 20), so a flake's traceback is still there after the next run. The drill's Java 21 run hides Docker while the browser lane
runs; the containers lane boots the images on the host network beside it (section 3.21), and the container tests (every test class
using Testcontainers), when the diff needs them, run once the browser lane has finished (rule 8).

## 6. Rules for browser tests

`drishti-console/tests/test_browser_rules.py` checks rules 2 to 4 and 11 on the source; a file written before the rules carries its count of
old pauses and starts in the test's `BASELINE`, which may only go down.

1. **Small and independent.** One behaviour per test. A test that needs nothing but per-worker fixtures and can run alone on any
   worker in any order is marked `@pytest.mark.spread` (or the file's `pytestmark`), and the workers share it out one by one.
2. **Spread tests ask only for per-worker fixtures** (`browsers`, `render_site`, `pack_views`, a session fixture of their file) and
   their own function fixtures. A module fixture would start again on every worker the file's tests land on.
3. **No fixed pause over 100 ms.** Wait on the page's settled signal (`await browser_harness.settled(page)`, or
   `page.evaluate("(o) => window.Drishti.settled(o)", {...})` on the sync API) or on the condition itself (`wait_for_function`,
   `wait_for_selector`). A pause that is the behaviour under test (a debounce, a countdown) carries its reason on the line:
   `# wait-ok: <why>`.
4. **Real servers come from the pool.** A fixture that starts one is module- or session-scoped and goes through `wb_live._stack`
   (or a `*_stack` module); nothing starts a server per test. Ask with `shared=True` when the file leaves the server as it found it.
5. **Ports through `scratch_ports.worker_port`**, with a base in the window (17750 to 18999) that no other file uses.
6. **300 s per file.** A file whose tests take longer together is split into spread tests, or listed in `tools/drill-budgets.txt`
   with the reason it cannot be yet; the drill flags any other.
7. **One reload, for one cause.** A page is loaded again only when Chromium cancelled its requests because the network changed
   (`wb_live.should_reload`, once per page); any other timeout is a failure, never retried.
8. **Docker and Chrome do not share the machine.** A Docker container starting or stopping changes the network interfaces and
   Chromium cancels the requests in flight: never run browser tests while the Docker-based Maven suites (the JDBC, MongoDB, Redis,
   Cassandra and Aerospike plugins) or a drill run. Containers on the host's network (`--network host`, as the container smoke test
   builds and runs them) add no interface and may run beside the lane.
9. **Read what the user reads.** Charts are compared by their ECharts option, never pixels; such a test passes
   `animations=False` to the settled wait. A screenshot test waits for the animations (the default).
10. **Start clean.** A test never relies on cookies or storage an earlier test left: the per-worker contexts are reset between tests.
11. **A quick file check is marked `static`** and starts nothing (section 3.11): it asks only for pytest's own fixtures (`tmp_path`,
    `monkeypatch`, ...) and fixtures of its file that do the same, calls no `TestClient`, `create_app`, `_stack` or Playwright, and its
    file imports no browser, stack or `subprocess` helper. The gate runs it before the server jar exists. `test_browser_rules.py`
    checks this on every test marked `static`, the console's and the tools'.

### Running tests from an IDE

A Java test never reads the folder the JVM started in. It asks `TestRoots.repo()` (the repository) and `TestRoots.module()` (its own module),
both absolute (`com.ash.lake.tck.TestRoots`, Drishti Lake's test kit, a test dependency every module inherits). Maven's surefire sets
`lake.repo.root` and `lake.module.root`. Anywhere else (IntelliJ's own runner) they come, in this order, from an explicit `-D`, then the settings file named by
`-Dlake.settings.file=/absolute/path/drishti.ini` ([the format](../admin/CONFIGURATION.md)), then the test class's own code location
(its `target/test-classes` up to the nearest `pom.xml`, and from there to the folder holding `.mvn/`); never the working folder. Nothing needs
setting for a test built by Maven's importer. To pin or override roots once for all tests in IntelliJ: Run > Edit Configurations > Edit
configuration templates > JUnit > VM options: `-Ddrishti.settings.file=/home/me/drishti.ini -Dlake.settings.file=/home/me/drishti.ini` (the server's settings and the test roots). One file per setup works well; `config/settings.examples/test.ini` is a commented starting point. `TestPathsGuardTest` (Java) and
`tests/test_paths_guard.py` (Python) fail on a test that builds a path from the working folder.

**The path guards are release-blocking and run in every gate.** The product's main code and shipped YAML: `tests/test_no_relative_paths.py`
(static: `Path.of`/`Paths.get`/`new File` of a relative literal, `user.dir`, a `"./..."` literal, a relative placeholder default such as
`${x:./config/y}`, a shipped value that is a bare install folder; each finding named file:line, exceptions only in its explained
`ALLOWED`). The tests: `test_paths_guard.py` (static) and `TestPathsGuardTest`, `LakePathsGuardTest`. The launch roots: `LaunchRootsTest`.
The gate (`tools/drill.sh --gate`, and the first stage of every drill) runs the static ones with the quick file checks and the three Java
ones with the rule tests; a new path from the working folder fails the gate.

## 7. Measuring a run

- `DRISHTI_BROWSER_PROFILE=<file.jsonl>`: every page of the render suites writes its phases (page, load, rendered, settled, read,
  release) and every server start its seconds, one JSON line each (`browser_harness.Phases`).
- `python3 tools/drillkit/drill_monitor.py watch --out m.csv --under <pid>` samples a run's server JVMs, other JVMs, Chromium processes,
  consoles and pytest processes with their resident memory and the machine's available memory; `summary m.csv` prints the peaks.
- `pytest --durations=60 --durations-min=5` lists the slowest set-ups (a module fixture's start is its first test's set-up).

## 8. Next candidates

- `test_embed_elements_browser.py` and `test_mr_cube_browser.py`: their stack is built once per file; a session stack per worker
  through the pool would let their tests spread (the MR cube now reads the cached lake, section 3.25).
- The files that start the same signed-in server (`DRISHTI_SECURITY_ENABLED`, the test token secret) could ask with `shared=True` once
  each is shown to leave the server as it found it.

## 9. Manual QA

Beside the automated harness, the manual QA of an installation (deploy, verify every part, the per-OS checklist, a cluster of three, and the
offline rehearsal with your own trade files on a machine without internet access) has one home: [DEPLOYMENT_AND_QA_GUIDE.md](../DEPLOYMENT_AND_QA_GUIDE.md),
with the offline rehearsal in its [section 12](../DEPLOYMENT_AND_QA_GUIDE.md#12-offline-qa-with-your-own-trade-files).

---

*Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
Proprietary and confidential. Unauthorised copying, use or distribution is prohibited.*

## 10. The documentation gates: generated versus hand-written

**Generated (never edited by hand):** CONFIGURATION settings (`settings_catalogue.py`), API_REFERENCE (`api_docs.py`), CLI_REFERENCE
(`command_catalog.py` + a parser dump), FUNCTIONS, Rachana key tables (from the schema), contracts and their examples (`contracts.py`),
guides' data tables (`guide_data.py`), Knowledge glossaries (`knowledge.py`), UNDER_CONSTRUCTION, the docs and tutorial indexes (from
help.yaml), the connector table (from plugin READMEs), the README's numbers (`code_volume.py`), screenshots (`tools/docs/screenshots.py`).

**Hand-written:** the 23 guides, the 22 tutorials, the Knowledge primers' prose, the concepts parts of CONFIGURATION and RACHANA_REFERENCE,
everything internal.

**Gates to add** (in the docs gate beside the existing help, links, rot, placeholders, settings, error-code and image tests):

| Gate | Fails when |
|---|---|
| Feature register | `config/docs-features.yaml` (planned) (feature, guide, tutorial, domain, lenses, budget) and the files disagree; a feature without exactly one guide and one tutorial (or `tutorial: after <release>`) |
| Count caps | guides > 24, tutorials > 23, reference > 10, contracts > 30, knowledge > 5, Help entries > 65 |
| Page budgets | a guide or tutorial over its budget by more than 10% |
| One home for data | a field table or JSON record of a contract kind outside `docs/contracts/` (tutorial outputs excepted) |
| One home for settings, endpoints, functions | a `drishti.*` default, an endpoint table or a function table outside its reference |
| No repeated prose | the same 40-word run in two user documents |
| Stale generated sections | any generator's `--check` |
| Customer text | version history ("since 2.x", "(2.9.x)"), defect words, links to internal docs from Help pages |
| Help is user docs only | a Help entry pointing under `docs/architecture/`; an entry without domain and lens |
| Executable tutorials | a tutorial's command-line block fails against the demo lakes (run once per release before drill 1) |

Gates land first in warn mode and switch to fail at the end of g.

## Connector files of the tests

A connector is defined by its file and nothing else; the server refuses a `drishti.sources.connectors.<name>.*` property or variable. Each folder here is one set: the connector files a test (or the tests listed) copies into its run folder with `ConnectorFixtures.copy("<set>")` and names as `drishti.sources.connectors-dir=${drishti.test.dir}/connectors/<set>`. A file with only `enabled: false` switches a template's connector off; a value only the running test knows is a placeholder `${test-connectors.<connector>.<setting>}` that the test's `@DynamicPropertySource` gives.

| Set | Used by |
|---|---|
| `bi-ai` | BiAiTest |
| `bi-report-api` | BiReportApiTest |
| `business-date` | BusinessDateTest, HistoryApiTest |
| `cache-admin` | CacheAdminTest |
| `calc-api` | CalcApiTest, ColumnarSearchTest |
| `dataset-api` | DatasetApiTest |
| `dist-api` | DistApiTest |
| `exposure-api` | ExposureApiTest |
| `exposure-official-hierarchies` | ExposureOfficialHierarchiesTest |
| `exposure-pre-deal-api` | ExposurePreDealApiTest |
| `field-params-api` | FieldParamsApiTest |
| `finance-lake-off` | ReportApiTest, RegistryApiTest, DerivedKindTest, SimmApiTest, FrtbApiTest (the finance pack's lake connector off) |
| `hierarchy-column-missing` | HierarchyColumnMissingTest |
| `index-reload-admin` | IndexReloadAdminTest |
| `internal-imf-fixture` | a test of its own name |
| `languages-api` | LanguagesApiTest |
| `model-acceptance` | ModelAcceptanceTest |
| `mr-cube-off` | MrCubeOffTest, VarRootNameTest, VarBusyProtectionTest |
| `news-and-markets-sutra-next-equivalence` | a test of its own name |
| `news-in-memory-sentinel` | NewsInMemorySentinelTest |
| `pack-data-api` | PackDataApiTest |
| `panel-provenance` | PanelProvenanceTest |
| `panel-source-budget` | a test of its own name |
| `pick-list-scale` | PickListScaleTest |
| `recent-store-api` | RecentStoreApiTest |
| `statement-api` | StatementApiTest |
| `statement-rows` | StatementRowsTest |
| `trading-sutra-next-equivalence` | TradingSutraNextEquivalenceTest |
| `transform-inputs-api` | TransformInputsApiTest |
| `var-by-attribute-api` | VarByAttributeApiTest |
| `var-currency-ahead` | VarCurrencyAheadTest, VarCurrencyApiTest |
| `var-deleted-date` | VarDeletedDateTest, VarMrCubeApiTest, VarBasketSheetApiTest, VarApiTest, VarPivotApiTest, VarParametricApiTest |
| `var-explain-api` | VarExplainApiTest |
| `var-hierarchy-api` | VarHierarchyApiTest |
| `var-inputs-api` | VarInputsApiTest |
| `var-intraday-api` | VarIntradayApiTest |
| `var-matrix-api` | VarMatrixApiTest |
| `var-mr-cube-cap` | VarMrCubeCapTest, VarStressApiTest, VarWindowApiTest |
| `var-playground-api` | VarPlaygroundApiTest |
| `var-pv-stream` | VarPvStreamTest |
| `var-refusal-remembered` | VarRefusalRememberedTest |
| `var-regulatory-api` | VarRegulatoryApiTest |
| `var-resources-soak` | VarResourcesSoakTest |
| `var-stress-window-api` | VarStressWindowApiTest |
| `var-system-basket-api` | VarSystemBasketApiTest |

<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

# Tests and the drill

How Drishti's tests are run so that their time grows with the machine, not with the number of tests: the browser harness, the
shared lane servers and the one shared lake, the drill's parts and their admission, the memory each test file may hold, the guards that
only shrink, the numbers to hold and the rules every new test follows. The testing architecture as a whole (the test pyramid, the
drill's stages) is in [ARCHITECTURE.md, "Testing architecture"](ARCHITECTURE.md#22-testing-architecture); the drill's every option is
in [DEVELOPER_GUIDE.md section 2.6](../guides/DEVELOPER_GUIDE.md#26-the-drill-toolsdrillsh).

## Contents

Sections keep their numbers; a retired number is not reused.

1. [The problem](#1-the-problem)
2. The design (section 3), in reading order:
   - Browser harness: 3.1 distribution by test, 3.2 per-worker fixtures, 3.3 pages at once, 3.4 the page-settled signal, 3.5 contexts,
     3.6 the render origin, 3.7 the server pool, 3.8 ports, 3.9 worker sizing, 3.13 a component on a page of its own, 3.14 the CSS
     visual check, 3.19 the page walk, 3.20 the visual snapshots, 3.31 another browser engine
   - Servers and the lake: 3.32 lane servers, 3.12 the shared test lake, 3.15 the cached demo lake, 3.23 shared read-only servers,
     3.24 faster server starts, 3.34 browser files with a server of their own, 3.35 tools tests and servers
   - The drill: 3.10 the browser parts, 3.10a the journal and `--resume`, 3.11 quick file checks, 3.16 affected tests, 3.18 the memory
     budget and the Java lanes, 3.21 the container smoke test, 3.22 fix drills, 3.22a reused gate and worker sizing, 3.26 why each
     speed-up keeps coverage, 3.36 parts and admission, 3.37 memory per test file
   - What the drill proves: 3.27 the command sweep, 3.28 the API sweep, 3.29 the release from another folder,
     3.30 the module tests, 3.33 the drop-in test, 3.39 the microkernel guards, 3.40 fault cases, 3.38 red on purpose
3. [Numbers to hold](#4-numbers-to-hold)
4. [Validation](#5-validation)
5. [Rules for browser tests](#6-rules-for-browser-tests), with [running tests from an IDE](#running-tests-from-an-ide)
6. [Measuring a run](#7-measuring-a-run)
7. [Manual QA](#9-manual-qa)
8. [The documentation gates](#10-the-documentation-gates-generated-versus-hand-written)

## 1. The problem

Every page a release adds is drawn by a browser test, often at two widths and in two render modes. When a file's pages are drawn one
after another inside one test, on one pytest worker, the file's time grows linearly with the pages, and the release drill waits for
its slowest file. More workers do not help a file that is one test. The harness therefore has to (a) cut what one page costs,
(b) hand the work to the workers in small pieces, and (c) size the workers to the machine without running it out of memory.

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
of its own (`test_phone_pages_browser.py`: one server, the pages four at a time in one touch context, in four spread shards each under 300 s; the Elements API
reference that once held a shard over its budget is split into pages under the help size budget, `test_help.py`).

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
`DRISHTI_BROWSER_PAGES_AT_ONCE`) bounds the pages a worker has open.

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

### 3.5 Contexts reused, reset between tests

`Browsers.page(width)` lends a browser context of that width from a pool and resets it when the test hands it back (every page closed,
local and session storage cleared, cookies cleared, the phone display's *show everything* cookie set again): the next test starts as on
a fresh context, with the HTTP cache warm. A page whose requests Chromium cancelled because the machine's network changed
(`net::ERR_NETWORK_CHANGED`: Docker starting or stopping a container) is loaded once more with the device cookie cleared
(`browser_harness.open_settled`, through `wb_live.should_reload`); any other failure is the page's own.

### 3.6 The render origin over HTTP

The parity suite draws pages on a made-up origin. `render_harness.SiteServer` answers it over HTTP on the worker's scratch port; the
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
a console and a data folder per worker. Users share a server in
production too, so the lane also tests that one person's session never leaks into another's.

- **Who shares.** One common server per lane, started from the lane profile (`tools/lane_profile.py`):
  `wb_live.lane_stack(tmp, profile="auth")` (the browser lane's; `in-tree` and `var-all` are the second server's profiles) takes a profile name and nothing else (settings, a heap or a folder of a file's own are
  refused). `live_console`, every `_stack(tmp, {})`, every `shared=True` stack whose settings are the profile's own and
  `rupaka_report_stack.ReportStack` (the BI report files, their own content added under their own names) land on it. A file whose console reads
  this process's environment (the designer's switch) asks `own_console=True`: a console of its own in front of the lane's server. A file
  that starts a server of its own is listed with its reason in `drishti-console/tests/own-browser-servers.txt` (guard: `drishti-console/tests/test_own_servers.py`,
  a ceiling that only goes down; section 3.34).
- **How.** The first process that asks starts the server and the console (a process of its own, `lane_console.py`), each in a session of
  its own, under a file lock in the lane's folder, seeds the cast (the BI people and one user a worker) and writes `state.json` (pids,
  URLs, folder); every other worker attaches (a file named after its pid under `attached/`). Heap: `DRILL_TEST_SERVER_HEAP` (default 8g).
- **Sign-in on, one user a worker.** The server runs with sign-in on; each worker signs in once as its own user `t-<lane>-<n>` (an administrator):
  every browser context starts with that session (`wb_live.worker_cookies`, added by conftest and `browser_harness`), and its urllib calls
  to the lane's console and server carry the session and a token. A page that opens the sign-in form drops the worker's session first.
  Each worker's designs count against its own user's limits; every item a test makes is named with `browser_harness.unique(request, name)`.
- **No orphans.** A watchdog per server (`lane_servers.py watch`) stops the server and the console once no attached process is alive and
  the drill's holder (`DRISHTI_LANE_HOLDER_PID` with `DRISHTI_LANE_HOLDER_KIND=drill`, the drill's shell; any other holder pid is ignored) is gone; a worker killed outright is pruned by its pid. The last
  worker out stops them at once; the drill stops every lane server at the lane's end (`lane_servers.py stop <dir>`).
- **The shipped-config window (the pristine phase).** S1 shows what a customer sees only until a test saves something on it, so the window is ordering, not a second server and not a product hook: the gate warms S1 (nothing saved), `E-pristine` (`-m pristine`: the walk and the snapshots) runs first, and every other S1 client (E-console, E-java, P-console, P-java, X-console) is `after=("E-pristine",)` in `drill_parts.py` (a test guards it); the own-slot parts use servers of their own. A pristine test that differs only because of state a test saved is a part-order bug, never a golden to re-record.
- **No server outlives its run.** The process that attaches lets go at exit, at pytest's session end (the harness plugin) and on SIGTERM, SIGINT or SIGHUP; the watchdog is given the server's pids and stops them when the registry folder is deleted; the drill monitor (`drill_monitor.py guard`, every 30 s) stops, by process group, a `work-N` server whose folder is deleted and a watchdog whose registry is gone.
- **Idle servers are reaped (item 34).** The session end is the harness plugin's `pytest_sessionfinish` (the console's conftest imports it; it also removes the temp folder), so a pytest run lets go of its servers, with `-n 0` and `-n 2`. A lane shell's pid never keeps a server up (only the drill's holder does). `lane_servers.py reap [<registry>...]` and the drill monitor stop a server no live process is attached to whose starter is gone, whatever its folder. A second run of the lane attaches to the running server of the same key (the registry's lookup). Tested by a real pytest run (`tools/test_lane_servers.py`).
- **Evidence kept on stop.** When a lane server is stopped, its `server.log` and its `heap-evidence*.json` are copied from its work folder to `<bench scratch>/i9b-evidence/<server>/` (`lane_servers._save_evidence`; it never raises), so a failed run's heap and log survive the lane folder's removal.
- **The serial group.** A test that changes server-wide state on the lane's server (module or mnemonic switches, admin settings, users and
  roles, lake data others read, the signed-out user's page customizations, edition, connectors) is marked `serial`. The drill runs the lane
  with `-m "not serial"` on its workers, then `-n 0 -m serial` on the same server (`DRISHTI_LANE_DIR` is the lane's folder for both runs);
  each restores what it changed. Today: `test_designer_browser.py`, `test_refresh_browser.py`.
- **Own servers, on purpose.** A set-up no other file shares keeps its own server: another environment (packs, offline, a lake of its
  own, sign-in with the cast of users a file makes), a `work` folder of its own, the `*_stack` modules (BI, news, Drishti*net cluster,
  embed, artifacts), the release from another folder (3.29). A file that can take the default set-up uses the lane server. Each is listed
  with its reason (section 3.34).
- **The read-only guard** (3.23) needs a server no one else writes to: it runs only with `DRISHTI_LANE_SERVERS=0` (every caller its own
  server, as before).
- **The drill's registry** (lanes share servers and lakes, as in production). `DRISHTI_SERVERS_DIR`
  (exported once by drill.sh, holder its pid) is the one registry of every lane, pytest and Java alike; else `DRISHTI_LANE_DIR`, else the
  run's own folder. A profile's server is keyed by the profile, the exec jar's digest and the lake's hash (`lane_servers.profile_key`).
  A server a test must have to itself takes one of three slots first (`lane_servers.slot("own", 3)`; Java: `PackagedServer.ownSlot`),
  POSIX record locks on `<registry>/slots/own-<i>.lock` that Python's `lockf` and Java's `FileChannel.lock` both honour.
- **Java test JVMs share them too.** `PackagedServer.shared(Profile)` in testing/drishti-modules-it asks
  `lane_servers.py ensure --key <profile> --attach-pid <jvm> --attach-pid <maven> --cmd-file <json>`: under the registry's lock it starts
  the server from the command file (the exec jar, the whole environment, what its work folder links and copies, its health paths)
  unless a live, healthy one runs, attaches the fork and the Maven run that forked it, and prints the state. Surefire keeps a JVM per
  class (`reuseForks=false`); the server outlives a fork, never the run, and the watchdog reaps it after a killed fork. Two Java
  profiles: `open` (sign-in off, the release defaults) and `in-tree` (the second server's profile). Every Java server, the profiles'
  and the own ones, reads the ONE shared lake (`var_stack.shared_cache_folder()`); official results go to the server's own folder, the
  lake is never written; only the speed checks copy a lake of the committed dates to load more into it. A handle over the shared lake
  speaks the committed data's dates (2026-09-28 to 2026-09-30; the lake holds them moved to end on 2026-11-06). A class with its own
  server is listed with a reason of a fixed vocabulary in `testing/drishti-it/src/test/resources/own-test-servers.txt`
  (`OwnTestServersTest`, a ceiling that only goes down; section 3.34).
- The drill's browser lane runs with `-vv`: a run killed half way still names every test it started.
- **The timing tests run alone.** A Java test that measures time or counts the JVM's threads is tagged `timing`: the parent pom leaves it
  out of the parallel forks and runs it in `timing-budget-tests` (one JVM, after the module's other tests) in the modules that set
  `drishti.timing.skip=false` (drishti-api, drishti-engine). The drill's Java lanes pass `-Ddrishti.timing.skip=true`, and the Java verify
  runs `test-compile surefire:test@timing-budget-tests` once every other lane of the drill has finished: a budget on a loaded machine
  measures the load.

- **A refused module fails the run.** After a packaged server is ready (an own one, or attached to a lane's), `ExpectedModules` reads its log: a `module refused:` line of any
  module of the install's packages (or of `-Ddrishti.test.expect-modules=a,b`) fails the test class with the refusal's reason; the product start is unchanged.

### 3.8 Ports

`scratch_ports.worker_port(base)` gives each worker a block of its own: the base plus 1,250 per worker. Every base lies in one window
(17750 to 18999), so no two workers' ports can meet whatever the bases; the last block ends below Linux's ephemeral ports (32768),
which allows 12 workers (`scratch_ports.MAX_WORKERS`). `tests/test_scratch_ports.py` checks every base is in the window, used by one
file, and written with the offset.

**A port block per part.** The drill runs several pytest sessions at once (its parts), each with its own
`gw0`, `gw1`, ...: `DRILL_PORT_BLOCK` (set by the drill per part) is the session's first block, so a part of 4 workers from block 0 and one
of 3 from block 4 never meet. The parts running at once share the 12 blocks; a worker past the last is refused, never given a port in the
ephemeral range (`test_two_parts_at_once_take_disjoint_blocks`).

### 3.9 Worker sizing

`tools/drillkit/drill_plan.py workers`: the memory available (`MemAvailable`) less what runs beside the lane (in the drill: the Java
verify's 20 GB and 4 GB to spare; the other lane is not reserved, it ends in about five minutes, before the browser workers peak, and
the memory floor `DRILL_MIN_FREE_GB` holds a test back while memory is short), divided by one browser worker's budget (3 GB: its Chromium,
its stand-in console, its session server's JVM and the JVM of the file it runs; section 3.18), at most the CPU threads less two and at most 12 (the
ports), at least 1. `DRILL_BROWSER_WORKERS` overrides it, and caps the workers of every browser part (a part below the cap keeps its width; `DRILL_PART_<NAME>_WORKERS` wins for one part).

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

**A Java part's verdict is its reports', never Maven's exit code.** Its Maven runs go on past a red module (`-Dmaven.test.failure.ignore=true`
with `--fail-at-end`), so a red module never skips the tests of the modules that depend on it. Maven then ends 0 over red tests and only a broken
build makes it fail; the part is red when `drill_journal.py java-red` finds a failed test in the copy's Surefire reports (a module at any depth;
a test that failed once and passed on its rerun is a `<flakyFailure>` and green), finds no report at all (no test ran), or finds Surefire's
fork timeout in Maven's output (`data/drill/maven-<part>.log`: with test failures ignored a killed fork is only logged, and its class may leave
no report).

A resume at a **newer commit** (a fix was committed) does not start from nothing and does not trust a green test whose code changed: the lines
of the journal's stamped commit (the newest line not of this commit) are carried over (`drill_journal.py rebase`) only when every change since
then is console code, tools, documents or a test source. Any other change (Java main sources and resources, a pom, the build, a module's
files, configuration, test data) drops every line: every part runs again. Within that fine selection `affected.classify` decides, the one
map of `--affected`: every console or tools test file `tools/drillkit/affected-map.txt` (or the file's name) ties to a changed path, the docs
and help tests for a document, every test of a Java module whose test sources changed, every test of an area when the change is shared
infrastructure or no test names it. Pytest test files are left out of the diff: their own key already reruns them. The failed lines never
carry over, and a stamped commit git does not know carries nothing over. `DRILL_JOURNAL` names a journal outside the data folder (the release
proof keeps one per release and inputs).

**Resuming one part** (`--resume --parts X`): a part whose every test already passed at this commit prints `nothing left to run at this commit` and
ends with exit code 0, whatever its kind (Java classes, pytest files, the anywhere and tools parts). The run's verdict is that of the parts it was
asked to run and the gate; the parts it did not run are never counted, but the journal's still-red ones are named at the end
(`parts not run here that are still red: ...`, `drill_journal.py red`). A full drill's verdict is unchanged. The Java parts that compile or
package in their own copy (the Java parts and the containers part) share the one Maven repository and the gate's jars with the Java parts that only run
Surefire, so admission (`drill_admit.java_clash`) never starts one of them while another Java part runs, and starts no Java part while one of them runs.

**Pre-flight checks** (`tools/drillkit/drill_readiness.py`, before the gate and, for the built artefacts, after it; a dry run prints every
verdict): pyarrow importable in the drill's Python (`PythonOnWorkersIT` skips green without it); every BOM the root pom imports (tools-bom and
the like) in the drill's Maven repository, offline; at least 10% of the disk free (the packaged servers' `DRS-5218` guard) and the `*-m2` copies of
other lanes under 20 GB together; `DRISHTI_LOCAL_MAVEN_REPO` set; no listener on the fixed cluster ports 18783-18785 (`ss -ltn`); after the gate,
`lib/drishti-server-<revision>-exec.jar` as `tools/javacmd.py server_jar()` expects it and `modules/*.dmod` with `first-party.yaml`. A failure is
one line with the fix. The drill holds `flock $DRILL_PORT_LOCK` for its whole run (`DRILL_PORT_LOCK_WAIT=<seconds>`
queues behind another drill instead of refusing).

**The journal keeps 0 lines** for a first run, a fresh data folder, a deleted journal, or when `rebase` drops every line (all failed, or all
reached by changed main sources). The run is then a full run whatever its flags say: nothing is skipped. Right after `prune` the drill prints
`drill: journal: ...` (`drill_journal.py status`): "EFFECTIVELY A FULL RUN" when no test passed at this commit or the run is not `--resume`
(a part shed during the run still resumes from the lines it wrote), "this is a RESUME" with the count of skipped tests otherwise.

**Pre-flight** (`tools/drillkit/drill_preflight.py`, before the gate; the drill never stops a process itself). It **refuses to start**, naming
what it found: a JVM the drill did not start and that is not the owner's stack (lane builds and tests beside a drill; IDEs and container JVMs
are ignored, `DRILL_ALLOW_JVM_RE` names more), a running `heavy.sh` job (a held slot of `~/.cache/drishti-lanes/locks`), the desktop indexer
`localsearch-3` active or not masked. `--mask-indexer` (`DRILL_MASK_INDEXER=1`) masks it for the run (`systemctl --user mask --runtime --now`)
and the drill's exit unmasks it, only when this run masked it. When all is clear it cleans: `data/tmp/<part>-*` (`dropin-*`, `anywhere-*`,
the job parts' scratch folders, which source scanners read), this tree's `drishti-test-tmp-<tree>` beside the lanes when no process uses it,
and untracked `*-dev` folders under `vendor/drishti-elements` and `render`. The Java source scanners (`TestPathsGuardTest`,
`NoModuleScanGuardTest`, `SharedToolsGuardTest`) read git-tracked files only (`TrackedFiles`), and `data/` never in a tree without `.git`.

**Shed parts retry.** A part the monitor sheds is stopped by its group and queued again behind the parts not shed; it starts once the monitor
admits and room is left, up to `ADMIT_SHED_MAX` times (default 3) before it ends "shed". Each retry resumes from the journal.

### 3.11 Quick file checks

A check that only reads the repository's files (a guard, a lint, a registry or a generated document that must be current) needs no
server, console or browser, and takes seconds. It is marked **`static`** (`pytestmark = pytest.mark.static` for a whole file,
`@pytest.mark.static` for one test; the marker is registered in the root `pytest.ini`) and runs in the drill's **gate**, beside the
static scripts and the Java build, so a mistake it finds stops the drill in the first minutes instead of failing a lane an hour later.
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
`test_branding_guard.py`, `test_under_construction.py` and `test_rupaka_no_browser_compute.py`; in the tools, `test_readmes.py`,
`test_pack_guides.py`, `test_run_configs.py`, `test_launchers.py` (the launchers are what their table generates: the launcher guards), `test_exports_offer_jsonl.py` and `test_knowledge_pages.py`. The docs checks
(`test_docs_*.py`, `test_help*.py`, `test_tools_guide.py`) were already in the gate's docs job, and the licence headers and the
generated documents in its static job.

### 3.12 The shared test lake

Every console and browser test reads the **one** shared lake of section 3.15, read only. A run looks it up once
(`browser_harness.shared_once`) and every file asks it through `var_stack.shared_lake(tmp_path_factory, needs=...)` (`needs`: a table it
reads, checked) or `var_stack.shared_folder` (the lake and the connector files the build wrote beside it). No test builds a lake of its
own, asks for a subset (`--only`), copies it or names the Python writer. A server over it writes to its own folders
(`var_stack.own_folders`). A server over it runs with its "today" at the
lake's last date (`var_stack.SHARED_TODAY`: `DRISHTI_BUSINESS_TODAY`, the setting `drishti.business-date.today`): with the clock's today a
snapshot read looks back at most its connector's `lookback-days` (10) for the newest date, so a live read would find nothing from the
eleventh day. `var_server` sets it; a file that starts its own server over the lake (`shared_connectors`) passes it too. A server over it
that names its heap asks for at least `var_stack.VAR_HEAP` (1536 MB, `var_server`'s default), because the lake holds every dataset.
`tests/test_lake_builds_cached.py` (a quick file check) fails a file that does otherwise and is not parked.

**Tests that write to a lake.** A test that has to write to a lake (a build, an append, maintenance, a lake of its own, a variant) writes only under its own `tmp_path` / `mktemp` folder or the lake cache's own folder, never into the shared lake
(Banking's `trade_grain_stack.py` builds its copy once per source hash in the cache). These files are listed in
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
`tools/dev/css_visual_check.py run --before <base checkout> --after . --out data/tmp/cssvis/out` takes ten screens (landing, Pivot, a BI report, Build home, Admin, Help, and landing and Help at phone width, among others) in every theme of `drishti_tokens.css`
from both checkouts against one scratch server (so both read the same data: a lake built once under `data/tmp/cssvis/`), and
compares them pixel by pixel (a per-channel difference of 2 on at most 0.05% of the pixels counts as anti-aliasing). It prints a
screen × theme table, writes a diff image for each picture that differs and exits 1 when one does. The theme is set as the app sets
it (`localStorage 'drishti.theme'`), the pictures wait on `Drishti.settled()`, and parts that change on their own (the clock, the
paint timings) are masked.

### 3.15 The cached demo lake

This is the **shared test lake**: the full demo lake of the saved test data, every dataset, ending `AS_OF` of `tools/lane_profile.py`
(2026-11-06, fixed so the visual snapshots and the walk's pages are the same every day), .

`tools/drillkit/lake_cache.py` builds a demo lake once per hash of what makes it: the committed test data, its generators, the lake code and the pack
definitions (the working tree's edits included). Section 3.12 says how tests read it. The lake is under `<cache>/<hash>/`, where `<cache>` is `DRISHTI_LAKE_CACHE`, else
`<data>/tmp/lake-cache` (a drill keeps the newest three hashes). Set `DRISHTI_LAKE_CACHE` to one absolute folder for every checkout, worktree
and drill on a machine, so the shared test lake (section 3.12) is built and kept once; a fresh clone without it uses its own `data/tmp/lake-cache`. Every test stack and check reuses it across runs; a build runs under a lock held across
processes, so workers wait for it rather than repeat it. The build is `lake demo`'s default writer, the parallel Java loader of the exec jar. The hash covers what
shapes the lake: the committed data and generators, the lake code, the loader host's source (`lake/drishti-lake-host/src/main`), the pinned Lake version and
wheel digest, and the build options in the lake's name (last date); never the bytes of a built jar, so rebuilding one commit finds the same lake. A
build's own output, with the time of every table group, is kept as `BUILD.log` in the lake's folder, beside `delta/`.

**The gate's lake step.** `tools/drill.sh` builds or finds the ONE shared lake (`lake_cache.py shared`: every dataset, ending 2026-11-06; the lake of `var_stack.shared_cache_folder()`, which the page walk of `container_smoke.py` reads too, not a subset of its own) alone, after the
gate's build and before any lane. The build's CPU budget is `DRISHTI_LAKE_BUILD_THREADS` (a drill sets it from `DRILL_LAKE_THREADS`, default every CPU; unset
outside a drill the build uses the machine's CPU count): `lake demo` runs `budget / 2` build processes (at most six), each with ONE loader JVM that loads every table it takes (`DrishtiLakeCli serve`: a job a line, a table a job; never a JVM a table), and `budget / jobs` writers each; the groups are taken largest first. Then the
drill sets `DRISHTI_LAKE_NO_BUILD=1`: a lane never builds a lake, `lake_cache.demo_lake` raises when its lake is not built, and a console lane
checks (`lake_cache.py check`) at its start and fails loudly when the shared lake is missing.

The Java resolver's answers that the tools read (`tools/resolved.py`) are cached by their inputs under `<data>/tmp/resolved`, or under
`DRISHTI_RESOLVED_CACHE` when it is set. The console tests' and the tools tests' `conftest.py` set it to the test run's own temporary folder
(removed at its end), and `tools/drill.sh` exports it as its own `<drill tmp>/resolved` for every tool, test and lane it starts (the
gate's `--check` generators too), so neither a test run nor a drill writes under the repository's `data/`, which the drill checks is
left unchanged.
`python3 tools/drillkit/lake_cache.py build --only <dataset> --as-of 2026-09-30` builds or finds one and prints its path.

### 3.15a The store stack: the whole stack on every store

The stack does not belong to Delta. `python3 tools/drillkit/store_stack.py run --store <delta|iceberg|postgres|aerospike> --work DIR [--compare DELTA_RUN_DIR]`
runs it on one store:

1. **The lake files of the store.** The lake file decides a table's store and the one plugin reads it, so the stack of a store is `config/lakes` with
   `demo.yaml` made a lake of that store (`tools/lake/storelakes.py`): a folder store changes every `format:` (plain files is no store of a stack: a lake file cannot say it); a database store (PostgreSQL, Aerospike) has a
   `database:` block (its password is named by an environment variable, never held), no root and no table uri. The database is a throw-away container started
   and removed by its id by the harness.
2. **The shared lake of the store.** `APP_TEST_LANE_STORE` (and `APP_TEST_LANE_STORE_CONNECTION` for a database) makes `lake_cache.py` build the lake of that
   store: the name and the hash of the lake cover the store, so each store has a cached lake of its own and Delta's is unchanged; the lake files stay in the
   cached folder and `lane_profile.env` gives them to every lane server (`LAKE_LAKES_DIR`).
3. **The checksums.** One server over the lake is asked for every table's rows per business date (the checks of `tools/lake/stack_parity.py`); they are written to
   `checksums.json`. `--compare DIR` requires every table, date, row count and digest to equal the Delta run's: no tolerance, the first difference is printed
   and the exit code is 1.
4. **The contract.** `pytest -m store_stack` runs the files named in `tools/drillkit/store_stack.txt` (`harness_plugin.mark_store_stack`): tests that read the
   lake and keep nothing of their own. A contract test red on one store is a defect of that store, never a test marked per store or a file left out.

`summary.json` holds the store, the stores the lake files name (a run on a store whose lake files name no table of it fails: no vacuous pass), the seconds of
each phase, the tables, dates and rows, and pytest's counts.

### 3.16 Affected tests

For a builder's iterations: `tools/drill.sh --affected [--base REF] [--dry-run]` (`tools/drillkit/affected.py`, default base `origin/develop`, working-tree
edits included) runs only what the diff can reach: Java from the poms' module graph (the changed module and every module that depends on it; a change only
under `src/test` stays in its module), the console and tools by `tools/drillkit/affected-map.txt` and the test files' own text. It is conservative: shared
infrastructure (the build, the harness, `drishti-common`, `drishti-api`) selects everything, and a file it cannot place selects more, never less. It waits
for 20 GB free before it starts. It does not replace the gate before a merge or the release's full drill.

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
unpacks them under `DRISHTI_WEBKIT_LIBS` (default `<user cache folder>/drishti-lanes/webkit-libs`), and gives the browser `LD_PRELOAD` of those files and
`PLAYWRIGHT_SKIP_VALIDATE_HOST_REQUIREMENTS=1`. `python tools/browser/webkit_env.py --check` says whether WebKit can start. The Playwright
version must match the installed browser build (`playwright install webkit`).

The embed browser files (`embed_stack.py`: Chromium, Firefox and WebKit each) start WebKit through the same helper. An engine that still cannot
start fails in a drill and skips elsewhere with the reason and what lifts it (`testenv.missing`). The skips that remain are platform limits, each
saying what lifts it: a port in use (stop what listens), the framework builds not fetched (`fetch-vendor.sh`, needs the network), no Flight server
(`DRISHTI_FLIGHT_URL` and a token: the heavy run's server) and a missing `pyarrow`, `pyarrow.flight` or `cryptography`.

The BI browser stacks (`rupaka_live_stack.py`, `rupaka_report_stack.py`, `rupaka_gov_stack.py`, `rupaka_stack.py`, `embed_stack.py`, `dist_stack.py`, `alerts_stack.py`) run on the stock packs
only (`core`, `market_data`) and the lane fixture (`tools/lanefixture/`: the connectors' kinds as the pack `test-trades`, a model, a table, a report, and the live bond
and FX content of the live stack). What exercises an application's own packs lives in that application's tests.

### 3.18 The memory budget and the Java lanes

The browser lane's workers are sized for 3 GB each; below the memory floor (`DRILL_MIN_FREE_GB`, default 6) a test waits to start, up to five minutes, so the workers
ease off at the Java lane's peak. The Java lanes (`java`, split as `java-core` and `java-it`, and `java-docker` for the Testcontainers run) compile and run every test on Java 25, the JDK pinned by `DRILL_JAVA_HOME` (default `/usr/lib/jvm/java-25-openjdk-amd64`).

### 3.19 The page walk

`drishti-console/tests/test_page_walk_browser.py` (helpers in `page_walk.py`) runs in every drill's browser lane, in the **pristine phase**
(marked `pristine`, with the visual snapshots: the drill runs `-m pristine` first, before any other test has saved anything on the server).
On the lane's common server S1 (`tools/lane_profile.py` `auth`: the ONE shared lake with its connectors and its own lakes, every pack of the
default distribution, the lenses beside the default ones, the data inbox on), signed in as the worker's user (an
administrator), it opens:

- every page of `config/sitemap.yaml`: each menu item (an item with only a command opens `/go?q=<command> <GO>`), the in-context pages, Help's
  sections and a few pages with a demo id, in four shards (`SHARDS`, every fourth page each), one `spread` test
  each, so four workers walk side by side;
- every link the top bar draws, in the full product and inside each lens, that the first walk did not open, and each lens's own home.

A page fails on a 4xx or 5xx answer, a server error page (an alert naming a `DRS-5xxx` code or a server error), a browser console error
(a Content Security Policy refusal names the script and line), an uncaught exception, a failed request (a file answering 4xx or 5xx, an
`/api/` call answering 5xx; an `/api/` 4xx is the page's own answer, such as no data for the date), an empty main area, or taking longer
than the budget to open and settle (`DRISHTI_PAGEWALK_BUDGET`, default 10 seconds, the tests' page-load budget; a page over it is opened once more and fails when slow
twice; pages slow only on their first open are printed). A page of an engine switched off on this server (404, "is not running on this
server") is gone by design and only counted. One failure lists every faulty page and every slow one, slowest first. `page_walk.py` keeps
two short lists, each entry with its reason: `KNOWN_FAULTS` (reported, not failed, until fixed) and `SLOW_ALLOWED`. The walk's stack runs
the data inbox, so Admin → Data loads → Inbox and Upload are opened too.

The layout checks open the key pages (Home, the Pivot, the BI designer, Forms, Admin →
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

`drishti-console/tests/snapshot_pages.py` lists the key pages (`KEY_SNAPSHOTS`: Home and each lens's Home, the World page, the Pivot, a BI report, Forms,
Curves, FUND, USEQ, Connectors, Data loads, Upload, Data bindings, Cluster → Modules, Modules, Deploy, White label, Help, the Elements
gallery and its Playground) in six groups (`GROUPS`: home, world, pages, data, admin; each file under 300 s), each captured by a file
of its own (`test_snapshots_<group>_browser.py`, marked `pristine`) at 1366 and 1920 px, dark and light, on the lane's common server, and
compared with its golden image in `drishti-console/tests/snapshots/<page>/<width>-<theme>.png` (helpers in `snapshots.py`). The group files
run side by side on the lane's workers. `test_snapshot_groups.py` (a quick
file check) holds the split honest: every key page in exactly one group, every group its own file, every golden a key page's.

- **Captured when drawn.** A page is captured once it says it has drawn: its settled signal (`Drishti.settled`: every chart drawn and its
  animation done, every grid drawn, no request of the page's own unanswered, the page quiet for 300 ms; section 3.4) and the page's own
  ready mark where it has one (a page's `data-painted` or `data-state`); a second capture right after must agree. Only
  a page that never settles, or whose two captures differ, falls back to captures a second apart until two agree; each file prints how
  many pages went each way. drishti-grid marks its scroller `data-dg-drawing` from a change until the frame that draws it, so a grid
  half filled is never read.
- **Deterministic.** The walk's lake ends on a fixed business date (`SNAPSHOT_DATE`), so figures and dates never move; its server has opened
  nothing before (no recent pages, no workspaces); animations and transitions are off, the caret hidden, fonts (vendored) loaded, the scroll at
  the top; the business date is picked (`/asof`), pages that draw late are waited on (`wait`, their own drawn state; never network idle, which a page's open live channel never reaches), and the captures start once every connector of the server is past its start (none starting or retrying, the list unchanged on three asks: `test_page_walk_browser._connectors_settled`); the live clock, the date box, Home's fact of the day, the timings and data versions (a hash of the lake build), a search's time taken, the inbox's facts and anything marked `data-snapshot-mask` are covered, timings replaced by a dot, the checkout's folder, the test's scratch folders and the real day's date and time (local or UTC) by fixed words (`snapshots.MASK`, `snapshots.QUIET`, and per page `mask` in `KEY_SNAPSHOTS`).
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
- **The drill** lists every changed page from `<data>/drill/snapshots.jsonl` and the goldens refreshed in the commit under test. A changed
  page fails the drill unless its golden was refreshed in the same commit; the drill never refreshes them (`--update-snapshots` fails under it).

Refresh the goldens deliberately, look at them, and commit them with the change that meant them:

```bash
python3 -m pytest -q drishti-console/tests/test_snapshots_home_browser.py --update-snapshots   # one group
python3 -m pytest -q drishti-console/tests/test_snapshots_*_browser.py     # compare, every group
DRISHTI_SNAPSHOT_ONLY=<page>,<page> python3 -m pytest -q drishti-console/tests/test_snapshots_pages_browser.py --update-snapshots   # some pages
```

### 3.21 The container smoke test

The drill's containers lane (`tools/drill.sh containers`, `tools/drillkit/container_smoke.py run`) proves the images as shipped: it builds the
server and console images from `deploy/docker/` (the gate's jar inside), boots the server over the page walk's cached lake (read-only
mount, capped at 3 GB so the image's `MaxRAMPercentage` applies) and the console in front of it, and checks the server's health (liveness
and readiness UP), and console pages through Chromium (each answers 200, settles and raises no page error). Both build and run use the
host's network: no bridge and no virtual interface comes or goes, so the browser lane beside it never sees the network change (rule 8),
so the lane need not wait for the browser lane. About a minute with the images' layers cached (the console's Pyodide layer is fetched
again only when its fetch script or the vendored libraries change).

**How it keeps coverage.** What only containers can show (an image that does not build, a server or console that cannot start in its
image, a wrong entry point, a missing file in the build context, a JRE module the code needs) fails the smoke test, which runs in every full
drill and in every fix drill that touches the console, Java, `deploy/docker/` or the shared folders. The full in-container suite (every Testcontainers
test: the JDBC, MongoDB, Redis, Cassandra, Aerospike, Kafka, RabbitMQ, ActiveMQ, Iceberg, S3 and identity stores against real brokers)
still runs, after the browser lane with its copy built while it runs, whenever the diff since the last release (`origin/main`) touches
what it proves: the Dockerfiles or the build context, a pom (the JDK version, a native library, an image version), the Maven wrapper,
the native maths (`compute/drishti-compute`'s `linalg`), `.java-version`, the image's entry point, or any module with container tests (`container_smoke.py full-needed` prints why;
`DRILL_CONTAINERS=full` forces it, `smoke` skips it). `tools/drillkit/test_drill_lanes.py` checks that choice.

```bash
python3 tools/drillkit/container_smoke.py run          # build, boot, check (about a minute when cached)
python3 tools/drillkit/container_smoke.py full-needed --base origin/main          # would the full in-container suite run, and why
```

### 3.22 Fix drills

`tools/drill.sh --fix` is the drill after a failed one. Every part (section 3.36) that passes records the commit it passed at in
`<data>/drill/lanes-state.json`, keyed by part; a console part that fails records the files that failed (a part stopped by another's failure,
or refused at its start, records nothing). A part is reached through its from-lane (`drill_parts.py`: E-console's is `browser`, N-java-1's
`java-core`), so the lane rules below hold for parts unchanged. A fix drill runs the gate, then (`tools/drillkit/drill_lanes.py fix --parts`):

- every part that has not passed at an ancestor of HEAD (a pass on another branch does not count);
- every part whose from-lane a path changed since its last pass can reach (`LANE_RULES`): the drill itself, `config/`, the test data, the shared
  libraries and the console's own code reach every lane (Java and tools tests read the console's files); Java, poms and resources reach
  every lane that starts the jar; documents reach the lanes whose tests read them; the console's tests reach the console lanes;
  `deploy/docker/` reaches the containers; **a path no rule names reaches every lane**;
- for a console part that failed in some files: those files, plus every console test file the changes since can reach
  (`affected.py`, which selects the whole lane for any path it cannot place).

It never skips a lane the commits touch; it pushes like a full drill when everything it ran passed. The release drill is the full one.
`--lanes browser,java` (or `--parts E-console,N-java`) runs the gate and the parts of those lanes, or those parts, to verify (no push). `tools/drillkit/test_drill_lanes.py` holds the rules to
this: an unknown path reaches every lane, a pass on another branch does not count, an unknown diff reruns the lane, every lane name is
the drill's.


### 3.22a Reused gate, staged lanes, worker sizing

- **Reused gate.** When the gate passes it writes `<data>/drill/gate-passed.json` (the commit). `tools/drill.sh --lanes a,b` skips the gate, with
  one line saying so, when the marker names HEAD, no tracked file is changed, and the server jar (`lib/`) and the modules the gate built are
  still there (`tools/drillkit/gate_marker.py`); `--regate` runs it anyway. A full, fix or docs drill always runs the gate.
- **Parts, not lanes.** After the gate the drill runs its parts through one admission loop (section 3.36). A part's priority on the machine follows its kind: the Java parts at nice 10 (their forks inherit it), the
  fillers at 5, the rest at 0.
- **Worker sizing.** Each part carries its workers (pytest workers or Java forks) and with them its threads and GB (`drill_parts.py`;
  `DRILL_PART_<NAME>_WORKERS` scales a part, `_THREADS` and `_GB` set one). The light drill keeps `DRILL_OTHER_WORKERS` and
  `DRILL_TOOLS_WORKERS` (by the machine: other `max(2, CPUs/4)`, tools `max(2, CPUs/6)`).
- **The tools' parts.** Each is one pytest session under pytest-xdist (`--dist loadfile`, the files longest first by the recorded durations,
  `drill_plan.py order`); every test writes to its own `tmp_path`, so a test that is not parallel-safe is fixed, never serialised.
- **Budgets.** Each part has a wall budget (`drill_parts.py`; the drill names every part over it at the end, a report, not a failure; the
  drill's total stays `drill_plan.py budgets`, 3000 s). The threads and GB are budgeted by window (`drill_plan.py windows`, section 3.36):
  over 20 threads, 40 GB, or 5 server JVMs (6 in a window with no browser part) the drill refuses to start, and `tools/drill.sh --plan` prints the parts and the windows and runs nothing.
- **The Java parts.** N-java-1, N-java-2, E-java, P-java, O-java and T-java each run their classes (`drill_parts.py java-runs`) in a copy of the committed
  tree made from the gate's build: the reactor's `target/` folders are copied (not the run folders), and Maven runs only
  `test-compile surefire:test` with `-Dmaven.compiler.useIncrementalCompilation=false`, so nothing is compiled again.
  The Net* cluster tests take their three ports from the operating system (`NetNodes.PORTS`, bind port 0, once per JVM) and hold no lock between
  forks: two forks, two lanes or a running stack never collide (`tools/test_no_fixed_test_ports.py` refuses a fixed bind in any Java test).
- **No tracked file written.** At its end the drill lists every tracked file it changed and fails.
  `tools/drillkit/test_drill_staging.py` holds the reused gate's rules, `tools/drillkit/test_drill_parts.py` the parts' and the admission's.

### 3.23 Shared read-only servers

A file that only reads asks `var_server(..., shared=True)`: its state folders are then inside the server's own scratch folder (relative paths), so the settings are the same for every such file, and the worker's pool (section 3.7) hands the server to
the next file on that worker asking for the same lake and settings, without a start or the engine's warm-up. Files that change data (save a design, upload, change a setting, enter a lens on the
server) keep a server of their own.

**The guard.** The pool fingerprints a shared server's scratch folder (every file's size and time, the server's log, temporary and cache
folders, and what a server writes while serving reads (the audit of
the reads, derived pages, a person's first BI workspace) left out: `wb_live.DERIVED`) when a file gets the server and again when the file is done; a file that wrote anything there
fails in its teardown with the files it wrote, and the server is stopped instead of handed on, so no file ever sees another file's data.
A server's own start-up work is done before its folder is first fingerprinted (`_stack(ready=...)`: the engines answer and the start-up captures are in: `var_stack._start_captures_done`), and a platform alert the
server raised while a file ran (an inbox notice of type `alert`, kind `platform`, such as the memory budget squeezed) is left out
(`wb_live.without_platform_alerts`); any other notice is still a write.
The browser-rules test (`test_browser_rules.py`, rule 4) is unchanged: every server still comes from the pool.

### 3.24 Faster server starts

The drill builds a class-data archive once, after the gate (`tools/drillkit/server_cds.py build`: the jar extracted by Spring Boot's tools
jar mode, one start until the server answers, its loaded classes written at exit; about 20 s), and every server a browser test starts
through the pool maps it (`DRISHTI_TEST_SERVER_CDS`; `wb_live.launch`): the same classes from the same jars, read from the archive.
A mismatched or missing archive is ignored (`-Xshare:auto`), so a server always starts. Spring AOT was
not adopted: the module host registers beans at run time from each module's package, which an ahead-of-time bean graph cannot know.
A scratch server is stopped with 3 s to exit, then killed: its graceful shutdown waits for requests still open (a page's live channel).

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
| The container smoke test (3.21) | the image build, start, health and the console pages run in every drill; the full in-container suite runs whenever the diff since the last release touches what only it proves | `tools/drillkit/test_drill_lanes.py` (`container_smoke.py full-needed`) |
| Fix drills (3.22) | never skip a lane a commit can reach; an unknown path reaches every lane; a pass on another branch does not count; the release drill is the full one | `tools/drillkit/test_drill_lanes.py` |
| The Java lanes (3.18) | the whole tree is compiled and every test runs on Java 25, the JDK pinned by `DRILL_JAVA_HOME` | `tools/drillkit/test_drill_lanes.py` |

**The drill deletes only its own folders.** Every deletion in `tools/drill.sh` targets its logs (`<data>/drill/`), its temporary folder
(`<data>/tmp/drill/`, which it exports as `TMPDIR`, so the tests' temporary folders land there too), or its own Java copies
(`<repository>-drill-copies/<lane>.<its pid>.*`, beside the repository, and that folder only when empty). A `DRISHTI_DRILL_TMP` whose name
does not hold `drill`, or a `DRISHTI_DRILL_COPY_DIR` whose name does not hold `drill-copies`, is refused. `tools/drillkit/test_drill_lanes.py`
(`OwnFoldersOnly`) checks every `rm` and `find … -exec rm` in the drill against that list. Each Java copy's `lib/` holds the server jar the gate built from the same commit (the tools its tests run, such as the
Python lake path of `PythonPathEqualityTest`, read where everything is from that jar: `tools/resolved.py`).

### 3.27 The command sweep

`tools/sweep/command_sweep.py` types every function a person can type and checks what comes back. The functions come from the FUNC directory
itself (every command of every module that is on, with its example), the top bar's module commands, the reserved words (FORM, WHAT, BI, FUNC,
DATAMAP, DATA, EXPORT, PIVOT, ADMIN `<page>`). Each is typed bare (`WORD <GO>`), with its FUNC example and with real
ids of the saved test data (`data/testdata`, read streamed, never copied: the first id of a kind and a random one), signed in as the
administrator and, when asked, as a role user. A lake built `lake demo --as-of <date>` moves the dates in some ids; `--as-of <date>` moves the saved ids the same way, so the sweep types ids the lake holds. Only HTTP is used; what the browser draws is checked through the API it reads (the Explain page's `/api/explain`).

```
python3 tools/sweep/command_sweep.py --base http://host:port --admin USER --admin-password PW [--as-of YYYY-MM-DD] [--role USER --role-password PW --report-only USER]
```

A run fails on: no answer or a 5xx; a 4xx that is not a clean refusal; a DRS error, "not found" or a server error on the page; a list with
no rows where the demo has data; an empty main area (a page drawn in the browser is checked through its API instead); more
than 10 seconds. A refusal told in words (not available to you, not part of the edition, not active, an engine that runs nowhere, no access to a
pack) is a pass marked "refused" unless it is slow. A connector's DRS-5034 on an Admin page is that connector's state, which the page lists; it
is not the page failing, and so is a lake connector's "no such folder" (an official results lake before its first capture), also when the page
cuts the message short (a retry's last error is clipped at a fixed length). The report is `data/sweep/sweep-<stamp>.md` and `.jsonl` (not
committed) when run by hand, written as the runs finish; the drill step writes it to `DRISHTI_SWEEP_OUT` (the drill's logs folder) or, unset,
to the test's own scratch folder, never under `data/`.

In the drill the browser lane runs it as `test_command_sweep_browser.py` on a server of its own with sign-in on over the full demo lake (every dataset of the saved test data through the lake builder, ending on the walk's date, built once per hash and cached like the walk's lake; never the walk's thin lake; its server has a 6 GB heap, as the full lake needs, and starts without the start-up captures),
as the administrator: any FAIL fails the drill. Setting `DRISHTI_SWEEP_ROLE` also signs in as a role user the test creates; that user's FAILs
are in the report and never block. `DRISHTI_SWEEP_BASE` (with `_ADMIN`, `_ADMIN_PASSWORD`, `_ROLE`, `_ROLE_PASSWORD`) sweeps a console that
is already running (`DRISHTI_SWEEP_AS_OF` the date its lake was built to). The drill keeps its report in its logs folder (`<data>/drill/sweep/`).

### 3.28 The API sweep

`tools/sweep/api_sweep.py` is the other half: every endpoint of the server and of the console, called as the administrator.

- **The list comes from the source.** The server's `@GetMapping`, `@PostMapping`, `@PutMapping`, `@DeleteMapping` and `@PatchMapping` methods
  (the class's `@RequestMapping` prefix and the `@RequestParam`s) in the kernel and every module, and the console's FastAPI route decorators
  (read with `ast`: the router's prefix, the function's parameters). The actuator's `mappings` and the OpenAPI document are administrator
  endpoints that need the operational token, not a person's, so the source is read instead; it is the one place both halves are complete.
- **The guide is checked both ways.** Every endpoint in the code and not in `docs/guides/API_REFERENCE.md`, and every row of the guide with no
  endpoint behind it, are listed in the report (the matching rules are those of `drishti-console/tests/test_docs_api_endpoints.py`, loaded from
  it, which covers the kernel and domain only; the sweep covers every module). The console's `/api` routes the guide does not name are listed as
  information.
- **GET endpoints are called with real values.** Kinds, ids and the newest business date come from the saved test data
  (`data/testdata/**/*.jsonl.gz`, streamed, never copied); any other path variable takes the first id the parent list endpoint answers with
  (`GET /bi/datasets` for `/bi/datasets/{id}`; `ALT_LISTS` names the few collections listed elsewhere); a variable no list yields gets a
  deliberately missing id. An event stream is read for up to four seconds.
- **The server's bearer token** is `--token`, or (the documented flow) one personal API token of the administrator made through the console
  (`POST /api/tokens`, one day), revoked when the sweep ends. Without `--admin` the console is open and the server is asked without a token.
- **Results.** `pass`: 2xx with a body (JSON that parses), within 10 s. `missing-id ok`: a 4xx for the missing id. `refused`: a clean refusal that
  says why (a feature or engine that is off, a power the administrator does not hold, no history kept for the kind). `needs input`: a 4xx whose
  message names an input the sweep cannot know (a scope, a grouping, a cell reference) or whose id was guessed from a list; listed, never hidden.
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
  `--lake-root`; the install builds no lake. The server's state is in its own
  scratch data folder.
- **The server**: the install's `python tools/drishti.py start server --background`, its process folder and `--workdir` both a different scratch folder, the demo
  off, no `DRISHTI_*` setting inherited from the drill. a command of a stock pack answers with rows and FORMS answers; the server is then stopped and started twice more, and the answer is the same every time.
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
  first and compared last, so every step ran on one jar. The sample engine's JAR is built from the `engine-sample` module of `drishti-api` at the ref pinned in
  `tools/drillkit/dropin.json` (`DRISHTI_API_REPO` names a local clone, else the `drishti-api` checkout, `--engine-jar` a built JAR). The pin moves with the engine version
  the release provides: `hostApi` is the engine API the server provides (named by step 4's words and the platform route), `jarApi` is the API the
  JAR built at that ref declares (the one step 4 rewrites); they move separately.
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
  (`com.ash.drishtiplatform.api.lifecycle.Lifecycle`): health UP, a counted request, suspend answers `DRS-1037` in words, resume answers again, an
  illegal transition is `DRS-1036`; removed, nothing is left.

The routes the lane calls are one table, `api` in `tools/drillkit/dropin.json`; the lane has no other knowledge of the server.

```bash
tools/drill.sh --lanes dropin --no-push    # the lane alone, through the drill
```

### 3.34 Browser files with a server of their own

Every query and view-only browser test runs on **one common server per lane**; a file keeps a server of its own only when it changes
server-wide state (module, engine or pack switches, admin settings, the sign-in mode, restarts, data the other files read) or when a
setting is fixed at the server's start. Such a file is listed with its reason in `drishti-console/tests/own-browser-servers.txt`, one
line a file; the guard `drishti-console/tests/test_own_servers.py` (a quick file check) fails a file that starts a server of its own and is
not listed, a stale entry, an entry without a reason, and more entries than the list's `ceiling:`, which only goes down. A file that
starts an own server for a group (`wb_live.own_group_stack`: the files carry `xdist_group("own-<name>")`) shares it with the group; an
own server takes one of the three own slots (`lane_servers.slot("own", 3)`, `wb_live.OWN_SLOTS`).

A new browser file asks the lane's server (`wb_live.lane_stack`, or `var_server(shared=True)` for a reader) and names every item it
makes with `browser_harness.unique(request, name)`. A file whose tests change server-wide state on that server is marked `serial`
(section 3.32).

### 3.35 Tools tests and servers

The tools lanes are clients of the drill's ONE shared lake and, when a test needs a running server, a token client of the common server S1
(profile `auth` of `tools/lane_profile.py`: a token signed with the profile's `TOKEN_SECRET` as a cast user). A tools test starts a server
or builds a lake of its own only when the start, or what it writes, is the test: the data inbox (`test_lake_tools_e2e_server.py`, whose data
folder and lake are the subject), a start refused before any JVM (`test_launch.py`, `test_matrix_start.py`), the first-run end to end (opt-in only,
never in a lane) and a lake builder on a tiny lake of its own under `tmp_path` (`tools/drillkit/lake-writers.txt`
lists them). One-shot command JVMs (`sutra lint`, `module`, `resolve`, `tables check`) are not servers.

**The guard.** `tools/test_own_tool_servers.py` (a quick file check, the console's `test_own_servers.py` for `tools/`): an AST scan finds a
`Popen` of a `-jar` command (a server JVM), the literal words `start server|all|node|cluster` in one call and `lake demo`; each such file is
in its `OWN` table with the reason, a ceiling that only goes down (`CEILING`), and a file with a server JVM takes one of the three own
slots. The scan reads words, not a run, so a mocked start is not one.

**The registry reaches every test.** `DRISHTI_SERVERS_DIR` (the drill's ONE registry) and `DRISHTI_LAKE_NO_BUILD` are harness variables
(`tools/testenv.py` `HARNESS_KEEP`): the conftests' scrub of the caller's `DRISHTI_*` leaves them, so a lane uses the drill's registry and
never builds a lake.

**Memory and time.** A tools lane's cost is its files' work, not servers: JVMs at once stay few (each file's JVMs have an explicit heap,
section 3.37), and a file over the lane's budget is split or listed in `tools/drill-budgets.txt` with its reason.

<a id="336-parts-and-admission"></a>
### 3.36 Parts and admission

**Parts.** A part is the tests of one kind that need the same servers (`tools/drillkit/drill_parts.py`, data, not lists):

| Part | Servers | What is in it (derived) | Window |
|---|---|---|---|
| G (the gate) | - | tests marked `static`; the docs and help console files; `testing/drishti-it` and the rule classes the gate's build runs | G |
| E-pristine | S1 | marked `pristine`, or importing `snapshot_pages` / `snapshots` or the walk (`page_walk.sitemap_addresses`): shipped content only | W1 |
| P-console, P-java | S1 + S2 | `lane_stack(profile="in-tree")`; modules-it classes on `PackagedServer.shared(Profile.IN_TREE)` (through their helpers); after E-pristine | W1-W2 |
| O-console, O-java, O-tools, O-anywhere, O-dropin | own slots | `own-browser-servers.txt`; `own-test-servers.txt` (every reason but timing); `test_own_tool_servers.py` OWN; the release from another folder; the drop-in test | W1-W3 |
| N-java-1, N-java-2 | - | every other Java class (the gate's, the timing tag and Testcontainers left out); modules-it classes with no server. Two shards: a class's shard follows its simple name alone (`drill_parts.n_java_shard`, a hash), so it stays put when others come or go and namesakes share one; each shard's run keeps the other's classes out by name. `--parts N-java` selects both | W1, W3 |
| E-console, E-java | S1 | every other browser file (`drill_plan.classify`); modules-it classes on `Profile.OPEN` only | W2 |
| N-console, N-tools, L-tools | - | every other console file; every other tools test (with the compute SDK and `deploy/aws`); `tools/drillkit/lake-writers.txt` | fillers |
| C-containers | - | the images' smoke test and the Testcontainers classes | fillers |
| X-console | S1 | tests marked `serial` in the S1 parts' files: one at a time, after every S1 client | W3 |
| V-console | S2 (var-all) | `lane_stack(profile="var-all")`: S2 restarted under its last profile after every in-tree pair | W3 |
| T-java | - (servers stopped) | the Java tag `timing` (class or method): alone, last | W4 |

A file whose tests split by mark counts once per segment (`static` to G, `serial` to X, `timing` to T, the rest to its part). **The guard**
(`tools/drillkit/test_drill_parts.py`, a quick file check): every tracked test source (`test_*.py`, `*Test.java` / `*Tests.java`) is in
exactly one unit and every unit's segments in a part; none or two fails, as does a stale `lake-writers.txt` entry. `drill_parts.py table`
prints the parts with their members' counts; `members`, `marks`, `java-runs` give what a part runs.

**Budget by window.** `drill_plan.py windows`: per window the threads and GB of its committed parts (fillers only fill room), plus the servers
held (S1 3 threads / 9 GB, S2 1.5 / 5, the three own slots 3 / 6) and the owner's stack, found by
its listening ports (18480, 18791, 18792, 17480), measured and budgeted at least 8 GB / 2 threads. Over 20 threads, 40 GB or the server JVM limit (5 beside browser parts, 6 otherwise; DRILL_PLAN_JVM_LIMIT at the plan) in any window the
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
S2 warmed under its last profile; before T: every server stopped. `tools/drill.sh --dry-run` (or `bash tools/drillkit/admission.sh --dry`) runs the loop
with each part sleeping its budget / 60 s, the monitor for real.

**Stalled parts** (`tools/drillkit/drill_stall.py`, called by the loop about once a minute for each running part). A part whose log
(`part-<part>.log`), console text (`console-<part>.txt`) and journal lines (the lines of `journal.jsonl` whose lane is the part) have all been
unwritten for 20 minutes (`DRILL_STALL_MINUTES`) is flagged once: an admission line `<part> STALLED` and a `STALLED <part>` line in
`<data>/drill/live-failures.log` (which the drill mirrors to its log; it does not start with `FAILED`, so the failure count is unchanged); a
line says so when the part writes again. The flag only reports: nothing is stopped, shed or killed.

**Stop rules** (`drill_monitor.py guard`, `<data>/drill/parts/monitor.json`). Load1 over 26 for 3 minutes or under 12 GB available: no part is
admitted (and no part starts that would leave under 12 GB). Over 32 for 5 minutes or under 8 GB: the lowest running part (never the only
one) is stopped by its process group and queued again; it resumes from the journal; stopped twice, it fails. **The JVM count**: more than
2 + 3 server JVMs of the drill (its working folder or command line under the repository, the copies or the drill's temporary folder; the
owner's stack never counts) fails the part that started the extra one (`DRILL_JVM_LIMIT`). **Set-up errors**: 3 in a row
(`DRILL_SETUP_ERRORS_MAX`) abort the part (the `drill_timings` plugin writes `<part>.abort`).

<a id="337-memory-per-test-file"></a>
### 3.37 Memory per test file

Every file of the tools lanes and the other console lane runs under a memory ceiling: `tools/drillkit/drill_memory.py` (`-p drill_memory`)
samples, every 0.2 s, the resident memory of the pytest process and of every process it started, and charges the peak to the file it runs
(less what earlier files left in that worker). A file above **2 GB** fails at its last teardown; `tools/drillkit/memory-ceilings.txt` lists
the few files allowed more, each with its measured peak and its holder, a list that may only shrink (cap 4 GB, `test_drill_memory.py`). The
drill writes each lane's peaks to `memory-<lane>.jsonl`; the browser lane records only.

How a test keeps within it:

- **Worker processes start fresh** (`spawn`, never a fork of a pytest worker that already holds pages) and **stream** their files line by
  line (`tools/testdata/sample_docs.py`); a tar member is streamed through `tarfile` and `gzip`, never read whole (`feedfiles.Part.open`).
- **One date at a time.** A generator's per-date demos are held one at a time, their rows as JSON lines.
- **The lake's loader JVMs** run at 1 GB (their writers stream within half of it) and the staging pool is sized from the build's CPU
  budget, not the machine's CPU count (`tools/lake/demo.py`).
- **Every JVM a test or a tool starts has an explicit heap and temp folder.** The Maven test forks run `-Xmx${drishti.test.heap}` (2g) with
  `-Djava.io.tmpdir=target/tmp`; `ChildJvm` adds `-Xmx256m` and the fork's temp folder; `java_cmd` adds `-Xmx1536m` unless the caller names
  one (`DRISHTI_JVM_DEFAULT_HEAP`). `JvmStartsBoundedTest` (poms and test sources) and `test_java_launch_guard.py` hold it. The hand-run
  benchmarks (the benchmark classes of `testing/drishti-benchmarks`) take `-Ddrishti.test.heap=<their heap>` on the Maven line.
- **No `/tmp`.** A Python test session's temp folder is never the machine's `/tmp` (`tools/tmpguard.py`), and no code names `/tmp`
  (`test_tmpguard.py`, with its reasoned exceptions).

<a id="338-tests-written-first-red-on-purpose"></a>
### 3.38 Tests written first, red on purpose

A test that defines what a fix must make green can be committed before the fix, red. It is never weakened and never skipped silently:

- `@ExpectedRed(blocker = "<id>", because = "...")` (drishti-testkit) names the finding it waits for and what is missing. It carries the
  JUnit tag `i9b-red`.
- The parent pom's surefire leaves the tag out (`drishti.surefire.excluded` = `timing,i9b-red`), so the build stays green;
  `-Ddrishti.i9b.red=true` runs ONLY the red tests (profile `i9b-red-tests`): `./mvnw -pl <module> -Ddrishti.i9b.red=true test`.
- `ExpectedRedTest` (drishti-it) holds `testing/drishti-it/src/test/resources/expected-red.txt`: every annotated file with its blockers, and
  `ExpectedRedTest.CEILING`, which only goes down (0 when nothing waits). The change that fixes the finding removes the annotation and the
  line, lowers the ceiling, and runs the test green.

### 3.39 The microkernel guards: how they work

The architecture guards of the microkernel (the table is in [MICROKERNEL.md section 6](MICROKERNEL.md); it is not repeated here) are tests
in `testing/drishti-it` that scan the source for one rule each and compare what they find with a **baseline**:

- `testing/drishti-it/src/test/resources/guards/<id>.baseline` lists today's violations, one per line. A guard passes when what it finds
  equals the baseline: a violation not listed is **new** (fix it, never add it); a listed line no longer found is **stale** (delete it).
  Baselines only shrink.
- `guards/ceilings.txt` records each baseline's size (`mk-g<n>=<count>`); `GuardBaselinesNeverGrowTest` fails a baseline longer than its
  ceiling. Lower the ceiling when a baseline shrinks.
- A baseline is recorded once, on purpose, in review: run the guard with `-Dguards.record=true` (`GuardBaseline`,
  `testing/drishti-it/src/test/java/com/ash/drishtiplatform/framework/it/GuardBaseline.java`) and read the diff. The same switch regenerates the guards table
  of MICROKERNEL.md (`MicrokernelDocTest`).
- The same shape holds the other ratchets: the own-server lists (sections 3.34, 3.35), `OwnTestServersTest.CEILING`,
  `ExpectedRedTest.CEILING`, the duplicate-code baseline (`tools/cpd/baseline.txt`, duplicated lines per language: java, javascript and
  python, held by `tools/test_duplicates.py`) and `memory-ceilings.txt`. A ratchet falls when its cause is fixed and never rises.

### 3.40 Fault cases

The host's behaviour on a failing part is proved by tests that make a part fail, in `testing/drishti-modules-it/src/test/java/com/ash/drishtiplatform/framework/it/`:

- **`EngineFaultsTest`** starts an own server (boot) with a test-only engine whose `init` hangs. The server becomes ready; that engine ends
  `failed` with `ENG-1017` ("did not start within"), inside its configured start bound; its healthy neighbour answers and Admin's health
  answers. The fault engines (`engine-fault`, which hangs in `init` or `start` when told and faults an ask as its `fault` parameter says,
  and `engine-fault-ok`) are built by the test itself (`EngineFaultJar` in drishti-testkit compiles its sources into
  `engine-fault-1.0.0.jar` in the test's own folder) and dropped into `lib/engines`; The same server holds the fault modules (`fault`, `faultok`: `ModuleFaultDmod` in
  drishti-testkit packs them into `.dmod` files in the test's own `modules` folder) for F10, a route that throws an `Error` (contained,
  counted, taken out for a 5 s cool-down and back). `NoFaultEngineShippedTest` keeps the JAR and the modules out of everything the build
  ships. A host-level variant is `FaultHome` in drishti-engine-host.
- **`PackagedPackLifecycleTest`** (own server, run-time change) suspends and resumes a pack and checks the answer is the same bit for
  bit, the audit rows `pack-suspend`, `pack-resume` and `pack-suspend-refused`, and a lifecycle graph with no cycle. It also switches a
  hosted engine off while asks run: the asks drain before the engine unmaps, each answer is a result or a refusal in words (never a
  server error), and the engine answers again when switched on.

## 4. Numbers to hold

| What | Number |
|---|---|
| the browser lane, in the drill, on the release machine | ≤ 20 min |
| the two render suites together (wall time in the lane) | ≤ 8 min |
| one browser file's tests together (unless spread or listed in `tools/drill-budgets.txt`) | ≤ 300 s |
| a fixed pause in a browser test without a reason | none over 100 ms |
| memory | the lane's peak ≤ its workers × 4 GB plus the shared Chromium processes; at most two server JVMs per worker |

## 5. Validation

A change to the harness is validated by running the whole browser lane on the machine it targets, before and after, with the same workers:
the same tests pass and fail (each difference listed with its cause), no new flaky test, and the wall time, the worker time per file and
the memory peaks are recorded in [BENCHMARK.md section 5](../admin/BENCHMARK.md#5-the-browser-test-lane). Each drill keeps the previous
runs' logs and failure lists in `<data>/drill/runs/<when>/` (the last 20), so a flake's traceback outlives the next run. The drill's Java
run hides Docker while the browser lane runs; the containers lane boots the images on the host network beside it (section 3.21), and the
container tests (every test class using Testcontainers), when the diff needs them, run once the browser lane has finished (rule 8).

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

IntelliJ runs the Java tests, PyCharm the Python ones, VS Code either (the checked-in launchers and their setup are in [IDE_GUIDE.md](../guides/IDE_GUIDE.md)). The Java tests' roots:

A Java test never reads the folder the JVM started in. It asks `TestRoots.repo()` (the repository) and `TestRoots.module()` (its own module),
both absolute (`com.ash.drishtiplatform.lake.tck.TestRoots`, Drishti Lake's test kit, a test dependency every module inherits). Maven's surefire sets
`lake.repo.root` and `lake.module.root`. Anywhere else (IntelliJ's own runner) they come, in this order, from an explicit `-D`, then the settings file named by
`-Dlake.settings.file=/absolute/path/drishti.ini` ([the format](../admin/CONFIGURATION.md)), then the test class's own code location
(its `target/test-classes` up to the nearest `pom.xml`, and from there to the folder holding `.mvn/`); never the working folder. Nothing needs
setting for a test built by Maven's importer. To pin or override roots once for all tests in IntelliJ: Run > Edit Configurations > Edit
configuration templates > JUnit > VM options: `-Ddrishti.settings.file=<settings folder>/drishti.ini -Dlake.settings.file=<settings folder>/drishti.ini` (the server's settings and the test roots). One file per setup works well; `config/settings.examples/test.ini` is a commented starting point. `TestPathsGuardTest` (Java) and
`tests/test_paths_guard.py` (Python) fail on a test that builds a path from the working folder.

**The path guards are release-blocking and run in every gate.** The product's main code and shipped YAML: `tests/test_no_relative_paths.py`
(static: `Path.of`/`Paths.get`/`new File` of a relative literal, `user.dir`, a `"./..."` literal, a relative placeholder default such as
`${x:./config/y}`, a shipped value that is a bare install folder; each finding named file:line, exceptions only in its explained
`ALLOWED`). The tests: `test_paths_guard.py` (static) and `TestPathsGuardTest`, `LakePathsGuardTest`. The launch roots: `LaunchRootsTest`.
The gate (`tools/drill.sh --gate`, and the first stage of every drill) runs the static ones with the quick file checks and the three Java
ones with the rule tests; a new path from the working folder fails the gate.

### What a run needs

A console or tools test says what it reads from the machine with a marker (`needs_jar`, `needs_dmod`, `needs_api`, `needs_api_built`,
`needs_rachana`, `needs_rachana_built`, `needs_engines`, `needs_tools`, `needs_maven_repo`, `needs_python`; the list is `NEEDS` in `tools/testneeds.py`). Before
the selected tests run, their inputs are looked for where they are read (the variable, else the folder beside the checkout). With one
missing, nothing runs: the session ends with exit code 4 and one `lane-env: MISSING <item>: ...` line per item, the items and words of
the index kit's `python -m release lane-env`, whose `--fix` supplies most of them (the built Rachana
bundle is checked here only: `python3 tools/js/build_js.py` in that checkout). `DRISHTI_TESTENV=skip-missing` leaves those tests out
instead and prints how many; a run of tests that need nothing needs nothing. A new test that reads one of these inputs takes its marker.

## 7. Measuring a run

- `DRISHTI_BROWSER_PROFILE=<file.jsonl>`: every page of the render suites writes its phases (page, load, rendered, settled, read,
  release) and every server start its seconds, one JSON line each (`browser_harness.Phases`).
- `python3 tools/drillkit/drill_monitor.py watch --out m.csv --under <pid>` samples a run's server JVMs, other JVMs, Chromium processes,
  consoles and pytest processes with their resident memory and the machine's available memory; `summary m.csv` prints the peaks.
- `pytest --durations=60 --durations-min=5` lists the slowest set-ups (a module fixture's start is its first test's set-up).

## 9. Manual QA

Beside the automated harness, the manual QA of an installation (deploy, verify every part, the per-OS checklist and a cluster of three) has one home: [DEPLOYMENT_AND_QA_GUIDE.md](../DEPLOYMENT_AND_QA_GUIDE.md).

---

*Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
Proprietary and confidential. Unauthorised copying, use or distribution is prohibited.*

## 10. The documentation gates: generated versus hand-written

**Generated (never edited by hand):** CONFIGURATION settings (`settings_catalogue.py`), API_REFERENCE (`api_docs.py`), CLI_REFERENCE
(`command_catalog.py` + a parser dump), FUNCTIONS, Rachana key tables (from the schema), contracts and their examples (`contracts.py`),
guides' data tables (`guide_data.py`), Knowledge glossaries (`knowledge.py`), UNDER_CONSTRUCTION, the docs and tutorial indexes (from
help.yaml), the connector table (from plugin READMEs), the README's numbers (`code_volume.py`), screenshots (`tools/docs/screenshots.py`).

**Hand-written:** the guides, the tutorials, the Knowledge primers' prose, the concepts parts of CONFIGURATION and RACHANA_REFERENCE,
everything internal.

**Gates** (`drishti-console/tests/test_docs_gates.py` beside the help, links, rot, placeholders, settings, error-code and image tests):

| Gate | Fails when |
|---|---|
| Feature register | `config/docs-features.yaml` (feature, guide, tutorial, domain, lenses, budget) and the files disagree; a feature without exactly one guide and one tutorial (or `tutorial: after <release>`); a guide or tutorial on disk not in the register |
| Count caps | guides, tutorials, reference pages, Knowledge pages or Help's listed pages over their cap (`CAPS`) |
| Customer text | version history ("since 2.x", "(2.9.x)") in a feature's guide or tutorial or a Knowledge page |
| Help is user docs only | a Help entry pointing under `docs/architecture/`; a listed page's domain disagreeing with the register |
| Architecture holds what is built | a document under `docs/architecture/` whose status line says "design, not built" or "proposed"; any document under `docs/plans/` (a design is kept outside the repository; public documents describe what is built) |
| Stale generated sections | any generator's `--check` |

A guide or tutorial over its line budget by more than 10%, and contract pages over their planned count, are warnings the summary lists.

## Connector files of the tests

A connector is defined by its file and nothing else; the server refuses a `drishti.sources.connectors.<name>.*` property or variable. Each folder here is one set: the connector files a test (or the tests listed) copies into its run folder with `ConnectorFixtures.copy("<set>")` and names as `drishti.sources.connectors-dir=${drishti.test.dir}/connectors/<set>`. A file with only `enabled: false` switches a template's connector off; a value only the running test knows is a placeholder `${test-connectors.<connector>.<setting>}` that the test's `@DynamicPropertySource` gives.

| Set | Used by |
|---|---|
| `rupaka-ai` | BiAiTest |
| `rupaka-report-api` | BiReportApiTest |
| `business-date` | BusinessDateTest, HistoryApiTest |
| `cache-admin` | CacheAdminTest |
| `calc-api` | CalcApiTest, ColumnarSearchTest |
| `dataset-api` | DatasetApiTest |
| `dist-api` | DistApiTest |
| `field-params-api` | FieldParamsApiTest |
| `index-reload-admin` | IndexReloadAdminTest |
| `internal-imf-fixture` | a test of its own name |
| `languages-api` | LanguagesApiTest |
| `model-acceptance` | ModelAcceptanceTest |
| `news-and-markets-sutra-next-equivalence` | a test of its own name |
| `news-in-memory-sentinel` | NewsInMemorySentinelTest |
| `pack-data-api` | PackDataApiTest |
| `panel-provenance` | PanelProvenanceTest |
| `panel-source-budget` | a test of its own name |
| `pick-list-scale` | PickListScaleTest |
| `recent-store-api` | RecentStoreApiTest |
| `statement-api` | StatementApiTest |
| `statement-rows` | StatementRowsTest |
| `transform-inputs-api` | TransformInputsApiTest |

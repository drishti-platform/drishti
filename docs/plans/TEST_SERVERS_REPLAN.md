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

# Test servers and lakes: the replan (owner order 2026-12-01)

Fable design, 2026-12-01. Goal: a release drill in 50 minutes on 24 threads / 61 GB; one built lake and one server per lane for every
test kind (owner decision: in browser tests all query and view tests use ONE common server). The browser audit this builds on is
docs/architecture/TEST_HARNESS.md section 3.34 (187 files: none 76, common 62, common-but-decide 25, own 24).

## Where we are (drill c20, measured)

| Fact | Number |
|---|---|
| Browser lane, wall | 6,402 s for 14,697 s of tests (29 files re-run, 21 failed twice) |
| Server JVMs at the browser lane's peak | 10, 18.7 GB; Chromium 6.8 GB; pytest 2.8 GB |
| Browser files that start a server of their own | about 75 of 195, about 8,000 s of the lane |
| testing/drishti-modules-it | 3,757 s of tests; 3,526 s in 18 classes that each start their own servers |
| tools-a / tools-b, wall | 2,415 s / 2,065 s against a 600 s budget (machine starved) |

Causes: wb_live.lane_stack keys the lane server by (settings, sign-in, heap), so each settings dictionary is another server; the *_stack
modules (bi_report_stack, bi_live_stack, bi_stack, embed, artifact, news) bypass the lane; the page-walk stack is started again by each
snapshots file; Java runs a JVM a class (reuseForks=false) and each class starts one or two servers on its own lake copy; the Java lake
cache lives under target/g14, so clean rebuilds it every drill.

## (a) Target model

- **One lake**: the cached shared demo lake (tools/drillkit/lake_cache.py), read-only for every lane, Python and Java; built or checked
  once at the gate. Servers write their official results into their own folder (var_stack.own_folders(shared=True)); no lake copies.
- **One configuration in one place**: tools/lane_profile.py, LANE_ENV = the union every query/view test needs (shared lake, demo off,
  offline, business today, system baskets; every pack/module/lens of the default distribution; compute on; embed on; dataload on in the
  server's folder; a BI folder with all shipped samples plus one small read-only file connector test-trades; the lane design limits).
- **Two instances of that one configuration a browser lane**, differing only in sign-in: `open` (sign-in off, the lane console, the desk
  user) and `auth` (sign-in on, a fixed cast seeded once: dev admin, wes, rita, hana, ann, nobi). One instance would need a product change
  (a console fronting a secured server as a trusted desk user): not now.
- **No per-file settings**: lane_stack(profile="open"|"auth") only; extra_env, heap and work are refused, so no new key starts a server.
- **Isolation of saves**: browser_harness.unique(request, name) = t<worker>-<8 hex of the test id>-<name> on every design, report,
  dataset, basket, upload and pack a test makes; tests assert on their own items, never on totals; the lane folder is thrown away.
- **Server-wide state**: (1) a serial group on the common server for what changes and restores at run time (module/mnemonic switches,
  admin settings, extra users/roles, a deployed test pack, stored lens or page customisations, connector edits): marked serial, -n 0 after
  the parallel phase, each test restores what it changed; (2) own server, allow-listed, only for what is fixed at start (another
  distribution or modules home, OIDC, Flight TLS, synthetic history, demo-off boot, upgrade counts, release from another folder, the net
  cluster, news feeds, the design-limit test): about 12 browser files; (3) own servers start through lane_servers.slot("own", 2): at most
  two beside the common two, 1.5 GB heap each.
- **Heap**: open -Xmx8g, auth -Xmx4g (today 12g), lowered from the measured heap after collection; a squeeze means find the holder.

## (b) Browser conversion, biggest wins first

| # | Group | Files | Seconds today | Change |
|---|---|---|---|---|
| 1 | BI stacks (ReportStack, LiveStack, bi_stack) | 26 | 2,970 | onto auth; compute, samples and test-trades from the profile; unique names; start-time SMTP/webhook hosts stay own |
| 2 | Page walk + the snapshots files that restart its stack | ~8 | ~1,900 | onto open; the walk split into 4 shards by page list (714 s on one worker is today's floor) |
| 3 | _stack with own settings (phone_pages, pack_designer, detached_console, var_regulatory, role_home_engine...) | 24 | 2,400 | profile settings; pack_designer to auth with its deploy steps serial |
| 4 | var_server without shared (engine_pages, api_sweep, var_lens, arrow, mr_cube, var_explorer, var_currency, command_sweep) | 14 | 1,170 | onto open; baskets by unique name; stored lens serial |
| 5 | exposure_explorer | 1 | 830 | already shared; split into spread tests of at most 300 s |
| 6 | default-server files (live_console) | 19 | 550 | already on the lane; from the demo source to the lake profile (proof P1) |
| 7 | embed, artifact | 4 | 885 | embed on in the profile; artifact files onto open if their store is per name |
| - | stay own (net cluster, OIDC, news, boot, upgrade, genomics, Flight) | ~12 | ~1,100 | allow-list, two slots |

Expected (35 s per avoided start, to be measured): work 14,700 s -> ~12,000 s, no file over 300 s; 10 workers -> about 27 min with packing
loss and a 3-minute serial group. Lane budget 2,100 s. The 21 files that failed twice in c20 are fixed or parked first.

## (c) Java: one server shared across JVMs

Recommended: the lane server process, the same machinery as Python. `tools/lane_servers.py ensure --dir <lane> --key <profile>
--attach-pid <jvm pid> --cmd-file <json>` (lock, start, health, attach, print state); `PackagedServer.shared(Profile)` calls it and returns
a handle; reuseForks=false stays; lane dir from DRISHTI_LANE_DIR (drill) or target/g14/lane (Maven, IDE). Rejected: reuseForks=true with a
JVM singleton (Rachana functions registered twice; still a server a fork); Maven start/stop phases (no server from an IDE; a second
mechanism). Two Java profiles on the shared lake: `engine` (release default routes) and `in-tree` (all four routes in-tree). First the six
classes listed "to share" (PackagedVarGolden, RiskSideBySide, SimmSideBySide, VarRouteShape, ExposureRouteShape, RefusalsClosed); then each
of the 17 server-wide reasons reviewed (settings that could be asked per request are product questions first). Split ExposureHomesSideBySide
(608 s) and BehaviourDiff (559 s) so no class exceeds 300 s. The Java lake cache moves out of target/ into lake_cache, keyed by the hash
of test data, generators and loader.

## (d) Drill schedule (Fable plans every drill: owner rule 2026-12-01)

| Stage | Lanes | CPU threads | Memory | Wall |
|---|---|---|---|---|
| Gate | build jar and packages once, CDS archive, lake check, static checks | 24 | 12 GB | 7 min |
| 1 | browser 10 workers (open + auth + up to 2 own); niced: other 3 workers, tools-a 2, tools-b 2 | 21 | 39 GB | 27 min |
| 2 | java-it 4 forks (engine + in-tree + up to 2 own), java-core 4 forks; niced: java25, containers, anywhere, dropin | 22 | 31 GB | 15-18 min |
| Total | | | never above 40 GB (20 GB page cache left for the mapped lake) | 49-52 min |

java-it and java-core reuse the gate's jar and packages; stage 2 starts when the browser lane ends; drill_plan.py gets a CPU budget
beside LANE_GB and refuses a plan over either.

## (e) Guards

- Python: test_own_servers.py + drishti-console/tests/own-browser-servers.txt (file, then the start-time setting that forces it); an AST
  scan fails any other file that calls a _stack with settings, work or heap, var_server without shared, or a *Stack().start(); stale
  entries fail; a ceiling number only goes down. lane_stack refusing anything but a profile is the structural guard. A state fingerprint
  of the common server's server-wide folders before/after the parallel phase catches an unmarked serial test. The drill monitor fails the
  lane above 2 + 2 server JVMs.
- Java: OwnTestServersTest reasons from a fixed vocabulary ("to share" is not a reason), a ceiling count, PackagedServer.start( only in
  listed classes, everything else through shared(Profile); no lake build outside the fixture.
- A new test uses the profile fixture and unique() and passes; anything else fails a guard and needs a listed reason in review.

## (f) To prove before the next drill

| # | Proof | How | If it fails |
|---|---|---|---|
| P1 | default-server files pass on the lake profile | the 19 live_console files on open | keep one demo instance in the ratchet, convert file by file |
| P2 | open 8 GB / auth 4 GB hold 10 workers | one lane run, heap after GC, squeeze lines | find the holder; fewer workers meanwhile |
| P3 | tests are name-isolated | groups 1, 3, 4 twice in random order at 10 workers; fingerprint clean | fix the test or move it to serial |
| P4 | start cost per file (35 s assumed) | DRISHTI_BROWSER_PROFILE on the current lane | lane time moves with it |
| P5 | Java goldens hold on the shared lake | the six classes on it | one Java lake (union of --only sets) in lake_cache |
| P6 | ensure across JVMs: no orphan after a killed fork; a second Maven run attaches | kill tests on the lane folder | Maven start/stop for the drill only |
| P7 | stage 1 under load 24 | --staged dry run with the monitor | tools-a/b to stage 2 |

Risks: the common server is one point of failure (attach replaces a dead server; running tests fail and re-run); cross-test leaks become
visible (intended: session isolation is a release blocker; expect a first wave); about 75 files change: group by group in the order of
(b), each proven by its own targeted run, never by a drill. Order: profile + lane_stack(profile) -> group 1 -> group 2 with the walk split
-> groups 3, 4 -> Java ensure with the six classes -> the schedule; a guard lands with each step.

## Revision 2026-12-01 00:40 (after the audit)

Fable, with the audit (TEST_HARNESS.md 3.34). Replaces the decisions above where they differ.

1. **One common server per browser lane, sign-in on** (registered-users-only off, one token secret). No `open` instance: the console cannot
   front a secured server signed out (core/auth.py mints tokens only at sign-in). Each worker's browser contexts sign in as its own user
   `desk-gw<N>`, seeded with the cast: wes, rita, hana, ann, nobi, bob, cat, sue, rex, stew, ada, root, desk-gw0..11. This retires the
   one-desk-user workarounds (LANE_DESIGNS, per-page customisations as server-wide state).
2. **LANE_ENV adds**: the shipped VaR window 250, every risk route on the engine (shipped default), compute-demo and the genomics fixture
   pack, edit on, Studio save and file binding on, Flight on (port 0), `bi.refresh.tick=2s`, all folders inside the server's own folder;
   read-only test connectors `test-trades` (60 BBG trades x 2 days), `test-gov-trades` (120), `prep-store`, and one writable table
   `test-edit` (write-back only).
3. **Phases**: PRISTINE first (the page walk in 4 shards + the 4 snapshots files, shipped content only), then parallel, then SERIAL (-n 0).
4. **Decide-files**: VaR window `all` files -> common at 250 with recomputed expected figures; only files whose subject is the 509-scenario
   window keep one named shared second profile `var-all` (allow-listed). The w1 files and reactive_panels drop `LAKE_ENABLED=false` and
   read the lake or a connector of their own name. data_prep -> prep-store only. write_back -> test-edit. ship -> Sutra folders in the
   server folder, unique names, after pristine. maps -> the lake's world data. var_currency / var_explorer second stack: reading on common;
   the trade-grain lake copy = one own server shared by both. simm_engine common if the shipped parameters file, else own. public_sector,
   embed_frameworks own (the three embed files share one own server). The LiveStack files (bi_live, wave_b) share one own server (the
   200 ms ticker).
5. **Heap**: the common server -Xmx8g to start, lowered from the measured heap after GC.
6. **Drill plan for the browser lane before conversion**: 8 workers, DRILL_BROWSER_MAX_GB=32 (16 throttled), other 3 / tools 2+2 niced
   beside, Java after; about 63 min in all. Target after steps 1-3: about 50 min.

**Step order**: (1) profile + lane_stack(profile) + per-worker sign-in (the 24 default and 5 VaR-key files collapse at once), (2) the BI
stacks, about 22 files, (3) the pristine phase: the walk in 4 shards + snapshots, (4) private `_stack` / `var_server` readers, about 20,
(5) the decide groups, about 18, (6) the exposure_explorer split.

## Revision 3 (2026-12-01 00:47, owner direction 00:44: "different lanes should share servers and lakes, as in production")

Fable. Scope = the DRILL, not the lane.

- **One lake** (`var_stack.shared_cache_folder()`); `container_smoke.lake()` is a duplicate subset (same date 2026-11-06, `--exposure
  committed`) and returns the shared lake. Built or verified ONCE as a gate step, alone; `tools/lake/demo.py` (lines 400, 418) takes its
  jobs and writers from a drill CPU budget variable (today `os.cpu_count()`: 6 JVMs x 4 writers).
- **Servers for the whole drill**, one per configuration that cannot be asked per request: `auth` (the lane profile, sign-in on; the
  browser lane uses it with per-worker users), `open` (the same profile, sign-in off: tools scripts, console-other, the Java engine
  classes), `in-tree` (all four routes in-tree: the Java side-by-sides, the Python *_ROUTE files). One server would need two product
  changes (a console fronting a secured server as a trusted desk user; the route per request). Own servers through a drill-wide semaphore
  `slot("own", 2)` at 1.5g: never more than 3 + 2 server JVMs.
- **tools/lane_servers.py is the DRILL registry**: `DRISHTI_SERVERS_DIR=$DRILL_TMP/servers` exported once by drill.sh (replaces the per-lane
  `DRISHTI_LANE_DIR`); holder = the drill's main pid; key = profile + exec-jar digest + lake hash; `lane_servers.py ensure --key <profile>
  --attach-pid <pid>` (JSON) for Java (`PackagedServer.shared(Profile)`) and tools scripts; Python through `wb_live.lane_stack(profile=...)`.
  Outside a drill: the run's own folder.
- **Isolation as in production**: names `t<lane><worker>-<8hex>-<name>` (Python + a Java twin); on `auth` each pytest worker / JVM fork
  signs in as its own seeded user `t-<lane>-<n>`; assertions on own items only; the server-wide changers in ONE final serial stage after all
  parallel lanes; a fingerprint.
- **Own** (start-time, or the start IS the test): about 12 browser files; anywhere (3 starts), dropin (6); about 8 tools launch tests
  (test_launch, test_launcher_memory, test_clusterlakes, test_matrix_start, test_first_run, test_launchers, test_run_configs,
  lake/test_memory_caps); Java target at most 8 of the 23 listed; the lake-builder tests keep tiny lakes at `--jobs 1`.
- **Schedule**: gate 7 min (+10-20 with a new lake hash; the 3 servers started warm) -> stage 1: browser 8 + other 2 + java-it 3 forks
  (clients) + tools-a 2 (22 threads, about 35 GB, about 27 min) -> stage 2: java-core 4 + tools-b 2 + anywhere/dropin (own slots) +
  java25 2 + containers smoke (22 threads, about 30 GB, 15-18 min) -> serial + timing alone, 3-5 min. About 55 min.
- **Order with proofs** (targeted runs, never a drill): B1 the lake step; B2 drill scope in lane_servers (P6); B3 lane_profile
  open/auth/in-tree (P1, groups 1-4, P2); B4 console-other + tools onto `ensure("open")`, launch tests behind the slot, builder tests
  `--jobs 1`; B5 Java `shared(Profile)` (P5, P6); B6 per-worker users + fingerprint (P3, cross-lane); B7 the drill.sh schedule + a CPU budget
  in drill_plan.py (P7).


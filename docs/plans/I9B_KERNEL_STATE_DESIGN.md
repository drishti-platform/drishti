<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# i9b kernel and engine state design: D2, D7, D8, S2 (Fable, 2026-11-30 15:51 EST)

Design only. Read-only (greps, `cat`, `git show`/`git diff --stat` on worktrees): no build, no test, no server, no checkout; nothing written
but this file. It designs the three open BLOCK defects of `I9B_MICROKERNEL_REVIEW.md` (K: D2, D7, D8, with the owner's Q1 to Q9) and lane
S2 of `I9B_MEMORY_SPEED_REVIEW.md` (M, item 2 and section 3) under `I9B_HEAP_PLAN.md` (P, decisions D1 to D7). It reopens none of them.

Paths: `EA` = drishti-engine `java/engine-api/src/main/java/com/ash/engine`, `EH` = `java/engine-host/src/main/java/com/ash/engine/host`,
`DH` = Drishti `kernel/drishti-engine-host/src/main/java/com/ash/drishti/enginehost`, `S` = `kernel/drishti-server/src/main/java/com/ash/drishti/server`,
`CC` = `compute/drishti-compute/src/main/java/com/ash/drishti/compute`, `PY` = drishti-engines `python/pool/src/main/java/com/ash/engines/python`,
`RM` = drishti-risk `java/risk-engine-market/src/main/java/com/ash/risk/market/engine`, `IT` = `testing/drishti-modules-it/src/test/java/com/ash/drishti/it`.
A line number is the start of the lane's own scan. Line numbers of `DH` are those of the D1 branch (`i9b-d1`), the base every lane here builds on.

## 0. What is built, as read (the base of this design)

| Lane | Branch, head | What it gives this design |
|---|---|---|
| ZA | drishti-engine `i9b/engine-api-011` `c0aa570` (on lane A `fa6184b`) | `EngineApi.VERSION` 0.1.1, `Columns`, `VectorViews.indexed`, `ImageFile`; descriptors admit a patch. Every API addition below goes on this line, additive |
| D1 engine | `i9b/d1-drain-engine` `ce68922` (**on ZA**) | `Sessions.abandon`, `drain(bound)`, `inUse()`; `KeptImages` unmaps only what no session leases, `pinnedBytes()`; `EngineInstance.onQuarantine`. The tip all drishti-engine lanes here branch from |
| D1 Drishti | `i9b/d1-drain` `28a5f8e654` (on `i9a/c20` `bd72fa9724`) | `DH/CallsInFlight` per engine **generation**; `HostedEngine.shutdown` (`:526`) stops, cancels, pins. D2 and S2 reuse the generation and the pin; neither writes a second drain |
| S1 | drishti-risk `i9b/s1-build-reservation` `1f299ea` (on `release/0.2.0`) | `RM/MarketSession.java:444-531`: the build transient is reserved only while building, then resized to the held bytes; mapped rows not counted. So `Session.memoryBytes()` and `Budget.used()` are now honest weights: S2 weighs by them |
| guards | Drishti `i9b/guards` `529d4120c6` | G1 to G13 as tests, baselines not recorded: this design names the guard each item turns green |

Facts that shape the design (*code*, read today): `EngineHost.start` (`DH/EngineHost.java:108-163`) holds the host lock while it calls `h.start("")`
for each engine in turn; `HostedEngine.init` (`:428-477`) holds the engine's lock across `jar.create` (`:442`, the first run of third-party
static initialisers) and `inst.init`; `EngineInstance.init`/`start` are `synchronized` (`EH/EngineInstance.java:102,118`), so a hung `init` also
blocks `shutdown` (`:331`). The budget is `memory-mb` or a quarter of the heap (`:455`). `Sessions.evict` (`EH/Sessions.java:483-510`) counts
snapshots (`hot`) and keys (`viewers`) only. `snapshot.pinned` is parsed (`EH/EngineFile.java:45,175`) and read by nothing. The date before the
newest already has a prepare word (`HostedEngine.PREVIOUS`, `:145`, `prepareBefore` `:1208`); no shipped engine file uses it (`hot: 1` in both).
Five launchers: `CC/worker/WorkerProcess.java:95`, `S/pivot/functions/ProcessPythonClient.java:156`, `S/feeds/DataFeeds.java:290`,
`CC/env/Environments.java:272`, `PY/WorkerProcess.java:90` (+ probe `PY/PythonBinding.java:166`). The engine's worker package already carries
`pivot_fn.py` and `guard.py` (`python/worker/src/engine_python/`).

## 1. D2: creation and lifecycle bounded, off the start thread, outside the host lock

**Rule.** No engine code ever runs on a kernel thread or under a kernel lock. The host lock guards the host's own maps only.

| Aspect | Design |
|---|---|
| Start | `EngineHost.start` under its lock: licence, files, `EngineLib.scan`, one `HostedEngine` per entry, pack uses, timers. Then, lock released, each startable and enabled engine is **booted on its own lifecycle thread** (`drishti-engine-<id>-life`, one daemon thread a generation, made before any engine class is touched). Engines boot beside each other. `start()` returns without waiting; the board registers every engine at construction, so Health reads `starting` from the first second |
| Bound | each of create, init, start is one bounded call: `limits.start-timeout` in the engine file (MH 3.5's `supervision.start-timeout`; default 60 s, one setting for all three together). The waiter is the host's watch thread (`drishti-engine-watch`, its own single thread, not the scheduler that runs triggers: K D3) |
| Late | the generation is **FAILED in words**: "market-risk did not start within 60 s (in init); its start thread still runs" (`ENG-1017`, new, UNAVAILABLE). The thread is interrupted once. If it never ends it is left (daemon), its generation is dropped from the host's maps and counted (`stuckStarts`, on the engine card and in Health). Nothing it holds is unmapped (D1's pin). An administrator's start makes a **new generation** beside it, as after a pinned switch-off |
| The instance | `EngineInstance` lifecycle methods stop being `synchronized` on the engine call: the state moves by compare-and-set (NEW → INITIALISING → INITIALISED → STARTING → RUNNING; any → FAILED), the engine call runs outside the monitor, a late return after FAILED is discarded (its result closed). `failStart(words)` needs no lock (the shape of `onQuarantine`) |
| Admin transitions | `EngineHost.transition` (`:371`) takes the host lock to find the engine, releases it, then waits on the engine's lifecycle gate with a bound (the same time-out). init, start, suspend, resume, shutdown all run on the lifecycle thread. A second transition while one runs: `ENG-5020` "market-risk is starting (12 s); ask again", at once. `suspend`'s two grace periods (`:381-384`) no longer hold the host lock |
| Shutdown's own engine call | `i.shutdown()` (`:546`) is engine code: bounded the same way; late = pinned, the D1 path unchanged |
| Start preparations | `prepareOn("start")` (`:491`) runs on the lifecycle thread after RUNNING, bounded by the trigger's `max-wait`; a late one gives up its turn (K D3) and the engine says "preparing" as today |
| Readiness | unchanged in meaning: readiness waits for engines as today, but at most each engine's `start-timeout`; then it goes UP with the late ones FAILED in words. Broken parts never stop the start |
| Cluster (3) | per node; the state travels in the node's health digest, never in the switch ledger (K D13). A peer asked for an engine FAILED here answers its own state |

**Files.** drishti-engine: `EH/EngineInstance.java` (`:102-175,331`), `EH/EngineFile.java` (`Limits`, `:115`, key `start-timeout`),
`EH/EngineTemplate.java`, new `EH/Lifecycles.java` (the gate: one thread, bounded submit; JDK only), `spec/1/SPEC.md` 7.1, 9.1, 11.2 (`ENG-1017`),
`engine-host/api-surface.txt`. Drishti: `DH/EngineHost.java` (`:108-163,371-396`), `DH/HostedEngine.java` (`:428-560`, `transition` `:575`),
`S/enginehost/EngineHostConfiguration.java:117-125`, `S/enginehost/EngineHostController.java` (the state words), `config/engines/*.yaml` (no change:
the default applies), `CONFIGURATION.md` (generated). **API:** none in `EA` (`LifecycleState` keeps its values: INITIALISING and STARTING are host states
shown as `starting`).

## 2. D7: the worker seam (`EngineContext.workers()`, API 0.1.1, owner Q2)

**Rule.** One supervisor, in `com.ash.engine.host.process` (hidden from engines, as `Platform.HOST_ONLY` already says). An engine reaches it only
through three types of the engine API. An engine holds no `ProcessBuilder`, no thread, no interpreter path.

```java
// EA/EngineContext.java (additive)
default Workers workers() { return Workers.NONE; }      // NONE.start(..) throws ENG-7005 "this host starts no worker processes"
// EA/Workers.java
public interface Workers { Worker start(WorkerSpec spec) throws EngineException; Workers NONE = ...; }
// EA/WorkerSpec.java: a plain value (P3): no host object, no path outside the engine's work folder
public record WorkerSpec(String name, Kind kind /* PYTHON, JAVA */, String entry /* module or main class */, List<String> args,
    List<String> codePath /* under workDir() */, int min, int max, String mode /* auto, fork, warm */, String isolation /* standard, strict */,
    long memoryBytes, int cpuSeconds, int recycleAfter, Duration idleStop, Duration startTimeout, double batchShare) {}
// EA/Worker.java: a supervised set of 0..max processes of one spec
public interface Worker extends AutoCloseable {
    byte[] call(String op, byte[] body, RequestClass c, Control control) throws EngineException;   // blocks the caller's engine thread to its deadline
    void cancel(String requestId);  void kill(String why);  Status status();   // running, restarting, failed (words), exits, last exit code
    @Override void close(); }
```

| Aspect | Design |
|---|---|
| Who owns what | the supervisor: start, the framed channel (call ids, the wire version in `ready`: P2), ready wait, exit watch, kill, restart with back-off, the breaker, the fair queue and batch share, min/max and idle stop, recycle, the sandbox entry (`guard.py` moves beside it: P10). The engine: what a call means (code items, approvals, SDK, frame files under its work folder, outputs) |
| The interpreter | the host's, resolved once (`PythonSetting`, section 3) and put into the command by the supervisor's Python builder. A `java` worker (phase 2) is a second builder of the same supervisor (P1) |
| Failure words | worker exits mid-call: `ENG-7001` with a retry time; wire version: `ENG-7002`; sandbox not available here: `ENG-7004`; no seam on this host: `ENG-7005` (new). A start time-out is not a breaker exit (K D9). Three exits within the breaker window: the Worker is `failed` in words and the engine's health says so through `hostReasons` (K D6); the engine is not quarantined |
| Windows (K D9) | each request frame carries its deadline and the worker ends itself past it; a reader thread in the worker ends it when standard input closes; the start sweep kills only a PID recorded under `<data>/engines/<id>/workers/` whose start instant matches (`ProcessHandle.info()`), never by name; commands are `python` or `java` with arguments only |
| Budget | a Worker's `max x memoryBytes` is RAM outside the heap: it goes into the ledger's RAM column (section 4), never into a heap slice |
| A host without it | `Workers.NONE`: the python engine's `init` refuses in words, the engine is off in words, the start is not stopped |
| Guards | G3 (python engine: no host class, containment findings zero), G4 (`ProcessBuilder`, `Runtime.exec` only in `com.ash.engine.host.process`), G5 unchanged |

**Files.** drishti-engine: new `EA/{Workers,Worker,WorkerSpec}.java`, `EA/EngineContext.java`, `engine-api/api-surface.txt`; new
`EH/process/{Supervisor,WorkerSet,Channel,Launch,Breaker,PidRecord}.java` and resource `process/guard.py`; `EH/HostContext.java:69` (a `Workers`
argument, default NONE); `engine-tck` (the kit host gives the same supervisor; law `workers`); SPEC 6, 8.4, 11.2, 17.2. drishti-engines:
`PY/{WorkerProcess,FairQueue}.java` deleted, `PY/PythonPool.java` (`:159-160,371`) reduced to calls on a `Worker`, `PY/PythonBinding.java:166`
(the probe becomes `Worker.status()`), `PY/PoolSettings.java` (section 3), `python/worker/src/engine_python/{worker,guard}.py` (frames; guard moved),
`python/pool/pom.xml:17` (the engine-host dependency removed). Drishti: `DH/HostedEngine.java:456` (passes `supervisor.workersFor(id)`),
`DH/EngineHost.java` (one `Supervisor` a server; `Ports` gains the resolved interpreter), `S/enginehost/EngineHostConfiguration.java`.

## 3. D8: the python fold (owner Q3, Q9: five launchers, all in i9b)

**Rule.** One place starts a process (the supervisor), one rule finds the interpreter, one file names pools, one engine runs Python.

| Topic | Design |
|---|---|
| Pools | a named map in the python engine's options: `pools: { <name>: { workers: {min,max}, memory, cpu-seconds, mode, isolation, environment/lock, timeout, timeout-batch, batch-share, idle-stop, recycle-after } }`. One `Worker` a pool. **The site's home stays `config/compute/compute.yaml`** (`pools:`, `:37-66`): the kernel reads it as today and hands the map to the engine as options at init; `config/engines/python.yaml` holds the switch and limits only. An i9a site's file is read unchanged (K D12b); an unknown key is refused in words, never replaced by a default |
| Defaults by OS (Q3) | first-party pools (`default`, `pivot-fn`, any pool with `engines:`): `isolation: standard`; `mode: auto` = fork on Linux and macOS, warm on Windows. The pool for code people write (`python` in `compute.yaml:52-60`): `strict` + `fork` on Linux; on Windows and macOS it is **off in words** (`ENG-7004`: "the strict sandbox is Linux only; Python items, Python-driven tables and Notebook cells are off on this node"). The same as today's `compute.yaml`. Each pool has its own state; one pool off never turns another off |
| The settings record | `PY/PoolSettings` validates values only. `strict` with `warm` (`:81-83`) and the OS check (`PythonBinding.java:181`) stop throwing `IllegalArgumentException` at construction: they resolve to a pool state (`off`, with the sentence). The engine default for an unnamed pool becomes `standard` (today `strict`, `:78`): strict is chosen by the pool that needs it. The OS is asked of the host (`Workers` answers what it offers), not of `os.name` (`:64,138`; the kit forbids property reads) |
| The interpreter | one rule, `kernel/drishti-api/.../PythonSetting.java`: `DRISHTI_PYTHON` > `compute.python` > `drishti.python` (written by setup) > `python` on Windows, `python3` elsewhere. `PY/PoolSettings.command()` (`:131-138`) and the option `interpreter` are deleted from the engine. The supervisor probes it once at start (version, bounded 20 s) and caches the verdict by path and file time |
| Windows, no `.exe` of ours | the supervisor starts only `<interpreter> -I -m <module>` or `<interpreter> <script.py>`; never `pip`, `py`, a console-script or anything under a `Scripts` folder; an interpreter path under `Scripts` (a venv) or `WindowsApps` (the Store alias) is refused in words with what to set. Nothing is installed (`Environments` already prints the command and runs none, `:46-49,229`). G4 adds a constant scan for `Scripts`, `.exe`, `.cmd`, `.bat`, `pip` in launcher sources |
| Python version | one constant beside `PythonSetting` replaces the three probes' own `3.10` (`PY/PythonBinding.java:166`, `ProcessPythonClient.java:181`, `Environments`). Below it: off in words. The tested Windows version is 3.13 (decision O4) |
| Fan-out, cluster | stays in the kernel (`CC/cluster/**`, `CC/shard/**`): it is routing. Per-node worker counts stay per-node settings; a node whose python engine is off is skipped by fan-out and says so (K D13) |
| Reactive, approvals | reactive (`CC/reactive/**`) moves as a caller: `ComputeService`'s signatures stay, its body becomes an ask of the python engine. Approvals: the decision store, identity and audit stay the kernel's; the engine checks digests (`PY/ApprovedCode.java`). Which side reads the approved set at run time is the lane's first impact scan (not traced here) |

| # | Launcher today | After the fold |
|---|---|---|
| 1 | `CC/worker/WorkerProcess.java:95` (+ `Scratch`, `Sdk`, `ReadOnly`, `CC/Pool.java`, `CC/PoolSettings.java`, `CC/sched/**`) | deleted; `CC/ComputeService.java:67` routes a named pool to the engine |
| 2 | `S/pivot/functions/ProcessPythonClient.java:156` | deleted; `PythonFunctionClient` asks the engine's `pivot-fn` pool (`pivot_fn.py` is already in the engine's worker) |
| 3 | `S/feeds/DataFeeds.java:290` (a one-shot `tools/drishti.py feed run`) | `Supervisor.job(JobSpec)`: a kernel job (script, log file, exit watch, run lock); the kernel is a host and may call the supervisor directly |
| 4 | `CC/env/Environments.java:272` (library check) | `Supervisor.job` |
| 5 | `PY/WorkerProcess.java:90`, probe `PythonBinding.java:166` | `EngineContext.workers()` (section 2) |
| 6 | lane E's lake maintenance (planned) | `Supervisor.job` from its first commit; no sixth launcher is written |

**Files.** drishti-engine: `EH/process/{Supervisor,Launch}.java` (`job`, the Python builder). drishti-engines: `PY/{PoolSettings,PythonPool,PythonBinding,PythonSession}.java`,
`python/engine/src/main/resources/META-INF/drishti-engine/python.engine.yaml` (`:48-64`: `pools`, no `interpreter`, api 0.1.1). Drishti: rows 1 to 4
above, `CC/ComputeService.java`, `CC/ComputeSettings.java`, `kernel/drishti-api/.../PythonSetting.java` (the constant, the `Scripts`/`WindowsApps` rule),
new `config/engines/python.yaml`, `config/compute/compute.yaml` (comments only), `tools/launch/*.py` only if they pass an interpreter. **API:** none beyond section 2.

## 4. S2: engine state by bytes, for every engine

**Rule (M section 3).** State is welcome when it is mapped; the unit is bytes; warm state is a loan; a build reserves only while it builds (S1).

| Part | Design |
|---|---|
| The ledger | `S/caches/MemoryBudget` gains engine slices beside its cache pools: one **engines pool** = heap x (`squeeze-at` 0.85 - cache share - in-flight share), and a slice an engine. `Runtime.maxMemory` leaves `DH/HostedEngine.java:455` (G7). A second column lists node RAM outside the heap: kept images and input files mapped (`KeptImages.bytes()`, `InputVectors` after ZH), pinned bytes (D1), workers (`max x memory`, section 2). Shown in Admin, Caches |
| A slice (P D4, K Q7, P6) | `limits.memory-share` (new key; a fraction of the heap) resolved to bytes at start and shown. `limits.memory-mb` stays: with a share it is a ceiling (`min`); alone (an i9a site's file) it is the slice, explicit. **Shares always fit**: if they sum over the engines pool each is scaled down in proportion and the log says the figures. **`ENG-1016` only for explicit `memory-mb`**: when those sum over the pool, the engines that do not fit (in id order) are off in words with the sum; the others start |
| Floor and loan | a slice is a **floor**. `EH/Budget` gets a parent (`EH/BudgetPool`, one a host): a reservation fits when the engine stays within its floor, or when the pool as a whole has room (the loan). Bytes over the floor are warm by definition and yield first |
| Weights | a session weighs `Session.memoryBytes()` (heap; honest after S1 and ZC); its mapped bytes are counted in the RAM column, limited by `disk-gb` as today, never in the slice |
| Pinned | `snapshot.pinned: { date: [latest, previous] }` (the key exists, unused): the shipped default for an engine with a `date` dimension and a prepare ask; `Sessions.pin(Set<Snapshot>)` is set by the host at start and whenever the newest date moves (`HostedEngine.java:1138-1141`). Pinned = the shared (`all`) session of those dates and their prepared answers. Both shipped engine files gain the `previous` prepare asks (the code path exists, `:1208`) |
| Warm | every other session: further dates, per-viewer sessions, and inside a session whatever the engine calls warm (market-risk: other currencies', matured and override books). Kept while there is room, least recently used first out. `hot` and `viewers` stay as upper limits (shipped: `hot: 10`, the in-tree `hot-dates`; `viewers: 8`, ccr 2 until ZC); the bytes decide below them |
| Yield before refuse | `Budget.take` (`EH/Budget.java:41-57`) on a shortfall calls the yield hook **outside every lock**, then tries again, at most twice. Order: (1) this engine's warm sessions, least recently used, through `Sessions.yield(bytes)`: only `closable` ones (`:512`: no call, ready), by the D1 close path, image kept; (2) `Session.trim(bytes)` on its remaining sessions (books inside a pinned session); (3) other engines' bytes over their floor, same two steps; (4) pinned sessions with no call, previous before newest; (5) `ENG-5002`, whose words now say what was closed and what is held by running calls. A yielded pinned snapshot is prepared again by a `room` trigger when the engine is back under 70% of its floor for 60 s, and in any case the next ask maps it (71 to 333 ms, *measured* in M) |
| Never | no yield closes a session a call holds (D1: an unmap under a reader ends the process); a refusal is not a quarantine; yields and pins are run-time state: health digest, never the switch ledger |
| Heap pressure | `MemoryBudget.squeeze()` (`:166`) calls the same hook (`EngineHost.yieldWarm(bytes)`) after the answer cache: this is MH step 6's governor order; S2 gives the hook, MK-3 the governor and K D4's culprit rule |
| Cluster of 3 | a slice is a share of each node's own `-Xmx`; the pinned set is derived from the data, so the three agree without talking; yields are local. Start prepares are staggered by member ordinal x `quiet` (5 s) so three nodes on one machine never build the same book at once (`Ports` gains the ordinal). `drishti.memory.node-ram-mb` (optional): Health warns when heap + mapped + workers of the node pass it. Kept images stay in a per-node folder (K D11); one shared folder and viewer affinity are i9c (M item 12) |

| Engine | Pinned | Warm (yields) | Share shipped (floor) | Change in the engine |
|---|---|---|---|---|
| market-risk | newest + previous: reporting-currency book, the four prepares | further dates; viewers; other currencies', matured, override books | 0.10 | `Session.trim`: closes warm books least recently used, image kept (`RM/MarketSession.java:79,717-720`) |
| ccr | newest: tree, bank, SIMM both sides | previous date (opened at first ask); what-if books | 0.50 with `memory-mb: 768` as ceiling until ZC; then 0.06 and `viewers: 8`, changed in ZC's commit | none (`trim` default) |
| query | nothing | nothing; answers live in the host's answer cache | 0.05 (a ceiling on one request's transient) | none |
| capacity | nothing | nothing | 0.01 | none |
| indicators | nothing | the latest table's rows: yields whole | 0.02 | none |
| genomics-workbench | nothing | a cohort's rows, also closed after 15 idle minutes (`idle-close`) | 0.05 | none |
| python | `workers.min` processes (0) | idle workers stop (`idle-stop` 300 s) | no heap slice; RAM column | none (the supervisor's) |
| kernel-built engines (`var`, `exposure`, `pivot`, `mr-cube`, `sensitivities`, `simm`, `frtb-sa`, `flight`, `dataload`, `memory-lake`) | not hosted sessions | their existing cache pools | a ledger row each (their pool), no slice | none in i9b; their state was not read (section 8) |

On `-Xmx1024m` after ZC (M's proposal, to be checked by M2 and M9): caches 0.35, engines pool 0.24 (0.10 + 0.06 + 0.08), in flight 0.25, free 0.16.

**Files.** drishti-engine: `EA/Session.java` (`default long trim(long bytes) { return 0; }`), `EH/Budget.java`, new `EH/BudgetPool.java`,
`EH/Sessions.java` (`pin`, `yield`, byte target in `evict` `:483`), `EH/EngineFile.java` (`memory-share`, `pinned` read), `EH/EngineTemplate.java`,
SPEC 7.2, 8.3, 9.1; api-surface. Drishti: `DH/HostedEngine.java` (`:455,463`, pin on data version `:1138`, the `room` trigger), `DH/EngineHost.java`
(`yieldWarm`, the stagger, `Ports`), `S/caches/MemoryBudget.java` (`:166,236,251`), `S/enginehost/{EngineHostConfiguration,EngineHostController}.java`,
`config/engines/{market-risk,ccr}.yaml` (`:82-84`, `:69-71`; share, pinned, `previous` asks, `hot: 10`), new files for the platform engines only where
lanes H, I, J add them, `IT/RiskSpeedCheckTest.java:119-121` (the three over-heap settings deleted, P 2.5), Admin caches JS. drishti-risk:
`RM/MarketSession.java` (`trim`), `market-risk.engine.yaml` (api 0.1.1). **A6 (P 2.5) is this lane's ledger work: one build, not two.**

## 5. API 0.1.1 additions of this design (all additive; `api-surface.txt` regenerated; a 0.1 engine keeps loading)

| Type | Change | For |
|---|---|---|
| `EngineContext` | `default Workers workers()` | D7 |
| `Workers`, `Worker`, `WorkerSpec` (new) | section 2 | D7, D8 |
| `Session` | `default long trim(long bytes)`: release up to that much warm heap, answer what was released | S2 (decision O1) |
| SPEC 11.2 | `ENG-1017` (did not start in time), `ENG-7005` (no worker seam); `ENG-1016`, `5026`, `7003`, `7004` stay as K reserved them | D2, D7 |
| engine file (host, not `EA`) | `limits.start-timeout`, `limits.memory-share`, `snapshot.pinned` put to use | D2, S2 |

An engine that calls `workers()` or overrides `trim` says `api: "0.1.1"` (python and market-risk do; ccr moves with ZC). No 0.2 step is taken.

## 6. Tests to write first (each red today; the fault case is marked F)

| # | Test (module) | Asserts |
|---|---|---|
| T-D2-1 | `LifecycleBoundTest` (EH) | create, init, start each late: FAILED with `ENG-1017` naming the step; the late return is discarded and closed; a second transition meanwhile is `ENG-5020` at once |
| T-D2-2 **F** | `EngineHostStartBoundTest` (DH tests, a fault engine JAR: a static initialiser that hangs, an `init` that hangs, a `start` that ignores interrupt) | `host.start()` returns in under 2 s; the neighbour is RUNNING and answers; the hung one FAILED in words; a transition of the neighbour is not blocked (the host lock is free); shutdown of the hung one returns within its bound; an administrator's start makes a new generation; `stuckStarts` 1. K's F3 at packaged level reuses the JAR |
| T-D2-3 | guard G9 baseline for `DH`: no unbounded `lock()`, `get()`, `join()` on an engine path | zero |
| T-D7-1 | `WorkersSeamTest` (EH, an echo worker started as a child `java`) | 1,000 concurrent calls answer by call id; the wire version is in `ready`; a call past its deadline is cancelled then killed |
| T-D7-2 **F** | same class | the worker killed by its exact PID mid-call three times: `ENG-7001` with a retry time, restart with back-off, the third is `failed` in words; a start time-out does not count as an exit; standard input closed ends the worker; the start sweep leaves a PID whose start instant differs |
| T-D7-3 | `WorkersNoneTest` (EA), kit law `workers` (engine-tck), G3 on the python JAR, G4 | NONE refuses with `ENG-7005`; the python engine has no `ProcessBuilder`, no thread, no `com.ash.engine.host` type |
| T-D8-1 | `PoolDefaultsTest` (PY; the OS given by the test host, not a property) | Windows, shipped file: every first-party pool constructs (`standard`, warm); the people pool is `off` with the sentence; no exception. Linux: strict + fork. macOS: standard + fork, people off |
| T-D8-2 **F** | `PythonAbsentTest` (DH tests) + K's F11 | interpreter missing, below the floor, under `Scripts`, under `WindowsApps`: the host starts, the engine and each pool say why, no retry storm |
| T-D8-3 | `ComputeYamlUpgradeTest` (CC) | the shipped i9a `compute.yaml` and one with site pools map to the same pool settings as today; an unknown key is refused in words |
| T-D8-4 | `FoldParityTest` (IT): recorded requests of launchers 1 to 4, **recorded green before the fold** | the same answers after it; G4 counts zero launch sites outside the supervisor |
| T-S2-1 | `BudgetYieldTest` (EH) | a full budget of warm sessions: a reservation succeeds after the least recently used closed; pinned stay while any warm exists; borrowed bytes yield to another engine's floor; `trim` is asked before a pinned session closes |
| T-S2-2 **F** | same class | every session held by a running call (the `AbandonedCallsTest` pattern, a call reading a mapped image in a loop): `ENG-5002` in words naming what is held, nothing unmapped, the JVM alive; when the call ends the next ask fits |
| T-S2-3 | `SessionsBytesTest` (EH) | newest and previous survive asks of four further dates; the pin follows a new newest date; `hot` and `viewers` still bound from above |
| T-S2-4 | `BudgetSlicesTest` (S; P's H-T8 with K Q7) | the shipped files on 1024m fit and the check is silent; shares over the pool are scaled and said; explicit `memory-mb` over the pool: `ENG-1016` with the sum, the others start |
| T-S2-5 | `MarketTrimTest` (drishti-risk) | `trim` closes other-currency books first, the reporting book stays, the image stays, the next ask of a trimmed book is a map; `memoryBytes` falls by what `trim` answered |
| T-S2-6 | `PreparedDateTest` (IT, heavy, at the gate only) | `first_ask_previous_date_ms` at most 500; a third date with the slice full answers, the card shows one yield, no `ENG-5002` |
| T-S2-7 | mini-drill case F13 (three nodes, the existing net harness, harness ports only) | small slices, four dates asked on each node: no refusal, each node's digest shows its yields, no file under `config/` and no ledger row changes |

Goldens rule of P section 4 holds for S2 and the market `trim` (no figure may move; a lane whose golden moves stops and reports).

## 7. Lanes, order, model, and what waits

| Order | Lane | Content | Repo, base | Model, size | Start |
|---|---|---|---|---|---|
| 1 | **W1** | D7 API + supervisor (`EH/process`), `Supervisor.job`, T-D7-* | drishti-engine, on `i9b/d1-drain-engine` | Opus, 4 d | now |
| 1 | **L1** | D2 engine side: `EngineInstance` states, `Lifecycles`, `start-timeout`, T-D2-1 | drishti-engine, same base (after W1 in `HostContext` only) | Opus, 1.5 d | now |
| 1 | **S2e** | `Budget` yield, `BudgetPool`, `Sessions.pin/yield`, `Session.trim`, `memory-share`, T-S2-1..3 | drishti-engine, after L1 (`EngineFile`) | Opus, 2 d | now |
| 2 | **W2** | D8 engine side: pools, settings, worker frames, T-D8-1 | drishti-engines, on lane K `fd31790` + W1 installed in the lane's own repository folder | Opus, 3 d | after W1 |
| 3 | **L2** | D2 Drishti side, T-D2-2, T-D2-3 (first slice of K's MK-2; FC-3, D3, D5 follow in the same lane) | Drishti, on merged i9a + D1 | Opus, 2 d | after the merge, D1, L1 |
| 4 | ZH | as P | Drishti | Opus | after L2 (both edit `HostedEngine.init`) |
| 5 | **S2h** | S2 host: ledger, slices (A6), pin, `room`, stagger, engine files, T-S2-4, 6, 7 (K's MK-3 adds the governor after) | Drishti, after ZH; `ccr.yaml` share changes again in ZC | Opus, 3 d; Sonnet for files and Admin JS | after ZH, S1, S2e |
| 5 | **S2r** | market `trim`, T-S2-5 | drishti-risk, on S1 | Opus, 1 d | after S1 is merged and S2e installed |
| 5 | **W3** | D8 Drishti callers: rows 1 to 4, `compute.yaml` mapping, `python.yaml`, T-D8-2..4 (T-D8-4 recorded first, on the merged i9a) | Drishti | Sonnet for the rewiring, Opus for `ComputeService` and reactive's seam | after the merge, W2 |
| 6 | gate | K's mini-drill F1 to F13, Fable gate, the one drill | all | Fable | all merged |

**With the other lanes.** S1: before S2e's weights mean anything; no shared file. D1: the base of all; S2's yield and D2's late start use its close
and pin paths. ZA: the API line; W1, L1, S2e add to its `api-surface.txt` one after another (never beside each other). ZH: after L2, before S2h
(order in `HostedEngine`: D1, L2, ZH, S2h, then M's S4); ZH's `InputVectors` bytes join S2h's RAM column. ZC: after ZH; it lowers the ccr share and
lifts `viewers`. K: W2's base; its five descriptors already move to 0.1.1. B: `starting`, `stuckStarts`, pool states and yields reach Health
through `hostReasons` (K D6, lane A-fix) and B's `Type.KERNEL` rows `memory` and `workers`; no shared file. C: none of these states is a switch
(G10); the python switch and `enabled` are read from C's ledger source once C lands (K D13: confirm the path in L2).

**Waits for the i9a merge:** every Drishti edit (L2, S2h, W3, ZH), `config/**`, `IT/**` and `PackagedServer`, CONFIGURATION and docs, the packaged
T-S2-6 and F13, drishti-risk (S2r, after S1's merge to its develop), `platform.yaml` pins. **Can go now:** W1, L1, S2e (drishti-engine only),
then W2 (drishti-engines). No heavy job before the gate except T-S2-6, once.

## 8. Decisions for the owner, and what was not checked

| # | Question | Recommendation |
|---|---|---|
| O1 | `Session.trim(bytes)` in API 0.1.1 (M said "nothing new") | **Yes.** Without it a pinned market-risk session cannot give back its warm books; the default (0) costs other engines nothing |
| O2 | A slice as a floor with a loan from the engines pool, or a hard limit | **Floor and loan**: it is what "warm while there is room" means across engines; refusals stay bounded by the pool |
| O3 | Pools stay in `config/compute/compute.yaml`, or move to `config/engines/python.yaml` | **Stay**: one home, no site file changes at the upgrade |
| O4 | The Python floor: keep 3.10 as one constant (3.13 the tested Windows version), or 3.13 everywhere | keep 3.10, one constant; raising it switches Python off on existing sites |
| O5 | `hot: 10` as the shipped upper limit with newest + previous pinned | yes (the in-tree figure); bytes decide below it |

Not checked: the body of lane B and lane C code; `CC/reactive`, `CC/approval` and `CC/cluster` call paths (the fold's first scan); whether
`StartPreparations` holds readiness today; the kernel-built engines' state; `engine-tck`'s host (assumed to construct `HostContext`); the shares
at 100,000 positions (M9); Windows behaviour of the sweep and the stdin reader (the owner's run). No figure here is measured by this pass.

## Owner decisions (2026-11-30)
O1-O5 (recorded as K1-K5 in the lead summary) all as recommended: Session.trim(bytes) in API 0.1.1; engine slice = floor with a loan from the engines pool; Python pools stay in compute.yaml; Python floor 3.10 as one constant (3.13 tested on Windows); hot: 10 shipped with newest + previous pinned, bytes decide below it.

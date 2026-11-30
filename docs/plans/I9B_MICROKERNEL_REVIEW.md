<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# i9b microkernel phase 1: critical design review (Fable, 2026-11-30 13:28 EST)

Read-only (greps, git, files on disk): no build, no test, no server, no checkout. Reviewed: `I9_MICROKERNEL_HARDENING.md` (MH),
`I9B_ANALYSIS.md` (decision M1, section 2), `I9B_PREBUILD_REVIEW.md`, `I9B_LANE_C_DESIGN.md`, `I9B_HEAP_PLAN.md`. Code: Drishti `i9a/c20`
`f1b41a76b9` (worktree `i9a-c20`), drishti-engine `i9b/health-api` `fa6184b` (`i9b-a`), drishti-engines `i9b/engines-base` `fd31790`
(`i9b-k`), Drishti `i9b/kernel-health` `0a0e7a05e2` (`i9b-b`, commit text and two files only).

Paths: `EA` = drishti-engine `java/engine-api/src/main/java/com/ash/engine`, `EH` = `java/engine-host/src/main/java/com/ash/engine/host`,
`DH` = Drishti `kernel/drishti-engine-host/src/main/java/com/ash/drishti/enginehost`, `S` = `kernel/drishti-server/src/main/java/com/ash/drishti/server`,
`MR` = `kernel/drishti-module-runtime/src/main/java/com/ash/drishti/module`, `CC` = `compute/drishti-compute/src/main/java/com/ash/drishti/compute`,
`PY` = drishti-engines `python/pool/src/main/java/com/ash/engines/python`. A line number is the start of the lane's own scan.

## Verdict

**NOT A GO as written. Phase 1 is the right cut, but four defects must be designed before their steps are coded (D1, D2, D7, D8), and
two steps are already coded (MH 1 and 5, lane A `858438d`) and need a fix-up (D4, D6).** The largest finding is not in MH at all:
switching an engine off while an ask runs can unmap memory a thread is still reading, which ends the JVM (D1). Phase 1's quarantine
makes that path more frequent, not less. Second: the python fold and the supervisor have no design that fits the class loading rules
(D7, D8), and on Windows the python engine's defaults refuse to construct. The guards of section 3 and the D1 fix go first.

## 1. The phase-1 steps against the code

Phase 1 by M1 = MH steps 0 to 7, 15, 16, 19 and the kit laws `cancel`, `overrun`, `leak`, `alloc`.

| MH step | Exists today (evidence) | What the step changes | Principle served |
|---|---|---|---|
| 0 baselines B1, B3 | not recorded | figures in BENCHMARK.md before any default talk | measured, not assumed |
| 1 discovery loads no class | **coded** (lane A): `EH/EngineJar.java:118` loads lazily, not initialised; `:386-397` `create` initialises at first creation | none left in engine-host; Drishti still creates on the start thread (`DH/HostedEngine.java:421`): see D2 | broken parts never stop start |
| 2 scan in engine-host | scan only in the kit: `engine-tck/.../Delivery.java:47-74` (one list mixes containment and determinism findings) | moved to `EH`, run at discovery, cached by SHA-384, shown; needs the vocabulary of D14 | one way (one scan class) |
| 3 FC-3 ask pool | ask on the caller's thread: `DH/HostedEngine.java:745`; requests are virtual threads (`application.yaml:24-25`); five thread-locals: `HostedEngine.java:128,136,146,852`, `LakeInputs.java:64`; one pool per engine `:433` (work pool only) | ask pool + explicit ask context; caller released at the deadline | failure isolation; no carrier thread held |
| 4 watchdog | none: `EH/HostControl.java:64-72` is cooperative; `EngineInstance.suspend:134-144` drains by count | overdue, stuck, quarantine `ENG-5026`; interrupt is a cancel | kernel stays up and says it |
| 5 error boundary, bounded poll | **coded** (lane A): `EH/EngineInstance.java:275-309` (`ENG-5027` quarantine), `EH/HealthBoard.java:156-185` (50 ms, one call in flight) | Drishti side not wired: nothing reads `quarantined()`, sessions and budget stay held (D4); the host's one scheduler thread still shares the poll with asks (D3) | health contract; broken parts |
| 6 memory slices, ceiling, governor | `DH/HostedEngine.java:434` a quarter of the heap each; `EH/Budget.java:41-57` counts reservations only | slices of `S/caches/MemoryBudget`, per-thread allocation ceiling, governor; carries heap plan A6 | minimal heap; never raise `-Xmx` |
| 7 one supervisor | five Python launchers, not three: `CC/worker/WorkerProcess.java:95`, `S/pivot/functions/ProcessPythonClient.java`, `S/feeds/DataFeeds.java:290`, `CC/env/Environments.java:272`, `PY/WorkerProcess.java:90` (+ probe `PY/PythonBinding.java:166`); lane E plans a sixth | start, framed channel, ready, exit watch, kill, restart in `com.ash.engine.host.process` | one way per job; Windows (`python`/`java` only) |
| 15 probe before bind | in-process load: `CC/linalg/NativeBlas.java:205`; live switch and canary exist (`Blas.java:236,318`) | self-test in a child `java` first; fall back in words | broken parts; optional externals |
| 16 modules | 14 files create threads (MH said 13, the analysis 11): banking `exposure/{ExposureOfficial,ExposureService,ExposureTier}`, `var/{VarConfiguration,VarMatrix,VarOfficial,VarPvStreamPlugin,VarService,VarShardBooks,VarShardRows,VarShards,VarTier}`, `marketdata/MarketLanding`, `trading/TradingLanding`; no run-time `failed` (`MR/runtime/ModuleHealth.java`; lane B adds the value) | kernel executors, scan rules in `ModuleConformance`, one call guard, `failed` | failure isolation |
| 19 python fold | Drishti: named pools, per-node counts, fan-out (`CC/ComputeService.java:67`, `cluster/`), environments (964 lines), approvals (582), reactive (3,830); engine: one pool per instance | the engine on the supervisor; Drishti's pools deleted | one way per job |

## 2. Defects and gaps

| # | Sev | Defect | Evidence | What to do |
|---|---|---|---|---|
| D1 | **BLOCK** | **Switch-off mid-ask can end the JVM.** `shutdown` neither cancels nor drains: it closes every session and unmaps every kept image while a call may still read a mapped view. On Java 21 the unmap is `Unsafe.invokeCleaner`; a read after it is a fault of the process, not an exception. MH 4.2 "sessions are abandoned" is silent on their mapped leases; a later "administrator's start" or shutdown unmaps under the stuck thread. Heap plan Z1 adds more leased mappings (`InputVectors`) and lists this as "not checked" | `DH/HostedEngine.java:491-510`; `EH/Sessions.java:536` ("calls in flight should have been cancelled first"); `EH/KeptImages.java:513-519,531-536` (drop ignores `readers`); `kernel/drishti-api/.../FileMaps.java:120-135` | One rule, before step 4: shutdown = suspend (drain, cancel, drain), then close only sessions with no call; a session with a call is **abandoned** (a first-class `Sessions` operation) and its leases are **pinned**: never unmapped, file never deleted, until the call ends or the node exits; pinned bytes shown in Admin. Kept images and `InputVectors` share the one lease path |
| D2 | **BLOCK** | **Creation and lifecycle calls are unbounded on the server's start thread.** Step 1 moved third-party static initialisers from discovery to first creation, which Drishti runs inside `EngineHost.start` under its lock. A hanging `init` stops the start and holds the lock every later transition and `close` need. FC-3 names the lifecycle methods but gives them no deadline in process (`start-timeout` exists only in MH 3.5) | `DH/EngineHost.java:144-153,371`; `DH/HostedEngine.java:421,451,468` | create, init, start, suspend, resume, shutdown go through the same boundary on the engine's pool with `supervision.start-timeout`; engines start beside each other, not in the start thread; late is FAILED in words |
| D3 | HIGH | **One host thread still couples all engines.** The health round, the data-version look ("runs asks and preparations") and every `schedule` trigger's asks share one scheduler thread; a slow scheduled ask stalls every engine's poll. `StartPreparations` runs start preparations one at a time for the whole JVM with no bound: one hanging preparation blocks the others and keeps `busy()` true | `DH/EngineHost.java:157-160,228,242`; `HostedEngine.java:1420`; `kernel/drishti-api/.../StartPreparations.java:43-61` | poll and watchdog on their own threads; triggers on the engine's ask pool; a start ticket gives up its turn at its deadline |
| D4 | HIGH | **Out-of-memory quarantine blames the thread that met the error.** In one heap that is the victim as often as the cause; `health()` and `stats()` also quarantine. Nothing frees the quarantined engine's sessions, so the heap stays full and the next engine is quarantined (a cascade). `-XX:+HeapDumpOnOutOfMemoryError` stops the node for the dump at the first error | `EH/EngineInstance.java:196,232,297-309`; `tools/launch/serverstart.py:121` | `contain` calls one host hook: run the governor, abandon the sessions of the engine furthest over its slice (step 6's counters), release its budget. Until step 6 lands the words are honest: "out of memory met in a call of X; the cause may be elsewhere". Step 5's Drishti wiring gets an owner (no lane has it) |
| D5 | HIGH | **FC-3 is under-designed in four places.** (a) An engine thread that calls back into the host (`EngineContext.peer`, a supplier, a preparation's own asks) needs a second ask-pool thread; with no queue this is `ENG-5001` or a self-wait. (b) `inFlight` and the admission place must follow the engine thread, not the released caller, or suspend drains too early (D1). (c) Single flight (`HostedEngine.java:726`): what happens to an answer that completes after its owner was released. (d) Session open (`engine.session`) is also engine code on the caller's thread | `EH/HostContext.java:135`; `EH/EngineInstance.java:260-268`; `EH/Sessions.java:219` | nested asks of the same engine run inline on the calling engine thread (the ask context carries it); counts move in the task's `finally`; a late complete answer is kept (it is stamped and whole); open goes through the pool |
| D6 | HIGH | **The new run-time states have no place in the health contract.** `EngineInstance.health()` returns the engine's own verdict when it agrees with the lifecycle: host reasons (stuck, over its slice, shed, worker restarting) have no channel. `Lifecycle.Type` is MODULE, PACK, CONNECTOR, ENGINE: no row for the kernel's own parts (governor, watchdog, supervisor, native probe). `Blas.Status.health()` answers the strings "OK"/"DEGRADED": a fifth shape. The bounded poll exists twice (lane A `HealthBoard.round`, lane B `HealthCalls`) | `EH/EngineInstance.java:205-207`; `i9b-b .../lifecycle/Lifecycle.java:37`, `HealthCalls.java`; `CC/linalg/Blas.java:92` | `EngineInstance.hostReasons` merged into every verdict; `Type.KERNEL` rows (`memory`, `workers`, `native-blas`); one bounded-call class in engine-api (JDK only) used by both boards; `HealthBoard` polls an interface, not `EngineInstance` (P12) |
| D7 | **BLOCK** | **The supervisor's home contradicts class loading.** FC-1 puts it in `com.ash.engine.host.process`; that package is hidden from every engine (`HOST_ONLY`). The python engine compiles against engine-host and starts processes and threads itself, so its scan verdict is `open` for ever, and a JAR that carried host classes would hold a second supervisor | `EH/Platform.java:34`; `PY/../pool/pom.xml:17`; `PY/WorkerProcess.java:90`, `PythonPool.java:159-160` | a seam in engine-api 0.1.1: `EngineContext.workers()` gives `Workers.start(WorkerSpec)` and a `Worker` (call, cancel, kill, exit). The host implements it with the one supervisor; the engine holds no `ProcessBuilder` and no thread; a host without it turns the engine off in words |
| D8 | **BLOCK** | **The python fold has no design, and its defaults fail on Windows.** Drishti: many named pools, isolation per pool (default `standard`), per-node worker counts, cluster fan-out, locked environments, approvals. The engine: one pool, one option set, default `strict` with `mode: auto`; on Windows auto is warm and strict + warm throws `IllegalArgumentException` in the settings record (not words); on macOS it is `UNAVAILABLE`. After the fold every Python feature would be off on Windows by default. Two interpreter rules: kernel env > own > `drishti.python`; engine option > property > env, read from system properties (which the kit forbids) | `CC/PoolSettings.java:91,163`; `PY/PoolSettings.java:78-83,131-138`; `python.engine.yaml:61-64`; `kernel/drishti-api/.../PythonSetting.java` | one Fable page before step 19: pools as a named map in the engine's options (limits, isolation, lock per pool); the host resolves the interpreter once and hands it over; fan-out stays in the kernel (it is routing); `people` pool strict (off in words where the OS has no sandbox), first-party pools standard (decision Q3) |
| D9 | HIGH | **The supervisor on Windows.** No job object without native code: after a kernel crash a busy warm worker runs on (Windows has no CPU limit; `guard.py:94-103` is POSIX; the memory watchdog only). The Store's `python` alias, a shared console's Ctrl+C, antivirus-slow starts counted as crashes by the breaker, scratch folders that cannot be deleted while mapped. MH 3.3's frames replace today's JSON lines: `worker.py` changes | `PY/PythonPool.java:371`; `worker.py:237,267` | each request frame carries its deadline and the worker ends itself past it; a reader thread ends the worker when standard input closes; a start sweep kills only a recorded PID whose start time matches; a start time-out is not a breaker exit; the wire version is in `ready` from the first build; interpreter is `drishti.python` (3.13), never a `Scripts` launcher |
| D10 | HIGH | **Modules are not glue today, and the guard's semantics are open.** Banking declares 37 kernel-internal packages (`server.caches`, `server.engines`, `compute.linalg` among them; 201 imports of `server.*`). A module's context is a child of the kernel's and its loader is kernel-first for everything outside `com.ash.drishti.`; C1 scans only that prefix, so any module may inject `DataSource`, `Environment`, `ApplicationContext`, `com.ash.engine.host.*`. Routes are MVC handlers on request threads: an overrun cannot be released. A `failed` threshold on "calls fail" would switch banking off on a bad-data day. "Reload is the way back" contradicts lane C (a module change takes effect at restart). "A raw thread is refused at verification" refuses banking until all 14 files move | `modules/banking/java/kernel-internals.txt`; `MR/runtime/ModuleClassLoader.java:83`, `ModuleRuntime.java:185-186`; `MR/conformance/ModuleConformance.java:173-195`; `S/modules/host/ModuleBridge.java:185-193` | providers wrapped once where they are attached (`ModuleBridge.connect`); routes timed and counted, never killed (said in words); `failed` counts faults only (Error, linkage, overrun), per surface, with a retry after a cool-down (Q6); the 14 files and the scan rule land in one change; reach is ratcheted by guard G1 and narrowed in phase 2 (Q8) |
| D11 | MED | **Cluster.** Quarantine, breaker and module `failed` are per node; nothing says how the cluster view names "engine X quarantined on node B" or what a peer answers. Kept images and `InputVectors` "found by another node on the same storage" have leases per JVM: node A may delete a file node B maps (fails on Windows, undefined on network storage) | heap plan 2.1; `S/engines/EngineCluster.java` | run-time states travel in the node's health digest, never in the ledger; mapped files live in a per-node folder unless the site declares shared storage, and then only supersede-by-name, never delete-while-leased |
| D12 | MED | **Upgrade from i9a.** (a) The released Risk 0.2.0 JAR was never run with `session` and `ask` on different threads: its kit and RecordedITs must pass under FC-3 before the merge. (b) A site's `config/compute/compute.yaml` pools must be read or refused in words, never replaced by the engine's `strict` default. (c) A third-party `.dmod` with a thread is refused after the upgrade: release note. (d) `ENG-1016` can switch off an engine that ran on i9a (Q7) | analysis M-T6; `config/compute/compute.yaml:56-60` | as stated; one upgrade case in the mini-drill (i9a data folder and config, i9b server) |
| D13 | MED | **Switch ledger (lane C).** Quarantine and breaker states are not switches and must never write the ledger; suspend is persisted, quarantine is not: Admin shows both apart. The hosted engines read `enabled` from the file (`DH/EngineHost.java:128`), not from lane C's `switch ledger` source: confirm the path. `drishti.engines.openblas.enabled` (`S/nativelib/NativeLibraries.java:74`) is in the ledger's scope; the probe's verdict is not. Python off on one node: module Python parts placed there say so; fan-out skips it | lane C design 1, 3 | guard G10; one line each in lane C's S-T2 and S-T4 |
| D14 | MED | **One scan list, two meanings.** First-party engines carry report-only findings (market 29, ccr 164), mostly clock and property reads. If "clean" decides the tier in phase 2, every shipped engine is uncertified | `Delivery.java:47-74` | split now: containment findings (`native`, `process`, `thread`, `exit`, `socket`) decide the tier; determinism findings stay the kit's |
| D15 | MED | **Probe before bind.** The server is one exec jar: a child `java` has no plain class path (`kernel/drishti-server/pom.xml:173-176`). Three nodes on one machine probe at once into one JavaCPP cache. A probe at every start costs a JVM start | `tools/javacmd.py:276` | platform jars as plain files beside the exec jar (phase 2's worker needs them too); start on Java, switch to OpenBLAS after the child passed (the live switch exists); verdict cached by library hash, CPU, JDK, threads |

Smaller: `HealthBoard` gives a thrown Error the words "health check late" (`:178-180`); `EH/KeptImages.java:284` `doubles` does not check
`released` (the view's lease does; keep one check); MH 4.3 rule 2's per-thread allocation counter does not see the engine's work pool
unless the walk covers both pools; `EngineHost.transition` holds the host lock through a suspend's two grace periods (`:381-384`).

## 3. Architecture guards (permanent tests, written first, each with a shrinking baseline where red today)

| # | Rule | How it is detected | Red today |
|---|---|---|---|
| G1 | A module reaches only the kernel API, the engine API and its declared libraries | byte-code types of every module class (`MR/conformance/ClassFiles`): allowed prefixes; banking's allowance as a list that may only shrink; never `com.ash.engine.host.`, `server.enginehost`, `server.compute` | baseline 37 packages |
| G2 | A module takes from the kernel's context only kernel-API beans | modules-it: for each loaded module, the types of its beans' parent-context dependencies | baseline to record |
| G3 | An engine reaches nothing of a host | extend `engine-guards/NamesNoHostTest` to drishti-engines and drishti-risk: no `com.ash.engine.host.`, no `com.ash.drishti.` in an engine JAR; containment findings zero | python engine |
| G4 | One launcher | ArchUnit call rule: `ProcessBuilder.<init>`, `Runtime.exec` only in `com.ash.engine.host.process..`; constant-pool scan (`EH/ClassConstants`): `drishti.python`, `DRISHTI_PYTHON`, `JAVA_HOME` read only in `PythonSetting` and the supervisor; tools: `find_java`, `find_jar`, `find_python` only in `javacmd.py` | 5 sites + lane E |
| G5 | Engine code is called only through the boundary | ArchUnit: methods of `Engine` and `Session` invoked only from `EngineInstance` and `Sessions`; run-time check in the fault tests: the engine sees only threads named for its own pools | after step 3 |
| G6 | Health only through the contract | lane B's H-T2 as call rules, plus: no method `health` answering `String` or `Map` in main sources; the literals `DEGRADED`, `DOWN` only in `Health` and `HealthView` | `Blas.Status` |
| G7 | One mapper, one budget | call rule: `FileChannel.map`, `invokeCleaner`, `Arena` only in `FileMaps` and the image file class; `Runtime.maxMemory` only in `MemoryBudget` | `HostedEngine:434` |
| G8 | No thread outside the kernel's executors | call rule over `modules/**` and `DH`: `Thread.of*`, `Executors.*`, `new Thread`, common pool, `parallelStream` | 14 module files |
| G9 | The kernel never waits on engine or module code without a bound | call rule in `DH`, `EH`, the module host: no `Future.get()`, `join()`, `lock()` on an engine path without a time-out | to record |
| G10 | Switches only in the ledger; run-time states never in it | lane C's S-T3, plus: `SwitchLedger` writes only from Admin controllers and the CLI | lane C |
| G11 | Errors are caught in three places | source rule: `catch (Throwable|Error|VirtualMachineError)` only in `EngineInstance`, the module guard, the supervisor | 13 sites |
| G12 | One discovery | `META-INF/services/com.ash.engine.Engine` and engine class loading only in `EngineJar`; module finding only in `ModuleDiscovery` | none found |
| G13 | Every containment state has words | each code of MH 11.2 in the codes file with a sentence; the fault drill asserts the sentence | new codes |

## 4. Fault-injection mini-drill (before the i9b drill)

**Harness.** Two levels, one heavy slot. (1) engine-host unit level: lane A's `FaultEnginesTest` extended (child JVM for memory cases).
(2) packaged level in `testing/drishti-modules-it`: `PackagedServer` on the harness's own free ports and `@TempDir` (never 18480,
17480, 18791, 18792), default heap, with a test-only `engine-fault` JAR (one engine, the fault chosen by a request parameter), the
sample engine as the neighbour, the demo module of `ModuleHostServerTest` as the fault module, and the existing three-node net harness
for F9. A probe thread asks the neighbour every 200 ms through every case. A guard keeps `engine-fault` out of `packaging/dist`.

**Every case asserts four things:** the kernel is alive (readiness UP; the neighbour never silent for 2 s); the words (the code and
sentence in the caller's answer, in `/api/v1/admin/health` `components`, in the log); the way back (the administrator's start answers
again); nothing leaked (request threads flat, pinned bytes shown). No case is made green by a longer time-out or a larger heap.

| # | Fault | Expected |
|---|---|---|
| F1 | ask spins, ignores cancel | `ENG-5011` within 100 ms of the deadline; overdue, stuck (stack in the log), quarantined `ENG-5026`; engine DOWN "a request did not stop"; packs DEGRADED naming it |
| F2 | uninterruptible wait; two asks deadlocked | as F1 |
| F3 | `init` hangs; static initialiser hangs | the server starts; that engine FAILED "did not start within ..." (D2) |
| F4 | `health()` hangs or throws | the board answers on time; "health check late" / "failed" |
| F5 | allocation without end in an ask; a retained variant | the governor sheds in its order, then `ENG-5002`; the retained variant ends `ENG-5027`; the neighbour is **not** quarantined; no cascade (D4) |
| F6 | deep recursion | `ENG-9000` for that call only |
| F7 | crash: a python worker killed mid-request (three times); the BLAS probe child made to die; an engine JAR with `System.exit` | in-flight request unavailable in words, restart with back-off, the third exit is `failed` in words; the server binds Java in words; the JAR is refused at discovery (Q5) |
| F8 | **switch-off mid-ask**: suspend, then shutdown, while asks read a mapped kept image in a loop, 500 rounds; then start | no process fault; callers get `ENG-5023` or `ENG-5010`; pinned bytes return to zero; no file under `config/` changes; the peer shows the switch after one gossip round (D1, lane C) |
| F9 | **node loss**: three nodes, node B killed by its exact PID during asks and a Python fan-out | A and C answer throughout; what needed B says "node B does not answer" within the request bound; B's workers are gone within their deadline; B restarts and agrees after one gossip round |
| F10 | module: a route throws; a provider throws an Error; a flood of refused requests | the module's code and words; `failed` with 503 naming it; a second module answers; the flood does not fail the module (Q6) |
| F11 | Python absent or the wrong version; the sandbox not available | the start is not stopped; the engine and each feature are off in words (the Windows subset runs on the owner's machine) |
| F12 | upgrade: an i9a data folder and config under the i9b server | starts; engines that ran still run or say why in words (D12) |

## 5. Phase-2 compatibility (choices to make now)

| # | Phase-1 choice that would block the process binding or sandbox | Avoid it by |
|---|---|---|
| P1 | the python engine keeps its own launcher or binds host classes | D7's `Workers` seam; the supervisor takes a command builder, so a `java` worker is a second builder, not a second supervisor |
| P2 | JSON lines kept "for now" | frames with call ids and the wire version in `ready` in step 7; python serves one call at a time |
| P3 | the ask context carries host objects or heap identity | a plain value (ids, deadline as time left, class, visibility signature); cancel as an event; no engine-visible type exposes `array()`; heap plan Z2a's heap-backed `Columns` sits behind the same interface a file region can back; the kit's `views` law must not assert heap identity |
| P4 | abandon implemented as a watchdog special case | D1's `Sessions.abandon` is the same act as "the worker exited" |
| P5 | states and codes named per tier | one state set (running, overdue, stuck, quarantined, restarting, failed) and `ENG-5026`, `5027`, `7001`, `7003`, `7004` reserved in SPEC 11.2 now |
| P6 | memory only as a share of the kernel's heap | the share resolves to bytes at start and is shown; `memory-mb` stays the unit a worker's `-Xmx` reads (owner D4 allows it) |
| P7 | an engine learns a kept or input file's path | views only (`EA/Kept`, `Image` hold no `Path` today: keep it); host moves files; `<data>/engines/inputs` is a read folder of the sandbox |
| P8 | discovery or declared functions touch a class | done by lane A; G12 keeps it |
| P9 | "clean" scan undefined | D14 |
| P10 | `guard.py` buried in the python engine's worker package | the sandbox entry moves with step 7 beside the supervisor, able to `exec` any command (FC-2) |
| P11 | the board polls `EngineInstance` directly | D6's interface: a worker's heartbeat is another implementation |
| P12 | platform libraries only inside the exec jar | D15: plain jars on disk |
| P13 | module `java:` trust left implicit | G1 and G2 baselines are the list phase 2 enforces (FC-6) |

## 6. Lanes, order, model, decisions

| Order | Lane | Content | Model | Start |
|---|---|---|---|---|
| 1 | MK-G | guards G1 to G13 with baselines; fault engine and fault module; the mini-drill harness | Sonnet (Opus for G2, G5, G9) | now (new files only) |
| 1 | A-fix | D4 words and hook, D6 `hostReasons` and the poll interface, the shared bounded call, D14 vocabulary in SPEC | Opus | now, lane A's branch |
| 1 | design | D8 fold page, D7 `Workers` API page, phase-2 design analysis | Fable | now |
| 2 | MK-1 | D1: abandon, pinned leases, shutdown order (`EH/Sessions`, `KeptImages`, `DH` shutdown); F8 green | Opus | first after i9a's merge, before ZH |
| 3 | MK-2 | steps 3 and 4 with D2, D3, D5 (one lane: same files) | Opus | after MK-1 |
| 3 | MK-4 | step 2 (scan to engine-host, shown) | Sonnet | after the merge |
| 3 | MK-7 | step 15 with D15 | Sonnet | after the merge |
| 4 | MK-3 | step 6 with A6 and D4's culprit rule | Opus | after MK-2 and heap lane ZH |
| 4 | MK-5 | step 7 supervisor and `Workers` (drishti-engine), then step 19 (engine, then Drishti callers), then lane E | Opus; Sonnet for caller rewiring | after the design pages |
| 4 | MK-6 | step 16: executors in the kernel API, the 14 files, provider wrap, `failed` | Opus for the guard, Sonnet for the files | after the merge (banking is i9a's until then) |
| 5 | gate | kit laws, mini-drill F1 to F12, Fable gate, then the one drill | Fable | all merged |

| # | Decision for the owner | Recommendation |
|---|---|---|
| Q1 | Memory mapped for an abandoned call | stays mapped until the call ends or the node restarts; shown in Admin as pinned. The alternative is a process fault |
| Q2 | How an engine gets a worker process | `EngineContext.workers()` in engine API 0.1.1; no engine starts a process itself |
| Q3 | Python where the OS has no sandbox (Windows, macOS) | first-party pools run `standard`; the pool for code people write is off in words. The same as today's `compute.yaml` |
| Q4 | Out of memory outside any engine boundary (MH O2) | phase 1: the node says unhealthy and readiness goes DOWN; no automatic exit until a launcher restart loop exists (i9c) |
| Q5 | Enforce anything from the scan in phase 1 | yes, two findings only: `System.exit` and `Runtime.halt` refuse the JAR (no in-process remedy exists); the rest is shown |
| Q6 | When a module becomes `failed` | faults only, per surface, retry after a cool-down; never from refused or bad-input requests |
| Q7 | `ENG-1016` at an upgrade | shares always fit; refuse only when explicit `memory-mb` ceilings exceed the pool, with the sum in words |
| Q8 | Module reach beyond the kernel API | i9b: guards and baselines; the narrowed parent context with phase 2 |
| Q9 | Fold scope | all five launchers in i9b; reactive moves as a caller, not as a rewrite |

## Not checked

`S/lifecycle` and the body of lane B's code; the `Supplier` and `peer` call paths at run time (D5a is read from signatures); whether
`FileMaps` takes the shared arena or the cleaner on the packaged JVM (D1 holds for the cleaner; the arena path fails closed instead);
drishti-risk's engines; `compute/reactive`; the console's cluster views; MH section 7's cost figures (none measured).

## Owner decisions (2026-11-30)
Q1-Q9 all as recommended (pinned mapped memory of abandoned calls; EngineContext.workers() in API 0.1.1; Windows/macOS first-party Python pools standard, user-code pool off; OOM outside an engine → unhealthy + readiness DOWN, no auto-exit until i9c; scan refuses only System.exit/Runtime.halt; module failed only on faults with cool-down; ENG-1016 only when explicit ceilings exceed the pool; guards + baselines in i9b, narrowed parent context with phase 2; all five launchers folded in i9b).

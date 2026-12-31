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

# The microkernel

Drishti is a kernel that hosts parts. A domain is delivered as parts (modules, engines and connectors) and the kernel guarantees what
happens when one of them is slow, broken or switched off. Domain risk is one module among several, never the definition of the
platform. This page is the overview: the four parts, what each may see, what the kernel guarantees, its limits, the guards that keep this
true, the `drishti-api` surface and the guard that contains a module's faults at run time (section 8).

## 1. The four parts

| Part | What it is | How it is delivered | Where it lives |
|---|---|---|---|
| Kernel | the server's own libraries: the API, identity, the pack and connector machinery, the module runtime, the engine host, the registry, the AI layer and the server | built from this repository: eleven Maven modules under `kernel/` (`drishti-ai`, `-api`, `-common`, `-engine`, `-engine-host`, `-identity`, `-kernel-api`, `-module-runtime`, `-packs`, `-registry`, `-server`) | the server JARs |
| Module | a domain: lenses, functions, packs, connectors, console pages and optionally Java code | a `.dmod` package; six ship (domain, external_data, market_data, news_and_events, reference_data, source-systems) | the module folders; [K&M](KERNEL_AND_MODULES.md) |
| Engine | a computation with its own state, hosted by the kernel and built against the JDK-only engine API | a JAR in `lib/engines` and an engine file | `lib/engines`, hosted by `kernel/drishti-engine-host`; [ENGINES_IN_DRISHTI](ENGINES_IN_DRISHTI.md) |
| Connector | a source of data: a `SourcePlugin` and a connector file | a plugin JAR and a file in a pack or the site's connectors folder | `plugins/`, the packs; [DATA_GUIDE](../guides/DATA_GUIDE.md) |

The kernel API a module builds against is described in [K&M](KERNEL_AND_MODULES.md) section 2.

## 2. What each part may see

An engine sees the JDK and the platform packages only: `com.ash.drishtiplatform.api.engine.`, `com.ash.drishtiplatform.tools.`, `com.ash.drishtiplatform.lake.`, `com.ash.drishtiplatform.rachana.` and
`org.bytedeco.`, never the host's own packages (`com.ash.drishtiplatform.api.engine.host.`, `com.ash.drishtiplatform.api.engine.tck.`). A module's class loader sees
`com.ash.drishtiplatform.api.kernel.` and `com.ash.drishtiplatform.api.` and asks the kernel first; anything else of the kernel's namespace
(`com.ash.drishtiplatform.framework.`) is hidden unless an allowance names it. Domain's wider reach is the listed allowance
`modules/<domain>/java/kernel-internals.txt`, which only shrinks.

## 3. What the kernel guarantees

1. One health shape for every part ([LIFECYCLE](LIFECYCLE.md) section 7).
2. One lifecycle for every part ([LIFECYCLE](LIFECYCLE.md) section 2).
3. Every on/off switch is one entry of one ledger, read before any file ([SWITCHES](SWITCHES.md)).
4. A switch-off never unmaps memory a running call holds ([ENGINES_IN_DRISHTI](ENGINES_IN_DRISHTI.md) section 7.3).
5. A broken or slow engine never stops the server's start: each engine starts on its own thread under a time bound and the node is
   ready without it ([ENGINES_IN_DRISHTI](ENGINES_IN_DRISHTI.md) section 7.1).
6. The server never writes, moves or deletes an operator's file; the one exception is named in [SWITCHES](SWITCHES.md) section 8.
7. A fault of a module's surface (an `Error` from its code) is contained: that call answers `500 DRS-1039`, and repeated faults take only
   that surface out with `503 DRS-1050` until a trial call succeeds (section 8).

## 4. Limits

- An engine's ask runs on an ask thread of its own instance (`drishti-engine-<id>-ask-N`; a session opens on `-open-N`), never on the caller's: the caller leaves at its deadline with `ENG-5011` and the call is cancelled and then interrupted by the host's watchdog. A thread that still ignores both cannot be stopped (Java has no forced stop): the engine reads DEGRADED "a request did not stop", and with `limits.stuck-requests` such requests (default 2), or one for 60 s, it is quarantined (`ENG-5026`); the stuck thread stays listed on the engine's card until it ends or the node restarts.
- A module's code loads and unloads at the next start; its lenses, functions and packs follow a switch at once.
- Domain reaches kernel packages beyond the API (the allowance file of section 2).
- The run-time half of guard G2 is not checked: only what a module imports is.
- A module's call is never interrupted: a slow call is counted, not stopped; the limits of the module call guard are in section 8.
- An approved Admin → Configuration key is written to `application.local.yaml`, the one operator file the server writes; the console's
  approved keys go to its own `application.local.yaml` in the same way.

## 5. Which "engine" is meant

| Word | What it is |
|---|---|
| Hosted engine | `com.ash.drishtiplatform.api.engine.Engine`: a JAR in `lib/engines`, with health and a lifecycle; the subject of [ENGINES_IN_DRISHTI](ENGINES_IN_DRISHTI.md) |
| Built-in engine | `com.ash.drishtiplatform.api.compute.ComputeEngine`: in-tree, a switch and a computation; a hosted engine is bridged to it by `HostedComputeEngine` and `KernelEngines`; see [ARCHITECTURE](ARCHITECTURE.md) section 27 |
| Python compute | the compute workers that run Python on the server's behalf |
| `kernel/drishti-engine` | the Maven module of the view pipeline; not an engine in any of the senses above |

### 5.1 Versions

| What | Value | Where it is stated |
|---|---|---|
| Kernel API | 1.0 | `drishti-api` repository, `java/drishti-kernel-api/src/main/resources/META-INF/drishti/kernel-api.properties`; a module states the range it accepts in `module.yaml` (`kernel:`) |
| Engine API | 0.1.12 (the contract version, `engine.api.contract.version` in drishti-api; its artefacts are 1.3.0) | `drishti-api/java/pom.xml`; `EngineApi.VERSION` |
| Elements, Rachana, Tools, Lake | the pins `drishti.elements.version`, `drishti.rachana.version`, `drishti.tools.version` and `drishti.lake.version` | the root `pom.xml` |

A host that provides engine API a.b.c runs the engines built for a.b.x with x not above c.

## 6. Guards

Each guard is a test in `testing/drishti-it` with a **shrinking baseline**: the test finds today's violations, the baseline file lists
them, and the test passes when the two are equal. A violation that is not in the baseline is new and is fixed, never added. A baseline
line that is no longer violated is stale and is deleted, and its ceiling in `guards/ceilings.txt` is lowered in the same change
(`GuardBaselinesNeverGrowTest` holds each baseline to its ceiling). Regenerating baselines (`-Dguards.record=true`) is a deliberate act
that is reviewed as a diff; it is never done to make a guard pass.

The table is generated from the `# reason:` line of each baseline, `ceilings.txt` and the test class that checks the guard, and
`MicrokernelDocTest` fails when it differs.

<!-- guards-table:begin (generated by MicrokernelDocTest; regenerate with -Dguards.record=true) -->
| Guard | Rule | Test class | Baseline | Ceiling |
|---|---|---|---|---|
| G1 | a module reaches only the kernel API, the engine API and its own code, never an engine host or server.compute (named or by wildcard import); a domain module's wider list is its own java/kernel-internals.txt, held by the module's reach test | `MicrokernelReachGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g1.baseline` | 0 |
| G2 | source half only: a module takes only kernel-API beans from the kernel's context, so its sources import no ApplicationContext, Environment, DataSource or BeanFactory (the run-time half is not built yet) | `MicrokernelReachGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g2.baseline` | 0 |
| G4 | a process is started only through com.ash.drishtiplatform.api.engine.host.process.Supervisor (drishti-engine); no ProcessBuilder or Runtime.exec in Drishti; the Python and Java settings are read only in PythonSetting; find_java/find_jar/find_python only in tools/javacmd.py | `MicrokernelLauncherAndMemoryGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g4.baseline` | 0 |
| G5 | methods of Engine and Session are invoked only through EngineInstance.request and Sessions (the boundary: ask pool, deadline, quarantine); the 2 HostedEngine lines are the calls inside the lambda passed to EngineInstance.request | `MicrokernelBoundaryGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g5.baseline` | 5 |
| G6 | health is answered only through the Health contract: no health() answering String or Map, no DEGRADED or DOWN literal outside Health and HealthView | `MicrokernelBoundaryGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g6.baseline` | 11 |
| G7 | a file is mapped and native memory is allocated (MapMode, Arena, invokeCleaner, allocateDirect) only in FileMaps (the image file class lives in drishti-engine); the heap size is read only in KernelMemory (MemoryBudget.heapBytes asks it) | `MicrokernelLauncherAndMemoryGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g7.baseline` | 1 |
| G8 | no thread outside the kernel's executors: no Thread.of*, Executors.*, new Thread, common pool or parallelStream in a module or the engine host | `MicrokernelThreadGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g8.baseline` | 5 |
| G9 | ratchet, not proof (a source regex: it cannot tell a host-map lock from a wait on engine code, and misses synchronized): the kernel never waits on engine or module code without a time-out (no Future.get(), join(), lock(), await(), take() without a bound) | `MicrokernelThreadGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g9.baseline` | 4 |
| G10 | SwitchLedger.set and merge, and OverrideStore.set and merge (an Admin edit of a connector or a setting), are called only from Admin controllers (and the settings proposals they front) and, for merge, SwitchSync (gossip); every Change names a SwitchLedger scope constant, so run-time states never enter the ledger | `MicrokernelBoundaryGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g10.baseline` | 2 |
| G11 | catch (Throwable\|Error\|VirtualMachineError) only in ModuleCallGuard (server/modules/host, the module call guard) in this repository; EngineInstance and Supervisor are guarded in drishti-engine | `MicrokernelThreadGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g11.baseline` | 11 |
| G12 | an engine is found and loaded only in EngineJar; the literal module.yaml appears only in DmodManifest (the one constant, DmodManifest.FILE) | `MicrokernelLauncherAndMemoryGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g12.baseline` | 8 |
| G13 | each containment code has a sentence in the codes file (docs/architecture/ENGINES_IN_DRISHTI.md) | `MicrokernelBoundaryGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g13.baseline` | 0 |
| G14 | Drishti Jobs is the one scheduler: no private clock (scheduled executor, Timer, @Scheduled, TaskScheduler, fixed-rate or fixed-delay task), no cron parser of its own (CronExpression, CronTrigger: Schedules reads every schedule text) and no sleep loop (Thread.sleep, TimeUnit sleep, parkNanos) outside kernel/drishti-jobs, counted per file; a connector's periodic task on its own SourceContext scheduler (backed by Jobs) does not count | `MicrokernelThreadGuardsTest` | `testing/drishti-it/src/test/resources/guards/mk-g14.baseline` | 112 |
| Ga-doc | every shipped Sutra carries a valid doc block (summary + description; Rachana doc schema) | `SutraDocBlockGuardTest` | `testing/drishti-it/src/test/resources/guards/sutra-doc.baseline` | 0 |
<!-- guards-table:end -->

### What each guard can and cannot show

| Guard | Limit |
|---|---|
| G1 | Reads sources: a named import and a wildcard import of `com.ash.drishtiplatform.framework.<package>` are both seen. Domain is held by `BankingReachTest` and `modules/<domain>/java/kernel-internals.txt` instead of the general rule. |
| G2 | The source half only: what a module imports. The run-time half (the types a module's beans take from the parent context) is not checked yet. |
| G3 | Not in this repository: the engines are in the engine repositories. Its home is `NamesNoHostTest` in each of them (`drishti-api`, `drishti-platform-engines` and `drishti-<app>`). |
| G4 | Drishti starts no process of its own; the one launcher is `com.ash.drishtiplatform.api.engine.host.process.Supervisor` in `drishti-api`, guarded there by `OneLauncherTest`. The baseline is empty: every launcher is folded into it. |
| G5 | By byte-code calls. The two `HostedEngine` lines are the calls inside the lambda passed to `EngineInstance.request`: that lambda is the boundary. |
| G6 | Source patterns: the health words are literals only in `Health` and `HealthView`; the baseline lists the others. |
| G7 | One mapper (`FileMaps`) and one budget (`MemoryBudget`). `ByteBuffer.allocateDirect` counts as mapping. The baseline lists the files that read the heap size themselves, and the two native buffers outside `FileMaps`. |
| G8 | Sources of modules and the engine host only. |
| G9 | A ratchet, not proof: a source pattern that cannot tell a host-map lock from a wait on engine code and does not see `synchronized`. A byte-code rule would replace it. |
| G10 | Two rules: only Admin controllers call `SwitchLedger.set`, and `SwitchSync` alone calls `merge` (gossip); and every `SwitchLedger.Change` names one of the ledger's scope constants, so a run-time state never enters the ledger. |
| G11 | Errors are caught in three places across the family: `EngineInstance` and `Supervisor` (guarded in `drishti-api`) and, here, only `ModuleCallGuard` (`kernel/drishti-server/.../server/modules/host/`), the module call guard of section 8. The baseline lists the older catches still to remove. |
| G12 | The literal `module.yaml` appears only in `DmodManifest` (`DmodManifest.FILE` is the one constant); an engine is found and loaded only in `EngineJar`. |
| G13 | Each containment code (`ENG-xxxx`) has a sentence in `docs/architecture/ENGINES_IN_DRISHTI.md`. |
| G14 | Source patterns, counted per file: one more sleep or timer in a file is a new line. A one-shot task that re-arms itself (`schedule(` from its own body) is not seen. Retry back-offs count too. Each clock that moves onto Jobs deletes its lines. |

### Guards of the other repositories

| Repository | Class | Holds |
|---|---|---|
| drishti-api | `OneLauncherTest` | a process is started only by the supervisor (G4) |
| drishti-api | `ApiSurfaceTest` | the engine API surface |
| drishti-api | `NoMutableStaticsTest` | no mutable static state in the library |
| drishti-api, drishti-platform-engines, drishti-<app> | `NamesNoHostTest` | an engine reaches nothing of a host (G3) |
| drishti-platform-engines | `EnginesOnTheBaseTest` | the platform engines stand on the engine base |

### Guards of operator files and temp folders

| Guard | What it forbids | Baseline |
|---|---|---|
| `OperatorFilesGuardTest` (`kernel/drishti-server`) | a server class of the kernel or a module that writes, moves or deletes files and names an operator root (the site's configuration, connectors, packs, BI and tables folders, `application.local`) | one entry: `SettingProposals` (section 4); it only shrinks |
| `drishti-console/tests/test_no_operator_writes.py` | the console's `core/` and `routes/` writing under an operator's roots | one entry: `core/config_editor.py`; it only shrinks |
| `SiteFolderGuardTest` (`kernel/drishti-server`) | writing a site file through a path of the release's configuration folder; every Admin writer of a site file asks `Roots.guardWrite` first | none |
| `NoSwitchFileWriteGuardTest` (`testing/drishti-it`) | any write of a module, engine or connector switch to a file: the switch ledger is the only store | none |
| `ConnectorFilesWriteNothingTest` (`testing/drishti-it`) | a class of `com.ash.drishtiplatform.framework.packs.ConnectorFiles` or the server's connectors package that writes, copies, moves or deletes a file: an Admin edit of a connector is a row of `drishti_override` | none |
| `TempFolderGuardTest` (`testing/drishti-it`) | reading `java.io.tmpdir` outside `TempFiles`, `JvmTempDir` and the test kit's child launcher; naming `/tmp` in a source | none |
| `tools/test_tmpguard.py` | a test session that leaves anything in the machine's temp folder | none |

Their facts are in [SWITCHES](SWITCHES.md) (section 8) and [MEMORY_AND_STATE](MEMORY_AND_STATE.md) (section 6).

## 7. The `drishti-api` surface

A module's class loader sees two published packages roots: `com.ash.drishtiplatform.api.kernel.` (the kernel API: contracts only, pinned by
`drishti-api/java/drishti-kernel-api/src/test/java/com/ash/drishtiplatform/api/kernel/ApiSurfaceTest.java` against
`drishti-api/java/drishti-kernel-api/src/test/resources/kernel-api-surface.txt`) and `com.ash.drishtiplatform.api.` (`drishti-api`, which holds
contracts and implementation classes together). The second is pinned as it is, by
`drishti-api/java/drishti-api/src/test/java/com/ash/drishtiplatform/api/ApiSurfaceTest.java` against
`drishti-api/java/drishti-api/src/test/resources/drishti-api-surface.txt`: every public type with its public constructors, methods and fields.
A change to that file is a change a module can feel; regenerate it with `-Dsurface.write=true` and say so in the change.

Pinned does not mean promised. What `drishti-api` offers a module:

| Part | Status |
|---|---|
| `com.ash.drishtiplatform.api.lifecycle`, `.error`, `.resolution`, `.write` | **Contract.** Modules may rely on these; a change is versioned. |
| `com.ash.drishtiplatform.api.compute` (the compute engine SPI) and the SPI interfaces of the root package (`SourcePlugin`, `SourceContext`, `PluginManifest`, and the request and result types they carry) | **Contract.** |
| Implementation classes of the root package (`FileMaps`, `VectorReads`, `StartPreparations`, `DatedHitIndex`, `IdMapFolder`, `MappedIdFile`, `ChannelIo`, ...) and `com.ash.drishtiplatform.api.pool` (`ResourcePool`, `SitePool`) | **Kernel implementation, visible to first-party modules; not promised.** A third-party module does not use them. Pinned so that a change is seen; narrowing the surface to the contract parts is later work. |

## 8. The module call guard

`ModuleCallGuard` (`kernel/drishti-server/.../server/modules/host/`) is the one place a call from the kernel into a module's code is
bounded for errors. What a module contributes reaches the kernel through a guarded view (a JDK proxy over the module's own object):

| What a module contributes | Where it is guarded | Surface |
|---|---|---|
| every extension object of the bridge (`HealthFigures`, `Explainer`, `ReadinessGate`, `Drainable`, `ApprovalSource`, `ViewAugmenter`, `PivotSourceProvider`, `OfficialResults`, `HomeTable`, `MeasureSource`, `CapacityFigures`, `FlightForm`, `ReadyRule`, `CacheReport.Owner`, `DomainVocabulary`, `AiToolProvider`) | `ModuleBridge`: `Extensions` holds the view | extensions, vocabulary, AI tools |
| the functions of a `FunctionProvider` | `RachanaFunctions`: the provider and every function body | functions |
| a computed kind (`KindProvider`) | `ComputedKindSource`: every call goes through the view | kinds |
| REST routes and typed operations of the module | `ModuleGateFilter` and `KernelOperations` | routes |

**What is a fault.** An exception (a refusal, bad input, the module's own error) is never one: it is rethrown unchanged and counts for
nothing. A `LinkageError`, a `StackOverflowError` or any other `Error` that is not a `VirtualMachineError` is a fault: that call answers
`500 DRS-1039` and the guard counts it. A `VirtualMachineError` (out of memory, internal error) takes the surface out at once and answers
`503 DRS-1050`. A slow call is only counted on the module's card; no call is interrupted, abandoned or moved to another thread.

**The rule.** `drishti.modules.guard.faults` faults of one surface of one module within `drishti.modules.guard.window` take that surface
out (`FAILED`): its calls are refused with `503 DRS-1050` before the module's code runs, and its extension objects are absent from the
kernel's collection points. Other surfaces of the module and every other module are untouched. After `drishti.modules.guard.cool-down` the
next call is the one trial: if it ends without a fault the surface answers again, if it faults the cool-down starts afresh. The settings
(`faults`, `window`, `cool-down`, `slow-call`) are listed in [CONFIGURATION.md](../admin/CONFIGURATION.md).

**What people see.** A route of a failed module answers `503 application/problem+json` with `DRS-1050` and the time of the next trial; the
faulting calls before it answer `500` with `DRS-1039`. The module's health is DEGRADED while some surface is out and DOWN when every
surface is, with a reason per surface; Admin, Health lists the guard's counters per module (`deployedModules`), and Admin, Modules shows a red cell
and a problem of kind `failed`. The state is the node's own, in memory: the switch ledger is never read or written by the guard, a switch-off
works as always, and the module's lifecycle shutdown and start (or a restart) bring a failed module back at once.

**Limits.**

- No time-out: a slow call is counted, never stopped.
- Contributions of the kinds `SourcePlugin`, `ComputeEngine` and `CacheGroup`, the module entry (`DrishtiModule.start/stop/health`) and a
  module's Python compute are not behind the guard.
- An object a provider hands back is guarded only when its declared type is a kernel API interface.
- The state is per node and in memory.

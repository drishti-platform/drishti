<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# i9b analysis: platform depth (the one up-front pass)

2026-11-29 21:2x. Read-only pass: no build, no test, no server, no checkout. Sources read: Drishti `i9a/c20` `b23f3b95df` (worktree
`i9a-c20`); drishti-engine `b29ceda` (branches `i9a/integration` and `i9a/openblas` are the same commit; worktree `i9a-ob-engine`);
drishti-engines `main` `c0872f7`, `i9/engines-build` `ed2abab`, `i9/python-engine` `27196e5`, `i9/engines-2` `ea5771a`; drishti-risk
`i9a/integration` (two engine classes only); drishti-lake `v0.9.2`; `I9_SPLIT.md`, `I9_MICROKERNEL_HARDENING.md` (MH), `ONE_WAY_AUDIT.md`,
`I9A_ANALYSIS.md` sections 5 and 10.

Paths: `K/<m>` = `kernel/<m>/src/main/java/com/ash/drishti`, `EA` = drishti-engine `java/engine-api/src/main/java/com/ash/engine`,
`EH` = drishti-engine `java/engine-host/src/main/java/com/ash/engine/host`, `DH` = `kernel/drishti-engine-host/src/main/java/com/ash/drishti/enginehost`,
`C` = `drishti-console`, `IT` = `testing/drishti-modules-it/src/test/java/com/ash/drishti`.

**How the facts were taken.** Health, engine API and host: read in the Java by this pass. Platform engines, the one-way rows and lake
maintenance: three Sonnet readers, quoted; five of their load-bearing facts were re-checked here (engines-2 tip, fact counts, the
unmerged browser-maths branch, ledger scopes, the missing Lake history API). "Kit green" for the platform engines is the commit text of
`ea5771a`, not a run. A line number is the starting point for the lane's own impact scan, not a substitute for it.

## 0. Findings that change the plan

1. **The one health shape already exists twice.** `EA/Health.java:30` (`state, reasons, checkedAt`; UP, DEGRADED, DOWN, SUSPENDED) and
   `K/drishti-api/api/lifecycle/ComponentHealth.java:30` (`status, reasons, checkedAt`; UP, DEGRADED, SUSPENDED, DOWN) are the same record
   with a different component name and enum order. Connectors answer a string (`K/drishti-api/api/SourcePlugin.java:413`, 26 overrides,
   read by prefix in `K/drishti-engine/engine/source/SourceHealth.java:32`); modules answer a map **nobody calls**
   (`K/drishti-kernel-api/kernel/api/module/DrishtiModule.java:37`: no caller and no override found by grep); packs are computed twice
   (`K/drishti-packs/packs/PackLifecycles.java:421` and `EH/HealthBoard.java:78-96`).
2. **engine-api is JDK-only by contract** (`java/engine-api/pom.xml`: "no dependency (a guard checks it)"). I9A_ANALYSIS proposed
   drishti-tools as the home of the shape; that would break the guard. The home is `com.ash.engine.Health`, and `drishti-api` gains
   a compile dependency on `engine-api` (the server already has it: `kernel/drishti-server/pom.xml:54`).
3. **All five platform engines are built on `i9/engines-2` `ea5771a`**, not on `engines-build` as memory says: python is in the Java
   reactor, capacity and query pass their kits, the 5,599-line `formula-parity.yaml` is split in four. The branch README still says
   otherwise (stale). Drishti has nothing for them: no `config/engines/<id>.yaml`, no `uses.engines` in any shipped pack, no packaging
   block (`packaging/dist/pom.xml:250-274` copies only the two risk JARs), no pin in `drishti-platform/platform.yaml`.
4. **Indicators replaces nothing** (no derived series is computed in-tree), and its input `economy/observation@1` is not a contract
   in Drishti. The median rounding difference (6.887 vs 6.888) is in genomics (`ShowcaseData.java:183-190`, used at `ProteinBench.java:300-304`).
5. **MH as written is 19 steps over three repositories**: larger than "i9b large" on its own. Section 1.1 proposes the cut (decision M1).
6. **Switch stores are five, not four**, and three of them rewrite files: modules (`K/drishti-registry/registry/YamlAccessStore.java:189-217`),
   engines (`K/drishti-server/server/engines/EngineRegistry.java:527` through `EngineFiles.write`), connectors (`ConnectorManager.setEnabled`
   `:1233`, against the connectors-read-only rule). The fifth is the engine host's run-time suspend/resume, which is not persisted at all
   (`DH/EngineHost.java:368-393`). Only the ledger gossips; engines forward per node (`EngineAdminController.java:124,135`).
7. **Browser risk maths: the head start is one WIP commit, unmerged** (`i8/no-browser-maths` `67bed69f23`, 21 files). It moves six
   functions to `RiskStats.java`; `historical_var`, `expected_shortfall`, `parametric_var` have no server home yet and must not get a
   second VaR implementation: they wait for the engine after i9a step 10.
8. **Delta history, protocol and properties exist only in Python** (`tools/lake/laketables.py:126-200`, Delta only). The server's
   `LakeTableFigures.java:50` has none, and Lake `v0.9.2` exposes no history or protocol API. Storage parity needs all three stores:
   this is a Lake API addition, and Lake 0.9.3 was moved to i9c (decision L2).
9. **Lake maintenance has no cluster guard**: the console thread, the CLI daemon and any second console are coordinated only by the
   lake's OS lock; the schedule state is an unlocked JSON file.
10. **Facts are seven, in three pack files** (2 + 2 + 3), not ten; there is no root `config/facts.yaml`.
11. **F7: the six finders are already thin wrappers over `javacmd`.** What is left is the row's name: three unrelated error classes
    (`tools/javacmd.py:127,214,257`) caught separately at eight sites, the six wrappers themselves, and no `tools/test_javacmd.py`.

## 1. Item 1: microkernel hardening and common engine behaviour

### 1.1 Current state against MH (re-pinned at the tips)

| MH | Evidence today | i9b |
|---|---|---|
| F2/F3 boundary | `EH/EngineInstance.java:247-255` catches `Exception \| LinkageError`, not `VirtualMachineError` | step 5 |
| F3 budgets | `DH/HostedEngine.java:427`: a quarter of the heap per engine without `limits.memory-mb` | step 6 |
| F4 caller's thread | `DH/HostedEngine.java:726` `i.request(() -> session.ask(..))`; thread-locals `:128,136,139,831` | steps 3, 4 |
| F11 discovery loads classes | `EH/EngineJar.java:149` `ServiceLoader`, `:179` `e.descriptor()` | step 1 |
| F12 one poll for all | `EH/HealthBoard.java:70` `pollAll` on `DH/EngineHost.java:157-159` (one scheduler thread) | step 5, with the health contract |
| F6 scan only in the kit | `engine-tck/.../Delivery.java:47` `FORBIDDEN` | step 2 |
| F15 modules | threads or executors created in 11 module files: banking `exposure/{ExposureOfficial,ExposureService,ExposureTier}`, `var/{VarMatrix,VarOfficial,VarService,VarShardBooks,VarShardRows,VarTier}`, `marketdata/MarketLanding`, `trading/TradingLanding` | step 16 |

**Proposed cut (M1).** i9b = MH phase 1 (steps 0 to 6), step 7 (the one supervisor, because the python engine needs it), step 15
(probe before bind), step 16 (modules), step 19 (python on the supervisor, Drishti's two pools retired), and the kit laws that phase 1
needs (`cancel`, `overrun`, `leak`, `alloc`). MH steps 8 to 14 and 17 (the Java process binding, views and kept images across the
boundary, the sandbox, uncertified engines) become their own release after i9c. Nothing in i9b then depends on an unmeasured default
(MH O1, O4 move with phase 2).

### 1.2 Common engine behaviour (owner 11-28)

**Found.** Ten `Engine` implementations (2 samples, `ChangesEngine`, market-risk, ccr, capacity, genomics-workbench, indicators, query,
`PythonBinding`) each repeat: a `volatile LifecycleState` field, an `EngineMeter`, the descriptor read, `health()` as
`Health.of(lifecycle, at)`, `stats()` as `meter.snapshot()`. They differ where they should not: `MarketRiskEngine.java:73-122` refuses a
wrong transition with `ENG-5020`; `IndicatorsEngine` and the samples accept any order. `EA/Engine.java` has one default (`notes()`).

**Target.** `EA/EngineBase.java` (abstract, JDK-only): owns the lifecycle field with the `ENG-5020` transition rules, the meter, the
descriptor (`Descriptors.of(getClass(), id())`), the failure words, `health()` (lifecycle, then `healthReasons()` from the engine),
`stats()`, `requireServing()`; hooks `onInit`, `onStart`, `onSuspend`, `onResume`, `onShutdown`. `Engine` stays the contract; `health()`
stays an abstract interface method (a stateless default cannot agree with the lifecycle, which the kit's law demands,
`engine-tck/.../Observability.java:147`). All ten engines extend the base and delete their copies in the same release. A `SessionBase`
is added only if `tools/duplicates.py` shows three engines repeating the same session code; not assumed here.

**Consumers.** SPEC 4.1, 7.1, 7.4; `engine-api/api-surface.txt` (additive); engine guide; the ten engines; kit unchanged (the laws
already test the behaviour, so the base is proven by the existing cases of every engine: bits unchanged).

### 1.3 Tests to write first

| # | Test (module) | Red today / green after |
|---|---|---|
| M-T1 | `EngineBaseTest` (engine-api): every wrong transition is `ENG-5020`; health agrees with lifecycle in all six states; a failed `onInit` is FAILED with its words | red (class absent) |
| M-T2 | `DiscoveryLoadsNoClassTest` (engine-host): a JAR whose static initialiser writes a marker is listed with its descriptor, marker absent; `ENG-1003` at first creation | red |
| M-T3 | `FaultEnginesTest` (engine-host): spin, uninterruptible wait, deadlock, deep recursion, allocate-without-end (child JVM), hang in `health()`; each ends in MH section 2's state and a second engine answers throughout | red for all six |
| M-T4 | `AskPoolTest` (Drishti `kernel/drishti-engine-host` tests): a spinning ask releases the caller with `ENG-5011` within 100 ms of the deadline; no request or carrier thread is held | red |
| M-T5 | `BudgetSlicesTest` (same): limits over the pool refuse the engine that does not fit (`ENG-1016`); the governor sheds cache, then idle sessions | red |
| M-T6 | `PackagedVarGoldenTest`, `RiskSideBySideTest`, the engines' RecordedITs (existing) | green before and after: the proof that FC-3 and the base change no bit |
| M-T7 | `ModuleGuardTest` (IT, with the existing `ModuleHostServerTest` demo module): a throwing route answers with the module's code, the module goes `failed`, a second module answers; a raw thread is refused at verification | red |
| M-T8 | `BlasProbeTest` (`compute/drishti-compute`): a probe child made to die leaves the server on Java with the words; `BlasResilienceTest` stays green | red |

## 2. The health contract (owner rule 11-29)

### 2.1 One shape, in the engine API

`com.ash.engine.Health(State state, List<String> reasons, Instant checkedAt)` as it is (`EA/Health.java`), plus, additive:
`State.severity()` (UP 0, DEGRADED 1, SUSPENDED 2, DOWN 3: an explicit order, so no gauge depends on an ordinal), `State.worst(other)`,
`Health.with(other, prefix)` (the roll-up rule of `ComponentHealth.with`, moved), `Health.degraded(at, List<String>)`. No new field in
i9b: per-check detail is the reasons, one line per failed check, each starting with the check's name. SUSPENDED stays (both copies have
it; it is an administrator's act, not a failure) (decision H1).

| Part | The interface method | Default |
|---|---|---|
| Engine | `Health Engine.health()` (exists, abstract) | implemented once in `EngineBase` (1.2) |
| Connector | `default Health SourcePlugin.health()` replaces `default String health()` (`SourcePlugin.java:413`) | `Health.up(now)` |
| Module | `default Health DrishtiModule.health()` replaces the uncalled `Map<String,Object> health()` (`DrishtiModule.java:37`) | `Health.up(now)` |
| Pack | none (a pack is YAML): `K/drishti-packs/packs/PackHealth.java`, computed by the host | see 2.2 |

`drishti-api/pom.xml` gains `com.ash.engine:engine-api` (compile). `com.ash.engine.` must be visible to module and connector class
loaders: check `K/drishti-module-runtime/module/runtime/{ModuleClassLoader,KernelLibraries}.java` and the plugin loader in the lane's
impact scan (it is already a platform prefix for engines, `EH/Platform.java:30`).

### 2.2 Pack health (host-side)

`PackHealth.of(pack)` = today's `PackLifecycles.health` (`:421-449`: lifecycle state, file problem, required packs, connectors and engines
by the dependency graph) plus one reason line per fact the kernel already holds, none of which does I/O: each data-need binding resolved
(`K/drishti-server/server/bindings/BindingService`), each bound table present, each `uses.engines` engine serving and its prepared date
ready. Contract conformance at run time and freshness per business date (I9A_ANALYSIS section 5) are not in i9b: they need reads.
`EH/HealthBoard` loses its pack roll-up (`pack()`, `PackHealth`, `Report.packs`): one computation, the kernel's.

### 2.3 Aggregation

1. **One board.** `K/drishti-server/server/lifecycle/LifecycleService` already keeps a cached snapshot per part
   (`LifecycleMetrics.java:102`). It becomes the board for the four types: `Lifecycle.Type` gains `ENGINE`
   (`K/drishti-api/api/lifecycle/Lifecycle.java:36`); each part is polled on its own schedule through one guard
   `HealthCalls.bounded(part, 50 ms)`: an exception is DEGRADED "health check failed: ...", a late answer is DEGRADED "health check
   late" (MH F12; SPEC 7.4 rule 2). Pages and metrics read the board, never a part.
2. **A failing check never stops start.** The guard is the only caller of any `health()`; start-up reads nothing from it.
   `IT/it/BrokenPartsStartTest` is extended (H-T5).
3. **`GET /api/v1/admin/health`** (`K/drishti-server/server/api/HealthController.java:175`): gains `components`: a list of
   `{type, name, status, reasons, checkedAt}` for every engine, connector, pack and module, worst first; the overall `status` also
   counts engines and modules. Every existing key stays (`sources[]` with `status` and the `health` text, now the reasons joined).
4. **`/actuator/health`**: the `lifecycle` contributor (`LifecycleConfiguration.java:81`) lists all four types; `engineHost`
   (`EngineHostConfiguration.java:236`) keeps its JAR and licence facts; no new contributor.
5. **Per part:** `/api/v1/admin/{modules|packs|connectors|engines}/{name}/health` (`LifecycleController.java:136`, the pattern gains
   `engines`). `/api/v1/engines/{id}/health` (`EngineHostController.java:167`) stays as the same read.
6. **One JSON form.** The record's component is `state`; the kernel endpoints answer `status` today. One writer (`HealthView`) emits
   `status`, `reasons`, `checkedAt` on every endpoint, and the engine endpoint keeps its existing `state` key beside it (additions only;
   decision H2).
7. **Admin → Health** (`C/web/templates/admin/_health_body.html`): one new "Components" table from `components` (type, name, status
   pill, reasons, checked at); the connector table stays. Admin → Engines (`C/web/static/js/drishti_admin-engines.js:67`) unchanged.
8. **Gauges:** `drishti.lifecycle.health` (`LifecycleMetrics.java:72`, `EngineHostConfiguration.java:181,225`) use `severity()`;
   the kernel's numbers (0 to 3 in that order) are kept; check the engine gauge's mapping at `:225` before editing and record any change.

### 2.4 Migration (no dual machinery: each old thing is deleted in the same change)

| Old | Becomes | Touched |
|---|---|---|
| `ComponentHealth` (24 files, list in the lane's grep) | `com.ash.engine.Health`; class deleted | `K/drishti-api/api/lifecycle/*`, `K/drishti-packs/packs/PackLifecycles`, `K/drishti-server/server/lifecycle/*`, `K/drishti-engine/engine/source/{SourceRegistry,ConnectorLifecycle}`, tests |
| `String health()` on 26 plugins | `Health health()`; each plugin builds the value where it built the string | `plugins/**`, `K/drishti-engine/.../{ConnectorInstance,DerivedSourcePlugin}`, `K/drishti-common/.../MessageStateSource`, `K/drishti-server/.../PeerSource`, `compute/.../{Blas,ReactiveSourcePlugin}`, `examples/connector/DayFolderSourcePlugin`, banking `var/VarPvStreamPlugin.java:188` |
| `SourceHealth` enum and its prefix parse | deleted; `SourceRegistry.health(name)` (`:1445-1462`) returns the plugin's value under the guard | `SourceHealth.java`, `SourceHealthTest`, `HealthController:188`, `PlatformMetrics:263`, `ExplainService:210` |
| `WAITING` (a fourth connector word: `BrokerWaiting.java:43-53`, Kafka `:284`, ActiveMQ `:183`, `VarPvStreamPlugin:188`) | health DEGRADED with the same words; "live updates paused" becomes its own fact `default Optional<String> SourcePlugin.livePaused()`, read by `SourceRouter.livePaused` (`:128-137`) instead of a health prefix (decision H3) | as named |
| `Map<String,Object> DrishtiModule.health()` | `Health health()`, called by `ModuleLifecycles.health(id)` (`:219-229`) through the module call guard | `DrishtiModule`, the archetype `HelloModule`, `GenomicsModule`, KERNEL_AND_MODULES |
| `ModuleHealth.State` (LOADED, OFF, REFUSED, LEAVING, NOT_PLACED; `module-runtime`) | stays: it is the load state, not a health verdict; gains `FAILED` (MH 5 rule 4). The board maps it to a `Health` in one place (`ModuleLifecycles`) | `ModuleHealth`, `ModuleNode.java:371` |
| `HealthBoard` pack roll-up; engines outside `Lifecycle.Type` | 2.2, 2.3 | `EH/HealthBoard`, `DH/EngineHost.java:349`, `LifecycleConfiguration.java:117,174` |
| Two `LifecycleState` enums (kernel and engine) | not merged in i9b (the kernel's has more states and a `word()`); recorded here so it is a known pair, not a surprise | none |

### 2.5 Consumers

Pages: Admin → Health (`_health_body.html:24,72,174-176,200-202`), Admin → Packs and pack detail (`pack_detail.html:164`), Admin →
Engines, Admin → Connectors (`drishti_admin-connectors.js`), the connector designer (`drishti_conn-designer-bind.js`), the server watch
(`drishti_server-watch.js`, `core/backend_watch.py`), `core/cluster.py` (29 reads), `core/server_facts.py:201`, alerts
(`AlertService.java:1095,1181`). CLI and tools: `tools/doctor.py`, `tools/bench/{measure,net_soak}.py`, `tools/drillkit/container_smoke.py`.
Harnesses that wait on health: `C/tests/{artifact,bi,bi_data,bi_gov,bi_live,embed,net,news}_stack.py`, `wb_live.py`,
`IT/it/PackagedServer.java:295`. Tests reading health answers: `C/tests/test_admin.py`, `test_admin_health_phone_browser.py`,
`test_health_alerts.py`, `test_native_banner.py`, `test_blas_switch_browser.py`, `test_server_watch_browser.py`, `test_busy*.py`;
`IT/it/{BrokenPartsStartTest,PackagedPackLifecycleTest,PreparedDateTest,RiskOffTest}`, `IT/server/ModuleHealthTest`; kernel
`DependencyGraphTest`, `PackLifecyclesTest`, `ConnectorLifecycleTest`, `LifecycleMachineTest`, `PackLifecycleServerTest`. Guards:
`engine-guards/ApiSurfaceTest` and the five `api-surface.txt`; Drishti's kernel API surface test. Docs: SPEC 7.4, 7.6; LIFECYCLE.md,
ENGINES_IN_DRISHTI.md, KERNEL_AND_MODULES.md (65 mentions), the connector developer guide, API_REFERENCE.

### 2.6 Tests to write first

| # | Test (module) | Red today / green after |
|---|---|---|
| H-T1 | `HealthTest` (engine-api): severity order, `worst`, `with` (SUSPENDED under an UP parent is DEGRADED) | red for the new methods |
| H-T2 | `OneHealthShapeGuardTest` (`testing/drishti-it`): no class named `ComponentHealth` or `SourceHealth`; no `String health()` on a `SourcePlugin`; every `health()` on `Engine`, `SourcePlugin`, `DrishtiModule`, `Lifecycle` returns `com.ash.engine.Health`; `health()` is called only from `HealthCalls` | red |
| H-T3 | `HealthCallsTest` (`drishti-api`): a throwing check and a 200 ms check both answer DEGRADED within 50 ms with the words | red |
| H-T4 | `PackHealthTest` (`drishti-packs`, from `PackLifecyclesTest`): unresolved binding, absent table, engine not serving, date preparing: each a named reason | red for the three new reasons |
| H-T5 | `BrokenPartsStartTest` (IT, extended): a connector, a module and an engine whose `health()` throws: the server starts, `/api/v1/admin/health` lists each DEGRADED with "health check failed" | red |
| H-T6 | `AdminHealthShapeTest` (IT): `/api/v1/admin/health` on the packaged server: every key of the recorded i9a answer present (additions only), `components` has all four types, every row has `status`, `reasons`, `checkedAt` | red on `components` |
| H-T7 | `C/tests/test_admin_health_components.py` (+ one case in `test_admin_health_phone_browser.py`): the Components table renders the four types; a DEGRADED engine shows its reason | red |
| H-T8 | `LivePausedTest` (`drishti-engine`): a broker-waiting connector is DEGRADED and `livePaused` gives the words; the page of the kind still says live updates are paused | red |

## 3. Item 2: platform engines wired

Base for every engine: drishti-engines `i9/engines-2` `ea5771a`. Common wiring per engine (the pattern of market-risk and ccr):
`config/engines/<id>.yaml` (`drishti.engines.<id>.enabled`, inputs bound to kinds), a `uses.engines` entry in the pack that needs it
(`DH/PackUses.java:24-45`), the JAR copied into `lib/engines` by a block beside `packaging/dist/pom.xml:250-274`
(`drishti.engines.home`, `drishti.engines.version`), `platform.yaml` and COMPATIBILITY pins for drishti-engine, drishti-engines and
drishti-risk. Harness facts that already hold: `PackagedServer.java:232-240` links every JAR of `lib/engines`; `tools/drill.sh:562-568`
copies them. Harness facts to change with the wiring: CI workflows that build Risk beside the checkout
(`.github/workflows/{fast,windows}.yml:55-56`) also build drishti-engines; `tools/drillkit/dropin.json` is unaffected.

| Engine | Replaces in-tree | Target | Consumers | Tests first |
|---|---|---|---|---|
| **genomics-workbench** | `modules/genomics/java/genomics/.../GenomicsBoard.java` (608), `ProteinBench.java` (410), served by `ShowcaseController.java` (223; `/api/v1/genomics/...`) | the controller shapes engine answers (`summary`, `matrix-genes`, `matrix-cells`, `rounds`, `leaderboard`); the two classes deleted; rounding becomes the engine's (half-up, 15 significant digits) | `console/pages/{showcase,explorer}.html`, `drishti_genomics-showcase.js`, packs `genomics-showcase`, `protein-engineering` (Sutras), `GenomicsHome` | G-T1 `GenomicsRouteShapeTest` (IT, recorded from i9a in-tree: key trees equal, figures equal except the listed medians); G-T2 existing `ShowcaseTest`, `GenomicsDataTest`, `GenomicsHomeTest`, `GenomicsDistributionServerTest`, `C/tests/test_genomics_walk_browser.py` stay green; `tests/answers/bootstrap-genomics.json` re-recorded once, the diff reviewed |
| **indicators** | nothing | engine on; a contract `economy/observation@1` (or the descriptor bound to the existing `world-economy` kinds) in `modules/external-data/packs/world-economy`; `series` and `ranks` reachable as a Rachana source (decision E2) | the economy Home Sutras; no bespoke page | I-T1 `IndicatorsWiredTest` (IT): engine serving, the pack UP, one `series` and one `ranks` ask equal the kit's recorded case |
| **capacity** | three evaluators: `K/drishti-server/server/capacity/CapacityPlanner.java` (137, "never evaluates"), `C/web/static/js/drishti_capacity.js` (321), `tools/sizing_planner.py` (973); `CapacityWorkbook.java` (166) | the engine evaluates (`figures`, `lines`, `catalogue`); `CapacityController` (`:124,130,136`) asks it; the page displays; the JS evaluator and the Python evaluator deleted; `planner.yaml` (755) and the template move into the engine JAR; the `KernelNamesNoEngineTest.java:54-59` allowances removed | Admin → Capacity (`admin/capacity.html`, `drishti_capacity-page.js`), `tools/capacitycli.py`, `tools/sizing_planner.py` (decision E3), docs (CLUSTER, CLI_REFERENCE, OPERATIONS, API_REFERENCE) | C-T1 `CapacityVectorsOnEngineTest`: `src/test/resources/capacity/test-vectors.json` through the engine equals today's figures; C-T2 `C/tests/test_capacity_js.py` rewritten: the page computes nothing (guard: no arithmetic on planner inputs in `drishti_capacity*.js`); C-T3 `CapacityControllerTest` key set unchanged |
| **python** (EN-54) | three pools: `compute/drishti-compute/.../Pool.java` (516) + `worker/WorkerProcess.java` (373); `K/drishti-server/server/pivot/functions/ProcessPythonClient.java` (348); `compute/reactive/PythonRunner` | MH FC-1: the supervisor in `engine-host`, the python engine's pool on it, the three pools deleted; callers go through the engine: `ComputeService`, `ModulePython`, `PythonAlertReader`, `bi/python/PythonRuns`, `PivotFunctionsConfiguration`, `ReactiveHostImpl` | Admin → Compute, notebooks, transforms, pivot functions, module Python parts, reactive packs; `tools/drill.sh:158-177,505` | P-T1 the 14 kit cases recorded from the three pools (exist on engines-2) run on the supervisor; P-T2 existing `ComputePoolTest`, `WarmModeTest`, `FanOutTest`, `FairQueueTest`, `PythonRunsTest`, `ModulePythonTest`, `ComputeWritesApiTest`, `PythonBridgeTest` stay green on the engine; P-T3 guard: no `ProcessBuilder` for Python outside the supervisor |
| **query** | pivot (`K/drishti-server/server/pivot`, 32 files) and BI (`server/bi`, 251 files) | **not moved in i9b**: the JAR is shipped, switched off and marked under construction; the route moves are Drishti Analytics, i10 (decision E1) | none | Q-T1 the JAR starts and stops under its switch; `under-construction.yaml` lists it |

## 4. Item 3: one-way audit rows

### 4.1 Switch stores → one ledger (P2)

**Target.** `SwitchLedger` (`K/drishti-identity/identity/SwitchLedger.java:56-59`; key scope, name, grantee; newest stamp wins; hash
gossip by `SwitchSync`) gains scopes `module`, `engine`, `connector`. Effective switch = ledger entry, else the operator's file
override, else the shipped default. No schema change (rows only: the no-migrations rule holds); a site whose files say `enabled: false`
behaves as today with an empty ledger. Admin writes only the ledger: `YamlAccessStore.setEnabled`, the `enabled` write of
`EngineFiles.write` and `ConnectorManager.setEnabled` are deleted; `POST /api/v1/net/engines` forwarding (`EngineAdminController.java:135`)
is deleted (gossip replaces it). Engines stay per node (owner 11-02): the entry's grantee is the node, `*` for all (decision S1). A
module switch still takes effect at restart; Admin says "pending restart". The engine host's suspend/resume is the same switch for a
hosted engine, read at start, so a suspended engine stays suspended over a restart. F3 is finished in the same change:
`AccessRegistries.java:40` calls `ModuleSwitches.decide` (`K/drishti-api/api/resolution/ModuleSwitches.java:74`).

**Consumers.** REST: `/api/v1/admin/{modules,engines,commands,packs}`, `/connectors/{name}/enabled`, `/engines/{id}/lifecycle`. Pages:
Admin → Modules (`drishti_admin-modules.js`, `admin/modules.html`, `_net_modules.html`), Engines, Connectors, Commands. CLI:
`tools/{modulecli,enginescli,drishti}.py`, `tools/blascli`. Harnesses that write switch files before start keep working (defaults):
`PackagedServer.java:423`. Tests that toggle, then read the file or restart: `SiteModuleSwitchTest`, `EngineFilesTest`,
`EngineRegistryTest`, `ModuleEngineFilesTest`, `AccessRegistryTest`, `C/tests/test_engine_off_everywhere.py`, `test_admin_modules*.py`,
`test_blas_switch_browser.py`, `test_admin_connectors.py`, snapshots `admin-modules`, `admin-cluster-modules`, `admin-connectors`.
Docs: COMPUTE_ENGINES, KERNEL_AND_MODULES, OPERATIONS_GUIDE, CLUSTER_GUIDE, CONFIGURATION (generated).

| # | Test (module) | Red today / green after |
|---|---|---|
| S-T1 | `SwitchLedgerChecks` (identity, extended): the three new scopes store, merge by stamp and hash | red |
| S-T2 | `OneSwitchStoreTest` (IT): switch a module, an engine and a connector off through Admin: no file under `config/` changes (checksums), the state survives a restart, a peer shows it after one gossip round, an engine entry for node A leaves node B on | red (files change; no gossip) |
| S-T3 | `NoSwitchFileWriteGuardTest` (`testing/drishti-it`): no `setEnabled` that writes a file; no caller of `EngineFiles.write` for `enabled` | red |
| S-T4 | `SwitchPrecedenceTest` (`drishti-server`): ledger over override over default; "reset" removes the entry | red |

### 4.2 Jinja entity pages (P11)

**Found.** `C/web/templates/_macros/panels.html` (410), `_macros/view.html` (74); drawn at `/v/{kind}/{id}`
(`routes/terminal_routes.py:523`, `/panels` `:429`, `/children/{panel}` `:508`), `routes/api_routes.py:178`, `build_routes.py:364`,
history and phone routes; about 40 test files use `/v/`; `render_harness.py` uses the macros as the painter's oracle; snapshot groups
`var` and `pages` (15 pages, 4 goldens each). The painter is `static/render/3.3.2`; i9a pins Elements 3.4, and i9c item 2 adopts 3.4 in
the same pages; memory records 27 panel gaps in the painter.

**Target.** The painter draws `/v` from `GET /api/v1/views/{kind}/{id}`; both macro files, `test_view_macros.py` and the macro oracle
go. **Recommended placement: i9c**, with the Elements 3.4 adoption (one rewrite of the pages, one snapshot re-record). i9b takes only
the first step, which is tests: P11-T1 `C/tests/test_render_parity_browser.py` extended to every macro of `panels.html` (the list at
`:339-394`), giving the gap table the i9c lane builds from (decision P1).

### 4.3 Browser risk maths (P21)

**Target.** As the audit: nine functions leave `C/web/static/calc/drishti_quant.py` (`:646-771`); six are `POST /calc/stats/{fn}`
(`RiskStats.java` on the branch); the three VaR functions call the market-risk engine through one declared function over a supplied
P&L vector (no second VaR implementation in `RiskStats`); pricing stays; the allow-list guard `test_no_browser_risk_maths.py` (on the
branch) keeps it so. **Consumers:** four pack snippets and their `tools/packgen/banking/snippets` copies
(`collateral_haircuts.py:29`, `concentration_hhi.py:38`, `frtb_girr_delta.py:48,50`, `price_drawdown.py:34`), `drishti_calc-worker.js`,
`C/tests/test_quant.py:321-370`, `test_calc.py`, `test_assets_policy.py:76`, `docs/guides/bi/CALC.md` section 4 (`:591`, table
`:638-649`), QUANT_SERVICE.md.

| # | Test | Red today / green after |
|---|---|---|
| B-T1 | `RiskStatsTest` (on the branch) + `test_no_browser_risk_maths.py` | red on i9a/c20 (functions present) |
| B-T2 | `CalcVarOnEngineTest` (IT): the three VaR calls on the sample P&L vector equal the engine's figures by raw bits; BANK golden by name | red (no route) |
| B-T3 | `test_calc_snippets_browser.py`: the four snippets run in the page and show the server's numbers | red |

### 4.4 `facts_expr` → Rachana-EL (F12)

**Target.** As the audit's plan: a kernel `FactService` reads each pack's `config/facts.yaml`, runs the steps as the person, evaluates
with the one EL (`DrishtiRachana.addFunctions`, `compute/drishti-rachana/.../DrishtiRachana.java:225`; `ratio` already exists at
`EngineFunctions.java:96` and is reused, the rest added: `find`, `pluck`, `flat`, `top`, `pairs`, `first`, `upper`); one home table
`home_fact` through the `HomeTable` extension (`K/drishti-server/server/home/HomeTables.java:85-88`); the landing tile reads it.
Deleted: `C/core/facts.py` (518), `facts_expr.py` (409), `GET /api/home/facts` (`routes/home_routes.py:83`), `test_home_facts.py`,
`core.facts.check` in BUILD_GUIDE (`:1748-1795`). **Consumers:** `_dyk.html`, `landing.html:42`, `drishti_dyk.js:168`,
`ConsoleAnswers.java:517-518`, `ConsoleFiguresTest.java:40,139`, `facts.enabled` in CONFIGURATION, the three pack files. The steps call
the VaR and exposure routes, so the server side waits for the i9a flip.

| # | Test | Red today / green after |
|---|---|---|
| F-T1 | `facts/recorded/*.json`: the seven facts' text, why, picture rows recorded once from the console on i9a (the answer key) | n/a |
| F-T2 | `FactServiceTest` (`drishti-server`) + `HomeFactTableTest` (IT): `home_fact` rows equal the recorded seven | red |
| F-T3 | `ElFactFunctionsTest` (`drishti-rachana`): each new function against the cases of `test_home_facts.py` | red |
| F-T4 | console guard: no expression parser in `C/core` (`facts_expr` gone); `test_console_boundary_guard` entry removed | red |

### 4.5 F7 javacmd error base

**Target.** One base `javacmd.ResolveError(RuntimeError)` with the `<what>: <why>. Fix: <fix>` text (`tools/javacmd.py:159-164`);
`JavaError`, `HomeError`, `JarError` extend it; the eight catch sites catch the base (`drishti.py:1299`, `launch/clusterctl.py:392,591`,
`envsetup.py:406`, `modulesbuild.py:79`, `sdkbuild.py:283`, `serverstart.py:158`, `dev/bicompute_unit.py:120`); the six wrappers
(`drishti.py:107,115`, `lake/writers.py:53,66`, `sutragen.py:379,388`) are deleted and their about 25 callers import `javacmd`. The 15
console test stacks with their own `JAVA_HOME` search are harness files: after i9a's merge.
**Tests first:** J-T1 new `tools/test_javacmd.py` (the three failures are `ResolveError` with the fixed text shape); J-T2 guard in the
same file: no `def find_java` or `def find_jar` outside `javacmd.py` (red today: six).

## 5. Item 4: lake maintenance API and the table page

**Found.** The engine is one Java class (`com.ash.lake.load.LakeMaintain`, drishti-lake) run as a subprocess by `tools/lake/maintain.py`
(`:110-144`), which adds ownership, row retention, history and signals; the schedule is `tools/lake/maintschedule.py:202`. Hosts: the
console (`C/core/lake_maint.py`, 411; nine routes under `/admin/api/lakes/maintain`, `routes/lake_maint_routes.py:31-130`; loop at
`core/app.py:378-384,420`) and `drishti.py lake maintain --daemon` (`maintain.py:497`). The boundary guard holds the i9 entries
(`C/tests/test_console_boundary_guard.py:70-72,77`). The server has no maintenance endpoint (`LakeTablesController.java:47-83`).

**Target.** `K/drishti-server/server/lakes/maintain/`: `LakeMaintenanceService` owns the YAML (`<data>/lakes/lake-maintenance.yaml`),
the schedule tick, the run table, the history read and the placement (the cluster's singleton rule, CLUSTER_GUIDE `:399`: the first live
placed node runs schedules; the others answer and forward); each run is the tools' one command (`maintain.py --once ...`) as a supervised
child with the server's configured Python; without Python the feature is off in words. Endpoints mirror the console's nine under
`/api/v1/admin/lakes/maintenance` so the page and `drishti_admin-lake-maintain.js` keep their answers; the console routes become
proxies. Deleted: `core/lake_maint.py`, the console loop, `lakes.maintenance_schedules` and `lakes.data_dir`
(`C/config/application.yaml:227-230`), the two guard entries, and the CLI `--daemon` (decision L1).

**Table page.** `GET /api/v1/admin/lakes/tables/detail` gains `history` (version, time, operation, parameters, metrics, engine; newest
50), `protocol` (reader and writer versions, reader and writer features), `properties`; `admin/lake_table.html` gains three sections
after "Loads" (no JavaScript). Read through a Lake API `LakeTable.history(n)`, `protocol()`, `properties()` for Delta (delta-kernel),
Iceberg (snapshots, format version, properties) and the files store (its runs; protocol "not applicable" in words), with a parity case in
`lake-tck` (decision L2). `tools/lake/laketables.py:126-200` loses `_log_meta` when the CLI reads the same API (with Lake 0.9.3, i9c).

**Consumers.** Admin → Lakes (`admin/lakes.html:35`, `_lake_maintain.html`), the table page (`routes/lake_routes.py:102-130`),
`C/tests/{test_admin_lake_maintain,test_admin_lake_maintain_browser,test_admin_lakes,test_detached_console_browser,test_page_walk_browser,test_console_does_not_aggregate,test_write_endpoints_admin}.py`,
`tools/lake/test_maintain*.py`, `IT/.../DeltaAfterMaintenanceTest`, OPERATIONS_GUIDE 16 (`:2571-2743`; `:2675` "run them in one place"
goes), DATA_LAKE_GUIDE 2.6, CONFIGURATION, `deploy/aws/lib/common.sh`, help and sitemap yaml.

| # | Test (module) | Red today / green after |
|---|---|---|
| L-T1 | `LakeMaintenanceApiTest` (IT, packaged server, a small Delta lake under `@TempDir`): the nine endpoints; a dry run; a schedule fires once; the answers have the key sets of today's console routes (recorded) | red (404) |
| L-T2 | `LakeMaintenanceSingletonTest` (`drishti-server`): two nodes, one due schedule: one run | red |
| L-T3 | `test_console_boundary_guard.py`: the `PENDING` and `YAML_UP_PENDING` lake entries removed; `test_admin_lake_maintain.py` on a fake server | red until `lake_maint.py` is gone |
| L-T4 | `TableHistoryParityTest` (`lake-tck`): history, protocol, properties for Delta, Iceberg, files after three commits; Delta against delta-rs' own answer | red (no API) |
| L-T5 | `LakeTableDetailShapeTest` (IT) + a case in `test_admin_lake_maintain_browser.py`: the three sections on the page for a Delta and an Iceberg table | red |

## 6. Front-load plan

i9a still owns: `modules/banking/java/**`, `VarEngineShape.java`, `IT/it/*Shape*`, `RouteShapes`, `PackagedServer.java`, `docs/**` and
the generated documents, version text (pom `<version>`, README, release notes), `tools/drill.sh`, `tools/drillkit/**`, the console test
stacks, drishti-engine `engine-tck/**`, drishti-risk. Rules for every lane below: worktree in `~/IdeaProjects/drishti-lanes/<lane>`;
own Maven repository; heavy jobs through `heavy.sh` (i9a's tests have the slots first); **no file of the list above** except where a row
names one; **no docs and no new setting key before the i9a merge** (CONFIGURATION.md is generated: it is regenerated at the rebase, never
merged by hand); tests of the lane committed first.

| Lane | What | Base | Files owned | Model | Targeted tests | Start |
|---|---|---|---|---|---|---|
| **A** | Health shape + `EngineBase` + phase-1 host steps 1 and 5 | drishti-engine `i9a/integration` `b29ceda` | `engine-api/**/{Health,EngineBase}.java`, `engine-sample/**`, `engine-host/**/{HealthBoard,EngineInstance,EngineJar}.java`, `spec/1/SPEC.md` 7.x and 17.4, `engine-api` and `engine-host` `api-surface.txt` (regenerated at rebase) | Opus | H-T1, M-T1, M-T2, M-T3 (recursion, alloc, hang), `EngineHostTest`, the samples' kit | **now** |
| **B** | Kernel health contract (2.2 to 2.4), Admin → Health | Drishti `i9a/c20`, on lane A's installed engine-api | `K/drishti-api/api/lifecycle/**`, `SourcePlugin.java`, `BrokerWaiting.java`, `K/drishti-engine/engine/source/**`, `K/drishti-packs/packs/Pack{Lifecycles,Health}.java`, `K/drishti-server/server/{lifecycle/**,api/HealthController,metrics/PlatformMetrics}`, `DrishtiModule.java`, `ModuleHealth.java`, `plugins/**` (health only), `C/web/templates/admin/_health_body.html`; one line in banking `VarPvStreamPlugin.java` (the only shared file; not an i9a target) | Opus for the kernel, Sonnet for the 26 plugins | H-T2 to H-T8, the kernel lifecycle tests, `test_admin*.py` health files | **now**, after lane A's first commit |
| **C** | Switch ledger (4.1) | Drishti `i9a/c20` | `K/drishti-identity/identity/Switch*`, `K/drishti-registry/registry/{YamlAccessStore,EmbeddedAccessRegistry,AccessRegistries}`, `K/drishti-server/server/{engines/**,switches/**}`, `ConnectorManager.java`, `ConnectorController.java`, `ModuleAdminController.java`, `tools/{modulecli,enginescli}.py`, the three Admin JS files | Opus | S-T1 to S-T4, `NetSwitchesTest`, `test_engine_off_everywhere.py`, `test_admin_modules*.py` | after S1 |
| **D** | Lake table API (history, protocol, properties) | drishti-lake `v0.9.2` | `java/lake-api`, `lake-delta`, `lake-iceberg`, files store, `lake-tck` | Opus (Delta and Iceberg readers), Sonnet (files, tck) | L-T4, the Lake's own gate | after L2 |
| **E** | Server lake maintenance API | Drishti `i9a/c20` | new `K/drishti-server/server/lakes/maintain/**`, `C/core/lake_maint.py` (deleted), `C/routes/lake_maint_routes.py`, `C/core/app.py:378-420`, `C/config/application.yaml:227-230`, `test_console_boundary_guard.py` (two entries) | Sonnet; Opus for the singleton | L-T1 to L-T3, `tools/lake/test_maintain*.py` | after L1 |
| **F** | Browser maths, the six functions | rebase `i8/no-browser-maths` on `i9a/c20` | `K/drishti-server/server/calc/**`, `C/routes/calc_routes.py`, `C/web/static/calc/**`, `drishti_calc*.js`, the four pack snippets + packgen copies, `test_quant.py`, `test_calc.py`, `test_no_browser_risk_maths.py` (CALC.md held back) | Sonnet | B-T1, B-T3 | **now** |
| **G** | F7 javacmd | Drishti `i9a/c20` | `tools/javacmd.py`, `tools/drishti.py` (`:107-137,1299`), `tools/lake/writers.py`, `tools/sutragen.py`, `tools/launch/*.py`, `tools/dev/bicompute_unit.py`, the callers' import lines, new `tools/test_javacmd.py` | Sonnet | J-T1, J-T2, `test_launch.py`, `test_drishti_cli.py`, `test_first_run.py` | **now** |
| **H** | Genomics on its engine | Drishti `i9a/c20` + drishti-engines `i9/engines-2` | `modules/genomics/**`, new `config/engines/genomics-workbench.yaml`, new packaging block (`packaging/dist/pom.xml`, lines beside 250-274) | Opus | G-T1, G-T2 | **now** (G-T1's recording first) |
| **I** | Capacity on its engine | same | `K/drishti-server/server/capacity/**` and its resources, `C/web/static/js/drishti_capacity*.js`, `admin/capacity.html`, `tools/{sizing_planner,capacitycli}.py`, new `config/engines/capacity.yaml`, `KernelNamesNoEngineTest.java:54-59` | Sonnet; Opus if a vector differs | C-T1 to C-T3, `tools/test_sizing_planner.py` | after E3 |
| **J** | Indicators wired; query shipped off | same | new `config/engines/{indicators,query}.yaml`, `modules/external-data/packs/world-economy/**`, `config/under-construction.yaml` | Sonnet | I-T1, Q-T1 | after E1, E2 |
| **K** | drishti-engines: the five engines on `EngineBase`, README corrected | drishti-engines `i9/engines-2`, on lane A | `java/engine-*/**/*Engine.java`, `python/pool/**/PythonBinding.java`, README | Sonnet | each engine's kit | after lane A |
| **T** | Tests-first files that compile today (HTTP-level and Python): H-T5, H-T6, S-T2, L-T1, L-T5, F-T1 recording, G-T1 recording, P11-T1 | Drishti `i9a/c20` | new test files only, each marked expected-red with its lane | Sonnet | themselves (red for the stated reason only) | **now** |

Lanes B, C, E, H, I touch disjoint files: `LifecycleConfiguration.java` is B's (C does not edit `:125`); `ConnectorManager` is C's
(B edits `SourceRegistry`); `C/core/app.py` is E's; `packaging/dist/pom.xml` is H's (I and J add their blocks after H merges).

**Must wait for i9a's merge:** MH steps 2 (the scan leaves `engine-tck`), 3, 4, 6 (`DH/HostedEngine.java`, `EngineHost.java`: i9a's host
gap lanes are in them) and the kit laws (`engine-tck`); step 16 (9 of the 11 thread files are banking `var/` and `exposure/`); step 7 and
the python fold (after M1, and it rewrites `tools/drill.sh:158-177,505`); `EngineBase` in market-risk and ccr (drishti-risk); the three
VaR functions of 4.3 and all of 4.4's server side (their routes flip in i9a); every lane's docs, PDFs, CONFIGURATION and release notes;
`platform.yaml` and COMPATIBILITY pins; the CI workflow change; the console stacks' `JAVA_HOME` clean-up; P11 (decision P1).

**Exit checklist, every lane (no hand-off without it):** (1) the lane's tests were committed red first and are green; (2) impact scan
done and listed in the hand-off (pages, harnesses that start servers, pack lists, fixtures, guards) against section 2.5 or the item's
consumer list; (3) each replaced thing is deleted in the same change (the duplicate ratchet's baseline lowered, never raised);
(4) `PackagedVarGoldenTest` green: BANK VaR 167,372,692, ES 210,131,972 by raw bits; (5) one build and one test run, hard cap two, else
stop and report; (6) `tools/drill.sh --gate` green at the rebase on merged i9a, with docs, PDFs and CONFIGURATION regenerated there
(before the merge: the gate's guard and contract parts only, and say so); (7) the worktree removed after merge and push; commits as
`ajsinha`, no attribution lines.

## 7. Decisions for the owner

| # | Question | Recommendation and why |
|---|---|---|
| M1 | Does i9b carry all of MH (19 steps)? | **No: phase 1, the supervisor, natives, modules and the python fold in i9b; the Java process binding and sandbox (steps 8 to 14, 17) as their own release after i9c.** Phase 1 closes the three real holes (F11, F4, F3) with no new binding; phase 2 is a second runtime with defaults that need measurements; together with the health contract and five engines it would be about twice i9a |
| H1 | The states | UP, DEGRADED, DOWN as the rule says, **plus SUSPENDED** (already in both copies; an administrator's act must not read as a failure or raise an alert) |
| H2 | `status` or `state` in JSON | one writer emits `status` everywhere; the engine endpoint keeps `state` beside it for one release, then drops it. Keeps "additions only" for i9b's behaviour diff |
| H3 | `WAITING` connectors | fold into DEGRADED with the same words; "live updates paused" stays as its own fact. Visible: Admin → Health shows DEGRADED where it showed WAITING, and the overall status counts it |
| S1 | Scope of each switch in a cluster | module and connector switches cluster-wide; **engine switches per node** (grantee = node, `*` = all), keeping "not all instances run everything"; ledger over file; Admin never writes a file again |
| E1 | query in i9b | ship the JAR switched off; no route moves until Drishti Analytics (i10), as placed on 11-27. Moving pivot and BI now would add 283 files to i9b |
| E2 | Where indicators shows | a Rachana source on the economy Home (no new page, no bespoke UI); needs the `economy/observation` contract first |
| E3 | The offline sizing tool (used before any server exists) | `tools/sizing_planner.py` runs the capacity engine JAR through `engine-cli` (`java` only); its own evaluator is deleted. One evaluator, still usable with no server |
| P1 | P11 Jinja entity pages | **move to i9c** beside the Elements 3.4 adoption (same pages, one snapshot re-record); i9b delivers the parity gap table |
| L1 | Who hosts maintenance | the server only; the console displays; `--daemon` is retired, `maintain --once` stays as the engine's one entry (the server calls it). The server needs the site's Python for it; without Python the feature is off in words |
| L2 | Home of history, protocol, properties | the Lake API (all three stores, parity in `lake-tck`), released as a small additive Lake 0.9.3 now; the loader and writer rows stay in i9c as 0.9.4. Putting it in Drishti's lake host would be a copy to delete in i9c |

## 8. Risks

1. **Goldens.** No lane touches arithmetic. The two that can still move a bit are FC-3 (asks on the engine's pool: the reduction order
   must stay the one order) and `EngineBase` in market-risk; both are proven by the existing raw-bit tests (M-T6), not by new ones. The
   VaR functions of 4.3 must be the engine's function, or `q.historical_var` and the explorer will disagree.
2. **Visible changes, to state in the release notes:** genomics medians by the engine's rounding (6.887 → 6.888 class of change;
   `bootstrap-genomics.json` re-recorded); WAITING shown as DEGRADED; a new Components table and more DEGRADED rows on Admin → Health
   (engines and modules now count in the overall status: an install that was "OK" with a suspended engine reads DEGRADED); Admin no
   longer edits `config/modules`, `config/engines` or connector files, and an engine switch reaches the named nodes without forwarding;
   maintenance schedules run on one node of the server instead of in the console; three browser snippets get numbers from the server.
3. **A breaking SPI.** `SourcePlugin.health()` and `DrishtiModule.health()` change their return type: every connector and module outside
   the repository must be rebuilt. The kernel API range and the connector guide say so; `examples/connector` and the archetype are
   migrated in lane B.
4. **`drishti-api` on `engine-api`.** The kernel API now needs the engine API at a released version: drishti-engine must be tagged
   before Drishti, and pinned in `platform.yaml` (it is unpinned today).
5. **Health checks that do I/O.** Some of the 26 connector overrides probe a broker or a database inside `health()`. Under the 50 ms
   guard they will read "late". The lane lists each override's cost first and moves any probe to the connector's own poll.
6. **Front-load drift.** Lanes B and C rebase over i9a's kernel changes (259 files changed in `kernel/drishti-server` since i8); the
   generated `api-surface.txt` and CONFIGURATION.md are regenerated, never merged. A lane that needs a file from i9a's list stops and
   reports.
7. **Python fold.** Three pools with different warm modes, limits and audit hooks become one; the kit cases recorded from them are the
   contract. It is the largest single change of i9b and has no front-load.
8. **Unverified inputs.** "Kit green" on `i9/engines-2` is commit text; lanes H to K start by running each kit once. If capacity or
   query is red, it leaves i9b rather than starting a fix loop.

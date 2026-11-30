<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# i9b lane C: switch ledger, design for B2 and B3 (2026-11-30 06:19)

Read-only design. It answers the blockers B2 and B3 and the lane-C notes in `I9B_PREBUILD_REVIEW.md`, taking owner decision S1 as final:
module and connector switches apply to the whole cluster, engine switches apply per node, the ledger is the only store, and Admin never
writes a file. The code was read at `i9a/c20` `73ef6a003b`. Paths: `S` = `kernel/drishti-server/src/main/java/com/ash/drishti/server`,
`P` = `kernel/drishti-packs/src/main/java/com/ash/drishti/packs`.

## 1. Start order, traced

| # | Step | Where | Database? |
|---|---|---|---|
| 1 | The settings file is read into system properties. `resolve`, `module`, `sutra` and `tables` exit here, with no Spring | `S/DrishtiApplication.java:71-99` | no |
| 2 | `SpringApplication.run`, inside the `Restarter` loop (so every in-place restart repeats steps 3 to 7) | `DrishtiApplication.java:102-121` | no |
| 3 | EnvironmentPostProcessors. Config data runs first, then `LaunchRoots` (order `ConfigData+1`, `P/LaunchRoots.java:51`). `LaunchRoots` boots the modules (`:318-345` calls `bootModules` at `:297-312`, which finds and verifies every `.dmod` and **reads no switch**) and publishes `drishti.module.*` to system properties for child processes (`:207-214`). After it come Edition (+12) and ModuleSettings (+13), and then the processors with no order: SiteProxy, SitePool, **`PackEnvironmentPostProcessor`** and ProductionProfile (`LOWEST`) | `spring.factories` of packs and server | no |
| 4 | **The module set is decided here.** `PackEnvironmentPostProcessor:105` calls `PackPaths.resolve` (`P/PackPaths.java:108`), then `Modules.of` and `AccessRegistries.shared` (`AccessRegistries.java:54`, then `embedded` at `:37-44`). The rule today is setting, then `config/modules/<id>.yaml`, then shipped (`EmbeddedAccessRegistry.java:390-393`). Packs of an off module are dropped (`:107`, `:121-128`) and so are their connectors (`:129-133`) | `P/PackEnvironmentPostProcessor.java` | no |
| 5 | Context refresh, parsing phase: `@ConditionalOnModule` is decided by asking the same registry | `S/modules/OnModuleCondition.java:33` | no |
| 6 | Beans are made. The identity pool and schema come first (`IdentityDatabase.java:56,127`, EMF `:216`); **this is the first point at which the ledger exists** (`IdentityConfiguration.java:289-293`, its constructor runs `reload()`, `SwitchLedger.java:120`). Then `AccessRegistry` refresh and watch (`S/modules/ModuleConfiguration.java:64-73`); `EngineRegistry` and its file watcher (`S/engines/EngineConfiguration.java:56-79`); and the other engine readers of `drishti.engines.<id>.enabled` (`NativeLibraries.java:74`, `PivotScaleController.java:76`, banking `MrCubeConfiguration.java:85`). `SwitchSync` stamps with `plannedNodeId` (`S/switches/SwitchesConfiguration.java:65`) | | **yes** |
| 7 | `ApplicationReadyEvent`. `startModules` loads the modules through `siteSwitch` (`ModuleHostConfiguration.java:113-131`, `:97-98`; `ModuleNode.java:201`), and `LifecycleConfiguration.ready` reconciles the pack switches against the ledger (`LifecycleConfiguration.java:90-126`) | | yes |

**Conclusion (B3).** Modules are decided at steps 4 and 5, about one phase before any DataSource exists, and the engine switches are read
by beans at step 6 in an order nothing controls. So the ledger has to be read **before the context, with plain JDBC**, and placed in the
environment. A new `SwitchLedgerBoot` (an EnvironmentPostProcessor, order `HIGHEST+14`, so after ModuleSettings and before every
`LOWEST` processor) does this:
- It binds `IdentityProperties` from the environment with Spring's `Binder`, so the database URL, user and password follow the same rule
  the pool uses (`drishti.identity.database-url` is already anchored by `LaunchRoots.PATH_KEY`). It reads `drishti_switch` once, with a
  `SELECT` only.
- SQLite: the file is opened read-only and is never created. A missing file or table gives an empty ledger (a fresh site). Postgres:
  one short connection.
- It publishes one immutable `SwitchSnapshot` (new, in `drishti-api` `resolution/`) through a property source named `switch ledger`. That
  source sits **below** the command line, system properties and environment, and **above** the config data and engine files. Its keys
  are `drishti.engines.<id>.enabled`, for the entries of this node or `*`, so the bean readers at step 6 pick them up with no change. The
  registry and `ModuleSwitches.decide` take the module entries as an explicit input (below).
- If the database cannot be read (Postgres down, bad credentials), the start fails in words. **It never falls back to the files in
  silence**: falling back to the files is the very bug in B2.

**Stale node (B3, part two).** A node that was down while a change was made starts on its own older ledger, which is exactly right for a
node with its own SQLite file. When gossip then brings a newer **module** entry, `SwitchSync` compares the effective module set with the
set the node booted (`ModuleConfiguration.Started`). If they differ, the node reports `pendingRestart: [ids]`: its health becomes
DEGRADED ("module X: the cluster switched it off at T; restart this node") and Admin shows the node as "pending restart". There is no
automatic restart. Connector and engine entries learned by gossip apply live, as they do today. A shared Postgres has no stale state.

## 2. How the CLI and the loader child learn switches (B2)

| Reader | Today | Chosen | Why |
|---|---|---|---|
| Loader child (`DrishtiLakeLoad`, through `ConfigResolution.currentOrOffline` at `DrishtiLakeCatalog.java:76,88`, then `ofProcess`, then `ModuleTemplates.offline:200-216`) | the switch files | **the parent passes what it booted.** `childProcessSettings` (`DrishtiLakeCatalog.java:109-121`) adds `drishti.module.switches=<id>:on\|off,...`, taken from `ModuleConfiguration.Started`. `ModuleSwitches.decide` uses it first, when it is present | The child must agree with its **running** parent. Between an Admin change and the restart, the ledger already holds the new value, but the parent still runs the old set. This needs no database access, works offline and works on Windows. It follows the same pattern as `drishti.module.homes` |
| `resolve --json` (`ResolveCli.java:148`, `withOverrides`) and `tools/resolved.py` | the switch files | **read the ledger store directly, read-only**, with the same `SwitchLedgerReader` that `SwitchLedgerBoot` uses (`main` has already applied the settings file, `:71`) | It works with no server running, as tools and tests need. It runs alongside a running server: SQLite is in WAL mode (`IdentityDatabase.java:70`), so readers never block. Windows uses the same sqlite-jdbc as the server, with no exe. The answer is "what the next start will use", and the document gains `switches: {source: "ledger", pendingRestart: [...]}` |
| Rejected: ask the running server | | | It fails offline, needs a token and a port, and `resolved.py` runs with no server in most tests |
| Rejected: a state file written by the server | | | A second copy that can drift. That breaks the "one way per job" rule, and it is a file again |

For `resolved.py`, the cache key (`_inputs`, `:226-250`) adds the SQLite file, its `-wal` file and the node-id file. With Postgres, the
file cache is skipped and only the per-process memo holds. `ResolveCli --root` (a checkout, every module on) and `--site` do not change.

## 3. Precedence and the Admin view

Effective switch, highest first (**S-T4**):
1. The launch setting: `drishti.modules.<id>.enabled`, `DRISHTI_MODULES_<ID>_ENABLED`, `drishti.engines.<id>.enabled` given on the
   command line or as an environment variable, or the engine's `env` variable.
2. The ledger entry for this node (engines only).
3. The ledger entry for `*`.
4. The site file (`config/modules`, `config/engines`, the connector file's `enabled`).
5. The release's file.
6. The manifest's or catalogue's shipped default.

When level 1 is set, Admin refuses a change, saying what overrides it and where. This is today's rule for engines (`EngineSwitches.Switch.overridden`).

- **Reset is a tombstone, not a delete.** Today a deleted row would come back from a peer at the next gossip round, because the newest
  stamp wins. Reset writes `enabled = -1` ("no opinion"), which needs no schema change because the column is an `INTEGER`. `Entry.on`
  becomes a three-state value, and the merge treats it like any other entry.
- **Engine file watcher** (`EngineRegistry.java:599-628`). An edited file is applied only when there is no ledger entry (levels 2 and 3)
  for that engine. Otherwise the edit goes into history and the audit log as "edited in the file (off); the ledger's entry (on, by A at T)
  stays in force", and nothing changes. The module registry's file watch (`ModuleConfiguration.java:68`) follows the same rule.
- **Admin rows** (Modules, Engines, Connectors) return `effective`, `source` (setting / ledger: node or all, with who, when and why /
  site file / release file / shipped), `file` (the file's value or null), `ledger`, `differs` and `pendingRestart`. When `differs` is
  set, the page shows "file says off, ledger says on: the ledger wins. Reset to follow the file." The cluster view lists, for each node,
  the modules it booted against the ledger. Engines show their per-node entries as a node × engine grid with an "all nodes" row.

## 4. The node key (grantee of per-node entries)

Today there are three different ids:
- The ledger uses `drishti.net.node-id` (set nowhere), otherwise **host-port** (`IdentityConfiguration.java:51-54`). That changes with
  the port.
- `SwitchSync` replaces it with `plannedNodeId` only when net is on (`NetService.java:450-459`; `""` when net is off).
- `EngineRegistry` uses `nodeId()`, otherwise "this server" (`EngineConfiguration.java:62-66`).

**Key = `NodeIdentity.resolve(node.yaml node-id, <data>/net/node-id)`** (`net/.../NodeIdentity.java:31-52`). It is `n-` followed by ten
random hex digits, generated once and kept under the data folder. It contains no host, port or address, so it is stable across a restart
and across an address or port change. A new `NodeKey.of(env)` (in `S/net`) generates the key **even when net is off**, which means a single
node's engine entries survive a later join. The same key is used by the ledger stamp, by the engine `grantee`, by `EngineRegistry` and by
`plannedNodeId`. `drishti.net.node-id` and the host-port fallback are deleted. A copied data folder copies the id: lane C checks that net
refuses a duplicate id at join (`NetService.startNode:301`) and adds the check if it is missing.

## 5. Tests to write first

| # | Test (module) | Red until |
|---|---|---|
| S-T1 | `SwitchLedgerChecks` (identity): scopes `module`, `engine`, `connector` store, merge and hash. **`merge` drops unknown scopes today** (`SwitchLedger.java:242`). The tombstone wins by stamp and survives a peer merge. A node grantee and `*` are kept apart | ledger change |
| S-T2 | `OneSwitchStoreTest` (modules-it): Admin switches a module, an engine and a connector off; checksums under `config/` do not change; the state survives a restart; a peer sees it after one round; an engine entry for A leaves B on. **On the node where market-risk is off, the VaR route refuses with DRS-1020 and words, and never returns a number from another path; B answers.** Stale node: B is down, A makes the change, B starts → B reports `pendingRestart`, and after a restart B matches | end |
| S-T3 | `NoSwitchFileWriteGuardTest`, written as ArchUnit rules (review X6): nothing calls `YamlAccessStore.setEnabled`, the `enabled` write of `EngineFiles.write`, or `ConnectorManager.switchOverride`; `ModuleSwitches.decide` is reached only with a `SwitchSnapshot` | deletions |
| S-T4 | `SwitchPrecedenceTest` (server): the six levels above; reset leads back to the file; a watcher edit under a ledger entry is not applied and is recorded; the Admin JSON has `differs` and `source` | step 3 |
| S-T5 | `SwitchLedgerBootTest` (server, `@TempDir` SQLite): rows written by `SwitchLedger` mean the packs of an off module are not loaded, and `drishti.engines.x.enabled` comes from the `switch ledger` source; another node's entry is ignored; a missing file is not created; an unreadable Postgres means the start fails in words | step 2 |
| S-T6 | `OfflineSwitchesTest` (server) + `test_resolved.py`: `resolve --json` follows the ledger when it disagrees with the file; the child honours `drishti.module.switches` over the files; the `resolved.py` cache misses after a ledger write | step 4 |
| S-T7 | `NodeKeyTest` (server): the same key after a restart and after a change of advertise-url, port or host name; one key in the stamp, the grantee and `EngineRegistry` | step 1 |

## 6. Steps, files, and what waits for i9a's merge

i9a has changed almost every existing lane-C file since main (`git diff bd803e0fea..i9a/c20`: `SwitchLedger`, `IdentityConfiguration`,
`ModuleSwitches`, `ModuleTemplates`, `ConfigResolution`, `AccessRegistries`, `EmbeddedAccessRegistry`, `YamlAccessStore`, `LaunchRoots`,
`PackEnvironmentPostProcessor`, `ResolveCli`, `ConnectorManager`, `EngineConfiguration`, `EngineFiles`, `EngineAdminController`,
`LifecycleConfiguration`, `spring.factories`). So **only new files and the tests can be written before the merge.**

| Step | Files | Before the merge? |
|---|---|---|
| 0 | Tests S-T1 to S-T7, red, and `test_resolved.py` | yes (new files; `SwitchLedgerChecks` is extended after the merge) |
| 1 | `NodeKey` (new); `NodeIdentity`; `NetService.plannedNodeId`; `IdentityConfiguration.nodeName`; `EngineConfiguration:62-66` | `NodeKey` yes; the edits wait |
| 2 | `SwitchLedgerReader` (new, identity, plain JDBC), `SwitchSnapshot` (new, api), `SwitchLedgerBoot` (new, server) plus its `spring.factories` line | the new classes yes; the registration waits |
| 3 | `SwitchLedger` (scopes, tombstone, merge whitelist); `ModuleSwitches.decide` and `EmbeddedAccessRegistry.state` (the snapshot input); `EngineSwitches.read` (the `switch ledger` source is "ledger", not overridden); `EngineRegistry.scan`; `ConnectorManager.enabled(d)` (`:443`, reads the ledger bean) | waits |
| 4 | `ModuleTemplates.offline`, `ConfigResolution.offline` and `ResolveCli.withOverrides` (the reader); `DrishtiLakeCatalog.childProcessSettings`; `tools/resolved.py` `_inputs` | waits |
| 5 | Deletions: `YamlAccessStore.setEnabled`, the `enabled` write of `EngineFiles.write`, `ConnectorManager.setEnabled`/`switchOverride` writes, `EngineAdminController:135` forwarding. Admin: `ModuleAdminController`, `EngineAdminController`, the connector controller, and the three Admin JS files; `tools/{modulecli,enginescli}.py` | waits |
| 6 | `SwitchSync`: `pendingRestart` and health words; docs (COMPUTE_ENGINES, KERNEL_AND_MODULES, OPERATIONS_GUIDE, CLUSTER_GUIDE, generated CONFIGURATION) | waits |

## 7. Owner decisions still needed

- **O1. A stale node at start.** Recommended: report `pendingRestart`, with no automatic restart and no pull from peers before the start.
  The other option is a pull from the saved peers, limited to 3 s, before step 4. That puts network calls and peer authentication into
  the start, which goes against "practical over edge cases".
- **O2. A launch setting above the ledger.** Recommended: yes. It keeps harnesses (`PackagedServer.java:423`) and operators' `-D` flags
  working, and Admin says what overrides it. The cost is that, while such a setting exists, Admin cannot switch that module or engine.
- **O3. A database that cannot be read.** Recommended: the server start and `resolve` both refuse, in words. Offline tools on a Postgres
  site then need the database to be reachable.

## Owner decisions (2026-11-30)
O1: pending restart (a node never pulls switches from peers at start). O2: the launch setting stays above the ledger, shown in Admin. O3: an unreadable switch database stops the start, in words.

- O4 (owner 2026-11-30): the switch state column is a NUMBER, never BOOLEAN (portable across SQLite/Postgres and later databases): 1 on, 0 off, -1 reset (tombstone); both complete schema files change together (no migrations).

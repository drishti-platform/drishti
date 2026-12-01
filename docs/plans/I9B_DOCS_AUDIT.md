# i9b documentation audit: the microkernel documents

Read-only audit of branch i9b/develop (worktree drishti-lanes/i9b-dev, head aed0611882), 2026-12-01. Nothing was edited or committed.
Method: each document read against the code (not commit messages). "L123" = line in the document at this head. Rules applied: docs lean,
one home per fact, current design only (no bugs, no version history, no "as built"), generated CONFIGURATION.md, platform for ANY domain.

Related engine-side facts live in the drishti-engine repository (lane worktrees i9b-eng-int, i9b-za, i9b-d1-eng; SPEC.md): the
S2 state policy (Session.trim, floor and loan budgets, pinned/warm sessions), D1 abandon/drain in engine-host, L1 lifecycle gate,
W1 workers and the containment codes (ENG-5027 quarantine, ENG-9000) are NOT yet in i9b/develop's Drishti code or docs. The Drishti
docs must follow when that lane merges; the audit marks what is already true in i9b-dev.

## 0. Findings that need a decision first (code or docs?)

| # | Finding | Evidence | Verdict |
|---|---|---|---|
| C1 | **The module switch is still a file**, though decision S1 (module cluster-wide in the ledger) is stated in SwitchLedger/SwitchSnapshot/SwitchPrecedence Javadoc. `ModuleAdminController.change` calls `registry.setEnabled` which `YamlAccessStore.setEnabled` writes to `config/modules/<id>.yaml`. `SwitchLedger.MODULE` exists; nothing writes it. `ModuleSwitches` and `EmbeddedAccessRegistry` never read a snapshot. `SwitchLedgerBoot.snapshot(Environment)` has no production caller ("the module registry takes it as an explicit input" is not true yet). The docs (ADMIN_GUIDE L797/L1433, API_REFERENCE L1126, OPERATIONS_GUIDE L911, CONFIGURATION L4662-4670, KERNEL_AND_MODULES L3008) agree with the code (file) and not with S1. | kernel/drishti-registry/.../YamlAccessStore.java L189-215; ModuleAdminController L149-176 | Possible CODE gap (lane C unfinished) or S1 narrowed. Ask before rewriting module docs. G10 baseline still lists `PackStateStore -> SwitchLedger.set`. |
| C2 | Admin Connectors row for a connector waiting for its broker shows `ok` "waiting for broker (live updates paused)" (ConnectorManager L778-779) while the Health row for the same connector is DEGRADED (owner B4: row DEGRADED, roll-ups skip it). Two words for one fact. | ConnectorManager L778; Health.LIVE_PAUSED | Probably intended (calm page, honest Health), but state it in ONE place; otherwise a code bug. |
| C3 | Health page statuses are `OK/DEGRADED/DOWN` (HealthController, "words stay OK/DEGRADED/DOWN") while the one shape `com.ash.engine.Health` is `UP/DEGRADED/SUSPENDED/DOWN`; `/admin/health` adds `components`. The mapping (UP to OK, SUSPENDED to ?) is nowhere in the docs. | commit 0a0e7a05e2; LifecycleService L177 | Docs gap; check SUSPENDED maps to something sane on the overall status. |
| C4 | **G13 baseline = 10 codes with no sentence in ENGINES_IN_DRISHTI.md** (ENG-1015, 1016, 5002, 5010, 5011, 5026, 5027, 7003, 7004, 9000). Their normative text is in the engine repo's SPEC.md (i9b/integration). The guard points at the wrong home. | MicrokernelBoundaryGuardsTest L23-120, guards/mk-g13.baseline | Docs gap by design; decide the one home (see 3.3). |
| C5 | Guards G1-G13 cite `docs/plans/I9B_MICROKERNEL_REVIEW.md section 3` and `I9_MICROKERNEL_HARDENING.md`. Those files exist only in the i7bplan worktree, not in this repository. Every baseline header says "Today's violations of the guard ... (I9B_MICROKERNEL_REVIEW.md section 3)". The guards are documented nowhere a reader of the repo can open. | guards/*.baseline headers; tools/test_launchers.py also uses "G1..G11" for the launcher guards: **two different G-series** | Docs gap + naming clash. |
| C6 | MK-G4/G11 name "the one supervisor" and "the module call guard"; no `*Supervisor*` or `*CallGuard*` class exists in i9b-dev. The baselines (g4=4, g11=13) are recorded against code that does not have them. Docs must not describe them as built. | find over the tree | In-flight code; do not document until merged. |
| C7 | `ComputeEngine` (drishti-api, the in-tree switch + computation interface, no Health) and `com.ash.engine.Engine` (engine API, hosted JARs, Health/lifecycle) are two different "engines", plus Python compute engines and the Maven module `drishti-engine` (view pipeline). All four are called "engine" in the docs. KernelEngines/HostedComputeEngine bridge the first two. The docs never say which is meant. | ComputeEngine.java Javadoc; DEVELOPER_GUIDE L3440-3470 vs ENGINES_IN_DRISHTI | Docs gap: one glossary table. |
| C8 | Three "engine" version numbers collide: engine API 0.1.1 (`EngineApi.VERSION`, descriptors), the engine library artefact `drishti.engine.version` 0.2.0-SNAPSHOT (pom L114), and Drishti Risk JARs 0.2.0 (lib/engines). The host's platform line prints "engine API 0.1" (major.minor) while 0.1.1 is declared; dropin.json pins `engineApi: "0.1"`. Readers will think "engine 0.2.0" is the API. | pom.xml L114; EngineApi.java (i9b-za) | State all three in one table; confirm the platform line should show 0.1.1 (ENG-1002 sentences already name 0.1.1). |

## 1. Per-document audit

Status key: current / stale / wrong / duplicate / missing content.

### 1.1 README.md (204 lines): stale, small fixes
- Purpose: front door. Positioning is right ("Everything specific to a field comes as a module; banking risk is a module").
- L40-52 "three blocks" table: **kernel, console, modules** only. The microkernel has a fourth part, **engines** (engine API JARs in `lib/engines`, hosted by `kernel/drishti-engine-host`), and Drishti Risk is delivered that way. Add the row; one sentence: "engines: computations delivered as JARs built against a JDK-only API, started, suspended and removed without touching the kernel".
- L73 "kernel/ ... (10 Maven modules)": `kernel/` holds 11 (drishti-engine-host added). L74 "compute/: the compute engines: Rachana, tables, BI compute, inference" mislabels compute libraries as engines (C7).
- L118 "Console (Python, FastAPI)": true today, while KERNEL_AND_MODULES section 10 says the console "moves to Spring Boot" (see 1.3). One of them must be marked.
- L153-185 "By the numbers": block is generated (code-volume markers) and says "Measured 2026-11-28"; regenerate with the release (README-every-release rule). Module count (7) and plugin count (13) are right.
- No mention of guards, the test harness or Health; correct for a README. Status: stale only in the two lines above.

### 1.2 docs/README.md (the index): missing content
- L52 and L112-170: no entry for LIFECYCLE.md, KERNEL_AND_MODULES.md, TEST_HARNESS.md, THIN_CONSOLE_DESIGN.md (grep count 0). ENGINES_IN_DRISHTI.md is listed (L52). Add a "Kernel and parts" row group (see section 3).
- L53 "plans/ = designs not built ... frozen until built, then folded into a guide and deleted": ENGINE_INTEGRATION_DESIGN.md, R2_CUT_PLAN.md, DRISHTI_RISK_DESIGN.md and TEST_SERVERS_REPLAN.md describe built or partly built work; they break this rule (see 1.12-1.14).

### 1.3 architecture/KERNEL_AND_MODULES.md (3,672 lines): stale in many places, partly duplicate, very large
Purpose: the one home of kernel, module package, loading, bindings, distributions, SDK, console tier, access model. Claims the 2500-line cap? (it is 3,672: above the owner's file cap; the cap applies to code, but the doc is plainly too large to be one home).
Stale or wrong passages:
- L19-35 "Status: target design, built in the parts named here ... Surveyed on wip/train 89f010df5" and "Built so far": history and a survey commit. Replace with a present-tense statement; delete the survey reference.
- Kernel API version stated four ways: L26 "kernel API 0.5", L188 "the kernel API is at **1.0**", L209 "kernelApi: 1.4 and serves [1.3, 1.4]", L222 "kernel API **0.1**", L265 "kernel API 0.5", L740 "this kernel is 1.4". **Code: `kernelApi=0.6`** (META-INF/drishti/kernel-api.properties; module.yaml says `kernel: '>=0.2 <1.0'`; ApiSurfaceTest pins `0\.\d+`). Make it one generated fact.
- L161-183 section 2.1 lists `drishti-app`, `drishti-compute-banking`, `drishti-banking`, "Spring Boot module runtime ... shared with the Console"; the real kernel set is kernel/{ai,api,common,engine,engine-host,identity,kernel-api,module-runtime,packs,registry,server}. `drishti-engine-host` (the engine host) is absent from the kernel table.
- L1549 and L1547 section 8.11 "The developer guide (outline)": points to `docs/guides/MODULE_DEVELOPER_GUIDE.md`, which does not exist (the real home is DEVELOPER_GUIDE section 12.1/12.7).
- Section 10 (L1749-2106, ~360 lines) "The Console on Spring Boot": decided design for a tier that is not built (the console is Python/FastAPI; THIN_CONSOLE_DESIGN says the move is "decided after that, for i7"). A design of the future inside the "current" document. Move to a plan or delete until scheduled.
- Sections 14 (Migration, "where we are surveyed on 89f010df5"), 15 (Decisions), 16 ("What moves from DOMAIN_MODULES.md"), 17 and 22 (two mock-up sections, one duplicate of the other), 21.5-21.8 ("as built", "phase 1", "step by step (after 2.9.11.d merges)"), 20.8-20.10 ("Build plan inside 2.9.11.i2 + i3", "Decisions 2026-11-10"): about 700 lines of project history and plan. Numbering is also broken (20.11 appears after 21.8; 8.9-8.11 after 8.10).
- Section 7.2/7.5: no engine part, no Health shape (`Health` UP/DEGRADED/SUSPENDED/DOWN), no switch ledger; "Taint" is stated as if built (grep: confirm; no D/O/R/U taint code was looked at).
- Section 4.4/4.9/12.5: module fault containment (OOM, runaway call, "refused means absent") has no text for the i9b containment rules (module call guard, quarantine FAILED state): not built here, add when merged.
- Section 18 and 19 are good current design (resolution, access model) but reference config files that are not shipped (config/placement.yaml, config/net/node.yaml, config/db/database.yaml: site files, fine).
- Code cites K&M section numbers (drishti-console/core/plugins.py "section 21.5, cycles C1 to C6", menus.py "12.3", module_parts.py "4.7, 9, 12 and 14.2.1", app.py "21.5"). Any split must keep anchors or update those comments.
Duplicates: kernel/engine facts repeated with ARCHITECTURE section 13/27 and LIFECYCLE; access-model with section 19 only (fine).

### 1.4 architecture/LIFECYCLE.md (237 lines): mostly current, five stale spots
Purpose: one lifecycle for modules, packs, connectors (+engines by reference). Best-shaped document of the set.
- L165 "read as `SourceHealth` reads it" and L199 "`ComponentHealth`": both classes are deleted (OneHealthShapeGuardTest "theKernelsOldCopiesAreGone"). Now `com.ash.engine.Health`, JSON form `HealthView` `{status, reasons, checkedAt}` (+ `state`, `lifecycle` on the engine endpoint). Section 7 must describe the ONE shape: states UP/DEGRADED/SUSPENDED/DOWN, `severity()` 0-3, `worst`, the `livePaused` rule (DEGRADED on its row, skipped by every roll-up), `HealthCalls` bound (50 ms, one call in flight, late once keeps the last verdict, late twice DEGRADED "health check late", a throw DEGRADED "health check failed"), and that health is built from held state, never a probe.
- L69-70 "Its section 7.1 is being rewritten to these five transitions. If the rewrite spells a state differently ..." history/hedge: the engine SPEC section 7.1 now exists; say "the engine specification's states are the same".
- L191 "The routes take the shape the i8 drop-in lane proposed, and we adopted it unchanged": version history; delete.
- L199 route table says `{modules,packs,connectors}`; the code serves `{modules|packs|connectors|engines}/{name}/health` (LifecycleController L138). Engines also have `/api/v1/admin/engines/{id}/lifecycle/{action}` (EngineHostController L295-301). Say so in one table.
- Missing: engine lifecycle detail (L1 lifecycle gate, bounded lifecycle calls, quarantine FAILED, D1 drain: a switch-off never unmaps what a live call holds: `CallsInFlight`, pinned generation, `pinnedBytes`). Section 6 "Engines" is three bullets.
- L236 limits ("A module's API routes ... belong to the module, not to a pack") fine. L234 "Only the Kafka plugin implements suspend/resume so far ... VarPvStreamPlugin is next": a status claim that goes stale; verify against code or delete.
- L199 `ComponentStats`: still present? (not verified, LIFECYCLE section 7 L176 lists fields; confirm the record is unchanged).

### 1.5 architecture/ENGINES_IN_DRISHTI.md (303 lines): stale and incomplete for i9b
Purpose: engine host from the Drishti side. The doc guard G13 reads this file.
- L22 "docs/plans/ENGINE_INTEGRATION_DESIGN.md (on the i7b products branch until it merges)": it is in the repo; delete the phrase. Reference to "EN-1 to EN-55" decisions: link rot risk, history.
- L33-34 platform line "provides engine API 0.1, tools 1.1, Lake 0.9, Rachana 1.1": API is 0.1.1 (C8); EngineHost.java Javadoc still says "Rachana 1.0".
- L28-31 table is missing `HostedEngine`, `CallsInFlight`, `AnswerShapes`, `OutputGate`, `KeptImages`/ImageFile; names `HealthBoard` and `EngineInstance` as host-library parts (fine), but nothing on D1.
- L41 "Each `config/engines/<id>.yaml` that is not the switch file of a built-in engine is read strictly": ambiguous after the ledger change; the ledger makes no engine file a switch store. State: "engine files hold settings; the on/off of an engine is the switch ledger (ADMIN_GUIDE 21.6)".
- L49-51 state table `running`/`off`: "enabled: true/false" in the file; the effective switch is launch setting > ledger > file (SwitchPrecedence). Update.
- L141 "a viewer's very first ask of a date opens its own book (per-viewer isolation; a shared book is i9)": version-history phrase; S2 state policy (floor + loan budgets, `snapshot.pinned`, `limits.memory-share`, `Session.trim(bytes)`) is not described at all. When S2 merges, this is the home (host side), and SPEC 8.5 rule 6 / 9.1 the normative text.
- L233-239 section 7: "Suspend refuses new requests at once (`503 ENG-5023`)" and kernel parts use `503 DRS-1037`: two codes for one state; say which route gives which. L235 "The switch on Admin -> Engines starts a new instance or shuts it down": ledger entry, live (ADMIN_GUIDE 21.5). L237 "(the kernel lifecycle lane, `i8/pack-lifecycle`)": history, delete. L236 "`/actuator/health` carries `engineHost`": check against HealthController.
- L243 "The folder is read at start only": true; add the drop-in/remove rules once, here (copy JAR, engine file, restart; remove = delete both; nothing left), because TEST_HARNESS 3.33 proves them every release.
- No section on the one Health shape (engine `Health`, HealthBoard never calls the engine for a page), the quarantine, `workers()` (W1), `Columns` (ZA, API 0.1.1), the kept-image format (ImageFile). Add short sections or link SPEC.
- **G13 requirement**: sentences for ENG-1015, 1016, 5002, 5010, 5011, 5026, 5027, 7003, 7004, 9000 must be in the file the guard names. Better: one generated table of every ENG- code the host surfaces (code, state, words) generated from the engine library's code list, and the guard reads that.
- Section 9 "Drishti Risk on the host" is product-specific (banking risk) inside a generic engine-host doc and duplicates OPERATIONS_GUIDE 6.5 "Engine routes" and DEVELOPER_GUIDE 6.1. Positioning: platform for any domain; move section 9 to the Drishti Risk guide (or OPERATIONS_GUIDE 6.5 only) and keep ENGINES_IN_DRISHTI generic.
- L297-299 "Retired settings ... are not read: a site that sets one stops the start" is a release-history statement; belongs in RELEASE_NOTES / CONFIGURATION "old names" column.

### 1.6 architecture/ARCHITECTURE.md (3,361 lines): stale in section 13, 22, 27; far too big
- Section 13 (L947-982) "Module layout (Java)": lists `drishti-compute-banking`, `drishti-banking`, `drishti-app` ("The runnable jar ... kernel/drishti-server/target/..., no code") and omits `drishti-kernel-api`, `drishti-module-runtime`, `drishti-engine-host`, `drishti-lake-host` placement, `testing/*`. `drishti-it` row omits the microkernel guards. Generate this table from the poms (code-volume style) rather than hand-write it.
- Section 22 (L1315-1349) "Testing architecture": duplicates TEST_HARNESS sections 1-3 and is stale ("a pool that keeps at most one idle real server", "about 900 test classes", "browser lane workers 2.5 GB each" vs 3 GB in TEST_HARNESS 3.9, `[BUILD_GUIDE.md section 2.6](../guides/DEVELOPER_GUIDE...)` label/target mismatch). Replace by two sentences and a link to TEST_HARNESS.
- Section 27 "Compute engines" (L1950-2105): current for the in-tree `ComputeEngine` and the switch ledger (L2017-2023 is correct and matches SwitchLedgerBoot), but: L1996-2003 describes `ComputeEngine` as having "start, stop(drain), state, memory, health" (the interface has `start, changing, stop, memoryBytes, datesOpen, threadPrefixes, running`; no health, no state); no mention of the engine host; L2008-2012 "requests in flight drain, then cancelled" omits the pinned generation of D1; L2014 says memory-lake/flight restart. Make section 27 the in-tree engine switch design and say plainly it is the second engine kind (C7).
- Section 32.11 / 32.13 "design, not built" inside an architecture doc: leave in plans.
- Sections 1305 "D1 | Backend is one Spring Boot application ... Python console" is a decision table; fine.
- No section on the microkernel as a whole: kernel / modules / engines / connectors, the Health contract, the switch ledger, memory (mapped tier, minimal heap), containment, the guards. This is the missing piece (section 3).

### 1.7 architecture/TEST_HARNESS.md (1,236 lines): current (updated by lane B1), structure and scope problems
- Title "The browser and renderer test harness" but the file now owns: lane servers (3.32), the shared lake gate step (3.15), the drill journal/resume (3.10a), the Java shared servers (3.32), the drop-in test (3.33), the module tests (3.30), a 260-line audit (3.34, L779-1038). It is the one home for the harness (good) with the wrong title.
- Section numbering out of order (3.32 sits after 3.7; 3.30, 3.31 before 3.18; 3.33, 3.34 at the end); anchors referenced from code and plans, so renumber with care or give each section a stable slug.
- 3.34 "Server audit of the browser tests (2026-12-01, for the replan)" is a dated working record (history) and 3.8-3.31 hold measurement stories ("Where the time went", Numbers, Validation, Next candidates). Per the docs rules: keep the rules and the design, move the audit table to the plan (TEST_SERVERS_REPLAN) or generate it from `own-browser-servers.txt`.
- L289 "(guards G1 to G11)" refers to the launcher guards; the microkernel guards are also G1-G13 (C5). Rename one series (suggest MK-G for kernel, L-G for launchers; the guard classes already say MK-G).
- L7-12 intro links "[BUILD_GUIDE.md section 2.6](../guides/DEVELOPER_GUIDE.md#26...)": label wrong.
- 3.32 correctly names `PackagedServer.shared(Profile)`, `lane_servers.py ensure`, the `slots/own-*.lock`, `own-test-servers.txt` (testing/drishti-it/src/test/resources, Java ratchet) and `own-browser-servers.txt` (it lives in drishti-console/tests, not named with its path; the doc gives only the name). Verified: tools/lane_servers.py, tools/lane_profile.py, drishti-console/tests/test_own_servers.py exist. The new uncommitted `tools/test_own_tool_servers.py` and `test_lake_tools_e2e_*.py` (another lane, tools tests on own servers) have no text yet: the "own-server ratchets" family now has three ratchets (browser, Java, tools).
- 3.12 and 3.15 both describe the one shared lake (as-of 2026-11-06, `var_stack.SHARED_AS_OF`; the single definition is now `tools/lane_profile.AS_OF`): state it once in 3.15 and link. `var_stack.SHARED_AS_OF` is still referenced (drishti-console/tests/var_stack.py); keep consistent.
- Missing: the microkernel guards G1-G13 (what each forbids, the baseline mechanism `guards/mk-g*.baseline`, `ceilings.txt`, `-Dguards.record=true`, `GuardBaselinesNeverGrowTest`), the fault-injection mini-drill (owner rule), the Java lane split (java-core/java-it) is only in DEVELOPER_GUIDE 2.6.
- 3.33 drop-in test is accurate in intent; `tools/drillkit/dropin.json` `_about` still says "Routes marked assumed follow ENGINE_INTEGRATION_DESIGN ... and the kernel Lifecycle contract of branch i8/pack-lifecycle until the server's own change lands": stale (those routes exist), engineApi "0.1" (C8).

### 1.8 architecture/DATA_ARCHITECTURE.md, DECISIONS.md, THIN_CONSOLE_DESIGN.md, VIEWMODEL.md, LENSES.md, ROLE_HOME_SUTRAS.md, FUNCTION_CATALOGUE.md
- Out of microkernel scope except: DATA_ARCHITECTURE (4,069 lines) holds the identity-database section; check that it states INTEGER 0/1 flags (the DEVELOPER_GUIDE does not, 1.10). DECISIONS.md: ADRs, keep; add ADRs for the switch ledger, one Health shape, D1 drain, state policy when merged (history belongs in DECISIONS, not in the guides).
- THIN_CONSOLE_DESIGN.md (1,083 lines, 33 history hits): a migration plan ("what drifted found on wip/i4", "the migration step by step", "what this means for i7"). A plan living in architecture/. Move to plans/ or delete after confirming the thin console is done (README still says Python console).
- ROLE_HOME_SUTRAS.md L133 names `config/engines/changes.yaml` (the engines folder has no such file).

### 1.9 guides/ADMIN_GUIDE.md: mostly current for engines; four stale spots; the ledger has no single home
- Current: 21.5-21.6 (L1326-1372) describe the engine ledger, precedence (launch setting > ledger > files), "not applied", the engine file never written. This is the best text of the ledger; it is also the ONLY full text.
- L1372 "The audit log holds the same (engine-enabled ...) with the file and its checksum before and after": no file is written any more (EngineAdminController audits `engine-change-sent`; checksum logic is gone). Delete the checksum clause.
- L1194-1201 section 20.6 "Where it is kept": says `scope` is `command` or `pack` only. Scopes now: `command`, `pack`, `connector-writes`, `module`, `engine`, `connector` (SwitchLedger.SCOPES); `enabled` is an INTEGER; engine entries carry a node grantee. Section 20 (functions) and 21.6 (engines) and the connector text (DATA_GUIDE L1259, OPERATIONS_GUIDE L1562 and L3032, API_REFERENCE L1199) each describe a part of one mechanism. One home needed (3.2).
- L797 and L1433 and 1638-1641 "module switch = config/modules/<module>.yaml ... change takes effect at the next start": consistent with the code (C1), inconsistent with S1.
- L1341-1349 open the Admin -> Engines page text; L1326 says `memory-lake`/`flight` need a restart; fine.
- Section 22.1 (L1437-1480) module packages: omits `<home>/lib/engines` (only lib/README.md and ENGINES_IN_DRISHTI have it); L1478-1480 "Old folders of the earlier deployment store ... never read; Health names each as safe to delete" is history.
- Section 9.1 (L549-552): "two files, no migrations" is correct; add "flags are INTEGER 0/1 (never BOOLEAN or BIT), one portable type set for both databases" (the schema header says it; the guide does not). L560-ish table of tables: add what scope values `drishti_switch` holds.

### 1.10 guides/DEVELOPER_GUIDE.md (3,825 lines): wrong in one place, missing the engine author path
- **WRONG L1331-1352**: "Follow the existing type mapping: SQLite TEXT, INTEGER for booleans, TIMESTAMP; PostgreSQL VARCHAR(n)/TEXT, **BOOLEAN**, TIMESTAMP WITH TIME ZONE", and the PostgreSQL example `active BOOLEAN NOT NULL`. Code: both schema files use `INTEGER` 0/1 flags ("Flags are INTEGER 0/1 in both databases (never BOOLEAN or BIT)", schema-sqlite.sql L16; `drishti_switch.enabled INTEGER`); commit f3861f779a adds a FlagConverter and a no-BOOLEAN/BIT guard. A developer following this guide breaks the guard. Fix: INTEGER NOT NULL (0/1) in both; entity uses the converter.
- L3440-3470 "How to create a compute (a) A compute engine inside a module": describes the in-tree `ComputeEngine` + `META-INF/drishti/engines.yaml`; "the switch read from `config/engines/<id>.yaml`" (stale: ledger above the file). There is NO "how to write a hosted engine" section (engine API, drishti-engine kit, descriptor, drop-in); it is scattered over QUICKSTART_DEVELOPERS section 2, ENGINES_IN_DRISHTI and the engine repo README. Add one engine-author guide stub that links SPEC (3.4).
- L1824-1845 section 6.1 (engine-path tests): product-specific (VaR side-by-side) and duplicates ENGINES_IN_DRISHTI section 9; the test-server facts (shared Java servers, `PackagedServer.shared`, own-test-servers ratchet, "lanes never build lakes") are absent here and live only in TEST_HARNESS: add one link line.
- L680-700 section 2.6 (the drill options) overlaps TEST_HARNESS 3.9-3.10; keep options here (CLI), design there.
- Section 1.5/1.6 module runtime/SDK: confirm against K&M; section 12.1 is the real module developer guide (K&M L1549 points elsewhere).
- Section 1.2/10.5 SourcePlugin SPI: `health()` now answers `Health` (not String): check L2411-2500 text (OneHealthShapeGuardTest: "no connector answers a string"). Not read in full; verify before release.

### 1.11 guides/OPERATIONS_GUIDE.md (4,628 lines): wrong in 6.5 and 13.2
- **WRONG L903-912 section 6.5 "Engines, modules and editions"**: names the modules `banking`, `capitalmarkets`, `economy`. `capitalmarkets` and `economy` are retired ids that stop the start (ADMIN_GUIDE L1424-1427; OPERATIONS L913 itself still talks of them). Shipped: banking, external-data, genomics, market-data, news-and-events, reference-data, trading-systems. L906 "engines ... switched on or off in `config/engines/<engine>.yaml` and Admin -> Engines": the switch is a ledger entry (file holds settings only).
- **STALE L2034-2047 "Stream connectors without their broker: WAITING, not DOWN"**: shows health `WAITING: broker not reachable ...` and "Counts as OK ... Sweeps and drills read `WAITING` as OK". After H3/B4: a connector whose broker is absent is `DEGRADED` with the one reason "live updates paused: ..." (Health.livePaused); `WAITING` is a start state only (SourceRegistry L1449 comment), a roll-up skips such a part. Rewrite the table with the one shape. Related: DATA_GUIDE L1238 text is fine.
- L1562 table (connector disable = ledger entry) is current.
- L3032 current. L4109 (restart table) lists `config/engines` as "yes, config" fine.
- No Health section for operators ("what UP/DEGRADED/SUSPENDED/DOWN mean, which parts exist, how a roll-up skips livePaused") and no memory budget section beyond 14.3 (mapped Arrow, minimal heap, engine budgets as a share of heap, pinned bytes after a switch-off): missing for the i9b memory design (D1-D7 of I9B_HEAP_PLAN: host-owned mapped file, float64, share + ceiling).

### 1.12 guides/API_REFERENCE.md (3,567 lines): stale in six routes
- L3098 `GET /engines/{id}/health`: "`{state, words, checks[]}`". Code: `{status, reasons, checkedAt, state, lifecycle}` (HealthView.withState + lifecycle; `state` kept "for one release": a history word; decide and remove).
- L3111-3113 `GET /admin/{type}/{name}/health`: "type: modules, packs or connectors". Code also serves `engines` (LifecycleController L138). Body is `HealthView.of`: `{status, reasons, checkedAt}`.
- L1311 `/admin/health`: no `components` (type, name, status, reasons, checkedAt) and no counts of engines/modules; no statement that statuses are OK/DEGRADED/DOWN while a component's status is UP/DEGRADED/SUSPENDED/DOWN (C3).
- L1119 `POST /admin/commands`: `scope: "command" | "pack"` only; the ledger has six scopes; engines/connectors/modules have their own routes (`/admin/engines`, `/admin/connectors/{name}/enabled`, `/admin/modules`). One table "who writes which scope".
- L1126 `POST /admin/modules`: "written to `config/modules/<module>.yaml`, taken at the next start": matches code (C1).
- L1121-1123 engines routes: current and the best text of the engine switch (ledger, drain, outcomes `live` / `restart needed` / `recorded` / `not applied`); L1123 History "an edit of the file by hand is `edited in the file`": matches ADMIN_GUIDE.
- L249 `data.health`: "`up`, `degraded` or `down`" lowercase reduction: check HealthController reduction against the one shape (SUSPENDED).
- Anchor labels wrong: L1121 "OPERATIONS_GUIDE.md section 21" -> ADMIN_GUIDE; L1125 "OPERATIONS_GUIDE.md section 22" and "[ACCESS_MODEL.md](...KERNEL_AND_MODULES.md)" (ACCESS_MODEL.md no longer exists; docs-corpus.yaml lists it as merged).
- Section 39 "Hosted engines, lifecycle and role Homes" mixes three subjects (engines, lifecycle, Homes). Split Homes out.

### 1.13 admin/CONFIGURATION.md (6,931 lines; generated half + hand half)
- Generated rows exist for `drishti.engines.dir|drain|watch-seconds` (L3161-3163) and read correctly; L3162 drain text ("then cancelled") omits the D1 rule (a call holding a mapping pins the generation: nothing is unmapped until it ends).
- L509 "`connectors/history/` (every earlier text of a connector file, for Restore), `connectors/generated/` (markers of connector files written from a pack template)": conflicts with the owner rule "connectors read-only: the server never generates or rewrites connector files, no .history" and with DATA_GUIDE L1259 "the file is never rewritten" (for the switch). Verify the code (ConnectorManager history) and either fix the rule or the text: possible CODE vs DECISION gap.
- L4664 "One file per module (banking, external-data, news-and-events)": `config/modules` holds banking, external-data, market-data, news-and-events, reference-data (no trading-systems, no genomics): the sentence is a stale hand list.
- L4662-4670 module switch text matches code (C1).
- Missing keys to verify with the generator once lane work merges: `limits.memory-share`, `snapshot.pinned` (engine file keys), D1 grace, supervisor/containment settings. "Every setting in CONFIGURATION.md" needs a check run (`tools/settings_catalogue.py --check`) at merge; not run here (read-only).
- The switch ledger is not a setting; do not add rows, link to the one home (3.2).

### 1.14 guides/DATA_GUIDE.md, DATA_LAKE_GUIDE.md, SIMM_GUIDE.md, CLUSTER_GUIDE.md (touch points only)
- DATA_GUIDE L1245 "Switch one off with `enabled: false` in its file (`drishti.py connector disable fred-feed`)" reads as if the command edits the file; L1259 (two screens later) says the command writes a ledger entry above the file's `enabled`. Contradictory side by side; say "ledger entry, or `enabled: false` in the site file".
- DATA_LAKE_GUIDE L1819-1820 "set `drishti.engines.memory-lake.enabled` to true or turn it on in Admin -> Engines, then restart": fine, add "(a ledger entry; restart needed)".
- SIMM_GUIDE L281-288 "`drishti.engines.simm.enabled` ... in the engine's own file `config/engines/simm.yaml`": switch is also a ledger entry; say "settings in the file; the switch in Admin".
- CLUSTER_GUIDE L2402 and L2449 `off: [...]` of a node "becomes an `enabled: false` override file in the node's own connectors folder": that is the cluster tool writing files (not the server), consistent with "server never writes"; mention the ledger as the runtime alternative.

### 1.15 plans (in scope: I9_* absent from repo; ENGINE_INTEGRATION_DESIGN, R2_CUT_PLAN, TEST_SERVERS_REPLAN)
- **I9_* plans are not in the repository** (they are in the i7bplan worktree: I9B_MICROKERNEL_REVIEW, I9_MICROKERNEL_HARDENING, I9B_KERNEL_STATE_DESIGN, I9B_HEAP_PLAN, I9B_LANE_C_DESIGN). Code, guards and baselines cite them. Either bring the durable parts into the repo docs (3.1) or stop citing them from code.
- ENGINE_INTEGRATION_DESIGN.md (1,748 lines): header says "Status: design for the owner ... Nothing built, nothing run" and refers to commit 9ce7c3170: false since i8 (engine host, Risk engines in lib/engines, drop-in lane). 36 history hits. The decisions EN-1..EN-74 are cited from code and SPEC. Action: freeze as a record: change the status line to "Implemented; the current text is ENGINES_IN_DRISHTI.md and the engine specification; this file keeps the reasoning (EN-n)" or, per "folded then deleted", move the decision table to DECISIONS.md and delete.
- R2_CUT_PLAN.md (1,166 lines, 52 history hits): R2 shipped in i9a; the plan has "freeze commit 3813b8735", step lists. Fold what is current (engine routes, in-tree-by-design shapes) into ENGINES_IN_DRISHTI/OPERATIONS and delete.
- TEST_SERVERS_REPLAN.md (184 lines): a living plan with revisions; B1 and i9a steps are done. Its "Where we are (drill c20, measured)" is history. Keep until the replan is complete, then fold the target model into TEST_HARNESS (the model is already described in 3.32) and delete.

### 1.16 Help pages
- The Help centre renders docs/guides/* and tutorials (docs-corpus.yaml classes). Kernel documents (LIFECYCLE, ENGINES_IN_DRISHTI, KERNEL_AND_MODULES, TEST_HARNESS) are "repository only" (docs/README L40) and open in Help only when linked. That is consistent with "operator how-tos need no in-app Help page"; no new Help page is needed. Every fix in the guides above propagates to Help automatically (ADMIN_GUIDE, OPERATIONS_GUIDE, API_REFERENCE, DEVELOPER_GUIDE). `config/docs-corpus.yaml` is generated from tools/docs/corpus.py (it still lists ACCESS_MODEL.md, DISTRIBUTIONS.md, DOMAIN_MODULES.md as "merge" rows: generated, leave).
- The in-app Admin pages that show Health (Components table) and Engines have no Help text of their own in the audited guides: the ADMIN_GUIDE section for Admin -> Health should name the Components table.

## 2. Facts verified against code (so the target documents can state them)

- Health: `com.ash.engine.Health(State, reasons, checkedAt)`, States UP, DEGRADED, SUSPENDED, DOWN (severity 0-3), `Health.of(LifecycleState)`, `LIVE_PAUSED = "live updates paused"`, `livePausedOnly()`. `HealthView.of` = `{status, reasons, checkedAt}`, `withState` adds `state`. `HealthCalls` bounds a part's own check. `ComponentHealth` and `SourceHealth` classes are gone (guard `OneHealthShapeGuardTest`); MK-G6 forbids `health()` returning String/Map.
- Switch ledger: table `drishti_switch` (id, scope VARCHAR(16), name, grantee, enabled INTEGER, reason, actor, stamp BIGINT, node, updated_at) + `drishti_switch_log`; scopes command, pack, connector-writes, module, engine, connector; HLC stamp, newer by (stamp, node) wins; gossip by hash; `SwitchLedgerBoot` (EnvironmentPostProcessor order HIGHEST+14) reads once with plain JDBC; property source "switch ledger" below command line/system properties/env, above all files; engine entries per node (else `*`), connector entries cluster-wide; unreadable DB stops the start; no pull from peers at start (O1); launch setting beats ledger (O2). Writers only in Admin controllers (MK-G10; PackStateStore still in the baseline).
- Lifecycle: `Lifecycle` states NEW, INITIALISED, RUNNING, SUSPENDED, FAILED, SHUTDOWN; refused transition 409 DRS-1036, suspended 503 DRS-1037; `LifecycleMachine`, 30 s drain.
- Engine host: `kernel/drishti-engine-host` (EngineHost, HostedEngine, CallsInFlight, OutputGate, KindContracts, AnswerShapes, FileLicence, InputBinder, LakeInputs); engines in `lib/engines` (Risk 0.2.0 JARs); engine API 0.1.1 (`EngineApi.VERSION`) built from library 0.2.0-SNAPSHOT; `Engine`, `Session`, `Health`, `MemoryBudget`, `LifecycleState` in `com.ash.engine`. D1: calls counted per generation, switch-off stops new asks (ENG-5023), waits, cancels, then pins; release when the last holder ends.
- Schema: two complete files (`schema-sqlite.sql`, `schema-postgres.sql`) in `kernel/drishti-identity/src/main/resources/db/`, `CREATE TABLE IF NOT EXISTS`, no migrations, flags INTEGER 0/1.
- Guards (testing/drishti-it): MK-G1 module reach, G2 Spring context beans, G3 engine reaches host, G4 processes only in the supervisor, G5 Engine/Session calls only from EngineInstance/Sessions, G6 health contract, G7 file maps/heap read only in FileMaps/MemoryBudget, G8 no thread outside kernel executors, G9 no unbounded wait on engine/module code, G10 ledger writes only from Admin, G11 catch Throwable only in 3 places, G12 one discovery, G13 containment codes have words. Baselines only shrink (`GuardBaselinesNeverGrowTest`, `guards/ceilings.txt`: g1=1 g2=10 g3=0 g4=4 g5=5 g6=14 g7=15 g8=31 g9=6 g10=3 g11=13 g12=10 g13=10).
- Test harness: one shared lake built once as a gate step (`lake_cache.py shared`, `DRISHTI_LAKE_NO_BUILD=1` after), one server per lane profile (`tools/lane_profile.py`, `tools/lane_servers.py`, registry `DRISHTI_SERVERS_DIR`), Java `PackagedServer.shared(Profile)`, own-server ratchets (`own-browser-servers.txt`, `own-test-servers.txt`), `slots/own-<i>.lock`.

## 3. Proposed target set of microkernel documents

Principle: one home per fact; guides are read in Help; architecture documents are repository-only. Keep the set small (10 documents), each under about 800 lines, each in the present tense.

| # | Document (path) | One-line purpose | What moves in | What leaves |
|---|---|---|---|---|
| 1 | `docs/architecture/MICROKERNEL.md` (NEW, ~500 lines) | The whole picture: kernel, modules, engines, connectors; the contracts between them; what the kernel guarantees (health, lifecycle, switches, containment, memory); the guards; platform for any domain | K&M sections 1-2 (blocks, goals, kernel API, SPIs) rewritten present tense; LIFECYCLE preamble; guards table G1-G13 (3.1 below); engine/module comparison table (C7); version table (kernel API 0.6, engine API 0.1.1, library, Risk JARs) generated | ARCHITECTURE section 13 (generated instead), K&M 14-17, 22 |
| 2 | `docs/architecture/MODULES.md` (split from K&M, ~900 lines) | The module package: `.dmod`, manifest, loading, verification, class loader, data needs and bindings, resolution, unload/absence, module UI contract, security | K&M sections 3, 4, 5, 9, 12, 13, 18, 19 | K&M sections 6, 8, 10, 11, 14-17, 20, 21, 22 |
| 3 | `docs/architecture/LIFECYCLE.md` (keep, ~260) | States, transitions, ONE health shape, stats, dependency graph, routes, audit, cluster, for modules, packs, connectors AND engines | engine lifecycle (gate, bounds, quarantine, D1 drain) from ENGINES 7; Health section rewritten | the `SourceHealth`/`ComponentHealth` text, history lines |
| 4 | `docs/architecture/ENGINES_IN_DRISHTI.md` (keep, ~350, generic) | Host side of hosted engines: lib/engines, start, engine file, inputs, access, licence, answer cache, prepared dates, kept images, state policy (S2), memory budgets, drop-in/removal, error-code words (generated table, satisfies G13) | S2/D1 text when merged | section 9 "Drishti Risk on the host" -> OPERATIONS_GUIDE 6.5 / a Risk guide; "retired settings" -> RELEASE_NOTES |
| 5 | `docs/architecture/SWITCHES.md` (NEW, ~150) or a section "The switch ledger" at the top of ADMIN_GUIDE section 20 | The ONE home of the switch ledger: scopes, precedence (launch > ledger node > ledger all > site file > release file > shipped), table, gossip, boot read, History "not applied", who writes (Admin only, MK-G10), per scope behaviour (command, pack, module, engine, connector, connector-writes) | ADMIN_GUIDE 20.6 and 21.6 ledger text; ARCHITECTURE 27.3 ledger paragraph; the scattered sentences in DATA_GUIDE, OPERATIONS 1562/3032, API_REFERENCE | those sentences become one-line links |
| 6 | `docs/architecture/MEMORY_AND_STATE.md` (NEW, ~250, when S2/ZA merge) | Minimal heap, mapped Arrow/host-owned mapped files, budgets (floor + loan, pools), pinned/warm sessions and `Session.trim`, caches weighed in bytes, kept images, memory-aware admission | OPERATIONS 14.3 principles; ARCHITECTURE 16.3 (mapped data), 32.12; ENGINES state policy; heap plan decisions D1-D7 | numbers go to BENCHMARK.md only |
| 7 | `docs/architecture/TEST_HARNESS.md` (keep, retitle "Tests and the drill", ~900) | Test pyramid, drill, lanes, shared lake, shared servers per profile, own-server ratchets (browser, Java, tools), drop-in test, fault-injection drill, microkernel guard mechanics | ARCHITECTURE 22 (deleted there); guards mechanics; renumber with slugs | 3.34 audit table (to TEST_SERVERS_REPLAN or generated), measurement stories |
| 8 | `docs/guides/MODULE_DEVELOPER_GUIDE.md` (the file K&M already links to, ~600) or keep in DEVELOPER_GUIDE 12.1/12.7 | How to write a module | K&M sections 8 and 9 (SDK, archetype, dev loop, conformance, UI how-to) | -- |
| 9 | `docs/guides/ENGINE_DEVELOPER_GUIDE.md` (NEW stub, ~200) | How to write a hosted engine: engine API, descriptor, kit, JAR, drop-in, health/lifecycle contract, columns/workers; links to SPEC (normative) | DEVELOPER_GUIDE 12.5(a) split (in-tree ComputeEngine vs hosted engine), QUICKSTART section 2 | -- |
| 10 | `docs/guides/ADMIN_GUIDE.md` + `OPERATIONS_GUIDE.md` + `API_REFERENCE.md` + generated `CONFIGURATION.md` (keep) | Operators and API clients; fix the stale passages of section 1 | -- | the ledger prose (link to 5) |

Delete or fold (history, plans that are built): `docs/plans/ENGINE_INTEGRATION_DESIGN.md` (decisions EN-n to DECISIONS.md, rest deleted), `docs/plans/R2_CUT_PLAN.md`, K&M sections 10, 14-17, 20.8-20.10, 21.5-21.8, 22 and `THIN_CONSOLE_DESIGN.md` (to plans or deleted), ARCHITECTURE section 22.
Keep as plans (not built): DRISHTI_RISK_DESIGN (verify), COUNTERPARTY_ENGINES, FINANCIAL_CRIME, IFRS9_ECL, HIGH_PERFORMANCE_NATIVE, FIGMA, AI_MANAGEMENT, QUANT_SERVICE, TEST_SERVERS_REPLAN (until complete).
Repository policy for the I9* plans: copy only the durable decisions (S1, S2, D1, H1-H3, O1-O3, B4, heap D1-D7) into DECISIONS.md as ADRs with their reasons; the code and guards then cite DECISIONS.md or MICROKERNEL.md, not a plan outside the repo.

### 3.1 Guards G1-G13 in MICROKERNEL.md
One table: guard id, rule in one sentence, the test class that enforces it (MicrokernelBoundaryGuardsTest, MicrokernelReachGuardsTest, MicrokernelThreadGuardsTest, MicrokernelLauncherAndMemoryGuardsTest, OneHealthShapeGuardTest), baseline file, ceiling today. Generate it from the `# reason:` header of each `mk-g*.baseline` and `ceilings.txt` (a docs check keeps it current: the reason text is already one sentence each). Rename the launcher guards (tools/test_launchers.py "G1..G11") to avoid the clash.

### 3.2 One health and one switch story, linked from everywhere
- Every guide says "health: see LIFECYCLE section 7" and "switches: see SWITCHES"; no guide restates states, statuses, scopes or precedence.
- API_REFERENCE keeps only route/shape rows.

### 3.3 Containment words (G13)
Generate "ENG- and DRS- containment codes" from the code lists (the engine library's code enum and the server's ErrorCode) into ENGINES_IN_DRISHTI section "Refusal and failure words"; point the guard at the generated section (or at the engine SPEC) so the 10 baseline entries close without hand-writing sentences twice.

## 4. Quick fix list (small, safe, do in the docs wave)

1. DEVELOPER_GUIDE L1331-1352: BOOLEAN -> INTEGER 0/1 (WRONG, breaks the portable-types guard).
2. OPERATIONS_GUIDE L903-912 modules list and L906 engine switch; L2034-2047 WAITING -> DEGRADED "live updates paused".
3. LIFECYCLE L165, L199 (ComponentHealth/SourceHealth), L69-70, L191.
4. API_REFERENCE L3098, L3111-3113, L1311 (components), L1119 (scopes), anchor labels L1121/L1125.
5. ADMIN_GUIDE L1372 (file checksum), L1194-1201 (scopes, INTEGER).
6. ENGINES_IN_DRISHTI L22, L34 (0.1.1), L141, L237, L235.
7. K&M kernel API version (0.6), L19-35, L1549 dead link, remove the "surveyed" commit.
8. ARCHITECTURE section 13 (generate), section 22 (replace by a link), section 27.3 interface description.
9. README three-block table (add engines), kernel module count, regenerate counts.
10. docs/README index: add LIFECYCLE, KERNEL_AND_MODULES (or MICROKERNEL), TEST_HARNESS; fix the plans description.
11. tools/drillkit/dropin.json `_about` (assumed routes, i8/pack-lifecycle) and engineApi pin.
12. CONFIGURATION L509 (connectors/history, generated) vs the read-only-connector rule; L4664 module list.
13. Name the Health status mapping OK/DEGRADED/DOWN versus UP/DEGRADED/SUSPENDED/DOWN (C3).

## 5. What I did not verify
- Not run: tools/settings_catalogue.py --check, docs gates, `tools/docs/*` generators (read-only mandate, other lanes writing).
- Not read in full: DATA_ARCHITECTURE, LENSES, VIEWMODEL, FUNCTION_CATALOGUE, BUILD_GUIDE, CLI_REFERENCE, CLUSTER_GUIDE beyond touch points, DEPLOYMENT_AND_QA_GUIDE (Risk 0.2.0 JAR lines checked only).
- S2 (floor/loan budgets, Session.trim, pinned sessions), L1 lifecycle gate, W1 workers, ENG-5027 quarantine and the supervisor/call guard exist only on the drishti-engine lane branches (i9b/integration, i9b/engine-api-011, i9b/d1-drain-engine) or not at all in i9b-dev; their documentation is a to-do for when they merge.

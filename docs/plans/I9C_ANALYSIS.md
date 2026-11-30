<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# i9c analysis: Lake one-way rows, GenAI, Windows CI, the risky production items (the one up-front pass)

2026-11-30 08:3x. Read-only pass (greps and `git`; no build, test, server, network or checkout). Scope: items 0, 1, 4, 5 of `I9_SPLIT.md`
section i9c. **Not analysed:** the Drishti UI adoption (pages, `data_client.js`, P11) and Vyuha wave 2; they wait for their releases.

Sources: Drishti `i9a/c20` `5fa6ae1ae9` (worktree `i9a-c20`; i9a not released); drishti-lake `v0.9.2` `d53d864` and lane D `452324f`
(`i9b/lake-table-api`, 0.9.3, worktree `i9b-d`); drishti-rachana `i9/rachana-1.2` `47b406b5` (worktree `rachana-12`); the index repository;
`ONE_WAY_AUDIT.md`, `PRODUCTION_READINESS_AUDIT.md`, `PRODUCTION_RISKY_TRIAGE.md`, `FIRST_RUN_ROBUSTNESS.md` section C, `I9B_ANALYSIS.md`,
`I9B_PREBUILD_REVIEW.md`, `I9B_HEAP_PLAN.md`, the Windows note on `i8/windows-docs` `7d13a711ef`. Section 8 lists what was not verified.
Paths: `D/` = Drishti; `S/` = `D/kernel/drishti-server/src/main/java/com/ash/drishti/server`; `L/` = drishti-lake at `452324f`; `R/` =
drishti-rachana; `IX/` = the index repository. A line number is where the lane's own impact scan starts. Counts are greps of this pass.

## 0. Findings that change the plan

1. **`writers.py` cannot simply be deleted.** Besides the delta-rs writer (`D/tools/lake/writers.py:194`) it holds the Java and JAR
   finders (`:53,66`; i9b lane G moves them), `choose` (`:85`), `retention_properties` (`:95`), `existing_layout` (`:121`), `check_layout`
   (`:147`), imported by `javaload.py:64,96,115,128`, `lakeconfig.py:62`, `stores.py:177`, `stores_equality.py:88`, `demo.py:391`,
   `icebergwrite.py:34`, `ingest_jsonl.py:281`, `build.py:75`. Each helper needs its one home first.
2. **`jsonstream.py` is already redundant** (Lake reads JSON arrays, `L/python/drishti_lake/inputs.py:186`), **and there is a fourth
   Python writer the audit did not list:** `D/tools/lake/icebergwrite.py` (85 lines, on `stage` and `writers`). Lake's Python path is
   Delta only (`load.py:229`), as is the owner's exception (decision L3).
3. **Lake's Python writer does not set `delta.dataSkippingStatsColumns`** (no hit in `L/python/drishti_lake/`); Drishti's two do
   (`writers.py:224`, `samplegen/layout.py:269`): unchanged, the switch would alter file skipping on every Python-built table.
4. **"VectorBatches exposed" is a visibility change:** `L/java/lake-delta/.../delta/table/VectorBatches.java:32` is a package-private
   `final class` outside the public packages (`L/java/api-surface.txt:2`); the plugin's copy (`D/plugins/drishti-plugin-delta/.../
   VectorBatches.java:32`, used at `DeltaSourcePlugin.java:208`) is the only other one. The plugin copies of `MappedIdMap` (audit F5) are
   gone; one remains in `D/lake/drishti-lake-host/.../MappedIdMap.java` beside Lake's `lake-api/.../read/MappedIdMap.java`.
5. **The kit has no backend switch:** `R/tools/sajha/plugin.json` has `"config_keys": []`; `rachana_genui/settings.py` reads libraries
   of a checkout or folder only. **Drishti has none of the endpoints the Drishti backend needs:** it lists libraries
   (`S/api/SutraLibraryController.java:41-58`) and Sutras (`S/api/CatalogController.java:198-209`) and checks a *stored* design
   (`S/api/DesignController.java:508`); no fragment search, no check of a posted Sutra, no short-lived publish.
6. **The Drishti backend needs no model inside Drishti** (the agent lives in the owner's app behind sajha). So a one-way finding of
   the AI layer stays out of i9c: `kernel/drishti-ai` has two provider families, `com.ash.drishti.ai.{LlmProvider,LlmGateway,..}` and the
   sajha mirror `com.ash.drishti.ai.llm.{LLMProvider,LLMModel,LLMFactory,..}` (21 files; `LLMFactory` wraps the gateway,
   `S/ai/AiConfiguration.java:109`; only `BiAiService` uses it); the Python twin its Javadoc names is not in `drishti-console` (G5).
7. **240 of 573 shipped Sutras have no top-level `doc:` block** and no guard was found; the kit's catalogue reads only these blocks.
8. **`windows.yml` does not run on i9 branches and builds on Java 25:** push list `develop, main, release/**, i7k/**, i7l/**, i8/**`
   (`D/.github/workflows/windows.yml:21`); `java-version: '25'` (`:42`) against the Java 21 rule and `IX/.github/workflows/first-run.yml:50`;
   engine and risk from `develop`, not a tag (`:33-34`). The five operator steps (`:73-123`) have never run on Windows.
9. **Most of the 12 risky items moved since the triage:** the production profile exists (`S/profile/`, 606 lines); both production
   units ship (`D/deploy/systemd/prod/`); R7 is i9a item 4. Section 4 re-pins each: 3 nearly closed, 6 small, 3 still designs (R3, R5, R6).

## 1. Item 0: Lake 0.9.4 (one Python loader, one Delta writer, VectorBatches)

### 1.1 Current state and consumers

| Part | Drishti (`D/tools`) | Lake (`L/python/drishti_lake`) |
|---|---|---|
| Loader front | `lake/build.py` 1,018: about 45 flags (`:934-993`: `--pack`, `--connector`, `--lake NAME`, `--format`, `--engine auto\|deltalake\|java`, signal, stamp, staging) | `load.py` 439: `main(argv)` driven by `--config FILE` and `--set` (`:48-96`); no library entry returning the summary |
| Row rules | `lake/stage.py` 524 (`:79-189` redefine seven `rowrule` functions, audit P1) | `rowrule.py` 359 |
| Delta writer | `lake/writers.py:194`; `samplegen/layout.py:252` `write_file` (generators, `data ingest`) | `delta.py:79` `Writer`, `:172` `commit`; Polars when installed, else pyarrow, held equal by a test |
| Inputs, properties | `lake/jsonstream.py` 278; `writers.py:95` retention, `:224` stats columns | `inputs.py` 250 (local files only, `:10`); `props.py` (retention, append-only) |
| Shared today | only `drishti_lake.filedate` and `archives` (13 import sites) | `tck/python-differences.txt` lists no case |

Consumers. `write_file`: `samplegen/{load_rows,lake,bulk_trades}.py`, `ccr/record_whatif_parity.py`. `stage`: `build.py:74`, `scan.py:36`,
`icebergwrite.py:33`, `writers.py:34`. Tests on the three modules: `test_build.py`, `test_vectors.py`, `test_retention.py`,
`test_delta_interop.py`, `test_javaload.py`, `loaders/common/tests/test_feed_loads.py`, `samplegen/test_layout.py`. Readers that import
`deltalake` (`laketables.py`, `compare_lakes.py`, `publish.py`, tests) stay. Pins: `D/pom.xml:111`, `D/lib/lake-wheel.pin`,
`D/drishti-console/requirements.txt:19`, `LAKE_TAG` (`windows.yml:32`, `fast.yml`), `tools/drillkit/lake_cache.py:80`, `platform.yaml` and
COMPATIBILITY in the index. Docs: CLI_REFERENCE (`lake build`, `data ingest`), DATA_GUIDE, OPERATIONS_GUIDE's loader section.

### 1.2 Design

1. **Lake 0.9.4 = lane D's 0.9.3 plus three additive things.** (a) `drishti_lake.load.run(cfg) -> summary`, which `main` calls.
   (b) `drishti_lake.delta.write_rows(path, table, layout, mode, day)`: the one-file write generators need, on `Writer`; `Writer` sets
   the stats-columns property for every caller. (c) `com.ash.lake.read.VectorBatches` public in `lake-api` (its test moves with it).
2. **Drishti keeps what only Drishti knows:** `build.py` keeps the flags, pack and connector resolution, the Java route, signal and
   stamp; its Python branch builds a Lake configuration and calls `load.run`. Deleted in the same change: `stage.py`, `jsonstream.py`,
   `writers.write_deltalake` with `_cell` and `_chunks`, the body of `layout.write_file` (it calls `write_rows`), the plugin's `VectorBatches`.
3. **`writers.py` goes when its helpers have homes:** finders in `javacmd` (lane G), retention from `drishti_lake.props`,
   `existing_layout` and `check_layout` from Lake 0.9.3's table API, `choose` into `build.py`.
4. **Proof without byte equality** (delta-rs names files by random ids): same rows in order per file, schema, partition values,
   table properties, per-date counts, rejects and summary keys, by the existing `D/tools/lake/compare_lakes.py` against a recording
   made with the old code.

### 1.3 Tests first

| # | Test | Today |
|---|---|---|
| K-T1 | Lake: the API-surface test lists `com.ash.lake.read.VectorBatches`; a `lake-tck` Python case asserts the stats-columns property after a load | red |
| K-T2 | Lake `test_load_api.py`: `load.run(cfg)` equals what `main --json` prints; `write_rows` in append, overwrite, overwrite-partition | red |
| K-T3 | Drishti `tools/lake/test_one_python_writer.py`: no `write_deltalake(` call and no module `stage`, `writers`, `jsonstream` under `tools/` outside tests | red |
| K-T4 | Drishti `test_python_build_recorded.py`: 10-day demo lake and the loader contract cases, old recording against the new build | green before and after |
| K-T5 | Drishti `NoLakeCopiesTest` (testing/drishti-it): no class in `plugins/` or `lake/` that is a Lake class under another package | red |

**Depends on.** Nothing of i9a, heap Z1 or engine API 0.1.1: the Lake lane starts now. The Drishti lane waits for lane D merged
(L1), i9b lanes G (`writers.py`, `javaload.py`) and E (`maintain.py`) and the i9a merge (`lake_cache.py`, docs, workflow pins).
**Risks.** A real difference between `stage.py` and `rowrule.py` (2 to 12 lines apart per function): K-T4 is the net, decided once,
in Lake. Speed without Polars: measured once on 10K trades, not tuned. Python Iceberg loads end with L3.

## 2. Item 1: GenAI (one sajha plugin, two backends) and the kit's follow-ups

### 2.1 Current state

- **Kit:** `R/tools/sajha/`: `plugin.json` (`rachana-genui` 0.1.0, `min_sajha_version` 8.0.0), tools `search_fragments`, `get_fragment`,
  `check_sutra`, `publish_ui`; `rachana_genui/*.py` 1,503 lines (`catalogue.py` 361, `checker.py` 316, `doclint.py` 227, `boards.py` 217).
  Open (`R/docs/GENUI_KIT.md` section 7): the bundle exports `DocBlockLint` so `doclint.py` (a Python copy of a Java rule) goes;
  Drishti's Sutras get doc blocks and a guard; preference memory and an evaluation set. Gate 4 notes (`I7B_GATE_4_REVIEW.md:1087-1091`):
  the board page is behind no sign-in, the `view` audit event has no reader, boards live in one process.
- **Drishti:** findings 5 and 7. MCP is client only (`kernel/drishti-ai/.../{McpClient,StreamableHttpMcpClient,McpGateway}.java`,
  `D/config/mcp/sajha.yaml.example`); `MockMcpClient` and `MockProvider` are still main sources (audit polish P4). AI routes
  `S/api/AiController.java:165-195`, scope `ai:use` (`application.yaml:615`).
- **Owner rules:** one MCP home (sajha plugins, sajha read-only); the Drishti backend uses **the user's own token**; rows never reach the model.

### 2.2 Design

1. **Plugin:** one setting `backend: standalone | drishti` (+ `drishti.url`) in `config_keys`. A `Backend` protocol (`search`, `get`,
   `check`, `publish`): `backends/standalone.py` (today's code, moved) and `backends/drishti.py` (HTTP only, the caller's token passed
   through, never a service account). The four tools, their names and JSON schemas do not change.
2. **Drishti endpoint set** (new package `S/genui/`, one controller, scope `genui:use`):

   | Route | Answer | Rights |
   |---|---|---|
   | `GET /api/v1/genui/fragments?q=&shape=` | doc blocks of Rachana's libraries plus module and pack fragments | modules on for the user (the ledger of i9b lane C), kinds the user may read |
   | `GET /api/v1/genui/fragments/{library}/{name}` | one fragment: params, slots, example | same |
   | `GET /api/v1/genui/kinds` | kinds and contracts as names and types, the contract's sample row (never data) | masked fields as the role allows |
   | `POST /api/v1/genui/check` | the server compiler's problems with codes for a posted Sutra | any `genui:use` caller |
   | `POST /api/v1/genui/boards` | stores a checked Sutra for its author with a time to live; returns a link that embeds in place | refused unchecked; the page reads data later through the normal routes as its reader |

   The catalogue comes from Rachana's Java doc reader (no second copy). Every route enters R11's route-inventory guard in the same commit.
3. **Boards (G3):** a per-user store with a time to live in the identity database, so any node answers. No streaming in i9c.
4. **Follow-ups:** (a) `DocBlockLint` from the bundle, `doclint.py` deleted (product repository, Rachana 1.2.x); (b) doc blocks for the
   240 Sutras, then `SutraDocBlockGuardTest`; (c) an evaluation set (`R/docs/AI_GENUI.md` section 6, mock provider, offline); preference
   memory not built (G4); (d) the Gate 4 notes are closed by the Drishti backend and stay documented limits of standalone.

### 2.3 Tests first

| # | Test | Today |
|---|---|---|
| G-T1 | Rachana `test_backend_contract.py`: one case file against both backends (Drishti as a fake HTTP server answering G-T2's recorded shapes) | red |
| G-T2 | Drishti IT `GenUiApiShapeTest`: key sets of the five routes; a user without a module sees none of its fragments; a masked user's kinds; unchecked publish refused; a board expires | red |
| G-T3 | The route-inventory guard (exists) with the five routes classified; `SutraDocBlockGuardTest`; Rachana: the bundle's `DocBlockLint` case replaces `doclint`'s tests | red (240 Sutras; no export) |

**Consumers.** sajha's loader, the owner's Python app, `R/tools/sajha/{INSTALL.md,docs/,schemas/,tests/}`; in Drishti the token scopes
and their generated documents, API_REFERENCE, AI_GUIDE, PRODUCTION_STANDARD (a new outward route set).
**Depends on.** Rachana 1.2 tagged (the kit is on that line); i9b lane C (what "module on for this user" reads); the doc-block lane
runs after the i9a merge and before the adoption lanes take their pages (same 240 files). Independent now: the design text for the
owner, the protocol and G-T1 on the standalone backend. **Risks.** A new outward surface: G-T2 is the proof for rights (R11's full
matrix is not in i9c); sajha's loader changes (check its version on the day); what sajha gives a plugin about its caller.

## 3. Item 4: Windows CI, the remaining steps

**Current state.** `D/.github/workflows/windows.yml` (128 lines): products from tags (`v1.1.0-ide2`, `v1.1.2`, `v0.9.2`), engine and risk
from `develop`; build; server, lake-host, Delta and Iceberg tests with `DRISHTI_TEST_SLOW_FACTOR=3` (`:66`); identity tests; then
`build jar`, a small lake, `setup` and `setup --check`, start, three questions, status, stop (`:73-123`). The i8 note (`i8/windows-docs`
`7d13a711ef`; its commits are in `i9a/c20`, the note's lines are not in i9a's `I8_CARRY_IN.md`): run 46166152450 was still running when
the lane stopped; the run before failed only `ArtifactApiTest` (fixed, `cfa662698c`); the server suite takes 15 to 20 minutes; the
five operator steps were never reached; `BiFoundationParityTest` stays skipped with its reason.
`IX/.github/workflows/first-run.yml` (282 lines, by hand, per release) is the owner's machine in a VM: Java 21, python.org 3.13 behind
`py` and off the PATH, poison shims for `python`, `pip`, `git`, `mvn`, the source zip and the wheel pack, `build_all.py`, the owner's own
`pip install --no-index`, `setup` twice, demo lake, start, VaR 167,372,692 and ES 210,131,972, the bare console, "no `.venv`, no traceback".

**Remaining steps.**
1. Read run 46166152450 and the first failure after it (`gh run view`): one look, before any change.
2. Triggers that do not rot: `develop`, `main`, `release/**`, pull requests, by hand; per-release branch names leave the list.
3. Java 21 in `windows.yml`; engine and risk at their i9a tags; `LAKE_TAG` follows item 0's pin.
4. The five operator steps green, one at a time. i9a adds what they meet: engines in `lib/engines` and OpenBLAS in the packaged
   server; a step asserts in words that BLAS loaded or that the server fell back to Java.
5. A no-`.exe` check in `IX/tests`: no `.exe` entry in the source zip, the binary package or the wheel pack. Open (W2): pip writes
   `Scripts\*.exe` launchers for a wheel with entry points; if the owner's machine blocks those, the check covers the installed tree too.
6. `first-run.yml` green on the i9c bundle is the release's Windows row. Not added: browser tests, a drill, more Python tests there.

**Tests first.** The workflows themselves; W-T1 `IX/tests/test_no_exe.py`; W-T2 `windows.yml` and `fast.yml` name the tags of
`platform.yaml` (red: `develop`). **Consumers.** `fast.yml`, DEPLOYMENT_AND_QA_GUIDE section 7, START_HERE_WINDOWS, `IX/make_bundle.py`.
**Depends on.** Steps 1, 2, Java 21: nothing (by hand on `i9a/c20`, GitHub minutes only); step 3 and the end of step 4: i9a's tags;
step 6: the i9c bundle. **Risks.** The 60-minute cap against a 20-minute server suite; runner slowness read as a Windows failure
(every new time budget goes through `MachineSpeed`, never a fixed sleep).

## 4. Item 5: the 12 risky production items

The 12 are R1 to R10, R14, R15 (`PRODUCTION_RISKY_TRIAGE.md`; R11's guard and R12 were done in i8; R13 is i10). Re-pinned at `i9a/c20`:

| R | Evidence today | What is left | Hours | Waits for |
|---|---|---|---|---|
| R1 implicit localhost | `DEFAULT_SERVER` is gone from `tools/drishti_parser.py`; defaults remain in `tools/launch/nodecmd.py:25`, `tools/lake/demo.py:57`, console `config/application.yaml:32` | under the production profile no default target: the command stops and names the setting; `packmake.py:224-254` prints the configured address | 3 | i9a merge |
| R2 five names | files naming each (docs included): `DRISHTI_BACKEND_URL` 28, `_URLS` 12, `DRISHTI_SERVER_URL` 9, `DRISHTI_NODE_URL` 8, `DRISHTI_SIGNAL_URL` 2 | one name; the others retired names that refuse the start (`upgrade check` already lists retired keys) | 3 | i9a merge |
| R3 secrets | Flight key defaults under the config folder (`config/engines/flight.yaml:27-28`); `secrets.ini` as a second settings file (`tools/settingsfile.py:17`); the console unit loads `secrets.env` (`deploy/systemd/prod/drishti-console.service:30`); no one secret reader found | one reference form, one reader (Java and its Python twin), one secret file per service, the vault hook as a `file:` reference | 8, design first | P2 |
| R4 layouts | `deploy/systemd/prod/` has both units (`/opt/drishti/current`, `/srv/drishti`, `NoNewPrivileges`); the old `deploy/systemd/drishti-server.service:26-36` (`/opt/drishti/data`) ships beside them | delete the old unit; a docs check that the guide's blocks equal the files | 1 | nothing |
| R5 console boundary | `drishti-console/config/application.yaml:216,225,229,243` (`../docs`, `../tools`, `../data`); `test_console_boundary_guard.py:70,76` `PENDING` lists; lane E removes the lake entries | i9c: the four settings absolute or anchored, the pack-designer job as a server job, `PENDING` shortened. The console as its own package stays a roadmap item | 8 of 20 | lane E |
| R6 data inside packs | 286 `.jsonl`/`.jsonl.gz` under `modules/*/packs` (trading 136, world-economy 25, market-risk 25, market-data 21, counterparty-risk 19, core 11); production already refuses the demo source (`S/profile/ProductionProfile.java:134`) | samples to `data/testdata/<domain>/<kind>` and into the demo lake; packs keep declarations only | 12 | item 0, P3 |
| R7 kernel names engines | `application.yaml:42-46` still imports `engines/var.yaml`, `exposure.yaml`, `sensitivities.yaml`; `KernelNamesNoEngineTest` exists | **i9a item 4.** i9c reads the guard's exception list: empty, or the rest is taken here | 0 to 2 | i9a |
| R8 engine required/version | `modules/banking/module.yaml:87-93`: ids only; production already refuses `trust` other than `pinned` and a missing licence (`ProductionProfile.java:150`) | manifest entries `{id, required, version}` checked at start by the engine API's version rule; guide section "Install the engines" | 5 | engine API 0.1.1, i9b's `uses.engines` |
| R9 identity upgrade | schema applied at every start (`kernel/drishti-identity/.../IdentityDatabase.java:128-129`), `validate` on PostgreSQL (`:226`); no verify-only setting | a start check naming each difference with the DBA's statements; a verify-only mode; a test comparing two releases' schema files | 8 | nothing |
| R10 acceptance | `tools/doctor.py:241` `ACCEPT_USER = "drishti-dev-admin"`; `--token-file` exists (`:176`); PRODUCTION_STANDARD 1.4 "not yet" | `doctor --acceptance` under production with a token file: sign-in, no default administrator, every catalogue table and schema, engines and versions, database, disk, members | 8 | R8, R14 |
| R14 bindings by pack | `config/settings.examples/prod.ini:56-60` (`[pack.market-risk] lake=risk`); `ProductionTablesCheck` and standard rule T1 exist | bind by table name only; `[pack.*] lake=` retired; lake files read-only under production | 4 | nothing |
| R15 official results | own key with the demo variable as fallback (`.../drishti/lakes/var-official.yaml:20`, `ccr-official.yaml:20`); `engines/var.yaml:149`, `exposure.yaml:75` still read `DRISHTI_DELTA_ROOT` | production refuses an unset own key; the engine files read the same key | 3 | i9a merge (banking files) |

**Design rule for all twelve:** each lands as a production-profile refusal or check with its test, a row in
`docs/admin/PRODUCTION_STANDARD.md` with "Enforced by" filled, and the harness updates in the same commit (every harness that starts a
server names its server and its profile). No aliases: a retired name refuses and names its replacement.
**Tests first.** P-T1 `ProductionProfileStartTest` cases for R1, R2, R3, R8, R14, R15; P-T2 `test_no_default_target.py` over the tools
under the profile; P-T3 `SchemaDiffTest` and a verify-only start; P-T4 `test_doctor_production.py` on a fake server; P-T5
`test_packs_hold_no_data.py` with a shrinking list (286); P-T6 the boundary guard with shorter `PENDING` lists. All red today.
**Risks.** R1, R2 change what every dev command and harness relies on (the i8 lesson); R6 moves about 300 files under generators,
snapshots and tutorials; R3 without its design becomes a fifth mechanism.

## 5. Lanes

Rules as in `I9B_ANALYSIS.md` section 6 (own worktree and Maven repository, `heavy.sh`, no file the i9a and i9b lists own).

| Lane | What | Base | Files owned | Model | Start |
|---|---|---|---|---|---|
| **LK** | Lake 0.9.4 | drishti-lake `i9b/lake-table-api` | `python/drishti_lake/{load,delta,props}.py`, `lake-api/.../read/VectorBatches.java`, `lake-delta` (the move), `api-surface.txt`, `tck/**` | Sonnet; Opus for a row-rule difference | **now**, after L1 |
| **LD** | Drishti on the one loader, pins | Drishti after i9a, lanes G, E | `tools/lake/{build,stage,writers,jsonstream,icebergwrite,javaload,lakeconfig,stores,stores_equality,demo,scan}.py`, `tools/ingest_jsonl.py`, `tools/samplegen/{layout,load_rows,lake,bulk_trades}.py`, `tools/ccr/record_whatif_parity.py`, the plugin's `VectorBatches`, the three pins | Opus for `build.py`; Sonnet | after LK's wheel |
| **GR** | Kit: protocol, `backends/`, setting, `DocBlockLint` export | drishti-rachana 1.2 line | `tools/sajha/**`, the bundle's export list | Sonnet | after the 1.2 tag and G1 |
| **GD** | Drishti endpoint set, board store | Drishti after i9a, lane C | new `S/genui/**`, the two identity schema files (one table), scope lines, route inventory | Opus | after G1, G3 |
| **GS** | Doc blocks for 240 Sutras, the guard | Drishti after i9a | `*.sutra.yaml` (the `doc` key only), the guard test | Haiku; Sonnet review | after i9a, before the adoption lanes |
| **W** | Windows steps 1 to 6 | Drishti, index | `.github/workflows/{windows,fast}.yml`, `IX/.github/workflows/first-run.yml`, `IX/tests/test_no_exe.py` | Sonnet | steps 1 to 3 **now** (W1) |
| **P1** | R1, R2, R4, R14, R15 | Drishti after i9a | `S/profile/**`, `tools/{drishti_parser,doctor}.py`, `tools/launch/**`, `deploy/systemd/**`, `config/settings.examples/**`, the two official lake files | Sonnet | after i9a |
| **P2** | R8, R9, R10 | same | modules' `engines:` blocks and their reader, `IdentityDatabase.java`, `tools/doctor.py` (after P1) | Opus (R9); Sonnet | after P1, engine API 0.1.1 |
| **P3** | R3 (after its design), R5 part, R6 | same | the secret reader (new), console `config/application.yaml`, pack sample files, `data/testdata/**` | Fable for R3's design; Sonnet | R6 after LD, R5 after lane E |
| **T** | Tests that compile today: K-T3, K-T4's recording, the doc-block guard, P-T2, P-T5, W-T1, W-T2 | `i9a/c20` | new test files only, marked expected-red with their lane | Sonnet | **now** |

Shared files, in order: `tools/doctor.py` P1, P2; `tools/lake/demo.py` LD, P1; the server's `application.yaml` P1, GD.
**Exit checklist, every lane:** tests committed red first, now green; the impact scan in the hand-off (pages, harnesses that start
servers, pack lists, fixtures, guards, docs); every replaced thing deleted in the same change; `PackagedVarGoldenTest` green (BANK VaR
167,372,692, ES 210,131,972); one build, one test run, cap two; `tools/drill.sh --gate` green; worktree removed; commits as `ajsinha`.

## 6. Decisions for the owner

| # | Question | Recommendation and why |
|---|---|---|
| L1 | Tag Lake 0.9.3 (lane D alone) and then 0.9.4, or one release? | **Tag 0.9.3 now** for i9b's table page, 0.9.4 in i9c. Lane D is done and additive; holding it makes i9b's page wait for the loader work |
| L2 | Are the six `lake-io` classes copied into `drishti-api` (audit P8) part of item 0? | **No.** It needs a Tools release too and touches the kernel API; listed for the release after |
| L3 | The Python Iceberg writer (`icebergwrite.py`) | **Retire it:** `--format iceberg` always uses the Java loader. Your exception names one Python path, for Delta |
| G1 | Approve the Drishti endpoint set (2.2) before build | Yes as listed: five routes, scope `genui:use`, the user's token only (the approval step you set on 11-27) |
| G3 | Where published boards live | **The identity database, per user, with a time to live.** In memory per node breaks on a cluster; a file would be a new store |
| G4 | Preference memory and the evaluation set | **Evaluation set only.** Preference memory needs a design of what is remembered and who may read it |
| G5 | The two provider families in `drishti-ai` | **Not in i9c** (the backend needs no model); one line in the i10 list |
| W1 | May the lane start `windows.yml` by hand on `i9a/c20` now? | Yes: GitHub minutes only, and it brings the five unreached steps forward |
| W2 | Does your Windows machine also block the `.exe` launchers pip writes into `Scripts\`? | Asked before hardening. If yes, the check covers the installed tree and the guide installs without launchers; if no, the bundle check is enough |
| P1 | Which of the 12 are in i9c | **R1, R2, R4, R8, R9, R10, R14, R15 complete; R7 verified only; R3, R5, R6 as P2 to P4** |
| P2 | R3 secrets | A two-page Fable design first, your approval, then the build; not approved in i9c's first week, R3 moves out whole |
| P3 | R6 data out of packs in i9c? | **Yes, after item 0** (one loader's job then); snapshots are re-recorded once, with the UI adoption's re-record |
| P4 | R5 console boundary | Only the settings and the pack-designer job (8 of 20 hours); the console as its own package stays on the roadmap |

## 7. Sizing and order

| Item | Lanes | Rough days (elapsed, lanes in parallel) | Front-loadable now |
|---|---|---|---|
| 0 Lake 0.9.4 | LK, LD | 3 (LK 1, LD 2) | LK, K-T3, the K-T4 recording |
| 1 GenAI | GR, GD, GS | 4 (GD 3; GR 2 and GS 1.5 beside it) | the G1 text, G-T1 on standalone, the doc-block guard |
| 4 Windows CI | W | 2 of work across the release (each run is 30 to 60 minutes of waiting) | steps 1 to 3 |
| 5 Risky items | P1, P2, P3 | 5 (about 63 lane hours: P1 14, P2 21, P3 28) | P-T2, P-T5 |

Ten lanes, at most five at once; about 9 to 10 working days for these four items beside the adoption and wave 2. Order:
1. **Now (no i9a or i9b file):** decisions L1, L3, G1, G3, W1, W2, P1; lane T; lane LK; lane W steps 1 to 3.
2. **After the i9a merge:** P1, GS, then W's pins and operator steps.
3. **After i9b's lanes C, E, G and the Rachana 1.2 tag:** LD, GD, GR; then P2 (engine API 0.1.1); then P3 (R6 after LD, R5 after E).
4. Behaviour diff against i9b, the test-script review (R1, R2 against every harness), mini-drill, `first-run.yml`, Fable gate, drill.

## 8. Not verified in this pass

The last Windows run's result, and whether `first-run.yml` was ever green on an i8 bundle (no network). What sajha hands a plugin
about its caller (sajha not read). Where the "loader contract fixture (75 cases)" of audit row P1 lives (not found by name). Whether
`lake-host`'s `MappedIdMap` equals Lake's. Where `--server` defaults since `DEFAULT_SERVER` left the parser. Other callers of
`layout.write_file` (`packgen/banking`, `lake/maintain.py` matched an import pattern only). The doc-block count is a grep of top-level
`doc:` (a thin block counts as present). No file shared with heap Z1 was found for these items: a grep, not a proof.

## Owner decisions (2026-11-30)
- L1 tag Lake 0.9.3 now (after the i9a drill), 0.9.4 in i9c; L2 as recommended (not in 0.9.4).
- **L3 KEEP the Python Iceberg writer (icebergwrite.py)**: not retired; 0.9.4 brings it onto the one-way design beside the Delta path.
- G1, G3, G4 as recommended.
- **G5: an OpenAI-API-compatible service will be available**: i9c includes one provider family speaking the OpenAI-compatible API (configurable base URL, key from secrets, model name); other families stay for i10.
- W1 yes (run windows.yml by hand on i9a/c20).
- **W2: NO .exe of any kind on the owner's Windows machine, including the launchers pip writes into Scripts\**: security blocks them. Install with no launchers (`py -3.13 -m pip ...`, never console scripts), the guide says so, and the bundle/installed-tree check fails on any .exe.
- P1-P4 as recommended.
